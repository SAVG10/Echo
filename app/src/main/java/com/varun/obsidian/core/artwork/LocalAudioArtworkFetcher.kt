package com.varun.obsidian.core.artwork

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import coil.size.pxOrElse
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Custom Coil [Fetcher] that loads embedded artwork directly from local audio files FIRST
 * (`MediaMetadataRetriever.getEmbeddedPicture()`), bypassing Android MediaStore's shared
 * `content://media/external/audio/albumart/<albumId>` cache (which erroneously displays the same
 * cover art for unrelated tracks that happen to share an albumId/folder).
 *
 * Only when an audio file truly contains no embedded picture does it fall back to
 * `ContentResolver.loadThumbnail()` and finally MediaStore's album art URI.
 */
class LocalAudioArtworkFetcher(
    private val context: Context,
    private val uri: Uri,
    private val options: Options
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val targetSide = maxOf(
            options.size.width.pxOrElse { DEFAULT_SIDE_PX },
            options.size.height.pxOrElse { DEFAULT_SIDE_PX }
        ).coerceIn(128, MAX_SIDE_PX)

        val uriKey = uri.toString()
        val albumIdHint = uri.getQueryParameter(PARAM_FALLBACK_ALBUM_ID)?.toLongOrNull()
        val cleanUri = if (uri.getQueryParameter(PARAM_FALLBACK_ALBUM_ID) != null) {
            uri.buildUpon().clearQuery().build()
        } else {
            uri
        }

        val bitmap = if (isNegativeCached(uriKey)) {
            loadFallbackBitmap(context, cleanUri, albumIdHint, targetSide)
        } else {
            val embedded = decodeEmbeddedPicture(context, cleanUri, targetSide)
            if (embedded != null) {
                failedEmbeddedCache.remove(uriKey)
                embedded
            } else {
                recordNegative(uriKey)
                loadFallbackBitmap(context, cleanUri, albumIdHint, targetSide)
            }
        } ?: return null

        return DrawableResult(
            drawable = BitmapDrawable(context.resources, bitmap),
            isSampled = true,
            dataSource = DataSource.DISK
        )
    }

    class Factory(private val context: Context) : Fetcher.Factory<Uri> {
        private val appContext = context.applicationContext
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (!isLocalAudioUri(appContext, data)) return null
            return LocalAudioArtworkFetcher(appContext, data, options)
        }
    }

    companion object {
        const val PARAM_FALLBACK_ALBUM_ID = "fallbackAlbumId"
        private const val DEFAULT_SIDE_PX = 512
        private const val MAX_SIDE_PX = 1600
        private const val NEGATIVE_TTL_MS = 120_000L
        private const val MAX_NEGATIVE_ENTRIES = 512

        private val failedEmbeddedCache = ConcurrentHashMap<String, Long>()
        private val AUDIO_EXTENSIONS = setOf(
            "mp3", "m4a", "mp4", "flac", "ogg", "opus", "wav", "aac", "wma", "aiff", "aif", "mkv", "webm", "alac"
        )
        private val IMAGE_EXTENSIONS = setOf(
            "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "avif"
        )

        fun isLocalAudioUri(context: Context, uri: Uri): Boolean {
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
            if (scheme != "content" && scheme != "file") return false
            val raw = uri.toString().lowercase(Locale.ROOT)
            if (raw.contains("/albumart")) return false
            if (scheme == "content") {
                val authority = uri.authority?.lowercase(Locale.ROOT).orEmpty()
                val path = uri.path?.lowercase(Locale.ROOT).orEmpty()
                if (authority == "media" && path.contains("/audio/media/")) return true
                if (authority == "media" && path.contains("/images/")) return false
                val ext = path.substringAfterLast('/', "").substringAfterLast('.', "")
                if (ext in IMAGE_EXTENSIONS) return false
                if (ext in AUDIO_EXTENSIONS) return true
                if (authority.contains("documents")) {
                    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
                    if (mime.startsWith("audio/")) return true
                    val lastExt = Uri.decode(path).substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (lastExt in AUDIO_EXTENSIONS) return true
                }
                return false
            }
            val ext = uri.path?.substringAfterLast('/', "")?.substringAfterLast('.', "")
                ?.lowercase(Locale.ROOT).orEmpty()
            return ext in AUDIO_EXTENSIONS
        }

        fun decodeEmbeddedPicture(context: Context, uri: Uri, sidePx: Int): Bitmap? {
            val retriever = MediaMetadataRetriever()
            return try {
                val embedded: ByteArray? = when (uri.scheme?.lowercase(Locale.ROOT)) {
                    "content" -> {
                        val afd = runCatching {
                            context.contentResolver.openAssetFileDescriptor(uri, "r")
                        }.getOrNull() ?: return null
                        afd.use { descriptor ->
                            when {
                                descriptor.declaredLength == 0L || descriptor.length == 0L -> null
                                descriptor.declaredLength > 0L -> {
                                    retriever.setDataSource(
                                        descriptor.fileDescriptor,
                                        descriptor.startOffset,
                                        descriptor.declaredLength
                                    )
                                    retriever.embeddedPicture
                                }
                                else -> {
                                    retriever.setDataSource(descriptor.fileDescriptor)
                                    retriever.embeddedPicture
                                }
                            }
                        }
                    }
                    "file" -> {
                        val path = uri.path?.takeIf { it.isNotBlank() } ?: return null
                        val file = File(path)
                        if (!file.isFile || file.length() <= 0L) return null
                        retriever.setDataSource(path)
                        retriever.embeddedPicture
                    }
                    else -> {
                        val path = uri.toString()
                        val file = File(path)
                        if (!file.isFile || file.length() <= 0L) return null
                        retriever.setDataSource(path)
                        retriever.embeddedPicture
                    }
                }
                if (embedded == null || embedded.isEmpty()) return null
                decodeSampledBytes(embedded, sidePx)
            } catch (_: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }

        private fun decodeSampledBytes(bytes: ByteArray, sidePx: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sampleSize = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / (sampleSize * 2) >= sidePx) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }

        private fun loadFallbackBitmap(
            context: Context,
            audioUri: Uri,
            albumIdHint: Long?,
            sidePx: Int
        ): Bitmap? {
            // Only fall back to MediaStore loadThumbnail / albumart if the file has NO embedded art.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && audioUri.scheme == "content") {
                val thumb = runCatching {
                    context.contentResolver.loadThumbnail(audioUri, Size(sidePx, sidePx), null)
                }.getOrNull()
                if (thumb != null) return thumb
            }
            if (albumIdHint != null && albumIdHint > 0L) {
                val albumArtUri = ContentUris.withAppendedId(
                    Uri.parse("content://media/external/audio/albumart"),
                    albumIdHint
                )
                return runCatching {
                    context.contentResolver.openInputStream(albumArtUri)?.use { stream ->
                        val bytes = stream.readBytes()
                        if (bytes.isNotEmpty()) decodeSampledBytes(bytes, sidePx) else null
                    }
                }.getOrNull()
            }
            return null
        }

        private fun isNegativeCached(key: String): Boolean {
            val ts = failedEmbeddedCache[key] ?: return false
            if (System.currentTimeMillis() - ts < NEGATIVE_TTL_MS) return true
            failedEmbeddedCache.remove(key)
            return false
        }

        private fun recordNegative(key: String) {
            val now = System.currentTimeMillis()
            if (failedEmbeddedCache.size >= MAX_NEGATIVE_ENTRIES) {
                failedEmbeddedCache.entries.removeIf { now - it.value >= NEGATIVE_TTL_MS }
                if (failedEmbeddedCache.size >= MAX_NEGATIVE_ENTRIES) failedEmbeddedCache.clear()
            }
            failedEmbeddedCache[key] = now
        }

        fun clearNegativeCache() {
            failedEmbeddedCache.clear()
        }
    }
}

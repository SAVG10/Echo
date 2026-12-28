package com.varun.obsidian.features.local

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.database.getIntOrNull
import androidx.core.database.getLongOrNull
import androidx.core.database.getStringOrNull
import com.varun.obsidian.core.artwork.LocalAudioArtworkFetcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocalMusicRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun hasAudioPermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun loadTracks(
        ignoreShortTracks: Boolean = false,
        isScanModeInclusive: Boolean = false,
        scanMusicFolder: Boolean = true,
        includedFolders: Set<String> = emptySet(),
        excludedFolders: Set<String> = emptySet(),
        customTitles: Map<Long, String> = emptyMap()
    ): List<LocalTrack> =
        withContext(Dispatchers.IO) {
            if (!hasAudioPermission()) return@withContext emptyList()

            val musicRoot = android.os.Environment
                .getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MUSIC)
                ?.path

            val genreMap = loadTrackIdToGenreMap()
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }

            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DATE_MODIFIED,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM_ARTIST,
                MediaStore.Audio.Media.YEAR,
                MediaStore.Audio.Media.TRACK
            )

            val selection = if (ignoreShortTracks) {
                "${MediaStore.Audio.Media.DURATION} >= ? AND ${MediaStore.Audio.Media.IS_MUSIC} != 0"
            } else {
                "${MediaStore.Audio.Media.IS_MUSIC} != 0"
            }
            val selectionArgs = if (ignoreShortTracks) arrayOf("30000") else null

            val tracks = mutableListOf<LocalTrack>()
            runCatching {
                context.contentResolver.query(
                    collection,
                    projection,
                    selection,
                    selectionArgs,
                    "${MediaStore.Audio.Media.TITLE} ASC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                    val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                    val durationCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                    val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                    val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                    val dateModCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
                    val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                    val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                    val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                    val albumArtistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
                    val yearCol = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR)
                    val trackNumCol = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)

                    while (cursor.moveToNext()) {
                        val id = cursor.getLongOrNull(idCol) ?: continue
                        val data = cursor.getStringOrNull(dataCol).orEmpty()
                        val durationMs = (cursor.getLongOrNull(durationCol) ?: 0L).coerceAtLeast(0L)
                        val albumId = cursor.getLongOrNull(albumIdCol) ?: 0L
                        val sizeBytes = (cursor.getLongOrNull(sizeCol) ?: 0L).coerceAtLeast(0L)
                        val dateModifiedSec = cursor.getLongOrNull(dateModCol) ?: 0L

                        val rawTitle = cursor.getStringOrNull(titleCol)
                        val title = customTitles[id]?.takeIf { it.isNotBlank() }
                            ?: rawTitle?.takeIf { it.isNotBlank() }
                            ?: data.substringAfterLast('/').substringBeforeLast('.').ifBlank { "Unknown title" }
                        val rawArtist = cursor.getStringOrNull(artistCol)
                        val artist = rawArtist?.takeIf { it.isNotBlank() && it != "<unknown>" }
                            ?: "Unknown artist"
                        val rawAlbum = cursor.getStringOrNull(albumCol)
                        val album = rawAlbum?.takeIf { it.isNotBlank() && it != "<unknown>" }
                            ?: "Unknown album"
                        val albumArtist = cursor.getStringOrNull(albumArtistCol)
                            ?.takeIf { it.isNotBlank() && it != "<unknown>" }
                        val year = cursor.getStringOrNull(yearCol)
                            ?.takeIf { it.isNotBlank() && it != "0" }
                        val trackNumRaw = cursor.getIntOrNull(trackNumCol)
                        val trackNumber = trackNumRaw?.let { if (it >= 1000) it % 1000 else it }
                            ?.takeIf { it > 0 }
                        val genre = genreMap[id]?.takeIf { it.isNotBlank() && it != "<unknown>" }
                        val bitrateKbps = if (durationMs > 0L && sizeBytes > 0L) {
                            ((sizeBytes * 8L) / durationMs).toInt().takeIf { it > 0 }
                        } else null
                        val format = data.substringAfterLast('.', "")
                            .uppercase(Locale.ROOT)
                            .takeIf { it.isNotBlank() } ?: "AUDIO"

                        val folderPath = if (data.isNotBlank()) {
                            File(data).parentFile?.absolutePath ?: data.substringBeforeLast('/', "Music")
                        } else {
                            "Music"
                        }

                        // Apply Lotus-style inclusive / exclusive folder filter
                        val normalizedFolder = folderPath.trimEnd('/')
                        val allowedByFilter = if (isScanModeInclusive) {
                            val matchesMusic = scanMusicFolder && musicRoot != null &&
                                (normalizedFolder == musicRoot || normalizedFolder.startsWith("$musicRoot/"))
                            val matchesExtra = includedFolders.any { inc ->
                                val cleanInc = inc.trimEnd('/')
                                normalizedFolder == cleanInc || normalizedFolder.startsWith("$cleanInc/")
                            }
                            matchesMusic || matchesExtra
                        } else {
                            excludedFolders.none { exc ->
                                val cleanExc = exc.trimEnd('/')
                                normalizedFolder == cleanExc || normalizedFolder.startsWith("$cleanExc/")
                            }
                        }
                        if (!allowedByFilter) continue

                        val folderName = folderPath.substringAfterLast('/').ifBlank { folderPath }

                        val contentUri = ContentUris.withAppendedId(collection, id)
                        // CRITICAL FIX: Always load artwork from THIS track's own audio URI
                        // (via LocalAudioArtworkFetcher -> MediaMetadataRetriever.getEmbeddedPicture() first),
                        // only passing albumId as a fallback query parameter when the file has no embedded art.
                        val coverArtUri = if (albumId > 0L) {
                            contentUri.buildUpon()
                                .appendQueryParameter(
                                    LocalAudioArtworkFetcher.PARAM_FALLBACK_ALBUM_ID,
                                    albumId.toString()
                                )
                                .build()
                        } else {
                            contentUri
                        }

                        tracks += LocalTrack(
                            id = id,
                            contentUri = contentUri,
                            coverArtUri = coverArtUri,
                            albumId = albumId,
                            title = title,
                            artist = artist,
                            album = album,
                            albumArtist = albumArtist,
                            genre = genre,
                            year = year,
                            trackNumber = trackNumber,
                            durationMs = durationMs,
                            sizeBytes = sizeBytes,
                            dateModifiedSec = dateModifiedSec,
                            filePath = data,
                            folderPath = folderPath,
                            folderName = folderName,
                            bitrateKbps = bitrateKbps,
                            format = format
                        )
                    }
                }
            }
            tracks
        }

    /**
     * Returns all folder paths on the device containing audio files, ignoring any active
     * include/exclude filter so the settings screen can list every selectable folder.
     */
    suspend fun getAllFoldersWithAudio(): List<String> = withContext(Dispatchers.IO) {
        if (!hasAudioPermission()) return@withContext emptyList()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val paths = sortedSetOf(String.CASE_INSENSITIVE_ORDER)
        runCatching {
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.Audio.Media.DATA),
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                null
            )?.use { cursor ->
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                if (dataCol < 0) return@withContext emptyList()
                while (cursor.moveToNext()) {
                    val data = cursor.getStringOrNull(dataCol) ?: continue
                    val parent = File(data).parentFile?.absolutePath ?: data.substringBeforeLast('/', "")
                    if (parent.isNotBlank()) paths += parent
                }
            }
        }
        paths.toList()
    }

    fun groupByFolders(tracks: List<LocalTrack>): List<LocalCollection> =
        tracks.groupBy { it.folderPath }
            .map { (path, list) ->
                val name = path.substringAfterLast('/').ifBlank { path }
                val parentHint = path.substringBeforeLast('/', "").substringAfterLast('/')
                val subtitle = if (parentHint.isNotBlank() && parentHint != "0" && parentHint != "emulated") {
                    "$parentHint/$name"
                } else {
                    "${list.size} ${if (list.size == 1) "track" else "tracks"}"
                }
                LocalCollection(
                    kind = LocalCollectionKind.FOLDER,
                    key = "folder:$path",
                    name = name,
                    subtitle = subtitle,
                    tracks = list,
                    previewArtUris = list.take(4).map { it.coverArtUri },
                    singleArtPreview = false
                )
            }

    fun groupByAlbums(tracks: List<LocalTrack>): List<LocalCollection> =
        tracks.groupBy { it.album }
            .map { (albumName, list) ->
                val ordered = list.sortedWith(
                    compareBy<LocalTrack> { it.trackNumber ?: Int.MAX_VALUE }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
                )
                val artistSubtitle = ordered.firstOrNull()?.albumArtist
                    ?: ordered.firstOrNull()?.artist
                    ?: "Unknown artist"
                LocalCollection(
                    kind = LocalCollectionKind.ALBUM,
                    key = "album:$albumName",
                    name = albumName,
                    subtitle = artistSubtitle,
                    tracks = ordered,
                    previewArtUris = ordered.take(4).map { it.coverArtUri },
                    singleArtPreview = true
                )
            }

    fun groupByArtists(tracks: List<LocalTrack>): List<LocalCollection> =
        tracks.groupBy { it.artist }
            .map { (artistName, list) ->
                LocalCollection(
                    kind = LocalCollectionKind.ARTIST,
                    key = "artist:$artistName",
                    name = artistName,
                    subtitle = "${list.size} ${if (list.size == 1) "track" else "tracks"}",
                    tracks = list,
                    previewArtUris = list.take(4).map { it.coverArtUri },
                    singleArtPreview = false
                )
            }

    fun groupByGenres(tracks: List<LocalTrack>): List<LocalCollection> =
        tracks.groupBy { it.genre ?: "Unknown genre" }
            .map { (genreName, list) ->
                LocalCollection(
                    kind = LocalCollectionKind.GENRE,
                    key = "genre:$genreName",
                    name = genreName,
                    subtitle = "${list.size} ${if (list.size == 1) "track" else "tracks"}",
                    tracks = list,
                    previewArtUris = list.take(4).map { it.coverArtUri },
                    singleArtPreview = false
                )
            }

    private fun loadTrackIdToGenreMap(): Map<Long, String> {
        val result = mutableMapOf<Long, String>()
        val genresCollection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Genres.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI
        }

        val genres = mutableListOf<Pair<Long, String>>()
        runCatching {
            context.contentResolver.query(
                genresCollection,
                arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME),
                null,
                null,
                null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Audio.Genres._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Audio.Genres.NAME)
                if (idCol >= 0 && nameCol >= 0) {
                    while (cursor.moveToNext()) {
                        val id = cursor.getLongOrNull(idCol) ?: continue
                        val name = cursor.getStringOrNull(nameCol) ?: continue
                        genres += id to name
                    }
                }
            }
        }

        for ((genreId, genreName) in genres) {
            runCatching {
                val membersUri = MediaStore.Audio.Genres.Members.getContentUri("external", genreId)
                context.contentResolver.query(
                    membersUri,
                    arrayOf(MediaStore.Audio.Genres.Members.AUDIO_ID),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val audioIdCol = cursor.getColumnIndex(MediaStore.Audio.Genres.Members.AUDIO_ID)
                    if (audioIdCol >= 0) {
                        while (cursor.moveToNext()) {
                            val audioId = cursor.getLongOrNull(audioIdCol) ?: continue
                            if (audioId !in result) {
                                result[audioId] = genreName
                            }
                        }
                    }
                }
            }
        }
        return result
    }
}

package com.varun.obsidian.features.local

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

enum class LocalTab(val label: String) {
    TRACKS("Tracks"),
    FOLDERS("Folders"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    GENRES("Genres"),
    PLAYLISTS("Playlists")
}

enum class LocalTrackSort(val label: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    ALBUM("Album"),
    TRACK_NUMBER("Track number"),
    DURATION("Duration"),
    DATE_MODIFIED("Date modified")
}

enum class LocalCollectionSort(val label: String) {
    TITLE("Title"),
    TRACK_COUNT("Track count")
}

enum class LocalSortOrder {
    ASC,
    DESC
}

data class LocalTrack(
    val id: Long,
    val contentUri: Uri,
    val coverArtUri: Uri,
    val albumId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String?,
    val genre: String?,
    val year: String?,
    val trackNumber: Int?,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateModifiedSec: Long,
    val filePath: String,
    val folderPath: String,
    val folderName: String,
    val bitrateKbps: Int?,
    val format: String
) {
    val stableKey: String get() = contentUri.toString()

    fun toMediaItem(): MediaItem {
        val extras = Bundle().apply {
            putString("local_folder_path", folderPath)
            putString("local_folder_name", folderName)
            putLong("local_track_id", id)
            putLong("local_album_id", albumId)
            putString("local_file_path", filePath)
            putBoolean("is_local", true)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setAlbumArtist(albumArtist ?: artist)
            .setArtworkUri(coverArtUri)
            .setGenre(genre)
            .setDurationMs(durationMs.takeIf { it > 0L })
            .setTrackNumber(trackNumber)
            .setExtras(extras)
            .build()

        return MediaItem.Builder()
            .setMediaId(contentUri.toString())
            .setUri(contentUri)
            .setMediaMetadata(metadata)
            .build()
    }
}

enum class LocalCollectionKind(val label: String) {
    FOLDER("Folder"),
    ALBUM("Album"),
    ARTIST("Artist"),
    GENRE("Genre")
}

data class LocalCollection(
    val kind: LocalCollectionKind,
    val key: String,
    val name: String,
    val subtitle: String,
    val tracks: List<LocalTrack>,
    val previewArtUris: List<Uri>,
    val singleArtPreview: Boolean = false
) {
    val trackCount: Int get() = tracks.size
}

fun List<LocalTrack>.sortedTracks(sort: LocalTrackSort, order: LocalSortOrder): List<LocalTrack> {
    val comparator: Comparator<LocalTrack> = when (sort) {
        LocalTrackSort.TITLE -> compareBy<LocalTrack, String>(String.CASE_INSENSITIVE_ORDER) { it.title }
        LocalTrackSort.ARTIST -> compareBy<LocalTrack, String>(String.CASE_INSENSITIVE_ORDER) { it.artist }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
        LocalTrackSort.ALBUM -> compareBy<LocalTrack, String>(String.CASE_INSENSITIVE_ORDER) { it.album }
            .thenBy { it.trackNumber ?: Int.MAX_VALUE }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
        LocalTrackSort.TRACK_NUMBER -> compareBy<LocalTrack> { it.trackNumber ?: Int.MAX_VALUE }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
        LocalTrackSort.DURATION -> compareBy { it.durationMs }
        LocalTrackSort.DATE_MODIFIED -> compareBy { it.dateModifiedSec }
    }
    val sorted = sortedWith(comparator)
    return if (order == LocalSortOrder.DESC) sorted.reversed() else sorted
}

fun List<LocalCollection>.sortedCollections(
    sort: LocalCollectionSort,
    order: LocalSortOrder
): List<LocalCollection> {
    val comparator: Comparator<LocalCollection> = when (sort) {
        LocalCollectionSort.TITLE -> compareBy<LocalCollection, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
        LocalCollectionSort.TRACK_COUNT -> compareBy<LocalCollection> { it.trackCount }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
    }
    val sorted = sortedWith(comparator)
    return if (order == LocalSortOrder.DESC) sorted.reversed() else sorted
}

fun List<LocalTrack>.filterByQuery(query: String): List<LocalTrack> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return this
    return filter { track ->
        track.title.lowercase().contains(q) ||
            track.artist.lowercase().contains(q) ||
            track.album.lowercase().contains(q) ||
            (track.albumArtist?.lowercase()?.contains(q) == true) ||
            (track.genre?.lowercase()?.contains(q) == true) ||
            track.folderName.lowercase().contains(q)
    }
}

fun List<LocalCollection>.filterCollectionsByQuery(query: String): List<LocalCollection> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return this
    return filter { col ->
        col.name.lowercase().contains(q) ||
            col.subtitle.lowercase().contains(q)
    }
}

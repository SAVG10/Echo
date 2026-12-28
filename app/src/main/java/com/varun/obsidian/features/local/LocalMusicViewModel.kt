package com.varun.obsidian.features.local

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.varun.obsidian.core.data.local.PlaylistEntity
import com.varun.obsidian.core.data.repository.PlaylistRepository
import com.varun.obsidian.core.music.SearchResult
import com.varun.obsidian.core.playback.PlaybackController
import com.varun.obsidian.core.playback.QueueSourceType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LocalMusicUiState(
    val hasPermission: Boolean = false,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val tracks: List<LocalTrack> = emptyList(),
    val folders: List<LocalCollection> = emptyList(),
    val albums: List<LocalCollection> = emptyList(),
    val artists: List<LocalCollection> = emptyList(),
    val genres: List<LocalCollection> = emptyList(),
    val allAvailableFolders: List<String> = emptyList(),
    val playlists: List<PlaylistEntity> = emptyList(),
    val trackSort: LocalTrackSort = LocalTrackSort.TITLE,
    val collectionSort: LocalCollectionSort = LocalCollectionSort.TITLE,
    val sortOrder: LocalSortOrder = LocalSortOrder.ASC,
    val gridMode: Boolean = true,
    val ignoreShortTracks: Boolean = false,
    val defaultTab: LocalTab = LocalTab.TRACKS,
    val customOrders: Map<String, List<Long>> = emptyMap(),
    val currentMediaId: String? = null,
    val isPlaying: Boolean = false,
    val selectedTrackForInfo: LocalTrack? = null,
    val selectedTrackForPlaylist: LocalTrack? = null
)

@HiltViewModel
class LocalMusicViewModel @Inject constructor(
    private val repository: LocalMusicRepository,
    private val playbackController: PlaybackController,
    private val playlistRepository: PlaylistRepository,
    val preferences: LocalLibraryPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        LocalMusicUiState(
            hasPermission = repository.hasAudioPermission(),
            trackSort = preferences.trackSort.value,
            collectionSort = preferences.collectionSort.value,
            sortOrder = preferences.sortOrder.value,
            gridMode = preferences.gridMode.value,
            ignoreShortTracks = preferences.ignoreShortTracks.value,
            defaultTab = preferences.defaultTab.value,
            customOrders = preferences.customOrders.value
        )
    )
    val uiState: StateFlow<LocalMusicUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            playbackController.playbackState.collect { pb ->
                _uiState.update {
                    it.copy(
                        currentMediaId = pb.nowPlaying.mediaId ?: pb.currentMediaItem?.mediaId,
                        isPlaying = pb.isPlaying
                    )
                }
            }
        }
        viewModelScope.launch {
            preferences.gridMode.collect { grid ->
                _uiState.update { it.copy(gridMode = grid) }
            }
        }
        viewModelScope.launch {
            preferences.defaultTab.collect { tab ->
                _uiState.update { it.copy(defaultTab = tab) }
            }
        }
        viewModelScope.launch {
            preferences.ignoreShortTracks.collect { ignore ->
                _uiState.update { it.copy(ignoreShortTracks = ignore) }
            }
        }
        viewModelScope.launch {
            preferences.customOrders.collect { orders ->
                _uiState.update { it.copy(customOrders = orders) }
            }
        }
        viewModelScope.launch {
            preferences.loopFolderPlayback.collect { loop ->
                playbackController.applyFolderLoopPreference(loop)
            }
        }
        viewModelScope.launch {
            var lastVersion = preferences.filterVersion.value
            preferences.filterVersion.collect { version ->
                if (version != lastVersion) {
                    lastVersion = version
                    loadLibrary(isInitial = false)
                }
            }
        }
        viewModelScope.launch {
            playlistRepository.ensureLikedSongsPlaylist()
            playlistRepository.localPlaylists.collect { list ->
                _uiState.update { it.copy(playlists = list) }
            }
        }
        viewModelScope.launch {
            playlistRepository.onlinePlaylists.collect { online ->
                _uiState.update { current ->
                    val existingIds = current.playlists.mapTo(HashSet()) { it.id }
                    val merged = current.playlists + online.filter { it.id !in existingIds }
                    current.copy(playlists = merged)
                }
            }
        }
        if (preferences.scanOnAppLaunch.value) {
            loadLibrary(isInitial = true)
        } else {
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    fun onPermissionGranted() {
        _uiState.update { it.copy(hasPermission = true) }
        loadLibrary(isInitial = true)
    }

    fun checkPermissionAndRefresh() {
        val granted = repository.hasAudioPermission()
        val previouslyGranted = _uiState.value.hasPermission
        _uiState.update { it.copy(hasPermission = granted) }
        if (granted && (!previouslyGranted || (_uiState.value.tracks.isEmpty() && preferences.scanOnAppLaunch.value))) {
            loadLibrary(isInitial = _uiState.value.tracks.isEmpty())
        }
    }

    fun refresh() {
        loadLibrary(isInitial = false)
    }

    fun scanAvailableFolders() {
        viewModelScope.launch {
            val allFolders = repository.getAllFoldersWithAudio()
            _uiState.update { it.copy(allAvailableFolders = allFolders) }
        }
    }

    private fun loadLibrary(isInitial: Boolean) {
        val hasPerm = repository.hasAudioPermission()
        if (!hasPerm) {
            _uiState.update { it.copy(hasPermission = false, isLoading = false, isRefreshing = false) }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    hasPermission = true,
                    isLoading = isInitial && it.tracks.isEmpty(),
                    isRefreshing = !isInitial
                )
            }
            val tracks = repository.loadTracks(
                ignoreShortTracks = preferences.ignoreShortTracks.value,
                isScanModeInclusive = preferences.isScanModeInclusive.value,
                scanMusicFolder = preferences.scanMusicFolder.value,
                includedFolders = preferences.includedFolders.value,
                excludedFolders = preferences.excludedFolders.value,
                customTitles = preferences.customTitles.value
            )
            val allFolders = repository.getAllFoldersWithAudio()
            val folders = repository.groupByFolders(tracks)
            val albums = repository.groupByAlbums(tracks)
            val artists = repository.groupByArtists(tracks)
            val genres = repository.groupByGenres(tracks)
            _uiState.update {
                it.copy(
                    tracks = tracks,
                    folders = folders,
                    albums = albums,
                    artists = artists,
                    genres = genres,
                    allAvailableFolders = allFolders,
                    isLoading = false,
                    isRefreshing = false
                )
            }
        }
    }

    fun setTrackSort(sort: LocalTrackSort) {
        preferences.setTrackSort(sort)
        _uiState.update { it.copy(trackSort = sort) }
    }

    fun setCollectionSort(sort: LocalCollectionSort) {
        preferences.setCollectionSort(sort)
        _uiState.update { it.copy(collectionSort = sort) }
    }

    fun toggleSortOrder() {
        val next = if (_uiState.value.sortOrder == LocalSortOrder.ASC) {
            LocalSortOrder.DESC
        } else {
            LocalSortOrder.ASC
        }
        preferences.setSortOrder(next)
        _uiState.update { it.copy(sortOrder = next) }
    }

    fun toggleGridMode() {
        val next = !_uiState.value.gridMode
        preferences.setGridMode(next)
        _uiState.update { it.copy(gridMode = next) }
    }

    fun toggleIgnoreShortTracks() {
        preferences.setIgnoreShortTracks(!preferences.ignoreShortTracks.value)
    }

    fun saveCollectionOrder(collectionKey: String, tracks: List<LocalTrack>) {
        preferences.saveCustomOrder(collectionKey, tracks.map { it.id })
    }

    fun resetCollectionOrder(collectionKey: String) {
        preferences.clearCustomOrder(collectionKey)
    }

    fun suspendPlaybackForRename(mediaId: String): PlaybackController.SuspendedTrackPlayback? =
        playbackController.suspendIfCurrentTrackForFileWrite(mediaId)

    fun restorePlaybackAfterRename(
        snapshot: PlaybackController.SuspendedTrackPlayback,
        newTitle: String?,
        newFilePath: String?,
    ) {
        playbackController.restoreAfterFileWrite(snapshot, newTitle, newFilePath)
    }

    fun onTrackRenamed(
        track: LocalTrack,
        newDisplayName: String,
        newTitle: String?,
        embeddedTagUpdated: Boolean,
        queueAlreadyUpdated: Boolean = false,
    ) {
        val mediaId = track.contentUri.toString()
        val newPath = if (track.filePath.contains('/')) {
            track.filePath.substringBeforeLast('/') + "/" + newDisplayName
        } else {
            newDisplayName
        }
        // If we wrote the title directly into the audio file's embedded tag, the file itself is now
        // the source of truth everywhere — clear any old local override. Otherwise keep a local fallback.
        if (embeddedTagUpdated) {
            preferences.removeCustomTitle(track.id)
        } else if (!newTitle.isNullOrBlank()) {
            preferences.saveCustomTitle(track.id, newTitle)
        }
        // Propagate new title to all Room playlists (including Liked Songs) immediately.
        if (!newTitle.isNullOrBlank()) {
            viewModelScope.launch {
                playlistRepository.updateTrackTitleInAllPlaylists(mediaId, newTitle)
            }
        }
        // Propagate new title / path to active queue & Now Playing state immediately.
        if (!queueAlreadyUpdated) {
            playbackController.updateTrackMetadataInQueue(mediaId, newTitle, newPath)
        }
        val updatedTracks = _uiState.value.tracks.map { item ->
            if (item.id != track.id) item
            else {
                item.copy(
                    filePath = newPath,
                    title = newTitle ?: item.title
                )
            }
        }
        val folders = repository.groupByFolders(updatedTracks)
        val albums = repository.groupByAlbums(updatedTracks)
        val artists = repository.groupByArtists(updatedTracks)
        val genres = repository.groupByGenres(updatedTracks)
        _uiState.update {
            it.copy(
                tracks = updatedTracks,
                folders = folders,
                albums = albums,
                artists = artists,
                genres = genres
            )
        }
    }

    fun onTrackDeleted(track: LocalTrack) {
        val mediaId = track.contentUri.toString()
        // 1. Remove every occurrence from playback queue (and stop/advance if currently playing)
        playbackController.removeAllOccurrencesFromQueue(mediaId)
        // 2. Remove from all virtual playlists (including Liked Songs) and update counts/covers
        viewModelScope.launch {
            playlistRepository.removeTrackFromAllPlaylists(mediaId)
        }
        // 3. Clean out any saved custom drag-order entry and title override
        preferences.removeTrackIdFromAllCustomOrders(track.id)
        preferences.removeCustomTitle(track.id)
        // 4. Immediately update in-memory library lists
        val remaining = _uiState.value.tracks.filterNot { it.id == track.id }
        val folders = repository.groupByFolders(remaining)
        val albums = repository.groupByAlbums(remaining)
        val artists = repository.groupByArtists(remaining)
        val genres = repository.groupByGenres(remaining)
        _uiState.update {
            it.copy(
                tracks = remaining,
                folders = folders,
                albums = albums,
                artists = artists,
                genres = genres
            )
        }
    }

    fun playTrackFromList(track: LocalTrack, list: List<LocalTrack>, sourceId: String = "local") {
        val idx = list.indexOfFirst { it.id == track.id }.takeIf { it >= 0 } ?: 0
        playbackController.applyFolderLoopPreference(preferences.loopFolderPlayback.value)
        playbackController.playPlaylist(
            mediaItems = list.map { it.toMediaItem() },
            startIndex = idx,
            sourceType = QueueSourceType.FOLDER,
            sourceId = sourceId,
            shuffle = false,
            selectedRow = true
        )
    }

    fun shuffleTracks(list: List<LocalTrack>, sourceId: String = "local") {
        if (list.isEmpty()) return
        playbackController.applyFolderLoopPreference(preferences.loopFolderPlayback.value)
        playbackController.playPlaylist(
            mediaItems = list.map { it.toMediaItem() },
            startIndex = 0,
            sourceType = QueueSourceType.FOLDER,
            sourceId = sourceId,
            shuffle = true,
            selectedRow = false
        )
    }

    fun playNext(track: LocalTrack) {
        playbackController.addToQueueNext(track.toMediaItem())
    }

    fun addToQueue(track: LocalTrack) {
        playbackController.addToQueue(track.toMediaItem())
    }

    fun showTrackInfo(track: LocalTrack?) {
        _uiState.update { it.copy(selectedTrackForInfo = track) }
    }

    fun showAddToPlaylist(track: LocalTrack?) {
        _uiState.update { it.copy(selectedTrackForPlaylist = track) }
    }

    fun addTrackToPlaylist(playlist: PlaylistEntity, track: LocalTrack, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val sr = SearchResult(
                videoId = track.contentUri.toString(),
                title = track.title,
                uploader = track.artist,
                thumbnailUrl = track.coverArtUri.toString(),
                type = "song"
            )
            val added = playlistRepository.addTrackToPlaylist(playlist.id, sr)
            if (added) {
                onDone("Added '${track.title}' to '${playlist.name}'")
            } else {
                onDone("Already in '${playlist.name}'")
            }
        }
    }

    fun createPlaylist(name: String, initialTrack: LocalTrack? = null, onDone: (String) -> Unit) {
        val clean = name.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val id = playlistRepository.createPlaylist(clean)
            if (id > 0L && initialTrack != null) {
                val sr = SearchResult(
                    videoId = initialTrack.contentUri.toString(),
                    title = initialTrack.title,
                    uploader = initialTrack.artist,
                    thumbnailUrl = initialTrack.coverArtUri.toString(),
                    type = "song"
                )
                playlistRepository.addTrackToPlaylist(id, sr)
                onDone("Created '$clean' and added '${initialTrack.title}'")
            } else if (id > 0L) {
                onDone("Created playlist '$clean'")
            }
        }
    }
}

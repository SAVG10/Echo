package com.varun.obsidian.features.local

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.varun.obsidian.core.components.elasticListOverscrollItem
import com.varun.obsidian.core.components.pressableScale
import com.varun.obsidian.core.components.rememberElasticListOverscroll
import com.varun.obsidian.core.components.rememberSelectionFeedback
import com.varun.obsidian.core.components.tapHapticClickable
import com.varun.obsidian.core.utils.animatedStatusBarsPadding
import com.varun.obsidian.core.utils.landscapeSafeHorizontalPadding
import com.varun.obsidian.theme.LocalBottomChromeClearance
import com.varun.obsidian.theme.obsidian

@Composable
fun LocalMusicScreen(
    initialTab: LocalTab = LocalTab.TRACKS,
    onNavigateToSettings: () -> Unit = {},
    onNavigateToPlaylist: (Long) -> Unit = {},
    onNavigateToLikedSongs: () -> Unit = {},
    viewModel: LocalMusicViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val selectionFeedback = rememberSelectionFeedback()

    var selectedTab by rememberSaveable(initialTab) {
        mutableStateOf(
            if (initialTab == LocalTab.FOLDERS) LocalTab.FOLDERS else uiState.defaultTab
        )
    }
    var activeCollectionKey by rememberSaveable { mutableStateOf<String?>(null) }

    val activeCollection = remember(
        activeCollectionKey,
        uiState.folders,
        uiState.albums,
        uiState.artists,
        uiState.genres
    ) {
        val key = activeCollectionKey ?: return@remember null
        uiState.folders.firstOrNull { it.key == key }
            ?: uiState.albums.firstOrNull { it.key == key }
            ?: uiState.artists.firstOrNull { it.key == key }
            ?: uiState.genres.firstOrNull { it.key == key }
    }

    BackHandler(enabled = activeCollection != null) {
        activeCollectionKey = null
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.onPermissionGranted()
    }

    LaunchedEffect(Unit) {
        viewModel.checkPermissionAndRefresh()
    }

    val requestAudioPermission = {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        permissionLauncher.launch(perm)
    }

    val bottomClearance = LocalBottomChromeClearance.current
    val requestDeleteTrack = rememberLocalTrackDeleter(onDeleted = viewModel::onTrackDeleted)
    val requestRenameTrack = rememberLocalTrackRenamer(
        onRenamed = viewModel::onTrackRenamed,
        suspendPlaybackIfCurrent = viewModel::suspendPlaybackForRename,
        restorePlaybackAfterWrite = viewModel::restorePlaybackAfterRename,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.obsidian.bgCanvas)
    ) {
        AnimatedContent(
            targetState = activeCollection,
            transitionSpec = {
                if (targetState != null) {
                    (slideInHorizontally(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { it / 3 } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(180)) { -it / 5 } + fadeOut(tween(160)))
                } else {
                    (slideInHorizontally(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { -it / 5 } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(180)) { it / 3 } + fadeOut(tween(160)))
                }
            },
            label = "local_collection_transition"
        ) { detail ->
            if (detail != null) {
                LocalCollectionDetailView(
                    collection = detail,
                    uiState = uiState,
                    bottomClearance = bottomClearance,
                    onBack = { activeCollectionKey = null },
                    onPlayAll = { ordered ->
                        if (ordered.isNotEmpty()) {
                            viewModel.playTrackFromList(ordered.first(), ordered, detail.key)
                        }
                    },
                    onShuffleAll = { ordered ->
                        viewModel.shuffleTracks(ordered, detail.key)
                    },
                    onTrackClick = { track, ordered ->
                        viewModel.playTrackFromList(track, ordered, detail.key)
                    },
                    onPlayNext = {
                        viewModel.playNext(it)
                        Toast.makeText(context, "Playing next: ${it.title}", Toast.LENGTH_SHORT).show()
                    },
                    onAddToQueue = {
                        viewModel.addToQueue(it)
                        Toast.makeText(context, "Added to queue", Toast.LENGTH_SHORT).show()
                    },
                    onAddToPlaylist = { viewModel.showAddToPlaylist(it) },
                    onTrackInfo = { viewModel.showTrackInfo(it) },
                    onGoToAlbum = { track ->
                        uiState.albums.firstOrNull { it.name == track.album }?.let {
                            activeCollectionKey = it.key
                        }
                    },
                    onGoToArtist = { track ->
                        uiState.artists.firstOrNull { it.name == track.artist }?.let {
                            activeCollectionKey = it.key
                        }
                    },
                    onSortSelect = { sort ->
                        viewModel.resetCollectionOrder(detail.key)
                        viewModel.setTrackSort(sort)
                    },
                    onToggleOrder = {
                        viewModel.resetCollectionOrder(detail.key)
                        viewModel.toggleSortOrder()
                    },
                    onToggleIgnoreShort = viewModel::toggleIgnoreShortTracks,
                    onSaveCustomOrder = { reordered ->
                        viewModel.saveCollectionOrder(detail.key, reordered)
                    },
                    onResetCustomOrder = {
                        viewModel.resetCollectionOrder(detail.key)
                        Toast.makeText(context, "Restored default order", Toast.LENGTH_SHORT).show()
                    },
                    onDeleteTrack = requestDeleteTrack,
                    onRenameTrack = requestRenameTrack
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .animatedStatusBarsPadding()
                        .landscapeSafeHorizontalPadding()
                ) {
                    // Header with Obsidian typography + Lotus action icons
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = if (initialTab == LocalTab.FOLDERS) "Folders" else "Music",
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 30.sp,
                                    letterSpacing = (-0.5).sp
                                ),
                                color = MaterialTheme.obsidian.textPrimary
                            )
                            if (uiState.hasPermission && uiState.tracks.isNotEmpty()) {
                                val summary = when (selectedTab) {
                                    LocalTab.TRACKS -> "${uiState.tracks.size} tracks"
                                    LocalTab.FOLDERS -> "${uiState.folders.size} folders"
                                    LocalTab.ALBUMS -> "${uiState.albums.size} albums"
                                    LocalTab.ARTISTS -> "${uiState.artists.size} artists"
                                    LocalTab.GENRES -> "${uiState.genres.size} genres"
                                    LocalTab.PLAYLISTS -> "${uiState.playlists.size} playlists"
                                }
                                Text(
                                    text = "$summary • On device",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                    color = MaterialTheme.obsidian.textSecondary
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (selectedTab != LocalTab.TRACKS && selectedTab != LocalTab.PLAYLISTS) {
                                IconButton(
                                    onClick = {
                                        selectionFeedback()
                                        viewModel.toggleGridMode()
                                    },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.obsidian.bgSurfaceElevated)
                                ) {
                                    Icon(
                                        imageVector = if (uiState.gridMode) {
                                            Icons.AutoMirrored.Rounded.ViewList
                                        } else Icons.Rounded.GridView,
                                        contentDescription = "Toggle grid/list",
                                        tint = MaterialTheme.obsidian.textPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            if (selectedTab != LocalTab.PLAYLISTS) {
                                LocalSortMenuButton(
                                    isTrackMode = selectedTab == LocalTab.TRACKS,
                                    trackSort = uiState.trackSort,
                                    collectionSort = uiState.collectionSort,
                                    sortOrder = uiState.sortOrder,
                                    ignoreShortTracks = uiState.ignoreShortTracks,
                                    onTrackSortSelect = viewModel::setTrackSort,
                                    onCollectionSortSelect = viewModel::setCollectionSort,
                                    onToggleOrder = viewModel::toggleSortOrder,
                                    onToggleIgnoreShort = viewModel::toggleIgnoreShortTracks
                                )
                            }

                            IconButton(
                                onClick = {
                                    selectionFeedback()
                                    viewModel.refresh()
                                    Toast.makeText(context, "Rescanning local music...", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.obsidian.bgSurfaceElevated)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Rescan",
                                    tint = MaterialTheme.obsidian.textPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = onNavigateToSettings,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.obsidian.bgSurfaceElevated)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Settings",
                                    tint = MaterialTheme.obsidian.textPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // Lotus-style category tabs (hidden on dedicated Folders tab for maximum clarity)
                    if (initialTab != LocalTab.FOLDERS) {
                        val tabs = remember {
                            listOf(
                                LocalTab.TRACKS,
                                LocalTab.FOLDERS,
                                LocalTab.ALBUMS,
                                LocalTab.ARTISTS,
                                LocalTab.GENRES,
                                LocalTab.PLAYLISTS
                            )
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(tabs, key = { it.name }) { tab ->
                                val isSelected = tab == selectedTab
                                val bgColor by animateColorAsState(
                                    targetValue = if (isSelected) {
                                        MaterialTheme.obsidian.accentPrimary
                                    } else MaterialTheme.obsidian.bgSurfaceElevated,
                                    animationSpec = tween(200),
                                    label = "tab_bg"
                                )
                                val fgColor by animateColorAsState(
                                    targetValue = if (isSelected) {
                                        MaterialTheme.obsidian.bgCanvas
                                    } else MaterialTheme.obsidian.textPrimary,
                                    animationSpec = tween(200),
                                    label = "tab_fg"
                                )
                                Box(
                                    modifier = Modifier
                                        .pressableScale(0.95f, hapticsEnabled = false)
                                        .clip(CircleShape)
                                        .background(bgColor)
                                        .clickable {
                                            selectionFeedback()
                                            selectedTab = tab
                                        }
                                        .padding(horizontal = 16.dp, vertical = 9.dp)
                                ) {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = fgColor,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    // Body content
                    when {
                        !uiState.hasPermission -> {
                            LocalPermissionCard(onRequestPermission = requestAudioPermission)
                        }
                        uiState.isLoading -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = MaterialTheme.obsidian.accentPrimary)
                            }
                        }
                        else -> {
                            AnimatedContent(
                                targetState = Triple(selectedTab, uiState.gridMode, uiState.trackSort to uiState.sortOrder),
                                transitionSpec = {
                                    (fadeIn(tween(200)) + scaleIn(initialScale = 0.985f, animationSpec = tween(200))) togetherWith
                                        fadeOut(tween(150))
                                },
                                label = "local_tab_content",
                                modifier = Modifier.weight(1f)
                            ) { (tab, gridMode, _) ->
                                when (tab) {
                                    LocalTab.TRACKS -> {
                                        val sorted = remember(uiState.tracks, uiState.trackSort, uiState.sortOrder) {
                                            uiState.tracks.sortedTracks(uiState.trackSort, uiState.sortOrder)
                                        }
                                        LocalTracksListContent(
                                            tracks = sorted,
                                            currentMediaId = uiState.currentMediaId,
                                            isPlaying = uiState.isPlaying,
                                            bottomClearance = bottomClearance,
                                            showQuickActions = sorted.isNotEmpty(),
                                            onShuffleAll = { viewModel.shuffleTracks(sorted, "all_tracks") },
                                            onPlayAll = {
                                                if (sorted.isNotEmpty()) {
                                                    viewModel.playTrackFromList(sorted.first(), sorted, "all_tracks")
                                                }
                                            },
                                            onTrackClick = { viewModel.playTrackFromList(it, sorted, "all_tracks") },
                                            onPlayNext = {
                                                viewModel.playNext(it)
                                                Toast.makeText(context, "Playing next: ${it.title}", Toast.LENGTH_SHORT).show()
                                            },
                                            onAddToQueue = {
                                                viewModel.addToQueue(it)
                                                Toast.makeText(context, "Added to queue", Toast.LENGTH_SHORT).show()
                                            },
                                            onAddToPlaylist = { viewModel.showAddToPlaylist(it) },
                                            onTrackInfo = { viewModel.showTrackInfo(it) },
                                            onGoToAlbum = { track ->
                                                uiState.albums.firstOrNull { it.name == track.album }?.let {
                                                    activeCollectionKey = it.key
                                                }
                                            },
                                            onGoToArtist = { track ->
                                                uiState.artists.firstOrNull { it.name == track.artist }?.let {
                                                    activeCollectionKey = it.key
                                                }
                                            },
                                            onDeleteTrack = requestDeleteTrack,
                                            onRenameTrack = requestRenameTrack
                                        )
                                    }

                                    LocalTab.FOLDERS -> {
                                        val sorted = remember(uiState.folders, uiState.collectionSort, uiState.sortOrder) {
                                            uiState.folders.sortedCollections(uiState.collectionSort, uiState.sortOrder)
                                        }
                                        LocalCollectionsContent(
                                            collections = sorted,
                                            gridMode = gridMode,
                                            emptyMessage = "No audio folders found on this device",
                                            bottomClearance = bottomClearance,
                                            onCollectionClick = { activeCollectionKey = it.key }
                                        )
                                    }

                                    LocalTab.ALBUMS -> {
                                        val sorted = remember(uiState.albums, uiState.collectionSort, uiState.sortOrder) {
                                            uiState.albums.sortedCollections(uiState.collectionSort, uiState.sortOrder)
                                        }
                                        LocalCollectionsContent(
                                            collections = sorted,
                                            gridMode = gridMode,
                                            emptyMessage = "No albums found",
                                            bottomClearance = bottomClearance,
                                            onCollectionClick = { activeCollectionKey = it.key }
                                        )
                                    }

                                    LocalTab.ARTISTS -> {
                                        val sorted = remember(uiState.artists, uiState.collectionSort, uiState.sortOrder) {
                                            uiState.artists.sortedCollections(uiState.collectionSort, uiState.sortOrder)
                                        }
                                        LocalCollectionsContent(
                                            collections = sorted,
                                            gridMode = gridMode,
                                            emptyMessage = "No artists found",
                                            bottomClearance = bottomClearance,
                                            onCollectionClick = { activeCollectionKey = it.key }
                                        )
                                    }

                                    LocalTab.GENRES -> {
                                        val sorted = remember(uiState.genres, uiState.collectionSort, uiState.sortOrder) {
                                            uiState.genres.sortedCollections(uiState.collectionSort, uiState.sortOrder)
                                        }
                                        LocalCollectionsContent(
                                            collections = sorted,
                                            gridMode = gridMode,
                                            emptyMessage = "No genres found",
                                            bottomClearance = bottomClearance,
                                            onCollectionClick = { activeCollectionKey = it.key }
                                        )
                                    }

                                    LocalTab.PLAYLISTS -> {
                                        LocalPlaylistsTabContent(
                                            playlists = uiState.playlists,
                                            bottomClearance = bottomClearance,
                                            onLikedSongsClick = onNavigateToLikedSongs,
                                            onPlaylistClick = onNavigateToPlaylist,
                                            onCreatePlaylist = { name ->
                                                viewModel.createPlaylist(name) { msg ->
                                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Track info bottom sheet (Lotus-style with fixed HH:MM:SS duration!)
    uiState.selectedTrackForInfo?.let { track ->
        LocalTrackInfoSheet(
            track = track,
            onDismiss = { viewModel.showTrackInfo(null) }
        )
    }

    // Add to playlist bottom sheet
    uiState.selectedTrackForPlaylist?.let { track ->
        LocalAddToPlaylistSheet(
            track = track,
            playlists = uiState.playlists,
            onAddToPlaylist = { playlist ->
                viewModel.addTrackToPlaylist(playlist, track) { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onCreatePlaylist = { name ->
                viewModel.createPlaylist(name, track) { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { viewModel.showAddToPlaylist(null) }
        )
    }
}

@Composable
private fun LocalTracksListContent(
    tracks: List<LocalTrack>,
    currentMediaId: String?,
    isPlaying: Boolean,
    bottomClearance: androidx.compose.ui.unit.Dp,
    showQuickActions: Boolean,
    onShuffleAll: () -> Unit,
    onPlayAll: () -> Unit,
    onTrackClick: (LocalTrack) -> Unit,
    onPlayNext: (LocalTrack) -> Unit,
    onAddToQueue: (LocalTrack) -> Unit,
    onAddToPlaylist: (LocalTrack) -> Unit,
    onTrackInfo: (LocalTrack) -> Unit,
    onGoToAlbum: (LocalTrack) -> Unit,
    onGoToArtist: (LocalTrack) -> Unit,
    onDeleteTrack: (LocalTrack) -> Unit,
    onRenameTrack: (LocalTrack) -> Unit
) {
    val listState = rememberLazyListState()
    val overscroll = rememberElasticListOverscroll(listState)

    if (tracks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.obsidian.textSecondary.copy(alpha = 0.5f),
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "No local songs found",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.obsidian.textSecondary
                )
            }
        }
        return
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = 4.dp,
            bottom = bottomClearance + 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (showQuickActions) {
            item(key = "quick_play_row") {
                Row(
                    modifier = Modifier
                        .elasticListOverscrollItem(overscroll, "quick_play_row")
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onPlayAll,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.obsidian.accentPrimary,
                            contentColor = MaterialTheme.obsidian.bgCanvas
                        ),
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Play all", fontWeight = FontWeight.SemiBold)
                    }
                    FilledTonalButton(
                        onClick = onShuffleAll,
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.obsidian.bgSurfaceElevated,
                            contentColor = MaterialTheme.obsidian.textPrimary
                        ),
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Shuffle", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        items(items = tracks, key = { it.id }) { track ->
            val isCurrent = currentMediaId == track.contentUri.toString()
            LotusTrackRow(
                track = track,
                isCurrent = isCurrent,
                isPlaying = isPlaying,
                onClick = { onTrackClick(track) },
                onPlayNext = { onPlayNext(track) },
                onAddToQueue = { onAddToQueue(track) },
                onAddToPlaylist = { onAddToPlaylist(track) },
                onTrackInfo = { onTrackInfo(track) },
                onGoToAlbum = { onGoToAlbum(track) },
                onGoToArtist = { onGoToArtist(track) },
                onRenameFile = { onRenameTrack(track) },
                onDeleteFromDevice = { onDeleteTrack(track) },
                modifier = Modifier
                    .elasticListOverscrollItem(overscroll, track.id)
                    .animateItem()
            )
        }
    }
}

@Composable
private fun LocalCollectionsContent(
    collections: List<LocalCollection>,
    gridMode: Boolean,
    emptyMessage: String,
    bottomClearance: androidx.compose.ui.unit.Dp,
    onCollectionClick: (LocalCollection) -> Unit
) {
    if (collections.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = emptyMessage,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.obsidian.textSecondary
            )
        }
        return
    }

    if (gridMode) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 152.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = bottomClearance + 24.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(items = collections, key = { it.key }) { col ->
                LotusCollectionCard(
                    collection = col,
                    onClick = { onCollectionClick(col) },
                    modifier = Modifier.animateItem()
                )
            }
        }
    } else {
        val listState = rememberLazyListState()
        val overscroll = rememberElasticListOverscroll(listState)
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = 4.dp,
                bottom = bottomClearance + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(items = collections, key = { it.key }) { col ->
                LotusCollectionRow(
                    collection = col,
                    onClick = { onCollectionClick(col) },
                    modifier = Modifier
                        .elasticListOverscrollItem(overscroll, col.key)
                        .animateItem()
                )
            }
        }
    }
}

@Composable
private fun LocalCollectionDetailView(
    collection: LocalCollection,
    uiState: LocalMusicUiState,
    bottomClearance: androidx.compose.ui.unit.Dp,
    onBack: () -> Unit,
    onPlayAll: (List<LocalTrack>) -> Unit,
    onShuffleAll: (List<LocalTrack>) -> Unit,
    onTrackClick: (LocalTrack, List<LocalTrack>) -> Unit,
    onPlayNext: (LocalTrack) -> Unit,
    onAddToQueue: (LocalTrack) -> Unit,
    onAddToPlaylist: (LocalTrack) -> Unit,
    onTrackInfo: (LocalTrack) -> Unit,
    onGoToAlbum: (LocalTrack) -> Unit,
    onGoToArtist: (LocalTrack) -> Unit,
    onSortSelect: (LocalTrackSort) -> Unit,
    onToggleOrder: () -> Unit,
    onToggleIgnoreShort: () -> Unit,
    onSaveCustomOrder: (List<LocalTrack>) -> Unit,
    onResetCustomOrder: () -> Unit,
    onDeleteTrack: (LocalTrack) -> Unit,
    onRenameTrack: (LocalTrack) -> Unit
) {
    val savedOrder = uiState.customOrders[collection.key]
    val hasCustomOrder = !savedOrder.isNullOrEmpty()
    val baseTracks = remember(collection.tracks, uiState.trackSort, uiState.sortOrder, savedOrder) {
        if (!savedOrder.isNullOrEmpty()) {
            val byId = collection.tracks.associateBy { it.id }
            val ordered = savedOrder.mapNotNull { byId[it] }
            val orderedIds = ordered.mapTo(HashSet()) { it.id }
            val remaining = collection.tracks
                .filter { it.id !in orderedIds }
                .sortedTracks(uiState.trackSort, uiState.sortOrder)
            ordered + remaining
        } else {
            collection.tracks.sortedTracks(uiState.trackSort, uiState.sortOrder)
        }
    }

    // Smooth magnetic drag state: neighbors spring aside live, list commits + clicks ONCE on drop!
    val orderedTracks = remember(collection.key) { mutableStateListOf<LocalTrack>() }
    var draggingTrackId by remember { mutableStateOf<Long?>(null) }
    var dragStartIndex by remember { mutableIntStateOf(-1) }
    var dragTargetIndex by remember { mutableIntStateOf(-1) }
    var draggedItemStepPx by remember { mutableFloatStateOf(0f) }
    var draggingOffsetY by remember { mutableFloatStateOf(0f) }
    var listLayoutCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var dragStartFingerY by remember { mutableFloatStateOf(0f) }
    var dragStartItemOffset by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(baseTracks, draggingTrackId) {
        if (draggingTrackId == null) {
            orderedTracks.clear()
            orderedTracks.addAll(baseTracks)
        }
    }

    val listState = rememberLazyListState()
    val overscroll = rememberElasticListOverscroll(listState, headerCount = 1)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.obsidian.bgCanvas)
            .animatedStatusBarsPadding()
            .landscapeSafeHorizontalPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.obsidian.bgSurfaceElevated)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.obsidian.textPrimary
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = collection.name,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.obsidian.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = if (hasCustomOrder) {
                    "${collection.kind.label} • ${collection.trackCount} tracks • Custom order"
                } else {
                    "${collection.kind.label} • ${collection.trackCount} ${if (collection.trackCount == 1) "track" else "tracks"}"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.obsidian.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (hasCustomOrder) {
                Spacer(modifier = Modifier.width(6.dp))
                IconButton(
                    onClick = onResetCustomOrder,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.obsidian.bgSurfaceElevated)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = "Reset order",
                        tint = MaterialTheme.obsidian.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            LocalSortMenuButton(
                isTrackMode = true,
                trackSort = uiState.trackSort,
                collectionSort = uiState.collectionSort,
                sortOrder = uiState.sortOrder,
                ignoreShortTracks = uiState.ignoreShortTracks,
                onTrackSortSelect = onSortSelect,
                onCollectionSortSelect = {},
                onToggleOrder = onToggleOrder,
                onToggleIgnoreShort = onToggleIgnoreShort
            )
        }

        LazyColumn(
            state = listState,
            userScrollEnabled = draggingTrackId == null,
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                bottom = bottomClearance + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { listLayoutCoords = it }
        ) {
            item(key = "detail_hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (collection.singleArtPreview || collection.previewArtUris.size <= 1) {
                        LocalCoverArt(
                            uri = collection.previewArtUris.firstOrNull(),
                            contentDescription = collection.name,
                            modifier = Modifier
                                .size(172.dp)
                                .clip(RoundedCornerShape(22.dp))
                        )
                    } else {
                        LotusFourArtsPreview(
                            uris = collection.previewArtUris,
                            containerShape = RoundedCornerShape(22.dp),
                            artShape = RoundedCornerShape(12.dp),
                            spaceBetween = 6.dp,
                            modifier = Modifier.size(172.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onPlayAll(orderedTracks.toList()) },
                            enabled = orderedTracks.isNotEmpty(),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.obsidian.accentPrimary,
                                contentColor = MaterialTheme.obsidian.bgCanvas
                            ),
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Play", fontWeight = FontWeight.SemiBold)
                        }
                        FilledTonalButton(
                            onClick = { onShuffleAll(orderedTracks.toList()) },
                            enabled = orderedTracks.isNotEmpty(),
                            shape = CircleShape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.obsidian.bgSurfaceElevated,
                                contentColor = MaterialTheme.obsidian.textPrimary
                            ),
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Shuffle", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (orderedTracks.size > 1) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Drag handles to reorder songs",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.obsidian.textSecondary.copy(alpha = 0.72f)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }

            items(items = orderedTracks, key = { it.id }) { track ->
                val itemIndex = orderedTracks.indexOf(track)
                val isCurrent = uiState.currentMediaId == track.contentUri.toString()
                val isDragging = draggingTrackId == track.id
                val isAnyDragging = draggingTrackId != null

                // Neighbors smoothly part aside with spring physics while you glide — NO snapping mid-drag!
                val targetDisplacement = when {
                    !isAnyDragging || isDragging || dragStartIndex < 0 || dragTargetIndex < 0 -> 0f
                    dragStartIndex < dragTargetIndex && itemIndex in (dragStartIndex + 1)..dragTargetIndex -> -draggedItemStepPx
                    dragStartIndex > dragTargetIndex && itemIndex in dragTargetIndex until dragStartIndex -> draggedItemStepPx
                    else -> 0f
                }
                val animatedDisplacement by animateFloatAsState(
                    targetValue = targetDisplacement,
                    animationSpec = spring(
                        dampingRatio = 0.84f,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "neighbor_slide"
                )

                LotusTrackRow(
                    track = track,
                    isCurrent = isCurrent,
                    isPlaying = uiState.isPlaying,
                    isDragging = isDragging,
                    onClick = { onTrackClick(track, orderedTracks.toList()) },
                    onPlayNext = { onPlayNext(track) },
                    onAddToQueue = { onAddToQueue(track) },
                    onAddToPlaylist = { onAddToPlaylist(track) },
                    onTrackInfo = { onTrackInfo(track) },
                    onGoToAlbum = { onGoToAlbum(track) },
                    onGoToArtist = { onGoToArtist(track) },
                    onRenameFile = { onRenameTrack(track) },
                    onDeleteFromDevice = { onDeleteTrack(track) },
                    dragHandle = if (orderedTracks.size > 1) {
                        {
                            var handleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                            Box(
                                modifier = Modifier
                                    .width(48.dp)
                                    .height(52.dp)
                                    .onGloballyPositioned { handleCoords = it }
                                    .pointerInput(track.id) {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            val lCoordsStart = listLayoutCoords
                                            val hCoordsStart = handleCoords
                                            val startItemInfo = listState.layoutInfo.visibleItemsInfo
                                                .firstOrNull { it.key == track.id }
                                            val startIdx = orderedTracks.indexOfFirst { it.id == track.id }
                                            if (lCoordsStart == null || hCoordsStart == null ||
                                                !lCoordsStart.isAttached || !hCoordsStart.isAttached ||
                                                startItemInfo == null || startIdx < 0
                                            ) {
                                                return@awaitEachGesture
                                            }

                                            down.consume()
                                            dragStartFingerY = lCoordsStart.localPositionOf(hCoordsStart, down.position).y
                                            dragStartItemOffset = startItemInfo.offset.toFloat()
                                            draggedItemStepPx = (startItemInfo.size + 2).toFloat()
                                            dragStartIndex = startIdx
                                            dragTargetIndex = startIdx
                                            draggingOffsetY = 0f
                                            draggingTrackId = track.id

                                            try {
                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    val change = event.changes.firstOrNull { it.id == down.id }
                                                        ?: break
                                                    if (!change.pressed) break
                                                    change.consume()

                                                    val lCoords = listLayoutCoords ?: continue
                                                    val hCoords = handleCoords ?: continue
                                                    if (!lCoords.isAttached || !hCoords.isAttached) continue

                                                    val currentFingerY = lCoords.localPositionOf(hCoords, change.position).y
                                                    val deltaY = currentFingerY - dragStartFingerY
                                                    draggingOffsetY = deltaY

                                                    // Calculate destination slot smoothly WITHOUT mutating list mid-drag
                                                    val steps = kotlin.math.round(deltaY / draggedItemStepPx.coerceAtLeast(1f)).toInt()
                                                    val nextTarget = (dragStartIndex + steps)
                                                        .coerceIn(0, orderedTracks.lastIndex)
                                                    dragTargetIndex = nextTarget

                                                    // Gentle auto-scroll near viewport top/bottom
                                                    val visibleItems = listState.layoutInfo.visibleItemsInfo
                                                    val itemInfo = visibleItems.firstOrNull { it.key == track.id }
                                                    if (itemInfo != null) {
                                                        val vpStart = listState.layoutInfo.viewportStartOffset
                                                        val vpEnd = listState.layoutInfo.viewportEndOffset
                                                        val desiredTop = dragStartItemOffset + deltaY
                                                        val draggedBottom = desiredTop + itemInfo.size
                                                        val edgeThreshold = 130f
                                                        if (desiredTop < vpStart + edgeThreshold) {
                                                            scope.launch {
                                                                val scrolled = listState.scrollBy(-14f)
                                                                dragStartItemOffset -= scrolled
                                                                dragStartFingerY -= scrolled
                                                            }
                                                        } else if (draggedBottom > vpEnd - edgeThreshold) {
                                                            scope.launch {
                                                                val scrolled = listState.scrollBy(14f)
                                                                dragStartItemOffset -= scrolled
                                                                dragStartFingerY -= scrolled
                                                            }
                                                        }
                                                    }
                                                }
                                            } finally {
                                                val from = dragStartIndex
                                                val to = dragTargetIndex
                                                draggingTrackId = null
                                                draggingOffsetY = 0f
                                                dragStartIndex = -1
                                                dragTargetIndex = -1
                                                if (from >= 0 && to >= 0 && from != to &&
                                                    from < orderedTracks.size && to < orderedTracks.size
                                                ) {
                                                    val moved = orderedTracks.removeAt(from)
                                                    orderedTracks.add(to, moved)
                                                    // Single crisp click ONLY when you drop the song into place!
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onSaveCustomOrder(orderedTracks.toList())
                                                }
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DragHandle,
                                    contentDescription = "Drag to reorder",
                                    tint = if (isDragging) {
                                        MaterialTheme.obsidian.accentPrimary
                                    } else {
                                        MaterialTheme.obsidian.textSecondary.copy(alpha = 0.85f)
                                    },
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    } else null,
                    modifier = Modifier
                        .zIndex(if (isDragging) 10f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragging) draggingOffsetY else animatedDisplacement
                            val s = if (isDragging) 1.03f else 1f
                            scaleX = s
                            scaleY = s
                            shadowElevation = if (isDragging) 20f else 0f
                            shape = RoundedCornerShape(16.dp)
                            clip = false
                        }
                        .elasticListOverscrollItem(overscroll, track.id)
                )
            }
        }
    }
}

@Composable
private fun LocalPlaylistsTabContent(
    playlists: List<com.varun.obsidian.core.data.local.PlaylistEntity>,
    bottomClearance: androidx.compose.ui.unit.Dp,
    onLikedSongsClick: () -> Unit,
    onPlaylistClick: (Long) -> Unit,
    onCreatePlaylist: (String) -> Unit
) {
    var newName by remember { mutableStateOf("") }
    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 8.dp,
            bottom = bottomClearance + 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "create_playlist_bar") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("Create new playlist") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(10.dp))
                IconButton(
                    onClick = {
                        if (newName.isNotBlank()) {
                            onCreatePlaylist(newName)
                            newName = ""
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.obsidian.accentPrimary)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Create playlist",
                        tint = MaterialTheme.obsidian.bgCanvas
                    )
                }
            }
        }

        items(items = playlists, key = { it.id }) { playlist ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressableScale(0.985f, hapticsEnabled = false)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.obsidian.bgSurfaceElevated)
                    .tapHapticClickable {
                        if (playlist.isLikedSongs) onLikedSongsClick()
                        else onPlaylistClick(playlist.id)
                    }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (playlist.isLikedSongs) Color(0xFFE53935).copy(alpha = 0.16f)
                            else MaterialTheme.obsidian.bgCanvas
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (playlist.isLikedSongs) {
                            Icons.Rounded.Favorite
                        } else Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = null,
                        tint = if (playlist.isLikedSongs) Color(0xFFE53935)
                        else MaterialTheme.obsidian.textPrimary
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.obsidian.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${playlist.trackCount} ${if (playlist.trackCount == 1) "track" else "tracks"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.obsidian.textSecondary
                    )
                }
                LotusTrackCountBubble(count = playlist.trackCount)
            }
        }
    }
}

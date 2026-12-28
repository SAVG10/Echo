package com.varun.obsidian.features.local

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.varun.obsidian.core.utils.animatedStatusBarsPadding
import com.varun.obsidian.core.utils.landscapeSafeHorizontalPadding
import com.varun.obsidian.theme.LocalBottomChromeClearance
import com.varun.obsidian.theme.obsidian

@Composable
fun LocalSearchScreen(
    onOpenFoldersTab: () -> Unit = {},
    viewModel: LocalMusicViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.checkPermissionAndRefresh()
    }

    val matchingTracks = remember(uiState.tracks, query) {
        uiState.tracks.filterByQuery(query)
    }
    val matchingFolders = remember(uiState.folders, query) {
        if (query.isBlank()) emptyList() else uiState.folders.filterCollectionsByQuery(query)
    }
    val matchingAlbums = remember(uiState.albums, query) {
        if (query.isBlank()) emptyList() else uiState.albums.filterCollectionsByQuery(query)
    }
    val matchingArtists = remember(uiState.artists, query) {
        if (query.isBlank()) emptyList() else uiState.artists.filterCollectionsByQuery(query)
    }

    val bottomClearance = LocalBottomChromeClearance.current
    val requestDeleteTrack = rememberLocalTrackDeleter(onDeleted = viewModel::onTrackDeleted)
    val requestRenameTrack = rememberLocalTrackRenamer(
        onRenamed = viewModel::onTrackRenamed,
        suspendPlaybackIfCurrent = viewModel::suspendPlaybackForRename,
        restorePlaybackAfterWrite = viewModel::restorePlaybackAfterRename,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.obsidian.bgCanvas)
            .animatedStatusBarsPadding()
            .landscapeSafeHorizontalPadding()
    ) {
        Text(
            text = "Search",
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 30.sp,
                letterSpacing = (-0.5).sp
            ),
            color = MaterialTheme.obsidian.textPrimary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 10.dp)
        )

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = {
                Text(
                    text = "Search songs, folders, albums, artists...",
                    color = MaterialTheme.obsidian.textSecondary
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.obsidian.textSecondary
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear",
                            tint = MaterialTheme.obsidian.textSecondary
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.obsidian.bgSurfaceElevated,
                unfocusedContainerColor = MaterialTheme.obsidian.bgSurfaceElevated,
                focusedBorderColor = MaterialTheme.obsidian.accentPrimary.copy(alpha = 0.5f),
                unfocusedBorderColor = Color.Transparent,
                focusedTextColor = MaterialTheme.obsidian.textPrimary,
                unfocusedTextColor = MaterialTheme.obsidian.textPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        if (query.isBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = bottomClearance),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.obsidian.textSecondary.copy(alpha = 0.4f),
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Instant offline search",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.obsidian.textPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${uiState.tracks.size} local tracks • ${uiState.folders.size} folders",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.obsidian.textSecondary
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    bottom = bottomClearance + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (matchingTracks.isEmpty() && matchingFolders.isEmpty() && matchingAlbums.isEmpty() && matchingArtists.isEmpty()) {
                    item(key = "no_results") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No local matches for \"$query\"",
                                color = MaterialTheme.obsidian.textSecondary,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }

                if (matchingTracks.isNotEmpty()) {
                    item(key = "hdr_tracks") {
                        SearchSectionHeader("Tracks (${matchingTracks.size})")
                    }
                    items(items = matchingTracks, key = { "t_${it.id}" }) { track ->
                        LotusTrackRow(
                            track = track,
                            isCurrent = uiState.currentMediaId == track.contentUri.toString(),
                            isPlaying = uiState.isPlaying,
                            onClick = {
                                viewModel.playTrackFromList(track, matchingTracks, "search")
                            },
                            onPlayNext = {
                                viewModel.playNext(track)
                                Toast.makeText(context, "Playing next: ${track.title}", Toast.LENGTH_SHORT).show()
                            },
                            onAddToQueue = {
                                viewModel.addToQueue(track)
                                Toast.makeText(context, "Added to queue", Toast.LENGTH_SHORT).show()
                            },
                            onAddToPlaylist = { viewModel.showAddToPlaylist(track) },
                            onTrackInfo = { viewModel.showTrackInfo(track) },
                            onGoToAlbum = { onOpenFoldersTab() },
                            onGoToArtist = { onOpenFoldersTab() },
                            onRenameFile = { requestRenameTrack(track) },
                            onDeleteFromDevice = { requestDeleteTrack(track) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }

                if (matchingFolders.isNotEmpty()) {
                    item(key = "hdr_folders") {
                        SearchSectionHeader("Folders (${matchingFolders.size})")
                    }
                    items(items = matchingFolders, key = { "f_${it.key}" }) { folder ->
                        LotusCollectionRow(
                            collection = folder,
                            onClick = {
                                if (folder.tracks.isNotEmpty()) {
                                    viewModel.playTrackFromList(folder.tracks.first(), folder.tracks, folder.key)
                                }
                            },
                            modifier = Modifier.animateItem()
                        )
                    }
                }

                if (matchingAlbums.isNotEmpty()) {
                    item(key = "hdr_albums") {
                        SearchSectionHeader("Albums (${matchingAlbums.size})")
                    }
                    items(items = matchingAlbums, key = { "a_${it.key}" }) { album ->
                        LotusCollectionRow(
                            collection = album,
                            onClick = {
                                if (album.tracks.isNotEmpty()) {
                                    viewModel.playTrackFromList(album.tracks.first(), album.tracks, album.key)
                                }
                            },
                            modifier = Modifier.animateItem()
                        )
                    }
                }

                if (matchingArtists.isNotEmpty()) {
                    item(key = "hdr_artists") {
                        SearchSectionHeader("Artists (${matchingArtists.size})")
                    }
                    items(items = matchingArtists, key = { "ar_${it.key}" }) { artist ->
                        LotusCollectionRow(
                            collection = artist,
                            onClick = {
                                if (artist.tracks.isNotEmpty()) {
                                    viewModel.playTrackFromList(artist.tracks.first(), artist.tracks, artist.key)
                                }
                            },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }

    uiState.selectedTrackForInfo?.let { track ->
        LocalTrackInfoSheet(
            track = track,
            onDismiss = { viewModel.showTrackInfo(null) }
        )
    }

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
private fun SearchSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.2.sp
        ),
        color = MaterialTheme.obsidian.textSecondary,
        modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 6.dp)
    )
}

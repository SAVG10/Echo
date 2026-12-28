package com.varun.obsidian.features.local

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.varun.obsidian.core.components.pressableScale
import com.varun.obsidian.core.components.rememberSelectionFeedback
import com.varun.obsidian.core.components.tapHapticClickable
import com.varun.obsidian.core.data.local.PlaylistEntity
import com.varun.obsidian.core.utils.formatPlaybackDuration
import com.varun.obsidian.theme.ObsidianChrome
import com.varun.obsidian.theme.obsidian
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Lotus-style square cover art rendered with Obsidian's surface styling.
 * Always loads via Coil with our [com.varun.obsidian.core.artwork.LocalAudioArtworkFetcher],
 * so each track displays its OWN embedded cover art rather than MediaStore's shared album art.
 */
@Composable
fun LocalCoverArt(
    uri: Uri?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    showOverlayBars: Boolean = false
) {
    val context = LocalContext.current
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .background(MaterialTheme.obsidian.bgSurfaceElevated),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.obsidian.textSecondary.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxSize(0.42f)
        )

        if (uri != null && uri != Uri.EMPTY) {
            val request = remember(uri) {
                ImageRequest.Builder(context)
                    .data(uri)
                    .memoryCacheKey("local_art:$uri")
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (showOverlayBars) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                PlayingEqualizerBars(color = Color.White)
            }
        }
    }
}

@Composable
private fun PlayingEqualizerBars(color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "eq_bars")
    val b1 by transition.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse),
        label = "b1"
    )
    val b2 by transition.animateFloat(
        initialValue = 0.9f, targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(360, easing = LinearEasing), RepeatMode.Reverse),
        label = "b2"
    )
    val b3 by transition.animateFloat(
        initialValue = 0.4f, targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(480, easing = LinearEasing), RepeatMode.Reverse),
        label = "b3"
    )
    Row(
        modifier = modifier.height(18.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height((18f * b1).dp)
                .clip(CircleShape)
                .background(color)
        )
        Box(
            Modifier
                .width(3.dp)
                .height((18f * b2).dp)
                .clip(CircleShape)
                .background(color)
        )
        Box(
            Modifier
                .width(3.dp)
                .height((18f * b3).dp)
                .clip(CircleShape)
                .background(color)
        )
    }
}

/**
 * Lotus-style 2x2 four-art mosaic preview wrapped in Obsidian surface geometry.
 */
@Composable
fun LotusFourArtsPreview(
    uris: List<Uri>,
    modifier: Modifier = Modifier,
    containerShape: Shape = RoundedCornerShape(18.dp),
    artShape: Shape = RoundedCornerShape(10.dp),
    spaceBetween: Dp = 5.dp
) {
    Column(
        modifier = modifier
            .aspectRatio(1f)
            .clip(containerShape)
            .background(MaterialTheme.obsidian.bgSurfaceElevated)
            .padding(spaceBetween)
    ) {
        Row(modifier = Modifier.weight(1f)) {
            Box(modifier = Modifier.weight(1f)) {
                uris.getOrNull(0)?.let {
                    LocalCoverArt(uri = it, modifier = Modifier.fillMaxSize().clip(artShape))
                }
            }
            Spacer(modifier = Modifier.width(spaceBetween))
            Box(modifier = Modifier.weight(1f)) {
                uris.getOrNull(1)?.let {
                    LocalCoverArt(uri = it, modifier = Modifier.fillMaxSize().clip(artShape))
                }
            }
        }
        Spacer(modifier = Modifier.height(spaceBetween))
        Row(modifier = Modifier.weight(1f)) {
            Box(modifier = Modifier.weight(1f)) {
                uris.getOrNull(2)?.let {
                    LocalCoverArt(uri = it, modifier = Modifier.fillMaxSize().clip(artShape))
                }
            }
            Spacer(modifier = Modifier.width(spaceBetween))
            Box(modifier = Modifier.weight(1f)) {
                uris.getOrNull(3)?.let {
                    LocalCoverArt(uri = it, modifier = Modifier.fillMaxSize().clip(artShape))
                }
            }
        }
    }
}

/**
 * Lotus-style floating track count pill bubble styled in Obsidian glass/surface colors.
 */
@Composable
fun LotusTrackCountBubble(
    count: Int,
    modifier: Modifier = Modifier
) {
    val bg = ObsidianChrome.neutral(
        dark = Color(0xCC161618),
        light = Color(0xE6FFFFFF)
    )
    val fg = MaterialTheme.obsidian.textPrimary
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .border(
                width = 0.75.dp,
                color = fg.copy(alpha = 0.14f),
                shape = CircleShape
            )
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = count.toString(),
            color = fg,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1
        )
    }
}

/**
 * Lotus-style clean track row with Obsidian animations, marquee, active highlight, and action menu.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LotusTrackRow(
    track: LocalTrack,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onTrackInfo: () -> Unit,
    onGoToAlbum: () -> Unit,
    onGoToArtist: () -> Unit,
    onRenameFile: (() -> Unit)? = null,
    onDeleteFromDevice: (() -> Unit)? = null,
    isDragging: Boolean = false,
    dragHandle: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val selectionFeedback = rememberSelectionFeedback()
    val containerColor by animateColorAsState(
        targetValue = when {
            isDragging -> MaterialTheme.obsidian.bgSurfaceElevated
            isCurrent -> MaterialTheme.obsidian.bgSurfaceElevated
            else -> Color.Transparent
        },
        animationSpec = tween(180),
        label = "track_row_bg"
    )
    val titleColor by animateColorAsState(
        targetValue = if (isCurrent) MaterialTheme.obsidian.accentPrimary else MaterialTheme.obsidian.textPrimary,
        animationSpec = tween(220),
        label = "track_title_color"
    )
    var menuExpanded by remember { mutableStateOf(false) }

    val borderColor by animateColorAsState(
        targetValue = when {
            isDragging -> MaterialTheme.obsidian.accentPrimary.copy(alpha = 0.65f)
            isCurrent -> MaterialTheme.obsidian.accentPrimary.copy(alpha = 0.25f)
            else -> Color.Transparent
        },
        animationSpec = tween(160),
        label = "track_border_color"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(containerColor)
            .border(
                width = if (isDragging) 1.dp else 0.75.dp,
                color = borderColor,
                shape = RoundedCornerShape(16.dp)
            )
            .combinedClickable(
                onClick = {
                    selectionFeedback()
                    onClick()
                },
                onLongClick = {
                    selectionFeedback()
                    menuExpanded = true
                }
            )
            .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LocalCoverArt(
            uri = track.coverArtUri,
            contentDescription = track.title,
            showOverlayBars = isCurrent && isPlaying,
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(12.dp))
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 15.5.sp,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold
                ),
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (isCurrent) Modifier.basicMarquee() else Modifier
            )
            Spacer(modifier = Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                    color = MaterialTheme.obsidian.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (track.durationMs > 0L) {
                    Text(
                        text = " • ${formatPlaybackDuration(track.durationMs)}",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MaterialTheme.obsidian.textSecondary.copy(alpha = 0.72f),
                        maxLines = 1
                    )
                }
            }
        }

        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Track options",
                    tint = MaterialTheme.obsidian.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = MaterialTheme.obsidian.bgSurfaceElevated
            ) {
                DropdownMenuItem(
                    text = { Text("Play next", color = MaterialTheme.obsidian.textPrimary) },
                    leadingIcon = {
                        Icon(Icons.Rounded.QueuePlayNext, null, tint = MaterialTheme.obsidian.textPrimary)
                    },
                    onClick = {
                        menuExpanded = false
                        onPlayNext()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Add to queue", color = MaterialTheme.obsidian.textPrimary) },
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = MaterialTheme.obsidian.textPrimary)
                    },
                    onClick = {
                        menuExpanded = false
                        onAddToQueue()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Add to playlist", color = MaterialTheme.obsidian.textPrimary) },
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, tint = MaterialTheme.obsidian.textPrimary)
                    },
                    onClick = {
                        menuExpanded = false
                        onAddToPlaylist()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Track info", color = MaterialTheme.obsidian.textPrimary) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Info, null, tint = MaterialTheme.obsidian.textPrimary)
                    },
                    onClick = {
                        menuExpanded = false
                        onTrackInfo()
                    }
                )
                HorizontalDivider(color = MaterialTheme.obsidian.textSecondary.copy(alpha = 0.14f))
                DropdownMenuItem(
                    text = { Text("Go to album", color = MaterialTheme.obsidian.textPrimary) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Album, null, tint = MaterialTheme.obsidian.textPrimary)
                    },
                    onClick = {
                        menuExpanded = false
                        onGoToAlbum()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Go to artist", color = MaterialTheme.obsidian.textPrimary) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Person, null, tint = MaterialTheme.obsidian.textPrimary)
                    },
                    onClick = {
                        menuExpanded = false
                        onGoToArtist()
                    }
                )
                if (onRenameFile != null) {
                    DropdownMenuItem(
                        text = { Text("Rename file", color = MaterialTheme.obsidian.textPrimary) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Edit, null, tint = MaterialTheme.obsidian.textPrimary)
                        },
                        onClick = {
                            menuExpanded = false
                            onRenameFile()
                        }
                    )
                }
                if (onDeleteFromDevice != null) {
                    HorizontalDivider(color = MaterialTheme.obsidian.textSecondary.copy(alpha = 0.14f))
                    DropdownMenuItem(
                        text = { Text("Delete from device", color = Color(0xFFEF4444)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.DeleteOutline, null, tint = Color(0xFFEF4444))
                        },
                        onClick = {
                            menuExpanded = false
                            onDeleteFromDevice()
                        }
                    )
                }
            }
        }

        dragHandle?.invoke()
    }
}

/**
 * Lotus-style grid card for Folders, Albums, Artists, Genres with 2x2 cover preview & count bubble.
 */
@Composable
fun LotusCollectionCard(
    collection: LocalCollection,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .pressableScale(0.96f, hapticsEnabled = false)
            .clip(RoundedCornerShape(18.dp))
            .tapHapticClickable(onClick = onClick)
            .padding(bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (collection.singleArtPreview || collection.previewArtUris.size <= 1) {
                LocalCoverArt(
                    uri = collection.previewArtUris.firstOrNull(),
                    contentDescription = collection.name,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                )
            } else {
                LotusFourArtsPreview(
                    uris = collection.previewArtUris,
                    containerShape = RoundedCornerShape(18.dp),
                    artShape = RoundedCornerShape(10.dp),
                    spaceBetween = 5.dp,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            LotusTrackCountBubble(
                count = collection.trackCount,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = (-6).dp)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = collection.name,
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = MaterialTheme.obsidian.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        if (collection.subtitle.isNotBlank() && collection.kind != LocalCollectionKind.ARTIST) {
            Text(
                text = collection.subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = MaterialTheme.obsidian.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

/**
 * Lotus-style list row for Folders, Albums, Artists, Genres with 2x2 mosaic & count bubble.
 */
@Composable
fun LotusCollectionRow(
    collection: LocalCollection,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressableScale(0.985f, hapticsEnabled = false)
            .clip(RoundedCornerShape(16.dp))
            .tapHapticClickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (collection.singleArtPreview || collection.previewArtUris.size <= 1) {
            LocalCoverArt(
                uri = collection.previewArtUris.firstOrNull(),
                contentDescription = collection.name,
                modifier = Modifier
                    .size(58.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
        } else {
            LotusFourArtsPreview(
                uris = collection.previewArtUris,
                containerShape = RoundedCornerShape(12.dp),
                artShape = RoundedCornerShape(5.dp),
                spaceBetween = 2.dp,
                modifier = Modifier.size(58.dp)
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = collection.name,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.obsidian.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = collection.subtitle,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = MaterialTheme.obsidian.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        LotusTrackCountBubble(count = collection.trackCount)
    }
}

@Composable
fun LocalSortMenuButton(
    isTrackMode: Boolean,
    trackSort: LocalTrackSort,
    collectionSort: LocalCollectionSort,
    sortOrder: LocalSortOrder,
    ignoreShortTracks: Boolean,
    onTrackSortSelect: (LocalTrackSort) -> Unit,
    onCollectionSortSelect: (LocalCollectionSort) -> Unit,
    onToggleOrder: () -> Unit,
    onToggleIgnoreShort: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.obsidian.bgSurfaceElevated)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Sort,
                contentDescription = "Sort",
                tint = MaterialTheme.obsidian.textPrimary,
                modifier = Modifier.size(20.dp)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MaterialTheme.obsidian.bgSurfaceElevated
        ) {
            if (isTrackMode) {
                LocalTrackSort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = option.label,
                                color = if (option == trackSort) {
                                    MaterialTheme.obsidian.accentPrimary
                                } else MaterialTheme.obsidian.textPrimary,
                                fontWeight = if (option == trackSort) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        trailingIcon = {
                            if (option == trackSort) {
                                Icon(
                                    imageVector = if (sortOrder == LocalSortOrder.ASC) {
                                        Icons.Rounded.ArrowUpward
                                    } else Icons.Rounded.ArrowDownward,
                                    contentDescription = null,
                                    tint = MaterialTheme.obsidian.accentPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        onClick = {
                            if (option == trackSort) onToggleOrder() else onTrackSortSelect(option)
                            expanded = false
                        }
                    )
                }
            } else {
                LocalCollectionSort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = option.label,
                                color = if (option == collectionSort) {
                                    MaterialTheme.obsidian.accentPrimary
                                } else MaterialTheme.obsidian.textPrimary,
                                fontWeight = if (option == collectionSort) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        trailingIcon = {
                            if (option == collectionSort) {
                                Icon(
                                    imageVector = if (sortOrder == LocalSortOrder.ASC) {
                                        Icons.Rounded.ArrowUpward
                                    } else Icons.Rounded.ArrowDownward,
                                    contentDescription = null,
                                    tint = MaterialTheme.obsidian.accentPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        onClick = {
                            if (option == collectionSort) onToggleOrder() else onCollectionSortSelect(option)
                            expanded = false
                        }
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.obsidian.textSecondary.copy(alpha = 0.14f))
            DropdownMenuItem(
                text = {
                    Text(
                        text = "Ignore tracks under 30s",
                        color = MaterialTheme.obsidian.textPrimary
                    )
                },
                trailingIcon = {
                    if (ignoreShortTracks) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.obsidian.accentPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                },
                onClick = {
                    onToggleIgnoreShort()
                    expanded = false
                }
            )
        }
    }
}

@Composable
fun LocalPermissionCard(
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.obsidian.bgSurfaceElevated)
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.obsidian.accentPrimary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = MaterialTheme.obsidian.accentPrimary,
                modifier = Modifier.size(32.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Allow access to your music",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.obsidian.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Grant audio permission so Echo can scan your local tracks and folders completely offline.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.obsidian.textSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onRequestPermission,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.obsidian.accentPrimary,
                contentColor = MaterialTheme.obsidian.bgCanvas
            )
        ) {
            Text(
                text = "Grant permission",
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
}

/**
 * Lotus-style Track Info Sheet styled in Obsidian's modal design language.
 * Properly formats tracks >= 60 minutes as `HH:MM:SS` via [formatPlaybackDuration].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalTrackInfoSheet(
    track: LocalTrack,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.obsidian.bgSurface,
        contentColor = MaterialTheme.obsidian.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                LocalCoverArt(
                    uri = track.coverArtUri,
                    contentDescription = track.title,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(16.dp))
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.obsidian.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.obsidian.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            val sizeMb = ((track.sizeBytes / 1024f / 1024f) * 100f).roundToInt() / 100f
            val dateFormatted = remember(track.dateModifiedSec) {
                if (track.dateModifiedSec > 0L) {
                    SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
                        .format(Date(track.dateModifiedSec * 1000L))
                } else "Unknown"
            }

            InfoRow("Album", track.album)
            track.albumArtist?.let { InfoRow("Album artist", it) }
            track.genre?.let { InfoRow("Genre", it) }
            track.year?.let { InfoRow("Year", it) }
            track.trackNumber?.let { InfoRow("Track number", it.toString()) }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = MaterialTheme.obsidian.textSecondary.copy(alpha = 0.14f)
            )

            InfoRow("Duration", formatPlaybackDuration(track.durationMs))
            InfoRow("Format", track.format)
            InfoRow("Bitrate", track.bitrateKbps?.let { "$it kbps" } ?: "Unknown")
            InfoRow("Size", "$sizeMb MB")
            InfoRow("Modified", dateFormatted)
            InfoRow("Folder", track.folderName)
            if (track.filePath.isNotBlank()) {
                InfoRow("Path", track.filePath)
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.obsidian.textSecondary,
            modifier = Modifier.width(108.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.obsidian.textPrimary,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalAddToPlaylistSheet(
    track: LocalTrack,
    playlists: List<PlaylistEntity>,
    onAddToPlaylist: (PlaylistEntity) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var newName by remember { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.obsidian.bgSurface,
        contentColor = MaterialTheme.obsidian.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Add to playlist",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.obsidian.textPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.obsidian.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("New playlist name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(10.dp))
                IconButton(
                    onClick = {
                        if (newName.isNotBlank()) {
                            onCreatePlaylist(newName)
                            newName = ""
                            onDismiss()
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.obsidian.accentPrimary)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Create and add",
                        tint = MaterialTheme.obsidian.bgCanvas
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            playlists.forEach { playlist ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            onAddToPlaylist(playlist)
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = null,
                        tint = MaterialTheme.obsidian.textPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.obsidian.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${playlist.trackCount}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.obsidian.textSecondary
                    )
                }
            }
        }
    }
}

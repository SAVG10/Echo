package com.varun.obsidian.features.local

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.varun.obsidian.core.components.ObsidianSwitch
import com.varun.obsidian.core.components.rememberSelectionFeedback
import com.varun.obsidian.theme.ObsidianChrome
import com.varun.obsidian.theme.SectionHeadingFontFamily
import com.varun.obsidian.theme.obsidian

/**
 * Lotus-inspired Library & Filter settings rendered inside Obsidian's Settings design language.
 */
@Composable
fun LocalLibrarySettingsSection(
    viewModel: LocalMusicViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val selectionFeedback = rememberSelectionFeedback()
    val prefs = viewModel.preferences
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val isInclusive by prefs.isScanModeInclusive.collectAsStateWithLifecycle()
    val scanMusicFolder by prefs.scanMusicFolder.collectAsStateWithLifecycle()
    val includedFolders by prefs.includedFolders.collectAsStateWithLifecycle()
    val excludedFolders by prefs.excludedFolders.collectAsStateWithLifecycle()
    val ignoreShortTracks by prefs.ignoreShortTracks.collectAsStateWithLifecycle()
    val scanOnLaunch by prefs.scanOnAppLaunch.collectAsStateWithLifecycle()
    val loopFolderPlayback by prefs.loopFolderPlayback.collectAsStateWithLifecycle()
    val gridMode by prefs.gridMode.collectAsStateWithLifecycle()
    val defaultTab by prefs.defaultTab.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.scanAvailableFolders()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // ── SCAN & FILTER OPTIONS ──
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("SCAN & FILTER")

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(ObsidianChrome.background)
            ) {
                // Inclusive / Exclusive segmented control (from Lotus)
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.FilterList,
                            contentDescription = null,
                            tint = ObsidianChrome.ink,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Folder filter mode",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                color = ObsidianChrome.ink
                            )
                            Text(
                                text = if (isInclusive) {
                                    "Only scan selected folders"
                                } else {
                                    "Scan all folders except excluded ones"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianChrome.muted
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(MaterialTheme.obsidian.bgSurfaceElevated)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ModeChip(
                            label = "Exclusive",
                            icon = Icons.Rounded.Remove,
                            selected = !isInclusive,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isInclusive) {
                                selectionFeedback()
                                prefs.setScanModeInclusive(false)
                            }
                        }
                        ModeChip(
                            label = "Inclusive",
                            icon = Icons.Rounded.Add,
                            selected = isInclusive,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (!isInclusive) {
                                selectionFeedback()
                                prefs.setScanModeInclusive(true)
                            }
                        }
                    }
                }

                ItemDivider()

                SwitchSettingRow(
                    icon = Icons.Rounded.Timelapse,
                    title = "Ignore short tracks",
                    subtitle = "Skip audio files shorter than 30 seconds",
                    checked = ignoreShortTracks,
                    onCheckedChange = {
                        selectionFeedback()
                        prefs.setIgnoreShortTracks(it)
                    }
                )

                ItemDivider()

                SwitchSettingRow(
                    icon = Icons.Rounded.Autorenew,
                    title = "Refresh on app launch",
                    subtitle = "Automatically scan local audio on startup",
                    checked = scanOnLaunch,
                    onCheckedChange = {
                        selectionFeedback()
                        prefs.setScanOnAppLaunch(it)
                    }
                )

                ItemDivider()

                SwitchSettingRow(
                    icon = Icons.Rounded.Repeat,
                    title = "Loop folder playback",
                    subtitle = if (loopFolderPlayback) {
                        "Restart from the first song after the last song ends"
                    } else {
                        "Stop playback once all songs in the folder finish"
                    },
                    checked = loopFolderPlayback,
                    onCheckedChange = {
                        selectionFeedback()
                        prefs.setLoopFolderPlayback(it)
                    }
                )

                AnimatedContent(
                    targetState = isInclusive,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                    label = "inclusive_music_folder_toggle"
                ) { inclusive ->
                    if (inclusive) {
                        Column {
                            ItemDivider()
                            SwitchSettingRow(
                                icon = Icons.Rounded.LibraryMusic,
                                title = "Include Music folder",
                                subtitle = "Always include the standard /Music directory",
                                checked = scanMusicFolder,
                                onCheckedChange = {
                                    selectionFeedback()
                                    prefs.setScanMusicFolder(it)
                                }
                            )
                        }
                    }
                }
            }
        }

        // ── FOLDER INCLUDE / EXCLUDE LIST ──
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel(if (isInclusive) "INCLUDED FOLDERS" else "EXCLUDED FOLDERS")

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(ObsidianChrome.background)
            ) {
                val folders = uiState.allAvailableFolders
                if (folders.isEmpty()) {
                    Text(
                        text = if (uiState.hasPermission) {
                            "No folders with audio detected yet. Tap Rescan below."
                        } else {
                            "Grant audio permission from the Music screen to manage folders."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianChrome.muted,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    folders.forEachIndexed { index, path ->
                        val folderName = path.substringAfterLast('/').ifBlank { path }
                        val isMarked = if (isInclusive) path in includedFolders else path in excludedFolders
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectionFeedback()
                                    if (isInclusive) prefs.toggleIncludedFolder(path)
                                    else prefs.toggleExcludedFolder(path)
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = if (isMarked) MaterialTheme.obsidian.accentPrimary else ObsidianChrome.muted,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = folderName,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = ObsidianChrome.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = path,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                    color = ObsidianChrome.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isMarked) {
                                            if (isInclusive) MaterialTheme.obsidian.accentPrimary
                                            else Color(0xFFEF4444)
                                        } else Color.Transparent
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isMarked) Color.Transparent else ObsidianChrome.ink.copy(alpha = 0.25f),
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isMarked) {
                                    Icon(
                                        imageVector = if (isInclusive) Icons.Rounded.Check else Icons.Rounded.Remove,
                                        contentDescription = null,
                                        tint = if (isInclusive) MaterialTheme.obsidian.bgCanvas else Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                        if (index < folders.lastIndex) ItemDivider()
                    }
                }
            }

            Button(
                onClick = {
                    selectionFeedback()
                    viewModel.refresh()
                    Toast.makeText(context, "Rescanning local music...", Toast.LENGTH_SHORT).show()
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.obsidian.bgSurfaceElevated,
                    contentColor = ObsidianChrome.ink
                ),
                modifier = Modifier.fillMaxWidth().height(46.dp)
            ) {
                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Rescan library now", fontWeight = FontWeight.SemiBold)
            }
        }

        // ── DISPLAY & TABS (from Lotus) ──
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("DISPLAY & TABS")

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(ObsidianChrome.background)
            ) {
                SwitchSettingRow(
                    icon = Icons.Rounded.GridView,
                    title = "Grid view for folders & collections",
                    subtitle = "Show 2×2 cover cards instead of compact rows",
                    checked = gridMode,
                    onCheckedChange = {
                        selectionFeedback()
                        prefs.setGridMode(it)
                    }
                )

                ItemDivider()

                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Tab,
                            contentDescription = null,
                            tint = ObsidianChrome.ink,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Default Music tab",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                color = ObsidianChrome.ink
                            )
                            Text(
                                text = "Starting category when opening Music",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianChrome.muted
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    val rows = LocalTab.entries.chunked(3)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rows.forEach { rowTabs ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowTabs.forEach { tab ->
                                    val selected = tab == defaultTab
                                    val bg by animateColorAsState(
                                        targetValue = if (selected) {
                                            MaterialTheme.obsidian.accentPrimary
                                        } else MaterialTheme.obsidian.bgSurfaceElevated,
                                        animationSpec = tween(180),
                                        label = "default_tab_bg"
                                    )
                                    val fg by animateColorAsState(
                                        targetValue = if (selected) {
                                            MaterialTheme.obsidian.bgCanvas
                                        } else ObsidianChrome.ink,
                                        animationSpec = tween(180),
                                        label = "default_tab_fg"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(CircleShape)
                                            .background(bg)
                                            .clickable {
                                                selectionFeedback()
                                                prefs.setDefaultTab(tab)
                                            }
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = tab.label,
                                            color = fg,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            maxLines = 1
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
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(
            fontFamily = SectionHeadingFontFamily,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        ),
        color = ObsidianChrome.muted,
        modifier = Modifier.padding(start = 12.dp)
    )
}

@Composable
private fun ItemDivider() {
    HorizontalDivider(
        color = ObsidianChrome.ink.copy(alpha = 0.06f),
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

@Composable
private fun SwitchSettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ObsidianChrome.ink,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = ObsidianChrome.ink
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = ObsidianChrome.muted
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        ObsidianSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun ModeChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.obsidian.accentPrimary else Color.Transparent,
        animationSpec = tween(180),
        label = "mode_chip_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.obsidian.bgCanvas else ObsidianChrome.ink,
        animationSpec = tween(180),
        label = "mode_chip_fg"
    )
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            maxLines = 1
        )
    }
}

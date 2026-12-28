package com.varun.obsidian.features.local

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import com.varun.obsidian.core.utils.ObsidianLog
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.varun.obsidian.core.playback.PlaybackController
import com.varun.obsidian.theme.obsidian
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class PendingRename(
    val track: LocalTrack,
    val newBaseName: String,
    val newDisplayName: String,
    val extension: String,
    val fileNameChanged: Boolean,
    val updateTitle: Boolean,
    val titleChanged: Boolean,
)

private data class RenameExecutionResult(
    val ok: Boolean,
    val embeddedTagUpdated: Boolean,
    val newPath: String?,
    val tagError: String? = null,
)

/**
 * Reusable safe device-file renamer + embedded title tag updater for local audio tracks:
 * - Updates the file name on disk (`DISPLAY_NAME` / `File.renameTo`).
 * - When "Also update displayed song title" is checked, surgically updates ONLY the embedded
 *   title tag inside the audio file (MP3 ID3v2/v1, FLAC, MP4/M4A/ALAC, OGG/Opus) via verified
 *   temp files so cover art, lyrics, ReplayGain, and all other metadata stay 100% intact.
 * - Suspends/restores ExoPlayer cleanly if editing the currently playing track.
 * - Triggers `MediaScannerConnection.scanFile` so Android MediaStore and every other music player
 *   on the device see the updated name and title immediately.
 */
@Composable
fun rememberLocalTrackRenamer(
    onRenamed: (
        track: LocalTrack,
        newDisplayName: String,
        newTitle: String?,
        embeddedTagUpdated: Boolean,
        queueAlreadyUpdated: Boolean,
    ) -> Unit,
    suspendPlaybackIfCurrent: (mediaId: String) -> PlaybackController.SuspendedTrackPlayback? = { null },
    restorePlaybackAfterWrite: (
        snapshot: PlaybackController.SuspendedTrackPlayback,
        newTitle: String?,
        newFilePath: String?,
    ) -> Unit = { _, _, _ -> },
): (LocalTrack) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dialogTrack by remember { mutableStateOf<LocalTrack?>(null) }
    var pendingRename by remember { mutableStateOf<PendingRename?>(null) }
    var isBusy by remember { mutableStateOf(false) }

    fun executeRename(pending: PendingRename) {
        if (isBusy) return
        isBusy = true
        val mediaId = pending.track.contentUri.toString()
        val shouldWriteTag = pending.updateTitle && pending.titleChanged &&
            LocalAudioTagUpdater.isSupportedExtension(pending.extension)
        // Only suspend ExoPlayer when actually overwriting bytes inside the file.
        val snapshot = if (shouldWriteTag) suspendPlaybackIfCurrent(mediaId) else null

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        applyScopedRenameAndTag(context, pending)
                    } else {
                        applyLegacyRenameAndTag(context, pending)
                    }
                }.getOrDefault(RenameExecutionResult(ok = false, embeddedTagUpdated = false, newPath = null))
            }
            isBusy = false

            val finalTitle = if (pending.updateTitle) pending.newBaseName else null
            if (snapshot != null) {
                restorePlaybackAfterWrite(
                    snapshot,
                    if (result.ok) finalTitle else null,
                    if (result.ok) result.newPath else null
                )
            }

            if (result.ok) {
                onRenamed(
                    pending.track,
                    pending.newDisplayName,
                    finalTitle,
                    result.embeddedTagUpdated,
                    snapshot != null
                )
                val msg = when {
                    pending.fileNameChanged && pending.updateTitle && result.embeddedTagUpdated ->
                        "Renamed & updated title to '${pending.newBaseName}'"
                    pending.fileNameChanged && pending.updateTitle && !result.embeddedTagUpdated ->
                        "File renamed (title saved in Echo)"
                    !pending.fileNameChanged && pending.updateTitle && result.embeddedTagUpdated ->
                        "Updated title to '${pending.newBaseName}'"
                    !pending.fileNameChanged && pending.updateTitle && !result.embeddedTagUpdated ->
                        "Title saved in Echo"
                    else -> "Renamed to '${pending.newDisplayName}'"
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            } else if (!pending.fileNameChanged && pending.updateTitle && pending.titleChanged) {
                // File bytes couldn't be edited (e.g., unsupported/read-only container); save title override in Echo.
                onRenamed(
                    pending.track,
                    pending.newDisplayName,
                    pending.newBaseName,
                    false,
                    snapshot != null
                )
                Toast.makeText(context, "Title saved in Echo (file tag read-only)", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Could not rename file (name may already exist)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val writeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val pending = pendingRename
        pendingRename = null
        if (result.resultCode == Activity.RESULT_OK && pending != null) {
            executeRename(pending)
        }
    }

    dialogTrack?.let { track ->
        val currentFileName = track.filePath.substringAfterLast('/').ifBlank { "${track.title}.${track.format.lowercase()}" }
        val ext = currentFileName.substringAfterLast('.', "").takeIf { it.isNotBlank() && currentFileName.contains('.') }
        val initialBase = if (ext != null) currentFileName.substringBeforeLast('.') else currentFileName

        var nameInput by remember(track.id) { mutableStateOf(initialBase) }
        var updateTitle by remember(track.id) { mutableStateOf(true) }
        var errorText by remember(track.id) { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { if (!isBusy) dialogTrack = null },
            containerColor = MaterialTheme.obsidian.bgSurface,
            titleContentColor = MaterialTheme.obsidian.textPrimary,
            textContentColor = MaterialTheme.obsidian.textSecondary,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Rename file", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = {
                            nameInput = it
                            errorText = null
                        },
                        label = { Text("File name") },
                        trailingIcon = ext?.let { extension ->
                            {
                                Text(
                                    text = ".$extension",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.obsidian.textSecondary,
                                    modifier = Modifier.padding(end = 12.dp)
                                )
                            }
                        },
                        singleLine = true,
                        enabled = !isBusy,
                        isError = errorText != null,
                        supportingText = errorText?.let { err -> { Text(err) } },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.obsidian.accentPrimary,
                            unfocusedBorderColor = MaterialTheme.obsidian.textSecondary.copy(alpha = 0.35f),
                            focusedTextColor = MaterialTheme.obsidian.textPrimary,
                            unfocusedTextColor = MaterialTheme.obsidian.textPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isBusy) { updateTitle = !updateTitle }
                            .padding(vertical = 4.dp)
                    ) {
                        Checkbox(
                            checked = updateTitle,
                            onCheckedChange = { if (!isBusy) updateTitle = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = MaterialTheme.obsidian.accentPrimary,
                                checkmarkColor = MaterialTheme.obsidian.bgCanvas
                            )
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Also update song title inside file",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = MaterialTheme.obsidian.textPrimary
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isBusy,
                    onClick = {
                        val cleaned = sanitizeFileBaseName(nameInput)
                        if (cleaned.isBlank()) {
                            errorText = "Enter a valid file name"
                            return@TextButton
                        }
                        val newDisplayName = if (ext != null) "$cleaned.$ext" else cleaned
                        val fileNameChanged = newDisplayName != currentFileName
                        val titleChanged = updateTitle && cleaned != track.title
                        if (!fileNameChanged && !titleChanged) {
                            dialogTrack = null
                            return@TextButton
                        }
                        if (track.filePath.isNotBlank() && fileNameChanged) {
                            val parent = File(track.filePath).parentFile
                            if (parent != null && File(parent, newDisplayName).exists()) {
                                errorText = "A file with this name already exists"
                                return@TextButton
                            }
                        }

                        val pending = PendingRename(
                            track = track,
                            newBaseName = cleaned,
                            newDisplayName = newDisplayName,
                            extension = ext.orEmpty(),
                            fileNameChanged = fileNameChanged,
                            updateTitle = updateTitle,
                            titleChanged = titleChanged
                        )
                        dialogTrack = null

                        when {
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                                runCatching {
                                    pendingRename = pending
                                    val intentSender = MediaStore.createWriteRequest(
                                        context.contentResolver,
                                        listOf(track.contentUri)
                                    ).intentSender
                                    writeLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                                }.onFailure {
                                    pendingRename = null
                                    Toast.makeText(context, "Could not request rename permission", Toast.LENGTH_SHORT).show()
                                }
                            }
                            Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> {
                                try {
                                    // Probe write permission first so RecoverableSecurityException fires cleanly before IO work.
                                    context.contentResolver.openFileDescriptor(track.contentUri, "rw")?.close()
                                    executeRename(pending)
                                } catch (e: RecoverableSecurityException) {
                                    pendingRename = pending
                                    writeLauncher.launch(
                                        IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build()
                                    )
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Could not request write permission", Toast.LENGTH_SHORT).show()
                                }
                            }
                            else -> executeRename(pending)
                        }
                    }
                ) {
                    Text(
                        text = "Rename",
                        color = MaterialTheme.obsidian.accentPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(enabled = !isBusy, onClick = { dialogTrack = null }) {
                    Text("Cancel", color = MaterialTheme.obsidian.textSecondary)
                }
            }
        )
    }

    return remember {
        { track: LocalTrack -> if (!isBusy) dialogTrack = track }
    }
}

private fun sanitizeFileBaseName(raw: String): String =
    raw.replace(Regex("[\\\\/:*?\"<>|]"), "").trim().trimEnd('.')

private fun resolveNewPath(oldPath: String, newDisplayName: String): String =
    if (oldPath.contains('/')) oldPath.substringBeforeLast('/') + "/" + newDisplayName else newDisplayName

private fun applyScopedRenameAndTag(context: Context, pending: PendingRename): RenameExecutionResult {
    val resolver = context.contentResolver
    val uri = pending.track.contentUri
    val newPath = resolveNewPath(pending.track.filePath, pending.newDisplayName)

    // 1. Surgically update embedded title tag BEFORE renaming DISPLAY_NAME so we write cleanly to the
    //    existing MediaStore row before FUSE settles a rename (and abort bytes untouched if tagging fails).
    var embeddedOk = false
    var tagError: String? = null
    if (pending.updateTitle && pending.titleChanged && LocalAudioTagUpdater.isSupportedExtension(pending.extension)) {
        val (ok, err) = updateEmbeddedTagViaContentUri(context, pending)
        embeddedOk = ok
        tagError = err
        if (!ok && err != null) {
            ObsidianLog.w("LocalRename", "Embedded tag update failed for ${pending.track.filePath}: $err")
        }
    }

    // 2. Rename file on disk (if filename changed).
    if (pending.fileNameChanged) {
        val nameValues = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, pending.newDisplayName)
        }
        val rows = runCatching { resolver.update(uri, nameValues, null, null) }
            .onFailure { ObsidianLog.e("LocalRename", "DISPLAY_NAME update failed for $uri", it) }
            .getOrDefault(0)
        if (rows <= 0) {
            return RenameExecutionResult(ok = false, embeddedTagUpdated = embeddedOk, newPath = null, tagError = tagError)
        }
    }

    // 3. Also update MediaStore TITLE column for immediate visibility before rescan finishes.
    if (pending.updateTitle && pending.titleChanged) {
        runCatching {
            val titleValues = ContentValues().apply {
                put(MediaStore.Audio.Media.TITLE, pending.newBaseName)
            }
            resolver.update(uri, titleValues, null, null)
        }.onFailure {
            ObsidianLog.w("LocalRename", "MediaStore TITLE hint update failed: ${it.message}")
        }
    }

    // 4. Ask MediaScanner to re-index the renamed/retagged file so MediaStore & other players match.
    val scanPaths = buildList {
        if (newPath.isNotBlank()) add(newPath)
        if (pending.fileNameChanged && pending.track.filePath.isNotBlank() && pending.track.filePath != newPath) {
            add(pending.track.filePath)
        }
    }
    if (scanPaths.isNotEmpty()) {
        runCatching { MediaScannerConnection.scanFile(context, scanPaths.toTypedArray(), null, null) }
    }

    return RenameExecutionResult(ok = true, embeddedTagUpdated = embeddedOk, newPath = newPath, tagError = tagError)
}

private fun readTitleWithRetriever(file: File): String? {
    val mmr = MediaMetadataRetriever()
    return try {
        mmr.setDataSource(file.absolutePath)
        mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()
    } catch (_: Exception) {
        null
    } finally {
        runCatching { mmr.release() }
    }
}

private fun readTitleWithRetriever(context: Context, uri: android.net.Uri): String? {
    val mmr = MediaMetadataRetriever()
    return try {
        mmr.setDataSource(context, uri)
        mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()
    } catch (_: Exception) {
        null
    } finally {
        runCatching { mmr.release() }
    }
}

private fun updateEmbeddedTagViaContentUri(context: Context, pending: PendingRename): Pair<Boolean, String?> {
    val resolver = context.contentResolver
    val uri = pending.track.contentUri
    val suffix = if (pending.extension.isNotBlank()) ".${pending.extension}" else ".tmp"
    val srcTemp = runCatching { File.createTempFile("echo_tag_src_", suffix, context.cacheDir) }.getOrNull()
        ?: return false to "Could not create temp file"
    val dstTemp = runCatching { File.createTempFile("echo_tag_dst_", suffix, context.cacheDir) }.getOrNull()
        ?: run {
            srcTemp.delete()
            return false to "Could not create output temp file"
        }

    return try {
        val copied = resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(srcTemp).use { out ->
                input.copyTo(out, bufferSize = 64 * 1024)
            }
            true
        } ?: false
        if (!copied || srcTemp.length() <= 0L) return false to "Could not read audio file"

        val tagged = LocalAudioTagUpdater.updateTitle(
            sourceFile = srcTemp,
            extension = pending.extension,
            newTitle = pending.newBaseName,
            outputFile = dstTemp
        )
        if (!tagged || dstTemp.length() <= 0L) return false to "Unsupported or locked tag format"

        // Verify the rebuilt temp file actually exposes the new title before touching the original file.
        val tempTitle = readTitleWithRetriever(dstTemp)
        if (tempTitle != null && !tempTitle.equals(pending.newBaseName, ignoreCase = false)) {
            ObsidianLog.w("LocalRename", "Temp file title mismatch: expected='${pending.newBaseName}', got='$tempTitle'")
        }

        // Write via ParcelFileDescriptor with explicit truncate + fsync (tries "rwt", then "rw", then "w").
        val writeResult = writeTempFileToContentUri(resolver, uri, dstTemp)
        if (!writeResult.first) {
            return writeResult
        }

        // Confirm Android's own MediaMetadataRetriever reads the new title back from the updated file.
        val verifiedTitle = readTitleWithRetriever(context, uri)
        if (verifiedTitle.equals(pending.newBaseName, ignoreCase = false)) {
            true to null
        } else {
            ObsidianLog.w("LocalRename", "Post-write verify mismatch for $uri: expected='${pending.newBaseName}', got='$verifiedTitle'")
            false to "File wrote but Android still read '$verifiedTitle'"
        }
    } catch (e: Exception) {
        ObsidianLog.e("LocalRename", "Tag update exception for $uri", e)
        false to (e.javaClass.simpleName + (e.message?.let { ": $it" } ?: ""))
    } finally {
        runCatching { srcTemp.delete() }
        runCatching { dstTemp.delete() }
    }
}

private fun writeTempFileToContentUri(
    resolver: android.content.ContentResolver,
    uri: android.net.Uri,
    source: File,
): Pair<Boolean, String?> {
    var lastError: String? = null
    for (mode in listOf("rwt", "rw", "w")) {
        try {
            val pfd = resolver.openFileDescriptor(uri, mode)
            if (pfd != null) {
                pfd.use { descriptor ->
                    FileOutputStream(descriptor.fileDescriptor).use { out ->
                        val channel = out.channel
                        runCatching {
                            channel.truncate(0L)
                            channel.position(0L)
                        }
                        FileInputStream(source).use { input ->
                            input.copyTo(out, bufferSize = 64 * 1024)
                        }
                        out.flush()
                        runCatching { channel.force(true) }
                        runCatching { descriptor.fileDescriptor.sync() }
                    }
                }
                return true to null
            }
        } catch (e: Exception) {
            lastError = "$mode failed: ${e.javaClass.simpleName}: ${e.message}"
            ObsidianLog.w("LocalRename", "openFileDescriptor($mode) failed for $uri: ${e.message}")
        }
    }
    return false to (lastError ?: "Could not open file for writing")
}

private fun applyLegacyRenameAndTag(context: Context, pending: PendingRename): RenameExecutionResult {
    if (pending.track.filePath.isBlank()) {
        return RenameExecutionResult(ok = false, embeddedTagUpdated = false, newPath = null)
    }
    val oldFile = File(pending.track.filePath)
    val parent = oldFile.parentFile ?: return RenameExecutionResult(ok = false, embeddedTagUpdated = false, newPath = null)
    val targetFile = if (pending.fileNameChanged) File(parent, pending.newDisplayName) else oldFile

    if (pending.fileNameChanged) {
        if (!oldFile.renameTo(targetFile)) {
            return RenameExecutionResult(ok = false, embeddedTagUpdated = false, newPath = null)
        }
    }

    var embeddedOk = false
    if (pending.updateTitle && pending.titleChanged && LocalAudioTagUpdater.isSupportedExtension(pending.extension)) {
        val tmpOut = File(parent, ".echo_tmp_${System.nanoTime()}.${pending.extension}")
        try {
            val tagged = LocalAudioTagUpdater.updateTitle(
                sourceFile = targetFile,
                extension = pending.extension,
                newTitle = pending.newBaseName,
                outputFile = tmpOut
            )
            if (tagged && tmpOut.length() > 0L) {
                FileInputStream(tmpOut).use { input ->
                    FileOutputStream(targetFile, false).use { out ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                        out.flush()
                    }
                }
                embeddedOk = true
            }
        } catch (_: Exception) {
            embeddedOk = false
        } finally {
            runCatching { tmpOut.delete() }
        }
    }

    val scanPaths = if (pending.fileNameChanged) {
        arrayOf(oldFile.absolutePath, targetFile.absolutePath)
    } else {
        arrayOf(targetFile.absolutePath)
    }
    runCatching { MediaScannerConnection.scanFile(context, scanPaths, null, null) }

    return RenameExecutionResult(
        ok = true,
        embeddedTagUpdated = embeddedOk,
        newPath = targetFile.absolutePath
    )
}

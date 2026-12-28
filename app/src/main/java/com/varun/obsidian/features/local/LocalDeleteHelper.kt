package com.varun.obsidian.features.local

import android.app.Activity
import android.app.RecoverableSecurityException
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.varun.obsidian.theme.obsidian

/**
 * Reusable safe device-file deleter for local audio tracks:
 * - Android 11+ (API 30+): official system dialog via `MediaStore.createDeleteRequest`.
 * - Android 10 (API 29): catches `RecoverableSecurityException` to request consent.
 * - Android 9 and below: shows an in-app confirmation dialog before deleting.
 */
@Composable
fun rememberLocalTrackDeleter(
    onDeleted: (LocalTrack) -> Unit
): (LocalTrack) -> Unit {
    val context = LocalContext.current
    var pendingTrack by remember { mutableStateOf<LocalTrack?>(null) }
    var legacyConfirmTrack by remember { mutableStateOf<LocalTrack?>(null) }

    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val target = pendingTrack
        pendingTrack = null
        if (result.resultCode == Activity.RESULT_OK && target != null) {
            onDeleted(target)
            Toast.makeText(context, "Deleted '${target.title}'", Toast.LENGTH_SHORT).show()
        }
    }

    legacyConfirmTrack?.let { track ->
        AlertDialog(
            onDismissRequest = { legacyConfirmTrack = null },
            containerColor = MaterialTheme.obsidian.bgSurface,
            titleContentColor = MaterialTheme.obsidian.textPrimary,
            textContentColor = MaterialTheme.obsidian.textSecondary,
            title = { Text("Delete song from device?", fontWeight = FontWeight.Bold) },
            text = { Text("This will permanently delete \"${track.title}\" from storage.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        legacyConfirmTrack = null
                        val deleted = runCatching {
                            context.contentResolver.delete(track.contentUri, null, null) > 0
                        }.getOrDefault(false)
                        if (deleted) {
                            onDeleted(track)
                            Toast.makeText(context, "Deleted '${track.title}'", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Could not delete '${track.title}'", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text("Delete", color = Color(0xFFEF4444), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { legacyConfirmTrack = null }) {
                    Text("Cancel", color = MaterialTheme.obsidian.textSecondary)
                }
            }
        )
    }

    return remember(context, deleteLauncher, onDeleted) {
        { track: LocalTrack ->
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                    runCatching {
                        pendingTrack = track
                        val intentSender = MediaStore.createDeleteRequest(
                            context.contentResolver,
                            listOf(track.contentUri)
                        ).intentSender
                        deleteLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                    }.onFailure {
                        pendingTrack = null
                        Toast.makeText(context, "Could not delete '${track.title}'", Toast.LENGTH_SHORT).show()
                    }
                }
                Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> {
                    try {
                        val rows = context.contentResolver.delete(track.contentUri, null, null)
                        if (rows > 0) {
                            onDeleted(track)
                            Toast.makeText(context, "Deleted '${track.title}'", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Could not delete '${track.title}'", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: RecoverableSecurityException) {
                        pendingTrack = track
                        deleteLauncher.launch(
                            IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build()
                        )
                    } catch (_: Exception) {
                        Toast.makeText(context, "Could not delete '${track.title}'", Toast.LENGTH_SHORT).show()
                    }
                }
                else -> {
                    legacyConfirmTrack = track
                }
            }
        }
    }
}

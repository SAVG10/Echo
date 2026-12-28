package com.varun.obsidian.core.utils

import java.util.Locale

/**
 * Formats a media duration / playback position in milliseconds.
 *
 * Properly rolls minutes back to `00` after `59` and prepends hours when duration >= 60 minutes:
 *  - 04:12        (252_000 ms)
 *  - 59:59        (3_599_000 ms)
 *  - 01:00:00     (3_600_000 ms)
 *  - 01:05:23     (3_923_000 ms)
 */
fun formatPlaybackDuration(ms: Long, showPlaceholderForZero: Boolean = false): String {
    if (ms <= 0L && showPlaceholderForZero) return "--:--"
    val totalSeconds = ms.coerceAtLeast(0L) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

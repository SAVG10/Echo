package com.varun.obsidian.core.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class DurationFormatterTest {
    @Test
    fun formatsUnderOneHour() {
        assertEquals("00:00", formatPlaybackDuration(0L))
        assertEquals("--:--", formatPlaybackDuration(0L, showPlaceholderForZero = true))
        assertEquals("00:59", formatPlaybackDuration(59_000L))
        assertEquals("04:12", formatPlaybackDuration(252_000L))
        assertEquals("59:59", formatPlaybackDuration(3_599_000L))
    }

    @Test
    fun rollsMinutesOverAtSixtyAndPrependsHours() {
        assertEquals("01:00:00", formatPlaybackDuration(3_600_000L))
        assertEquals("01:05:23", formatPlaybackDuration(3_923_000L))
        assertEquals("02:30:45", formatPlaybackDuration(9_045_000L))
        assertEquals("10:01:02", formatPlaybackDuration(36_062_000L))
    }

    @Test
    fun clampsNegativeDurationToZero() {
        assertEquals("00:00", formatPlaybackDuration(-5_000L))
    }
}

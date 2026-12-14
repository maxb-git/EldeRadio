package com.elderadio.app.media

import java.time.LocalTime
import java.util.Locale

object SleepTimerSchedule {

    /**
     * Returns true if [currentMinutesOfDay] (0..1439) falls within the window [startMinutes, endMinutes).
     * Properly handles overnight wrap-around (e.g. 20:00 -> 06:00).
     */
    fun isInsideWindow(
        currentMinutesOfDay: Int,
        startMinutes: Int,
        endMinutes: Int
    ): Boolean {
        val current = Math.floorMod(currentMinutesOfDay, 24 * 60)
        val start = Math.floorMod(startMinutes, 24 * 60)
        val end = Math.floorMod(endMinutes, 24 * 60)
        return when {
            start == end -> true
            start < end -> current in start until end
            else -> current >= start || current < end
        }
    }

    fun isNowInsideWindow(
        startMinutes: Int,
        endMinutes: Int,
        now: LocalTime = LocalTime.now()
    ): Boolean {
        val currentMinutes = now.hour * 60 + now.minute
        return isInsideWindow(currentMinutes, startMinutes, endMinutes)
    }

    /**
     * Computes fade-out volume multiplier during the final [fadeWindowMs] of the sleep timer.
     */
    fun fadeVolumeForRemaining(remainingMs: Long, fadeWindowMs: Long = 15_000L): Float {
        if (fadeWindowMs <= 0L || remainingMs >= fadeWindowMs) return 1.0f
        if (remainingMs <= 0L) return 0.05f
        val fraction = remainingMs.toFloat() / fadeWindowMs.toFloat()
        return (0.05f + 0.95f * fraction).coerceIn(0.05f, 1.0f)
    }

    fun formatMinutesOfDay(minutes: Int): String {
        val normalized = Math.floorMod(minutes, 24 * 60)
        val hour24 = normalized / 60
        val min = normalized % 60
        val amPm = if (hour24 < 12) "AM" else "PM"
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return String.format(Locale.US, "%d:%02d %s", hour12, min, amPm)
    }

    fun formatDuration(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }
}

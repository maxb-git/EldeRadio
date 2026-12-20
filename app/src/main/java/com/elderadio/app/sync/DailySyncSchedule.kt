package com.elderadio.app.sync

import java.time.Duration
import java.time.LocalDateTime

object DailySyncSchedule {
    const val DEFAULT_SYNC_HOUR = 2
    const val DEFAULT_SYNC_MINUTE = 0

    /**
     * Computes milliseconds from [now] until the next occurrence of [targetHour]:[targetMinute].
     * Always schedules at least 60 seconds in the future so WorkManager doesn't double-fire immediately.
     */
    fun computeInitialDelayMs(
        now: LocalDateTime = LocalDateTime.now(),
        targetHour: Int = DEFAULT_SYNC_HOUR,
        targetMinute: Int = DEFAULT_SYNC_MINUTE
    ): Long {
        val safeHour = targetHour.coerceIn(0, 23)
        val safeMinute = targetMinute.coerceIn(0, 59)
        var nextRun = now.withHour(safeHour).withMinute(safeMinute).withSecond(0).withNano(0)
        if (!nextRun.isAfter(now.plusMinutes(1))) {
            nextRun = nextRun.plusDays(1)
        }
        return Duration.between(now, nextRun).toMillis().coerceAtLeast(60_000L)
    }
}

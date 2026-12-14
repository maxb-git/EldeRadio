package com.elderadio.app.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerScheduleTest {

    @Test
    fun overnightWindow_8pmTo6am_behavesCorrectly() {
        val start = 20 * 60 // 20:00
        val end = 6 * 60    // 06:00

        assertFalse(SleepTimerSchedule.isInsideWindow(19 * 60 + 59, start, end))
        assertTrue(SleepTimerSchedule.isInsideWindow(20 * 60, start, end))
        assertTrue(SleepTimerSchedule.isInsideWindow(23 * 60 + 59, start, end))
        assertTrue(SleepTimerSchedule.isInsideWindow(0, start, end))
        assertTrue(SleepTimerSchedule.isInsideWindow(3 * 60 + 30, start, end))
        assertTrue(SleepTimerSchedule.isInsideWindow(5 * 60 + 59, start, end))
        assertFalse(SleepTimerSchedule.isInsideWindow(6 * 60, start, end))
        assertFalse(SleepTimerSchedule.isInsideWindow(14 * 60, start, end))
    }

    @Test
    fun daytimeWindow_behavesCorrectly() {
        val start = 13 * 60 // 1:00 PM
        val end = 15 * 60   // 3:00 PM

        assertFalse(SleepTimerSchedule.isInsideWindow(12 * 60 + 59, start, end))
        assertTrue(SleepTimerSchedule.isInsideWindow(13 * 60, start, end))
        assertTrue(SleepTimerSchedule.isInsideWindow(14 * 60 + 30, start, end))
        assertFalse(SleepTimerSchedule.isInsideWindow(15 * 60, start, end))
    }

    @Test
    fun fadeVolume_rampsDownDuringFinal15Seconds() {
        assertEquals(1.0f, SleepTimerSchedule.fadeVolumeForRemaining(30_000L), 0.001f)
        assertEquals(1.0f, SleepTimerSchedule.fadeVolumeForRemaining(15_000L), 0.001f)
        val mid = SleepTimerSchedule.fadeVolumeForRemaining(7_500L)
        assertTrue(mid in 0.45f..0.6f)
        assertEquals(0.05f, SleepTimerSchedule.fadeVolumeForRemaining(0L), 0.001f)
    }

    @Test
    fun formatting_isReadable() {
        assertEquals("8:00 PM", SleepTimerSchedule.formatMinutesOfDay(20 * 60))
        assertEquals("6:00 AM", SleepTimerSchedule.formatMinutesOfDay(6 * 60))
        assertEquals("12:00 AM", SleepTimerSchedule.formatMinutesOfDay(0))
        assertEquals("12:30 PM", SleepTimerSchedule.formatMinutesOfDay(12 * 60 + 30))

        assertEquals("0:05", SleepTimerSchedule.formatDuration(5_000L))
        assertEquals("12:34", SleepTimerSchedule.formatDuration((12 * 60 + 34) * 1000L))
        assertEquals("1:02:03", SleepTimerSchedule.formatDuration((3600 + 123) * 1000L))
    }
}

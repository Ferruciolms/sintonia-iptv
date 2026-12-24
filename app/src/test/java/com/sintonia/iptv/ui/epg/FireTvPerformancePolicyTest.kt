package com.sintonia.iptv.ui.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FireTvPerformancePolicyTest {

    @Test
    fun `epg 4-hour window aligns to 2-hour step and shifts across midnight cleanly`() {
        assertEquals(18, EpgWindowHelper.currentAlignedStartHour(19))
        assertEquals(20, EpgWindowHelper.currentAlignedStartHour(23))
        assertEquals(0, EpgWindowHelper.currentAlignedStartHour(1))

        // Shifting forward past 20:00 wraps into next day
        val (nextDay, nextHour) = EpgWindowHelper.shiftWindow(dayOffset = 0, startHour = 20, deltaHours = 2)
        assertEquals(1, nextDay)
        assertEquals(0, nextHour)

        // Shifting backward past 00:00 wraps into previous day
        val (prevDay, prevHour) = EpgWindowHelper.shiftWindow(dayOffset = 0, startHour = 0, deltaHours = -2)
        assertEquals(-1, prevDay)
        assertEquals(20, prevHour)

        // Clamps at -3 and +7 day bounds
        assertEquals(-3 to 0, EpgWindowHelper.shiftWindow(-3, 0, -2))
        assertEquals(7 to 20, EpgWindowHelper.shiftWindow(7, 20, 2))

        val (startMs, endMs) = EpgWindowHelper.windowRangeEpochMs(0, 12)
        assertTrue(endMs - startMs == EpgWindowHelper.WINDOW_HOURS * 3_600_000L)
    }
}

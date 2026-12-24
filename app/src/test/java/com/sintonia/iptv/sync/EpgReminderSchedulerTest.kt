package com.sintonia.iptv.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class EpgReminderSchedulerTest {

    @Test
    fun `computeTriggerAt returns 2 minutes before start for future programs`() {
        val now = 1_700_000_000_000L
        val start = now + 10 * 60_000L
        val trigger = EpgReminderScheduler.computeTriggerAt(startEpochMs = start, nowMs = now)
        assertNotNull(trigger)
        assertEquals(start - EpgReminderScheduler.LEAD_TIME_MS, trigger)
    }

    @Test
    fun `computeTriggerAt returns null when less than 2 minutes away or in past`() {
        val now = 1_700_000_000_000L
        assertNull(EpgReminderScheduler.computeTriggerAt(now + 60_000L, now))
        assertNull(EpgReminderScheduler.computeTriggerAt(now - 60_000L, now))
    }

    @Test
    fun `reminderRequestCode is positive and unique for distinct IDs`() {
        val a = EpgReminderScheduler.reminderRequestCode(1L)
        val b = EpgReminderScheduler.reminderRequestCode(2L)
        assertNotEquals(a, b)
        assertEquals(1, EpgReminderScheduler.reminderRequestCode(0L))
    }

    @Test
    fun `eventBus emits and dismisses matching reminder alert`() {
        val bus = EpgReminderEventBus()
        val alert = EpgReminderAlert(
            reminderId = 42L,
            channelId = 10L,
            channelName = "Globo HD",
            programTitle = "Jornal Nacional",
            startEpochMs = 1_700_000_600_000L
        )
        bus.emit(alert)
        assertEquals(alert, bus.activeAlert.value)

        // Dismissing another ID does not clear the active alert
        bus.dismiss(reminderId = 99L)
        assertEquals(alert, bus.activeAlert.value)

        bus.dismiss(reminderId = 42L)
        assertNull(bus.activeAlert.value)
    }
}

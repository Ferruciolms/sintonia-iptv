package com.sintonia.iptv.sync

import androidx.work.Data
import androidx.work.WorkInfo
import androidx.work.workDataOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class SyncSchedulerTest {

    private fun workInfo(
        state: WorkInfo.State,
        progress: Data = Data.EMPTY
    ): WorkInfo = WorkInfo(
        id = UUID.randomUUID(),
        state = state,
        tags = emptySet(),
        outputData = Data.EMPTY,
        progress = progress
    )

    @Test
    fun `idle enqueued periodic work does not report syncing`() {
        val status = resolveActiveSyncStatus(
            manualInfos = listOf(workInfo(WorkInfo.State.SUCCEEDED)),
            periodicInfos = listOf(workInfo(WorkInfo.State.ENQUEUED))
        )

        assertFalse(status.isRunning)
        assertEquals("", status.stage)
        assertEquals(0, status.percent)
    }

    @Test
    fun `enqueued manual work waiting for network or backoff does not report syncing`() {
        val status = resolveActiveSyncStatus(
            manualInfos = listOf(workInfo(WorkInfo.State.ENQUEUED)),
            periodicInfos = listOf(workInfo(WorkInfo.State.ENQUEUED))
        )

        assertFalse(status.isRunning)
    }

    @Test
    fun `running periodic work reports stage and percent`() {
        val status = resolveActiveSyncStatus(
            manualInfos = emptyList(),
            periodicInfos = listOf(
                workInfo(
                    state = WorkInfo.State.RUNNING,
                    progress = workDataOf(
                        SyncWorker.KEY_STAGE to "Importando guia (EPG)…",
                        SyncWorker.KEY_PERCENT to 84
                    )
                )
            )
        )

        assertTrue(status.isRunning)
        assertEquals("Importando guia (EPG)…", status.stage)
        assertEquals(84, status.percent)
    }

    @Test
    fun `running manual work takes precedence over periodic work and falls back to default stage`() {
        val status = resolveActiveSyncStatus(
            manualInfos = listOf(workInfo(WorkInfo.State.RUNNING)),
            periodicInfos = listOf(
                workInfo(
                    state = WorkInfo.State.RUNNING,
                    progress = workDataOf(
                        SyncWorker.KEY_STAGE to "Outro estágio",
                        SyncWorker.KEY_PERCENT to 50
                    )
                )
            )
        )

        assertTrue(status.isRunning)
        assertEquals("Atualizando catálogo…", status.stage)
        assertEquals(0, status.percent)
    }
}

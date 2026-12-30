package com.sintonia.iptv.sync

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CatalogSyncCoordinatorTest {

    @Test
    fun nullableInitialSnapshotAndConcurrentSyncAreHandled() = runTest {
        val coordinator = CatalogSyncCoordinator()
        val values = mutableListOf<String?>()
        val data = MutableStateFlow<String?>(null)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val first = launch { coordinator.runCatalogPhase { gate.await() } }
        advanceUntilIdle()
        val job = launch { data.gateDuringSync(coordinator.isCatalogSyncing).collect { values.add(it) } }
        advanceUntilIdle()
        assertEquals(listOf<String?>(null), values)
        coordinator.runCatalogPhase { data.value = "new" }
        assertTrue(coordinator.isCatalogSyncing.value)
        gate.complete(Unit)
        first.join()
        advanceUntilIdle()
        assertEquals(listOf(null, "new"), values)
        assertEquals(1L, coordinator.catalogVersion.value)
        job.cancel()
    }

    @Test
    fun `gateDuringSync suppresses intermediate updates during sync and emits once after completion`() = runTest {
        val coordinator = CatalogSyncCoordinator()
        val dbFlow = MutableStateFlow("v1_initial")
        val observed = mutableListOf<String>()

        val job = launch {
            dbFlow.gateDuringSync(coordinator.isCatalogSyncing).collect { observed += it }
        }
        advanceUntilIdle()
        assertEquals(listOf("v1_initial"), observed)

        // Start catalog sync: intermediate Room writes MUST NOT reach the UI!
        coordinator.runCatalogPhase {
            assertTrue(coordinator.isCatalogSyncing.value)
            dbFlow.value = "v2_half_channels"
            advanceUntilIdle()
            dbFlow.value = "v2_empty_categories"
            advanceUntilIdle()
            dbFlow.value = "v2_final_complete"
            advanceUntilIdle()
            assertEquals(listOf("v1_initial"), observed)
        }
        advanceUntilIdle()

        assertFalse(coordinator.isCatalogSyncing.value)
        assertEquals(1L, coordinator.catalogVersion.value)
        assertEquals(listOf("v1_initial", "v2_final_complete"), observed)
        job.cancel()
    }

    @Test
    fun `gateDuringSync emits initial snapshot if subscribed mid-sync without blocking UI`() = runTest {
        val coordinator = CatalogSyncCoordinator()
        val dbFlow = MutableStateFlow("cached_v1")
        val observed = mutableListOf<String>()

        coordinator.runCatalogPhase {
            val job = launch {
                dbFlow.gateDuringSync(coordinator.isCatalogSyncing).collect { observed += it }
            }
            advanceUntilIdle()
            // Immediate initial snapshot emitted
            assertEquals(listOf("cached_v1"), observed)

            // Subsequent intermediate writes suppressed
            dbFlow.value = "intermediate_partial"
            advanceUntilIdle()
            assertEquals(listOf("cached_v1"), observed)

            dbFlow.value = "final_v2"
            job.cancel()
        }
        assertFalse(coordinator.isCatalogSyncing.value)
        assertEquals(1L, coordinator.catalogVersion.value)
    }
}

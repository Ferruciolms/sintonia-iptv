package com.sintonia.iptv.sync

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.firstOrNull
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates background catalog & EPG writes so UI screens stay completely stable
 * (no flickering, no loading-spinner flashes, no lost D-pad focus, and no wasted CPU)
 * while bulk SQLite transactions run, then perform a single clean refresh once committed.
 */
@Singleton
class CatalogSyncCoordinator @Inject constructor() {
    private val activeCatalogSyncs = AtomicInteger(0)
    private val activeEpgSyncs = AtomicInteger(0)

    private val _isCatalogSyncing = MutableStateFlow(false)
    val isCatalogSyncing: StateFlow<Boolean> = _isCatalogSyncing.asStateFlow()

    private val _isEpgSyncing = MutableStateFlow(false)
    val isEpgSyncing: StateFlow<Boolean> = _isEpgSyncing.asStateFlow()

    private val _catalogVersion = MutableStateFlow(0L)
    val catalogVersion: StateFlow<Long> = _catalogVersion.asStateFlow()

    private val _epgVersion = MutableStateFlow(0L)
    val epgVersion: StateFlow<Long> = _epgVersion.asStateFlow()

    suspend fun <T> runCatalogPhase(block: suspend () -> T): T {
        if (activeCatalogSyncs.incrementAndGet() == 1) {
            _isCatalogSyncing.value = true
        }
        try {
            return block()
        } finally {
            if (activeCatalogSyncs.decrementAndGet() <= 0) {
                activeCatalogSyncs.set(0)
                _catalogVersion.value = _catalogVersion.value + 1L
                _isCatalogSyncing.value = false
            }
        }
    }

    suspend fun <T> runEpgPhase(block: suspend () -> T): T {
        if (activeEpgSyncs.incrementAndGet() == 1) {
            _isEpgSyncing.value = true
        }
        try {
            return block()
        } finally {
            if (activeEpgSyncs.decrementAndGet() <= 0) {
                activeEpgSyncs.set(0)
                _epgVersion.value = _epgVersion.value + 1L
                _isEpgSyncing.value = false
            }
        }
    }
}

/**
 * Gates a Room/database [Flow] while [isSyncing] is true so intermediate bulk-write
 * invalidations never trigger UI flicker, spinner flashes, or wasted CPU on TV sticks.
 *
 * - If at least one snapshot has already been emitted, pauses Room observation while syncing
 *   and holds the last stable UI snapshot until sync finishes, then refreshes once cleanly.
 * - If the screen is opened for the first time while a sync is already running, emits one
 *   initial snapshot so existing cached data renders immediately, then waits for completion.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun <T> Flow<T>.gateDuringSync(isSyncing: StateFlow<Boolean>): Flow<T> = channelFlow {
    var hasEmitted = false
    isSyncing.collectLatest { syncing ->
        if (!syncing) {
            collect { value ->
                hasEmitted = true
                send(value)
            }
        } else if (!hasEmitted) {
            val initial = firstOrNull()
            if (initial != null) {
                hasEmitted = true
                send(initial)
            }
        }
    }
}

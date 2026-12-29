package com.sintonia.iptv.sync

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates background catalog & EPG writes so UI screens stay completely stable
 * (no flickering, no loading-spinner flashes, no lost D-pad focus, and no wasted CPU)
 * while bulk SQLite transactions run, then perform a single clean refresh once committed.
 */
@Singleton
class CatalogSyncCoordinator @Inject constructor() {
    // Serializes writes for a provider without holding a SQLite transaction over the network.
    private val providerLocks = Array(16) { Mutex() }
    suspend fun <T> withProviderLock(id: Long, block: suspend () -> T): T =
        providerLocks[(id and 15L).toInt()].withLock { block() }

    private class Phase {
        private var count = 0
        val active = MutableStateFlow(false)
        val version = MutableStateFlow(0L)

        suspend fun <T> run(block: suspend () -> T): T {
            synchronized(this) {
                if (++count == 1) active.value = true
            }
            try {
                return block()
            } finally {
                synchronized(this) {
                    if (--count == 0) {
                        version.value++
                        active.value = false
                    }
                }
            }
        }
    }

    private val catalog = Phase()
    private val epg = Phase()
    val isCatalogSyncing = catalog.active.asStateFlow()
    val isEpgSyncing = epg.active.asStateFlow()
    val catalogVersion = catalog.version.asStateFlow()
    val epgVersion = epg.version.asStateFlow()

    suspend fun <T> runCatalogPhase(block: suspend () -> T): T = catalog.run(block)
    suspend fun <T> runEpgPhase(block: suspend () -> T): T = epg.run(block)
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
            take(1).collect { initial ->
                hasEmitted = true
                send(initial)
            }
        }
    }
}

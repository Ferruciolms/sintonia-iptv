package com.sintonia.iptv.ui.live

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.sintonia.iptv.data.local.ProgramEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

data class ChannelGuide(
    val programs: List<ProgramEntity>,
    val limit: Int,
    val loadedAtMs: Long
) {
    /** True when the guide has nothing after the last program loaded. */
    val isComplete: Boolean get() = programs.size < limit
}

/**
 * Guide of the channel rows on screen, loaded one channel at a time and a page at a time, so
 * a list with thousands of channels never reads the whole guide. Call from the main thread.
 */
class ChannelGuideCache(
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val load: suspend (epgId: String, limit: Int) -> List<ProgramEntity>
) {
    /** Access ordered: the channel unused for longest is dropped first. */
    private val entries = LinkedHashMap<String, MutableState<ChannelGuide?>>(16, 0.75f, true)
    private val pending = HashMap<String, Job>()

    /** Observable by Compose: a row only redraws when its own channel changes. */
    fun guide(epgId: String): ChannelGuide? = entry(epgId).value

    /** Loads the channel when it is missing or old; [more] asks for the next page. */
    fun ensure(epgId: String, more: Boolean = false) {
        if (epgId.isBlank() || pending[epgId]?.isActive == true) return
        val entry = entry(epgId)
        val current = entry.value
        val limit = when {
            current == null -> PAGE_SIZE
            more -> if (current.isComplete) return else current.limit + PAGE_SIZE
            clock() - current.loadedAtMs < MAX_AGE_MS -> return
            else -> current.limit
        }
        pending[epgId] = scope.launch {
            val programs = load(epgId, limit)
            entry.value = ChannelGuide(programs, limit, clock())
        }
    }

    /** After a guide update: keeps what is on screen and reloads it on the next [ensure]. */
    fun invalidate() {
        entries.values.forEach { state -> state.value = state.value?.copy(loadedAtMs = 0L) }
    }

    /** After switching provider or time offset, when the old guide would be wrong. */
    fun clear() {
        pending.values.forEach { it.cancel() }
        pending.clear()
        entries.values.forEach { it.value = null }
        entries.clear()
    }

    private fun entry(epgId: String): MutableState<ChannelGuide?> {
        entries[epgId]?.let { return it }
        val created = mutableStateOf<ChannelGuide?>(null)
        entries[epgId] = created
        if (entries.size > MAX_CHANNELS) {
            val oldest = entries.keys.first()
            entries.remove(oldest)
            pending.remove(oldest)?.cancel()
        }
        return created
    }

    companion object {
        const val PAGE_SIZE = 12
        const val MAX_CHANNELS = 300
        const val MAX_AGE_MS = 5 * 60_000L
    }
}

package com.sintonia.iptv.ui.live

import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.player.ZapPlaylist
import com.sintonia.iptv.ui.components.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class LiveGuideTest {
    private var now = 0L
    private val requests = mutableListOf<Int>()

    private fun program(start: Long, end: Long = start + 1_800_000L) =
        ProgramEntity(1, "epg", start, end, "programa")

    private fun cache(total: Int) = ChannelGuideCache(CoroutineScope(Dispatchers.Unconfined), { now }) { _, limit ->
        requests += limit
        List(minOf(total, limit)) { program(it * 1_800_000L) }
    }

    @Test fun loadsOnePageAndMoreOnlyWhileTheGuideHasMore() {
        val cache = cache(total = 20)
        cache.ensure("epg")
        cache.ensure("epg")
        cache.ensure("epg", more = true)
        cache.ensure("epg", more = true)
        assertEquals(listOf(12, 24), requests)
        assertEquals(20, cache.guide("epg")!!.programs.size)
        assertTrue(cache.guide("epg")!!.isComplete)
    }

    @Test fun reloadsOldOrInvalidatedGuidesKeepingThePageCount() {
        val cache = cache(total = 100)
        cache.ensure("epg")
        cache.ensure("epg", more = true)
        now += ChannelGuideCache.MAX_AGE_MS
        cache.ensure("epg")
        cache.invalidate()
        cache.ensure("epg")
        assertEquals(listOf(12, 24, 24, 24), requests)
        cache.clear()
        assertNull(cache.guide("epg"))
    }

    @Test fun channelWithoutGuideIdIsNotRead() {
        cache(total = 5).ensure("")
        assertTrue(requests.isEmpty())
    }

    @Test fun labelsSayTimeLeftNextAndTheDay() {
        val noon = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 30, 12, 0, 0) }.timeInMillis
        val hour = 3_600_000L
        val minute = 60_000L
        fun time(ms: Long) = Formatters.formatTime(ms)
        fun label(start: Long, next: Boolean = false) = liveProgramLabel(program(start), next, noon)
        fun range(start: Long) = "${time(start)} – ${time(start + hour / 2)}"

        assertEquals("Faltam 9 min · até ${time(noon + 9 * minute)}", label(noon - 21 * minute))
        assertEquals(
            "Faltam 1 h 05 · até ${time(noon + 65 * minute)}",
            liveProgramLabel(program(noon - hour, noon + 65 * minute), false, noon)
        )
        assertEquals("A seguir · ${range(noon + hour)}", label(noon + hour, next = true))
        assertEquals(range(noon + 2 * hour), label(noon + 2 * hour))
        assertEquals("Amanhã · ${range(noon + 20 * hour)}", label(noon + 20 * hour))
    }

    @Test fun endingSoonIsTheLastTenMinutesOnAir() {
        val now = 10_000_000L
        assertTrue(isEndingSoon(program(now - 1, now + 10 * 60_000L), now))
        assertFalse(isEndingSoon(program(now - 1, now + 11 * 60_000L), now))
        assertFalse(isEndingSoon(program(now + 1, now + 5 * 60_000L), now))
    }

    @Test fun zappingStaysInTheOpenedList() {
        val list = listOf(5L, 9L, 2L)
        assertEquals(9L, ZapPlaylist.step(list, 5L, emptyList(), 1))
        assertEquals(2L, ZapPlaylist.step(list, 5L, emptyList(), -1))
        // Another quality of a listed channel continues from that channel
        assertEquals(2L, ZapPlaylist.step(list, 90L, listOf(90L, 9L), 1))
        assertNull(ZapPlaylist.step(list, 7L, listOf(7L), 1))
        assertNull(ZapPlaylist.step(emptyList(), 5L, emptyList(), 1))
    }

    @Test fun playlistIsUsedOnce() {
        val playlist = ZapPlaylist()
        playlist.set(listOf(1L))
        assertEquals(listOf(1L), playlist.take())
        assertTrue(playlist.take().isEmpty())
    }
}

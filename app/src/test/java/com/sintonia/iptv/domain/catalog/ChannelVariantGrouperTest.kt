package com.sintonia.iptv.domain.catalog

import com.sintonia.iptv.data.local.ChannelEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelVariantGrouperTest {

    private fun ch(id: Long, num: Int, name: String) = ChannelEntity(
        providerId = 1L,
        streamId = id,
        channelNumber = num,
        name = name,
        logoUrl = "",
        categoryId = "cat1",
        epgChannelId = "",
        normalizedName = "",
        hasCatchup = false,
        catchupDays = 0
    )

    @Test
    fun `groups SD HD FHD 4K variants and prioritizes highest quality while keeping distinct channels separate`() {
        val input = listOf(
            ch(1, 1, "Globo SP SD"),
            ch(2, 2, "Globo SP HD"),
            ch(3, 3, "Globo SP FHD"),
            ch(4, 4, "Globo SP 4K H265"),
            ch(5, 5, "Globo News HD")
        )

        val grouped = ChannelVariantGrouper.group(input, enabled = true)
        assertEquals(2, grouped.size)

        val globo = grouped[0]
        assertEquals("Globo SP", globo.displayName)
        assertEquals(4L, globo.primary.streamId)
        assertEquals(4, globo.variants.size)
        assertEquals(2L, globo.favoriteTarget(setOf(2L)))
        assertEquals(4L, globo.favoriteTarget(emptySet()))
        assertEquals("4K H265", globo.variants[0].qualityLabel)
        assertEquals("FHD", globo.variants[1].qualityLabel)
        assertEquals("HD", globo.variants[2].qualityLabel)
        assertEquals("SD", globo.variants[3].qualityLabel)

        val globoNews = grouped[1]
        assertEquals(5L, globoNews.primary.streamId)
        assertEquals(1, globoNews.variants.size)
    }

    @Test
    fun `when grouping disabled preserves all channels individually`() {
        val input = listOf(ch(1, 1, "Sportv HD"), ch(2, 2, "Sportv 4K"))
        val grouped = ChannelVariantGrouper.group(input, enabled = false)
        assertEquals(2, grouped.size)
    }
}

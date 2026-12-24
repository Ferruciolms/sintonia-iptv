package com.sintonia.iptv.data.remote.m3u

import org.junit.Assert.assertEquals
import org.junit.Test

class M3uParserTest {

    @Test
    fun parsesHeaderAttributesCommasVlcOptsAndClassification() {
        val sample = """
            #EXTM3U x-tvg-url="http://epg.example.com/guide.xml.gz"
            #EXTINF:-1 tvg-id="globo.br" tvg-name="Globo, SP HD" tvg-logo="http://img/globo.png" group-title="Canais Abertos" catchup="default" catchup-days="3",Globo, SP HD
            #EXTVLCOPT:http-user-agent=CustomUA/2.0
            #EXTVLCOPT:http-referrer=http://ref.example.com
            http://stream.example.com/live/globo.m3u8
            #EXTINF:-1 tvg-logo="http://img/m1.jpg" group-title="Filmes | Ação",O Poderoso Chefão
            http://stream.example.com/movie/chef.mp4
            #EXTINF:-1 tvg-logo="http://img/s1.jpg" group-title="Séries",Dark S01E02
            http://stream.example.com/series/dark_102.mkv
        """.trimIndent()

        val entries = mutableListOf<M3uEntry>()
        val epgUrl = M3uParser.parseStreaming(sample.byteInputStream()) { entries += it }
        assertEquals("http://epg.example.com/guide.xml.gz", epgUrl)
        assertEquals(3, entries.size)

        val live = entries[0]
        assertEquals("Globo, SP HD", live.title)
        assertEquals("globo.br", live.tvgId)
        assertEquals("Canais Abertos", live.groupTitle)
        assertEquals(3, live.catchupDays)
        assertEquals("CustomUA/2.0", live.userAgent)
        assertEquals("http://ref.example.com", live.referrer)
        assertEquals(M3uEntryKind.LIVE, live.kind)

        val movie = entries[1]
        assertEquals("O Poderoso Chefão", movie.title)
        assertEquals(M3uEntryKind.MOVIE, movie.kind)

        val series = entries[2]
        assertEquals("Dark S01E02", series.title)
        assertEquals(M3uEntryKind.SERIES, series.kind)
    }
}

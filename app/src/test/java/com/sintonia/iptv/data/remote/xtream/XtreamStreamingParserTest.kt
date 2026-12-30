package com.sintonia.iptv.data.remote.xtream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class XtreamStreamingParserTest {

    @Test
    fun parsesCategoriesAndStreamsWithLenientTypesAndNulls() {
        val catsJson = """[{"category_id": 12, "category_name": "Ação", "parent_id": "0"}]"""
        val cats = XtreamStreamingParser.parseCategories(catsJson.byteInputStream())
        assertEquals(1, cats.size)
        assertEquals("12", cats[0].categoryId)
        assertEquals("Ação", cats[0].categoryName)

        val liveJson = """
            [
              {
                "num": "7",
                "name": "Globo HD",
                "stream_id": "101",
                "stream_icon": null,
                "epg_channel_id": "globo.br",
                "added": "",
                "category_id": 4,
                "tv_archive": true,
                "tv_archive_duration": "3",
                "unknown_nested": {"a": [1, 2, 3]}
              }
            ]
        """.trimIndent()
        val live = mutableListOf<XtreamLiveStreamDto>()
        XtreamStreamingParser.parseLiveStreams(liveJson.byteInputStream()) { live += it }
        assertEquals(1, live.size)
        assertEquals(7, live[0].num)
        assertEquals(101L, live[0].streamId)
        assertEquals("", live[0].streamIcon)
        assertEquals("4", live[0].categoryId)
        assertEquals(1, live[0].tvArchive)
        assertEquals(3, live[0].tvArchiveDuration)

        val vodJson = """
            [
              {
                "stream_id": 500,
                "name": "Interestelar (2014) [DUBLADO]",
                "rating": "8,7",
                "rating_5based": 4.5,
                "added": "1700000000",
                "category_id": "10",
                "container_extension": null
              }
            ]
        """.trimIndent()
        val vods = mutableListOf<XtreamVodStreamDto>()
        XtreamStreamingParser.parseVodStreams(vodJson.byteInputStream()) { vods += it }
        assertEquals(1, vods.size)
        assertEquals(500L, vods[0].streamId)
        assertEquals(8.7, vods[0].rating, 0.001)
        assertEquals("mp4", vods[0].containerExtension)

        val seriesJson = """
            [
              {
                "series_id": "800",
                "name": "Dark",
                "backdrop_path": ["https://img/bg1.jpg", "https://img/bg2.jpg"],
                "rating": "9.0",
                "last_modified": "1700000500",
                "category_id": 20
              },
              {
                "series_id": 801,
                "name": "Lost",
                "backdrop_path": "https://img/lost.jpg",
                "rating": null
              }
            ]
        """.trimIndent()
        val series = mutableListOf<XtreamSeriesDto>()
        XtreamStreamingParser.parseSeries(seriesJson.byteInputStream()) { series += it }
        assertEquals(2, series.size)
        assertEquals(listOf("https://img/bg1.jpg", "https://img/bg2.jpg"), series[0].backdropPath)
        assertEquals(listOf("https://img/lost.jpg"), series[1].backdropPath)
    }

    @Test
    fun distinguishesEmptyCatalogFromUnusableResponses() {
        for (body in listOf("""{"user_info":{"auth":0}}""", "", "[{}]", "[null]", "[] garbage")) {
            assertTrue(runCatching { XtreamStreamingParser.parseLiveStreams(body.byteInputStream()) {} }.isFailure)
            assertTrue(runCatching { XtreamStreamingParser.parseVodStreams(body.byteInputStream()) {} }.isFailure)
            assertTrue(runCatching { XtreamStreamingParser.parseSeries(body.byteInputStream()) {} }.isFailure)
        }
        XtreamStreamingParser.parseLiveStreams("[]".byteInputStream()) { error("Unexpected item") }
    }

    @Test
    fun streamsFifteenThousandMoviesQuickly() {
        val sb = StringBuilder(2_500_000)
        sb.append('[')
        for (i in 1..15_000) {
            if (i > 1) sb.append(',')
            sb.append("""{"stream_id":$i,"name":"Filme $i (2022) [FHD] [DUBLADO]","stream_icon":"http://x/$i.jpg","rating":"7.8","added":"1700000$i","category_id":"${i % 30}","container_extension":"mp4"}""")
        }
        sb.append(']')

        var count = 0
        val startNano = System.nanoTime()
        XtreamStreamingParser.parseVodStreams(sb.toString().byteInputStream()) { count++ }
        val elapsedMs = (System.nanoTime() - startNano) / 1_000_000L

        assertEquals(15_000, count)
        assertTrue("Expected < 5s to stream-parse 15k VODs, took ${elapsedMs}ms", elapsedMs < 5_000L)
    }
}

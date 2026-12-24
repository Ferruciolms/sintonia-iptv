package com.sintonia.iptv.data.remote.xtream

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XtreamParsingTest {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    @Test
    fun parsesLenientAuthAndStreamsWithMixedTypes() {
        val authRaw = """
            {
              "user_info": {
                "username": "alice",
                "status": "Active",
                "auth": "1",
                "exp_date": "1800000000",
                "active_cons": "2",
                "max_connections": 5,
                "allowed_output_formats": ["ts", "m3u8"]
              },
              "server_info": {
                "url": "tv.example.com",
                "port": 8080,
                "timezone": "America/Sao_Paulo"
              }
            }
        """.trimIndent()

        val auth = json.decodeFromString<XtreamAuthResponse>(authRaw)
        assertEquals(1, auth.userInfo?.auth)
        assertEquals(1800000000L, auth.userInfo?.expDate)
        assertEquals(2, auth.userInfo?.activeCons)
        assertEquals(5, auth.userInfo?.maxConnections)
        assertEquals(listOf("ts", "m3u8"), auth.userInfo?.allowedOutputFormats)
        assertEquals("America/Sao_Paulo", auth.serverInfo?.timezone)
    }

    @Test
    fun parsesLiveAndVodStreamsWithEmptyStringsAndNulls() {
        val liveRaw = """
            [
              {
                "num": "12",
                "name": "Globo HD",
                "stream_id": "101",
                "stream_icon": null,
                "epg_channel_id": "globo.br",
                "added": "",
                "category_id": 4,
                "tv_archive": "1",
                "tv_archive_duration": "3"
              }
            ]
        """.trimIndent()
        val live = json.decodeFromString<List<XtreamLiveStreamDto>>(liveRaw)
        assertEquals(1, live.size)
        assertEquals(12, live[0].num)
        assertEquals(101L, live[0].streamId)
        assertEquals("", live[0].streamIcon)
        assertEquals(0L, live[0].added)
        assertEquals("4", live[0].categoryId)
        assertEquals(1, live[0].tvArchive)
        assertEquals(3, live[0].tvArchiveDuration)
    }

    @Test
    fun parsesEmptyArrayForVodInfoAndSeriesEpisodesWithoutCrashing() {
        val vodEmpty = json.decodeFromString<XtreamVodInfoResponse>("""{"info": [], "movie_data": []}""")
        assertEquals("", vodEmpty.parsedInfo().plot)

        val seriesEmpty = json.decodeFromString<XtreamSeriesInfoResponse>("""{"info": [], "episodes": []}""")
        assertTrue(seriesEmpty.parsedEpisodes().isEmpty())

        val seriesValid = """
            {
              "info": {"name": "Dark"},
              "episodes": {
                "1": [
                  {
                    "id": "9001",
                    "episode_num": "2",
                    "title": "Mentiras",
                    "container_extension": "mkv",
                    "season": 1,
                    "info": {"plot": "Mistério na caverna", "duration_secs": "3100"}
                  },
                  {
                    "id": 9000,
                    "episode_num": 1,
                    "title": "Segredos",
                    "container_extension": "mp4",
                    "info": {"plot": "O começo"}
                  }
                ]
              }
            }
        """.trimIndent()
        val parsed = json.decodeFromString<XtreamSeriesInfoResponse>(seriesValid).parsedEpisodes()
        assertEquals(2, parsed.size)
        assertEquals(9000L, parsed[0].episodeId)
        assertEquals(1, parsed[0].episodeNumber)
        assertEquals(9001L, parsed[1].episodeId)
        assertEquals(3100, parsed[1].durationSecs)
    }
}

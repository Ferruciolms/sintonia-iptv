package com.sintonia.iptv.data.remote.xtream

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class StreamUrlBuilderTest {

    @Test
    fun distinguishesPlaylistTokensFromXtreamBaseUrls() {
        val source = "https://example.org/list?token=abc/"
        assertEquals(source, StreamUrlBuilder.sourceUrl(source))
        assertEquals("http://example.org:8080", StreamUrlBuilder.sourceUrl("example.org:8080/", server = true))
        for (invalid in listOf(source, "file:///private", "https://user:pw@example.org", "")) {
            org.junit.Assert.assertTrue(runCatching { StreamUrlBuilder.sourceUrl(invalid, server = true) }.isFailure)
        }
    }

    @Test
    fun buildsLiveMovieEpisodeAndXmltvUrls() {
        assertEquals(
            "http://iptv.local:8080/live/user/pass/42.ts",
            StreamUrlBuilder.live("iptv.local:8080/", "user", "pass", 42L, "ts")
        )
        assertEquals(
            "https://iptv.local/live/user/pass/42.m3u8",
            StreamUrlBuilder.live("https://iptv.local/", "user", "pass", 42L, ".m3u8")
        )
        assertEquals(
            "http://iptv.local/movie/user/pass/99.mkv",
            StreamUrlBuilder.movie("http://iptv.local", "user", "pass", 99L, "mkv")
        )
        assertEquals(
            "http://iptv.local/series/user/pass/777.mp4",
            StreamUrlBuilder.episode("http://iptv.local", "user", "pass", 777L, "mp4")
        )
        assertEquals(
            "http://iptv.local/xmltv.php?username=user&password=p%40ss",
            StreamUrlBuilder.xmltvUrl("http://iptv.local/", "user", "p@ss")
        )
    }

    @Test
    fun buildsTimeshiftUrlConvertedToServerTimezone() {
        // 2026-12-22T15:30:00Z -> America/Sao_Paulo (-03:00) = 2026-12-22:12-30
        val utcMs = Instant.parse("2026-12-22T15:30:00Z").toEpochMilli()
        val url = StreamUrlBuilder.timeshift(
            baseUrl = "http://tv.example.com:8080/",
            username = "alice",
            password = "secret",
            streamId = 105L,
            startUtcEpochMs = utcMs,
            durationMinutes = 90,
            serverTimezone = "America/Sao_Paulo"
        )
        assertEquals(
            "http://tv.example.com:8080/timeshift/alice/secret/90/2026-12-22:12-30/105.ts",
            url
        )
    }

    @Test
    fun encodesSpecialCharactersInStreamCredentials() {
        assertEquals(
            "http://iptv.local/live/user%20name/p%40ss%231%3F2/42.ts",
            StreamUrlBuilder.live("http://iptv.local", "user name", "p@ss#1?2", 42L, "ts")
        )
    }
}

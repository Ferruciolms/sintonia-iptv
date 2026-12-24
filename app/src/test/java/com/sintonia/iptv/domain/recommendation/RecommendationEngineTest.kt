package com.sintonia.iptv.domain.recommendation

import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.FavoriteEntity
import com.sintonia.iptv.data.local.MovieEntity
import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.data.local.WatchHistoryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

class RecommendationEngineTest {

    @Test
    fun ordersContinueWatchingDecayChannelsAndBecauseYouWatchedExclusions() {
        val now = 1_766_400_000_000L
        val dayMs = 86_400_000L

        val channels = listOf(
            ChannelEntity(1, 10, 1, "Esportes HD", "", "cat_sp", "sp.br", "esportes", false, 0),
            ChannelEntity(1, 11, 2, "Notícias 24h", "", "cat_news", "news.br", "noticias", false, 0)
        )
        val movies = listOf(
            MovieEntity(1, 100, "Interestelar", "", "", "cat_sci", rating = 9.0, addedEpochSec = 500, genre = "Ficção, Drama", releaseDate = "2014"),
            MovieEntity(1, 101, "A Chegada", "", "", "cat_sci", rating = 8.4, addedEpochSec = 400, genre = "Ficção, Drama", releaseDate = "2016"),
            MovieEntity(1, 102, "Perdido em Marte", "", "", "cat_sci", rating = 8.0, addedEpochSec = 300, genre = "Ficção", releaseDate = "2015"),
            MovieEntity(1, 103, "Comédia Aleatória", "", "", "cat_com", rating = 7.5, addedEpochSec = 600, genre = "Comédia", releaseDate = "2020"),
            MovieEntity(1, 104, "Já Terminado", "", "", "cat_sci", rating = 9.5, addedEpochSec = 200, genre = "Ficção, Drama", releaseDate = "2021")
        )

        val history = listOf(
            // 50% watched -> in Continue Watching AND seed for "Porque você assistiu"
            WatchHistoryEntity(1, ContentType.MOVIE, 100, title = "Interestelar", categoryId = "cat_sci", genre = "Ficção, Drama", positionMs = 50_000, durationMs = 100_000, lastWatchedAt = now - 1000, totalWatchMs = 50_000),
            // 96% watched -> NOT in Continue Watching, and excluded from "Porque você assistiu"
            WatchHistoryEntity(1, ContentType.MOVIE, 104, title = "Já Terminado", categoryId = "cat_sci", genre = "Ficção, Drama", positionMs = 96_000, durationMs = 100_000, lastWatchedAt = now - 5000, totalWatchMs = 96_000),
            // Channel 10 watched 100 min 28 days ago -> decayed to 25 min (2 half-lives)
            WatchHistoryEntity(1, ContentType.LIVE, 10, title = "Esportes HD", categoryId = "cat_sp", lastWatchedAt = now - 28 * dayMs, totalWatchMs = 100 * 60_000L),
            // Channel 11 watched 40 min today -> score 40 min -> MUST rank above Channel 10
            WatchHistoryEntity(1, ContentType.LIVE, 11, title = "Notícias 24h", categoryId = "cat_news", lastWatchedAt = now - 60_000L, totalWatchMs = 40 * 60_000L)
        )

        val favorites = listOf(FavoriteEntity(1, ContentType.LIVE, 10))
        val programs = mapOf(
            "sp.br" to ProgramEntity(1, "sp.br", now - 600_000, now + 600_000, "Final do Campeonato")
        )

        val feed = RecommendationEngine.buildFeed(
            channels = channels,
            movies = movies,
            series = emptyList(),
            history = history,
            favorites = favorites,
            currentPrograms = programs,
            nowEpochMs = now
        )

        val continueRow = feed.rows.firstOrNull { it.id == "continue_watching" }
        assertNotNull(continueRow)
        assertEquals(listOf(100L), continueRow!!.items.map { it.contentId })

        val channelsRow = feed.rows.firstOrNull { it.id == "your_channels" }
        assertNotNull(channelsRow)
        assertEquals(listOf(11L, 10L), channelsRow!!.items.map { it.contentId })

        val becauseRow = feed.rows.firstOrNull { it.title == "Porque você assistiu Interestelar" }
        assertNotNull(becauseRow)
        val recIds = becauseRow!!.items.map { it.contentId }
        // Must rank "A Chegada" (2 matching genres + same cat + higher rating) above "Perdido em Marte"
        assertEquals(listOf(101L, 102L), recIds)
        // Must exclude seed (100), already-watched (104), and unrelated comedy (103)
        assertFalse(100L in recIds)
        assertFalse(104L in recIds)
        assertFalse(103L in recIds)

        val favNowRow = feed.rows.firstOrNull { it.id == "now_on_favorites" }
        assertNotNull(favNowRow)
        assertEquals("Final do Campeonato", favNowRow!!.items.first().title)
    }
}

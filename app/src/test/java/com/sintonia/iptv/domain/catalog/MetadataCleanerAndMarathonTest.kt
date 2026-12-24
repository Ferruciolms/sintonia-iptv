package com.sintonia.iptv.domain.catalog

import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.EpisodeEntity
import com.sintonia.iptv.data.local.MovieEntity
import com.sintonia.iptv.data.local.WatchHistoryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataCleanerAndMarathonTest {

    @Test
    fun `cleans noisy provider title and extracts year audio and quality`() {
        val cleaned = MetadataCleaner.clean(
            rawTitle = "|BR| [4K] Interestelar (2014) [DUB] HDR10",
            categoryName = "Filmes 4K Dublados",
            releaseDate = "",
            rawGenre = "ficção / drama | aventura"
        )
        assertEquals("Interestelar", cleaned.cleanTitle)
        assertEquals(2014, cleaned.detectedYear)
        assertEquals(AudioTag.DUBLADO, cleaned.audioTag)
        assertEquals("4K", cleaned.qualityTag)
        assertEquals("Ficção, Drama, Aventura", cleaned.normalizedGenre)
    }

    @Test
    fun `filters by audio tag and sorts movies by rating and year`() {
        val movies = listOf(
            MovieEntity(1, 1, "B Filme", "", "", "c1", rating = 7.2, addedEpochSec = 100, cleanTitle = "B Filme", detectedYear = 2020, audioTag = AudioTag.DUBLADO),
            MovieEntity(1, 2, "A Filme", "", "", "c1", rating = 9.1, addedEpochSec = 200, cleanTitle = "A Filme", detectedYear = 2023, audioTag = AudioTag.LEGENDADO),
            MovieEntity(1, 3, "C Filme", "", "", "c1", rating = 8.5, addedEpochSec = 300, cleanTitle = "C Filme", detectedYear = 2024, audioTag = AudioTag.DUBLADO)
        )

        val dubByRating = MetadataCleaner.filterAndSortMovies(movies, VodSortOrder.RATING, audioFilter = AudioTag.DUBLADO)
        assertEquals(listOf(3L, 1L), dubByRating.map { it.streamId })

        val allByYear = MetadataCleaner.filterAndSortMovies(movies, VodSortOrder.YEAR)
        assertEquals(listOf(3L, 2L, 1L), allByYear.map { it.streamId })
    }

    @Test
    fun `series marathon helper picks in progress then next after completed then first episode`() {
        val eps = listOf(
            EpisodeEntity(1, 101, 50, 1, 1, "Piloto"),
            EpisodeEntity(1, 102, 50, 1, 2, "Segundo"),
            EpisodeEntity(1, 103, 50, 2, 1, "Retorno")
        )

        val fresh = SeriesMarathonHelper.resolveNextEpisodeCta(eps, emptyMap())!!
        assertEquals(101L, fresh.episode.episodeId)
        assertEquals("Assistir T1:E1", fresh.label)
        assertFalse(fresh.isResuming)

        val afterEp1 = SeriesMarathonHelper.resolveNextEpisodeCta(
            eps,
            mapOf(101L to WatchHistoryEntity(1, ContentType.EPISODE, 101, parentSeriesId = 50, isCompleted = true))
        )!!
        assertEquals(102L, afterEp1.episode.episodeId)
        assertEquals("Continuar T1:E2", afterEp1.label)

        val midEp2 = SeriesMarathonHelper.resolveNextEpisodeCta(
            eps,
            mapOf(
                101L to WatchHistoryEntity(1, ContentType.EPISODE, 101, parentSeriesId = 50, isCompleted = true),
                102L to WatchHistoryEntity(1, ContentType.EPISODE, 102, parentSeriesId = 50, positionMs = 400_000, durationMs = 2_400_000, lastWatchedAt = 9999L)
            )
        )!!
        assertEquals(102L, midEp2.episode.episodeId)
        assertTrue(midEp2.isResuming)
    }
}

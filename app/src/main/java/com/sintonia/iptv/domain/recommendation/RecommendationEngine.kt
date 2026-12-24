package com.sintonia.iptv.domain.recommendation

import androidx.compose.runtime.Immutable
import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.FavoriteEntity
import com.sintonia.iptv.data.local.MovieEntity
import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.data.local.SeriesEntity
import com.sintonia.iptv.data.local.WatchHistoryEntity
import kotlin.math.pow

@Immutable
data class RecommendationItem(
    val contentType: String,
    val contentId: Long,
    val parentSeriesId: Long = 0L,
    val title: String,
    val subtitle: String = "",
    val imageUrl: String = "",
    val backdropUrl: String = "",
    val rating: Double = 0.0,
    val progressFraction: Float? = null,
    val isLive: Boolean = false
)

@Immutable
data class RecommendationRow(
    val id: String,
    val title: String,
    val items: List<RecommendationItem>,
    val isLandscape: Boolean = false
)

@Immutable
data class HomeFeed(
    val hero: RecommendationItem?,
    val rows: List<RecommendationRow>
)

object RecommendationEngine {
    private const val HALF_LIFE_DAYS = 14.0
    private const val DAY_MS = 86_400_000.0
    private const val MIN_CONTINUE_RATIO = 0.03f
    private const val MAX_CONTINUE_RATIO = 0.92f
    private const val MAX_ROW_ITEMS = 20

    fun buildFeed(
        channels: List<ChannelEntity>,
        movies: List<MovieEntity>,
        series: List<SeriesEntity>,
        history: List<WatchHistoryEntity>,
        favorites: List<FavoriteEntity>,
        currentPrograms: Map<String, ProgramEntity>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): HomeFeed {
        val channelsById = channels.associateBy { it.streamId }
        val moviesById = movies.associateBy { it.streamId }
        val seriesById = series.associateBy { it.seriesId }

        val rows = mutableListOf<RecommendationRow>()

        // 1. Continuar assistindo (3% < progresso < 92%)
        val continueItems = history
            .filter { it.contentType == ContentType.MOVIE || it.contentType == ContentType.EPISODE }
            .filter { it.durationMs > 0L }
            .mapNotNull { h ->
                val ratio = h.positionMs.toFloat() / h.durationMs.toFloat()
                if (ratio <= MIN_CONTINUE_RATIO || ratio >= MAX_CONTINUE_RATIO) return@mapNotNull null
                val backdrop = when (h.contentType) {
                    ContentType.MOVIE -> moviesById[h.contentId]?.backdropUrl.orEmpty()
                    ContentType.EPISODE -> seriesById[h.parentSeriesId]?.backdropUrl.orEmpty()
                    else -> ""
                }
                RecommendationItem(
                    contentType = h.contentType,
                    contentId = h.contentId,
                    parentSeriesId = h.parentSeriesId,
                    title = h.title.ifBlank {
                        if (h.contentType == ContentType.MOVIE) moviesById[h.contentId]?.name.orEmpty()
                        else seriesById[h.parentSeriesId]?.name.orEmpty()
                    },
                    subtitle = "${(ratio * 100).toInt()}% assistido",
                    imageUrl = backdrop.ifBlank { h.posterUrl },
                    backdropUrl = backdrop.ifBlank { h.posterUrl },
                    progressFraction = ratio
                )
            }
            .sortedByDescending { item ->
                history.firstOrNull { it.contentType == item.contentType && it.contentId == item.contentId }?.lastWatchedAt ?: 0L
            }
            .take(MAX_ROW_ITEMS)

        if (continueItems.isNotEmpty()) {
            rows += RecommendationRow(
                id = "continue_watching",
                title = "Continuar assistindo",
                items = continueItems,
                isLandscape = true
            )
        }

        // 2. Seus canais (score = totalWatchMs * 0.5^(daysSince / 14))
        val scoredChannels = history
            .filter { it.contentType == ContentType.LIVE && it.totalWatchMs > 0L }
            .mapNotNull { h ->
                val ch = channelsById[h.contentId] ?: return@mapNotNull null
                val daysAgo = ((nowEpochMs - h.lastWatchedAt).coerceAtLeast(0L)) / DAY_MS
                val decay = 0.5.pow(daysAgo / HALF_LIFE_DAYS)
                val score = h.totalWatchMs.toDouble() * decay
                ch to score
            }
            .sortedByDescending { it.second }
            .take(MAX_ROW_ITEMS)

        if (scoredChannels.isNotEmpty()) {
            rows += RecommendationRow(
                id = "your_channels",
                title = "Seus canais",
                items = scoredChannels.map { (ch, _) ->
                    val prog = currentPrograms[ch.epgChannelId]
                    RecommendationItem(
                        contentType = ContentType.LIVE,
                        contentId = ch.streamId,
                        title = ch.name,
                        subtitle = prog?.title ?: "Ao vivo",
                        imageUrl = ch.logoUrl,
                        progressFraction = programProgress(prog, nowEpochMs),
                        isLive = true
                    )
                },
                isLandscape = true
            )
        }

        // 3. Passando agora nos seus favoritos (favorited + top channels with live EPG)
        val favChannelIds = favorites
            .filter { it.contentType == ContentType.LIVE }
            .map { it.contentId }
            .toMutableList()
        for ((ch, _) in scoredChannels.take(10)) {
            if (ch.streamId !in favChannelIds) favChannelIds += ch.streamId
        }
        val nowOnFavItems = favChannelIds.mapNotNull { id ->
            val ch = channelsById[id] ?: return@mapNotNull null
            val prog = currentPrograms[ch.epgChannelId] ?: return@mapNotNull null
            RecommendationItem(
                contentType = ContentType.LIVE,
                contentId = ch.streamId,
                title = prog.title,
                subtitle = ch.name,
                imageUrl = ch.logoUrl,
                progressFraction = programProgress(prog, nowEpochMs),
                isLive = true
            )
        }.take(MAX_ROW_ITEMS)

        if (nowOnFavItems.isNotEmpty()) {
            rows += RecommendationRow(
                id = "now_on_favorites",
                title = "Passando agora nos seus favoritos",
                items = nowOnFavItems,
                isLandscape = true
            )
        }

        // Track watched VOD/series IDs to exclude from discovery rows
        val watchedMovieIds = history
            .filter { it.contentType == ContentType.MOVIE }
            .map { it.contentId }
            .toSet()
        val watchedSeriesIds = history
            .filter { it.contentType == ContentType.EPISODE && it.parentSeriesId != 0L }
            .map { it.parentSeriesId }
            .toSet()

        // 4. Porque você assistiu X (up to 2 most recent distinct movies/series)
        val recentSeeds = history
            .filter { it.contentType == ContentType.MOVIE || (it.contentType == ContentType.EPISODE && it.parentSeriesId != 0L) }
            .sortedByDescending { it.lastWatchedAt }
            .distinctBy { if (it.contentType == ContentType.EPISODE) "S:${it.parentSeriesId}" else "M:${it.contentId}" }
            .take(2)

        for (seed in recentSeeds) {
            val isSeriesSeed = seed.contentType == ContentType.EPISODE
            val seedTitle = if (isSeriesSeed) {
                seriesById[seed.parentSeriesId]?.name ?: seed.title
            } else {
                moviesById[seed.contentId]?.name ?: seed.title
            }
            if (seedTitle.isBlank()) continue

            val seedCat = if (isSeriesSeed) {
                seriesById[seed.parentSeriesId]?.categoryId ?: seed.categoryId
            } else {
                moviesById[seed.contentId]?.categoryId ?: seed.categoryId
            }
            val seedGenres = tokenizeGenres(
                if (isSeriesSeed) seriesById[seed.parentSeriesId]?.genre.orEmpty().ifBlank { seed.genre }
                else moviesById[seed.contentId]?.genre.orEmpty().ifBlank { seed.genre }
            )

            val candidates = mutableListOf<Pair<RecommendationItem, Double>>()

            for (m in movies) {
                if (m.streamId in watchedMovieIds) continue
                val score = similarityScore(m.categoryId, m.genre, m.rating, m.releaseDate, seedCat, seedGenres)
                if (score > 0.0) {
                    candidates += RecommendationItem(
                        contentType = ContentType.MOVIE,
                        contentId = m.streamId,
                        title = m.name,
                        subtitle = m.genre.ifBlank { m.releaseDate.take(4) },
                        imageUrl = m.posterUrl,
                        backdropUrl = m.backdropUrl.ifBlank { m.posterUrl },
                        rating = m.rating
                    ) to score
                }
            }
            for (s in series) {
                if (s.seriesId in watchedSeriesIds) continue
                val score = similarityScore(s.categoryId, s.genre, s.rating, s.releaseDate, seedCat, seedGenres)
                if (score > 0.0) {
                    candidates += RecommendationItem(
                        contentType = ContentType.SERIES,
                        contentId = s.seriesId,
                        title = s.name,
                        subtitle = s.genre.ifBlank { s.releaseDate.take(4) },
                        imageUrl = s.posterUrl,
                        backdropUrl = s.backdropUrl.ifBlank { s.posterUrl },
                        rating = s.rating
                    ) to score
                }
            }

            val topSimilar = candidates
                .sortedByDescending { it.second }
                .take(MAX_ROW_ITEMS)
                .map { it.first }

            if (topSimilar.isNotEmpty()) {
                rows += RecommendationRow(
                    id = "because_${seed.contentType}_${seed.contentId}",
                    title = "Porque você assistiu $seedTitle",
                    items = topSimilar
                )
            }
        }

        // 5. Em alta no seu gosto (categories with highest watch time -> top rated unwatched)
        val categoryWatchMs = HashMap<String, Long>()
        for (h in history) {
            if (h.categoryId.isNotBlank() && h.totalWatchMs > 0L) {
                categoryWatchMs[h.categoryId] = (categoryWatchMs[h.categoryId] ?: 0L) + h.totalWatchMs
            }
        }
        val topCategories = categoryWatchMs.entries
            .sortedByDescending { it.value }
            .take(3)
            .map { it.key }
            .toSet()

        if (topCategories.isNotEmpty()) {
            val tasteItems = buildList {
                movies.filter { it.categoryId in topCategories && it.streamId !in watchedMovieIds }
                    .forEach { m ->
                        add(
                            RecommendationItem(
                                contentType = ContentType.MOVIE,
                                contentId = m.streamId,
                                title = m.name,
                                subtitle = m.genre,
                                imageUrl = m.posterUrl,
                                backdropUrl = m.backdropUrl.ifBlank { m.posterUrl },
                                rating = m.rating
                            )
                        )
                    }
                series.filter { it.categoryId in topCategories && it.seriesId !in watchedSeriesIds }
                    .forEach { s ->
                        add(
                            RecommendationItem(
                                contentType = ContentType.SERIES,
                                contentId = s.seriesId,
                                title = s.name,
                                subtitle = s.genre,
                                imageUrl = s.posterUrl,
                                backdropUrl = s.backdropUrl.ifBlank { s.posterUrl },
                                rating = s.rating
                            )
                        )
                    }
            }
                .sortedByDescending { it.rating }
                .take(MAX_ROW_ITEMS)

            if (tasteItems.isNotEmpty()) {
                rows += RecommendationRow(
                    id = "top_in_your_taste",
                    title = "Em alta no seu gosto",
                    items = tasteItems
                )
            }
        }

        // 6. Adicionados recentemente
        val recentVod = buildList {
            movies.forEach { m ->
                add(
                    m.addedEpochSec to RecommendationItem(
                        contentType = ContentType.MOVIE,
                        contentId = m.streamId,
                        title = m.name,
                        subtitle = m.genre,
                        imageUrl = m.posterUrl,
                        backdropUrl = m.backdropUrl.ifBlank { m.posterUrl },
                        rating = m.rating
                    )
                )
            }
            series.forEach { s ->
                add(
                    s.lastModifiedEpochSec to RecommendationItem(
                        contentType = ContentType.SERIES,
                        contentId = s.seriesId,
                        title = s.name,
                        subtitle = s.genre,
                        imageUrl = s.posterUrl,
                        backdropUrl = s.backdropUrl.ifBlank { s.posterUrl },
                        rating = s.rating
                    )
                )
            }
        }
            .sortedByDescending { it.first }
            .take(MAX_ROW_ITEMS)
            .map { it.second }

        if (recentVod.isNotEmpty()) {
            rows += RecommendationRow(
                id = "recently_added",
                title = "Adicionados recentemente",
                items = recentVod
            )
        }

        // Fallback row for brand-new users with only live channels
        if (rows.isEmpty() && channels.isNotEmpty()) {
            rows += RecommendationRow(
                id = "live_featured",
                title = "Canais ao vivo",
                items = channels.take(MAX_ROW_ITEMS).map { ch ->
                    val prog = currentPrograms[ch.epgChannelId]
                    RecommendationItem(
                        contentType = ContentType.LIVE,
                        contentId = ch.streamId,
                        title = ch.name,
                        subtitle = prog?.title ?: "Ao vivo",
                        imageUrl = ch.logoUrl,
                        progressFraction = programProgress(prog, nowEpochMs),
                        isLive = true
                    )
                },
                isLandscape = true
            )
        }

        val hero = continueItems.firstOrNull()
            ?: recentVod.firstOrNull { it.backdropUrl.isNotBlank() }
            ?: recentVod.firstOrNull()
            ?: rows.firstOrNull()?.items?.firstOrNull()

        return HomeFeed(hero = hero, rows = rows)
    }

    internal fun tokenizeGenres(raw: String): Set<String> =
        raw.split(',', '/', '|', ';')
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .toSet()

    internal fun similarityScore(
        itemCategory: String,
        itemGenreRaw: String,
        itemRating: Double,
        itemReleaseDate: String,
        seedCategory: String,
        seedGenres: Set<String>
    ): Double {
        val sameCat = if (seedCategory.isNotBlank() && itemCategory == seedCategory) 1.0 else 0.0
        val overlap = if (seedGenres.isEmpty()) 0 else tokenizeGenres(itemGenreRaw).intersect(seedGenres).size
        if (sameCat == 0.0 && overlap == 0) return 0.0
        val year = itemReleaseDate.take(4).toIntOrNull() ?: 2000
        val yearBonus = ((year - 1990).coerceIn(0, 40)) * 0.02
        return (overlap * 3.0) + (sameCat * 2.0) + (itemRating.coerceIn(0.0, 10.0) * 0.35) + yearBonus
    }

    private fun programProgress(program: ProgramEntity?, nowMs: Long): Float? {
        if (program == null) return null
        val dur = (program.endEpochMs - program.startEpochMs).coerceAtLeast(1L)
        return ((nowMs - program.startEpochMs).toFloat() / dur).coerceIn(0f, 1f)
    }
}

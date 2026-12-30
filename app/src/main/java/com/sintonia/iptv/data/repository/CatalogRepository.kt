package com.sintonia.iptv.data.repository

import com.sintonia.iptv.data.local.CatalogDao
import com.sintonia.iptv.data.local.CategoryEntity
import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.EpisodeEntity
import com.sintonia.iptv.data.local.MovieEntity
import com.sintonia.iptv.data.local.ProviderEntity
import com.sintonia.iptv.data.local.ProviderType
import com.sintonia.iptv.data.local.SeriesEntity
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.remote.xtream.StreamUrlBuilder
import com.sintonia.iptv.data.security.SecretCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class PlayableStream(
    val url: String,
    val title: String,
    val subtitle: String = "",
    val logoUrl: String = "",
    val contentType: String,
    val contentId: Long,
    val parentSeriesId: Long = 0L,
    val categoryId: String = "",
    val genre: String = "",
    val isLive: Boolean = false,
    val isCatchup: Boolean = false,
    val userAgent: String? = null,
    val referrer: String? = null,
    val resumePositionMs: Long = 0L
)

@Singleton
class CatalogRepository @Inject constructor(
    private val catalogDao: CatalogDao,
    private val cipher: SecretCipher,
    private val preferences: AppPreferences
) {
    private inline fun xtreamUrl(provider: ProviderEntity, build: (String) -> String): String {
        val password = cipher.decrypt(provider.encryptedPassword)
        return if (password.isEmpty()) "" else build(password)
    }

    fun observeCategories(providerId: Long, contentType: String): Flow<List<CategoryEntity>> =
        catalogDao.observeCategories(providerId, contentType)

    fun observeChannels(providerId: Long, categoryId: String? = null): Flow<List<ChannelEntity>> =
        if (categoryId.isNullOrBlank()) catalogDao.observeChannels(providerId)
        else catalogDao.observeChannelsByCategory(providerId, categoryId)

    fun observeChannelsLimited(providerId: Long, limit: Int = 200): Flow<List<ChannelEntity>> =
        catalogDao.observeChannelsLimited(providerId, limit)

    fun observeChannelCountsByCategory(providerId: Long): Flow<Map<String, Int>> =
        catalogDao.observeChannelCountsByCategory(providerId).map { rows -> rows.associate { it.categoryId to it.count } }

    suspend fun getChannels(providerId: Long): List<ChannelEntity> = catalogDao.getChannels(providerId)

    suspend fun getChannelsByCategory(providerId: Long, categoryId: String): List<ChannelEntity> =
        catalogDao.getChannelsByCategory(providerId, categoryId)

    suspend fun getChannelsByIds(providerId: Long, ids: List<Long>): List<ChannelEntity> =
        if (ids.isEmpty()) emptyList()
        else ids.distinct().chunked(400).flatMap { catalogDao.getChannelsByIds(providerId, it) }

    suspend fun getChannelsByEpgIds(providerId: Long, epgIds: List<String>): List<ChannelEntity> {
        val ids = epgIds.filter { it.isNotBlank() }.distinct()
        return if (ids.isEmpty()) emptyList()
        else ids.chunked(400).flatMap { catalogDao.getChannelsByEpgIds(providerId, it) }
    }

    suspend fun getChannel(providerId: Long, streamId: Long): ChannelEntity? =
        catalogDao.getChannel(providerId, streamId)

    fun observeMovies(providerId: Long, categoryId: String? = null): Flow<List<MovieEntity>> =
        if (categoryId.isNullOrBlank()) catalogDao.observeMovies(providerId)
        else catalogDao.observeMoviesByCategory(providerId, categoryId)

    fun observeRecentMovies(providerId: Long, limit: Int = 60): Flow<List<MovieEntity>> =
        catalogDao.observeRecentMovies(providerId, limit)

    fun observeMovieCountsByCategory(providerId: Long): Flow<Map<String, Int>> =
        catalogDao.observeMovieCountsByCategory(providerId).map { rows -> rows.associate { it.categoryId to it.count } }

    suspend fun getMoviesByIds(providerId: Long, ids: List<Long>): List<MovieEntity> =
        if (ids.isEmpty()) emptyList()
        else ids.distinct().chunked(400).flatMap { catalogDao.getMoviesByIds(providerId, it) }

    suspend fun getTopRatedMoviesInCategories(providerId: Long, categoryIds: List<String>, limit: Int = 40): List<MovieEntity> =
        if (categoryIds.isEmpty()) emptyList()
        else catalogDao.getTopRatedMoviesInCategories(providerId, categoryIds, limit)

    suspend fun queryMoviesPaged(
        providerId: Long,
        categoryId: String?,
        audioTag: String?,
        sortKey: String,
        limit: Int,
        offset: Int
    ): List<MovieEntity> = catalogDao.queryMoviesPaged(providerId, categoryId, audioTag, sortKey, limit, offset)

    fun observeMovie(providerId: Long, streamId: Long): Flow<MovieEntity?> =
        catalogDao.observeMovie(providerId, streamId)

    suspend fun getMovie(providerId: Long, streamId: Long): MovieEntity? =
        catalogDao.getMovie(providerId, streamId)

    fun observeSeries(providerId: Long, categoryId: String? = null): Flow<List<SeriesEntity>> =
        if (categoryId.isNullOrBlank()) catalogDao.observeSeries(providerId)
        else catalogDao.observeSeriesByCategory(providerId, categoryId)

    fun observeRecentSeries(providerId: Long, limit: Int = 60): Flow<List<SeriesEntity>> =
        catalogDao.observeRecentSeries(providerId, limit)

    fun observeSeriesCountsByCategory(providerId: Long): Flow<Map<String, Int>> =
        catalogDao.observeSeriesCountsByCategory(providerId).map { rows -> rows.associate { it.categoryId to it.count } }

    suspend fun getSeriesByIds(providerId: Long, ids: List<Long>): List<SeriesEntity> =
        if (ids.isEmpty()) emptyList()
        else ids.distinct().chunked(400).flatMap { catalogDao.getSeriesByIds(providerId, it) }

    suspend fun getTopRatedSeriesInCategories(providerId: Long, categoryIds: List<String>, limit: Int = 40): List<SeriesEntity> =
        if (categoryIds.isEmpty()) emptyList()
        else catalogDao.getTopRatedSeriesInCategories(providerId, categoryIds, limit)

    suspend fun querySeriesPaged(
        providerId: Long,
        categoryId: String?,
        audioTag: String?,
        sortKey: String,
        limit: Int,
        offset: Int
    ): List<SeriesEntity> = catalogDao.querySeriesPaged(providerId, categoryId, audioTag, sortKey, limit, offset)

    fun observeSeriesById(providerId: Long, seriesId: Long): Flow<SeriesEntity?> =
        catalogDao.observeSeriesById(providerId, seriesId)

    fun observeEpisodes(providerId: Long, seriesId: Long): Flow<List<EpisodeEntity>> =
        catalogDao.observeEpisodes(providerId, seriesId)

    suspend fun getEpisodes(providerId: Long, seriesId: Long): List<EpisodeEntity> =
        catalogDao.getEpisodes(providerId, seriesId)

    suspend fun getEpisode(providerId: Long, episodeId: Long): EpisodeEntity? =
        catalogDao.getEpisode(providerId, episodeId)

    suspend fun buildLiveStream(
        provider: ProviderEntity,
        channel: ChannelEntity,
        formatOverride: String? = null
    ): PlayableStream {
        val settings = preferences.settings.first()
        val chosenFormat = formatOverride?.takeIf { it.isNotBlank() } ?: settings.liveStreamFormat
        val url = when {
            channel.directUrl.isNotBlank() -> cipher.decrypt(channel.directUrl)
            provider.type == ProviderType.XTREAM -> xtreamUrl(provider) { password ->
                StreamUrlBuilder.live(
                    baseUrl = provider.serverUrl,
                    username = provider.username,
                    password = password,
                    streamId = channel.streamId,
                    ext = chosenFormat
                )
            }
            else -> channel.directUrl
        }
        return PlayableStream(
            url = url,
            title = channel.name,
            logoUrl = channel.logoUrl,
            contentType = ContentType.LIVE,
            contentId = channel.streamId,
            categoryId = channel.categoryId,
            isLive = true,
            userAgent = channel.userAgent ?: settings.userAgent,
            referrer = channel.referrer?.let(cipher::decrypt)
        )
    }

    suspend fun buildCatchupStream(
        provider: ProviderEntity,
        channel: ChannelEntity,
        programTitle: String,
        startEpochMs: Long,
        durationMinutes: Int
    ): PlayableStream {
        val settings = preferences.settings.first()
        val url = if (provider.type == ProviderType.XTREAM) {
            xtreamUrl(provider) { password ->
                StreamUrlBuilder.timeshift(
                    baseUrl = provider.serverUrl,
                    username = provider.username,
                    password = password,
                    streamId = channel.streamId,
                    startUtcEpochMs = startEpochMs,
                    durationMinutes = durationMinutes,
                    serverTimezone = provider.serverTimezone
                )
            }
        } else {
            cipher.decrypt(channel.directUrl)
        }
        return PlayableStream(
            url = url,
            title = programTitle,
            subtitle = "${channel.name} • Catch-up",
            logoUrl = channel.logoUrl,
            contentType = ContentType.LIVE,
            contentId = channel.streamId,
            categoryId = channel.categoryId,
            isLive = false,
            isCatchup = true,
            userAgent = channel.userAgent ?: settings.userAgent,
            referrer = channel.referrer?.let(cipher::decrypt)
        )
    }

    suspend fun buildMovieStream(
        provider: ProviderEntity,
        movie: MovieEntity,
        resumeMs: Long = 0L
    ): PlayableStream {
        val settings = preferences.settings.first()
        val url = when {
            movie.directUrl.isNotBlank() -> cipher.decrypt(movie.directUrl)
            provider.type == ProviderType.XTREAM -> xtreamUrl(provider) { password ->
                StreamUrlBuilder.movie(
                    baseUrl = provider.serverUrl,
                    username = provider.username,
                    password = password,
                    streamId = movie.streamId,
                    ext = movie.containerExtension
                )
            }
            else -> movie.directUrl
        }
        return PlayableStream(
            url = url,
            title = movie.name,
            subtitle = movie.genre,
            logoUrl = movie.posterUrl,
            contentType = ContentType.MOVIE,
            contentId = movie.streamId,
            categoryId = movie.categoryId,
            genre = movie.genre,
            isLive = false,
            userAgent = settings.userAgent,
            resumePositionMs = resumeMs
        )
    }

    suspend fun buildEpisodeStream(
        provider: ProviderEntity,
        series: SeriesEntity,
        episode: EpisodeEntity,
        resumeMs: Long = 0L
    ): PlayableStream {
        val settings = preferences.settings.first()
        val url = when {
            episode.directUrl.isNotBlank() -> cipher.decrypt(episode.directUrl)
            provider.type == ProviderType.XTREAM -> xtreamUrl(provider) { password ->
                StreamUrlBuilder.episode(
                    baseUrl = provider.serverUrl,
                    username = provider.username,
                    password = password,
                    episodeId = episode.episodeId,
                    ext = episode.containerExtension
                )
            }
            else -> episode.directUrl
        }
        return PlayableStream(
            url = url,
            title = "${series.name} • T${episode.seasonNumber}E${episode.episodeNumber}",
            subtitle = episode.title,
            logoUrl = episode.posterUrl.ifBlank { series.posterUrl },
            contentType = ContentType.EPISODE,
            contentId = episode.episodeId,
            parentSeriesId = series.seriesId,
            categoryId = series.categoryId,
            genre = series.genre,
            isLive = false,
            userAgent = settings.userAgent,
            resumePositionMs = resumeMs
        )
    }
}

package com.sintonia.iptv.data.repository

import android.util.Base64
import androidx.room.withTransaction
import com.sintonia.iptv.data.epg.ChannelNameNormalizer
import com.sintonia.iptv.data.epg.XmltvImporter
import com.sintonia.iptv.data.local.CatalogDao
import com.sintonia.iptv.data.local.CategoryEntity
import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.CurationDao
import com.sintonia.iptv.data.local.EpgDao
import com.sintonia.iptv.data.local.EpisodeEntity
import com.sintonia.iptv.data.local.MovieEntity
import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.data.local.ProviderDao
import com.sintonia.iptv.data.local.ProviderEntity
import com.sintonia.iptv.data.local.ProviderType
import com.sintonia.iptv.data.local.SearchDao
import com.sintonia.iptv.data.local.SeriesEntity
import com.sintonia.iptv.data.local.SintoniaDatabase
import com.sintonia.iptv.data.local.SyncStateEntity
import com.sintonia.iptv.data.local.UserStateDao
import com.sintonia.iptv.data.remote.m3u.M3uEntry
import com.sintonia.iptv.data.remote.m3u.M3uEntryKind
import com.sintonia.iptv.data.remote.m3u.M3uParser
import com.sintonia.iptv.data.remote.xtream.StreamUrlBuilder
import com.sintonia.iptv.data.remote.xtream.XtreamApi
import com.sintonia.iptv.data.remote.xtream.XtreamStreamingParser
import com.sintonia.iptv.data.security.SecretCipher
import com.sintonia.iptv.domain.catalog.MetadataCleaner
import com.sintonia.iptv.sync.CatalogSyncCoordinator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class SyncProgress(
    val stage: String,
    val percent: Int
)

data class SyncSummary(
    val liveCount: Int,
    val movieCount: Int,
    val seriesCount: Int,
    val programCount: Int,
    val warnings: List<String> = emptyList()
)

@Singleton
class SyncRepository @Inject constructor(
    private val db: SintoniaDatabase,
    private val providerDao: ProviderDao,
    private val catalogDao: CatalogDao,
    private val epgDao: EpgDao,
    private val userStateDao: UserStateDao,
    private val searchDao: SearchDao,
    private val curationDao: CurationDao,
    private val xtreamApi: XtreamApi,
    private val cipher: SecretCipher,
    private val syncCoordinator: CatalogSyncCoordinator = CatalogSyncCoordinator()
) {
    private data class EpgHttpCache(val etag: String?, val lastModified: String?)

    private val epgHttpCache = ConcurrentHashMap<String, EpgHttpCache>()

    suspend fun syncProvider(
        providerId: Long,
        includeEpg: Boolean = true,
        onProgress: suspend (SyncProgress) -> Unit = {}
    ): Result<SyncSummary> = withContext(Dispatchers.IO) {
        syncCoordinator.withProviderLock(providerId) {
            syncLocked(providerId, includeEpg, onProgress)
        }
    }

    private suspend fun syncLocked(
        providerId: Long,
        includeEpg: Boolean,
        onProgress: suspend (SyncProgress) -> Unit
    ): Result<SyncSummary> =
        runCatching {
            val provider = providerDao.getById(providerId)
                ?: error("Provedor não encontrado.")

            val warnings = mutableListOf<String>()
            // Upgrade legacy provider URLs before the first network request.
            var updatedProvider = protectLegacyCredentials(provider)

            // Phase 1: Catalog + FTS index inside CatalogSyncCoordinator so UI stays frozen/glitch-free
            syncCoordinator.runCatalogPhase {
                if (provider.type == ProviderType.XTREAM) {
                    val password = cipher.decrypt(updatedProvider.encryptedPassword)
                    check(password.isNotEmpty()) { "Não foi possível ler a senha do provedor." }
                    updatedProvider = syncXtreamCatalog(updatedProvider, password, warnings, onProgress)
                } else {
                    updatedProvider = syncM3uCatalog(updatedProvider, onProgress)
                }

                onProgress(SyncProgress("Indexando busca…", 76))
                searchDao.rebuildAllForProvider(providerId)
            }

            // Phase 2: EPG import inside EPG coordinator phase (catalog is already live & updated!)
            var programCount = epgDao.countForProvider(providerId)
            val epgUrl = if (includeEpg) resolveEpgUrl(updatedProvider) else ""
            var refreshedEpg = false
            if (includeEpg) {
                syncCoordinator.runEpgPhase {
                    if (epgUrl.isNotBlank()) {
                        onProgress(SyncProgress("Importando guia (EPG)…", 84))
                        runCatching {
                            programCount = importXmltv(providerId, epgUrl)
                            refreshedEpg = true
                        }.onFailure { warnings += "EPG: ${syncError(it)}" }
                    }
                    val extraSources = curationDao.getEnabledExtraEpgSources(providerId)
                    for ((idx, extra) in extraSources.withIndex()) {
                        onProgress(SyncProgress("Importando EPG extra (${idx + 1}/${extraSources.size})…", 90))
                        runCatching {
                            programCount = importXmltv(providerId, cipher.decrypt(extra.url))
                            refreshedEpg = true
                            curationDao.markExtraEpgSourceSynced(extra.id, System.currentTimeMillis())
                        }.onFailure { warnings += "EPG ${extra.name}: ${syncError(it)}" }
                    }
                    applyManualEpgOverrides(providerId)
                }
            } else {
                applyManualEpgOverrides(providerId)
            }

            val liveCount = catalogDao.countChannels(providerId)
            val movieCount = catalogDao.countMovies(providerId)
            val seriesCount = catalogDao.countSeries(providerId)
            val now = System.currentTimeMillis()
            val prev = userStateDao.getSyncState(providerId)
            userStateDao.upsertSyncState(
                SyncStateEntity(
                    providerId = providerId,
                    lastCatalogSyncMs = now,
                    lastEpgSyncMs = if (refreshedEpg) now else (prev?.lastEpgSyncMs ?: 0L),
                    liveCount = liveCount,
                    movieCount = movieCount,
                    seriesCount = seriesCount,
                    programCount = programCount,
                    lastError = warnings.takeIf { it.isNotEmpty() }?.joinToString(" | ")
                )
            )
            onProgress(SyncProgress("Concluído", 100))

            SyncSummary(
                liveCount = liveCount,
                movieCount = movieCount,
                seriesCount = seriesCount,
                programCount = programCount,
                warnings = warnings
            )
        }.onFailure { if (it is CancellationException) throw it }

    private suspend fun protectLegacyCredentials(provider: ProviderEntity): ProviderEntity {
        fun protect(value: String): String = when {
            value.isBlank() || value.startsWith("enc:v1:") -> value
            else -> cipher.encrypt(cipher.decrypt(value).also { check(it.isNotEmpty()) })
        }
        val updated = if (provider.type == ProviderType.M3U) {
            val url = protect(provider.m3uUrl)
            provider.copy(m3uUrl = url, serverUrl = url, epgUrl = protect(provider.epgUrl))
        } else {
            provider.copy(encryptedPassword = protect(provider.encryptedPassword), epgUrl = protect(provider.epgUrl))
        }
        if (updated != provider) providerDao.update(updated)
        for (source in curationDao.getLegacyExtraEpgSources(provider.id)) {
            curationDao.protectExtraEpgSource(source.id, protect(source.url))
        }
        return updated
    }

    private suspend fun syncXtreamCatalog(
        provider: ProviderEntity,
        password: String,
        warnings: MutableList<String>,
        onProgress: suspend (SyncProgress) -> Unit
    ): ProviderEntity = coroutineScope {
        val apiUrl = StreamUrlBuilder.playerApiUrl(provider.serverUrl)
        val pid = provider.id
        var updatedProvider = provider

        // 1. Fetch account info + all 3 category lists in parallel (1 network RTT instead of 4!)
        onProgress(SyncProgress("Verificando conta e categorias…", 12))
        val authDef = async {
            runCatching {
                xtreamApi.authenticate(apiUrl, provider.username, password)
            }
        }
        val liveCatsDef = async {
            runCatching {
                xtreamApi.downloadCategories(apiUrl, provider.username, password, "get_live_categories")
                    .use { XtreamStreamingParser.parseCategories(it.byteStream()) }
            }
        }
        val vodCatsDef = async {
            runCatching {
                xtreamApi.downloadCategories(apiUrl, provider.username, password, "get_vod_categories")
                    .use { XtreamStreamingParser.parseCategories(it.byteStream()) }
            }
        }
        val seriesCatsDef = async {
            runCatching {
                xtreamApi.downloadCategories(apiUrl, provider.username, password, "get_series_categories")
                    .use { XtreamStreamingParser.parseCategories(it.byteStream()) }
            }
        }

        authDef.await().onSuccess { auth ->
            check(auth.userInfo?.auth == 1) { "O servidor não autorizou a sincronização." }
            requireNotNull(auth.userInfo).let { u ->
                updatedProvider = updatedProvider.copy(
                    accountStatus = u.status.ifBlank { updatedProvider.accountStatus },
                    expDateEpochSec = u.expDate,
                    activeConnections = u.activeCons,
                    maxConnections = u.maxConnections.coerceAtLeast(1),
                    serverTimezone = auth.serverInfo?.timezone?.ifBlank { updatedProvider.serverTimezone }
                        ?: updatedProvider.serverTimezone
                )
                providerDao.update(updatedProvider)
            }
        }.onFailure { warnings += "Conta: ${syncError(it)}" }

        val liveCatsResult = liveCatsDef.await()
        val vodCatsResult = vodCatsDef.await()
        val seriesCatsResult = seriesCatsDef.await()

        var successfulCatalogs = 0
        val previousEpg = catalogDao.getChannelEpgMatchRows(pid).associate { it.streamId to it.epgChannelId }
        val liveCatEntities = liveCatsResult.getOrNull()?.mapIndexed { idx, c ->
            CategoryEntity(pid, ContentType.LIVE, c.categoryId, c.categoryName.ifBlank { "Sem categoria" }, idx)
        }
        val vodCatEntities = vodCatsResult.getOrNull()?.mapIndexed { idx, c ->
            CategoryEntity(pid, ContentType.MOVIE, c.categoryId, c.categoryName.ifBlank { "Sem categoria" }, idx)
        }
        val seriesCatEntities = seriesCatsResult.getOrNull()?.mapIndexed { idx, c ->
            CategoryEntity(pid, ContentType.SERIES, c.categoryId, c.categoryName.ifBlank { "Sem categoria" }, idx)
        }

        val vodCatNames = vodCatEntities?.associate { it.categoryId to it.name }.orEmpty()
        val seriesCatNames = seriesCatEntities?.associate { it.categoryId to it.name }.orEmpty()

        // 2. Download & stream-parse Live and Series in parallel while streaming VOD directly into SQLite!
        // Peak RAM stays tiny even for 40k+ movies on 1GB Android TV sticks.
        onProgress(SyncProgress("Baixando catálogo em paralelo…", 26))

        val liveFetchDef = async {
            runCatching {
                val cats = liveCatEntities ?: liveCatsResult.getOrThrow().mapIndexed { idx, c ->
                    CategoryEntity(pid, ContentType.LIVE, c.categoryId, c.categoryName.ifBlank { "Sem categoria" }, idx)
                }
                val parsed = ArrayList<ChannelEntity>(1_024)
                var idx = 0
                xtreamApi.downloadLiveStreams(apiUrl, provider.username, password).use { body ->
                    XtreamStreamingParser.parseLiveStreams(body.byteStream()) { s ->
                        idx++
                        parsed.add(
                            ChannelEntity(
                                providerId = pid,
                                streamId = s.streamId,
                                channelNumber = if (s.num > 0) s.num else idx,
                                name = s.name.ifBlank { "Canal ${s.streamId}" },
                                logoUrl = s.streamIcon,
                                categoryId = s.categoryId,
                                epgChannelId = s.epgChannelId.ifBlank { previousEpg[s.streamId].orEmpty() },
                                normalizedName = ChannelNameNormalizer.normalize(s.name),
                                hasCatchup = s.tvArchive == 1 && s.tvArchiveDuration > 0,
                                catchupDays = s.tvArchiveDuration,
                                directUrl = cipher.encrypt(s.directSource),
                                addedEpochSec = s.added
                            )
                        )
                    }
                }
                cats to parsed
            }
        }

        val seriesFetchDef = async {
            runCatching {
                val cats = seriesCatEntities ?: seriesCatsResult.getOrThrow().mapIndexed { idx, c ->
                    CategoryEntity(pid, ContentType.SERIES, c.categoryId, c.categoryName.ifBlank { "Sem categoria" }, idx)
                }
                val parsed = ArrayList<SeriesEntity>(1_024)
                xtreamApi.downloadSeries(apiUrl, provider.username, password).use { body ->
                    XtreamStreamingParser.parseSeries(body.byteStream()) { s ->
                        val rawName = s.name.ifBlank { "Série ${s.seriesId}" }
                        val cleaned = MetadataCleaner.clean(
                            rawTitle = rawName,
                            categoryName = seriesCatNames[s.categoryId].orEmpty(),
                            releaseDate = s.releaseDate,
                            rawGenre = s.genre
                        )
                        parsed.add(
                            SeriesEntity(
                                providerId = pid,
                                seriesId = s.seriesId,
                                name = rawName,
                                posterUrl = s.cover,
                                backdropUrl = s.backdropPath.firstOrNull().orEmpty(),
                                categoryId = s.categoryId,
                                rating = if (s.rating > 0.0) s.rating else s.rating5Based * 2.0,
                                lastModifiedEpochSec = s.lastModified,
                                plot = s.plot,
                                cast = s.cast,
                                director = s.director,
                                genre = cleaned.normalizedGenre.ifBlank { s.genre },
                                releaseDate = s.releaseDate,
                                youtubeTrailer = s.youtubeTrailer,
                                episodeRunTimeMin = s.episodeRunTime,
                                cleanTitle = cleaned.cleanTitle,
                                detectedYear = cleaned.detectedYear,
                                audioTag = cleaned.audioTag,
                                qualityTag = cleaned.qualityTag
                            )
                        )
                    }
                }
                cats to parsed
            }
        }

        // Stream VOD (largest payload) in bounded RAM chunks so we never hold a SQLite write lock over network I/O
        runCatching {
            val cats = vodCatEntities ?: vodCatsResult.getOrThrow().mapIndexed { idx, c ->
                CategoryEntity(pid, ContentType.MOVIE, c.categoryId, c.categoryName.ifBlank { "Sem categoria" }, idx)
            }
            require(pid > 0L)
            val preservedDetails = catalogDao.getLoadedMovieDetails(pid).associateBy { it.streamId }
            val batch = ArrayList<MovieEntity>(VOD_COMMIT_BATCH_SIZE)
            // Drop any staging rows left by process death. Readers only query positive provider IDs.
            catalogDao.deleteAllMovies(-pid)
            try {
                xtreamApi.downloadVodStreams(apiUrl, provider.username, password).use { body ->
                    XtreamStreamingParser.parseVodStreams(body.byteStream()) { m ->
                        val prev = preservedDetails[m.streamId]
                        val rawName = m.name.ifBlank { "Filme ${m.streamId}" }
                        val cleaned = MetadataCleaner.clean(
                            rawTitle = rawName,
                            categoryName = vodCatNames[m.categoryId].orEmpty(),
                            releaseDate = prev?.releaseDate.orEmpty(),
                            rawGenre = prev?.genre.orEmpty()
                        )
                        batch.add(
                            MovieEntity(
                                providerId = -pid,
                                streamId = m.streamId,
                                name = rawName,
                                posterUrl = m.streamIcon,
                                backdropUrl = prev?.backdropUrl.orEmpty(),
                                categoryId = m.categoryId,
                                containerExtension = m.containerExtension.ifBlank { "mp4" },
                                directUrl = cipher.encrypt(m.directSource),
                                rating = if (m.rating > 0.0) m.rating else m.rating5Based * 2.0,
                                addedEpochSec = m.added,
                                plot = prev?.plot.orEmpty(),
                                cast = prev?.cast.orEmpty(),
                                director = prev?.director.orEmpty(),
                                genre = cleaned.normalizedGenre.ifBlank { prev?.genre.orEmpty() },
                                releaseDate = prev?.releaseDate.orEmpty(),
                                durationSecs = prev?.durationSecs ?: 0,
                                youtubeTrailer = prev?.youtubeTrailer.orEmpty(),
                                detailsLoaded = prev != null,
                                cleanTitle = cleaned.cleanTitle,
                                detectedYear = cleaned.detectedYear,
                                audioTag = cleaned.audioTag,
                                qualityTag = cleaned.qualityTag
                            )
                        )
                        if (batch.size >= VOD_COMMIT_BATCH_SIZE) {
                            catalogDao.upsertMovies(batch)
                            batch.clear()
                        }
                    }
                }
                db.withTransaction {
                    catalogDao.deleteCategories(pid, ContentType.MOVIE)
                    catalogDao.upsertCategories(cats)
                    catalogDao.deleteAllMovies(pid)
                    catalogDao.publishStagedMovies(pid)
                    if (batch.isNotEmpty()) catalogDao.upsertMovies(batch.map { it.copy(providerId = pid) })
                }
            } catch (failure: Throwable) {
                withContext(kotlinx.coroutines.NonCancellable) { catalogDao.deleteAllMovies(-pid) }
                throw failure
            }
            successfulCatalogs++
        }.onFailure { warnings += "Filmes: ${syncError(it)}" }

        // Commit Live TV in a single atomic transaction
        onProgress(SyncProgress("Salvando canais e séries…", 58))
        liveFetchDef.await().onSuccess { (cats, channels) ->
            val existingIds = catalogDao.getChannelIds(pid).toHashSet()
            val newIds = HashSet<Long>(channels.size)
            channels.forEach { newIds.add(it.streamId) }
            val toDelete = existingIds.filter { it !in newIds }
            db.withTransaction {
                catalogDao.deleteCategories(pid, ContentType.LIVE)
                catalogDao.upsertCategories(cats)
                channels.chunked(DB_BATCH_SIZE).forEach { catalogDao.upsertChannels(it) }
                if (toDelete.isNotEmpty()) {
                    toDelete.chunked(DELETE_CHUNK_SIZE).forEach { catalogDao.deleteChannelsByIds(pid, it) }
                }
            }
            successfulCatalogs++
        }.onFailure { warnings += "TV ao vivo: ${syncError(it)}" }

        // Commit Series in a single atomic transaction
        seriesFetchDef.await().onSuccess { (cats, seriesList) ->
            val existingIds = catalogDao.getSeriesIds(pid).toHashSet()
            val newIds = HashSet<Long>(seriesList.size)
            seriesList.forEach { newIds.add(it.seriesId) }
            val toDelete = existingIds.filter { it !in newIds }
            db.withTransaction {
                catalogDao.deleteCategories(pid, ContentType.SERIES)
                catalogDao.upsertCategories(cats)
                seriesList.chunked(DB_BATCH_SIZE).forEach { catalogDao.upsertSeries(it) }
                if (toDelete.isNotEmpty()) {
                    toDelete.chunked(DELETE_CHUNK_SIZE).forEach {
                        catalogDao.deleteEpisodesForSeriesIds(pid, it)
                        catalogDao.deleteSeriesByIds(pid, it)
                    }
                }
            }
            successfulCatalogs++
        }.onFailure { warnings += "Séries: ${syncError(it)}" }

        check(successfulCatalogs > 0) { "Nenhum catálogo válido recebido do servidor Xtream." }
        updatedProvider
    }

    private suspend fun syncM3uCatalog(
        provider: ProviderEntity,
        onProgress: suspend (SyncProgress) -> Unit
    ): ProviderEntity {
        onProgress(SyncProgress("Baixando lista M3U…", 25))
        val body = xtreamApi.downloadRaw(cipher.decrypt(provider.m3uUrl))
        val liveEntries = mutableListOf<M3uEntry>()
        val movieEntries = mutableListOf<M3uEntry>()
        val seriesEntries = mutableListOf<M3uEntry>()

        val detectedEpg = body.use { resp ->
            resp.byteStream().use { stream ->
                M3uParser.parseStreaming(stream) { entry ->
                    when (entry.kind) {
                        M3uEntryKind.LIVE -> liveEntries += entry
                        M3uEntryKind.MOVIE -> movieEntries += entry
                        M3uEntryKind.SERIES -> seriesEntries += entry
                    }
                }
            }
        }

        require(liveEntries.isNotEmpty() || movieEntries.isNotEmpty() || seriesEntries.isNotEmpty()) {
            "A lista M3U não contém itens válidos."
        }
        var updatedProvider = provider
        if (provider.epgUrl.isBlank() && !detectedEpg.isNullOrBlank()) {
            updatedProvider = provider.copy(epgUrl = cipher.encrypt(StreamUrlBuilder.sourceUrl(detectedEpg)))
            providerDao.update(updatedProvider)
        }

        onProgress(SyncProgress("Salvando itens da lista…", 55))
        val pid = provider.id
        val nowSec = System.currentTimeMillis() / 1000L

        val previousEpg = catalogDao.getChannelEpgMatchRows(pid).associate { it.streamId to it.epgChannelId }
        val liveGroups = liveEntries.map { it.groupTitle }.distinct()
        val liveCatMap = liveGroups.mapIndexed { i, g -> g to "m3u_live_$i" }.toMap()
        val liveCats = liveGroups.mapIndexed { i, g -> CategoryEntity(pid, ContentType.LIVE, "m3u_live_$i", g, i) }
        val channels = liveEntries.mapIndexed { idx, e ->
            val streamId = stableId(e.url)
            ChannelEntity(
                providerId = pid,
                streamId = streamId,
                channelNumber = idx + 1,
                name = e.title,
                logoUrl = e.tvgLogo,
                categoryId = liveCatMap[e.groupTitle].orEmpty(),
                epgChannelId = e.tvgId.ifBlank { previousEpg[streamId].orEmpty() },
                normalizedName = ChannelNameNormalizer.normalize(e.tvgName.ifBlank { e.title }),
                hasCatchup = e.catchup.isNotBlank() && e.catchupDays > 0,
                catchupDays = e.catchupDays,
                directUrl = cipher.encrypt(e.url),
                userAgent = e.userAgent,
                referrer = e.referrer?.let(cipher::encrypt),
                addedEpochSec = nowSec
            )
        }

        val movieGroups = movieEntries.map { it.groupTitle }.distinct()
        val movieCatMap = movieGroups.mapIndexed { i, g -> g to "m3u_mov_$i" }.toMap()
        val movieCats = movieGroups.mapIndexed { i, g -> CategoryEntity(pid, ContentType.MOVIE, "m3u_mov_$i", g, i) }
        val movies = movieEntries.map { e ->
            val cleaned = MetadataCleaner.clean(rawTitle = e.title, categoryName = e.groupTitle)
            MovieEntity(
                providerId = pid,
                streamId = stableId(e.url),
                name = e.title,
                posterUrl = e.tvgLogo,
                categoryId = movieCatMap[e.groupTitle].orEmpty(),
                directUrl = cipher.encrypt(e.url),
                addedEpochSec = nowSec,
                cleanTitle = cleaned.cleanTitle,
                detectedYear = cleaned.detectedYear,
                audioTag = cleaned.audioTag,
                qualityTag = cleaned.qualityTag
            )
        }

        val seriesGroups = seriesEntries.map { it.groupTitle }.distinct()
        val seriesCatMap = seriesGroups.mapIndexed { i, g -> g to "m3u_ser_$i" }.toMap()
        val seriesCats = seriesGroups.mapIndexed { i, g -> CategoryEntity(pid, ContentType.SERIES, "m3u_ser_$i", g, i) }
        val groupedSeries = seriesEntries.groupBy { extractSeriesBaseTitle(it.title) }
        val seriesList = mutableListOf<SeriesEntity>()
        val episodesList = mutableListOf<EpisodeEntity>()
        for ((seriesTitle, eps) in groupedSeries) {
            val sid = stableId("series:$seriesTitle")
            val first = eps.first()
            val cleaned = MetadataCleaner.clean(rawTitle = seriesTitle, categoryName = first.groupTitle)
            seriesList += SeriesEntity(
                providerId = pid,
                seriesId = sid,
                name = seriesTitle,
                posterUrl = first.tvgLogo,
                categoryId = seriesCatMap[first.groupTitle].orEmpty(),
                lastModifiedEpochSec = nowSec,
                cleanTitle = cleaned.cleanTitle,
                detectedYear = cleaned.detectedYear,
                audioTag = cleaned.audioTag,
                qualityTag = cleaned.qualityTag
            )
            eps.forEachIndexed { idx, ep ->
                val (seasonNum, epNum) = extractSeasonEpisode(ep.title, idx + 1)
                episodesList += EpisodeEntity(
                    providerId = pid,
                    episodeId = stableId(ep.url),
                    seriesId = sid,
                    seasonNumber = seasonNum,
                    episodeNumber = epNum,
                    title = ep.title,
                    directUrl = cipher.encrypt(ep.url),
                    posterUrl = ep.tvgLogo
                )
            }
        }

        db.withTransaction {
            catalogDao.deleteCategories(pid, ContentType.LIVE)
            catalogDao.deleteCategories(pid, ContentType.MOVIE)
            catalogDao.deleteCategories(pid, ContentType.SERIES)
            catalogDao.upsertCategories(liveCats + movieCats + seriesCats)

            val prevChanIds = catalogDao.getChannelIds(pid).toHashSet()
            val newChanIds = channels.mapTo(HashSet(channels.size)) { it.streamId }
            channels.chunked(DB_BATCH_SIZE).forEach { catalogDao.upsertChannels(it) }
            prevChanIds.filter { it !in newChanIds }.chunked(DELETE_CHUNK_SIZE).forEach { catalogDao.deleteChannelsByIds(pid, it) }

            val prevMovIds = catalogDao.getMovieIds(pid).toHashSet()
            val newMovIds = movies.mapTo(HashSet(movies.size)) { it.streamId }
            movies.chunked(DB_BATCH_SIZE).forEach { catalogDao.upsertMovies(it) }
            prevMovIds.filter { it !in newMovIds }.chunked(DELETE_CHUNK_SIZE).forEach { catalogDao.deleteMoviesByIds(pid, it) }

            val prevSerIds = catalogDao.getSeriesIds(pid).toHashSet()
            val newSerIds = seriesList.mapTo(HashSet(seriesList.size)) { it.seriesId }
            seriesList.chunked(DB_BATCH_SIZE).forEach { catalogDao.upsertSeries(it) }
            prevSerIds.filter { it !in newSerIds }.chunked(DELETE_CHUNK_SIZE).forEach { catalogDao.deleteSeriesByIds(pid, it) }
            // An M3U is a complete snapshot, including episodes removed from surviving series.
            catalogDao.deleteAllEpisodes(pid)
            episodesList.chunked(DB_BATCH_SIZE).forEach { catalogDao.upsertEpisodes(it) }
        }
        return updatedProvider
    }

    suspend fun importXmltv(providerId: Long, epgUrl: String): Int = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cacheKey = "$providerId|${stableId(epgUrl)}"
        val existingCount = epgDao.countForProvider(providerId)
        val cachedHeaders = if (existingCount > 0) epgHttpCache[cacheKey] else null

        val response = xtreamApi.downloadRawConditional(
            url = epgUrl,
            ifNoneMatch = cachedHeaders?.etag,
            ifModifiedSince = cachedHeaders?.lastModified
        )

        if (response.code() == 304 && existingCount > 0) {
            response.errorBody()?.close()
            return@withContext existingCount
        }
        if (!response.isSuccessful) {
            response.errorBody()?.close()
            error("HTTP ${response.code()} ao baixar EPG.")
        }
        val body = response.body() ?: error("Resposta vazia do EPG.")

        val newEtag = response.headers()["ETag"]
        val newLastModified = response.headers()["Last-Modified"]
        // Short large-batch transactions so SQLite write locks are never held across slow network I/O
        val stats = body.use { respBody ->
            respBody.byteStream().use { stream ->
                XmltvImporter.importStreamSuspend(
                    rawStream = stream,
                    nowEpochMs = now,
                    batchSize = EPG_BATCH_SIZE
                ) { batch ->
                    val entities = batch.map { p ->
                        ProgramEntity(
                            providerId = providerId,
                            channelEpgId = p.channelId,
                            startEpochMs = p.startEpochMs,
                            endEpochMs = p.endEpochMs,
                            title = p.title,
                            description = p.description,
                            category = p.category
                        )
                    }
                    db.withTransaction { epgDao.upsertPrograms(entities) }
                }
            }
        }

        check(stats.totalImported > 0) { "Guia sem programas no período." }
        val manualOverrides = curationDao.getManualEpgMappings(providerId).associateBy { it.streamId }
        val channelRows = catalogDao.getChannelEpgMatchRows(providerId)
        val availableXmltvIds = stats.channelDisplayNames.values.toHashSet()
        db.withTransaction {
            for (ch in channelRows) {
                val manual = manualOverrides[ch.streamId]
                if (manual != null) {
                    if (ch.epgChannelId != manual.epgChannelId) {
                        catalogDao.updateChannelEpgId(providerId, ch.streamId, manual.epgChannelId)
                    }
                    continue
                }
                val hasExact = ch.epgChannelId.isNotBlank() &&
                    (availableXmltvIds.isEmpty() || ch.epgChannelId in availableXmltvIds)
                if (!hasExact && ch.normalizedName.isNotBlank()) {
                    val matchedId = stats.channelDisplayNames[ch.normalizedName]
                    if (!matchedId.isNullOrBlank() && matchedId != ch.epgChannelId) {
                        catalogDao.updateChannelEpgId(providerId, ch.streamId, matchedId)
                    }
                }
            }

            epgDao.pruneOutsideWindow(
                providerId = providerId,
                minEpochMs = now - XmltvImporter.RETENTION_PAST_MS,
                maxEpochMs = now + XmltvImporter.RETENTION_FUTURE_MS
            )
        }
        if (newEtag.isNullOrBlank() && newLastModified.isNullOrBlank()) {
            epgHttpCache.remove(cacheKey)
        } else {
            epgHttpCache[cacheKey] = EpgHttpCache(newEtag, newLastModified)
        }
        epgDao.countForProvider(providerId)
    }

    private suspend fun applyManualEpgOverrides(providerId: Long) {
        val overrides = curationDao.getManualEpgMappings(providerId)
        if (overrides.isEmpty()) return
        db.withTransaction {
            for (m in overrides) {
                catalogDao.updateChannelEpgId(providerId, m.streamId, m.epgChannelId)
            }
        }
    }

    suspend fun fetchShortEpgFallback(provider: ProviderEntity, channel: ChannelEntity): List<ProgramEntity> =
        withContext(Dispatchers.IO) {
            if (provider.type != ProviderType.XTREAM) return@withContext emptyList()
            runCatching {
                val password = cipher.decrypt(provider.encryptedPassword)
                val resp = xtreamApi.getShortEpg(
                    url = StreamUrlBuilder.playerApiUrl(provider.serverUrl),
                    username = provider.username,
                    password = password,
                    streamId = channel.streamId,
                    limit = 6
                )
                val epgKey = channel.epgChannelId.ifBlank { "stream_${channel.streamId}" }
                val entities = resp.epgListings.mapNotNull { item ->
                    if (item.startTimestamp <= 0L || item.stopTimestamp <= item.startTimestamp) return@mapNotNull null
                    ProgramEntity(
                        providerId = provider.id,
                        channelEpgId = epgKey,
                        startEpochMs = item.startTimestamp * 1000L,
                        endEpochMs = item.stopTimestamp * 1000L,
                        title = decodeMaybeBase64(item.title).ifBlank { "Sem título" },
                        description = decodeMaybeBase64(item.description)
                    )
                }
                if (entities.isNotEmpty()) {
                    db.withTransaction {
                        if (channel.epgChannelId.isBlank()) {
                            catalogDao.updateChannelEpgId(provider.id, channel.streamId, epgKey)
                        }
                        epgDao.upsertPrograms(entities)
                    }
                }
                entities
            }.getOrDefault(emptyList())
        }

    suspend fun loadMovieDetails(providerId: Long, streamId: Long): MovieEntity? = withContext(Dispatchers.IO) {
        val current = catalogDao.getMovie(providerId, streamId) ?: return@withContext null
        if (current.detailsLoaded) return@withContext current
        val provider = providerDao.getById(providerId) ?: return@withContext current
        if (provider.type != ProviderType.XTREAM) return@withContext current

        runCatching {
            val password = cipher.decrypt(provider.encryptedPassword)
            val resp = xtreamApi.getVodInfo(
                url = StreamUrlBuilder.playerApiUrl(provider.serverUrl),
                username = provider.username,
                password = password,
                vodId = streamId
            )
            val info = resp.parsedInfo()
            val cleaned = MetadataCleaner.clean(
                rawTitle = current.name,
                releaseDate = info.releaseDate.ifBlank { current.releaseDate },
                rawGenre = info.genre.ifBlank { current.genre }
            )
            val updated = current.copy(
                plot = info.plot.ifBlank { current.plot },
                cast = info.cast.ifBlank { current.cast },
                director = info.director.ifBlank { current.director },
                genre = cleaned.normalizedGenre.ifBlank { info.genre.ifBlank { current.genre } },
                releaseDate = info.releaseDate.ifBlank { current.releaseDate },
                durationSecs = if (info.durationSecs > 0) info.durationSecs else current.durationSecs,
                rating = if (info.rating > 0.0) info.rating else current.rating,
                backdropUrl = info.backdropUrl.ifBlank { current.backdropUrl },
                posterUrl = current.posterUrl.ifBlank { info.posterUrl },
                youtubeTrailer = info.youtubeTrailer.ifBlank { current.youtubeTrailer },
                detailsLoaded = true,
                cleanTitle = cleaned.cleanTitle,
                detectedYear = if (cleaned.detectedYear > 0) cleaned.detectedYear else current.detectedYear,
                audioTag = current.audioTag.ifBlank { cleaned.audioTag },
                qualityTag = current.qualityTag.ifBlank { cleaned.qualityTag }
            )
            catalogDao.upsertMovies(listOf(updated))
            updated
        }.getOrDefault(current)
    }

    suspend fun loadSeriesEpisodes(providerId: Long, seriesId: Long): List<EpisodeEntity> = withContext(Dispatchers.IO) {
        val existing = catalogDao.getEpisodes(providerId, seriesId)
        val provider = providerDao.getById(providerId) ?: return@withContext existing
        if (provider.type != ProviderType.XTREAM) return@withContext existing

        runCatching {
            val password = cipher.decrypt(provider.encryptedPassword)
            val resp = xtreamApi.getSeriesInfo(
                url = StreamUrlBuilder.playerApiUrl(provider.serverUrl),
                username = provider.username,
                password = password,
                seriesId = seriesId
            )
            val parsed = resp.parsedEpisodes()
            if (parsed.isNotEmpty()) {
                val entities = parsed.map { ep ->
                    EpisodeEntity(
                        providerId = providerId,
                        episodeId = ep.episodeId,
                        seriesId = seriesId,
                        seasonNumber = ep.seasonNumber,
                        episodeNumber = ep.episodeNumber,
                        title = ep.title.ifBlank { "Episódio ${ep.episodeNumber}" },
                        containerExtension = ep.containerExtension,
                        plot = ep.plot,
                        durationSecs = ep.durationSecs,
                        posterUrl = ep.posterUrl
                    )
                }
                db.withTransaction {
                    catalogDao.deleteEpisodesForSeries(providerId, seriesId)
                    catalogDao.upsertEpisodes(entities)
                }
                entities
            } else {
                existing
            }
        }.getOrDefault(existing)
    }

    private fun resolveEpgUrl(provider: ProviderEntity): String {
        if (provider.epgUrl.isNotBlank()) return cipher.decrypt(provider.epgUrl)
        if (provider.type == ProviderType.XTREAM) {
            val password = cipher.decrypt(provider.encryptedPassword)
            return StreamUrlBuilder.xmltvUrl(provider.serverUrl, provider.username, password)
        }
        return ""
    }

    private fun syncError(error: Throwable): String = when (error) {
        is CancellationException -> throw error
        is retrofit2.HttpException -> "HTTP ${error.code()}"
        is java.net.SocketTimeoutException -> "Tempo de conexão esgotado."
        is java.io.IOException -> "Falha ao receber dados."
        else -> "Não foi possível importar os dados."
    }

    private fun decodeMaybeBase64(raw: String): String {
        if (raw.isBlank()) return ""
        return runCatching {
            val decoded = Base64.decode(raw, Base64.DEFAULT)
            val str = String(decoded, Charsets.UTF_8)
            if (str.any { it.code < 9 }) raw else str
        }.getOrDefault(raw)
    }

    private fun stableId(seed: String): Long {
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
        var value = 0L
        for (i in 0 until 8) {
            value = (value shl 8) or (digest[i].toLong() and 0xFF)
        }
        return value and Long.MAX_VALUE
    }

    private fun extractSeriesBaseTitle(title: String): String =
        SERIES_BASE_TITLE_REGEX.replace(title, "")
            .trim()
            .ifBlank { title }

    private fun extractSeasonEpisode(title: String, fallbackEp: Int): Pair<Int, Int> {
        val match = SEASON_EPISODE_REGEX.find(title)
        return if (match != null) {
            (match.groupValues[1].toIntOrNull() ?: 1) to (match.groupValues[2].toIntOrNull() ?: fallbackEp)
        } else {
            1 to fallbackEp
        }
    }

    companion object {
        private const val DB_BATCH_SIZE = 2_500
        private const val VOD_COMMIT_BATCH_SIZE = 6_000
        private const val EPG_BATCH_SIZE = 8_000
        private const val DELETE_CHUNK_SIZE = 500
        private val SERIES_BASE_TITLE_REGEX = Regex("""\s*[-–]?\s*S\d{1,2}\s*E\d{1,3}.*$""", RegexOption.IGNORE_CASE)
        private val SEASON_EPISODE_REGEX = Regex("""S(\d{1,2})\s*E(\d{1,3})""", RegexOption.IGNORE_CASE)
    }
}

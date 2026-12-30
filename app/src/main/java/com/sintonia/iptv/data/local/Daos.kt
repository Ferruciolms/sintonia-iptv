package com.sintonia.iptv.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class CategoryCountRow(
    val categoryId: String,
    val count: Int
)

data class ChannelEpgMatchRow(
    val streamId: Long,
    val epgChannelId: String,
    val normalizedName: String
)

data class MovieDetailsPreservationRow(
    val streamId: Long,
    val backdropUrl: String,
    val plot: String,
    val cast: String,
    val director: String,
    val genre: String,
    val releaseDate: String,
    val durationSecs: Int,
    val youtubeTrailer: String
)

@Dao
interface ProviderDao {
    @Query("SELECT * FROM providers ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<ProviderEntity>>

    @Query("SELECT * FROM providers ORDER BY createdAt ASC")
    suspend fun getAll(): List<ProviderEntity>

    @Query("SELECT * FROM providers WHERE id = :id")
    suspend fun getById(id: Long): ProviderEntity?

    @Query("SELECT * FROM providers WHERE id = :id")
    fun observeById(id: Long): Flow<ProviderEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(provider: ProviderEntity): Long

    @Update
    suspend fun update(provider: ProviderEntity)

    @Query("DELETE FROM providers WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles WHERE isDeleted = 0 ORDER BY id ASC")
    fun observeProfiles(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles WHERE isDeleted = 0 ORDER BY id ASC")
    suspend fun getProfiles(): List<ProfileEntity>

    @Query("SELECT * FROM profiles")
    suspend fun getAllProfilesIncludingDeleted(): List<ProfileEntity>

    @Query("SELECT * FROM profiles WHERE id = :id")
    suspend fun getById(id: Long): ProfileEntity?

    @Query("SELECT * FROM profiles WHERE uuid = :uuid")
    suspend fun getByUuid(uuid: String): ProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: ProfileEntity): Long

    @Update
    suspend fun update(profile: ProfileEntity)

    @Query("UPDATE profiles SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id AND id != 1")
    suspend fun softDelete(id: Long, updatedAt: Long = System.currentTimeMillis())
}

@Dao
interface CurationDao {
    // --- Category preferences ---
    @Query(
        """
        SELECT * FROM category_preferences
        WHERE providerId = :providerId AND profileId = :profileId AND contentType = :contentType
        """
    )
    fun observeCategoryPreferences(
        providerId: Long,
        profileId: Long,
        contentType: String
    ): Flow<List<CategoryPreferenceEntity>>

    @Query("SELECT * FROM category_preferences WHERE providerId = :providerId AND profileId = :profileId")
    suspend fun getCategoryPreferences(providerId: Long, profileId: Long): List<CategoryPreferenceEntity>

    @Query("SELECT * FROM category_preferences")
    suspend fun getAllCategoryPreferences(): List<CategoryPreferenceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategoryPreference(pref: CategoryPreferenceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategoryPreferences(prefs: List<CategoryPreferenceEntity>)

    // --- Channel locks ---
    @Query("SELECT * FROM channel_locks WHERE providerId = :providerId AND isLocked = 1")
    fun observeLockedChannels(providerId: Long): Flow<List<ChannelLockEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChannelLock(lock: ChannelLockEntity)

    // --- Extra EPG sources ---
    @Query("SELECT * FROM extra_epg_sources WHERE providerId = :providerId ORDER BY id ASC")
    fun observeExtraEpgSources(providerId: Long): Flow<List<ExtraEpgSourceEntity>>

    @Query("SELECT * FROM extra_epg_sources WHERE providerId = :providerId AND enabled = 1 ORDER BY id ASC")
    suspend fun getEnabledExtraEpgSources(providerId: Long): List<ExtraEpgSourceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExtraEpgSource(source: ExtraEpgSourceEntity): Long

    @Query("SELECT * FROM extra_epg_sources WHERE providerId = :providerId AND url NOT LIKE 'enc:v1:%'")
    suspend fun getLegacyExtraEpgSources(providerId: Long): List<ExtraEpgSourceEntity>

    @Query("UPDATE extra_epg_sources SET url = :url WHERE id = :id")
    suspend fun protectExtraEpgSource(id: Long, url: String)

    @Query("UPDATE extra_epg_sources SET enabled = :enabled WHERE id = :id")
    suspend fun setExtraEpgSourceEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE extra_epg_sources SET lastSyncedMs = :syncedMs WHERE id = :id")
    suspend fun markExtraEpgSourceSynced(id: Long, syncedMs: Long)

    @Query("DELETE FROM extra_epg_sources WHERE id = :id")
    suspend fun deleteExtraEpgSource(id: Long)

    // --- Manual EPG mappings ---
    @Query("SELECT * FROM manual_epg_mappings WHERE providerId = :providerId")
    suspend fun getManualEpgMappings(providerId: Long): List<ManualEpgMappingEntity>

    @Query("SELECT * FROM manual_epg_mappings WHERE providerId = :providerId")
    fun observeManualEpgMappings(providerId: Long): Flow<List<ManualEpgMappingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertManualEpgMapping(mapping: ManualEpgMappingEntity)

    @Query("DELETE FROM manual_epg_mappings WHERE providerId = :providerId AND streamId = :streamId")
    suspend fun deleteManualEpgMapping(providerId: Long, streamId: Long)

    @Query("DELETE FROM category_preferences WHERE providerId = :providerId")
    suspend fun deleteCategoryPreferencesForProvider(providerId: Long)

    @Query("DELETE FROM channel_locks WHERE providerId = :providerId")
    suspend fun deleteChannelLocksForProvider(providerId: Long)

    @Query("DELETE FROM extra_epg_sources WHERE providerId = :providerId")
    suspend fun deleteExtraEpgSourcesForProvider(providerId: Long)

    @Query("DELETE FROM manual_epg_mappings WHERE providerId = :providerId")
    suspend fun deleteManualEpgMappingsForProvider(providerId: Long)
}

@Dao
interface LibraryDao {
    // --- Watchlist ---
    @Query(
        """
        SELECT * FROM watchlist
        WHERE providerId = :providerId AND profileId = :profileId AND isDeleted = 0
        ORDER BY addedAt DESC
        """
    )
    fun observeWatchlist(providerId: Long, profileId: Long): Flow<List<WatchlistEntity>>

    @Query("SELECT * FROM watchlist WHERE providerId = :providerId AND profileId = :profileId AND isDeleted = 0")
    suspend fun getWatchlist(providerId: Long, profileId: Long): List<WatchlistEntity>

    @Query("SELECT * FROM watchlist")
    suspend fun getAllWatchlistIncludingDeleted(): List<WatchlistEntity>

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM watchlist
            WHERE providerId = :providerId AND profileId = :profileId AND contentType = :contentType AND contentId = :contentId AND isDeleted = 0
        )
        """
    )
    fun observeIsInWatchlist(providerId: Long, profileId: Long, contentType: String, contentId: Long): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchlistItem(item: WatchlistEntity)

    // --- Collections ---
    @Query("SELECT * FROM collections WHERE profileId = :profileId AND isDeleted = 0 ORDER BY createdAt DESC")
    fun observeCollections(profileId: Long): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collections")
    suspend fun getAllCollectionsIncludingDeleted(): List<CollectionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCollection(collection: CollectionEntity)

    @Query("UPDATE collections SET isDeleted = 1, updatedAt = :updatedAt WHERE uuid = :uuid")
    suspend fun softDeleteCollection(uuid: String, updatedAt: Long = System.currentTimeMillis())

    // --- Collection Items ---
    @Query("SELECT * FROM collection_items WHERE collectionUuid = :collectionUuid AND isDeleted = 0 ORDER BY sortOrder ASC")
    fun observeCollectionItems(collectionUuid: String): Flow<List<CollectionItemEntity>>

    @Query("SELECT * FROM collection_items WHERE providerId = :providerId AND contentType = :contentType AND contentId = :contentId AND isDeleted = 0")
    fun observeCollectionsForContent(providerId: Long, contentType: String, contentId: Long): Flow<List<CollectionItemEntity>>

    @Query("SELECT * FROM collection_items")
    suspend fun getAllCollectionItemsIncludingDeleted(): List<CollectionItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCollectionItem(item: CollectionItemEntity)

    // --- Search History ---
    @Query("SELECT * FROM search_history WHERE profileId = :profileId ORDER BY searchedAt DESC LIMIT :limit")
    fun observeSearchHistory(profileId: Long, limit: Int = 10): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchHistory(item: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE profileId = :profileId")
    suspend fun clearSearchHistory(profileId: Long)

    @Query("DELETE FROM watchlist WHERE providerId = :providerId")
    suspend fun deleteWatchlistForProvider(providerId: Long)

    @Query("DELETE FROM collection_items WHERE providerId = :providerId")
    suspend fun deleteCollectionItemsForProvider(providerId: Long)
}

@Dao
interface LanPeerDao {
    @Query("SELECT * FROM lan_paired_peers ORDER BY pairedAt DESC")
    fun observePeers(): Flow<List<LanPairedPeerEntity>>

    @Query("SELECT * FROM lan_paired_peers")
    suspend fun getPeers(): List<LanPairedPeerEntity>

    @Query("SELECT * FROM lan_paired_peers WHERE deviceId = :deviceId")
    suspend fun getPeer(deviceId: String): LanPairedPeerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPeer(peer: LanPairedPeerEntity)

    @Query("DELETE FROM lan_paired_peers WHERE deviceId = :deviceId")
    suspend fun deletePeer(deviceId: String)
}

@Dao
interface CatalogDao {
    // --- Categories ---
    @Query("SELECT * FROM categories WHERE providerId = :providerId AND contentType = :contentType ORDER BY sortOrder ASC, name ASC")
    fun observeCategories(providerId: Long, contentType: String): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE providerId = :providerId")
    suspend fun getAllCategories(providerId: Long): List<CategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategories(items: List<CategoryEntity>)

    @Query("DELETE FROM categories WHERE providerId = :providerId AND contentType = :contentType")
    suspend fun deleteCategories(providerId: Long, contentType: String)

    // --- Channels ---
    @Query("SELECT * FROM channels WHERE providerId = :providerId ORDER BY channelNumber ASC, name ASC")
    fun observeChannels(providerId: Long): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE providerId = :providerId AND categoryId = :categoryId ORDER BY channelNumber ASC, name ASC")
    fun observeChannelsByCategory(providerId: Long, categoryId: String): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE providerId = :providerId ORDER BY channelNumber ASC, name ASC")
    suspend fun getChannels(providerId: Long): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE providerId = :providerId AND categoryId = :categoryId ORDER BY channelNumber ASC, name ASC")
    suspend fun getChannelsByCategory(providerId: Long, categoryId: String): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE providerId = :providerId AND streamId IN (:ids)")
    suspend fun getChannelsByIds(providerId: Long, ids: List<Long>): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE providerId = :providerId AND epgChannelId IN (:epgIds) ORDER BY channelNumber ASC, name ASC")
    suspend fun getChannelsByEpgIds(providerId: Long, epgIds: List<String>): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE providerId = :providerId ORDER BY channelNumber ASC, name ASC LIMIT :limit")
    fun observeChannelsLimited(providerId: Long, limit: Int): Flow<List<ChannelEntity>>

    @Query("SELECT categoryId, COUNT(*) AS count FROM channels WHERE providerId = :providerId GROUP BY categoryId")
    fun observeChannelCountsByCategory(providerId: Long): Flow<List<CategoryCountRow>>

    @Query("SELECT * FROM channels WHERE providerId = :providerId AND streamId = :streamId")
    suspend fun getChannel(providerId: Long, streamId: Long): ChannelEntity?

    @Query("SELECT streamId FROM channels WHERE providerId = :providerId")
    suspend fun getChannelIds(providerId: Long): List<Long>

    @Query("SELECT streamId, epgChannelId, normalizedName FROM channels WHERE providerId = :providerId")
    suspend fun getChannelEpgMatchRows(providerId: Long): List<ChannelEpgMatchRow>

    @Query("SELECT COUNT(*) FROM channels WHERE providerId = :providerId")
    suspend fun countChannels(providerId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChannels(items: List<ChannelEntity>)

    @Query("DELETE FROM channels WHERE providerId = :providerId AND streamId IN (:ids)")
    suspend fun deleteChannelsByIds(providerId: Long, ids: List<Long>)

    @Query("UPDATE channels SET epgChannelId = :epgId WHERE providerId = :providerId AND streamId = :streamId")
    suspend fun updateChannelEpgId(providerId: Long, streamId: Long, epgId: String)

    @Query("DELETE FROM channels WHERE providerId = :providerId")
    suspend fun deleteAllChannels(providerId: Long)

    // --- Movies ---
    @Query("SELECT * FROM movies WHERE providerId = :providerId ORDER BY addedEpochSec DESC, name ASC")
    fun observeMovies(providerId: Long): Flow<List<MovieEntity>>

    @Query("SELECT * FROM movies WHERE providerId = :providerId AND categoryId = :categoryId ORDER BY addedEpochSec DESC, name ASC")
    fun observeMoviesByCategory(providerId: Long, categoryId: String): Flow<List<MovieEntity>>

    @Query("SELECT * FROM movies WHERE providerId = :providerId ORDER BY addedEpochSec DESC LIMIT :limit")
    fun observeRecentMovies(providerId: Long, limit: Int): Flow<List<MovieEntity>>

    @Query("SELECT * FROM movies WHERE providerId = :providerId")
    suspend fun getMovies(providerId: Long): List<MovieEntity>

    @Query("SELECT * FROM movies WHERE providerId = :providerId AND streamId IN (:ids)")
    suspend fun getMoviesByIds(providerId: Long, ids: List<Long>): List<MovieEntity>

    @Query("SELECT categoryId, COUNT(*) AS count FROM movies WHERE providerId = :providerId GROUP BY categoryId")
    fun observeMovieCountsByCategory(providerId: Long): Flow<List<CategoryCountRow>>

    @Query("SELECT * FROM movies WHERE providerId = :providerId AND categoryId IN (:categoryIds) ORDER BY rating DESC LIMIT :limit")
    suspend fun getTopRatedMoviesInCategories(providerId: Long, categoryIds: List<String>, limit: Int): List<MovieEntity>

    @Query(
        """
        SELECT * FROM movies
        WHERE providerId = :providerId
          AND (:categoryId IS NULL OR categoryId = :categoryId)
          AND (:audioTag IS NULL OR audioTag = :audioTag)
        ORDER BY addedEpochSec DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun queryMoviesByRecent(
        providerId: Long,
        categoryId: String?,
        audioTag: String?,
        limit: Int,
        offset: Int
    ): List<MovieEntity>

    @Query(
        """
        SELECT * FROM movies
        WHERE providerId = :providerId
          AND (:categoryId IS NULL OR categoryId = :categoryId)
          AND (:audioTag IS NULL OR audioTag = :audioTag)
        ORDER BY rating DESC, addedEpochSec DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun queryMoviesByRating(
        providerId: Long,
        categoryId: String?,
        audioTag: String?,
        limit: Int,
        offset: Int
    ): List<MovieEntity>

    @Query(
        """
        SELECT * FROM movies
        WHERE providerId = :providerId
          AND (:categoryId IS NULL OR categoryId = :categoryId)
          AND (:audioTag IS NULL OR audioTag = :audioTag)
        ORDER BY detectedYear DESC, addedEpochSec DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun queryMoviesByYear(
        providerId: Long,
        categoryId: String?,
        audioTag: String?,
        limit: Int,
        offset: Int
    ): List<MovieEntity>

    @Query(
        """
        SELECT * FROM movies
        WHERE providerId = :providerId
          AND (:categoryId IS NULL OR categoryId = :categoryId)
          AND (:audioTag IS NULL OR audioTag = :audioTag)
        ORDER BY LOWER(CASE WHEN cleanTitle != '' THEN cleanTitle ELSE name END) ASC, addedEpochSec DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun queryMoviesByTitle(
        providerId: Long,
        categoryId: String?,
        audioTag: String?,
        limit: Int,
        offset: Int
    ): List<MovieEntity>

    suspend fun queryMoviesPaged(
        providerId: Long,
        categoryId: String?,
        audioTag: String?,
        sortKey: String,
        limit: Int,
        offset: Int
    ): List<MovieEntity> = when (sortKey) {
        "RATING" -> queryMoviesByRating(providerId, categoryId, audioTag, limit, offset)
        "YEAR" -> queryMoviesByYear(providerId, categoryId, audioTag, limit, offset)
        "TITLE_AZ" -> queryMoviesByTitle(providerId, categoryId, audioTag, limit, offset)
        else -> queryMoviesByRecent(providerId, categoryId, audioTag, limit, offset)
    }

    @Query("SELECT * FROM movies WHERE providerId = :providerId ORDER BY streamId ASC LIMIT :limit OFFSET :offset")
    suspend fun getMoviesBatch(providerId: Long, limit: Int, offset: Int): List<MovieEntity>

    @Query("SELECT * FROM movies WHERE providerId = :providerId AND streamId = :streamId")
    suspend fun getMovie(providerId: Long, streamId: Long): MovieEntity?

    @Query("SELECT * FROM movies WHERE providerId = :providerId AND streamId = :streamId")
    fun observeMovie(providerId: Long, streamId: Long): Flow<MovieEntity?>

    @Query("SELECT streamId FROM movies WHERE providerId = :providerId")
    suspend fun getMovieIds(providerId: Long): List<Long>

    @Query("SELECT COUNT(*) FROM movies WHERE providerId = :providerId")
    suspend fun countMovies(providerId: Long): Int

    @Query(
        """
        SELECT streamId, backdropUrl, plot, `cast`, director, genre, releaseDate, durationSecs, youtubeTrailer
        FROM movies
        WHERE providerId = :providerId AND detailsLoaded = 1
        """
    )
    suspend fun getLoadedMovieDetails(providerId: Long): List<MovieDetailsPreservationRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMovies(items: List<MovieEntity>)

    @Query("DELETE FROM movies WHERE providerId = :providerId AND streamId IN (:ids)")
    suspend fun deleteMoviesByIds(providerId: Long, ids: List<Long>)

    @Query("DELETE FROM movies WHERE providerId = :providerId")
    suspend fun deleteAllMovies(providerId: Long)

    // Provider IDs are generated positive. Negative IDs isolate incomplete VOD batches.
    @Query("UPDATE movies SET providerId = :providerId WHERE providerId = -:providerId")
    suspend fun publishStagedMovies(providerId: Long)

    // --- Series & Episodes ---
    @Query("SELECT * FROM series WHERE providerId = :providerId ORDER BY lastModifiedEpochSec DESC, name ASC")
    fun observeSeries(providerId: Long): Flow<List<SeriesEntity>>

    @Query("SELECT * FROM series WHERE providerId = :providerId AND categoryId = :categoryId ORDER BY lastModifiedEpochSec DESC, name ASC")
    fun observeSeriesByCategory(providerId: Long, categoryId: String): Flow<List<SeriesEntity>>

    @Query("SELECT * FROM series WHERE providerId = :providerId ORDER BY lastModifiedEpochSec DESC LIMIT :limit")
    fun observeRecentSeries(providerId: Long, limit: Int): Flow<List<SeriesEntity>>

    @Query("SELECT * FROM series WHERE providerId = :providerId")
    suspend fun getAllSeries(providerId: Long): List<SeriesEntity>

    @Query("SELECT * FROM series WHERE providerId = :providerId AND seriesId IN (:ids)")
    suspend fun getSeriesByIds(providerId: Long, ids: List<Long>): List<SeriesEntity>

    @Query("SELECT categoryId, COUNT(*) AS count FROM series WHERE providerId = :providerId GROUP BY categoryId")
    fun observeSeriesCountsByCategory(providerId: Long): Flow<List<CategoryCountRow>>

    @Query("SELECT * FROM series WHERE providerId = :providerId AND categoryId IN (:categoryIds) ORDER BY rating DESC LIMIT :limit")
    suspend fun getTopRatedSeriesInCategories(providerId: Long, categoryIds: List<String>, limit: Int): List<SeriesEntity>

    @Query(
        """
        SELECT * FROM series
        WHERE providerId = :providerId
          AND (:categoryId IS NULL OR categoryId = :categoryId)
          AND (:audioTag IS NULL OR audioTag = :audioTag)
        ORDER BY lastModifiedEpochSec DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun querySeriesByRecent(
        providerId: Long,
        categoryId: String?,
        audioTag: String?,
        limit: Int,
        offset: Int
    ): List<SeriesEntity>

    @Query(
        """
        SELECT * FROM series
        WHERE providerId = :providerId
          AND (:categoryId IS NULL OR categoryId = :categoryId)
          AND (:audioTag IS NULL OR audioTag = :audioTag)
        ORDER BY rating DESC, lastModifiedEpochSec DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun querySeriesByRating(
        providerId: Long,
        categoryId: String?,
        audioTag: String?,
        limit: Int,
        offset: Int
    ): List<SeriesEntity>

    @Query(
        """
        SELECT * FROM series
        WHERE providerId = :providerId
          AND (:categoryId IS NULL OR categoryId = :categoryId)
          AND (:audioTag IS NULL OR audioTag = :audioTag)
        ORDER BY detectedYear DESC, lastModifiedEpochSec DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun querySeriesByYear(
        providerId: Long,
        categoryId: String?,
        audioTag: String?,
        limit: Int,
        offset: Int
    ): List<SeriesEntity>

    @Query(
        """
        SELECT * FROM series
        WHERE providerId = :providerId
          AND (:categoryId IS NULL OR categoryId = :categoryId)
          AND (:audioTag IS NULL OR audioTag = :audioTag)
        ORDER BY LOWER(CASE WHEN cleanTitle != '' THEN cleanTitle ELSE name END) ASC, lastModifiedEpochSec DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun querySeriesByTitle(
        providerId: Long,
        categoryId: String?,
        audioTag: String?,
        limit: Int,
        offset: Int
    ): List<SeriesEntity>

    suspend fun querySeriesPaged(
        providerId: Long,
        categoryId: String?,
        audioTag: String?,
        sortKey: String,
        limit: Int,
        offset: Int
    ): List<SeriesEntity> = when (sortKey) {
        "RATING" -> querySeriesByRating(providerId, categoryId, audioTag, limit, offset)
        "YEAR" -> querySeriesByYear(providerId, categoryId, audioTag, limit, offset)
        "TITLE_AZ" -> querySeriesByTitle(providerId, categoryId, audioTag, limit, offset)
        else -> querySeriesByRecent(providerId, categoryId, audioTag, limit, offset)
    }

    @Query("SELECT * FROM series WHERE providerId = :providerId ORDER BY seriesId ASC LIMIT :limit OFFSET :offset")
    suspend fun getSeriesBatch(providerId: Long, limit: Int, offset: Int): List<SeriesEntity>

    @Query("SELECT * FROM series WHERE providerId = :providerId AND seriesId = :seriesId")
    suspend fun getSeriesById(providerId: Long, seriesId: Long): SeriesEntity?

    @Query("SELECT * FROM series WHERE providerId = :providerId AND seriesId = :seriesId")
    fun observeSeriesById(providerId: Long, seriesId: Long): Flow<SeriesEntity?>

    @Query("SELECT seriesId FROM series WHERE providerId = :providerId")
    suspend fun getSeriesIds(providerId: Long): List<Long>

    @Query("SELECT COUNT(*) FROM series WHERE providerId = :providerId")
    suspend fun countSeries(providerId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSeries(items: List<SeriesEntity>)

    @Query("DELETE FROM series WHERE providerId = :providerId AND seriesId IN (:ids)")
    suspend fun deleteSeriesByIds(providerId: Long, ids: List<Long>)

    @Query("DELETE FROM series WHERE providerId = :providerId")
    suspend fun deleteAllSeries(providerId: Long)

    @Query("SELECT * FROM episodes WHERE providerId = :providerId AND seriesId = :seriesId ORDER BY seasonNumber ASC, episodeNumber ASC")
    fun observeEpisodes(providerId: Long, seriesId: Long): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes WHERE providerId = :providerId AND seriesId = :seriesId ORDER BY seasonNumber ASC, episodeNumber ASC")
    suspend fun getEpisodes(providerId: Long, seriesId: Long): List<EpisodeEntity>

    @Query("SELECT * FROM episodes WHERE providerId = :providerId AND episodeId = :episodeId")
    suspend fun getEpisode(providerId: Long, episodeId: Long): EpisodeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisodes(items: List<EpisodeEntity>)

    @Query("DELETE FROM episodes WHERE providerId = :providerId AND seriesId = :seriesId")
    suspend fun deleteEpisodesForSeries(providerId: Long, seriesId: Long)

    @Query("DELETE FROM episodes WHERE providerId = :providerId AND seriesId IN (:ids)")
    suspend fun deleteEpisodesForSeriesIds(providerId: Long, ids: List<Long>)

    @Query("DELETE FROM episodes WHERE providerId = :providerId")
    suspend fun deleteAllEpisodes(providerId: Long)

    @Transaction
    suspend fun deleteAllProviderCatalog(providerId: Long) {
        deleteCategories(providerId, ContentType.LIVE)
        deleteCategories(providerId, ContentType.MOVIE)
        deleteCategories(providerId, ContentType.SERIES)
        deleteAllChannels(providerId)
        deleteAllMovies(providerId)
        deleteAllMovies(-providerId)
        deleteAllSeries(providerId)
        deleteAllEpisodes(providerId)
    }
}

@Dao
interface EpgDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPrograms(items: List<ProgramEntity>)

    @Query("DELETE FROM programs WHERE providerId = :providerId AND (endEpochMs < :minEpochMs OR startEpochMs > :maxEpochMs)")
    suspend fun pruneOutsideWindow(providerId: Long, minEpochMs: Long, maxEpochMs: Long)

    @Query("DELETE FROM programs WHERE providerId = :providerId")
    suspend fun deleteAllForProvider(providerId: Long)

    @Query("SELECT COUNT(*) FROM programs WHERE providerId = :providerId")
    suspend fun countForProvider(providerId: Long): Int

    @Query("SELECT DISTINCT channelEpgId FROM programs WHERE providerId = :providerId ORDER BY channelEpgId ASC")
    suspend fun getDistinctEpgChannelIds(providerId: Long): List<String>

    @Query(
        """
        SELECT * FROM programs
        WHERE providerId = :providerId
          AND endEpochMs > :nowEpochMs
          AND (title LIKE '%' || :query || '%' OR description LIKE '%' || :query || '%')
        ORDER BY startEpochMs ASC
        LIMIT :limit
        """
    )
    suspend fun searchPrograms(
        providerId: Long,
        query: String,
        nowEpochMs: Long,
        limit: Int = 40
    ): List<ProgramEntity>

    @Query(
        """
        SELECT * FROM programs
        WHERE providerId = :providerId
          AND channelEpgId IN (:epgIds)
          AND endEpochMs > :fromEpochMs
          AND startEpochMs < :toEpochMs
        ORDER BY startEpochMs ASC
        """
    )
    suspend fun getProgramsInRange(
        providerId: Long,
        epgIds: List<String>,
        fromEpochMs: Long,
        toEpochMs: Long
    ): List<ProgramEntity>

    @Query(
        """
        SELECT * FROM programs
        WHERE providerId = :providerId
          AND endEpochMs > :nowEpochMs
          AND startEpochMs <= :nowEpochMs
        """
    )
    fun observeCurrentPrograms(providerId: Long, nowEpochMs: Long): Flow<List<ProgramEntity>>

    @Query(
        """
        SELECT * FROM programs
        WHERE providerId = :providerId
          AND channelEpgId = :epgId
          AND endEpochMs > :fromEpochMs
        ORDER BY startEpochMs ASC
        LIMIT :limit
        """
    )
    suspend fun getUpcomingForChannel(
        providerId: Long,
        epgId: String,
        fromEpochMs: Long,
        limit: Int = 5
    ): List<ProgramEntity>
}

@Dao
interface UserStateDao {
    // --- Favorites ---
    @Query("SELECT * FROM favorites WHERE providerId = :providerId AND profileId = :profileId AND isDeleted = 0 ORDER BY addedAt DESC")
    fun observeFavorites(providerId: Long, profileId: Long = DefaultIds.DEFAULT_PROFILE_ID): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM favorites WHERE providerId = :providerId AND profileId = :profileId AND isDeleted = 0")
    suspend fun getFavorites(providerId: Long, profileId: Long = DefaultIds.DEFAULT_PROFILE_ID): List<FavoriteEntity>

    @Query("SELECT * FROM favorites")
    suspend fun getAllFavoritesIncludingDeleted(): List<FavoriteEntity>

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM favorites
            WHERE providerId = :providerId AND profileId = :profileId AND contentType = :contentType AND contentId = :contentId AND isDeleted = 0
        )
        """
    )
    fun observeIsFavorite(
        providerId: Long,
        contentType: String,
        contentId: Long,
        profileId: Long = DefaultIds.DEFAULT_PROFILE_ID
    ): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(favorite: FavoriteEntity)

    @Query(
        """
        UPDATE favorites
        SET isDeleted = 1, updatedAt = :updatedAt
        WHERE providerId = :providerId AND profileId = :profileId AND contentType = :contentType AND contentId = :contentId
        """
    )
    suspend fun removeFavorite(
        providerId: Long,
        contentType: String,
        contentId: Long,
        profileId: Long = DefaultIds.DEFAULT_PROFILE_ID,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("SELECT * FROM favorites WHERE providerId = :providerId AND profileId = :profileId AND contentType = :contentType AND contentId = :contentId")
    suspend fun findFavorite(providerId: Long, profileId: Long, contentType: String, contentId: Long): FavoriteEntity?

    @Transaction
    suspend fun toggleFavorite(providerId: Long, profileId: Long, contentType: String, contentId: Long): Boolean {
        val current = findFavorite(providerId, profileId, contentType, contentId)
        val now = maxOf(System.currentTimeMillis(), (current?.updatedAt ?: 0L) + 1L)
        if (current != null && !current.isDeleted) {
            removeFavorite(providerId, contentType, contentId, profileId, now)
            return false
        }
        addFavorite(FavoriteEntity(providerId, contentType, contentId, addedAt = now, profileId = profileId, updatedAt = now))
        return true
    }

    @Query("DELETE FROM favorites WHERE providerId = :providerId")
    suspend fun deleteFavoritesForProvider(providerId: Long)

    // --- Watch History ---
    @Query("SELECT * FROM watch_history WHERE providerId = :providerId AND profileId = :profileId AND isDeleted = 0 ORDER BY lastWatchedAt DESC")
    fun observeHistory(providerId: Long, profileId: Long = DefaultIds.DEFAULT_PROFILE_ID): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history WHERE providerId = :providerId AND profileId = :profileId AND isDeleted = 0 ORDER BY lastWatchedAt DESC")
    suspend fun getHistory(providerId: Long, profileId: Long = DefaultIds.DEFAULT_PROFILE_ID): List<WatchHistoryEntity>

    @Query("SELECT * FROM watch_history")
    suspend fun getAllHistoryIncludingDeleted(): List<WatchHistoryEntity>

    @Query(
        """
        SELECT * FROM watch_history
        WHERE providerId = :providerId AND profileId = :profileId AND contentType = :contentType AND contentId = :contentId AND isDeleted = 0
        """
    )
    suspend fun getHistoryItem(
        providerId: Long,
        contentType: String,
        contentId: Long,
        profileId: Long = DefaultIds.DEFAULT_PROFILE_ID
    ): WatchHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(item: WatchHistoryEntity)

    @Query("DELETE FROM watch_history WHERE providerId = :providerId")
    suspend fun deleteHistoryForProvider(providerId: Long)

    @Query(
        """
        UPDATE watch_history
        SET isDeleted = 1, updatedAt = :updatedAt
        WHERE providerId = :providerId AND profileId = :profileId AND isDeleted = 0
        """
    )
    suspend fun softDeleteHistoryForProfile(
        providerId: Long,
        profileId: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE watch_history
        SET isDeleted = 1, updatedAt = :updatedAt
        WHERE providerId = :providerId AND profileId = :profileId
          AND contentType = :contentType AND contentId = :contentId AND isDeleted = 0
        """
    )
    suspend fun softDeleteHistoryItem(
        providerId: Long,
        profileId: Long,
        contentType: String,
        contentId: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE watch_history
        SET isDeleted = 1, updatedAt = :updatedAt
        WHERE providerId = :providerId AND profileId = :profileId
          AND (parentSeriesId = :seriesId OR (contentType = 'SERIES' AND contentId = :seriesId))
          AND isDeleted = 0
        """
    )
    suspend fun softDeleteSeriesHistory(
        providerId: Long,
        profileId: Long,
        seriesId: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    // --- Sync State ---
    @Query("SELECT * FROM sync_state WHERE providerId = :providerId")
    fun observeSyncState(providerId: Long): Flow<SyncStateEntity?>

    @Query("SELECT * FROM sync_state WHERE providerId = :providerId")
    suspend fun getSyncState(providerId: Long): SyncStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncState(state: SyncStateEntity)

    @Query("DELETE FROM sync_state WHERE providerId = :providerId")
    suspend fun deleteSyncState(providerId: Long)
}

@Dao
interface SearchDao {
    @Insert
    suspend fun insertAll(items: List<SearchIndexFtsEntity>)

    @Query("DELETE FROM search_index_fts WHERE providerId = :providerId")
    suspend fun deleteForProvider(providerId: Long)

    @Query(
        """
        INSERT INTO search_index_fts (providerId, contentType, contentId, title, categoryName, posterUrl, `cast`, director, genre)
        SELECT c.providerId, 'LIVE', c.streamId, c.name, COALESCE(cat.name, ''), c.logoUrl, '', '', ''
        FROM channels c
        LEFT JOIN categories cat
          ON cat.providerId = c.providerId AND cat.contentType = 'LIVE' AND cat.categoryId = c.categoryId
        WHERE c.providerId = :providerId
        """
    )
    suspend fun rebuildChannelsFts(providerId: Long)

    @Query(
        """
        INSERT INTO search_index_fts (providerId, contentType, contentId, title, categoryName, posterUrl, `cast`, director, genre)
        SELECT m.providerId, 'MOVIE', m.streamId,
               CASE WHEN m.cleanTitle != '' AND m.cleanTitle != m.name THEN m.cleanTitle || ' ' || m.name ELSE m.name END,
               COALESCE(cat.name, ''), m.posterUrl, m.`cast`, m.director, m.genre
        FROM movies m
        LEFT JOIN categories cat
          ON cat.providerId = m.providerId AND cat.contentType = 'MOVIE' AND cat.categoryId = m.categoryId
        WHERE m.providerId = :providerId
        """
    )
    suspend fun rebuildMoviesFts(providerId: Long)

    @Query(
        """
        INSERT INTO search_index_fts (providerId, contentType, contentId, title, categoryName, posterUrl, `cast`, director, genre)
        SELECT s.providerId, 'SERIES', s.seriesId,
               CASE WHEN s.cleanTitle != '' AND s.cleanTitle != s.name THEN s.cleanTitle || ' ' || s.name ELSE s.name END,
               COALESCE(cat.name, ''), s.posterUrl, s.`cast`, s.director, s.genre
        FROM series s
        LEFT JOIN categories cat
          ON cat.providerId = s.providerId AND cat.contentType = 'SERIES' AND cat.categoryId = s.categoryId
        WHERE s.providerId = :providerId
        """
    )
    suspend fun rebuildSeriesFts(providerId: Long)

    @Transaction
    suspend fun rebuildAllForProvider(providerId: Long) {
        deleteForProvider(providerId)
        rebuildChannelsFts(providerId)
        rebuildMoviesFts(providerId)
        rebuildSeriesFts(providerId)
    }

    @Query(
        """
        SELECT * FROM search_index_fts
        WHERE search_index_fts MATCH :ftsQuery
          AND providerId = :providerId
        LIMIT :limit
        """
    )
    suspend fun search(providerId: Long, ftsQuery: String, limit: Int = 80): List<SearchIndexFtsEntity>
}

@Dao
interface EpgReminderDao {
    @Query(
        """
        SELECT * FROM epg_reminders
        WHERE providerId = :providerId AND isTriggered = 0 AND startEpochMs > :nowMs
        ORDER BY startEpochMs ASC
        """
    )
    fun observeUpcoming(providerId: Long, nowMs: Long): Flow<List<EpgReminderEntity>>

    @Query(
        """
        SELECT * FROM epg_reminders
        WHERE isTriggered = 0 AND startEpochMs > :nowMs
        ORDER BY triggerAtEpochMs ASC
        """
    )
    suspend fun getPendingAfter(nowMs: Long): List<EpgReminderEntity>

    @Query("SELECT * FROM epg_reminders WHERE id = :id AND isTriggered = 1")
    suspend fun getTriggered(id: Long): EpgReminderEntity?

    @Query("SELECT * FROM epg_reminders WHERE providerId = :providerId")
    suspend fun getAllForProvider(providerId: Long): List<EpgReminderEntity>

    @Query(
        """
        SELECT * FROM epg_reminders
        WHERE providerId = :providerId AND channelStreamId = :channelStreamId AND startEpochMs = :startEpochMs
        LIMIT 1
        """
    )
    suspend fun find(providerId: Long, channelStreamId: Long, startEpochMs: Long): EpgReminderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(reminder: EpgReminderEntity): Long

    @Query("UPDATE epg_reminders SET isTriggered = 1 WHERE id = :id AND isTriggered = 0")
    suspend fun markTriggered(id: Long): Int

    @Query("DELETE FROM epg_reminders WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM epg_reminders WHERE providerId = :providerId")
    suspend fun deleteForProvider(providerId: Long)

    @Query("DELETE FROM epg_reminders WHERE startEpochMs < :beforeEpochMs")
    suspend fun prunePast(beforeEpochMs: Long)
}

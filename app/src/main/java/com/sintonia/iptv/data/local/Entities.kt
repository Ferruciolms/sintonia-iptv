package com.sintonia.iptv.data.local

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

object ProviderType {
    const val XTREAM = "XTREAM"
    const val M3U = "M3U"
}

object ContentType {
    const val LIVE = "LIVE"
    const val MOVIE = "MOVIE"
    const val SERIES = "SERIES"
    const val EPISODE = "EPISODE"
    const val PROGRAM = "PROGRAM"
}

object DefaultIds {
    const val DEFAULT_PROFILE_ID = 1L
    const val DEFAULT_PROFILE_UUID = "profile-default-1"
}

@Entity(tableName = "providers")
data class ProviderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val type: String, // XTREAM or M3U
    val serverUrl: String,
    val username: String = "",
    val encryptedPassword: String = "",
    val m3uUrl: String = "",
    val epgUrl: String = "",
    val serverTimezone: String = "UTC",
    val accountStatus: String = "",
    val expDateEpochSec: Long = 0L,
    val activeConnections: Int = 0,
    val maxConnections: Int = 1,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "profiles",
    indices = [Index(value = ["uuid"], unique = true)]
)
data class ProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val uuid: String,
    val name: String,
    val avatarKey: String = "default",
    val isKids: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false
)

@Entity(
    tableName = "categories",
    primaryKeys = ["providerId", "contentType", "categoryId"],
    indices = [Index(value = ["providerId", "contentType"])]
)
data class CategoryEntity(
    val providerId: Long,
    val contentType: String, // LIVE, MOVIE, SERIES
    val categoryId: String,
    val name: String,
    val sortOrder: Int = 0
)

@Entity(
    tableName = "category_preferences",
    primaryKeys = ["providerId", "profileId", "contentType", "categoryId"],
    indices = [Index(value = ["providerId", "profileId", "contentType"])]
)
data class CategoryPreferenceEntity(
    val providerId: Long,
    val profileId: Long = DefaultIds.DEFAULT_PROFILE_ID,
    val contentType: String,
    val categoryId: String,
    val isHidden: Boolean = false,
    val isPinned: Boolean = false,
    val customOrder: Int = Int.MAX_VALUE,
    val isLocked: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "channel_locks",
    primaryKeys = ["providerId", "streamId"]
)
data class ChannelLockEntity(
    val providerId: Long,
    val streamId: Long,
    val isLocked: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "extra_epg_sources",
    indices = [Index(value = ["providerId"])]
)
data class ExtraEpgSourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val providerId: Long,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val lastSyncedMs: Long = 0L
)

@Entity(
    tableName = "manual_epg_mappings",
    primaryKeys = ["providerId", "streamId"]
)
data class ManualEpgMappingEntity(
    val providerId: Long,
    val streamId: Long,
    val epgChannelId: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "channels",
    primaryKeys = ["providerId", "streamId"],
    indices = [
        Index(value = ["providerId", "categoryId"]),
        Index(value = ["providerId", "epgChannelId"]),
        Index(value = ["providerId", "channelNumber", "name"]),
        Index(value = ["providerId", "categoryId", "channelNumber", "name"])
    ]
)
data class ChannelEntity(
    val providerId: Long,
    val streamId: Long,
    val channelNumber: Int,
    val name: String,
    val logoUrl: String,
    val categoryId: String,
    val epgChannelId: String,
    val normalizedName: String,
    val hasCatchup: Boolean,
    val catchupDays: Int,
    val directUrl: String = "",
    val userAgent: String? = null,
    val referrer: String? = null,
    val addedEpochSec: Long = 0L
)

@Entity(
    tableName = "movies",
    primaryKeys = ["providerId", "streamId"],
    indices = [
        Index(value = ["providerId", "categoryId"]),
        Index(value = ["providerId", "addedEpochSec"]),
        Index(value = ["providerId", "categoryId", "addedEpochSec"]),
        Index(value = ["providerId", "rating"]),
        Index(value = ["providerId", "detectedYear"])
    ]
)
data class MovieEntity(
    val providerId: Long,
    val streamId: Long,
    val name: String,
    val posterUrl: String,
    val backdropUrl: String = "",
    val categoryId: String,
    val containerExtension: String = "mp4",
    val directUrl: String = "",
    val rating: Double = 0.0,
    val addedEpochSec: Long = 0L,
    val plot: String = "",
    val cast: String = "",
    val director: String = "",
    val genre: String = "",
    val releaseDate: String = "",
    val durationSecs: Int = 0,
    val youtubeTrailer: String = "",
    val detailsLoaded: Boolean = false,
    val cleanTitle: String = "",
    val detectedYear: Int = 0,
    val audioTag: String = "",
    val qualityTag: String = ""
)

@Entity(
    tableName = "series",
    primaryKeys = ["providerId", "seriesId"],
    indices = [
        Index(value = ["providerId", "categoryId"]),
        Index(value = ["providerId", "lastModifiedEpochSec"]),
        Index(value = ["providerId", "categoryId", "lastModifiedEpochSec"]),
        Index(value = ["providerId", "rating"]),
        Index(value = ["providerId", "detectedYear"])
    ]
)
data class SeriesEntity(
    val providerId: Long,
    val seriesId: Long,
    val name: String,
    val posterUrl: String,
    val backdropUrl: String = "",
    val categoryId: String,
    val rating: Double = 0.0,
    val lastModifiedEpochSec: Long = 0L,
    val plot: String = "",
    val cast: String = "",
    val director: String = "",
    val genre: String = "",
    val releaseDate: String = "",
    val youtubeTrailer: String = "",
    val episodeRunTimeMin: Int = 0,
    val cleanTitle: String = "",
    val detectedYear: Int = 0,
    val audioTag: String = "",
    val qualityTag: String = ""
)

@Entity(
    tableName = "episodes",
    primaryKeys = ["providerId", "episodeId"],
    indices = [Index(value = ["providerId", "seriesId", "seasonNumber", "episodeNumber"])]
)
data class EpisodeEntity(
    val providerId: Long,
    val episodeId: Long,
    val seriesId: Long,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val containerExtension: String = "mp4",
    val directUrl: String = "",
    val plot: String = "",
    val durationSecs: Int = 0,
    val posterUrl: String = ""
)

@Entity(
    tableName = "programs",
    primaryKeys = ["providerId", "channelEpgId", "startEpochMs"],
    indices = [
        Index(value = ["providerId", "channelEpgId", "startEpochMs"]),
        Index(value = ["providerId", "endEpochMs"]),
        Index(value = ["providerId", "startEpochMs", "endEpochMs"])
    ]
)
data class ProgramEntity(
    val providerId: Long,
    val channelEpgId: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val title: String,
    val description: String = "",
    val category: String = ""
)

@Entity(
    tableName = "favorites",
    primaryKeys = ["providerId", "profileId", "contentType", "contentId"],
    indices = [Index(value = ["providerId", "profileId", "contentType"])]
)
data class FavoriteEntity(
    val providerId: Long,
    val contentType: String,
    val contentId: Long,
    val addedAt: Long = System.currentTimeMillis(),
    val profileId: Long = DefaultIds.DEFAULT_PROFILE_ID,
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false
)

@Entity(
    tableName = "watchlist",
    primaryKeys = ["providerId", "profileId", "contentType", "contentId"],
    indices = [Index(value = ["providerId", "profileId", "contentType"])]
)
data class WatchlistEntity(
    val providerId: Long,
    val profileId: Long = DefaultIds.DEFAULT_PROFILE_ID,
    val contentType: String,
    val contentId: Long,
    val addedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false
)

@Entity(
    tableName = "collections",
    indices = [Index(value = ["profileId"])]
)
data class CollectionEntity(
    @PrimaryKey val uuid: String,
    val profileId: Long = DefaultIds.DEFAULT_PROFILE_ID,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false
)

@Entity(
    tableName = "collection_items",
    primaryKeys = ["collectionUuid", "providerId", "contentType", "contentId"],
    indices = [Index(value = ["collectionUuid"])]
)
data class CollectionItemEntity(
    val collectionUuid: String,
    val providerId: Long,
    val contentType: String,
    val contentId: Long,
    val sortOrder: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false
)

@Entity(
    tableName = "watch_history",
    primaryKeys = ["providerId", "profileId", "contentType", "contentId"],
    indices = [Index(value = ["providerId", "profileId", "lastWatchedAt"])]
)
data class WatchHistoryEntity(
    val providerId: Long,
    val contentType: String,
    val contentId: Long,
    val parentSeriesId: Long = 0L,
    val title: String = "",
    val posterUrl: String = "",
    val categoryId: String = "",
    val genre: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lastWatchedAt: Long = System.currentTimeMillis(),
    val watchCount: Int = 1,
    val totalWatchMs: Long = 0L,
    val profileId: Long = DefaultIds.DEFAULT_PROFILE_ID,
    val isCompleted: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false
)

@Entity(
    tableName = "search_history",
    primaryKeys = ["profileId", "query"],
    indices = [Index(value = ["profileId", "searchedAt"])]
)
data class SearchHistoryEntity(
    val profileId: Long = DefaultIds.DEFAULT_PROFILE_ID,
    val query: String,
    val searchedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "lan_paired_peers")
data class LanPairedPeerEntity(
    @PrimaryKey val deviceId: String,
    val deviceName: String,
    val sharedSecretEncrypted: String,
    val lastHost: String = "",
    val lastPort: Int = 0,
    val lastSyncedMs: Long = 0L,
    val pairedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val providerId: Long,
    val lastCatalogSyncMs: Long = 0L,
    val lastEpgSyncMs: Long = 0L,
    val liveCount: Int = 0,
    val movieCount: Int = 0,
    val seriesCount: Int = 0,
    val programCount: Int = 0,
    val lastError: String? = null
)

@Fts4
@Entity(tableName = "search_index_fts")
data class SearchIndexFtsEntity(
    val providerId: Long,
    val contentType: String,
    val contentId: Long,
    val title: String,
    val categoryName: String,
    val posterUrl: String,
    val cast: String = "",
    val director: String = "",
    val genre: String = ""
)

@Entity(
    tableName = "epg_reminders",
    indices = [
        Index(value = ["providerId", "channelStreamId", "startEpochMs"], unique = true),
        Index(value = ["triggerAtEpochMs"])
    ]
)
data class EpgReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val providerId: Long,
    val channelStreamId: Long,
    val channelName: String,
    val programTitle: String,
    val startEpochMs: Long,
    val triggerAtEpochMs: Long,
    val isTriggered: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

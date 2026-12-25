package com.sintonia.iptv.data.repository

import com.sintonia.iptv.data.local.DefaultIds
import com.sintonia.iptv.data.local.FavoriteEntity
import com.sintonia.iptv.data.local.SearchDao
import com.sintonia.iptv.data.local.SearchIndexFtsEntity
import com.sintonia.iptv.data.local.SyncStateEntity
import com.sintonia.iptv.data.local.UserStateDao
import com.sintonia.iptv.data.local.WatchHistoryEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UserStateRepository @Inject constructor(
    private val userStateDao: UserStateDao
) {
    fun observeFavorites(
        providerId: Long,
        profileId: Long = DefaultIds.DEFAULT_PROFILE_ID
    ): Flow<List<FavoriteEntity>> =
        userStateDao.observeFavorites(providerId, profileId)

    fun observeIsFavorite(
        providerId: Long,
        contentType: String,
        contentId: Long,
        profileId: Long = DefaultIds.DEFAULT_PROFILE_ID
    ): Flow<Boolean> =
        userStateDao.observeIsFavorite(providerId, contentType, contentId, profileId)

    suspend fun toggleFavorite(
        providerId: Long,
        contentType: String,
        contentId: Long,
        profileId: Long = DefaultIds.DEFAULT_PROFILE_ID
    ): Boolean {
        val now = System.currentTimeMillis()
        val current = userStateDao.getFavorites(providerId, profileId)
            .any { it.contentType == contentType && it.contentId == contentId }
        return if (current) {
            userStateDao.removeFavorite(providerId, contentType, contentId, profileId, updatedAt = now)
            false
        } else {
            userStateDao.addFavorite(
                FavoriteEntity(
                    providerId = providerId,
                    contentType = contentType,
                    contentId = contentId,
                    addedAt = now,
                    profileId = profileId,
                    updatedAt = now,
                    isDeleted = false
                )
            )
            true
        }
    }

    fun observeHistory(
        providerId: Long,
        profileId: Long = DefaultIds.DEFAULT_PROFILE_ID
    ): Flow<List<WatchHistoryEntity>> =
        userStateDao.observeHistory(providerId, profileId)

    suspend fun clearHistory(
        providerId: Long,
        profileId: Long = DefaultIds.DEFAULT_PROFILE_ID
    ) {
        userStateDao.softDeleteHistoryForProfile(
            providerId = providerId,
            profileId = profileId,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun removeHistoryItem(
        providerId: Long,
        contentType: String,
        contentId: Long,
        profileId: Long = DefaultIds.DEFAULT_PROFILE_ID
    ) {
        userStateDao.softDeleteHistoryItem(
            providerId = providerId,
            profileId = profileId,
            contentType = contentType,
            contentId = contentId,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun removeSeriesFromHistory(
        providerId: Long,
        seriesId: Long,
        profileId: Long = DefaultIds.DEFAULT_PROFILE_ID
    ) {
        userStateDao.softDeleteSeriesHistory(
            providerId = providerId,
            profileId = profileId,
            seriesId = seriesId,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun getHistoryItem(
        providerId: Long,
        contentType: String,
        contentId: Long,
        profileId: Long = DefaultIds.DEFAULT_PROFILE_ID
    ): WatchHistoryEntity? =
        userStateDao.getHistoryItem(providerId, contentType, contentId, profileId)

    suspend fun recordProgress(
        providerId: Long,
        contentType: String,
        contentId: Long,
        parentSeriesId: Long = 0L,
        title: String,
        posterUrl: String,
        categoryId: String,
        genre: String = "",
        positionMs: Long,
        durationMs: Long,
        deltaWatchedMs: Long,
        isNewSession: Boolean = false,
        profileId: Long = DefaultIds.DEFAULT_PROFILE_ID
    ) {
        val now = System.currentTimeMillis()
        val prev = userStateDao.getHistoryItem(providerId, contentType, contentId, profileId)
        val effDuration = durationMs.coerceAtLeast(prev?.durationMs ?: 0L)
        val autoCompleted = effDuration > 0L && (positionMs.toFloat() / effDuration.toFloat()) >= 0.92f
        val updated = WatchHistoryEntity(
            providerId = providerId,
            contentType = contentType,
            contentId = contentId,
            parentSeriesId = if (parentSeriesId != 0L) parentSeriesId else (prev?.parentSeriesId ?: 0L),
            title = title.ifBlank { prev?.title.orEmpty() },
            posterUrl = posterUrl.ifBlank { prev?.posterUrl.orEmpty() },
            categoryId = categoryId.ifBlank { prev?.categoryId.orEmpty() },
            genre = genre.ifBlank { prev?.genre.orEmpty() },
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = effDuration,
            lastWatchedAt = now,
            watchCount = (prev?.watchCount ?: 0) + if (isNewSession || prev == null) 1 else 0,
            totalWatchMs = (prev?.totalWatchMs ?: 0L) + deltaWatchedMs.coerceAtLeast(0L),
            profileId = profileId,
            isCompleted = autoCompleted || (prev?.isCompleted == true && positionMs == 0L),
            updatedAt = now,
            isDeleted = false
        )
        userStateDao.upsertHistory(updated)
    }

    suspend fun markWatched(
        providerId: Long,
        contentType: String,
        contentId: Long,
        parentSeriesId: Long = 0L,
        title: String,
        posterUrl: String,
        categoryId: String = "",
        genre: String = "",
        completed: Boolean,
        profileId: Long = DefaultIds.DEFAULT_PROFILE_ID
    ) {
        val now = System.currentTimeMillis()
        val prev = userStateDao.getHistoryItem(providerId, contentType, contentId, profileId)
        val dur = (prev?.durationMs ?: 0L).coerceAtLeast(1_000L)
        userStateDao.upsertHistory(
            WatchHistoryEntity(
                providerId = providerId,
                contentType = contentType,
                contentId = contentId,
                parentSeriesId = if (parentSeriesId != 0L) parentSeriesId else (prev?.parentSeriesId ?: 0L),
                title = title.ifBlank { prev?.title.orEmpty() },
                posterUrl = posterUrl.ifBlank { prev?.posterUrl.orEmpty() },
                categoryId = categoryId.ifBlank { prev?.categoryId.orEmpty() },
                genre = genre.ifBlank { prev?.genre.orEmpty() },
                positionMs = if (completed) dur else 0L,
                durationMs = dur,
                lastWatchedAt = now,
                watchCount = (prev?.watchCount ?: 0).coerceAtLeast(if (completed) 1 else 0),
                totalWatchMs = prev?.totalWatchMs ?: 0L,
                profileId = profileId,
                isCompleted = completed,
                updatedAt = now,
                isDeleted = false
            )
        )
    }

    fun observeSyncState(providerId: Long): Flow<SyncStateEntity?> =
        userStateDao.observeSyncState(providerId)

    suspend fun getSyncState(providerId: Long): SyncStateEntity? =
        userStateDao.getSyncState(providerId)
}

@Singleton
class SearchRepository @Inject constructor(
    private val searchDao: SearchDao
) {
    suspend fun search(providerId: Long, rawQuery: String, limit: Int = 80): List<SearchIndexFtsEntity> {
        val tokens = rawQuery.trim()
            .split(Regex("\\s+"))
            .map { it.replace(Regex("[^\\p{L}\\p{N}]"), "") }
            .filter { it.isNotBlank() }
        if (tokens.isEmpty()) return emptyList()
        val ftsQuery = tokens.joinToString(" ") { "$it*" }
        return runCatching { searchDao.search(providerId, ftsQuery, limit) }.getOrDefault(emptyList())
    }
}

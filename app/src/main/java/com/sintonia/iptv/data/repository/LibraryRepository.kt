package com.sintonia.iptv.data.repository

import com.sintonia.iptv.data.local.CollectionEntity
import com.sintonia.iptv.data.local.CollectionItemEntity
import com.sintonia.iptv.data.local.DefaultIds
import com.sintonia.iptv.data.local.LibraryDao
import com.sintonia.iptv.data.local.SearchHistoryEntity
import com.sintonia.iptv.data.local.WatchlistEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LibraryRepository @Inject constructor(
    private val libraryDao: LibraryDao
) {
    // --- Watchlist ("Minha Lista / Assistir depois") ---
    fun observeWatchlist(
        providerId: Long,
        profileId: Long = DefaultIds.DEFAULT_PROFILE_ID
    ): Flow<List<WatchlistEntity>> = libraryDao.observeWatchlist(providerId, profileId)

    fun observeIsInWatchlist(
        providerId: Long,
        profileId: Long,
        contentType: String,
        contentId: Long
    ): Flow<Boolean> = libraryDao.observeIsInWatchlist(providerId, profileId, contentType, contentId)

    suspend fun toggleWatchlist(
        providerId: Long,
        profileId: Long,
        contentType: String,
        contentId: Long
    ): Boolean {
        val now = System.currentTimeMillis()
        val exists = libraryDao.getWatchlist(providerId, profileId)
            .any { it.contentType == contentType && it.contentId == contentId }
        libraryDao.upsertWatchlistItem(
            WatchlistEntity(
                providerId = providerId,
                profileId = profileId,
                contentType = contentType,
                contentId = contentId,
                addedAt = now,
                updatedAt = now,
                isDeleted = exists
            )
        )
        return !exists
    }

    // --- Custom Collections ---
    fun observeCollections(profileId: Long = DefaultIds.DEFAULT_PROFILE_ID): Flow<List<CollectionEntity>> =
        libraryDao.observeCollections(profileId)

    fun observeCollectionItems(collectionUuid: String): Flow<List<CollectionItemEntity>> =
        libraryDao.observeCollectionItems(collectionUuid)

    fun observeCollectionUuidsForContent(
        providerId: Long,
        contentType: String,
        contentId: Long
    ): Flow<List<CollectionItemEntity>> =
        libraryDao.observeCollectionsForContent(providerId, contentType, contentId)

    suspend fun createCollection(profileId: Long, name: String): String {
        val now = System.currentTimeMillis()
        val uuid = UUID.randomUUID().toString()
        libraryDao.upsertCollection(
            CollectionEntity(
                uuid = uuid,
                profileId = profileId,
                name = name.trim().ifBlank { "Nova coleção" },
                createdAt = now,
                updatedAt = now,
                isDeleted = false
            )
        )
        return uuid
    }

    suspend fun deleteCollection(uuid: String) {
        libraryDao.softDeleteCollection(uuid, System.currentTimeMillis())
    }

    suspend fun toggleItemInCollection(
        collectionUuid: String,
        providerId: Long,
        contentType: String,
        contentId: Long
    ): Boolean {
        val now = System.currentTimeMillis()
        val current = libraryDao.observeCollectionItems(collectionUuid).first()
        val exists = current.any {
            it.providerId == providerId && it.contentType == contentType && it.contentId == contentId
        }
        libraryDao.upsertCollectionItem(
            CollectionItemEntity(
                collectionUuid = collectionUuid,
                providerId = providerId,
                contentType = contentType,
                contentId = contentId,
                sortOrder = if (exists) 0 else current.size,
                updatedAt = now,
                isDeleted = exists
            )
        )
        return !exists
    }

    // --- Search History ---
    fun observeSearchHistory(profileId: Long, limit: Int = 10): Flow<List<SearchHistoryEntity>> =
        libraryDao.observeSearchHistory(profileId, limit)

    suspend fun recordSearch(profileId: Long, query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        libraryDao.upsertSearchHistory(
            SearchHistoryEntity(
                profileId = profileId,
                query = clean,
                searchedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearSearchHistory(profileId: Long) {
        libraryDao.clearSearchHistory(profileId)
    }
}

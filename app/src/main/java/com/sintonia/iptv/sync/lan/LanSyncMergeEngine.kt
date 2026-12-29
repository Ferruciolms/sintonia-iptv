package com.sintonia.iptv.sync.lan

import androidx.room.withTransaction
import com.sintonia.iptv.data.local.CategoryPreferenceEntity
import com.sintonia.iptv.data.local.CollectionEntity
import com.sintonia.iptv.data.local.CollectionItemEntity
import com.sintonia.iptv.data.local.DefaultIds
import com.sintonia.iptv.data.local.FavoriteEntity
import com.sintonia.iptv.data.local.ProfileEntity
import com.sintonia.iptv.data.local.SintoniaDatabase
import com.sintonia.iptv.data.local.WatchHistoryEntity
import com.sintonia.iptv.data.local.WatchlistEntity
import com.sintonia.iptv.data.security.SecretCipher
import com.sintonia.iptv.data.local.ProviderEntity
import com.sintonia.iptv.data.local.ProviderType
import javax.inject.Inject
import javax.inject.Singleton

data class LanMergeResult(
    val mergedProfiles: Int = 0,
    val mergedFavorites: Int = 0,
    val mergedWatchlist: Int = 0,
    val mergedCollections: Int = 0,
    val mergedHistory: Int = 0,
    val mergedCategoryPrefs: Int = 0
) {
    val totalChanges: Int
        get() = mergedProfiles + mergedFavorites + mergedWatchlist +
            mergedCollections + mergedHistory + mergedCategoryPrefs
}

/**
 * Deterministic Last-Write-Wins (LWW) + tombstone merge engine for LAN P2P sync.
 */
object LanSyncMergeEngine {

    // A deletion wins a timestamp tie, regardless of which device receives the update.
    private fun wins(remoteTime: Long, remoteDeleted: Boolean, localTime: Long, localDeleted: Boolean): Boolean =
        remoteTime > localTime || (remoteTime == localTime && remoteDeleted && !localDeleted)

    fun mergeProfile(local: ProfileEntity?, remote: SyncProfileDto): ProfileEntity? {
        if (local != null && !wins(remote.updatedAt, remote.isDeleted, local.updatedAt, local.isDeleted)) return null
        return ProfileEntity(
            id = local?.id ?: 0L,
            uuid = remote.uuid,
            name = remote.name,
            avatarKey = remote.avatarKey,
            isKids = remote.isKids,
            createdAt = local?.createdAt ?: remote.createdAt,
            updatedAt = remote.updatedAt,
            isDeleted = if (remote.uuid == DefaultIds.DEFAULT_PROFILE_UUID) false else remote.isDeleted
        )
    }

    fun mergeFavorite(
        local: FavoriteEntity?,
        remote: SyncFavoriteDto,
        providerId: Long,
        profileId: Long
    ): FavoriteEntity? {
        if (local != null && !wins(remote.updatedAt, remote.isDeleted, local.updatedAt, local.isDeleted)) return null
        return FavoriteEntity(
            providerId = providerId,
            contentType = remote.contentType,
            contentId = remote.contentId,
            addedAt = remote.addedAt,
            profileId = profileId,
            updatedAt = remote.updatedAt,
            isDeleted = remote.isDeleted
        )
    }

    fun mergeWatchlist(
        local: WatchlistEntity?,
        remote: SyncWatchlistDto,
        providerId: Long,
        profileId: Long
    ): WatchlistEntity? {
        if (local != null && !wins(remote.updatedAt, remote.isDeleted, local.updatedAt, local.isDeleted)) return null
        return WatchlistEntity(
            providerId = providerId,
            profileId = profileId,
            contentType = remote.contentType,
            contentId = remote.contentId,
            addedAt = remote.addedAt,
            updatedAt = remote.updatedAt,
            isDeleted = remote.isDeleted
        )
    }

    fun mergeCollection(
        local: CollectionEntity?,
        remote: SyncCollectionDto,
        profileId: Long
    ): CollectionEntity? {
        if (local != null && !wins(remote.updatedAt, remote.isDeleted, local.updatedAt, local.isDeleted)) return null
        return CollectionEntity(
            uuid = remote.uuid,
            profileId = profileId,
            name = remote.name,
            createdAt = local?.createdAt ?: remote.createdAt,
            updatedAt = remote.updatedAt,
            isDeleted = remote.isDeleted
        )
    }

    fun mergeCollectionItem(
        local: CollectionItemEntity?,
        remote: SyncCollectionItemDto,
        providerId: Long
    ): CollectionItemEntity? {
        if (local != null && !wins(remote.updatedAt, remote.isDeleted, local.updatedAt, local.isDeleted)) return null
        return CollectionItemEntity(
            collectionUuid = remote.collectionUuid,
            providerId = providerId,
            contentType = remote.contentType,
            contentId = remote.contentId,
            sortOrder = remote.sortOrder,
            updatedAt = remote.updatedAt,
            isDeleted = remote.isDeleted
        )
    }

    fun mergeHistory(
        local: WatchHistoryEntity?,
        remote: SyncHistoryDto,
        providerId: Long,
        profileId: Long
    ): WatchHistoryEntity? {
        val remoteTime = maxOf(remote.updatedAt, remote.lastWatchedAt)
        if (local != null && !wins(remoteTime, remote.isDeleted, maxOf(local.updatedAt, local.lastWatchedAt), local.isDeleted)) {
            return null
        }
        return WatchHistoryEntity(
            providerId = providerId,
            contentType = remote.contentType,
            contentId = remote.contentId,
            parentSeriesId = remote.parentSeriesId,
            title = remote.title.ifBlank { local?.title.orEmpty() },
            posterUrl = remote.posterUrl.ifBlank { local?.posterUrl.orEmpty() },
            categoryId = remote.categoryId.ifBlank { local?.categoryId.orEmpty() },
            genre = remote.genre.ifBlank { local?.genre.orEmpty() },
            positionMs = remote.positionMs,
            durationMs = maxOf(remote.durationMs, local?.durationMs ?: 0L),
            lastWatchedAt = maxOf(remote.lastWatchedAt, local?.lastWatchedAt ?: 0L),
            watchCount = maxOf(remote.watchCount, local?.watchCount ?: 0),
            totalWatchMs = maxOf(remote.totalWatchMs, local?.totalWatchMs ?: 0L),
            profileId = profileId,
            isCompleted = remote.isCompleted,
            updatedAt = remoteTime,
            isDeleted = remote.isDeleted
        )
    }

    fun mergeCategoryPref(
        local: CategoryPreferenceEntity?,
        remote: SyncCategoryPrefDto,
        providerId: Long,
        profileId: Long
    ): CategoryPreferenceEntity? {
        if (local != null && local.updatedAt >= remote.updatedAt) return null
        return CategoryPreferenceEntity(
            providerId = providerId,
            profileId = profileId,
            contentType = remote.contentType,
            categoryId = remote.categoryId,
            isHidden = remote.isHidden,
            isPinned = remote.isPinned,
            customOrder = remote.customOrder,
            isLocked = remote.isLocked,
            updatedAt = remote.updatedAt
        )
    }
}

@Singleton
class LanSyncRepository @Inject constructor(
    private val db: SintoniaDatabase,
    private val cipher: SecretCipher
) {
    // M3U addresses are encrypted with a device-specific key. Keep the pre-encryption LAN identity.
    private fun fingerprint(provider: ProviderEntity): String {
        if (provider.type != ProviderType.M3U) return ProviderFingerprint.compute(provider)
        val url = cipher.decrypt(provider.m3uUrl)
        check(url.isNotBlank()) { "Não foi possível ler a lista para sincronizar." }
        return ProviderFingerprint.compute(provider.copy(serverUrl = url, m3uUrl = url))
    }

    suspend fun exportPayload(deviceId: String, deviceName: String): LanSyncPayload {
        val providers = db.providerDao().getAll()
        val fpByProviderId = providers.associate { it.id to fingerprint(it) }
        val profiles = db.profileDao().getAllProfilesIncludingDeleted()
        val uuidByProfileId = profiles.associate { it.id to it.uuid }

        val favDtos = db.userStateDao().getAllFavoritesIncludingDeleted().mapNotNull { f ->
            val fp = fpByProviderId[f.providerId] ?: return@mapNotNull null
            val pUuid = uuidByProfileId[f.profileId] ?: DefaultIds.DEFAULT_PROFILE_UUID
            SyncFavoriteDto(fp, pUuid, f.contentType, f.contentId, f.addedAt, f.updatedAt, f.isDeleted)
        }
        val watchDtos = db.libraryDao().getAllWatchlistIncludingDeleted().mapNotNull { w ->
            val fp = fpByProviderId[w.providerId] ?: return@mapNotNull null
            val pUuid = uuidByProfileId[w.profileId] ?: DefaultIds.DEFAULT_PROFILE_UUID
            SyncWatchlistDto(fp, pUuid, w.contentType, w.contentId, w.addedAt, w.updatedAt, w.isDeleted)
        }
        val colDtos = db.libraryDao().getAllCollectionsIncludingDeleted().map { c ->
            val pUuid = uuidByProfileId[c.profileId] ?: DefaultIds.DEFAULT_PROFILE_UUID
            SyncCollectionDto(c.uuid, pUuid, c.name, c.createdAt, c.updatedAt, c.isDeleted)
        }
        val colItemDtos = db.libraryDao().getAllCollectionItemsIncludingDeleted().mapNotNull { ci ->
            val fp = fpByProviderId[ci.providerId] ?: return@mapNotNull null
            SyncCollectionItemDto(ci.collectionUuid, fp, ci.contentType, ci.contentId, ci.sortOrder, ci.updatedAt, ci.isDeleted)
        }
        val histDtos = db.userStateDao().getAllHistoryIncludingDeleted().mapNotNull { h ->
            val fp = fpByProviderId[h.providerId] ?: return@mapNotNull null
            val pUuid = uuidByProfileId[h.profileId] ?: DefaultIds.DEFAULT_PROFILE_UUID
            SyncHistoryDto(
                providerFingerprint = fp,
                profileUuid = pUuid,
                contentType = h.contentType,
                contentId = h.contentId,
                parentSeriesId = h.parentSeriesId,
                title = h.title,
                posterUrl = h.posterUrl,
                categoryId = h.categoryId,
                genre = h.genre,
                positionMs = h.positionMs,
                durationMs = h.durationMs,
                lastWatchedAt = h.lastWatchedAt,
                watchCount = h.watchCount,
                totalWatchMs = h.totalWatchMs,
                isCompleted = h.isCompleted,
                updatedAt = h.updatedAt,
                isDeleted = h.isDeleted
            )
        }
        val catPrefDtos = db.curationDao().getAllCategoryPreferences().mapNotNull { cp ->
            val fp = fpByProviderId[cp.providerId] ?: return@mapNotNull null
            val pUuid = uuidByProfileId[cp.profileId] ?: DefaultIds.DEFAULT_PROFILE_UUID
            SyncCategoryPrefDto(
                providerFingerprint = fp,
                profileUuid = pUuid,
                contentType = cp.contentType,
                categoryId = cp.categoryId,
                isHidden = cp.isHidden,
                isPinned = cp.isPinned,
                customOrder = cp.customOrder,
                isLocked = cp.isLocked,
                updatedAt = cp.updatedAt
            )
        }

        return LanSyncPayload(
            deviceId = deviceId,
            deviceName = deviceName,
            profiles = profiles.map {
                SyncProfileDto(it.uuid, it.name, it.avatarKey, it.isKids, it.createdAt, it.updatedAt, it.isDeleted)
            },
            favorites = favDtos,
            watchlist = watchDtos,
            collections = colDtos,
            collectionItems = colItemDtos,
            watchHistory = histDtos,
            categoryPreferences = catPrefDtos
        )
    }

    suspend fun applyRemotePayload(remote: LanSyncPayload): LanMergeResult = db.withTransaction {
        var mProfiles = 0
        var mFavs = 0
        var mWatch = 0
        var mCols = 0
        var mHist = 0
        var mCats = 0

        val providerIdByFp = db.providerDao().getAll().associateBy { fingerprint(it) }
            .mapValues { it.value.id }

        // 1. Merge profiles first so UUID -> local profileId map is complete
        val localProfilesByUuid = db.profileDao().getAllProfilesIncludingDeleted()
            .associateBy { it.uuid }
            .toMutableMap()

        for (rp in remote.profiles) {
            val local = localProfilesByUuid[rp.uuid]
            val merged = LanSyncMergeEngine.mergeProfile(local, rp)
            if (merged != null) {
                val id = if (merged.id > 0L) {
                    db.profileDao().update(merged)
                    merged.id
                } else {
                    db.profileDao().insert(merged)
                }
                localProfilesByUuid[rp.uuid] = merged.copy(id = id)
                mProfiles++
            }
        }

        val profileIdByUuid = localProfilesByUuid.mapValues { it.value.id }

        // 2. Merge favorites
        val localFavs = db.userStateDao().getAllFavoritesIncludingDeleted()
            .associateBy { "${it.providerId}:${it.profileId}:${it.contentType}:${it.contentId}" }
        for (rf in remote.favorites) {
            val pid = providerIdByFp[rf.providerFingerprint] ?: continue
            val profId = profileIdByUuid[rf.profileUuid] ?: DefaultIds.DEFAULT_PROFILE_ID
            val key = "$pid:$profId:${rf.contentType}:${rf.contentId}"
            val merged = LanSyncMergeEngine.mergeFavorite(localFavs[key], rf, pid, profId)
            if (merged != null) {
                db.userStateDao().addFavorite(merged)
                mFavs++
            }
        }

        // 3. Merge watchlist
        val localWatch = db.libraryDao().getAllWatchlistIncludingDeleted()
            .associateBy { "${it.providerId}:${it.profileId}:${it.contentType}:${it.contentId}" }
        for (rw in remote.watchlist) {
            val pid = providerIdByFp[rw.providerFingerprint] ?: continue
            val profId = profileIdByUuid[rw.profileUuid] ?: DefaultIds.DEFAULT_PROFILE_ID
            val key = "$pid:$profId:${rw.contentType}:${rw.contentId}"
            val merged = LanSyncMergeEngine.mergeWatchlist(localWatch[key], rw, pid, profId)
            if (merged != null) {
                db.libraryDao().upsertWatchlistItem(merged)
                mWatch++
            }
        }

        // 4. Merge collections & items
        val localCols = db.libraryDao().getAllCollectionsIncludingDeleted().associateBy { it.uuid }
        for (rc in remote.collections) {
            val profId = profileIdByUuid[rc.profileUuid] ?: DefaultIds.DEFAULT_PROFILE_ID
            val merged = LanSyncMergeEngine.mergeCollection(localCols[rc.uuid], rc, profId)
            if (merged != null) {
                db.libraryDao().upsertCollection(merged)
                mCols++
            }
        }
        val localColItems = db.libraryDao().getAllCollectionItemsIncludingDeleted()
            .associateBy { "${it.collectionUuid}:${it.providerId}:${it.contentType}:${it.contentId}" }
        for (rci in remote.collectionItems) {
            val pid = providerIdByFp[rci.providerFingerprint] ?: continue
            val key = "${rci.collectionUuid}:$pid:${rci.contentType}:${rci.contentId}"
            val merged = LanSyncMergeEngine.mergeCollectionItem(localColItems[key], rci, pid)
            if (merged != null) {
                db.libraryDao().upsertCollectionItem(merged)
                mCols++
            }
        }

        // 5. Merge watch history
        val localHist = db.userStateDao().getAllHistoryIncludingDeleted()
            .associateBy { "${it.providerId}:${it.profileId}:${it.contentType}:${it.contentId}" }
        for (rh in remote.watchHistory) {
            val pid = providerIdByFp[rh.providerFingerprint] ?: continue
            val profId = profileIdByUuid[rh.profileUuid] ?: DefaultIds.DEFAULT_PROFILE_ID
            val key = "$pid:$profId:${rh.contentType}:${rh.contentId}"
            val merged = LanSyncMergeEngine.mergeHistory(localHist[key], rh, pid, profId)
            if (merged != null) {
                db.userStateDao().upsertHistory(merged)
                mHist++
            }
        }

        // 6. Merge category preferences
        val localCatPrefs = db.curationDao().getAllCategoryPreferences()
            .associateBy { "${it.providerId}:${it.profileId}:${it.contentType}:${it.categoryId}" }
        for (rcp in remote.categoryPreferences) {
            val pid = providerIdByFp[rcp.providerFingerprint] ?: continue
            val profId = profileIdByUuid[rcp.profileUuid] ?: DefaultIds.DEFAULT_PROFILE_ID
            val key = "$pid:$profId:${rcp.contentType}:${rcp.categoryId}"
            val merged = LanSyncMergeEngine.mergeCategoryPref(localCatPrefs[key], rcp, pid, profId)
            if (merged != null) {
                db.curationDao().upsertCategoryPreference(merged)
                mCats++
            }
        }

        LanMergeResult(mProfiles, mFavs, mWatch, mCols, mHist, mCats)
    }
}

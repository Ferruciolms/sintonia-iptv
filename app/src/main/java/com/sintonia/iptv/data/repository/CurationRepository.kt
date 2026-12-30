package com.sintonia.iptv.data.repository

import com.sintonia.iptv.data.local.CatalogDao
import com.sintonia.iptv.data.local.CategoryEntity
import com.sintonia.iptv.data.local.CategoryPreferenceEntity
import com.sintonia.iptv.data.local.ChannelLockEntity
import com.sintonia.iptv.data.local.CurationDao
import com.sintonia.iptv.data.local.EpgDao
import com.sintonia.iptv.data.local.ExtraEpgSourceEntity
import com.sintonia.iptv.data.local.ManualEpgMappingEntity
import com.sintonia.iptv.domain.security.ParentalLockManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.sintonia.iptv.data.security.SecretCipher
import com.sintonia.iptv.data.remote.xtream.StreamUrlBuilder
import javax.inject.Inject
import javax.inject.Singleton

data class CuratedCategory(
    val category: CategoryEntity,
    val isHidden: Boolean = false,
    val isPinned: Boolean = false,
    val customOrder: Int = Int.MAX_VALUE,
    val isLocked: Boolean = false
)

@Singleton
class CurationRepository @Inject constructor(
    private val catalogDao: CatalogDao,
    private val curationDao: CurationDao,
    private val epgDao: EpgDao,
    private val cipher: SecretCipher
) {
    fun observeCuratedCategories(
        providerId: Long,
        profileId: Long,
        contentType: String,
        includeHidden: Boolean = false
    ): Flow<List<CuratedCategory>> = combine(
        catalogDao.observeCategories(providerId, contentType),
        curationDao.observeCategoryPreferences(providerId, profileId, contentType)
    ) { categories, prefs ->
        applyPreferences(categories, prefs, includeHidden)
    }

    fun observeVisibleCategories(
        providerId: Long,
        profileId: Long,
        contentType: String
    ): Flow<List<CategoryEntity>> = combine(
        catalogDao.observeCategories(providerId, contentType),
        curationDao.observeCategoryPreferences(providerId, profileId, contentType)
    ) { categories, prefs ->
        applyPreferences(categories, prefs, includeHidden = false).map { it.category }
    }.distinctUntilChanged()

    fun observeLockedCategoryIds(
        providerId: Long,
        profileId: Long,
        contentType: String
    ): Flow<Set<String>> = curationDao.observeCategoryPreferences(providerId, profileId, contentType)
        .map { prefs -> prefs.filter { it.isLocked }.map { it.categoryId }.toSet() }
        .distinctUntilChanged()

    fun observeHiddenCategoryIds(
        providerId: Long,
        profileId: Long,
        contentType: String
    ): Flow<Set<String>> = curationDao.observeCategoryPreferences(providerId, profileId, contentType)
        .map { prefs -> prefs.filter { it.isHidden }.map { it.categoryId }.toSet() }
        .distinctUntilChanged()

    suspend fun updateCategoryPreference(
        providerId: Long,
        profileId: Long,
        contentType: String,
        categoryId: String,
        transform: (CategoryPreferenceEntity) -> CategoryPreferenceEntity
    ) {
        val current = curationDao.getCategoryPreferences(providerId, profileId)
            .firstOrNull { it.contentType == contentType && it.categoryId == categoryId }
            ?: CategoryPreferenceEntity(
                providerId = providerId,
                profileId = profileId,
                contentType = contentType,
                categoryId = categoryId
            )
        curationDao.upsertCategoryPreference(
            transform(current).copy(updatedAt = System.currentTimeMillis())
        )
    }

    suspend fun swapCategoryOrder(
        providerId: Long,
        profileId: Long,
        contentType: String,
        orderedCategories: List<CuratedCategory>,
        indexA: Int,
        indexB: Int
    ) {
        if (indexA !in orderedCategories.indices || indexB !in orderedCategories.indices) return
        val mutable = orderedCategories.toMutableList()
        val tmp = mutable[indexA]
        mutable[indexA] = mutable[indexB]
        mutable[indexB] = tmp

        val now = System.currentTimeMillis()
        val updates = mutable.mapIndexed { idx, item ->
            CategoryPreferenceEntity(
                providerId = providerId,
                profileId = profileId,
                contentType = contentType,
                categoryId = item.category.categoryId,
                isHidden = item.isHidden,
                isPinned = item.isPinned,
                customOrder = idx,
                isLocked = item.isLocked,
                updatedAt = now
            )
        }
        curationDao.upsertCategoryPreferences(updates)
    }

    suspend fun autoLockAdultCategories(
        providerId: Long,
        profileId: Long
    ): Int {
        val allCats = catalogDao.getAllCategories(providerId)
        val existing = curationDao.getCategoryPreferences(providerId, profileId)
            .associateBy { "${it.contentType}:${it.categoryId}" }
        val now = System.currentTimeMillis()
        val updates = mutableListOf<CategoryPreferenceEntity>()
        for (cat in allCats) {
            if (ParentalLockManager.isLikelyAdultCategory(cat.name)) {
                val prev = existing["${cat.contentType}:${cat.categoryId}"]
                updates += (prev ?: CategoryPreferenceEntity(
                    providerId = providerId,
                    profileId = profileId,
                    contentType = cat.contentType,
                    categoryId = cat.categoryId
                )).copy(isLocked = true, updatedAt = now)
            }
        }
        if (updates.isNotEmpty()) {
            curationDao.upsertCategoryPreferences(updates)
        }
        return updates.size
    }

    // --- Channel locks ---
    fun observeLockedChannelIds(providerId: Long): Flow<Set<Long>> =
        curationDao.observeLockedChannels(providerId)
            .map { locks -> locks.filter { it.isLocked }.map { it.streamId }.toSet() }
            .distinctUntilChanged()

    suspend fun setChannelLocked(providerId: Long, streamId: Long, locked: Boolean) {
        curationDao.upsertChannelLock(
            ChannelLockEntity(
                providerId = providerId,
                streamId = streamId,
                isLocked = locked,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    // --- Extra EPG Sources ---
    fun observeExtraEpgSources(providerId: Long): Flow<List<ExtraEpgSourceEntity>> =
        curationDao.observeExtraEpgSources(providerId)

    suspend fun addExtraEpgSource(providerId: Long, name: String, url: String): Long {
        val cleanUrl = url.trim()
        require(cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
            "Informe uma URL HTTP/HTTPS válida para o XMLTV."
        }
        return curationDao.upsertExtraEpgSource(
            ExtraEpgSourceEntity(
                providerId = providerId,
                name = name.trim().ifBlank { "EPG Extra" },
                url = cipher.encrypt(StreamUrlBuilder.sourceUrl(cleanUrl)),
                enabled = true
            )
        )
    }

    suspend fun setExtraEpgSourceEnabled(id: Long, enabled: Boolean) {
        curationDao.setExtraEpgSourceEnabled(id, enabled)
    }

    suspend fun deleteExtraEpgSource(id: Long) {
        curationDao.deleteExtraEpgSource(id)
    }

    // --- Manual EPG Mappings ---
    suspend fun getAvailableEpgChannelIds(providerId: Long): List<String> =
        epgDao.getDistinctEpgChannelIds(providerId)

    suspend fun assignManualEpg(providerId: Long, streamId: Long, epgChannelId: String) {
        val cleanId = epgChannelId.trim()
        if (cleanId.isBlank()) {
            curationDao.deleteManualEpgMapping(providerId, streamId)
        } else {
            curationDao.upsertManualEpgMapping(
                ManualEpgMappingEntity(
                    providerId = providerId,
                    streamId = streamId,
                    epgChannelId = cleanId,
                    updatedAt = System.currentTimeMillis()
                )
            )
            catalogDao.updateChannelEpgId(providerId, streamId, cleanId)
        }
    }

    companion object {
        fun applyPreferences(
            categories: List<CategoryEntity>,
            prefs: List<CategoryPreferenceEntity>,
            includeHidden: Boolean
        ): List<CuratedCategory> {
            val prefById = prefs.associateBy { it.categoryId }
            return categories.map { cat ->
                val p = prefById[cat.categoryId]
                CuratedCategory(
                    category = cat,
                    isHidden = p?.isHidden ?: false,
                    isPinned = p?.isPinned ?: false,
                    customOrder = p?.customOrder ?: Int.MAX_VALUE,
                    isLocked = p?.isLocked ?: false
                )
            }
                .filter { includeHidden || !it.isHidden }
                .sortedWith(
                    compareByDescending<CuratedCategory> { it.isPinned }
                        .thenBy { it.customOrder }
                        .thenBy { it.category.sortOrder }
                        .thenBy { it.category.name.lowercase() }
                )
        }
    }
}

package com.sintonia.iptv.data.repository

import com.sintonia.iptv.data.local.DefaultIds
import com.sintonia.iptv.data.local.ProfileDao
import com.sintonia.iptv.data.local.ProfileEntity
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.domain.security.ParentalLockManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProfileRepository @Inject constructor(
    private val profileDao: ProfileDao,
    private val preferences: AppPreferences,
    private val parentalLockManager: ParentalLockManager
) {
    fun observeProfiles(): Flow<List<ProfileEntity>> = profileDao.observeProfiles()

    suspend fun getProfiles(): List<ProfileEntity> {
        ensureDefaultProfile()
        return profileDao.getProfiles()
    }

    suspend fun ensureDefaultProfile(): ProfileEntity {
        val existing = profileDao.getById(DefaultIds.DEFAULT_PROFILE_ID)
        if (existing != null) return existing
        val now = System.currentTimeMillis()
        val defaultProfile = ProfileEntity(
            id = DefaultIds.DEFAULT_PROFILE_ID,
            uuid = DefaultIds.DEFAULT_PROFILE_UUID,
            name = "Principal",
            avatarKey = "default",
            isKids = false,
            createdAt = now,
            updatedAt = now
        )
        profileDao.insert(defaultProfile)
        return defaultProfile
    }

    suspend fun getActiveProfile(): ProfileEntity {
        val activeId = preferences.settings.first().activeProfileId
        return profileDao.getById(activeId)?.takeIf { !it.isDeleted }
            ?: ensureDefaultProfile()
    }

    suspend fun selectProfile(profileId: Long) {
        parentalLockManager.lockSession()
        preferences.setActiveProfileId(profileId)
    }

    suspend fun createProfile(
        name: String,
        avatarKey: String = "default",
        isKids: Boolean = false
    ): Long {
        val now = System.currentTimeMillis()
        val entity = ProfileEntity(
            uuid = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { "Perfil" },
            avatarKey = avatarKey,
            isKids = isKids,
            createdAt = now,
            updatedAt = now
        )
        return profileDao.insert(entity)
    }

    suspend fun updateProfile(profile: ProfileEntity) {
        profileDao.update(profile.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteProfile(profileId: Long) {
        if (profileId == DefaultIds.DEFAULT_PROFILE_ID) return
        profileDao.softDelete(profileId)
        val activeId = preferences.settings.first().activeProfileId
        if (activeId == profileId) {
            selectProfile(DefaultIds.DEFAULT_PROFILE_ID)
        }
    }
}

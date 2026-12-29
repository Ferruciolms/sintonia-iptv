package com.sintonia.iptv.data.repository

import androidx.room.withTransaction
import com.sintonia.iptv.data.local.CatalogDao
import com.sintonia.iptv.data.local.CurationDao
import com.sintonia.iptv.data.local.EpgDao
import com.sintonia.iptv.data.local.EpgReminderDao
import com.sintonia.iptv.data.local.LibraryDao
import com.sintonia.iptv.data.local.ProviderDao
import com.sintonia.iptv.data.local.ProviderEntity
import com.sintonia.iptv.data.local.ProviderType
import com.sintonia.iptv.data.local.SearchDao
import com.sintonia.iptv.data.local.SintoniaDatabase
import com.sintonia.iptv.data.local.UserStateDao
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.remote.xtream.StreamUrlBuilder
import com.sintonia.iptv.data.remote.xtream.XtreamApi
import com.sintonia.iptv.data.security.SecretCipher
import com.sintonia.iptv.sync.CatalogSyncCoordinator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

data class XtreamValidationResult(
    val providerId: Long,
    val status: String,
    val expDateEpochSec: Long,
    val activeConnections: Int,
    val maxConnections: Int,
    val serverTimezone: String
)

@Singleton
class ProviderRepository @Inject constructor(
    private val db: SintoniaDatabase,
    private val providerDao: ProviderDao,
    private val catalogDao: CatalogDao,
    private val curationDao: CurationDao,
    private val libraryDao: LibraryDao,
    private val epgDao: EpgDao,
    private val epgReminderDao: EpgReminderDao,
    private val userStateDao: UserStateDao,
    private val searchDao: SearchDao,
    private val xtreamApi: XtreamApi,
    private val cipher: SecretCipher,
    private val preferences: AppPreferences,
    private val syncCoordinator: CatalogSyncCoordinator
) {
    fun observeProviders(): Flow<List<ProviderEntity>> = providerDao.observeAll()

    fun observeProvider(id: Long): Flow<ProviderEntity?> = providerDao.observeById(id)

    suspend fun getProvider(id: Long): ProviderEntity? = providerDao.getById(id)

    suspend fun getAllProviders(): List<ProviderEntity> = providerDao.getAll()

    suspend fun getActiveProvider(): ProviderEntity? {
        val activeId = preferences.settings.first().activeProviderId
        return if (activeId != null) {
            providerDao.getById(activeId) ?: providerDao.getAll().firstOrNull()
        } else {
            providerDao.getAll().firstOrNull()
        }
    }

    fun decryptPassword(provider: ProviderEntity): String = cipher.decrypt(provider.encryptedPassword)

    suspend fun validateAndAddXtreamProvider(
        name: String,
        rawServerUrl: String,
        username: String,
        password: String
    ): Result<XtreamValidationResult> = runCatching {
        val normalizedUrl = StreamUrlBuilder.sourceUrl(rawServerUrl, server = true)
        require(username.isNotBlank()) { "Informe o usuário." }
        require(password.isNotBlank()) { "Informe a senha." }

        val auth = xtreamApi.authenticate(
            url = StreamUrlBuilder.playerApiUrl(normalizedUrl),
            username = username.trim(),
            password = password
        )
        val userInfo = auth.userInfo
            ?: error("Resposta inválida do servidor Xtream.")
        if (userInfo.auth == 0) {
            error("Credenciais inválidas ou conta inativa.")
        }

        val serverInfo = auth.serverInfo
        val entity = ProviderEntity(
            name = name.trim().ifBlank { normalizedUrl.removePrefix("http://").removePrefix("https://") },
            type = ProviderType.XTREAM,
            serverUrl = normalizedUrl,
            username = username.trim(),
            encryptedPassword = cipher.encrypt(password),
            epgUrl = "",
            serverTimezone = serverInfo?.timezone?.ifBlank { "UTC" } ?: "UTC",
            accountStatus = userInfo.status.ifBlank { "Active" },
            expDateEpochSec = userInfo.expDate,
            activeConnections = userInfo.activeCons,
            maxConnections = userInfo.maxConnections.coerceAtLeast(1)
        )
        val id = providerDao.insert(entity)
        preferences.setActiveProviderId(id)

        XtreamValidationResult(
            providerId = id,
            status = entity.accountStatus,
            expDateEpochSec = entity.expDateEpochSec,
            activeConnections = entity.activeConnections,
            maxConnections = entity.maxConnections,
            serverTimezone = entity.serverTimezone
        )
    }

    suspend fun addM3uProvider(
        name: String,
        m3uUrl: String,
        epgUrl: String
    ): Result<Long> = runCatching {
        val cleanM3u = StreamUrlBuilder.sourceUrl(m3uUrl)
        val cleanEpg = epgUrl.trim().takeIf { it.isNotBlank() }?.let { StreamUrlBuilder.sourceUrl(it) }.orEmpty()
        val protectedUrl = cipher.encrypt(cleanM3u)

        val entity = ProviderEntity(
            name = name.trim().ifBlank { "Lista M3U" },
            type = ProviderType.M3U,
            serverUrl = protectedUrl,
            m3uUrl = protectedUrl,
            epgUrl = cipher.encrypt(cleanEpg),
            accountStatus = "Active"
        )
        val id = providerDao.insert(entity)
        preferences.setActiveProviderId(id)
        id
    }

    suspend fun setActiveProvider(providerId: Long) {
        preferences.setActiveProviderId(providerId)
    }

    suspend fun deleteProvider(providerId: Long) = syncCoordinator.withProviderLock(providerId) {
        db.withTransaction {
            catalogDao.deleteAllProviderCatalog(providerId)
            curationDao.deleteCategoryPreferencesForProvider(providerId)
            curationDao.deleteChannelLocksForProvider(providerId)
            curationDao.deleteExtraEpgSourcesForProvider(providerId)
            curationDao.deleteManualEpgMappingsForProvider(providerId)
            libraryDao.deleteWatchlistForProvider(providerId)
            libraryDao.deleteCollectionItemsForProvider(providerId)
            epgDao.deleteAllForProvider(providerId)
            epgReminderDao.deleteForProvider(providerId)
            userStateDao.deleteFavoritesForProvider(providerId)
            userStateDao.deleteHistoryForProvider(providerId)
            userStateDao.deleteSyncState(providerId)
            searchDao.deleteForProvider(providerId)
            providerDao.deleteById(providerId)
        }
        if (preferences.settings.first().activeProviderId == providerId) {
            preferences.setActiveProviderId(providerDao.getAll().firstOrNull()?.id)
        }
    }
}

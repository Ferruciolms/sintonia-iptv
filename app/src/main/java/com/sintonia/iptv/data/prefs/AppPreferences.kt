package com.sintonia.iptv.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "sintonia_prefs")

enum class BufferProfile(
    val key: String,
    val label: String,
    val liveMinMs: Int,
    val liveMaxMs: Int,
    val livePlaybackMs: Int,
    val liveRebufferMs: Int,
    val vodMinMs: Int,
    val vodMaxMs: Int,
    val vodPlaybackMs: Int,
    val vodRebufferMs: Int
) {
    FAST_ZAP(
        key = "fast_zap",
        label = "Zapping rápido",
        liveMinMs = 2_500,
        liveMaxMs = 15_000,
        livePlaybackMs = 800,
        liveRebufferMs = 1_500,
        vodMinMs = 10_000,
        vodMaxMs = 45_000,
        vodPlaybackMs = 1_500,
        vodRebufferMs = 3_000
    ),
    BALANCED(
        key = "balanced",
        label = "Equilibrado",
        liveMinMs = 5_000,
        liveMaxMs = 25_000,
        livePlaybackMs = 1_500,
        liveRebufferMs = 3_000,
        vodMinMs = 15_000,
        vodMaxMs = 60_000,
        vodPlaybackMs = 2_500,
        vodRebufferMs = 5_000
    ),
    ANTI_STUTTER(
        key = "anti_stutter",
        label = "Anti-travamento",
        liveMinMs = 12_000,
        liveMaxMs = 50_000,
        livePlaybackMs = 3_000,
        liveRebufferMs = 5_000,
        vodMinMs = 25_000,
        vodMaxMs = 90_000,
        vodPlaybackMs = 4_000,
        vodRebufferMs = 8_000
    );

    companion object {
        fun fromKey(key: String?): BufferProfile =
            entries.firstOrNull { it.key == key } ?: BALANCED
    }
}

data class UserSettings(
    val activeProviderId: Long? = null,
    val activeProfileId: Long = 1L,
    val syncIntervalHours: Int = 12,
    val syncWifiOnly: Boolean = false,
    val liveStreamFormat: String = "ts",
    val userAgent: String = DEFAULT_USER_AGENT,
    val epgOffsetHours: Int = 0,
    val livePreviewEnabled: Boolean = true,
    val lastChannelId: Long? = null,
    val launchLastChannel: Boolean = false,
    val bufferProfile: BufferProfile = BufferProfile.BALANCED,
    val autoFallbackFormat: Boolean = true,
    val groupDuplicateChannels: Boolean = true,
    val showProfilePickerOnLaunch: Boolean = true,
    val parentalPinHash: String = "",
    val parentalPinSalt: String = "",
    val lanSyncEnabled: Boolean = false,
    val deviceId: String = "",
    val autoCheckAppUpdates: Boolean = true,
    val skippedUpdateTag: String = "",
    val lastUpdateCheckMs: Long = 0L,
    val lastReleaseEtag: String = ""
) {
    companion object {
        const val DEFAULT_USER_AGENT = "SintoniaIPTV/2.0 (Android)"
    }
}

@Singleton
class AppPreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val ACTIVE_PROVIDER_ID = longPreferencesKey("active_provider_id")
        val ACTIVE_PROFILE_ID = longPreferencesKey("active_profile_id")
        val SYNC_INTERVAL_HOURS = intPreferencesKey("sync_interval_hours")
        val SYNC_WIFI_ONLY = booleanPreferencesKey("sync_wifi_only")
        val LIVE_STREAM_FORMAT = stringPreferencesKey("live_stream_format")
        val USER_AGENT = stringPreferencesKey("user_agent")
        val EPG_OFFSET_HOURS = intPreferencesKey("epg_offset_hours")
        val LIVE_PREVIEW_ENABLED = booleanPreferencesKey("live_preview_enabled")
        val LAST_CHANNEL_ID = longPreferencesKey("last_channel_id")
        val LAUNCH_LAST_CHANNEL = booleanPreferencesKey("launch_last_channel")
        val BUFFER_PROFILE = stringPreferencesKey("buffer_profile")
        val AUTO_FALLBACK_FORMAT = booleanPreferencesKey("auto_fallback_format")
        val GROUP_DUPLICATE_CHANNELS = booleanPreferencesKey("group_duplicate_channels")
        val SHOW_PROFILE_PICKER = booleanPreferencesKey("show_profile_picker_on_launch")
        val PARENTAL_PIN_HASH = stringPreferencesKey("parental_pin_hash")
        val PARENTAL_PIN_SALT = stringPreferencesKey("parental_pin_salt")
        val LAN_SYNC_ENABLED = booleanPreferencesKey("lan_sync_enabled")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val AUTO_CHECK_APP_UPDATES = booleanPreferencesKey("auto_check_app_updates")
        val SKIPPED_UPDATE_TAG = stringPreferencesKey("skipped_update_tag")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val LAST_RELEASE_ETAG = stringPreferencesKey("last_release_etag")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            activeProviderId = prefs[Keys.ACTIVE_PROVIDER_ID],
            activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID] ?: 1L,
            syncIntervalHours = prefs[Keys.SYNC_INTERVAL_HOURS] ?: 12,
            syncWifiOnly = prefs[Keys.SYNC_WIFI_ONLY] ?: false,
            liveStreamFormat = prefs[Keys.LIVE_STREAM_FORMAT] ?: "ts",
            userAgent = prefs[Keys.USER_AGENT] ?: UserSettings.DEFAULT_USER_AGENT,
            epgOffsetHours = prefs[Keys.EPG_OFFSET_HOURS] ?: 0,
            livePreviewEnabled = prefs[Keys.LIVE_PREVIEW_ENABLED] ?: true,
            lastChannelId = prefs[Keys.LAST_CHANNEL_ID],
            launchLastChannel = prefs[Keys.LAUNCH_LAST_CHANNEL] ?: false,
            bufferProfile = BufferProfile.fromKey(prefs[Keys.BUFFER_PROFILE]),
            autoFallbackFormat = prefs[Keys.AUTO_FALLBACK_FORMAT] ?: true,
            groupDuplicateChannels = prefs[Keys.GROUP_DUPLICATE_CHANNELS] ?: true,
            showProfilePickerOnLaunch = prefs[Keys.SHOW_PROFILE_PICKER] ?: true,
            parentalPinHash = prefs[Keys.PARENTAL_PIN_HASH].orEmpty(),
            parentalPinSalt = prefs[Keys.PARENTAL_PIN_SALT].orEmpty(),
            lanSyncEnabled = prefs[Keys.LAN_SYNC_ENABLED] ?: false,
            deviceId = prefs[Keys.DEVICE_ID].orEmpty(),
            autoCheckAppUpdates = prefs[Keys.AUTO_CHECK_APP_UPDATES] ?: true,
            skippedUpdateTag = prefs[Keys.SKIPPED_UPDATE_TAG].orEmpty(),
            lastUpdateCheckMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L,
            lastReleaseEtag = prefs[Keys.LAST_RELEASE_ETAG].orEmpty()
        )
    }

    suspend fun getOrCreateDeviceId(): String {
        var resolved = ""
        context.dataStore.edit { prefs ->
            val existing = prefs[Keys.DEVICE_ID]
            if (existing.isNullOrBlank()) {
                val created = UUID.randomUUID().toString()
                prefs[Keys.DEVICE_ID] = created
                resolved = created
            } else {
                resolved = existing
            }
        }
        return resolved
    }

    suspend fun setActiveProviderId(id: Long?) {
        context.dataStore.edit { prefs ->
            if (prefs[Keys.ACTIVE_PROVIDER_ID] != id) prefs.remove(Keys.LAST_CHANNEL_ID)
            if (id == null) prefs.remove(Keys.ACTIVE_PROVIDER_ID)
            else prefs[Keys.ACTIVE_PROVIDER_ID] = id
        }
    }

    suspend fun setActiveProfileId(id: Long) {
        context.dataStore.edit { it[Keys.ACTIVE_PROFILE_ID] = id }
    }

    suspend fun setSyncIntervalHours(hours: Int) {
        context.dataStore.edit { it[Keys.SYNC_INTERVAL_HOURS] = hours }
    }

    suspend fun setSyncWifiOnly(wifiOnly: Boolean) {
        context.dataStore.edit { it[Keys.SYNC_WIFI_ONLY] = wifiOnly }
    }

    suspend fun setLiveStreamFormat(format: String) {
        context.dataStore.edit { it[Keys.LIVE_STREAM_FORMAT] = format }
    }

    suspend fun setUserAgent(userAgent: String) {
        context.dataStore.edit { it[Keys.USER_AGENT] = userAgent.ifBlank { UserSettings.DEFAULT_USER_AGENT } }
    }

    suspend fun setEpgOffsetHours(hours: Int) {
        context.dataStore.edit { it[Keys.EPG_OFFSET_HOURS] = hours.coerceIn(-12, 12) }
    }

    suspend fun setLivePreviewEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LIVE_PREVIEW_ENABLED] = enabled }
    }

    suspend fun setLastChannelId(channelId: Long) {
        context.dataStore.edit { it[Keys.LAST_CHANNEL_ID] = channelId }
    }

    suspend fun setLaunchLastChannel(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LAUNCH_LAST_CHANNEL] = enabled }
    }

    suspend fun setBufferProfile(profile: BufferProfile) {
        context.dataStore.edit { it[Keys.BUFFER_PROFILE] = profile.key }
    }

    suspend fun setAutoFallbackFormat(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_FALLBACK_FORMAT] = enabled }
    }

    suspend fun setGroupDuplicateChannels(enabled: Boolean) {
        context.dataStore.edit { it[Keys.GROUP_DUPLICATE_CHANNELS] = enabled }
    }

    suspend fun setShowProfilePickerOnLaunch(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_PROFILE_PICKER] = enabled }
    }

    suspend fun setParentalPin(hash: String, salt: String) {
        context.dataStore.edit {
            it[Keys.PARENTAL_PIN_HASH] = hash
            it[Keys.PARENTAL_PIN_SALT] = salt
        }
    }

    suspend fun clearParentalPin() {
        context.dataStore.edit {
            it.remove(Keys.PARENTAL_PIN_HASH)
            it.remove(Keys.PARENTAL_PIN_SALT)
        }
    }

    suspend fun setLanSyncEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LAN_SYNC_ENABLED] = enabled }
    }

    suspend fun setAutoCheckAppUpdates(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_CHECK_APP_UPDATES] = enabled }
    }

    suspend fun setSkippedUpdateTag(tag: String) {
        context.dataStore.edit { it[Keys.SKIPPED_UPDATE_TAG] = tag }
    }

    suspend fun recordUpdateCheck(timestampMs: Long, etag: String?) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_UPDATE_CHECK_MS] = timestampMs
            if (etag != null) {
                if (etag.isBlank()) prefs.remove(Keys.LAST_RELEASE_ETAG)
                else prefs[Keys.LAST_RELEASE_ETAG] = etag
            }
        }
    }
}

package com.sintonia.iptv.domain.security

import com.sintonia.iptv.data.prefs.AppPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ParentalLockManager @Inject constructor(
    private val preferences: AppPreferences
) {
    private val _unlockedUntilMs = MutableStateFlow(0L)
    val unlockedUntilMs: StateFlow<Long> = _unlockedUntilMs.asStateFlow()

    fun isSessionUnlocked(nowMs: Long = System.currentTimeMillis()): Boolean =
        _unlockedUntilMs.value > nowMs

    fun lockSession() {
        _unlockedUntilMs.value = 0L
    }

    suspend fun hasPinConfigured(): Boolean =
        preferences.settings.first().parentalPinHash.isNotBlank()

    suspend fun setPin(pin: String): Boolean {
        if (!isValidPinFormat(pin)) return false
        val salt = generateSalt()
        val hash = hashPin(pin, salt)
        preferences.setParentalPin(hash, salt)
        lockSession()
        return true
    }

    suspend fun clearPin() {
        preferences.clearParentalPin()
        lockSession()
    }

    suspend fun verifyCurrentPin(pin: String): Boolean {
        val settings = preferences.settings.first()
        return verifyHash(pin, settings.parentalPinSalt, settings.parentalPinHash)
    }

    suspend fun verifyAndUnlock(
        pin: String,
        unlockDurationMs: Long = DEFAULT_UNLOCK_DURATION_MS,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val settings = preferences.settings.first()
        if (settings.parentalPinHash.isBlank()) return true
        val ok = verifyHash(pin, settings.parentalPinSalt, settings.parentalPinHash)
        if (ok) {
            _unlockedUntilMs.value = nowMs + unlockDurationMs
        }
        return ok
    }

    companion object {
        const val DEFAULT_UNLOCK_DURATION_MS = 30 * 60_000L

        private val ADULT_REGEX = Regex(
            """(?<![\p{L}\d])(xxx|adulto?s?|18\+|\+18|erotic[oa]?s?|porn[oô]?|sexy|playboy|priv[eê]|venus|sex\s*zone)(?![\p{L}\d])""",
            RegexOption.IGNORE_CASE
        )

        fun isLikelyAdultCategory(name: String): Boolean = ADULT_REGEX.containsMatchIn(name)

        fun isValidPinFormat(pin: String): Boolean = pin.length == 4 && pin.all { it.isDigit() }

        fun generateSalt(): String {
            val bytes = ByteArray(16)
            SecureRandom().nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }

        fun hashPin(pin: String, salt: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$salt:$pin".toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun verifyHash(pin: String, salt: String, expectedHash: String): Boolean {
            if (expectedHash.isBlank()) return false
            return MessageDigest.isEqual(
                hashPin(pin, salt).toByteArray(Charsets.UTF_8),
                expectedHash.toByteArray(Charsets.UTF_8)
            )
        }
    }
}

package com.sintonia.iptv.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

interface SecretCipher {
    fun encrypt(plainText: String): String
    fun decrypt(cipherText: String): String
}

@Singleton
class CredentialCipher @Inject constructor() : SecretCipher {

    override fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        return try {
            val key = credentialKey
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + encrypted.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
            PREFIX_ENC + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (e: Exception) {
            throw IllegalStateException("Falha ao criptografar credencial com AndroidKeyStore", e)
        }
    }

    override fun decrypt(cipherText: String): String {
        if (cipherText.isEmpty()) return ""
        return try {
            when {
                cipherText.startsWith(PREFIX_ENC) -> {
                    val data = Base64.decode(cipherText.removePrefix(PREFIX_ENC), Base64.NO_WRAP)
                    val iv = data.copyOfRange(0, GCM_IV_LENGTH)
                    val payload = data.copyOfRange(GCM_IV_LENGTH, data.size)
                    val cipher = Cipher.getInstance(TRANSFORMATION)
                    cipher.init(Cipher.DECRYPT_MODE, credentialKey, GCMParameterSpec(GCM_TAG_LENGTH, iv))
                    String(cipher.doFinal(payload), Charsets.UTF_8)
                }
                cipherText.startsWith(PREFIX_PLAIN) -> {
                    val raw = Base64.decode(cipherText.removePrefix(PREFIX_PLAIN), Base64.NO_WRAP)
                    String(raw, Charsets.UTF_8)
                }
                else -> cipherText
            }
        } catch (_: Exception) {
            ""
        }
    }

    // A catalog may contain thousands of URLs. Reuse the Keystore handle, never the Cipher or IV.
    private val credentialKey: SecretKey by lazy { loadOrCreateKey() }

    private fun loadOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "sintonia_iptv_cred_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH = 12
        private const val GCM_TAG_LENGTH = 128
        private const val PREFIX_ENC = "enc:v1:"
        private const val PREFIX_PLAIN = "b64:v1:"
    }
}

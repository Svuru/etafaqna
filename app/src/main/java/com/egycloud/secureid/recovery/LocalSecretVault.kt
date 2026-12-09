package com.egycloud.secureid.recovery

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts sensitive local-only secrets (such as fallback device TOTP Base32 secrets when
 * operating without the Cloudflare Worker RP) using AndroidKeyStore AES-256-GCM.
 * Never persists plaintext TOTP secrets in SharedPreferences when AndroidKeyStore is available.
 */
class LocalSecretVault(
    context: Context,
    private val uid: String
) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "etafaqna_secure_id_totp_$uid",
        Context.MODE_PRIVATE
    )

    fun saveSecret(secretBase32: String): Boolean {
        val clean = secretBase32.trim()
        if (clean.isEmpty()) return false
        val encrypted = encryptWithKeystore(clean)
        return if (encrypted != null) {
            prefs.edit()
                .putString(KEY_TOTP_ENC_CIPHERTEXT, encrypted.first)
                .putString(KEY_TOTP_ENC_IV, encrypted.second)
                .remove(KEY_TOTP_LEGACY_PLAIN)
                .apply()
            true
        } else {
            // Do not store plaintext secrets on unencrypted disk in Android runtime;
            // only returns false so caller can report inability if Keystore failed.
            false
        }
    }

    fun loadSecret(): String? {
        val ct = prefs.getString(KEY_TOTP_ENC_CIPHERTEXT, null)
        val iv = prefs.getString(KEY_TOTP_ENC_IV, null)
        if (!ct.isNullOrBlank() && !iv.isNullOrBlank()) {
            return decryptWithKeystore(ct, iv)?.takeIf { it.isNotBlank() }
        }
        // Migrate legacy plaintext entry if present from Phase 1 into AndroidKeyStore AES-GCM
        val legacy = prefs.getString(KEY_TOTP_LEGACY_PLAIN, null)?.takeIf { it.isNotBlank() }
        if (legacy != null) {
            if (saveSecret(legacy)) {
                return legacy
            }
        }
        return null
    }

    fun hasSecret(): Boolean {
        return (!prefs.getString(KEY_TOTP_ENC_CIPHERTEXT, null).isNullOrBlank() &&
            !prefs.getString(KEY_TOTP_ENC_IV, null).isNullOrBlank()) ||
            !prefs.getString(KEY_TOTP_LEGACY_PLAIN, null).isNullOrBlank()
    }

    fun loadLastUsedStep(): Long = prefs.getLong(KEY_TOTP_LAST_STEP, -1L)

    fun saveLastUsedStep(step: Long) {
        prefs.edit().putLong(KEY_TOTP_LAST_STEP, step).apply()
    }

    fun clearSecret() {
        prefs.edit()
            .remove(KEY_TOTP_ENC_CIPHERTEXT)
            .remove(KEY_TOTP_ENC_IV)
            .remove(KEY_TOTP_LEGACY_PLAIN)
            .remove(KEY_TOTP_LAST_STEP)
            .apply()
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val alias = keyAliasForUid(uid)
            if (ks.containsAlias(alias)) {
                ks.deleteEntry(alias)
            }
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val alias = keyAliasForUid(uid)
        val existing = ks.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        kg.init(spec)
        return kg.generateKey()
    }

    private fun encryptWithKeystore(plaintext: String): Pair<String, String>? = runCatching {
        val key = getOrCreateKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD("totp:$uid".toByteArray(StandardCharsets.UTF_8))
        val ct = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val enc = Base64.getUrlEncoder().withoutPadding()
        enc.encodeToString(ct) to enc.encodeToString(cipher.iv)
    }.getOrNull()

    private fun decryptWithKeystore(ctB64: String, ivB64: String): String? = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val key = ks.getKey(keyAliasForUid(uid), null) as? SecretKey ?: return null
        val dec = Base64.getUrlDecoder()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(128, dec.decode(ivB64))
        cipher.init(Cipher.DECRYPT_MODE, key, spec)
        cipher.updateAAD("totp:$uid".toByteArray(StandardCharsets.UTF_8))
        String(cipher.doFinal(dec.decode(ctB64)), StandardCharsets.UTF_8)
    }.getOrNull()

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_TOTP_ENC_CIPHERTEXT = "totp_secret_gcm_ct"
        private const val KEY_TOTP_ENC_IV = "totp_secret_gcm_iv"
        private const val KEY_TOTP_LEGACY_PLAIN = "totp_secret_base32"
        private const val KEY_TOTP_LAST_STEP = "totp_last_used_step"

        private fun keyAliasForUid(uid: String): String =
            "egy_cloud_totp_aes_${uid.filter { it.isLetterOrDigit() }.take(24)}"
    }
}

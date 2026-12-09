package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object PdfEncryptionHelper {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "etafaqna_pdf_sync_aes_key_v1"
    private const val FALLBACK_KEY_FILE = "etafaqna_pdf_sync_fallback.key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_LENGTH_BYTES = 12
    private const val AES_KEY_SIZE_BYTES = 32

    private val MAGIC_HEADER = byteArrayOf(
        'E'.code.toByte(),
        'T'.code.toByte(),
        'P'.code.toByte(),
        1.toByte()
    )

    private val secureRandom = SecureRandom()

    fun getOrCreateMasterKey(context: Context): SecretKey {
        val keystoreKey = runCatching {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) {
                existing
            } else {
                val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build()
                keyGen.init(spec)
                keyGen.generateKey()
            }
        }.getOrNull()

        if (keystoreKey != null) return keystoreKey

        // Fallback private key file for environments without AndroidKeyStore hardware backing (e.g. JVM tests)
        val appDir = runCatching { context.noBackupFilesDir }.getOrNull() ?: context.filesDir
        val keyFile = File(appDir, FALLBACK_KEY_FILE)
        val keyBytes = if (keyFile.exists() && keyFile.length() == AES_KEY_SIZE_BYTES.toLong()) {
            keyFile.readBytes()
        } else {
            ByteArray(AES_KEY_SIZE_BYTES).also { bytes ->
                secureRandom.nextBytes(bytes)
                keyFile.parentFile?.mkdirs()
                keyFile.writeBytes(bytes)
            }
        }
        return SecretKeySpec(keyBytes, "AES")
    }

    fun encryptPdfBytes(plainBytes: ByteArray, context: Context): ByteArray {
        val key = getOrCreateMasterKey(context)
        return encryptPdfBytes(plainBytes, key)
    }

    fun encryptPdfBytes(plainBytes: ByteArray, secretKey: SecretKey): ByteArray {
        require(plainBytes.isNotEmpty()) { "Cannot encrypt empty PDF payload." }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        require(iv != null && iv.size == IV_LENGTH_BYTES) {
            "Unexpected AES-GCM IV length: ${iv?.size}"
        }
        val cipherTextWithTag = cipher.doFinal(plainBytes)

        val output = ByteArray(MAGIC_HEADER.size + iv.size + cipherTextWithTag.size)
        System.arraycopy(MAGIC_HEADER, 0, output, 0, MAGIC_HEADER.size)
        System.arraycopy(iv, 0, output, MAGIC_HEADER.size, iv.size)
        System.arraycopy(
            cipherTextWithTag,
            0,
            output,
            MAGIC_HEADER.size + iv.size,
            cipherTextWithTag.size
        )
        return output
    }

    fun decryptPdfBytes(encryptedPackage: ByteArray, context: Context): ByteArray {
        val key = getOrCreateMasterKey(context)
        return decryptPdfBytes(encryptedPackage, key)
    }

    fun decryptPdfBytes(encryptedPackage: ByteArray, secretKey: SecretKey): ByteArray {
        val minSize = MAGIC_HEADER.size + IV_LENGTH_BYTES + (GCM_TAG_BITS / 8) + 1
        require(encryptedPackage.size >= minSize) { "Encrypted PDF package is truncated." }
        for (i in MAGIC_HEADER.indices) {
            require(encryptedPackage[i] == MAGIC_HEADER[i]) { "Invalid encrypted PDF header." }
        }
        val ivStart = MAGIC_HEADER.size
        val cipherStart = ivStart + IV_LENGTH_BYTES
        val iv = encryptedPackage.copyOfRange(ivStart, cipherStart)
        val cipherTextWithTag = encryptedPackage.copyOfRange(cipherStart, encryptedPackage.size)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(cipherTextWithTag)
    }

    fun isEncryptedEnvelope(bytes: ByteArray): Boolean {
        val minSize = MAGIC_HEADER.size + IV_LENGTH_BYTES + (GCM_TAG_BITS / 8) + 1
        if (bytes.size < minSize) return false
        return MAGIC_HEADER.indices.all { idx -> bytes[idx] == MAGIC_HEADER[idx] }
    }
}

package com.egycloud.secureid.recovery

import com.egycloud.secureid.model.RecoveryCodeBatch
import com.egycloud.secureid.model.RecoveryCodeHashEntry
import com.egycloud.secureid.model.RecoveryCodeState
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

data class TotpCheckResult(
    val valid: Boolean,
    val matchedStep: Long = -1L,
    val reason: String = ""
)

/**
 * Standards-based RFC 6238 HMAC-SHA1 TOTP + CSPRNG single-use recovery codes.
 * Recovery codes are NEVER stored in plaintext after initial single display;
 * only per-code salted PBKDF2-SHA256 (100,000 iterations) digests are persisted.
 */
class AccountRecoveryManager(
    private val secureRandom: SecureRandom = SecureRandom(),
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {

    companion object {
        private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        private const val RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // Unambiguous chars
        private const val RECOVERY_CODE_LENGTH = 10
        private const val DEFAULT_RECOVERY_COUNT = 8
        private const val TOTP_PERIOD_SECONDS = 30L
        private const val TOTP_DIGITS = 6
        private const val TOTP_WINDOW_DRIFT = 1
        private const val PBKDF2_ITERATIONS = 100_000
        private const val PBKDF2_PREFIX = "pbkdf2_sha256_100k:"
    }

    fun generateTotpSecretBase32(numBytes: Int = 20): String {
        val raw = ByteArray(numBytes)
        secureRandom.nextBytes(raw)
        return encodeBase32(raw)
    }

    fun buildOtpAuthUri(
        issuer: String = "Egy Cloud Secure ID",
        accountLabel: String,
        secretBase32: String
    ): String {
        val cleanIssuer = URLEncoder.encode(issuer, "UTF-8").replace("+", "%20")
        val cleanAccount = URLEncoder.encode(accountLabel, "UTF-8").replace("+", "%20")
        return "otpauth://totp/$cleanIssuer:$cleanAccount?secret=$secretBase32&issuer=$cleanIssuer&algorithm=SHA1&digits=$TOTP_DIGITS&period=$TOTP_PERIOD_SECONDS"
    }

    fun computeTotpStep(timeMs: Long = nowProvider()): Long =
        (timeMs / 1000L) / TOTP_PERIOD_SECONDS

    fun computeTotpCode(
        secretBase32: String,
        timeMs: Long = nowProvider(),
        stepOffset: Long = 0L
    ): String {
        val keyBytes = decodeBase32(secretBase32)
        require(keyBytes.isNotEmpty()) { "Invalid Base32 secret" }
        val counter = computeTotpStep(timeMs) + stepOffset
        val counterBytes = ByteBuffer.allocate(8).putLong(counter).array()

        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(keyBytes, "HmacSHA1"))
        val hmac = mac.doFinal(counterBytes)

        val offset = hmac[hmac.size - 1].toInt() and 0x0F
        val binary = ((hmac[offset].toInt() and 0x7F) shl 24) or
            ((hmac[offset + 1].toInt() and 0xFF) shl 16) or
            ((hmac[offset + 2].toInt() and 0xFF) shl 8) or
            (hmac[offset + 3].toInt() and 0xFF)
        val modulo = 10.0.pow(TOTP_DIGITS.toDouble()).toInt()
        val otp = binary % modulo
        return otp.toString().padStart(TOTP_DIGITS, '0')
    }

    fun verifyTotpCode(
        secretBase32: String,
        candidateCode: String,
        timeMs: Long = nowProvider(),
        lastUsedStep: Long = -1L
    ): Boolean = verifyTotpCodeDetailed(secretBase32, candidateCode, timeMs, lastUsedStep).valid

    fun verifyTotpCodeDetailed(
        secretBase32: String,
        candidateCode: String,
        timeMs: Long = nowProvider(),
        lastUsedStep: Long = -1L
    ): TotpCheckResult {
        val normalized = candidateCode.filter { it.isDigit() }
        if (normalized.length != TOTP_DIGITS || secretBase32.isBlank()) {
            return TotpCheckResult(valid = false, reason = "INVALID_FORMAT")
        }
        val baseStep = computeTotpStep(timeMs)
        for (offset in -TOTP_WINDOW_DRIFT..TOTP_WINDOW_DRIFT) {
            val expected = runCatching { computeTotpCode(secretBase32, timeMs, offset.toLong()) }.getOrNull()
            if (expected != null && constantTimeEquals(expected, normalized)) {
                val matchedStep = baseStep + offset
                if (matchedStep <= lastUsedStep) {
                    return TotpCheckResult(valid = false, matchedStep = matchedStep, reason = "TOTP_CODE_ALREADY_USED")
                }
                return TotpCheckResult(valid = true, matchedStep = matchedStep)
            }
        }
        return TotpCheckResult(valid = false, reason = "TOTP_CODE_INVALID")
    }

    fun remainingSecondsInPeriod(timeMs: Long = nowProvider()): Int {
        val elapsed = ((timeMs / 1000L) % TOTP_PERIOD_SECONDS).toInt()
        return (TOTP_PERIOD_SECONDS.toInt() - elapsed).coerceIn(1, TOTP_PERIOD_SECONDS.toInt())
    }

    fun generateRecoveryCodeBatch(count: Int = DEFAULT_RECOVERY_COUNT): RecoveryCodeBatch {
        val now = nowProvider()
        val plaintext = mutableListOf<String>()
        val entries = mutableListOf<RecoveryCodeHashEntry>()
        repeat(count) { idx ->
            val rawCode = buildString {
                repeat(RECOVERY_CODE_LENGTH) {
                    append(RECOVERY_ALPHABET[secureRandom.nextInt(RECOVERY_ALPHABET.length)])
                }
            }
            val formatted = "${rawCode.take(5)}-${rawCode.drop(5)}"
            val saltBytes = ByteArray(16).also { secureRandom.nextBytes(it) }
            val saltHex = saltBytes.toHex()
            val digest = hashRecoveryCode(rawCode, saltHex)
            plaintext.add(formatted)
            entries.add(
                RecoveryCodeHashEntry(
                    codeId = "rc_${now}_${idx + 1}",
                    salt = saltHex,
                    hashHex = digest,
                    used = false,
                    usedAtMs = null
                )
            )
        }
        return RecoveryCodeBatch(
            plaintextCodesForSingleDisplay = plaintext,
            hashedEntries = entries,
            generatedAtMs = now
        )
    }

    /**
     * Validates a candidate recovery code against unused salted hashes and returns
     * the matching codeId (or null if invalid / already consumed).
     */
    fun findMatchingUnusedCodeId(
        candidate: String,
        entries: List<RecoveryCodeHashEntry>
    ): String? {
        val clean = candidate.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
        if (clean.length != RECOVERY_CODE_LENGTH) return null
        for (entry in entries) {
            if (entry.used) continue
            val candidateHash = if (entry.hashHex.startsWith(PBKDF2_PREFIX)) {
                hashRecoveryCode(clean, entry.salt)
            } else {
                // Legacy Phase-1 salted SHA-256 hash compatibility
                sha256Hex("${entry.salt}:$clean")
            }
            if (constantTimeEquals(candidateHash, entry.hashHex)) {
                return entry.codeId
            }
        }
        return null
    }

    fun consumeCodeLocally(
        codeId: String,
        entries: List<RecoveryCodeHashEntry>
    ): List<RecoveryCodeHashEntry> {
        val now = nowProvider()
        return entries.map { entry ->
            if (entry.codeId == codeId && !entry.used) {
                entry.copy(used = true, usedAtMs = now)
            } else {
                entry
            }
        }
    }

    fun evaluateState(
        entries: List<RecoveryCodeHashEntry>,
        lastGeneratedAtMs: Long
    ): RecoveryCodeState {
        val remaining = entries.count { !it.used }
        return RecoveryCodeState(
            totalGenerated = entries.size,
            remainingCount = remaining,
            lowSupplyWarning = entries.isNotEmpty() && remaining in 1..2,
            exhausted = entries.isNotEmpty() && remaining == 0,
            lastGeneratedAtMs = lastGeneratedAtMs
        )
    }

    fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(StandardCharsets.UTF_8))
        return digest.toHex()
    }

    private fun hashRecoveryCode(cleanUpperCode: String, saltHex: String): String {
        val saltBytes = hexToBytes(saltHex)
        val spec = PBEKeySpec(
            cleanUpperCode.toCharArray(),
            saltBytes,
            PBKDF2_ITERATIONS,
            256
        )
        val skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val derived = skf.generateSecret(spec).encoded
        spec.clearPassword()
        return PBKDF2_PREFIX + derived.toHex()
    }

    private fun hexToBytes(hex: String): ByteArray {
        if (hex.length % 2 != 0) return hex.toByteArray(StandardCharsets.UTF_8)
        return runCatching {
            ByteArray(hex.length / 2) { i ->
                hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        }.getOrElse { hex.toByteArray(StandardCharsets.UTF_8) }
    }

    private fun encodeBase32(bytes: ByteArray): String {
        val out = StringBuilder((bytes.size * 8 + 4) / 5)
        var buffer = 0
        var bitsLeft = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                out.append(BASE32_ALPHABET[(buffer shr (bitsLeft - 5)) and 0x1F])
                bitsLeft -= 5
            }
        }
        if (bitsLeft > 0) {
            out.append(BASE32_ALPHABET[(buffer shl (5 - bitsLeft)) and 0x1F])
        }
        return out.toString()
    }

    private fun decodeBase32(secret: String): ByteArray {
        val clean = secret.trim().uppercase().replace("=", "").replace(" ", "")
        val out = ArrayList<Byte>(clean.length * 5 / 8)
        var buffer = 0
        var bitsLeft = 0
        for (ch in clean) {
            val value = BASE32_ALPHABET.indexOf(ch)
            if (value < 0) return ByteArray(0)
            buffer = (buffer shl 5) or value
            bitsLeft += 5
            if (bitsLeft >= 8) {
                out.add(((buffer shr (bitsLeft - 8)) and 0xFF).toByte())
                bitsLeft -= 8
            }
        }
        return out.toByteArray()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }
}

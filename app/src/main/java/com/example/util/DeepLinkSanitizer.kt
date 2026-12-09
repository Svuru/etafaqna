package com.example.util

import android.net.Uri
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

sealed interface SanitizedDeepLink {
    val isVerifiedAppLink: Boolean

    data class JoinInvite(
        val inviteCode: String,
        override val isVerifiedAppLink: Boolean
    ) : SanitizedDeepLink

    data class OpenContract(
        val contractId: String,
        override val isVerifiedAppLink: Boolean
    ) : SanitizedDeepLink

    data class OpenSpace(
        val spaceId: String,
        override val isVerifiedAppLink: Boolean
    ) : SanitizedDeepLink

    data class VerifyAuthenticity(
        val refCode: String,
        val presentedHash: String?,
        override val isVerifiedAppLink: Boolean
    ) : SanitizedDeepLink

    data class InspectQrChallenge(
        val rawUri: String,
        override val isVerifiedAppLink: Boolean
    ) : SanitizedDeepLink
}

/**
 * Validates and sanitizes incoming Android App Links (`https://etafaqna.app`) and custom URI
 * scheme links (`etafaqna://`). Uses pure `java.net.URI` parsing so validation rules execute
 * identically in Android runtime and JVM security unit tests. Rejects oversized payloads,
 * path traversal, script/control characters, and unverified hosts, and surfaces `isVerifiedAppLink`
 * so custom-scheme intents require explicit user confirmation before sensitive navigation/joins.
 */
object DeepLinkSanitizer {

    private val INVITE_CODE_REGEX = Regex("^[A-Z0-9-]{6,24}$")
    private val DOC_ID_REGEX = Regex("^[a-zA-Z0-9_-]{3,128}$")
    private val REF_CODE_REGEX = Regex("^EC-[A-Z0-9-]{4,32}$")
    private val HEX_HASH_REGEX = Regex("^[a-f0-9]{8,64}$")
    private val QR_PURPOSE_REGEX = Regex("^[A-Z_]{4,40}$")
    private val QR_TOKEN_REGEX = Regex("^[A-Za-z0-9_-]{16,128}$")

    fun defaultAllowedAppLinkHosts(): Set<String> {
        val configured = runCatching { com.example.BuildConfig.SECURE_ID_RP_HOST.trim().lowercase() }
            .getOrDefault("")
        return if (configured.isNotEmpty()) setOf(configured) else emptySet()
    }

    fun parseUri(uri: Uri?): SanitizedDeepLink? {
        if (uri == null) return null
        return parseFromString(uri.toString())
    }

    fun parseFromString(
        rawUri: String?,
        allowedAppLinkHosts: Set<String> = defaultAllowedAppLinkHosts()
    ): SanitizedDeepLink? {
        val trimmed = rawUri?.trim() ?: return null
        if (trimmed.isEmpty() || trimmed.length > 1024 || trimmed.any { it.isISOControl() }) return null
        if (trimmed.contains("..") || trimmed.contains('<') || trimmed.contains('>')) return null

        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase() ?: return null
        val host = parsed.host?.lowercase() ?: return null

        val isVerifiedAppLink = scheme == "https" && host in allowedAppLinkHosts
        val isCustomScheme = scheme == "etafaqna"
        if (!isVerifiedAppLink && !isCustomScheme) return null

        val params = parseQueryParams(parsed.rawQuery)

        if (isVerifiedAppLink) {
            val path = parsed.path.orEmpty()
            return when {
                path == "/join" || path.startsWith("/join/") -> {
                    val code = params["code"]?.trim()?.uppercase() ?: return null
                    if (!INVITE_CODE_REGEX.matches(code)) return null
                    SanitizedDeepLink.JoinInvite(inviteCode = code, isVerifiedAppLink = true)
                }
                path == "/verify" || path.startsWith("/verify/") -> {
                    parseVerifyOrQrParams(params, trimmed, true)
                }
                else -> null
            }
        }

        // Custom URI scheme (`etafaqna://`) is NEVER trusted blindly without confirmation
        return when (host) {
            "join" -> {
                val code = params["code"]?.trim()?.uppercase() ?: return null
                if (!INVITE_CODE_REGEX.matches(code)) return null
                SanitizedDeepLink.JoinInvite(inviteCode = code, isVerifiedAppLink = false)
            }
            "contract" -> {
                val id = params["id"]?.trim() ?: return null
                if (!DOC_ID_REGEX.matches(id)) return null
                SanitizedDeepLink.OpenContract(contractId = id, isVerifiedAppLink = false)
            }
            "space" -> {
                val id = params["id"]?.trim() ?: return null
                if (!DOC_ID_REGEX.matches(id)) return null
                SanitizedDeepLink.OpenSpace(spaceId = id, isVerifiedAppLink = false)
            }
            "qr", "verify" -> parseVerifyOrQrParams(params, trimmed, false)
            else -> null
        }
    }

    private fun parseVerifyOrQrParams(
        params: Map<String, String>,
        raw: String,
        isVerifiedAppLink: Boolean
    ): SanitizedDeepLink? {
        val ref = params["ref"]?.trim()?.uppercase()
        if (!ref.isNullOrBlank()) {
            if (!REF_CODE_REGEX.matches(ref)) return null
            val h = params["h"]?.trim()?.lowercase()?.takeIf { HEX_HASH_REGEX.matches(it) }
            return SanitizedDeepLink.VerifyAuthenticity(
                refCode = ref,
                presentedHash = h,
                isVerifiedAppLink = isVerifiedAppLink
            )
        }
        val purpose = params["p"]?.trim()?.uppercase() ?: return null
        val token = params["t"]?.trim() ?: return null
        if (!QR_PURPOSE_REGEX.matches(purpose) || !QR_TOKEN_REGEX.matches(token)) return null
        return SanitizedDeepLink.InspectQrChallenge(
            rawUri = raw,
            isVerifiedAppLink = isVerifiedAppLink
        )
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) pair.substring(0, idx) else pair
            val value = if (idx >= 0) pair.substring(idx + 1) else ""
            val decKey = runCatching { URLDecoder.decode(key, StandardCharsets.UTF_8.name()) }.getOrDefault(key)
            val decVal = runCatching { URLDecoder.decode(value, StandardCharsets.UTF_8.name()) }.getOrDefault(value)
            map[decKey] = decVal
        }
        return map
    }
}

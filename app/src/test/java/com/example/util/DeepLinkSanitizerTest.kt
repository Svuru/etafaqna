package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepLinkSanitizerTest {

    private val configuredHosts = setOf("etafaqna-auth.example.workers.dev")

    @Test
    fun `verified app links parse cleanly with isVerifiedAppLink true`() {
        val join = DeepLinkSanitizer.parseFromString(
            "https://etafaqna-auth.example.workers.dev/join?code=etq49x2k",
            allowedAppLinkHosts = configuredHosts
        )
        assertTrue(join is SanitizedDeepLink.JoinInvite)
        join as SanitizedDeepLink.JoinInvite
        assertEquals("ETQ49X2K", join.inviteCode)
        assertTrue(join.isVerifiedAppLink)

        val verify = DeepLinkSanitizer.parseFromString(
            "https://etafaqna-auth.example.workers.dev/verify?ref=ec-1234-abcd-5678&h=aabbccdd11223344",
            allowedAppLinkHosts = configuredHosts
        )
        assertTrue(verify is SanitizedDeepLink.VerifyAuthenticity)
        verify as SanitizedDeepLink.VerifyAuthenticity
        assertEquals("EC-1234-ABCD-5678", verify.refCode)
        assertEquals("aabbccdd11223344", verify.presentedHash)
        assertTrue(verify.isVerifiedAppLink)
    }

    @Test
    fun `custom scheme links mark isVerifiedAppLink false for explicit confirmation`() {
        val contract = DeepLinkSanitizer.parseFromString("etafaqna://contract?id=contract_001")
        assertTrue(contract is SanitizedDeepLink.OpenContract)
        assertFalse((contract as SanitizedDeepLink.OpenContract).isVerifiedAppLink)
        assertEquals("contract_001", contract.contractId)

        val space = DeepLinkSanitizer.parseFromString("etafaqna://space?id=alice_bob")
        assertTrue(space is SanitizedDeepLink.OpenSpace)
        assertFalse((space as SanitizedDeepLink.OpenSpace).isVerifiedAppLink)

        val qr = DeepLinkSanitizer.parseFromString(
            "etafaqna://qr?p=AGREEMENT_APPROVAL&t=AbCdEfGhIjKlMnOpQrStUvWx"
        )
        assertTrue(qr is SanitizedDeepLink.InspectQrChallenge)
        assertFalse((qr as SanitizedDeepLink.InspectQrChallenge).isVerifiedAppLink)
    }

    @Test
    fun `rejects traversal xss control chars oversized uris untrusted hosts and malformed payloads`() {
        assertNull(DeepLinkSanitizer.parseFromString(null))
        assertNull(DeepLinkSanitizer.parseFromString(""))
        // Default blank RP host must reject arbitrary https links including legacy placeholder domains
        assertNull(DeepLinkSanitizer.parseFromString("https://etafaqna.app/join?code=ETQ49X2K"))
        assertNull(
            DeepLinkSanitizer.parseFromString(
                "https://evil.example/join?code=ETQ49X2K",
                allowedAppLinkHosts = configuredHosts
            )
        )
        assertNull(DeepLinkSanitizer.parseFromString("javascript:alert(1)"))
        assertNull(DeepLinkSanitizer.parseFromString("etafaqna://contract?id=../../etc/passwd"))
        assertNull(
            DeepLinkSanitizer.parseFromString(
                "https://etafaqna-auth.example.workers.dev/join?code=<script>",
                allowedAppLinkHosts = configuredHosts
            )
        )
        assertNull(DeepLinkSanitizer.parseFromString("etafaqna://contract?id=abc\u0000def"))
        assertNull(DeepLinkSanitizer.parseFromString("etafaqna://join?code=X"))
        assertNull(
            DeepLinkSanitizer.parseFromString(
                "https://etafaqna-auth.example.workers.dev/verify?ref=BADREF",
                allowedAppLinkHosts = configuredHosts
            )
        )
        assertNull(
            DeepLinkSanitizer.parseFromString(
                "https://etafaqna-auth.example.workers.dev/join?code=" + "A".repeat(1030),
                allowedAppLinkHosts = configuredHosts
            )
        )
    }
}

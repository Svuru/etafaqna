package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class InviteCodeSecurityTest {
    @Test
    fun `blank recipient cannot silently downgrade an existing targeted invitation`() {
        assertTrue(runCatching {
            AgreementFormatters.requireSafeInviteRecipient("LINK", "", "", null)
        }.isSuccess)
        assertTrue(runCatching {
            AgreementFormatters.requireSafeInviteRecipient("EMAIL", "person@example.com", "person@example.com", null)
        }.isSuccess)
        assertTrue(runCatching {
            AgreementFormatters.requireSafeInviteRecipient("PHONE", "+201012345678", null, null)
        }.isSuccess)
        assertTrue(runCatching {
            AgreementFormatters.requireSafeInviteRecipient("PHONE", "01012345678", null, null)
        }.isFailure)
        assertTrue(runCatching {
            AgreementFormatters.requireSafeInviteRecipient("EMAIL", "user@", null, null)
        }.isFailure)
        assertTrue(runCatching {
            AgreementFormatters.requireSafeInviteRecipient("UNKNOWN", "person@example.com", null, null)
        }.isFailure)
        assertTrue(runCatching {
            AgreementFormatters.requireSafeInviteRecipient("LINK", "", "person@example.com", null)
        }.isFailure)
        assertTrue(runCatching {
            AgreementFormatters.requireSafeInviteRecipient("LINK", "", "", "person@example.com")
        }.isFailure)
        assertTrue(runCatching {
            AgreementFormatters.requireSafeInviteRecipient("LINK", "not-a-contact", "", null)
        }.isFailure)
    }

    @Test
    fun `targeted invite requires email or an international phone number`() {
        assertTrue(AgreementFormatters.isValidTargetedInviteContact("user@example.com"))
        assertTrue(AgreementFormatters.isValidTargetedInviteContact("+201012345678"))
        assertFalse(AgreementFormatters.isValidTargetedInviteContact(""))
        assertFalse(AgreementFormatters.isValidTargetedInviteContact("not-an-email"))
        assertFalse(AgreementFormatters.isValidTargetedInviteContact("user@"))
        assertFalse(AgreementFormatters.isValidTargetedInviteContact("01012345678"))
    }

    @Test
    fun `new invite uses 24 supported random symbols and can be opened as link`() {
        val code = CryptoAndPdfUtils.generateInviteCode()
        assertEquals(24, code.length)
        assertTrue(code.matches(Regex("^[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{24}$")))
        val link = DeepLinkSanitizer.parseFromString("etafaqna://join?code=$code")
        assertTrue(link is SanitizedDeepLink.JoinInvite)
        assertEquals(code, (link as SanitizedDeepLink.JoinInvite).inviteCode)
    }
}

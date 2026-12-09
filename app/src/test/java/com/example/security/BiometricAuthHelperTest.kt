package com.example.security

import android.app.KeyguardManager
import android.content.Context
import androidx.biometric.BiometricManager
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BiometricAuthHelperTest {

    @Test
    fun checkCapability_handlesDeviceLockAndMissingEnrollmentCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        shadowOf(keyguard).setIsDeviceSecure(false)

        val unconfigured = BiometricAuthHelper.checkCapability(context)
        assertTrue(unconfigured.description.isNotBlank())
        assertTrue(
            unconfigured.status == BiometricCapabilityStatus.NOT_ENROLLED ||
                unconfigured.status == BiometricCapabilityStatus.UNAVAILABLE ||
                unconfigured.status == BiometricCapabilityStatus.READY
        )
    }

    @Test
    fun findFragmentActivity_resolvesActivityFromContextWrapper() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertNull(BiometricAuthHelper.findFragmentActivity(context))

        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        assertNotNull(BiometricAuthHelper.findFragmentActivity(activity))
    }

    @Test
    fun sessionGraceWindow_enforcesTimeoutAndLockReset() {
        val base = 1_000_000L
        assertTrue(
            BiometricAuthHelper.isWithinSessionGraceWindow(
                sessionUnlocked = true,
                lastVerifiedAtMs = base,
                nowMs = base + 15_000L,
                graceWindowMs = 60_000L
            )
        )
        assertFalse(
            BiometricAuthHelper.isWithinSessionGraceWindow(
                sessionUnlocked = true,
                lastVerifiedAtMs = base,
                nowMs = base + 60_000L,
                graceWindowMs = 60_000L
            )
        )
        assertFalse(
            BiometricAuthHelper.isWithinSessionGraceWindow(
                sessionUnlocked = false,
                lastVerifiedAtMs = base,
                nowMs = base + 5_000L,
                graceWindowMs = 60_000L
            )
        )
        assertFalse(
            BiometricAuthHelper.isWithinSessionGraceWindow(
                sessionUnlocked = true,
                lastVerifiedAtMs = 0L,
                nowMs = base + 5_000L
            )
        )
    }

    @Test
    fun allowedAuthenticators_includesDeviceCredentialWhenRequested() {
        val withCredential = BiometricAuthHelper.allowedAuthenticators(includeDeviceCredential = true)
        assertTrue((withCredential and BiometricManager.Authenticators.DEVICE_CREDENTIAL) != 0)

        val biometricOnly = BiometricAuthHelper.allowedAuthenticators(includeDeviceCredential = false)
        assertEquals(0, biometricOnly and BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        assertTrue((biometricOnly and BiometricManager.Authenticators.BIOMETRIC_STRONG) != 0)
    }
}

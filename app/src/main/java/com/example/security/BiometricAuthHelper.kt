package com.example.security

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

enum class BiometricCapabilityStatus {
    READY,
    NOT_ENROLLED,
    UNAVAILABLE
}

data class BiometricCapability(
    val status: BiometricCapabilityStatus,
    val hasHardwareBiometric: Boolean,
    val description: String
)

object BiometricAuthHelper {

    fun isWithinSessionGraceWindow(
        sessionUnlocked: Boolean,
        lastVerifiedAtMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        graceWindowMs: Long = 60_000L
    ): Boolean {
        if (!sessionUnlocked || lastVerifiedAtMs <= 0L) return false
        val elapsed = nowMs - lastVerifiedAtMs
        return elapsed in 0L until graceWindowMs
    }

    fun allowedAuthenticators(includeDeviceCredential: Boolean = true): Int {
        return if (includeDeviceCredential) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                BIOMETRIC_STRONG or BIOMETRIC_WEAK or DEVICE_CREDENTIAL
            } else {
                BIOMETRIC_WEAK or DEVICE_CREDENTIAL
            }
        } else {
            BIOMETRIC_STRONG or BIOMETRIC_WEAK
        }
    }

    fun checkCapability(context: Context): BiometricCapability {
        val manager = BiometricManager.from(context)
        val biometricOnlyResult = manager.canAuthenticate(BIOMETRIC_STRONG or BIOMETRIC_WEAK)
        val fullResult = manager.canAuthenticate(allowedAuthenticators(includeDeviceCredential = true))

        val hasHardwareBiometric = biometricOnlyResult == BiometricManager.BIOMETRIC_SUCCESS
        return when (fullResult) {
            BiometricManager.BIOMETRIC_SUCCESS -> {
                val desc = if (hasHardwareBiometric) {
                    "البصمة / التعرف على الوجه وقفل الجهاز جاهزان لتأمين الأرشيف"
                } else {
                    "قفل الجهاز (رمز PIN / النمط / كلمة المرور) جاهز لتأمين الأرشيف"
                }
                BiometricCapability(
                    status = BiometricCapabilityStatus.READY,
                    hasHardwareBiometric = hasHardwareBiometric,
                    description = desc
                )
            }
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                BiometricCapability(
                    status = BiometricCapabilityStatus.NOT_ENROLLED,
                    hasHardwareBiometric = false,
                    description = "الجهاز يدعم القفل الحيوي، لكن لم يتم تسجيل بصمة أو رمز قفل بعد"
                )
            }
            else -> {
                BiometricCapability(
                    status = BiometricCapabilityStatus.UNAVAILABLE,
                    hasHardwareBiometric = false,
                    description = "المصادقة البيومترية أو قفل الجهاز غير متاحين حاليًا على هذا الجهاز"
                )
            }
        }
    }

    fun openBiometricEnrollSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(
                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                    BIOMETRIC_STRONG or BIOMETRIC_WEAK
                )
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            val fallback = Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(fallback) }
        }
    }

    fun findFragmentActivity(context: Context): FragmentActivity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is FragmentActivity) return current
            current = current.baseContext
        }
        return current as? FragmentActivity
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        description: String? = null,
        cryptoObject: BiometricPrompt.CryptoObject? = null,
        onPromptVisibilityChanged: (Boolean) -> Unit = {},
        onSuccessWithCrypto: ((BiometricPrompt.CryptoObject?) -> Unit)? = null,
        onSuccess: () -> Unit = {},
        onCancelled: () -> Unit = {},
        onError: (String) -> Unit
    ) {
        val capability = checkCapability(activity)
        if (capability.status != BiometricCapabilityStatus.READY) {
            onError(capability.description)
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                onPromptVisibilityChanged(false)
                onSuccessWithCrypto?.invoke(result.cryptoObject)
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                onPromptVisibilityChanged(false)
                when (errorCode) {
                    BiometricPrompt.ERROR_USER_CANCELED,
                    BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                    BiometricPrompt.ERROR_CANCELED -> onCancelled()
                    BiometricPrompt.ERROR_LOCKOUT -> {
                        onError("تم إيقاف المحاولات مؤقتًا لكثرة الإخفاقات. حاول بعد قليل أو استخدم رمز قفل الجهاز.")
                    }
                    BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> {
                        onError("المصادقة البيومترية مقفلة مؤقتًا. افتح قفل الجهاز برمز PIN لإعادة التفعيل.")
                    }
                    BiometricPrompt.ERROR_NO_BIOMETRICS,
                    BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> {
                        onError("يرجى إعداد البصمة أو رمز القفل من إعدادات الجهاز أولاً.")
                    }
                    else -> {
                        onError(errString.toString().ifBlank { "تعذر التحقق البيومتري، حاول مرة أخرى." })
                    }
                }
            }

            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
                // System prompt remains open for retry.
            }
        }

        val authenticators = allowedAuthenticators(includeDeviceCredential = cryptoObject == null)
        val promptInfoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(authenticators)
            .setConfirmationRequired(false)
        if (cryptoObject != null) {
            promptInfoBuilder.setNegativeButtonText("إلغاء")
        }

        if (!description.isNullOrBlank()) {
            promptInfoBuilder.setDescription(description)
        }

        onPromptVisibilityChanged(true)
        runCatching {
            val biometricPrompt = BiometricPrompt(activity, executor, callback)
            if (cryptoObject != null) {
                biometricPrompt.authenticate(promptInfoBuilder.build(), cryptoObject)
            } else {
                biometricPrompt.authenticate(promptInfoBuilder.build())
            }
        }.onFailure { err ->
            onPromptVisibilityChanged(false)
            onError(err.message ?: "تعذر تشغيل نافذة التحقق البيومتري.")
        }
    }
}

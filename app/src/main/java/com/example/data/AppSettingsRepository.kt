package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class AppThemePalette(
    val displayName: String,
    val tagline: String
) {
    OLIVE_MEADOW("أخضر الوفاق", "هادئ ومريح للعين"),
    SUNSET_PEACH("شروق الخوخ", "دافئ ومبهج"),
    OCEAN_BREEZE("نسيم البحر", "منعش وصافٍ"),
    BERRY_BLOOM("زهور التوت", "حيوي وعصري"),
    GOLDEN_CITRUS("شمس الحمضيات", "مشرق ومليء بالطاقة"),
    TROPICAL_FIESTA("بهجة استوائية", "فيروزي ومرجاني مبهج");

    companion object {
        fun fromName(name: String?): AppThemePalette {
            return entries.firstOrNull { it.name == name } ?: OLIVE_MEADOW
        }
    }
}

data class AppSettings(
    val themePalette: AppThemePalette = AppThemePalette.OLIVE_MEADOW,
    val animatedBackgroundEnabled: Boolean = true,
    val animationsEnabled: Boolean = true,
    val defaultRequireFreshApproval: Boolean = false,
    val autoPaymentRemindersEnabled: Boolean = true,
    val paymentReminderLeadDays: Int = 3,
    val biometricVaultEnabled: Boolean = true,
    val biometricLockOnBackground: Boolean = true,
    val biometricProtectPrivateDocs: Boolean = true,
    val biometricProtectSharedSpaces: Boolean = true,
    val autoSyncEncryptedPdfToStorage: Boolean = false,
    val lastEncryptedPdfSyncAtMs: Long = 0L
)

class AppSettingsRepository(
    context: Context,
    private val pdfCloudEnabled: Boolean = true
) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "etafaqna_app_settings",
        Context.MODE_PRIVATE
    )

    private val _settings = MutableStateFlow(readFromPrefs())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun readFromPrefs(): AppSettings {
        val rawLead = prefs.getInt(KEY_PAYMENT_LEAD_DAYS, 3)
        val safeLead = if (rawLead in listOf(1, 3, 7)) rawLead else 3
        return AppSettings(
            themePalette = AppThemePalette.fromName(prefs.getString(KEY_THEME_PALETTE, null)),
            animatedBackgroundEnabled = prefs.getBoolean(KEY_ANIMATED_BG, true),
            animationsEnabled = prefs.getBoolean(KEY_ANIMATIONS, true),
            defaultRequireFreshApproval = prefs.getBoolean(KEY_DEFAULT_FRESH_APPROVAL, false),
            autoPaymentRemindersEnabled = prefs.getBoolean(KEY_AUTO_PAYMENT_REMINDERS, true),
            paymentReminderLeadDays = safeLead,
            biometricVaultEnabled = prefs.getBoolean(KEY_BIOMETRIC_VAULT, true),
            biometricLockOnBackground = prefs.getBoolean(KEY_BIOMETRIC_BG_LOCK, true),
            biometricProtectPrivateDocs = prefs.getBoolean(KEY_BIOMETRIC_PRIVATE_DOCS, true),
            biometricProtectSharedSpaces = prefs.getBoolean(KEY_BIOMETRIC_SHARED_SPACES, true),
            autoSyncEncryptedPdfToStorage = pdfCloudEnabled && prefs.getBoolean(KEY_AUTO_SYNC_ENCRYPTED_PDF, false),
            lastEncryptedPdfSyncAtMs = prefs.getLong(KEY_LAST_ENCRYPTED_PDF_SYNC_AT, 0L)
        )
    }

    fun setThemePalette(palette: AppThemePalette) {
        prefs.edit().putString(KEY_THEME_PALETTE, palette.name).apply()
        _settings.update { it.copy(themePalette = palette) }
    }

    fun setAnimatedBackgroundEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ANIMATED_BG, enabled).apply()
        _settings.update { it.copy(animatedBackgroundEnabled = enabled) }
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ANIMATIONS, enabled).apply()
        _settings.update { it.copy(animationsEnabled = enabled) }
    }

    fun setDefaultRequireFreshApproval(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DEFAULT_FRESH_APPROVAL, enabled).apply()
        _settings.update { it.copy(defaultRequireFreshApproval = enabled) }
    }

    fun setAutoPaymentRemindersEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_PAYMENT_REMINDERS, enabled).apply()
        _settings.update { it.copy(autoPaymentRemindersEnabled = enabled) }
    }

    fun setPaymentReminderLeadDays(days: Int) {
        val safe = if (days in listOf(1, 3, 7)) days else 3
        prefs.edit().putInt(KEY_PAYMENT_LEAD_DAYS, safe).apply()
        _settings.update { it.copy(paymentReminderLeadDays = safe) }
    }

    fun setBiometricVaultEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_VAULT, enabled).apply()
        _settings.update { it.copy(biometricVaultEnabled = enabled) }
    }

    fun setBiometricLockOnBackground(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_BG_LOCK, enabled).apply()
        _settings.update { it.copy(biometricLockOnBackground = enabled) }
    }

    fun setBiometricProtectPrivateDocs(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_PRIVATE_DOCS, enabled).apply()
        _settings.update { it.copy(biometricProtectPrivateDocs = enabled) }
    }

    fun setBiometricProtectSharedSpaces(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_SHARED_SPACES, enabled).apply()
        _settings.update { it.copy(biometricProtectSharedSpaces = enabled) }
    }

    fun setAutoSyncEncryptedPdfToStorage(enabled: Boolean) {
        if (enabled && !pdfCloudEnabled) return
        prefs.edit().putBoolean(KEY_AUTO_SYNC_ENCRYPTED_PDF, enabled).apply()
        _settings.update { it.copy(autoSyncEncryptedPdfToStorage = enabled) }
    }

    fun setLastEncryptedPdfSyncAtMs(timestampMs: Long) {
        prefs.edit().putLong(KEY_LAST_ENCRYPTED_PDF_SYNC_AT, timestampMs).apply()
        _settings.update { it.copy(lastEncryptedPdfSyncAtMs = timestampMs) }
    }

    companion object {
        private const val KEY_THEME_PALETTE = "theme_palette"
        private const val KEY_ANIMATED_BG = "animated_bg_enabled"
        private const val KEY_ANIMATIONS = "animations_enabled"
        private const val KEY_DEFAULT_FRESH_APPROVAL = "default_require_fresh_approval"
        private const val KEY_AUTO_PAYMENT_REMINDERS = "auto_payment_reminders_enabled"
        private const val KEY_PAYMENT_LEAD_DAYS = "payment_reminder_lead_days"
        private const val KEY_BIOMETRIC_VAULT = "biometric_vault_enabled"
        private const val KEY_BIOMETRIC_BG_LOCK = "biometric_lock_on_background"
        private const val KEY_BIOMETRIC_PRIVATE_DOCS = "biometric_protect_private_docs"
        private const val KEY_BIOMETRIC_SHARED_SPACES = "biometric_protect_shared_spaces"
        private const val KEY_AUTO_SYNC_ENCRYPTED_PDF = "auto_sync_encrypted_pdf_to_storage"
        private const val KEY_LAST_ENCRYPTED_PDF_SYNC_AT = "last_encrypted_pdf_sync_at_ms"
    }
}

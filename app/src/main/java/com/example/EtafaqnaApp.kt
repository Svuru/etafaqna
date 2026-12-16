package com.example

import android.app.Application
import com.egycloud.secureid.EgyCloudSecureId
import com.example.ai.ContractAiAnalyzer
import com.example.data.AppSettingsRepository
import com.example.data.ContractRepository
import com.example.data.EncryptedPdfSyncManager
import com.example.data.ExpiryReminderRepository
import com.example.data.local.EtafaqnaLocalDatabase
import com.example.data.local.OfflineCacheRepository
import com.example.notifications.ReminderHelper
import com.example.util.NetworkMonitor
import com.google.firebase.firestore.FirebaseFirestore

class EtafaqnaApp : Application() {
    val firestore: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
    }

    val localDatabase: EtafaqnaLocalDatabase by lazy {
        EtafaqnaLocalDatabase.getInstance(this)
    }

    val offlineCacheRepository: OfflineCacheRepository by lazy {
        OfflineCacheRepository(localDatabase.localCacheDao())
    }

    val networkMonitor: NetworkMonitor by lazy {
        NetworkMonitor(this)
    }

    val contractAiAnalyzer: ContractAiAnalyzer by lazy {
        ContractAiAnalyzer()
    }

    val secureIdSdk: EgyCloudSecureId by lazy {
        EgyCloudSecureId(
            context = this,
            firestore = firestore,
            rpBaseUrl = BuildConfig.SECURE_ID_RP_BASE_URL
        )
    }

    val contractRepository: ContractRepository by lazy {
        ContractRepository(
            db = firestore,
            localCache = offlineCacheRepository,
            rpClient = secureIdSdk.rpClient,
            sessionSecurityManager = secureIdSdk.sessionSecurityManager
        )
    }

    val appSettingsRepository: AppSettingsRepository by lazy {
        AppSettingsRepository(this, pdfCloudEnabled = !BuildConfig.IS_STAGING_BUILD)
    }

    val encryptedPdfSyncManager: EncryptedPdfSyncManager by lazy {
        EncryptedPdfSyncManager(
            context = this,
            settingsRepository = appSettingsRepository,
            networkMonitor = networkMonitor
        )
    }

    val expiryReminderRepository: ExpiryReminderRepository by lazy {
        ExpiryReminderRepository(this)
    }

    override fun onCreate() {
        super.onCreate()
        ReminderHelper.ensureChannel(this)
    }
}

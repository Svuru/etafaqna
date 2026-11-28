package com.example

import android.app.Application
import com.example.data.AgreementRepository
import com.example.data.AppDatabase
import com.example.notifications.ReminderHelper

class EtafaqnaApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val repository: AgreementRepository by lazy {
        AgreementRepository(database.agreementDao(), this)
    }

    override fun onCreate() {
        super.onCreate()
        ReminderHelper.ensureChannel(this)
    }
}

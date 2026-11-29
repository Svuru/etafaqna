package com.example

import android.app.Application
import com.example.data.ContractRepository
import com.example.notifications.ReminderHelper
import com.google.firebase.firestore.FirebaseFirestore

class EtafaqnaApp : Application() {
    val firestore: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
    }

    val contractRepository: ContractRepository by lazy {
        ContractRepository(firestore)
    }

    override fun onCreate() {
        super.onCreate()
        ReminderHelper.ensureChannel(this)
    }
}

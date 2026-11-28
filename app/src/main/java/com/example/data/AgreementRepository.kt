package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.Flow

class AgreementRepository(
    private val dao: AgreementDao,
    context: Context
) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "etafaqna_prefs",
        Context.MODE_PRIVATE
    )

    val allAgreements: Flow<List<AgreementEntity>> = dao.observeAll()

    suspend fun save(agreement: AgreementEntity) {
        dao.upsert(agreement)
    }

    suspend fun deleteById(id: String) {
        dao.deleteById(id)
    }

    suspend fun getPendingWithDueDates(): List<AgreementEntity> {
        return dao.getPendingWithDueDates()
    }

    fun hasNotifiedToday(todayKey: String, agreementId: String): Boolean {
        return prefs.getBoolean("notified:$todayKey:$agreementId", false)
    }

    fun markNotifiedToday(todayKey: String, agreementId: String) {
        prefs.edit().putBoolean("notified:$todayKey:$agreementId", true).apply()
    }
}

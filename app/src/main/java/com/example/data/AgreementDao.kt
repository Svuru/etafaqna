package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AgreementDao {
    @Query("SELECT * FROM agreements")
    fun observeAll(): Flow<List<AgreementEntity>>

    @Query("SELECT * FROM agreements WHERE completed = 0 AND dueDate IS NOT NULL AND dueDate != ''")
    suspend fun getPendingWithDueDates(): List<AgreementEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(agreement: AgreementEntity)

    @Query("DELETE FROM agreements WHERE id = :id")
    suspend fun deleteById(id: String)
}

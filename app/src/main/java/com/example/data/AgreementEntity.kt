package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "agreements")
data class AgreementEntity(
    @PrimaryKey val id: String,
    val title: String,
    val person: String = "",
    val category: String = AgreementCategory.GENERAL.storedValue,
    val details: String = "",
    val dueDate: String? = null,
    val amount: Double? = null,
    val completed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

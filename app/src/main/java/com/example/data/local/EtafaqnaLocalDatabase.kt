package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CachedContractEntity::class,
        CachedSharedSpaceEntity::class,
        CachedSpaceDocumentEntity::class,
        CachedPaymentMemoEntity::class,
        CachedContractAttachmentEntity::class,
        CachedAiAnalysisEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class EtafaqnaLocalDatabase : RoomDatabase() {
    abstract fun localCacheDao(): LocalCacheDao

    companion object {
        @Volatile
        private var instance: EtafaqnaLocalDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cached_contracts ADD COLUMN category TEXT")
                db.execSQL("ALTER TABLE cached_contracts ADD COLUMN tagsJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE cached_space_documents ADD COLUMN category TEXT NOT NULL DEFAULT 'GENERAL'")
                db.execSQL("ALTER TABLE cached_space_documents ADD COLUMN tagsJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE cached_contract_attachments ADD COLUMN category TEXT NOT NULL DEFAULT 'GENERAL'")
                db.execSQL("ALTER TABLE cached_contract_attachments ADD COLUMN tagsJson TEXT NOT NULL DEFAULT '[]'")
            }
        }

        fun getInstance(context: Context): EtafaqnaLocalDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    EtafaqnaLocalDatabase::class.java,
                    "etafaqna_offline_cache.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}

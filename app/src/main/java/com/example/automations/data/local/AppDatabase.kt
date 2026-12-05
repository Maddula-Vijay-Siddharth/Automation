package com.example.automations.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.automations.data.local.dao.AutomationDao
import com.example.automations.data.local.dao.ExecutionHistoryDao
import com.example.automations.data.local.entity.AutomationEntity
import com.example.automations.data.local.entity.ExecutionHistoryEntity

@Database(
    entities = [AutomationEntity::class, ExecutionHistoryEntity::class],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun automationDao(): AutomationDao
    abstract fun executionHistoryDao(): ExecutionHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE execution_history ADD COLUMN geofenceRequestId TEXT")
                db.execSQL("ALTER TABLE execution_history ADD COLUMN configuredTrigger TEXT")
                db.execSQL("ALTER TABLE execution_history ADD COLUMN eventStatus TEXT NOT NULL DEFAULT 'EXECUTED'")
                db.execSQL("ALTER TABLE execution_history ADD COLUMN rejectionReason TEXT")
                db.execSQL("ALTER TABLE execution_history ADD COLUMN locationAccuracyMeters REAL")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE automations ADD COLUMN triggerType TEXT NOT NULL DEFAULT 'GEOFENCE'")
                db.execSQL("ALTER TABLE automations ADD COLUMN triggerConfigJson TEXT")
                db.execSQL("ALTER TABLE automations ADD COLUMN conditionsJson TEXT")
                db.execSQL("ALTER TABLE automations ADD COLUMN actionsJson TEXT")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "automations_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

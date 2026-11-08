package com.fogofwar.explorer.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        UnlockedCellEntity::class,
        CitadelZoneEntity::class,
        FogRelicEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun unlockedCellDao(): UnlockedCellDao
    abstract fun citadelZoneDao(): CitadelZoneDao
    abstract fun fogRelicDao(): FogRelicDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Alter unlocked_cells table to add visitCount and clearanceScale
                db.execSQL("ALTER TABLE unlocked_cells ADD COLUMN visitCount INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE unlocked_cells ADD COLUMN clearanceScale REAL NOT NULL DEFAULT 1.0")

                // 2. Create citadel_zones table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS citadel_zones (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        label TEXT NOT NULL,
                        centerLat REAL NOT NULL,
                        centerLng REAL NOT NULL,
                        radiusMeters REAL NOT NULL DEFAULT 200.0,
                        isCloakActive INTEGER NOT NULL DEFAULT 1
                    )
                """.trimIndent())

                // 3. Create fog_relics table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS fog_relics (
                        cellId INTEGER PRIMARY KEY NOT NULL,
                        title TEXT NOT NULL,
                        category TEXT NOT NULL,
                        latitude REAL NOT NULL,
                        longitude REAL NOT NULL,
                        discoveredAtTimestamp INTEGER
                    )
                """.trimIndent())
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "fog_of_war.db"
                )
                .addMigrations(MIGRATION_1_2)
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

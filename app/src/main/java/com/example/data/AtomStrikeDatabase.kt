package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [HighScoreRecord::class, CareerProfile::class],
    version = 2,
    exportSchema = false,
)
abstract class AtomStrikeDatabase : RoomDatabase() {
    abstract fun highScoreDao(): HighScoreDao

    abstract fun careerProfileDao(): CareerProfileDao

    companion object {
        val MIGRATION_1_2 =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE career_profile ADD COLUMN selectedMapName TEXT NOT NULL DEFAULT 'NEO_TOKYO'",
                    )
                    db.execSQL(
                        "ALTER TABLE high_scores ADD COLUMN mapName TEXT NOT NULL DEFAULT ''",
                    )
                }
            }

        @Volatile
        private var instance: AtomStrikeDatabase? = null

        fun getInstance(context: Context): AtomStrikeDatabase =
            instance ?: synchronized(this) {
                instance ?: Room
                    .databaseBuilder(
                        context.applicationContext,
                        AtomStrikeDatabase::class.java,
                        "atom_strike_local.db",
                    ).addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
    }
}

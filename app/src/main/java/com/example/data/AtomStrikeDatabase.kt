package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

@Database(
    entities = [HighScoreRecord::class, CareerProfile::class],
    version = 1,
    exportSchema = true
)
abstract class AtomStrikeDatabase : RoomDatabase() {
    abstract fun highScoreDao(): HighScoreDao
    abstract fun careerProfileDao(): CareerProfileDao

    companion object {
        const val DATABASE_NAME = "atom_strike_local.db"

        /**
         * Explicit Room schema migration registry. Every future schema version bump must
         * append a verified [Migration] here instead of dropping tables.
         */
        val MIGRATIONS: Array<Migration> = emptyArray()

        @Volatile
        private var INSTANCE: AtomStrikeDatabase? = null

        fun getInstance(context: Context): AtomStrikeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AtomStrikeDatabase::class.java,
                    DATABASE_NAME
                ).addMigrations(*MIGRATIONS)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

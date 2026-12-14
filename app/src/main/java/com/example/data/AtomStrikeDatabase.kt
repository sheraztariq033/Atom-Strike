package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [HighScoreRecord::class, CareerProfile::class],
    version = 1,
    exportSchema = false,
)
abstract class AtomStrikeDatabase : RoomDatabase() {
    abstract fun highScoreDao(): HighScoreDao

    abstract fun careerProfileDao(): CareerProfileDao

    companion object {
        @Volatile
        private var instance: AtomStrikeDatabase? = null

        fun getInstance(context: Context): AtomStrikeDatabase =
            instance ?: synchronized(this) {
                instance ?: Room
                    .databaseBuilder(
                        context.applicationContext,
                        AtomStrikeDatabase::class.java,
                        "atom_strike_local.db",
                    ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
    }
}

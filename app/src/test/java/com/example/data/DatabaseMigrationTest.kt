package com.example.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseMigrationTest {

    @Test
    fun migration1To2PreservesHighScoresAndCareerProfile() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Create a version 1 database matching the original schema
        val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `high_scores` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `score` INTEGER NOT NULL,
                `waveReached` INTEGER NOT NULL,
                `kills` INTEGER NOT NULL,
                `bossesDefeated` INTEGER NOT NULL,
                `difficultyName` TEXT NOT NULL,
                `skinName` TEXT NOT NULL,
                `timestampMs` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `career_profile` (
                `id` INTEGER NOT NULL,
                `totalKills` INTEGER NOT NULL,
                `totalBossesDefeated` INTEGER NOT NULL,
                `highestWave` INTEGER NOT NULL,
                `highestScore` INTEGER NOT NULL,
                `totalRuns` INTEGER NOT NULL,
                `selectedSkinName` TEXT NOT NULL,
                `selectedDifficultyName` TEXT NOT NULL,
                `sfxEnabled` INTEGER NOT NULL,
                `hapticsEnabled` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            INSERT INTO `high_scores` (`score`, `waveReached`, `kills`, `bossesDefeated`, `difficultyName`, `skinName`, `timestampMs`)
            VALUES (9850, 7, 142, 1, 'HARDCORE', 'OBSIDIAN_STEALTH', 1700000000000)
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            INSERT INTO `career_profile` (`id`, `totalKills`, `totalBossesDefeated`, `highestWave`, `highestScore`, `totalRuns`, `selectedSkinName`, `selectedDifficultyName`, `sfxEnabled`, `hapticsEnabled`)
            VALUES (1, 142, 1, 7, 9850, 4, 'OBSIDIAN_STEALTH', 'HARDCORE', 1, 0)
            """.trimIndent()
        )
        rawDb.version = 1
        rawDb.close()

        // Re-open using Room with explicit MIGRATION_1_2
        val migratedDb = Room.databaseBuilder(
            context,
            AtomStrikeDatabase::class.java,
            dbName
        ).addMigrations(AtomStrikeDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()

        try {
            val repo = GameRepository(migratedDb.highScoreDao(), migratedDb.careerProfileDao())
            val scores = repo.topScores.first()
            assertEquals(1, scores.size)
            assertEquals(9850, scores[0].score)
            assertEquals(7, scores[0].waveReached)
            assertEquals("HARDCORE", scores[0].difficultyName)

            val profile = migratedDb.careerProfileDao().getProfileOnce()!!
            assertEquals(142, profile.totalKills)
            assertEquals(1, profile.totalBossesDefeated)
            assertEquals(7, profile.highestWave)
            assertEquals(9850, profile.highestScore)
            assertEquals(4, profile.totalRuns)
            assertEquals("OBSIDIAN_STEALTH", profile.selectedSkinName)
            assertFalse(profile.hapticsEnabled)
            assertFalse("Migrated tutorialCompleted should default to false", profile.tutorialCompleted)

            // Persisting tutorialCompleted = true preserves all existing career stats
            repo.setTutorialCompleted(true)
            val updated = migratedDb.careerProfileDao().getProfileOnce()!!
            assertTrue(updated.tutorialCompleted)
            assertEquals(9850, updated.highestScore)
            assertEquals(142, updated.totalKills)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }
}

package com.example.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AtomStrikeMigrationTest {

    @Test
    fun `MIGRATION_3_4 preserves existing career profile and high scores with default settings`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_3_4_test.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        // Create v3 database manually matching Room's v3 schema
        val v3Db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            v3Db.execSQL(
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
                    `selectedMapName` TEXT NOT NULL,
                    `sfxEnabled` INTEGER NOT NULL,
                    `hapticsEnabled` INTEGER NOT NULL,
                    `reducedMotionEnabled` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            v3Db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `high_scores` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `score` INTEGER NOT NULL,
                    `waveReached` INTEGER NOT NULL,
                    `kills` INTEGER NOT NULL,
                    `bossesDefeated` INTEGER NOT NULL,
                    `difficultyName` TEXT NOT NULL,
                    `skinName` TEXT NOT NULL,
                    `mapName` TEXT NOT NULL,
                    `timestampMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            v3Db.execSQL(
                """
                INSERT INTO career_profile (
                    id, totalKills, totalBossesDefeated, highestWave, highestScore, totalRuns,
                    selectedSkinName, selectedDifficultyName, selectedMapName, sfxEnabled, hapticsEnabled,
                    reducedMotionEnabled
                ) VALUES (
                    1, 420, 7, 15, 98750, 12, 'DESERT_VANGUARD', 'STANDARD', 'GLACIER_OUTPOST', 1, 0, 1
                )
                """.trimIndent()
            )
            v3Db.execSQL(
                """
                INSERT INTO high_scores (
                    score, waveReached, kills, bossesDefeated, difficultyName, skinName, mapName, timestampMs
                ) VALUES (
                    98750, 15, 110, 3, 'STANDARD', 'DESERT_VANGUARD', 'GLACIER_OUTPOST', 1700000000000
                )
                """.trimIndent()
            )
            v3Db.version = 3
        } finally {
            v3Db.close()
        }

        // Open with Room v4 and MIGRATION_3_4 (no destructive fallback so schema mismatches fail)
        val migratedDb = Room.databaseBuilder(context, AtomStrikeDatabase::class.java, dbName)
            .addMigrations(
                AtomStrikeDatabase.MIGRATION_1_2,
                AtomStrikeDatabase.MIGRATION_2_3,
                AtomStrikeDatabase.MIGRATION_3_4
            )
            .allowMainThreadQueries()
            .build()

        try {
            val profile = migratedDb.careerProfileDao().getProfileOnce()
            assertNotNull(profile)
            requireNotNull(profile)
            assertEquals(420, profile.totalKills)
            assertEquals(7, profile.totalBossesDefeated)
            assertEquals(15, profile.highestWave)
            assertEquals(98750, profile.highestScore)
            assertEquals(12, profile.totalRuns)
            assertEquals("GLACIER_OUTPOST", profile.selectedMapName)
            assertEquals(true, profile.sfxEnabled)
            assertEquals(false, profile.hapticsEnabled)
            assertEquals(true, profile.reducedMotionEnabled)
            assertEquals(1.0f, profile.sfxVolume, 0.0001f)
            assertFalse(profile.reducedFlashAndShake)

            val scores = migratedDb.highScoreDao().observeTopScores().first()
            assertEquals(1, scores.size)
            assertEquals(98750, scores[0].score)
            assertEquals(15, scores[0].waveReached)
            assertEquals(110, scores[0].kills)
            assertEquals("GLACIER_OUTPOST", scores[0].mapName)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `MIGRATION_1_2, MIGRATION_2_3, and MIGRATION_3_4 preserve v1 records through v4`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_1_4_test.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        val v1Db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            v1Db.execSQL(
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
            v1Db.execSQL(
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
            v1Db.execSQL(
                """
                INSERT INTO career_profile (
                    id, totalKills, totalBossesDefeated, highestWave, highestScore, totalRuns,
                    selectedSkinName, selectedDifficultyName, sfxEnabled, hapticsEnabled
                ) VALUES (
                    1, 420, 7, 15, 98750, 12, 'DESERT_VANGUARD', 'STANDARD', 1, 0
                )
                """.trimIndent()
            )
            v1Db.execSQL(
                """
                INSERT INTO high_scores (
                    score, waveReached, kills, bossesDefeated, difficultyName, skinName, timestampMs
                ) VALUES (
                    98750, 15, 110, 3, 'STANDARD', 'DESERT_VANGUARD', 1700000000000
                )
                """.trimIndent()
            )
            v1Db.version = 1
        } finally {
            v1Db.close()
        }

        val migratedDb = Room.databaseBuilder(context, AtomStrikeDatabase::class.java, dbName)
            .addMigrations(
                AtomStrikeDatabase.MIGRATION_1_2,
                AtomStrikeDatabase.MIGRATION_2_3,
                AtomStrikeDatabase.MIGRATION_3_4
            )
            .allowMainThreadQueries()
            .build()

        try {
            val profile = migratedDb.careerProfileDao().getProfileOnce()
            assertNotNull(profile)
            requireNotNull(profile)
            assertEquals(420, profile.totalKills)
            assertEquals(BattleMap.NEO_TOKYO.name, profile.selectedMapName)
            assertFalse(profile.reducedMotionEnabled)
            assertEquals(1.0f, profile.sfxVolume, 0.0001f)
            assertFalse(profile.reducedFlashAndShake)

            val scores = migratedDb.highScoreDao().observeTopScores().first()
            assertEquals(1, scores.size)
            assertEquals(98750, scores[0].score)
            assertEquals("", scores[0].mapName)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }
}

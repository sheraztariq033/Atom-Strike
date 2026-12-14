package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AtomStrikeDatabase
import com.example.data.BattleMap
import com.example.data.DifficultyMode
import com.example.data.GameRepository
import com.example.data.SiloSkin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AtomStrikeDatabaseMigrationTest {

    @Test
    fun migration1To2_preservesExistingRecordsAndAppliesColumnDefaults() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_1_2_test.db"
        context.deleteDatabase(dbName)

        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Create a version 1 database matching the pre-migration Room schema
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { sqlite ->
            sqlite.execSQL(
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
            sqlite.execSQL(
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
            sqlite.execSQL(
                """
                INSERT INTO `career_profile` (
                    `id`, `totalKills`, `totalBossesDefeated`, `highestWave`, `highestScore`,
                    `totalRuns`, `selectedSkinName`, `selectedDifficultyName`, `sfxEnabled`, `hapticsEnabled`
                ) VALUES (1, 250, 3, 12, 95000, 7, 'DESERT_VANGUARD', 'HARDCORE', 1, 0)
                """.trimIndent()
            )
            sqlite.execSQL(
                """
                INSERT INTO `high_scores` (
                    `id`, `score`, `waveReached`, `kills`, `bossesDefeated`,
                    `difficultyName`, `skinName`, `timestampMs`
                ) VALUES (1, 95000, 12, 160, 2, 'HARDCORE', 'DESERT_VANGUARD', 1700000000000)
                """.trimIndent()
            )
            sqlite.version = 1
        }

        val migratedDb = Room.databaseBuilder(context, AtomStrikeDatabase::class.java, dbName)
            .addMigrations(AtomStrikeDatabase.MIGRATION_1_2, AtomStrikeDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()

        try {
            val profile = migratedDb.careerProfileDao().getProfileOnce()
            assertNotNull(profile)
            assertEquals(250, profile!!.totalKills)
            assertEquals(95_000, profile.highestScore)
            assertEquals(BattleMap.NEO_TOKYO.name, profile.selectedMapName)

            val scores = migratedDb.highScoreDao().observeTopScores().first()
            assertEquals(1, scores.size)
            assertEquals(95_000, scores[0].score)
            assertEquals("", scores[0].mapName)

            val repository = GameRepository(migratedDb.highScoreDao(), migratedDb.careerProfileDao())
            repository.selectMap(BattleMap.GLACIER_OUTPOST)
            repository.recordCompletedRun(
                score = 120_000,
                waveReached = 14,
                kills = 210,
                bossesDefeated = 2,
                difficulty = DifficultyMode.OVERDRIVE,
                skin = SiloSkin.DESERT_VANGUARD,
                map = BattleMap.GLACIER_OUTPOST
            )
        } finally {
            migratedDb.close()
        }

        // Re-open database to confirm selectedMapName and new high score survive restart
        val reopenedDb = Room.databaseBuilder(context, AtomStrikeDatabase::class.java, dbName)
            .addMigrations(AtomStrikeDatabase.MIGRATION_1_2, AtomStrikeDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()

        try {
            val restoredProfile = reopenedDb.careerProfileDao().getProfileOnce()
            assertEquals(BattleMap.GLACIER_OUTPOST.name, restoredProfile?.selectedMapName)

            val restoredScores = reopenedDb.highScoreDao().observeTopScores().first()
            assertEquals(2, restoredScores.size)
            assertEquals(BattleMap.GLACIER_OUTPOST.name, restoredScores[0].mapName)
            assertEquals("", restoredScores[1].mapName)
        } finally {
            reopenedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun observeScoresByDifficulty_returnsAllStandardRunsWhenOverdriveExceeds50() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AtomStrikeDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val repository = GameRepository(db.highScoreDao(), db.careerProfileDao())

            // Insert 55 high-scoring OVERDRIVE runs
            for (i in 1..55) {
                repository.recordCompletedRun(
                    score = 100_000 + i * 1_000,
                    waveReached = 15,
                    kills = 200,
                    bossesDefeated = 2,
                    difficulty = DifficultyMode.OVERDRIVE,
                    skin = SiloSkin.DESERT_VANGUARD,
                    map = BattleMap.IRON_METROPOLIS
                )
            }

            // Insert 5 lower-scoring STANDARD runs
            for (i in 1..5) {
                repository.recordCompletedRun(
                    score = 10_000 + i * 500,
                    waveReached = 6,
                    kills = 80,
                    bossesDefeated = 1,
                    difficulty = DifficultyMode.STANDARD,
                    skin = SiloSkin.DESERT_VANGUARD,
                    map = BattleMap.NEO_TOKYO
                )
            }

            // Global top 50 contains only OVERDRIVE runs
            val globalTop = repository.observeScores(null).first()
            assertEquals(50, globalTop.size)
            assertEquals(true, globalTop.all { it.difficultyName == DifficultyMode.OVERDRIVE.name })

            // Querying STANDARD directly returns all 5 STANDARD runs
            val standardScores = repository.observeScores(DifficultyMode.STANDARD).first()
            assertEquals(5, standardScores.size)
            assertEquals(12_500, standardScores.first().score)
            assertEquals(10_500, standardScores.last().score)
            assertEquals(true, standardScores.all { it.mapName == BattleMap.NEO_TOKYO.name })

            // Querying OVERDRIVE returns up to 50 OVERDRIVE runs
            val overdriveScores = repository.observeScores(DifficultyMode.OVERDRIVE).first()
            assertEquals(50, overdriveScores.size)
            assertEquals(155_000, overdriveScores.first().score)
        } finally {
            db.close()
        }
    }
}

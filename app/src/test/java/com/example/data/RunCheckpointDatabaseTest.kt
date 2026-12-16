package com.example.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.game.GamePhase
import com.example.game.TerrainHeightfield
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RunCheckpointDatabaseTest {
    private lateinit var context: Context
    private val dbName = "test_atom_strike_migration.db"
    private var db: AtomStrikeDatabase? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        db?.close()
        db = null
        context.deleteDatabase(dbName)
    }

    @Test
    fun `migration from v1 to v6 preserves high_scores and career_profile and creates saved_run_checkpoint`() =
        runTest {
            val dbFile = context.getDatabasePath(dbName)
            dbFile.parentFile?.mkdirs()

            // Create a real version 1 SQLite schema matching AtomStrikeDatabase v1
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
                    """.trimIndent(),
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
                    """.trimIndent(),
                )
                sqlite.execSQL(
                    """
                    INSERT INTO high_scores (id, score, waveReached, kills, bossesDefeated, difficultyName, skinName, timestampMs)
                    VALUES (1, 48920, 12, 412, 2, 'HARDCORE', 'OBSIDIAN_STEALTH', 1700000000000)
                    """.trimIndent(),
                )
                sqlite.execSQL(
                    """
                    INSERT INTO career_profile (id, totalKills, totalBossesDefeated, highestWave, highestScore, totalRuns, selectedSkinName, selectedDifficultyName, sfxEnabled, hapticsEnabled)
                    VALUES (1, 412, 2, 12, 48920, 9, 'OBSIDIAN_STEALTH', 'HARDCORE', 1, 0)
                    """.trimIndent(),
                )
                sqlite.version = 1
            }

            // Open with Room v6 + explicit migrations through MIGRATION_5_6
            val migratedDb =
                Room
                    .databaseBuilder(context, AtomStrikeDatabase::class.java, dbName)
                    .addMigrations(*AtomStrikeDatabase.MIGRATIONS)
                    .allowMainThreadQueries()
                    .build()
            db = migratedDb

            val scores = migratedDb.highScoreDao().observeTopScores().first()
            assertEquals(1, scores.size)
            assertEquals(48920, scores.first().score)
            assertEquals(12, scores.first().waveReached)
            assertEquals("HARDCORE", scores.first().difficultyName)
            assertEquals("", scores.first().mapName)

            val profile = migratedDb.careerProfileDao().getProfileOnce()
            assertNotNull(profile)
            assertEquals(412, profile!!.totalKills)
            assertEquals(2, profile.totalBossesDefeated)
            assertEquals(12, profile.highestWave)
            assertEquals(48920, profile.highestScore)
            assertEquals("OBSIDIAN_STEALTH", profile.selectedSkinName)
            assertEquals(BattleMap.TOKYO, BattleMap.fromSavedName(profile.selectedMapName))
            assertEquals(false, profile.reducedMotionEnabled)
            assertEquals(false, profile.hapticsEnabled)

            // Verify saved_run_checkpoint table works post-migration
            val repo = GameRepository(migratedDb)
            val checkpoint = sampleCheckpoint(wave = 7, phase = GamePhase.PLAYING)
            repo.saveCheckpoint(checkpoint)

            val restored = repo.savedCheckpoint.first()
            assertEquals(checkpoint, restored)
        }

    @Test
    fun `migration from v2 to v6 preserves selectedMapName and mapName and creates saved_run_checkpoint`() =
        runTest {
            val dbFile = context.getDatabasePath(dbName)
            dbFile.parentFile?.mkdirs()

            // Create a real version 2 SQLite schema matching AtomStrikeDatabase v2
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
                        `mapName` TEXT NOT NULL,
                        `timestampMs` INTEGER NOT NULL
                    )
                    """.trimIndent(),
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
                        `selectedMapName` TEXT NOT NULL,
                        `sfxEnabled` INTEGER NOT NULL,
                        `hapticsEnabled` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                sqlite.execSQL(
                    """
                    INSERT INTO high_scores (id, score, waveReached, kills, bossesDefeated, difficultyName, skinName, mapName, timestampMs)
                    VALUES (1, 52000, 14, 480, 3, 'OVERDRIVE', 'ARCTIC_AEGIS', 'GLACIER_OUTPOST', 1700000000000)
                    """.trimIndent(),
                )
                sqlite.execSQL(
                    """
                    INSERT INTO career_profile (id, totalKills, totalBossesDefeated, highestWave, highestScore, totalRuns, selectedSkinName, selectedDifficultyName, selectedMapName, sfxEnabled, hapticsEnabled)
                    VALUES (1, 480, 3, 14, 52000, 11, 'ARCTIC_AEGIS', 'OVERDRIVE', 'GLACIER_OUTPOST', 1, 1)
                    """.trimIndent(),
                )
                sqlite.version = 2
            }

            val migratedDb =
                Room
                    .databaseBuilder(context, AtomStrikeDatabase::class.java, dbName)
                    .addMigrations(*AtomStrikeDatabase.MIGRATIONS)
                    .allowMainThreadQueries()
                    .build()
            db = migratedDb

            val scores = migratedDb.highScoreDao().observeTopScores().first()
            assertEquals(1, scores.size)
            assertEquals("GLACIER_OUTPOST", scores.first().mapName)

            val profile = migratedDb.careerProfileDao().getProfileOnce()
            assertNotNull(profile)
            assertEquals("GLACIER_OUTPOST", profile!!.selectedMapName)

            val repo = GameRepository(migratedDb)
            val checkpoint = sampleCheckpoint(wave = 9, phase = GamePhase.PLAYING)
            repo.saveCheckpoint(checkpoint)

            assertEquals(checkpoint, repo.savedCheckpoint.first())
        }

    @Test
    fun `corrupt enum names in saved_run_checkpoint are discarded and return null`() =
        runTest {
            val inMemory =
                Room
                    .inMemoryDatabaseBuilder(context, AtomStrikeDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            db = inMemory

            val repo = GameRepository(inMemory)

            val corrupt =
                RunCheckpointCodec
                    .toEntity(sampleCheckpoint(wave = 4, phase = GamePhase.PLAYING))
                    .copy(mapName = "NON_EXISTENT_MAP")
            inMemory.runCheckpointDao().upsertCheckpoint(corrupt)

            val loaded = repo.savedCheckpoint.first()
            assertNull(loaded)
            assertNull(inMemory.runCheckpointDao().getCheckpointOnce())
        }

    @Test
    fun `upgrade draft checkpoint with empty choices is rejected as corrupt`() =
        runTest {
            val inMemory =
                Room
                    .inMemoryDatabaseBuilder(context, AtomStrikeDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            db = inMemory

            val repo = GameRepository(inMemory)

            val corruptDraft =
                RunCheckpointCodec
                    .toEntity(
                        sampleCheckpoint(wave = 3, phase = GamePhase.UPGRADE_DRAFT),
                    ).copy(pendingUpgradeChoicesEncoded = "")
            inMemory.runCheckpointDao().upsertCheckpoint(corruptDraft)

            assertNull(repo.loadValidCheckpointOnce())
            assertNull(inMemory.runCheckpointDao().getCheckpointOnce())
        }

    @Test
    fun `codec round-trips full checkpoint including upgrade stacks and pending draft choices`() {
        val original =
            sampleCheckpoint(
                wave = 5,
                phase = GamePhase.UPGRADE_DRAFT,
                choices = listOf(UpgradeId.TWIN_SALVO, UpgradeId.AEGIS_CAPACITOR, UpgradeId.REPAIR_NANOBOTS),
            )
        val entity = RunCheckpointCodec.toEntity(original)
        val decoded = RunCheckpointCodec.fromEntityOrNull(entity)
        assertEquals(original, decoded)
    }

    @Test
    fun `codec and Room round-trip all four stacked Overclock upgrades with run context`() =
        runTest {
            val inMemory =
                Room
                    .inMemoryDatabaseBuilder(context, AtomStrikeDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            db = inMemory
            val repo = GameRepository(inMemory)

            val original =
                sampleCheckpoint(wave = 18, phase = GamePhase.PAUSED).copy(
                    upgradeStacks =
                        mapOf(
                            UpgradeId.TWIN_SALVO to 3,
                            UpgradeId.OVERCLOCK_WARHEAD_YIELD to 4,
                            UpgradeId.OVERCLOCK_AEGIS_SURGE to 2,
                            UpgradeId.OVERCLOCK_FUSION_CATALYST to 3,
                            UpgradeId.OVERCLOCK_TURRET_OVERDRIVE to 5,
                        ),
                    selectedShip = DefenseShip.TITAN_DREADNOUGHT,
                    storyChapterNumber = 3,
                    activeStoryChapter = StoryCampaignCatalog.chapterForNumber(3),
                    dailyOperationEpochDay = null,
                    combo = 14,
                    peakCombo = 22,
                    comboTimer = 3.25f,
                    overdriveTimer = 4.5f,
                )

            val entity = RunCheckpointCodec.toEntity(original)
            assertEquals(original, RunCheckpointCodec.fromEntityOrNull(entity))

            repo.saveCheckpoint(original)
            val restored = repo.loadValidCheckpointOnce()
            assertEquals(original, restored)
        }

    @Test
    fun `legacy v11 checkpoint without context trailer decodes cleanly with safe defaults`() {
        val legacyPlaying =
            SavedRunCheckpoint(
                id = 1,
                mapName = BattleMap.TOKYO.name,
                skinName = SiloSkin.ARCTIC_AEGIS.name,
                difficultyName = DifficultyMode.HARDCORE.name,
                warheadModeName = WarheadMode.CRYO_SHATTER.name,
                wave = 11,
                score = 31_400,
                kills = 215,
                bossesDefeated = 2,
                hull = 95f,
                maxHull = 120f,
                shield = 80f,
                maxShield = 110f,
                empCharge = 55f,
                laserCharge = 70f,
                nukeCharge = 120f,
                upgradeStacksEncoded = "TWIN_SALVO:2,OVERCLOCK_WARHEAD_YIELD:3",
                activePhaseName = GamePhase.PLAYING.name,
                pendingUpgradeChoicesEncoded = "",
                savedAtMs = 1_700_000_000_000L,
            )

        val decodedPlaying = RunCheckpointCodec.fromEntityOrNull(legacyPlaying)
        assertNotNull(decodedPlaying)
        assertEquals(DefenseShip.VANGUARD_SILO, decodedPlaying!!.selectedShip)
        assertNull(decodedPlaying.storyChapterNumber)
        assertNull(decodedPlaying.dailyOperationEpochDay)
        assertEquals(0, decodedPlaying.combo)
        assertEquals(0, decodedPlaying.peakCombo)
        assertEquals(0f, decodedPlaying.comboTimer, 0.001f)
        assertEquals(0f, decodedPlaying.overdriveTimer, 0.001f)
        assertEquals(3, decodedPlaying.upgradeStacks[UpgradeId.OVERCLOCK_WARHEAD_YIELD])

        val legacyDraft =
            legacyPlaying.copy(
                activePhaseName = GamePhase.UPGRADE_DRAFT.name,
                pendingUpgradeChoicesEncoded = "TWIN_SALVO,AEGIS_CAPACITOR,OVERCLOCK_FUSION_CATALYST",
            )
        val decodedDraft = RunCheckpointCodec.fromEntityOrNull(legacyDraft)
        assertNotNull(decodedDraft)
        assertEquals(
            listOf(UpgradeId.TWIN_SALVO, UpgradeId.AEGIS_CAPACITOR, UpgradeId.OVERCLOCK_FUSION_CATALYST),
            decodedDraft!!.pendingUpgradeChoices,
        )
        assertEquals(DefenseShip.VANGUARD_SILO, decodedDraft.selectedShip)
    }

    @Test
    fun `codec round-trips activeSeed, selectedShip, activeStoryChapter, storyChapterAwarded, and activeDailyOperation`() {
        val chapter = StoryCampaignCatalog.chapterForNumber(5)!!
        val dailyOp = DailyOpsGenerator.toOperationConfig(DailyOpsGenerator.generateOperation(20_555L))

        val storyCheckpoint =
            sampleCheckpoint(wave = 4, phase = GamePhase.PLAYING).copy(
                map = BattleMap.CAIRO,
                activeSeed = 0x12AB34L,
                selectedShip = DefenseShip.TITAN_DREADNOUGHT,
                storyChapterNumber = chapter.chapterNumber,
                activeStoryChapter = chapter,
                storyChapterAwarded = true,
                dailyOperationEpochDay = null,
                activeDailyOperation = null,
            )
        val decodedStory = RunCheckpointCodec.fromEntityOrNull(RunCheckpointCodec.toEntity(storyCheckpoint))
        assertEquals(storyCheckpoint, decodedStory)

        val dailyOpCheckpoint =
            sampleCheckpoint(wave = 6, phase = GamePhase.PAUSED).copy(
                map = dailyOp.map,
                difficulty = dailyOp.difficulty,
                activeSeed = dailyOp.seed,
                selectedShip = DefenseShip.AEGIS_CRUISER,
                storyChapterNumber = null,
                activeStoryChapter = null,
                storyChapterAwarded = false,
                dailyOperationEpochDay = dailyOp.epochDay,
                activeDailyOperation = dailyOp,
            )
        val decodedDailyOp = RunCheckpointCodec.fromEntityOrNull(RunCheckpointCodec.toEntity(dailyOpCheckpoint))
        assertEquals(dailyOpCheckpoint, decodedDailyOp)
    }

    @Test
    fun `codec decodes legacy fictional map aliases to current BattleMap values`() {
        val aliases =
            mapOf(
                "NEO_TOKYO" to BattleMap.TOKYO,
                "SOLAR_CITADEL" to BattleMap.NEW_YORK,
                "IRON_METROPOLIS" to BattleMap.LONDON,
                "NEON_MEGACITY" to BattleMap.PARIS,
            )
        val baseEntity = RunCheckpointCodec.toEntity(sampleCheckpoint(wave = 3, phase = GamePhase.PLAYING))
        for ((legacyName, expectedMap) in aliases) {
            val decoded = RunCheckpointCodec.fromEntityOrNull(baseEntity.copy(mapName = legacyName))
            assertNotNull("Expected legacy map alias $legacyName to decode", decoded)
            assertEquals(expectedMap, decoded!!.map)
        }
    }

    @Test
    fun `migration from v11 to v12 preserves saved_run_checkpoint row with default seed and ship and matches schema 12`() =
        runTest {
            val schemaV12 = File("schemas/com.example.data.AtomStrikeDatabase/12.json")
            assertTrue("Expected exported Room schema v12 at ${schemaV12.absolutePath}", schemaV12.exists())
            val schemaText = schemaV12.readText()
            assertTrue(schemaText.contains("\"columnName\": \"activeSeed\""))
            assertTrue(schemaText.contains("\"columnName\": \"selectedShipName\""))
            assertTrue(schemaText.contains("\"columnName\": \"storyChapterNumber\""))
            assertTrue(schemaText.contains("\"columnName\": \"storyChapterAwarded\""))
            assertTrue(schemaText.contains("\"columnName\": \"dailyOpEpochDay\""))

            val dbFile = context.getDatabasePath(dbName)
            dbFile.parentFile?.mkdirs()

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
                        `mapName` TEXT NOT NULL,
                        `timestampMs` INTEGER NOT NULL
                    )
                    """.trimIndent(),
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
                        `selectedMapName` TEXT NOT NULL,
                        `sfxEnabled` INTEGER NOT NULL,
                        `hapticsEnabled` INTEGER NOT NULL,
                        `reducedMotionEnabled` INTEGER NOT NULL,
                        `dailyBountyEpochDay` INTEGER NOT NULL,
                        `dailyBountyProgress` INTEGER NOT NULL,
                        `dailyBountyClaimed` INTEGER NOT NULL,
                        `loginStreakDays` INTEGER NOT NULL,
                        `sfxVolume` REAL NOT NULL,
                        `reducedFlashAndShake` INTEGER NOT NULL,
                        `tutorialCompleted` INTEGER NOT NULL,
                        `alloyBalance` INTEGER NOT NULL,
                        `selectedShipName` TEXT NOT NULL,
                        `unlockedShipNames` TEXT NOT NULL,
                        `hullUpgradeRank` INTEGER NOT NULL,
                        `shieldUpgradeRank` INTEGER NOT NULL,
                        `fireRateUpgradeRank` INTEGER NOT NULL,
                        `turretUpgradeRank` INTEGER NOT NULL,
                        `warheadUpgradeRank` INTEGER NOT NULL,
                        `reactorUpgradeRank` INTEGER NOT NULL,
                        `commandCredits` INTEGER NOT NULL,
                        `currentStreak` INTEGER NOT NULL,
                        `bestStreak` INTEGER NOT NULL,
                        `lastStreakEpochDay` INTEGER NOT NULL,
                        `lastStreakRewardClaimedEpochDay` INTEGER NOT NULL,
                        `completedContractsTotal` INTEGER NOT NULL,
                        `completedDailyOpsTotal` INTEGER NOT NULL,
                        `unlockedBadges` TEXT NOT NULL,
                        `highestStoryChapterUnlocked` INTEGER NOT NULL,
                        `completedStoryChaptersCsv` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                sqlite.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_run_checkpoint` (
                        `id` INTEGER NOT NULL,
                        `mapName` TEXT NOT NULL,
                        `skinName` TEXT NOT NULL,
                        `difficultyName` TEXT NOT NULL,
                        `warheadModeName` TEXT NOT NULL,
                        `wave` INTEGER NOT NULL,
                        `score` INTEGER NOT NULL,
                        `kills` INTEGER NOT NULL,
                        `bossesDefeated` INTEGER NOT NULL,
                        `hull` REAL NOT NULL,
                        `maxHull` REAL NOT NULL,
                        `shield` REAL NOT NULL,
                        `maxShield` REAL NOT NULL,
                        `empCharge` REAL NOT NULL,
                        `laserCharge` REAL NOT NULL,
                        `nukeCharge` REAL NOT NULL,
                        `upgradeStacksEncoded` TEXT NOT NULL,
                        `activePhaseName` TEXT NOT NULL,
                        `pendingUpgradeChoicesEncoded` TEXT NOT NULL,
                        `savedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                sqlite.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_contracts` (
                        `id` TEXT NOT NULL,
                        `epochDay` INTEGER NOT NULL,
                        `slotIndex` INTEGER NOT NULL,
                        `templateId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `metricType` TEXT NOT NULL,
                        `targetMapName` TEXT,
                        `targetValue` INTEGER NOT NULL,
                        `progress` INTEGER NOT NULL,
                        `rewardCredits` INTEGER NOT NULL,
                        `isClaimed` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                sqlite.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_operations` (
                        `epochDay` INTEGER NOT NULL,
                        `codeName` TEXT NOT NULL,
                        `seed` INTEGER NOT NULL,
                        `seedDisplayCode` TEXT NOT NULL,
                        `mapName` TEXT NOT NULL,
                        `difficultyName` TEXT NOT NULL,
                        `modifierId` TEXT NOT NULL,
                        `modifierLabel` TEXT NOT NULL,
                        `scoreBonusPercent` INTEGER NOT NULL,
                        `rewardCredits` INTEGER NOT NULL,
                        `bestScore` INTEGER NOT NULL,
                        `bestWave` INTEGER NOT NULL,
                        `attempts` INTEGER NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `completionRewardClaimed` INTEGER NOT NULL,
                        PRIMARY KEY(`epochDay`)
                    )
                    """.trimIndent(),
                )
                sqlite.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `monetization_cache` (
                        `id` INTEGER NOT NULL,
                        `uid` TEXT NOT NULL,
                        `pilotDisplayName` TEXT NOT NULL,
                        `isSignedIn` INTEGER NOT NULL,
                        `atomCores` INTEGER NOT NULL,
                        `removeAdsOwned` INTEGER NOT NULL,
                        `ownedSkinsCsv` TEXT NOT NULL,
                        `bonusDraftRerolls` INTEGER NOT NULL,
                        `lastSyncedEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                sqlite.execSQL(
                    """
                    INSERT INTO `saved_run_checkpoint` (
                        `id`, `mapName`, `skinName`, `difficultyName`, `warheadModeName`,
                        `wave`, `score`, `kills`, `bossesDefeated`,
                        `hull`, `maxHull`, `shield`, `maxShield`,
                        `empCharge`, `laserCharge`, `nukeCharge`,
                        `upgradeStacksEncoded`, `activePhaseName`, `pendingUpgradeChoicesEncoded`, `savedAtMs`
                    ) VALUES (
                        1, 'NEO_TOKYO', 'ARCTIC_AEGIS', 'HARDCORE', 'CRYO_SHATTER',
                        6, 18500, 140, 1,
                        88.0, 120.0, 75.0, 110.0,
                        60.0, 90.0, 120.0,
                        'TWIN_SALVO:1', 'PAUSED', '', 1750000123456
                    )
                    """.trimIndent(),
                )
                sqlite.version = 11
            }

            val migratedDb =
                Room
                    .databaseBuilder(context, AtomStrikeDatabase::class.java, dbName)
                    .addMigrations(*AtomStrikeDatabase.MIGRATIONS)
                    .allowMainThreadQueries()
                    .build()
            db = migratedDb

            val rawEntity = migratedDb.runCheckpointDao().getCheckpointOnce()
            assertNotNull(rawEntity)
            assertEquals(TerrainHeightfield.DEFAULT_SEED, rawEntity!!.activeSeed)
            assertEquals(DefenseShip.VANGUARD_SILO.name, rawEntity.selectedShipName)
            assertNull(rawEntity.storyChapterNumber)
            assertFalse(rawEntity.storyChapterAwarded)
            assertNull(rawEntity.dailyOpEpochDay)

            val repo = GameRepository(migratedDb)
            val decoded = repo.loadValidCheckpointOnce()
            assertNotNull(decoded)
            assertEquals(BattleMap.TOKYO, decoded!!.map)
            assertEquals(6, decoded.wave)
            assertEquals(18500, decoded.score)
            assertEquals(TerrainHeightfield.DEFAULT_SEED, decoded.activeSeed)
            assertEquals(DefenseShip.VANGUARD_SILO, decoded.selectedShip)
            assertNull(decoded.activeStoryChapter)
            assertFalse(decoded.storyChapterAwarded)
            assertNull(decoded.activeDailyOperation)
        }

    private fun sampleCheckpoint(
        wave: Int,
        phase: GamePhase,
        choices: List<UpgradeId> =
            if (phase == GamePhase.UPGRADE_DRAFT) {
                listOf(UpgradeId.TWIN_SALVO, UpgradeId.WARHEAD_PAYLOAD, UpgradeId.CIWS_RAILGUNS)
            } else {
                emptyList()
            },
    ): RunCheckpoint =
        RunCheckpoint(
            map = BattleMap.TOKYO,
            skin = SiloSkin.ARCTIC_AEGIS,
            difficulty = DifficultyMode.HARDCORE,
            warheadMode = WarheadMode.CRYO_SHATTER,
            wave = wave,
            score = 14250,
            kills = 118,
            bossesDefeated = 1,
            hull = 85f,
            maxHull = 125f,
            shield = 90f,
            maxShield = 140f,
            empCharge = 72f,
            laserCharge = 110f,
            nukeCharge = 180f,
            upgradeStacks =
                mapOf(
                    UpgradeId.TWIN_SALVO to 1,
                    UpgradeId.WARHEAD_PAYLOAD to 2,
                    UpgradeId.AEGIS_CAPACITOR to 1,
                ),
            activePhase = phase,
            pendingUpgradeChoices = choices,
            savedAtMs = 1700000123456L,
        )
}

package com.example.game

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.audio.ProceduralSoundEngine
import com.example.data.AtomStrikeDatabase
import com.example.data.BattleMap
import com.example.data.DifficultyMode
import com.example.data.GameRepository
import com.example.data.RunCheckpoint
import com.example.data.RunCheckpointCodec
import com.example.data.SiloSkin
import com.example.data.StoryCampaignCatalog
import com.example.ui.GameViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StoryChapterVictorySimulationTest {
    private lateinit var soundEngine: ProceduralSoundEngine

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        soundEngine =
            ProceduralSoundEngine(context).apply {
                sfxEnabled = false
                hapticsEnabled = false
            }
    }

    @After
    fun tearDown() {
        soundEngine.release()
    }

    private fun clearCurrentWaveEnemies(sim: GameSimulation) {
        val pendingField = GameSimulation::class.java.getDeclaredField("pendingSpawns")
        pendingField.isAccessible = true
        (pendingField.get(sim) as ArrayDeque<*>).clear()
        sim.enemies.clear()
        sim.step(0.016f)
    }

    @Test
    fun `clearing chapter 1 target wave enters CHAPTER_VICTORY awards alloy once and continues endless`() {
        val sim = GameSimulation(soundEngine)
        var latestHud = GameHudState()
        val storyAwards = mutableListOf<Pair<Int, Int>>()
        var runEndedCount = 0

        sim.listener =
            object : SimulationListener {
                override fun onHudSnapshot(state: GameHudState) {
                    latestHud = state
                }

                override fun onRunEnded(
                    runId: Long,
                    score: Int,
                    wave: Int,
                    kills: Int,
                    bossesDefeated: Int,
                    difficulty: DifficultyMode,
                    skin: SiloSkin,
                    map: BattleMap,
                ) {
                    runEndedCount++
                }

                override fun onStoryChapterCompleted(
                    chapterNumber: Int,
                    rewardAlloy: Int,
                ) {
                    storyAwards.add(chapterNumber to rewardAlloy)
                }
            }

        sim.setTutorialCompleted(true)
        sim.startStoryChapter(chapterNumber = 1, playRaidIntro = false)
        sim.drainPendingCommands()

        assertEquals(GamePhase.PLAYING, sim.phase)
        assertEquals(1, latestHud.storyChapterNumber)
        assertEquals(3, latestHud.storyChapterTargetWaves)
        assertEquals(250, latestHud.storyChapterRewardAlloy)
        assertFalse(latestHud.storyChapterCleared)

        // Clear Wave 1 -> UPGRADE_DRAFT
        clearCurrentWaveEnemies(sim)
        assertEquals(GamePhase.UPGRADE_DRAFT, sim.phase)
        assertTrue(storyAwards.isEmpty())
        sim.selectUpgrade(latestHud.upgradeChoices.first())
        sim.drainPendingCommands()
        assertEquals(2, latestHud.wave)

        // Clear Wave 2 -> UPGRADE_DRAFT
        clearCurrentWaveEnemies(sim)
        assertEquals(GamePhase.UPGRADE_DRAFT, sim.phase)
        assertTrue(storyAwards.isEmpty())
        sim.selectUpgrade(latestHud.upgradeChoices.first())
        sim.drainPendingCommands()
        assertEquals(3, latestHud.wave)

        // Clear Wave 3 (Chapter 1 target wave) -> CHAPTER_VICTORY
        clearCurrentWaveEnemies(sim)
        assertEquals(GamePhase.CHAPTER_VICTORY, sim.phase)
        assertEquals(listOf(1 to 250), storyAwards)
        assertEquals(1, runEndedCount)
        assertTrue(latestHud.storyChapterCleared)
        assertEquals(3, latestHud.storyChapterTargetWaves)
        assertEquals(250, latestHud.storyChapterRewardAlloy)
        assertFalse(latestHud.canUseSecondWindRevive)

        // Stepping while in CHAPTER_VICTORY does not advance combat or re-award
        sim.step(0.5f)
        assertEquals(GamePhase.CHAPTER_VICTORY, sim.phase)
        assertEquals(1, storyAwards.size)

        // Continue Endless -> UPGRADE_DRAFT -> Wave 4
        sim.continueEndlessFromVictory()
        sim.drainPendingCommands()
        assertEquals(GamePhase.UPGRADE_DRAFT, sim.phase)
        assertTrue(latestHud.upgradeChoices.isNotEmpty())
        assertTrue(latestHud.storyChapterCleared)

        sim.selectUpgrade(latestHud.upgradeChoices.first())
        sim.drainPendingCommands()
        assertEquals(GamePhase.PLAYING, sim.phase)
        assertEquals(4, latestHud.wave)
        assertTrue(latestHud.storyChapterCleared)

        // Clear Wave 4 -> UPGRADE_DRAFT (no duplicate story victory or duplicate Alloy award)
        clearCurrentWaveEnemies(sim)
        assertEquals(GamePhase.UPGRADE_DRAFT, sim.phase)
        assertEquals(1, storyAwards.size)
    }

    @Test
    fun `checkpoint codec and restore preserve storyChapterNumber and storyChapterAwarded`() {
        val sim = GameSimulation(soundEngine)
        val checkpoints = mutableListOf<RunCheckpoint>()
        sim.listener =
            object : SimulationListener {
                override fun onHudSnapshot(state: GameHudState) = Unit

                override fun onRunEnded(
                    runId: Long,
                    score: Int,
                    wave: Int,
                    kills: Int,
                    bossesDefeated: Int,
                    difficulty: DifficultyMode,
                    skin: SiloSkin,
                    map: BattleMap,
                ) = Unit

                override fun onCheckpointReady(checkpoint: RunCheckpoint) {
                    checkpoints.add(checkpoint)
                }
            }

        sim.setTutorialCompleted(true)
        sim.startStoryChapter(chapterNumber = 2, playRaidIntro = false)
        sim.drainPendingCommands()

        // Clear Wave 1 to emit UPGRADE_DRAFT checkpoint during Chapter 2
        clearCurrentWaveEnemies(sim)
        assertEquals(GamePhase.UPGRADE_DRAFT, sim.phase)
        val checkpoint = checkpoints.last()
        assertEquals(2, checkpoint.storyChapterNumber)
        assertFalse(checkpoint.storyChapterAwarded)

        // Round-trip through Room entity codec
        val entity = RunCheckpointCodec.toEntity(checkpoint)
        assertEquals(2, entity.storyChapterNumber)
        assertFalse(entity.storyChapterAwarded)
        val decoded = RunCheckpointCodec.fromEntityOrNull(entity)
        assertNotNull(decoded)
        assertEquals(2, decoded!!.storyChapterNumber)
        assertFalse(decoded.storyChapterAwarded)

        // Restore into a fresh simulation
        val restored = GameSimulation(soundEngine)
        var restoredHud = GameHudState()
        restored.listener =
            object : SimulationListener {
                override fun onHudSnapshot(state: GameHudState) {
                    restoredHud = state
                }

                override fun onRunEnded(
                    runId: Long,
                    score: Int,
                    wave: Int,
                    kills: Int,
                    bossesDefeated: Int,
                    difficulty: DifficultyMode,
                    skin: SiloSkin,
                    map: BattleMap,
                ) = Unit
            }
        restored.restoreCheckpoint(decoded)
        restored.drainPendingCommands()

        assertEquals(2, restored.activeStoryChapter?.chapterNumber)
        assertEquals(2, restoredHud.storyChapterNumber)
        assertEquals(StoryCampaignCatalog.chapterForNumber(2)?.targetWaves, restoredHud.storyChapterTargetWaves)
        assertFalse(restoredHud.storyChapterCleared)
    }

    @Test
    fun `migration 11 to 12 preserves existing checkpoint and supports story chapter columns`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "migration_11_12_story_test.db"
            context.deleteDatabase(dbName)

            val dbFile = context.getDatabasePath(dbName)
            dbFile.parentFile?.mkdirs()

            // Build a v11 database using the exported Room 11.json schema
            val schemaV11File = java.io.File("schemas/com.example.data.AtomStrikeDatabase/11.json")
            assertTrue("Expected exported v11 schema", schemaV11File.exists())
            val schemaJson = org.json.JSONObject(schemaV11File.readText())
            val entities = schemaJson.getJSONObject("database").getJSONArray("entities")
            SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { sqlite ->
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    val tableName = entity.getString("tableName")
                    val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
                    sqlite.execSQL(createSql)
                }
                sqlite.execSQL(
                    """
                    INSERT INTO `saved_run_checkpoint` (
                        `id`, `mapName`, `skinName`, `difficultyName`, `warheadModeName`,
                        `wave`, `score`, `kills`, `bossesDefeated`, `hull`, `maxHull`,
                        `shield`, `maxShield`, `empCharge`, `laserCharge`, `nukeCharge`,
                        `upgradeStacksEncoded`, `activePhaseName`, `pendingUpgradeChoicesEncoded`, `savedAtMs`
                    ) VALUES (
                        1, 'TOKYO', '${SiloSkin.entries.first().name}', 'STANDARD', 'THERMOBARIC',
                        3, 4200, 28, 0, 100.0, 100.0,
                        80.0, 80.0, 0.25, 0.5, 0.75,
                        '', 'UPGRADE_DRAFT', 'CLUSTER_MUNITIONS,CIWS_RAILGUNS,AEGIS_CAPACITOR', 1700000000000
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

            try {
                val existing = migratedDb.runCheckpointDao().getCheckpointOnce()
                assertNotNull(existing)
                assertEquals(3, existing!!.wave)
                assertNull(existing.storyChapterNumber)
                assertFalse(existing.storyChapterAwarded)

                val decoded = RunCheckpointCodec.fromEntityOrNull(existing)
                assertNotNull(decoded)
                assertNull(decoded!!.storyChapterNumber)
                assertFalse(decoded.storyChapterAwarded)

                // Verify writing a Story checkpoint works cleanly after migration
                val storyUpdated = existing.copy(storyChapterNumber = 3, storyChapterAwarded = true)
                migratedDb.runCheckpointDao().upsertCheckpoint(storyUpdated)
                val reloaded = migratedDb.runCheckpointDao().getCheckpointOnce()
                assertNotNull(reloaded)
                assertEquals(3, reloaded!!.storyChapterNumber)
                assertTrue(reloaded.storyChapterAwarded)
            } finally {
                migratedDb.close()
                context.deleteDatabase(dbName)
            }
        }

    @Test
    fun `viewModel restartCurrentRun preserves active story chapter and openMaps honors initialTab`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val app = ApplicationProvider.getApplicationContext<Application>()
            val db =
                Room
                    .inMemoryDatabaseBuilder(app, AtomStrikeDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            try {
                val repo = GameRepository(db)
                repo.ensureProfileInitialized()
                repo.setTutorialCompleted(true)
                repo.recordStoryChapterCompleted(1, 250)
                repo.recordStoryChapterCompleted(2, 350)

                val viewModel = GameViewModel(app, repositoryProvider = { repo }, ioDispatcher = dispatcher)
                advanceUntilIdle()

                // Open Maps with explicit Cities tab
                viewModel.openMaps(initialTab = 1)
                assertEquals(1, viewModel.mapsInitialTab.value)
                viewModel.closeModal()

                // Start Story Chapter 3 (London)
                viewModel.startStoryChapter(chapterNumber = 3, playRaidIntro = false)
                viewModel.simulation.drainPendingCommands()
                assertEquals(3, viewModel.simulation.activeStoryChapter?.chapterNumber)
                assertEquals(BattleMap.LONDON, viewModel.simulation.selectedMap)

                // Restart current run -> must stay on Story Chapter 3, not fall back to Endless
                viewModel.restartCurrentRun()
                viewModel.simulation.drainPendingCommands()
                assertEquals(GamePhase.PLAYING, viewModel.simulation.phase)
                assertEquals(3, viewModel.simulation.activeStoryChapter?.chapterNumber)
                assertEquals(BattleMap.LONDON, viewModel.simulation.selectedMap)
                assertEquals(1, viewModel.hudState.value.wave)
                assertEquals(4, viewModel.hudState.value.storyChapterTargetWaves)
            } finally {
                db.close()
            }
        }
}

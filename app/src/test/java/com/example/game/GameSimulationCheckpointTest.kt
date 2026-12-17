package com.example.game

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.audio.ProceduralSoundEngine
import com.example.data.BattleMap
import com.example.data.DailyOpsGenerator
import com.example.data.DefenseShip
import com.example.data.DifficultyMode
import com.example.data.HangarUpgradeRanks
import com.example.data.RunCheckpoint
import com.example.data.SiloSkin
import com.example.data.StoryCampaignCatalog
import com.example.data.UpgradeId
import com.example.data.WarheadMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GameSimulationCheckpointTest {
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

    @Test
    fun `clearing wave 1 emits UPGRADE_DRAFT checkpoint and restoring preserves exact 3 upgrade choices`() {
        val sim = GameSimulation(soundEngine)
        val checkpoints = mutableListOf<RunCheckpoint>()
        var latestHud = GameHudState()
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
                ) = Unit

                override fun onCheckpointReady(checkpoint: RunCheckpoint) {
                    checkpoints.add(checkpoint)
                }
            }

        sim.setTutorialCompleted(true)
        sim.selectMap(BattleMap.OBSIDIAN_CALDERA)
        sim.setSkin(SiloSkin.OBSIDIAN_STEALTH)
        sim.setDifficulty(DifficultyMode.HARDCORE)
        sim.startNewRun()
        sim.selectWarheadMode(WarheadMode.RAIL_LANCE)
        sim.drainPendingCommands()

        // Drain all Wave 1 enemies and step once to trigger openUpgradeDraft()
        val pendingField = GameSimulation::class.java.getDeclaredField("pendingSpawns")
        pendingField.isAccessible = true
        (pendingField.get(sim) as ArrayDeque<*>).clear()
        sim.enemies.clear()
        sim.step(0.016f)

        assertEquals(GamePhase.UPGRADE_DRAFT, sim.phase)
        assertEquals(1, checkpoints.size)
        val draftCheckpoint = checkpoints.last()
        assertEquals(GamePhase.UPGRADE_DRAFT, draftCheckpoint.activePhase)
        assertEquals(1, draftCheckpoint.wave)
        assertEquals(3, draftCheckpoint.pendingUpgradeChoices.size)
        assertEquals(BattleMap.OBSIDIAN_CALDERA, draftCheckpoint.map)
        assertEquals(SiloSkin.OBSIDIAN_STEALTH, draftCheckpoint.skin)
        assertEquals(DifficultyMode.HARDCORE, draftCheckpoint.difficulty)
        assertEquals(WarheadMode.RAIL_LANCE, draftCheckpoint.warheadMode)

        // Restore into a fresh GameSimulation instance (simulating process death & relaunch)
        val restoredSim = GameSimulation(soundEngine)
        var restoredHud = GameHudState()
        restoredSim.listener =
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
        restoredSim.restoreCheckpoint(draftCheckpoint)
        restoredSim.drainPendingCommands()

        assertEquals(GamePhase.UPGRADE_DRAFT, restoredSim.phase)
        assertEquals(draftCheckpoint.pendingUpgradeChoices, restoredHud.upgradeChoices.map { it.id })
        assertEquals(BattleMap.OBSIDIAN_CALDERA, restoredSim.selectedMap)
        assertEquals(BattleMap.OBSIDIAN_CALDERA, TerrainHeightfield.activeMap)
        assertEquals(SiloSkin.OBSIDIAN_STEALTH, restoredSim.selectedSkin)
        assertEquals(DifficultyMode.HARDCORE, restoredSim.difficulty)
        assertEquals(WarheadMode.RAIL_LANCE, restoredSim.warheadMode)
        assertEquals(latestHud.upgradeChoices.map { it.id }, restoredHud.upgradeChoices.map { it.id })
    }

    @Test
    fun `selecting upgrade emits wave 2 PLAYING checkpoint and restoring starts wave 2 with exact stats`() {
        val sim = GameSimulation(soundEngine)
        val checkpoints = mutableListOf<RunCheckpoint>()
        var latestHud = GameHudState()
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
                ) = Unit

                override fun onCheckpointReady(checkpoint: RunCheckpoint) {
                    checkpoints.add(checkpoint)
                }
            }

        sim.setTutorialCompleted(true)
        sim.selectMap(BattleMap.GLACIER_OUTPOST)
        sim.setSkin(SiloSkin.ARCTIC_AEGIS)
        sim.setDifficulty(DifficultyMode.OVERDRIVE)
        sim.startNewRun()
        sim.drainPendingCommands()

        // Clear Wave 1 into UPGRADE_DRAFT
        val pendingField = GameSimulation::class.java.getDeclaredField("pendingSpawns")
        pendingField.isAccessible = true
        (pendingField.get(sim) as ArrayDeque<*>).clear()
        sim.enemies.clear()
        sim.step(0.016f)

        val picked = latestHud.upgradeChoices.first()
        sim.selectUpgrade(picked)
        sim.drainPendingCommands()

        assertEquals(GamePhase.PLAYING, sim.phase)
        assertTrue(checkpoints.size >= 2)
        val wave2Checkpoint = checkpoints.last()
        assertEquals(GamePhase.PLAYING, wave2Checkpoint.activePhase)
        assertEquals(2, wave2Checkpoint.wave)
        assertEquals(1, wave2Checkpoint.upgradeStacks[picked.id])
        assertTrue(wave2Checkpoint.pendingUpgradeChoices.isEmpty())

        // Restore Wave 2 into a brand new simulation
        val restoredSim = GameSimulation(soundEngine)
        var restoredHud = GameHudState()
        restoredSim.listener =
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
        restoredSim.restoreCheckpoint(wave2Checkpoint)
        restoredSim.drainPendingCommands()

        assertEquals(GamePhase.PLAYING, restoredSim.phase)
        assertEquals(2, restoredHud.wave)
        assertEquals(BattleMap.GLACIER_OUTPOST, restoredHud.selectedMap)
        assertEquals(SiloSkin.ARCTIC_AEGIS, restoredHud.selectedSkin)
        assertEquals(DifficultyMode.OVERDRIVE, restoredHud.difficulty)
        assertEquals(mapOf(picked.id to 1), restoredHud.activeUpgrades)
        assertEquals(wave2Checkpoint.hull, restoredHud.hull, 0.01f)
        assertEquals(wave2Checkpoint.maxHull, restoredHud.maxHull, 0.01f)
        assertEquals(wave2Checkpoint.shield, restoredHud.shield, 0.01f)
        assertEquals(wave2Checkpoint.maxShield, restoredHud.maxShield, 0.01f)
        assertTrue(restoredHud.waveEnemiesRemaining > 0)
    }

    @Test
    fun `captureCheckpoint returns null on TITLE and non-null on PAUSED`() {
        val sim = GameSimulation(soundEngine)
        val emitted = mutableListOf<RunCheckpoint>()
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
                    emitted.add(checkpoint)
                }
            }
        assertNull(sim.captureCheckpoint())

        sim.startNewRun()
        sim.pauseIfPlaying()
        sim.requestCheckpoint()
        sim.drainPendingCommands()
        val pausedCheckpoint = sim.captureCheckpoint()
        assertNotNull(pausedCheckpoint)
        assertEquals(GamePhase.PAUSED, pausedCheckpoint!!.activePhase)
        assertEquals(1, emitted.size)
        assertEquals(GamePhase.PAUSED, emitted.first().activePhase)

        sim.returnToTitle()
        sim.drainPendingCommands()
        assertNull(sim.captureCheckpoint())
    }

    private fun setField(
        sim: GameSimulation,
        name: String,
        value: Any,
    ) {
        val field = GameSimulation::class.java.getDeclaredField(name)
        field.isAccessible = true
        field.set(sim, value)
    }

    private fun getFloatField(
        sim: GameSimulation,
        name: String,
    ): Float {
        val field = GameSimulation::class.java.getDeclaredField(name)
        field.isAccessible = true
        return field.getFloat(sim)
    }

    @Test
    fun `returnToTitle with preserveCheckpoint skips onRunEnded while default returnToTitle finalizes run`() {
        val sim = GameSimulation(soundEngine)
        var runEndedCalls = 0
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
                ) {
                    runEndedCalls++
                }

                override fun onCheckpointReady(checkpoint: RunCheckpoint) {
                    checkpoints.add(checkpoint)
                }
            }

        sim.setTutorialCompleted(true)
        sim.startNewRun()
        sim.drainPendingCommands()
        setField(sim, "score", 12_500)
        setField(sim, "kills", 48)
        setField(sim, "wave", 5)
        sim.pauseIfPlaying()
        sim.requestCheckpoint()
        sim.returnToTitle(preserveCheckpoint = true)
        sim.drainPendingCommands()

        assertEquals(GamePhase.TITLE, sim.phase)
        assertEquals(1, checkpoints.size)
        assertEquals(0, runEndedCalls)

        // Restore and then exit without preserving checkpoint -> finalizes once
        sim.restoreCheckpoint(checkpoints.last())
        sim.drainPendingCommands()
        sim.returnToTitle(preserveCheckpoint = false)
        sim.drainPendingCommands()

        assertEquals(1, runEndedCalls)
    }

    @Test
    fun `story chapter checkpoint captures and restores chapter, ship, combo, and overdrive timer`() {
        val sim = GameSimulation(soundEngine)
        sim.setTutorialCompleted(true)
        sim.setShip(DefenseShip.AEGIS_CRUISER)
        sim.startStoryChapter(chapterNumber = 3, playRaidIntro = false)
        sim.drainPendingCommands()

        setField(sim, "wave", 3)
        setField(sim, "score", 42_000)
        setField(sim, "kills", 130)
        setField(sim, "combo", 12)
        setField(sim, "peakCombo", 19)
        setField(sim, "comboTimer", 2.8f)
        setField(sim, "overdriveTimer", 3.75f)
        sim.pauseIfPlaying()
        sim.drainPendingCommands()

        val checkpoint = sim.captureCheckpoint()
        assertNotNull(checkpoint)
        assertEquals(3, checkpoint!!.storyChapterNumber)
        assertNull(checkpoint.dailyOperationEpochDay)
        assertEquals(DefenseShip.AEGIS_CRUISER, checkpoint.selectedShip)
        assertEquals(12, checkpoint.combo)
        assertEquals(19, checkpoint.peakCombo)
        assertEquals(2.8f, checkpoint.comboTimer, 0.001f)
        assertEquals(3.75f, checkpoint.overdriveTimer, 0.001f)

        val restoredSim = GameSimulation(soundEngine)
        var restoredHud = GameHudState()
        restoredSim.listener =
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

        restoredSim.restoreCheckpoint(checkpoint)
        restoredSim.drainPendingCommands()

        val recaptured = restoredSim.captureCheckpoint()
        assertNotNull(recaptured)
        assertEquals(StoryCampaignCatalog.chapterForNumber(3), restoredSim.activeStoryChapter)
        assertNull(restoredSim.activeDailyOperation)
        assertEquals(DefenseShip.AEGIS_CRUISER, restoredSim.selectedShip)
        assertEquals(12, recaptured!!.combo)
        assertEquals(19, recaptured.peakCombo)
        assertEquals(2.8f, getFloatField(restoredSim, "comboTimer"), 0.001f)
        assertEquals(3.75f, restoredSim.overdriveTimer, 0.001f)
        assertEquals(3, restoredHud.storyChapterNumber)
        assertEquals(DefenseShip.AEGIS_CRUISER, restoredHud.selectedShip)
    }

    @Test
    fun `daily operation checkpoint captures and restores exact daily seed, modifier, ship, and wave context`() {
        val epochDay = 20_500L
        val dailyOp = DailyOpsGenerator.toOperationConfig(DailyOpsGenerator.generateOperation(epochDay))

        val sim = GameSimulation(soundEngine)
        sim.setTutorialCompleted(true)
        sim.setShip(DefenseShip.TITAN_DREADNOUGHT)
        sim.startDailyOperation(dailyOp)
        sim.drainPendingCommands()

        setField(sim, "wave", 6)
        setField(sim, "score", 68_400)
        setField(sim, "kills", 210)
        setField(sim, "combo", 9)
        setField(sim, "peakCombo", 15)
        setField(sim, "overdriveTimer", 2.25f)
        sim.pauseIfPlaying()
        sim.drainPendingCommands()

        val checkpoint = sim.captureCheckpoint()
        assertNotNull(checkpoint)
        assertEquals(epochDay, checkpoint!!.dailyOperationEpochDay)
        assertNull(checkpoint.storyChapterNumber)
        assertEquals(DefenseShip.TITAN_DREADNOUGHT, checkpoint.selectedShip)

        val restoredSim = GameSimulation(soundEngine)
        var restoredHud = GameHudState()
        restoredSim.listener =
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

        restoredSim.restoreCheckpoint(checkpoint)
        restoredSim.drainPendingCommands()

        val recaptured = restoredSim.captureCheckpoint()
        assertNotNull(recaptured)
        assertNotNull(restoredSim.activeDailyOperation)
        assertEquals(dailyOp.epochDay, restoredSim.activeDailyOperation!!.epochDay)
        assertEquals(dailyOp.seed, restoredSim.activeDailyOperation!!.seed)
        assertEquals(dailyOp.modifier, restoredSim.activeDailyOperation!!.modifier)
        assertEquals(dailyOp.codeName, restoredSim.activeDailyOperation!!.codeName)
        assertNull(restoredSim.activeStoryChapter)
        assertEquals(DefenseShip.TITAN_DREADNOUGHT, restoredSim.selectedShip)
        assertEquals(9, recaptured!!.combo)
        assertEquals(15, recaptured.peakCombo)
        assertEquals(2.25f, restoredSim.overdriveTimer, 0.001f)
        assertEquals(dailyOp.epochDay, restoredHud.activeDailyOperation?.epochDay)
        assertEquals(DefenseShip.TITAN_DREADNOUGHT, restoredHud.selectedShip)
    }

    @Test
    fun `restoring checkpoint preserves seed, props, ship, story chapter, daily op, base, and weapon state`() {
        val hangar =
            HangarUpgradeRanks(
                hullRank = 2,
                shieldRank = 1,
                fireRateRank = 2,
                turretRank = 1,
                warheadRank = 2,
                reactorRank = 1,
            )
        val chapter = StoryCampaignCatalog.chapterForNumber(5)!!
        val customSeed = 0x5A3C19L

        val sim = GameSimulation(soundEngine)
        sim.setTutorialCompleted(true)
        sim.setShip(DefenseShip.TITAN_DREADNOUGHT)
        sim.setHangarUpgrades(hangar)
        sim.setAutoRandomizeDistrict(false)
        sim.selectMap(BattleMap.CAIRO)
        sim.setDistrictSeed(customSeed)
        sim.startStoryChapter(chapter.chapterNumber, playRaidIntro = false)
        sim.drainPendingCommands()

        // Apply in-run upgrades via draft selection so weaponController and modularBaseState scale up
        val pendingField = GameSimulation::class.java.getDeclaredField("pendingSpawns")
        pendingField.isAccessible = true
        (pendingField.get(sim) as ArrayDeque<*>).clear()
        sim.enemies.clear()
        sim.step(0.016f)

        val picked =
            UpgradeId.RAPID_AUTOLOADER.let { id ->
                com.example.data.UpgradeCatalog.all
                    .first { it.id == id }
            }
        sim.selectUpgrade(picked)
        sim.drainPendingCommands()

        val expectedProps = sim.canyonProps.map { Triple(it.x, it.y, it.z) }
        val expectedBaseState = sim.modularBaseState
        val expectedMaxAmmo = sim.weaponController.maxAmmo
        val capturedStoryCheckpoint = sim.captureCheckpoint()!!
        assertEquals(customSeed, capturedStoryCheckpoint.activeSeed)
        assertEquals(DefenseShip.TITAN_DREADNOUGHT, capturedStoryCheckpoint.selectedShip)
        assertEquals(chapter, capturedStoryCheckpoint.activeStoryChapter)
        assertNull(capturedStoryCheckpoint.activeDailyOperation)

        // Restore into a fresh simulation configured with a different map/seed/ship
        val restoredSim = GameSimulation(soundEngine)
        restoredSim.setShip(DefenseShip.VANGUARD_SILO)
        restoredSim.setHangarUpgrades(hangar)
        restoredSim.selectMap(BattleMap.NEW_YORK)
        restoredSim.setDistrictSeed(0x111111L)
        restoredSim.drainPendingCommands()

        restoredSim.restoreCheckpoint(capturedStoryCheckpoint)
        restoredSim.drainPendingCommands()

        assertEquals(customSeed, restoredSim.activeSeed)
        assertEquals(customSeed, TerrainHeightfield.activeSeed)
        assertEquals(BattleMap.CAIRO, restoredSim.selectedMap)
        assertEquals(BattleMap.CAIRO, TerrainHeightfield.activeMap)
        assertEquals(expectedProps, restoredSim.canyonProps.map { Triple(it.x, it.y, it.z) })
        assertEquals(DefenseShip.TITAN_DREADNOUGHT, restoredSim.selectedShip)
        assertEquals(chapter, restoredSim.activeStoryChapter)
        assertNull(restoredSim.activeDailyOperation)
        assertEquals(expectedBaseState.armorPlateTier, restoredSim.modularBaseState.armorPlateTier)
        assertEquals(expectedBaseState.turretPodTier, restoredSim.modularBaseState.turretPodTier)
        assertEquals(expectedBaseState.missilePodTier, restoredSim.modularBaseState.missilePodTier)
        assertEquals(expectedBaseState.shieldEmitterTier, restoredSim.modularBaseState.shieldEmitterTier)
        assertEquals(expectedBaseState.reactorCoreTier, restoredSim.modularBaseState.reactorCoreTier)
        assertEquals(expectedMaxAmmo, restoredSim.weaponController.maxAmmo)
        assertEquals(expectedMaxAmmo, restoredSim.weaponController.ammo)

        // Also verify Daily Operation checkpoint capture and restore
        val dailyOp = DailyOpsGenerator.toOperationConfig(DailyOpsGenerator.generateOperation(20_555L))
        val dailySim = GameSimulation(soundEngine)
        dailySim.setShip(DefenseShip.VALKYRIE_GUNSHIP)
        dailySim.setHangarUpgrades(hangar)
        dailySim.startDailyOperation(dailyOp)
        dailySim.drainPendingCommands()
        val dailyCheckpoint = dailySim.captureCheckpoint()!!
        assertEquals(dailyOp.seed, dailyCheckpoint.activeSeed)
        assertEquals(DefenseShip.VALKYRIE_GUNSHIP, dailyCheckpoint.selectedShip)
        assertEquals(dailyOp, dailyCheckpoint.activeDailyOperation)

        val restoredDailySim = GameSimulation(soundEngine)
        restoredDailySim.restoreCheckpoint(dailyCheckpoint)
        restoredDailySim.drainPendingCommands()
        assertEquals(dailyOp.seed, restoredDailySim.activeSeed)
        assertEquals(dailyOp.seed, TerrainHeightfield.activeSeed)
        assertEquals(DefenseShip.VALKYRIE_GUNSHIP, restoredDailySim.selectedShip)
        assertEquals(dailyOp, restoredDailySim.activeDailyOperation)
    }
}

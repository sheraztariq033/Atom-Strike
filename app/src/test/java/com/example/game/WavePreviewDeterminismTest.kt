package com.example.game

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.audio.ProceduralSoundEngine
import com.example.data.BattleMap
import com.example.data.DailyOpsGenerator
import com.example.data.DifficultyMode
import com.example.data.EnemyArchetype
import com.example.data.SettlementCatalog
import com.example.data.SiloSkin
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WavePreviewDeterminismTest {
    private lateinit var soundEngine: ProceduralSoundEngine
    private lateinit var sim: GameSimulation
    private var lastHud: GameHudState = GameHudState()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        soundEngine =
            ProceduralSoundEngine(context).apply {
                sfxEnabled = false
                hapticsEnabled = false
            }
        sim =
            GameSimulation(soundEngine).apply {
                listener =
                    object : SimulationListener {
                        override fun onHudSnapshot(state: GameHudState) {
                            lastHud = state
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
            }
    }

    @After
    fun tearDown() {
        sim.listener = null
        soundEngine.release()
    }

    @Test
    fun buildWaveSpawnPlan_matchesBeginWaveExactly_acrossWaves1To20_standardRun() {
        sim.startNewRun(playRaidIntro = false)
        sim.drainPendingCommands()

        val expectedSectorBoss = SettlementCatalog.specFor(lastHud.selectedMap).overlordArchetype
        for (waveNum in 1..20) {
            val expectedPlan = sim.buildWaveSpawnPlan(waveNum)
            sim.startWaveForTest(waveNum)
            val actualPending = sim.pendingSpawnsForTest()

            assertEquals(
                "Wave $waveNum planned spawns must match beginWave exactly",
                expectedPlan,
                actualPending,
            )

            if (waveNum % 5 == 0) {
                assertTrue(
                    "Wave $waveNum must contain sector boss ${expectedSectorBoss.label}",
                    actualPending.any { it.isBoss && it.archetype == expectedSectorBoss },
                )
            } else {
                assertFalse(
                    "Non-boss Wave $waveNum must not contain boss entry",
                    actualPending.any { it.isBoss },
                )
            }

            // Verify HUD preview for next wave matches next wave's exact spawn plan
            val nextWave = waveNum + 1
            val preview = lastHud.nextWavePreview
            assertNotNull("Expected nextWavePreview on Wave $waveNum", preview)
            val nextPlan = sim.buildWaveSpawnPlan(nextWave)
            assertEquals(nextWave, preview!!.waveNumber)
            assertEquals(nextPlan.size, preview.totalEnemyCount)
            assertEquals(
                nextPlan.groupingBy { it.archetype }.eachCount(),
                preview.enemyCounts.associate { it.archetype to it.count },
            )
            assertEquals(nextWave % 5 == 0, preview.isBossWave)
            assertEquals(
                if (nextWave % 5 == 0) expectedSectorBoss.label else null,
                preview.bossName,
            )
            assertEquals(nextPlan.any { it.archetype.isAerial }, preview.hasAerial)
            assertEquals(nextPlan.any { it.archetype.armorRating >= 4 }, preview.hasArmored)
        }
    }

    @Test
    fun buildWaveSpawnPlan_matchesBeginWaveExactly_acrossWaves1To20_withDailyOperationModifiers() {
        val dailyOp = DailyOpsGenerator.toOperationConfig(DailyOpsGenerator.generateOperation(20_555L))
        sim.startDailyOperation(dailyOp)
        sim.drainPendingCommands()

        for (waveNum in 1..20) {
            val expectedPlan = sim.buildWaveSpawnPlan(waveNum)
            sim.startWaveForTest(waveNum)
            val actualPending = sim.pendingSpawnsForTest()

            assertEquals(
                "Daily Op Wave $waveNum planned spawns must match beginWave exactly",
                expectedPlan,
                actualPending,
            )
        }
    }

    @Test
    fun upgradeDraftOnWave4_exposesBossWave5PreviewAndExactSpawnParityOnSkip() {
        sim.startNewRun(playRaidIntro = false)
        sim.drainPendingCommands()

        sim.startWaveForTest(4)
        sim.openUpgradeDraft()

        val expectedSectorBoss = SettlementCatalog.specFor(lastHud.selectedMap).overlordArchetype
        assertEquals(GamePhase.UPGRADE_DRAFT, lastHud.phase)
        val preview = lastHud.nextWavePreview
        assertNotNull(preview)
        assertEquals(5, preview!!.waveNumber)
        assertTrue(preview.isBossWave)
        assertEquals(expectedSectorBoss.label, preview.bossName)
        assertTrue(preview.enemyCounts.first().archetype == expectedSectorBoss)

        val expectedWave5Plan = sim.buildWaveSpawnPlan(5)
        sim.skipUpgradeDraft()
        sim.drainPendingCommands()

        assertEquals(5, lastHud.wave)
        assertEquals(expectedWave5Plan, sim.pendingSpawnsForTest())
    }
}

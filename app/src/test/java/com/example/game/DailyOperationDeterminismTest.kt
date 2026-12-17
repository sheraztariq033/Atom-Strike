package com.example.game

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.audio.ProceduralSoundEngine
import com.example.data.BattleMap
import com.example.data.DailyOpsGenerator
import com.example.data.DifficultyMode
import com.example.data.SiloSkin
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DailyOperationDeterminismTest {
    private lateinit var soundA: ProceduralSoundEngine
    private lateinit var soundB: ProceduralSoundEngine
    private lateinit var simA: GameSimulation
    private lateinit var simB: GameSimulation
    private var hudA: GameHudState = GameHudState()
    private var hudB: GameHudState = GameHudState()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        soundA =
            ProceduralSoundEngine(context).apply {
                sfxEnabled = false
                hapticsEnabled = false
            }
        soundB =
            ProceduralSoundEngine(context).apply {
                sfxEnabled = false
                hapticsEnabled = false
            }
        simA =
            GameSimulation(soundA).apply {
                listener =
                    object : SimulationListener {
                        override fun onHudSnapshot(state: GameHudState) {
                            hudA = state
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
        simB =
            GameSimulation(soundB).apply {
                listener =
                    object : SimulationListener {
                        override fun onHudSnapshot(state: GameHudState) {
                            hudB = state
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
        simA.listener = null
        simB.listener = null
        soundA.release()
        soundB.release()
    }

    @Test
    fun sameUtcDailyOperationSeed_producesIdenticalSpawnsDepotsAndDraftChoices() {
        val opConfig = DailyOpsGenerator.toOperationConfig(DailyOpsGenerator.generateOperation(20_555L))

        simA.startDailyOperation(opConfig)
        simB.startDailyOperation(opConfig)
        simA.drainPendingCommands()
        simB.drainPendingCommands()

        assertNotNull(hudA.activeDailyOperation)
        assertEquals(opConfig, hudA.activeDailyOperation)
        assertEquals(opConfig, hudB.activeDailyOperation)
        assertEquals(opConfig.map, hudA.selectedMap)
        assertEquals(opConfig.difficulty, hudA.difficulty)

        // Fuel depots spawned at wave 1 must be byte-for-byte identical
        assertEquals(simA.fuelDepots.size, simB.fuelDepots.size)
        simA.fuelDepots.zip(simB.fuelDepots).forEach { (a, b) ->
            assertEquals(a.x, b.x, 0.0001f)
            assertEquals(a.z, b.z, 0.0001f)
        }

        // Step 120 frames (~2 seconds) so multiple enemies spawn and move
        repeat(120) {
            simA.step(1f / 60f)
            simB.step(1f / 60f)
        }

        assertTrue("Expected enemies to spawn during seeded Daily Op", simA.enemies.isNotEmpty())
        assertEquals(simA.enemies.size, simB.enemies.size)
        simA.enemies.zip(simB.enemies).forEach { (a, b) ->
            assertEquals(a.archetype, b.archetype)
            assertEquals(a.x, b.x, 0.0001f)
            assertEquals(a.z, b.z, 0.0001f)
            assertEquals(a.maxHp, b.maxHp, 0.0001f)
            assertEquals(a.hp, b.hp, 0.0001f)
        }

        // Open upgrade draft on both simulations and verify identical choices
        simA.openUpgradeDraft()
        simB.openUpgradeDraft()

        assertEquals(GamePhase.UPGRADE_DRAFT, hudA.phase)
        assertEquals(GamePhase.UPGRADE_DRAFT, hudB.phase)
        assertEquals(
            hudA.upgradeChoices.map { it.id },
            hudB.upgradeChoices.map { it.id },
        )

        // Reroll draft must also be deterministic
        simA.rerollUpgradeDraft()
        simB.rerollUpgradeDraft()
        simA.drainPendingCommands()
        simB.drainPendingCommands()
        assertEquals(
            hudA.upgradeChoices.map { it.id },
            hudB.upgradeChoices.map { it.id },
        )
    }

    @Test
    fun cityDailyOperation_startedTwiceWithAutoRandomizeEnabled_keepsIdenticalSeedTerrainAndProps() {
        // Find a deterministic UTC epochDay whose generated Daily Operation targets a city map
        val cityEpochDay =
            (20_500L..20_600L).first { day ->
                val op = DailyOpsGenerator.toOperationConfig(DailyOpsGenerator.generateOperation(day))
                op.map.isCity
            }
        val opConfig = DailyOpsGenerator.toOperationConfig(DailyOpsGenerator.generateOperation(cityEpochDay))
        assertTrue("Expected city map for Daily Op", opConfig.map.isCity)

        simA.setAutoRandomizeDistrict(true)
        simB.setAutoRandomizeDistrict(true)
        simA.setDistrictSeed(0x111111L)
        simB.setDistrictSeed(0x222222L)
        simA.drainPendingCommands()
        simB.drainPendingCommands()

        simA.startDailyOperation(opConfig)
        simA.drainPendingCommands()
        val seed1 = simA.activeSeed
        val terrainSeed1 = TerrainHeightfield.activeSeed
        val props1 = simA.canyonProps.map { Triple(it.x, it.y, it.z) }
        val heights1 = sampleTerrainGrid(opConfig.map, seed1)

        // Start a second attempt on the same simulation AND on a second simulation with autoRandomizeDistrict = true
        simA.startDailyOperation(opConfig)
        simA.drainPendingCommands()
        simB.startDailyOperation(opConfig)
        simB.drainPendingCommands()

        assertEquals(opConfig.seed, seed1)
        assertEquals(opConfig.seed, terrainSeed1)
        assertEquals(opConfig.seed, simA.activeSeed)
        assertEquals(opConfig.seed, simB.activeSeed)
        assertEquals(props1, simA.canyonProps.map { Triple(it.x, it.y, it.z) })
        assertEquals(props1, simB.canyonProps.map { Triple(it.x, it.y, it.z) })
        assertEquals(heights1, sampleTerrainGrid(opConfig.map, simA.activeSeed))
        assertEquals(heights1, sampleTerrainGrid(opConfig.map, simB.activeSeed))
    }

    private fun sampleTerrainGrid(
        map: BattleMap,
        seed: Long,
    ): List<Float> {
        val out = mutableListOf<Float>()
        for (x in floatArrayOf(-34f, -26f, -15f, 0f, 15f, 26f, 34f)) {
            for (z in floatArrayOf(-50f, -32f, -18f, -4f)) {
                out.add(TerrainHeightfield.getHeight(x, z, map, seed))
            }
        }
        return out
    }
}

package com.example.game

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.audio.ProceduralSoundEngine
import com.example.data.BattleMap
import com.example.data.DifficultyMode
import com.example.data.EnemyArchetype
import com.example.data.SiloSkin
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GameSimulationFastForwardTest {
    private lateinit var soundEngine: ProceduralSoundEngine
    private lateinit var simulation: GameSimulation
    private var latestHud: GameHudState = GameHudState()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        soundEngine =
            ProceduralSoundEngine(context).apply {
                sfxEnabled = false
                hapticsEnabled = false
            }
        simulation = GameSimulation(soundEngine)
        simulation.listener =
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
            }
        simulation.setTutorialCompleted(true)
        simulation.selectMap(BattleMap.TOKYO)
        simulation.drainPendingCommands()
    }

    @After
    fun tearDown() {
        simulation.listener = null
        soundEngine.release()
    }

    private fun startActiveWave() {
        simulation.startNewRun()
        simulation.drainPendingCommands()
        if (simulation.phase == GamePhase.RAID_INTRO) {
            simulation.skipRaidIntro()
            simulation.drainPendingCommands()
        }
        assertEquals(GamePhase.PLAYING, simulation.phase)
    }

    @Test
    fun setFastForwardCommandUpdatesHudSpeedMultiplier() {
        startActiveWave()
        assertEquals(1.0f, latestHud.combatSpeedMultiplier, 0.0001f)
        assertFalse(simulation.fastForwardEnabled)

        simulation.setFastForward(true)
        simulation.drainPendingCommands()
        assertTrue(simulation.fastForwardEnabled)
        assertEquals(2.0f, latestHud.combatSpeedMultiplier, 0.0001f)

        simulation.setFastForward(false)
        simulation.drainPendingCommands()
        assertFalse(simulation.fastForwardEnabled)
        assertEquals(1.0f, latestHud.combatSpeedMultiplier, 0.0001f)
    }

    @Test
    fun fastForwardRunsTwoBoundedSubstepsAndDoublesWaveSpawnsAndProjectileFlight() {
        // Baseline 1x simulation
        val sim1x = GameSimulation(soundEngine)
        sim1x.setTutorialCompleted(true)
        sim1x.selectMap(BattleMap.TOKYO)
        sim1x.startNewRun()
        sim1x.drainPendingCommands()
        if (sim1x.phase == GamePhase.RAID_INTRO) {
            sim1x.skipRaidIntro()
            sim1x.drainPendingCommands()
        }
        sim1x.setFastForward(false)
        sim1x.drainPendingCommands()

        // 2x simulation
        startActiveWave()
        simulation.setFastForward(true)
        simulation.drainPendingCommands()

        val startTime1x = sim1x.worldTime
        val startTime2x = simulation.worldTime

        // Step with a large rawDt (0.20f) so clamped = 0.05f; 2x must run 2 x 0.05f = 0.10f
        sim1x.step(0.20f)
        simulation.step(0.20f)

        assertEquals(0.05f, sim1x.worldTime - startTime1x, 0.0005f)
        assertEquals(0.10f, simulation.worldTime - startTime2x, 0.0005f)

        // Advance 50 frames (0.04f each = 2.0s at 1x vs 4.0s at 2x) and verify 2x spawns more enemies
        repeat(50) {
            sim1x.step(0.04f)
            simulation.step(0.04f)
        }
        assertTrue(
            "2x mode should spawn enemies faster than 1x (1x=${sim1x.enemies.size}, 2x=${simulation.enemies.size})",
            simulation.enemies.size > sim1x.enemies.size,
        )

        // Verify projectile flight advances at double rate at 2x
        val standardArchetype = EnemyArchetype.entries.first { !it.isBoss && !it.isAerial }
        sim1x.enemies.clear()
        simulation.enemies.clear()
        val target1x =
            EnemyUnit(
                id = 5001,
                archetype = standardArchetype,
                x = 0f,
                y = 0f,
                z = -38f,
                hp = 5000f,
                maxHp = 5000f,
            )
        val target2x =
            EnemyUnit(
                id = 5002,
                archetype = standardArchetype,
                x = 0f,
                y = 0f,
                z = -38f,
                hp = 5000f,
                maxHp = 5000f,
            )
        sim1x.enemies.add(target1x)
        simulation.enemies.add(target2x)

        sim1x.missiles.clear()
        simulation.missiles.clear()
        sim1x.fireAtCurrentAim()
        sim1x.drainPendingCommands()
        simulation.fireAtCurrentAim()
        simulation.drainPendingCommands()

        // Ensure missiles are launched
        if (sim1x.missiles.isEmpty()) {
            sim1x.onBattlefieldTouchDown(0f, 0f, -20f)
            sim1x.drainPendingCommands()
        }
        if (simulation.missiles.isEmpty()) {
            simulation.onBattlefieldTouchDown(0f, 0f, -20f)
            simulation.drainPendingCommands()
        }
        assertTrue("1x simulation should have active missile", sim1x.missiles.isNotEmpty())
        assertTrue("2x simulation should have active missile", simulation.missiles.isNotEmpty())

        val m1 = sim1x.missiles.first()
        val m2 = simulation.missiles.first()
        val t1Before = m1.elapsed
        val t2Before = m2.elapsed

        sim1x.step(0.03f)
        simulation.step(0.03f)

        val d1 = m1.elapsed - t1Before
        val d2 = m2.elapsed - t2Before
        assertEquals(0.03f, d1, 0.0005f)
        assertEquals(0.06f, d2, 0.0005f)
    }

    @Test
    fun slowMoTimerTakesPrecedenceOverFastForwardAndResumes2xAfterExpiry() {
        startActiveWave()
        simulation.setFastForward(true)
        simulation.drainPendingCommands()

        simulation.setSlowMoTimerForTest(0.10f)
        val t0 = simulation.worldTime

        // First 0.05f frame: slowMo active -> worldTime advances by 0.05f * 0.30f = 0.015f
        simulation.step(0.05f)
        assertEquals(0.015f, simulation.worldTime - t0, 0.0005f)
        assertEquals(0.05f, simulation.getSlowMoTimerForTest(), 0.0005f)

        // Second 0.05f frame: slowMo still active -> advances another 0.015f, timer hits 0
        simulation.step(0.05f)
        assertEquals(0.030f, simulation.worldTime - t0, 0.0005f)
        assertEquals(0f, simulation.getSlowMoTimerForTest(), 0.0005f)

        // Third 0.05f frame: slowMo ended -> automatically resumes 2x (0.10f)
        val tBeforeResume = simulation.worldTime
        simulation.step(0.05f)
        assertEquals(0.10f, simulation.worldTime - tBeforeResume, 0.0005f)
    }

    @Test
    fun nonCombatPhasesStayAt1xEvenWhenFastForwardEnabled() {
        // TITLE phase
        assertEquals(GamePhase.TITLE, simulation.phase)
        simulation.setFastForward(true)
        simulation.drainPendingCommands()
        assertTrue(simulation.fastForwardEnabled)

        val titleStart = simulation.worldTime
        simulation.step(0.05f)
        assertEquals(0.05f, simulation.worldTime - titleStart, 0.0005f)

        // RAID_INTRO phase
        simulation.startNewRun()
        simulation.drainPendingCommands()
        if (simulation.phase == GamePhase.RAID_INTRO) {
            val raidStart = simulation.worldTime
            simulation.step(0.05f)
            assertEquals(0.05f, simulation.worldTime - raidStart, 0.0005f)
        }
    }

    @Test
    fun comboTimerScalesWith2xWhileWaveBannerStaysOnWallClock() {
        startActiveWave()
        simulation.setFastForward(true)
        simulation.drainPendingCommands()

        // Keep wave alive with an anchor enemy
        val standardArchetype = EnemyArchetype.entries.first { !it.isBoss && !it.isAerial }
        simulation.enemies.add(
            EnemyUnit(
                id = 9001,
                archetype = standardArchetype,
                x = 0f,
                y = 0f,
                z = -45f,
                hp = 99_999f,
                maxHp = 99_999f,
            ),
        )

        val comboField = GameSimulation::class.java.getDeclaredField("combo").apply { isAccessible = true }
        val comboTimerField = GameSimulation::class.java.getDeclaredField("comboTimer").apply { isAccessible = true }
        val bannerTextField = GameSimulation::class.java.getDeclaredField("waveBannerText").apply { isAccessible = true }
        val bannerTimerField = GameSimulation::class.java.getDeclaredField("waveBannerTimer").apply { isAccessible = true }

        comboField.setInt(simulation, 5)
        comboTimerField.setFloat(simulation, 0.20f)
        bannerTextField.set(simulation, "WAVE 1")
        bannerTimerField.setFloat(simulation, 0.20f)

        // Advance 3 frames of 0.04f wall-clock (= 0.12s wall-clock, 0.24s simulation time at 2x)
        repeat(3) { simulation.step(0.04f) }

        // Combo timer (0.20s sim time) should have expired at 0.24s sim time
        assertEquals(0, comboField.getInt(simulation))
        // Wave banner timer (0.20s wall-clock) should STILL be visible at 0.12s wall-clock
        assertNotNull(bannerTextField.get(simulation))

        // Advance 3 more frames of 0.04f (= 0.24s wall-clock) -> wave banner now clears
        repeat(3) { simulation.step(0.04f) }
        assertNull(bannerTextField.get(simulation))
    }
}

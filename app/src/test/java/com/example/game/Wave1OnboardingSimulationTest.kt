package com.example.game

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.audio.ProceduralSoundEngine
import com.example.data.BattleMap
import com.example.data.DifficultyMode
import com.example.data.EnemyArchetype
import com.example.data.SiloSkin
import com.example.data.SuperweaponType
import com.example.data.WarheadMode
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
@Config(sdk = [34])
class Wave1OnboardingSimulationTest {
    private lateinit var soundEngine: ProceduralSoundEngine
    private lateinit var simulation: GameSimulation
    private var latestHud: GameHudState = GameHudState()
    private var onboardingCompletedCallbacks = 0

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        soundEngine =
            ProceduralSoundEngine(context).apply {
                sfxEnabled = false
                hapticsEnabled = false
            }
        simulation =
            GameSimulation(soundEngine).apply {
                screenProjector = { _, _, _, out ->
                    out[0] = 0.5f
                    out[1] = 0.5f
                    true
                }
                listener =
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

                        override fun onOnboardingCompleted() {
                            onboardingCompletedCallbacks += 1
                        }
                    }
            }
    }

    @After
    fun tearDown() {
        soundEngine.release()
    }

    @Test
    fun freshInstallWalksThroughAllFourOnboardingStepsAndCompletes() {
        simulation.setTutorialCompleted(false)
        simulation.startNewRun()
        simulation.drainPendingCommands()

        // Step 1: DRAG_FIRE
        assertEquals(OnboardingStep.DRAG_FIRE, simulation.onboardingStep)
        assertEquals(1, latestHud.onboarding?.step?.stepNumber)
        assertEquals(WarheadMode.THERMOBARIC, latestHud.onboarding?.highlightedWarhead)

        // Hold & drag to trigger continuous drag salvo
        simulation.onBattlefieldTouchDown(-12f, 0f, -34f)
        simulation.onBattlefieldTouchMove(-9f, 0f, -34f)
        simulation.drainPendingCommands()
        repeat(20) { simulation.step(0.04f) }
        simulation.onBattlefieldTouchUp()
        simulation.drainPendingCommands()

        // Step 2: CRYO_SHATTER
        assertEquals(OnboardingStep.CRYO_SHATTER, simulation.onboardingStep)
        assertEquals(WarheadMode.CRYO_SHATTER, latestHud.onboarding?.highlightedWarhead)

        // Let in-flight Step 1 HE missiles clear, then fire CRYO at the Ironclad walker
        repeat(35) { simulation.step(0.04f) }
        val target = simulation.enemies.first { it.archetype == EnemyArchetype.IRONCLAD }
        simulation.fuelDepots.removeAll { depot ->
            val dx = depot.x - target.x
            val dz = depot.z - target.z
            dx * dx + dz * dz < 100f
        }
        simulation.selectWarheadMode(WarheadMode.CRYO_SHATTER)
        simulation.onBattlefieldTouchDown(target.x, target.y, target.z)
        simulation.onBattlefieldTouchUp()
        simulation.drainPendingCommands()
        repeat(35) { simulation.step(0.04f) }

        // Target should be frozen and HUD should switch highlight to RAIL + world callout
        val frozen = simulation.enemies.firstOrNull { it.freezeTimer > 0f }
        assertNotNull("Expected an enemy to be frozen by Cryo warhead", frozen)
        simulation.emitHudNow()
        assertEquals(WarheadMode.RAIL_LANCE, latestHud.onboarding?.highlightedWarhead)
        assertEquals("FROZEN • FIRE RAIL", latestHud.onboarding?.worldCallout?.label)

        // Switch to RAIL and shatter the frozen target
        simulation.selectWarheadMode(WarheadMode.RAIL_LANCE)
        simulation.onBattlefieldTouchDown(frozen!!.x, frozen.y, frozen.z)
        simulation.onBattlefieldTouchUp()
        simulation.drainPendingCommands()
        repeat(30) { simulation.step(0.04f) }

        // Step 3: FUEL_DEPOT
        assertEquals(OnboardingStep.FUEL_DEPOT, simulation.onboardingStep)
        assertTrue("Expected at least one active FuelDepot in Step 3", simulation.fuelDepots.isNotEmpty())
        simulation.emitHudNow()
        assertEquals(true, latestHud.onboarding?.worldCallout?.isPulsingRing)

        // Detonate a fuel depot
        val depot = simulation.fuelDepots.first()
        simulation.selectWarheadMode(WarheadMode.THERMOBARIC)
        simulation.drainPendingCommands()
        repeat(15) { simulation.step(0.04f) }
        simulation.onBattlefieldTouchDown(depot.x, depot.y, depot.z)
        simulation.onBattlefieldTouchUp()
        simulation.drainPendingCommands()
        repeat(45) { simulation.step(0.04f) }

        // Step 4: SUPERWEAPON (EMP charged to 100%)
        assertEquals(OnboardingStep.SUPERWEAPON, simulation.onboardingStep)
        assertEquals(SuperweaponType.EMP_PULSE, latestHud.onboarding?.highlightedSuperweapon)
        assertEquals(1.0f, latestHud.empCharge, 0.001f)

        // Activate EMP superweapon -> completes onboarding
        simulation.activateSuperweapon(SuperweaponType.EMP_PULSE)
        simulation.drainPendingCommands()
        assertNull(simulation.onboardingStep)
        assertNull(latestHud.onboarding)
        assertTrue(simulation.tutorialCompleted)
        assertEquals(1, onboardingCompletedCallbacks)
    }

    @Test
    fun shatterTransitionToFuelDepotDoesNotAutoDetonateSpawnedDepot() {
        simulation.setTutorialCompleted(false)
        simulation.startNewRun()
        simulation.drainPendingCommands()

        // Advance from Step 1 (DRAG_FIRE) to Step 2 (CRYO_SHATTER)
        simulation.onBattlefieldTouchDown(-12f, 0f, -34f)
        simulation.onBattlefieldTouchMove(-9f, 0f, -34f)
        simulation.drainPendingCommands()
        repeat(20) { simulation.step(0.04f) }
        simulation.onBattlefieldTouchUp()
        simulation.drainPendingCommands()
        assertEquals(OnboardingStep.CRYO_SHATTER, simulation.onboardingStep)

        // Let in-flight Step 1 HE missiles clear, clear all fuel depots so advanceOnboardingTo(FUEL_DEPOT)
        // spawns the fallback depot at (4.5, -13.5), and place a frozen Ironclad right beside that spawn spot.
        repeat(35) { simulation.step(0.04f) }
        simulation.fuelDepots.clear()
        val ironclad = simulation.enemies.first { it.archetype == EnemyArchetype.IRONCLAD }
        ironclad.x = 3.5f
        ironclad.z = -15.0f
        ironclad.y = TerrainHeightfield.getHeight(ironclad.x, ironclad.z)
        ironclad.freezeTimer = 5.0f

        simulation.selectWarheadMode(WarheadMode.RAIL_LANCE)
        simulation.onBattlefieldTouchDown(ironclad.x, ironclad.y, ironclad.z)
        simulation.onBattlefieldTouchUp()
        simulation.drainPendingCommands()
        repeat(30) { simulation.step(0.04f) }

        assertEquals(OnboardingStep.FUEL_DEPOT, simulation.onboardingStep)
        assertTrue("Expected newly spawned onboarding FuelDepot to remain intact", simulation.fuelDepots.isNotEmpty())
    }

    @Test
    fun skipOnboardingDismissesImmediatelyAndPersistsCompletion() {
        simulation.setTutorialCompleted(false)
        simulation.startNewRun()
        simulation.drainPendingCommands()
        assertEquals(OnboardingStep.DRAG_FIRE, simulation.onboardingStep)

        simulation.skipOnboarding()
        simulation.drainPendingCommands()

        assertNull(simulation.onboardingStep)
        assertNull(latestHud.onboarding)
        assertTrue(simulation.tutorialCompleted)
        assertEquals(1, onboardingCompletedCallbacks)
    }

    @Test
    fun returningPlayerStartsWave1WithoutOnboardingAndCanReplayTraining() {
        simulation.setTutorialCompleted(true)
        simulation.startNewRun()
        simulation.drainPendingCommands()

        assertNull(simulation.onboardingStep)
        assertNull(latestHud.onboarding)

        // Replay training explicitly forces onboarding back on
        simulation.startNewRun(forceOnboarding = true)
        simulation.drainPendingCommands()
        assertEquals(OnboardingStep.DRAG_FIRE, simulation.onboardingStep)
        assertEquals(1, latestHud.onboarding?.step?.stepNumber)
    }

    @Test
    fun siloHullClampedAt50PercentDuringOnboardingAndRestoredAfterSkip() {
        simulation.setTutorialCompleted(false)
        simulation.startNewRun()
        simulation.drainPendingCommands()

        // Spawn heavy enemy shots directly onto the silo while onboarding is active
        repeat(15) {
            simulation.enemyShots.add(
                EnemyShot(
                    x = TerrainHeightfield.SILO_X,
                    y = 2f,
                    z = TerrainHeightfield.SILO_Z,
                    targetX = TerrainHeightfield.SILO_X,
                    targetY = 1.5f,
                    targetZ = TerrainHeightfield.SILO_Z,
                    startX = 0f,
                    startY = 2f,
                    startZ = -10f,
                    duration = 0.02f,
                    damage = 40f,
                    isLaserBolt = true,
                ),
            )
        }
        repeat(5) { simulation.step(0.03f) }
        simulation.emitHudNow()

        assertEquals(GamePhase.PLAYING, simulation.phase)
        assertTrue(
            "Hull should be clamped >= 50% during onboarding, was ${latestHud.hull}/${latestHud.maxHull}",
            latestHud.hull >= latestHud.maxHull * 0.5f - 0.01f,
        )

        // After skipping onboarding, lethal damage triggers GAME_OVER normally
        simulation.skipOnboarding()
        simulation.drainPendingCommands()
        repeat(10) {
            simulation.enemyShots.add(
                EnemyShot(
                    x = TerrainHeightfield.SILO_X,
                    y = 2f,
                    z = TerrainHeightfield.SILO_Z,
                    targetX = TerrainHeightfield.SILO_X,
                    targetY = 1.5f,
                    targetZ = TerrainHeightfield.SILO_Z,
                    startX = 0f,
                    startY = 2f,
                    startZ = -10f,
                    duration = 0.02f,
                    damage = 50f,
                    isLaserBolt = true,
                ),
            )
        }
        repeat(5) { simulation.step(0.03f) }
        assertEquals(GamePhase.GAME_OVER, simulation.phase)
    }

    @Test
    fun step1PromptMatchesJoystickAndBattlefieldControls() {
        simulation.setTutorialCompleted(false)
        simulation.startNewRun()
        simulation.drainPendingCommands()

        assertEquals(OnboardingStep.DRAG_FIRE, simulation.onboardingStep)
        assertEquals(
            "USE JOYSTICK OR DRAG BATTLEFIELD TO FIRE HE SALVOS",
            latestHud.onboarding?.promptText,
        )
    }

    @Test
    fun joystickAutoFireAdvancesDragFireToCryoShatter() {
        simulation.setTutorialCompleted(false)
        simulation.startNewRun()
        simulation.drainPendingCommands()
        assertEquals(OnboardingStep.DRAG_FIRE, simulation.onboardingStep)

        simulation.setJoystickAim(0.8f, -0.4f, firing = true)
        simulation.drainPendingCommands()
        assertEquals(OnboardingStep.DRAG_FIRE, simulation.onboardingStep)

        // Advance past fire cooldown so joystick auto-fire launches the second salvo
        repeat(20) { simulation.step(0.04f) }
        simulation.setJoystickAim(0f, 0f, firing = false)
        simulation.drainPendingCommands()

        assertEquals(OnboardingStep.CRYO_SHATTER, simulation.onboardingStep)
        assertEquals(WarheadMode.CRYO_SHATTER, latestHud.onboarding?.highlightedWarhead)
    }

    @Test
    fun fireButtonTapsAdvanceDragFireAndIgnoreBlockedCooldownShots() {
        simulation.setTutorialCompleted(false)
        simulation.startNewRun()
        simulation.drainPendingCommands()
        assertEquals(OnboardingStep.DRAG_FIRE, simulation.onboardingStep)

        // First FIRE tap launches salvo #1
        simulation.fireAtCurrentAim()
        simulation.drainPendingCommands()
        assertEquals(OnboardingStep.DRAG_FIRE, simulation.onboardingStep)

        // Immediate second tap during cooldown is blocked and must not advance Step 1
        simulation.fireAtCurrentAim()
        simulation.drainPendingCommands()
        assertEquals(OnboardingStep.DRAG_FIRE, simulation.onboardingStep)

        // Wait for fire cooldown to expire, then second launched salvo advances Step 1
        repeat(15) { simulation.step(0.04f) }
        simulation.fireAtCurrentAim()
        simulation.drainPendingCommands()

        assertEquals(OnboardingStep.CRYO_SHATTER, simulation.onboardingStep)
        assertEquals(WarheadMode.CRYO_SHATTER, latestHud.onboarding?.highlightedWarhead)
    }

    @Test
    fun battlefieldTapsAdvanceDragFireToCryoShatter() {
        simulation.setTutorialCompleted(false)
        simulation.startNewRun()
        simulation.drainPendingCommands()
        assertEquals(OnboardingStep.DRAG_FIRE, simulation.onboardingStep)

        // First tap-and-release
        simulation.onBattlefieldTouchDown(-8f, 0f, -24f)
        simulation.onBattlefieldTouchUp()
        simulation.drainPendingCommands()
        assertEquals(OnboardingStep.DRAG_FIRE, simulation.onboardingStep)

        // Wait for fire cooldown, then second tap-and-release advances Step 1
        repeat(15) { simulation.step(0.04f) }
        simulation.onBattlefieldTouchDown(8f, 0f, -24f)
        simulation.onBattlefieldTouchUp()
        simulation.drainPendingCommands()

        assertEquals(OnboardingStep.CRYO_SHATTER, simulation.onboardingStep)
        assertEquals(WarheadMode.CRYO_SHATTER, latestHud.onboarding?.highlightedWarhead)
    }

    @Test
    fun lateTutorialCompletedSyncDismissesNonForcedOnboardingWithoutCallback() {
        // Simulate starting a run before Room profile load finishes (tutorialCompleted defaults to false)
        simulation.startNewRun()
        simulation.drainPendingCommands()
        assertEquals(OnboardingStep.DRAG_FIRE, simulation.onboardingStep)
        assertNotNull(latestHud.onboarding)

        // Late Room profile sync arrives with tutorialCompleted = true
        simulation.setTutorialCompleted(true)
        simulation.drainPendingCommands()

        assertNull(simulation.onboardingStep)
        assertNull(latestHud.onboarding)
        assertTrue(simulation.tutorialCompleted)
        assertEquals(0, onboardingCompletedCallbacks)
    }

    @Test
    fun lateTutorialCompletedSyncPreservesForcedOnboarding() {
        simulation.startNewRun(forceOnboarding = true)
        simulation.drainPendingCommands()
        assertEquals(OnboardingStep.DRAG_FIRE, simulation.onboardingStep)
        assertNotNull(latestHud.onboarding)

        // Late sync must not dismiss an explicitly forced Replay Training session
        simulation.setTutorialCompleted(true)
        simulation.drainPendingCommands()

        assertEquals(OnboardingStep.DRAG_FIRE, simulation.onboardingStep)
        assertNotNull(latestHud.onboarding)
        assertEquals(0, onboardingCompletedCallbacks)
    }

    @Test
    fun joystickDragDuringOrbitalLaserUpdatesTargetAndDisablesAutoSweep() {
        simulation.setTutorialCompleted(true)
        simulation.startNewRun()
        simulation.drainPendingCommands()

        val laserChargeField = GameSimulation::class.java.getDeclaredField("laserCharge").apply { isAccessible = true }
        laserChargeField.setFloat(simulation, SuperweaponType.ORBITAL_LASER.chargeRequired)
        simulation.activateSuperweapon(SuperweaponType.ORBITAL_LASER)
        simulation.toggleOrbitalLaserAutoSweep()
        simulation.drainPendingCommands()

        assertTrue(simulation.orbitalLaserActive)
        assertTrue(simulation.orbitalLaserAutoSweep)

        simulation.setJoystickAim(normX = 0.8f, normY = -0.5f, firing = false)
        simulation.drainPendingCommands()

        assertFalse("Dragging joystick must disable orbital auto-sweep", simulation.orbitalLaserAutoSweep)
        assertEquals(0.8f * 17.5f, simulation.orbitalLaserTargetX, 0.05f)
        assertEquals(-16f + (-0.5f) * 15f, simulation.orbitalLaserTargetZ, 0.05f)
    }

    @Test
    fun deniedFireDuringReloadAndOverheatIncrementsSeqAndSetsReason() {
        simulation.setTutorialCompleted(true)
        simulation.startNewRun()
        simulation.drainPendingCommands()

        // Spend 1 round and trigger manual reload
        simulation.fireAtCurrentAim()
        simulation.drainPendingCommands()
        repeat(15) { simulation.step(0.04f) }
        simulation.reloadWeapon()
        simulation.drainPendingCommands()
        assertTrue(simulation.weaponController.isReloading)

        val seqBeforeReloadDeny = latestHud.deniedFireSeq
        simulation.fireAtCurrentAim()
        simulation.drainPendingCommands()

        assertEquals(seqBeforeReloadDeny + 1, latestHud.deniedFireSeq)
        assertEquals(DeniedFireReason.RELOADING, latestHud.deniedFireReason)

        // Wait for reload to finish, then overheat weapon
        repeat(50) { simulation.step(0.04f) }
        assertFalse(simulation.weaponController.isReloading)

        // Force overheat by consuming shots until overheated (top up ammo between shots so reload doesn't preempt overheat)
        val ammoField = TacticalWeaponController::class.java.getDeclaredField("ammo").apply { isAccessible = true }
        while (!simulation.weaponController.isOverheated) {
            ammoField.setInt(simulation.weaponController, simulation.weaponController.maxAmmo)
            simulation.weaponController.consumeShot(overdriveActive = false)
        }
        assertTrue(simulation.weaponController.isOverheated)

        val seqBeforeOverheatDeny = latestHud.deniedFireSeq
        simulation.fireAtCurrentAim()
        simulation.drainPendingCommands()

        assertEquals(seqBeforeOverheatDeny + 1, latestHud.deniedFireSeq)
        assertEquals(DeniedFireReason.OVERHEATED, latestHud.deniedFireReason)
    }
}

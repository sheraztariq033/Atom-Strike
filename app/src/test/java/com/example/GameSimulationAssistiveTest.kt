package com.example

import android.content.Context
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.example.audio.ProceduralSoundEngine
import com.example.data.EnemyArchetype
import com.example.data.SuperweaponType
import com.example.game.EnemyUnit
import com.example.game.FuelDepot
import com.example.game.GameSimulation
import com.example.game.TerrainHeightfield
import com.example.render.AtomStrikeGlView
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
class GameSimulationAssistiveTest {
    private lateinit var context: Context
    private lateinit var soundEngine: ProceduralSoundEngine
    private lateinit var simulation: GameSimulation

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        soundEngine =
            ProceduralSoundEngine(context).apply {
                sfxEnabled = false
                hapticsEnabled = false
            }
        simulation = GameSimulation(soundEngine)
        simulation.startNewRun()
        simulation.drainPendingCommands()
    }

    @After
    fun tearDown() {
        soundEngine.release()
    }

    @Test
    fun moveReticle_clampsWithinPlayableBounds() {
        simulation.moveReticle(-999f, -999f)
        simulation.drainPendingCommands()
        assertTrue(simulation.reticleActive)
        assertEquals(TerrainHeightfield.PLAYABLE_MIN_X, simulation.reticleX, 0.001f)
        assertEquals(TerrainHeightfield.PLAYABLE_MIN_Z, simulation.reticleZ, 0.001f)

        simulation.moveReticle(999f, 999f)
        simulation.drainPendingCommands()
        assertEquals(TerrainHeightfield.PLAYABLE_MAX_X, simulation.reticleX, 0.001f)
        assertEquals(TerrainHeightfield.PLAYABLE_MAX_Z, simulation.reticleZ, 0.001f)
    }

    @Test
    fun cycleReticleTarget_cyclesAcrossEnemiesAndDepots_andRespectsNonWrapBoundary() {
        simulation.enemies.clear()
        simulation.fuelDepots.clear()

        val enemyA =
            EnemyUnit(
                id = 101,
                archetype = EnemyArchetype.ARACHNID,
                x = -4f,
                y = TerrainHeightfield.getHeight(-4f, -10f),
                z = -10f,
                hp = 40f,
                maxHp = 40f,
            )
        val depot =
            FuelDepot(
                id = 202,
                x = 6f,
                y = TerrainHeightfield.getHeight(6f, -20f),
                z = -20f,
            )
        simulation.enemies.add(enemyA)
        simulation.fuelDepots.add(depot)
        simulation.setReticleFocusActive(true)
        simulation.drainPendingCommands()

        // Non-wrapping forward cycle (Tab behavior) visits enemy, then depot, then releases focus
        assertTrue(simulation.cycleReticleTarget(direction = 1, wrap = false))
        simulation.drainPendingCommands()
        assertEquals(101, simulation.lockedTargetId)
        assertEquals(EnemyArchetype.ARACHNID.label, simulation.lockedTargetLabel)

        assertTrue(simulation.cycleReticleTarget(direction = 1, wrap = false))
        simulation.drainPendingCommands()
        assertEquals(202, simulation.lockedTargetId)
        assertEquals("Volatile Fuel Depot", simulation.lockedTargetLabel)

        assertFalse(simulation.cycleReticleTarget(direction = 1, wrap = false))
        simulation.drainPendingCommands()

        // Wrapping cycle (N/P & TalkBack custom actions) wraps around cleanly
        assertTrue(simulation.cycleReticleTarget(direction = 1, wrap = true))
        simulation.drainPendingCommands()
        assertEquals(101, simulation.lockedTargetId)
        assertTrue(simulation.cycleReticleTarget(direction = -1, wrap = true))
        simulation.drainPendingCommands()
        assertEquals(202, simulation.lockedTargetId)
    }

    @Test
    fun fireAtReticle_launchesMissileTowardReticlePosition() {
        simulation.moveReticle(4.5f, -6.0f)
        simulation.drainPendingCommands()
        val expectedX = simulation.reticleX
        val expectedZ = simulation.reticleZ

        simulation.fireAtReticle()
        simulation.drainPendingCommands()

        assertTrue("Expected missile to be launched", simulation.missiles.isNotEmpty())
        val missile = simulation.missiles.last()
        assertEquals(expectedX, missile.targetX, 0.01f)
        assertEquals(expectedZ, missile.targetZ, 0.01f)
    }

    @Test
    fun singleTapOrbitalBeam_smoothlyInterpolatesToWaypointWithoutDragging() {
        engageOrbitalLaser()
        val startX = simulation.orbitalLaserX
        val startZ = simulation.orbitalLaserZ

        // Single tap far from current beam position (no ACTION_MOVE drag)
        val tapX = 12f
        val tapZ = -28f
        simulation.onBattlefieldTouchDown(tapX, TerrainHeightfield.getHeight(tapX, tapZ), tapZ)
        simulation.onBattlefieldTouchUp()
        simulation.drainPendingCommands()

        // Should NOT teleport instantaneously on tap down
        assertEquals(startX, simulation.orbitalLaserX, 0.001f)
        assertEquals(startZ, simulation.orbitalLaserZ, 0.001f)
        assertEquals(tapX, simulation.orbitalLaserTargetX, 0.001f)
        assertEquals(tapZ, simulation.orbitalLaserTargetZ, 0.001f)

        // Stepping simulation glides the beam monotonically toward waypoint
        simulation.step(0.05f)
        assertTrue("Beam should move toward tapX", simulation.orbitalLaserX > startX)
        assertTrue("Beam should move toward tapZ", simulation.orbitalLaserZ < startZ)

        repeat(40) { simulation.step(0.05f) }
        assertEquals(tapX, simulation.orbitalLaserX, 0.05f)
        assertEquals(tapZ, simulation.orbitalLaserZ, 0.05f)
    }

    @Test
    fun orbitalBeamAutoSweep_tracksActiveThreatsWithoutDragging() {
        simulation.enemies.clear()
        simulation.fuelDepots.clear()
        val threat =
            EnemyUnit(
                id = 303,
                archetype = EnemyArchetype.IRONCLAD,
                x = -12f,
                y = TerrainHeightfield.getHeight(-12f, -24f),
                z = -24f,
                hp = 500f,
                maxHp = 500f,
            )
        simulation.enemies.add(threat)

        engageOrbitalLaser()
        assertFalse(simulation.orbitalLaserAutoSweep)

        simulation.toggleOrbitalLaserAutoSweep()
        simulation.drainPendingCommands()
        assertTrue(simulation.orbitalLaserAutoSweep)

        val initialDist =
            kotlin.math.hypot(
                (threat.x - simulation.orbitalLaserX).toDouble(),
                (threat.z - simulation.orbitalLaserZ).toDouble(),
            )

        repeat(10) { simulation.step(0.05f) }

        val newDist =
            kotlin.math.hypot(
                (threat.x - simulation.orbitalLaserX).toDouble(),
                (threat.z - simulation.orbitalLaserZ).toDouble(),
            )
        assertTrue("Auto-sweep beam should converge toward active threat", newDist < initialDist)
    }

    @Test
    fun redirectOrbitalBeamToReticle_returnsTrueWhenActiveAndSetsWaypoint() {
        assertFalse(simulation.redirectOrbitalBeamToReticle())

        engageOrbitalLaser()
        simulation.moveReticle(8f, -10f)
        simulation.drainPendingCommands()
        val targetX = simulation.reticleX
        val targetZ = simulation.reticleZ

        assertTrue(simulation.redirectOrbitalBeamToReticle())
        simulation.drainPendingCommands()
        assertEquals(targetX, simulation.orbitalLaserTargetX, 0.001f)
        assertEquals(targetZ, simulation.orbitalLaserTargetZ, 0.001f)
    }

    @Test
    fun atomStrikeGlView_hasAccessibilityMetadataAndPerformClick() {
        val glView = AtomStrikeGlView(context, simulation)
        assertNotNull(glView.contentDescription)
        assertEquals(
            context.getString(R.string.battlefield_content_description),
            glView.contentDescription.toString(),
        )
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, glView.importantForAccessibility)
        assertTrue(glView.performClick())
    }

    @Test
    fun unlockedStep_updatesAvailableTargetCountOnAddAndRemove() {
        simulation.enemies.clear()
        simulation.fuelDepots.clear()
        simulation.step(0f)

        assertNull(simulation.lockedTargetId)
        assertEquals(0, readAvailableTargetCount())
        assertFalse(simulation.cycleReticleTarget(direction = 1, wrap = true))
        simulation.drainPendingCommands()

        val enemyA =
            EnemyUnit(
                id = 501,
                archetype = EnemyArchetype.ARACHNID,
                x = -5f,
                y = TerrainHeightfield.getHeight(-5f, -15f),
                z = -15f,
                hp = 40f,
                maxHp = 40f,
            )
        val enemyB =
            EnemyUnit(
                id = 502,
                archetype = EnemyArchetype.IRONCLAD,
                x = 5f,
                y = TerrainHeightfield.getHeight(5f, -18f),
                z = -18f,
                hp = 80f,
                maxHp = 80f,
            )
        val depot =
            FuelDepot(
                id = 503,
                x = 0f,
                y = TerrainHeightfield.getHeight(0f, -22f),
                z = -22f,
            )
        simulation.enemies.add(enemyA)
        simulation.enemies.add(enemyB)
        simulation.fuelDepots.add(depot)
        simulation.step(0f)

        assertNull(simulation.lockedTargetId)
        assertEquals(3, readAvailableTargetCount())

        simulation.enemies.removeAt(0)
        simulation.step(0f)
        assertNull(simulation.lockedTargetId)
        assertEquals(2, readAvailableTargetCount())

        simulation.enemies.clear()
        simulation.fuelDepots.clear()
        simulation.step(0f)
        assertNull(simulation.lockedTargetId)
        assertEquals(0, readAvailableTargetCount())
        assertFalse(simulation.cycleReticleTarget(direction = 1, wrap = true))
    }

    @Test
    fun syncLockedTarget_preservesIndexOrderAcrossZAndXTies() {
        simulation.enemies.clear()
        simulation.fuelDepots.clear()

        // Expected order: z descending, then x ascending, then id ascending.
        // Note: Float.compareTo orders -0.0f < +0.0f.
        val eFrontLeft =
            EnemyUnit(
                id = 40,
                archetype = EnemyArchetype.ARACHNID,
                x = -4f,
                y = TerrainHeightfield.getHeight(-4f, -10f),
                z = -10f,
                hp = 40f,
                maxHp = 40f,
                stunTimer = 999f,
            )
        val depotFrontNegZero =
            FuelDepot(
                id = 30,
                x = -0.0f,
                y = TerrainHeightfield.getHeight(-0.0f, -10f),
                z = -10f,
            )
        val eFrontPosZeroLowId =
            EnemyUnit(
                id = 10,
                archetype = EnemyArchetype.IRONCLAD,
                x = 0.0f,
                y = TerrainHeightfield.getHeight(0.0f, -10f),
                z = -10f,
                hp = 80f,
                maxHp = 80f,
                stunTimer = 999f,
            )
        val depotFrontPosZeroHighId =
            FuelDepot(
                id = 20,
                x = 0.0f,
                y = TerrainHeightfield.getHeight(0.0f, -10f),
                z = -10f,
            )
        val eBackRight =
            EnemyUnit(
                id = 5,
                archetype = EnemyArchetype.ARACHNID,
                x = 8f,
                y = TerrainHeightfield.getHeight(8f, -25f),
                z = -25f,
                hp = 40f,
                maxHp = 40f,
                stunTimer = 999f,
            )

        // Insert out of sorted order across both lists
        simulation.enemies.add(eBackRight)
        simulation.enemies.add(eFrontPosZeroLowId)
        simulation.enemies.add(eFrontLeft)
        simulation.fuelDepots.add(depotFrontPosZeroHighId)
        simulation.fuelDepots.add(depotFrontNegZero)

        simulation.setReticleFocusActive(true)
        simulation.drainPendingCommands()

        val expectedIds = listOf(40, 30, 10, 20, 5)
        val expectedLabels =
            listOf(
                EnemyArchetype.ARACHNID.label,
                "Volatile Fuel Depot",
                EnemyArchetype.IRONCLAD.label,
                "Volatile Fuel Depot",
                EnemyArchetype.ARACHNID.label,
            )
        val expectedCoords =
            listOf(
                -4f to -10f,
                -0.0f to -10f,
                0.0f to -10f,
                0.0f to -10f,
                8f to -25f,
            )

        for (expectedIdx in expectedIds.indices) {
            assertTrue(simulation.cycleReticleTarget(direction = 1, wrap = false))
            simulation.drainPendingCommands()
            simulation.step(0f)

            assertEquals(expectedIds[expectedIdx], simulation.lockedTargetId)
            assertEquals(expectedIdx, readLockedTargetIndex())
            assertEquals(expectedIds.size, readAvailableTargetCount())
            assertEquals(expectedLabels[expectedIdx], simulation.lockedTargetLabel)
            val (expectedX, expectedZ) = expectedCoords[expectedIdx]
            assertEquals(expectedX, simulation.reticleX, 0.001f)
            assertEquals(expectedZ, simulation.reticleZ, 0.001f)
            assertEquals(TerrainHeightfield.getHeight(simulation.reticleX, simulation.reticleZ), simulation.reticleY, 0.001f)
        }

        // Move currently locked eBackRight (id=5) in front of all other targets and verify rank updates on step()
        eBackRight.x = -2f
        eBackRight.z = -5f
        simulation.step(0f)
        assertEquals(5, simulation.lockedTargetId)
        assertEquals(0, readLockedTargetIndex())
        assertEquals(-2f, simulation.reticleX, 0.001f)
        assertEquals(-5f, simulation.reticleZ, 0.001f)
    }

    @Test
    fun syncLockedTarget_clearsAllLockFieldsWhenLockedEntityRemovedBetweenFrames() {
        simulation.enemies.clear()
        simulation.fuelDepots.clear()

        val enemy =
            EnemyUnit(
                id = 601,
                archetype = EnemyArchetype.ARACHNID,
                x = -3f,
                y = TerrainHeightfield.getHeight(-3f, -10f),
                z = -10f,
                hp = 40f,
                maxHp = 40f,
            )
        val depot =
            FuelDepot(
                id = 602,
                x = 4f,
                y = TerrainHeightfield.getHeight(4f, -20f),
                z = -20f,
            )
        simulation.enemies.add(enemy)
        simulation.fuelDepots.add(depot)
        simulation.setReticleFocusActive(true)
        simulation.drainPendingCommands()

        // Lock onto enemy (higher z = -10f)
        assertTrue(simulation.cycleReticleTarget(direction = 1, wrap = true))
        simulation.drainPendingCommands()
        assertEquals(601, simulation.lockedTargetId)
        assertEquals(EnemyArchetype.ARACHNID.label, simulation.lockedTargetLabel)
        assertEquals(0, readLockedTargetIndex())

        // Remove locked enemy between frames and step
        simulation.enemies.clear()
        simulation.step(0f)
        assertNull(simulation.lockedTargetId)
        assertNull(simulation.lockedTargetLabel)
        assertEquals(-1, readLockedTargetIndex())
        assertEquals(1, readAvailableTargetCount())

        // Lock onto remaining depot, then remove it between frames and step
        assertTrue(simulation.cycleReticleTarget(direction = 1, wrap = true))
        simulation.drainPendingCommands()
        assertEquals(602, simulation.lockedTargetId)
        assertEquals("Volatile Fuel Depot", simulation.lockedTargetLabel)
        assertEquals(0, readLockedTargetIndex())

        simulation.fuelDepots.clear()
        simulation.step(0f)
        assertNull(simulation.lockedTargetId)
        assertNull(simulation.lockedTargetLabel)
        assertEquals(-1, readLockedTargetIndex())
        assertEquals(0, readAvailableTargetCount())
    }

    @Test
    fun benchmarkStep_32EnemiesAnd5Depots_unlockedAndLocked() {
        simulation.enemies.clear()
        simulation.fuelDepots.clear()

        for (i in 0 until 32) {
            val x = -15f + (i % 8) * 4f
            val z = -10f - (i / 8) * 6f
            simulation.enemies.add(
                EnemyUnit(
                    id = 1000 + i,
                    archetype = EnemyArchetype.ARACHNID,
                    x = x,
                    y = TerrainHeightfield.getHeight(x, z),
                    z = z,
                    hp = 100_000f,
                    maxHp = 100_000f,
                    stunTimer = 999f,
                ),
            )
        }
        for (i in 0 until 5) {
            val x = -10f + i * 5f
            val z = -16f - i * 3f
            simulation.fuelDepots.add(
                FuelDepot(
                    id = 2000 + i,
                    x = x,
                    y = TerrainHeightfield.getHeight(x, z),
                    z = z,
                ),
            )
        }

        val warmupIterations = 2_000
        val measuredIterations = 20_000

        // Unlocked benchmark (lockedTargetId == null)
        assertNull(simulation.lockedTargetId)
        repeat(warmupIterations) { simulation.step(0f) }
        val unlockedStartNs = System.nanoTime()
        repeat(measuredIterations) { simulation.step(0f) }
        val unlockedElapsedNs = System.nanoTime() - unlockedStartNs
        assertEquals(37, readAvailableTargetCount())
        assertNull(simulation.lockedTargetId)

        // Lock onto a mid-list target for the locked benchmark
        simulation.setReticleFocusActive(true)
        simulation.drainPendingCommands()
        repeat(19) {
            assertTrue(simulation.cycleReticleTarget(direction = 1, wrap = true))
            simulation.drainPendingCommands()
        }
        assertNotNull(simulation.lockedTargetId)
        val lockedId = simulation.lockedTargetId
        assertTrue(readLockedTargetIndex() in 0 until 37)

        repeat(warmupIterations) { simulation.step(0f) }
        val lockedStartNs = System.nanoTime()
        repeat(measuredIterations) { simulation.step(0f) }
        val lockedElapsedNs = System.nanoTime() - lockedStartNs
        assertEquals(37, readAvailableTargetCount())
        assertEquals(lockedId, simulation.lockedTargetId)
        assertTrue(readLockedTargetIndex() in 0 until 37)

        val unlockedAvgNs = unlockedElapsedNs.toDouble() / measuredIterations
        val lockedAvgNs = lockedElapsedNs.toDouble() / measuredIterations
        println(
            "syncLockedTarget step() benchmark (32 enemies, 5 depots, $measuredIterations steps): " +
                "unlocked=%.1f ns/step (%.2f ms total), locked=%.1f ns/step (%.2f ms total)".format(
                    unlockedAvgNs,
                    unlockedElapsedNs / 1_000_000.0,
                    lockedAvgNs,
                    lockedElapsedNs / 1_000_000.0,
                ),
        )
    }

    private fun readLockedTargetIndex(): Int {
        val field = GameSimulation::class.java.getDeclaredField("lockedTargetIndex")
        field.isAccessible = true
        return field.getInt(simulation)
    }

    private fun readAvailableTargetCount(): Int {
        val field = GameSimulation::class.java.getDeclaredField("availableTargetCount")
        field.isAccessible = true
        return field.getInt(simulation)
    }

    private fun engageOrbitalLaser() {
        val field = GameSimulation::class.java.getDeclaredField("laserCharge")
        field.isAccessible = true
        field.setFloat(simulation, SuperweaponType.ORBITAL_LASER.chargeRequired)
        simulation.activateSuperweapon(SuperweaponType.ORBITAL_LASER)
        simulation.drainPendingCommands()
        assertTrue(simulation.orbitalLaserActive)
    }
}

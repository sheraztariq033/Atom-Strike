package com.example.game

import com.example.data.BattleMap
import com.example.data.EnemyArchetype
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin
import kotlin.math.sqrt

class RayPickingMathTest {
    @Test
    fun `rayPointMetrics computes exact along-ray and perpendicular distances`() {
        val metrics = FloatArray(3)
        // Ray from (0, 0, 0) along -Z
        val hit =
            RayPickingMath.rayPointMetrics(
                ox = 0f,
                oy = 0f,
                oz = 0f,
                dx = 0f,
                dy = 0f,
                dz = -1f,
                px = 3f,
                py = 4f,
                pz = -10f,
                outMetrics = metrics,
            )
        assertTrue(hit)
        assertEquals(10f, metrics[0], 0.001f)
        assertEquals(5f, metrics[1], 0.001f)
        val expectedDist = sqrt(3f * 3f + 4f * 4f + 10f * 10f)
        assertEquals(5f / expectedDist, metrics[2], 0.0001f)
    }

    @Test
    fun `rayPointMetrics rejects points behind ray origin`() {
        val metrics = FloatArray(3)
        val hit =
            RayPickingMath.rayPointMetrics(
                ox = 0f,
                oy = 0f,
                oz = 0f,
                dx = 0f,
                dy = 0f,
                dz = -1f,
                px = 0f,
                py = 0f,
                pz = 5f,
                outMetrics = metrics,
            )
        assertFalse(hit)
    }

    @Test
    fun `predictMeteorIntercept matches meteor position at missile arrival time`() {
        val launchX = TerrainHeightfield.SILO_X
        val launchZ = TerrainHeightfield.SILO_Z - 0.4f
        val met =
            MeteorStrike(
                id = 1,
                targetX = 2f,
                targetY = 0f,
                targetZ = -18f,
                startX = -12f,
                startY = 34f,
                startZ = -34f,
                duration = 2.35f,
                elapsed = 0.4f,
            )
        // Initialize current meteor position for elapsed = 0.4f
        val t0 = met.elapsed / met.duration
        val e0 = t0 * t0
        met.x = met.startX + (met.targetX - met.startX) * e0
        met.y = met.startY + (met.targetY - met.startY) * e0
        met.z = met.startZ + (met.targetZ - met.startZ) * e0

        val outPos = FloatArray(3)
        for (kind in listOf(WarheadKind.STANDARD, WarheadKind.RAIL)) {
            RayPickingMath.predictMeteorIntercept(met, launchX, launchZ, kind, outPos)
            val flightDuration =
                RayPickingMath.computeMissileDuration(
                    launchX,
                    launchZ,
                    outPos[0],
                    outPos[2],
                    kind,
                )
            val arrivalT = ((met.elapsed + flightDuration) / met.duration).coerceIn(0f, 1f)
            val arrivalEased = arrivalT * arrivalT
            val actualX = met.startX + (met.targetX - met.startX) * arrivalEased
            val actualY = met.startY + (met.targetY - met.startY) * arrivalEased
            val actualZ = met.startZ + (met.targetZ - met.startZ) * arrivalEased

            val dx = outPos[0] - actualX
            val dy = outPos[1] - actualY
            val dz = outPos[2] - actualZ
            val err = sqrt(dx * dx + dy * dy + dz * dz)
            assertTrue("Expected lead-intercept error < 0.2f for $kind, got $err", err < 0.2f)
        }
    }

    @Test
    fun `predictAerialEnemyIntercept preserves z beyond PLAYABLE_MIN_Z for stunned Viper at spawn`() {
        val spawnZ = -44f
        val groundY = TerrainHeightfield.getHeight(0f, spawnZ)
        val viper =
            EnemyUnit(
                id = 7,
                archetype = EnemyArchetype.VIPER,
                x = 0f,
                y = groundY + 7.5f,
                z = spawnZ,
                hp = 52f,
                maxHp = 52f,
                stunTimer = 2.0f,
            )

        val outPos = FloatArray(3)
        RayPickingMath.predictAerialEnemyIntercept(
            enemy = viper,
            worldTime = 1.0f,
            difficultySpeedMultiplier = 1.0f,
            siloX = TerrainHeightfield.SILO_X,
            siloZ = TerrainHeightfield.SILO_Z - 0.4f,
            kind = WarheadKind.RAIL,
            outPos = outPos,
        )

        assertEquals(0f, outPos[0], 0.01f)
        assertEquals(groundY + 7.5f, outPos[1], 0.01f)
        assertEquals(spawnZ, outPos[2], 0.01f)
    }

    @Test
    fun `terrain raycast clamps horizon and above-horizon rays to far playable boundary`() {
        val outHit = FloatArray(3)

        // Ray pointing slightly above the horizon from camera position (0, 16, 26.6)
        val len = sqrt(0.15f * 0.15f + 0.22f * 0.22f + (-0.96f) * (-0.96f))
        val hit =
            TerrainHeightfield.raycast(
                ox = 0f,
                oy = 16f,
                oz = 26.6f,
                dx = 0.15f / len,
                dy = 0.22f / len,
                dz = -0.96f / len,
                outHit = outHit,
            )

        assertTrue("Horizon raycast must never drop a shot", hit)
        assertEquals(TerrainHeightfield.PLAYABLE_MIN_Z, outHit[2], 0.001f)
        assertTrue(outHit[0] in TerrainHeightfield.PLAYABLE_MIN_X..TerrainHeightfield.PLAYABLE_MAX_X)
        assertEquals(TerrainHeightfield.getHeight(outHit[0], outHit[2]), outHit[1], 0.001f)
    }

    @Test
    fun `terrain raycast clamps purely horizontal rays without returning false`() {
        val outHit = FloatArray(3)
        val hit =
            TerrainHeightfield.raycast(
                ox = 0f,
                oy = 16f,
                oz = 26.6f,
                dx = 0f,
                dy = 0f,
                dz = -1f,
                outHit = outHit,
            )
        assertTrue(hit)
        assertEquals(TerrainHeightfield.PLAYABLE_MIN_Z, outHit[2], 0.001f)
        assertEquals(0f, outHit[0], 0.001f)
    }

    @Test
    fun `unprojectScreenToRay produces normalized forward ray from identity inverse matrix`() {
        val identity =
            floatArrayOf(
                1f,
                0f,
                0f,
                0f,
                0f,
                1f,
                0f,
                0f,
                0f,
                0f,
                1f,
                0f,
                0f,
                0f,
                0f,
                1f,
            )
        val near = FloatArray(4)
        val far = FloatArray(4)
        val ray = FloatArray(6)

        val ok =
            RayPickingMath.unprojectScreenToRay(
                screenX = 500f,
                screenY = 500f,
                viewportW = 1000,
                viewportH = 1000,
                invViewProj = identity,
                scratchNear = near,
                scratchFar = far,
                outRay = ray,
            )

        assertTrue(ok)
        assertEquals(0f, ray[0], 0.001f)
        assertEquals(0f, ray[1], 0.001f)
        assertEquals(-1f, ray[2], 0.001f)
        assertEquals(0f, ray[3], 0.001f)
        assertEquals(0f, ray[4], 0.001f)
        assertEquals(1f, ray[5], 0.001f)
    }

    @Test
    fun `predictAerialEnemyIntercept is bit-identical to inner-loop height queries across states and maps`() {
        val prevMap = TerrainHeightfield.activeMap
        val prevSeed = TerrainHeightfield.activeSeed
        try {
            val maps = BattleMap.entries.filter { it.isCity }
            val seeds = longArrayOf(TerrainHeightfield.DEFAULT_SEED, 0x2468ACL, 0xCAFE42L)
            val warheads = listOf(WarheadKind.STANDARD, WarheadKind.CRYO, WarheadKind.RAIL)
            val actual = FloatArray(3)
            val expected = FloatArray(3)

            for (map in maps) {
                for (seed in seeds) {
                    TerrainHeightfield.activeMap = map
                    TerrainHeightfield.activeSeed = seed

                    val groundY = TerrainHeightfield.getHeight(-8.5f, -31.0f)
                    val enemies =
                        listOf(
                            // Free-moving Viper
                            EnemyUnit(
                                id = 11,
                                archetype = EnemyArchetype.VIPER,
                                x = -8.5f,
                                y = groundY + 6.2f,
                                z = -31.0f,
                                groundY = groundY,
                                hp = 52f,
                                maxHp = 52f,
                                strafeSign = 1f,
                            ),
                            // Frozen Viper
                            EnemyUnit(
                                id = 12,
                                archetype = EnemyArchetype.VIPER,
                                x = 9.2f,
                                y = groundY + 6.0f,
                                z = -19.5f,
                                groundY = groundY,
                                hp = 52f,
                                maxHp = 52f,
                                freezeTimer = 0.35f,
                                strafeSign = -1f,
                            ),
                            // Partially stunned Viper (unstuns mid-flight)
                            EnemyUnit(
                                id = 13,
                                archetype = EnemyArchetype.VIPER,
                                x = 3.4f,
                                y = groundY + 6.8f,
                                z = -26.0f,
                                groundY = groundY,
                                hp = 52f,
                                maxHp = 52f,
                                stunTimer = 0.25f,
                                strafeSign = 1f,
                            ),
                            // Fully stunned Viper
                            EnemyUnit(
                                id = 14,
                                archetype = EnemyArchetype.VIPER,
                                x = -2.0f,
                                y = groundY + 7.1f,
                                z = -44.0f,
                                groundY = groundY,
                                hp = 52f,
                                maxHp = 52f,
                                stunTimer = 3.0f,
                                strafeSign = -1f,
                            ),
                        )

                    for (enemy in enemies) {
                        for (kind in warheads) {
                            RayPickingMath.predictAerialEnemyIntercept(
                                enemy = enemy,
                                worldTime = 4.25f,
                                difficultySpeedMultiplier = 1.15f,
                                siloX = TerrainHeightfield.SILO_X,
                                siloZ = TerrainHeightfield.SILO_Z - 0.4f,
                                kind = kind,
                                outPos = actual,
                            )
                            referencePredictAerialEnemyIntercept(
                                enemy = enemy,
                                worldTime = 4.25f,
                                difficultySpeedMultiplier = 1.15f,
                                siloX = TerrainHeightfield.SILO_X,
                                siloZ = TerrainHeightfield.SILO_Z - 0.4f,
                                kind = kind,
                                outPos = expected,
                            )
                            for (i in 0..2) {
                                assertEquals(
                                    "Intercept[$i] mismatch for map=$map seed=$seed id=${enemy.id} kind=$kind",
                                    expected[i].toRawBits(),
                                    actual[i].toRawBits(),
                                )
                            }
                        }
                    }
                }
            }
        } finally {
            TerrainHeightfield.activeMap = prevMap
            TerrainHeightfield.activeSeed = prevSeed
        }
    }

    private fun referencePredictAerialEnemyIntercept(
        enemy: EnemyUnit,
        worldTime: Float,
        difficultySpeedMultiplier: Float,
        siloX: Float,
        siloZ: Float,
        kind: WarheadKind,
        outPos: FloatArray,
    ) {
        var targetX = enemy.x
        var targetY = enemy.y
        var targetZ = enemy.z

        repeat(2) {
            val flightDuration = RayPickingMath.computeMissileDuration(siloX, siloZ, targetX, targetZ, kind)
            var simX = enemy.x
            var simY = enemy.y
            var simZ = enemy.z
            var simTime = worldTime
            var stunRem = enemy.stunTimer
            var freezeRem = enemy.freezeTimer

            val steps = 4
            val stepDt = flightDuration / steps
            var moved = false

            for (s in 0 until steps) {
                simTime += stepDt
                if (freezeRem > 0f) {
                    freezeRem = (freezeRem - stepDt).coerceAtLeast(0f)
                }
                if (stunRem > 0f) {
                    stunRem -= stepDt
                    continue
                }
                moved = true
                val slowMult = if (freezeRem > 0f) 0.35f else 1.0f
                val dx = TerrainHeightfield.SILO_X - simX
                val dz = TerrainHeightfield.SILO_Z - simZ
                val dist = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
                val speed = enemy.archetype.speed * difficultySpeedMultiplier * slowMult
                val strafe = sin(simTime * 1.8f + enemy.id) * 4.5f * enemy.strafeSign
                val dirX = dx / dist
                val dirZ = dz / dist
                val moveZ = if (dist > enemy.archetype.attackRange) speed else 0.8f

                simX =
                    (simX + (dirX * moveZ + strafe * 0.4f) * stepDt)
                        .coerceIn(TerrainHeightfield.PLAYABLE_MIN_X, TerrainHeightfield.PLAYABLE_MAX_X)
                simZ += dirZ * moveZ * stepDt
                val gY = TerrainHeightfield.getHeight(simX, simZ)
                simY = gY + 5.8f + sin(simTime * 3.1f + enemy.id) * 0.8f
            }

            targetX = simX
            targetY = if (moved) simY else enemy.y
            targetZ = simZ
        }

        outPos[0] = targetX
        outPos[1] = targetY
        outPos[2] = targetZ
    }
}

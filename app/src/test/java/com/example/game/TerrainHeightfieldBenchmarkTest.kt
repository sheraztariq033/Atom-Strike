package com.example.game

import com.example.data.BattleMap
import com.example.data.EnemyArchetype
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * JVM microbenchmark comparing repeated heightfield, raycast, and aerial intercept runtime
 * before (uncached/redundant reference) and after (cached seed params & reduced queries),
 * while asserting bit-for-bit identical outputs.
 */
class TerrainHeightfieldBenchmarkTest {
    @Test
    fun benchmark_getHeight_raycast_and_predictAerialEnemyIntercept() {
        val prevMap = TerrainHeightfield.activeMap
        val prevSeed = TerrainHeightfield.activeSeed
        try {
            val map = BattleMap.NEW_YORK
            val seed = TerrainHeightfield.DEFAULT_SEED
            TerrainHeightfield.activeMap = map
            TerrainHeightfield.activeSeed = seed

            // Warmup JIT
            var warmup = 0f
            repeat(5_000) { i ->
                val x = -20f + (i and 63) * 0.6f
                val z = -40f + ((i ushr 6) and 63) * 0.8f
                warmup += TerrainHeightfield.getHeight(x, z, map, seed)
                warmup += baselineUncachedGetHeight(x, z, map, seed)
            }

            // 1. getHeight benchmark
            val heightIters = 200_000
            var baseHeightSum = 0.0
            val t0 = System.nanoTime()
            for (i in 0 until heightIters) {
                val x = -20f + (i and 63) * 0.6f
                val z = -40f + ((i ushr 6) and 63) * 0.8f
                baseHeightSum += baselineUncachedGetHeight(x, z, map, seed)
            }
            val baseHeightNs = System.nanoTime() - t0

            var optHeightSum = 0.0
            val t1 = System.nanoTime()
            for (i in 0 until heightIters) {
                val x = -20f + (i and 63) * 0.6f
                val z = -40f + ((i ushr 6) and 63) * 0.8f
                optHeightSum += TerrainHeightfield.getHeight(x, z, map, seed)
            }
            val optHeightNs = System.nanoTime() - t1

            assertEquals(baseHeightSum.toRawBits(), optHeightSum.toRawBits())

            // 2. raycast benchmark
            val rayIters = 10_000
            val outBase = FloatArray(3)
            val outOpt = FloatArray(3)
            var baseRaySum = 0.0
            val t2 = System.nanoTime()
            for (i in 0 until rayIters) {
                val dx = -0.35f + (i and 31) * 0.022f
                val dy = -0.35f
                val dz = -0.87f
                baselineUncachedRaycast(0f, 16.2f, 26.8f, dx, dy, dz, map, seed, outBase)
                baseRaySum += outBase[0] + outBase[1] + outBase[2]
            }
            val baseRayNs = System.nanoTime() - t2

            var optRaySum = 0.0
            val t3 = System.nanoTime()
            for (i in 0 until rayIters) {
                val dx = -0.35f + (i and 31) * 0.022f
                val dy = -0.35f
                val dz = -0.87f
                TerrainHeightfield.raycast(0f, 16.2f, 26.8f, dx, dy, dz, outOpt)
                optRaySum += outOpt[0] + outOpt[1] + outOpt[2]
            }
            val optRayNs = System.nanoTime() - t3

            assertEquals(baseRaySum.toRawBits(), optRaySum.toRawBits())

            // 3. predictAerialEnemyIntercept benchmark
            val interceptIters = 50_000
            val gY = TerrainHeightfield.getHeight(-6f, -28f, map, seed)
            val viper =
                EnemyUnit(
                    id = 42,
                    archetype = EnemyArchetype.VIPER,
                    x = -6f,
                    y = gY + 6.0f,
                    z = -28f,
                    groundY = gY,
                    hp = 52f,
                    maxHp = 52f,
                )
            var baseInterceptSum = 0.0
            val t4 = System.nanoTime()
            for (i in 0 until interceptIters) {
                val wt = 1.0f + (i and 255) * 0.05f
                baselinePredictAerialIntercept(
                    viper,
                    wt,
                    1.0f,
                    TerrainHeightfield.SILO_X,
                    TerrainHeightfield.SILO_Z - 0.4f,
                    WarheadKind.STANDARD,
                    map,
                    seed,
                    outBase,
                )
                baseInterceptSum += outBase[0] + outBase[1] + outBase[2]
            }
            val baseInterceptNs = System.nanoTime() - t4

            var optInterceptSum = 0.0
            val t5 = System.nanoTime()
            for (i in 0 until interceptIters) {
                val wt = 1.0f + (i and 255) * 0.05f
                RayPickingMath.predictAerialEnemyIntercept(
                    viper,
                    wt,
                    1.0f,
                    TerrainHeightfield.SILO_X,
                    TerrainHeightfield.SILO_Z - 0.4f,
                    WarheadKind.STANDARD,
                    outOpt,
                )
                optInterceptSum += outOpt[0] + outOpt[1] + outOpt[2]
            }
            val optInterceptNs = System.nanoTime() - t5

            assertEquals(baseInterceptSum.toRawBits(), optInterceptSum.toRawBits())

            println(
                "BENCHMARK (warmup=$warmup): " +
                    "getHeight base=${baseHeightNs / 1e6}ms opt=${optHeightNs / 1e6}ms " +
                    "(${"%.2f".format(baseHeightNs.toDouble() / optHeightNs.coerceAtLeast(1L))}x) | " +
                    "raycast base=${baseRayNs / 1e6}ms opt=${optRayNs / 1e6}ms " +
                    "(${"%.2f".format(baseRayNs.toDouble() / optRayNs.coerceAtLeast(1L))}x) | " +
                    "intercept base=${baseInterceptNs / 1e6}ms opt=${optInterceptNs / 1e6}ms " +
                    "(${"%.2f".format(baseInterceptNs.toDouble() / optInterceptNs.coerceAtLeast(1L))}x)",
            )
        } finally {
            TerrainHeightfield.activeMap = prevMap
            TerrainHeightfield.activeSeed = prevSeed
        }
    }

    private fun baselineSeedUnit(
        seed: Long,
        slot: Int,
    ): Float {
        var h = seed xor (slot.toLong() * 0x9E3779B97F4A7C15UL.toLong())
        h = (h xor (h ushr 30)) * -0x40a7b892e31b1a47L
        h = (h xor (h ushr 27)) * -0x6b2fb644ecceee15L
        h = h xor (h ushr 31)
        return ((h ushr 40) and 0xFFFFFFL).toFloat() / 16777216f
    }

    private fun baselineUncachedGetHeight(
        x: Float,
        z: Float,
        map: BattleMap,
        seed: Long,
    ): Float {
        val absX = abs(x)
        val s0 = baselineSeedUnit(seed, 0)
        val s1 = baselineSeedUnit(seed, 1)
        val s2 = baselineSeedUnit(seed, 2)
        val s3 = baselineSeedUnit(seed, 3)
        val rawCityH =
            when (map) {
                BattleMap.NEW_YORK -> {
                    val avenueHalf = 13.7f + s0 * 0.9f
                    val curbStep = TerrainHeightfield.smoothStep(avenueHalf, avenueHalf + 1.4f, absX) * (0.55f + s1 * 0.25f)
                    val crossStreetPhase = s2 * 6.2831855f
                    val crossRipple =
                        0.14f * sin(z * (0.22f + s3 * 0.08f) + crossStreetPhase) *
                            (1f - TerrainHeightfield.smoothStep(13.5f, 17.0f, absX))
                    val blockTier1 =
                        TerrainHeightfield.smoothStep(23.5f + s1 * 1.5f, 26.8f + s1 * 1.5f, absX) * (2.1f + s2 * 0.8f)
                    val blockTier2 = TerrainHeightfield.smoothStep(32.5f, 36.2f, absX) * (2.8f + s3 * 1.1f)
                    val northPlateau = TerrainHeightfield.smoothStep(45.5f, 53.5f, -z) * (2.6f + s0 * 1.0f)
                    val roadCrown = 0.09f * cos((x / avenueHalf).coerceIn(-1.5f, 1.5f))
                    roadCrown + crossRipple + curbStep + blockTier1 + blockTier2 + northPlateau
                }

                else -> {
                    TerrainHeightfield.getHeight(x, z, map, seed)
                }
            }
        val dx = x - TerrainHeightfield.SILO_X
        val dz = z - TerrainHeightfield.SILO_Z
        val dist = sqrt(dx * dx + dz * dz)
        val padBlend =
            TerrainHeightfield.smoothStep(
                TerrainHeightfield.SILO_PAD_RADIUS * 0.72f,
                TerrainHeightfield.SILO_PAD_RADIUS * 1.45f,
                dist,
            )
        return rawCityH * padBlend
    }

    private fun baselineUncachedRaycast(
        ox: Float,
        oy: Float,
        oz: Float,
        dx: Float,
        dy: Float,
        dz: Float,
        map: BattleMap,
        seed: Long,
        outHit: FloatArray,
    ): Boolean {
        var prevT = 1f
        var prevDiff = (oy + dy * prevT) - baselineUncachedGetHeight(ox + dx * prevT, oz + dz * prevT, map, seed)
        val maxT = 115f
        val step = 1.15f
        var t = prevT + step
        while (t <= maxT) {
            val px = ox + dx * t
            val py = oy + dy * t
            val pz = oz + dz * t
            val diff = py - baselineUncachedGetHeight(px, pz, map, seed)
            if (diff <= 0f && prevDiff >= 0f) {
                var lo = prevT
                var hi = t
                repeat(7) {
                    val mid = (lo + hi) * 0.5f
                    val mx = ox + dx * mid
                    val my = oy + dy * mid
                    val mz = oz + dz * mid
                    if (my - baselineUncachedGetHeight(mx, mz, map, seed) > 0f) lo = mid else hi = mid
                }
                val finalT = (lo + hi) * 0.5f
                val hx = (ox + dx * finalT).coerceIn(TerrainHeightfield.PLAYABLE_MIN_X - 4f, TerrainHeightfield.PLAYABLE_MAX_X + 4f)
                val hz = (oz + dz * finalT).coerceIn(TerrainHeightfield.PLAYABLE_MIN_Z, TerrainHeightfield.PLAYABLE_MAX_Z)
                outHit[0] = hx
                outHit[1] = baselineUncachedGetHeight(hx, hz, map, seed)
                outHit[2] = hz
                return true
            }
            prevT = t
            prevDiff = diff
            t += step
        }
        return false
    }

    private fun baselinePredictAerialIntercept(
        enemy: EnemyUnit,
        worldTime: Float,
        difficultySpeedMultiplier: Float,
        siloX: Float,
        siloZ: Float,
        kind: WarheadKind,
        map: BattleMap,
        seed: Long,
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
                val gY = baselineUncachedGetHeight(simX, simZ, map, seed)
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

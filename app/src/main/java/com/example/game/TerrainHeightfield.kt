package com.example.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared deterministic 3D desert canyon heightfield used identically by both the
 * physics/raycast simulation and the OpenGL ES 3.0 terrain mesh generator.
 */
object TerrainHeightfield {
    const val SILO_X = 0f
    const val SILO_Z = 14.5f
    const val SILO_PAD_RADIUS = 6.2f

    const val MIN_X = -46f
    const val MAX_X = 46f
    const val MIN_Z = -62f
    const val MAX_Z = 28f

    const val PLAYABLE_MIN_X = -22f
    const val PLAYABLE_MAX_X = 18.5f
    const val PLAYABLE_MIN_Z = -42f
    const val PLAYABLE_MAX_Z = 16f

    @Volatile
    var activeMap: com.example.data.BattleMap = com.example.data.BattleMap.NEO_TOKYO

    fun getHeight(
        x: Float,
        z: Float,
    ): Float {
        val map = activeMap

        // Dedicated flat urban avenue + raised sidewalks & stepped outer metropolitan blocks for all 4 Cities
        if (map.isCity) {
            val absX = abs(x)
            // Crisp flat central highway avenue (|x| < 14.5) with gentle curb step-up onto city sidewalks
            val sidewalkStep = smoothStep(14.0f, 15.6f, absX) * 0.58f
            // Stepped urban retaining plazas far out on the flanks so skyscrapers tower cleanly above the street
            val outerBlock = smoothStep(24.5f, 27.5f, absX) * 2.2f + smoothStep(33.0f, 36.5f, absX) * 3.0f
            // Subtle metropolitan northern overpass horizon shelf behind the city skyline
            val northShelf = smoothStep(46.0f, 54.0f, -z) * 2.8f
            // Slight asphalt crown in the center of the avenue
            val roadCrown = 0.08f * cos((x / 14f).coerceIn(-1.5f, 1.5f))
            var h = roadCrown + sidewalkStep + outerBlock + northShelf

            val dx = x - SILO_X
            val dz = z - SILO_Z
            val dist = sqrt(dx * dx + dz * dz)
            val padBlend = smoothStep(SILO_PAD_RADIUS * 0.72f, SILO_PAD_RADIUS * 1.45f, dist)
            h *= padBlend
            return h
        }

        // Gentle terrain undulations tailored per frontier wilderness theater
        val dunes =
            when (map) {
                com.example.data.BattleMap.GLACIER_OUTPOST -> {
                    0.52f * sin(x * 0.16f + 0.8f) * cos(z * 0.14f) + 0.28f * abs(sin(x * 0.25f - z * 0.20f))
                }

                com.example.data.BattleMap.OBSIDIAN_CALDERA -> {
                    -0.25f * exp(-((x * x) / 38f)) + 0.45f * sin(x * 0.20f) * cos(z * 0.15f) + 0.22f * cos(x * 0.42f + z * 0.38f)
                }

                com.example.data.BattleMap.EMERALD_WASTELAND -> {
                    0.56f * sin(x * 0.13f - 0.4f) * cos(z * 0.12f + 0.2f) + 0.25f * sin(x * 0.29f + z * 0.26f)
                }

                else -> {
                    0.42f * sin(x * 0.14f + 0.5f) * cos(z * 0.11f - 0.3f) +
                        0.22f * sin(x * 0.31f - z * 0.24f) +
                        0.12f * cos(x * 0.55f + z * 0.48f)
                }
            }

        // Right-side framing cliff
        val rightEdge = x - (16.0f + 2.2f * sin(z * 0.12f) + 1.1f * cos(z * 0.27f))
        var rightMesa = 0f
        if (rightEdge > 0f) {
            val t1 = smoothStep(0f, 3.8f, rightEdge)
            val t2 = smoothStep(6.5f, 11.5f, rightEdge)
            val rockNoise = 0.55f * sin(z * 0.36f + x * 0.22f) + 0.3f * cos(z * 0.72f)
            val heightScale =
                when (map) {
                    com.example.data.BattleMap.OBSIDIAN_CALDERA -> 1.18f
                    com.example.data.BattleMap.GLACIER_OUTPOST -> 1.12f
                    else -> 1.0f
                }
            rightMesa = (t1 * 5.2f + t2 * 5.4f + t1 * rockNoise) * heightScale
        }

        // Left-side craggy ridge framing the valley
        val leftEdge = -x - (20.5f + 2.6f * cos(z * 0.10f + 0.7f))
        var leftMesa = 0f
        if (leftEdge > 0f) {
            val t1 = smoothStep(0f, 4.4f, leftEdge)
            val t2 = smoothStep(7.5f, 13.0f, leftEdge)
            val rockNoise = 0.6f * cos(z * 0.33f - x * 0.19f)
            leftMesa = t1 * 4.5f + t2 * 4.8f + t1 * rockNoise
        }

        // Far northern monumental horizon ridge / caldera rim
        val northEdge = -z - (43.0f + 3.2f * sin(x * 0.11f))
        var northMesa = 0f
        if (northEdge > 0f) {
            val t = smoothStep(0f, 9.5f, northEdge)
            val canyonPass = 1f - 0.55f * exp(-((x - 1.5f) * (x - 1.5f)) / 95f)
            val peakMult = if (map == com.example.data.BattleMap.OBSIDIAN_CALDERA) 1.28f else 1.0f
            northMesa = (t * 11.5f * canyonPass + t * 0.8f * sin(x * 0.45f)) * peakMult
        }

        // Scattered mid-field outcrops
        val outcrop1 = 1.85f * exp(-(((x - 11.5f) * (x - 11.5f) + (z + 6.0f) * (z + 6.0f)) / 9.5f))
        val outcrop2 = 1.6f * exp(-(((x + 14.5f) * (x + 14.5f) + (z + 18.0f) * (z + 18.0f)) / 11.0f))

        var h = dunes + rightMesa + leftMesa + northMesa + outcrop1 + outcrop2

        // Smoothly flatten concrete bunker pad around the nuclear silo
        val dx = x - SILO_X
        val dz = z - SILO_Z
        val dist = sqrt(dx * dx + dz * dz)
        val padBlend = smoothStep(SILO_PAD_RADIUS * 0.72f, SILO_PAD_RADIUS * 1.45f, dist)
        h *= padBlend

        return h
    }

    fun getNormal(
        x: Float,
        z: Float,
        out: FloatArray,
    ) {
        val eps = 0.45f
        val hL = getHeight(x - eps, z)
        val hR = getHeight(x + eps, z)
        val hD = getHeight(x, z - eps)
        val hU = getHeight(x, z + eps)
        val nx = hL - hR
        val ny = 2f * eps
        val nz = hD - hU
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.0001f)
        out[0] = nx / len
        out[1] = ny / len
        out[2] = nz / len
    }

    fun smoothStep(
        edge0: Float,
        edge1: Float,
        x: Float,
    ): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Intersects a 3D camera ray (origin + dir * t) against the heightfield using
     * raymarching + binary refinement for crisp tap-to-world targeting.
     */
    fun raycast(
        ox: Float,
        oy: Float,
        oz: Float,
        dx: Float,
        dy: Float,
        dz: Float,
        outHit: FloatArray,
    ): Boolean {
        var prevT = 1f
        var prevDiff = (oy + dy * prevT) - getHeight(ox + dx * prevT, oz + dz * prevT)
        val maxT = 115f
        val step = 1.15f
        var t = prevT + step
        while (t <= maxT) {
            val px = ox + dx * t
            val py = oy + dy * t
            val pz = oz + dz * t
            val diff = py - getHeight(px, pz)
            if (diff <= 0f && prevDiff >= 0f) {
                var lo = prevT
                var hi = t
                repeat(7) {
                    val mid = (lo + hi) * 0.5f
                    val mx = ox + dx * mid
                    val my = oy + dy * mid
                    val mz = oz + dz * mid
                    if (my - getHeight(mx, mz) > 0f) lo = mid else hi = mid
                }
                val finalT = (lo + hi) * 0.5f
                val hx = (ox + dx * finalT).coerceIn(PLAYABLE_MIN_X - 4f, PLAYABLE_MAX_X + 4f)
                val hz = (oz + dz * finalT).coerceIn(PLAYABLE_MIN_Z, PLAYABLE_MAX_Z)
                outHit[0] = hx
                outHit[1] = getHeight(hx, hz)
                outHit[2] = hz
                return true
            }
            prevT = t
            prevDiff = diff
            t += step
        }
        // Fallback plane intersection at y = 0 if looking downward near horizon
        if (dy < -0.01f) {
            val pt = -oy / dy
            if (pt > 0f && pt < 140f) {
                val hx = (ox + dx * pt).coerceIn(PLAYABLE_MIN_X, PLAYABLE_MAX_X)
                val hz = (oz + dz * pt).coerceIn(PLAYABLE_MIN_Z, PLAYABLE_MAX_Z)
                outHit[0] = hx
                outHit[1] = getHeight(hx, hz)
                outHit[2] = hz
                return true
            }
        }
        // Horizon / above-horizon fallback: intersect far (or near) playable boundary plane
        if (abs(dz) > 0.0001f) {
            val boundaryZ = if (dz < 0f) PLAYABLE_MIN_Z else PLAYABLE_MAX_Z
            val planeT = (boundaryZ - oz) / dz
            if (planeT > 0f) {
                val hx = (ox + dx * planeT).coerceIn(PLAYABLE_MIN_X, PLAYABLE_MAX_X)
                outHit[0] = hx
                outHit[1] = getHeight(hx, boundaryZ)
                outHit[2] = boundaryZ
                return true
            }
        }
        // Final clamped fallback for degenerate horizontal rays
        val hx = (ox + dx * 60f).coerceIn(PLAYABLE_MIN_X, PLAYABLE_MAX_X)
        val hz = (oz + dz * 60f).coerceIn(PLAYABLE_MIN_Z, PLAYABLE_MAX_Z)
        outHit[0] = hx
        outHit[1] = getHeight(hx, hz)
        outHit[2] = hz
        return true
    }
}

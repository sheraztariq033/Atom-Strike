package com.example.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class Vec3f(
    val x: Float,
    val y: Float,
    val z: Float,
)

data class GlobeRotation(
    val yawRad: Float = 0.95f,
    val pitchRad: Float = 0.42f,
)

data class GlobeInertia(
    val yawVelocityRadPerSec: Float = 0f,
    val pitchVelocityRadPerSec: Float = 0f,
)

data class ProjectedGlobePoint(
    val screenX: Float,
    val screenY: Float,
    val depthZ: Float,
    val isVisible: Boolean,
)

data class GlobePinHitCandidate<T>(
    val payload: T,
    val projected: ProjectedGlobePoint,
)

/**
 * Pure-Kotlin 3D Earth Globe projection, rotation, inertia, focus-snap, and pin hit-testing math.
 * Used by the interactive finger-rotatable 3D Earth Globe UI and covered directly by unit tests.
 */
object EarthGlobeMath {
    const val MIN_PITCH_RAD = -1.18f
    const val MAX_PITCH_RAD = 1.18f
    private const val DEG_TO_RAD = (PI / 180.0).toFloat()
    private const val TWO_PI = (PI * 2.0).toFloat()

    /**
     * Converts geographic latitude (-90..+90) and longitude (-180..+180) to a point on the unit sphere.
     * +Y is North Pole, +Z points toward (lat=0, lon=0), +X points toward (lat=0, lon=+90E).
     */
    fun latLonToUnitSphere(
        latDeg: Float,
        lonDeg: Float,
    ): Vec3f {
        val lat = latDeg * DEG_TO_RAD
        val lon = lonDeg * DEG_TO_RAD
        val cosLat = cos(lat)
        return Vec3f(
            x = cosLat * sin(lon),
            y = sin(lat),
            z = cosLat * cos(lon),
        )
    }

    /**
     * Rotates a unit-sphere point by the globe's current yaw (around Y) and pitch (around X).
     * Positive depthZ means the point is on the camera-facing front hemisphere.
     */
    fun rotatePoint(
        point: Vec3f,
        rotation: GlobeRotation,
    ): Vec3f {
        val cy = cos(rotation.yawRad)
        val sy = sin(rotation.yawRad)
        val x1 = point.x * cy + point.z * sy
        val z1 = -point.x * sy + point.z * cy

        val cp = cos(rotation.pitchRad)
        val sp = sin(rotation.pitchRad)
        val y2 = point.y * cp - z1 * sp
        val z2 = point.y * sp + z1 * cp
        return Vec3f(x = x1, y = y2, z = z2)
    }

    /**
     * Projects a geographic coordinate onto 2D screen space for a sphere centered at (centerX, centerY)
     * with the given pixel radius.
     */
    fun projectLatLon(
        latDeg: Float,
        lonDeg: Float,
        rotation: GlobeRotation,
        centerX: Float,
        centerY: Float,
        radiusPx: Float,
    ): ProjectedGlobePoint {
        val rotated = rotatePoint(latLonToUnitSphere(latDeg, lonDeg), rotation)
        return ProjectedGlobePoint(
            screenX = centerX + rotated.x * radiusPx,
            screenY = centerY - rotated.y * radiusPx,
            depthZ = rotated.z,
            isVisible = rotated.z > -0.04f,
        )
    }

    /**
     * Computes the exact GlobeRotation that centers the given (latDeg, lonDeg) directly facing the user.
     */
    fun rotationToFocus(
        latDeg: Float,
        lonDeg: Float,
    ): GlobeRotation =
        GlobeRotation(
            yawRad = normalizeAngle(-lonDeg * DEG_TO_RAD),
            pitchRad = (latDeg * DEG_TO_RAD).coerceIn(MIN_PITCH_RAD, MAX_PITCH_RAD),
        )

    /**
     * Applies a finger drag delta in pixels to the globe's rotation.
     */
    fun applyDragDelta(
        current: GlobeRotation,
        dragDeltaX: Float,
        dragDeltaY: Float,
        radiusPx: Float,
        sensitivity: Float = 1.35f,
    ): GlobeRotation {
        val safeRadius = radiusPx.coerceAtLeast(32f)
        val nextYaw = normalizeAngle(current.yawRad + (dragDeltaX / safeRadius) * sensitivity)
        val nextPitch =
            (current.pitchRad + (dragDeltaY / safeRadius) * sensitivity)
                .coerceIn(MIN_PITCH_RAD, MAX_PITCH_RAD)
        return GlobeRotation(yawRad = nextYaw, pitchRad = nextPitch)
    }

    /**
     * Advances smooth finger-spin inertia with exponential damping.
     */
    fun stepInertia(
        rotation: GlobeRotation,
        inertia: GlobeInertia,
        dtSec: Float,
        dampingPerSec: Float = 3.2f,
    ): Pair<GlobeRotation, GlobeInertia> {
        val dt = dtSec.coerceIn(0f, 0.05f)
        val nextRot =
            GlobeRotation(
                yawRad = normalizeAngle(rotation.yawRad + inertia.yawVelocityRadPerSec * dt),
                pitchRad = (rotation.pitchRad + inertia.pitchVelocityRadPerSec * dt).coerceIn(MIN_PITCH_RAD, MAX_PITCH_RAD),
            )
        val decay = (1f - dampingPerSec * dt).coerceIn(0f, 1f)
        val nextYawV = if (abs(inertia.yawVelocityRadPerSec * decay) < 0.01f) 0f else inertia.yawVelocityRadPerSec * decay
        val nextPitchV = if (abs(inertia.pitchVelocityRadPerSec * decay) < 0.01f) 0f else inertia.pitchVelocityRadPerSec * decay
        return nextRot to GlobeInertia(nextYawV, nextPitchV)
    }

    /**
     * Smoothly interpolates toward a target GlobeRotation taking the shortest angular yaw path.
     */
    fun lerpRotation(
        from: GlobeRotation,
        to: GlobeRotation,
        fraction: Float,
    ): GlobeRotation {
        val t = fraction.coerceIn(0f, 1f)
        val deltaYaw = shortestAngleDelta(from.yawRad, to.yawRad)
        val nextYaw = normalizeAngle(from.yawRad + deltaYaw * t)
        val nextPitch = (from.pitchRad + (to.pitchRad - from.pitchRad) * t).coerceIn(MIN_PITCH_RAD, MAX_PITCH_RAD)
        return GlobeRotation(yawRad = nextYaw, pitchRad = nextPitch)
    }

    /**
     * Hit-tests a tap coordinate against front-facing projected pins, returning the closest match
     * within [hitRadiusPx] (preferring closer-to-camera pins on ties).
     */
    fun <T> hitTestPin(
        tapX: Float,
        tapY: Float,
        candidates: List<GlobePinHitCandidate<T>>,
        hitRadiusPx: Float,
    ): T? {
        var best: GlobePinHitCandidate<T>? = null
        var bestDist = Float.MAX_VALUE
        for (c in candidates) {
            if (!c.projected.isVisible) continue
            val d = hypot(tapX - c.projected.screenX, tapY - c.projected.screenY)
            if (d <= hitRadiusPx && (d < bestDist || (abs(d - bestDist) < 1f && c.projected.depthZ > (best?.projected?.depthZ ?: -2f)))) {
                bestDist = d
                best = c
            }
        }
        return best?.payload
    }

    fun normalizeAngle(rad: Float): Float {
        var a = rad % TWO_PI
        if (a > PI.toFloat()) a -= TWO_PI
        if (a < -PI.toFloat()) a += TWO_PI
        return a
    }

    fun shortestAngleDelta(
        fromRad: Float,
        toRad: Float,
    ): Float = normalizeAngle(toRad - fromRad)

    /**
     * Simplified continent coastlines (latDeg, lonDeg) projected in real time onto the 3D Earth sphere.
     */
    val continentPolygons: List<List<Pair<Float, Float>>> =
        listOf(
            // North America
            listOf(
                70f to -162f,
                70f to -130f,
                62f to -94f,
                53f to -56f,
                41f to -70f,
                25f to -80f,
                29f to -95f,
                16f to -86f,
                8f to -78f,
                15f to -94f,
                23f to -106f,
                32f to -117f,
                49f to -126f,
                60f to -148f,
            ),
            // Greenland
            listOf(
                81f to -35f,
                76f to -18f,
                60f to -44f,
                68f to -54f,
                78f to -68f,
            ),
            // South America
            listOf(
                11f to -75f,
                6f to -53f,
                -5f to -35f,
                -22f to -41f,
                -38f to -58f,
                -54f to -68f,
                -45f to -75f,
                -18f to -71f,
                -5f to -81f,
            ),
            // Europe
            listOf(
                36f to -9f,
                43f to -9f,
                48f to -4f,
                51f to 2f,
                58f to 5f,
                70f to 25f,
                66f to 42f,
                50f to 42f,
                44f to 28f,
                38f to 23f,
                40f to 15f,
                43f to 5f,
            ),
            // Africa
            listOf(
                35f to -6f,
                37f to 10f,
                31f to 32f,
                12f to 44f,
                2f to 46f,
                -12f to 40f,
                -26f to 33f,
                -35f to 20f,
                -18f to 12f,
                4f to 9f,
                5f to -8f,
                15f to -17f,
            ),
            // Asia
            listOf(
                70f to 42f,
                74f to 104f,
                66f to 170f,
                52f to 142f,
                38f to 128f,
                22f to 114f,
                10f to 106f,
                1f to 103f,
                16f to 96f,
                22f to 88f,
                8f to 77f,
                23f to 68f,
                26f to 52f,
                14f to 45f,
                30f to 35f,
                42f to 38f,
                52f to 44f,
            ),
            // Japan archipelago simplified
            listOf(
                44f to 144f,
                39f to 142f,
                34f to 139f,
                31f to 131f,
                35f to 135f,
                41f to 140f,
            ),
            // Australia
            listOf(
                -12f to 130f,
                -14f to 143f,
                -26f to 153f,
                -38f to 146f,
                -35f to 135f,
                -34f to 115f,
                -21f to 114f,
            ),
            // Antarctica cap
            listOf(
                -68f to -60f,
                -72f to 0f,
                -69f to 70f,
                -71f to 140f,
                -74f to -140f,
            ),
        )
}

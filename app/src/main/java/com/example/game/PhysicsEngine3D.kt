package com.example.game

import com.example.data.WeatherPhase
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lightweight 3D vector value holder for physics queries and results.
 */
data class Vec3(
    val x: Float,
    val y: Float,
    val z: Float,
) {
    fun length(): Float = sqrt(x * x + y * y + z * z)

    fun normalized(): Vec3 {
        val len = length()
        return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else Vec3(0f, 1f, 0f)
    }
}

/**
 * Mutable 3D rigid body state used by [PhysicsEngine3D] for projectiles, enemy knockback,
 * entity-to-entity collisions, terrain slope alignment, and tumbling debris fragments.
 */
data class PhysicsBody3D(
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var vz: Float = 0f,
    var pitchDeg: Float = 0f,
    var yawDeg: Float = 0f,
    var rollDeg: Float = 0f,
    var angVelX: Float = 0f,
    var angVelY: Float = 0f,
    var angVelZ: Float = 0f,
    var mass: Float = 1f,
    var radius: Float = 0.5f,
    var airDrag: Float = 0.12f,
    var restitution: Float = 0.35f,
    var groundFriction: Float = 0.65f,
    var affectedByGravity: Boolean = true,
    var grounded: Boolean = false,
) {
    val invMass: Float
        get() = if (mass > 1e-4f) 1f / mass else 0f

    val momentOfInertia: Float
        get() = (0.4f * mass * radius * radius).coerceAtLeast(0.05f)
}

/**
 * Destructible 3D physics debris shard spawned by explosions and enemy kills.
 * Rendered with `debris_fragment.obj` and simulated with tumbling rotation, bounce
 * restitution, wind drag, and ground friction.
 */
class PhysicsDebrisFragment(
    val body: PhysicsBody3D,
    val scaleX: Float,
    val scaleY: Float,
    val scaleZ: Float,
    val r: Float,
    val g: Float,
    val b: Float,
    val emissiveR: Float = 0f,
    val emissiveG: Float = 0f,
    val emissiveB: Float = 0f,
    var age: Float = 0f,
    val maxLifetime: Float = 3.2f,
) {
    val isExpired: Boolean
        get() = age >= maxLifetime

    val fadeFactor: Float
        get() = (1f - ((age / maxLifetime) - 0.65f).coerceAtLeast(0f) / 0.35f).coerceIn(0f, 1f)
}

/**
 * Result of computing terrain slope orientation (pitch and roll in degrees) for a given heading.
 */
data class SlopeAlignment(
    val normalX: Float,
    val normalY: Float,
    val normalZ: Float,
    val pitchDeg: Float,
    val rollDeg: Float,
)

/**
 * Real 3D rigid-body & ballistics physics solver for Atom Strike:
 * - Gravity, 3D parabolic ballistic launch solver, relative-wind air drag, and dynamic wind.
 * - Impulse-based knockback, angular torque, and two-body momentum transfer.
 * - Entity-to-entity sphere collision separation and impulse response.
 * - Entity-to-terrain heightfield collision resolution with bounce restitution, ground friction,
 *   and finite-difference terrain-normal slope alignment.
 * - Distance-attenuated radial shockwave blast forces from explosions and strikes.
 * - Tumbling 3D destructible debris fragments.
 */
object PhysicsEngine3D {
    const val DEFAULT_GRAVITY = -22.5f
    const val RAD_TO_DEG = (180.0 / PI).toFloat()

    /**
     * Returns the atmospheric 3D wind vector `(wx, wy, wz)` in m/s for the active weather phase.
     */
    fun windForWeather(
        weather: WeatherPhase,
        worldTime: Float = 0f,
    ): Vec3 {
        val gust = 1f + 0.22f * sin(worldTime * 0.7f)
        return when (weather) {
            WeatherPhase.DAWN_MIST -> Vec3(0.6f * gust, 0f, 0.25f * gust)
            WeatherPhase.CANYON_NOON -> Vec3(1.1f * gust, 0f, -0.35f * gust)
            WeatherPhase.CRIMSON_DUSK -> Vec3(-2.2f * gust, 0f, 0.65f * gust)
            WeatherPhase.RAIN_STORM -> Vec3(-3.4f * gust, -0.35f, 1.15f * gust)
            WeatherPhase.SNOW_BLIZZARD -> Vec3(-4.2f * gust, -0.2f, -1.6f * gust)
            WeatherPhase.SANDSTORM -> Vec3(4.8f * gust, 0.25f * sin(worldTime * 1.4f), 1.4f * gust)
            WeatherPhase.EMBER_FOG -> Vec3(1.9f * gust, 0.45f * gust, -0.75f * gust)
            WeatherPhase.TACTICAL_NIGHT -> Vec3(-1.4f * gust, 0f, -0.8f * gust)
        }
    }

    /**
     * Solves the exact initial 3D launch velocity `(vx0, vy0, vz0)` required for a ballistic
     * projectile launched from `(startX, startY, startZ)` under [gravity] and [wind] (with
     * linear air drag [airDrag]) to reach `(targetX, targetY, targetZ)` in [flightTime] seconds.
     */
    fun solveBallisticLaunchVelocity(
        startX: Float,
        startY: Float,
        startZ: Float,
        targetX: Float,
        targetY: Float,
        targetZ: Float,
        flightTime: Float,
        gravity: Float = DEFAULT_GRAVITY,
        wind: Vec3 = Vec3(0f, 0f, 0f),
        airDrag: Float = 0f,
    ): Vec3 {
        val t = flightTime.coerceAtLeast(0.05f)
        val dx = targetX - startX
        val dy = targetY - startY
        val dz = targetZ - startZ

        if (airDrag <= 1e-4f) {
            // Exact vacuum parabolic kinematics: p(t) = p0 + v0*t + 0.5*a*t^2
            val vx = dx / t - 0.5f * wind.x * t * 0.15f
            val vy = (dy - 0.5f * gravity * t * t) / t
            val vz = dz / t - 0.5f * wind.z * t * 0.15f
            return Vec3(vx, vy, vz)
        }

        // Analytical drag compensation: x(t) = x0 + (v0 - v_inf)*(1 - e^-kt)/k + v_inf*t
        val k = airDrag
        val decay = 1f - exp(-k * t)
        val factor = (decay / k).coerceAtLeast(1e-4f)
        val vInfX = wind.x
        val vInfY = wind.y + gravity / k
        val vInfZ = wind.z

        val vx0 = (dx - vInfX * t) / factor + vInfX
        val vy0 = (dy - vInfY * t) / factor + vInfY
        val vz0 = (dz - vInfZ * t) / factor + vInfZ
        return Vec3(vx0, vy0, vz0)
    }

    /**
     * Integrates a ballistic projectile or rigid body forward by [dt] seconds under gravity,
     * air drag relative to [wind], and angular velocity.
     */
    fun stepBody(
        body: PhysicsBody3D,
        dt: Float,
        gravity: Float = DEFAULT_GRAVITY,
        wind: Vec3 = Vec3(0f, 0f, 0f),
    ) {
        if (dt <= 0f) return
        val clampedDt = dt.coerceAtMost(0.05f)

        // Gravity
        if (body.affectedByGravity) {
            body.vy += gravity * clampedDt
        }

        // Relative-wind linear air drag: a_drag = -k * (v - v_wind)
        if (body.airDrag > 0f) {
            val dragFactor = (body.airDrag * clampedDt).coerceAtMost(0.95f)
            body.vx += (wind.x - body.vx) * dragFactor
            body.vy += (wind.y - body.vy) * dragFactor
            body.vz += (wind.z - body.vz) * dragFactor
        }

        // Semi-implicit Euler position update
        body.x += body.vx * clampedDt
        body.y += body.vy * clampedDt
        body.z += body.vz * clampedDt

        // Angular integration (degrees/sec)
        body.pitchDeg += body.angVelX * clampedDt
        body.yawDeg += body.angVelY * clampedDt
        body.rollDeg += body.angVelZ * clampedDt
    }

    /**
     * Applies an instantaneous 3D impulse `(ix, iy, iz)` to [body] at an optional local offset
     * `(hitOffsetX, hitOffsetY, hitOffsetZ)` from the center of mass, updating both linear
     * velocity (`Δv = J / m`) and angular velocity (`Δω = (r × J) / I`).
     */
    fun applyImpulse(
        body: PhysicsBody3D,
        ix: Float,
        iy: Float,
        iz: Float,
        hitOffsetX: Float = 0f,
        hitOffsetY: Float = 0f,
        hitOffsetZ: Float = 0f,
    ) {
        val invM = body.invMass
        if (invM <= 0f) return
        body.vx += ix * invM
        body.vy += iy * invM
        body.vz += iz * invM
        if (iy > 0.1f) {
            body.grounded = false
        }

        // Torque impulse: tau = r x J
        if (hitOffsetX != 0f || hitOffsetY != 0f || hitOffsetZ != 0f) {
            val invI = (1f / body.momentOfInertia) * RAD_TO_DEG
            val tx = hitOffsetY * iz - hitOffsetZ * iy
            val ty = hitOffsetZ * ix - hitOffsetX * iz
            val tz = hitOffsetX * iy - hitOffsetY * ix
            body.angVelX += tx * invI
            body.angVelY += ty * invI
            body.angVelZ += tz * invI
        }
    }

    /**
     * Resolves momentum transfer and overlap separation between two colliding 3D spherical bodies.
     * Returns `true` if a collision occurred and was resolved.
     */
    fun resolveEntityCollision(
        a: PhysicsBody3D,
        b: PhysicsBody3D,
    ): Boolean {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val dz = b.z - a.z
        val minDist = a.radius + b.radius
        val distSq = dx * dx + dy * dy + dz * dz
        if (distSq >= minDist * minDist) return false

        val invMassSum = a.invMass + b.invMass
        if (invMassSum <= 0f) return false

        val dist = sqrt(distSq)
        val nx: Float
        val ny: Float
        val nz: Float
        if (dist > 1e-5f) {
            nx = dx / dist
            ny = dy / dist
            nz = dz / dist
        } else {
            nx = 1f
            ny = 0f
            nz = 0f
        }

        // Positional correction (separate overlapping spheres proportionally to inverse mass)
        val penetration = minDist - dist
        val sepA = penetration * (a.invMass / invMassSum)
        val sepB = penetration * (b.invMass / invMassSum)
        a.x -= nx * sepA
        a.y -= ny * sepA
        a.z -= nz * sepA
        b.x += nx * sepB
        b.y += ny * sepB
        b.z += nz * sepB

        // Relative velocity along collision normal
        val rvx = b.vx - a.vx
        val rvy = b.vy - a.vy
        val rvz = b.vz - a.vz
        val velAlongNormal = rvx * nx + rvy * ny + rvz * nz
        if (velAlongNormal > 0f) return true // Already separating

        val e = minOf(a.restitution, b.restitution).coerceIn(0f, 1f)
        val j = -(1f + e) * velAlongNormal / invMassSum
        val impX = j * nx
        val impY = j * ny
        val impZ = j * nz

        a.vx -= impX * a.invMass
        a.vy -= impY * a.invMass
        a.vz -= impZ * a.invMass
        b.vx += impX * b.invMass
        b.vy += impY * b.invMass
        b.vz += impZ * b.invMass
        return true
    }

    /**
     * Resolves pairwise entity-to-entity collisions across a list of bodies.
     * Returns the number of resolved collisions.
     */
    fun resolveAllEntityCollisions(bodies: List<PhysicsBody3D>): Int {
        var resolved = 0
        val count = bodies.size
        for (i in 0 until count) {
            val a = bodies[i]
            for (j in i + 1 until count) {
                if (resolveEntityCollision(a, bodies[j])) {
                    resolved++
                }
            }
        }
        return resolved
    }

    /**
     * Computes the unit surface normal of a heightfield at `(x, z)` using central finite differences.
     */
    fun computeTerrainNormal(
        x: Float,
        z: Float,
        eps: Float = 0.45f,
        heightSampler: (Float, Float) -> Float = TerrainHeightfield::getHeight,
    ): Vec3 {
        val hL = heightSampler(x - eps, z)
        val hR = heightSampler(x + eps, z)
        val hD = heightSampler(x, z - eps)
        val hU = heightSampler(x, z + eps)
        val nx = hL - hR
        val ny = 2f * eps
        val nz = hD - hU
        return Vec3(nx, ny, nz).normalized()
    }

    /**
     * Computes terrain-normal slope alignment (`pitchDeg`, `rollDeg`) for an entity facing [yawRad].
     */
    fun computeSlopeAlignment(
        x: Float,
        z: Float,
        yawRad: Float,
        heightSampler: (Float, Float) -> Float = TerrainHeightfield::getHeight,
    ): SlopeAlignment {
        val n = computeTerrainNormal(x, z, heightSampler = heightSampler)
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        val rightX = cos(yawRad)
        val rightZ = -sin(yawRad)

        val fwdDot = (n.x * fwdX + n.z * fwdZ).coerceIn(-0.85f, 0.85f)
        val rightDot = (n.x * rightX + n.z * rightZ).coerceIn(-0.85f, 0.85f)
        val pitchDeg = (atan2(fwdDot, n.y.coerceAtLeast(0.2f)) * RAD_TO_DEG).coerceIn(-38f, 38f)
        val rollDeg = (-atan2(rightDot, n.y.coerceAtLeast(0.2f)) * RAD_TO_DEG).coerceIn(-38f, 38f)
        return SlopeAlignment(n.x, n.y, n.z, pitchDeg, rollDeg)
    }

    /**
     * Resolves collision between [body] and the 3D terrain heightfield, applying bounce restitution
     * along the terrain surface normal and Coulomb-style tangential ground friction.
     * Returns `true` if a terrain impact/contact occurred.
     */
    fun resolveTerrainCollision(
        body: PhysicsBody3D,
        heightSampler: (Float, Float) -> Float = TerrainHeightfield::getHeight,
    ): Boolean {
        val groundY = heightSampler(body.x, body.z)
        val minY = groundY + body.radius
        if (body.y > minY) {
            body.grounded = false
            return false
        }

        val normal = computeTerrainNormal(body.x, body.z, heightSampler = heightSampler)
        body.y = minY

        val vn = body.vx * normal.x + body.vy * normal.y + body.vz * normal.z
        if (vn < 0f) {
            val bounceSpeed = -vn * body.restitution
            if (bounceSpeed < 0.75f) {
                // Settle onto terrain surface
                body.vx -= vn * normal.x
                body.vy -= vn * normal.y
                body.vz -= vn * normal.z
                body.grounded = true
            } else {
                // Elastic/inelastic bounce reflection
                val impulseMag = -(1f + body.restitution) * vn
                body.vx += impulseMag * normal.x
                body.vy += impulseMag * normal.y
                body.vz += impulseMag * normal.z
                body.grounded = false
            }

            // Apply tangential ground friction
            val frictionScale = (1f - body.groundFriction.coerceIn(0f, 0.98f))
            val vnPost = body.vx * normal.x + body.vy * normal.y + body.vz * normal.z
            val tx = body.vx - vnPost * normal.x
            val ty = body.vy - vnPost * normal.y
            val tz = body.vz - vnPost * normal.z
            body.vx = vnPost * normal.x + tx * frictionScale
            body.vy = vnPost * normal.y + ty * frictionScale
            body.vz = vnPost * normal.z + tz * frictionScale

            // Dampen tumbling angular velocity on ground impact
            val spinDamp = (1f - body.groundFriction * 0.55f).coerceIn(0.15f, 0.95f)
            body.angVelX *= spinDamp
            body.angVelY *= spinDamp
            body.angVelZ *= spinDamp
        } else {
            body.grounded = true
        }
        return true
    }

    /**
     * Applies a distance-attenuated radial shockwave blast impulse from `(originX, originY, originZ)`
     * to all [bodies] within [blastRadius], using quadratic falloff `I(d) = peakImpulse * (1 - d/R)^2`
     * plus upward [liftBias] and tumble torque. Returns the number of bodies affected.
     */
    fun applyRadialShockwave(
        originX: Float,
        originY: Float,
        originZ: Float,
        blastRadius: Float,
        peakImpulse: Float,
        liftBias: Float = 0.45f,
        bodies: List<PhysicsBody3D>,
    ): Int {
        if (blastRadius <= 0f || peakImpulse <= 0f) return 0
        var affected = 0
        val rSq = blastRadius * blastRadius
        for (i in bodies.indices) {
            val b = bodies[i]
            val dx = b.x - originX
            val dy = b.y - originY
            val dz = b.z - originZ
            val dSq = dx * dx + dy * dy + dz * dz
            if (dSq >= rSq) continue
            val dist = sqrt(dSq)
            val falloff = (1f - dist / blastRadius).coerceIn(0f, 1f)
            val magnitude = peakImpulse * falloff * falloff
            val invD = if (dist > 1e-4f) 1f / dist else 0f
            val dirX = if (dist > 1e-4f) dx * invD else 0f
            val dirY = (if (dist > 1e-4f) dy * invD else 1f) + liftBias
            val dirZ = if (dist > 1e-4f) dz * invD else 0f
            val normLen = sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ).coerceAtLeast(1e-4f)

            val ix = (dirX / normLen) * magnitude
            val iy = (dirY / normLen) * magnitude
            val iz = (dirZ / normLen) * magnitude
            applyImpulse(
                body = b,
                ix = ix,
                iy = iy,
                iz = iz,
                hitOffsetX = -dirX * b.radius * 0.35f,
                hitOffsetY = -b.radius * 0.25f,
                hitOffsetZ = -dirZ * b.radius * 0.35f,
            )
            affected++
        }
        return affected
    }

    /**
     * Steps a 3D destructible debris fragment with gravity, wind drag, tumbling rotation,
     * terrain bounce restitution, and ground friction.
     */
    fun stepDebrisFragment(
        fragment: PhysicsDebrisFragment,
        dt: Float,
        wind: Vec3 = Vec3(0f, 0f, 0f),
        gravity: Float = DEFAULT_GRAVITY,
        heightSampler: (Float, Float) -> Float = TerrainHeightfield::getHeight,
    ) {
        fragment.age += dt
        val body = fragment.body
        if (body.grounded) {
            // Apply rolling/sliding friction while resting on ground
            val damp = exp(-body.groundFriction * 5.5f * dt)
            body.vx *= damp
            body.vz *= damp
            body.angVelX *= damp
            body.angVelY *= damp
            body.angVelZ *= damp
            body.x += body.vx * dt
            body.z += body.vz * dt
            body.y = heightSampler(body.x, body.z) + body.radius
            body.pitchDeg += body.angVelX * dt
            body.yawDeg += body.angVelY * dt
            body.rollDeg += body.angVelZ * dt
        } else {
            stepBody(body, dt, gravity = gravity, wind = wind)
            resolveTerrainCollision(body, heightSampler = heightSampler)
        }
    }
}

package com.example.game

import com.example.data.WeatherPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class PhysicsEngine3DTest {
    @Test
    fun ballisticLaunchSolver_reachesTargetUnderGravity() {
        val startX = 0f
        val startY = 2.0f
        val startZ = 14.5f
        val targetX = 8.0f
        val targetY = 0.5f
        val targetZ = -22.0f
        val flightTime = 1.4f

        val v0 =
            PhysicsEngine3D.solveBallisticLaunchVelocity(
                startX = startX,
                startY = startY,
                startZ = startZ,
                targetX = targetX,
                targetY = targetY,
                targetZ = targetZ,
                flightTime = flightTime,
                gravity = PhysicsEngine3D.DEFAULT_GRAVITY,
            )

        val body =
            PhysicsBody3D(
                x = startX,
                y = startY,
                z = startZ,
                vx = v0.x,
                vy = v0.y,
                vz = v0.z,
                airDrag = 0f,
                affectedByGravity = true,
            )

        val steps = 140
        val dt = flightTime / steps
        var maxY = startY
        repeat(steps) {
            PhysicsEngine3D.stepBody(body, dt, gravity = PhysicsEngine3D.DEFAULT_GRAVITY)
            if (body.y > maxY) maxY = body.y
        }

        assertTrue("Ballistic arc should rise above start & target", maxY > startY + 3.0f)
        assertEquals("X should land near target", targetX, body.x, 0.35f)
        assertEquals("Y should land near target", targetY, body.y, 0.55f)
        assertEquals("Z should land near target", targetZ, body.z, 0.35f)
    }

    @Test
    fun airDragAndWind_decelerateProjectileAndDeflectLaterally() {
        val noWindBody = PhysicsBody3D(vx = 20f, vy = 0f, vz = 0f, airDrag = 0.6f, affectedByGravity = false)
        val windBody = PhysicsBody3D(vx = 20f, vy = 0f, vz = 0f, airDrag = 0.6f, affectedByGravity = false)
        val crosswind = PhysicsEngine3D.windForWeather(WeatherPhase.SANDSTORM, worldTime = 1.0f)

        repeat(60) {
            PhysicsEngine3D.stepBody(noWindBody, 1f / 60f, gravity = 0f, wind = Vec3(0f, 0f, 0f))
            PhysicsEngine3D.stepBody(windBody, 1f / 60f, gravity = 0f, wind = crosswind)
        }

        assertTrue("Air drag must slow forward velocity", noWindBody.vx < 14f)
        assertTrue("Crosswind must deflect Z velocity", abs(windBody.vz) > 0.25f)
        assertTrue("Crosswind must deflect Z position", abs(windBody.z) > 0.10f)
    }

    @Test
    fun impulseKnockback_appliesLinearAndAngularVelocityAndTransfersMomentum() {
        val target = PhysicsBody3D(mass = 2.0f, radius = 1.0f)
        PhysicsEngine3D.applyImpulse(
            body = target,
            ix = 10f,
            iy = 4f,
            iz = 0f,
            hitOffsetX = 0f,
            hitOffsetY = 0.5f,
            hitOffsetZ = 0f,
        )
        assertEquals(5.0f, target.vx, 1e-4f)
        assertEquals(2.0f, target.vy, 1e-4f)
        assertTrue("Off-center hit must induce angular velocity", abs(target.angVelZ) > 1f)

        // Two-body momentum conservation test
        val a = PhysicsBody3D(x = 0f, y = 0f, z = 0f, vx = 6f, mass = 2f, radius = 1f, restitution = 0.8f)
        val b = PhysicsBody3D(x = 1.5f, y = 0f, z = 0f, vx = -2f, mass = 3f, radius = 1f, restitution = 0.8f)
        val initialMomentumX = a.mass * a.vx + b.mass * b.vx

        val collided = PhysicsEngine3D.resolveEntityCollision(a, b)
        assertTrue("Overlapping bodies must collide", collided)
        val finalMomentumX = a.mass * a.vx + b.mass * b.vx
        assertEquals("Linear momentum must be conserved", initialMomentumX, finalMomentumX, 1e-3f)
        assertTrue("Bodies must be separated", (b.x - a.x) >= (a.radius + b.radius) - 1e-3f)
        assertTrue("Bodies must separate in velocity", b.vx > a.vx)
    }

    @Test
    fun terrainCollisionAndSlopeAlignment_resolvesPenetrationAndTiltsToSlope() {
        // Sloped ramp rising in +X direction: h(x, z) = 0.5 * x
        val slopedSampler: (Float, Float) -> Float = { x, _ -> 0.5f * x }
        val flatSampler: (Float, Float) -> Float = { _, _ -> 0f }

        val flatSlope = PhysicsEngine3D.computeSlopeAlignment(0f, 0f, yawRad = 0f, heightSampler = flatSampler)
        assertEquals(0f, flatSlope.pitchDeg, 1e-3f)
        assertEquals(0f, flatSlope.rollDeg, 1e-3f)

        // Facing +X (yaw = PI/2) up a 0.5 slope should tilt pitch
        val rampSlope = PhysicsEngine3D.computeSlopeAlignment(2f, 0f, yawRad = (Math.PI / 2.0).toFloat(), heightSampler = slopedSampler)
        assertTrue("Sloped terrain must produce non-zero tilt", abs(rampSlope.pitchDeg) > 15f)
        assertTrue(
            "Terrain normal must be unit length",
            abs(Vec3(rampSlope.normalX, rampSlope.normalY, rampSlope.normalZ).length() - 1f) < 1e-3f,
        )

        // Falling body impacts flat ground and bounces with restitution + ground friction
        val ball =
            PhysicsBody3D(
                x = 0f,
                y = 0.2f,
                z = 0f,
                vx = 8f,
                vy = -10f,
                vz = 0f,
                radius = 0.5f,
                restitution = 0.5f,
                groundFriction = 0.4f,
            )
        val hit = PhysicsEngine3D.resolveTerrainCollision(ball, heightSampler = flatSampler)
        assertTrue("Body below ground+radius must collide with terrain", hit)
        assertEquals(0.5f, ball.y, 1e-4f)
        assertTrue("Bounce velocity must be positive", ball.vy > 4.5f)
        assertTrue("Ground friction must reduce horizontal speed", ball.vx < 6.0f)
    }

    @Test
    fun radialShockwave_appliesDistanceAttenuatedBlastForces() {
        val near = PhysicsBody3D(x = 2f, y = 0.5f, z = 0f, mass = 1f, radius = 0.5f)
        val mid = PhysicsBody3D(x = 6f, y = 0.5f, z = 0f, mass = 1f, radius = 0.5f)
        val outside = PhysicsBody3D(x = 14f, y = 0.5f, z = 0f, mass = 1f, radius = 0.5f)

        val count =
            PhysicsEngine3D.applyRadialShockwave(
                originX = 0f,
                originY = 0f,
                originZ = 0f,
                blastRadius = 10f,
                peakImpulse = 24f,
                liftBias = 0.45f,
                bodies = listOf(near, mid, outside),
            )

        assertEquals("Only bodies within blastRadius should be affected", 2, count)
        val nearSpeed = sqrt(near.vx * near.vx + near.vy * near.vy + near.vz * near.vz)
        val midSpeed = sqrt(mid.vx * mid.vx + mid.vy * mid.vy + mid.vz * mid.vz)
        val outSpeed = sqrt(outside.vx * outside.vx + outside.vy * outside.vy + outside.vz * outside.vz)
        assertTrue("Near body must receive stronger impulse than mid body", nearSpeed > midSpeed * 2.0f)
        assertTrue("Blast must push near body outward (+X) and upward (+Y)", near.vx > 0f && near.vy > 0f)
        assertEquals("Body outside blastRadius must receive zero impulse", 0f, outSpeed, 1e-5f)
    }

    @Test
    fun destructibleDebrisFragment_tumblesBouncesAndSettlesWithFriction() {
        val flatGround: (Float, Float) -> Float = { _, _ -> 0f }
        val frag =
            PhysicsDebrisFragment(
                body =
                    PhysicsBody3D(
                        x = 0f,
                        y = 3.0f,
                        z = 0f,
                        vx = 6.0f,
                        vy = 5.0f,
                        vz = 2.0f,
                        angVelX = 240f,
                        angVelY = 180f,
                        angVelZ = -200f,
                        radius = 0.25f,
                        airDrag = 0.15f,
                        restitution = 0.45f,
                        groundFriction = 0.7f,
                    ),
                scaleX = 0.3f,
                scaleY = 0.3f,
                scaleZ = 0.3f,
                r = 0.4f,
                g = 0.3f,
                b = 0.2f,
                maxLifetime = 3.5f,
            )

        var bounced = false
        var prevVy = frag.body.vy
        repeat(180) {
            PhysicsEngine3D.stepDebrisFragment(frag, 1f / 60f, heightSampler = flatGround)
            if (prevVy < 0f && frag.body.vy > 0.5f) bounced = true
            prevVy = frag.body.vy
        }

        assertTrue("Debris fragment should bounce on ground impact", bounced)
        assertTrue("Debris fragment should have tumbled in rotation", abs(frag.body.pitchDeg) > 45f)
        assertTrue("Debris fragment should eventually settle onto ground", frag.body.grounded)
        assertTrue("Ground friction should slow horizontal slide", abs(frag.body.vx) < 1.0f)
        assertFalse("Debris should not yet be expired at 3.0s", frag.isExpired)
    }
}

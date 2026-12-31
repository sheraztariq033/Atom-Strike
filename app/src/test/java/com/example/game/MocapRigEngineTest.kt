package com.example.game

import com.example.data.EnemyArchetype
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class MocapRigEngineTest {
    @Test
    fun profileMapping_coversAllEnemyArchetypes() {
        for (archetype in EnemyArchetype.entries) {
            val profile = MocapRigProfile.forArchetype(archetype)
            if (archetype.isAerial) {
                assertEquals(MocapRigProfile.AERIAL_HOVER, profile)
            } else {
                assertTrue(profile.strideLength > 0f)
                assertTrue(profile.thighLength > 0f && profile.shinLength > 0f)
            }
        }
    }

    @Test
    fun cmuLocomotionCurves_producePelvisBounceSwaySpineCounterRotationAndHydraulicDip() {
        val humanoidRig = MocapRigState(MocapRigProfile.CMU_HUMANOID_WALK)
        val mechRig = MocapRigState(MocapRigProfile.CMU_MECH_HYDRAULIC)

        var maxHumanoidBounce = 0f
        var maxHumanoidSway = 0f
        var maxSpineYaw = 0f
        var maxArmSwing = 0f
        var sawHydraulicDip = false

        var x = 0f
        val z = -10f
        repeat(60) {
            x += 0.06f
            MocapRigEngine.stepMocapRig(
                rig = humanoidRig,
                worldX = x,
                worldY = 0f,
                worldZ = z,
                yawRad = 1.57f,
                vx = 3.6f,
                vz = 0f,
                dt = 1f / 60f,
                terrainHeight = { _, _ -> 0f },
            )
            maxHumanoidBounce = maxOf(maxHumanoidBounce, abs(humanoidRig.pelvisBounceY))
            maxHumanoidSway = maxOf(maxHumanoidSway, abs(humanoidRig.pelvisSwayX))
            maxSpineYaw = maxOf(maxSpineYaw, abs(humanoidRig.spineCounterYawDeg))
            maxArmSwing = maxOf(maxArmSwing, abs(humanoidRig.leftArmSwingDeg))

            MocapRigEngine.stepMocapRig(
                rig = mechRig,
                worldX = x,
                worldY = 0f,
                worldZ = z,
                yawRad = 1.57f,
                vx = 2.4f,
                vz = 0f,
                dt = 1f / 60f,
                terrainHeight = { _, _ -> 0f },
            )
            if (mechRig.hydraulicCompressionY < -0.01f) {
                sawHydraulicDip = true
            }
        }

        assertTrue("Humanoid pelvis bounce should oscillate", maxHumanoidBounce > 0.03f)
        assertTrue("Humanoid pelvis sway should oscillate", maxHumanoidSway > 0.02f)
        assertTrue("Spine counter-rotation should oppose pelvis yaw", maxSpineYaw > 4f)
        assertTrue("Arms should counter-swing during locomotion", maxArmSwing > 12f)
        assertTrue("Hydraulic mech stride should produce stance compression dip", sawHydraulicDip)
    }

    @Test
    fun strictFootPlanting_locksPlantedFootWithZeroHorizontalSlidingDuringStancePhase() {
        val rig = MocapRigState(MocapRigProfile.CMU_HUMANOID_WALK, gaitCycle = 0.2f)
        val flatGround: (Float, Float) -> Float = { _, _ -> 1.5f }

        // Initialize planted stance
        MocapRigEngine.stepMocapRig(rig, 0f, 1.5f, 0f, 0f, 0f, 2.5f, 1f / 60f, terrainHeight = flatGround)
        assertTrue("Left foot should start planted in stance phase", rig.leftFoot.isPlanted)
        val pinnedX = rig.leftFoot.pinnedX
        val pinnedY = rig.leftFoot.pinnedY
        val pinnedZ = rig.leftFoot.pinnedZ
        assertEquals("Planted foot Y must lock onto terrain height", 1.5f, pinnedY, 0.001f)

        // Advance body forward while left foot remains in stance phase (phase < PI)
        var bodyZ = 0f
        repeat(8) {
            bodyZ += 0.04f
            MocapRigEngine.stepMocapRig(rig, 0f, 1.5f, bodyZ, 0f, 0f, 2.4f, 1f / 60f, terrainHeight = flatGround)
            if (rig.leftFoot.isPlanted) {
                assertEquals("Zero X sliding during stance phase", pinnedX, rig.leftFoot.currentX, 0.0001f)
                assertEquals("Zero Y sliding during stance phase", pinnedY, rig.leftFoot.currentY, 0.0001f)
                assertEquals("Zero Z sliding during stance phase", pinnedZ, rig.leftFoot.currentZ, 0.0001f)
            }
        }
    }

    @Test
    fun twoBoneLegIk_solvesValidKneeFlexionAndClampsOutOfReachTargets() {
        val reachable = MocapRigEngine.solveTwoBoneLegIk(0.35f, 0.95f, thighLength = 0.65f, shinLength = 0.60f)
        assertFalse("Reachable foot target should not clamp", reachable.reachClamped)
        assertTrue("Knee flexion should be positive and anatomical", reachable.kneeFlexDeg in 5f..135f)

        val stretched = MocapRigEngine.solveTwoBoneLegIk(1.8f, 1.8f, thighLength = 0.65f, shinLength = 0.60f)
        assertTrue("Out-of-reach target should report reachClamped", stretched.reachClamped)
        assertTrue("Stretched knee angle should be near straight", stretched.kneeFlexDeg < 20f)
    }

    @Test
    fun followThrough_reactsToAccelerationAndImpactRecoilThenDampsToRest() {
        val ft = FollowThroughState()
        MocapRigEngine.stepFollowThrough(ft, vx = 0f, vz = 0f, yawRad = 0f, dt = 0.016f)
        // Sudden forward acceleration produces backward pitch lag
        MocapRigEngine.stepFollowThrough(ft, vx = 0f, vz = 12f, yawRad = 0f, dt = 0.016f)
        assertTrue("Sudden acceleration should induce torso follow-through velocity", abs(ft.torsoLagPitchVel) > 1f)

        MocapRigEngine.applyImpactRecoil(ft, impulsePitchVel = -80f, impulseRollVel = 40f, weaponKick = 1.0f)
        MocapRigEngine.stepFollowThrough(ft, vx = 0f, vz = 12f, yawRad = 0f, dt = 0.016f)
        assertTrue("Impact recoil should displace torso pitch lag", abs(ft.torsoLagPitchDeg) > 0.5f)
        assertTrue("Impact recoil should displace weapon recoil lag", abs(ft.weaponRecoilLag) > 0.05f)

        // Constant velocity allows spring-damper to settle smoothly back toward 0
        repeat(180) {
            MocapRigEngine.stepFollowThrough(ft, vx = 0f, vz = 12f, yawRad = 0f, dt = 1f / 60f)
        }
        assertTrue("Torso follow-through should damp back to neutral", abs(ft.torsoLagPitchDeg) < 0.2f)
        assertTrue("Weapon recoil should damp back to neutral", abs(ft.weaponRecoilLag) < 0.05f)
    }

    @Test
    fun verletClothChain_reactsToCrosswindPreservesSegmentLengthsAndNeverClipsTerrain() {
        val cloth = ClothChainState.createChain(anchorX = 0f, anchorY = 1.2f, anchorZ = 0f, nodeCount = 5, segmentLength = 0.45f)
        val crosswind = Vec3(8.5f, 0f, -3.2f)
        val terrainFloor: (Float, Float) -> Float = { _, _ -> 0.5f }

        repeat(90) {
            MocapRigEngine.stepClothChain(
                cloth = cloth,
                anchorX = 0f,
                anchorY = 1.2f,
                anchorZ = 0f,
                wind = crosswind,
                dt = 1f / 60f,
                terrainHeight = terrainFloor,
            )
        }

        val tail = cloth.nodes.last()
        assertTrue("Cloth tail should deflect downwind in +X", tail.x > 0.4f)
        for (i in 1 until cloth.nodes.size) {
            val n = cloth.nodes[i]
            assertTrue("Cloth node $i must stay above terrain floor", n.y >= 0.57f)
            val prev = cloth.nodes[i - 1]
            val dx = n.x - prev.x
            val dy = n.y - prev.y
            val dz = n.z - prev.z
            val segDist = sqrt(dx * dx + dy * dy + dz * dz)
            assertEquals("Verlet distance constraint must preserve segment length", cloth.segmentLength, segDist, 0.08f)
        }
    }
}

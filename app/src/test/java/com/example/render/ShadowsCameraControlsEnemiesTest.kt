package com.example.render

import com.example.data.DefenseShip
import com.example.data.EnemyArchetype
import com.example.data.SiloSkin
import com.example.game.EnemyUnit
import com.example.game.MocapRigProfile
import com.example.game.MocapRigState
import com.example.game.ModularBaseState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShadowsCameraControlsEnemiesTest {
    @Test
    fun shadowPcfKernel_usesTightCohesive3x3KernelWithoutWideGhostOffsets() {
        assertFalse(
            "Terrain shader must not use wide 2.20-texel sparse ghost PCF offsets",
            GlShaders.TERRAIN_FRAGMENT.contains("2.20"),
        )
        assertFalse(
            "Entity shader must not use wide 2.20-texel sparse ghost PCF offsets",
            GlShaders.ENTITY_FRAGMENT.contains("2.20"),
        )
        assertTrue(
            "Shadow PCF should use tight 0.75-texel step for cohesive soft shadows",
            GlShaders.TERRAIN_FRAGMENT.contains("uShadowTexelSize * 0.75"),
        )
    }

    @Test
    fun fireAndTransientBuckets_neverCastShadows_whileSolidModelsDo() {
        val builder = Model3dBatchBuilder()
        assertFalse(
            "MISSILE_WARHEAD (fire/projectile) must never cast shadows",
            builder.bucketFor(ModelAssetId.MISSILE_WARHEAD).castsShadow,
        )
        assertFalse(
            "DEBRIS_FRAGMENT (transient shrapnel/sparks) must never cast shadows",
            builder.bucketFor(ModelAssetId.DEBRIS_FRAGMENT).castsShadow,
        )
        for (asset in ModelAssetId.entries) {
            if (asset != ModelAssetId.MISSILE_WARHEAD && asset != ModelAssetId.DEBRIS_FRAGMENT) {
                assertTrue(
                    "${asset.name} solid 3D model must cast a single cohesive shadow",
                    builder.bucketFor(asset).castsShadow,
                )
            }
        }
    }

    @Test
    fun all21EnemyArchetypes_mapToDedicatedSculptedEnemyModelsWithoutFragmentingIntoProps() {
        val builder = Model3dBatchBuilder()
        for (archetype in EnemyArchetype.entries) {
            val asset = Model3dBatchBuilder.modelForArchetype(archetype)
            assertTrue(
                "${archetype.name} must map to an ENEMY_* model, got ${asset.name}",
                asset.name.startsWith("ENEMY_"),
            )
        }

        // Verify a bipedal cyborg with an active CMU mocap rig emits exactly 1 cohesive enemy instance
        // (and 0 missile/bastion/turret/debris fragments!)
        val trooper =
            EnemyUnit(
                id = 7,
                archetype = EnemyArchetype.CYBORG_TROOPER,
                x = 0f,
                y = 0.5f,
                z = -20f,
                yaw = 0f,
                hp = 100f,
                maxHp = 100f,
                mocapRig = MocapRigState(MocapRigProfile.CMU_HUMANOID_WALK),
            )
        builder.collectFrame(
            selectedShip = DefenseShip.VANGUARD_SILO,
            selectedSkin = SiloSkin.DESERT_VANGUARD,
            modularBaseState = ModularBaseState(),
            siloRecoil = 0f,
            leftTurretYaw = 0f,
            rightTurretYaw = 0f,
            worldTime = 1.5f,
            enemies = listOf(trooper),
            missiles = emptyList(),
            debrisFragments = emptyList(),
        )
        assertEquals(1, builder.bucketFor(ModelAssetId.ENEMY_CYBORG_MECH).instanceCount)
        assertEquals(0, builder.bucketFor(ModelAssetId.MISSILE_WARHEAD).instanceCount)
        assertEquals(0, builder.bucketFor(ModelAssetId.DEBRIS_FRAGMENT).instanceCount)
        // Only the stronghold's own 1 bastion and 2 turrets should be present
        assertEquals(1, builder.bucketFor(ModelAssetId.STRONGHOLD_BASTION).instanceCount)
        assertEquals(2, builder.bucketFor(ModelAssetId.STRONGHOLD_TURRET).instanceCount)
    }

    @Test
    fun orbitCameraController_adoptOrientationPreservesFull360DemoFacingWithoutSnapBack() {
        val controller = OrbitCameraController()
        controller.adoptOrientation(yawOffsetDeg = 135f, pitchOffsetDeg = 8f, zoomScale = 1.0f)
        assertEquals(135f, controller.currentYawOffsetDeg, 0.01f)
        assertEquals(8f, controller.currentPitchOffsetDeg, 0.01f)

        controller.adoptOrientation(yawOffsetDeg = -142f, pitchOffsetDeg = -5f, zoomScale = 1.0f)
        assertEquals(-142f, controller.currentYawOffsetDeg, 0.01f)
        assertEquals(-5f, controller.currentPitchOffsetDeg, 0.01f)

        // Wrapping beyond 180 should normalize smoothly into [-180, 180]
        controller.adoptOrientation(yawOffsetDeg = 210f, pitchOffsetDeg = 0f, zoomScale = 1.0f)
        assertEquals(-150f, controller.currentYawOffsetDeg, 0.01f)
    }
}

package com.example.render

import com.example.game.AtmosphereParams
import com.example.game.DebrisParticle
import com.example.game.SpeedRailRibbon
import com.example.game.VfxLayerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AaaRealismPipelineTest {
    @Test
    fun glShaders_includeProceduralPbrNoiseAoSssHdriRimSoftPcfPlanarReflectionsVolumetricsMotionBlurAndColorGrade() {
        // 1. Procedural PBR + SSS + Rim Light + HDRI IBL + 9-tap Soft PCF in entity shaders
        for ((name, src) in listOf(
            "ENTITY_FRAGMENT" to GlShaders.ENTITY_FRAGMENT,
            "STATIC_ENTITY_FRAGMENT" to GlShaders.STATIC_ENTITY_FRAGMENT,
        )) {
            assertTrue("$name must include procedural FBM noise", src.contains("pbrFbm("))
            assertTrue("$name must include HDRI IBL sampling", src.contains("sampleHdriEnvironment("))
            assertTrue("$name must include Fresnel rim lighting", src.contains("computeRimLight("))
            assertTrue("$name must include subsurface scattering (SSS)", src.contains("computeSubsurfaceScattering("))
            assertTrue("$name must include 9-tap soft PCF shadow filter", src.contains("lit / 9.0"))
        }
        assertTrue(
            "STATIC_ENTITY_FRAGMENT must declare uReflectionAlpha for planar floor reflections",
            GlShaders.STATIC_ENTITY_FRAGMENT.contains("uniform float uReflectionAlpha;"),
        )

        // 2. HDRI Sky dome with procedural clouds and sun corona
        assertTrue("SKY_FRAGMENT must include procedural cloud noise", GlShaders.SKY_FRAGMENT.contains("skyNoise("))
        assertTrue("SKY_FRAGMENT must include HDRI sun disc", GlShaders.SKY_FRAGMENT.contains("smoothstep(0.036, 0.012, dist)"))

        // 3. Planar reflections on wet/metallic floors in terrain shader
        assertTrue("TERRAIN_FRAGMENT must declare uFloorWetness", GlShaders.TERRAIN_FRAGMENT.contains("uniform float uFloorWetness;"))
        assertTrue("TERRAIN_FRAGMENT must compute planar reflection", GlShaders.TERRAIN_FRAGMENT.contains("planarMirror"))

        // 4. Volumetric light shafts, motion blur, and cohesive cinematic color grade in composite shader
        val comp = GlShaders.COMPOSITE_FRAGMENT
        assertTrue("COMPOSITE_FRAGMENT must declare uVolumetricStrength", comp.contains("uniform float uVolumetricStrength;"))
        assertTrue("COMPOSITE_FRAGMENT must declare uMotionBlurVec", comp.contains("uniform vec2 uMotionBlurVec;"))
        assertTrue("COMPOSITE_FRAGMENT must apply cinematic color grade", comp.contains("applyCinematicColorGrade("))
    }

    @Test
    fun vfxBatchBuilder_packsContactSparksSmokeTrailsAndSpeedRailRibbons() {
        val spark =
            DebrisParticle(
                x = 1f,
                y = 2f,
                z = 3f,
                vx = 10f,
                vy = 8f,
                vz = 0f,
                size = 0.15f,
                r = 1f,
                g = 0.8f,
                b = 0.3f,
                lifetime = 0.4f,
                elapsed = 0.05f,
                layerKind = VfxLayerKind.CONTACT_SPARK,
            )
        val smoke =
            DebrisParticle(
                x = 0f,
                y = 1f,
                z = 0f,
                vx = 0.5f,
                vy = 1.2f,
                vz = 0f,
                size = 0.4f,
                r = 0.3f,
                g = 0.3f,
                b = 0.32f,
                lifetime = 1.0f,
                elapsed = 0.5f,
                layerKind = VfxLayerKind.SMOKE_TRAIL,
            )
        val buf =
            ByteBuffer
                .allocateDirect(4 * VfxBatchBuilder.PARTICLE_INSTANCE_FLOATS * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()

        val packed = VfxBatchBuilder.packParticleAndDustInstances(listOf(spark, smoke), emptyArray(), AtmosphereParams(), buf)
        assertEquals(2, packed)
        // Spark (index 0): stretched Y scale > X scale, high coreGlow (1.0)
        val sparkScaleX = buf.get(3)
        val sparkScaleY = buf.get(4)
        val sparkCoreGlow = buf.get(10)
        assertTrue("Contact spark should stretch along velocity", sparkScaleY > sparkScaleX * 1.5f)
        assertEquals(1.0f, sparkCoreGlow, 0.001f)

        // Smoke (index 1): expanded scale and soft low coreGlow (0.05)
        val smokeOffset = VfxBatchBuilder.PARTICLE_INSTANCE_FLOATS
        val smokeScaleX = buf.get(smokeOffset + 3)
        val smokeCoreGlow = buf.get(smokeOffset + 10)
        assertTrue("Smoke trail puff should expand as it ages", smokeScaleX > smoke.size)
        assertEquals(0.05f, smokeCoreGlow, 0.001f)

        // Subtle speed rails
        val rails =
            listOf(
                SpeedRailRibbon(0f, 1f, 0f, 4f, 1.5f, -3f, 0.8f, 0.9f, 1.0f, width = 0.2f, maxAlpha = 0.38f, duration = 0.24f),
            )
        val ribbonBuf =
            ByteBuffer
                .allocateDirect(VfxBatchBuilder.RIBBON_VERTICES_PER_MISSILE * VfxBatchBuilder.RIBBON_VERTEX_FLOATS * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
        val packedRails = VfxBatchBuilder.packSpeedRailRibbons(rails, camX = 0f, camY = 16f, camZ = 26f, outBuffer = ribbonBuf)
        assertEquals(1, packedRails)
        assertEquals(VfxBatchBuilder.RIBBON_VERTICES_PER_MISSILE * VfxBatchBuilder.RIBBON_VERTEX_FLOATS, ribbonBuf.limit())
    }

    @Test
    fun orbitCameraController_smoothlyOrbitsClampsBoundsProducesMotionBlurAndRespectsReducedMotion() {
        val controller = OrbitCameraController()
        val basePose = AtomStrikeRenderer.CameraPose(0f, 16f, 26.6f, 0f, 0.7f, -6.8f)

        controller.applyOrbitDrag(deltaX = 500f, deltaY = -300f)
        controller.applyPinchZoom(scaleFactor = 1.25f)
        assertTrue(controller.targetYawOffsetDeg <= OrbitCameraController.MAX_YAW_DEG)
        assertTrue(controller.targetPitchOffsetDeg >= OrbitCameraController.MIN_PITCH_DEG)
        assertTrue(controller.targetZoomScale in OrbitCameraController.MIN_ZOOM_SCALE..OrbitCameraController.MAX_ZOOM_SCALE)

        controller.step(dt = 0.016f, reducedMotion = false)
        assertTrue("Active orbit drag should emit non-zero motion blur velocity", controller.motionBlurVelX > 0f)
        assertTrue(controller.isOrbited)

        val orbited = controller.applyToPose(basePose)
        assertTrue("Orbit should shift camera eye X", orbited.eyeX > 0.5f)
        assertTrue("Orbit must preserve minimum ground clearance", orbited.eyeY >= 4.2f)

        // Reduced motion disables motion blur immediately and snaps smoothly
        controller.resetOrbit()
        controller.step(dt = 0.016f, reducedMotion = true)
        assertEquals(0f, controller.motionBlurVelX, 0.0001f)
        assertEquals(0f, controller.motionBlurVelY, 0.0001f)
        assertFalse(controller.isOrbited)
    }
}

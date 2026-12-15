package com.example.render

import kotlin.math.abs
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlShadersTest {

    @Test
    fun terrainFragment_guardsCliffFetchAndUsesExplicitGradients() {
        val src = GlShaders.TERRAIN_FRAGMENT

        val ddxIdx = src.indexOf("dFdx(cliffUv)")
        val ddyIdx = src.indexOf("dFdy(cliffUv)")
        val branchIdx = src.indexOf("if (cliffFactor > 0.001)")
        val cliffSampleIdx = src.indexOf("textureGrad(uCliffTex, cliffUv, cliffDdx, cliffDdy)")
        val strataIdx = src.indexOf("strataTint")

        assertTrue("Expected dFdx(cliffUv) in TERRAIN_FRAGMENT", ddxIdx >= 0)
        assertTrue("Expected dFdy(cliffUv) in TERRAIN_FRAGMENT", ddyIdx >= 0)
        assertTrue("Expected cliffFactor branch guard in TERRAIN_FRAGMENT", branchIdx >= 0)
        assertTrue("Expected textureGrad(uCliffTex, ...) in TERRAIN_FRAGMENT", cliffSampleIdx > branchIdx)
        assertTrue("Expected strataTint inside cliffFactor branch", strataIdx > branchIdx)
        assertTrue("dFdx(cliffUv) must be computed before non-uniform cliffFactor branch", ddxIdx < branchIdx)
        assertTrue("dFdy(cliffUv) must be computed before non-uniform cliffFactor branch", ddyIdx < branchIdx)
        assertFalse("uCliffTex should not be sampled with implicit texture()", src.contains("texture(uCliffTex"))
    }

    @Test
    fun entityFragment_guardsArmorTextureFetchOnUniformTexMix() {
        val src = GlShaders.ENTITY_FRAGMENT

        val initIdx = src.indexOf("vec3 baseColor = uAlbedo;")
        val branchIdx = src.indexOf("if (uTexMix > 0.001)")
        val sampleIdx = src.indexOf("texture(uArmorTex, vUv * 1.4)")

        assertTrue("Expected baseColor initialized to uAlbedo", initIdx >= 0)
        assertTrue("Expected uTexMix uniform branch guard", branchIdx > initIdx)
        assertTrue("Expected uArmorTex fetch inside uTexMix guard", sampleIdx > branchIdx)
    }

    @Test
    fun terrainAndEntityFragments_useSquaredDistanceChecksInLoops() {
        val terrain = GlShaders.TERRAIN_FRAGMENT
        val entity = GlShaders.ENTITY_FRAGMENT

        // Crater loop in TERRAIN_FRAGMENT
        val craterLoop = terrain.substring(
            terrain.indexOf("for (int i = 0; i < 14; i++)"),
            terrain.indexOf("albedo *= (1.0 - scorch * 0.78);")
        )
        assertTrue("Crater loop should compute squared distance via dot()", craterLoop.contains("dot(diff, diff)"))
        assertTrue("Crater loop should use strict dSq < rSq check", craterLoop.contains("if (dSq < rSq)"))
        assertTrue("Crater loop should compute sqrt(dSq) inside bounds check", craterLoop.indexOf("sqrt(dSq)") > craterLoop.indexOf("if (dSq < rSq)"))
        assertFalse("Crater loop should not call length()", craterLoop.contains("length("))

        // Point-light loop in TERRAIN_FRAGMENT
        val terrainLightLoop = terrain.substring(
            terrain.indexOf("for (int i = 0; i < 8; i++)"),
            terrain.indexOf("color += craterEmissive;")
        )
        assertTrue("Terrain light loop should compute squared distance via dot()", terrainLightLoop.contains("dot(toL, toL)"))
        assertTrue("Terrain light loop should use strict dSq < rSq check", terrainLightLoop.contains("if (dSq < rSq)"))
        assertTrue("Terrain light loop should compute sqrt(dSq) inside bounds check", terrainLightLoop.indexOf("sqrt(dSq)") > terrainLightLoop.indexOf("if (dSq < rSq)"))
        assertTrue("Terrain light loop should preserve max(dist, 0.001)", terrainLightLoop.contains("max(dist, 0.001)"))
        assertTrue("Terrain light loop should preserve wrap lighting", terrainLightLoop.contains("max(dot(N, lDir), 0.08)"))
        assertFalse("Terrain light loop should not call length()", terrainLightLoop.contains("length("))

        // Point-light loop in ENTITY_FRAGMENT
        val entityLightLoop = entity.substring(
            entity.indexOf("for (int i = 0; i < 8; i++)"),
            entity.indexOf("color += uEmissive;")
        )
        assertTrue("Entity light loop should compute squared distance via dot()", entityLightLoop.contains("dot(toL, toL)"))
        assertTrue("Entity light loop should use strict dSq < rSq check", entityLightLoop.contains("if (dSq < rSq)"))
        assertTrue("Entity light loop should compute sqrt(dSq) inside bounds check", entityLightLoop.indexOf("sqrt(dSq)") > entityLightLoop.indexOf("if (dSq < rSq)"))
        assertTrue("Entity light loop should preserve max(dist, 0.001)", entityLightLoop.contains("max(dist, 0.001)"))
        assertFalse("Entity light loop should not call length()", entityLightLoop.contains("length("))

        val ndlGuardIdx = entityLightLoop.indexOf("if (ndl > 0.0)")
        assertTrue("Entity light loop should guard specular math with if (ndl > 0.0)", ndlGuardIdx >= 0)
        assertTrue("distributionGGX should be inside if (ndl > 0.0)", entityLightLoop.indexOf("distributionGGX(") > ndlGuardIdx)
        assertTrue("fresnelSchlick should be inside if (ndl > 0.0)", entityLightLoop.indexOf("fresnelSchlick(") > ndlGuardIdx)
    }

    @Test
    fun terrainAndEntityFragments_replacePowCallsWithAlgebraicMath() {
        val terrain = GlShaders.TERRAIN_FRAGMENT
        val entity = GlShaders.ENTITY_FRAGMENT

        assertFalse("TERRAIN_FRAGMENT should not use pow(..., vec3(2.2))", terrain.contains("vec3(2.2)"))
        assertFalse("ENTITY_FRAGMENT should not use pow(..., vec3(2.2))", entity.contains("vec3(2.2)"))
        assertFalse("ENTITY_FRAGMENT should not use pow(..., 5.0)", entity.contains(", 5.0)"))

        assertTrue("TERRAIN_FRAGMENT should define srgbToLinear helper", terrain.contains("vec3 srgbToLinear(vec3 c)"))
        assertTrue("ENTITY_FRAGMENT should define srgbToLinear helper", entity.contains("vec3 srgbToLinear(vec3 c)"))
        assertTrue("fresnelSchlick should compute fifth power via x2 * x2 * x", entity.contains("x2 * x2 * x"))

        // Inline ACES and gamma encoding moved to COMPOSITE_FRAGMENT for linear HDR pipeline
        assertFalse("SKY_FRAGMENT should output linear HDR without inline acesFilm", GlShaders.SKY_FRAGMENT.contains("acesFilm("))
        assertFalse("SKY_FRAGMENT should output linear HDR without inline gamma", GlShaders.SKY_FRAGMENT.contains("vec3(1.0 / 2.2)"))
        assertFalse("TERRAIN_FRAGMENT should output linear HDR without inline acesFilm", terrain.contains("acesFilm("))
        assertFalse("TERRAIN_FRAGMENT should output linear HDR without inline gamma", terrain.contains("vec3(1.0 / 2.2)"))
        assertFalse("ENTITY_FRAGMENT should output linear HDR without inline acesFilm", entity.contains("acesFilm("))
        assertFalse("ENTITY_FRAGMENT should output linear HDR without inline gamma", entity.contains("vec3(1.0 / 2.2)"))

        val composite = GlShaders.COMPOSITE_FRAGMENT
        assertTrue("COMPOSITE_FRAGMENT should apply acesFilm tone mapping", composite.contains("acesFilm(color)"))
        assertTrue("COMPOSITE_FRAGMENT should apply output gamma encoding", composite.contains("pow(color, vec3(1.0 / 2.2))"))
    }

    @Test
    fun terrainAndEntityShaders_sampleShadowMapWith4TapPcfAndSlopeBias() {
        for ((name, src) in listOf(
            "TERRAIN_FRAGMENT" to GlShaders.TERRAIN_FRAGMENT,
            "ENTITY_FRAGMENT" to GlShaders.ENTITY_FRAGMENT
        )) {
            assertTrue("$name should declare uShadowMap sampler", src.contains("uniform sampler2D uShadowMap;"))
            assertTrue("$name should define sampleShadowPCF", src.contains("float sampleShadowPCF("))
            assertTrue("$name should compute slope-scaled depth bias", src.contains("1.0 - cosTheta"))
            val tapCount = Regex("texture\\(uShadowMap,").findAll(src).count()
            assertEquals("$name should perform exactly 4-tap PCF shadow lookup", 4, tapCount)
        }
        assertTrue("TERRAIN_VERTEX should compute vLightSpacePos", GlShaders.TERRAIN_VERTEX.contains("uLightViewProj * vec4(aPos, 1.0)"))
        assertTrue("ENTITY_VERTEX should compute vLightSpacePos", GlShaders.ENTITY_VERTEX.contains("uLightViewProj * wp"))
        assertTrue("SHADOW_DEPTH_VERTEX should project via uLightViewProj", GlShaders.SHADOW_DEPTH_VERTEX.contains("uLightViewProj * (uModel * vec4(aPos, 1.0))"))
    }

    @Test
    fun terrainAndEntityShaders_bindProceduralPbrSurfaceMapsAndSkyscraperFacade() {
        val terrain = GlShaders.TERRAIN_FRAGMENT
        assertTrue("TERRAIN_FRAGMENT should bind uGroundSurfaceTex", terrain.contains("uniform sampler2D uGroundSurfaceTex;"))
        assertTrue("TERRAIN_FRAGMENT should bind uCliffSurfaceTex", terrain.contains("uniform sampler2D uCliffSurfaceTex;"))
        assertTrue(
            "TERRAIN_FRAGMENT should sample uCliffSurfaceTex with explicit gradients",
            terrain.contains("textureGrad(uCliffSurfaceTex, cliffUv, cliffDdx, cliffDdy)")
        )

        val entity = GlShaders.ENTITY_FRAGMENT
        assertTrue("ENTITY_FRAGMENT should bind uArmorSurfaceTex", entity.contains("uniform sampler2D uArmorSurfaceTex;"))
        assertTrue("ENTITY_FRAGMENT should define procedural skyscraper facade mode", entity.contains("uniform float uFacadeMode;"))
        assertTrue("ENTITY_FRAGMENT should generate mullions and window grid", entity.contains("mullionX") && entity.contains("isGlass"))
        assertTrue("ENTITY_FRAGMENT should add facadeEmissive for lit rooms", entity.contains("color += facadeEmissive;"))
    }

    @Test
    fun postProcessingAndWeatherShaders_haveValidEs300Contracts() {
        assertTrue(GlShaders.BLOOM_BRIGHT_FRAGMENT.contains("#version 300 es"))
        assertTrue(GlShaders.BLOOM_BRIGHT_FRAGMENT.contains("uThreshold"))
        assertTrue(GlShaders.BLOOM_BLUR_FRAGMENT.contains("#version 300 es"))
        assertTrue(GlShaders.BLOOM_BLUR_FRAGMENT.contains("uTexelStep"))
        assertTrue(GlShaders.COMPOSITE_FRAGMENT.contains("uBloomTex"))
        assertTrue(GlShaders.WEATHER_PARTICLE_VERTEX.contains("aInstancePosScale"))
        assertTrue(GlShaders.WEATHER_PARTICLE_VERTEX.contains("uParticleVel"))
        assertTrue(GlShaders.WEATHER_PARTICLE_FRAGMENT.contains("uAlpha"))
    }

    @Test
    fun algebraicMathHelpers_matchReferenceFunctions() {
        fun srgbToLinear(c: Double): Double =
            c * (c * (c * 0.305306011 + 0.682171111) + 0.012522278)

        fun pow5Algebraic(x: Double): Double {
            val x2 = x * x
            return x2 * x2 * x
        }

        assertEquals(0.0, srgbToLinear(0.0), 1e-9)
        assertEquals(1.0, srgbToLinear(1.0), 1e-5)

        for (i in 0..100) {
            val c = i / 100.0
            val approx = srgbToLinear(c)
            val exactSrgb = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
            val gamma22 = c.pow(2.2)
            assertTrue(
                "Cubic sRGB approximation diverged from IEC sRGB at c=$c: approx=$approx exactSrgb=$exactSrgb",
                abs(approx - exactSrgb) < 0.003
            )
            assertTrue(
                "Cubic sRGB approximation diverged from gamma 2.2 at c=$c: approx=$approx gamma22=$gamma22",
                abs(approx - gamma22) < 0.025
            )
            assertEquals(c.pow(5.0), pow5Algebraic(c), 1e-12)
        }
    }

    @Test
    fun strictSquaredDistanceGuard_rejectsZeroRadius() {
        val dSqAtOrigin = 0.0f
        val rSqZero = 0.0f * 0.0f
        assertFalse("Strict dSq < rSq must reject zero-radius lights/craters", dSqAtOrigin < rSqZero)
    }

    @Test
    fun staticEntityShaders_readPerVertexAttributesAndUseExplicitGradients() {
        val vs = GlShaders.STATIC_ENTITY_VERTEX
        val fs = GlShaders.STATIC_ENTITY_FRAGMENT

        assertTrue("STATIC_ENTITY_VERTEX must read aPos at location 0", vs.contains("layout(location = 0) in vec3 aPos;"))
        assertTrue("STATIC_ENTITY_VERTEX must read aNormal at location 1", vs.contains("layout(location = 1) in vec3 aNormal;"))
        assertTrue("STATIC_ENTITY_VERTEX must read aUv at location 2", vs.contains("layout(location = 2) in vec2 aUv;"))
        assertTrue("STATIC_ENTITY_VERTEX must read aAlbedo at location 3", vs.contains("layout(location = 3) in vec3 aAlbedo;"))
        assertTrue("STATIC_ENTITY_VERTEX must read aEmissive at location 4", vs.contains("layout(location = 4) in vec3 aEmissive;"))
        assertTrue("STATIC_ENTITY_VERTEX must read aMaterial at location 5", vs.contains("layout(location = 5) in vec3 aMaterial;"))
        assertFalse("STATIC_ENTITY_VERTEX must not declare uModel uniform", vs.contains("uModel"))

        val ddxIdx = fs.indexOf("dFdx(uvScaled)")
        val ddyIdx = fs.indexOf("dFdy(uvScaled)")
        val branchIdx = fs.indexOf("if (texMix > 0.001)")
        val sampleIdx = fs.indexOf("textureGrad(uArmorTex, uvScaled, uvDdx, uvDdy)")
        assertTrue("STATIC_ENTITY_FRAGMENT must compute dFdx before branch", ddxIdx in 0 until branchIdx)
        assertTrue("STATIC_ENTITY_FRAGMENT must compute dFdy before branch", ddyIdx in 0 until branchIdx)
        assertTrue("STATIC_ENTITY_FRAGMENT must sample uArmorTex via textureGrad inside texMix guard", sampleIdx > branchIdx)
        assertTrue("STATIC_ENTITY_FRAGMENT must normalize interpolated world normal", fs.contains("vec3 N = normalize(vNormal);"))
        assertTrue("STATIC_ENTITY_FRAGMENT must add vEmissive", fs.contains("color += vEmissive;"))
        assertTrue("STATIC_ENTITY_FRAGMENT must sample uArmorSurfaceTex via textureGrad inside texMix guard", fs.contains("textureGrad(uArmorSurfaceTex, uvScaled, uvDdx, uvDdy)"))
        assertTrue("STATIC_ENTITY_FRAGMENT must sample directional shadow map via sampleShadowPCF", fs.contains("sampleShadowPCF(vLightSpacePos, Ngeom, L)"))
        assertFalse("STATIC_ENTITY_FRAGMENT should output linear HDR without inline acesFilm", fs.contains("acesFilm("))
        assertFalse("STATIC_ENTITY_FRAGMENT should output linear HDR without inline gamma", fs.contains("vec3(1.0 / 2.2)"))
    }

    @Test
    fun staticShadowShaders_readWorldPosUvAndOpacityAttributes() {
        val vs = GlShaders.STATIC_SHADOW_VERTEX
        val fs = GlShaders.STATIC_SHADOW_FRAGMENT

        assertTrue("STATIC_SHADOW_VERTEX must read aPos at location 0", vs.contains("layout(location = 0) in vec3 aPos;"))
        assertTrue("STATIC_SHADOW_VERTEX must read aUv at location 1", vs.contains("layout(location = 1) in vec2 aUv;"))
        assertTrue("STATIC_SHADOW_VERTEX must read aOpacity at location 2", vs.contains("layout(location = 2) in float aOpacity;"))
        assertFalse("STATIC_SHADOW_VERTEX must not declare uModel uniform", vs.contains("uModel"))

        assertTrue("STATIC_SHADOW_FRAGMENT must read interpolated vOpacity", fs.contains("in float vOpacity;"))
        assertTrue("STATIC_SHADOW_FRAGMENT must scale alpha by vOpacity", fs.contains("(1.0 - smoothstep(0.15, 1.0, d)) * vOpacity"))
        assertFalse("STATIC_SHADOW_FRAGMENT must not declare uOpacity uniform", fs.contains("uOpacity"))
    }
}

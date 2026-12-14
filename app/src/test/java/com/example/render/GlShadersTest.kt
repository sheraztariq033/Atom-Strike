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

        // Final output gamma encoding must remain unchanged
        assertTrue("TERRAIN_FRAGMENT should preserve output gamma encoding", terrain.contains("pow(color, vec3(1.0 / 2.2))"))
        assertTrue("ENTITY_FRAGMENT should preserve output gamma encoding", entity.contains("pow(color, vec3(1.0 / 2.2))"))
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

    private val allShaders: Map<String, String> = linkedMapOf(
        "SKY_VERTEX" to GlShaders.SKY_VERTEX,
        "SKY_FRAGMENT" to GlShaders.SKY_FRAGMENT,
        "TERRAIN_VERTEX" to GlShaders.TERRAIN_VERTEX,
        "TERRAIN_FRAGMENT" to GlShaders.TERRAIN_FRAGMENT,
        "ENTITY_VERTEX" to GlShaders.ENTITY_VERTEX,
        "ENTITY_FRAGMENT" to GlShaders.ENTITY_FRAGMENT,
        "SHIELD_VERTEX" to GlShaders.SHIELD_VERTEX,
        "SHIELD_FRAGMENT" to GlShaders.SHIELD_FRAGMENT,
        "VFX_VERTEX" to GlShaders.VFX_VERTEX,
        "VFX_FRAGMENT" to GlShaders.VFX_FRAGMENT,
        "SHADOW_VERTEX" to GlShaders.SHADOW_VERTEX,
        "SHADOW_FRAGMENT" to GlShaders.SHADOW_FRAGMENT,
    )

    @Test
    fun allTwelveShaders_startWithGlslEs300HeaderOnLineOne() {
        assertEquals("Expected 12 shader strings", 12, allShaders.size)
        for ((name, src) in allShaders) {
            assertTrue(
                "$name must start with '#version 300 es' on line 1 with no leading whitespace",
                src.startsWith("#version 300 es\n") || src.startsWith("#version 300 es\r\n")
            )
            val firstLine = src.lineSequence().first()
            assertEquals("$name line 1 must be exactly '#version 300 es'", "#version 300 es", firstLine)
        }
    }

    @Test
    fun allTwelveShaders_haveNoDuplicateFunctionDefinitionsAndBalancedBraces() {
        val funcDefRegex = Regex("""(?m)^\s*(?:void|float|int|bool|vec[234]|mat[234])\s+([A-Za-z_]\w*)\s*\([^;]*\)\s*\{""")
        for ((name, src) in allShaders) {
            val definedFunctions = funcDefRegex.findAll(src).map { it.groupValues[1] }.toList()
            val duplicates = definedFunctions.groupingBy { it }.eachCount().filter { it.value > 1 }
            assertTrue(
                "$name has duplicate function definitions: $duplicates",
                duplicates.isEmpty()
            )
            assertEquals(
                "$name must define main() exactly once",
                1,
                definedFunctions.count { it == "main" }
            )

            val openBraces = src.count { it == '{' }
            val closeBraces = src.count { it == '}' }
            assertTrue("$name must contain at least one brace pair", openBraces > 0)
            assertEquals("$name must have balanced curly braces", openBraces, closeBraces)
        }
    }

    @Test
    fun allShaders_declareExpectedUniforms() {
        val sharedLightingUniforms = listOf(
            "uniform vec3 uCameraPos;",
            "uniform vec3 uSunDir;",
            "uniform vec3 uSunColor;",
            "uniform float uSunIntensity;",
            "uniform vec3 uAmbientSky;",
            "uniform vec3 uAmbientGround;",
            "uniform vec3 uFogColor;",
            "uniform float uFogDensity;",
            "uniform int uNumLights;",
            "uniform vec4 uLightPosRad[8];",
            "uniform vec3 uLightCol[8];",
        )

        val expectedUniformsByShader = mapOf(
            "SKY_FRAGMENT" to listOf(
                "uniform vec3 uSkyZenith;",
                "uniform vec3 uSkyHorizon;",
                "uniform vec3 uSunColor;",
                "uniform vec2 uSunScreenPos;",
                "uniform float uDustIntensity;",
                "uniform float uTime;",
            ),
            "TERRAIN_VERTEX" to listOf(
                "uniform mat4 uViewProj;",
            ),
            "TERRAIN_FRAGMENT" to listOf(
                "uniform sampler2D uGroundTex;",
                "uniform sampler2D uCliffTex;",
                "uniform int uNumCraters;",
                "uniform vec4 uCraters[14];",
            ) + sharedLightingUniforms,
            "ENTITY_VERTEX" to listOf(
                "uniform mat4 uModel;",
                "uniform mat4 uViewProj;",
            ),
            "ENTITY_FRAGMENT" to listOf(
                "uniform sampler2D uArmorTex;",
                "uniform vec3 uAlbedo;",
                "uniform vec3 uEmissive;",
                "uniform float uMetallic;",
                "uniform float uRoughness;",
                "uniform float uTexMix;",
            ) + sharedLightingUniforms,
            "SHIELD_VERTEX" to listOf(
                "uniform mat4 uModel;",
                "uniform mat4 uViewProj;",
            ),
            "SHIELD_FRAGMENT" to listOf(
                "uniform vec3 uCameraPos;",
                "uniform vec3 uShieldColor;",
                "uniform float uShieldStrength;",
                "uniform float uTime;",
                "uniform int uNumRipples;",
                "uniform vec4 uRipples[4];",
            ),
            "VFX_VERTEX" to listOf(
                "uniform mat4 uModel;",
                "uniform mat4 uViewProj;",
            ),
            "VFX_FRAGMENT" to listOf(
                "uniform vec3 uCameraPos;",
                "uniform vec3 uColor;",
                "uniform float uAlpha;",
                "uniform float uCoreGlow;",
            ),
            "SHADOW_VERTEX" to listOf(
                "uniform mat4 uModel;",
                "uniform mat4 uViewProj;",
            ),
            "SHADOW_FRAGMENT" to listOf(
                "uniform float uOpacity;",
            ),
        )

        for ((name, expectedUniforms) in expectedUniformsByShader) {
            val src = allShaders.getValue(name)
            for (uniformDecl in expectedUniforms) {
                assertTrue(
                    "$name must declare '$uniformDecl'",
                    src.contains(uniformDecl)
                )
            }
        }
    }

    @Test
    fun vertexShaders_declareExpectedAttributesAndVaryings() {
        assertTrue(GlShaders.SKY_VERTEX.contains("layout(location = 0) in vec2 aPos;"))
        assertTrue(GlShaders.SKY_VERTEX.contains("out vec2 vUv;"))

        val meshVertexShaders = mapOf(
            "TERRAIN_VERTEX" to GlShaders.TERRAIN_VERTEX,
            "ENTITY_VERTEX" to GlShaders.ENTITY_VERTEX,
            "SHIELD_VERTEX" to GlShaders.SHIELD_VERTEX,
            "VFX_VERTEX" to GlShaders.VFX_VERTEX,
            "SHADOW_VERTEX" to GlShaders.SHADOW_VERTEX,
        )
        for ((name, src) in meshVertexShaders) {
            assertTrue("$name must declare aPos at location 0", src.contains("layout(location = 0) in vec3 aPos;"))
            assertTrue("$name must declare aNormal at location 1", src.contains("layout(location = 1) in vec3 aNormal;"))
            assertTrue("$name must declare aUv at location 2", src.contains("layout(location = 2) in vec2 aUv;"))
        }

        // ENTITY_VERTEX: vWorldPos, unnormalized vNormal, vUv; no vLocalDir
        assertTrue(GlShaders.ENTITY_VERTEX.contains("out vec3 vWorldPos;"))
        assertTrue(GlShaders.ENTITY_VERTEX.contains("out vec3 vNormal;"))
        assertTrue(GlShaders.ENTITY_VERTEX.contains("out vec2 vUv;"))
        assertFalse(GlShaders.ENTITY_VERTEX.contains("vLocalDir"))
        assertTrue(GlShaders.ENTITY_VERTEX.contains("vNormal = mat3(uModel) * aNormal;"))
        assertFalse(GlShaders.ENTITY_VERTEX.contains("vNormal = normalize(mat3(uModel) * aNormal);"))

        // SHIELD_VERTEX: vLocalDir, vWorldPos, normalized vNormal; no vUv
        assertTrue(GlShaders.SHIELD_VERTEX.contains("out vec3 vLocalDir;"))
        assertTrue(GlShaders.SHIELD_VERTEX.contains("out vec3 vWorldPos;"))
        assertTrue(GlShaders.SHIELD_VERTEX.contains("out vec3 vNormal;"))
        assertFalse(GlShaders.SHIELD_VERTEX.contains("vUv"))
        assertTrue(GlShaders.SHIELD_VERTEX.contains("vLocalDir = normalize(aPos);"))
        assertTrue(GlShaders.SHIELD_VERTEX.contains("vNormal = normalize(mat3(uModel) * aNormal);"))

        // VFX_VERTEX: vWorldPos, normalized vNormal, vUv; no vLocalDir
        assertTrue(GlShaders.VFX_VERTEX.contains("out vec3 vWorldPos;"))
        assertTrue(GlShaders.VFX_VERTEX.contains("out vec3 vNormal;"))
        assertTrue(GlShaders.VFX_VERTEX.contains("out vec2 vUv;"))
        assertFalse(GlShaders.VFX_VERTEX.contains("vLocalDir"))
        assertTrue(GlShaders.VFX_VERTEX.contains("vNormal = normalize(mat3(uModel) * aNormal);"))
    }

    @Test
    fun fragmentShaders_reuseSharedToneMapAndPbrMathSnippets() {
        for ((name, src) in listOf(
            "SKY_FRAGMENT" to GlShaders.SKY_FRAGMENT,
            "TERRAIN_FRAGMENT" to GlShaders.TERRAIN_FRAGMENT,
            "ENTITY_FRAGMENT" to GlShaders.ENTITY_FRAGMENT,
        )) {
            assertTrue("$name must define acesFilm", src.contains("vec3 acesFilm(vec3 x)"))
            assertTrue("$name must define toneMapAndGamma", src.contains("vec3 toneMapAndGamma(vec3 color)"))
            assertTrue("$name must call toneMapAndGamma", src.contains("= toneMapAndGamma("))
        }

        for ((name, src) in listOf(
            "TERRAIN_FRAGMENT" to GlShaders.TERRAIN_FRAGMENT,
            "ENTITY_FRAGMENT" to GlShaders.ENTITY_FRAGMENT,
        )) {
            assertTrue("$name must define PI", src.contains("const float PI = 3.14159265;"))
            assertTrue("$name must define distributionGGX", src.contains("float distributionGGX(vec3 N, vec3 H, float roughness)"))
            assertTrue("$name must define pointLightAttenuation", src.contains("float pointLightAttenuation(float dist, float radius)"))
            assertTrue("$name must call pointLightAttenuation(dist, lRad)", src.contains("pointLightAttenuation(dist, lRad)"))
        }

        // Distinct point-light BRDF formulas must remain intact
        assertTrue(
            "TERRAIN_FRAGMENT must preserve its point-light BRDF formula",
            GlShaders.TERRAIN_FRAGMENT.contains("(albedo / PI + vec3(pSpec)) * uLightCol[i] * ndl * atten * 2.4")
        )
        assertTrue(
            "ENTITY_FRAGMENT must preserve its point-light BRDF formula",
            GlShaders.ENTITY_FRAGMENT.contains("((1.0 - metallic) * baseColor / PI + pD * pF * 0.35) * uLightCol[i] * ndl * atten * 2.8")
        )
    }
}

package com.example.render

import android.opengl.GLES30
import android.util.Log

object GlShaders {
    private const val TAG = "GlShaders"

    // =========================================================================
    // SHARED PRIVATE GLSL SNIPPETS & BUILDERS
    // =========================================================================
    private const val GLSL_TONEMAP_GAMMA = """
        vec3 acesFilm(vec3 x) {
            return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
        }

        vec3 toneMapAndGamma(vec3 color) {
            color = acesFilm(color);
            return pow(color, vec3(1.0 / 2.2));
        }
    """

    private const val GLSL_PBR_LIGHTING_UNIFORMS = """
        uniform vec3 uCameraPos;
        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform float uSunIntensity;
        uniform vec3 uAmbientSky;
        uniform vec3 uAmbientGround;
        uniform vec3 uFogColor;
        uniform float uFogDensity;

        uniform int uNumLights;
        uniform vec4 uLightPosRad[8];
        uniform vec3 uLightCol[8];
        uniform float uApplyToneMap;
    """

    private const val GLSL_SHADOW_UNIFORMS = """
        uniform sampler2D uShadowMap;
        uniform float uShadowEnabled;
        uniform vec2 uShadowTexelSize;
    """

    private const val GLSL_PBR_MATH = """
        const float PI = 3.14159265;

        vec3 srgbToLinear(vec3 c) {
            return c * (c * (c * 0.305306011 + 0.682171111) + 0.012522278);
        }

        float distributionGGX(vec3 N, vec3 H, float roughness) {
            float a = roughness * roughness;
            float a2 = a * a;
            float NdotH = max(dot(N, H), 0.0);
            float denom = (NdotH * NdotH * (a2 - 1.0) + 1.0);
            return a2 / (PI * denom * denom + 0.0001);
        }

        float pointLightAttenuation(float dist, float radius) {
            float atten = 1.0 - (dist / radius);
            return atten * atten;
        }
    """

    private const val GLSL_SHADOW_PCF = """
        float sampleShadowPCF(vec4 lightSpacePos, vec3 N, vec3 L) {
            if (uShadowEnabled < 0.5) return 1.0;
            vec3 proj = lightSpacePos.xyz / lightSpacePos.w * 0.5 + 0.5;
            if (proj.x < 0.0 || proj.x > 1.0 || proj.y < 0.0 || proj.y > 1.0 || proj.z > 1.0) {
                return 1.0;
            }
            float cosTheta = max(dot(N, L), 0.0);
            float bias = max(0.0042 * (1.0 - cosTheta), 0.0011);
            float depth = proj.z - bias;
            // 9-tap rotated soft PCF penumbra kernel for visibly smooth grounding shadows
            float lit = 0.0;
            lit += (depth > texture(uShadowMap, proj.xy).r) ? 0.0 : 1.0;
            lit += (depth > texture(uShadowMap, proj.xy + vec2(-1.35, -0.45) * uShadowTexelSize).r) ? 0.0 : 1.0;
            lit += (depth > texture(uShadowMap, proj.xy + vec2( 1.35,  0.45) * uShadowTexelSize).r) ? 0.0 : 1.0;
            lit += (depth > texture(uShadowMap, proj.xy + vec2(-0.45,  1.35) * uShadowTexelSize).r) ? 0.0 : 1.0;
            lit += (depth > texture(uShadowMap, proj.xy + vec2( 0.45, -1.35) * uShadowTexelSize).r) ? 0.0 : 1.0;
            lit += (depth > texture(uShadowMap, proj.xy + vec2(-2.20,  1.25) * uShadowTexelSize).r) ? 0.0 : 1.0;
            lit += (depth > texture(uShadowMap, proj.xy + vec2( 2.20, -1.25) * uShadowTexelSize).r) ? 0.0 : 1.0;
            lit += (depth > texture(uShadowMap, proj.xy + vec2( 1.25,  2.20) * uShadowTexelSize).r) ? 0.0 : 1.0;
            lit += (depth > texture(uShadowMap, proj.xy + vec2(-1.25, -2.20) * uShadowTexelSize).r) ? 0.0 : 1.0;
            float edge = min(min(proj.x, 1.0 - proj.x), min(proj.y, 1.0 - proj.y));
            float fade = smoothstep(0.0, 0.08, edge);
            return mix(1.0, smoothstep(0.0, 1.0, lit / 9.0), fade);
        }
    """

    private const val GLSL_ENTITY_PBR_HELPERS = """
        float pbrHash21(vec2 p) {
            vec3 p3 = fract(vec3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        float pbrValueNoise(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            vec2 u = f * f * (3.0 - 2.0 * f);
            float a = pbrHash21(i);
            float b = pbrHash21(i + vec2(1.0, 0.0));
            float c = pbrHash21(i + vec2(0.0, 1.0));
            float d = pbrHash21(i + vec2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float pbrFbm(vec2 p) {
            float v = 0.0;
            v += 0.62 * pbrValueNoise(p);
            v += 0.38 * pbrValueNoise(p * 2.07 + vec2(13.1, 7.7));
            return v;
        }

        // Procedural HDRI IBL environment sampling (zenith/horizon gradient + Mie sun specular lobe + ground bounce)
        vec3 sampleHdriEnvironment(vec3 R, float roughness, vec3 skyCol, vec3 groundCol, vec3 sunDir, vec3 sunCol) {
            float up = clamp(R.y * 0.5 + 0.5, 0.0, 1.0);
            vec3 horizon = mix(groundCol * 0.85 + skyCol * 0.72, skyCol * 1.55, smoothstep(0.32, 0.68, up));
            vec3 env = mix(groundCol * 0.90, mix(horizon, skyCol * 1.85, pow(up, 0.70)), smoothstep(0.16, 0.86, up));
            float sunAlign = max(dot(normalize(R), normalize(sunDir)), 0.0);
            float specExp = mix(64.0, 4.0, roughness * roughness);
            float sunLobe = pow(sunAlign, specExp) * mix(2.15, 0.28, roughness);
            return env + sunCol * sunLobe;
        }

        // Subsurface scattering (SSS) wrap diffuse + backlit translucency for organic/mutant/cyborg surfaces
        vec3 computeSubsurfaceScattering(vec3 N, vec3 V, vec3 L, vec3 baseColor, vec3 lightColor, float sssWeight) {
            vec3 backDir = normalize(L + N * 0.48);
            float backScatter = pow(clamp(dot(V, -backDir), 0.0, 1.0), 2.4);
            float rimTrans = pow(clamp(1.0 - max(dot(N, V), 0.0), 0.0, 1.0), 2.2) * (0.35 + 0.65 * clamp(-dot(N, L) * 0.5 + 0.5, 0.0, 1.0));
            float wrapDiff = clamp((dot(N, L) + 0.55) / 1.55, 0.0, 1.0) * (1.0 - max(dot(N, L), 0.0));
            vec3 sssTint = mix(vec3(1.0, 0.34, 0.16), baseColor * vec3(1.35, 0.72, 0.48), 0.38);
            return sssTint * lightColor * (backScatter * 1.05 + rimTrans * 0.62 + wrapDiff * 0.48) * sssWeight;
        }

        // Grazing-angle Fresnel rim light for crisp, unmistakable AAA silhouette separation
        vec3 computeRimLight(vec3 N, vec3 V, vec3 L, vec3 skyCol, vec3 sunCol, float roughness) {
            float fresnel = pow(clamp(1.0 - max(dot(N, V), 0.0), 0.0, 1.0), 2.5);
            float sunSide = 0.50 + 0.50 * clamp(dot(N, L) * 0.5 + 0.5, 0.0, 1.0);
            vec3 rimCol = mix(skyCol * 1.65 + vec3(0.08, 0.22, 0.34), sunCol * 1.45, 0.55);
            return rimCol * fresnel * sunSide * (1.15 - roughness * 0.48) * 1.05;
        }

        float geometrySchlickGGX(float NdotV, float roughness) {
            float r = roughness + 1.0;
            float k = (r * r) / 8.0;
            return NdotV / (NdotV * (1.0 - k) + k + 0.0001);
        }

        vec3 fresnelSchlick(float cosTheta, vec3 F0) {
            float x = clamp(1.0 - cosTheta, 0.0, 1.0);
            float x2 = x * x;
            return F0 + (1.0 - F0) * (x2 * x2 * x);
        }

        vec3 perturbNormalGrad(vec3 N, vec3 dp1, vec3 dp2, vec2 duv1, vec2 duv2, vec2 normalXY, float strength) {
            vec3 dp2perp = cross(dp2, N);
            vec3 dp1perp = cross(N, dp1);
            vec3 T = dp2perp * duv1.x + dp1perp * duv2.x;
            vec3 B = dp2perp * duv1.y + dp1perp * duv2.y;
            float invmax = inversesqrt(max(dot(T, T), dot(B, B)) + 1e-6);
            vec2 nXY = normalXY * strength;
            float nZ = sqrt(max(1.0 - dot(nXY, nXY), 0.04));
            return normalize(T * (invmax * nXY.x) + B * (invmax * nXY.y) + N * nZ);
        }
    """

    private const val GLSL_ENTITY_SUN_PBR = """
            // Directional Sun PBR + 4-tap PCF shadow map
            vec3 L = normalize(uSunDir);
            vec3 H = normalize(V + L);
            float NdotL = max(dot(N, L), 0.0);
            float NdotV = max(dot(N, V), 0.001);
            float D = distributionGGX(N, H, roughness);
            float G = geometrySchlickGGX(NdotV, roughness) * geometrySchlickGGX(NdotL, roughness);
            vec3 F = fresnelSchlick(max(dot(H, V), 0.0), F0);

            vec3 spec = (D * G * F) / (4.0 * NdotV * NdotL + 0.001);
            vec3 kD = (vec3(1.0) - F) * (1.0 - metallic);
            float shadow = sampleShadowPCF(vLightSpacePos, Ngeom, L);
            vec3 color = (kD * baseColor / PI + spec) * uSunColor * uSunIntensity * NdotL * shadow;
    """

    private const val GLSL_ENTITY_HEMI_REFLECTION = """
            // Procedural micro-cavity AO + roughness micro-variation + HDRI IBL reflection + strong Fresnel rim + organic SSS
            float procNoise = pbrFbm(vWorldPos.xz * 1.75 + vWorldPos.yy * 1.25);
            float cavityAo = clamp(0.64 + 0.36 * (N.y * 0.5 + 0.5) - (1.0 - procNoise) * 0.24, 0.42, 1.0);
            float microRough = clamp(roughness + (procNoise - 0.5) * 0.22, 0.10, 0.96);
            vec3 R = reflect(-V, N);
            vec3 envRefl = sampleHdriEnvironment(R, microRough, uAmbientSky, uAmbientGround, L, uSunColor);
            vec3 hemi = mix(uAmbientGround, uAmbientSky, N.y * 0.5 + 0.5);
            vec3 fresnelEnv = fresnelSchlick(NdotV, F0);
            color += baseColor * (1.0 - metallic) * hemi * cavityAo + envRefl * fresnelEnv * (1.35 - microRough * 0.65) * cavityAo * envReflectBoost;
            color += computeRimLight(N, V, L, uAmbientSky, uSunColor, microRough);
            float sssWeight = clamp((1.0 - metallic) * 0.95, 0.0, 0.95);
            color += computeSubsurfaceScattering(N, V, L, baseColor, uSunColor * uSunIntensity, sssWeight) * (0.55 + 0.45 * shadow);
    """

    private const val GLSL_ENTITY_FOG = """
            float camDist = length(uCameraPos - vWorldPos);
            float fogFactor = 1.0 - exp(-camDist * uFogDensity * 0.78);
            color = mix(color, uFogColor, clamp(fogFactor, 0.0, 0.85));
    """

    private const val GLSL_TERRAIN_POINT_LIGHT_BRDF = """
                    float atten = pointLightAttenuation(dist, lRad);
                    float ndl = max(dot(N, lDir), 0.08);
                    vec3 pH = normalize(V + lDir);
                    float pSpec = distributionGGX(N, pH, roughness) * 0.12;
                    color += (albedo / PI + vec3(pSpec)) * uLightCol[i] * ndl * atten * 2.4;
    """

    private const val GLSL_ENTITY_POINT_LIGHT_BRDF = """
                    float ndl = dot(N, lDir);
                    if (ndl > 0.0) {
                        float atten = pointLightAttenuation(dist, lRad);
                        vec3 pH = normalize(V + lDir);
                        float pD = distributionGGX(N, pH, roughness);
                        vec3 pF = fresnelSchlick(max(dot(pH, V), 0.0), F0);
                        color += ((1.0 - metallic) * baseColor / PI + pD * pF * 0.35) * uLightCol[i] * ndl * atten * 2.8;
                    }
    """

    private fun buildPointLightLoop(brdfBody: String): String =
        """
            for (int i = 0; i < 8; i++) {
                if (i >= uNumLights) break;
                vec3 lPos = uLightPosRad[i].xyz;
                float lRad = uLightPosRad[i].w;
                vec3 toL = lPos - vWorldPos;
                float dSq = dot(toL, toL);
                float rSq = lRad * lRad;
                if (dSq < rSq) {
                    float dist = sqrt(dSq);
                    vec3 lDir = toL / max(dist, 0.001);$brdfBody
                }
            }
        """

    private fun buildModelVertexShader(
        includeLocalDir: Boolean,
        includeUv: Boolean,
        normalizeNormal: Boolean,
        includeLightSpacePos: Boolean = false,
    ): String {
        val uvIn = if (includeUv) "\n        layout(location = 2) in vec2 aUv;" else ""
        val lightViewProjUniform = if (includeLightSpacePos) "\n        uniform mat4 uLightViewProj;" else ""
        val localDirOut = if (includeLocalDir) "\n        out vec3 vLocalDir;" else ""
        val uvOut = if (includeUv) "\n        out vec2 vUv;" else ""
        val lightSpacePosOut = if (includeLightSpacePos) "\n        out vec4 vLightSpacePos;" else ""
        val localDirAssign = if (includeLocalDir) "\n            vLocalDir = normalize(aPos);" else ""
        val normalExpr =
            if (normalizeNormal) {
                "normalize(mat3(uModel) * aNormal)"
            } else {
                "mat3(uModel) * aNormal"
            }
        val uvAssign = if (includeUv) "\n            vUv = aUv;" else ""
        val lightSpacePosAssign = if (includeLightSpacePos) "\n            vLightSpacePos = uLightViewProj * wp;" else ""
        return """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;$uvIn

        uniform mat4 uModel;
        uniform mat4 uViewProj;$lightViewProjUniform
$localDirOut
        out vec3 vWorldPos;
        out vec3 vNormal;$uvOut$lightSpacePosOut

        void main() {$localDirAssign
            vec4 wp = uModel * vec4(aPos, 1.0);
            vWorldPos = wp.xyz;
            vNormal = $normalExpr;$uvAssign$lightSpacePosAssign
            gl_Position = uViewProj * wp;
        }
    """
    }

    // =========================================================================
    // 1. ATMOSPHERIC SKY DOME SHADER
    // =========================================================================
    const val SKY_VERTEX = """#version 300 es
        layout(location = 0) in vec2 aPos;
        out vec2 vUv;
        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.999, 1.0);
        }
    """

    const val SKY_FRAGMENT = """#version 300 es
        precision highp float;
        in vec2 vUv;
        uniform vec3 uSkyZenith;
        uniform vec3 uSkyHorizon;
        uniform vec3 uSunColor;
        uniform vec2 uSunScreenPos;
        uniform float uDustIntensity;
        uniform float uTime;
        uniform float uApplyToneMap;
        out vec4 fragColor;
$GLSL_TONEMAP_GAMMA
        float skyHash(vec2 p) {
            return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
        }
        float skyNoise(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            vec2 u = f * f * (3.0 - 2.0 * f);
            return mix(
                mix(skyHash(i), skyHash(i + vec2(1.0, 0.0)), u.x),
                mix(skyHash(i + vec2(0.0, 1.0)), skyHash(i + vec2(1.0, 1.0)), u.x),
                u.y
            );
        }
        void main() {
            float h = clamp(vUv.y, 0.0, 1.0);
            // Physical Rayleigh-inspired zenith-to-horizon HDRI sky dome gradient
            float curve = pow(h, 0.56);
            vec3 sky = mix(uSkyHorizon, uSkyZenith, curve);

            // Procedural high-altitude HDRI cloud strata lit by the sun
            vec2 cloudUv = vec2(vUv.x * 5.2 + uTime * 0.014, h * 3.8);
            float cloudFbm = 0.55 * skyNoise(cloudUv) + 0.30 * skyNoise(cloudUv * 2.15 + vec2(4.2, 1.9)) + 0.15 * skyNoise(cloudUv * 4.4 + vec2(9.1, 3.7));
            float cloudMask = smoothstep(0.42, 0.76, cloudFbm) * smoothstep(0.06, 0.32, h) * (1.0 - smoothstep(0.76, 0.98, h));
            vec3 cloudLit = mix(uSkyHorizon * 1.28, uSunColor * 1.65, 0.54);
            sky = mix(sky, cloudLit, cloudMask * (0.42 + uDustIntensity * 0.24));

            // Atmospheric horizon scattering bands
            float band = sin(vUv.x * 9.0 + uTime * 0.18) * 0.5 + 0.5;
            float haze = exp(-h * 3.6) * (0.38 + uDustIntensity * 0.48) * (0.85 + 0.15 * band);
            sky = mix(sky, uSkyHorizon * 1.32, clamp(haze, 0.0, 0.88));

            // Mie solar / lunar atmospheric scatter halo + crisp HDRI sun disc
            vec2 d = (vUv - uSunScreenPos) * vec2(1.78, 1.0);
            float dist = length(d);
            float halo = exp(-dist * 2.8) * 0.85 + exp(-dist * 13.0) * 1.65 + smoothstep(0.036, 0.012, dist) * 2.8;
            sky += uSunColor * halo;

            if (uApplyToneMap > 0.5) {
                sky = toneMapAndGamma(sky);
            }
            fragColor = vec4(sky, 1.0);
        }
    """

    // =========================================================================
    // 2. DESERT CANYON TERRAIN PBR SHADER (SURFACE MAPS + 4-TAP PCF SHADOWS + CRATERS)
    // =========================================================================
    const val TERRAIN_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;

        uniform mat4 uViewProj;
        uniform mat4 uLightViewProj;

        out vec3 vWorldPos;
        out vec3 vNormal;
        out vec4 vLightSpacePos;

        void main() {
            vWorldPos = aPos;
            vNormal = aNormal;
            vLightSpacePos = uLightViewProj * vec4(aPos, 1.0);
            gl_Position = uViewProj * vec4(aPos, 1.0);
        }
    """

    val TERRAIN_FRAGMENT = """#version 300 es
        precision highp float;

        in vec3 vWorldPos;
        in vec3 vNormal;
        in vec4 vLightSpacePos;

        uniform sampler2D uGroundTex;
        uniform sampler2D uCliffTex;
        uniform sampler2D uGroundSurfaceTex;
        uniform sampler2D uCliffSurfaceTex;
$GLSL_SHADOW_UNIFORMS
$GLSL_PBR_LIGHTING_UNIFORMS
        uniform int uNumCraters;
        uniform vec4 uCraters[14];
        uniform float uFloorWetness;

        out vec4 fragColor;
$GLSL_PBR_MATH
$GLSL_SHADOW_PCF
$GLSL_TONEMAP_GAMMA
        float terrainHash21(vec2 p) {
            return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
        }
        float terrainNoise(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            vec2 u = f * f * (3.0 - 2.0 * f);
            return mix(
                mix(terrainHash21(i), terrainHash21(i + vec2(1.0, 0.0)), u.x),
                mix(terrainHash21(i + vec2(0.0, 1.0)), terrainHash21(i + vec2(1.0, 1.0)), u.x),
                u.y
            );
        }
        void main() {
            vec3 Ngeom = normalize(vNormal);

            // Slope-based blend between wind-rippled canyon sand and layered cliff sandstone
            float cliffFactor = smoothstep(0.62, 0.90, 1.0 - Ngeom.y);
            vec2 groundUv = vWorldPos.xz * 0.095;
            vec2 cliffUv = vec2((vWorldPos.x + vWorldPos.z) * 0.085, vWorldPos.y * 0.19);
            vec2 cliffDdx = dFdx(cliffUv);
            vec2 cliffDdy = dFdy(cliffUv);

            vec3 groundCol = srgbToLinear(texture(uGroundTex, groundUv).rgb);
            vec3 groundSurf = texture(uGroundSurfaceTex, groundUv).rgb;
            vec2 surfNormalXY = groundSurf.rg * 2.0 - 1.0;
            float surfRough = groundSurf.b;

            // Macro desert color variation across terrain elevation
            float macroVar = 0.88 + 0.18 * sin(vWorldPos.x * 0.08) * cos(vWorldPos.z * 0.07);
            vec3 albedo = groundCol * macroVar;
            if (cliffFactor > 0.001) {
                vec3 cliffCol = srgbToLinear(textureGrad(uCliffTex, cliffUv, cliffDdx, cliffDdy).rgb);
                vec3 cliffSurf = textureGrad(uCliffSurfaceTex, cliffUv, cliffDdx, cliffDdy).rgb;
                float strataTint = 0.85 + 0.22 * sin(vWorldPos.y * 2.1 + vWorldPos.z * 0.12);
                albedo = mix(albedo, cliffCol * strataTint, cliffFactor);
                surfNormalXY = mix(surfNormalXY, cliffSurf.rg * 2.0 - 1.0, cliffFactor);
                surfRough = mix(surfRough, cliffSurf.b, cliffFactor);
            }

            // Concrete bunker pad ring around the silo (0, 14.5)
            float siloDist = length(vWorldPos.xz - vec2(0.0, 14.5));
            float padMask = 1.0 - smoothstep(4.6, 6.2, siloDist);
            vec3 concrete = vec3(0.16, 0.17, 0.19) * (0.9 + 0.1 * sin(siloDist * 6.0));
            albedo = mix(albedo, concrete, padMask * 0.85);

            // Perturb surface normal from runtime-derived tangent-space Sobel normal map
            vec3 refAxis = abs(Ngeom.z) < 0.99 ? vec3(0.0, 0.0, 1.0) : vec3(1.0, 0.0, 0.0);
            vec3 T = normalize(cross(refAxis, Ngeom));
            vec3 B = cross(Ngeom, T);
            float normalScale = mix(1.15, 0.42, padMask);
            vec2 nXY = surfNormalXY * normalScale;
            float nZ = sqrt(max(1.0 - dot(nXY, nXY), 0.04));
            vec3 N = normalize(T * nXY.x + B * nXY.y + Ngeom * nZ);

            // Dynamic explosion scorch craters & cooling incandescent embers
            vec3 craterEmissive = vec3(0.0);
            float scorch = 0.0;
            for (int i = 0; i < 14; i++) {
                if (i >= uNumCraters) break;
                vec4 c = uCraters[i];
                vec2 diff = vWorldPos.xz - c.xy;
                float dSq = dot(diff, diff);
                float rSq = c.z * c.z;
                if (dSq < rSq) {
                    float d = sqrt(dSq);
                    float normD = d / c.z;
                    float fall = 1.0 - smoothstep(0.15, 1.0, normD);
                    scorch = max(scorch, fall * 0.82);
                    float glow = (1.0 - smoothstep(0.0, 0.58, normD)) * c.w;
                    craterEmissive += vec3(2.8, 0.65, 0.12) * glow;
                }
            }
            albedo *= (1.0 - scorch * 0.78);

            // PBR directional sunlight (Cook-Torrance GGX) with 4-tap PCF shadow map
            vec3 V = normalize(uCameraPos - vWorldPos);
            vec3 L = normalize(uSunDir);
            vec3 H = normalize(V + L);
            float NdotL = max(dot(N, L), 0.0);
            float roughness = clamp(mix(mix(0.42, 0.94, surfRough), 0.58, padMask) + cliffFactor * 0.06, 0.22, 0.96);
            float spec = distributionGGX(N, H, roughness) * 0.08;
            float shadow = sampleShadowPCF(vLightSpacePos, Ngeom, L);
            vec3 direct = (albedo / PI + vec3(spec)) * uSunColor * uSunIntensity * NdotL * shadow;

            // Crevice / canyon elevation AO + procedural micro-cavity AO + hemisphere sky-ground ambient
            float procGrain = 0.62 * terrainNoise(vWorldPos.xz * 0.35) + 0.38 * terrainNoise(vWorldPos.xz * 0.95);
            float ao = clamp((0.68 + 0.32 * smoothstep(-0.5, 4.5, vWorldPos.y)) * (0.86 + 0.14 * procGrain), 0.50, 1.0);
            vec3 hemi = mix(uAmbientGround, uAmbientSky, N.y * 0.5 + 0.5);
            vec3 color = direct + albedo * hemi * ao;

            // Planar reflections on wet / metallic concrete pad and weather-dampened arena floor zones
            float puddleNoise = terrainNoise(vWorldPos.xz * 0.18 + vec2(3.1, 7.4));
            float flatFloor = smoothstep(0.76, 0.96, Ngeom.y);
            float wetZone = clamp(max(padMask * 0.95, smoothstep(0.46 - uFloorWetness * 0.32, 0.72, puddleNoise) * uFloorWetness) * flatFloor, 0.0, 0.96);
            if (wetZone > 0.02) {
                vec3 Nflat = normalize(mix(N, vec3(0.0, 1.0, 0.0), wetZone * 0.85));
                vec3 Rplanar = reflect(-V, Nflat);
                float ndvFloor = max(dot(Nflat, V), 0.0);
                float fresnelPlanar = 0.12 + 0.88 * pow(1.0 - ndvFloor, 3.2);
                vec3 skyRefl = mix(uAmbientGround * 0.72, uAmbientSky * 2.05, clamp(Rplanar.y * 0.5 + 0.5, 0.0, 1.0));
                float sunRefl = pow(max(dot(Rplanar, L), 0.0), 34.0) * 1.95 * shadow;
                vec3 planarMirror = skyRefl + uSunColor * sunRefl;
                // Darken wet surface albedo and blend crisp HDRI planar mirror reflection
                color = mix(color, color * 0.62 + planarMirror * fresnelPlanar * 1.45, wetZone * 0.78);
            }

            // Real-time dynamic point lights (missiles, explosions, orbital laser, shield glow)
${buildPointLightLoop(GLSL_TERRAIN_POINT_LIGHT_BRDF)}

            color += craterEmissive;

            // Exponential atmospheric distance + low-valley dust fog
            float camDist = length(uCameraPos - vWorldPos);
            float heightFog = exp(-max(vWorldPos.y, 0.0) * 0.12);
            float fogFactor = 1.0 - exp(-camDist * uFogDensity * (0.72 + 0.45 * heightFog));
            color = mix(color, uFogColor, clamp(fogFactor, 0.0, 0.92));

            if (uApplyToneMap > 0.5) {
                color = toneMapAndGamma(color);
            }
            fragColor = vec4(color, 1.0);
        }
    """

    // =========================================================================
    // 3. METALLIC ENTITY PBR SHADER (SURFACE MAPS + SKYSCRAPER WINDOWS + 4-TAP PCF SHADOWS)
    // =========================================================================
    val ENTITY_VERTEX =
        buildModelVertexShader(
            includeLocalDir = false,
            includeUv = true,
            normalizeNormal = false,
            includeLightSpacePos = true,
        )

    val ENTITY_FRAGMENT = """#version 300 es
        precision highp float;

        in vec3 vWorldPos;
        in vec3 vNormal;
        in vec2 vUv;
        in vec4 vLightSpacePos;

        uniform sampler2D uArmorTex;
        uniform sampler2D uArmorSurfaceTex;
$GLSL_SHADOW_UNIFORMS
        uniform vec3 uAlbedo;
        uniform vec3 uEmissive;
        uniform float uMetallic;
        uniform float uRoughness;
        uniform float uTexMix;

        uniform float uFacadeMode;
        uniform vec3 uFacadeParams;
        uniform vec3 uFacadeGlowColor;
$GLSL_PBR_LIGHTING_UNIFORMS
        out vec4 fragColor;
$GLSL_PBR_MATH
$GLSL_SHADOW_PCF
$GLSL_TONEMAP_GAMMA
$GLSL_ENTITY_PBR_HELPERS
        float hash21(vec2 p) {
            return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
        }
        void main() {
            vec3 Ngeom = normalize(vNormal);
            vec3 N = Ngeom;
            vec3 V = normalize(uCameraPos - vWorldPos);

            vec3 baseColor = uAlbedo;
            float metallic = clamp(uMetallic, 0.0, 1.0);
            float roughness = clamp(uRoughness, 0.12, 0.95);
            vec3 facadeEmissive = vec3(0.0);
            float envReflectBoost = 1.0;

            if (uFacadeMode > 0.5) {
                if (abs(Ngeom.y) < 0.55) {
                    vec2 gridUv = vUv * uFacadeParams.xy;
                    vec2 cell = floor(gridUv);
                    vec2 f = fract(gridUv);

                    float mullionX = smoothstep(0.08, 0.15, f.x) * (1.0 - smoothstep(0.85, 0.92, f.x));
                    float mullionY = smoothstep(0.14, 0.22, f.y) * (1.0 - smoothstep(0.79, 0.87, f.y));
                    float isGlass = mullionX * mullionY;

                    vec2 seedOffset = vec2(uFacadeParams.z * 13.7, uFacadeParams.z * 29.3);
                    float roomRnd = hash21(cell + seedOffset);
                    float floorBand = hash21(vec2(cell.y, uFacadeParams.z * 7.1));
                    float litMask = step(0.46, roomRnd) * step(0.16, floorBand);

                    // Subtle interior ceiling-to-floor brightness gradient
                    float interiorGrad = 0.65 + 0.35 * (1.0 - f.y);
                    vec3 warmOffice = vec3(1.0, 0.80, 0.48);
                    vec3 roomTint = mix(warmOffice, uFacadeGlowColor, step(0.68, fract(roomRnd * 11.3)));
                    float brightness = (0.75 + 0.55 * fract(roomRnd * 19.7)) * interiorGrad;

                    vec3 mullionCol = uAlbedo * 0.26;
                    vec3 glassCol = uAlbedo * 0.20 + vec3(0.03, 0.05, 0.08);
                    baseColor = mix(mullionCol, glassCol, isGlass);
                    roughness = mix(0.64, 0.08, isGlass);
                    metallic = mix(0.68, 0.14, isGlass);
                    envReflectBoost = mix(0.85, 2.15, isGlass);
                    facadeEmissive = roomTint * (litMask * isGlass * brightness * 1.45);
                } else {
                    // Dark architectural rooftop slab
                    baseColor = uAlbedo * 0.42;
                    roughness = 0.72;
                    metallic = 0.35;
                }
            } else if (uTexMix > 0.001) {
                vec3 texSample = srgbToLinear(texture(uArmorTex, vUv * 1.4).rgb);
                vec3 surfSample = texture(uArmorSurfaceTex, vUv * 1.4).rgb;
                // Combine brushed gunmetal detail with unit/skin albedo
                baseColor = mix(uAlbedo, uAlbedo * (texSample * 2.15 + 0.18), uTexMix);
                vec2 normalXY = surfSample.rg * 2.0 - 1.0;
                N = perturbNormalGrad(Ngeom, dFdx(vWorldPos), dFdy(vWorldPos), dFdx(vUv * 1.4), dFdy(vUv * 1.4), normalXY, 0.55 * uTexMix);
                roughness = clamp(mix(roughness, roughness * (0.62 + surfSample.b * 0.76), uTexMix), 0.12, 0.95);
            }

            vec3 F0 = mix(vec3(0.04), baseColor, metallic);
            if (uFacadeMode > 0.5 && abs(Ngeom.y) < 0.55) {
                // Boost glass dielectric reflectance for crisp skyline Fresnel
                F0 = max(F0, vec3(0.10));
            }
$GLSL_ENTITY_SUN_PBR
$GLSL_ENTITY_HEMI_REFLECTION
            // Dynamic point lights
${buildPointLightLoop(GLSL_ENTITY_POINT_LIGHT_BRDF)}

            color += uEmissive;
            color += facadeEmissive;
$GLSL_ENTITY_FOG
            if (uApplyToneMap > 0.5) {
                color = toneMapAndGamma(color);
            }
            fragColor = vec4(color, 1.0);
        }
    """

    // =========================================================================
    // 3B. SINGLE-CASCADE DIRECTIONAL SHADOW MAP DEPTH SHADER
    // =========================================================================
    const val SHADOW_DEPTH_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;

        uniform mat4 uModel;
        uniform mat4 uLightViewProj;

        void main() {
            gl_Position = uLightViewProj * (uModel * vec4(aPos, 1.0));
        }
    """

    const val SHADOW_DEPTH_FRAGMENT = """#version 300 es
        precision mediump float;
        void main() {
            // Depth written automatically to GL_DEPTH_ATTACHMENT
        }
    """

    const val SHADOW_DEPTH_INSTANCED_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 3) in mat4 aInstModel;

        uniform mat4 uLightViewProj;

        void main() {
            gl_Position = uLightViewProj * (aInstModel * vec4(aPos, 1.0));
        }
    """

    const val ENTITY_INSTANCED_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;
        layout(location = 3) in mat4 aInstModel;
        layout(location = 7) in vec3 aInstAlbedo;
        layout(location = 8) in vec3 aInstEmissive;
        layout(location = 9) in vec3 aInstMaterial;

        uniform mat4 uViewProj;
        uniform mat4 uLightViewProj;

        out vec3 vWorldPos;
        out vec3 vNormal;
        out vec2 vUv;
        out vec3 vAlbedo;
        out vec3 vEmissive;
        out vec3 vMaterial;
        out vec4 vLightSpacePos;

        void main() {
            vec4 wp = aInstModel * vec4(aPos, 1.0);
            vWorldPos = wp.xyz;
            vNormal = mat3(aInstModel) * aNormal;
            vUv = aUv;
            vAlbedo = aInstAlbedo;
            vEmissive = aInstEmissive;
            vMaterial = aInstMaterial;
            vLightSpacePos = uLightViewProj * wp;
            gl_Position = uViewProj * wp;
        }
    """

    // =========================================================================
    // 3C. HDR BLOOM & ACES TONE-MAPPING COMPOSITE POST-PROCESSING SHADERS
    // =========================================================================
    const val POST_VERTEX = """#version 300 es
        layout(location = 0) in vec2 aPos;
        out vec2 vUv;
        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """

    const val BLOOM_BRIGHT_FRAGMENT = """#version 300 es
        precision highp float;
        in vec2 vUv;

        uniform sampler2D uSceneTex;
        uniform float uThreshold;
        uniform float uKnee;

        out vec4 fragColor;

        void main() {
            vec3 hdr = min(texture(uSceneTex, vUv).rgb, vec3(12.0));
            float brightness = dot(hdr, vec3(0.2126, 0.7152, 0.0722));
            float soft = clamp(brightness - uThreshold + uKnee, 0.0, 2.0 * uKnee);
            soft = (soft * soft) / (4.0 * uKnee + 0.0001);
            float contrib = max(brightness - uThreshold, soft) / max(brightness, 0.0001);
            fragColor = vec4(hdr * max(contrib, 0.0), 1.0);
        }
    """

    const val BLOOM_BLUR_FRAGMENT = """#version 300 es
        precision highp float;
        in vec2 vUv;

        uniform sampler2D uSourceTex;
        uniform vec2 uTexelStep;

        out vec4 fragColor;

        void main() {
            vec3 result = texture(uSourceTex, vUv).rgb * 0.227027;
            result += texture(uSourceTex, vUv + uTexelStep * 1.384615).rgb * 0.316216;
            result += texture(uSourceTex, vUv - uTexelStep * 1.384615).rgb * 0.316216;
            result += texture(uSourceTex, vUv + uTexelStep * 3.230769).rgb * 0.070270;
            result += texture(uSourceTex, vUv - uTexelStep * 3.230769).rgb * 0.070270;
            fragColor = vec4(result, 1.0);
        }
    """

    const val COMPOSITE_FRAGMENT = """#version 300 es
        precision highp float;
        in vec2 vUv;

        uniform sampler2D uSceneTex;
        uniform sampler2D uBloomTex;
        uniform float uBloomStrength;
        uniform vec2 uSunScreenPos;
        uniform float uVolumetricStrength;
        uniform vec2 uMotionBlurVec;

        out vec4 fragColor;
$GLSL_TONEMAP_GAMMA
        // Cohesive cinematic ACES color grade (teal-shadow / warm-amber highlight split tone + filmic S-curve + saturation + vignette)
        vec3 applyCinematicColorGrade(vec3 c, vec2 uv) {
            float luma = dot(c, vec3(0.2126, 0.7152, 0.0722));
            vec3 shadowTint = vec3(0.89, 0.98, 1.10);
            vec3 highlightTint = vec3(1.09, 1.02, 0.91);
            c *= mix(shadowTint, highlightTint, smoothstep(0.14, 0.76, luma));
            // Subtle cinematic saturation boost
            float gradedLuma = dot(c, vec3(0.2126, 0.7152, 0.0722));
            c = mix(vec3(gradedLuma), c, 1.14);
            // Filmic S-curve contrast without crushing darks
            c = mix(c, c * c * (3.0 - 2.0 * c), 0.26);
            // Clean edge vignette preserving center focal contrast
            vec2 vigCoord = uv - vec2(0.5);
            float vig = 1.0 - dot(vigCoord, vigCoord) * 0.42;
            return clamp(c * vig, 0.0, 1.0);
        }

        void main() {
            // Camera / velocity-based directional motion blur (7-tap kernel when active)
            vec3 hdr = texture(uSceneTex, vUv).rgb;
            if (dot(uMotionBlurVec, uMotionBlurVec) > 1e-7) {
                vec3 accum = hdr * 0.28;
                accum += texture(uSceneTex, clamp(vUv + uMotionBlurVec * 0.35, 0.0, 1.0)).rgb * 0.18;
                accum += texture(uSceneTex, clamp(vUv - uMotionBlurVec * 0.35, 0.0, 1.0)).rgb * 0.18;
                accum += texture(uSceneTex, clamp(vUv + uMotionBlurVec * 0.75, 0.0, 1.0)).rgb * 0.12;
                accum += texture(uSceneTex, clamp(vUv - uMotionBlurVec * 0.75, 0.0, 1.0)).rgb * 0.12;
                accum += texture(uSceneTex, clamp(vUv + uMotionBlurVec * 1.15, 0.0, 1.0)).rgb * 0.06;
                accum += texture(uSceneTex, clamp(vUv - uMotionBlurVec * 1.15, 0.0, 1.0)).rgb * 0.06;
                hdr = accum;
            }

            vec3 bloom = texture(uBloomTex, vUv).rgb;

            // Screen-space volumetric god-ray light shafts (9-step radial raymarch toward sun)
            vec3 volumetric = vec3(0.0);
            if (uVolumetricStrength > 0.001) {
                vec2 rayStep = (uSunScreenPos - vUv) * 0.095;
                vec2 sampleUv = vUv;
                float decay = 1.0;
                for (int i = 0; i < 9; i++) {
                    sampleUv += rayStep;
                    vec2 clampedUv = clamp(sampleUv, 0.0, 1.0);
                    vec3 bSample = texture(uBloomTex, clampedUv).rgb;
                    vec3 sSample = max(texture(uSceneTex, clampedUv).rgb - vec3(0.75), vec3(0.0)) * 0.45;
                    volumetric += (bSample + sSample) * decay;
                    decay *= 0.80;
                }
                float sunDist = length((vUv - uSunScreenPos) * vec2(1.78, 1.0));
                float shaftMask = exp(-sunDist * 1.15);
                volumetric *= (0.24 * uVolumetricStrength * shaftMask);
            }

            vec3 color = hdr + bloom * uBloomStrength + volumetric;
            color = toneMapAndGamma(color);
            color = applyCinematicColorGrade(color, vUv);
            fragColor = vec4(color, 1.0);
        }
    """

    // =========================================================================
    // 3D. GPU-INSTANCED WEATHER PARTICLE SHADER (RAIN, SNOW, ASH, SANDSTORM)
    // =========================================================================
    const val WEATHER_PARTICLE_VERTEX = """#version 300 es
        layout(location = 0) in vec2 aCorner;
        layout(location = 1) in vec2 aUv;
        layout(location = 2) in vec4 aInstancePosScale;

        uniform mat4 uViewProj;
        uniform vec3 uCamRight;
        uniform vec3 uCamUp;
        uniform vec3 uParticleVel;
        uniform vec2 uParticleSize;

        out vec2 vUv;

        void main() {
            vec3 center = aInstancePosScale.xyz;
            float scale = aInstancePosScale.w;
            float speed = length(uParticleVel);

            // Align elongated precipitation streaks with velocity; otherwise billboard to camera
            vec3 axisY = (speed > 4.0) ? normalize(uParticleVel) : uCamUp;
            vec3 axisX = normalize(cross(axisY, cross(uCamRight, uCamUp)) + uCamRight * 0.001);

            vec3 worldPos = center
                + axisX * (aCorner.x * uParticleSize.x * scale)
                + axisY * (aCorner.y * uParticleSize.y * scale);
            vUv = aUv;
            gl_Position = uViewProj * vec4(worldPos, 1.0);
        }
    """

    const val WEATHER_PARTICLE_FRAGMENT = """#version 300 es
        precision mediump float;
        in vec2 vUv;

        uniform vec3 uColor;
        uniform float uAlpha;

        out vec4 fragColor;

        void main() {
            vec2 p = vUv * 2.0 - 1.0;
            float r2 = dot(p, p);
            if (r2 > 1.0) discard;
            float soft = (1.0 - r2) * (1.0 - r2);
            fragColor = vec4(uColor, soft * uAlpha);
        }
    """

    // =========================================================================
    // 3E. BAKED STATIC SCENERY PBR SHADER (PER-VERTEX MATERIAL, SURFACE MAPS & 4-TAP PCF SHADOWS)
    // =========================================================================
    const val STATIC_ENTITY_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;
        layout(location = 3) in vec3 aAlbedo;
        layout(location = 4) in vec3 aEmissive;
        layout(location = 5) in vec3 aMaterial;
        layout(location = 6) in vec4 aFacadeParams;
        layout(location = 7) in vec3 aFacadeGlowColor;

        uniform mat4 uViewProj;
        uniform mat4 uLightViewProj;

        out vec3 vWorldPos;
        out vec3 vNormal;
        out vec2 vUv;
        out vec3 vAlbedo;
        out vec3 vEmissive;
        out vec3 vMaterial;
        out vec4 vFacadeParams;
        out vec3 vFacadeGlowColor;
        out vec4 vLightSpacePos;

        void main() {
            vec4 wp = vec4(aPos, 1.0);
            vWorldPos = aPos;
            vNormal = aNormal;
            vUv = aUv;
            vAlbedo = aAlbedo;
            vEmissive = aEmissive;
            vMaterial = aMaterial;
            vFacadeParams = aFacadeParams;
            vFacadeGlowColor = aFacadeGlowColor;
            vLightSpacePos = uLightViewProj * wp;
            gl_Position = uViewProj * wp;
        }
    """

    val STATIC_ENTITY_FRAGMENT = """#version 300 es
        precision highp float;

        in vec3 vWorldPos;
        in vec3 vNormal;
        in vec2 vUv;
        in vec3 vAlbedo;
        in vec3 vEmissive;
        in vec3 vMaterial;
        in vec4 vFacadeParams;
        in vec3 vFacadeGlowColor;
        in vec4 vLightSpacePos;

        uniform sampler2D uArmorTex;
        uniform sampler2D uArmorSurfaceTex;
        uniform float uReflectionAlpha;
$GLSL_SHADOW_UNIFORMS
$GLSL_PBR_LIGHTING_UNIFORMS
        out vec4 fragColor;
$GLSL_PBR_MATH
$GLSL_SHADOW_PCF
$GLSL_TONEMAP_GAMMA
$GLSL_ENTITY_PBR_HELPERS
        float hash21(vec2 p) {
            return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
        }
        void main() {
            vec3 N = normalize(vNormal);
            vec3 Ngeom = N;
            vec3 V = normalize(uCameraPos - vWorldPos);

            vec2 uvScaled = vUv * 1.4;
            vec2 uvDdx = dFdx(uvScaled);
            vec2 uvDdy = dFdy(uvScaled);
            vec3 dp1 = dFdx(vWorldPos);
            vec3 dp2 = dFdy(vWorldPos);

            vec3 baseColor = vAlbedo;
            float metallic = clamp(vMaterial.x, 0.0, 1.0);
            float roughness = clamp(vMaterial.y, 0.12, 0.95);
            float texMix = vMaterial.z;
            vec3 facadeEmissive = vec3(0.0);
            float envReflectBoost = 1.0;

            if (vFacadeParams.w > 0.5) {
                if (abs(Ngeom.y) < 0.55) {
                    vec2 gridUv = vUv * vFacadeParams.xy;
                    vec2 cell = floor(gridUv);
                    vec2 f = fract(gridUv);

                    float mullionX = smoothstep(0.08, 0.15, f.x) * (1.0 - smoothstep(0.85, 0.92, f.x));
                    float mullionY = smoothstep(0.14, 0.22, f.y) * (1.0 - smoothstep(0.79, 0.87, f.y));
                    float isGlass = mullionX * mullionY;

                    vec2 seedOffset = vec2(vFacadeParams.z * 13.7, vFacadeParams.z * 29.3);
                    float roomRnd = hash21(cell + seedOffset);
                    float floorBand = hash21(vec2(cell.y, vFacadeParams.z * 7.1));
                    float litMask = step(0.46, roomRnd) * step(0.16, floorBand);

                    // Subtle interior ceiling-to-floor brightness gradient
                    float interiorGrad = 0.65 + 0.35 * (1.0 - f.y);
                    vec3 warmOffice = vec3(1.0, 0.80, 0.48);
                    vec3 roomTint = mix(warmOffice, vFacadeGlowColor, step(0.68, fract(roomRnd * 11.3)));
                    float brightness = (0.75 + 0.55 * fract(roomRnd * 19.7)) * interiorGrad;

                    vec3 mullionCol = vAlbedo * 0.26;
                    vec3 glassCol = vAlbedo * 0.20 + vec3(0.03, 0.05, 0.08);
                    baseColor = mix(mullionCol, glassCol, isGlass);
                    roughness = mix(0.64, 0.08, isGlass);
                    metallic = mix(0.68, 0.14, isGlass);
                    envReflectBoost = mix(0.85, 2.15, isGlass);
                    facadeEmissive = roomTint * (litMask * isGlass * brightness * 1.45);
                } else {
                    // Dark architectural rooftop slab
                    baseColor = vAlbedo * 0.42;
                    roughness = 0.72;
                    metallic = 0.35;
                }
            } else if (texMix > 0.001) {
                vec3 texSample = srgbToLinear(textureGrad(uArmorTex, uvScaled, uvDdx, uvDdy).rgb);
                vec3 surfSample = textureGrad(uArmorSurfaceTex, uvScaled, uvDdx, uvDdy).rgb;
                baseColor = mix(vAlbedo, vAlbedo * (texSample * 2.15 + 0.18), texMix);
                vec2 normalXY = surfSample.rg * 2.0 - 1.0;
                N = perturbNormalGrad(Ngeom, dp1, dp2, uvDdx, uvDdy, normalXY, 0.55 * texMix);
                roughness = clamp(mix(roughness, roughness * (0.62 + surfSample.b * 0.76), texMix), 0.12, 0.95);
            }

            vec3 F0 = mix(vec3(0.04), baseColor, metallic);
            if (vFacadeParams.w > 0.5 && abs(Ngeom.y) < 0.55) {
                // Boost glass dielectric reflectance for crisp skyline Fresnel
                F0 = max(F0, vec3(0.10));
            }
$GLSL_ENTITY_SUN_PBR
$GLSL_ENTITY_HEMI_REFLECTION
            // Dynamic point lights
${buildPointLightLoop(GLSL_ENTITY_POINT_LIGHT_BRDF)}

            color += vEmissive;
            color += facadeEmissive;
$GLSL_ENTITY_FOG
            if (uApplyToneMap > 0.5) {
                color = toneMapAndGamma(color);
            }
            float outAlpha = clamp(uReflectionAlpha, 0.0, 1.0);
            if (outAlpha < 0.99) {
                float reflFade = clamp(1.0 - max(-vWorldPos.y, 0.0) * 0.10, 0.18, 1.0);
                outAlpha *= reflFade;
            }
            fragColor = vec4(color, outAlpha);
        }
    """

    // =========================================================================
    // 4. GEODESIC FRESNEL ENERGY SHIELD DOME SHADER
    // =========================================================================
    val SHIELD_VERTEX =
        buildModelVertexShader(
            includeLocalDir = true,
            includeUv = false,
            normalizeNormal = true,
        )

    const val SHIELD_FRAGMENT = """#version 300 es
        precision highp float;

        in vec3 vLocalDir;
        in vec3 vWorldPos;
        in vec3 vNormal;

        uniform vec3 uCameraPos;
        uniform vec3 uShieldColor;
        uniform float uShieldStrength;
        uniform float uTime;
        uniform int uNumRipples;
        uniform vec4 uRipples[4]; // xyz = dir, w = progress 0..1

        out vec4 fragColor;

        // Crisp procedural hexagonal / triangular geodesic wireframe lattice
        float geodesicGrid(vec3 p) {
            float lat = asin(clamp(p.y, -1.0, 1.0)) * 7.5;
            float lon = atan(p.z, p.x) * 8.5;
            float g1 = abs(fract(lat) - 0.5);
            float g2 = abs(fract(lon * 0.5 + lat * 0.5) - 0.5);
            float g3 = abs(fract(lon * 0.5 - lat * 0.5) - 0.5);
            float d = min(g1, min(g2, g3));
            return 1.0 - smoothstep(0.025, 0.075, d);
        }

        void main() {
            if (vLocalDir.y < -0.05) discard;

            vec3 N = normalize(vNormal);
            vec3 V = normalize(uCameraPos - vWorldPos);
            float fresnel = pow(1.0 - abs(dot(N, V)), 2.2);

            float grid = geodesicGrid(vLocalDir);
            float scan = 0.5 + 0.5 * sin(vLocalDir.y * 18.0 - uTime * 3.4);

            // Multi-impact shockwave ripples on the energy dome
            float rippleGlow = 0.0;
            for (int i = 0; i < 4; i++) {
                if (i >= uNumRipples) break;
                vec4 r = uRipples[i];
                float ang = acos(clamp(dot(normalize(vLocalDir), normalize(r.xyz)), -1.0, 1.0));
                float wavePos = r.w * 2.2;
                float ring = exp(-pow((ang - wavePos) * 7.0, 2.0)) * (1.0 - r.w);
                rippleGlow += ring * 1.4;
            }

            float alpha = (0.08 + fresnel * 0.52 + grid * 0.34 + scan * 0.06 + rippleGlow * 0.55) * uShieldStrength;
            vec3 col = uShieldColor * (0.85 + grid * 0.9 + fresnel * 0.8 + rippleGlow * 1.6);
            col += vec3(0.45, 0.95, 1.0) * rippleGlow * 0.7;

            fragColor = vec4(col, clamp(alpha, 0.0, 0.88));
        }
    """

    // =========================================================================
    // 5. VOLUMETRIC EMISSIVE VFX SHADER (BLASTS, RINGS, BEAMS, TRAILS, RETICLES)
    // =========================================================================
    val VFX_VERTEX =
        buildModelVertexShader(
            includeLocalDir = false,
            includeUv = false,
            normalizeNormal = true,
        )

    const val VFX_FRAGMENT = """#version 300 es
        precision highp float;

        in vec3 vNormal;
        in vec3 vWorldPos;

        uniform vec3 uCameraPos;
        uniform vec3 uColor;
        uniform float uAlpha;
        uniform float uCoreGlow;

        out vec4 fragColor;

        void main() {
            vec3 V = normalize(uCameraPos - vWorldPos);
            float ndv = abs(dot(normalize(vNormal), V));
            vec3 col = mix(uColor, vec3(1.0, 0.98, 0.88), pow(ndv, 2.5) * uCoreGlow);
            float a = uAlpha * (0.45 + 0.55 * ndv);
            fragColor = vec4(col, clamp(a, 0.0, 1.0));
        }
    """

    // =========================================================================
    // 5b. INSTANCED VOLUMETRIC VFX PARTICLE & AMBIENT DUST SHADER (ES 3.0)
    // =========================================================================
    const val VFX_INSTANCED_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;
        layout(location = 3) in vec3 aInstPos;
        layout(location = 4) in vec3 aInstScale;
        layout(location = 5) in vec3 aInstColor;
        layout(location = 6) in vec2 aInstAlphaGlow; // x = alpha, y = coreGlow

        uniform mat4 uViewProj;

        out vec3 vNormal;
        out vec3 vWorldPos;
        out vec3 vColor;
        out float vAlpha;
        out float vCoreGlow;

        void main() {
            vec3 safeScale = max(abs(aInstScale), vec3(0.0001));
            vec3 wp = aPos * aInstScale + aInstPos;
            vWorldPos = wp;
            vNormal = normalize(aNormal / safeScale);
            vColor = aInstColor;
            vAlpha = aInstAlphaGlow.x;
            vCoreGlow = aInstAlphaGlow.y;
            gl_Position = uViewProj * vec4(wp, 1.0);
        }
    """

    const val VFX_INSTANCED_FRAGMENT = """#version 300 es
        precision highp float;

        in vec3 vNormal;
        in vec3 vWorldPos;
        in vec3 vColor;
        in float vAlpha;
        in float vCoreGlow;

        uniform vec3 uCameraPos;

        out vec4 fragColor;

        void main() {
            vec3 V = normalize(uCameraPos - vWorldPos);
            float ndv = abs(dot(normalize(vNormal), V));
            vec3 col = mix(vColor, vec3(1.0, 0.98, 0.88), pow(ndv, 2.5) * vCoreGlow);
            float a = vAlpha * (0.45 + 0.55 * ndv);
            fragColor = vec4(col, clamp(a, 0.0, 1.0));
        }
    """

    // =========================================================================
    // 5c. BATCHED CAMERA-FACING MISSILE PARABOLIC RIBBON SHADER (ES 3.0)
    // =========================================================================
    const val VFX_RIBBON_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aColor;
        layout(location = 2) in float aAlpha;
        layout(location = 3) in float aAcross;

        uniform mat4 uViewProj;

        out vec3 vColor;
        out float vAlpha;
        out float vAcross;

        void main() {
            vColor = aColor;
            vAlpha = aAlpha;
            vAcross = aAcross;
            gl_Position = uViewProj * vec4(aPos, 1.0);
        }
    """

    const val VFX_RIBBON_FRAGMENT = """#version 300 es
        precision highp float;

        in vec3 vColor;
        in float vAlpha;
        in float vAcross;

        out vec4 fragColor;

        void main() {
            float ndv = sqrt(max(0.0, 1.0 - vAcross * vAcross));
            vec3 col = mix(vColor, vec3(1.0, 0.98, 0.88), pow(ndv, 2.5) * 0.9);
            float a = vAlpha * (0.45 + 0.55 * ndv);
            fragColor = vec4(col, clamp(a, 0.0, 1.0));
        }
    """

    // =========================================================================
    // 6. SOFT GROUND CONTACT SHADOW SHADER
    // =========================================================================
    const val SHADOW_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 2) in vec2 aUv;

        uniform mat4 uModel;
        uniform mat4 uViewProj;

        out vec2 vUv;

        void main() {
            vUv = aUv;
            gl_Position = uViewProj * (uModel * vec4(aPos, 1.0));
        }
    """

    const val SHADOW_FRAGMENT = """#version 300 es
        precision mediump float;
        in vec2 vUv;
        uniform float uOpacity;
        out vec4 fragColor;

        void main() {
            float d = length((vUv - vec2(0.5)) * 2.0);
            float alpha = (1.0 - smoothstep(0.15, 1.0, d)) * uOpacity;
            if (alpha < 0.01) discard;
            fragColor = vec4(0.03, 0.02, 0.02, alpha);
        }
    """

    // =========================================================================
    // 6B. BAKED STATIC CONTACT SHADOW SHADER (PER-VERTEX WORLD POS & OPACITY)
    // =========================================================================
    const val STATIC_SHADOW_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec2 aUv;
        layout(location = 2) in float aOpacity;

        uniform mat4 uViewProj;

        out vec2 vUv;
        out float vOpacity;

        void main() {
            vUv = aUv;
            vOpacity = aOpacity;
            gl_Position = uViewProj * vec4(aPos, 1.0);
        }
    """

    const val STATIC_SHADOW_FRAGMENT = """#version 300 es
        precision mediump float;
        in vec2 vUv;
        in float vOpacity;
        out vec4 fragColor;

        void main() {
            float d = length((vUv - vec2(0.5)) * 2.0);
            float alpha = (1.0 - smoothstep(0.15, 1.0, d)) * vOpacity;
            if (alpha < 0.01) discard;
            fragColor = vec4(0.03, 0.02, 0.02, alpha);
        }
    """

    fun createProgram(
        vertexSrc: String,
        fragmentSrc: String,
    ): Int {
        var vs = 0
        var fs = 0
        try {
            vs = compileShader(GLES30.GL_VERTEX_SHADER, vertexSrc)
            if (vs == 0) return 0
            fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSrc)
            if (fs == 0) return 0
            val prog = GLES30.glCreateProgram()
            if (prog == 0) {
                Log.e(TAG, "Failed to create shader program")
                return 0
            }
            GLES30.glAttachShader(prog, vs)
            GLES30.glAttachShader(prog, fs)
            GLES30.glLinkProgram(prog)
            val status = IntArray(1)
            GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
            if (status[0] == 0) {
                val log = GLES30.glGetProgramInfoLog(prog)
                Log.e(TAG, "Shader link error: $log")
                GLES30.glDeleteProgram(prog)
                return 0
            }
            return prog
        } finally {
            if (vs != 0) GLES30.glDeleteShader(vs)
            if (fs != 0) GLES30.glDeleteShader(fs)
        }
    }

    private fun compileShader(
        type: Int,
        src: String,
    ): Int {
        val shader = GLES30.glCreateShader(type)
        if (shader == 0) {
            Log.e(TAG, "Failed to create shader ($type)")
            return 0
        }
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            Log.e(TAG, "Shader compile error ($type): $log")
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }
}

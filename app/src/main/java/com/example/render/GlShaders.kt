package com.example.render

import android.opengl.GLES30
import android.util.Log

object GlShaders {

    private const val TAG = "GlShaders"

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
        out vec4 fragColor;

        vec3 acesFilm(vec3 x) {
            return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
        }

        void main() {
            float h = clamp(vUv.y, 0.0, 1.0);
            float curve = pow(h, 0.58);
            vec3 sky = mix(uSkyHorizon, uSkyZenith, curve);

            // Subtle atmospheric dust strata bands near horizon
            float band = sin(vUv.x * 9.0 + uTime * 0.18) * 0.5 + 0.5;
            float haze = exp(-h * 4.2) * (0.28 + uDustIntensity * 0.48) * (0.85 + 0.15 * band);
            sky = mix(sky, uSkyHorizon * 1.18, clamp(haze, 0.0, 0.85));

            // Solar / lunar atmospheric scatter halo
            vec2 d = (vUv - uSunScreenPos) * vec2(1.78, 1.0);
            float dist = length(d);
            float halo = exp(-dist * 3.8) * 0.55 + exp(-dist * 18.0) * 1.1;
            sky += uSunColor * halo;

            sky = acesFilm(sky);
            sky = pow(sky, vec3(1.0 / 2.2));
            fragColor = vec4(sky, 1.0);
        }
    """

    // =========================================================================
    // 2. DESERT CANYON TERRAIN PBR SHADER (SLOPE TRIPLANAR + MICRO-BUMP + CRATERS)
    // =========================================================================
    const val TERRAIN_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;

        uniform mat4 uViewProj;

        out vec3 vWorldPos;
        out vec3 vNormal;
        out vec2 vUv;

        void main() {
            vWorldPos = aPos;
            vNormal = aNormal;
            vUv = aUv;
            gl_Position = uViewProj * vec4(aPos, 1.0);
        }
    """

    const val TERRAIN_FRAGMENT = """#version 300 es
        precision highp float;

        in vec3 vWorldPos;
        in vec3 vNormal;
        in vec2 vUv;

        uniform sampler2D uGroundTex;
        uniform sampler2D uCliffTex;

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

        uniform int uNumCraters;
        uniform vec4 uCraters[14];

        out vec4 fragColor;

        const float PI = 3.14159265;

        vec3 acesFilm(vec3 x) {
            return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
        }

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

        void main() {
            vec3 Ngeom = normalize(vNormal);

            // Slope-based blend between wind-rippled canyon sand and layered cliff sandstone
            float cliffFactor = smoothstep(0.62, 0.90, 1.0 - Ngeom.y);
            vec2 groundUv = vWorldPos.xz * 0.095;
            vec2 cliffUv = vec2((vWorldPos.x + vWorldPos.z) * 0.085, vWorldPos.y * 0.19);
            vec2 cliffDdx = dFdx(cliffUv);
            vec2 cliffDdy = dFdy(cliffUv);

            vec3 groundCol = srgbToLinear(texture(uGroundTex, groundUv).rgb);

            // Macro desert color variation across terrain elevation
            float macroVar = 0.88 + 0.18 * sin(vWorldPos.x * 0.08) * cos(vWorldPos.z * 0.07);
            vec3 albedo = groundCol * macroVar;
            if (cliffFactor > 0.001) {
                vec3 cliffCol = srgbToLinear(textureGrad(uCliffTex, cliffUv, cliffDdx, cliffDdy).rgb);
                float strataTint = 0.85 + 0.22 * sin(vWorldPos.y * 2.1 + vWorldPos.z * 0.12);
                albedo = mix(albedo, cliffCol * strataTint, cliffFactor);
            }

            // Concrete bunker pad ring around the silo (0, 14.5)
            float siloDist = length(vWorldPos.xz - vec2(0.0, 14.5));
            float padMask = 1.0 - smoothstep(4.6, 6.2, siloDist);
            vec3 concrete = vec3(0.16, 0.17, 0.19) * (0.9 + 0.1 * sin(siloDist * 6.0));
            albedo = mix(albedo, concrete, padMask * 0.85);

            // Screen-space derivative micro-bump normal perturbation from texture luminance
            float luma = dot(albedo, vec3(0.299, 0.587, 0.114));
            vec3 dPdx = dFdx(vWorldPos);
            vec3 dPdy = dFdy(vWorldPos);
            float dLdx = dFdx(luma);
            float dLdy = dFdy(luma);
            vec3 bump = (dPdx * dLdx + dPdy * dLdy) * (1.8 + cliffFactor * 2.4);
            vec3 N = normalize(Ngeom - bump * 0.45);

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

            // PBR directional sunlight (Cook-Torrance GGX)
            vec3 V = normalize(uCameraPos - vWorldPos);
            vec3 L = normalize(uSunDir);
            vec3 H = normalize(V + L);
            float NdotL = max(dot(N, L), 0.0);
            float roughness = mix(0.84, 0.62, padMask) + cliffFactor * 0.08;
            float spec = distributionGGX(N, H, clamp(roughness, 0.25, 0.96)) * 0.08;
            vec3 direct = (albedo / PI + vec3(spec)) * uSunColor * uSunIntensity * NdotL;

            // Crevice / canyon elevation AO + hemisphere sky-ground ambient
            float ao = clamp(0.68 + 0.32 * smoothstep(-0.5, 4.5, vWorldPos.y), 0.55, 1.0);
            vec3 hemi = mix(uAmbientGround, uAmbientSky, N.y * 0.5 + 0.5);
            vec3 color = direct + albedo * hemi * ao;

            // Real-time dynamic point lights (missiles, explosions, orbital laser, shield glow)
            for (int i = 0; i < 8; i++) {
                if (i >= uNumLights) break;
                vec3 lPos = uLightPosRad[i].xyz;
                float lRad = uLightPosRad[i].w;
                vec3 toL = lPos - vWorldPos;
                float dSq = dot(toL, toL);
                float rSq = lRad * lRad;
                if (dSq < rSq) {
                    float dist = sqrt(dSq);
                    vec3 lDir = toL / max(dist, 0.001);
                    float atten = 1.0 - (dist / lRad);
                    atten = atten * atten;
                    float ndl = max(dot(N, lDir), 0.08);
                    vec3 pH = normalize(V + lDir);
                    float pSpec = distributionGGX(N, pH, roughness) * 0.12;
                    color += (albedo / PI + vec3(pSpec)) * uLightCol[i] * ndl * atten * 2.4;
                }
            }

            color += craterEmissive;

            // Exponential atmospheric distance + low-valley dust fog
            float camDist = length(uCameraPos - vWorldPos);
            float heightFog = exp(-max(vWorldPos.y, 0.0) * 0.12);
            float fogFactor = 1.0 - exp(-camDist * uFogDensity * (0.72 + 0.45 * heightFog));
            color = mix(color, uFogColor, clamp(fogFactor, 0.0, 0.92));

            color = acesFilm(color);
            color = pow(color, vec3(1.0 / 2.2));
            fragColor = vec4(color, 1.0);
        }
    """

    // =========================================================================
    // 3. METALLIC ENTITY PBR SHADER (SILO, TURRETS, MECHS, BOSS, MISSILES, PODS)
    // =========================================================================
    const val ENTITY_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;

        uniform mat4 uModel;
        uniform mat4 uViewProj;

        out vec3 vWorldPos;
        out vec3 vNormal;
        out vec2 vUv;

        void main() {
            vec4 wp = uModel * vec4(aPos, 1.0);
            vWorldPos = wp.xyz;
            vNormal = mat3(uModel) * aNormal;
            vUv = aUv;
            gl_Position = uViewProj * wp;
        }
    """

    const val ENTITY_FRAGMENT = """#version 300 es
        precision highp float;

        in vec3 vWorldPos;
        in vec3 vNormal;
        in vec2 vUv;

        uniform sampler2D uArmorTex;
        uniform vec3 uAlbedo;
        uniform vec3 uEmissive;
        uniform float uMetallic;
        uniform float uRoughness;
        uniform float uTexMix;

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

        out vec4 fragColor;

        const float PI = 3.14159265;

        vec3 acesFilm(vec3 x) {
            return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
        }

        float distributionGGX(vec3 N, vec3 H, float roughness) {
            float a = roughness * roughness;
            float a2 = a * a;
            float NdotH = max(dot(N, H), 0.0);
            float denom = (NdotH * NdotH * (a2 - 1.0) + 1.0);
            return a2 / (PI * denom * denom + 0.0001);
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

        vec3 srgbToLinear(vec3 c) {
            return c * (c * (c * 0.305306011 + 0.682171111) + 0.012522278);
        }

        void main() {
            vec3 N = normalize(vNormal);
            vec3 V = normalize(uCameraPos - vWorldPos);

            vec3 baseColor = uAlbedo;
            if (uTexMix > 0.001) {
                vec3 texSample = srgbToLinear(texture(uArmorTex, vUv * 1.4).rgb);
                // Combine brushed gunmetal detail with unit/skin albedo
                baseColor = mix(uAlbedo, uAlbedo * (texSample * 2.15 + 0.18), uTexMix);
            }

            float metallic = clamp(uMetallic, 0.0, 1.0);
            float roughness = clamp(uRoughness, 0.12, 0.95);
            vec3 F0 = mix(vec3(0.04), baseColor, metallic);

            // Directional Sun PBR
            vec3 L = normalize(uSunDir);
            vec3 H = normalize(V + L);
            float NdotL = max(dot(N, L), 0.0);
            float NdotV = max(dot(N, V), 0.001);
            float D = distributionGGX(N, H, roughness);
            float G = geometrySchlickGGX(NdotV, roughness) * geometrySchlickGGX(NdotL, roughness);
            vec3 F = fresnelSchlick(max(dot(H, V), 0.0), F0);

            vec3 spec = (D * G * F) / (4.0 * NdotV * NdotL + 0.001);
            vec3 kD = (vec3(1.0) - F) * (1.0 - metallic);
            vec3 color = (kD * baseColor / PI + spec) * uSunColor * uSunIntensity * NdotL;

            // Hemisphere environment reflection + metallic sky bounce
            vec3 R = reflect(-V, N);
            vec3 envRefl = mix(uAmbientGround, uAmbientSky * 1.45, R.y * 0.5 + 0.5);
            vec3 hemi = mix(uAmbientGround, uAmbientSky, N.y * 0.5 + 0.5);
            vec3 fresnelEnv = fresnelSchlick(NdotV, F0);
            color += baseColor * (1.0 - metallic) * hemi + envRefl * fresnelEnv * (1.1 - roughness * 0.65);

            // Dynamic point lights
            for (int i = 0; i < 8; i++) {
                if (i >= uNumLights) break;
                vec3 lPos = uLightPosRad[i].xyz;
                float lRad = uLightPosRad[i].w;
                vec3 toL = lPos - vWorldPos;
                float dSq = dot(toL, toL);
                float rSq = lRad * lRad;
                if (dSq < rSq) {
                    float dist = sqrt(dSq);
                    vec3 lDir = toL / max(dist, 0.001);
                    float ndl = dot(N, lDir);
                    if (ndl > 0.0) {
                        float atten = 1.0 - (dist / lRad);
                        atten = atten * atten;
                        vec3 pH = normalize(V + lDir);
                        float pD = distributionGGX(N, pH, roughness);
                        vec3 pF = fresnelSchlick(max(dot(pH, V), 0.0), F0);
                        color += ((1.0 - metallic) * baseColor / PI + pD * pF * 0.35) * uLightCol[i] * ndl * atten * 2.8;
                    }
                }
            }

            color += uEmissive;

            float camDist = length(uCameraPos - vWorldPos);
            float fogFactor = 1.0 - exp(-camDist * uFogDensity * 0.78);
            color = mix(color, uFogColor, clamp(fogFactor, 0.0, 0.85));

            color = acesFilm(color);
            color = pow(color, vec3(1.0 / 2.2));
            fragColor = vec4(color, 1.0);
        }
    """

    // =========================================================================
    // 3B. BAKED STATIC SCENERY PBR SHADER (PER-VERTEX MATERIAL & WORLD SPACE)
    // =========================================================================
    const val STATIC_ENTITY_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;
        layout(location = 3) in vec3 aAlbedo;
        layout(location = 4) in vec3 aEmissive;
        layout(location = 5) in vec3 aMaterial;

        uniform mat4 uViewProj;

        out vec3 vWorldPos;
        out vec3 vNormal;
        out vec2 vUv;
        out vec3 vAlbedo;
        out vec3 vEmissive;
        out vec3 vMaterial;

        void main() {
            vWorldPos = aPos;
            vNormal = aNormal;
            vUv = aUv;
            vAlbedo = aAlbedo;
            vEmissive = aEmissive;
            vMaterial = aMaterial;
            gl_Position = uViewProj * vec4(aPos, 1.0);
        }
    """

    const val STATIC_ENTITY_FRAGMENT = """#version 300 es
        precision highp float;

        in vec3 vWorldPos;
        in vec3 vNormal;
        in vec2 vUv;
        in vec3 vAlbedo;
        in vec3 vEmissive;
        in vec3 vMaterial;

        uniform sampler2D uArmorTex;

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

        out vec4 fragColor;

        const float PI = 3.14159265;

        vec3 acesFilm(vec3 x) {
            return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
        }

        float distributionGGX(vec3 N, vec3 H, float roughness) {
            float a = roughness * roughness;
            float a2 = a * a;
            float NdotH = max(dot(N, H), 0.0);
            float denom = (NdotH * NdotH * (a2 - 1.0) + 1.0);
            return a2 / (PI * denom * denom + 0.0001);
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

        vec3 srgbToLinear(vec3 c) {
            return c * (c * (c * 0.305306011 + 0.682171111) + 0.012522278);
        }

        void main() {
            vec3 N = normalize(vNormal);
            vec3 V = normalize(uCameraPos - vWorldPos);

            vec2 uvScaled = vUv * 1.4;
            vec2 uvDdx = dFdx(uvScaled);
            vec2 uvDdy = dFdy(uvScaled);

            vec3 baseColor = vAlbedo;
            float texMix = vMaterial.z;
            if (texMix > 0.001) {
                vec3 texSample = srgbToLinear(textureGrad(uArmorTex, uvScaled, uvDdx, uvDdy).rgb);
                baseColor = mix(vAlbedo, vAlbedo * (texSample * 2.15 + 0.18), texMix);
            }

            float metallic = clamp(vMaterial.x, 0.0, 1.0);
            float roughness = clamp(vMaterial.y, 0.12, 0.95);
            vec3 F0 = mix(vec3(0.04), baseColor, metallic);

            // Directional Sun PBR
            vec3 L = normalize(uSunDir);
            vec3 H = normalize(V + L);
            float NdotL = max(dot(N, L), 0.0);
            float NdotV = max(dot(N, V), 0.001);
            float D = distributionGGX(N, H, roughness);
            float G = geometrySchlickGGX(NdotV, roughness) * geometrySchlickGGX(NdotL, roughness);
            vec3 F = fresnelSchlick(max(dot(H, V), 0.0), F0);

            vec3 spec = (D * G * F) / (4.0 * NdotV * NdotL + 0.001);
            vec3 kD = (vec3(1.0) - F) * (1.0 - metallic);
            vec3 color = (kD * baseColor / PI + spec) * uSunColor * uSunIntensity * NdotL;

            // Hemisphere environment reflection + metallic sky bounce
            vec3 R = reflect(-V, N);
            vec3 envRefl = mix(uAmbientGround, uAmbientSky * 1.45, R.y * 0.5 + 0.5);
            vec3 hemi = mix(uAmbientGround, uAmbientSky, N.y * 0.5 + 0.5);
            vec3 fresnelEnv = fresnelSchlick(NdotV, F0);
            color += baseColor * (1.0 - metallic) * hemi + envRefl * fresnelEnv * (1.1 - roughness * 0.65);

            // Dynamic point lights
            for (int i = 0; i < 8; i++) {
                if (i >= uNumLights) break;
                vec3 lPos = uLightPosRad[i].xyz;
                float lRad = uLightPosRad[i].w;
                vec3 toL = lPos - vWorldPos;
                float dSq = dot(toL, toL);
                float rSq = lRad * lRad;
                if (dSq < rSq) {
                    float dist = sqrt(dSq);
                    vec3 lDir = toL / max(dist, 0.001);
                    float ndl = dot(N, lDir);
                    if (ndl > 0.0) {
                        float atten = 1.0 - (dist / lRad);
                        atten = atten * atten;
                        vec3 pH = normalize(V + lDir);
                        float pD = distributionGGX(N, pH, roughness);
                        vec3 pF = fresnelSchlick(max(dot(pH, V), 0.0), F0);
                        color += ((1.0 - metallic) * baseColor / PI + pD * pF * 0.35) * uLightCol[i] * ndl * atten * 2.8;
                    }
                }
            }

            color += vEmissive;

            float camDist = length(uCameraPos - vWorldPos);
            float fogFactor = 1.0 - exp(-camDist * uFogDensity * 0.78);
            color = mix(color, uFogColor, clamp(fogFactor, 0.0, 0.85));

            color = acesFilm(color);
            color = pow(color, vec3(1.0 / 2.2));
            fragColor = vec4(color, 1.0);
        }
    """

    // =========================================================================
    // 4. GEODESIC FRESNEL ENERGY SHIELD DOME SHADER
    // =========================================================================
    const val SHIELD_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;

        uniform mat4 uModel;
        uniform mat4 uViewProj;

        out vec3 vLocalDir;
        out vec3 vWorldPos;
        out vec3 vNormal;

        void main() {
            vLocalDir = normalize(aPos);
            vec4 wp = uModel * vec4(aPos, 1.0);
            vWorldPos = wp.xyz;
            vNormal = normalize(mat3(uModel) * aNormal);
            gl_Position = uViewProj * wp;
        }
    """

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
    const val VFX_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;

        uniform mat4 uModel;
        uniform mat4 uViewProj;

        out vec3 vNormal;
        out vec3 vWorldPos;
        out vec2 vUv;

        void main() {
            vec4 wp = uModel * vec4(aPos, 1.0);
            vWorldPos = wp.xyz;
            vNormal = normalize(mat3(uModel) * aNormal);
            vUv = aUv;
            gl_Position = uViewProj * wp;
        }
    """

    const val VFX_FRAGMENT = """#version 300 es
        precision highp float;

        in vec3 vNormal;
        in vec3 vWorldPos;
        in vec2 vUv;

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
    // 6. SOFT GROUND CONTACT SHADOW SHADER
    // =========================================================================
    const val SHADOW_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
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

    fun createProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertexSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSrc)
        val prog = GLES30.glCreateProgram()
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
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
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

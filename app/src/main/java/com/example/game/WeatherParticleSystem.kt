package com.example.game

import com.example.data.BattleMap
import com.example.data.WeatherBiome
import com.example.data.WeatherPhase
import kotlin.math.sin
import kotlin.random.Random

enum class WeatherParticleKind {
    RAIN_STREAKS,
    SNOW_FLURRIES,
    VOLCANIC_ASH,
    SANDSTORM_GRIT,
    AMBIENT_MOTES,
}

data class WeatherParticleProfile(
    val kind: WeatherParticleKind,
    val activeCount: Int,
    val velX: Float,
    val velY: Float,
    val velZ: Float,
    val width: Float,
    val length: Float,
    val colorR: Float,
    val colorG: Float,
    val colorB: Float,
    val alpha: Float,
    val swirlAmp: Float,
    val swirlFreq: Float,
)

/**
 * GPU-instanced weather particle simulation supporting up to [MAX_PARTICLES] (320) particles
 * stored in a pre-allocated flat float buffer (x, y, z, seed) for zero per-frame heap allocations.
 */
class WeatherParticleSystem(
    seed: Int = 1337,
) {
    companion object {
        const val MAX_PARTICLES = 320
        const val FLOATS_PER_INSTANCE = 4

        const val MIN_X = -28f
        const val MAX_X = 28f
        const val MIN_Y = 0.4f
        const val MAX_Y = 18.5f
        const val MIN_Z = -42f
        const val MAX_Z = 22f

        fun resolveProfile(
            phase: WeatherPhase,
            map: BattleMap,
        ): WeatherParticleProfile {
            // Explicit global weather phases override biome defaults for rich dynamic weather progression
            when (phase) {
                WeatherPhase.SNOW_BLIZZARD -> {
                    return WeatherParticleProfile(
                        kind = WeatherParticleKind.SNOW_FLURRIES,
                        activeCount = 320,
                        velX = 8.8f,
                        velY = -4.0f,
                        velZ = 2.2f,
                        width = 0.14f,
                        length = 0.24f,
                        colorR = 0.88f,
                        colorG = 0.95f,
                        colorB = 1.0f,
                        alpha = 0.46f,
                        swirlAmp = 1.6f,
                        swirlFreq = 2.4f,
                    )
                }

                WeatherPhase.RAIN_STORM -> {
                    return WeatherParticleProfile(
                        kind = WeatherParticleKind.RAIN_STREAKS,
                        activeCount = 320,
                        velX = 4.2f,
                        velY = -20.5f,
                        velZ = 1.4f,
                        width = 0.046f,
                        length = 1.28f,
                        colorR = 0.58f + map.neonR * 0.25f,
                        colorG = 0.82f + map.neonG * 0.15f,
                        colorB = 1.0f,
                        alpha = 0.38f,
                        swirlAmp = 0.15f,
                        swirlFreq = 1.0f,
                    )
                }

                WeatherPhase.EMBER_FOG -> {
                    return WeatherParticleProfile(
                        kind = WeatherParticleKind.VOLCANIC_ASH,
                        activeCount = 300,
                        velX = 4.8f,
                        velY = 2.2f,
                        velZ = 1.1f,
                        width = 0.12f,
                        length = 0.22f,
                        colorR = 1.85f,
                        colorG = 0.60f,
                        colorB = 0.18f,
                        alpha = 0.46f,
                        swirlAmp = 1.6f,
                        swirlFreq = 2.2f,
                    )
                }

                WeatherPhase.DAWN_MIST -> {
                    return WeatherParticleProfile(
                        kind = WeatherParticleKind.AMBIENT_MOTES,
                        activeCount = 180,
                        velX = 2.2f,
                        velY = 0.25f,
                        velZ = 0.5f,
                        width = 0.11f,
                        length = 0.15f,
                        colorR = 0.95f,
                        colorG = 0.84f,
                        colorB = 0.72f,
                        alpha = 0.28f,
                        swirlAmp = 0.75f,
                        swirlFreq = 1.2f,
                    )
                }

                else -> {
                    Unit
                }
            }

            return when (map.weatherBiome) {
                WeatherBiome.ARCTIC_FROST -> {
                    when (phase) {
                        WeatherPhase.SANDSTORM -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.SNOW_FLURRIES,
                                activeCount = 320,
                                velX = 9.5f,
                                velY = -4.2f,
                                velZ = 2.4f,
                                width = 0.14f,
                                length = 0.24f,
                                colorR = 0.86f,
                                colorG = 0.94f,
                                colorB = 1.0f,
                                alpha = 0.44f,
                                swirlAmp = 1.6f,
                                swirlFreq = 2.4f,
                            )
                        }

                        WeatherPhase.TACTICAL_NIGHT -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.SNOW_FLURRIES,
                                activeCount = 260,
                                velX = 2.2f,
                                velY = -2.4f,
                                velZ = 0.9f,
                                width = 0.13f,
                                length = 0.15f,
                                colorR = 0.68f,
                                colorG = 0.86f,
                                colorB = 1.0f,
                                alpha = 0.36f,
                                swirlAmp = 1.2f,
                                swirlFreq = 1.7f,
                            )
                        }

                        else -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.SNOW_FLURRIES,
                                activeCount = 220,
                                velX = 2.6f,
                                velY = -2.6f,
                                velZ = 0.8f,
                                width = 0.12f,
                                length = 0.14f,
                                colorR = 0.88f,
                                colorG = 0.95f,
                                colorB = 1.0f,
                                alpha = 0.34f,
                                swirlAmp = 1.1f,
                                swirlFreq = 1.6f,
                            )
                        }
                    }
                }

                WeatherBiome.VOLCANIC -> {
                    when (phase) {
                        WeatherPhase.SANDSTORM -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.VOLCANIC_ASH,
                                activeCount = 320,
                                velX = 8.4f,
                                velY = 1.8f,
                                velZ = 1.6f,
                                width = 0.13f,
                                length = 0.26f,
                                colorR = 1.65f,
                                colorG = 0.62f,
                                colorB = 0.18f,
                                alpha = 0.46f,
                                swirlAmp = 1.8f,
                                swirlFreq = 2.6f,
                            )
                        }

                        WeatherPhase.TACTICAL_NIGHT -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.VOLCANIC_ASH,
                                activeCount = 260,
                                velX = 2.8f,
                                velY = 2.4f,
                                velZ = 0.6f,
                                width = 0.11f,
                                length = 0.18f,
                                colorR = 1.95f,
                                colorG = 0.68f,
                                colorB = 0.16f,
                                alpha = 0.48f,
                                swirlAmp = 1.5f,
                                swirlFreq = 2.1f,
                            )
                        }

                        else -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.VOLCANIC_ASH,
                                activeCount = 230,
                                velX = 3.4f,
                                velY = 1.9f,
                                velZ = 0.7f,
                                width = 0.11f,
                                length = 0.16f,
                                colorR = 1.55f,
                                colorG = 0.56f,
                                colorB = 0.16f,
                                alpha = 0.40f,
                                swirlAmp = 1.4f,
                                swirlFreq = 2.0f,
                            )
                        }
                    }
                }

                WeatherBiome.HUMID_RAIN -> {
                    when (phase) {
                        WeatherPhase.SANDSTORM -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.RAIN_STREAKS,
                                activeCount = 320,
                                velX = 4.6f,
                                velY = -20.0f,
                                velZ = 1.4f,
                                width = 0.045f,
                                length = 1.25f,
                                colorR = 0.58f,
                                colorG = 0.84f,
                                colorB = 1.0f,
                                alpha = 0.34f,
                                swirlAmp = 0.15f,
                                swirlFreq = 1.0f,
                            )
                        }

                        WeatherPhase.TACTICAL_NIGHT -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.RAIN_STREAKS,
                                activeCount = 300,
                                velX = 2.6f,
                                velY = -18.0f,
                                velZ = 0.8f,
                                width = 0.042f,
                                length = 1.15f,
                                colorR = 0.42f + map.neonR * 0.45f,
                                colorG = 0.66f + map.neonG * 0.35f,
                                colorB = 0.92f + map.neonB * 0.25f,
                                alpha = 0.36f,
                                swirlAmp = 0.10f,
                                swirlFreq = 0.8f,
                            )
                        }

                        WeatherPhase.CRIMSON_DUSK -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.RAIN_STREAKS,
                                activeCount = 240,
                                velX = 2.1f,
                                velY = -16.0f,
                                velZ = 0.6f,
                                width = 0.040f,
                                length = 0.98f,
                                colorR = 0.92f,
                                colorG = 0.66f,
                                colorB = 0.62f,
                                alpha = 0.30f,
                                swirlAmp = 0.12f,
                                swirlFreq = 0.9f,
                            )
                        }

                        else -> {
                            if (map == BattleMap.PARIS) {
                                WeatherParticleProfile(
                                    kind = WeatherParticleKind.RAIN_STREAKS,
                                    activeCount = 220,
                                    velX = 1.8f,
                                    velY = -15.5f,
                                    velZ = 0.5f,
                                    width = 0.038f,
                                    length = 0.92f,
                                    colorR = 0.66f,
                                    colorG = 0.84f,
                                    colorB = 1.0f,
                                    alpha = 0.28f,
                                    swirlAmp = 0.10f,
                                    swirlFreq = 0.8f,
                                )
                            } else {
                                WeatherParticleProfile(
                                    kind = WeatherParticleKind.AMBIENT_MOTES,
                                    activeCount = 160,
                                    velX = 2.4f,
                                    velY = -0.35f,
                                    velZ = 0.4f,
                                    width = 0.09f,
                                    length = 0.12f,
                                    colorR = 0.78f,
                                    colorG = 0.86f,
                                    colorB = 0.96f,
                                    alpha = 0.24f,
                                    swirlAmp = 0.65f,
                                    swirlFreq = 1.3f,
                                )
                            }
                        }
                    }
                }

                WeatherBiome.TEMPERATE_URBAN -> {
                    when (phase) {
                        WeatherPhase.SANDSTORM -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.RAIN_STREAKS,
                                activeCount = 290,
                                velX = 4.4f,
                                velY = -18.5f,
                                velZ = 1.2f,
                                width = 0.042f,
                                length = 1.12f,
                                colorR = 0.62f,
                                colorG = 0.82f,
                                colorB = 0.98f,
                                alpha = 0.32f,
                                swirlAmp = 0.14f,
                                swirlFreq = 0.95f,
                            )
                        }

                        WeatherPhase.CRIMSON_DUSK -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.AMBIENT_MOTES,
                                activeCount = 180,
                                velX = 2.6f,
                                velY = -0.35f,
                                velZ = 0.55f,
                                width = 0.09f,
                                length = 0.14f,
                                colorR = 0.92f,
                                colorG = 0.78f,
                                colorB = 0.66f,
                                alpha = 0.25f,
                                swirlAmp = 0.68f,
                                swirlFreq = 1.35f,
                            )
                        }

                        WeatherPhase.TACTICAL_NIGHT -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.AMBIENT_MOTES,
                                activeCount = 190,
                                velX = 2.4f,
                                velY = -0.40f,
                                velZ = 0.50f,
                                width = 0.085f,
                                length = 0.14f,
                                colorR = 0.52f + map.neonR * 0.28f,
                                colorG = 0.72f + map.neonG * 0.22f,
                                colorB = 0.94f,
                                alpha = 0.28f,
                                swirlAmp = 0.72f,
                                swirlFreq = 1.45f,
                            )
                        }

                        else -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.AMBIENT_MOTES,
                                activeCount = 155,
                                velX = 2.1f,
                                velY = -0.25f,
                                velZ = 0.45f,
                                width = 0.088f,
                                length = 0.13f,
                                colorR = 0.78f,
                                colorG = 0.85f,
                                colorB = 0.94f,
                                alpha = 0.22f,
                                swirlAmp = 0.60f,
                                swirlFreq = 1.25f,
                            )
                        }
                    }
                }

                WeatherBiome.MARITIME_URBAN -> {
                    when (phase) {
                        WeatherPhase.SANDSTORM -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.RAIN_STREAKS,
                                activeCount = 320,
                                velX = 5.0f,
                                velY = -19.8f,
                                velZ = 1.3f,
                                width = 0.044f,
                                length = 1.22f,
                                colorR = 0.64f,
                                colorG = 0.76f,
                                colorB = 0.88f,
                                alpha = 0.36f,
                                swirlAmp = 0.16f,
                                swirlFreq = 1.05f,
                            )
                        }

                        WeatherPhase.CRIMSON_DUSK -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.RAIN_STREAKS,
                                activeCount = 240,
                                velX = 2.4f,
                                velY = -15.8f,
                                velZ = 0.65f,
                                width = 0.038f,
                                length = 0.96f,
                                colorR = 0.82f,
                                colorG = 0.74f,
                                colorB = 0.72f,
                                alpha = 0.30f,
                                swirlAmp = 0.12f,
                                swirlFreq = 0.9f,
                            )
                        }

                        WeatherPhase.TACTICAL_NIGHT -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.AMBIENT_MOTES,
                                activeCount = 200,
                                velX = 2.5f,
                                velY = -0.30f,
                                velZ = 0.60f,
                                width = 0.105f,
                                length = 0.15f,
                                colorR = 0.64f,
                                colorG = 0.74f,
                                colorB = 0.84f,
                                alpha = 0.28f,
                                swirlAmp = 0.78f,
                                swirlFreq = 1.35f,
                            )
                        }

                        else -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.RAIN_STREAKS,
                                activeCount = 210,
                                velX = 2.0f,
                                velY = -14.6f,
                                velZ = 0.55f,
                                width = 0.036f,
                                length = 0.88f,
                                colorR = 0.68f,
                                colorG = 0.78f,
                                colorB = 0.88f,
                                alpha = 0.27f,
                                swirlAmp = 0.11f,
                                swirlFreq = 0.85f,
                            )
                        }
                    }
                }

                WeatherBiome.ARID_DESERT -> {
                    when (phase) {
                        WeatherPhase.SANDSTORM -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.SANDSTORM_GRIT,
                                activeCount = 320,
                                velX = 15.5f,
                                velY = -1.6f,
                                velZ = 3.2f,
                                width = 0.065f,
                                length = 0.72f,
                                colorR = 0.96f,
                                colorG = 0.68f,
                                colorB = 0.38f,
                                alpha = 0.38f,
                                swirlAmp = 0.85f,
                                swirlFreq = 2.8f,
                            )
                        }

                        WeatherPhase.CRIMSON_DUSK -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.SANDSTORM_GRIT,
                                activeCount = 210,
                                velX = 6.2f,
                                velY = -0.45f,
                                velZ = 1.1f,
                                width = 0.075f,
                                length = 0.34f,
                                colorR = 1.0f,
                                colorG = 0.56f,
                                colorB = 0.28f,
                                alpha = 0.30f,
                                swirlAmp = 0.65f,
                                swirlFreq = 1.8f,
                            )
                        }

                        WeatherPhase.TACTICAL_NIGHT -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.AMBIENT_MOTES,
                                activeCount = 190,
                                velX = 3.2f,
                                velY = -0.4f,
                                velZ = 0.6f,
                                width = 0.085f,
                                length = 0.16f,
                                colorR = 0.52f,
                                colorG = 0.66f,
                                colorB = 0.92f,
                                alpha = 0.30f,
                                swirlAmp = 0.8f,
                                swirlFreq = 1.6f,
                            )
                        }

                        else -> {
                            WeatherParticleProfile(
                                kind = WeatherParticleKind.SANDSTORM_GRIT,
                                activeCount = 170,
                                velX = 4.2f,
                                velY = -0.3f,
                                velZ = 0.7f,
                                width = 0.08f,
                                length = 0.22f,
                                colorR = 0.94f,
                                colorG = 0.74f,
                                colorB = 0.48f,
                                alpha = 0.24f,
                                swirlAmp = 0.55f,
                                swirlFreq = 1.4f,
                            )
                        }
                    }
                }
            }
        }
    }

    /** Flat instance buffer: `[x0, y0, z0, seed0, x1, y1, z1, seed1, ...]`. */
    val instanceData = FloatArray(MAX_PARTICLES * FLOATS_PER_INSTANCE)

    var activeProfile: WeatherParticleProfile = resolveProfile(WeatherPhase.CANYON_NOON, BattleMap.NEW_YORK)
        private set

    private var lastPhase: WeatherPhase = WeatherPhase.CANYON_NOON
    private var lastMap: BattleMap = BattleMap.NEW_YORK

    init {
        val rng = Random(seed)
        val spanX = MAX_X - MIN_X
        val spanY = MAX_Y - MIN_Y
        val spanZ = MAX_Z - MIN_Z
        for (i in 0 until MAX_PARTICLES) {
            val base = i * FLOATS_PER_INSTANCE
            instanceData[base] = MIN_X + rng.nextFloat() * spanX
            instanceData[base + 1] = MIN_Y + rng.nextFloat() * spanY
            instanceData[base + 2] = MIN_Z + rng.nextFloat() * spanZ
            // Pack normalized scale + phase seed in [0.55 .. 1.35]
            instanceData[base + 3] = 0.55f + rng.nextFloat() * 0.80f
        }
    }

    fun update(
        dt: Float,
        worldTime: Float,
        phase: WeatherPhase,
        map: BattleMap,
        dustIntensity: Float,
    ) {
        if (phase != lastPhase || map != lastMap) {
            lastPhase = phase
            lastMap = map
            activeProfile = resolveProfile(phase, map)
        }
        val p = activeProfile
        val count = p.activeCount.coerceIn(0, MAX_PARTICLES)
        val windBoost = 0.85f + dustIntensity * 0.45f
        val vxBase = p.velX * windBoost
        val vyBase = p.velY
        val vzBase = p.velZ * windBoost
        val spanX = MAX_X - MIN_X
        val spanY = MAX_Y - MIN_Y
        val spanZ = MAX_Z - MIN_Z

        for (i in 0 until count) {
            val base = i * FLOATS_PER_INSTANCE
            val seed = instanceData[base + 3]
            val speedVar = 0.72f + (seed - 0.55f) * 0.65f
            val swirl = sin(worldTime * p.swirlFreq + i * 0.73f) * p.swirlAmp

            var x = instanceData[base] + (vxBase + swirl * 0.65f) * speedVar * dt
            var y = instanceData[base + 1] + (vyBase + swirl * 0.35f) * speedVar * dt
            var z = instanceData[base + 2] + (vzBase + swirl * 0.30f) * speedVar * dt

            if (x > MAX_X) {
                x -= spanX
            } else if (x < MIN_X) {
                x += spanX
            }
            if (y > MAX_Y) {
                y -= spanY
            } else if (y < MIN_Y) {
                y += spanY
            }
            if (z > MAX_Z) {
                z -= spanZ
            } else if (z < MIN_Z) {
                z += spanZ
            }

            instanceData[base] = x
            instanceData[base + 1] = y
            instanceData[base + 2] = z
        }
    }
}

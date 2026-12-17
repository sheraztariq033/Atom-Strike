package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.data.BattleMap
import com.example.data.EnemyArchetype
import com.example.data.UpgradeId
import com.example.data.WeatherPhase
import kotlin.math.cos
import kotlin.math.sin

/**
 * Icon/image-first tactical vector badges for upgrades, weather, city landmarks, and animated enemies.
 */
@Composable
fun UpgradeVisualIcon(
    id: UpgradeId,
    accent: Color,
    modifier: Modifier = Modifier.size(34.dp),
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val stroke = Stroke(width = w * 0.08f, cap = StrokeCap.Round)

        when (id) {
            UpgradeId.THERMOBARIC_BLAST -> {
                drawCircle(accent.copy(alpha = 0.22f), radius = w * 0.44f, center = Offset(cx, cy))
                drawCircle(accent, radius = w * 0.30f, center = Offset(cx, cy), style = stroke)
                drawCircle(Color.White, radius = w * 0.12f, center = Offset(cx, cy))
            }

            UpgradeId.TWIN_SALVO -> {
                for (dx in floatArrayOf(-0.18f, 0.18f)) {
                    val path =
                        Path().apply {
                            moveTo(cx + w * dx, h * 0.14f)
                            lineTo(cx + w * (dx + 0.11f), h * 0.42f)
                            lineTo(cx + w * (dx + 0.07f), h * 0.84f)
                            lineTo(cx + w * (dx - 0.07f), h * 0.84f)
                            lineTo(cx + w * (dx - 0.11f), h * 0.42f)
                            close()
                        }
                    drawPath(path, accent)
                }
            }

            UpgradeId.RAPID_AUTOLOADER -> {
                drawArc(
                    color = accent,
                    startAngle = -60f,
                    sweepAngle = 280f,
                    useCenter = false,
                    topLeft = Offset(w * 0.15f, h * 0.15f),
                    size = Size(w * 0.70f, h * 0.70f),
                    style = stroke,
                )
                drawLine(accent, Offset(cx, cy), Offset(cx + w * 0.22f, cy - h * 0.14f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
            }

            UpgradeId.CIWS_RAILGUNS, UpgradeId.OVERCLOCK_TURRET_OVERDRIVE -> {
                drawRoundRect(accent.copy(alpha = 0.25f), Offset(w * 0.22f, h * 0.48f), Size(w * 0.56f, h * 0.34f), CornerRadius(6f, 6f))
                drawRoundRect(accent, Offset(w * 0.22f, h * 0.48f), Size(w * 0.56f, h * 0.34f), CornerRadius(6f, 6f), style = stroke)
                drawLine(
                    accent,
                    Offset(cx - w * 0.12f, h * 0.48f),
                    Offset(cx - w * 0.12f, h * 0.14f),
                    strokeWidth = w * 0.09f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    accent,
                    Offset(cx + w * 0.12f, h * 0.48f),
                    Offset(cx + w * 0.12f, h * 0.14f),
                    strokeWidth = w * 0.09f,
                    cap = StrokeCap.Round,
                )
            }

            UpgradeId.AEGIS_CAPACITOR, UpgradeId.OVERCLOCK_AEGIS_SURGE -> {
                val shield =
                    Path().apply {
                        moveTo(cx, h * 0.12f)
                        lineTo(w * 0.82f, h * 0.28f)
                        lineTo(w * 0.74f, h * 0.68f)
                        lineTo(cx, h * 0.88f)
                        lineTo(w * 0.26f, h * 0.68f)
                        lineTo(w * 0.18f, h * 0.28f)
                        close()
                    }
                drawPath(shield, accent.copy(alpha = 0.22f))
                drawPath(shield, accent, style = stroke)
            }

            UpgradeId.REPAIR_NANOBOTS -> {
                drawRoundRect(accent, Offset(cx - w * 0.11f, h * 0.18f), Size(w * 0.22f, h * 0.64f), CornerRadius(4f, 4f))
                drawRoundRect(accent, Offset(w * 0.18f, cy - h * 0.11f), Size(w * 0.64f, h * 0.22f), CornerRadius(4f, 4f))
            }

            else -> {
                // High-energy lightning / reactor bolt
                val bolt =
                    Path().apply {
                        moveTo(cx + w * 0.08f, h * 0.12f)
                        lineTo(w * 0.26f, cy + h * 0.04f)
                        lineTo(cx + w * 0.02f, cy + h * 0.04f)
                        lineTo(cx - w * 0.08f, h * 0.88f)
                        lineTo(w * 0.74f, cy - h * 0.04f)
                        lineTo(cx - w * 0.02f, cy - h * 0.04f)
                        close()
                    }
                drawPath(bolt, accent)
            }
        }
    }
}

@Composable
fun WeatherVisualIcon(
    phase: WeatherPhase,
    modifier: Modifier = Modifier.size(18.dp),
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        when (phase) {
            WeatherPhase.CANYON_NOON, WeatherPhase.DAWN_MIST -> {
                val c = if (phase == WeatherPhase.CANYON_NOON) Color(0xFFFFD166) else Color(0xFFFFB07C)
                drawCircle(c, radius = w * 0.26f, center = Offset(cx, cy))
                for (i in 0 until 8) {
                    val a = i * 0.785398f
                    drawLine(
                        c,
                        Offset(cx + cos(a) * w * 0.34f, cy + sin(a) * h * 0.34f),
                        Offset(cx + cos(a) * w * 0.46f, cy + sin(a) * h * 0.46f),
                        strokeWidth = w * 0.08f,
                        cap = StrokeCap.Round,
                    )
                }
            }

            WeatherPhase.CRIMSON_DUSK, WeatherPhase.EMBER_FOG -> {
                val c = Color(0xFFFF6B35)
                drawArc(c, 180f, 180f, true, Offset(w * 0.18f, h * 0.28f), Size(w * 0.64f, h * 0.64f))
                drawLine(
                    Color(0xFFFFB020),
                    Offset(w * 0.12f, h * 0.66f),
                    Offset(w * 0.88f, h * 0.66f),
                    strokeWidth = w * 0.09f,
                    cap = StrokeCap.Round,
                )
            }

            WeatherPhase.RAIN_STORM -> {
                val c = Color(0xFF60C8FF)
                drawRoundRect(Color(0xFF9FB8CC), Offset(w * 0.16f, h * 0.22f), Size(w * 0.68f, h * 0.30f), CornerRadius(8f, 8f))
                for (dx in floatArrayOf(0.30f, 0.50f, 0.70f)) {
                    drawLine(
                        c,
                        Offset(w * dx, h * 0.60f),
                        Offset(w * (dx - 0.08f), h * 0.86f),
                        strokeWidth = w * 0.09f,
                        cap = StrokeCap.Round,
                    )
                }
            }

            WeatherPhase.SNOW_BLIZZARD -> {
                val c = Color(0xFFD6F4FF)
                for (i in 0 until 6) {
                    val a = i * 1.0472f
                    drawLine(
                        c,
                        Offset(cx, cy),
                        Offset(cx + cos(a) * w * 0.40f, cy + sin(a) * h * 0.40f),
                        strokeWidth = w * 0.09f,
                        cap = StrokeCap.Round,
                    )
                }
            }

            WeatherPhase.SANDSTORM -> {
                val c = Color(0xFFE8B45A)
                for (y in floatArrayOf(0.30f, 0.52f, 0.74f)) {
                    drawLine(c, Offset(w * 0.14f, h * y), Offset(w * 0.86f, h * y), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                }
            }

            WeatherPhase.TACTICAL_NIGHT -> {
                drawCircle(Color(0xFF9AC5FF), radius = w * 0.34f, center = Offset(cx, cy))
                drawCircle(Color(0xFF0A1220), radius = w * 0.26f, center = Offset(cx + w * 0.14f, cy - h * 0.08f))
            }
        }
    }
}

@Composable
fun CityLandmarkIcon(
    map: BattleMap,
    accent: Color,
    modifier: Modifier = Modifier.size(28.dp),
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        when (map) {
            BattleMap.NEW_YORK -> {
                // Art Deco stepped Empire spire
                drawRect(accent.copy(alpha = 0.85f), Offset(w * 0.24f, h * 0.62f), Size(w * 0.52f, h * 0.30f))
                drawRect(accent, Offset(w * 0.34f, h * 0.34f), Size(w * 0.32f, h * 0.28f))
                drawLine(Color.White, Offset(cx, h * 0.08f), Offset(cx, h * 0.34f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
            }

            BattleMap.TOKYO -> {
                // Layered Pagoda Megatower
                for (tier in 0..2) {
                    val y = h * (0.24f + tier * 0.22f)
                    val half = w * (0.18f + tier * 0.12f)
                    drawLine(accent, Offset(cx - half, y), Offset(cx + half, y), strokeWidth = w * 0.10f, cap = StrokeCap.Round)
                }
                drawRect(accent.copy(alpha = 0.75f), Offset(w * 0.38f, h * 0.26f), Size(w * 0.24f, h * 0.64f))
            }

            BattleMap.LONDON -> {
                // Big Ben Gothic clock tower
                drawRect(accent.copy(alpha = 0.85f), Offset(w * 0.32f, h * 0.32f), Size(w * 0.36f, h * 0.60f))
                val spire =
                    Path().apply {
                        moveTo(cx, h * 0.08f)
                        lineTo(w * 0.68f, h * 0.32f)
                        lineTo(w * 0.32f, h * 0.32f)
                        close()
                    }
                drawPath(spire, accent)
                drawCircle(Color(0xFFFFF0B8), radius = w * 0.11f, center = Offset(cx, h * 0.48f))
            }

            BattleMap.PARIS -> {
                // Eiffel lattice silhouette
                val tower =
                    Path().apply {
                        moveTo(cx, h * 0.08f)
                        lineTo(w * 0.78f, h * 0.90f)
                        lineTo(w * 0.60f, h * 0.90f)
                        lineTo(cx, h * 0.56f)
                        lineTo(w * 0.40f, h * 0.90f)
                        lineTo(w * 0.22f, h * 0.90f)
                        close()
                    }
                drawPath(tower, accent)
            }

            BattleMap.CAIRO -> {
                // Twin Pyramids + Obelisk
                val pyr =
                    Path().apply {
                        moveTo(cx, h * 0.18f)
                        lineTo(w * 0.88f, h * 0.88f)
                        lineTo(w * 0.12f, h * 0.88f)
                        close()
                    }
                drawPath(pyr, accent)
                drawLine(Color(0xFFFFF0B8), Offset(cx, h * 0.18f), Offset(cx, h * 0.88f), strokeWidth = w * 0.06f)
            }

            BattleMap.NEO_MOSCOW -> {
                // Armored Onion Dome Fortress
                drawRect(accent.copy(alpha = 0.8f), Offset(w * 0.24f, h * 0.52f), Size(w * 0.52f, h * 0.38f))
                drawCircle(accent, radius = w * 0.24f, center = Offset(cx, h * 0.40f))
                drawLine(Color.White, Offset(cx, h * 0.08f), Offset(cx, h * 0.20f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
            }

            else -> {
                // Wilds / Ridge silhouette
                val ridge =
                    Path().apply {
                        moveTo(w * 0.10f, h * 0.86f)
                        lineTo(w * 0.36f, h * 0.34f)
                        lineTo(w * 0.54f, h * 0.56f)
                        lineTo(w * 0.72f, h * 0.22f)
                        lineTo(w * 0.92f, h * 0.86f)
                        close()
                    }
                drawPath(ridge, accent)
            }
        }
    }
}

/**
 * Live animated tactical hologram preview for each of the 9 enemy archetypes in the Enemy Gallery.
 */
@Composable
fun EnemyPortraitCanvas(
    archetype: EnemyArchetype,
    animatedPhaseProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val accent = Color(archetype.accentHex)
    Canvas(modifier = modifier) {
        val animatedPhase = animatedPhaseProvider()
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.54f
        val pulse = 0.75f + 0.25f * sin(animatedPhase)
        val stride = sin(animatedPhase * 1.4f) * (w * 0.06f)
        val bob = sin(animatedPhase * 1.8f) * (h * 0.03f)

        // Hologram base platform ring
        drawOval(
            color = accent.copy(alpha = 0.20f * pulse),
            topLeft = Offset(w * 0.14f, h * 0.78f),
            size = Size(w * 0.72f, h * 0.14f),
        )
        drawOval(
            color = accent.copy(alpha = 0.72f),
            topLeft = Offset(w * 0.14f, h * 0.78f),
            size = Size(w * 0.72f, h * 0.14f),
            style = Stroke(width = 2.2f),
        )

        val bodyMetal = Color(0xFF283444)
        val darkMetal = Color(0xFF17202B)

        when (archetype) {
            EnemyArchetype.CYBORG_TROOPER -> {
                // Articulated legs
                drawLine(
                    bodyMetal,
                    Offset(cx - w * 0.08f, cy + h * 0.08f),
                    Offset(cx - w * 0.10f + stride, h * 0.80f),
                    strokeWidth =
                        w * 0.07f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    bodyMetal,
                    Offset(cx + w * 0.08f, cy + h * 0.08f),
                    Offset(cx + w * 0.10f - stride, h * 0.80f),
                    strokeWidth =
                        w * 0.07f,
                    cap = StrokeCap.Round,
                )
                // Torso & chest core
                drawRoundRect(bodyMetal, Offset(cx - w * 0.14f, cy - h * 0.18f + bob), Size(w * 0.28f, h * 0.28f), CornerRadius(10f, 10f))
                drawCircle(accent, radius = w * 0.05f * pulse, center = Offset(cx, cy - h * 0.05f + bob))
                // Helmet & glowing cyan visor
                drawCircle(darkMetal, radius = w * 0.10f, center = Offset(cx, cy - h * 0.28f + bob))
                drawRoundRect(accent, Offset(cx - w * 0.08f, cy - h * 0.30f + bob), Size(w * 0.16f, h * 0.045f), CornerRadius(4f, 4f))
                // Plasma rifle
                drawLine(
                    accent,
                    Offset(cx + w * 0.10f, cy - h * 0.06f + bob),
                    Offset(cx + w * 0.34f, cy - h * 0.10f + bob),
                    strokeWidth =
                        w * 0.055f,
                    cap = StrokeCap.Round,
                )
            }

            EnemyArchetype.CYBORG_BERSERKER -> {
                // Sprinting legs
                drawLine(
                    darkMetal,
                    Offset(cx - w * 0.08f, cy + h * 0.08f),
                    Offset(cx - w * 0.14f + stride * 1.4f, h * 0.80f),
                    strokeWidth =
                        w * 0.075f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    darkMetal,
                    Offset(cx + w * 0.08f, cy + h * 0.08f),
                    Offset(cx + w * 0.14f - stride * 1.4f, h * 0.80f),
                    strokeWidth =
                        w * 0.075f,
                    cap = StrokeCap.Round,
                )
                // Spiked torso
                drawRoundRect(
                    Color(0xFF441A2C),
                    Offset(cx - w * 0.15f, cy - h * 0.19f + bob),
                    Size(w * 0.30f, h * 0.29f),
                    CornerRadius(10f, 10f),
                )
                drawCircle(accent, radius = w * 0.09f, center = Offset(cx, cy - h * 0.29f + bob))
                // Twin glowing plasma energy blades
                val swing = cos(animatedPhase * 2.0f) * (h * 0.08f)
                drawLine(
                    accent,
                    Offset(cx - w * 0.15f, cy - h * 0.08f + bob),
                    Offset(cx - w * 0.38f, cy + h * 0.06f + swing),
                    strokeWidth =
                        w * 0.06f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    accent,
                    Offset(cx + w * 0.15f, cy - h * 0.08f + bob),
                    Offset(cx + w * 0.38f, cy + h * 0.06f - swing),
                    strokeWidth =
                        w * 0.06f,
                    cap = StrokeCap.Round,
                )
            }

            EnemyArchetype.CYBORG_SHIELD_GUARD -> {
                // Heavy armored legs
                drawLine(
                    bodyMetal,
                    Offset(cx - w * 0.10f, cy + h * 0.08f),
                    Offset(cx - w * 0.10f + stride * 0.6f, h * 0.80f),
                    strokeWidth =
                        w * 0.09f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    bodyMetal,
                    Offset(cx + w * 0.10f, cy + h * 0.08f),
                    Offset(cx + w * 0.10f - stride * 0.6f, h * 0.80f),
                    strokeWidth =
                        w * 0.09f,
                    cap = StrokeCap.Round,
                )
                // Heavy exo-torso
                drawRoundRect(bodyMetal, Offset(cx - w * 0.18f, cy - h * 0.22f + bob), Size(w * 0.36f, h * 0.32f), CornerRadius(12f, 12f))
                // Large holographic energy riot shield in front
                drawRoundRect(
                    accent.copy(alpha = 0.28f),
                    Offset(cx + w * 0.06f, cy - h * 0.28f + bob),
                    Size(w * 0.28f, h * 0.50f),
                    CornerRadius(10f, 10f),
                )
                drawRoundRect(
                    accent,
                    Offset(cx + w * 0.06f, cy - h * 0.28f + bob),
                    Size(w * 0.28f, h * 0.50f),
                    CornerRadius(10f, 10f),
                    style = Stroke(width = 3.5f),
                )
            }

            EnemyArchetype.HOVER_DRONE -> {
                val hoverY = cy - h * 0.06f + bob * 1.8f
                // Anti-gravity cyan thrusters underneath
                drawOval(accent.copy(alpha = 0.55f * pulse), Offset(cx - w * 0.30f, hoverY + h * 0.10f), Size(w * 0.22f, h * 0.08f))
                drawOval(accent.copy(alpha = 0.55f * pulse), Offset(cx + w * 0.08f, hoverY + h * 0.10f), Size(w * 0.22f, h * 0.08f))
                // Sleek floating chassis
                val hull =
                    Path().apply {
                        moveTo(cx, hoverY - h * 0.14f)
                        lineTo(cx + w * 0.34f, hoverY + h * 0.04f)
                        lineTo(cx + w * 0.22f, hoverY + h * 0.12f)
                        lineTo(cx - w * 0.22f, hoverY + h * 0.12f)
                        lineTo(cx - w * 0.34f, hoverY + h * 0.04f)
                        close()
                    }
                drawPath(hull, bodyMetal)
                drawPath(hull, accent, style = Stroke(width = 2.6f))
                // Dorsal rail turret
                drawLine(
                    accent,
                    Offset(cx, hoverY - h * 0.12f),
                    Offset(cx + w * 0.32f, hoverY - h * 0.18f),
                    strokeWidth = w * 0.055f,
                    cap = StrokeCap.Round,
                )
            }

            EnemyArchetype.ARACHNID -> {
                for (side in floatArrayOf(-1f, 1f)) {
                    for (leg in -1..1) {
                        val lift = sin(animatedPhase * 2f + leg * 1.4f + side) * h * 0.04f
                        drawLine(
                            bodyMetal,
                            Offset(cx + side * w * 0.10f, cy + leg * h * 0.04f),
                            Offset(cx + side * w * 0.34f, cy + h * 0.16f + lift),
                            strokeWidth = w * 0.05f,
                            cap = StrokeCap.Round,
                        )
                    }
                }
                drawOval(darkMetal, Offset(cx - w * 0.20f, cy - h * 0.14f + bob), Size(w * 0.40f, h * 0.24f))
                drawCircle(accent, radius = w * 0.05f, center = Offset(cx - w * 0.07f, cy - h * 0.02f + bob))
                drawCircle(accent, radius = w * 0.05f, center = Offset(cx + w * 0.07f, cy - h * 0.02f + bob))
            }

            EnemyArchetype.VIPER -> {
                val hoverY = cy - h * 0.10f + bob * 2.0f
                val wings =
                    Path().apply {
                        moveTo(cx, hoverY - h * 0.18f)
                        lineTo(cx + w * 0.38f, hoverY + h * 0.10f)
                        lineTo(cx + w * 0.12f, hoverY + h * 0.04f)
                        lineTo(cx, hoverY + h * 0.18f)
                        lineTo(cx - w * 0.12f, hoverY + h * 0.04f)
                        lineTo(cx - w * 0.38f, hoverY + h * 0.10f)
                        close()
                    }
                drawPath(wings, bodyMetal)
                drawPath(wings, accent, style = Stroke(width = 2.8f))
            }

            EnemyArchetype.IRONCLAD, EnemyArchetype.COLOSSUS -> {
                val scale = if (archetype == EnemyArchetype.COLOSSUS) 1.18f else 0.95f
                drawRoundRect(
                    bodyMetal,
                    Offset(cx - w * 0.20f * scale, cy - h * 0.24f * scale + bob),
                    Size(
                        w * 0.40f * scale,
                        h * 0.34f * scale,
                    ),
                    CornerRadius(12f, 12f),
                )
                drawRect(darkMetal, Offset(cx - w * 0.16f * scale, cy + h * 0.10f * scale), Size(w * 0.11f * scale, h * 0.24f * scale))
                drawRect(darkMetal, Offset(cx + w * 0.05f * scale, cy + h * 0.10f * scale), Size(w * 0.11f * scale, h * 0.24f * scale))
                drawCircle(accent, radius = w * 0.08f * scale * pulse, center = Offset(cx, cy - h * 0.08f * scale + bob))
            }

            EnemyArchetype.MORTAR -> {
                drawRoundRect(bodyMetal, Offset(cx - w * 0.26f, cy + h * 0.02f), Size(w * 0.52f, h * 0.20f), CornerRadius(10f, 10f))
                drawLine(
                    accent,
                    Offset(cx - w * 0.04f, cy + h * 0.02f),
                    Offset(cx + w * 0.24f, cy - h * 0.28f),
                    strokeWidth = w * 0.10f,
                    cap = StrokeCap.Round,
                )
            }

            EnemyArchetype.JUGGERNAUT_EXCAVATOR,
            EnemyArchetype.PLASMA_FORGE_TITAN,
            EnemyArchetype.TESLA_STORM_RIG,
            -> {
                drawRoundRect(bodyMetal, Offset(cx - w * 0.28f, cy - h * 0.14f + bob), Size(w * 0.56f, h * 0.34f), CornerRadius(12f, 12f))
                drawRect(darkMetal, Offset(cx - w * 0.32f, cy + h * 0.18f), Size(w * 0.64f, h * 0.14f))
                drawCircle(accent, radius = w * 0.10f * pulse, center = Offset(cx + w * 0.14f, cy - h * 0.02f + bob))
                drawLine(
                    accent,
                    Offset(cx - w * 0.16f, cy - h * 0.14f + bob),
                    Offset(cx - w * 0.16f, cy - h * 0.34f + bob),
                    strokeWidth = w * 0.06f,
                    cap = StrokeCap.Round,
                )
            }

            EnemyArchetype.VALKYRIE_DREADNOUGHT,
            EnemyArchetype.SKY_FORTRESS_CARRIER,
            -> {
                val hoverY = cy - h * 0.08f + bob * 1.6f
                val wings =
                    Path().apply {
                        moveTo(cx, hoverY - h * 0.18f)
                        lineTo(cx + w * 0.42f, hoverY + h * 0.06f)
                        lineTo(cx + w * 0.24f, hoverY + h * 0.16f)
                        lineTo(cx - w * 0.24f, hoverY + h * 0.16f)
                        lineTo(cx - w * 0.42f, hoverY + h * 0.06f)
                        close()
                    }
                drawPath(wings, bodyMetal)
                drawPath(wings, accent, style = Stroke(width = 3.2f))
                drawCircle(accent, radius = w * 0.06f * pulse, center = Offset(cx, hoverY + h * 0.02f))
            }

            EnemyArchetype.CYBER_SERPENT,
            EnemyArchetype.RADIATION_LEVIATHAN,
            -> {
                for (seg in -2..2) {
                    val sx = cx + seg * w * 0.13f
                    val sy = cy + sin(animatedPhase * 2.2f + seg * 0.9f) * h * 0.12f
                    drawCircle(
                        if (seg ==
                            2
                        ) {
                            accent
                        } else {
                            bodyMetal
                        },
                        radius = w * (0.11f - kotlin.math.abs(seg) * 0.01f),
                        center = Offset(sx, sy),
                    )
                }
            }

            EnemyArchetype.GESTALT_SWARM_HIVE,
            EnemyArchetype.GRAVITY_ARCHITECT,
            EnemyArchetype.CHRONO_WEAVER,
            -> {
                drawCircle(accent.copy(alpha = 0.25f), radius = w * 0.28f * pulse, center = Offset(cx, cy - h * 0.04f + bob))
                drawCircle(bodyMetal, radius = w * 0.16f, center = Offset(cx, cy - h * 0.04f + bob))
                drawCircle(accent, radius = w * 0.28f, center = Offset(cx, cy - h * 0.04f + bob), style = Stroke(width = 3f))
                drawCircle(accent, radius = w * 0.07f * pulse, center = Offset(cx, cy - h * 0.04f + bob))
            }

            EnemyArchetype.MECHA_CENTAUR,
            EnemyArchetype.MUTANT_STALKER_HOUND,
            -> {
                drawRoundRect(bodyMetal, Offset(cx - w * 0.24f, cy - h * 0.08f + bob), Size(w * 0.48f, h * 0.20f), CornerRadius(10f, 10f))
                for (lx in floatArrayOf(-0.18f, -0.06f, 0.06f, 0.18f)) {
                    val swing = if (lx < 0f) stride else -stride
                    drawLine(
                        darkMetal,
                        Offset(cx + w * lx, cy + h * 0.10f),
                        Offset(cx + w * lx + swing, h * 0.80f),
                        strokeWidth = w * 0.055f,
                        cap = StrokeCap.Round,
                    )
                }
                drawCircle(accent, radius = w * 0.08f * pulse, center = Offset(cx + w * 0.18f, cy - h * 0.18f + bob))
            }
        }
    }
}

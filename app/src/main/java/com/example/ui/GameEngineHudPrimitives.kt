package com.example.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.RadarBlip
import com.example.game.TerrainHeightfield
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.OrdnanceAmber
import com.example.ui.theme.PrototypeGold
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SupplyEmerald
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val GunmetalTop = Color(0x780F1A28)
private val GunmetalBottom = Color(0x8C08101A)
private val SpecularEdge = Color(0x48D8EEFF)
private val RadarBgOuter = Color(0x6E08111B)
private val RadarBgInner = Color(0x840D1B29)

/**
 * AAA game-engine beveled/chamfered metallic HUD frame with 45-degree cut corners,
 * brushed gunmetal gradient, crisp specular top edge highlight, and glowing L-shaped
 * tactical corner brackets.
 */
@Composable
fun ChamferedHudFrame(
    modifier: Modifier = Modifier,
    accentColor: Color = AegisCyan,
    chamferSize: Dp = 8.dp,
    bracketLength: Dp = 10.dp,
    borderAlpha: Float = 0.44f,
    fillAlphaScale: Float = 1f,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier =
            modifier.drawBehind {
                val w = size.width
                val h = size.height
                if (w <= 2f || h <= 2f) return@drawBehind
                val c = chamferSize.toPx().coerceAtMost(minOf(w, h) * 0.35f)
                val b = bracketLength.toPx().coerceAtMost(minOf(w, h) * 0.4f)

                val framePath =
                    Path().apply {
                        moveTo(c, 0f)
                        lineTo(w - c, 0f)
                        lineTo(w, c)
                        lineTo(w, h - c)
                        lineTo(w - c, h)
                        lineTo(c, h)
                        lineTo(0f, h - c)
                        lineTo(0f, c)
                        close()
                    }

                // Low-opacity translucent smoked glass fill preserving center focal contrast
                val alphaScale = fillAlphaScale.coerceIn(0.25f, 1.4f)
                drawPath(
                    path = framePath,
                    brush =
                        Brush.verticalGradient(
                            listOf(
                                GunmetalTop.copy(alpha = (GunmetalTop.alpha * alphaScale).coerceIn(0f, 0.92f)),
                                GunmetalBottom.copy(alpha = (GunmetalBottom.alpha * alphaScale).coerceIn(0f, 0.95f)),
                            ),
                        ),
                )

                // Subtle top specular bevel highlight
                drawLine(
                    color = SpecularEdge,
                    start = Offset(c + 2f, 1.2f),
                    end = Offset(w - c - 2f, 1.2f),
                    strokeWidth = 1.5f,
                )

                // Crisp perimeter metallic bevel stroke
                drawPath(
                    path = framePath,
                    color = accentColor.copy(alpha = borderAlpha),
                    style = Stroke(width = 1.25.dp.toPx()),
                )

                // Glowing tactical corner brackets (top-left & bottom-right emphasis)
                val bracketStroke = 2.dp.toPx()
                val bracketCol = accentColor.copy(alpha = 0.92f)
                // Top-left chamfer bracket
                drawLine(bracketCol, Offset(0f, c + b * 0.65f), Offset(0f, c), bracketStroke)
                drawLine(bracketCol, Offset(0f, c), Offset(c, 0f), bracketStroke)
                drawLine(bracketCol, Offset(c, 0f), Offset(c + b, 0f), bracketStroke)

                // Bottom-right chamfer bracket
                drawLine(bracketCol, Offset(w, h - c - b * 0.65f), Offset(w, h - c), bracketStroke)
                drawLine(bracketCol, Offset(w, h - c), Offset(w - c, h), bracketStroke)
                drawLine(bracketCol, Offset(w - c, h), Offset(w - c - b, h), bracketStroke)

                // Subtle top-right & bottom-left tick accents
                val subtleCol = accentColor.copy(alpha = 0.45f)
                drawLine(subtleCol, Offset(w - c - b * 0.5f, 0f), Offset(w - c, 0f), bracketStroke * 0.75f)
                drawLine(subtleCol, Offset(c, h), Offset(c + b * 0.5f, h), bracketStroke * 0.75f)
            },
        content = content,
    )
}

/**
 * Animated radial/arc gauge for combat telemetry (Hull, Shield, Weapon Heat, Superweapon Charge)
 * featuring a segmented metallic track, glowing arc sweep, specular tip flare, and monospace readout.
 */
@Composable
fun AnimatedRadialArcGauge(
    label: String,
    fraction: Float,
    accentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    valueText: String = "${(fraction.coerceIn(0f, 1f) * 100f).roundToInt()}%",
    animateValue: Boolean = true,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val displayedFraction by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(durationMillis = if (animateValue) 180 else 0),
        label = "radialGauge_$label",
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = (this.size.minDimension * 0.115f).coerceAtLeast(3.5f)
            val pad = strokePx * 0.85f
            val arcSize = Size(this.size.width - pad * 2f, this.size.height - pad * 2f)
            val topLeft = Offset(pad, pad)
            val startAngle = 140f
            val totalSweep = 260f

            // Outer metallic housing ring
            drawCircle(
                color = Color(0x441E2D40),
                radius = this.size.minDimension * 0.48f,
                style = Stroke(width = 1.dp.toPx()),
            )

            // Recessed gauge track
            drawArc(
                color = Color(0xFF1A2535),
                startAngle = startAngle,
                sweepAngle = totalSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Butt),
            )

            // Subtle tick dividers along the arc
            val center = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
            val tickInner = this.size.minDimension * 0.34f
            val tickOuter = this.size.minDimension * 0.42f
            for (i in 0..8) {
                val angRad = ((startAngle + totalSweep * (i / 8f)) * PI / 180.0).toFloat()
                drawLine(
                    color = Color(0x558FA8C4),
                    start = Offset(center.x + cos(angRad) * tickInner, center.y + sin(angRad) * tickInner),
                    end = Offset(center.x + cos(angRad) * tickOuter, center.y + sin(angRad) * tickOuter),
                    strokeWidth = 1f,
                )
            }

            // Active glowing sweep arc
            val activeSweep = totalSweep * displayedFraction
            if (activeSweep > 0.5f) {
                // Soft outer glow pass
                drawArc(
                    color = accentColor.copy(alpha = 0.28f),
                    startAngle = startAngle,
                    sweepAngle = activeSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx * 1.75f, cap = StrokeCap.Round),
                )
                // Crisp primary arc
                drawArc(
                    color = accentColor,
                    startAngle = startAngle,
                    sweepAngle = activeSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
                // Specular tip flare
                val tipRad = ((startAngle + activeSweep) * PI / 180.0).toFloat()
                val r = arcSize.width * 0.5f
                drawCircle(
                    color = Color.White.copy(alpha = 0.9f),
                    radius = strokePx * 0.42f,
                    center = Offset(center.x + cos(tipRad) * r, center.y + sin(tipRad) * r),
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 11.sp),
                color = HudTextPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp, lineHeight = 8.sp),
                color = accentColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

/**
 * Live tactical minimap radar displaying concentric range rings, sweeping phosphor scanline,
 * stronghold position, active reticle bearing, and color-coded enemy threat blips.
 */
@Composable
fun TacticalMinimapRadar(
    blips: List<RadarBlip>,
    reticleX: Float,
    reticleZ: Float,
    reticleActive: Boolean,
    freezeSweep: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 84.dp,
) {
    val sweepAngle =
        if (freezeSweep) {
            -45f
        } else {
            val inf = rememberInfiniteTransition(label = "radarSweep")
            val anim by inf.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
                label = "radarSweepAngle",
            )
            anim
        }

    ChamferedHudFrame(
        modifier = modifier.size(size).testTag("hud_tactical_radar"),
        accentColor = AegisCyan,
        chamferSize = 7.dp,
        bracketLength = 9.dp,
        borderAlpha = 0.65f,
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
            val w = this.size.width
            val h = this.size.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            val radius = minOf(w, h) * 0.48f

            // Phosphor radar disc background
            drawCircle(
                brush = Brush.radialGradient(listOf(RadarBgInner, RadarBgOuter), center = Offset(cx, cy), radius = radius),
                radius = radius,
                center = Offset(cx, cy),
            )

            // Concentric tactical range rings
            for (ringFrac in floatArrayOf(0.35f, 0.68f, 1.0f)) {
                drawCircle(
                    color = AegisCyan.copy(alpha = if (ringFrac == 1.0f) 0.45f else 0.22f),
                    radius = radius * ringFrac,
                    center = Offset(cx, cy),
                    style = Stroke(width = if (ringFrac == 1.0f) 1.25f else 0.9f),
                )
            }

            // Crosshair axes
            drawLine(AegisCyan.copy(alpha = 0.18f), Offset(cx - radius, cy), Offset(cx + radius, cy), 0.9f)
            drawLine(AegisCyan.copy(alpha = 0.18f), Offset(cx, cy - radius), Offset(cx, cy + radius), 0.9f)

            // Rotating phosphor radar sweep cone
            rotate(degrees = sweepAngle, pivot = Offset(cx, cy)) {
                drawArc(
                    brush =
                        Brush.sweepGradient(
                            0.0f to Color.Transparent,
                            0.78f to Color.Transparent,
                            0.94f to AegisCyan.copy(alpha = 0.22f),
                            1.0f to AegisCyan.copy(alpha = 0.55f),
                            center = Offset(cx, cy),
                        ),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = true,
                    topLeft = Offset(cx - radius, cy - radius),
                    size = Size(radius * 2f, radius * 2f),
                )
            }

            // Player Stronghold anchor at bottom-center of battlefield
            val siloPx = Offset(cx, cy + radius * 0.72f)
            val strongholdPath =
                Path().apply {
                    moveTo(siloPx.x, siloPx.y - 4.5f)
                    lineTo(siloPx.x + 4.5f, siloPx.y + 3.5f)
                    lineTo(siloPx.x - 4.5f, siloPx.y + 3.5f)
                    close()
                }
            drawPath(strongholdPath, color = SupplyEmerald)

            // Active reticle bearing vector
            if (reticleActive) {
                val rx =
                    (
                        (reticleX - TerrainHeightfield.PLAYABLE_MIN_X) /
                            (TerrainHeightfield.PLAYABLE_MAX_X - TerrainHeightfield.PLAYABLE_MIN_X)
                    ).coerceIn(0f, 1f)
                val rz =
                    (
                        (reticleZ - TerrainHeightfield.PLAYABLE_MIN_Z) /
                            (TerrainHeightfield.PLAYABLE_MAX_Z - TerrainHeightfield.PLAYABLE_MIN_Z)
                    ).coerceIn(0f, 1f)
                val aimPt = Offset(cx + (rx - 0.5f) * radius * 1.65f, cy + (rz - 0.5f) * radius * 1.55f)
                drawLine(OrdnanceAmber.copy(alpha = 0.55f), siloPx, aimPt, strokeWidth = 1.2f)
                drawCircle(OrdnanceAmber, radius = 2.6f, center = aimPt, style = Stroke(width = 1.2f))
            }

            // Live enemy threat blips
            for (i in blips.indices) {
                val blip = blips[i]
                val bx = cx + (blip.normX - 0.5f) * radius * 1.65f
                val by = cy + (blip.normZ - 0.5f) * radius * 1.55f
                val col =
                    when {
                        blip.isBoss -> PrototypeGold
                        blip.isAerial -> AegisCyan
                        blip.isElite -> OrdnanceAmber
                        else -> SignalCrimson
                    }
                val r =
                    when {
                        blip.isBoss -> 4.2f
                        blip.isElite -> 3.0f
                        else -> 2.3f
                    }
                drawCircle(col.copy(alpha = 0.35f), radius = r * 1.7f, center = Offset(bx, by))
                drawCircle(col, radius = r, center = Offset(bx, by))
            }
        }
    }
}

/**
 * Crisp game-engine dynamic hitmarker and lock-on target indicator rendered on the combat HUD.
 */
@Composable
fun DynamicHitmarkerOverlay(
    hitmarkerAlpha: Float,
    isCrit: Boolean,
    lockedTargetLabel: String?,
    modifier: Modifier = Modifier,
) {
    if (hitmarkerAlpha <= 0.01f && lockedTargetLabel == null) return
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        if (hitmarkerAlpha > 0.01f) {
            val color = if (isCrit) PrototypeGold else Color.White
            val scale = 1f + (1f - hitmarkerAlpha) * 0.35f
            Canvas(
                modifier =
                    Modifier
                        .size((34 * scale).dp)
                        .testTag("hud_hitmarker"),
            ) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val inner = size.minDimension * 0.18f
                val outer = size.minDimension * 0.44f
                val stroke = (if (isCrit) 2.6.dp else 1.8.dp).toPx()
                val col = color.copy(alpha = hitmarkerAlpha.coerceIn(0f, 1f))
                // 4 diagonal X-ticks
                drawLine(col, Offset(cx - outer, cy - outer), Offset(cx - inner, cy - inner), stroke, StrokeCap.Round)
                drawLine(col, Offset(cx + outer, cy - outer), Offset(cx + inner, cy - inner), stroke, StrokeCap.Round)
                drawLine(col, Offset(cx - outer, cy + outer), Offset(cx - inner, cy + inner), stroke, StrokeCap.Round)
                drawLine(col, Offset(cx + outer, cy + outer), Offset(cx + inner, cy + inner), stroke, StrokeCap.Round)
            }
        }
    }
}

/**
 * Diegetic segmented metallic weapon heat / reload bar with thermal color progression.
 */
@Composable
fun DiegeticWeaponHeatBar(
    label: String,
    fraction: Float,
    modifier: Modifier = Modifier,
    segments: Int = 10,
    isWarning: Boolean = false,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val fillCol =
        when {
            isWarning || clamped >= 0.85f -> SignalCrimson
            clamped >= 0.58f -> OrdnanceAmber
            else -> AegisCyan
        }
    Column(modifier = modifier.testTag("hud_diegetic_heat_bar")) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, lineHeight = 10.sp),
            color = if (isWarning) SignalCrimson else HudTextSecondary,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Canvas(
            modifier =
                Modifier
                    .padding(top = 2.dp)
                    .height(7.dp)
                    .size(width = 88.dp, height = 7.dp),
        ) {
            val gap = 2.dp.toPx()
            val segW = (size.width - gap * (segments - 1)) / segments
            val filledCount = (clamped * segments).roundToInt()
            for (i in 0 until segments) {
                val x = i * (segW + gap)
                val active = i < filledCount
                drawRect(
                    color = if (active) fillCol else Color(0xFF1A2535),
                    topLeft = Offset(x, 0f),
                    size = Size(segW, size.height),
                )
                if (active) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.35f),
                        start = Offset(x, 0.8f),
                        end = Offset(x + segW, 0.8f),
                        strokeWidth = 1f,
                    )
                }
            }
        }
    }
}

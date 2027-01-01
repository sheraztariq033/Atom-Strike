package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.AegisCyan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

internal const val AUTO_FIRE_THRESHOLD = 0.72f
private val JoystickPadSizeDp = 82.dp
private val FireButtonSizeDp = 58.dp

/**
 * Responsive left-side virtual joystick pad for steering aim/turrets/camera-relative targeting.
 * Low-opacity, edge-anchored, and unobstructed in sensorLandscape.
 */
@Composable
fun AimJoystickPad(
    accentColor: Color,
    isOverheated: Boolean,
    isReloading: Boolean,
    onAimChanged: (normX: Float, normY: Float, firing: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    orbitalLaserActive: Boolean = false,
) {
    var knobX by remember { mutableFloatStateOf(0f) }
    var knobY by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }

    val statusColor =
        when {
            orbitalLaserActive -> AegisCyan
            isOverheated -> Color(0xFFFF3E4D)
            isReloading -> Color(0xFFFFB020)
            else -> accentColor
        }
    val canFire = !isOverheated && !isReloading && !orbitalLaserActive
    val deflection = hypot(knobX, knobY)
    val autoFireActive = dragging && canFire && deflection >= AUTO_FIRE_THRESHOLD
    val padBorderWidth = if (autoFireActive || orbitalLaserActive) 2.dp else 1.25.dp
    val padBorderAlpha =
        when {
            autoFireActive -> 0.92f
            dragging || orbitalLaserActive -> 0.82f
            else -> 0.42f
        }

    val joystickCd = stringResource(R.string.a11y_joystick_pad)
    val joystickState =
        stringResource(
            if (dragging) R.string.a11y_joystick_state_aiming else R.string.a11y_joystick_state_ready,
        )

    Box(
        modifier =
            modifier
                .size(JoystickPadSizeDp)
                .testTag("aim_joystick_pad")
                .semantics {
                    contentDescription = joystickCd
                    stateDescription = joystickState
                }.clip(CircleShape)
                .background(Color(0x5209121C))
                .border(padBorderWidth, statusColor.copy(alpha = padBorderAlpha), CircleShape)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            val radius = size.width * 0.36f
                            val dx = offset.x - size.width * 0.5f
                            val dy = offset.y - size.height * 0.5f
                            val dist = hypot(dx, dy).coerceAtLeast(0.001f)
                            val clamped = dist.coerceAtMost(radius)
                            val nx = (dx / dist) * (clamped / radius)
                            val ny = (dy / dist) * (clamped / radius)
                            knobX = nx
                            knobY = ny
                            onAimChanged(nx, ny, false)
                        },
                        onDragEnd = {
                            dragging = false
                            knobX = 0f
                            knobY = 0f
                            onAimChanged(0f, 0f, false)
                        },
                        onDragCancel = {
                            dragging = false
                            knobX = 0f
                            knobY = 0f
                            onAimChanged(0f, 0f, false)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val radius = size.width * 0.36f
                            val dx = change.position.x - size.width * 0.5f
                            val dy = change.position.y - size.height * 0.5f
                            val dist = hypot(dx, dy).coerceAtLeast(0.001f)
                            val clamped = dist.coerceAtMost(radius)
                            val nx = (dx / dist) * (clamped / radius)
                            val ny = (dy / dist) * (clamped / radius)
                            knobX = nx
                            knobY = ny
                            val autoFire = (clamped / radius) >= AUTO_FIRE_THRESHOLD
                            onAimChanged(nx, ny, autoFire)
                        },
                    )
                },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(JoystickPadSizeDp)) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val maxR = size.width * 0.34f
            val thresholdR = maxR * AUTO_FIRE_THRESHOLD
            drawCircle(statusColor.copy(alpha = 0.20f), radius = maxR, center = Offset(cx, cy), style = Stroke(width = 1.4f))
            drawCircle(
                color = statusColor.copy(alpha = if (autoFireActive) 0.78f else 0.36f),
                radius = thresholdR,
                center = Offset(cx, cy),
                style =
                    Stroke(
                        width = if (autoFireActive) 2.0f else 1.2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 5f), 0f),
                    ),
            )
            drawLine(statusColor.copy(alpha = 0.18f), Offset(cx - maxR, cy), Offset(cx + maxR, cy), strokeWidth = 1.1f)
            drawLine(statusColor.copy(alpha = 0.18f), Offset(cx, cy - maxR), Offset(cx, cy + maxR), strokeWidth = 1.1f)

            if (autoFireActive) {
                drawCircle(
                    color = statusColor.copy(alpha = 0.14f),
                    radius = maxR + 5f,
                    center = Offset(cx, cy),
                )
            }

            val kx = cx + knobX * maxR
            val ky = cy + knobY * maxR
            if (dragging) {
                drawLine(
                    color = statusColor.copy(alpha = 0.80f),
                    start = Offset(cx, cy),
                    end = Offset(kx, ky),
                    strokeWidth = 2.8f,
                    cap = StrokeCap.Round,
                )
                val ang = atan2(knobY, knobX)
                val rx = cx + cos(ang) * (maxR + 5f)
                val ry = cy + sin(ang) * (maxR + 5f)
                drawCircle(statusColor, radius = 3.2f, center = Offset(rx, ry))
            }
            if (autoFireActive) {
                drawCircle(statusColor.copy(alpha = 0.24f), radius = 19f, center = Offset(kx, ky))
            }
            drawCircle(statusColor.copy(alpha = if (autoFireActive) 0.48f else 0.28f), radius = 14f, center = Offset(kx, ky))
            drawCircle(statusColor.copy(alpha = 0.88f), radius = 9.5f, center = Offset(kx, ky))
            drawCircle(Color.White.copy(alpha = 0.92f), radius = 3.8f, center = Offset(kx, ky))
        }
    }
}

/**
 * Dedicated right-side tactical FIRE button (low-opacity, edge-anchored, ergonomic thumb target).
 * Kept clickable during reload/overheat to emit clear denied-fire feedback.
 */
@Composable
fun TacticalFireButton(
    accentColor: Color,
    isOverheated: Boolean,
    isReloading: Boolean,
    onFireTap: () -> Unit,
    modifier: Modifier = Modifier,
    orbitalLaserActive: Boolean = false,
    deniedFirePulse: Boolean = false,
    reducedMotion: Boolean = LocalReducedMotion.current,
) {
    val statusColor =
        when {
            orbitalLaserActive -> AegisCyan
            isOverheated -> Color(0xFFFF3E4D)
            isReloading -> Color(0xFFFFB020)
            else -> accentColor
        }
    val fireBorderWidth = if (deniedFirePulse) 2.5.dp else 1.75.dp
    val fireBorderColor =
        when {
            deniedFirePulse && !reducedMotion -> Color.White
            else -> statusColor.copy(alpha = 0.82f)
        }
    val fireBgAlpha =
        when {
            deniedFirePulse && !reducedMotion -> 0.46f
            isOverheated || isReloading -> 0.18f
            else -> 0.28f
        }
    val fireCd = stringResource(R.string.a11y_fire_button)
    val fireState =
        stringResource(
            when {
                isOverheated -> R.string.a11y_fire_state_venting
                isReloading -> R.string.a11y_fire_state_reloading
                else -> R.string.a11y_fire_state_ready
            },
        )
    val fireLabel =
        if (orbitalLaserActive) {
            "BEAM"
        } else {
            stringResource(
                when {
                    isOverheated -> R.string.hud_fire_cool
                    isReloading -> R.string.hud_fire_load
                    else -> R.string.hud_fire_action
                },
            )
        }

    Box(
        modifier =
            modifier
                .size(FireButtonSizeDp)
                .testTag("aim_fire_button")
                .semantics(mergeDescendants = true) {
                    contentDescription = fireCd
                    stateDescription = fireState
                }.clip(CircleShape)
                .background(Color(0x4809121C))
                .background(statusColor.copy(alpha = fireBgAlpha))
                .border(fireBorderWidth, fireBorderColor, CircleShape)
                .clickable(role = Role.Button, onClick = onFireTap),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(FireButtonSizeDp)) {
            val r = size.minDimension * 0.41f
            drawCircle(
                color = statusColor.copy(alpha = 0.34f),
                radius = r,
                style = Stroke(width = 1.2f),
            )
        }
        Text(
            text = fireLabel,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.0.sp,
            maxLines = 1,
        )
    }
}

/**
 * Combined wrapper composing [AimJoystickPad] and [TacticalFireButton].
 */
@Composable
fun AimJoystickControl(
    accentColor: Color,
    isOverheated: Boolean,
    isReloading: Boolean,
    onAimChanged: (normX: Float, normY: Float, firing: Boolean) -> Unit,
    onFireTap: () -> Unit,
    modifier: Modifier = Modifier,
    orbitalLaserActive: Boolean = false,
    deniedFirePulse: Boolean = false,
    reducedMotion: Boolean = LocalReducedMotion.current,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AimJoystickPad(
            accentColor = accentColor,
            isOverheated = isOverheated,
            isReloading = isReloading,
            onAimChanged = onAimChanged,
            orbitalLaserActive = orbitalLaserActive,
        )
        TacticalFireButton(
            accentColor = accentColor,
            isOverheated = isOverheated,
            isReloading = isReloading,
            onFireTap = onFireTap,
            orbitalLaserActive = orbitalLaserActive,
            deniedFirePulse = deniedFirePulse,
            reducedMotion = reducedMotion,
        )
    }
}

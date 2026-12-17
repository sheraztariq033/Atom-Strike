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
private val JoystickPadSizeDp = 84.dp
private val FireButtonSizeDp = 48.dp

/**
 * Responsive on-screen tactical aiming joystick + Fire button.
 * Dragging the joystick smoothly steers the 3D directional aiming arrow & ground impact reticle;
 * holding past 72% deflection or tapping FIRE launches warheads at the aimed coordinates.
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
    val padBorderWidth = if (autoFireActive || orbitalLaserActive) 2.dp else 1.5.dp
    val padBorderAlpha =
        when {
            autoFireActive -> 1.0f
            dragging || orbitalLaserActive -> 0.95f
            else -> 0.55f
        }
    val fireBorderWidth = if (deniedFirePulse) 3.dp else 2.dp
    val fireBorderColor =
        when {
            deniedFirePulse && !reducedMotion -> Color.White
            deniedFirePulse -> statusColor
            else -> statusColor
        }
    val fireBgAlpha =
        when {
            deniedFirePulse && !reducedMotion -> 0.52f
            isOverheated || isReloading -> 0.22f
            else -> 0.34f
        }

    val joystickCd = stringResource(R.string.a11y_joystick_pad)
    val joystickState =
        stringResource(
            if (dragging) R.string.a11y_joystick_state_aiming else R.string.a11y_joystick_state_ready,
        )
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

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Compact circular aiming joystick pad (84dp)
        Box(
            modifier =
                Modifier
                    .size(JoystickPadSizeDp)
                    .testTag("aim_joystick_pad")
                    .semantics {
                        contentDescription = joystickCd
                        stateDescription = joystickState
                    }.clip(CircleShape)
                    .background(Color(0x8809121C))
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
                // Subtle tactical crosshair rings
                drawCircle(statusColor.copy(alpha = 0.22f), radius = maxR, center = Offset(cx, cy), style = Stroke(width = 1.5f))
                drawCircle(
                    color = statusColor.copy(alpha = if (autoFireActive) 0.85f else 0.45f),
                    radius = thresholdR,
                    center = Offset(cx, cy),
                    style =
                        Stroke(
                            width = if (autoFireActive) 2.2f else 1.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
                        ),
                )
                drawLine(statusColor.copy(alpha = 0.20f), Offset(cx - maxR, cy), Offset(cx + maxR, cy), strokeWidth = 1.2f)
                drawLine(statusColor.copy(alpha = 0.20f), Offset(cx, cy - maxR), Offset(cx, cy + maxR), strokeWidth = 1.2f)

                if (autoFireActive) {
                    drawCircle(
                        color = statusColor.copy(alpha = 0.16f),
                        radius = maxR + 6f,
                        center = Offset(cx, cy),
                    )
                }

                val kx = cx + knobX * maxR
                val ky = cy + knobY * maxR
                if (dragging) {
                    drawLine(
                        color = statusColor.copy(alpha = 0.85f),
                        start = Offset(cx, cy),
                        end = Offset(kx, ky),
                        strokeWidth = 3f,
                        cap = StrokeCap.Round,
                    )
                    // Directional chevron at rim
                    val ang = atan2(knobY, knobX)
                    val rx = cx + cos(ang) * (maxR + 6f)
                    val ry = cy + sin(ang) * (maxR + 6f)
                    drawCircle(statusColor, radius = 3.5f, center = Offset(rx, ry))
                }
                // Thumb nub with active-fire glow when past 72% threshold
                if (autoFireActive) {
                    drawCircle(statusColor.copy(alpha = 0.28f), radius = 21f, center = Offset(kx, ky))
                }
                drawCircle(statusColor.copy(alpha = if (autoFireActive) 0.55f else 0.35f), radius = 15f, center = Offset(kx, ky))
                drawCircle(statusColor, radius = 10f, center = Offset(kx, ky))
                drawCircle(Color.White, radius = 4f, center = Offset(kx, ky))
            }
        }

        // Dedicated crisp FIRE trigger button (48dp touch target; kept clickable during reload/overheat to emit denied-fire feedback)
        Box(
            modifier =
                Modifier
                    .size(FireButtonSizeDp)
                    .testTag("aim_fire_button")
                    .semantics(mergeDescendants = true) {
                        contentDescription = fireCd
                        stateDescription = fireState
                    }.clip(CircleShape)
                    .background(statusColor.copy(alpha = fireBgAlpha))
                    .border(fireBorderWidth, fireBorderColor, CircleShape)
                    .clickable(role = Role.Button, onClick = onFireTap),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = fireLabel,
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp,
                maxLines = 1,
            )
        }
    }
}

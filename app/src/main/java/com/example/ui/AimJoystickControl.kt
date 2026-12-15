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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Responsive on-screen tactical aiming joystick + Fire button.
 * Dragging the joystick smoothly steers the 3D directional aiming arrow & ground impact reticle;
 * holding past 65% deflection or tapping FIRE launches warheads at the aimed coordinates.
 */
@Composable
fun AimJoystickControl(
    accentColor: Color,
    isOverheated: Boolean,
    isReloading: Boolean,
    onAimChanged: (normX: Float, normY: Float, firing: Boolean) -> Unit,
    onFireTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var knobX by remember { mutableFloatStateOf(0f) }
    var knobY by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }

    val statusColor =
        when {
            isOverheated -> Color(0xFFFF3E4D)
            isReloading -> Color(0xFFFFB020)
            else -> accentColor
        }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Circular aiming joystick pad
        Box(
            modifier =
                Modifier
                    .size(104.dp)
                    .testTag("aim_joystick_pad")
                    .clip(CircleShape)
                    .background(Color(0x8809121C))
                    .border(1.5.dp, statusColor.copy(alpha = if (dragging) 0.95f else 0.55f), CircleShape)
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
                                val autoFire = (clamped / radius) >= 0.72f
                                onAimChanged(nx, ny, autoFire)
                            },
                        )
                    },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(104.dp)) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val maxR = size.width * 0.34f
                // Subtle tactical crosshair rings
                drawCircle(statusColor.copy(alpha = 0.22f), radius = maxR, center = Offset(cx, cy), style = Stroke(width = 1.5f))
                drawLine(statusColor.copy(alpha = 0.20f), Offset(cx - maxR, cy), Offset(cx + maxR, cy), strokeWidth = 1.2f)
                drawLine(statusColor.copy(alpha = 0.20f), Offset(cx, cy - maxR), Offset(cx, cy + maxR), strokeWidth = 1.2f)

                val kx = cx + knobX * maxR
                val ky = cy + knobY * maxR
                if (dragging) {
                    drawLine(
                        color = statusColor.copy(alpha = 0.85f),
                        start = Offset(cx, cy),
                        end = Offset(kx, ky),
                        strokeWidth = 3.5f,
                        cap = StrokeCap.Round,
                    )
                    // Directional chevron at rim
                    val ang = atan2(knobY, knobX)
                    val rx = cx + cos(ang) * (maxR + 7f)
                    val ry = cy + sin(ang) * (maxR + 7f)
                    drawCircle(statusColor, radius = 4f, center = Offset(rx, ry))
                }
                // Thumb nub
                drawCircle(statusColor.copy(alpha = 0.35f), radius = 19f, center = Offset(kx, ky))
                drawCircle(statusColor, radius = 12f, center = Offset(kx, ky))
                drawCircle(Color.White, radius = 4.5f, center = Offset(kx, ky))
            }
        }

        // Dedicated crisp FIRE trigger button
        Box(
            modifier =
                Modifier
                    .size(58.dp)
                    .testTag("aim_fire_button")
                    .clip(CircleShape)
                    .background(statusColor.copy(alpha = if (isOverheated || isReloading) 0.22f else 0.34f))
                    .border(2.dp, statusColor, CircleShape)
                    .clickable(enabled = !isOverheated && !isReloading, onClick = onFireTap),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text =
                    when {
                        isOverheated -> "COOL"
                        isReloading -> "LOAD"
                        else -> "FIRE"
                    },
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp,
            )
        }
    }
}

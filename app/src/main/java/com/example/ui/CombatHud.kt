package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Flare
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.SuperweaponType
import com.example.game.GameHudState
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonGlass
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.OrdnanceAmber
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SupplyEmerald
import com.example.ui.theme.WarheadOrange
import java.text.NumberFormat
import java.util.Locale

@Composable
fun CombatHud(
    hud: GameHudState,
    sfxEnabled: Boolean,
    onPause: () -> Unit,
    onToggleSfx: () -> Unit,
    onFireSuperweapon: (SuperweaponType) -> Unit
) {
    val fmt = NumberFormat.getIntegerInstance(Locale.US)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        // === TOP-LEFT: Silo Hull, Geodesic Shield, Wave & Weather ===
        Surface(
            modifier = Modifier.align(Alignment.TopStart),
            color = CarbonGlass,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, CarbonBorder.copy(alpha = 0.8f))
        ) {
            Column(
                modifier = Modifier
                    .width(214.dp)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.wave_format, hud.wave),
                        style = MaterialTheme.typography.titleMedium,
                        color = OrdnanceAmber,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${hud.weatherPhase.displayName} • ${hud.waveEnemiesRemaining} LEFT",
                        style = MaterialTheme.typography.labelSmall,
                        color = HudTextSecondary
                    )
                }

                TacticalStatusBar(
                    label = stringResource(R.string.shield_label),
                    value = hud.shield,
                    maxValue = hud.maxShield,
                    barColor = AegisCyan
                )
                TacticalStatusBar(
                    label = stringResource(R.string.hull_label),
                    value = hud.hull,
                    maxValue = hud.maxHull,
                    barColor = if (hud.hull / hud.maxHull.coerceAtLeast(1f) < 0.35f) SignalCrimson else OrdnanceAmber
                )
            }
        }

        // === TOP-CENTER: Score, Combo, Boss Health Bar & Alerts ===
        Column(
            modifier = Modifier.align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = CarbonGlass,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CarbonBorder.copy(alpha = 0.8f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = fmt.format(hud.score),
                            style = MaterialTheme.typography.headlineMedium,
                            color = HudTextPrimary
                        )
                        if (hud.combo >= 2) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(WarheadOrange.copy(alpha = 0.25f))
                                    .border(1.dp, OrdnanceAmber, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.combo_format, hud.combo),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OrdnanceAmber,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Colossus Boss Health Bar
            AnimatedVisibility(visible = hud.activeBossName != null, enter = fadeIn(), exit = fadeOut()) {
                Surface(
                    color = CarbonGlass,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, SignalCrimson)
                ) {
                    Column(
                        modifier = Modifier
                            .width(260.dp)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = (hud.activeBossName ?: "COLOSSUS").uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = SignalCrimson,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${(hud.activeBossHpFraction * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = HudTextPrimary
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(CarbonSurface)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(hud.activeBossHpFraction)
                                    .height(7.dp)
                                    .background(SignalCrimson)
                            )
                        }
                    }
                }
            }

            // Meteor Storm Alert / Wave Banner / Tactical Callout
            val alertText = when {
                hud.orbitalLaserActive -> stringResource(R.string.orbital_laser_hint)
                hud.meteorStormActive -> stringResource(R.string.meteor_warning)
                hud.waveBannerText != null -> hud.waveBannerText
                hud.calloutBanner != null -> hud.calloutBanner
                else -> null
            }
            val alertColor = when {
                hud.orbitalLaserActive -> AegisCyan
                hud.meteorStormActive -> SignalCrimson
                hud.waveBannerText != null -> OrdnanceAmber
                else -> SupplyEmerald
            }

            AnimatedVisibility(visible = alertText != null, enter = fadeIn(), exit = fadeOut()) {
                Surface(
                    color = CarbonGlass,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, alertColor.copy(alpha = 0.85f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (hud.meteorStormActive) {
                            Icon(
                                Icons.Filled.Warning,
                                contentDescription = null,
                                tint = SignalCrimson,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Text(
                            text = alertText.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = alertColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // === TOP-RIGHT: Audio Toggle & Pause ===
        Row(
            modifier = Modifier.align(Alignment.TopEnd),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                color = CarbonGlass,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CarbonBorder)
            ) {
                IconButton(
                    onClick = onToggleSfx,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("hud_sfx_toggle")
                ) {
                    Icon(
                        imageVector = if (sfxEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = stringResource(R.string.sfx_label),
                        tint = if (sfxEnabled) OrdnanceAmber else HudTextMuted
                    )
                }
            }
            Surface(
                color = CarbonGlass,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CarbonBorder)
            ) {
                IconButton(
                    onClick = onPause,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("pause_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Pause,
                        contentDescription = stringResource(R.string.pause_title),
                        tint = HudTextPrimary
                    )
                }
            }
        }

        // === BOTTOM-LEFT: Salvo Tube Readiness ===
        Surface(
            modifier = Modifier.align(Alignment.BottomStart),
            color = CarbonGlass,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, CarbonBorder.copy(alpha = 0.7f))
        ) {
            Column(
                modifier = Modifier
                    .width(150.dp)
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "SILO TUBE",
                        style = MaterialTheme.typography.labelSmall,
                        color = HudTextMuted
                    )
                    Text(
                        text = if (hud.reloadProgress >= 0.98f) "READY" else "CYCLING",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hud.reloadProgress >= 0.98f) SupplyEmerald else OrdnanceAmber
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(CarbonSurface)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(hud.reloadProgress)
                            .height(5.dp)
                            .background(if (hud.reloadProgress >= 0.98f) SupplyEmerald else OrdnanceAmber)
                    )
                }
            }
        }

        // === BOTTOM-RIGHT: 3 Tactical Superweapon Charge Pads ===
        Row(
            modifier = Modifier.align(Alignment.BottomEnd),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SuperweaponPad(
                type = SuperweaponType.EMP_PULSE,
                charge = hud.empCharge,
                icon = Icons.Filled.Bolt,
                accentColor = AegisCyan,
                isActive = false,
                onActivate = { onFireSuperweapon(SuperweaponType.EMP_PULSE) }
            )
            SuperweaponPad(
                type = SuperweaponType.ORBITAL_LASER,
                charge = hud.laserCharge,
                icon = Icons.Filled.Flare,
                accentColor = SupplyEmerald,
                isActive = hud.orbitalLaserActive,
                onActivate = { onFireSuperweapon(SuperweaponType.ORBITAL_LASER) }
            )
            SuperweaponPad(
                type = SuperweaponType.ATOM_STRIKE,
                charge = hud.nukeCharge,
                icon = Icons.Filled.Whatshot,
                accentColor = WarheadOrange,
                isActive = false,
                onActivate = { onFireSuperweapon(SuperweaponType.ATOM_STRIKE) }
            )
        }
    }
}

@Composable
private fun TacticalStatusBar(
    label: String,
    value: Float,
    maxValue: Float,
    barColor: Color
) {
    val frac = (value / maxValue.coerceAtLeast(1f)).coerceIn(0f, 1f)
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = HudTextMuted
            )
            Text(
                text = "${value.toInt()}/${maxValue.toInt()}",
                style = MaterialTheme.typography.labelSmall,
                color = HudTextPrimary
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(CarbonSurface)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac)
                    .height(6.dp)
                    .background(barColor)
            )
        }
    }
}

@Composable
private fun SuperweaponPad(
    type: SuperweaponType,
    charge: Float,
    icon: ImageVector,
    accentColor: Color,
    isActive: Boolean,
    onActivate: () -> Unit
) {
    val isReady = charge >= 0.999f || isActive
    val infinite = rememberInfiniteTransition(label = "ready_pulse_${type.name}")
    val pulseAlpha by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "pulse_alpha"
    )

    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(CircleShape)
            .background(
                if (isReady) accentColor.copy(alpha = 0.24f * pulseAlpha) else CarbonGlass
            )
            .clickable(enabled = isReady, onClick = onActivate)
            .testTag("superweapon_${type.name.lowercase()}"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(3.dp)) {
            drawArc(
                color = CarbonBorder.copy(alpha = 0.6f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = if (isReady) accentColor else accentColor.copy(alpha = 0.65f),
                startAngle = -90f,
                sweepAngle = 360f * (if (isActive) 1f else charge),
                useCenter = false,
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = type.label,
                tint = if (isReady) accentColor else HudTextMuted,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = if (isActive) "LIVE" else type.shortCode,
                style = MaterialTheme.typography.labelSmall,
                color = if (isReady) HudTextPrimary else HudTextMuted,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

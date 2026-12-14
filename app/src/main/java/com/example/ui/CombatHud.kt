package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Flare
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.SuperweaponType
import com.example.data.WarheadMode
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonGlass
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.OrdnanceAmber
import com.example.ui.theme.PrototypeGold
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SupplyEmerald
import com.example.ui.theme.WarheadOrange
import kotlinx.coroutines.delay
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

private val RailViolet = Color(0xFFB388FF)

@Composable
fun CombatHud(
    hud: GameHudState,
    sfxEnabled: Boolean,
    onPause: () -> Unit,
    onToggleSfx: () -> Unit,
    onFireSuperweapon: (SuperweaponType) -> Unit,
    onSelectWarhead: (WarheadMode) -> Unit
) {
    val fmt = NumberFormat.getIntegerInstance(Locale.US)
    val density = LocalDensity.current
    val reducedMotion = LocalReducedMotion.current
    val freezePulses = reducedMotion || hud.phase == GamePhase.PAUSED

    val feverPulse = if (freezePulses) {
        1.0f
    } else {
        val feverTransition = rememberInfiniteTransition(label = "overdrive_fever_pulse")
        val animated by feverTransition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(460), RepeatMode.Reverse),
            label = "fever_pulse"
        )
        animated
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // =========================================================================
        // LAYER 1: 3D-to-2D WORLD-PROJECTED HEALTH BARS & FLOATING DAMAGE POPUPS
        // =========================================================================
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val viewW = constraints.maxWidth.toFloat()
            val viewH = constraints.maxHeight.toFloat()

            // World-projected compact enemy health bars
            for (bar in hud.projectedBars) {
                val barWidthDp = if (bar.isBoss) 62.dp else 36.dp
                val barHeightDp = if (bar.isBoss) 6.dp else 4.dp
                val halfWpx = with(density) { (barWidthDp / 2).toPx() }
                val halfHpx = with(density) { (barHeightDp / 2).toPx() }
                val xPx = (bar.screenX * viewW - halfWpx).roundToInt()
                val yPx = (bar.screenY * viewH - halfHpx).roundToInt()

                val fillColor = when {
                    bar.isFrozen -> AegisCyan
                    bar.isBoss -> SignalCrimson
                    bar.hpFraction < 0.35f -> SignalCrimson
                    else -> OrdnanceAmber
                }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(xPx, yPx) }
                        .width(barWidthDp)
                        .height(barHeightDp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0xC80A0D12))
                        .border(
                            width = 0.75.dp,
                            color = if (bar.isFrozen) AegisCyan else Color(0x88FFFFFF),
                            shape = RoundedCornerShape(3.dp)
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(bar.hpFraction.coerceIn(0f, 1f))
                            .height(barHeightDp)
                            .background(fillColor)
                    )
                }
            }

            // World-projected floating damage, crit, shatter, and chain-explosion popups
            for (pop in hud.projectedPopups) {
                val estHalfW = with(density) { (if (pop.isLarge) 64.dp else 28.dp).toPx() }
                val xPx = (pop.screenX * viewW - estHalfW).roundToInt()
                val yPx = (pop.screenY * viewH).roundToInt()
                val baseColor = Color(pop.colorHex.toInt())

                Text(
                    text = pop.text,
                    modifier = Modifier
                        .offset { IntOffset(xPx, yPx) }
                        .alpha(pop.alpha.coerceIn(0f, 1f)),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = if (pop.isLarge) 16.sp else 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = if (pop.isLarge) 0.9.sp else 0.3.sp,
                        shadow = Shadow(
                            color = Color(0xEE05070B),
                            offset = Offset(1.5f, 2f),
                            blurRadius = 4f
                        )
                    ),
                    color = baseColor
                )
            }
        }

        // =========================================================================
        // LAYER 2: GOLDEN OVERDRIVE FEVER SCREEN-EDGE PULSE FRAME
        // =========================================================================
        if (hud.overdriveActive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = 3.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                PrototypeGold.copy(alpha = 0.85f * feverPulse),
                                WarheadOrange.copy(alpha = 0.75f * feverPulse),
                                PrototypeGold.copy(alpha = 0.85f * feverPulse)
                            )
                        ),
                        shape = RectangleShape
                    )
            )
        }

        // =========================================================================
        // LAYER 3: TACTICAL INSTRUMENTATION HUD (SAFE-DRAWING INSET)
        // =========================================================================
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
                border = BorderStroke(
                    width = 1.dp,
                    color = if (hud.overdriveActive) PrototypeGold.copy(alpha = 0.85f) else CarbonBorder.copy(alpha = 0.8f)
                )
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
                            text = "${hud.selectedMap.sectorCode} • ${hud.waveEnemiesRemaining} LEFT",
                            style = MaterialTheme.typography.labelSmall,
                            color = HudTextSecondary
                        )
                    }

                    TacticalStatusBar(
                        label = stringResource(R.string.shield_label),
                        value = hud.shield,
                        maxValue = hud.maxShield,
                        barColor = if (hud.overdriveActive) PrototypeGold else AegisCyan
                    )
                    TacticalStatusBar(
                        label = stringResource(R.string.hull_label),
                        value = hud.hull,
                        maxValue = hud.maxHull,
                        barColor = if (hud.hull / hud.maxHull.coerceAtLeast(1f) < 0.35f) SignalCrimson else OrdnanceAmber
                    )
                }
            }

            // === TOP-CENTER: Score, Combo / Overdrive Fever Bar, Boss Health & Alerts ===
            Column(
                modifier = Modifier.align(Alignment.TopCenter),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Surface(
                    color = CarbonGlass,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        width = if (hud.overdriveActive) 1.5.dp else 1.dp,
                        color = if (hud.overdriveActive) PrototypeGold else CarbonBorder.copy(alpha = 0.8f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = fmt.format(hud.score),
                                style = MaterialTheme.typography.headlineMedium,
                                color = if (hud.overdriveActive) PrototypeGold else HudTextPrimary
                            )
                            if (hud.overdriveActive) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(PrototypeGold.copy(alpha = 0.25f * feverPulse + 0.12f))
                                        .border(1.dp, PrototypeGold, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "OVERDRIVE 2X",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PrototypeGold,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            } else if (hud.combo >= 2) {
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

                        // Combo-to-Overdrive progress bar or active Overdrive drain meter
                        if (hud.overdriveActive || hud.combo >= 2) {
                            val meterFrac = if (hud.overdriveActive) {
                                hud.overdriveFraction.coerceIn(0f, 1f)
                            } else {
                                (hud.combo / 8f).coerceIn(0f, 1f)
                            }
                            Box(
                                modifier = Modifier
                                    .width(146.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(CarbonSurface)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(meterFrac)
                                        .height(4.dp)
                                        .background(if (hud.overdriveActive) PrototypeGold else WarheadOrange)
                                )
                            }
                        }
                    }
                }

                // Colossus Boss Health Bar with Dreadnought Boss Dossier Portrait
                AnimatedVisibility(
                    visible = hud.activeBossName != null,
                    enter = if (reducedMotion) EnterTransition.None else fadeIn(),
                    exit = if (reducedMotion) ExitTransition.None else fadeOut()
                ) {
                    Surface(
                        color = CarbonGlass,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, SignalCrimson)
                    ) {
                        Row(
                            modifier = Modifier
                                .width(296.dp)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AsyncHeroArtImage(
                                resId = R.drawable.img_unit_colossus_1796907683988,
                                contentDescription = "Colossus Dreadnought boss portrait",
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(1.dp, SignalCrimson, RoundedCornerShape(6.dp)),
                                maxDimensionPx = 160
                            )
                            Column(modifier = Modifier.weight(1f)) {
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
                }

                // Meteor Storm Alert / Wave 1 Aim Hint / Wave Banner
                val showWave1AimHint = hud.wave == 1 && hud.salvosFiredInRun < 2
                val primaryAlertText = when {
                    hud.orbitalLaserActive -> stringResource(R.string.orbital_laser_hint)
                    hud.meteorStormActive -> stringResource(R.string.meteor_warning)
                    showWave1AimHint -> stringResource(R.string.wave1_aim_hint)
                    hud.waveBannerText != null -> hud.waveBannerText
                    else -> null
                }
                val primaryAlertColor = when {
                    hud.orbitalLaserActive -> AegisCyan
                    hud.meteorStormActive -> SignalCrimson
                    showWave1AimHint -> OrdnanceAmber
                    hud.waveBannerText != null -> OrdnanceAmber
                    else -> SupplyEmerald
                }

                AnimatedVisibility(
                    visible = primaryAlertText != null,
                    enter = if (reducedMotion) EnterTransition.None else fadeIn(),
                    exit = if (reducedMotion) ExitTransition.None else fadeOut()
                ) {
                    Surface(
                        modifier = Modifier.testTag("hud_primary_alert_banner"),
                        color = CarbonGlass,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, primaryAlertColor.copy(alpha = 0.85f))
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
                                text = primaryAlertText.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = primaryAlertColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Secondary Callout / Superweapon Charging Toast
                val secondaryCalloutText = when {
                    hud.chargingNotice != null -> stringResource(
                        R.string.superweapon_charging_callout,
                        hud.chargingNotice.type.shortCode,
                        hud.chargingNotice.percent
                    )
                    hud.calloutBanner != null -> hud.calloutBanner
                    else -> null
                }
                val secondaryCalloutColor = when {
                    hud.chargingNotice != null -> SupplyEmerald
                    hud.overdriveActive -> PrototypeGold
                    else -> SupplyEmerald
                }

                AnimatedVisibility(
                    visible = secondaryCalloutText != null,
                    enter = if (reducedMotion) EnterTransition.None else fadeIn(),
                    exit = if (reducedMotion) ExitTransition.None else fadeOut()
                ) {
                    Surface(
                        modifier = Modifier.testTag("hud_callout_toast"),
                        color = CarbonGlass,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, secondaryCalloutColor.copy(alpha = 0.7f))
                    ) {
                        Text(
                            text = secondaryCalloutText.orEmpty(),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = secondaryCalloutColor,
                            fontWeight = FontWeight.Bold
                        )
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

            // === BOTTOM-LEFT: 3-WARHEAD TACTICAL SELECTOR DOCK + RELOAD BAR ===
            val activeAccent = when (hud.warheadMode) {
                WarheadMode.THERMOBARIC -> OrdnanceAmber
                WarheadMode.CRYO_SHATTER -> AegisCyan
                WarheadMode.RAIL_LANCE -> RailViolet
            }
            val activeRoleText = warheadRoleText(hud.warheadMode)

            var lastObservedWarhead by remember { mutableStateOf(hud.warheadMode) }
            var showWarheadSwitchPill by remember { mutableStateOf(false) }
            LaunchedEffect(hud.warheadMode, hud.wave) {
                if (hud.wave != 1) {
                    lastObservedWarhead = hud.warheadMode
                    showWarheadSwitchPill = false
                    return@LaunchedEffect
                }
                if (hud.warheadMode != lastObservedWarhead) {
                    lastObservedWarhead = hud.warheadMode
                    showWarheadSwitchPill = true
                    delay(2500L)
                    showWarheadSwitchPill = false
                }
            }

            var reloadPulseActive by remember { mutableStateOf(false) }
            LaunchedEffect(hud.bufferedInputSeq) {
                if (hud.bufferedInputSeq > 0) {
                    reloadPulseActive = true
                    delay(200L)
                    reloadPulseActive = false
                }
            }
            val highlightReloadStrip = reloadPulseActive || hud.bufferedFireActive

            Column(
                modifier = Modifier.align(Alignment.BottomStart),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AnimatedVisibility(
                    visible = showWarheadSwitchPill,
                    enter = if (reducedMotion) EnterTransition.None else fadeIn(),
                    exit = if (reducedMotion) ExitTransition.None else fadeOut()
                ) {
                    Surface(
                        modifier = Modifier.testTag("warhead_switch_pill"),
                        color = CarbonGlass,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, activeAccent.copy(alpha = 0.85f))
                    ) {
                        Text(
                            text = activeRoleText,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = activeAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Surface(
                    color = CarbonGlass,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CarbonBorder.copy(alpha = 0.85f))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WarheadModeButton(
                                mode = WarheadMode.THERMOBARIC,
                                selected = hud.warheadMode == WarheadMode.THERMOBARIC,
                                accent = OrdnanceAmber,
                                icon = Icons.Filled.LocalFireDepartment,
                                onClick = { onSelectWarhead(WarheadMode.THERMOBARIC) }
                            )
                            WarheadModeButton(
                                mode = WarheadMode.CRYO_SHATTER,
                                selected = hud.warheadMode == WarheadMode.CRYO_SHATTER,
                                accent = AegisCyan,
                                icon = Icons.Filled.AcUnit,
                                onClick = { onSelectWarhead(WarheadMode.CRYO_SHATTER) }
                            )
                            WarheadModeButton(
                                mode = WarheadMode.RAIL_LANCE,
                                selected = hud.warheadMode == WarheadMode.RAIL_LANCE,
                                accent = RailViolet,
                                icon = Icons.Filled.GpsFixed,
                                onClick = { onSelectWarhead(WarheadMode.RAIL_LANCE) }
                            )
                        }

                        // Integrated Role Readout + Silo Tube Reload Strip
                        Row(
                            modifier = Modifier.widthIn(min = 236.dp, max = 276.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = activeRoleText,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .testTag("warhead_role_text"),
                                style = MaterialTheme.typography.labelSmall,
                                color = HudTextPrimary.copy(alpha = 0.92f),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Box(
                                modifier = Modifier
                                    .width(56.dp)
                                    .height(if (highlightReloadStrip && !freezePulses) 6.dp else 5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(
                                        if (highlightReloadStrip) activeAccent.copy(alpha = 0.28f) else CarbonSurface
                                    )
                                    .then(
                                        if (highlightReloadStrip) {
                                            Modifier.border(1.dp, activeAccent, RoundedCornerShape(3.dp))
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .testTag("silo_reload_strip")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(hud.reloadProgress.coerceIn(0f, 1f))
                                        .height(6.dp)
                                        .background(
                                            if (hud.reloadProgress >= 0.98f || highlightReloadStrip) {
                                                activeAccent
                                            } else {
                                                activeAccent.copy(alpha = 0.6f)
                                            }
                                        )
                                )
                            }
                        }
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
                    freezePulses = freezePulses,
                    onActivate = { onFireSuperweapon(SuperweaponType.EMP_PULSE) }
                )
                SuperweaponPad(
                    type = SuperweaponType.ORBITAL_LASER,
                    charge = hud.laserCharge,
                    icon = Icons.Filled.Flare,
                    accentColor = SupplyEmerald,
                    isActive = hud.orbitalLaserActive,
                    freezePulses = freezePulses,
                    onActivate = { onFireSuperweapon(SuperweaponType.ORBITAL_LASER) }
                )
                SuperweaponPad(
                    type = SuperweaponType.ATOM_STRIKE,
                    charge = hud.nukeCharge,
                    icon = Icons.Filled.Whatshot,
                    accentColor = WarheadOrange,
                    isActive = false,
                    freezePulses = freezePulses,
                    onActivate = { onFireSuperweapon(SuperweaponType.ATOM_STRIKE) }
                )
            }
        }
    }
}

@Composable
private fun WarheadModeButton(
    mode: WarheadMode,
    selected: Boolean,
    accent: Color,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .width(74.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accent.copy(alpha = 0.24f) else CarbonElevated.copy(alpha = 0.85f))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else CarbonBorder,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .testTag("warhead_${mode.name.lowercase()}"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = mode.label,
                tint = if (selected) accent else HudTextMuted,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = mode.shortName,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) HudTextPrimary else HudTextMuted,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
internal fun TacticalStatusBar(
    label: String,
    value: Float,
    maxValue: Float,
    barColor: Color,
    valueColor: Color = HudTextPrimary,
    trackColor: Color = CarbonSurface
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
                color = valueColor
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(trackColor)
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
private fun warheadRoleText(mode: WarheadMode): String = when (mode) {
    WarheadMode.THERMOBARIC -> stringResource(R.string.warhead_role_thermobaric)
    WarheadMode.CRYO_SHATTER -> stringResource(R.string.warhead_role_cryo)
    WarheadMode.RAIL_LANCE -> stringResource(R.string.warhead_role_rail)
}

@Composable
private fun SuperweaponPad(
    type: SuperweaponType,
    charge: Float,
    icon: ImageVector,
    accentColor: Color,
    isActive: Boolean,
    freezePulses: Boolean,
    onActivate: () -> Unit
) {
    val isReady = charge >= 0.999f || isActive
    val chargePercent = (charge * 100f).toInt().coerceIn(0, 99)
    val statusLabel = when {
        isActive -> stringResource(R.string.superweapon_live)
        isReady -> stringResource(R.string.superweapon_ready)
        else -> stringResource(R.string.superweapon_percent_format, chargePercent)
    }
    val density = LocalDensity.current
    var deniedTapSeq by remember { mutableIntStateOf(0) }
    val shakeOffsetPx = remember { Animatable(0f) }

    LaunchedEffect(deniedTapSeq, freezePulses) {
        if (deniedTapSeq > 0 && !freezePulses) {
            val amp = with(density) { 5.dp.toPx() }
            shakeOffsetPx.snapTo(0f)
            shakeOffsetPx.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 240
                    -amp at 40
                    amp at 90
                    -amp * 0.6f at 140
                    amp * 0.4f at 190
                    0f at 240
                }
            )
        } else {
            shakeOffsetPx.snapTo(0f)
        }
    }

    val pulseAlpha = if (freezePulses || !isReady) {
        1.0f
    } else {
        val infinite = rememberInfiniteTransition(label = "ready_pulse_${type.name}")
        val animated by infinite.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
            label = "pulse_alpha"
        )
        animated
    }

    Box(
        modifier = Modifier
            .graphicsLayer { translationX = shakeOffsetPx.value }
            .size(66.dp)
            .clip(CircleShape)
            .background(
                if (isReady) {
                    accentColor.copy(alpha = if (freezePulses) 0.28f else 0.24f * pulseAlpha)
                } else {
                    CarbonGlass
                }
            )
            .then(
                if (isReady && freezePulses) {
                    Modifier.border(2.dp, accentColor, CircleShape)
                } else {
                    Modifier
                }
            )
            .clickable(
                onClick = {
                    if (!isReady) {
                        deniedTapSeq += 1
                    }
                    onActivate()
                }
            )
            .testTag("superweapon_${type.name.lowercase()}"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(3.dp)) {
            drawArc(
                color = CarbonBorder.copy(alpha = 0.6f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = if (isReady) accentColor else accentColor.copy(alpha = 0.72f),
                startAngle = -90f,
                sweepAngle = 360f * (if (isActive) 1f else charge.coerceIn(0f, 1f)),
                useCenter = false,
                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = type.label,
                tint = if (isReady) accentColor else accentColor.copy(alpha = 0.8f),
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = type.shortCode,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 10.sp),
                color = if (isReady) HudTextPrimary else HudTextSecondary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 10.sp),
                color = if (isReady) accentColor else accentColor.copy(alpha = 0.9f),
                fontWeight = FontWeight.Bold
            )
        }
    }
}

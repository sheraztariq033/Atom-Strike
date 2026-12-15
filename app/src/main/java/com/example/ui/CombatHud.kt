package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.SuperweaponType
import com.example.data.WarheadMode
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.game.OnboardingUiState
import com.example.game.ProjectedTacticalCallout
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonGlass
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.OrdnanceAmber
import com.example.ui.theme.OverclockViolet
import com.example.ui.theme.PrototypeGold
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SupplyEmerald
import com.example.ui.theme.WarheadOrange
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

private val RailViolet = Color(0xFFB388FF)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CombatHud(
    hud: GameHudState,
    sfxEnabled: Boolean,
    onPause: () -> Unit,
    onToggleSfx: () -> Unit,
    onFireSuperweapon: (SuperweaponType) -> Unit,
    onSelectWarhead: (WarheadMode) -> Unit,
    onSkipOnboarding: () -> Unit = {},
    onToggleOrbitalAutoSweep: () -> Unit = {}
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
                val barWidthDp = when {
                    bar.isBoss -> 62.dp
                    bar.isElite -> 46.dp
                    else -> 36.dp
                }
                val barHeightDp = when {
                    bar.isBoss -> 6.dp
                    bar.isElite -> 5.dp
                    else -> 4.dp
                }
                val halfWpx = with(density) { (barWidthDp / 2).toPx() }
                val halfHpx = with(density) { (barHeightDp / 2).toPx() }
                val xPx = (bar.screenX * viewW - halfWpx).roundToInt()
                val yPx = (bar.screenY * viewH - halfHpx).roundToInt()

                val fillColor = when {
                    bar.isFrozen -> AegisCyan
                    bar.isBoss -> SignalCrimson
                    bar.isElite && bar.hpFraction < 0.35f -> SignalCrimson
                    bar.isElite -> PrototypeGold
                    bar.hpFraction < 0.35f -> SignalCrimson
                    else -> OrdnanceAmber
                }
                val borderWidth = if (bar.isElite && !bar.isBoss) 1.25.dp else 0.75.dp
                val borderColor = when {
                    bar.isFrozen -> AegisCyan
                    bar.isElite && !bar.isBoss -> PrototypeGold.copy(
                        alpha = if (freezePulses) 0.95f else (0.72f + 0.25f * feverPulse)
                    )
                    else -> Color(0x88FFFFFF)
                }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(xPx, yPx) }
                        .width(barWidthDp)
                        .height(barHeightDp)
                        .then(
                            if (bar.isElite && !bar.isBoss) {
                                Modifier.testTag("elite_enemy_bar_${bar.id}")
                            } else {
                                Modifier
                            }
                        )
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (bar.isElite && !bar.isBoss) Color(0xE0140E1E) else Color(0xC80A0D12))
                        .border(
                            width = borderWidth,
                            color = borderColor,
                            shape = RoundedCornerShape(3.dp)
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(bar.hpFraction.coerceIn(0f, 1f))
                            .height(barHeightDp)
                            .background(fillColor)
                    )
                    if (bar.isElite && !bar.isBoss) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .width(3.dp)
                                .height(barHeightDp)
                                .background(OverclockViolet)
                        )
                    }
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

            // World-projected non-blocking tactical onboarding callout (frozen target or fuel depot ring)
            val worldCallout = hud.onboarding?.worldCallout
            if (worldCallout != null) {
                WorldTacticalCalloutOverlay(
                    callout = worldCallout,
                    viewW = viewW,
                    viewH = viewH,
                    freezePulses = freezePulses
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
                        .width(IntrinsicSize.Max)
                        .widthIn(min = 214.dp, max = 340.dp)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.wave_format, hud.wave),
                            style = MaterialTheme.typography.titleMedium,
                            color = OrdnanceAmber,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.weight(1f))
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
                                ScalableHudBadge(
                                    text = "OVERDRIVE 2X",
                                    textColor = PrototypeGold,
                                    backgroundColor = PrototypeGold.copy(alpha = 0.25f * feverPulse + 0.12f),
                                    modifier = Modifier.statusLiveRegion(LiveRegionMode.Polite),
                                    borderColor = PrototypeGold,
                                    horizontalPadding = 7.dp,
                                    verticalPadding = 2.dp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            } else if (hud.combo >= 2) {
                                ScalableHudBadge(
                                    text = stringResource(R.string.combo_format, hud.combo),
                                    textColor = OrdnanceAmber,
                                    backgroundColor = WarheadOrange.copy(alpha = 0.25f),
                                    borderColor = OrdnanceAmber,
                                    horizontalPadding = 6.dp,
                                    verticalPadding = 2.dp,
                                    fontWeight = FontWeight.Bold
                                )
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

                // Compact Active Wave Mutator Badges (Wave 6+)
                if (hud.activeMutators.isNotEmpty()) {
                    Row(
                        modifier = Modifier.testTag("hud_active_mutators_row"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        hud.activeMutators.forEach { mutator ->
                            val badgeAccent = Color(mutator.accentHex.toInt())
                            Surface(
                                modifier = Modifier.testTag("hud_mutator_${mutator.name.lowercase()}"),
                                color = CarbonGlass,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = badgeAccent.copy(alpha = if (freezePulses) 0.85f else 0.78f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(badgeAccent)
                                    )
                                    Text(
                                        text = mutator.badgeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = badgeAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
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
                                .width(IntrinsicSize.Max)
                                .widthIn(min = 296.dp, max = 420.dp)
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
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = (hud.activeBossName ?: "COLOSSUS").uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SignalCrimson,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.statusLiveRegion(LiveRegionMode.Assertive)
                                    )
                                    Spacer(modifier = Modifier.weight(1f))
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

                // Interactive Wave 1 Guided Onboarding Banner
                val activeOnboarding = hud.onboarding
                AnimatedVisibility(visible = activeOnboarding != null, enter = fadeIn(), exit = fadeOut()) {
                    if (activeOnboarding != null) {
                        OnboardingPromptBanner(
                            onboarding = activeOnboarding,
                            onSkip = onSkipOnboarding
                        )
                    }
                }

                // Meteor Storm Alert / Wave Banner / Tactical Callout
                val alertText = when {
                    hud.orbitalLaserActive -> stringResource(R.string.orbital_laser_hint)
                    hud.meteorStormActive -> stringResource(R.string.meteor_warning)
                    activeOnboarding != null -> null
                    hud.waveBannerText != null -> hud.waveBannerText
                    hud.calloutBanner != null -> hud.calloutBanner
                    else -> null
                }
                val alertColor = when {
                    hud.orbitalLaserActive -> AegisCyan
                    hud.meteorStormActive -> SignalCrimson
                    hud.waveBannerText != null -> OrdnanceAmber
                    hud.overdriveActive -> PrototypeGold
                    else -> SupplyEmerald
                }

                val alertLiveRegionMode = if (hud.meteorStormActive || hud.orbitalLaserActive) {
                    LiveRegionMode.Assertive
                } else {
                    LiveRegionMode.Polite
                }
                val lastAlertState = remember {
                    object {
                        var text: String = ""
                        var mode: LiveRegionMode = LiveRegionMode.Polite
                    }
                }
                if (alertText != null) {
                    lastAlertState.text = alertText
                    lastAlertState.mode = alertLiveRegionMode
                }
                val displayedAlertText = alertText ?: lastAlertState.text
                val displayedAlertMode = if (alertText != null) alertLiveRegionMode else lastAlertState.mode

                AnimatedVisibility(
                    visible = alertText != null,
                    enter = if (reducedMotion) EnterTransition.None else fadeIn(),
                    exit = if (reducedMotion) ExitTransition.None else fadeOut()
                ) {
                    Surface(
                        modifier = Modifier
                            .statusLiveRegion(displayedAlertMode)
                            .testTag("combat_alert_banner"),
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
                                text = displayedAlertText,
                                style = MaterialTheme.typography.labelSmall,
                                color = alertColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Single-tap non-drag Orbital Beam Auto-Sweep toggle chip
                AnimatedVisibility(visible = hud.orbitalLaserActive, enter = fadeIn(), exit = fadeOut()) {
                    val autoSweepOn = hud.orbitalLaserAutoSweep
                    val sweepAccent = if (autoSweepOn) SupplyEmerald else AegisCyan
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .semantics { selected = autoSweepOn }
                            .clickable(role = Role.Switch, onClick = onToggleOrbitalAutoSweep)
                            .testTag("orbital_auto_sweep_toggle"),
                        color = if (autoSweepOn) SupplyEmerald.copy(alpha = 0.24f) else CarbonGlass,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            width = if (autoSweepOn) 1.5.dp else 1.dp,
                            color = sweepAccent
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.GpsFixed,
                                contentDescription = null,
                                tint = sweepAccent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (autoSweepOn) R.string.orbital_auto_sweep_on else R.string.orbital_auto_sweep_off
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = HudTextPrimary,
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

            // === BOTTOM BAR: 3-WARHEAD SELECTOR DOCK (LEFT) + 3 SUPERWEAPON PADS (RIGHT) ===
            val expandedFontScale = isExpandedFontScale()
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(end = 8.dp),
                    color = CarbonGlass,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CarbonBorder.copy(alpha = 0.85f))
                ) {
                    Column(
                        modifier = Modifier
                            .then(if (expandedFontScale) Modifier else Modifier.width(IntrinsicSize.Max))
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val warheadButtons: @Composable () -> Unit = {
                            WarheadModeButton(
                                mode = WarheadMode.THERMOBARIC,
                                selected = hud.warheadMode == WarheadMode.THERMOBARIC,
                                highlighted = hud.onboarding?.highlightedWarhead == WarheadMode.THERMOBARIC,
                                freezePulses = freezePulses,
                                accent = OrdnanceAmber,
                                icon = Icons.Filled.LocalFireDepartment,
                                onClick = { onSelectWarhead(WarheadMode.THERMOBARIC) }
                            )
                            WarheadModeButton(
                                mode = WarheadMode.CRYO_SHATTER,
                                selected = hud.warheadMode == WarheadMode.CRYO_SHATTER,
                                highlighted = hud.onboarding?.highlightedWarhead == WarheadMode.CRYO_SHATTER,
                                freezePulses = freezePulses,
                                accent = AegisCyan,
                                icon = Icons.Filled.AcUnit,
                                onClick = { onSelectWarhead(WarheadMode.CRYO_SHATTER) }
                            )
                            WarheadModeButton(
                                mode = WarheadMode.RAIL_LANCE,
                                selected = hud.warheadMode == WarheadMode.RAIL_LANCE,
                                highlighted = hud.onboarding?.highlightedWarhead == WarheadMode.RAIL_LANCE,
                                freezePulses = freezePulses,
                                accent = RailViolet,
                                icon = Icons.Filled.GpsFixed,
                                onClick = { onSelectWarhead(WarheadMode.RAIL_LANCE) }
                            )
                        }
                        if (expandedFontScale) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                warheadButtons()
                            }
                        } else {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                warheadButtons()
                            }
                        }

                        // Integrated Silo Tube Reload Strip
                        val activeAccent = when (hud.warheadMode) {
                            WarheadMode.THERMOBARIC -> OrdnanceAmber
                            WarheadMode.CRYO_SHATTER -> AegisCyan
                            WarheadMode.RAIL_LANCE -> RailViolet
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(min = 236.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = hud.warheadMode.tagline.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = activeAccent,
                                fontWeight = FontWeight.Bold
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .widthIn(min = 48.dp)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(CarbonSurface)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(hud.reloadProgress.coerceIn(0f, 1f))
                                        .height(5.dp)
                                        .background(
                                            if (hud.reloadProgress >= 0.98f) activeAccent else activeAccent.copy(alpha = 0.6f)
                                        )
                                )
                            }
                        }
                    }
                }

                // === BOTTOM-RIGHT: 3 Tactical Superweapon Charge Pads ===
                Row(
                    horizontalArrangement = Arrangement.spacedBy(if (expandedFontScale) 6.dp else 10.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    SuperweaponPad(
                        type = SuperweaponType.EMP_PULSE,
                        charge = hud.empCharge,
                        icon = Icons.Filled.Bolt,
                        accentColor = AegisCyan,
                        isActive = false,
                        highlighted = hud.onboarding?.highlightedSuperweapon == SuperweaponType.EMP_PULSE,
                        freezePulses = freezePulses,
                        onActivate = { onFireSuperweapon(SuperweaponType.EMP_PULSE) }
                    )
                    SuperweaponPad(
                        type = SuperweaponType.ORBITAL_LASER,
                        charge = hud.laserCharge,
                        icon = Icons.Filled.Flare,
                        accentColor = SupplyEmerald,
                        isActive = hud.orbitalLaserActive,
                        highlighted = hud.onboarding?.highlightedSuperweapon == SuperweaponType.ORBITAL_LASER,
                        freezePulses = freezePulses,
                        onActivate = { onFireSuperweapon(SuperweaponType.ORBITAL_LASER) }
                    )
                    SuperweaponPad(
                        type = SuperweaponType.ATOM_STRIKE,
                        charge = hud.nukeCharge,
                        icon = Icons.Filled.Whatshot,
                        accentColor = WarheadOrange,
                        isActive = false,
                        highlighted = hud.onboarding?.highlightedSuperweapon == SuperweaponType.ATOM_STRIKE,
                        freezePulses = freezePulses,
                        onActivate = { onFireSuperweapon(SuperweaponType.ATOM_STRIKE) }
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingPromptBanner(
    onboarding: OnboardingUiState,
    onSkip: () -> Unit
) {
    Surface(
        modifier = Modifier
            .widthIn(max = 460.dp)
            .testTag("onboarding_banner"),
        color = CarbonGlass,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.25.dp, AegisCyan)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(
                    R.string.onboarding_step_format,
                    onboarding.step.stepNumber,
                    onboarding.step.totalSteps
                ),
                style = MaterialTheme.typography.labelSmall,
                color = AegisCyan,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                modifier = Modifier.testTag("onboarding_step_label")
            )
            Text(
                text = onboarding.promptText,
                style = MaterialTheme.typography.labelSmall,
                color = HudTextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .testTag("onboarding_prompt_text")
            )
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable(onClick = onSkip)
                    .testTag("onboarding_skip_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(CarbonElevated.copy(alpha = 0.9f))
                        .border(1.dp, CarbonBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_skip),
                        style = MaterialTheme.typography.labelSmall,
                        color = HudTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun WorldTacticalCalloutOverlay(
    callout: ProjectedTacticalCallout,
    viewW: Float,
    viewH: Float,
    freezePulses: Boolean = false
) {
    val density = LocalDensity.current
    val accent = Color(callout.accentHex.toInt())
    val pulse = if (freezePulses) {
        1.0f
    } else {
        val pulseTransition = rememberInfiniteTransition(label = "world_callout_pulse")
        val animated by pulseTransition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
            label = "callout_pulse"
        )
        animated
    }

    val halfW = with(density) { 80.dp.toPx() }
    val halfH = with(density) { (if (callout.isPulsingRing) 48.dp else 30.dp).toPx() }
    val xPx = (callout.screenX * viewW - halfW).roundToInt()
        .coerceIn(0, (viewW - halfW * 2f).roundToInt().coerceAtLeast(0))
    val yPx = (callout.screenY * viewH - halfH).roundToInt()
        .coerceIn(0, (viewH - halfH * 2f).roundToInt().coerceAtLeast(0))

    Column(
        modifier = Modifier
            .offset { IntOffset(xPx, yPx) }
            .width(160.dp)
            .testTag("onboarding_world_callout"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            color = CarbonGlass,
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.75f + 0.25f * pulse))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = pulse))
                )
                Text(
                    text = callout.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }
        }
        if (callout.isPulsingRing) {
            Spacer(modifier = Modifier.height(4.dp))
            Canvas(modifier = Modifier.size(56.dp)) {
                val outerR = (size.minDimension * 0.36f) + (size.minDimension * 0.12f * pulse)
                drawCircle(
                    color = accent.copy(alpha = 0.35f + 0.55f * pulse),
                    radius = outerR,
                    style = Stroke(width = 2.5.dp.toPx())
                )
                drawCircle(
                    color = accent.copy(alpha = 0.85f),
                    radius = size.minDimension * 0.16f,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(12.dp)
                    .background(accent.copy(alpha = 0.75f))
            )
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .border(1.dp, accent.copy(alpha = 0.85f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
            }
        }
    }
}

@Composable
private fun WarheadModeButton(
    mode: WarheadMode,
    selected: Boolean,
    highlighted: Boolean = false,
    freezePulses: Boolean = false,
    accent: Color,
    icon: ImageVector,
    onClick: () -> Unit
) {
    val pulse = if (freezePulses || !highlighted) {
        1.0f
    } else {
        val highlightTransition = rememberInfiniteTransition(label = "warhead_highlight_${mode.name}")
        val animated by highlightTransition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
            label = "warhead_pulse"
        )
        animated
    }
    val borderColor = when {
        highlighted -> AegisCyan.copy(alpha = if (freezePulses) 1.0f else 0.55f + 0.45f * pulse)
        selected -> accent
        else -> CarbonBorder
    }
    val borderWidth = when {
        highlighted -> 2.dp
        selected -> 1.5.dp
        else -> 1.dp
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (highlighted) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowUp,
                contentDescription = null,
                tint = AegisCyan.copy(alpha = pulse),
                modifier = Modifier
                    .size(14.dp)
                    .offset(y = if (freezePulses) 0.dp else (-2 * pulse).dp)
            )
        }
        Box(
            modifier = Modifier
                .testTag("warhead_${mode.name.lowercase()}")
                .clip(RoundedCornerShape(8.dp))
                .background(
                    when {
                        selected -> accent.copy(alpha = 0.24f)
                        highlighted -> AegisCyan.copy(alpha = 0.16f * pulse)
                        else -> CarbonElevated.copy(alpha = 0.85f)
                    }
                )
                .border(
                    width = borderWidth,
                    color = borderColor,
                    shape = RoundedCornerShape(8.dp)
                )
                .clickable(onClick = onClick)
                .defaultMinSize(minWidth = 74.dp, minHeight = MinTouchTargetDp)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = mode.label,
                    tint = if (selected || highlighted) accent else HudTextMuted,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = mode.shortName,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected || highlighted) HudTextPrimary else HudTextMuted,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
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
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = HudTextMuted
            )
            Spacer(modifier = Modifier.weight(1f))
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
private fun SuperweaponPad(
    type: SuperweaponType,
    charge: Float,
    icon: ImageVector,
    accentColor: Color,
    isActive: Boolean,
    highlighted: Boolean = false,
    freezePulses: Boolean,
    onActivate: () -> Unit
) {
    val isReady = charge >= 0.999f || isActive
    val fontScale = LocalDensity.current.fontScale
    val minDiameter = (64f + (fontScale - 1f).coerceAtLeast(0f) * 18f).dp
    val padShape = RoundedCornerShape(percent = 50)
    val pulseAlpha = if (freezePulses || (!isReady && !highlighted)) {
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

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (highlighted) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowUp,
                contentDescription = null,
                tint = AegisCyan.copy(alpha = pulseAlpha),
                modifier = Modifier
                    .size(16.dp)
                    .offset(y = if (freezePulses) 0.dp else (-2 * pulseAlpha).dp)
            )
        }
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = minDiameter, minHeight = minDiameter)
                .clip(padShape)
                .background(
                    if (isReady) {
                        accentColor.copy(alpha = if (freezePulses) 0.28f else 0.24f * pulseAlpha)
                    } else {
                        CarbonGlass
                    }
                )
                .then(
                    when {
                        highlighted -> Modifier.border(
                            2.5.dp,
                            AegisCyan.copy(alpha = if (freezePulses) 1.0f else 0.55f + 0.45f * pulseAlpha),
                            padShape
                        )
                        isReady && freezePulses -> Modifier.border(2.dp, accentColor, padShape)
                        else -> Modifier
                    }
                )
                .clickable(enabled = isReady, onClick = onActivate)
                .testTag("superweapon_${type.name.lowercase()}"),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.matchParentSize().padding(3.dp)) {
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

            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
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
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

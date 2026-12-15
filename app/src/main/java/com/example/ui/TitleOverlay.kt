package com.example.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MobileOff
import androidx.compose.material.icons.filled.MotionPhotosAuto
import androidx.compose.material.icons.filled.MotionPhotosOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.DifficultyMode
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonGlass
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.ObsidianBackdrop
import com.example.ui.theme.OrdnanceAmber
import java.text.NumberFormat
import java.util.Locale

/**
 * Tactical command deck that adapts cleanly to both landscape and portrait viewports.
 * Keeps the central 3D city skyline, glowing bridges, and nuclear silo unobstructed while
 * anchoring telemetry at the top and city/difficulty/action controls along the bottom command dock.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TitleOverlay(
    profile: CareerProfile,
    selectedMap: BattleMap,
    selectedDifficulty: DifficultyMode,
    reducedMotionEnabled: Boolean = LocalReducedMotion.current,
    onSelectDifficulty: (DifficultyMode) -> Unit,
    onPlayNow: () -> Unit,
    onOpenMaps: () -> Unit,
    onOpenArmory: () -> Unit,
    onOpenCodex: () -> Unit,
    onOpenLeaderboard: () -> Unit,
    onToggleSfx: () -> Unit,
    onToggleHaptics: () -> Unit,
    onToggleReducedMotion: () -> Unit = {}
) {
    val mapAccent = Color(selectedMap.accentHex.toInt())
    val locale = Locale.getDefault()
    val fmt = NumberFormat.getIntegerInstance(locale)
    val isPortrait = isPortraitLayout()
    val expandedFontScale = isExpandedFontScale()
    val difficultyLabel = stringResource(R.string.difficulty_label)

    Box(modifier = Modifier.fillMaxSize()) {
        // Subtle top & bottom edge vignettes that preserve an open, unobstructed 3D center viewport
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isPortrait) 144.dp else 104.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        0.0f to ObsidianBackdrop.copy(alpha = 0.88f),
                        0.65f to ObsidianBackdrop.copy(alpha = 0.46f),
                        1.0f to Color.Transparent
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isPortrait) 360.dp else 168.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.32f to ObsidianBackdrop.copy(alpha = 0.68f),
                        1.0f to ObsidianBackdrop.copy(alpha = 0.95f)
                    )
                )
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            val verticalPad = if (isPortrait) 12.dp else 10.dp
            val minContentHeight = (maxHeight - verticalPad * 2).coerceAtLeast(0.dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = verticalPad)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = minContentHeight),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    if (isPortrait) {
                        // ==================== TOP HEADER (2-TIER PORTRAIT) ====================
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                BrandTitleLockup(
                                    selectedMap = selectedMap,
                                    mapAccent = mapAccent
                                )
                                QuickSettingsToggles(
                                    profile = profile,
                                    reducedMotionEnabled = reducedMotionEnabled,
                                    onToggleSfx = onToggleSfx,
                                    onToggleHaptics = onToggleHaptics,
                                    onToggleReducedMotion = onToggleReducedMotion
                                )
                            }

                            // Full-width dark glass telemetry bar
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = CarbonGlass.copy(alpha = 0.84f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, CarbonBorder.copy(alpha = 0.75f))
                            ) {
                                if (expandedFontScale) {
                                    FlowRow(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp, horizontal = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        TelemetryChip(stringResource(R.string.telemetry_best), fmt.format(profile.highestScore), OrdnanceAmber)
                                        TelemetryChip(stringResource(R.string.telemetry_wave), "${profile.highestWave}", AegisCyan)
                                        TelemetryChip(stringResource(R.string.telemetry_kills), fmt.format(profile.totalKills), HudTextPrimary)
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp, horizontal = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TelemetryChip(
                                            label = stringResource(R.string.telemetry_best),
                                            value = fmt.format(profile.highestScore),
                                            color = OrdnanceAmber,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .width(1.dp)
                                                .height(22.dp)
                                                .background(CarbonBorder.copy(alpha = 0.6f))
                                        )
                                        TelemetryChip(
                                            label = stringResource(R.string.telemetry_wave),
                                            value = "${profile.highestWave}",
                                            color = AegisCyan,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .width(1.dp)
                                                .height(22.dp)
                                                .background(CarbonBorder.copy(alpha = 0.6f))
                                        )
                                        TelemetryChip(
                                            label = stringResource(R.string.telemetry_kills),
                                            value = fmt.format(profile.totalKills),
                                            color = HudTextPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // ==================== BOTTOM COMMAND DECK (PORTRAIT) ====================
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ActiveCityBannerCard(
                                selectedMap = selectedMap,
                                mapAccent = mapAccent,
                                isPortrait = true,
                                onOpenMaps = onOpenMaps,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 66.dp)
                            )

                            if (expandedFontScale) {
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .selectableGroup()
                                        .semantics { contentDescription = difficultyLabel },
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    DifficultyMode.entries.forEach { mode ->
                                        DifficultyTile(
                                            mode = mode,
                                            active = mode == selectedDifficulty,
                                            onClick = { onSelectDifficulty(mode) },
                                            modifier = Modifier.widthIn(min = 140.dp)
                                        )
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .selectableGroup()
                                        .semantics { contentDescription = difficultyLabel },
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    DifficultyMode.entries.forEach { mode ->
                                        DifficultyTile(
                                            mode = mode,
                                            active = mode == selectedDifficulty,
                                            onClick = { onSelectDifficulty(mode) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }

                            // 2x2 Navigation Grid (wraps cleanly at expanded font scale)
                            if (expandedFontScale) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    DockActionButton(
                                        label = stringResource(R.string.cities_count_format, BattleMap.entries.size),
                                        icon = Icons.Filled.LocationCity,
                                        accent = mapAccent,
                                        highlighted = true,
                                        tag = "maps_button",
                                        onClick = onOpenMaps
                                    )
                                    DockActionButton(
                                        label = stringResource(R.string.armory),
                                        icon = Icons.Filled.Shield,
                                        accent = AegisCyan,
                                        highlighted = false,
                                        tag = "armory_button",
                                        onClick = onOpenArmory
                                    )
                                    DockActionButton(
                                        label = stringResource(R.string.intel),
                                        icon = Icons.Filled.MenuBook,
                                        accent = HudTextPrimary,
                                        highlighted = false,
                                        tag = "codex_button",
                                        onClick = onOpenCodex
                                    )
                                    DockActionButton(
                                        label = stringResource(R.string.leaderboard),
                                        icon = Icons.Filled.EmojiEvents,
                                        accent = HudTextPrimary,
                                        highlighted = false,
                                        tag = "leaderboard_button",
                                        onClick = onOpenLeaderboard
                                    )
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        DockActionButton(
                                            label = stringResource(R.string.cities_count_format, BattleMap.entries.size),
                                            icon = Icons.Filled.LocationCity,
                                            accent = mapAccent,
                                            highlighted = true,
                                            tag = "maps_button",
                                            modifier = Modifier.weight(1f),
                                            onClick = onOpenMaps
                                        )
                                        DockActionButton(
                                            label = stringResource(R.string.armory),
                                            icon = Icons.Filled.Shield,
                                            accent = AegisCyan,
                                            highlighted = false,
                                            tag = "armory_button",
                                            modifier = Modifier.weight(1f),
                                            onClick = onOpenArmory
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        DockActionButton(
                                            label = stringResource(R.string.intel),
                                            icon = Icons.Filled.MenuBook,
                                            accent = HudTextPrimary,
                                            highlighted = false,
                                            tag = "codex_button",
                                            modifier = Modifier.weight(1f),
                                            onClick = onOpenCodex
                                        )
                                        DockActionButton(
                                            label = stringResource(R.string.leaderboard),
                                            icon = Icons.Filled.EmojiEvents,
                                            accent = HudTextPrimary,
                                            highlighted = false,
                                            tag = "leaderboard_button",
                                            modifier = Modifier.weight(1f),
                                            onClick = onOpenLeaderboard
                                        )
                                    }
                                }
                            }

                            // Full-width primary CTA
                            ScalablePrimaryButton(
                                text = stringResource(R.string.play_now),
                                onClick = onPlayNow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("play_now_button"),
                                icon = Icons.Filled.PlayArrow,
                                iconSize = 22.dp,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = OrdnanceAmber,
                                    contentColor = ObsidianBackdrop
                                ),
                                textStyle = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                            )
                        }
                    } else {
                        // ==================== TOP BAR (LANDSCAPE) ====================
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BrandTitleLockup(
                                selectedMap = selectedMap,
                                mapAccent = mapAccent
                            )

                            // Compact inline career telemetry pill
                            Surface(
                                color = CarbonGlass.copy(alpha = 0.84f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, CarbonBorder.copy(alpha = 0.75f))
                            ) {
                                FlowRow(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    TelemetryChip(stringResource(R.string.telemetry_best), fmt.format(profile.highestScore), OrdnanceAmber)
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .height(20.dp)
                                            .background(CarbonBorder.copy(alpha = 0.6f))
                                    )
                                    TelemetryChip(stringResource(R.string.telemetry_wave), "${profile.highestWave}", AegisCyan)
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .height(20.dp)
                                            .background(CarbonBorder.copy(alpha = 0.6f))
                                    )
                                    TelemetryChip(stringResource(R.string.telemetry_kills), fmt.format(profile.totalKills), HudTextPrimary)
                                }
                            }

                            QuickSettingsToggles(
                                profile = profile,
                                reducedMotionEnabled = reducedMotionEnabled,
                                onToggleSfx = onToggleSfx,
                                onToggleHaptics = onToggleHaptics,
                                onToggleReducedMotion = onToggleReducedMotion
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // ==================== BOTTOM COMMAND DECK (LANDSCAPE) ====================
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Row 1: Active City Card + Difficulty Selector
                            if (expandedFontScale) {
                                ActiveCityBannerCard(
                                    selectedMap = selectedMap,
                                    mapAccent = mapAccent,
                                    isPortrait = false,
                                    onOpenMaps = onOpenMaps,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .selectableGroup()
                                        .semantics { contentDescription = difficultyLabel },
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    DifficultyMode.entries.forEach { mode ->
                                        DifficultyTile(
                                            mode = mode,
                                            active = mode == selectedDifficulty,
                                            onClick = { onSelectDifficulty(mode) },
                                            modifier = Modifier.widthIn(min = 140.dp)
                                        )
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ActiveCityBannerCard(
                                        selectedMap = selectedMap,
                                        mapAccent = mapAccent,
                                        isPortrait = false,
                                        onOpenMaps = onOpenMaps,
                                        modifier = Modifier.weight(1.22f)
                                    )
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .selectableGroup()
                                            .semantics { contentDescription = difficultyLabel },
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        DifficultyMode.entries.forEach { mode ->
                                            DifficultyTile(
                                                mode = mode,
                                                active = mode == selectedDifficulty,
                                                onClick = { onSelectDifficulty(mode) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }

                            // Row 2: Dock Navigation Buttons + Prominent PLAY NOW CTA
                            if (expandedFontScale) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    DockActionButton(
                                        label = stringResource(R.string.cities_count_format, BattleMap.entries.size),
                                        icon = Icons.Filled.LocationCity,
                                        accent = mapAccent,
                                        highlighted = true,
                                        tag = "maps_button",
                                        onClick = onOpenMaps
                                    )
                                    DockActionButton(
                                        label = stringResource(R.string.armory),
                                        icon = Icons.Filled.Shield,
                                        accent = AegisCyan,
                                        highlighted = false,
                                        tag = "armory_button",
                                        onClick = onOpenArmory
                                    )
                                    DockActionButton(
                                        label = stringResource(R.string.intel),
                                        icon = Icons.Filled.MenuBook,
                                        accent = HudTextPrimary,
                                        highlighted = false,
                                        tag = "codex_button",
                                        onClick = onOpenCodex
                                    )
                                    DockActionButton(
                                        label = stringResource(R.string.leaderboard),
                                        icon = Icons.Filled.EmojiEvents,
                                        accent = HudTextPrimary,
                                        highlighted = false,
                                        tag = "leaderboard_button",
                                        onClick = onOpenLeaderboard
                                    )
                                }
                                ScalablePrimaryButton(
                                    text = stringResource(R.string.play_now),
                                    onClick = onPlayNow,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("play_now_button"),
                                    icon = Icons.Filled.PlayArrow,
                                    iconSize = 22.dp,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = OrdnanceAmber,
                                        contentColor = ObsidianBackdrop
                                    ),
                                    textStyle = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                                )
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        DockActionButton(
                                            label = stringResource(R.string.cities_count_format, BattleMap.entries.size),
                                            icon = Icons.Filled.LocationCity,
                                            accent = mapAccent,
                                            highlighted = true,
                                            tag = "maps_button",
                                            modifier = Modifier.weight(1.12f),
                                            onClick = onOpenMaps
                                        )
                                        DockActionButton(
                                            label = stringResource(R.string.armory),
                                            icon = Icons.Filled.Shield,
                                            accent = AegisCyan,
                                            highlighted = false,
                                            tag = "armory_button",
                                            modifier = Modifier.weight(0.95f),
                                            onClick = onOpenArmory
                                        )
                                        DockActionButton(
                                            label = stringResource(R.string.intel),
                                            icon = Icons.Filled.MenuBook,
                                            accent = HudTextPrimary,
                                            highlighted = false,
                                            tag = "codex_button",
                                            modifier = Modifier.weight(0.85f),
                                            onClick = onOpenCodex
                                        )
                                        DockActionButton(
                                            label = stringResource(R.string.leaderboard),
                                            icon = Icons.Filled.EmojiEvents,
                                            accent = HudTextPrimary,
                                            highlighted = false,
                                            tag = "leaderboard_button",
                                            modifier = Modifier.weight(1.12f),
                                            onClick = onOpenLeaderboard
                                        )
                                    }

                                    ScalablePrimaryButton(
                                        text = stringResource(R.string.play_now),
                                        onClick = onPlayNow,
                                        modifier = Modifier
                                            .widthIn(min = 196.dp, max = 236.dp)
                                            .testTag("play_now_button"),
                                        icon = Icons.Filled.PlayArrow,
                                        iconSize = 22.dp,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = OrdnanceAmber,
                                            contentColor = ObsidianBackdrop
                                        ),
                                        textStyle = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveCityBannerCard(
    selectedMap: BattleMap,
    mapAccent: Color,
    isPortrait: Boolean,
    onOpenMaps: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = 58.dp)
            .clickable(onClick = onOpenMaps)
            .testTag("title_map_banner"),
        color = CarbonGlass.copy(alpha = 0.88f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.5.dp, mapAccent.copy(alpha = 0.78f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isPortrait) 10.dp else 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(if (isPortrait) 64.dp else 84.dp)
                    .height(46.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .border(1.dp, mapAccent.copy(alpha = 0.6f), RoundedCornerShape(7.dp))
            ) {
                AsyncHeroArtImage(
                    resId = selectedMap.bannerRes,
                    contentDescription = stringResource(R.string.theater_preview_cd, selectedMap.displayName),
                    modifier = Modifier.fillMaxSize(),
                    maxDimensionPx = 360
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ScalableHudBadge(
                        text = stringResource(
                            if (selectedMap.isCity) R.string.zone_badge_city else R.string.zone_badge_wild
                        ),
                        textColor = mapAccent,
                        backgroundColor = mapAccent.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(4.dp),
                        horizontalPadding = 5.dp,
                        verticalPadding = 1.dp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = selectedMap.displayName.uppercase(Locale.getDefault()),
                        style = MaterialTheme.typography.labelLarge,
                        color = HudTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = selectedMap.tacticalBonusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = HudTextSecondary
                )
            }

            ScalableHudBadge(
                text = stringResource(R.string.change_action),
                textColor = mapAccent,
                backgroundColor = mapAccent.copy(alpha = 0.16f),
                borderColor = mapAccent.copy(alpha = 0.65f),
                shape = RoundedCornerShape(6.dp),
                horizontalPadding = 8.dp,
                verticalPadding = 5.dp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun DifficultyTile(
    mode: DifficultyMode,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (active) OrdnanceAmber.copy(alpha = 0.22f)
                else CarbonSurface.copy(alpha = 0.86f)
            )
            .border(
                width = if (active) 1.5.dp else 1.dp,
                color = if (active) OrdnanceAmber else CarbonBorder,
                shape = RoundedCornerShape(10.dp)
            )
            .selectable(
                selected = active,
                role = Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("difficulty_${mode.name.lowercase()}"),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = mode.displayName,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) OrdnanceAmber else HudTextPrimary,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.score_multiplier_format, mode.scoreMultiplier.toString()),
                style = MaterialTheme.typography.labelSmall,
                color = if (active) HudTextPrimary else HudTextMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun BrandTitleLockup(
    selectedMap: BattleMap,
    mapAccent: Color,
    modifier: Modifier = Modifier
) {
    val locale = Locale.getDefault()
    Row(
        modifier = modifier.height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .fillMaxHeight()
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(mapAccent)
        )
        Column {
            Text(
                text = stringResource(R.string.app_name).uppercase(locale),
                style = MaterialTheme.typography.headlineMedium,
                color = HudTextPrimary,
                fontWeight = FontWeight.ExtraBold
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = if (selectedMap.isCity) Icons.Filled.LocationCity else Icons.Filled.Public,
                    contentDescription = null,
                    tint = mapAccent,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "${selectedMap.sectorCode} • ${selectedMap.displayName.uppercase(locale)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = mapAccent,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickSettingsToggles(
    profile: CareerProfile,
    reducedMotionEnabled: Boolean,
    onToggleSfx: () -> Unit,
    onToggleHaptics: () -> Unit,
    onToggleReducedMotion: () -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        TacticalToggleButton(
            label = stringResource(R.string.sfx_short),
            accessibilityLabel = stringResource(R.string.sfx_label),
            checked = profile.sfxEnabled,
            checkedIcon = Icons.AutoMirrored.Filled.VolumeUp,
            uncheckedIcon = Icons.AutoMirrored.Filled.VolumeOff,
            activeColor = OrdnanceAmber,
            modifier = Modifier.testTag("title_sfx_toggle"),
            onToggle = onToggleSfx
        )
        TacticalToggleButton(
            label = stringResource(R.string.haptics_short),
            accessibilityLabel = stringResource(R.string.haptics_label),
            checked = profile.hapticsEnabled,
            checkedIcon = Icons.Filled.Vibration,
            uncheckedIcon = Icons.Filled.MobileOff,
            activeColor = AegisCyan,
            modifier = Modifier.testTag("title_haptics_toggle"),
            onToggle = onToggleHaptics
        )
        val reducedMotionStateLabel = stringResource(
            if (reducedMotionEnabled) R.string.state_on else R.string.state_off
        )
        Surface(
            color = CarbonGlass,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(
                width = 1.dp,
                color = if (reducedMotionEnabled) AegisCyan else CarbonBorder
            )
        ) {
            IconButton(
                onClick = onToggleReducedMotion,
                modifier = Modifier
                    .size(MinTouchTargetDp)
                    .testTag("title_reduced_motion_toggle")
                    .semantics {
                        stateDescription = reducedMotionStateLabel
                    }
            ) {
                Icon(
                    imageVector = if (reducedMotionEnabled) {
                        Icons.Filled.MotionPhotosOff
                    } else {
                        Icons.Filled.MotionPhotosAuto
                    },
                    contentDescription = stringResource(R.string.reduced_motion_label),
                    tint = if (reducedMotionEnabled) AegisCyan else HudTextMuted
                )
            }
        }
    }
}

@Composable
private fun DockActionButton(
    label: String,
    icon: ImageVector,
    accent: Color,
    highlighted: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    ScalableOutlinedActionButton(
        text = label,
        onClick = onClick,
        modifier = modifier.testTag(tag),
        icon = icon,
        iconSize = 17.dp,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = if (highlighted) 1.5.dp else 1.dp,
            color = if (highlighted) accent.copy(alpha = 0.85f) else CarbonBorder
        ),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (highlighted) accent.copy(alpha = 0.14f) else CarbonGlass.copy(alpha = 0.86f),
            contentColor = accent
        ),
        textStyle = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
    )
}

@Composable
private fun TelemetryChip(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = HudTextMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}

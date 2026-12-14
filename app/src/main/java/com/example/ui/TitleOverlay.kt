package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MotionPhotosAuto
import androidx.compose.material.icons.filled.MotionPhotosOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
    val fmt = NumberFormat.getIntegerInstance(Locale.US)
    val isPortrait = isPortraitLayout()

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

        if (isPortrait) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                // ==================== TOP HEADER (2-TIER PORTRAIT) ====================
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BrandTitleLockup(
                            selectedMap = selectedMap,
                            mapAccent = mapAccent,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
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
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TelemetryChip(
                                label = "BEST",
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
                                label = "WAVE",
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
                                label = "KILLS",
                                value = fmt.format(profile.totalKills),
                                color = HudTextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Unobstructed central 3D city & defense silo viewport
                Spacer(modifier = Modifier.weight(1f))

                // ==================== BOTTOM COMMAND DECK (PORTRAIT) ====================
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TitleMapBannerCard(
                        selectedMap = selectedMap,
                        mapAccent = mapAccent,
                        isPortrait = true,
                        onOpenMaps = onOpenMaps,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(66.dp)
                    )

                    TitleDifficultySelector(
                        selectedDifficulty = selectedDifficulty,
                        onSelectDifficulty = onSelectDifficulty,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // 2x2 Navigation Grid
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DockActionButton(
                                label = "CITIES (${BattleMap.entries.size})",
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
                                label = "INTEL",
                                icon = Icons.Filled.MenuBook,
                                accent = HudTextPrimary,
                                highlighted = false,
                                tag = "codex_button",
                                modifier = Modifier.weight(1f),
                                onClick = onOpenCodex
                            )
                            DockActionButton(
                                label = "SCORES",
                                icon = Icons.Filled.EmojiEvents,
                                accent = HudTextPrimary,
                                highlighted = false,
                                tag = "leaderboard_button",
                                modifier = Modifier.weight(1f),
                                onClick = onOpenLeaderboard
                            )
                        }
                    }

                    // Full-width primary CTA
                    PlayNowButton(
                        onPlayNow = onPlayNow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                // ==================== TOP BAR: BRAND + CAREER STATS + AUDIO ====================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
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
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TelemetryChip("BEST", fmt.format(profile.highestScore), OrdnanceAmber)
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(20.dp)
                                    .background(CarbonBorder.copy(alpha = 0.6f))
                            )
                            TelemetryChip("WAVE", "${profile.highestWave}", AegisCyan)
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(20.dp)
                                    .background(CarbonBorder.copy(alpha = 0.6f))
                            )
                            TelemetryChip("KILLS", fmt.format(profile.totalKills), HudTextPrimary)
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

                // ==================== BOTTOM COMMAND DECK ====================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Row 1: Compact Active City Card (left) + Difficulty Strip (right)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TitleMapBannerCard(
                            selectedMap = selectedMap,
                            mapAccent = mapAccent,
                            isPortrait = false,
                            onOpenMaps = onOpenMaps,
                            modifier = Modifier
                                .weight(1.22f)
                                .height(58.dp)
                        )

                        TitleDifficultySelector(
                            selectedDifficulty = selectedDifficulty,
                            onSelectDifficulty = onSelectDifficulty,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Row 2: Dock Navigation Buttons (left) + Prominent PLAY NOW CTA (right)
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
                                label = "CITIES (${BattleMap.entries.size})",
                                icon = Icons.Filled.LocationCity,
                                accent = mapAccent,
                                highlighted = true,
                                tag = "maps_button",
                                modifier = Modifier.weight(1.15f),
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
                            DockActionButton(
                                label = "INTEL",
                                icon = Icons.Filled.MenuBook,
                                accent = HudTextPrimary,
                                highlighted = false,
                                tag = "codex_button",
                                modifier = Modifier.weight(0.92f),
                                onClick = onOpenCodex
                            )
                            DockActionButton(
                                label = "SCORES",
                                icon = Icons.Filled.EmojiEvents,
                                accent = HudTextPrimary,
                                highlighted = false,
                                tag = "leaderboard_button",
                                modifier = Modifier.weight(1f),
                                onClick = onOpenLeaderboard
                            )
                        }

                        PlayNowButton(
                            onPlayNow = onPlayNow,
                            modifier = Modifier
                                .widthIn(min = 196.dp, max = 236.dp)
                                .height(48.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BrandTitleLockup(
    selectedMap: BattleMap,
    mapAccent: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(mapAccent)
        )
        Column {
            Text(
                text = "ATOM STRIKE",
                style = MaterialTheme.typography.headlineMedium,
                color = HudTextPrimary,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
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
                    text = "${selectedMap.sectorCode} • ${selectedMap.displayName.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = mapAccent,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QuickSettingsToggles(
    profile: CareerProfile,
    reducedMotionEnabled: Boolean,
    onToggleSfx: () -> Unit,
    onToggleHaptics: () -> Unit,
    onToggleReducedMotion: () -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            color = CarbonGlass,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, CarbonBorder)
        ) {
            IconButton(
                onClick = onToggleSfx,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("title_sfx_toggle")
            ) {
                Icon(
                    imageVector = if (profile.sfxEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    contentDescription = stringResource(R.string.sfx_label),
                    tint = if (profile.sfxEnabled) OrdnanceAmber else HudTextMuted
                )
            }
        }
        Surface(
            color = CarbonGlass,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, CarbonBorder)
        ) {
            IconButton(
                onClick = onToggleHaptics,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("title_haptics_toggle")
            ) {
                Icon(
                    imageVector = Icons.Filled.Vibration,
                    contentDescription = stringResource(R.string.haptics_label),
                    tint = if (profile.hapticsEnabled) AegisCyan else HudTextMuted
                )
            }
        }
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
                    .size(48.dp)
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
private fun TitleMapBannerCard(
    selectedMap: BattleMap,
    mapAccent: Color,
    isPortrait: Boolean,
    onOpenMaps: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clickable(onClick = onOpenMaps)
            .testTag("title_map_banner"),
        color = CarbonGlass.copy(alpha = 0.88f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.5.dp, mapAccent.copy(alpha = 0.78f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (isPortrait) 10.dp else 6.dp, vertical = 5.dp),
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
                    contentDescription = "${selectedMap.displayName} theater preview",
                    modifier = Modifier.fillMaxSize(),
                    maxDimensionPx = 360
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(mapAccent.copy(alpha = 0.22f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = if (selectedMap.isCity) "3D CITY" else "WILD",
                            style = MaterialTheme.typography.labelSmall,
                            color = mapAccent,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Text(
                        text = selectedMap.displayName.uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = HudTextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = selectedMap.tacticalBonusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = HudTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(mapAccent.copy(alpha = 0.16f))
                    .border(1.dp, mapAccent.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "CHANGE ▸",
                    style = MaterialTheme.typography.labelSmall,
                    color = mapAccent,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun TitleDifficultySelector(
    selectedDifficulty: DifficultyMode,
    onSelectDifficulty: (DifficultyMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        DifficultyMode.entries.forEach { mode ->
            val active = mode == selectedDifficulty
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp)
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
                    .clickable { onSelectDifficulty(mode) }
                    .testTag("difficulty_${mode.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = mode.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) OrdnanceAmber else HudTextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${mode.scoreMultiplier}x SCORE",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) HudTextPrimary else HudTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayNowButton(
    onPlayNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onPlayNow,
        modifier = modifier.testTag("play_now_button"),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = OrdnanceAmber,
            contentColor = ObsidianBackdrop
        ),
        contentPadding = PaddingValues(horizontal = 20.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = stringResource(R.string.play_now),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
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
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .height(48.dp)
            .testTag(tag),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = if (highlighted) 1.5.dp else 1.dp,
            color = if (highlighted) accent.copy(alpha = 0.85f) else CarbonBorder
        ),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (highlighted) accent.copy(alpha = 0.14f) else CarbonGlass.copy(alpha = 0.86f),
            contentColor = accent
        ),
        contentPadding = PaddingValues(horizontal = 8.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(17.dp))
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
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

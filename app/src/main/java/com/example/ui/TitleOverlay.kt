package com.example.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.example.data.CareerMilestoneLadder
import com.example.data.CareerProfile
import com.example.data.DailyBountyCatalog
import com.example.data.DailyBountyState
import com.example.data.DifficultyMode
import com.example.data.currentUtcEpochDay
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonGlass
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.ObsidianBackdrop
import com.example.ui.theme.OrdnanceAmber
import com.example.ui.theme.SupplyEmerald
import java.text.NumberFormat
import java.util.Locale

/**
 * Zero-scroll widescreen tactical command deck designed specifically for landscape phones & tablets.
 * Keeps the central 3D city skyline, glowing bridges, and nuclear silo unobstructed while anchoring
 * telemetry at the top and city/difficulty/action controls along a sleek bottom command dock.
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
    onToggleReducedMotion: () -> Unit = {},
    onClaimDailyBounty: () -> Unit = {},
    currentEpochDay: Long = currentUtcEpochDay()
) {
    val mapAccent = Color(selectedMap.accentHex.toInt())
    val fmt = NumberFormat.getIntegerInstance(Locale.US)
    val dailyBounty = remember(profile, currentEpochDay) {
        DailyBountyCatalog.resolveState(profile, currentEpochDay)
    }
    val milestoneSummary = remember(profile) {
        CareerMilestoneLadder.evaluate(profile)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Subtle top & bottom edge vignettes that preserve an open, unobstructed 3D center viewport
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        0.0f to ObsidianBackdrop.copy(alpha = 0.84f),
                        0.65f to ObsidianBackdrop.copy(alpha = 0.42f),
                        1.0f to Color.Transparent
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.38f to ObsidianBackdrop.copy(alpha = 0.58f),
                        1.0f to ObsidianBackdrop.copy(alpha = 0.92f)
                    )
                )
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            // ==================== TOP BAR: BRAND + CAREER STATS + AUDIO + INLINE DAILY BOUNTY ====================
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                // Brand title lockup + active city badge
                Row(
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

                // Quick SFX & Haptics toggles (48dp touch targets)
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

                // Compact inline Daily Bounty & Streak pill (upper-left, keeping center 3D skyline clear)
                DailyBountyStrip(
                    bountyState = dailyBounty,
                    reducedMotionEnabled = reducedMotionEnabled,
                    onClaim = onClaimDailyBounty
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
                    // Tap-to-switch Active City / Map Preview Card
                    Surface(
                        modifier = Modifier
                            .weight(1.22f)
                            .height(58.dp)
                            .clickable(onClick = onOpenMaps)
                            .testTag("title_map_banner"),
                        color = CarbonGlass.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.5.dp, mapAccent.copy(alpha = 0.78f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(84.dp)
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

                    // Compact 3-button Difficulty selector
                    Row(
                        modifier = Modifier.weight(1f),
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
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "${mode.scoreMultiplier}x SCORE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active) HudTextPrimary else HudTextMuted,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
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
                            badgeText = "${milestoneSummary.unlockedCount}/${milestoneSummary.totalCount}",
                            badgeTag = "scores_milestone_badge",
                            modifier = Modifier.weight(1.22f),
                            onClick = onOpenLeaderboard
                        )
                    }

                    Button(
                        onClick = onPlayNow,
                        modifier = Modifier
                            .widthIn(min = 196.dp, max = 236.dp)
                            .height(48.dp)
                            .testTag("play_now_button"),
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
            }
        }
    }
}

@Composable
private fun DailyBountyStrip(
    bountyState: DailyBountyState,
    reducedMotionEnabled: Boolean,
    onClaim: () -> Unit
) {
    val fmt = NumberFormat.getIntegerInstance(Locale.US)
    val borderAlpha = if (!reducedMotionEnabled && bountyState.isClaimable) {
        val transition = rememberInfiniteTransition(label = "daily_bounty_pulse")
        val animatedAlpha by transition.animateFloat(
            initialValue = 0.55f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100),
                repeatMode = RepeatMode.Reverse
            ),
            label = "daily_bounty_border_alpha"
        )
        animatedAlpha
    } else if (bountyState.isClaimable) {
        0.85f
    } else if (bountyState.isClaimed) {
        0.55f
    } else {
        0.75f
    }

    val borderColor = when {
        bountyState.isClaimable || bountyState.isClaimed -> SupplyEmerald.copy(alpha = borderAlpha)
        else -> CarbonBorder.copy(alpha = borderAlpha)
    }
    val progressColor = if (bountyState.isCompleted) SupplyEmerald else AegisCyan

    Surface(
        modifier = Modifier
            .widthIn(max = 468.dp)
            .testTag("daily_bounty_strip"),
        color = CarbonGlass.copy(alpha = 0.84f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(if (bountyState.isClaimable) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Flame streak pill
            val streakActive = bountyState.displayedStreakDays > 0
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(
                        if (streakActive) SupplyEmerald.copy(alpha = 0.14f)
                        else CarbonSurface.copy(alpha = 0.85f)
                    )
                    .border(
                        1.dp,
                        if (streakActive) SupplyEmerald.copy(alpha = 0.45f) else CarbonBorder,
                        RoundedCornerShape(7.dp)
                    )
                    .padding(horizontal = 7.dp, vertical = 4.dp)
                    .testTag("daily_bounty_streak"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.LocalFireDepartment,
                    contentDescription = null,
                    tint = if (streakActive) SupplyEmerald else HudTextMuted,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = stringResource(
                        R.string.daily_bounty_streak_format,
                        bountyState.displayedStreakDays
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (streakActive) SupplyEmerald else HudTextSecondary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            // Objective + progress bar
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(max = 236.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${stringResource(R.string.daily_bounty_prefix)} ${bountyState.definition.title}",
                        style = MaterialTheme.typography.labelSmall,
                        color = HudTextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    Text(
                        text = "${fmt.format(bountyState.progress)} / ${fmt.format(bountyState.definition.target)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = progressColor,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.testTag("daily_bounty_progress_text")
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(ObsidianBackdrop)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(bountyState.progressFraction)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(progressColor)
                    )
                }
            }

            // One-tap claim button (48dp minimum touch target) or claimed badge
            if (bountyState.isClaimable) {
                Button(
                    onClick = onClaim,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .widthIn(min = 68.dp)
                        .testTag("daily_bounty_claim_button"),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SupplyEmerald,
                        contentColor = ObsidianBackdrop
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.daily_bounty_claim),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            } else if (bountyState.isClaimed) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(SupplyEmerald.copy(alpha = 0.16f))
                        .border(1.dp, SupplyEmerald.copy(alpha = 0.45f), RoundedCornerShape(7.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                        .testTag("daily_bounty_claimed_badge"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = SupplyEmerald,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = stringResource(R.string.daily_bounty_claimed),
                        style = MaterialTheme.typography.labelSmall,
                        color = SupplyEmerald,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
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
    badgeText: String? = null,
    badgeTag: String? = null,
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
        if (badgeText != null) {
            Spacer(modifier = Modifier.width(5.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(AegisCyan.copy(alpha = 0.16f))
                    .border(1.dp, AegisCyan.copy(alpha = 0.45f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
                    .let { base -> if (badgeTag != null) base.testTag(badgeTag) else base }
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = AegisCyan,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun TelemetryChip(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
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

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.MenuBook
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import com.example.ui.theme.WarheadOrange
import java.text.NumberFormat
import java.util.Locale

@Composable
fun TitleOverlay(
    profile: CareerProfile,
    selectedMap: BattleMap,
    selectedDifficulty: DifficultyMode,
    onSelectDifficulty: (DifficultyMode) -> Unit,
    onPlayNow: () -> Unit,
    onOpenMaps: () -> Unit,
    onOpenArmory: () -> Unit,
    onOpenCodex: () -> Unit,
    onOpenLeaderboard: () -> Unit,
    onToggleSfx: () -> Unit,
    onToggleHaptics: () -> Unit
) {
    val mapAccent = Color(selectedMap.accentHex.toInt())
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    0.0f to ObsidianBackdrop.copy(alpha = 0.90f),
                    0.46f to ObsidianBackdrop.copy(alpha = 0.68f),
                    0.70f to Color.Transparent
                )
            )
    ) {
        // Left-aligned asymmetric tactical command column
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 430.dp)
                .fillMaxWidth(0.52f)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center
        ) {
            // Framed cinematic key art banner synced to the selected 3D BattleMap (tap to switch maps!)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(106.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.5.dp, mapAccent.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenMaps)
                    .testTag("title_map_banner")
            ) {
                AsyncHeroArtImage(
                    resId = selectedMap.bannerRes,
                    contentDescription = "${selectedMap.displayName} theater key artwork",
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to ObsidianBackdrop.copy(alpha = 0.22f),
                                0.55f to ObsidianBackdrop.copy(alpha = 0.54f),
                                1.0f to ObsidianBackdrop.copy(alpha = 0.92f)
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(ObsidianBackdrop.copy(alpha = 0.78f))
                        .border(1.dp, mapAccent.copy(alpha = 0.8f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "${selectedMap.displayName.uppercase()} ▸",
                        style = MaterialTheme.typography.labelSmall,
                        color = mapAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(mapAccent)
                        )
                        Text(
                            text = "${selectedMap.sectorCode} • ${selectedMap.biomeLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = mapAccent
                        )
                    }
                    Text(
                        text = "ATOM STRIKE",
                        style = MaterialTheme.typography.displayLarge,
                        color = HudTextPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = HudTextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Compact career telemetry bar
            val fmt = NumberFormat.getIntegerInstance(Locale.US)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CarbonGlass)
                    .border(1.dp, CarbonBorder.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TelemetryMiniStat("BEST SCORE", fmt.format(profile.highestScore), OrdnanceAmber)
                TelemetryMiniStat("MAX WAVE", "${profile.highestWave}", AegisCyan)
                TelemetryMiniStat("KILLS", fmt.format(profile.totalKills), HudTextPrimary)
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Difficulty selector
            Text(
                text = stringResource(R.string.difficulty_label),
                style = MaterialTheme.typography.labelSmall,
                color = HudTextMuted
            )
            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DifficultyMode.entries.forEach { mode ->
                    val active = mode == selectedDifficulty
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) OrdnanceAmber.copy(alpha = 0.22f) else CarbonSurface.copy(alpha = 0.85f))
                            .border(
                                width = if (active) 1.5.dp else 1.dp,
                                color = if (active) OrdnanceAmber else CarbonBorder,
                                shape = RoundedCornerShape(8.dp)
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
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${mode.scoreMultiplier}x",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) HudTextPrimary else HudTextMuted
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Primary Play Now CTA
            Button(
                onClick = onPlayNow,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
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
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.play_now),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Secondary navigation rows: Maps, Armory, Intel Codex, Leaderboard
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenMaps,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("maps_button"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, mapAccent.copy(alpha = 0.75f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CarbonGlass,
                        contentColor = mapAccent
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "MAPS (5)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = onOpenArmory,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("armory_button"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CarbonGlass,
                        contentColor = AegisCyan
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.armory),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenCodex,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("codex_button"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CarbonBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CarbonGlass,
                        contentColor = HudTextPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "INTEL",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = onOpenLeaderboard,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("leaderboard_button"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CarbonBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CarbonGlass,
                        contentColor = HudTextPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Filled.EmojiEvents, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.leaderboard),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        // Top-right quick audio & haptics controls
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(16.dp),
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
        }

        // Subtle bottom-right live 3D caption hint
        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(16.dp),
            color = CarbonGlass.copy(alpha = 0.72f),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, WarheadOrange.copy(alpha = 0.4f))
        ) {
            Text(
                text = "TAP OR DRAG TO AIM • SWITCH HE / CRYO / RAIL WARHEADS • DETONATE FUEL DEPOTS",
                style = MaterialTheme.typography.labelSmall,
                color = HudTextSecondary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun TelemetryMiniStat(label: String, value: String, color: Color) {
    Column {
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

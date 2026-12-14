package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CareerProfile
import com.example.data.DifficultyMode
import com.example.data.HighScoreRecord
import com.example.data.SiloSkin
import com.example.data.UpgradeCatalog
import com.example.data.UpgradeDefinition
import com.example.data.UpgradeId
import com.example.data.UpgradeRarity
import com.example.game.GameHudState
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonGlass
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.ObsidianBackdrop
import com.example.ui.theme.OrdnanceAmber
import com.example.ui.theme.PrototypeGold
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SupplyEmerald
import com.example.ui.theme.WarheadOrange
import java.text.NumberFormat
import java.util.Locale

// =========================================================================
// 1. 3-CARD ROGUELITE UPGRADE DRAFT MODAL
// =========================================================================
@Composable
fun UpgradeDraftOverlay(
    hud: GameHudState,
    onPickUpgrade: (UpgradeDefinition) -> Unit,
    onReroll: () -> Unit,
    onSkip: () -> Unit
) {
    val lowHull = hud.hull / hud.maxHull.coerceAtLeast(1f) < 0.35f
    val shieldBarColor = if (hud.overdriveActive) PrototypeGold else AegisCyan
    val hullBarColor = if (lowHull) SignalCrimson else OrdnanceAmber
    val installedModules = remember(hud.activeUpgrades) {
        UpgradeCatalog.all.mapNotNull { def ->
            val stacks = hud.activeUpgrades[def.id] ?: 0
            if (stacks > 0) def to stacks else null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackdrop.copy(alpha = 0.80f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 880.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "WAVE ${hud.wave} CLEARED • ${stringResource(R.string.upgrade_draft_title)}",
                style = MaterialTheme.typography.headlineMedium,
                color = OrdnanceAmber,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.upgrade_draft_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = HudTextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))

            // Integrated Tactical Telemetry Strip
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("draft_telemetry_strip"),
                color = CarbonSurface.copy(alpha = 0.94f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CarbonBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TacticalStatusBar(
                            label = stringResource(R.string.shield_label),
                            value = hud.shield,
                            maxValue = hud.maxShield,
                            barColor = shieldBarColor,
                            valueColor = shieldBarColor,
                            trackColor = ObsidianBackdrop
                        )
                        TacticalStatusBar(
                            label = stringResource(R.string.hull_label),
                            value = hud.hull,
                            maxValue = hud.maxHull,
                            barColor = hullBarColor,
                            valueColor = if (lowHull) SignalCrimson else HudTextPrimary,
                            trackColor = ObsidianBackdrop
                        )
                    }

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(CarbonBorder)
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.installed_modules_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = HudTextMuted
                        )
                        if (installedModules.isEmpty()) {
                            Text(
                                text = stringResource(R.string.no_modules_installed),
                                style = MaterialTheme.typography.labelSmall,
                                color = HudTextMuted.copy(alpha = 0.85f),
                                modifier = Modifier.testTag("draft_no_modules_label")
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                installedModules.forEach { (def, stacks) ->
                                    val accent = upgradeRarityColor(def.rarity)
                                    Surface(
                                        modifier = Modifier.testTag("installed_module_${def.id.name.lowercase()}"),
                                        color = CarbonElevated,
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, CarbonBorder)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = upgradeIcon(def.id),
                                                contentDescription = null,
                                                tint = accent,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "${upgradeShortLabel(def.id)} x$stacks",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = HudTextPrimary,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                hud.upgradeChoices.forEachIndexed { idx, def ->
                    val currentStack = hud.activeUpgrades[def.id] ?: 0
                    val rarityColor = upgradeRarityColor(def.rarity)
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onPickUpgrade(def) }
                            .testTag("upgrade_card_$idx"),
                        color = CarbonSurface.copy(alpha = 0.96f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.5.dp, rarityColor.copy(alpha = 0.85f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(rarityColor.copy(alpha = 0.18f))
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = def.rarity.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = rarityColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Icon(
                                    imageVector = upgradeIcon(def.id),
                                    contentDescription = null,
                                    tint = rarityColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Text(
                                text = def.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = HudTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            Text(
                                text = def.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = HudTextSecondary,
                                minLines = 2,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CarbonElevated)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = def.statDelta,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SupplyEmerald,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "TIER ${currentStack + 1} / ${def.maxStacks}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = HudTextMuted
                                )
                                Text(
                                    text = "INSTALL →",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = rarityColor,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Centered Bottom Action Bar (Reroll + Skip)
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onReroll,
                    enabled = hud.canRerollDraft,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("draft_reroll_button"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        width = 1.5.dp,
                        color = if (hud.canRerollDraft) OrdnanceAmber else CarbonBorder.copy(alpha = 0.6f)
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CarbonElevated,
                        contentColor = OrdnanceAmber,
                        disabledContainerColor = CarbonSurface.copy(alpha = 0.7f),
                        disabledContentColor = HudTextMuted
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.draft_reroll_format, hud.draftRerollsRemaining),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = onSkip,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("draft_skip_button"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CarbonBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CarbonSurface.copy(alpha = 0.92f),
                        contentColor = HudTextSecondary
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.draft_skip_label),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun upgradeRarityColor(rarity: UpgradeRarity): Color = when (rarity) {
    UpgradeRarity.COMMON -> AegisCyan
    UpgradeRarity.RARE -> OrdnanceAmber
    UpgradeRarity.EPIC -> PrototypeGold
}

private fun upgradeShortLabel(id: UpgradeId): String = when (id) {
    UpgradeId.TWIN_SALVO -> "SALVO"
    UpgradeId.THERMOBARIC_BLAST -> "BLAST"
    UpgradeId.WARHEAD_PAYLOAD -> "PAYLOAD"
    UpgradeId.RAPID_AUTOLOADER -> "RELOAD"
    UpgradeId.CLUSTER_MUNITIONS -> "CLUSTER"
    UpgradeId.CIWS_RAILGUNS -> "CIWS"
    UpgradeId.AEGIS_CAPACITOR -> "AEGIS"
    UpgradeId.REPAIR_NANOBOTS -> "REPAIR"
    UpgradeId.POD_OVERCHARGE -> "PODS"
    UpgradeId.SUPERWEAPON_REACTOR -> "REACTOR"
}

private fun upgradeIcon(id: UpgradeId): ImageVector = when (id) {
    UpgradeId.TWIN_SALVO, UpgradeId.RAPID_AUTOLOADER -> Icons.Filled.RocketLaunch
    UpgradeId.CLUSTER_MUNITIONS, UpgradeId.THERMOBARIC_BLAST, UpgradeId.WARHEAD_PAYLOAD -> Icons.Filled.LocalFireDepartment
    UpgradeId.CIWS_RAILGUNS, UpgradeId.SUPERWEAPON_REACTOR -> Icons.Filled.Bolt
    UpgradeId.AEGIS_CAPACITOR -> Icons.Filled.Shield
    UpgradeId.REPAIR_NANOBOTS -> Icons.Filled.Build
    UpgradeId.POD_OVERCHARGE -> Icons.Filled.AutoAwesome
}

// =========================================================================
// 2. SILO ARMORY DRAWER (LEFT-DOCKED SO RIGHT SHOWS LIVE 3D SKIN PREVIEW)
// =========================================================================
@Composable
fun ArmoryOverlay(
    profile: CareerProfile,
    previewedSkin: SiloSkin,
    onPreviewSkin: (SiloSkin) -> Unit,
    onEquipSkin: (SiloSkin) -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 420.dp)
                .fillMaxWidth(0.50f)
                .padding(14.dp),
            color = CarbonSurface.copy(alpha = 0.94f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.55f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.armory_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = AegisCyan
                        )
                        Text(
                            text = stringResource(R.string.armory_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = HudTextSecondary
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("armory_close_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close), tint = HudTextPrimary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SiloSkin.entries.forEach { skin ->
                        val unlocked = skin.isUnlocked(profile.highestWave, profile.totalBossesDefeated, profile.totalKills)
                        val equipped = profile.selectedSkinName == skin.name
                        val selected = previewedSkin == skin
                        val accent = Color(skin.shieldR, skin.shieldG, skin.shieldB)

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPreviewSkin(skin) }
                                .testTag("skin_item_${skin.name.lowercase()}"),
                            color = if (selected) CarbonElevated else CarbonGlass,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) accent else CarbonBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Dual armor + dome swatch
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(Color(skin.armorR, skin.armorG, skin.armorB))
                                        .border(2.5.dp, accent, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!unlocked) {
                                        Icon(Icons.Filled.Lock, contentDescription = null, tint = HudTextPrimary, modifier = Modifier.size(16.dp))
                                    } else if (equipped) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = skin.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = HudTextPrimary
                                    )
                                    Text(
                                        text = if (unlocked) skin.description else skin.unlockRuleText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (unlocked) HudTextSecondary else OrdnanceAmber,
                                        maxLines = 2
                                    )
                                    if (!unlocked) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        val prog = skin.unlockProgressFraction(
                                            profile.highestWave,
                                            profile.totalBossesDefeated,
                                            profile.totalKills
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(4.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(CarbonSurface)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(prog)
                                                        .height(4.dp)
                                                        .background(OrdnanceAmber)
                                                )
                                            }
                                            Text(
                                                text = skin.unlockProgressLabel(
                                                    profile.highestWave,
                                                    profile.totalBossesDefeated,
                                                    profile.totalKills
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = HudTextMuted
                                            )
                                        }
                                    }
                                }

                                if (unlocked) {
                                    Button(
                                        onClick = { onEquipSkin(skin) },
                                        enabled = !equipped,
                                        modifier = Modifier
                                            .height(40.dp)
                                            .testTag("equip_skin_${skin.name.lowercase()}"),
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = accent,
                                            contentColor = ObsidianBackdrop,
                                            disabledContainerColor = CarbonSurface,
                                            disabledContentColor = SupplyEmerald
                                        )
                                    ) {
                                        Text(
                                            text = if (equipped) stringResource(R.string.equipped) else stringResource(R.string.equip),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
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
}

// =========================================================================
// 3. LOCAL LEADERBOARD MODAL
// =========================================================================
@Composable
fun LeaderboardOverlay(
    scores: List<HighScoreRecord>,
    onClose: () -> Unit
) {
    var filter by remember { mutableStateOf<DifficultyMode?>(null) }
    val filtered = remember(scores, filter) {
        if (filter == null) scores else scores.filter { it.difficultyName == filter!!.name }
    }
    val fmt = NumberFormat.getIntegerInstance(Locale.US)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackdrop.copy(alpha = 0.78f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxHeight(0.92f)
                .widthIn(max = 680.dp)
                .fillMaxWidth(),
            color = CarbonSurface.copy(alpha = 0.96f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, OrdnanceAmber.copy(alpha = 0.6f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = OrdnanceAmber)
                        Text(
                            text = "LOCAL LEADERBOARD",
                            style = MaterialTheme.typography.headlineMedium,
                            color = HudTextPrimary
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("leaderboard_close_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close), tint = HudTextPrimary)
                    }
                }

                // Filter chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChipBox("ALL", filter == null) { filter = null }
                    DifficultyMode.entries.forEach { mode ->
                        FilterChipBox(mode.displayName, filter == mode) { filter = mode }
                    }
                }

                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Filled.EmojiEvents,
                                contentDescription = null,
                                tint = HudTextMuted,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = stringResource(R.string.no_scores_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = HudTextPrimary
                            )
                            Text(
                                text = stringResource(R.string.no_scores_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = HudTextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(filtered, key = { _, item -> item.id }) { index, record ->
                            val rankColor = when (index) {
                                0 -> PrototypeGold
                                1 -> AegisCyan
                                2 -> OrdnanceAmber
                                else -> HudTextMuted
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CarbonElevated.copy(alpha = 0.85f))
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "#${index + 1}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = rankColor,
                                        modifier = Modifier.width(34.dp)
                                    )
                                    Column {
                                        Text(
                                            text = fmt.format(record.score),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = HudTextPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Wave ${record.waveReached} • ${record.kills} Kills • ${record.bossesDefeated} Bosses",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = HudTextSecondary
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(CarbonSurface)
                                        .border(1.dp, CarbonBorder, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = record.difficultyName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OrdnanceAmber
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

@Composable
private fun FilterChipBox(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) OrdnanceAmber.copy(alpha = 0.22f) else CarbonElevated)
            .border(1.dp, if (selected) OrdnanceAmber else CarbonBorder, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) OrdnanceAmber else HudTextSecondary,
            fontWeight = FontWeight.Bold
        )
    }
}

// =========================================================================
// 4. PAUSE OVERLAY
// =========================================================================
@Composable
fun PauseOverlay(
    sfxEnabled: Boolean,
    hapticsEnabled: Boolean,
    onToggleSfx: () -> Unit,
    onToggleHaptics: () -> Unit,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onReturnMenu: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackdrop.copy(alpha = 0.74f))
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth(0.85f),
            color = CarbonSurface.copy(alpha = 0.96f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, CarbonBorder)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.pause_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = OrdnanceAmber
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.sfx_label), style = MaterialTheme.typography.bodyLarge, color = HudTextPrimary)
                    Switch(checked = sfxEnabled, onCheckedChange = { onToggleSfx() })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.haptics_label), style = MaterialTheme.typography.bodyLarge, color = HudTextPrimary)
                    Switch(checked = hapticsEnabled, onCheckedChange = { onToggleHaptics() })
                }

                Button(
                    onClick = onResume,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("resume_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = OrdnanceAmber, contentColor = ObsidianBackdrop)
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.resume), style = MaterialTheme.typography.labelLarge)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRestart,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pause_restart_button")
                    ) {
                        Text(stringResource(R.string.restart), style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onReturnMenu,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pause_menu_button")
                    ) {
                        Text("MENU", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

// =========================================================================
// 5. MISSION DEBRIEF (GAME OVER) OVERLAY
// =========================================================================
@Composable
fun GameOverOverlay(
    hud: GameHudState,
    onRestart: () -> Unit,
    onReturnMenu: () -> Unit
) {
    val fmt = NumberFormat.getIntegerInstance(Locale.US)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackdrop.copy(alpha = 0.80f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(),
            color = CarbonSurface.copy(alpha = 0.96f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.5.dp, SignalCrimson.copy(alpha = 0.85f))
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Cinematic Mission Debrief key-art banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp)
                ) {
                    AsyncHeroArtImage(
                        resId = hud.selectedMap.bannerRes,
                        contentDescription = "${hud.selectedMap.displayName} debrief artwork",
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to ObsidianBackdrop.copy(alpha = 0.30f),
                                    0.65f to ObsidianBackdrop.copy(alpha = 0.72f),
                                    1.0f to CarbonSurface
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.mission_failed),
                            style = MaterialTheme.typography.headlineMedium,
                            color = SignalCrimson
                        )
                        if (hud.isNewHighScore) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(PrototypeGold.copy(alpha = 0.26f))
                                    .border(1.dp, PrototypeGold, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.new_high_score),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PrototypeGold,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CarbonElevated)
                        .padding(vertical = 12.dp, horizontal = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    DebriefMetric("FINAL SCORE", fmt.format(hud.score), OrdnanceAmber)
                    DebriefMetric("WAVE", "${hud.wave}", AegisCyan)
                    DebriefMetric("KILLS", "${hud.kills}", HudTextPrimary)
                    DebriefMetric("BOSSES", "${hud.bossesDefeated}", WarheadOrange)
                }

                if (hud.newlyUnlockedSkins.isNotEmpty()) {
                    Surface(
                        color = SupplyEmerald.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, SupplyEmerald)
                    ) {
                        Text(
                            text = "SKIN UNLOCKED: ${hud.newlyUnlockedSkins.joinToString { it.displayName }}",
                            style = MaterialTheme.typography.labelMedium,
                            color = SupplyEmerald,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = onRestart,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("gameover_redeploy_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = OrdnanceAmber, contentColor = ObsidianBackdrop)
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.restart), style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onReturnMenu,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("gameover_menu_button")
                    ) {
                        Text(stringResource(R.string.return_command), style = MaterialTheme.typography.labelLarge)
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun DebriefMetric(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = HudTextMuted)
        Text(value, style = MaterialTheme.typography.headlineMedium, color = color)
    }
}

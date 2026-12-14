package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.filled.Upgrade
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.DefenseShip
import com.example.data.DifficultyMode
import com.example.data.HangarUpgrade
import com.example.data.HighScoreRecord
import com.example.data.SiloSkin
import com.example.data.UpgradeCatalog
import com.example.data.UpgradeDefinition
import com.example.data.UpgradeId
import com.example.data.UpgradeRarity
import com.example.game.DefeatSource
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
// 2. HANGAR DRAWER (LEFT-DOCKED SO RIGHT SHOWS LIVE 3D SHIP PREVIEW)
// =========================================================================
enum class HangarTab {
    SHIPS,
    UPGRADES
}

@Composable
fun HangarOverlay(
    profile: CareerProfile,
    previewedShip: DefenseShip,
    previewedSkin: SiloSkin,
    initialTab: HangarTab = HangarTab.SHIPS,
    onPreviewShip: (DefenseShip) -> Unit,
    onUnlockShip: (DefenseShip) -> Unit,
    onEquipShip: (DefenseShip) -> Unit,
    onDeployShip: (DefenseShip) -> Unit,
    onPurchaseUpgrade: (HangarUpgrade) -> Unit,
    onPreviewSkin: (SiloSkin) -> Unit,
    onEquipSkin: (SiloSkin) -> Unit,
    onClose: () -> Unit
) {
    val fmt = remember { NumberFormat.getIntegerInstance(Locale.US) }
    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    val unlockedShips = remember(profile.unlockedShipNames) { profile.unlockedShips() }
    val equippedShip = remember(profile.selectedShipName, profile.unlockedShipNames) { profile.selectedShip() }
    val upgradeRanks = remember(
        profile.hullUpgradeRank,
        profile.shieldUpgradeRank,
        profile.fireRateUpgradeRank,
        profile.turretUpgradeRank,
        profile.warheadUpgradeRank,
        profile.reactorUpgradeRank
    ) { profile.hangarUpgradesSnapshot() }
    val previewedSkinUnlocked = previewedSkin.isUnlocked(
        profile.highestWave,
        profile.totalBossesDefeated,
        profile.totalKills
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        val drawerWidth = (maxWidth * 0.48f)
            .coerceIn(340.dp, 420.dp)
            .coerceAtMost(maxWidth)
        Surface(
            modifier = Modifier
                .fillMaxHeight()
                .width(drawerWidth)
                .padding(10.dp)
                .testTag("hangar_drawer"),
            color = CarbonSurface.copy(alpha = 0.92f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.72f))
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                // 1. Header Row: HANGAR title + Alloy balance pill + 48dp Close button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.armory_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = AegisCyan,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.armory_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = HudTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            modifier = Modifier.testTag("hangar_alloy_balance"),
                            color = OrdnanceAmber.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, OrdnanceAmber.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = "${fmt.format(profile.alloyBalance)} ALLOY",
                                style = MaterialTheme.typography.labelMedium,
                                color = OrdnanceAmber,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                maxLines = 1
                            )
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("hangar_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.close),
                                tint = HudTextPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // 2. Two-Tab Segmented Bar (SHIPS / UPGRADES) with 48dp touch targets
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HangarTabButton(
                        label = stringResource(R.string.hangar_tab_ships),
                        icon = Icons.Filled.RocketLaunch,
                        selected = activeTab == HangarTab.SHIPS,
                        tag = "hangar_tab_ships",
                        onClick = { activeTab = HangarTab.SHIPS }
                    )
                    HangarTabButton(
                        label = stringResource(R.string.hangar_tab_upgrades),
                        icon = Icons.Filled.Upgrade,
                        selected = activeTab == HangarTab.UPGRADES,
                        tag = "hangar_tab_upgrades",
                        onClick = { activeTab = HangarTab.UPGRADES }
                    )
                }
                HorizontalDivider(color = CarbonBorder.copy(alpha = 0.65f))

                // 3. Scrollable Tab Content
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (activeTab) {
                        HangarTab.SHIPS -> {
                            DefenseShip.entries.forEach { ship ->
                                val isUnlocked = ship in unlockedShips
                                val isEquipped = ship == equippedShip
                                val isSelected = ship == previewedShip
                                HangarShipCard(
                                    ship = ship,
                                    equippedShip = equippedShip,
                                    upgradeRanks = upgradeRanks,
                                    alloyBalance = profile.alloyBalance,
                                    isUnlocked = isUnlocked,
                                    isEquipped = isEquipped,
                                    isSelected = isSelected,
                                    fmt = fmt,
                                    onSelect = { onPreviewShip(ship) },
                                    onUnlock = { onUnlockShip(ship) },
                                    onEquip = { onEquipShip(ship) },
                                    onDeploy = { onDeployShip(ship) }
                                )
                            }
                        }

                        HangarTab.UPGRADES -> {
                            HangarUpgrade.entries.forEach { upgrade ->
                                val rank = profile.upgradeRank(upgrade)
                                HangarUpgradeNodeCard(
                                    upgrade = upgrade,
                                    currentRank = rank,
                                    alloyBalance = profile.alloyBalance,
                                    fmt = fmt,
                                    onPurchase = { onPurchaseUpgrade(upgrade) }
                                )
                            }
                        }
                    }
                }

                // 4. Bottom Row: Paint Finish Swatches (Cosmetic-only, independent of ship stats)
                HorizontalDivider(color = CarbonBorder.copy(alpha = 0.65f))
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.paint_finish_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = HudTextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SiloSkin.entries.forEach { skin ->
                            val unlocked = skin.isUnlocked(
                                profile.highestWave,
                                profile.totalBossesDefeated,
                                profile.totalKills
                            )
                            val isActive = previewedSkin == skin
                            val swatchColor = Color(skin.armorR, skin.armorG, skin.armorB)
                            val ringColor = if (isActive) AegisCyan else CarbonBorder
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        if (unlocked) onEquipSkin(skin) else onPreviewSkin(skin)
                                    }
                                    .testTag("paint_swatch_${skin.name.lowercase()}")
                                    .semantics {
                                        contentDescription = "${skin.displayName} paint finish"
                                        stateDescription = when {
                                            !unlocked -> "Locked"
                                            profile.selectedSkinName == skin.name -> "Equipped"
                                            else -> "Unlocked"
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(swatchColor)
                                        .border(
                                            width = if (isActive) 2.5.dp else 1.5.dp,
                                            color = ringColor,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!unlocked) {
                                        Icon(
                                            imageVector = Icons.Filled.Lock,
                                            contentDescription = null,
                                            tint = HudTextPrimary,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (!previewedSkinUnlocked) {
                    Text(
                        text = "${previewedSkin.displayName} · ${previewedSkin.unlockRuleText}",
                        style = MaterialTheme.typography.labelSmall,
                        color = OrdnanceAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("paint_locked_hint")
                    )
                }
            }
        }
    }
}

@Composable
private fun HangarTabButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    val contentColor = if (selected) AegisCyan else HudTextSecondary
    Column(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .testTag(tag),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
        Box(
            modifier = Modifier
                .width(72.dp)
                .height(2.dp)
                .background(if (selected) AegisCyan else Color.Transparent)
        )
    }
}

@Composable
private fun HangarShipCard(
    ship: DefenseShip,
    equippedShip: DefenseShip,
    upgradeRanks: com.example.data.HangarUpgradeRanks,
    alloyBalance: Int,
    isUnlocked: Boolean,
    isEquipped: Boolean,
    isSelected: Boolean,
    fmt: NumberFormat,
    onSelect: () -> Unit,
    onUnlock: () -> Unit,
    onEquip: () -> Unit,
    onDeploy: () -> Unit
) {
    val borderColor = if (isSelected) AegisCyan else CarbonBorder.copy(alpha = 0.7f)
    val bgColor = if (isSelected) CarbonElevated.copy(alpha = 0.96f) else CarbonGlass.copy(alpha = 0.82f)
    val shipIcon = when {
        !isUnlocked -> Icons.Filled.Lock
        ship == DefenseShip.VANGUARD_SILO -> Icons.Filled.Shield
        else -> Icons.Filled.RocketLaunch
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .testTag("ship_card_${ship.name.lowercase()}"),
        color = bgColor,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor)
    ) {
        if (!isSelected) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(CarbonSurface)
                            .border(1.dp, CarbonBorder, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = shipIcon,
                            contentDescription = null,
                            tint = if (isUnlocked) HudTextSecondary else OrdnanceAmber,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ship.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = HudTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = ship.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = HudTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                when {
                    isEquipped -> {
                        Surface(
                            color = SupplyEmerald.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, SupplyEmerald.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = stringResource(R.string.equipped),
                                style = MaterialTheme.typography.labelSmall,
                                color = SupplyEmerald,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    isUnlocked -> {
                        Surface(
                            color = AegisCyan.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "UNLOCKED",
                                style = MaterialTheme.typography.labelSmall,
                                color = AegisCyan,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    else -> {
                        Text(
                            text = "${fmt.format(ship.alloyCost)} ALLOY",
                            style = MaterialTheme.typography.labelMedium,
                            color = OrdnanceAmber,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        } else {
            // Expanded Detail Card with 4 Stat Comparison Bars + Primary CTA
            val hullMult = 1f + upgradeRanks.hullBonus()
            val shieldMult = 1f + upgradeRanks.shieldBonus()
            val fireRateMult = 1f + upgradeRanks.fireRateBonus()
            val turretMult = 1f + upgradeRanks.turretBonus()

            val shipHull = (100f * ship.hullMultiplier * hullMult).toInt()
            val baseHull = (100f * equippedShip.hullMultiplier * hullMult).toInt()

            val shipShield = (100f * ship.shieldMultiplier * shieldMult).toInt()
            val baseShield = (100f * equippedShip.shieldMultiplier * shieldMult).toInt()

            val shipFireRate = (1f / 0.44f) * ship.fireRateMultiplier * fireRateMult
            val baseFireRate = (1f / 0.44f) * equippedShip.fireRateMultiplier * fireRateMult

            val shipTurretDps = (2f * (14f / 0.55f) * ship.turretDpsMultiplier * turretMult).toInt()
            val baseTurretDps = (2f * (14f / 0.55f) * equippedShip.turretDpsMultiplier * turretMult).toInt()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(AegisCyan.copy(alpha = 0.14f))
                                .border(1.dp, AegisCyan, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (ship == DefenseShip.VANGUARD_SILO) Icons.Filled.Shield else Icons.Filled.RocketLaunch,
                                contentDescription = null,
                                tint = AegisCyan,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ship.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = HudTextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = ship.signaturePerkSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = AegisCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (isEquipped) {
                        Surface(
                            color = SupplyEmerald.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, SupplyEmerald.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = stringResource(R.string.equipped),
                                style = MaterialTheme.typography.labelSmall,
                                color = SupplyEmerald,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                // 4 Compact Horizontal Stat Comparison Bars
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShipStatComparisonBar(
                        label = "Hull",
                        valueLabel = fmt.format(shipHull),
                        deltaLabel = formatIntDelta(shipHull - baseHull),
                        baseFraction = (baseHull / 260f).coerceIn(0f, 1f),
                        targetFraction = (shipHull / 260f).coerceIn(0f, 1f),
                        isPositive = shipHull >= baseHull
                    )
                    ShipStatComparisonBar(
                        label = "Shield",
                        valueLabel = fmt.format(shipShield),
                        deltaLabel = formatIntDelta(shipShield - baseShield),
                        baseFraction = (baseShield / 245f).coerceIn(0f, 1f),
                        targetFraction = (shipShield / 245f).coerceIn(0f, 1f),
                        isPositive = shipShield >= baseShield
                    )
                    ShipStatComparisonBar(
                        label = "Fire Rate",
                        valueLabel = String.format(Locale.US, "%.1f/s", shipFireRate),
                        deltaLabel = formatPercentDelta(shipFireRate, baseFireRate),
                        baseFraction = (baseFireRate / 3.8f).coerceIn(0f, 1f),
                        targetFraction = (shipFireRate / 3.8f).coerceIn(0f, 1f),
                        isPositive = shipFireRate >= baseFireRate
                    )
                    ShipStatComparisonBar(
                        label = "Turret DPS",
                        valueLabel = fmt.format(shipTurretDps),
                        deltaLabel = formatIntDelta(shipTurretDps - baseTurretDps),
                        baseFraction = (baseTurretDps / 130f).coerceIn(0f, 1f),
                        targetFraction = (shipTurretDps / 130f).coerceIn(0f, 1f),
                        isPositive = shipTurretDps >= baseTurretDps
                    )
                }

                // Full-width 48dp Primary Action CTA
                when {
                    !isUnlocked -> {
                        val canAfford = alloyBalance >= ship.alloyCost
                        Button(
                            onClick = onUnlock,
                            enabled = canAfford,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("ship_unlock_${ship.name.lowercase()}"),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = OrdnanceAmber,
                                contentColor = ObsidianBackdrop,
                                disabledContainerColor = CarbonSurface,
                                disabledContentColor = HudTextMuted
                            )
                        ) {
                            Text(
                                text = "UNLOCK · ${fmt.format(ship.alloyCost)} ALLOY",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    !isEquipped -> {
                        Button(
                            onClick = onEquip,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("ship_equip_${ship.name.lowercase()}"),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AegisCyan,
                                contentColor = ObsidianBackdrop
                            )
                        ) {
                            Text(
                                text = stringResource(R.string.equip_ship),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    else -> {
                        Button(
                            onClick = onDeploy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("ship_deploy_${ship.name.lowercase()}"),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SupplyEmerald,
                                contentColor = ObsidianBackdrop
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.deploy_ship),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShipStatComparisonBar(
    label: String,
    valueLabel: String,
    deltaLabel: String?,
    baseFraction: Float,
    targetFraction: Float,
    isPositive: Boolean
) {
    val sharedFraction = minOf(baseFraction, targetFraction).coerceIn(0f, 1f)
    val deltaFraction = kotlin.math.abs(targetFraction - baseFraction).coerceIn(0f, 1f - sharedFraction)
    val deltaColor = if (isPositive) SupplyEmerald else SignalCrimson

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = HudTextSecondary
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = HudTextPrimary,
                    fontWeight = FontWeight.Bold
                )
                if (deltaLabel != null) {
                    Text(
                        text = deltaLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = deltaColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(CarbonBorder.copy(alpha = 0.55f))
        ) {
            if (sharedFraction > 0.001f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(sharedFraction)
                        .background(AegisCyan)
                )
            }
            if (deltaFraction > 0.001f) {
                val remaining = (1f - sharedFraction).coerceAtLeast(0.001f)
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth((deltaFraction / remaining).coerceIn(0f, 1f))
                        .background(deltaColor)
                )
            }
        }
    }
}

private fun formatIntDelta(delta: Int): String? = when {
    delta > 0 -> "+$delta"
    delta < 0 -> "$delta"
    else -> null
}

private fun formatPercentDelta(target: Float, base: Float): String? {
    if (base <= 0.0001f) return null
    val pct = kotlin.math.round(((target - base) / base) * 100f).toInt()
    return when {
        pct > 0 -> "+$pct%"
        pct < 0 -> "$pct%"
        else -> null
    }
}

@Composable
private fun HangarUpgradeNodeCard(
    upgrade: HangarUpgrade,
    currentRank: Int,
    alloyBalance: Int,
    fmt: NumberFormat,
    onPurchase: () -> Unit
) {
    val nextCost = upgrade.costForNextRank(currentRank)
    val isMaxed = nextCost == null
    val canAfford = nextCost != null && alloyBalance >= nextCost
    val nodeIcon = when (upgrade) {
        HangarUpgrade.REINFORCED_HULL -> Icons.Filled.Build
        HangarUpgrade.AEGIS_CAPACITOR -> Icons.Filled.Shield
        HangarUpgrade.AUTOLOADER_SERVOS -> Icons.Filled.RocketLaunch
        HangarUpgrade.TURRET_SERVOS -> Icons.Filled.Bolt
        HangarUpgrade.WARHEAD_ALLOY -> Icons.Filled.LocalFireDepartment
        HangarUpgrade.REACTOR_CORE -> Icons.Filled.AutoAwesome
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("upgrade_node_${upgrade.name.lowercase()}"),
        color = CarbonGlass.copy(alpha = 0.86f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isMaxed) SupplyEmerald.copy(alpha = 0.55f) else CarbonBorder.copy(alpha = 0.75f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(CarbonElevated)
                    .border(1.dp, if (isMaxed) SupplyEmerald else AegisCyan.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = nodeIcon,
                    contentDescription = null,
                    tint = if (isMaxed) SupplyEmerald else AegisCyan,
                    modifier = Modifier.size(18.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = upgrade.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = HudTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = upgrade.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = HudTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    repeat(upgrade.maxRank) { pip ->
                        Box(
                            modifier = Modifier
                                .width(14.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(
                                    if (pip < currentRank) SupplyEmerald else CarbonBorder.copy(alpha = 0.65f)
                                )
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "$currentRank/${upgrade.maxRank}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isMaxed) SupplyEmerald else HudTextMuted,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            OutlinedButton(
                onClick = onPurchase,
                enabled = canAfford,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("buy_upgrade_${upgrade.name.lowercase()}"),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = when {
                        isMaxed -> SupplyEmerald.copy(alpha = 0.6f)
                        canAfford -> AegisCyan
                        else -> CarbonBorder
                    }
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = when {
                        isMaxed -> SupplyEmerald.copy(alpha = 0.14f)
                        canAfford -> AegisCyan.copy(alpha = 0.14f)
                        else -> CarbonSurface.copy(alpha = 0.7f)
                    },
                    contentColor = if (isMaxed) SupplyEmerald else AegisCyan,
                    disabledContainerColor = if (isMaxed) SupplyEmerald.copy(alpha = 0.14f) else CarbonSurface.copy(alpha = 0.6f),
                    disabledContentColor = if (isMaxed) SupplyEmerald else HudTextMuted
                )
            ) {
                Text(
                    text = if (isMaxed) stringResource(R.string.maxed_label) else "${fmt.format(nextCost)} ALLOY",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

internal fun filterLeaderboardScores(
    scores: List<HighScoreRecord>,
    difficulty: DifficultyMode?,
    map: BattleMap?
): List<HighScoreRecord> = scores.filter { record ->
    (difficulty == null || record.difficultyName == difficulty.name) &&
        (map == null || record.mapName == map.name)
}

internal fun resolveMapBadgeLabel(mapName: String): String =
    BattleMap.entries.firstOrNull { it.name == mapName }?.displayName ?: "Legacy"

// =========================================================================
// 3. LOCAL LEADERBOARD MODAL
// =========================================================================
@Composable
fun LeaderboardOverlay(
    scores: List<HighScoreRecord>,
    onClose: () -> Unit
) {
    var difficultyFilter by remember { mutableStateOf<DifficultyMode?>(null) }
    var mapFilter by remember { mutableStateOf<BattleMap?>(null) }
    val filtered = remember(scores, difficultyFilter, mapFilter) {
        filterLeaderboardScores(scores, difficultyFilter, mapFilter)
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

                // Difficulty filter chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 8.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChipBox("ALL", difficultyFilter == null) { difficultyFilter = null }
                    DifficultyMode.entries.forEach { mode ->
                        FilterChipBox(mode.displayName, difficultyFilter == mode) { difficultyFilter = mode }
                    }
                }

                // Theater filter chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 10.dp)
                        .testTag("leaderboard_map_filters"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChipBox(
                        label = "ALL MAPS",
                        selected = mapFilter == null,
                        accentColor = AegisCyan
                    ) { mapFilter = null }
                    BattleMap.entries.forEach { map ->
                        FilterChipBox(
                            label = map.displayName,
                            selected = mapFilter == map,
                            accentColor = AegisCyan
                        ) { mapFilter = map }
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
                            val mapBadgeLabel = resolveMapBadgeLabel(record.mapName)
                            val isLegacyMap = BattleMap.entries.none { it.name == record.mapName }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CarbonElevated.copy(alpha = 0.85f))
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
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
                                            color = HudTextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(
                                                if (isLegacyMap) CarbonSurface else AegisCyan.copy(alpha = 0.14f)
                                            )
                                            .border(
                                                1.dp,
                                                if (isLegacyMap) CarbonBorder else AegisCyan.copy(alpha = 0.55f),
                                                RoundedCornerShape(6.dp)
                                            )
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = mapBadgeLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isLegacyMap) HudTextSecondary else AegisCyan,
                                            maxLines = 1
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(OrdnanceAmber.copy(alpha = 0.14f))
                                            .border(1.dp, OrdnanceAmber.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = record.difficultyName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = OrdnanceAmber,
                                            maxLines = 1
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

@Composable
private fun FilterChipBox(
    label: String,
    selected: Boolean,
    accentColor: Color = OrdnanceAmber,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accentColor.copy(alpha = 0.22f) else CarbonElevated)
            .border(1.dp, if (selected) accentColor else CarbonBorder, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) accentColor else HudTextSecondary,
            fontWeight = FontWeight.Bold,
            maxLines = 1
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
    reducedMotionEnabled: Boolean = LocalReducedMotion.current,
    systemReducedMotion: Boolean = false,
    onToggleSfx: () -> Unit,
    onToggleHaptics: () -> Unit,
    onToggleReducedMotion: () -> Unit = {},
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onReturnMenu: () -> Unit
) {
    val switchColors = SwitchDefaults.colors(
        checkedThumbColor = HudTextPrimary,
        checkedTrackColor = AegisCyan,
        checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = HudTextSecondary,
        uncheckedTrackColor = CarbonElevated,
        uncheckedBorderColor = CarbonBorder,
        disabledCheckedThumbColor = HudTextPrimary,
        disabledCheckedTrackColor = AegisCyan.copy(alpha = 0.7f),
        disabledCheckedBorderColor = Color.Transparent
    )
    val stateOn = stringResource(R.string.state_on)
    val stateOff = stringResource(R.string.state_off)
    val sfxLabel = stringResource(R.string.sfx_label)
    val hapticsLabel = stringResource(R.string.haptics_label)
    val reducedMotionLabel = stringResource(R.string.reduced_motion_label)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackdrop.copy(alpha = 0.76f))
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth(0.88f),
            color = CarbonSurface.copy(alpha = 0.96f),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, CarbonBorder)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.pause_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = OrdnanceAmber,
                    fontWeight = FontWeight.Bold
                )

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = sfxLabel,
                            style = MaterialTheme.typography.bodyLarge,
                            color = HudTextPrimary
                        )
                        Switch(
                            checked = sfxEnabled,
                            onCheckedChange = { onToggleSfx() },
                            colors = switchColors,
                            modifier = Modifier
                                .testTag("pause_sfx_switch")
                                .semantics {
                                    contentDescription = sfxLabel
                                    stateDescription = if (sfxEnabled) stateOn else stateOff
                                }
                        )
                    }

                    HorizontalDivider(color = CarbonBorder.copy(alpha = 0.6f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = hapticsLabel,
                            style = MaterialTheme.typography.bodyLarge,
                            color = HudTextPrimary
                        )
                        Switch(
                            checked = hapticsEnabled,
                            onCheckedChange = { onToggleHaptics() },
                            colors = switchColors,
                            modifier = Modifier
                                .testTag("pause_haptics_switch")
                                .semantics {
                                    contentDescription = hapticsLabel
                                    stateDescription = if (hapticsEnabled) stateOn else stateOff
                                }
                        )
                    }

                    HorizontalDivider(color = CarbonBorder.copy(alpha = 0.6f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(top = 6.dp, bottom = 2.dp)
                            .testTag("pause_reduced_motion_row"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = reducedMotionLabel,
                                style = MaterialTheme.typography.bodyLarge,
                                color = HudTextPrimary
                            )
                            Text(
                                text = stringResource(
                                    if (systemReducedMotion) {
                                        R.string.reduced_motion_system_active
                                    } else {
                                        R.string.reduced_motion_subtitle
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = HudTextMuted
                            )
                        }
                        Switch(
                            checked = reducedMotionEnabled,
                            onCheckedChange = { onToggleReducedMotion() },
                            enabled = !systemReducedMotion,
                            colors = switchColors,
                            modifier = Modifier
                                .testTag("pause_reduced_motion_switch")
                                .semantics {
                                    contentDescription = reducedMotionLabel
                                    stateDescription = if (reducedMotionEnabled) stateOn else stateOff
                                }
                        )
                    }
                }

                Button(
                    onClick = onResume,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("resume_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = OrdnanceAmber,
                        contentColor = ObsidianBackdrop
                    )
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.resume),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onRestart,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pause_restart_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CarbonBorder),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.restart),
                            style = MaterialTheme.typography.labelMedium,
                            color = HudTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onReturnMenu,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pause_menu_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CarbonBorder),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.return_command),
                            style = MaterialTheme.typography.labelMedium,
                            color = HudTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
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
    profile: CareerProfile,
    onEquipSkin: (SiloSkin) -> Unit,
    onRestart: () -> Unit,
    onOpenArmory: () -> Unit,
    onReturnMenu: () -> Unit
) {
    val fmt = remember { NumberFormat.getIntegerInstance(Locale.US) }
    val installedUpgrades = remember(hud.activeUpgrades) {
        UpgradeCatalog.all.mapNotNull { def ->
            val stacks = hud.activeUpgrades[def.id] ?: 0
            if (stacks > 0) def to stacks else null
        }
    }
    val lockedSkins = remember(
        profile.highestWave,
        profile.totalBossesDefeated,
        profile.totalKills,
        hud.newlyUnlockedSkins
    ) {
        SiloSkin.entries.filter { skin ->
            !skin.isUnlocked(profile.highestWave, profile.totalBossesDefeated, profile.totalKills) &&
                skin !in hud.newlyUnlockedSkins
        }
    }
    val totalScoreMultiplier = hud.selectedMap.scoreMultiplier * hud.difficulty.scoreMultiplier
    val subtitle = "${hud.selectedMap.displayName} · ${hud.difficulty.displayName} · ${formatScoreMultiplier(totalScoreMultiplier)}x Score"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackdrop.copy(alpha = 0.82f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 960.dp)
                .fillMaxWidth()
                .fillMaxHeight(0.96f),
            color = CarbonSurface.copy(alpha = 0.97f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.5.dp, SignalCrimson.copy(alpha = 0.85f))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Cinematic Map Banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(66.dp)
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
                                    0.0f to ObsidianBackdrop.copy(alpha = 0.25f),
                                    0.65f to CarbonSurface.copy(alpha = 0.78f),
                                    1.0f to CarbonSurface
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    0.0f to CarbonSurface.copy(alpha = 0.88f),
                                    0.55f to CarbonSurface.copy(alpha = 0.35f),
                                    1.0f to Color.Transparent
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Row(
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
                                        .background(PrototypeGold.copy(alpha = 0.22f))
                                        .border(1.dp, PrototypeGold, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.new_high_score),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PrototypeGold,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (hud.lastRunAlloyEarned > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(OrdnanceAmber.copy(alpha = 0.22f))
                                        .border(1.dp, OrdnanceAmber, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                        .testTag("debrief_alloy_earned")
                                ) {
                                    Text(
                                        text = "+${fmt.format(hud.lastRunAlloyEarned)} ALLOY",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OrdnanceAmber,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = HudTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(CarbonBorder.copy(alpha = 0.75f))
                )

                // Split-Pane Debrief Body
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // LEFT PANE: 5 Run Metrics + Defeat Cause Card
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // 5-Counter Horizontal Stats Strip
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = CarbonElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CarbonBorder)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                DebriefMetric(
                                    label = "FINAL SCORE",
                                    value = fmt.format(hud.score),
                                    color = OrdnanceAmber,
                                    modifier = Modifier.weight(1.25f)
                                )
                                DebriefMetricDivider()
                                DebriefMetric(
                                    label = "WAVE",
                                    value = "${hud.wave}",
                                    color = AegisCyan,
                                    modifier = Modifier.weight(0.85f)
                                )
                                DebriefMetricDivider()
                                DebriefMetric(
                                    label = "KILLS",
                                    value = "${hud.kills}",
                                    color = HudTextPrimary,
                                    modifier = Modifier.weight(0.9f)
                                )
                                DebriefMetricDivider()
                                DebriefMetric(
                                    label = "BOSSES",
                                    value = "${hud.bossesDefeated}",
                                    color = WarheadOrange,
                                    modifier = Modifier.weight(0.9f)
                                )
                                DebriefMetricDivider()
                                DebriefMetric(
                                    label = "PEAK COMBO",
                                    value = "x${hud.peakCombo}",
                                    color = PrototypeGold,
                                    modifier = Modifier.weight(1.1f)
                                )
                            }
                        }

                        // Defeat Cause & Tactical Tip Card
                        DefeatCauseCard(
                            defeatSource = hud.defeatSource,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }

                    // RIGHT PANE: Installed Build + Skin Milestones
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        // Installed Build Section
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "INSTALLED BUILD",
                                style = MaterialTheme.typography.labelSmall,
                                color = HudTextMuted,
                                fontWeight = FontWeight.Bold
                            )
                            if (installedUpgrades.isEmpty()) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("debrief_empty_upgrades"),
                                    color = CarbonElevated,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, CarbonBorder)
                                ) {
                                    Text(
                                        text = "No ordnance modules installed yet",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = HudTextSecondary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    installedUpgrades.chunked(2).forEach { pair ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            pair.forEach { (def, stacks) ->
                                                DebriefUpgradeChip(
                                                    definition = def,
                                                    stacks = stacks,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            if (pair.size == 1) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Skin Milestones Section
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                text = "SKIN MILESTONES",
                                style = MaterialTheme.typography.labelSmall,
                                color = HudTextMuted,
                                fontWeight = FontWeight.Bold
                            )

                            hud.newlyUnlockedSkins.forEach { skin ->
                                val isEquipped = profile.selectedSkinName == skin.name
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("debrief_unlocked_skin_${skin.name.lowercase()}"),
                                    color = SupplyEmerald.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, SupplyEmerald.copy(alpha = 0.70f))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 11.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "SKIN UNLOCKED",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SupplyEmerald,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = skin.displayName,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = HudTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Button(
                                            onClick = { onEquipSkin(skin) },
                                            enabled = !isEquipped,
                                            modifier = Modifier
                                                .height(32.dp)
                                                .testTag("debrief_equip_skin_${skin.name.lowercase()}"),
                                            shape = RoundedCornerShape(6.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = SupplyEmerald,
                                                contentColor = ObsidianBackdrop,
                                                disabledContainerColor = CarbonSurface,
                                                disabledContentColor = SupplyEmerald
                                            )
                                        ) {
                                            Text(
                                                text = if (isEquipped) stringResource(R.string.equipped) else "EQUIP NOW",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }

                            lockedSkins.forEach { skin ->
                                val progress = skin.unlockProgressFraction(
                                    profile.highestWave,
                                    profile.totalBossesDefeated,
                                    profile.totalKills
                                )
                                val progressLabel = skin.unlockProgressLabel(
                                    profile.highestWave,
                                    profile.totalBossesDefeated,
                                    profile.totalKills
                                )
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("debrief_locked_skin_${skin.name.lowercase()}"),
                                    color = CarbonElevated,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, CarbonBorder)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 11.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = skin.displayName,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = HudTextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = skin.unlockRuleText,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = HudTextMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = progressLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = OrdnanceAmber,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(5.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(CarbonSurface)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(progress)
                                                    .height(5.dp)
                                                    .clip(RoundedCornerShape(3.dp))
                                                    .background(OrdnanceAmber)
                                            )
                                        }
                                    }
                                }
                            }

                            if (hud.newlyUnlockedSkins.isEmpty() && lockedSkins.isEmpty()) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = CarbonElevated,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, SupplyEmerald.copy(alpha = 0.45f))
                                ) {
                                    Text(
                                        text = "All Silo armor finishes unlocked",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = SupplyEmerald,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Action Footer
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(CarbonBorder.copy(alpha = 0.8f))
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ObsidianBackdrop.copy(alpha = 0.65f))
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onRestart,
                            modifier = Modifier
                                .height(38.dp)
                                .testTag("gameover_redeploy_button"),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = OrdnanceAmber,
                                contentColor = ObsidianBackdrop
                            )
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.restart), style = MaterialTheme.typography.labelLarge)
                        }
                        OutlinedButton(
                            onClick = onOpenArmory,
                            modifier = Modifier
                                .height(38.dp)
                                .testTag("gameover_armory_button"),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            border = BorderStroke(1.dp, AegisCyan),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AegisCyan)
                        ) {
                            Text(stringResource(R.string.armory), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    OutlinedButton(
                        onClick = onReturnMenu,
                        modifier = Modifier
                            .height(38.dp)
                            .testTag("gameover_menu_button"),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        border = BorderStroke(1.dp, CarbonBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = HudTextSecondary)
                    ) {
                        Text(stringResource(R.string.return_command), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun DefeatCauseCard(
    defeatSource: DefeatSource?,
    modifier: Modifier = Modifier
) {
    val sourceTitle = (defeatSource?.displayName ?: "Hostile Forces").uppercase(Locale.US)
    val tacticalTip = defeatSource?.tacticalTip
        ?: "Reinforce shields with Aegis Capacitor and clear high-priority threats early."

    Surface(
        modifier = modifier.testTag("debrief_defeat_cause_card"),
        color = CarbonElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, CarbonBorder)
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(SignalCrimson)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "DEFEATED BY",
                    style = MaterialTheme.typography.labelSmall,
                    color = SignalCrimson,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(ObsidianBackdrop)
                            .border(1.dp, SignalCrimson.copy(alpha = 0.55f), RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        val archetype = defeatSource?.archetype
                        if (archetype != null) {
                            AsyncHeroArtImage(
                                resId = archetype.portraitRes,
                                contentDescription = "${archetype.label} portrait",
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.LocalFireDepartment,
                                contentDescription = sourceTitle,
                                tint = WarheadOrange,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = sourceTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = HudTextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = tacticalTip,
                            style = MaterialTheme.typography.bodyMedium,
                            color = HudTextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DebriefUpgradeChip(
    definition: UpgradeDefinition,
    stacks: Int,
    modifier: Modifier = Modifier
) {
    val rarityColor = when (definition.rarity) {
        UpgradeRarity.COMMON -> AegisCyan
        UpgradeRarity.RARE -> OrdnanceAmber
        UpgradeRarity.EPIC -> PrototypeGold
    }
    Surface(
        modifier = modifier.testTag("debrief_upgrade_${definition.id.name.lowercase()}"),
        color = CarbonElevated,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, rarityColor.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = upgradeIcon(definition.id),
                    contentDescription = null,
                    tint = rarityColor,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = definition.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = HudTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(rarityColor.copy(alpha = 0.16f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "$stacks/${definition.maxStacks}",
                    style = MaterialTheme.typography.labelSmall,
                    color = rarityColor,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun DebriefMetric(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = HudTextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = color,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun DebriefMetricDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(28.dp)
            .background(CarbonBorder.copy(alpha = 0.7f))
    )
}

private fun formatScoreMultiplier(multiplier: Float): String {
    val rounded = kotlin.math.round(multiplier * 100f) / 100f
    return if ((rounded * 10f) % 1f == 0f) {
        String.format(Locale.US, "%.1f", rounded)
    } else {
        String.format(Locale.US, "%.2f", rounded)
    }
}

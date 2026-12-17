package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Icon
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BattleMap
import com.example.data.BulkBuyMode
import com.example.data.SettlementBranch
import com.example.data.SettlementCatalog
import com.example.data.SettlementCombatBonuses
import com.example.data.SettlementProgressEntity
import com.example.data.SettlementUpgradeMath
import com.example.data.StrongholdTier
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.ObsidianBackdrop
import com.example.ui.theme.OrdnanceAmber
import com.example.ui.theme.SupplyEmerald

/**
 * Landscape 2-column Settlement Stronghold & Terraforming Upgrade Screen.
 * Supports 6 upgrade branches x 200 levels = 1,200 upgrades per settlement/area,
 * smart bulk-buy (x1 / x10 / x100 / MAX), category filtering, Stronghold Evolution
 * Tier artwork preview, and Terraforming Greenery progression.
 */
@Composable
fun SettlementUpgradesOverlay(
    map: BattleMap,
    settlement: SettlementProgressEntity,
    alloyBalance: Int,
    onPurchaseUpgrade: (BattleMap, SettlementBranch, BulkBuyMode) -> Unit,
    onBackToGlobe: () -> Unit,
    onClose: () -> Unit,
) {
    val spec = remember(map) { SettlementCatalog.specFor(map) }
    val tier = settlement.strongholdTierEnum()
    val bonuses = remember(settlement) { SettlementCombatBonuses.fromEntity(settlement) }

    var selectedCategory by remember { mutableStateOf<SettlementBranch?>(null) }
    var bulkBuyMode by remember { mutableStateOf(BulkBuyMode.X10) }

    val visibleBranches =
        remember(selectedCategory) {
            if (selectedCategory == null) SettlementBranch.entries else listOf(selectedCategory!!)
        }

    TacticalModalDialog(
        paneTitle = "Settlement Upgrades and Terraforming",
        onDismissRequest = onClose,
        style = TacticalModalStyle.CENTERED,
        dismissOnBackPress = true,
        dismissOnClickOutside = false,
        testTag = "settlement_upgrades_modal",
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(ObsidianBackdrop)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Top bar: Back to Globe, Settlement Name, Progress Counters, Alloy & Close
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CarbonSurface)
                        .border(1.dp, CarbonBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier =
                            Modifier
                                .testTag("upgrades_back_to_globe_button")
                                .clip(RoundedCornerShape(7.dp))
                                .background(AegisCyan.copy(alpha = 0.16f))
                                .border(1.dp, AegisCyan.copy(alpha = 0.6f), RoundedCornerShape(7.dp))
                                .clickable(onClick = onBackToGlobe)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            tint = AegisCyan,
                            modifier = Modifier.size(13.dp),
                        )
                        Icon(Icons.Default.Public, contentDescription = null, tint = AegisCyan, modifier = Modifier.size(13.dp))
                        Text("3D GLOBE", color = AegisCyan, fontSize = 9.5.sp, fontWeight = FontWeight.Black)
                    }
                    Column {
                        Text(
                            text = "${spec.settlementName.uppercase()} · STRONGHOLD COMMAND",
                            color = HudTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.8.sp,
                        )
                        Text(
                            text =
                                "${settlement.totalUpgradeLevels} / ${SettlementBranch.TOTAL_UPGRADES_PER_AREA} " +
                                    "UPGRADES · ${settlement.terraformingPercent}% LUSH BIOSPHERE",
                            color = SupplyEmerald,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(OrdnanceAmber.copy(alpha = 0.18f))
                                .border(1.dp, OrdnanceAmber, RoundedCornerShape(7.dp))
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "$alloyBalance ALLOY",
                            color = OrdnanceAmber,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                        )
                    }
                    Box(
                        modifier =
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(0x33FFFFFF))
                                .clickable(onClick = onClose)
                                .testTag("settlement_upgrades_close_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Main 2-column landscape body
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // LEFT 37%: Stronghold Evolution Tier Artwork + Terraforming Meter + Combat Multipliers
                Column(
                    modifier =
                        Modifier
                            .weight(0.37f)
                            .fillMaxHeight()
                            .testTag("settlement_stronghold_panel")
                            .clip(RoundedCornerShape(12.dp))
                            .background(CarbonSurface)
                            .border(1.dp, CarbonBorder, RoundedCornerShape(12.dp))
                            .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(114.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .border(1.3.dp, AegisCyan.copy(alpha = 0.65f), RoundedCornerShape(9.dp)),
                    ) {
                        Image(
                            painter = painterResource(id = tier.artworkRes),
                            contentDescription = tier.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color(0x44040911), Color.Transparent, Color(0xDD040911)),
                                        ),
                                    ),
                        )
                        Box(
                            modifier =
                                Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(AegisCyan)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "TIER ${tier.tierNumber} / 6",
                                color = ObsidianBackdrop,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Black,
                            )
                        }
                        Column(
                            modifier =
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = tier.title.uppercase(),
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                            )
                            Text(
                                text = tier.subtitle,
                                color = HudTextSecondary,
                                fontSize = 8.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Tier Evolution Ladder (1..6)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (t in StrongholdTier.entries) {
                            val unlocked = tier.tierNumber >= t.tierNumber
                            Box(
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (unlocked) SupplyEmerald.copy(alpha = 0.25f) else Color(0x33FFFFFF))
                                        .border(1.dp, if (unlocked) SupplyEmerald else CarbonBorder, RoundedCornerShape(4.dp))
                                        .padding(vertical = 3.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "T${t.tierNumber}",
                                    color = if (unlocked) SupplyEmerald else HudTextMuted,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Black,
                                )
                            }
                        }
                    }

                    // Terraforming Greenery Progress
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0x66061A14))
                                .border(1.dp, SupplyEmerald.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                .padding(7.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Default.Park, contentDescription = null, tint = SupplyEmerald, modifier = Modifier.size(13.dp))
                                Text("TERRAFORMING", color = SupplyEmerald, fontSize = 9.sp, fontWeight = FontWeight.Black)
                            }
                            Text("${settlement.terraformingPercent}%", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black)
                        }
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0x33FFFFFF)),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth((settlement.terraformingPercent / 100f).coerceIn(0.02f, 1f))
                                        .fillMaxHeight()
                                        .background(SupplyEmerald),
                            )
                        }
                    }

                    // Live Combat Multipliers Grid
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        BonusChip("HULL", "x${String.format("%.2f", bonuses.hullMultiplier)}", AegisCyan, Modifier.weight(1f))
                        BonusChip("DMG", "x${String.format("%.2f", bonuses.damageMultiplier)}", OrdnanceAmber, Modifier.weight(1f))
                        BonusChip("CYBORG", "x${String.format("%.2f", bonuses.antiCyborgMultiplier)}", SupplyEmerald, Modifier.weight(1f))
                    }
                }

                // RIGHT 63%: Category Filter + Bulk Buy (x1/x10/x100/MAX) + 6 Branches (1,200 Levels)
                Column(
                    modifier =
                        Modifier
                            .weight(0.63f)
                            .fillMaxHeight()
                            .testTag("settlement_branches_panel"),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Filter Tabs + Bulk Buy Mode Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FilterPill(
                                label = "ALL (6)",
                                selected = selectedCategory == null,
                                accent = AegisCyan,
                                onClick = { selectedCategory = null },
                            )
                            for (branch in SettlementBranch.entries) {
                                FilterPill(
                                    label = branch.shortLabel,
                                    selected = selectedCategory == branch,
                                    accent = Color(branch.accentHex),
                                    onClick = { selectedCategory = branch },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (mode in BulkBuyMode.entries) {
                                val isSel = bulkBuyMode == mode
                                Box(
                                    modifier =
                                        Modifier
                                            .testTag("bulk_buy_${mode.name}")
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (isSel) OrdnanceAmber else CarbonElevated)
                                            .border(1.dp, if (isSel) OrdnanceAmber else CarbonBorder, RoundedCornerShape(6.dp))
                                            .clickable { bulkBuyMode = mode }
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = mode.label,
                                        color = if (isSel) ObsidianBackdrop else HudTextPrimary,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Black,
                                    )
                                }
                            }
                        }
                    }

                    // Scrollable list of upgrade branches (each 0..200)
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(visibleBranches, key = { it.name }) { branch ->
                            val currentLv = settlement.levelFor(branch)
                            val quote = SettlementUpgradeMath.quoteBulkPurchase(branch, currentLv, alloyBalance, bulkBuyMode)
                            val accent = Color(branch.accentHex)
                            val nextMilestone = branch.nextMilestone(currentLv)

                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(CarbonSurface)
                                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = branch.displayName.uppercase(),
                                            color = HudTextPrimary,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Black,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "LV $currentLv / ${branch.maxLevel}",
                                            color = accent,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Black,
                                        )
                                    }

                                    // Level progress bar
                                    Box(
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .height(5.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(Color(0x28FFFFFF)),
                                    ) {
                                        Box(
                                            modifier =
                                                Modifier
                                                    .fillMaxWidth((currentLv.toFloat() / branch.maxLevel).coerceIn(0.01f, 1f))
                                                    .fillMaxHeight()
                                                    .background(accent),
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = branch.bonusUnitLabel,
                                            color = HudTextSecondary,
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text =
                                                nextMilestone?.let { "NEXT @${it.requiredLevel}: ${it.title}" }
                                                    ?: "ALL MILESTONES MASTERED",
                                            color = if (nextMilestone != null) OrdnanceAmber else SupplyEmerald,
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                // Purchase button
                                val enabled = !quote.isMaxed && quote.canAfford
                                Box(
                                    modifier =
                                        Modifier
                                            .width(106.dp)
                                            .height(42.dp)
                                            .testTag("upgrade_branch_${branch.name}")
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                when {
                                                    quote.isMaxed -> SupplyEmerald.copy(alpha = 0.22f)
                                                    enabled -> accent
                                                    else -> Color(0x33FFFFFF)
                                                },
                                            ).border(
                                                width = 1.dp,
                                                color =
                                                    if (quote.isMaxed) {
                                                        SupplyEmerald
                                                    } else {
                                                        accent.copy(
                                                            alpha = if (enabled) 1f else 0.35f,
                                                        )
                                                    },
                                                shape = RoundedCornerShape(8.dp),
                                            ).clickable(enabled = enabled) {
                                                onPurchaseUpgrade(map, branch, bulkBuyMode)
                                            },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = if (quote.isMaxed) "MAXED" else "+${quote.levelsToBuy} LV",
                                            color = if (enabled) ObsidianBackdrop else Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Black,
                                        )
                                        if (!quote.isMaxed) {
                                            Text(
                                                text = "${quote.totalCost} ALLOY",
                                                color = if (enabled) ObsidianBackdrop.copy(alpha = 0.85f) else HudTextMuted,
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.ExtraBold,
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
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(if (selected) accent.copy(alpha = 0.24f) else CarbonElevated)
                .border(1.dp, if (selected) accent else CarbonBorder, RoundedCornerShape(6.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 7.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else HudTextSecondary,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.ExtraBold,
        )
    }
}

@Composable
private fun BonusChip(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0x660B1522))
                .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(7.dp))
                .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = label, color = HudTextMuted, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
        Text(text = value, color = color, fontSize = 9.5.sp, fontWeight = FontWeight.Black)
    }
}

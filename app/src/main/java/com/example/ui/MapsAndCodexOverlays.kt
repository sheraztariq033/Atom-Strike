package com.example.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BattleMap
import com.example.data.EnemyArchetype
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
import java.util.Locale

// =========================================================================
// 1. CITIES & COMBAT ZONES (4 3D CITIES + 4 WILDS — LIVE 3D RIGHT PREVIEW)
// =========================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MapsOverlay(
    selectedMap: BattleMap,
    onSelectMap: (BattleMap) -> Unit,
    onDeployNow: () -> Unit,
    onClose: () -> Unit
) {
    // 0 = ALL (8), 1 = CITIES (4), 2 = WILDS (4)
    var filterTab by remember { mutableStateOf(0) }
    val expandedFontScale = isExpandedFontScale()
    val cityCount = remember { BattleMap.entries.count { it.isCity } }
    val wildCount = remember { BattleMap.entries.count { !it.isCity } }
    val visibleMaps = remember(filterTab) {
        when (filterTab) {
            1 -> BattleMap.entries.filter { it.isCity }
            2 -> BattleMap.entries.filter { !it.isCity }
            else -> BattleMap.entries
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 465.dp)
                .fillMaxWidth(0.56f)
                .padding(12.dp),
            color = CarbonSurface.copy(alpha = 0.94f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color(selectedMap.accentHex.toInt()).copy(alpha = 0.65f))
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (selectedMap.isCity) Icons.Filled.LocationCity else Icons.Filled.Public,
                            contentDescription = null,
                            tint = Color(selectedMap.accentHex.toInt()),
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.maps_title),
                                style = MaterialTheme.typography.headlineMedium,
                                color = HudTextPrimary
                            )
                            Text(
                                text = stringResource(R.string.maps_subtitle_format, cityCount, wildCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = HudTextSecondary
                            )
                        }
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("maps_close_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close), tint = HudTextPrimary)
                    }
                }

                // Category filter tabs: keep pinned at 1.0x, scroll inside LazyColumn at expanded font scale
                // so the bottom Deploy CTA is never compressed on landscape viewports.
                if (!expandedFontScale) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TacticalTabPill(
                            label = stringResource(R.string.maps_filter_all_format, BattleMap.entries.size),
                            selected = filterTab == 0,
                            accentColor = OrdnanceAmber,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("maps_filter_all"),
                            onClick = { filterTab = 0 }
                        )
                        TacticalTabPill(
                            label = stringResource(R.string.maps_filter_cities_format, cityCount),
                            selected = filterTab == 1,
                            accentColor = AegisCyan,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("maps_filter_cities"),
                            onClick = { filterTab = 1 }
                        )
                        TacticalTabPill(
                            label = stringResource(R.string.maps_filter_wilds_format, wildCount),
                            selected = filterTab == 2,
                            accentColor = SupplyEmerald,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("maps_filter_wilds"),
                            onClick = { filterTab = 2 }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    if (expandedFontScale) {
                        item(key = "maps_filter_tabs_expanded") {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectableGroup(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                TacticalTabPill(
                                    label = stringResource(R.string.maps_filter_all_format, BattleMap.entries.size),
                                    selected = filterTab == 0,
                                    accentColor = OrdnanceAmber,
                                    modifier = Modifier.testTag("maps_filter_all"),
                                    onClick = { filterTab = 0 }
                                )
                                TacticalTabPill(
                                    label = stringResource(R.string.maps_filter_cities_format, cityCount),
                                    selected = filterTab == 1,
                                    accentColor = AegisCyan,
                                    modifier = Modifier.testTag("maps_filter_cities"),
                                    onClick = { filterTab = 1 }
                                )
                                TacticalTabPill(
                                    label = stringResource(R.string.maps_filter_wilds_format, wildCount),
                                    selected = filterTab == 2,
                                    accentColor = SupplyEmerald,
                                    modifier = Modifier.testTag("maps_filter_wilds"),
                                    onClick = { filterTab = 2 }
                                )
                            }
                        }
                    }
                    items(visibleMaps, key = { it.name }) { map ->
                        val active = map == selectedMap
                        val accent = Color(map.accentHex.toInt())
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectMap(map) }
                                .testTag("map_card_${map.name.lowercase()}"),
                            color = if (active) CarbonElevated else CarbonGlass,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                width = if (active) 2.dp else 1.dp,
                                color = if (active) accent else CarbonBorder
                            )
                        ) {
                            Column {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Min)
                                        .heightIn(min = 82.dp)
                                ) {
                                    AsyncHeroArtImage(
                                        resId = map.bannerRes,
                                        contentDescription = stringResource(R.string.map_preview_cd, map.displayName),
                                        modifier = Modifier.matchParentSize(),
                                        maxDimensionPx = 640
                                    )
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .background(
                                                Brush.verticalGradient(
                                                    0.0f to ObsidianBackdrop.copy(alpha = 0.18f),
                                                    0.55f to ObsidianBackdrop.copy(alpha = 0.50f),
                                                    1.0f to CarbonSurface.copy(alpha = 0.96f)
                                                )
                                            )
                                    )
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 82.dp)
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            ScalableHudBadge(
                                                text = stringResource(
                                                    if (map.isCity) R.string.zone_badge_city else R.string.zone_badge_wild
                                                ),
                                                textColor = if (map.isCity) ObsidianBackdrop else accent,
                                                backgroundColor = if (map.isCity) accent.copy(alpha = 0.9f) else ObsidianBackdrop.copy(alpha = 0.82f),
                                                borderColor = accent.copy(alpha = 0.8f),
                                                shape = RoundedCornerShape(5.dp),
                                                horizontalPadding = 6.dp,
                                                verticalPadding = 2.dp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            ScalableHudBadge(
                                                text = "${map.sectorCode} • ${map.biomeLabel}",
                                                textColor = accent,
                                                backgroundColor = ObsidianBackdrop.copy(alpha = 0.78f),
                                                borderColor = accent.copy(alpha = 0.65f),
                                                shape = RoundedCornerShape(5.dp),
                                                horizontalPadding = 6.dp,
                                                verticalPadding = 2.dp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (active) {
                                                ScalableHudBadge(
                                                    text = stringResource(R.string.selected_badge),
                                                    textColor = ObsidianBackdrop,
                                                    backgroundColor = accent,
                                                    shape = RoundedCornerShape(6.dp),
                                                    horizontalPadding = 7.dp,
                                                    verticalPadding = 3.dp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    leadingIcon = Icons.Filled.CheckCircle
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = map.displayName.uppercase(Locale.getDefault()),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = HudTextPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = map.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = HudTextSecondary
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(accent.copy(alpha = 0.14f))
                                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = map.tacticalBonusLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = accent,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                ScalablePrimaryButton(
                    text = stringResource(
                        R.string.deploy_to_format,
                        selectedMap.displayName.uppercase(Locale.getDefault())
                    ),
                    onClick = onDeployNow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("maps_deploy_button"),
                    icon = Icons.Filled.PlayArrow,
                    iconSize = 20.dp,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(selectedMap.accentHex.toInt()),
                        contentColor = ObsidianBackdrop
                    ),
                    textStyle = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
    }
}

// =========================================================================
// 2. TACTICAL FIELD CODEX (5 ENEMY DOSSIERS + 4 ARSENAL BLUEPRINTS)
// =========================================================================
private data class ArsenalIntelEntry(
    val id: String,
    @StringRes val titleRes: Int,
    @StringRes val badgeRes: Int,
    val accent: Color,
    @DrawableRes val imageRes: Int,
    @StringRes val summaryRes: Int,
    @StringRes val statsLineRes: Int
)

private val arsenalIntelEntries = listOf(
    ArsenalIntelEntry(
        id = "warheads",
        titleRes = R.string.arsenal_warheads_title,
        badgeRes = R.string.arsenal_warheads_badge,
        accent = OrdnanceAmber,
        imageRes = R.drawable.img_wpn_warheads_1796907689640,
        summaryRes = R.string.arsenal_warheads_summary,
        statsLineRes = R.string.arsenal_warheads_stats
    ),
    ArsenalIntelEntry(
        id = "emp",
        titleRes = R.string.arsenal_emp_title,
        badgeRes = R.string.arsenal_emp_badge,
        accent = AegisCyan,
        imageRes = R.drawable.img_wpn_emp_1796907724945,
        summaryRes = R.string.arsenal_emp_summary,
        statsLineRes = R.string.arsenal_emp_stats
    ),
    ArsenalIntelEntry(
        id = "orbital",
        titleRes = R.string.arsenal_orbital_title,
        badgeRes = R.string.arsenal_orbital_badge,
        accent = SupplyEmerald,
        imageRes = R.drawable.img_wpn_orbital_1796907724952,
        summaryRes = R.string.arsenal_orbital_summary,
        statsLineRes = R.string.arsenal_orbital_stats
    ),
    ArsenalIntelEntry(
        id = "nuke",
        titleRes = R.string.arsenal_nuke_title,
        badgeRes = R.string.arsenal_nuke_badge,
        accent = WarheadOrange,
        imageRes = R.drawable.img_wpn_nuke_1796907730011,
        summaryRes = R.string.arsenal_nuke_summary,
        statsLineRes = R.string.arsenal_nuke_stats
    )
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CodexOverlay(
    onClose: () -> Unit
) {
    var activeTab by remember { mutableStateOf(0) } // 0 = Hostiles, 1 = Arsenal

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackdrop.copy(alpha = 0.80f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxHeight(0.94f)
                .widthIn(max = 780.dp)
                .fillMaxWidth(),
            color = CarbonSurface.copy(alpha = 0.97f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.6f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.MenuBook, contentDescription = null, tint = AegisCyan)
                            Text(
                                text = stringResource(R.string.codex_title),
                                style = MaterialTheme.typography.headlineMedium,
                                color = HudTextPrimary
                            )
                        }
                        FlowRow(
                            modifier = Modifier.selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TacticalTabPill(
                                label = stringResource(R.string.codex_tab_hostiles_format, EnemyArchetype.entries.size),
                                selected = activeTab == 0,
                                accentColor = SignalCrimson,
                                modifier = Modifier.testTag("codex_tab_hostiles"),
                                onClick = { activeTab = 0 }
                            )
                            TacticalTabPill(
                                label = stringResource(R.string.codex_tab_arsenal_format, arsenalIntelEntries.size),
                                selected = activeTab == 1,
                                accentColor = OrdnanceAmber,
                                modifier = Modifier.testTag("codex_tab_arsenal"),
                                onClick = { activeTab = 1 }
                            )
                        }
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(MinTouchTargetDp)
                            .testTag("codex_close_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close), tint = HudTextPrimary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (activeTab == 0) {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(EnemyArchetype.entries, key = { it.name }) { unit ->
                            val accent = when {
                                unit.isBoss -> SignalCrimson
                                unit.isAerial -> AegisCyan
                                else -> OrdnanceAmber
                            }
                            Surface(
                                color = CarbonElevated.copy(alpha = 0.92f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncHeroArtImage(
                                        resId = unit.portraitRes,
                                        contentDescription = stringResource(R.string.codex_unit_portrait_cd, unit.label),
                                        modifier = Modifier
                                            .width(146.dp)
                                            .height(106.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(8.dp)),
                                        maxDimensionPx = 480
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = unit.label.uppercase(Locale.getDefault()),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = HudTextPrimary,
                                                fontWeight = FontWeight.Bold
                                            )
                                            ScalableHudBadge(
                                                text = stringResource(
                                                    when {
                                                        unit.isBoss -> R.string.unit_role_boss
                                                        unit.isAerial -> R.string.unit_role_aerial
                                                        else -> R.string.unit_role_ground
                                                    }
                                                ),
                                                textColor = accent,
                                                backgroundColor = accent.copy(alpha = 0.2f),
                                                shape = RoundedCornerShape(5.dp),
                                                horizontalPadding = 6.dp,
                                                verticalPadding = 2.dp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Text(
                                            text = unit.tacticalTip,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = HudTextSecondary
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            IntelStatChip(stringResource(R.string.stat_hp), "${unit.baseHp.toInt()}", SignalCrimson)
                                            IntelStatChip(stringResource(R.string.stat_spd), "${unit.speed}", AegisCyan)
                                            IntelStatChip(stringResource(R.string.stat_dmg), "${unit.damagePerHit.toInt()}", WarheadOrange)
                                            IntelStatChip(stringResource(R.string.stat_bounty), "+${unit.scoreValue}", PrototypeGold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(arsenalIntelEntries, key = { it.id }) { entry ->
                            val entryTitle = stringResource(entry.titleRes)
                            Surface(
                                color = CarbonElevated.copy(alpha = 0.92f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, entry.accent.copy(alpha = 0.6f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncHeroArtImage(
                                        resId = entry.imageRes,
                                        contentDescription = stringResource(R.string.codex_arsenal_art_cd, entryTitle),
                                        modifier = Modifier
                                            .width(146.dp)
                                            .height(106.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(1.dp, entry.accent.copy(alpha = 0.65f), RoundedCornerShape(8.dp)),
                                        maxDimensionPx = 480
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = entryTitle.uppercase(Locale.getDefault()),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = HudTextPrimary,
                                                fontWeight = FontWeight.Bold
                                            )
                                            ScalableHudBadge(
                                                text = stringResource(entry.badgeRes),
                                                textColor = entry.accent,
                                                backgroundColor = entry.accent.copy(alpha = 0.18f),
                                                shape = RoundedCornerShape(5.dp),
                                                horizontalPadding = 6.dp,
                                                verticalPadding = 2.dp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Text(
                                            text = stringResource(entry.summaryRes),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = HudTextSecondary
                                        )
                                        Text(
                                            text = stringResource(entry.statsLineRes),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = entry.accent,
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

@Composable
private fun IntelStatChip(label: String, value: String, color: Color) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(CarbonSurface)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = HudTextMuted)
        Text(text = value, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Bold)
    }
}

package com.example.ui

import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BattleMap
import com.example.data.EnemyArchetype
import com.example.game.TerrainHeightfield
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

// =========================================================================
// 1. CITIES & COMBAT ZONES (4 REAL-WORLD 3D CITIES + 4 WILDS — LIVE PREVIEW)
// =========================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MapsOverlay(
    selectedMap: BattleMap,
    activeSeed: Long = TerrainHeightfield.DEFAULT_SEED,
    autoRandomize: Boolean = true,
    onSelectMap: (BattleMap) -> Unit,
    onRerollDistrict: () -> Unit = {},
    onToggleAutoRandomize: (Boolean) -> Unit = {},
    onDeployNow: () -> Unit,
    onClose: () -> Unit
) {
    // 0 = ALL (8), 1 = CITIES (4), 2 = WILDS (4)
    var filterTab by remember { mutableStateOf(if (selectedMap.isCity) 1 else 2) }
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
    val selectedAccent = Color(selectedMap.accentHex.toInt())
    val formattedSeed = remember(selectedMap, activeSeed) {
        TerrainHeightfield.formatDistrictSeed(selectedMap, activeSeed)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Subtle live 3D preview badge anchored in top-right corner of the unobstructed 3D viewport
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(14.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(CarbonSurface.copy(alpha = 0.78f))
                .border(1.dp, CarbonBorder.copy(alpha = 0.75f), RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(selectedAccent)
            )
            Text(
                text = "LIVE 3D PREVIEW · ${selectedMap.sectorCode}",
                style = MaterialTheme.typography.labelSmall,
                color = HudTextPrimary,
                fontFamily = FontFamily.Monospace
            )
        }

        Surface(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.56f)
                .widthIn(max = 465.dp)
                .padding(8.dp),
            color = CarbonSurface.copy(alpha = 0.92f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, selectedAccent.copy(alpha = 0.65f))
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(selectedAccent.copy(alpha = 0.16f))
                                .border(1.dp, selectedAccent.copy(alpha = 0.55f), RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (selectedMap.isCity) Icons.Filled.LocationCity else Icons.Filled.Public,
                                contentDescription = null,
                                tint = selectedAccent,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "CITIES & ZONES",
                                style = MaterialTheme.typography.headlineMedium,
                                color = HudTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$cityCount Real-World Cities · $wildCount Wilds · live 3D preview on right",
                                style = MaterialTheme.typography.labelSmall,
                                color = HudTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(40.dp)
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
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MapFilterTab(
                            label = "ALL (${BattleMap.entries.size})",
                            selected = filterTab == 0,
                            accent = OrdnanceAmber,
                            tag = "maps_filter_all",
                            modifier = Modifier.weight(1f),
                            onClick = { filterTab = 0 }
                        )
                        MapFilterTab(
                            label = "CITIES ($cityCount)",
                            selected = filterTab == 1,
                            accent = AegisCyan,
                            tag = "maps_filter_cities",
                            modifier = Modifier.weight(1f),
                            onClick = { filterTab = 1 }
                        )
                        MapFilterTab(
                            label = "WILDS ($wildCount)",
                            selected = filterTab == 2,
                            accent = SupplyEmerald,
                            tag = "maps_filter_wilds",
                            modifier = Modifier.weight(1f),
                            onClick = { filterTab = 2 }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    if (expandedFontScale) {
                        item(key = "maps_filter_tabs_expanded") {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MapFilterTab(
                                    label = "ALL (${BattleMap.entries.size})",
                                    selected = filterTab == 0,
                                    accent = OrdnanceAmber,
                                    tag = "maps_filter_all",
                                    onClick = { filterTab = 0 }
                                )
                                MapFilterTab(
                                    label = "CITIES ($cityCount)",
                                    selected = filterTab == 1,
                                    accent = AegisCyan,
                                    tag = "maps_filter_cities",
                                    onClick = { filterTab = 1 }
                                )
                                MapFilterTab(
                                    label = "WILDS ($wildCount)",
                                    selected = filterTab == 2,
                                    accent = SupplyEmerald,
                                    tag = "maps_filter_wilds",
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
                                        .heightIn(min = 66.dp)
                                ) {
                                    AsyncHeroArtImage(
                                        resId = map.bannerRes,
                                        contentDescription = "${map.displayName} battlefield preview",
                                        modifier = Modifier.matchParentSize(),
                                        maxDimensionPx = 640
                                    )
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .background(
                                                Brush.verticalGradient(
                                                    0.0f to ObsidianBackdrop.copy(alpha = 0.20f),
                                                    0.55f to ObsidianBackdrop.copy(alpha = 0.56f),
                                                    1.0f to CarbonSurface.copy(alpha = 0.96f)
                                                )
                                            )
                                    )
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 66.dp)
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            ScalableHudBadge(
                                                text = if (map.isCity) "3D CITY" else "WILD",
                                                textColor = accent,
                                                backgroundColor = if (map.isCity) accent.copy(alpha = 0.24f) else ObsidianBackdrop.copy(alpha = 0.82f),
                                                borderColor = accent.copy(alpha = 0.75f),
                                                shape = RoundedCornerShape(5.dp),
                                                horizontalPadding = 6.dp,
                                                verticalPadding = 2.dp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            ScalableHudBadge(
                                                text = map.landmarkLabel,
                                                textColor = if (map.isCity) HudTextPrimary else accent,
                                                backgroundColor = ObsidianBackdrop.copy(alpha = 0.80f),
                                                borderColor = CarbonBorder.copy(alpha = 0.85f),
                                                modifier = Modifier.testTag("map_landmark_${map.name.lowercase()}"),
                                                shape = RoundedCornerShape(5.dp),
                                                horizontalPadding = 6.dp,
                                                verticalPadding = 2.dp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (active) {
                                                ScalableHudBadge(
                                                    text = "SELECTED",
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
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = map.displayName.uppercase(),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = HudTextPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = map.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = HudTextSecondary,
                                        maxLines = if (expandedFontScale) Int.MAX_VALUE else 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(accent.copy(alpha = 0.12f))
                                            .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Bolt,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = map.tacticalBonusLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = accent,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (selectedMap.isCity && expandedFontScale) {
                        item(key = "maps_district_seed_expanded") {
                            DistrictSeedControlStrip(
                                formattedSeed = formattedSeed,
                                selectedAccent = selectedAccent,
                                autoRandomize = autoRandomize,
                                onRerollDistrict = onRerollDistrict,
                                onToggleAutoRandomize = onToggleAutoRandomize
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Pinned District Seed & Auto-Randomize Control Strip for real-world cities at standard font scale;
                // at expanded font scale, it scrolls inside the LazyColumn above so filter chips and Deploy CTA stay unobstructed.
                if (selectedMap.isCity && !expandedFontScale) {
                    DistrictSeedControlStrip(
                        formattedSeed = formattedSeed,
                        selectedAccent = selectedAccent,
                        autoRandomize = autoRandomize,
                        onRerollDistrict = onRerollDistrict,
                        onToggleAutoRandomize = onToggleAutoRandomize
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                }

                ScalablePrimaryButton(
                    text = "DEPLOY TO ${selectedMap.shortName.uppercase()}",
                    onClick = onDeployNow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("maps_deploy_button"),
                    icon = Icons.Filled.PlayArrow,
                    iconSize = 20.dp,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = selectedAccent,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DistrictSeedControlStrip(
    formattedSeed: String,
    selectedAccent: Color,
    autoRandomize: Boolean,
    onRerollDistrict: () -> Unit,
    onToggleAutoRandomize: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CarbonElevated.copy(alpha = 0.90f))
            .border(1.dp, CarbonBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "DISTRICT SEED",
                    style = MaterialTheme.typography.labelSmall,
                    color = HudTextSecondary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(ObsidianBackdrop.copy(alpha = 0.90f))
                        .border(1.dp, CarbonBorder, RoundedCornerShape(5.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                        .testTag("maps_seed_code")
                ) {
                    Text(
                        text = formattedSeed,
                        style = MaterialTheme.typography.labelSmall,
                        color = selectedAccent,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(selectedAccent.copy(alpha = 0.16f))
                    .border(1.dp, selectedAccent.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                    .clickable(onClick = onRerollDistrict)
                    .padding(horizontal = 8.dp, vertical = 5.dp)
                    .testTag("maps_reroll_district_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = null,
                    tint = selectedAccent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Reroll District",
                    style = MaterialTheme.typography.labelSmall,
                    color = selectedAccent,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Auto-Randomize Each Run",
                style = MaterialTheme.typography.labelSmall,
                color = HudTextSecondary,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = autoRandomize,
                onCheckedChange = onToggleAutoRandomize,
                modifier = Modifier
                    .scale(0.75f)
                    .height(24.dp)
                    .testTag("maps_auto_randomize_toggle"),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = selectedAccent,
                    checkedTrackColor = selectedAccent.copy(alpha = 0.30f),
                    checkedBorderColor = selectedAccent,
                    uncheckedThumbColor = HudTextMuted,
                    uncheckedTrackColor = ObsidianBackdrop,
                    uncheckedBorderColor = CarbonBorder
                )
            )
        }
    }
}

@Composable
private fun MapFilterTab(
    label: String,
    selected: Boolean,
    accent: Color,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    ScalableFilterChip(
        label = label,
        selected = selected,
        accentColor = accent,
        onClick = onClick,
        modifier = modifier.testTag(tag),
        horizontalPadding = 10.dp,
        verticalPadding = 8.dp
    )
}

// =========================================================================
// 2. TACTICAL FIELD CODEX (5 ENEMY DOSSIERS + 4 ARSENAL BLUEPRINTS)
// =========================================================================
private data class ArsenalIntelEntry(
    val id: String,
    val title: String,
    val badge: String,
    val accent: Color,
    @DrawableRes val imageRes: Int,
    val summary: String,
    val statsLine: String
)

private val arsenalIntelEntries = listOf(
    ArsenalIntelEntry(
        id = "warheads",
        title = "Tri-Warhead Silo Rack",
        badge = "PRIMARY ORDNANCE",
        accent = OrdnanceAmber,
        imageRes = R.drawable.img_wpn_warheads_1796907689640,
        summary = "Switch live mid-battle between Thermobaric HE (wide blast), Cryo-Shatter (freezes targets for +55% shatter crits), and high-velocity Rail-Lance (2.15x precision armor pierce).",
        statsLine = "SYNERGY: CRYO FREEZE -> RAIL/HE SHATTER = +55% CRIT"
    ),
    ArsenalIntelEntry(
        id = "emp",
        title = "EMP Shockwave Dome",
        badge = "SUPERWEAPON • 100 CHARGE",
        accent = AegisCyan,
        imageRes = R.drawable.img_wpn_emp_1796907724945,
        summary = "Discharges a canyon-wide electromagnetic wave from the silo bunker, erasing all enemy projectiles, restoring 35% geodesic shield, and freezing/stunning every hostile.",
        statsLine = "STUN: 5.8s STANDARD / 3.4s BOSS • +35% SHIELD RESTORE"
    ),
    ArsenalIntelEntry(
        id = "orbital",
        title = "Orbital Plasma Beam",
        badge = "SUPERWEAPON • 140 CHARGE",
        accent = SupplyEmerald,
        imageRes = R.drawable.img_wpn_orbital_1796907724952,
        summary = "Links your tactical touch visor to an orbital defense satellite. Drag your finger anywhere across the 3D terrain for 4.8 seconds to slice through armored columns and bosses.",
        statsLine = "DURATION: 4.8s DRAG-GUIDED • VAPORIZES AIR & GROUND"
    ),
    ArsenalIntelEntry(
        id = "nuke",
        title = "Atom Strike ICBM",
        badge = "SUPERWEAPON • 220 CHARGE",
        accent = WarheadOrange,
        imageRes = R.drawable.img_wpn_nuke_1796907730011,
        summary = "Launches a high-arc strategic nuclear warhead that detonates in cinematic slow-motion, obliterating meteors, triggering every fuel depot, and dealing 640 area damage.",
        statsLine = "DAMAGE: 640 MASSIVE AOE • CLEARS METEOR STORMS"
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
                                text = "TACTICAL FIELD INTEL",
                                style = MaterialTheme.typography.headlineMedium,
                                color = HudTextPrimary
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CodexTabPill(
                                label = "HOSTILES (${EnemyArchetype.entries.size})",
                                selected = activeTab == 0,
                                accent = SignalCrimson,
                                tag = "codex_tab_hostiles",
                                onClick = { activeTab = 0 }
                            )
                            CodexTabPill(
                                label = "ARSENAL (${arsenalIntelEntries.size})",
                                selected = activeTab == 1,
                                accent = OrdnanceAmber,
                                tag = "codex_tab_arsenal",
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
                                        contentDescription = "${unit.label} tactical dossier render",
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
                                                text = unit.label.uppercase(),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = HudTextPrimary,
                                                fontWeight = FontWeight.Bold
                                            )
                                            ScalableHudBadge(
                                                text = when {
                                                    unit.isBoss -> "BOSS TITAN"
                                                    unit.isAerial -> "AERIAL DRONE"
                                                    else -> "GROUND MECH"
                                                },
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
                                            IntelStatChip("HP", "${unit.baseHp.toInt()}", SignalCrimson)
                                            IntelStatChip("SPD", "${unit.speed}", AegisCyan)
                                            IntelStatChip("DMG", "${unit.damagePerHit.toInt()}", WarheadOrange)
                                            IntelStatChip("BOUNTY", "+${unit.scoreValue}", PrototypeGold)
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
                                        contentDescription = "${entry.title} blueprint artwork",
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
                                                text = entry.title.uppercase(),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = HudTextPrimary,
                                                fontWeight = FontWeight.Bold
                                            )
                                            ScalableHudBadge(
                                                text = entry.badge,
                                                textColor = entry.accent,
                                                backgroundColor = entry.accent.copy(alpha = 0.18f),
                                                shape = RoundedCornerShape(5.dp),
                                                horizontalPadding = 6.dp,
                                                verticalPadding = 2.dp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Text(
                                            text = entry.summary,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = HudTextSecondary
                                        )
                                        Text(
                                            text = entry.statsLine,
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
private fun CodexTabPill(
    label: String,
    selected: Boolean,
    accent: Color,
    tag: String,
    onClick: () -> Unit
) {
    ScalableFilterChip(
        label = label,
        selected = selected,
        accentColor = accent,
        onClick = onClick,
        modifier = Modifier.testTag(tag),
        horizontalPadding = 12.dp,
        verticalPadding = 8.dp
    )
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

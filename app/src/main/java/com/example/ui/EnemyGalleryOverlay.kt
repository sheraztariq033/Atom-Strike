package com.example.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.BattleMap
import com.example.data.EnemyArchetype
import com.example.data.EnemyEvolutionBranch
import com.example.data.EnemyEvolutionCatalog
import com.example.data.EnemyFaction
import com.example.data.EnemyRosterCatalog
import com.example.data.VillainCategory
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.HudTextPrimary
import java.util.Locale

internal val GalleryTileBg = Color(0x88101A28)
internal val GalleryDetailCardBg = Color(0xAA0C1522)

private val staticReducedMotionPhaseProvider: () -> Float = { 0.5f }

@Composable
internal fun rememberEnemyGalleryPhaseProvider(reducedMotion: Boolean): () -> Float =
    if (reducedMotion) {
        staticReducedMotionPhaseProvider
    } else {
        val infinite = rememberInfiniteTransition(label = "enemy_gallery_anim")
        val phaseState =
            infinite.animateFloat(
                initialValue = 0f,
                targetValue = 6.28318f,
                animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
                label = "enemy_anim_phase",
            )
        remember(phaseState) { { phaseState.value } }
    }

private data class GalleryItemUi(
    val id: String,
    val testTagKey: String,
    val label: String,
    val roleTag: String,
    val abilityBadge: String,
    val movementStyle: String,
    val factionLabel: String,
    val faction: EnemyFaction,
    val mutationLabel: String,
    val nativeArea: BattleMap,
    val attachmentLoadout: String,
    val lore: String,
    val tacticalTip: String,
    val baseHp: Float,
    val speed: Float,
    val armorRating: Int,
    val damagePerHit: Float,
    val threatTier: Int,
    val evolutionTier: Int,
    val scoreValue: Int,
    val isBoss: Boolean,
    val isAerial: Boolean,
    val isCyborg: Boolean,
    val accentHex: Long,
    @DrawableRes val portraitRes: Int,
    val category: VillainCategory,
)

private enum class GallerySectionMode {
    ROSTER,
    EVOLUTION,
}

/**
 * Landscape split-view Detailed Villain & Enemy Gallery showcasing:
 * - **1,088+ Distinct Enemy Types** (searchable & filterable by category, faction, Earth area, and evolution tier
 *   in a zero-lag LazyVerticalGrid with bundled artwork portraits & 3D attachment loadouts).
 * - **1,200 Enemy Upgrade / Evolution Tiers** across 6 hostile escalation branches in a lazy-scrolled inspector.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EnemyGalleryContent(
    modifier: Modifier = Modifier,
    onCompose: (() -> Unit)? = null,
) {
    onCompose?.invoke()
    val isPortrait = isPortraitLayout()
    val reducedMotion = LocalReducedMotion.current
    val expandedFontScale = isExpandedFontScale()
    rememberEnemyGalleryPhaseProvider(reducedMotion)
    val allItems =
        remember {
            fun normalizeGalleryKey(raw: String): String =
                raw
                    .trim()
                    .lowercase(Locale.US)
                    .removePrefix("the ")
                    .replace(Regex("[^a-z0-9]+"), "_")
                    .trim('_')

            val archetypeItems =
                EnemyArchetype.entries.mapIndexed { idx, enemy ->
                    val cat =
                        when {
                            enemy == EnemyArchetype.MUTANT_STALKER_HOUND || enemy == EnemyArchetype.RADIATION_LEVIATHAN -> {
                                VillainCategory.MUTANT_CREATURE
                            }

                            enemy.isBoss -> {
                                VillainCategory.APEX_OVERLORD
                            }

                            enemy.isAerial -> {
                                VillainCategory.AERIAL_ARMADA
                            }

                            enemy.isCyborg -> {
                                VillainCategory.CYBORG_MECH
                            }

                            else -> {
                                VillainCategory.SIEGE_RIG
                            }
                        }
                    val faction =
                        when (cat) {
                            VillainCategory.CYBORG_MECH -> EnemyFaction.IRON_SYNDICATE
                            VillainCategory.BIO_HORROR -> EnemyFaction.FALLOUT_HIVEMIND
                            VillainCategory.AERIAL_ARMADA -> EnemyFaction.SKY_ARMADA
                            VillainCategory.APEX_OVERLORD -> EnemyFaction.CHRONO_ORDER
                            VillainCategory.SIEGE_RIG -> EnemyFaction.ASH_FORGE_CARTEL
                            VillainCategory.MUTANT_CREATURE -> EnemyFaction.EMERALD_MUTANTS
                            VillainCategory.ALL -> EnemyFaction.IRON_SYNDICATE
                        }
                    GalleryItemUi(
                        id = "arch_${enemy.name}",
                        testTagKey = enemy.name,
                        label = enemy.label,
                        roleTag = enemy.roleTag,
                        abilityBadge = enemy.abilityBadge,
                        movementStyle = enemy.movementStyle,
                        factionLabel = faction.shortLabel,
                        faction = faction,
                        mutationLabel = "CORE ARCHETYPE",
                        nativeArea = BattleMap.entries[idx % BattleMap.entries.size],
                        attachmentLoadout = "Standard Combat Chassis",
                        lore = enemy.tacticalTip,
                        tacticalTip = enemy.tacticalTip,
                        baseHp = enemy.baseHp,
                        speed = enemy.speed,
                        armorRating = enemy.armorRating,
                        damagePerHit = enemy.damagePerHit,
                        threatTier = enemy.threatTier,
                        evolutionTier = enemy.threatTier.coerceIn(1, 5),
                        scoreValue = enemy.scoreValue,
                        isBoss = enemy.isBoss,
                        isAerial = enemy.isAerial,
                        isCyborg = enemy.isCyborg,
                        accentHex = enemy.accentHex,
                        portraitRes = enemy.portraitRes,
                        category = cat,
                    )
                }
            val seenTestTags = archetypeItems.mapTo(mutableSetOf()) { it.testTagKey.uppercase(Locale.US) }
            val seenNormalizedNames = archetypeItems.mapTo(mutableSetOf()) { normalizeGalleryKey(it.label) }
            val seenNormalizedIds = archetypeItems.mapTo(mutableSetOf()) { normalizeGalleryKey(it.testTagKey) }
            val expandedItems =
                EnemyRosterCatalog.all.mapNotNull { enemy ->
                    val tagKey = enemy.id.uppercase(Locale.US)
                    val normId = normalizeGalleryKey(enemy.id)
                    val normName = normalizeGalleryKey(enemy.name)
                    if (!seenTestTags.add(tagKey) || !seenNormalizedIds.add(normId) || !seenNormalizedNames.add(normName)) {
                        return@mapNotNull null
                    }
                    GalleryItemUi(
                        id = "roster_${enemy.id}",
                        testTagKey = tagKey,
                        label = enemy.name,
                        roleTag = enemy.tacticalRole.badgeLabel,
                        abilityBadge = enemy.abilityTag,
                        movementStyle = enemy.attachmentLoadout,
                        factionLabel = enemy.faction.shortLabel,
                        faction = enemy.faction,
                        mutationLabel = enemy.mutationStrain.badgeLabel,
                        nativeArea = enemy.nativeArea,
                        attachmentLoadout = enemy.attachmentLoadout,
                        lore = enemy.lore,
                        tacticalTip = enemy.lore,
                        baseHp = enemy.baseHp,
                        speed = enemy.speed,
                        armorRating = enemy.armorRating,
                        damagePerHit = enemy.damagePerHit,
                        threatTier = enemy.threatStars,
                        evolutionTier = enemy.evolutionTier,
                        scoreValue = enemy.scoreValue,
                        isBoss = enemy.isBoss,
                        isAerial = enemy.isAerial,
                        isCyborg = enemy.isCyborg,
                        accentHex = enemy.visualSkinHex,
                        portraitRes = enemy.portraitRes,
                        category = enemy.category,
                    )
                }
            archetypeItems + expandedItems
        }

    var sectionMode by remember { mutableStateOf(GallerySectionMode.ROSTER) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(VillainCategory.ALL) }
    var selectedFaction by remember { mutableStateOf<EnemyFaction?>(null) }
    var selectedArea by remember { mutableStateOf<BattleMap?>(null) }
    var selectedTier by remember { mutableStateOf<Int?>(null) }

    val filteredItems =
        remember(allItems, searchQuery, selectedCategory, selectedFaction, selectedArea, selectedTier) {
            val q = searchQuery.trim().lowercase(Locale.US)
            allItems.filter { item ->
                (selectedCategory == VillainCategory.ALL || item.category == selectedCategory) &&
                    (selectedFaction == null || item.faction == selectedFaction) &&
                    (selectedArea == null || item.nativeArea == selectedArea) &&
                    (selectedTier == null || item.evolutionTier == selectedTier) &&
                    (
                        q.isEmpty() ||
                            item.label.lowercase(Locale.US).contains(q) ||
                            item.factionLabel.lowercase(Locale.US).contains(q) ||
                            item.mutationLabel.lowercase(Locale.US).contains(q) ||
                            item.abilityBadge.lowercase(Locale.US).contains(q) ||
                            item.nativeArea.displayName
                                .lowercase(Locale.US)
                                .contains(q)
                    )
            }
        }

    var selected by remember {
        mutableStateOf(
            allItems.firstOrNull { it.testTagKey == EnemyArchetype.CYBORG_TROOPER.name } ?: allItems.first(),
        )
    }

    var selectedEvoBranch by remember { mutableStateOf<EnemyEvolutionBranch?>(null) }
    var milestonesOnly by remember { mutableStateOf(false) }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .testTag("enemy_gallery_root"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Mode Switcher Bar: 1,088+ Enemy Types vs 1,200 Enemy Upgrades/Evolution Tiers
        val modeCountLabel: @Composable () -> Unit = {
            if (sectionMode == GallerySectionMode.ROSTER) {
                Text(
                    text = "SHOWING ${filteredItems.size} / ${allItems.size}",
                    color = Color(0xFF9AB4FF),
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            } else {
                Text(
                    text = "6 BRANCHES × 200 LV = ${EnemyEvolutionCatalog.totalEnemyUpgrades} TIERS",
                    color = Color(0xFFC084FC),
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
        val modeChipsRow: @Composable () -> Unit = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                GalleryFilterChip(
                    label = "HOSTILE ROSTER (${EnemyRosterCatalog.totalEnemyTypes})",
                    selected = sectionMode == GallerySectionMode.ROSTER,
                    accent = Color(0xFFFF4D6D),
                    modifier = Modifier.testTag("enemy_gallery_tab_roster"),
                    onClick = { sectionMode = GallerySectionMode.ROSTER },
                )
                GalleryFilterChip(
                    label = "ENEMY UPGRADES (${EnemyEvolutionCatalog.totalEnemyUpgrades})",
                    selected = sectionMode == GallerySectionMode.EVOLUTION,
                    accent = Color(0xFFC084FC),
                    modifier = Modifier.testTag("enemy_gallery_tab_evolution"),
                    onClick = { sectionMode = GallerySectionMode.EVOLUTION },
                )
            }
        }
        if (isPortrait) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                modeChipsRow()
                modeCountLabel()
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                modeChipsRow()
                modeCountLabel()
            }
        }

        if (sectionMode == GallerySectionMode.EVOLUTION) {
            EnemyEvolutionInspector(
                selectedBranch = selectedEvoBranch,
                milestonesOnly = milestonesOnly,
                onSelectBranch = { selectedEvoBranch = it },
                onToggleMilestonesOnly = { milestonesOnly = !milestonesOnly },
                modifier = Modifier.weight(1f),
            )
            return@Column
        }

        val rosterPane: @Composable (Modifier) -> Unit = { paneModifier ->
            // Search + Category/Faction/Area/Tier Filter Strip + Zero-Lag LazyVerticalGrid
            Column(
                modifier = paneModifier,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                val searchFieldBox: @Composable (Modifier) -> Unit = { searchModifier ->
                    Box(
                        modifier =
                            searchModifier
                                .height(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0x990A1422))
                                .border(1.dp, Color(0x444CD7F6), RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search 1,000+ hostiles, factions, mutations...",
                                color = Color(0x889AB4CC),
                                fontSize = 8.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            cursorBrush = SolidColor(Color(0xFF4CD7F6)),
                            textStyle =
                                TextStyle(
                                    color = Color.White,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            modifier = Modifier.fillMaxWidth().testTag("enemy_gallery_search"),
                        )
                    }
                }
                val filterChips: @Composable () -> Unit = {
                    GalleryFilterChip(
                        label = selectedFaction?.shortLabel ?: "FACTION: ALL",
                        selected = selectedFaction != null,
                        accent = Color(selectedFaction?.accentHex ?: 0xFF4CD7F6),
                        modifier = Modifier.testTag("enemy_gallery_faction_filter"),
                        onClick = {
                            val entries = EnemyFaction.entries
                            selectedFaction =
                                when (selectedFaction) {
                                    null -> entries.first()
                                    entries.last() -> null
                                    else -> entries[entries.indexOf(selectedFaction) + 1]
                                }
                        },
                    )
                    GalleryFilterChip(
                        label = selectedArea?.displayName?.uppercase(Locale.US) ?: "AREA: ALL",
                        selected = selectedArea != null,
                        accent = Color(0xFF34E89E),
                        modifier = Modifier.testTag("enemy_gallery_area_filter"),
                        onClick = {
                            val maps = BattleMap.entries
                            selectedArea =
                                when (selectedArea) {
                                    null -> maps.first()
                                    maps.last() -> null
                                    else -> maps[maps.indexOf(selectedArea) + 1]
                                }
                        },
                    )
                    GalleryFilterChip(
                        label = if (selectedTier == null) "TIER: ALL" else "T$selectedTier",
                        selected = selectedTier != null,
                        accent = Color(0xFFFFD166),
                        modifier = Modifier.testTag("enemy_gallery_tier_filter"),
                        onClick = {
                            selectedTier =
                                when (selectedTier) {
                                    null -> 1
                                    5 -> null
                                    else -> selectedTier!! + 1
                                }
                        },
                    )
                }

                // Compact Search + Multi-axis Filter Row
                if (isPortrait) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        searchFieldBox(Modifier.fillMaxWidth())
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            filterChips()
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        searchFieldBox(Modifier.weight(1f))
                        filterChips()
                    }
                }

                // Category Chips Row
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    for (cat in VillainCategory.entries) {
                        val labelText = if (cat == VillainCategory.ALL) "ALL (${allItems.size})" else cat.label
                        GalleryFilterChip(
                            label = labelText,
                            selected = selectedCategory == cat,
                            accent = Color(cat.accentHex),
                            modifier = Modifier.testTag("enemy_gallery_cat_${cat.name}"),
                            onClick = {
                                selectedCategory = cat
                                val firstInCat =
                                    if (cat == VillainCategory.ALL) allItems.firstOrNull() else allItems.firstOrNull { it.category == cat }
                                if (firstInCat != null) selected = firstInCat
                            },
                        )
                    }
                }

                LazyVerticalGrid(
                    columns =
                        GridCells.Fixed(
                            if (expandedFontScale) {
                                2
                            } else if (isPortrait) {
                                3
                            } else {
                                4
                            },
                        ),
                    modifier = Modifier.fillMaxSize().testTag("enemy_gallery_grid"),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    items(filteredItems, key = { it.id }) { item ->
                        val isSelected = item.id == selected.id
                        val accent = Color(item.accentHex)
                        Column(
                            modifier =
                                Modifier
                                    .defaultMinSize(minWidth = MinTouchTargetDp, minHeight = MinTouchTargetDp)
                                    .testTag("enemy_gallery_tile_${item.testTagKey}")
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (isSelected) accent.copy(alpha = 0.22f) else GalleryTileBg)
                                    .border(
                                        width = if (isSelected) 1.8.dp else 1.dp,
                                        color = if (isSelected) accent else CarbonBorder,
                                        shape = RoundedCornerShape(9.dp),
                                    ).clickable { selected = item }
                                    .padding(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Image(
                                painter = painterResource(id = item.portraitRes),
                                contentDescription = item.label,
                                contentScale = ContentScale.Crop,
                                modifier =
                                    Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(6.dp)),
                            )
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                maxLines = if (expandedFontScale) Int.MAX_VALUE else 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${item.factionLabel} · T${item.evolutionTier}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) HudTextPrimary else accent,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.4.sp,
                                textAlign = TextAlign.Center,
                                maxLines = if (expandedFontScale) Int.MAX_VALUE else 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        val activeSelection = selected
        val dossierPane: @Composable (Modifier) -> Unit = { paneModifier ->
            // Illustrated Tactical Dossier
            val accent = Color(activeSelection.accentHex)
            val roleClassLabel =
                when {
                    activeSelection.isBoss -> stringResource(R.string.unit_role_boss)
                    activeSelection.isAerial -> stringResource(R.string.unit_role_aerial)
                    else -> stringResource(R.string.unit_role_ground)
                }
            val portraitDesc = stringResource(R.string.codex_unit_portrait_cd, activeSelection.label)
            Column(
                modifier =
                    paneModifier
                        .testTag("enemy_gallery_detail_card")
                        .clip(RoundedCornerShape(12.dp))
                        .background(GalleryDetailCardBg)
                        .border(1.5.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Top header: Name + Role/Ability/Faction/Mutation Badges
                val headerTitleAndBadges: @Composable (Modifier) -> Unit = { headerModifier ->
                    Column(modifier = headerModifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = selected.label.uppercase(Locale.US),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.7.sp,
                            maxLines = if (expandedFontScale) Int.MAX_VALUE else 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val badgeMaxLines = if (expandedFontScale) Int.MAX_VALUE else 1
                            TacticalBadge(text = roleClassLabel, accent = accent, borderAlpha = 0.6f, maxLines = badgeMaxLines)
                            TacticalBadge(
                                text = selected.abilityBadge,
                                accent = Color(0xFF42E8FF),
                                borderAlpha = 0.6f,
                                maxLines = badgeMaxLines,
                            )
                            if (selected.isCyborg) {
                                TacticalBadge(text = "CYBORG", accent = Color(0xFFFF4D8D), borderAlpha = 0.6f, maxLines = badgeMaxLines)
                            }
                            TacticalBadge(
                                text = selected.factionLabel,
                                accent = Color(selected.faction.accentHex),
                                borderAlpha = 0.6f,
                                maxLines = badgeMaxLines,
                            )
                            TacticalBadge(
                                text = selected.nativeArea.displayName.uppercase(Locale.US),
                                accent = Color(0xFF34E89E),
                                borderAlpha = 0.6f,
                                maxLines = badgeMaxLines,
                            )
                        }
                    }
                }

                val headerThreatAndBounty: @Composable () -> Unit = {
                    Column(horizontalAlignment = if (expandedFontScale) Alignment.Start else Alignment.End) {
                        Text(
                            text = "★".repeat(selected.threatTier.coerceIn(1, 5)),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFFFFD166),
                            fontWeight = FontWeight.Black,
                        )
                        Text(
                            text = "${stringResource(R.string.stat_bounty)} +${selected.scoreValue}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF9AB4FF),
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                if (expandedFontScale) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        headerTitleAndBadges(Modifier.fillMaxWidth())
                        headerThreatAndBounty()
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        headerTitleAndBadges(Modifier.weight(1f))
                        headerThreatAndBounty()
                    }
                }

                // Body: Crisp Villain Artwork Portrait + 5 Color-Coded Visual Stat Bars
                val portraitPanel: @Composable (Modifier) -> Unit = { panelModifier ->
                    Column(
                        modifier =
                            panelModifier
                                .widthIn(min = 96.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x77050B14))
                                .border(1.4.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                .semantics { contentDescription = portraitDesc },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Image(
                            painter = painterResource(id = selected.portraitRes),
                            contentDescription = portraitDesc,
                            contentScale = ContentScale.Crop,
                            modifier =
                                Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                        )
                        Text(
                            text = selected.movementStyle,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFD6E4F0),
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.4.sp,
                            textAlign = TextAlign.Center,
                            maxLines = if (expandedFontScale) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                val statBarsColumn: @Composable (Modifier) -> Unit = { statsModifier ->
                    Column(
                        modifier = statsModifier,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        EnemyStatBar(
                            label = stringResource(R.string.stat_hp),
                            valueText = "${selected.baseHp.toInt()}",
                            fraction = (selected.baseHp / 650f).coerceIn(0.08f, 1f),
                            color = Color(0xFF39E68B),
                        )
                        EnemyStatBar(
                            label = stringResource(R.string.stat_spd),
                            valueText = String.format(Locale.US, "%.1f", selected.speed),
                            fraction = (selected.speed / 14f).coerceIn(0.10f, 1f),
                            color = Color(0xFF42E8FF),
                        )
                        EnemyStatBar(
                            label = "ARMOR",
                            valueText = "A${selected.armorRating}",
                            fraction = (selected.armorRating / 5f).coerceIn(0.20f, 1f),
                            color = Color(0xFF9AB4FF),
                        )
                        EnemyStatBar(
                            label = stringResource(R.string.stat_dmg),
                            valueText = "${selected.damagePerHit.toInt()}",
                            fraction = (selected.damagePerHit / 42f).coerceIn(0.10f, 1f),
                            color = Color(0xFFFF6B35),
                        )
                        EnemyStatBar(
                            label = "THREAT",
                            valueText = "T${selected.evolutionTier}",
                            fraction = (selected.threatTier / 5f).coerceIn(0.2f, 1f),
                            color = Color(0xFFFFD166),
                        )
                    }
                }

                if (expandedFontScale) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        portraitPanel(Modifier.fillMaxWidth())
                        statBarsColumn(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        portraitPanel(Modifier.width(102.dp))
                        statBarsColumn(Modifier.weight(1f))
                    }
                }

                // Tactical Counterplay Advice
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag("enemy_gallery_tactical_tip_card")
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x99050B14))
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.codex_tactical_counterplay_label),
                        color = accent,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                    )
                    Text(
                        text = selected.tacticalTip,
                        color = Color(0xFFDDE7F2),
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        modifier = Modifier.testTag("enemy_gallery_tactical_tip_text"),
                    )
                }
            }
        }

        if (isPortrait) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rosterPane(Modifier.fillMaxWidth().weight(0.52f))
                dossierPane(Modifier.fillMaxWidth().weight(0.48f))
            }
        } else {
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rosterPane(Modifier.weight(0.54f).fillMaxHeight())
                dossierPane(Modifier.weight(0.46f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun EnemyEvolutionInspector(
    selectedBranch: EnemyEvolutionBranch?,
    milestonesOnly: Boolean,
    onSelectBranch: (EnemyEvolutionBranch?) -> Unit,
    onToggleMilestonesOnly: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visibleTiers =
        remember(selectedBranch, milestonesOnly) {
            val base =
                if (selectedBranch == null) {
                    EnemyEvolutionCatalog.allTiers
                } else {
                    EnemyEvolutionCatalog.byBranch(selectedBranch)
                }
            if (milestonesOnly) base.filter { it.isMilestone } else base
        }

    Column(
        modifier = modifier.fillMaxWidth().testTag("enemy_evolution_inspector"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            GalleryFilterChip(
                label = "ALL (${EnemyEvolutionCatalog.totalEnemyUpgrades})",
                selected = selectedBranch == null,
                accent = Color(0xFFC084FC),
                onClick = { onSelectBranch(null) },
            )
            for (branch in EnemyEvolutionBranch.entries) {
                GalleryFilterChip(
                    label = "${branch.shortLabel} (200)",
                    selected = selectedBranch == branch,
                    accent = Color(branch.accentHex),
                    modifier = Modifier.testTag("enemy_evo_branch_${branch.name}"),
                    onClick = { onSelectBranch(branch) },
                )
            }
            GalleryFilterChip(
                label = if (milestonesOnly) "MILESTONES ONLY ✓" else "MILESTONES",
                selected = milestonesOnly,
                accent = Color(0xFFFFD166),
                onClick = onToggleMilestonesOnly,
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            items(visibleTiers, key = { it.id }) { tier ->
                val accent = Color(tier.branch.accentHex)
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (tier.isMilestone) accent.copy(alpha = 0.16f) else Color(0x880D1726))
                            .border(
                                width = if (tier.isMilestone) 1.4.dp else 1.dp,
                                color = if (tier.isMilestone) accent else Color(0x28FFFFFF),
                                shape = RoundedCornerShape(8.dp),
                            ).padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GalleryBadge(text = "TIER #${tier.tierIndex}", color = accent)
                            GalleryBadge(text = "${tier.branch.shortLabel} LV.${tier.branchLevel}", color = Color(0xFF4CD7F6))
                            if (tier.isMilestone) {
                                GalleryBadge(text = "MILESTONE", color = Color(0xFFFFD166))
                            }
                        }
                        Text(
                            text = tier.title,
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = tier.effectSummary,
                            color = Color(0xFFB8CCE0),
                            fontSize = 8.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = tier.visualMutationTag,
                            color = accent,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text = "+${tier.hpBonusPercent}% HP · +${tier.damageBonusPercent}% DMG",
                            color = Color(0xFF9AB4FF),
                            fontSize = 7.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryFilterChip(
    label: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(6.dp))
                .background(if (selected) accent.copy(alpha = 0.24f) else Color(0x660B1522))
                .border(1.dp, if (selected) accent else Color(0x33FFFFFF), RoundedCornerShape(6.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else Color(0xFFAEC2D6),
            fontSize = 7.8.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun GalleryBadge(
    text: String,
    color: Color,
) {
    Box(
        modifier =
            Modifier
                .clip(RoundedCornerShape(5.dp))
                .background(color.copy(alpha = 0.18f))
                .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(5.dp))
                .padding(horizontal = 5.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 7.5.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun EnemyStatBar(
    label: String,
    valueText: String,
    fraction: Float,
    color: Color,
) {
    val expandedFontScale = isExpandedFontScale()
    if (expandedFontScale) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFAEC2D6),
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.widthIn(min = 44.dp),
                )
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.widthIn(min = 34.dp),
                    textAlign = TextAlign.End,
                )
            }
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
                            .fillMaxWidth(fraction)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(color),
                )
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFAEC2D6),
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp,
                modifier = Modifier.widthIn(min = 44.dp),
            )
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0x28FFFFFF)),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth(fraction)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(color),
                )
            }
            Spacer(modifier = Modifier.width(2.dp))
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.widthIn(min = 34.dp),
            )
        }
    }
}

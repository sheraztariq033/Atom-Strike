package com.example.ui

import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.EnemyArchetype
import com.example.data.VillainCategory
import com.example.data.VillainCodexCatalog

private data class GalleryItemUi(
    val id: String,
    val testTagKey: String,
    val label: String,
    val roleTag: String,
    val abilityBadge: String,
    val movementStyle: String,
    val lore: String,
    val tacticalTip: String,
    val baseHp: Float,
    val speed: Float,
    val armorRating: Int,
    val damagePerHit: Float,
    val threatTier: Int,
    val scoreValue: Int,
    val isBoss: Boolean,
    val isAerial: Boolean,
    val isCyborg: Boolean,
    val accentHex: Long,
    @DrawableRes val portraitRes: Int,
    val category: VillainCategory,
)

/**
 * Landscape split-view Detailed Villain & Enemy Gallery showcasing all playable
 * combat archetypes plus the expanded 34-entry Post-Nuclear Villain & War-Machine Codex
 * with crisp bundled artwork portraits, category filters, lore, and 5 visual stat bars.
 */
@Composable
fun EnemyGalleryContent(modifier: Modifier = Modifier) {
    val allItems =
        remember {
            val archetypeItems =
                EnemyArchetype.entries.map { enemy ->
                    val cat =
                        when {
                            enemy.isBoss -> {
                                VillainCategory.APEX_OVERLORD
                            }

                            enemy.isAerial -> {
                                VillainCategory.AERIAL_ARMADA
                            }

                            enemy == EnemyArchetype.MUTANT_STALKER_HOUND || enemy == EnemyArchetype.RADIATION_LEVIATHAN -> {
                                VillainCategory.MUTANT_CREATURE
                            }

                            enemy.isCyborg -> {
                                VillainCategory.CYBORG_MECH
                            }

                            else -> {
                                VillainCategory.SIEGE_RIG
                            }
                        }
                    GalleryItemUi(
                        id = "arch_${enemy.name}",
                        testTagKey = enemy.name,
                        label = enemy.label,
                        roleTag = enemy.roleTag,
                        abilityBadge = enemy.abilityBadge,
                        movementStyle = enemy.movementStyle,
                        lore = enemy.tacticalTip,
                        tacticalTip = enemy.tacticalTip,
                        baseHp = enemy.baseHp,
                        speed = enemy.speed,
                        armorRating = enemy.armorRating,
                        damagePerHit = enemy.damagePerHit,
                        threatTier = enemy.threatTier,
                        scoreValue = enemy.scoreValue,
                        isBoss = enemy.isBoss,
                        isAerial = enemy.isAerial,
                        isCyborg = enemy.isCyborg,
                        accentHex = enemy.accentHex,
                        portraitRes = enemy.portraitRes,
                        category = cat,
                    )
                }
            val linkedNames = EnemyArchetype.entries.map { it.label.lowercase() }.toSet()
            val extraCodexItems =
                VillainCodexCatalog.all
                    .filter { it.name.lowercase() !in linkedNames }
                    .map { entry ->
                        GalleryItemUi(
                            id = "codex_${entry.id}",
                            testTagKey = entry.id.uppercase(),
                            label = entry.name,
                            roleTag = entry.category.label.uppercase(),
                            abilityBadge = entry.abilityTag,
                            movementStyle = entry.title,
                            lore = entry.lore,
                            tacticalTip = entry.lore,
                            baseHp = (120f + entry.hpRating * 3.6f),
                            speed = (entry.speedRating / 10f).coerceIn(2f, 12f),
                            armorRating = (entry.armorRating / 20).coerceIn(1, 5),
                            damagePerHit = (entry.damageRating / 3.5f).coerceIn(6f, 30f),
                            threatTier = entry.threatStars,
                            scoreValue = entry.threatStars * 140,
                            isBoss = entry.category == VillainCategory.APEX_OVERLORD,
                            isAerial = entry.category == VillainCategory.AERIAL_ARMADA,
                            isCyborg = entry.category == VillainCategory.CYBORG_MECH,
                            accentHex = entry.accentHex,
                            portraitRes = entry.portraitRes,
                            category = entry.category,
                        )
                    }
            archetypeItems + extraCodexItems
        }

    var selectedCategory by remember { mutableStateOf(VillainCategory.ALL) }
    val filteredItems =
        remember(allItems, selectedCategory) {
            if (selectedCategory == VillainCategory.ALL) allItems else allItems.filter { it.category == selectedCategory }
        }
    var selected by remember {
        mutableStateOf(
            allItems.firstOrNull { it.testTagKey == EnemyArchetype.CYBORG_TROOPER.name } ?: allItems.first(),
        )
    }

    Row(
        modifier =
            modifier
                .fillMaxSize()
                .testTag("enemy_gallery_root"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Left: Category Filter Strip + Visual Villain Roster Grid
        Column(
            modifier =
                Modifier
                    .weight(0.54f)
                    .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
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
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                items(filteredItems, key = { it.id }) { item ->
                    val isSelected = item.id == selected.id
                    val accent = Color(item.accentHex)
                    Column(
                        modifier =
                            Modifier
                                .testTag("enemy_gallery_tile_${item.testTagKey}")
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) accent.copy(alpha = 0.22f) else Color(0x88101A28))
                                .border(
                                    width = if (isSelected) 1.8.dp else 1.dp,
                                    color = if (isSelected) accent else Color(0x33FFFFFF),
                                    shape = RoundedCornerShape(10.dp),
                                ).clickable { selected = item }
                                .padding(5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Image(
                            painter = painterResource(id = item.portraitRes),
                            contentDescription = item.label,
                            contentScale = ContentScale.Crop,
                            modifier =
                                Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(7.dp)),
                        )
                        Text(
                            text = item.label,
                            color = Color.White,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = item.roleTag,
                            color = accent,
                            fontSize = 7.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Right: Illustrated Tactical Dossier
        val accent = Color(selected.accentHex)
        val roleClassLabel =
            when {
                selected.isBoss -> stringResource(R.string.unit_role_boss)
                selected.isAerial -> stringResource(R.string.unit_role_aerial)
                else -> stringResource(R.string.unit_role_ground)
            }
        val portraitDesc = stringResource(R.string.codex_unit_portrait_cd, selected.label)
        Column(
            modifier =
                Modifier
                    .weight(0.46f)
                    .fillMaxHeight()
                    .testTag("enemy_gallery_detail_card")
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xAA0C1522))
                    .border(1.5.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Top header: Name + Role/Ability Badges
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = selected.label.uppercase(),
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        GalleryBadge(text = roleClassLabel, color = accent)
                        GalleryBadge(text = selected.abilityBadge, color = Color(0xFF42E8FF))
                        if (selected.isCyborg) {
                            GalleryBadge(text = "CYBORG", color = Color(0xFFFF4D8D))
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "★".repeat(selected.threatTier.coerceIn(1, 5)),
                        color = Color(0xFFFFD166),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                    )
                    Text(
                        text = "${stringResource(R.string.stat_bounty)} +${selected.scoreValue}",
                        color = Color(0xFF9AB4FF),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Body: Side-by-side Crisp Villain Artwork Portrait + 5 Color-Coded Visual Stat Bars
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .width(106.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x77050B14))
                            .border(1.2.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                            .semantics { contentDescription = portraitDesc },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(id = selected.portraitRes),
                        contentDescription = portraitDesc,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color(0xCC040911))
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = selected.movementStyle,
                            color = Color(0xFFD6E4F0),
                            fontSize = 7.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // 5 Color-Coded Visual Stat Bars
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    EnemyStatBar(
                        label = stringResource(R.string.stat_hp),
                        valueText = "${selected.baseHp.toInt()}",
                        fraction = (selected.baseHp / 480f).coerceIn(0.08f, 1f),
                        color = Color(0xFF39E68B),
                    )
                    EnemyStatBar(
                        label = stringResource(R.string.stat_spd),
                        valueText = String.format("%.1f", selected.speed),
                        fraction = (selected.speed / 12f).coerceIn(0.10f, 1f),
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
                        fraction = (selected.damagePerHit / 30f).coerceIn(0.10f, 1f),
                        color = Color(0xFFFF6B35),
                    )
                    EnemyStatBar(
                        label = "THREAT",
                        valueText = "T${selected.threatTier}",
                        fraction = (selected.threatTier / 5f).coerceIn(0.2f, 1f),
                        color = Color(0xFFFFD166),
                    )
                }
            }

            // Tactical Counter / Lore strip at bottom of dossier
            Text(
                text = selected.tacticalTip,
                color = Color(0xFFB8CCE0),
                fontSize = 8.5.sp,
                lineHeight = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0x66050B14))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
            )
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
            fontSize = 8.sp,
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
                .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 8.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp,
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            color = Color(0xFFAEC2D6),
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp,
            modifier = Modifier.width(44.dp),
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
            color = Color.White,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(34.dp),
        )
    }
}

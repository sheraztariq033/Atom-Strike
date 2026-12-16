package com.example.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.EnemyArchetype

/**
 * Landscape split-view Detailed Enemy Gallery showcasing all 9 enemy archetypes (including
 * the 4 animated Cyborg & Hover-Tank units) with live animated visual previews, role/ability
 * badges, and 5 visual stat bars (HP, Speed, Armor, Damage, Threat).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EnemyGalleryContent(modifier: Modifier = Modifier) {
    var selected by remember { mutableStateOf(EnemyArchetype.CYBORG_TROOPER) }
    val reducedMotion = LocalReducedMotion.current
    val expandedFontScale = isExpandedFontScale()
    val animPhase =
        if (reducedMotion) {
            0.5f
        } else {
            val infinite = rememberInfiniteTransition(label = "enemy_gallery_anim")
            val phase by infinite.animateFloat(
                initialValue = 0f,
                targetValue = 6.28318f,
                animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
                label = "enemy_anim_phase",
            )
            phase
        }

    Row(
        modifier =
            modifier
                .fillMaxSize()
                .testTag("enemy_gallery_root"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Left: Visual Enemy Roster Grid
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (expandedFontScale) 2 else 3),
            modifier =
                Modifier
                    .weight(0.54f)
                    .fillMaxHeight(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(EnemyArchetype.entries) { enemy ->
                val isSelected = enemy == selected
                val accent = Color(enemy.accentHex)
                Column(
                    modifier =
                        Modifier
                            .testTag("enemy_gallery_tile_${enemy.name}")
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) accent.copy(alpha = 0.22f) else Color(0x88101A28))
                            .border(
                                width = if (isSelected) 1.8.dp else 1.dp,
                                color = if (isSelected) accent else Color(0x33FFFFFF),
                                shape = RoundedCornerShape(10.dp),
                            ).clickable { selected = enemy }
                            .padding(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    EnemyPortraitCanvas(
                        archetype = enemy,
                        animatedPhase = if (isSelected) animPhase else 0.4f,
                        modifier = Modifier.size(54.dp),
                    )
                    Text(
                        text = enemy.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = if (expandedFontScale) Int.MAX_VALUE else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = enemy.roleTag,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                        textAlign = TextAlign.Center,
                        maxLines = if (expandedFontScale) Int.MAX_VALUE else 1,
                    )
                }
            }
        }

        // Right: Live Animated Tactical Dossier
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
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Top header: Name + Role/Ability Badges
            val headerTitleAndBadges: @Composable (Modifier) -> Unit = { headerModifier ->
                Column(modifier = headerModifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = selected.label.uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.0.sp,
                        maxLines = if (expandedFontScale) Int.MAX_VALUE else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        GalleryBadge(text = roleClassLabel, color = accent)
                        GalleryBadge(text = selected.abilityBadge, color = Color(0xFF42E8FF))
                        if (selected.isCyborg) {
                            GalleryBadge(text = "CYBORG", color = Color(0xFFFF4D8D))
                        }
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

            // Body: Live Animated Hologram Preview + 5 Color-Coded Visual Stat Bars
            val portraitPanel: @Composable (Modifier) -> Unit = { panelModifier ->
                Column(
                    modifier =
                        panelModifier
                            .widthIn(min = 92.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x77050B14))
                            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                            .semantics { contentDescription = portraitDesc },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    EnemyPortraitCanvas(
                        archetype = selected,
                        animatedPhase = animPhase,
                        modifier = Modifier.size(68.dp),
                    )
                    Text(
                        text = selected.movementStyle,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFB8CCE0),
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        textAlign = TextAlign.Center,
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
                        fraction = (selected.baseHp / 360f).coerceIn(0.08f, 1f),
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
                        fraction = (selected.damagePerHit / 26f).coerceIn(0.10f, 1f),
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
                    portraitPanel(Modifier)
                    statBarsColumn(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun GalleryBadge(
    text: String,
    color: Color,
) {
    ScalableHudBadge(
        text = text,
        textColor = color,
        backgroundColor = color.copy(alpha = 0.18f),
        borderColor = color.copy(alpha = 0.6f),
        shape = RoundedCornerShape(5.dp),
        horizontalPadding = 6.dp,
        verticalPadding = 2.dp,
        fontWeight = FontWeight.ExtraBold,
    )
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

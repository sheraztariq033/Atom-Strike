package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.data.StoryCampaignCatalog
import com.example.data.StoryChapter
import com.example.game.GameHudState
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonGlass
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.ObsidianBackdrop
import com.example.ui.theme.OrdnanceAmber
import com.example.ui.theme.PrototypeGold
import com.example.ui.theme.SupplyEmerald
import java.util.Locale

/**
 * Dedicated Story Campaign Chapter Victory debrief overlay.
 * Matches the carbon-glass tactical debrief card design with 3-stat strip,
 * idempotent first-clear alloy reward strip, next mission preview (or Campaign Complete),
 * and progression actions.
 */
@Composable
fun StoryChapterVictoryOverlay(
    hud: GameHudState,
    onNextChapter: (Int) -> Unit,
    onContinueEndless: () -> Unit,
    onReplayChapter: () -> Unit,
    onReturnMenu: () -> Unit,
) {
    val chapterNumber = hud.storyChapterNumber ?: 1
    val chapter = StoryCampaignCatalog.chapterForNumber(chapterNumber)
    val codeName = hud.storyChapterCodeName ?: chapter?.codeName ?: "OPERATION"
    val cityName = (chapter?.map ?: hud.selectedMap).displayName.uppercase(Locale.getDefault())
    val targetWaves = hud.storyChapterTargetWaves ?: chapter?.targetWaves ?: hud.wave
    val nextChapterNumber = hud.nextStoryChapterNumber
    val nextChapter = nextChapterNumber?.let { StoryCampaignCatalog.chapterForNumber(it) }
    val fmt = rememberIntegerFormatter()
    val expandedFontScale = isExpandedFontScale()

    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to ObsidianBackdrop.copy(alpha = 0.72f),
                        0.5f to ObsidianBackdrop.copy(alpha = 0.78f),
                        1.0f to ObsidianBackdrop.copy(alpha = 0.92f),
                    ),
                ).windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .semantics { paneTitle = "Story Chapter Victory" }
                .testTag("chapter_victory_overlay"),
        contentAlignment = Alignment.Center,
    ) {
        val useTwoColumnLandscape = maxWidth >= 560.dp && maxWidth > maxHeight && !expandedFontScale
        val cardShape = RoundedCornerShape(12.dp)
        Surface(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = if (useTwoColumnLandscape) 660.dp else 390.dp)
                    .tacticalCornerAccents(
                        primaryAccent = SupplyEmerald,
                        secondaryAccent = OrdnanceAmber,
                    ).verticalScroll(rememberScrollState()),
            color = CarbonGlass.copy(alpha = 0.94f),
            shape = cardShape,
            border = BorderStroke(1.dp, CarbonBorder.copy(alpha = 0.72f)),
            shadowElevation = 18.dp,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = if (useTwoColumnLandscape) 12.dp else 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (useTwoColumnLandscape) 10.dp else 14.dp),
            ) {
                // 1. Top Header
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(OrdnanceAmber.copy(alpha = 0.14f))
                                .border(1.dp, OrdnanceAmber.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = "STORY CAMPAIGN",
                            style = MaterialTheme.typography.labelSmall,
                            color = OrdnanceAmber,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Text(
                        text =
                            buildAnnotatedString {
                                append("CHAPTER $chapterNumber ")
                                withStyle(SpanStyle(color = SupplyEmerald)) {
                                    append("CLEARED")
                                }
                            },
                        style = MaterialTheme.typography.headlineMedium,
                        color = HudTextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("victory_chapter_headline"),
                    )

                    Text(
                        text = "$codeName · $cityName",
                        style = MaterialTheme.typography.labelMedium,
                        color = HudTextSecondary,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("victory_chapter_subtitle"),
                    )
                }

                HorizontalDivider(color = CarbonBorder.copy(alpha = 0.45f))

                if (useTwoColumnLandscape) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1.15f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            VictoryStatStrip(
                                wavesText = "${hud.wave}/$targetWaves",
                                scoreText = fmt.format(hud.score),
                                killsText = fmt.format(hud.kills),
                            )
                            VictoryRewardStrip(
                                rewardAlloy = hud.storyChapterRewardAlloy,
                                firstClear = hud.storyChapterFirstClear,
                            )
                            VictoryNextMissionCard(nextChapter = nextChapter)
                        }
                        Column(
                            modifier = Modifier.weight(0.95f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            VictoryActionStack(
                                nextChapterNumber = nextChapterNumber,
                                onNextChapter = onNextChapter,
                                onContinueEndless = onContinueEndless,
                                onReplayChapter = onReplayChapter,
                                onReturnMenu = onReturnMenu,
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        VictoryStatStrip(
                            wavesText = "${hud.wave}/$targetWaves",
                            scoreText = fmt.format(hud.score),
                            killsText = fmt.format(hud.kills),
                        )
                        VictoryRewardStrip(
                            rewardAlloy = hud.storyChapterRewardAlloy,
                            firstClear = hud.storyChapterFirstClear,
                        )
                        VictoryNextMissionCard(nextChapter = nextChapter)
                    }

                    VictoryActionStack(
                        nextChapterNumber = nextChapterNumber,
                        onNextChapter = onNextChapter,
                        onContinueEndless = onContinueEndless,
                        onReplayChapter = onReplayChapter,
                        onReturnMenu = onReturnMenu,
                    )
                }
            }
        }
    }
}

@Composable
private fun VictoryStatStrip(
    wavesText: String,
    scoreText: String,
    killsText: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VictoryStatCell(
            label = "WAVES",
            value = wavesText,
            valueColor = HudTextPrimary,
            modifier = Modifier.weight(1f).testTag("victory_stat_waves"),
        )
        VictoryStatCell(
            label = "SCORE",
            value = scoreText,
            valueColor = SupplyEmerald,
            modifier = Modifier.weight(1f).testTag("victory_stat_score"),
        )
        VictoryStatCell(
            label = "KILLS",
            value = killsText,
            valueColor = HudTextPrimary,
            modifier = Modifier.weight(1f).testTag("victory_stat_kills"),
        )
    }
}

@Composable
private fun VictoryStatCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = CarbonSurface.copy(alpha = 0.92f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, CarbonBorder.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = HudTextSecondary,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                color = valueColor,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun VictoryRewardStrip(
    rewardAlloy: Int,
    firstClear: Boolean,
) {
    val isFirstClearBonus = firstClear && rewardAlloy > 0
    val accent = if (isFirstClearBonus) PrototypeGold else HudTextSecondary
    val bgColor = if (isFirstClearBonus) OrdnanceAmber.copy(alpha = 0.12f) else CarbonSurface.copy(alpha = 0.85f)
    val borderColor = if (isFirstClearBonus) OrdnanceAmber.copy(alpha = 0.55f) else CarbonBorder.copy(alpha = 0.55f)
    val label =
        if (isFirstClearBonus) {
            "+$rewardAlloy ALLOY · FIRST CLEAR BONUS"
        } else {
            "+0 ALLOY · ALREADY CLAIMED"
        }

    Surface(
        modifier = Modifier.fillMaxWidth().testTag("victory_reward_strip"),
        color = bgColor,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isFirstClearBonus) Icons.Filled.Shield else Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = if (isFirstClearBonus) OrdnanceAmber else SupplyEmerald,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun VictoryNextMissionCard(nextChapter: StoryChapter?) {
    if (nextChapter != null) {
        Surface(
            modifier = Modifier.fillMaxWidth().testTag("victory_next_mission_card"),
            color = CarbonElevated.copy(alpha = 0.78f),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, CarbonBorder.copy(alpha = 0.6f)),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "NEXT UNLOCKED",
                        style = MaterialTheme.typography.labelSmall,
                        color = AegisCyan,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "+${nextChapter.rewardAlloy} ALLOY",
                        style = MaterialTheme.typography.labelSmall,
                        color = PrototypeGold,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = "CH ${nextChapter.chapterNumber} ${nextChapter.codeName}",
                    style = MaterialTheme.typography.titleSmall,
                    color = HudTextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = "${nextChapter.map.displayName.uppercase(Locale.getDefault())} · ${nextChapter.targetWaves} WAVES",
                    style = MaterialTheme.typography.labelSmall,
                    color = HudTextSecondary,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    } else {
        Surface(
            modifier = Modifier.fillMaxWidth().testTag("victory_campaign_complete_card"),
            color = SupplyEmerald.copy(alpha = 0.12f),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, SupplyEmerald.copy(alpha = 0.55f)),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "CAMPAIGN COMPLETE",
                    style = MaterialTheme.typography.titleSmall,
                    color = SupplyEmerald,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = "ALL ${StoryCampaignCatalog.chapters.size} STORY CHAPTERS SECURED",
                    style = MaterialTheme.typography.labelSmall,
                    color = HudTextSecondary,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun VictoryActionStack(
    nextChapterNumber: Int?,
    onNextChapter: (Int) -> Unit,
    onContinueEndless: () -> Unit,
    onReplayChapter: () -> Unit,
    onReturnMenu: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (nextChapterNumber != null) {
            ScalablePrimaryButton(
                text = "NEXT CHAPTER",
                onClick = { onNextChapter(nextChapterNumber) },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("victory_next_chapter_button"),
                shape = RoundedCornerShape(8.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = OrdnanceAmber,
                        contentColor = ObsidianBackdrop,
                    ),
                textStyle = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            )
        }

        ScalableOutlinedActionButton(
            text = "CONTINUE ENDLESS",
            onClick = onContinueEndless,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("victory_continue_endless_button"),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.2.dp, AegisCyan),
            colors =
                ButtonDefaults.outlinedButtonColors(
                    containerColor = CarbonSurface.copy(alpha = 0.65f),
                    contentColor = AegisCyan,
                ),
            textStyle = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ScalableOutlinedActionButton(
                text = "REPLAY CHAPTER",
                onClick = onReplayChapter,
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("victory_replay_chapter_button"),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, CarbonBorder.copy(alpha = 0.75f)),
                colors =
                    ButtonDefaults.outlinedButtonColors(
                        containerColor = CarbonSurface.copy(alpha = 0.45f),
                        contentColor = HudTextSecondary,
                    ),
                textStyle = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
            )
            ScalableOutlinedActionButton(
                text = "COMMAND MENU",
                onClick = onReturnMenu,
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("victory_command_menu_button"),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, CarbonBorder.copy(alpha = 0.75f)),
                colors =
                    ButtonDefaults.outlinedButtonColors(
                        containerColor = CarbonSurface.copy(alpha = 0.45f),
                        contentColor = HudTextSecondary,
                    ),
                textStyle = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
            )
        }
    }
}

private fun Modifier.tacticalCornerAccents(
    primaryAccent: Color,
    secondaryAccent: Color,
): Modifier =
    drawWithContent {
        drawContent()
        val cornerLen = 14.dp.toPx()
        val stroke = 2.dp.toPx()
        // Top-left (emerald)
        drawLine(primaryAccent, Offset(0f, stroke / 2f), Offset(cornerLen, stroke / 2f), stroke, StrokeCap.Round)
        drawLine(primaryAccent, Offset(stroke / 2f, 0f), Offset(stroke / 2f, cornerLen), stroke, StrokeCap.Round)
        // Top-right (amber)
        drawLine(secondaryAccent, Offset(size.width - cornerLen, stroke / 2f), Offset(size.width, stroke / 2f), stroke, StrokeCap.Round)
        drawLine(
            secondaryAccent,
            Offset(size.width - stroke / 2f, 0f),
            Offset(size.width - stroke / 2f, cornerLen),
            stroke,
            StrokeCap.Round,
        )
        // Bottom-left (amber)
        drawLine(
            secondaryAccent,
            Offset(0f, size.height - stroke / 2f),
            Offset(cornerLen, size.height - stroke / 2f),
            stroke,
            StrokeCap.Round,
        )
        drawLine(secondaryAccent, Offset(stroke / 2f, size.height - cornerLen), Offset(stroke / 2f, size.height), stroke, StrokeCap.Round)
        // Bottom-right (emerald)
        drawLine(
            primaryAccent,
            Offset(size.width - cornerLen, size.height - stroke / 2f),
            Offset(size.width, size.height - stroke / 2f),
            stroke,
            StrokeCap.Round,
        )
        drawLine(
            primaryAccent,
            Offset(size.width - stroke / 2f, size.height - cornerLen),
            Offset(size.width - stroke / 2f, size.height),
            stroke,
            StrokeCap.Round,
        )
    }

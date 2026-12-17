package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.SettlementCatalog
import com.example.game.GameHudState

/**
 * Minimal cinematic letterbox overlay for the 3-stage Raid Intro sequence:
 * Stage 1: Hostile vanguard marching in formation behind the war zone
 * Stage 2: Smooth pan to our modular defense base transforming & powering up
 * Stage 3: Seamless handoff into live combat
 */
@Composable
fun RaidIntroOverlay(
    hud: GameHudState,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = Color(hud.selectedMap.accentHex)
    val sectorSpec = remember(hud.selectedMap) { SettlementCatalog.specFor(hud.selectedMap) }
    val overlord = sectorSpec.overlordArchetype
    val currentOnSkip by rememberUpdatedState(onSkip)
    val focusRequester = remember { FocusRequester() }

    BackHandler(enabled = true) {
        currentOnSkip()
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .testTag("raid_intro_overlay")
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.key == Key.Escape) {
                        if (event.type == KeyEventType.KeyDown) {
                            currentOnSkip()
                        }
                        true
                    } else {
                        false
                    }
                },
    ) {
        // Bottom-left Overlord Threat Intel Card (unobtrusive over live 3D raid)
        Row(
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 18.dp, bottom = 66.dp)
                    .testTag("raid_intro_overlord_card")
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xDD08101C))
                    .border(1.2.dp, accent.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                    .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Image(
                painter = painterResource(id = overlord.portraitRes),
                contentDescription = overlord.label,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .border(1.dp, accent, RoundedCornerShape(7.dp)),
            )
            Column(
                modifier = Modifier.width(178.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "SECTOR OVERLORD DETECTED",
                    color = accent,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.9.sp,
                )
                Text(
                    text = overlord.label.uppercase(),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${sectorSpec.settlementName} · Tier ${hud.strongholdTier} · ${hud.terraformingPercent}% Green",
                    color = Color(0xFFB8CCE0),
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // Top cinematic letterbox bar
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = MinTouchTargetDp)
                    .align(Alignment.TopCenter)
                    .testTag("raid_intro_top_bar")
                    .background(Color(0xDD04080E))
                    .padding(horizontal = 20.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CityLandmarkIcon(map = hud.selectedMap, accent = accent)
                    Text(
                        text =
                            hud.storyChapterNumber?.let { ch ->
                                "CHAPTER $ch • ${hud.storyChapterCodeName ?: hud.selectedMap.displayName}"
                            } ?: "${hud.selectedMap.displayName} • RAID INBOUND",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.6.sp,
                    )
                }

                Box(
                    modifier =
                        Modifier
                            .testTag("raid_intro_skip_button")
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x44FFFFFF))
                            .border(1.dp, accent.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button, onClick = onSkip)
                            .defaultMinSize(minWidth = MinTouchTargetDp, minHeight = MinTouchTargetDp)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "SKIP ▸▸",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp,
                    )
                }
            }
        }

        // Bottom cinematic letterbox bar with live stage label & progress
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .align(Alignment.BottomCenter)
                    .testTag("raid_intro_bottom_bar")
                    .background(Color(0xDD04080E))
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = hud.raidIntroStageLabel.orEmpty().ifBlank { "INCOMING RAID" },
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .statusLiveRegion(LiveRegionMode.Polite)
                            .testTag("raid_intro_stage_label"),
                )
                Box(
                    modifier =
                        Modifier
                            .width(240.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0x33FFFFFF)),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth(hud.raidIntroProgress.coerceIn(0.02f, 1f))
                                .height(4.dp)
                                .background(accent),
                    )
                }
            }
        }
    }
}

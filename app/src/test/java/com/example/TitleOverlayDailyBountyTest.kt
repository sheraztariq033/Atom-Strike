package com.example

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.ContractMetricType
import com.example.data.DailyContractRecord
import com.example.data.DifficultyMode
import com.example.ui.TitleOverlay
import com.example.ui.theme.AtomStrikeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w800dp-h400dp-land")
class TitleOverlayDailyBountyTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun titleOverlay_displaysUnifiedDailyOpsPillWithReadyCount48dpTargetAndScoresBadge() {
        var openedDailyOpsClicks = 0
        val epochDay = 20_000L
        val profile =
            CareerProfile(
                totalKills = 600, // Silver (2)
                totalBossesDefeated = 5, // Silver (2)
                highestWave = 10, // Silver (2)
                totalRuns = 10, // Silver (2) -> 8/16 total
                currentStreak = 3,
                lastStreakEpochDay = epochDay - 1L,
                lastStreakRewardClaimedEpochDay = epochDay - 1L,
            )
        val contracts =
            listOf(
                DailyContractRecord(
                    id = "${epochDay}_0",
                    epochDay = epochDay,
                    slotIndex = 0,
                    templateId = "INTERCEPT_HOSTILES",
                    title = "INTERCEPT 80 HOSTILES",
                    metricType = ContractMetricType.KILLS.name,
                    targetMapName = null,
                    targetValue = 80,
                    progress = 80,
                    rewardCredits = 100,
                    isClaimed = false,
                ),
            )

        composeRule.setContent {
            AtomStrikeTheme {
                TitleOverlay(
                    profile = profile,
                    selectedMap = BattleMap.TOKYO,
                    selectedDifficulty = DifficultyMode.STANDARD,
                    reducedMotionEnabled = true,
                    dailyContracts = contracts,
                    todayEpochDay = epochDay,
                    onSelectDifficulty = {},
                    onPlayNow = {},
                    onOpenDailyOps = { openedDailyOpsClicks++ },
                    onOpenMaps = {},
                    onOpenArmory = {},
                    onOpenCodex = {},
                    onOpenLeaderboard = {},
                    onToggleSfx = {},
                    onToggleHaptics = {},
                    onToggleReducedMotion = {},
                )
            }
        }

        // Retired zero-reward Daily Bounty strip must not be rendered
        composeRule.onNodeWithTag("daily_bounty_strip").assertDoesNotExist()

        // Unified Daily Ops status pill shows streak, contract progress, and ready count
        composeRule
            .onNodeWithTag("title_daily_ops_pill")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithTag("title_daily_ops_ready_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("2 READY", useUnmergedTree = true).assertIsDisplayed()

        assertEquals(1, openedDailyOpsClicks)
        composeRule.onNodeWithTag("scores_milestone_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("8/16", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun titleOverlay_hidesReadyBadgeWhenAllDailyOpsRewardsClaimed() {
        val epochDay = 20_000L
        val claimedProfile =
            CareerProfile(
                currentStreak = 5,
                lastStreakEpochDay = epochDay,
                lastStreakRewardClaimedEpochDay = epochDay,
            )

        composeRule.setContent {
            AtomStrikeTheme {
                TitleOverlay(
                    profile = claimedProfile,
                    selectedMap = BattleMap.TOKYO,
                    selectedDifficulty = DifficultyMode.STANDARD,
                    reducedMotionEnabled = false,
                    dailyContracts = emptyList(),
                    todayEpochDay = epochDay,
                    onSelectDifficulty = {},
                    onPlayNow = {},
                    onOpenMaps = {},
                    onOpenArmory = {},
                    onOpenCodex = {},
                    onOpenLeaderboard = {},
                    onToggleSfx = {},
                    onToggleHaptics = {},
                    onToggleReducedMotion = {},
                )
            }
        }

        composeRule.onNodeWithTag("title_daily_ops_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("title_daily_ops_ready_badge", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("D5", useUnmergedTree = true).assertIsDisplayed()
    }
}

package com.example

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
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
    fun titleOverlay_displaysUnifiedDailyOpsPillWith48dpTargetAndScoresBadge() {
        var openedDailyOps = 0
        val todayEpochDay = 20_000L
        val claimableProfile =
            CareerProfile(
                totalKills = 600, // Silver (2)
                totalBossesDefeated = 5, // Silver (2)
                highestWave = 10, // Silver (2)
                totalRuns = 10, // Silver (2) -> 8/16 total
                currentStreak = 3,
                lastStreakEpochDay = todayEpochDay - 1L,
                lastStreakRewardClaimedEpochDay = todayEpochDay - 1L,
            )
        val contracts =
            listOf(
                DailyContractRecord(
                    id = "${todayEpochDay}_0",
                    epochDay = todayEpochDay,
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
                DailyContractRecord(
                    id = "${todayEpochDay}_1",
                    epochDay = todayEpochDay,
                    slotIndex = 1,
                    templateId = "SURVIVE_WAVE",
                    title = "SURVIVE TO WAVE 6",
                    metricType = ContractMetricType.WAVE_REACHED.name,
                    targetMapName = null,
                    targetValue = 6,
                    progress = 2,
                    rewardCredits = 125,
                    isClaimed = false,
                ),
                DailyContractRecord(
                    id = "${todayEpochDay}_2",
                    epochDay = todayEpochDay,
                    slotIndex = 2,
                    templateId = "DEFEAT_BOSSES",
                    title = "DEFEAT 2 BOSSES",
                    metricType = ContractMetricType.BOSSES_DEFEATED.name,
                    targetMapName = null,
                    targetValue = 2,
                    progress = 0,
                    rewardCredits = 150,
                    isClaimed = false,
                ),
            )

        composeRule.setContent {
            AtomStrikeTheme {
                TitleOverlay(
                    profile = claimableProfile,
                    selectedMap = BattleMap.TOKYO,
                    selectedDifficulty = DifficultyMode.STANDARD,
                    reducedMotionEnabled = true,
                    dailyContracts = contracts,
                    todayEpochDay = todayEpochDay,
                    onSelectDifficulty = {},
                    onPlayNow = {},
                    onOpenDailyOps = { openedDailyOps++ },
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

        composeRule.onNodeWithTag("daily_bounty_strip").assertDoesNotExist()
        composeRule
            .onNodeWithTag("title_daily_ops_pill")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithText("STREAK D4", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("OPS 1/3", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("CLAIM READY", useUnmergedTree = true).assertIsDisplayed()

        assertEquals(1, openedDailyOps)
        composeRule.onNodeWithTag("scores_milestone_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("8/16", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun titleOverlay_displaysAllClaimedBadgeWhenDailyOpsRewardsAreClaimed() {
        val todayEpochDay = 20_000L
        val claimedProfile =
            CareerProfile(
                currentStreak = 5,
                lastStreakEpochDay = todayEpochDay,
                lastStreakRewardClaimedEpochDay = todayEpochDay,
            )
        val claimedContracts =
            listOf(
                DailyContractRecord(
                    id = "${todayEpochDay}_0",
                    epochDay = todayEpochDay,
                    slotIndex = 0,
                    templateId = "INTERCEPT_HOSTILES",
                    title = "INTERCEPT 80 HOSTILES",
                    metricType = ContractMetricType.KILLS.name,
                    targetMapName = null,
                    targetValue = 80,
                    progress = 80,
                    rewardCredits = 100,
                    isClaimed = true,
                ),
                DailyContractRecord(
                    id = "${todayEpochDay}_1",
                    epochDay = todayEpochDay,
                    slotIndex = 1,
                    templateId = "SURVIVE_WAVE",
                    title = "SURVIVE TO WAVE 6",
                    metricType = ContractMetricType.WAVE_REACHED.name,
                    targetMapName = null,
                    targetValue = 6,
                    progress = 6,
                    rewardCredits = 125,
                    isClaimed = true,
                ),
                DailyContractRecord(
                    id = "${todayEpochDay}_2",
                    epochDay = todayEpochDay,
                    slotIndex = 2,
                    templateId = "DEFEAT_BOSSES",
                    title = "DEFEAT 2 BOSSES",
                    metricType = ContractMetricType.BOSSES_DEFEATED.name,
                    targetMapName = null,
                    targetValue = 2,
                    progress = 2,
                    rewardCredits = 150,
                    isClaimed = true,
                ),
            )

        composeRule.setContent {
            AtomStrikeTheme {
                TitleOverlay(
                    profile = claimedProfile,
                    selectedMap = BattleMap.TOKYO,
                    selectedDifficulty = DifficultyMode.STANDARD,
                    reducedMotionEnabled = false,
                    dailyContracts = claimedContracts,
                    todayEpochDay = todayEpochDay,
                    onSelectDifficulty = {},
                    onPlayNow = {},
                    onOpenDailyOps = {},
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

        composeRule.onNodeWithTag("daily_bounty_strip").assertDoesNotExist()
        composeRule.onNodeWithTag("title_daily_ops_pill").assertIsDisplayed()
        composeRule.onNodeWithText("STREAK D5", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("OPS 3/3", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("ALL CLAIMED", useUnmergedTree = true).assertIsDisplayed()
    }
}

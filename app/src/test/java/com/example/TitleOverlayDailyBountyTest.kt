package com.example

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.DailyOpsGenerator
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
    fun titleOverlay_displaysRpgResourceBarUnifiedDailyOpsPillAndScoresBadge() {
        var dailyOpsClicks = 0
        var armoryClicks = 0
        var shopClicks = 0
        val claimableProfile =
            CareerProfile(
                totalKills = 600, // Silver (2)
                totalBossesDefeated = 5, // Silver (2)
                highestWave = 10, // Silver (2)
                totalRuns = 10, // Silver (2) -> 8/16 total
                alloyBalance = 1250,
                currentStreak = 3,
                lastStreakEpochDay = 19_999L,
                lastStreakRewardClaimedEpochDay = 19_999L,
            )

        composeRule.setContent {
            AtomStrikeTheme {
                TitleOverlay(
                    profile = claimableProfile,
                    selectedMap = BattleMap.TOKYO,
                    selectedDifficulty = DifficultyMode.STANDARD,
                    atomCores = 75,
                    reducedMotionEnabled = true,
                    todayEpochDay = 20_000L,
                    onSelectDifficulty = {},
                    onPlayNow = {},
                    onOpenDailyOps = { dailyOpsClicks++ },
                    onOpenMaps = {},
                    onOpenArmory = { armoryClicks++ },
                    onOpenShop = { shopClicks++ },
                    onOpenCodex = {},
                    onOpenLeaderboard = {},
                    onToggleSfx = {},
                    onToggleHaptics = {},
                    onToggleReducedMotion = {},
                )
            }
        }

        composeRule.onNodeWithTag("title_menu_drawer_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("title_rpg_resource_bar").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("title_equipped_ship_pill").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("title_daily_ops_pill").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("title_daily_ops_claim_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("leaderboard_button").performScrollTo()
        composeRule.onNodeWithTag("scores_milestone_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("8/16", useUnmergedTree = true).assertIsDisplayed()

        composeRule
            .onNodeWithTag("title_alloy_pill")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithTag("title_menu_drawer_button").performClick()
        composeRule
            .onNodeWithTag("title_cores_pill")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithTag("title_menu_drawer_button").performClick()
        composeRule
            .onNodeWithTag("title_daily_ops_pill")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertEquals(1, dailyOpsClicks)
        assertEquals(1, armoryClicks)
        assertEquals(1, shopClicks)
    }

    @Test
    fun titleOverlay_displaysAllClaimedBadgeWhenDailyOpsAreClaimed() {
        val claimedProfile =
            CareerProfile(
                currentStreak = 5,
                lastStreakEpochDay = 20_000L,
                lastStreakRewardClaimedEpochDay = 20_000L,
            )
        val claimedContracts =
            DailyOpsGenerator.generateContracts(20_000L).map {
                it.copy(progress = it.targetValue, isClaimed = true)
            }

        composeRule.setContent {
            AtomStrikeTheme {
                TitleOverlay(
                    profile = claimedProfile,
                    selectedMap = BattleMap.TOKYO,
                    selectedDifficulty = DifficultyMode.STANDARD,
                    reducedMotionEnabled = false,
                    dailyContracts = claimedContracts,
                    todayEpochDay = 20_000L,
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

        composeRule.onNodeWithTag("title_menu_drawer_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("title_daily_ops_pill").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("title_daily_ops_claimed_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("STREAK D5", useUnmergedTree = true).assertIsDisplayed()
    }
}

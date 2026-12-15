package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.DifficultyMode
import com.example.data.HighScoreRecord
import com.example.data.SiloSkin
import com.example.ui.LeaderboardOverlay
import com.example.ui.theme.AtomStrikeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LeaderboardOverlayTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val testScores =
        listOf(
            HighScoreRecord(
                id = 1,
                score = 148_250,
                waveReached = 14,
                kills = 218,
                bossesDefeated = 2,
                difficultyName = DifficultyMode.OVERDRIVE.name,
                skinName = SiloSkin.DESERT_VANGUARD.name,
                mapName = BattleMap.NEO_TOKYO.name,
            ),
            HighScoreRecord(
                id = 2,
                score = 94_850,
                waveReached = 10,
                kills = 149,
                bossesDefeated = 1,
                difficultyName = DifficultyMode.HARDCORE.name,
                skinName = SiloSkin.DESERT_VANGUARD.name,
                mapName = BattleMap.IRON_METROPOLIS.name,
            ),
            HighScoreRecord(
                id = 3,
                score = 58_900,
                waveReached = 7,
                kills = 96,
                bossesDefeated = 0,
                difficultyName = DifficultyMode.STANDARD.name,
                skinName = SiloSkin.DESERT_VANGUARD.name,
                mapName = "",
            ),
        )

    @Test
    fun leaderboardOverlay_showsMapChipsAndFiltersScoresByMapAndDifficulty() {
        composeRule.setContent {
            AtomStrikeTheme {
                LeaderboardOverlay(scores = testScores, onClose = {})
            }
        }

        // All scores including legacy are visible initially under ALL + ALL MAPS
        composeRule.onNodeWithText("ALL MAPS").assertIsDisplayed()
        composeRule.onNodeWithText("148,250").assertIsDisplayed()
        composeRule.onNodeWithText("94,850").assertIsDisplayed()
        composeRule.onNodeWithText("58,900").assertIsDisplayed()
        composeRule.onNodeWithText("Legacy").assertIsDisplayed()

        // Filter by Neo-Tokyo Bay theater chip
        composeRule.onAllNodesWithText(BattleMap.NEO_TOKYO.displayName).onFirst().performClick()
        composeRule.onNodeWithText("148,250").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("94,850").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("58,900").fetchSemanticsNodes().size)

        // Combine with HARDCORE difficulty -> empty state
        composeRule.onAllNodesWithText(DifficultyMode.HARDCORE.displayName).onFirst().performClick()
        assertEquals(0, composeRule.onAllNodesWithText("148,250").fetchSemanticsNodes().size)

        // Reset to ALL MAPS -> HARDCORE Iron Bastion score appears
        composeRule.onNodeWithText("ALL MAPS").performClick()
        composeRule.onNodeWithText("94,850").assertIsDisplayed()
    }

    @Test
    fun leaderboardOverlay_togglesBetweenTopScoresAndCareerMilestones() {
        val profile =
            CareerProfile(
                totalKills = 1_600,
                totalBossesDefeated = 6,
                highestWave = 12,
                totalRuns = 12,
            )
        composeRule.setContent {
            AtomStrikeTheme {
                LeaderboardOverlay(
                    scores = testScores,
                    profile = profile,
                    onClose = {},
                )
            }
        }

        // Default tab is Top Scores
        composeRule.onNodeWithTag("leaderboard_tab_scores").assertIsDisplayed()
        composeRule.onNodeWithTag("leaderboard_tab_milestones").assertIsDisplayed()
        composeRule.onNodeWithText("148,250").assertIsDisplayed()

        // Switch to Milestones tab
        composeRule.onNodeWithTag("leaderboard_tab_milestones").performClick()
        composeRule.onNodeWithTag("leaderboard_milestones_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("milestones_summary_count").assertIsDisplayed()
        composeRule.onNodeWithText("9 / 16 UNLOCKED").assertIsDisplayed()
        composeRule.onNodeWithTag("milestone_category_kills").assertIsDisplayed()

        // Switch back to Top Scores
        composeRule.onNodeWithTag("leaderboard_tab_scores").performClick()
        composeRule.onNodeWithText("148,250").assertIsDisplayed()
    }
}

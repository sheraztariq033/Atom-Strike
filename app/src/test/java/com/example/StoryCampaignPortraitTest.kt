package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.DifficultyMode
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.ui.StoryChapterVictoryOverlay
import com.example.ui.TitleOverlay
import com.example.ui.theme.AtomStrikeTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-port-xxhdpi")
class StoryCampaignPortraitTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun portraitTitleOverlay_showsStoryDockButtonAndBadge() {
        var openedStory = false
        val profile =
            CareerProfile(
                highestScore = 18_450,
                highestWave = 6,
                totalKills = 120,
                highestStoryChapterUnlocked = 2,
                completedStoryChaptersCsv = "1",
            )

        composeRule.setContent {
            AtomStrikeTheme {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color(0xFF0A1628), Color(0xFF13263E)))),
                ) {
                    TitleOverlay(
                        profile = profile,
                        selectedMap = BattleMap.NEW_YORK,
                        selectedDifficulty = DifficultyMode.STANDARD,
                        onSelectDifficulty = {},
                        onPlayNow = {},
                        onOpenStory = { openedStory = true },
                        onOpenMaps = {},
                        onOpenArmory = {},
                        onOpenCodex = {},
                        onOpenLeaderboard = {},
                        onToggleSfx = {},
                        onToggleHaptics = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("title_menu_drawer_button").assertIsDisplayed().performClick()
        composeRule
            .onNodeWithTag("story_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("1/6", substring = true)
            .performClick()
        assertTrue(openedStory)
        maybeSaveScreenshot("story_lobby_portrait.png")
    }

    @Test
    fun portraitStoryChapterVictoryOverlay_matchesMockupLayout() {
        val hud =
            GameHudState(
                phase = GamePhase.CHAPTER_VICTORY,
                wave = 3,
                score = 18_450,
                kills = 64,
                selectedMap = BattleMap.NEW_YORK,
                storyChapterNumber = 1,
                storyChapterCodeName = "MIDTOWN BREACH",
                storyChapterTargetWaves = 3,
                storyChapterRewardAlloy = 250,
                storyChapterFirstClear = true,
                nextStoryChapterNumber = 2,
            )

        composeRule.setContent {
            AtomStrikeTheme {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color(0xFF21131A), Color(0xFF0B0E14)))),
                ) {
                    StoryChapterVictoryOverlay(
                        hud = hud,
                        onNextChapter = {},
                        onContinueEndless = {},
                        onReplayChapter = {},
                        onReturnMenu = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("chapter_victory_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("victory_next_chapter_button").assertIsDisplayed()
        composeRule.onNodeWithTag("victory_continue_endless_button").assertIsDisplayed()
        composeRule.onNodeWithTag("victory_replay_chapter_button").assertIsDisplayed()
        composeRule.onNodeWithTag("victory_command_menu_button").assertIsDisplayed()
        maybeSaveScreenshot("story_victory_portrait.png")
    }

    private fun maybeSaveScreenshot(filename: String) {
        if (System.getenv("CAPTURE_STORY_SCREENSHOTS") != "1") return
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            val root = composeRule.activity.window.decorView
            if (root.width > 0 && root.height > 0) {
                val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                root.draw(canvas)
                FileOutputStream(File("/tmp/$filename")).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
        }
    }
}

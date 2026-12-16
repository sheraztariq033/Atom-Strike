package com.example.ui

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
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.data.BattleMap
import com.example.data.DifficultyMode
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.ui.theme.AtomStrikeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w844dp-h390dp-land-xxhdpi")
class StoryChapterVictoryUiTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun maybeSaveScreenshot(
        fileName: String,
        isDialogModal: Boolean = false,
    ) {
        val dir = System.getenv("CAPTURE_STORY_SCREENSHOTS")
        if (dir.isNullOrBlank()) return
        composeRule.waitForIdle()
        Thread.sleep(150L)
        composeRule.waitForIdle()
        val outDir = File(dir)
        outDir.mkdirs()
        composeRule.runOnUiThread {
            val root = composeRule.activity.window.decorView
            if (root.width > 0 && root.height > 0) {
                val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                root.draw(canvas)
                if (isDialogModal) {
                    val dialogDecor = ShadowDialog.getLatestDialog()?.window?.decorView
                    if (dialogDecor != null && dialogDecor.width > 0 && dialogDecor.height > 0) {
                        dialogDecor.draw(canvas)
                    }
                }
                FileOutputStream(File(outDir, fileName)).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
        }
    }

    @Test
    fun chapterVictoryOverlay_chapter1_showsNextChapterRewardStatsAndActions() {
        var nextChapterClicked = -1
        var endlessClicked = false
        var replayClicked = false
        var returnClicked = false

        composeRule.setContent {
            AtomStrikeTheme {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color(0xFF0E1D2F), Color(0xFF08101C)))),
                ) {
                    ChapterVictoryOverlay(
                        hud =
                            GameHudState(
                                phase = GamePhase.CHAPTER_VICTORY,
                                selectedMap = BattleMap.NEW_YORK,
                                difficulty = DifficultyMode.STANDARD,
                                wave = 3,
                                score = 4820,
                                kills = 42,
                                storyChapterNumber = 1,
                                storyChapterCodeName = "MIDTOWN BREACH",
                                storyChapterTargetWaves = 3,
                                storyChapterRewardAlloy = 250,
                                storyChapterCleared = true,
                            ),
                        onNextChapter = { nextChapterClicked = it },
                        onContinueEndless = { endlessClicked = true },
                        onReplayChapter = { replayClicked = true },
                        onReturnMenu = { returnClicked = true },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("chapter_victory_card").assertIsDisplayed()
        composeRule.onNodeWithText("CHAPTER 1 CLEARED").assertIsDisplayed()
        composeRule.onNodeWithText("+250 ALLOY").assertIsDisplayed()
        composeRule.onNodeWithText("3 / 3").assertIsDisplayed()
        composeRule.onNodeWithTag("chapter_victory_next_preview").assertIsDisplayed()
        composeRule.onNodeWithText("NEON MONORAIL", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("SECOND WIND", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("TACTICAL DEBRIEF", substring = true).assertDoesNotExist()

        maybeSaveScreenshot("chapter_victory_ch1.png", isDialogModal = true)

        composeRule.onNodeWithTag("victory_next_chapter_button").assertIsDisplayed().performClick()
        assertEquals(2, nextChapterClicked)

        composeRule.onNodeWithTag("victory_continue_endless_button").assertIsDisplayed().performClick()
        assertTrue(endlessClicked)

        composeRule.onNodeWithTag("victory_replay_chapter_button").assertIsDisplayed().performClick()
        assertTrue(replayClicked)

        composeRule.onNodeWithTag("victory_return_command_button").assertIsDisplayed().performClick()
        assertTrue(returnClicked)
    }

    @Test
    fun chapterVictoryOverlay_chapter6_showsCampaignCompleteAndHidesNextChapter() {
        var endlessClicked = false

        composeRule.setContent {
            AtomStrikeTheme {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color(0xFF141E30), Color(0xFF0A111D)))),
                ) {
                    ChapterVictoryOverlay(
                        hud =
                            GameHudState(
                                phase = GamePhase.CHAPTER_VICTORY,
                                selectedMap = BattleMap.NEO_MOSCOW,
                                difficulty = DifficultyMode.HARDCORE,
                                wave = 6,
                                score = 18450,
                                kills = 164,
                                storyChapterNumber = 6,
                                storyChapterCodeName = "IRON WINTER",
                                storyChapterTargetWaves = 6,
                                storyChapterRewardAlloy = 900,
                                storyChapterCleared = true,
                            ),
                        onNextChapter = {},
                        onContinueEndless = { endlessClicked = true },
                        onReplayChapter = {},
                        onReturnMenu = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("chapter_victory_card").assertIsDisplayed()
        composeRule.onNodeWithText("CHAPTER 6 CLEARED").assertIsDisplayed()
        composeRule.onNodeWithText("+900 ALLOY").assertIsDisplayed()
        composeRule.onNodeWithTag("chapter_victory_campaign_complete").assertIsDisplayed()
        composeRule.onNodeWithText("CAMPAIGN COMPLETE").assertIsDisplayed()
        composeRule.onNodeWithTag("victory_next_chapter_button").assertDoesNotExist()
        composeRule.onNodeWithTag("chapter_victory_next_preview").assertDoesNotExist()

        maybeSaveScreenshot("chapter_victory_ch6.png", isDialogModal = true)

        composeRule.onNodeWithTag("victory_continue_endless_button").assertIsDisplayed().performClick()
        assertTrue(endlessClicked)
    }

    @Test
    fun combatHud_displaysStoryProgressBeforeClearAndHidesAfterEndlessContinuation() {
        val hudState =
            androidx.compose.runtime.mutableStateOf(
                GameHudState(
                    phase = GamePhase.PLAYING,
                    selectedMap = BattleMap.CAIRO,
                    wave = 2,
                    storyChapterNumber = 1,
                    storyChapterCodeName = "DESERT SIEGE",
                    storyChapterTargetWaves = 3,
                    storyChapterRewardAlloy = 250,
                    storyChapterCleared = false,
                ),
            )

        composeRule.setContent {
            AtomStrikeTheme {
                Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0B1422))) {
                    CombatHud(
                        hud = hudState.value,
                        sfxEnabled = true,
                        onPause = {},
                        onToggleSfx = {},
                        onFireSuperweapon = {},
                        onSelectWarhead = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("hud_story_progress").assertIsDisplayed()
        composeRule.onNodeWithText("CH 1 · WAVE 2/3").assertIsDisplayed()

        // Transition to Endless continuation (Wave 4 after chapter clear)
        hudState.value =
            hudState.value.copy(
                wave = 4,
                storyChapterCleared = true,
            )
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hud_story_progress").assertDoesNotExist()
        composeRule.onNodeWithText("WAVE 4").assertIsDisplayed()
    }

    @Test
    fun mapsOverlay_storyTabPreviewsWithoutAutoLaunchHandlesLockedChaptersAndHonorsInitialTab() {
        var selectedEndlessMap = BattleMap.NEW_YORK
        val previewedMaps = mutableListOf<BattleMap>()
        var launchedChapter = -1

        composeRule.setContent {
            AtomStrikeTheme {
                Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0B1422))) {
                    MapsOverlay(
                        selectedMap = selectedEndlessMap,
                        highestStoryChapterUnlocked = 2,
                        completedStoryChapters = setOf(1),
                        initialTab = 0,
                        onSelectMap = { selectedEndlessMap = it },
                        onPreviewMap = { previewedMaps.add(it) },
                        onLaunchStoryChapter = { launchedChapter = it },
                        onDeployNow = {},
                        onClose = {},
                    )
                }
            }
        }

        // Story tab is active by default and displays chapter metadata
        composeRule.onNodeWithTag("maps_filter_story").assertIsDisplayed()
        composeRule.onNodeWithTag("story_chapter_card_2").assertIsDisplayed().performClick()
        assertEquals(-1, launchedChapter)
        assertEquals(BattleMap.NEW_YORK, selectedEndlessMap)
        assertTrue(previewedMaps.contains(BattleMap.TOKYO))
        composeRule.onNodeWithText("LAUNCH CH 2 · TOKYO").assertIsDisplayed()
        composeRule.onNodeWithTag("maps_deploy_button").assertIsEnabled()

        maybeSaveScreenshot("maps_story_preview.png", isDialogModal = true)

        // Tap locked Chapter 5 -> shows lock reason, disables deploy CTA, never mutates selectedEndlessMap
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("story_chapter_card_5"))
        composeRule.onNodeWithTag("story_chapter_card_5").performClick()
        assertEquals(-1, launchedChapter)
        assertEquals(BattleMap.NEW_YORK, selectedEndlessMap)
        composeRule.onNodeWithTag("story_chapter_lock_reason_5", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("maps_deploy_button").assertIsNotEnabled()

        // Select unlocked Chapter 2 and deploy via pinned CTA
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("story_chapter_card_2"))
        composeRule.onNodeWithTag("story_chapter_card_2").performClick()
        composeRule.onNodeWithTag("maps_deploy_button").assertIsEnabled().performClick()
        assertEquals(2, launchedChapter)
    }

    @Test
    fun mapsOverlay_initialTab1_opensDirectlyToCitiesTab() {
        composeRule.setContent {
            AtomStrikeTheme {
                Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0B1422))) {
                    MapsOverlay(
                        selectedMap = BattleMap.LONDON,
                        highestStoryChapterUnlocked = 3,
                        completedStoryChapters = setOf(1, 2),
                        initialTab = 1,
                        onSelectMap = {},
                        onLaunchStoryChapter = {},
                        onDeployNow = {},
                        onClose = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("DEPLOY TO LONDON").assertIsDisplayed()
        composeRule.onNodeWithTag("maps_reroll_district_button").assertIsDisplayed()
        composeRule.onNodeWithTag("story_chapter_card_1").assertDoesNotExist()
    }
}

package com.example.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.DifficultyMode
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.ui.theme.AtomStrikeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
@Config(sdk = [36], qualifiers = "w892dp-h412dp-land-xxhdpi")
class StoryModeExperienceTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun maybeCaptureScreenshot(propertyName: String) {
        val path = System.getenv(propertyName) ?: System.getProperty(propertyName)
        if (path.isNullOrBlank()) return
        composeRule.waitForIdle()
        Thread.sleep(200L)
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            val activityRoot = composeRule.activity.window.decorView
            val roots =
                runCatching {
                    val wmGlobalClass = Class.forName("android.view.WindowManagerGlobal")
                    val instance = wmGlobalClass.getMethod("getInstance").invoke(null)
                    val viewsField = wmGlobalClass.getDeclaredField("mViews")
                    viewsField.isAccessible = true
                    @Suppress("UNCHECKED_CAST")
                    (viewsField.get(instance) as? List<View>)
                        ?.filter { it.isShown && it.width > 0 && it.height > 0 }
                        .orEmpty()
                }.getOrDefault(emptyList())
                    .ifEmpty { listOf(activityRoot) }

            val width = roots.maxOf { it.width }.coerceAtLeast(activityRoot.width)
            val height = roots.maxOf { it.height }.coerceAtLeast(activityRoot.height)
            if (width > 0 && height > 0) {
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                val loc = IntArray(2)
                roots.forEach { view ->
                    view.getLocationOnScreen(loc)
                    canvas.save()
                    canvas.translate(loc[0].toFloat(), loc[1].toFloat())
                    view.draw(canvas)
                    canvas.restore()
                }
                FileOutputStream(File(path)).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
        }
    }

    @Test
    fun storyVictoryOverlay_chapter1FirstClear_rendersStatsRewardAndTriggersCallbacks() {
        var nextClicks = 0
        var endlessClicks = 0
        var menuClicks = 0
        var leakedBackdropClick = false

        val hud =
            GameHudState(
                phase = GamePhase.CHAPTER_VICTORY,
                wave = 3,
                score = 18450,
                kills = 64,
                hull = 88f,
                maxHull = 100f,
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
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .testTag("underlying_battlefield")
                                .clickable { leakedBackdropClick = true },
                    )
                    StoryChapterVictoryOverlay(
                        hud = hud,
                        onNextChapter = { nextClicks++ },
                        onContinueEndless = { endlessClicks++ },
                        onReplayChapter = {},
                        onReturnMenu = { menuClicks++ },
                    )
                }
            }
        }

        maybeCaptureScreenshot("captureStoryVictoryCh1Screenshot")

        composeRule.onNodeWithText("CHAPTER 1 CLEARED").assertIsDisplayed()
        composeRule.onNodeWithText("+250 ALLOY · FIRST CLEAR BONUS").assertIsDisplayed()
        composeRule.onNodeWithText("CH 2 NEON MONORAIL").assertIsDisplayed()

        composeRule.onNodeWithTag("victory_next_chapter_button").performClick()
        composeRule.onNodeWithTag("victory_continue_endless_button").performClick()
        composeRule.onNodeWithTag("victory_command_menu_button").performClick()

        assertEquals(1, nextClicks)
        assertEquals(1, endlessClicks)
        assertEquals(1, menuClicks)
        assertFalse(leakedBackdropClick)
    }

    @Test
    fun storyVictoryOverlay_chapter6Replay_showsReplayClearedAndCampaignCompleteWithoutNextButton() {
        val hud =
            GameHudState(
                phase = GamePhase.CHAPTER_VICTORY,
                wave = 5,
                score = 62400,
                kills = 198,
                hull = 72f,
                maxHull = 100f,
                selectedMap = BattleMap.NEO_MOSCOW,
                storyChapterNumber = 6,
                storyChapterCodeName = "IRON WINTER",
                storyChapterTargetWaves = 5,
                storyChapterRewardAlloy = 0,
                storyChapterFirstClear = false,
                nextStoryChapterNumber = null,
            )

        composeRule.setContent {
            AtomStrikeTheme {
                StoryChapterVictoryOverlay(
                    hud = hud,
                    onNextChapter = {},
                    onContinueEndless = {},
                    onReplayChapter = {},
                    onReturnMenu = {},
                )
            }
        }

        maybeCaptureScreenshot("captureStoryVictoryCh6Screenshot")

        composeRule.onNodeWithText("CHAPTER 6 CLEARED").assertIsDisplayed()
        composeRule.onNodeWithText("+0 ALLOY · ALREADY CLAIMED").assertIsDisplayed()
        composeRule.onNodeWithText("CAMPAIGN COMPLETE").assertIsDisplayed()
        composeRule.onNodeWithTag("victory_next_chapter_button").assertDoesNotExist()
        composeRule.onNodeWithTag("victory_continue_endless_button").assertIsDisplayed()
        composeRule.onNodeWithTag("victory_command_menu_button").assertIsDisplayed()
    }

    @Test
    fun combatHud_showsWaveTargetDuringStoryAndPlainWaveInEndlessOrSkirmish() {
        val storyHud =
            GameHudState(
                phase = GamePhase.PLAYING,
                wave = 2,
                selectedMap = BattleMap.NEW_YORK,
                storyChapterNumber = 1,
                storyChapterCodeName = "MIDTOWN BREACH",
                storyChapterTargetWaves = 3,
            )

        composeRule.setContent {
            AtomStrikeTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    CombatHud(
                        hud = storyHud,
                        sfxEnabled = true,
                        onPause = {},
                        onToggleSfx = {},
                        onFireSuperweapon = {},
                        onSelectWarhead = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("CH 1 · WAVE 2/3").assertIsDisplayed()
    }

    @Test
    fun mapsOverlay_storyTab_displaysEnrichedChapterCards() {
        var launchedChapter = -1

        composeRule.setContent {
            AtomStrikeTheme {
                MapsOverlay(
                    selectedMap = BattleMap.NEW_YORK,
                    highestStoryChapterUnlocked = 2,
                    completedStoryChapters = setOf(1),
                    initialTab = 0,
                    onSelectMap = {},
                    onLaunchStoryChapter = { launchedChapter = it },
                    onDeployNow = {},
                    onClose = {},
                )
            }
        }

        maybeCaptureScreenshot("captureMapsStoryTabScreenshot")

        val ch1 =
            com.example.data.StoryCampaignCatalog.chapters
                .first()
        composeRule.onNodeWithText("CH 1 · ${ch1.codeName}", useUnmergedTree = true).assertIsDisplayed()
        composeRule
            .onNodeWithText(
                "${ch1.map.shortName.uppercase(java.util.Locale.getDefault())} · ${ch1.subtitle}",
                useUnmergedTree = true,
            ).assertIsDisplayed()
        composeRule.onAllNodesWithText("${ch1.targetWaves} WAVES", useUnmergedTree = true).onFirst().assertIsDisplayed()
        composeRule
            .onNodeWithText(ch1.featuredEnemy.label.uppercase(java.util.Locale.getDefault()), useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("+${ch1.rewardAlloy} ALLOY", useUnmergedTree = true).assertExists()

        composeRule.onNodeWithTag("story_chapter_card_1").performClick()
        composeRule.onNodeWithTag("maps_deploy_button").performClick()
        assertEquals(1, launchedChapter)
    }

    @Test
    fun titleOverlay_displaysStoryDockButtonWithProgressBadgeAndOpensStory() {
        var openedStory = false
        val profile =
            CareerProfile(
                completedStoryChaptersCsv = "1,2",
                highestStoryChapterUnlocked = 3,
            )

        composeRule.setContent {
            AtomStrikeTheme {
                TitleOverlay(
                    profile = profile,
                    selectedMap = BattleMap.TOKYO,
                    selectedDifficulty = DifficultyMode.STANDARD,
                    onSelectDifficulty = {},
                    onPlayNow = {},
                    onOpenMaps = {},
                    onOpenStory = { openedStory = true },
                    onOpenArmory = {},
                    onOpenCodex = {},
                    onOpenLeaderboard = {},
                    onToggleSfx = {},
                    onToggleHaptics = {},
                )
            }
        }

        maybeCaptureScreenshot("captureTitleStoryCtaScreenshot")

        composeRule.onNodeWithTag("story_button").assertIsDisplayed()
        composeRule.onNodeWithTag("story_progress_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("2/6", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("story_button").performClick()
        assertTrue(openedStory)
    }
}

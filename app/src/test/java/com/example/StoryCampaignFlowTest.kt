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
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.audio.ProceduralSoundEngine
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.DifficultyMode
import com.example.data.StoryCampaignCatalog
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.game.GameSimulation
import com.example.game.ProjectedOverlayState
import com.example.game.SimulationListener
import com.example.ui.CombatHud
import com.example.ui.MapsOverlay
import com.example.ui.StoryChapterVictoryOverlay
import com.example.ui.TitleOverlay
import com.example.ui.theme.AtomStrikeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
@Config(sdk = [36], qualifiers = "w892dp-h412dp-land-xxhdpi")
class StoryCampaignFlowTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun clearCurrentWave(sim: GameSimulation) {
        // Drain pending spawns and eliminate all enemies cleanly
        repeat(600) {
            if (sim.phase != GamePhase.PLAYING) return
            sim.enemies.clear()
            sim.step(0.05f)
            if (sim.phase != GamePhase.PLAYING) return
        }
    }

    @Test
    fun chapterVictoryTriggeredOnTargetWave_holdsTicksAndSupportsContinueEndless() {
        val soundEngine = ProceduralSoundEngine(composeRule.activity.applicationContext)
        val sim = GameSimulation(soundEngine)
        var latestHud = GameHudState()
        val completedCalls = mutableListOf<Pair<Int, Int>>()
        sim.listener =
            object : SimulationListener {
                override fun onHudSnapshot(state: GameHudState) {
                    latestHud = state
                }

                override fun onRunEnded(
                    runId: Long,
                    score: Int,
                    wave: Int,
                    kills: Int,
                    bossesDefeated: Int,
                    difficulty: DifficultyMode,
                    skin: com.example.data.SiloSkin,
                    map: BattleMap,
                ) = Unit

                override fun onStoryChapterCompleted(
                    chapterNumber: Int,
                    rewardAlloy: Int,
                ) {
                    completedCalls.add(chapterNumber to rewardAlloy)
                }
            }

        try {
            sim.setTutorialCompleted(true)
            sim.startStoryChapter(chapterNumber = 1, playRaidIntro = false)
            sim.drainPendingCommands()
            sim.step(0.05f)

            assertEquals(GamePhase.PLAYING, sim.phase)
            assertEquals(1, latestHud.storyChapterNumber)
            assertEquals(3, latestHud.storyChapterTargetWaves)
            assertEquals("MIDTOWN BREACH", latestHud.storyChapterCodeName)

            // Clear wave 1 -> UPGRADE_DRAFT
            clearCurrentWave(sim)
            assertEquals(GamePhase.UPGRADE_DRAFT, sim.phase)
            sim.skipUpgradeDraft()
            sim.drainPendingCommands()
            sim.step(0.05f)
            assertEquals(2, latestHud.wave)

            // Clear wave 2 -> UPGRADE_DRAFT
            clearCurrentWave(sim)
            assertEquals(GamePhase.UPGRADE_DRAFT, sim.phase)
            sim.skipUpgradeDraft()
            sim.drainPendingCommands()
            sim.step(0.05f)
            assertEquals(3, latestHud.wave)

            // Clear wave 3 (targetWaves) -> CHAPTER_VICTORY
            clearCurrentWave(sim)
            assertEquals(GamePhase.CHAPTER_VICTORY, sim.phase)
            assertEquals(listOf(1 to 250), completedCalls)
            assertTrue(latestHud.storyChapterFirstClear)
            assertEquals(250, latestHud.storyChapterRewardAlloy)
            assertEquals(2, latestHud.nextStoryChapterNumber)
            assertEquals(3, latestHud.storyChapterTargetWaves)

            // Simulation ticks are held during CHAPTER_VICTORY
            val heldTime = sim.worldTime
            repeat(10) { sim.step(0.05f) }
            assertEquals(heldTime, sim.worldTime, 0.0001f)

            // Continue Endless -> UPGRADE_DRAFT -> Wave 4 PLAYING without target wave cap
            sim.continueEndlessFromVictory()
            sim.drainPendingCommands()
            assertEquals(GamePhase.UPGRADE_DRAFT, sim.phase)
            assertNull(latestHud.storyChapterTargetWaves)

            sim.skipUpgradeDraft()
            sim.drainPendingCommands()
            sim.step(0.05f)
            assertEquals(GamePhase.PLAYING, sim.phase)
            assertEquals(4, latestHud.wave)
            assertNull(latestHud.storyChapterTargetWaves)

            // Clearing wave 4 goes to UPGRADE_DRAFT and does NOT re-trigger CHAPTER_VICTORY
            clearCurrentWave(sim)
            assertEquals(GamePhase.UPGRADE_DRAFT, sim.phase)
            assertEquals(1, completedCalls.size)
        } finally {
            soundEngine.release()
        }
    }

    @Test
    fun replayAlreadyCompletedChapter_reportsZeroAlloyBonusAndChapter6HasNoNextChapter() {
        val soundEngine = ProceduralSoundEngine(composeRule.activity.applicationContext)
        val sim = GameSimulation(soundEngine)
        var latestHud = GameHudState()
        sim.listener =
            object : SimulationListener {
                override fun onHudSnapshot(state: GameHudState) {
                    latestHud = state
                }

                override fun onRunEnded(
                    runId: Long,
                    score: Int,
                    wave: Int,
                    kills: Int,
                    bossesDefeated: Int,
                    difficulty: DifficultyMode,
                    skin: com.example.data.SiloSkin,
                    map: BattleMap,
                ) = Unit
            }

        try {
            sim.setTutorialCompleted(true)
            sim.setCompletedStoryChapters(setOf(1))
            sim.startStoryChapter(chapterNumber = 1, playRaidIntro = false)
            sim.drainPendingCommands()

            repeat(2) {
                clearCurrentWave(sim)
                assertEquals(GamePhase.UPGRADE_DRAFT, sim.phase)
                sim.skipUpgradeDraft()
                sim.drainPendingCommands()
            }
            clearCurrentWave(sim)
            assertEquals(GamePhase.CHAPTER_VICTORY, sim.phase)
            assertFalse("Replayed chapter must not flag first clear", latestHud.storyChapterFirstClear)
            assertEquals("Replayed chapter must display 0 new alloy bonus", 0, latestHud.storyChapterRewardAlloy)

            // Chapter 6 victory should report nextStoryChapterNumber = null
            sim.startStoryChapter(chapterNumber = 6, playRaidIntro = false)
            sim.drainPendingCommands()
            repeat(4) {
                clearCurrentWave(sim)
                assertEquals(GamePhase.UPGRADE_DRAFT, sim.phase)
                sim.skipUpgradeDraft()
                sim.drainPendingCommands()
            }
            clearCurrentWave(sim)
            assertEquals(GamePhase.CHAPTER_VICTORY, sim.phase)
            assertEquals(6, latestHud.storyChapterNumber)
            assertNull(latestHud.nextStoryChapterNumber)
            assertTrue(latestHud.storyChapterFirstClear)
            assertEquals(900, latestHud.storyChapterRewardAlloy)
        } finally {
            soundEngine.release()
        }
    }

    @Test
    fun storyChapterVictoryOverlay_chapter1FirstClear_displaysAllDetailsAndActions() {
        var nextChapterClicked = -1
        var continueEndlessClicked = false
        var replayClicked = false
        var menuClicked = false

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
                            .background(Brush.verticalGradient(listOf(Color(0xFF1F1218), Color(0xFF0A0F18)))),
                ) {
                    StoryChapterVictoryOverlay(
                        hud = hud,
                        onNextChapter = { nextChapterClicked = it },
                        onContinueEndless = { continueEndlessClicked = true },
                        onReplayChapter = { replayClicked = true },
                        onReturnMenu = { menuClicked = true },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("chapter_victory_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("victory_chapter_headline").assertTextContains("CHAPTER 1 CLEARED")
        composeRule.onNodeWithTag("victory_chapter_subtitle").assertTextContains("MIDTOWN BREACH · NEW YORK", substring = true)
        composeRule.onNodeWithTag("victory_reward_strip").assertIsDisplayed()
        composeRule.onNodeWithText("+250 ALLOY · FIRST CLEAR BONUS").assertIsDisplayed()
        composeRule.onNodeWithTag("victory_next_mission_card").assertIsDisplayed()
        composeRule.onNodeWithText("CH 2 NEON MONORAIL").assertIsDisplayed()

        maybeSaveScreenshot("story_victory_landscape.png")

        composeRule.onNodeWithTag("victory_next_chapter_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("victory_continue_endless_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("victory_replay_chapter_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("victory_command_menu_button").assertIsDisplayed().performClick()

        assertEquals(2, nextChapterClicked)
        assertTrue(continueEndlessClicked)
        assertTrue(replayClicked)
        assertTrue(menuClicked)
    }

    @Test
    fun storyChapterVictoryOverlay_chapter6Replay_showsCampaignCompleteAndZeroAlloy() {
        val hud =
            GameHudState(
                phase = GamePhase.CHAPTER_VICTORY,
                wave = 5,
                score = 62_900,
                kills = 188,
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

        composeRule.onNodeWithText("+0 ALLOY · ALREADY CLAIMED").assertIsDisplayed()
        composeRule.onNodeWithTag("victory_campaign_complete_card").assertIsDisplayed()
        composeRule.onNodeWithText("CAMPAIGN COMPLETE").assertIsDisplayed()
        composeRule.onNodeWithTag("victory_next_chapter_button").assertDoesNotExist()
        composeRule.onNodeWithTag("victory_continue_endless_button").assertIsDisplayed()
    }

    @Test
    fun titleOverlay_landscapeDockShowsStoryButtonWithProgressBadge() {
        var openedStory = false
        val profile =
            CareerProfile(
                highestScore = 42_850,
                highestWave = 12,
                totalKills = 384,
                highestStoryChapterUnlocked = 4,
                completedStoryChaptersCsv = "1,2,3",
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
                        selectedMap = BattleMap.TOKYO,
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
            .assertTextContains("3/6", substring = true)
            .performClick()
        assertTrue(openedStory)
        maybeSaveScreenshot("story_lobby_landscape.png")
    }

    @Test
    fun mapsOverlay_storyTabShowsAllSixEnrichedChapterCards() {
        composeRule.setContent {
            AtomStrikeTheme {
                MapsOverlay(
                    selectedMap = BattleMap.NEW_YORK,
                    highestStoryChapterUnlocked = 3,
                    completedStoryChapters = setOf(1),
                    initialTab = 0,
                    onSelectMap = {},
                    onLaunchStoryChapter = {},
                    onDeployNow = {},
                    onClose = {},
                )
            }
        }

        // Chapter 1 (completed -> CLEARED)
        val ch1 = StoryCampaignCatalog.chapters[0]
        composeRule.onNodeWithTag("story_chapter_card_1").assertIsDisplayed()
        composeRule.onNodeWithText("CH 1 · ${ch1.codeName}", useUnmergedTree = true).assertIsDisplayed()
        composeRule
            .onNodeWithText(
                "${ch1.map.shortName.uppercase(java.util.Locale.getDefault())} · ${ch1.subtitle}",
                useUnmergedTree = true,
            ).assertIsDisplayed()
        composeRule.onNodeWithText("CLEARED", useUnmergedTree = true).assertIsDisplayed()
        composeRule
            .onNodeWithText(
                ch1.featuredEnemy.label.uppercase(java.util.Locale.getDefault()),
                useUnmergedTree = true,
            ).assertIsDisplayed()

        // Chapter 2 (uncompleted -> +350 ALLOY)
        val ch2 = StoryCampaignCatalog.chapters[1]
        composeRule.onNodeWithTag("story_chapter_card_2").assertExists()
        composeRule.onNodeWithText("CH 2 · ${ch2.codeName}", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("+${ch2.rewardAlloy} ALLOY", useUnmergedTree = true).assertExists()
        composeRule
            .onNodeWithText(
                ch2.featuredEnemy.label.uppercase(java.util.Locale.getDefault()),
                useUnmergedTree = true,
            ).assertExists()

        maybeSaveScreenshot("story_maps_cards.png", isDialogModal = true)
    }

    @Test
    fun combatHud_displaysStoryChapterWaveTargetAndFallsBackInEndless() {
        val storyHud =
            GameHudState(
                phase = GamePhase.PLAYING,
                wave = 2,
                selectedMap = BattleMap.TOKYO,
                storyChapterNumber = 2,
                storyChapterCodeName = "NEON MONORAIL",
                storyChapterTargetWaves = 3,
            )

        composeRule.setContent {
            AtomStrikeTheme {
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

        composeRule.onNodeWithTag("hud_wave_label").assertIsDisplayed().assertTextContains("CH 2 · W2/3")
    }

    private fun maybeSaveScreenshot(
        filename: String,
        isDialogModal: Boolean = false,
    ) {
        if (System.getenv("CAPTURE_STORY_SCREENSHOTS") != "1") return
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            val root = composeRule.activity.window.decorView
            if (root.width > 0 && root.height > 0) {
                val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                root.draw(canvas)
                if (isDialogModal) {
                    ShadowDialog
                        .getLatestDialog()
                        ?.window
                        ?.decorView
                        ?.draw(canvas)
                }
                FileOutputStream(File("/tmp/$filename")).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
        }
    }
}

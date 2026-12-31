package com.example.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.DefenseShip
import com.example.data.DifficultyMode
import com.example.data.RunCheckpoint
import com.example.data.SiloSkin
import com.example.data.WarheadMode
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
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi")
class TitleOverlayCheckpointUiTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun sampleCheckpoint(): RunCheckpoint =
        RunCheckpoint(
            map = BattleMap.TOKYO,
            skin = SiloSkin.DESERT_VANGUARD,
            difficulty = DifficultyMode.HARDCORE,
            warheadMode = WarheadMode.THERMOBARIC,
            wave = 7,
            score = 14250,
            kills = 120,
            bossesDefeated = 1,
            hull = 90f,
            maxHull = 100f,
            shield = 80f,
            maxShield = 100f,
            empCharge = 50f,
            laserCharge = 70f,
            nukeCharge = 100f,
            upgradeStacks = emptyMap(),
            activePhase = GamePhase.PLAYING,
            pendingUpgradeChoices = emptyList(),
        )

    @Test
    fun `TitleOverlay shows PLAY NOW when no checkpoint exists`() {
        var playClicks = 0
        composeRule.setContent {
            AtomStrikeTheme {
                TitleOverlay(
                    profile = CareerProfile(highestScore = 48920, highestWave = 12, totalKills = 412),
                    selectedMap = BattleMap.TOKYO,
                    selectedDifficulty = DifficultyMode.STANDARD,
                    savedCheckpoint = null,
                    onSelectDifficulty = {},
                    onPlayNow = { playClicks++ },
                    onResumeRun = {},
                    onOpenMaps = {},
                    onOpenArmory = {},
                    onOpenCodex = {},
                    onOpenLeaderboard = {},
                    onToggleSfx = {},
                    onToggleHaptics = {},
                )
            }
        }

        composeRule.onNodeWithTag("play_now_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("resume_run_button").assertDoesNotExist()
        composeRule.onNodeWithTag("new_run_button").assertDoesNotExist()
        composeRule.onNodeWithTag("saved_run_pill").assertDoesNotExist()
        assertEquals(1, playClicks)
    }

    @Test
    fun `TitleOverlay shows saved-run pill, RESUME WAVE 7, and NEW RUN when checkpoint exists`() {
        var resumeClicks = 0
        var newRunClicks = 0
        val checkpoint =
            RunCheckpoint(
                map = BattleMap.TOKYO,
                skin = SiloSkin.DESERT_VANGUARD,
                difficulty = DifficultyMode.HARDCORE,
                warheadMode = WarheadMode.THERMOBARIC,
                wave = 7,
                score = 14250,
                kills = 120,
                bossesDefeated = 1,
                hull = 90f,
                maxHull = 100f,
                shield = 80f,
                maxShield = 100f,
                empCharge = 50f,
                laserCharge = 70f,
                nukeCharge = 100f,
                upgradeStacks = emptyMap(),
                activePhase = GamePhase.PLAYING,
                pendingUpgradeChoices = emptyList(),
                selectedShip = DefenseShip.VALKYRIE_GUNSHIP,
                storyChapterNumber = 2,
            )

        composeRule.setContent {
            AtomStrikeTheme {
                TitleOverlay(
                    profile = CareerProfile(highestScore = 48920, highestWave = 12, totalKills = 412),
                    selectedMap = BattleMap.TOKYO,
                    selectedDifficulty = DifficultyMode.HARDCORE,
                    savedCheckpoint = checkpoint,
                    onSelectDifficulty = {},
                    onPlayNow = { newRunClicks++ },
                    onResumeRun = { resumeClicks++ },
                    onOpenMaps = {},
                    onOpenArmory = {},
                    onOpenCodex = {},
                    onOpenLeaderboard = {},
                    onToggleSfx = {},
                    onToggleHaptics = {},
                )
            }
        }

        composeRule.onNodeWithTag("play_now_button").assertDoesNotExist()
        composeRule
            .onNodeWithTag("resume_run_button")
            .assertIsDisplayed()
            .assertTextContains("RESUME WAVE 7", substring = true)
            .performClick()
        composeRule
            .onNodeWithTag("new_run_button")
            .assertIsDisplayed()
            .performClick()

        composeRule.onNodeWithTag("title_menu_drawer_button").assertIsDisplayed().performClick()
        composeRule
            .onNodeWithTag("saved_run_pill")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("STORY CH. 2", substring = true)
            .assertTextContains("VALKYRIE GUNSHIP", substring = true)
            .assertTextContains("WAVE 7", substring = true)
            .assertTextContains("14,250", substring = true)

        assertEquals(1, resumeClicks)
        assertEquals(1, newRunClicks)
    }

    @Test
    fun `OverwriteCheckpointDialog invokes confirm and dismiss callbacks`() {
        var confirmed = 0
        var dismissed = 0
        val checkpoint =
            RunCheckpoint(
                map = BattleMap.TOKYO,
                skin = SiloSkin.DESERT_VANGUARD,
                difficulty = DifficultyMode.HARDCORE,
                warheadMode = WarheadMode.THERMOBARIC,
                wave = 7,
                score = 14250,
                kills = 120,
                bossesDefeated = 1,
                hull = 90f,
                maxHull = 100f,
                shield = 80f,
                maxShield = 100f,
                empCharge = 50f,
                laserCharge = 70f,
                nukeCharge = 100f,
                upgradeStacks = emptyMap(),
                activePhase = GamePhase.PLAYING,
                pendingUpgradeChoices = emptyList(),
            )

        composeRule.setContent {
            AtomStrikeTheme {
                OverwriteCheckpointDialog(
                    checkpoint = checkpoint,
                    onConfirm = { confirmed++ },
                    onDismiss = { dismissed++ },
                )
            }
        }

        composeRule.onNodeWithTag("overwrite_checkpoint_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("cancel_new_run_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("confirm_new_run_button").assertIsDisplayed().performClick()

        assertEquals(1, dismissed)
        assertEquals(1, confirmed)
    }

    @Test
    fun `OverwriteCheckpointDialog displays queued target callout for all four deploy modes`() {
        var pendingLaunch by mutableStateOf<PendingRunLaunch>(
            PendingRunLaunch.Standard(map = BattleMap.TOKYO),
        )

        composeRule.setContent {
            AtomStrikeTheme {
                OverwriteCheckpointDialog(
                    checkpoint = sampleCheckpoint(),
                    pendingLaunch = pendingLaunch,
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }

        composeRule
            .onNodeWithTag("overwrite_checkpoint_queued_target")
            .assertIsDisplayed()
            .assertTextContains("TOKYO", substring = true)
            .assertTextContains("STANDARD DEPLOYMENT", substring = true)

        pendingLaunch =
            PendingRunLaunch.StoryChapter(
                chapterNumber = 2,
                codeName = "NEON MONORAIL",
                map = BattleMap.TOKYO,
            )
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag("overwrite_checkpoint_queued_target")
            .assertTextContains("CHAPTER 2", substring = true)
            .assertTextContains("NEON MONORAIL", substring = true)

        pendingLaunch =
            PendingRunLaunch.DailyOperation(
                codeName = "OPERATION IRON SKY",
                map = BattleMap.LONDON,
            )
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag("overwrite_checkpoint_queued_target")
            .assertTextContains("DAILY OP", substring = true)
            .assertTextContains("OPERATION IRON SKY", substring = true)

        pendingLaunch =
            PendingRunLaunch.HangarShip(
                ship = DefenseShip.VALKYRIE_GUNSHIP,
                map = BattleMap.TOKYO,
            )
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag("overwrite_checkpoint_queued_target")
            .assertTextContains(DefenseShip.VALKYRIE_GUNSHIP.displayName.uppercase(), substring = true)
            .assertTextContains("TOKYO", substring = true)
    }

    @Test
    fun `OverwriteCheckpointDialog stacks above MapsOverlay and preserves MapsOverlay filter on cancel`() {
        var pendingLaunch by mutableStateOf<PendingRunLaunch?>(null)
        var confirmedCount = 0

        composeRule.setContent {
            AtomStrikeTheme {
                MapsOverlay(
                    selectedMap = BattleMap.TOKYO,
                    onSelectMap = {},
                    onDeployNow = {
                        pendingLaunch = PendingRunLaunch.Standard(map = BattleMap.TOKYO)
                    },
                    onClose = {},
                )
                val queued = pendingLaunch
                if (queued != null) {
                    OverwriteCheckpointDialog(
                        checkpoint = sampleCheckpoint(),
                        pendingLaunch = queued,
                        onConfirm = {
                            confirmedCount++
                            pendingLaunch = null
                        },
                        onDismiss = { pendingLaunch = null },
                    )
                }
            }
        }

        // Switch MapsOverlay to WILDS filter before triggering Deploy
        composeRule.onNodeWithTag("maps_filter_wilds").performClick()
        composeRule.onNodeWithTag("maps_filter_wilds").assertIsSelected()
        composeRule.onNodeWithTag("maps_deploy_button").performClick()
        composeRule.waitForIdle()

        // OverwriteCheckpointDialog opens in a second Dialog window stacked above MapsOverlay
        composeRule.onNodeWithTag("overwrite_checkpoint_dialog").assertIsDisplayed()
        composeRule
            .onNodeWithTag("overwrite_checkpoint_queued_target")
            .assertIsDisplayed()
            .assertTextContains("QUEUED:", substring = true)
        val shownDialogs = ShadowDialog.getShownDialogs().filter { it.isShowing }
        assertTrue("Expected OverwriteCheckpointDialog stacked above MapsOverlay", shownDialogs.size >= 2)

        val screenshotPath = System.getenv("CAPTURE_OVERWRITE_SCREENSHOT")
        if (!screenshotPath.isNullOrBlank()) {
            composeRule.waitForIdle()
            composeRule.runOnUiThread {
                val root = composeRule.activity.window.decorView
                if (root.width > 0 && root.height > 0) {
                    val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    root.draw(canvas)
                    shownDialogs.forEach { dialog ->
                        dialog.window?.decorView?.draw(canvas)
                    }
                    File(screenshotPath).parentFile?.mkdirs()
                    FileOutputStream(File(screenshotPath)).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                }
            }
        }

        // Canceling returns to MapsOverlay with WILDS filter still selected
        composeRule.onNodeWithTag("cancel_new_run_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("overwrite_checkpoint_dialog").assertDoesNotExist()
        composeRule.onNodeWithTag("maps_modal").assertIsDisplayed()
        composeRule.onNodeWithTag("maps_filter_wilds").assertIsSelected()
        assertEquals(0, confirmedCount)
    }
}

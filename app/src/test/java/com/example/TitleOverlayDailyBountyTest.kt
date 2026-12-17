package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.ContractMetricType
import com.example.data.DailyContractRecord
import com.example.data.DailyOpsGenerator
import com.example.data.DefenseShip
import com.example.data.DifficultyMode
import com.example.ui.TitleOverlay
import com.example.ui.theme.AtomStrikeTheme
import org.junit.Assert.assertEquals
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
class TitleOverlayDailyBountyTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun captureWindowToFile(path: String) {
        composeRule.waitForIdle()
        Thread.sleep(250L)
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            val root = composeRule.activity.window.decorView
            if (root.width > 0 && root.height > 0) {
                val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                root.draw(canvas)
                File(path).parentFile?.mkdirs()
                FileOutputStream(File(path)).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
        }
    }

    private fun sampleContracts(epochDay: Long): List<DailyContractRecord> =
        listOf(
            DailyContractRecord(
                id = "${epochDay}_0",
                epochDay = epochDay,
                slotIndex = 0,
                templateId = "INTERCEPT_HOSTILES",
                title = "INTERCEPT 120 HOSTILES",
                metricType = ContractMetricType.KILLS.name,
                targetMapName = null,
                targetValue = 120,
                progress = 120,
                rewardCredits = 100,
                isClaimed = false,
            ),
            DailyContractRecord(
                id = "${epochDay}_1",
                epochDay = epochDay,
                slotIndex = 1,
                templateId = "SURVIVE_WAVE",
                title = "SURVIVE TO WAVE 6",
                metricType = ContractMetricType.WAVE_REACHED.name,
                targetMapName = null,
                targetValue = 6,
                progress = 6,
                rewardCredits = 150,
                isClaimed = true,
            ),
            DailyContractRecord(
                id = "${epochDay}_2",
                epochDay = epochDay,
                slotIndex = 2,
                templateId = "DEFEAT_BOSSES",
                title = "DEFEAT 2 BOSS UNITS",
                metricType = ContractMetricType.BOSSES_DEFEATED.name,
                targetMapName = null,
                targetValue = 2,
                progress = 0,
                rewardCredits = 200,
                isClaimed = false,
            ),
        )

    @Test
    fun titleOverlay_landscape_rendersRpgLobbyBarAndSingleDailyOpsPillWithoutDailyBountyStrip() {
        val epochDay = 20_555L
        var armoryClicks = 0
        var shopClicks = 0
        var dailyOpsClicks = 0
        val profile =
            CareerProfile(
                totalKills = 600,
                totalBossesDefeated = 5,
                highestWave = 10,
                totalRuns = 10,
                alloyBalance = 2_450,
                selectedShipName = DefenseShip.VANGUARD_SILO.name,
                currentStreak = 3,
                lastStreakEpochDay = epochDay - 1L,
                lastStreakRewardClaimedEpochDay = epochDay - 1L,
            )

        composeRule.setContent {
            AtomStrikeTheme {
                TitleOverlay(
                    profile = profile,
                    selectedMap = BattleMap.NEW_YORK,
                    selectedDifficulty = DifficultyMode.STANDARD,
                    atomCores = 85,
                    reducedMotionEnabled = true,
                    dailyContracts = sampleContracts(epochDay),
                    todayEpochDay = epochDay,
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

        val screenshotPath =
            System.getenv("CAPTURE_LOBBY_LANDSCAPE_SCREENSHOT")
                ?: System.getProperty("captureLobbyLandscapeScreenshot")
        if (!screenshotPath.isNullOrBlank()) {
            captureWindowToFile(screenshotPath)
        }

        // Legacy DailyBountyStrip must not exist
        composeRule.onNodeWithTag("daily_bounty_strip").assertDoesNotExist()

        // Unified DailyOpsStatusPill
        composeRule
            .onNodeWithTag("title_daily_ops_pill")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithTag("title_daily_ops_claim_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("STREAK D4", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("OPS 2/3", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(1, dailyOpsClicks)

        // RPG resource bar & equipped ship pills with tap shortcuts
        composeRule.onNodeWithTag("title_rpg_resource_bar").assertIsDisplayed()
        composeRule
            .onNodeWithTag("title_alloy_pill")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithText("2,450 ALLOY", useUnmergedTree = true).assertIsDisplayed()

        composeRule
            .onNodeWithTag("title_cores_pill")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithText("85 CORES", useUnmergedTree = true).assertIsDisplayed()

        composeRule
            .onNodeWithTag("title_equipped_ship_pill")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithText("VANGUARD SILO", useUnmergedTree = true).assertIsDisplayed()

        assertEquals(2, armoryClicks)
        assertEquals(1, shopClicks)

        // Career milestone badge remains active on Leaderboard dock button
        composeRule.onNodeWithTag("scores_milestone_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("8/16", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w640dp-h360dp-land-xxhdpi")
    fun titleOverlay_compactLandscape_rendersRpgLobbyBarAndSingleDailyOpsPillWithoutDailyBountyStrip() {
        val epochDay = 20_555L
        var armoryClicks = 0
        var shopClicks = 0
        val profile =
            CareerProfile(
                alloyBalance = 2_450,
                selectedShipName = DefenseShip.VANGUARD_SILO.name,
                currentStreak = 3,
                lastStreakEpochDay = epochDay - 1L,
                lastStreakRewardClaimedEpochDay = epochDay - 1L,
            )

        composeRule.setContent {
            AtomStrikeTheme {
                TitleOverlay(
                    profile = profile,
                    selectedMap = BattleMap.NEW_YORK,
                    selectedDifficulty = DifficultyMode.STANDARD,
                    atomCores = 85,
                    reducedMotionEnabled = true,
                    dailyContracts = sampleContracts(epochDay),
                    todayEpochDay = epochDay,
                    onSelectDifficulty = {},
                    onPlayNow = {},
                    onOpenDailyOps = {},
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

        val screenshotPath =
            System.getenv("CAPTURE_LOBBY_PORTRAIT_SCREENSHOT")
                ?: System.getProperty("captureLobbyPortraitScreenshot")
        if (!screenshotPath.isNullOrBlank()) {
            captureWindowToFile(screenshotPath)
        }

        composeRule.onNodeWithTag("daily_bounty_strip").assertDoesNotExist()
        composeRule.onNodeWithTag("title_daily_ops_pill").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule
            .onNodeWithTag("title_equipped_ship_pill")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule
            .onNodeWithTag("title_cores_pill")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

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
                    selectedMap = BattleMap.NEW_YORK,
                    selectedDifficulty = DifficultyMode.STANDARD,
                    reducedMotionEnabled = false,
                    dailyContracts = claimedContracts,
                    todayEpochDay = 20_000L,
                    onSelectDifficulty = {},
                    onPlayNow = {},
                    onOpenDailyOps = {},
                    onOpenMaps = {},
                    onOpenArmory = {},
                    onOpenShop = {},
                    onOpenCodex = {},
                    onOpenLeaderboard = {},
                    onToggleSfx = {},
                    onToggleHaptics = {},
                    onToggleReducedMotion = {},
                )
            }
        }

        composeRule.onNodeWithTag("title_daily_ops_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("title_daily_ops_claimed_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("STREAK D5", useUnmergedTree = true).assertIsDisplayed()
    }
}

package com.example.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.DifficultyMode
import com.example.data.SiloSkin
import com.example.data.UpgradeCatalog
import com.example.data.UpgradeId
import com.example.game.DefeatSource
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.monetization.MonetizationUiState
import com.example.monetization.ShopProduct
import com.example.monetization.SkuListing
import com.example.ui.theme.AtomStrikeTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w892dp-h412dp-land-xxhdpi")
class ShopAndRewardedOverlaysTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun captureScreenshotIfRequested(filename: String) {
        val dir = System.getProperty("captureMonetizationScreenshotsDir")
        if (dir.isNullOrBlank()) return
        composeRule.waitForIdle()
        Thread.sleep(150L)
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            val root = composeRule.activity.window.decorView
            if (root.width > 0 && root.height > 0) {
                val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                root.draw(canvas)
                val outFile = File(dir, filename)
                outFile.parentFile?.mkdirs()
                FileOutputStream(outFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
        }
    }

    @Test
    fun shopOverlay_displaysLocalizedPrices_andTriggersPurchaseRestoreAndClose() {
        var purchasedProduct: ShopProduct? = null
        var restoreClicked = false
        var closeClicked = false

        val profile = CareerProfile(atomCoresBalance = 1250)
        val state = MonetizationUiState(
            initialized = true,
            isOnline = true,
            billingReady = true,
            skuListings = MonetizationUiState.defaultSkuListings() + (
                ShopProduct.CORES_1500 to SkuListing(ShopProduct.CORES_1500, "€2.99", true)
            )
        )

        composeRule.setContent {
            AtomStrikeTheme {
                ShopOverlay(
                    profile = profile,
                    monetizationState = state,
                    onPurchase = { purchasedProduct = it },
                    onRestorePurchases = { restoreClicked = true },
                    onClose = { closeClicked = true }
                )
            }
        }

        captureScreenshotIfRequested("shop_overlay.png")

        composeRule.onNodeWithText("SUPPLY SHOP").assertIsDisplayed()
        composeRule.onNodeWithText("1,250 ATOM CORES").assertIsDisplayed()
        composeRule.onNodeWithText("STARTER BUNDLE").assertIsDisplayed()
        composeRule.onNodeWithText("REMOVE ADS PASS").assertIsDisplayed()
        composeRule.onNodeWithText("500 CORES").assertIsDisplayed()
        composeRule.onNodeWithText("1,500 CORES").assertIsDisplayed()
        composeRule.onNodeWithText("€2.99").assertIsDisplayed()
        composeRule.onNodeWithText("5,000 CORES").assertIsDisplayed()
        composeRule.onNodeWithText("ARCTIC TITAN SKIN").assertIsDisplayed()
        composeRule.onNodeWithText("SOLAR VANGUARD PACK").assertIsDisplayed()

        composeRule.onNodeWithTag("shop_buy_starter_bundle").assertIsEnabled().performClick()
        assertEquals(ShopProduct.STARTER_BUNDLE, purchasedProduct)

        composeRule.onNodeWithTag("shop_restore_button").assertIsEnabled().performClick()
        assertTrue(restoreClicked)

        composeRule.onNodeWithTag("shop_close_button").performClick()
        assertTrue(closeClicked)
    }

    @Test
    fun titleOverlay_displaysShopButtonAndAtomCoresPill() {
        var shopOpened = 0
        val profile = CareerProfile(
            highestScore = 52400,
            highestWave = 9,
            totalKills = 340,
            atomCoresBalance = 1250
        )

        composeRule.setContent {
            AtomStrikeTheme {
                TitleOverlay(
                    profile = profile,
                    selectedMap = BattleMap.NEO_TOKYO,
                    selectedDifficulty = DifficultyMode.STANDARD,
                    onSelectDifficulty = {},
                    onPlayNow = {},
                    onOpenMaps = {},
                    onOpenArmory = {},
                    onOpenShop = { shopOpened++ },
                    onOpenCodex = {},
                    onOpenLeaderboard = {},
                    onToggleSfx = {},
                    onToggleHaptics = {}
                )
            }
        }

        captureScreenshotIfRequested("title_overlay_shop.png")

        composeRule.onNodeWithTag("title_cores_pill").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("shop_button").assertIsDisplayed().performClick()
        assertEquals(2, shopOpened)
    }

    @Test
    fun gameOverOverlay_showsRewardedCtasOnline_andDisablesCleanlyOffline() {
        var secondWindClicks = 0
        var doubleCoresClicks = 0
        val profile = CareerProfile(totalKills = 85, highestWave = 5)
        val hud = GameHudState(
            phase = GamePhase.GAME_OVER,
            wave = 5,
            score = 24500,
            kills = 85,
            bossesDefeated = 1,
            peakCombo = 9,
            selectedMap = BattleMap.NEO_TOKYO,
            difficulty = DifficultyMode.STANDARD,
            defeatSource = DefeatSource.COLOSSUS,
            canUseSecondWind = true
        )

        composeRule.setContent {
            AtomStrikeTheme {
                GameOverOverlay(
                    hud = hud,
                    profile = profile,
                    onEquipSkin = {},
                    onRestart = {},
                    onOpenArmory = {},
                    onReturnMenu = {},
                    runCoresEarned = 148,
                    doubleCoresClaimed = false,
                    isOnline = true,
                    secondWindAdReady = true,
                    doubleCoresAdReady = true,
                    onSecondWind = { secondWindClicks++ },
                    onDoubleCores = { doubleCoresClicks++ }
                )
            }
        }

        captureScreenshotIfRequested("gameover_rewarded.png")

        composeRule.onNodeWithTag("gameover_second_wind_button")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        composeRule.onNodeWithTag("gameover_double_cores_button")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()

        assertEquals(1, secondWindClicks)
        assertEquals(1, doubleCoresClicks)
    }

    @Test
    fun gameOverOverlay_offlineDisablesAdsUnlessRemoveAdsOwned() {
        val offlineProfile = CareerProfile(removeAdsOwned = false)
        val hud = GameHudState(
            phase = GamePhase.GAME_OVER,
            wave = 3,
            score = 6200,
            kills = 40,
            canUseSecondWind = true
        )

        composeRule.setContent {
            AtomStrikeTheme {
                GameOverOverlay(
                    hud = hud,
                    profile = offlineProfile,
                    onEquipSkin = {},
                    onRestart = {},
                    onOpenArmory = {},
                    onReturnMenu = {},
                    runCoresEarned = 40,
                    doubleCoresClaimed = false,
                    isOnline = false,
                    secondWindAdReady = false,
                    doubleCoresAdReady = false
                )
            }
        }

        composeRule.onNodeWithTag("gameover_second_wind_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("gameover_double_cores_button").assertIsNotEnabled()
    }

    @Test
    fun upgradeDraftOverlay_showsRewardedRerollWhenFreeRerollsExhausted() {
        var rewardedClicks = 0
        val choices = listOf(
            UpgradeCatalog.all.first { it.id == UpgradeId.REPAIR_NANOBOTS },
            UpgradeCatalog.all.first { it.id == UpgradeId.AEGIS_CAPACITOR },
            UpgradeCatalog.all.first { it.id == UpgradeId.CLUSTER_MUNITIONS }
        )
        val hud = GameHudState(
            phase = GamePhase.UPGRADE_DRAFT,
            wave = 3,
            hull = 68f,
            maxHull = 100f,
            shield = 80f,
            maxShield = 100f,
            upgradeChoices = choices,
            draftRerollsRemaining = 0,
            canRerollDraft = false,
            canUseRewardedDraftReroll = true
        )

        composeRule.setContent {
            AtomStrikeTheme {
                UpgradeDraftOverlay(
                    hud = hud,
                    onPickUpgrade = {},
                    onReroll = {},
                    onSkip = {},
                    removeAdsOwned = false,
                    isOnline = true,
                    rewardedRerollAdReady = true,
                    onRewardedReroll = { rewardedClicks++ }
                )
            }
        }

        captureScreenshotIfRequested("upgrade_draft_rewarded.png")

        composeRule.onNodeWithTag("draft_rewarded_reroll_button")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        composeRule.onNodeWithText("WATCH AD: +1 REROLL").assertIsDisplayed()
        assertEquals(1, rewardedClicks)
    }
}

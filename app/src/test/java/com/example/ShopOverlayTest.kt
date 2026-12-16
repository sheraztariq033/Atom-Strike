package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.CareerProfile
import com.example.data.SiloSkin
import com.example.data.UpgradeCatalog
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.monetization.CloudSyncStatus
import com.example.monetization.DefaultShopCatalog
import com.example.monetization.FeedbackRecoveryAction
import com.example.monetization.MonetizationFeedback
import com.example.monetization.MonetizationUiState
import com.example.monetization.RewardedPlacement
import com.example.ui.GameOverOverlay
import com.example.ui.ShopOverlay
import com.example.ui.UpgradeDraftOverlay
import com.example.ui.theme.AtomStrikeTheme
import org.junit.Assert.assertEquals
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
@Config(sdk = [36], qualifiers = "w1024dp-h600dp-land")
class ShopOverlayTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun shopOverlay_displaysHeroOfferAndSwitchesAcrossAllThreeCatalogTabs() {
        var purchasedProductId: String? = null
        var restoreClicked = false
        val state =
            MonetizationUiState(
                initialized = true,
                isOnline = true,
                isSignedIn = true,
                uid = "pilot-1",
                pilotDisplayName = "PILOT ACCOUNT",
                syncStatus = CloudSyncStatus.CLOUD_SYNCED,
                atomCores = 3400,
                removeAdsOwned = false,
                ownedSkins = emptySet(),
            )

        composeRule.setContent {
            AtomStrikeTheme {
                ShopOverlay(
                    state = state,
                    profile = CareerProfile(),
                    onSignInOrSync = {},
                    onPurchaseProduct = { purchasedProductId = it },
                    onEquipSkin = {},
                    onDismissStatus = {},
                    onClose = {},
                    onRestorePurchases = { restoreClicked = true },
                )
            }
        }

        // Header & Hero strip match approved Stitch design
        composeRule.onNodeWithText("LIVE SUPPLY SHOP").assertIsDisplayed()
        composeRule.onNodeWithText("3,400 ATOM CORES").assertIsDisplayed()
        composeRule.onNodeWithTag("shop_restore_button").assertIsDisplayed().performClick()
        assertTrue(restoreClicked)
        composeRule.onNodeWithText("VANGUARD COMMANDER BUNDLE").assertIsDisplayed()
        composeRule.onNodeWithText("STARTER KIT").assertIsDisplayed()
        composeRule.onNodeWithText("REMOVE ADS PASS").assertIsDisplayed()
        composeRule.onNodeWithText("ELITE ARMOR CRATE").assertIsDisplayed()

        // Switch to ATOM CORES tab
        composeRule.onNodeWithTag("shop_tab_atom_cores").performClick()
        composeRule.onNodeWithText("1,000 ATOM CORES").assertIsDisplayed()
        composeRule.onNodeWithText("5,750 ATOM CORES").assertIsDisplayed()
        composeRule.onNodeWithText("13,000 ATOM CORES").assertIsDisplayed()

        // Switch to SILO SKINS tab and tap purchase
        composeRule.onNodeWithTag("shop_tab_silo_skins").performClick()
        composeRule.onNodeWithText("AEGIS COBALT").assertIsDisplayed()
        composeRule.onNodeWithText("OBSIDIAN STEALTH").assertIsDisplayed()
        composeRule.onNodeWithTag("shop_buy_skin_aegis_cobalt").performClick()
        assertEquals(SiloSkin.ARCTIC_AEGIS.name, purchasedProductId)
    }

    @Test
    fun shopOverlay_displaysRetryRecoveryBannerAndDismissControls() {
        var retried = false
        var dismissed = false
        val state =
            MonetizationUiState(
                initialized = true,
                isOnline = true,
                isSignedIn = true,
                uid = "pilot-1",
                pilotDisplayName = "PILOT ACCOUNT",
                syncStatus = CloudSyncStatus.CLOUD_SYNCED,
                atomCores = 4250,
                shopFeedback =
                    MonetizationFeedback(
                        message = "Purchase could not be completed. Check your connection and try again.",
                        isError = true,
                        recoveryAction = FeedbackRecoveryAction.RETRY,
                        retryProductId = DefaultShopCatalog.PRODUCT_VANGUARD_BUNDLE,
                    ),
            )

        composeRule.setContent {
            AtomStrikeTheme {
                ShopOverlay(
                    state = state,
                    profile = CareerProfile(),
                    onSignInOrSync = {},
                    onPurchaseProduct = {},
                    onEquipSkin = {},
                    onDismissStatus = { dismissed = true },
                    onClose = {},
                    onRestorePurchases = {},
                    onRetryAction = { retried = true },
                )
            }
        }

        val screenshotPath =
            System.getenv("CAPTURE_SHOP_SCREENSHOT")
                ?: System.getProperty("captureShopScreenshot")
        if (!screenshotPath.isNullOrBlank()) {
            composeRule.waitForIdle()
            Thread.sleep(250L)
            composeRule.waitForIdle()
            composeRule.runOnUiThread {
                val root = composeRule.activity.window.decorView
                if (root.width > 0 && root.height > 0) {
                    val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    root.draw(canvas)
                    FileOutputStream(File(screenshotPath)).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                }
            }
        }

        composeRule.onNodeWithTag("shop_status_banner").assertIsDisplayed()
        composeRule.onNodeWithText("RETRY").assertIsDisplayed()
        composeRule.onNodeWithTag("shop_status_action_button").performClick()
        composeRule.onNodeWithTag("shop_status_dismiss_button").performClick()
        assertTrue(retried)
        assertTrue(dismissed)
    }

    @Test
    fun shopOverlay_displaysSignInActionAndBusyProgressIndicators() {
        var signInClicked = false
        val busyState =
            MonetizationUiState(
                initialized = true,
                isOnline = true,
                isSignedIn = false,
                isBusy = true,
                shopFeedback =
                    MonetizationFeedback(
                        message = "Sign in to sync and verify purchases on your account.",
                        isError = true,
                        recoveryAction = FeedbackRecoveryAction.SIGN_IN,
                    ),
            )

        composeRule.setContent {
            AtomStrikeTheme {
                ShopOverlay(
                    state = busyState,
                    profile = CareerProfile(),
                    onSignInOrSync = { signInClicked = true },
                    onPurchaseProduct = {},
                    onEquipSkin = {},
                    onDismissStatus = {},
                    onClose = {},
                )
            }
        }

        composeRule.onNodeWithTag("shop_busy_progress_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("shop_restore_spinner").assertIsDisplayed()
        composeRule.onNodeWithTag("shop_hero_busy_spinner").assertIsDisplayed()
        composeRule.onNodeWithTag("shop_restore_button").assertIsNotEnabled()
        composeRule.onNodeWithText("SIGN IN").assertIsDisplayed()
        assertEquals(false, signInClicked)
    }

    @Test
    fun upgradeDraftOverlay_showsRewardedRerollAndDismissibleBanner() {
        var rewardedClicked = false
        var dismissed = false
        val hud =
            GameHudState(
                phase = GamePhase.UPGRADE_DRAFT,
                wave = 3,
                upgradeChoices = UpgradeCatalog.all.take(3),
                draftRerollsRemaining = 0,
                canRerollDraft = false,
                canUseRewardedReroll = true,
            )

        composeRule.setContent {
            AtomStrikeTheme {
                UpgradeDraftOverlay(
                    hud = hud,
                    onPickUpgrade = {},
                    onReroll = {},
                    onSkip = {},
                    rewardFeedback =
                        MonetizationFeedback(
                            message = "Connect to the internet to claim Bonus Draft Reroll and try again.",
                            isError = true,
                            recoveryAction = FeedbackRecoveryAction.RETRY,
                            retryPlacement = RewardedPlacement.BONUS_DRAFT_REROLL,
                        ),
                    onDismissRewardFeedback = { dismissed = true },
                    onRewardedReroll = { rewardedClicked = true },
                )
            }
        }

        composeRule
            .onNodeWithTag("draft_rewarded_reroll_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithTag("draft_reward_status_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("draft_reward_retry_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("draft_reward_dismiss_button").performScrollTo().performClick()
        assertTrue(rewardedClicked)
        assertTrue(dismissed)
    }

    @Test
    fun gameOverOverlay_showsSecondWindReviveDoubleCoresAndDismissibleBanner() {
        var reviveClicked = false
        var doubleCoresClicked = false
        var dismissed = false
        var retried = false
        val hud =
            GameHudState(
                phase = GamePhase.GAME_OVER,
                wave = 5,
                score = 12_500,
                kills = 48,
                canUseSecondWindRevive = true,
                debriefAtomCoresEarned = 221,
                runId = "run_test_1",
            )

        composeRule.setContent {
            AtomStrikeTheme {
                GameOverOverlay(
                    hud = hud,
                    profile = CareerProfile(),
                    onEquipSkin = {},
                    onRestart = {},
                    onOpenArmory = {},
                    onReturnMenu = {},
                    rewardFeedback =
                        MonetizationFeedback(
                            message = "Reward video could not be played. Please try again.",
                            isError = true,
                            recoveryAction = FeedbackRecoveryAction.RETRY,
                            retryPlacement = RewardedPlacement.SECOND_WIND_REVIVE,
                        ),
                    onDismissRewardFeedback = { dismissed = true },
                    onRetryReward = { retried = true },
                    onSecondWindRevive = { reviveClicked = true },
                    onDoubleDebriefCores = { doubleCoresClicked = true },
                )
            }
        }

        composeRule.onNodeWithTag("gameover_reward_status_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("gameover_reward_retry_button").performClick()
        composeRule.onNodeWithTag("gameover_reward_dismiss_button").performClick()
        composeRule.onNodeWithTag("gameover_second_wind_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("gameover_double_cores_button").assertIsDisplayed().performClick()
        assertTrue(retried)
        assertTrue(dismissed)
        assertTrue(reviveClicked)
        assertTrue(doubleCoresClicked)
    }
}

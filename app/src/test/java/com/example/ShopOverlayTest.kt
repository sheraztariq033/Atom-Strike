package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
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
import com.example.monetization.MonetizationUiState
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
                bonusDraftRerolls = 3,
                removeAdsOwned = false,
                ownedSkins = emptySet(),
            )

        composeRule.setContent {
            AtomStrikeTheme {
                ShopOverlay(
                    state = state,
                    profile = CareerProfile(),
                    onSignInOrSync = {},
                    onRestorePurchases = { restoreClicked = true },
                    onPurchaseProduct = { purchasedProductId = it },
                    onEquipSkin = {},
                    onDismissStatus = {},
                    onClose = {},
                )
            }
        }

        // Header & Hero strip match approved Stitch design
        composeRule.onNodeWithText("LIVE SUPPLY SHOP").assertIsDisplayed()
        composeRule.onNodeWithText("3,400 ATOM CORES").assertIsDisplayed()
        composeRule.onNodeWithTag("shop_bonus_rerolls_pill").assertIsDisplayed()
        composeRule.onNodeWithText("3 REROLLS").assertIsDisplayed()
        composeRule
            .onNodeWithTag("shop_restore_purchases_button")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        assertTrue(restoreClicked)
        composeRule.onNodeWithTag("shop_sign_in_sync_button").assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithTag("shop_close_button").assertIsDisplayed()
        composeRule.onNodeWithText("VANGUARD COMMANDER BUNDLE").assertIsDisplayed()
        composeRule.onNodeWithText("STARTER KIT").assertIsDisplayed()
        composeRule.onNodeWithText("REMOVE ADS PASS").assertIsDisplayed()
        composeRule.onNodeWithText("ELITE ARMOR CRATE").assertIsDisplayed()

        if (System.getenv("CAPTURE_SHOP_SCREENSHOT") == "1") {
            composeRule.waitForIdle()
            composeRule.runOnUiThread {
                val rootView = composeRule.activity.window.decorView
                if (rootView.width > 0 && rootView.height > 0) {
                    val bitmap = Bitmap.createBitmap(rootView.width, rootView.height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    rootView.draw(canvas)
                    FileOutputStream(File("/tmp/shop_overlay_live.png")).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                    bitmap.recycle()
                }
            }
        }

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
    fun upgradeDraftOverlay_showsStarterKitBonusRerollCtaWhenAvailable() {
        var starterRerollClicked = false
        val hud =
            GameHudState(
                phase = GamePhase.UPGRADE_DRAFT,
                wave = 2,
                upgradeChoices = UpgradeCatalog.all.take(3),
                draftRerollsRemaining = 0,
                canRerollDraft = false,
                canUseRewardedReroll = true,
                canUseBonusDraftReroll = true,
            )

        composeRule.setContent {
            AtomStrikeTheme {
                UpgradeDraftOverlay(
                    hud = hud,
                    onPickUpgrade = {},
                    onReroll = {},
                    onSkip = {},
                    bonusDraftRerolls = 3,
                    onUseBonusDraftReroll = { starterRerollClicked = true },
                    onRewardedReroll = {},
                )
            }
        }

        composeRule
            .onNodeWithTag("draft_bonus_reroll_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue(starterRerollClicked)
    }

    @Test
    fun upgradeDraftOverlay_showsRewardedRerollButtonWhenFreeRerollsExhausted() {
        var rewardedClicked = false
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
                    rewardStatusMessage = "Offline — reconnect to verify Bonus Draft Reroll.",
                    isRewardError = true,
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
        assertTrue(rewardedClicked)
    }

    @Test
    fun gameOverOverlay_showsSecondWindReviveAndDoubleCoresPlacements() {
        var reviveClicked = false
        var doubleCoresClicked = false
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
                    onSecondWindRevive = { reviveClicked = true },
                    onDoubleDebriefCores = { doubleCoresClicked = true },
                )
            }
        }

        composeRule.onNodeWithTag("gameover_second_wind_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("gameover_double_cores_button").assertIsDisplayed().performClick()
        assertTrue(reviveClicked)
        assertTrue(doubleCoresClicked)
    }
}

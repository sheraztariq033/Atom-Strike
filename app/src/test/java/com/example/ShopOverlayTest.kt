package com.example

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
import androidx.compose.ui.test.performScrollTo
import com.example.data.CareerProfile
import com.example.data.DefenseShip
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
import com.example.ui.HangarOverlay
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
                removeAdsOwned = true,
                bonusDraftRerolls = 3,
                ownedSkins = setOf(SiloSkin.ARCTIC_AEGIS.name, SiloSkin.OBSIDIAN_STEALTH.name),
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

        // Header, Active Entitlements strip, and Hero strip match approved Stitch design
        composeRule.onNodeWithText("LIVE SUPPLY SHOP").assertIsDisplayed()
        composeRule.onNodeWithText("3,400 ATOM CORES").assertIsDisplayed()
        composeRule.onNodeWithText("SERVER VERIFIED").assertIsDisplayed()
        composeRule.onNodeWithText("FEATURED BUNDLE").assertIsDisplayed()
        composeRule.onNodeWithTag("shop_hero_countdown_icon").assertDoesNotExist()
        composeRule.onNodeWithTag("shop_active_entitlements_strip").assertIsDisplayed()
        composeRule.onNodeWithText("3 READY").assertIsDisplayed()
        composeRule.onNodeWithText("VERIFIED").assertIsDisplayed()
        composeRule.onNodeWithText("2 UNLOCKED").assertIsDisplayed()
        composeRule.onNodeWithTag("shop_bonus_rerolls_pill").assertIsDisplayed()
        composeRule.onNodeWithText("3 REROLLS").assertIsDisplayed()
        composeRule
            .onNodeWithTag("shop_restore_button")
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
        composeRule.onNodeWithText("DRAFT REROLL PACK").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("ALLOY RESERVE PACK").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("shop_buy_pack_alloy_reserve_1500").performScrollTo().performClick()
        assertEquals(com.example.monetization.DefaultShopCatalog.PRODUCT_PACK_ALLOY_RESERVE, purchasedProductId)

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
        composeRule.onNodeWithTag("shop_tab_atom_cores").performScrollTo().performClick()
        composeRule.onNodeWithText("1,000 ATOM CORES").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("5,750 ATOM CORES").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("13,000 ATOM CORES").performScrollTo().assertIsDisplayed()

        // Switch to SILO SKINS tab and tap purchase on both milestone and shop-exclusive unowned skins
        composeRule.onNodeWithTag("shop_tab_silo_skins").performScrollTo().performClick()
        composeRule.onNodeWithText("AEGIS COBALT").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("ORDNANCE HAZARD").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("shop_buy_skin_ordnance_hazard").performScrollTo().performClick()
        assertEquals(SiloSkin.SOLAR_TITAN.name, purchasedProductId)
        composeRule.onNodeWithText("EMERALD VECTOR").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("CRIMSON STRIKE").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("shop_buy_skin_emerald_vector").performScrollTo().performClick()
        assertEquals(SiloSkin.EMERALD_VECTOR.name, purchasedProductId)

        // Switch to SUPPLIES tab and verify Atom Core Alloy Crates & Draft Reroll Pack
        composeRule.onNodeWithTag("shop_tab_supplies").performScrollTo().performClick()
        composeRule.onNodeWithText("ALLOY SUPPLY CRATE").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("HEAVY ALLOY CACHE").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("DRAFT REROLL PACK").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("shop_buy_alloy_supply_crate_500").performScrollTo().performClick()
        assertEquals("atom_alloy_crate_500", purchasedProductId)
    }

    @Test
    fun shopOverlay_neverShowsServerVerifiedWhenOfflineOrGuest_andShowsLiveCountdownWhenExpirySet() {
        val nowMs = 1_700_000_000_000L
        val futureExpiryMs = nowMs + (12L * 60L + 45L) * 60_000L + 10_000L
        val timedCatalog =
            DefaultShopCatalog.config.copy(
                heroOffer =
                    DefaultShopCatalog.config.heroOffer.copy(
                        expiresAtEpochMs = futureExpiryMs,
                    ),
            )
        val offlineState =
            MonetizationUiState(
                initialized = true,
                isOnline = false,
                isSignedIn = false,
                syncStatus = CloudSyncStatus.OFFLINE_CACHE,
                catalog = timedCatalog,
            )

        composeRule.setContent {
            AtomStrikeTheme {
                ShopOverlay(
                    state = offlineState,
                    profile = CareerProfile(),
                    onSignInOrSync = {},
                    onPurchaseProduct = {},
                    onEquipSkin = {},
                    onDismissStatus = {},
                    onClose = {},
                    nowEpochMsProvider = { nowMs },
                )
            }
        }

        composeRule.onNodeWithText("SERVER VERIFIED").assertDoesNotExist()
        composeRule.onNodeWithTag("shop_trust_badge").assertIsDisplayed()
        composeRule.onNodeWithText("LIMITED OFFER · 12H 45M LEFT").assertIsDisplayed()
        composeRule.onNodeWithTag("shop_hero_countdown_icon").assertIsDisplayed()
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
    fun upgradeDraftOverlay_showsStarterKitAndRewardedRerollAndDismissibleBanner() {
        var rewardedClicked = false
        var starterKitClicked = false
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
                    bonusDraftRerolls = 3,
                    onUseBonusDraftReroll = { starterKitClicked = true },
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
            .onNodeWithTag("draft_bonus_reroll_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        composeRule
            .onNodeWithTag("draft_rewarded_reroll_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithTag("draft_reward_status_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("draft_reward_retry_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("draft_reward_dismiss_button").performScrollTo().performClick()
        assertTrue(starterKitClicked)
        assertTrue(rewardedClicked)
        assertTrue(dismissed)
    }

    @Test
    fun upgradeDraftOverlay_showsStarterKitBonusRerollCountAndInvokesCallback() {
        var bonusRerollClicked = false
        val hud =
            GameHudState(
                phase = GamePhase.UPGRADE_DRAFT,
                wave = 2,
                upgradeChoices = UpgradeCatalog.all.take(3),
                draftRerollsRemaining = 1,
                canRerollDraft = true,
                canUseRewardedReroll = false,
            )

        composeRule.setContent {
            AtomStrikeTheme {
                UpgradeDraftOverlay(
                    hud = hud,
                    onPickUpgrade = {},
                    onReroll = {},
                    onSkip = {},
                    bonusDraftRerolls = 3,
                    onUseBonusDraftReroll = { bonusRerollClicked = true },
                )
            }
        }

        composeRule
            .onNodeWithTag("draft_bonus_reroll_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue(bonusRerollClicked)
    }

    @Test
    fun hangarAndGameOverOverlays_unlockAndEquipCloudOwnedSkinsWithoutMilestones() {
        var hangarEquipped: SiloSkin? = null
        val freshProfile = CareerProfile(highestWave = 1, totalBossesDefeated = 0, totalKills = 0)
        val cloudSkins = setOf(SiloSkin.OBSIDIAN_STEALTH.name)

        composeRule.setContent {
            AtomStrikeTheme {
                HangarOverlay(
                    profile = freshProfile,
                    previewedShip = DefenseShip.entries.first(),
                    previewedSkin = SiloSkin.OBSIDIAN_STEALTH,
                    cloudOwnedSkins = cloudSkins,
                    onPreviewShip = {},
                    onUnlockShip = {},
                    onEquipShip = {},
                    onDeployShip = {},
                    onPurchaseUpgrade = {},
                    onPreviewSkin = {},
                    onEquipSkin = { hangarEquipped = it },
                    onClose = {},
                )
            }
        }

        composeRule.onNodeWithTag("paint_locked_hint").assertDoesNotExist()
        composeRule
            .onNodeWithTag("paint_swatch_${SiloSkin.OBSIDIAN_STEALTH.name.lowercase()}")
            .performClick()
        assertEquals(SiloSkin.OBSIDIAN_STEALTH, hangarEquipped)
    }

    @Test
    fun gameOverOverlay_showsSecondWindReviveDoubleCoresCloudSkinEquipAndDismissibleBanner() {
        var reviveClicked = false
        var doubleCoresClicked = false
        var equippedSkin: SiloSkin? = null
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
                    cloudOwnedSkins = setOf(SiloSkin.ARCTIC_AEGIS.name),
                    onEquipSkin = { equippedSkin = it },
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

        composeRule.onNodeWithTag("debrief_locked_skin_${SiloSkin.ARCTIC_AEGIS.name.lowercase()}").assertDoesNotExist()
        composeRule
            .onNodeWithTag("debrief_equip_skin_${SiloSkin.ARCTIC_AEGIS.name.lowercase()}")
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithTag("gameover_reward_status_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("gameover_reward_retry_button").performClick()
        composeRule.onNodeWithTag("gameover_reward_dismiss_button").performClick()
        composeRule.onNodeWithTag("gameover_second_wind_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("gameover_double_cores_button").assertIsDisplayed().performClick()
        assertEquals(SiloSkin.ARCTIC_AEGIS, equippedSkin)
        assertTrue(retried)
        assertTrue(dismissed)
        assertTrue(reviveClicked)
        assertTrue(doubleCoresClicked)
    }
}

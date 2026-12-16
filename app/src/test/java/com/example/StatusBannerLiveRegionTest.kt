package com.example

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.CareerProfile
import com.example.data.UpgradeCatalog
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.monetization.CloudSyncStatus
import com.example.monetization.MonetizationUiState
import com.example.ui.GameOverOverlay
import com.example.ui.RaidIntroOverlay
import com.example.ui.ShopOverlay
import com.example.ui.TacticalStatusBanner
import com.example.ui.UpgradeDraftOverlay
import com.example.ui.theme.AtomStrikeTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1024dp-h600dp-land")
class StatusBannerLiveRegionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun hasLiveRegion(mode: LiveRegionMode): SemanticsMatcher = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, mode)

    private fun hasNoLiveRegion(): SemanticsMatcher = SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion)

    private fun shopUiState(
        statusMessage: String,
        isErrorMessage: Boolean,
    ): MonetizationUiState =
        MonetizationUiState(
            initialized = true,
            isOnline = true,
            isSignedIn = true,
            uid = "pilot-1",
            pilotDisplayName = "PILOT ACCOUNT",
            syncStatus = CloudSyncStatus.CLOUD_SYNCED,
            atomCores = 3400,
            statusMessage = statusMessage,
            isErrorMessage = isErrorMessage,
        )

    @Test
    fun `tactical status banner maps error severity to live region mode and keeps trailing action clickable`() {
        var isError by mutableStateOf(true)
        var actionClicked = false

        composeRule.setContent {
            AtomStrikeTheme {
                TacticalStatusBanner(
                    title = "Sync status",
                    message = if (isError) "Purchase verification failed." else "Cloud inventory synced.",
                    isError = isError,
                    modifier = Modifier.testTag("tactical_banner_under_test"),
                    trailingAction = {
                        Button(
                            onClick = { actionClicked = true },
                            modifier = Modifier.testTag("tactical_banner_action"),
                        ) {
                            Text("Action")
                        }
                    },
                )
            }
        }

        composeRule
            .onNodeWithTag("tactical_banner_under_test")
            .assertIsDisplayed()
            .assert(hasLiveRegion(LiveRegionMode.Assertive))

        composeRule
            .onNodeWithTag("tactical_banner_action")
            .assertIsDisplayed()
            .assertHasClickAction()
            .assert(hasNoLiveRegion())
            .performClick()
        assertTrue(actionClicked)

        isError = false
        composeRule
            .onNodeWithTag("tactical_banner_under_test")
            .assertIsDisplayed()
            .assert(hasLiveRegion(LiveRegionMode.Polite))
    }

    @Test
    fun `shop status banner uses assertive live region on error and keeps dismiss button clickable`() {
        var dismissed = false
        composeRule.setContent {
            AtomStrikeTheme {
                ShopOverlay(
                    state = shopUiState(statusMessage = "Billing service unavailable.", isErrorMessage = true),
                    profile = CareerProfile(),
                    onSignInOrSync = {},
                    onPurchaseProduct = {},
                    onEquipSkin = {},
                    onDismissStatus = { dismissed = true },
                    onClose = {},
                )
            }
        }

        composeRule
            .onNodeWithTag("shop_status_banner")
            .assertIsDisplayed()
            .assertTextContains("Billing service unavailable.")
            .assert(hasLiveRegion(LiveRegionMode.Assertive))

        composeRule
            .onNode(hasContentDescription("CLOSE") and hasParent(hasTestTag("shop_status_banner")))
            .assertIsDisplayed()
            .assertHasClickAction()
            .assert(hasNoLiveRegion())
            .performClick()
        assertTrue("Shop status banner dismiss button must remain independently clickable", dismissed)
    }

    @Test
    fun `shop status banner uses polite live region on non-error confirmation`() {
        composeRule.setContent {
            AtomStrikeTheme {
                ShopOverlay(
                    state = shopUiState(statusMessage = "Starter Kit verified and unlocked.", isErrorMessage = false),
                    profile = CareerProfile(),
                    onSignInOrSync = {},
                    onPurchaseProduct = {},
                    onEquipSkin = {},
                    onDismissStatus = {},
                    onClose = {},
                )
            }
        }

        composeRule
            .onNodeWithTag("shop_status_banner")
            .assertIsDisplayed()
            .assertTextContains("Starter Kit verified and unlocked.")
            .assert(hasLiveRegion(LiveRegionMode.Polite))
    }

    @Test
    fun `graphics recovery banner uses assertive live region while retry button stays independently clickable`() {
        var retried = false
        composeRule.setContent {
            AtomStrikeTheme {
                GraphicsRecoveryBanner(onRetry = { retried = true })
            }
        }

        composeRule
            .onNodeWithTag("graphics_recovery_banner")
            .assertIsDisplayed()
            .assert(hasLiveRegion(LiveRegionMode.Assertive))

        composeRule
            .onNodeWithTag("graphics_recovery_retry_button")
            .assertIsDisplayed()
            .assertHasClickAction()
            .assert(hasNoLiveRegion())
            .performClick()
        assertTrue("Graphics recovery retry button must remain independently clickable", retried)
    }

    @Test
    fun `draft reward status banner uses assertive live region on error and polite on success`() {
        var isRewardError by mutableStateOf(true)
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
                    rewardStatusMessage =
                        if (isRewardError) {
                            "Offline — reconnect to verify Bonus Draft Reroll."
                        } else {
                            "Bonus Draft Reroll granted."
                        },
                    isRewardError = isRewardError,
                    onRewardedReroll = {},
                )
            }
        }

        composeRule
            .onNodeWithTag("draft_reward_status_banner")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(hasLiveRegion(LiveRegionMode.Assertive))

        isRewardError = false
        composeRule
            .onNodeWithTag("draft_reward_status_banner")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(hasLiveRegion(LiveRegionMode.Polite))
    }

    @Test
    fun `game over reward status banner uses assertive live region on error and polite on success`() {
        var isRewardError by mutableStateOf(true)
        val hud =
            GameHudState(
                phase = GamePhase.GAME_OVER,
                wave = 5,
                score = 12_500,
                kills = 48,
                canUseSecondWindRevive = true,
                debriefAtomCoresEarned = 221,
                runId = "run_test_live_region",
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
                    rewardStatusMessage =
                        if (isRewardError) {
                            "Reward verification failed. Try again."
                        } else {
                            "Debrief Atom Cores doubled!"
                        },
                    isRewardError = isRewardError,
                    onSecondWindRevive = {},
                    onDoubleDebriefCores = {},
                )
            }
        }

        composeRule
            .onNodeWithTag("gameover_reward_status_banner")
            .assertIsDisplayed()
            .assert(hasLiveRegion(LiveRegionMode.Assertive))

        isRewardError = false
        composeRule
            .onNodeWithTag("gameover_reward_status_banner")
            .assertIsDisplayed()
            .assert(hasLiveRegion(LiveRegionMode.Polite))
    }

    @Test
    fun `raid intro stage label uses polite live region across stage updates`() {
        var skipped = false
        var stageLabel by mutableStateOf("STAGE 1 • VANGUARD APPROACH")

        composeRule.setContent {
            AtomStrikeTheme {
                RaidIntroOverlay(
                    hud =
                        GameHudState(
                            phase = GamePhase.RAID_INTRO,
                            raidIntroStageLabel = stageLabel,
                            raidIntroProgress = 0.35f,
                        ),
                    onSkip = { skipped = true },
                )
            }
        }

        composeRule
            .onNodeWithTag("raid_intro_stage_label")
            .assertIsDisplayed()
            .assertTextContains("STAGE 1 • VANGUARD APPROACH")
            .assert(hasLiveRegion(LiveRegionMode.Polite))

        stageLabel = "STAGE 2 • DEFENSE BASE ONLINE"
        composeRule
            .onNodeWithTag("raid_intro_stage_label")
            .assertIsDisplayed()
            .assertTextContains("STAGE 2 • DEFENSE BASE ONLINE")
            .assert(hasLiveRegion(LiveRegionMode.Polite))

        composeRule
            .onNodeWithTag("raid_intro_skip_button")
            .assertIsDisplayed()
            .assertHasClickAction()
            .performClick()
        assertTrue(skipped)
    }
}

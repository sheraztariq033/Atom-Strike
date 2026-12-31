package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.DifficultyMode
import com.example.data.EnemyArchetype
import com.example.data.HighScoreRecord
import com.example.data.SiloSkin
import com.example.data.SuperweaponType
import com.example.data.UpgradeCatalog
import com.example.data.UpgradeDefinition
import com.example.data.WarheadMode
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.monetization.CloudSyncStatus
import com.example.monetization.MonetizationFeedback
import com.example.monetization.MonetizationUiState
import com.example.monetization.ShopTab
import com.example.ui.CodexOverlay
import com.example.ui.CombatHud
import com.example.ui.EnemyGalleryContent
import com.example.ui.GameOverOverlay
import com.example.ui.LeaderboardOverlay
import com.example.ui.LocalReducedMotion
import com.example.ui.MapsOverlay
import com.example.ui.PauseOverlay
import com.example.ui.RaidIntroOverlay
import com.example.ui.ShopOverlay
import com.example.ui.TitleOverlay
import com.example.ui.UpgradeDraftOverlay
import com.example.ui.theme.AtomStrikeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi")
class ScalableUiFontScaleTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Composable
    private fun LandscapeScaledHost(
        fontScale: Float,
        content: @Composable () -> Unit,
    ) {
        AtomStrikeTheme {
            CompositionLocalProvider(
                LocalReducedMotion provides true,
                LocalDensity provides Density(density = 2f, fontScale = fontScale),
            ) {
                Box(modifier = Modifier.size(width = 800.dp, height = 360.dp)) {
                    content()
                }
            }
        }
    }

    private fun assertMinTouchHeightByTag(
        tag: String,
        minDp: Dp = 48.dp,
    ): Dp {
        val bounds = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        assertTrue(
            "Expected node '$tag' height (${bounds.height}) >= $minDp",
            bounds.height >= minDp - 0.5.dp,
        )
        return bounds.height
    }

    private fun assertMinTouchHeightByText(
        text: String,
        minDp: Dp = 48.dp,
    ): Dp {
        val bounds = composeRule.onNodeWithText(text).getUnclippedBoundsInRoot()
        assertTrue(
            "Expected text node '$text' height (${bounds.height}) >= $minDp",
            bounds.height >= minDp - 0.5.dp,
        )
        return bounds.height
    }

    @Test
    fun titleOverlay_scalesAndScrollsAt1xAnd2x() {
        var fontScale by mutableFloatStateOf(1.0f)
        var playClicks = 0
        var mapsClicks = 0
        var armoryClicks = 0
        var codexClicks = 0
        var leaderboardClicks = 0
        var selectedDifficulty = DifficultyMode.STANDARD

        composeRule.setContent {
            LandscapeScaledHost(fontScale = fontScale) {
                TitleOverlay(
                    profile = CareerProfile(highestScore = 148_250, highestWave = 14, totalKills = 612),
                    selectedMap = BattleMap.TOKYO,
                    selectedDifficulty = selectedDifficulty,
                    reducedMotionEnabled = true,
                    onSelectDifficulty = { selectedDifficulty = it },
                    onPlayNow = { playClicks++ },
                    onOpenMaps = { mapsClicks++ },
                    onOpenArmory = { armoryClicks++ },
                    onOpenCodex = { codexClicks++ },
                    onOpenLeaderboard = { leaderboardClicks++ },
                    onToggleSfx = {},
                    onToggleHaptics = {},
                    onToggleReducedMotion = {},
                )
            }
        }

        // Verify 1.0x scale touch targets and baseline visibility
        val playHeight1x = assertMinTouchHeightByTag("play_now_button")
        assertMinTouchHeightByTag("armory_button")
        assertMinTouchHeightByTag("title_menu_drawer_button")

        composeRule.onNodeWithTag("title_menu_drawer_button").performClick()
        val mapsHeight1x = assertMinTouchHeightByTag("title_map_banner")
        assertMinTouchHeightByTag("codex_button")
        assertMinTouchHeightByTag("leaderboard_button")
        assertMinTouchHeightByTag("difficulty_standard")
        assertMinTouchHeightByTag("difficulty_hardcore")
        assertMinTouchHeightByTag("difficulty_overdrive")

        // Switch to 2.0x font scale and verify scrolling, expansion, and clickability
        fontScale = 2.0f
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("difficulty_overdrive").performScrollTo().performClick()
        assertEquals(DifficultyMode.OVERDRIVE, selectedDifficulty)

        val mapsHeight2x = assertMinTouchHeightByTag("title_map_banner")
        composeRule.onNodeWithTag("title_map_banner").performScrollTo().performClick()
        composeRule.onNodeWithTag("armory_button").performClick()
        composeRule.onNodeWithTag("title_menu_drawer_button").performClick()
        composeRule.onNodeWithTag("codex_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("title_menu_drawer_button").performClick()
        composeRule.onNodeWithTag("leaderboard_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("play_now_button").performClick()

        val playHeight2x = assertMinTouchHeightByTag("play_now_button")
        assertTrue("Expected play_now_button to grow or preserve height at 2.0x", playHeight2x >= playHeight1x)
        assertTrue("Expected title_map_banner to grow or preserve height at 2.0x", mapsHeight2x >= mapsHeight1x)

        assertEquals(1, playClicks)
        assertEquals(1, mapsClicks)
        assertEquals(1, armoryClicks)
        assertEquals(1, codexClicks)
        assertEquals(1, leaderboardClicks)
    }

    @Test
    fun combatHud_warheadsAndSuperweaponsExpandAndRemainClickableAt2x() {
        var fontScale by mutableFloatStateOf(1.0f)
        var lastWarhead: WarheadMode? = null
        var lastSuperweapon: SuperweaponType? = null

        val hud =
            GameHudState(
                phase = GamePhase.PLAYING,
                wave = 9,
                score = 92_400,
                kills = 128,
                combo = 6,
                overdriveActive = true,
                overdriveFraction = 0.8f,
                hull = 82f,
                maxHull = 100f,
                shield = 64f,
                maxShield = 100f,
                reloadProgress = 1f,
                empCharge = 1f,
                laserCharge = 1f,
                nukeCharge = 1f,
                activeBossName = "COLOSSUS DREADNOUGHT MK-IV",
                activeBossHpFraction = 0.62f,
            )

        composeRule.setContent {
            LandscapeScaledHost(fontScale = fontScale) {
                CombatHud(
                    hud = hud,
                    sfxEnabled = true,
                    onPause = {},
                    onToggleSfx = {},
                    onFireSuperweapon = { lastSuperweapon = it },
                    onSelectWarhead = { lastWarhead = it },
                )
            }
        }

        val empHeight1x = assertMinTouchHeightByTag("superweapon_emp_pulse")
        assertMinTouchHeightByTag("superweapon_orbital_laser")
        assertMinTouchHeightByTag("superweapon_atom_strike")
        assertMinTouchHeightByTag("warhead_thermobaric")
        assertMinTouchHeightByTag("warhead_cryo_shatter")
        assertMinTouchHeightByTag("warhead_rail_lance")

        fontScale = 2.0f
        composeRule.waitForIdle()

        val empHeight2x = assertMinTouchHeightByTag("superweapon_emp_pulse")
        assertMinTouchHeightByTag("superweapon_orbital_laser")
        assertMinTouchHeightByTag("superweapon_atom_strike")
        assertMinTouchHeightByTag("warhead_thermobaric")
        assertMinTouchHeightByTag("warhead_cryo_shatter")
        assertMinTouchHeightByTag("warhead_rail_lance")

        assertTrue(
            "Expected superweapon pad diameter to expand at 2.0x ($empHeight2x > $empHeight1x)",
            empHeight2x > empHeight1x,
        )

        composeRule.onNodeWithText("OVERDRIVE 2X").assertIsDisplayed()
        composeRule.onNodeWithText("COLOSSUS DREADNOUGHT MK-IV").assertIsDisplayed()

        composeRule.onNodeWithTag("warhead_rail_lance").performClick()
        assertEquals(WarheadMode.RAIL_LANCE, lastWarhead)

        composeRule.onNodeWithTag("superweapon_atom_strike").performClick()
        assertEquals(SuperweaponType.ATOM_STRIKE, lastSuperweapon)
    }

    @Test
    fun upgradeDraftOverlay_scrollsToAllCardsAndButtonsAt2x() {
        val choices = UpgradeCatalog.all.take(3)
        var picked: UpgradeDefinition? = null
        var rerolled = 0
        var skipped = 0

        val hud =
            GameHudState(
                phase = GamePhase.UPGRADE_DRAFT,
                wave = 4,
                hull = 60f,
                maxHull = 100f,
                shield = 50f,
                maxShield = 100f,
                upgradeChoices = choices,
                activeUpgrades = mapOf(choices.first().id to 1),
                canRerollDraft = true,
                draftRerollsRemaining = 1,
            )

        composeRule.setContent {
            LandscapeScaledHost(fontScale = 2.0f) {
                UpgradeDraftOverlay(
                    hud = hud,
                    onPickUpgrade = { picked = it },
                    onReroll = { rerolled++ },
                    onSkip = { skipped++ },
                )
            }
        }

        composeRule.onNodeWithTag("upgrade_card_0").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("upgrade_card_1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("upgrade_card_2").performScrollTo().performClick()
        assertEquals(choices[2], picked)

        composeRule.onNodeWithTag("draft_reroll_button").performScrollTo()
        assertMinTouchHeightByTag("draft_reroll_button")
        composeRule.onNodeWithTag("draft_reroll_button").performClick()

        composeRule.onNodeWithTag("draft_skip_button").performScrollTo()
        assertMinTouchHeightByTag("draft_skip_button")
        composeRule.onNodeWithTag("draft_skip_button").performClick()

        assertEquals(1, rerolled)
        assertEquals(1, skipped)
    }

    @Test
    fun pauseOverlay_scrollsToTogglesAndActionsAt2x() {
        var reducedToggled = 0
        var resumed = 0
        var restarted = 0
        var returned = 0

        composeRule.setContent {
            LandscapeScaledHost(fontScale = 2.0f) {
                PauseOverlay(
                    sfxEnabled = true,
                    hapticsEnabled = true,
                    reducedMotionEnabled = false,
                    systemReducedMotion = false,
                    onToggleSfx = {},
                    onToggleHaptics = {},
                    onToggleReducedMotion = { reducedToggled++ },
                    onResume = { resumed++ },
                    onRestart = { restarted++ },
                    onReturnMenu = { returned++ },
                )
            }
        }

        composeRule.onNodeWithTag("pause_reduced_motion_switch").performScrollTo().performClick()
        composeRule.onNodeWithTag("resume_button").performScrollTo()
        assertMinTouchHeightByTag("resume_button")
        composeRule.onNodeWithTag("resume_button").performClick()

        composeRule.onNodeWithTag("pause_restart_button").performScrollTo()
        assertMinTouchHeightByTag("pause_restart_button")
        composeRule.onNodeWithTag("pause_restart_button").performClick()

        composeRule.onNodeWithTag("pause_confirm_cancel_button").performScrollTo()
        assertMinTouchHeightByTag("pause_confirm_cancel_button")
        composeRule.onNodeWithTag("pause_confirm_action_button").performScrollTo()
        assertMinTouchHeightByTag("pause_confirm_action_button")
        composeRule.onNodeWithTag("pause_confirm_action_button").performClick()

        composeRule.onNodeWithTag("pause_menu_button").performScrollTo()
        assertMinTouchHeightByTag("pause_menu_button")
        composeRule.onNodeWithTag("pause_menu_button").performClick()

        composeRule.onNodeWithTag("pause_confirm_action_button").performScrollTo()
        assertMinTouchHeightByTag("pause_confirm_action_button")
        composeRule.onNodeWithTag("pause_confirm_action_button").performClick()

        assertEquals(1, reducedToggled)
        assertEquals(1, resumed)
        assertEquals(1, restarted)
        assertEquals(1, returned)
    }

    @Test
    fun gameOverOverlay_scrollsToDebriefCardsAndActionsAt2x() {
        var equippedSkin: SiloSkin? = null
        var redeployed = 0
        var openedArmory = 0
        var returned = 0

        val unlockedSkin = SiloSkin.entries.last()
        val hud =
            GameHudState(
                phase = GamePhase.GAME_OVER,
                wave = 11,
                score = 132_500,
                kills = 184,
                bossesDefeated = 2,
                peakCombo = 9,
                isNewHighScore = true,
                selectedMap = BattleMap.TOKYO,
                difficulty = DifficultyMode.HARDCORE,
                activeUpgrades = mapOf(UpgradeCatalog.all.first().id to 2),
                newlyUnlockedSkins = listOf(unlockedSkin),
            )

        composeRule.setContent {
            LandscapeScaledHost(fontScale = 2.0f) {
                GameOverOverlay(
                    hud = hud,
                    profile = CareerProfile(highestWave = 11, totalBossesDefeated = 2, totalKills = 500),
                    onEquipSkin = { equippedSkin = it },
                    onRestart = { redeployed++ },
                    onOpenArmory = { openedArmory++ },
                    onReturnMenu = { returned++ },
                )
            }
        }

        val equipTag = "debrief_equip_skin_${unlockedSkin.name.lowercase()}"
        composeRule.onNodeWithTag(equipTag).performScrollTo()
        assertMinTouchHeightByTag(equipTag)
        composeRule.onNodeWithTag(equipTag).performClick()
        assertEquals(unlockedSkin, equippedSkin)

        composeRule.onNodeWithTag("gameover_redeploy_button").performScrollTo()
        assertMinTouchHeightByTag("gameover_redeploy_button")
        composeRule.onNodeWithTag("gameover_redeploy_button").performClick()

        composeRule.onNodeWithTag("gameover_armory_button").performScrollTo()
        assertMinTouchHeightByTag("gameover_armory_button")
        composeRule.onNodeWithTag("gameover_armory_button").performClick()

        composeRule.onNodeWithTag("gameover_menu_button").performScrollTo()
        assertMinTouchHeightByTag("gameover_menu_button")
        composeRule.onNodeWithTag("gameover_menu_button").performClick()

        assertEquals(1, redeployed)
        assertEquals(1, openedArmory)
        assertEquals(1, returned)
    }

    @Test
    fun mapsCodexAndLeaderboard_filterChipsMeet48dpTouchTargetsAt2x() {
        var deployed = 0
        composeRule.setContent {
            LandscapeScaledHost(fontScale = 2.0f) {
                MapsOverlay(
                    selectedMap = BattleMap.TOKYO,
                    onSelectMap = {},
                    onDeployNow = { deployed++ },
                    onClose = {},
                )
            }
        }

        assertMinTouchHeightByTag("maps_filter_all")
        assertMinTouchHeightByTag("maps_filter_cities")
        assertMinTouchHeightByTag("maps_filter_wilds")
        assertMinTouchHeightByTag("maps_deploy_button")

        composeRule.onNodeWithTag("maps_filter_cities").performClick()
        composeRule.onNodeWithTag("maps_deploy_button").performClick()
        assertEquals(1, deployed)
    }

    @Test
    fun codexOverlay_tabsMeet48dpTouchTargetsAt2x() {
        composeRule.setContent {
            LandscapeScaledHost(fontScale = 2.0f) {
                CodexOverlay(onClose = {})
            }
        }

        assertMinTouchHeightByTag("codex_tab_hostiles")
        assertMinTouchHeightByTag("codex_tab_arsenal")
        composeRule.onNodeWithTag("codex_tab_arsenal").performClick()
        composeRule.onNodeWithText("TRI-WARHEAD SILO RACK").assertIsDisplayed()
    }

    @Test
    fun leaderboardOverlay_filterChipsMeet48dpTouchTargetsAt2x() {
        val sampleScores =
            listOf(
                HighScoreRecord(
                    id = 1,
                    score = 148_250,
                    waveReached = 14,
                    kills = 218,
                    bossesDefeated = 2,
                    difficultyName = DifficultyMode.OVERDRIVE.name,
                    skinName = SiloSkin.DESERT_VANGUARD.name,
                    mapName = BattleMap.TOKYO.name,
                ),
            )

        var selectedDifficulty: DifficultyMode? = null
        composeRule.setContent {
            LandscapeScaledHost(fontScale = 2.0f) {
                LeaderboardOverlay(
                    scores = sampleScores,
                    selectedDifficulty = selectedDifficulty,
                    onSelectDifficulty = { selectedDifficulty = it },
                    onClose = {},
                )
            }
        }

        assertMinTouchHeightByTag("leaderboard_filter_all")
        assertMinTouchHeightByTag("leaderboard_filter_standard")
        assertMinTouchHeightByTag("leaderboard_filter_hardcore")
        assertMinTouchHeightByTag("leaderboard_filter_overdrive")
        composeRule.onNodeWithTag("leaderboard_filter_hardcore").performClick()
        assertEquals(DifficultyMode.HARDCORE, selectedDifficulty)
    }

    private fun assertMinTouchSizeByTag(
        tag: String,
        minDp: Dp = 48.dp,
    ) {
        val bounds = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        assertTrue(
            "Expected node '$tag' width (${bounds.width}) >= $minDp",
            bounds.width >= minDp - 0.5.dp,
        )
        assertTrue(
            "Expected node '$tag' height (${bounds.height}) >= $minDp",
            bounds.height >= minDp - 0.5.dp,
        )
    }

    @Test
    fun mapsOverlay_districtControlsMeet48dpTouchTargetsAt1xAnd2x() {
        var fontScale by mutableFloatStateOf(1.0f)
        var activeSeed by mutableLongStateOf(0x84F2A9L)
        var autoRandomize by mutableStateOf(true)
        var rerollClicks = 0

        composeRule.setContent {
            LandscapeScaledHost(fontScale = fontScale) {
                MapsOverlay(
                    selectedMap = BattleMap.NEW_YORK,
                    activeSeed = activeSeed,
                    autoRandomize = autoRandomize,
                    onSelectMap = {},
                    onRerollDistrict = {
                        rerollClicks++
                        activeSeed = 0xA1B2C3L
                    },
                    onToggleAutoRandomize = { autoRandomize = it },
                    onDeployNow = {},
                    onClose = {},
                )
            }
        }

        // 1.0x scale verification
        assertMinTouchSizeByTag("maps_reroll_district_button")
        assertMinTouchHeightByTag("maps_auto_randomize_toggle")
        composeRule.onNodeWithTag("maps_auto_randomize_toggle").assertIsOn()

        val seedBounds1x = composeRule.onNodeWithTag("maps_seed_code").getUnclippedBoundsInRoot()
        val rerollBounds1x = composeRule.onNodeWithTag("maps_reroll_district_button").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected seed badge ($seedBounds1x) and reroll button ($rerollBounds1x) not to overlap at 1.0x",
            seedBounds1x.right <= rerollBounds1x.left + 0.5.dp || seedBounds1x.bottom <= rerollBounds1x.top + 0.5.dp,
        )

        composeRule.onNodeWithTag("maps_reroll_district_button").performClick()
        assertEquals(1, rerollClicks)
        composeRule.onNodeWithTag("maps_auto_randomize_toggle").performClick()
        assertFalse(autoRandomize)
        composeRule.onNodeWithTag("maps_auto_randomize_toggle").assertIsOff()

        // 2.0x scale verification
        fontScale = 2.0f
        composeRule.waitForIdle()

        composeRule.onNode(hasScrollAction()).performScrollToKey("maps_district_seed_expanded")
        assertMinTouchSizeByTag("maps_reroll_district_button")
        val seedBounds2x = composeRule.onNodeWithTag("maps_seed_code").getUnclippedBoundsInRoot()
        val rerollBounds2x = composeRule.onNodeWithTag("maps_reroll_district_button").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected seed badge ($seedBounds2x) and reroll button ($rerollBounds2x) stacked without overlap at 2.0x",
            seedBounds2x.bottom <= rerollBounds2x.top + 0.5.dp,
        )
        composeRule.onNodeWithTag("maps_reroll_district_button").performClick()
        assertEquals(2, rerollClicks)

        assertMinTouchHeightByTag("maps_auto_randomize_toggle")
        composeRule.onNodeWithTag("maps_auto_randomize_toggle").performClick()
        assertTrue(autoRandomize)
        composeRule.onNodeWithTag("maps_auto_randomize_toggle").assertIsOn()
    }

    @Test
    fun shopOverlay_controlsMeet48dpTouchTargetsAndScrollAt1xAnd2x() {
        var fontScale by mutableFloatStateOf(1.0f)
        var statusMessage by mutableStateOf<String?>("Cloud sync verified.")
        var syncClicks = 0
        var closeClicks = 0
        var dismissedStatus = 0
        val purchasedIds = mutableListOf<String>()

        val baseState =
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
            LandscapeScaledHost(fontScale = fontScale) {
                ShopOverlay(
                    state = baseState.copy(shopFeedback = statusMessage?.let { MonetizationFeedback(message = it) }),
                    profile = CareerProfile(),
                    onSignInOrSync = { syncClicks++ },
                    onPurchaseProduct = { purchasedIds += it },
                    onEquipSkin = {},
                    onDismissStatus = {
                        dismissedStatus++
                        statusMessage = null
                    },
                    onClose = { closeClicks++ },
                )
            }
        }

        // Verify all interactive controls at 1.0x
        assertMinTouchSizeByTag("shop_sign_in_sync_button")
        assertMinTouchSizeByTag("shop_close_button")
        assertMinTouchSizeByTag("shop_status_dismiss_button")
        composeRule.onNodeWithTag("shop_hero_buy_button").performScrollTo()
        assertMinTouchSizeByTag("shop_hero_buy_button")

        ShopTab.entries.forEach { tab ->
            val tabTag = "shop_tab_${tab.name.lowercase()}"
            composeRule.onNodeWithTag(tabTag).performScrollTo()
            assertMinTouchSizeByTag(tabTag)
            composeRule.onNodeWithTag(tabTag).performClick()
            baseState.catalog.items.filter { it.tab == tab }.forEach { item ->
                val buyTag = "shop_buy_${item.id}"
                composeRule.onNodeWithTag(buyTag).performScrollTo()
                assertMinTouchSizeByTag(buyTag)
            }
        }

        // Switch to 2.0x font scale and verify touch targets, scrolling, and clicks
        fontScale = 2.0f
        composeRule.waitForIdle()

        assertMinTouchSizeByTag("shop_sign_in_sync_button")
        assertMinTouchSizeByTag("shop_close_button")
        composeRule.onNodeWithTag("shop_sign_in_sync_button").performClick()
        assertEquals(1, syncClicks)

        composeRule.onNodeWithTag("shop_status_dismiss_button").performScrollTo()
        assertMinTouchSizeByTag("shop_status_dismiss_button")
        composeRule.onNodeWithTag("shop_status_dismiss_button").performClick()
        assertEquals(1, dismissedStatus)

        composeRule.onNodeWithTag("shop_hero_buy_button").performScrollTo()
        assertMinTouchSizeByTag("shop_hero_buy_button")
        composeRule.onNodeWithTag("shop_hero_buy_button").performClick()

        ShopTab.entries.forEach { tab ->
            val tabTag = "shop_tab_${tab.name.lowercase()}"
            composeRule.onNodeWithTag(tabTag).performScrollTo()
            assertMinTouchSizeByTag(tabTag)
            composeRule.onNodeWithTag(tabTag).performClick()
            val items = baseState.catalog.items.filter { it.tab == tab }
            items.forEach { item ->
                val buyTag = "shop_buy_${item.id}"
                composeRule.onNodeWithTag(buyTag).performScrollTo()
                assertMinTouchSizeByTag(buyTag)
            }
            composeRule.onNodeWithTag("shop_buy_${items.first().id}").performScrollTo().performClick()
        }

        composeRule.onNodeWithTag("shop_close_button").performClick()
        assertEquals(1, closeClicks)
        assertEquals(1 + ShopTab.entries.size, purchasedIds.size)
    }

    @Test
    fun raidIntroOverlay_letterboxBarsExpandAndSkipButtonMeets48dpAt1xAnd2x() {
        var fontScale by mutableFloatStateOf(1.0f)
        var skipClicks = 0

        val hud =
            GameHudState(
                phase = GamePhase.RAID_INTRO,
                selectedMap = BattleMap.NEO_MOSCOW,
                raidIntroProgress = 0.45f,
                raidIntroStageLabel = "BASE TRANSFORMATION · SYSTEMS ONLINE",
                storyChapterNumber = 6,
                storyChapterCodeName = "RED CITADEL FINAL STAND",
            )

        composeRule.setContent {
            LandscapeScaledHost(fontScale = fontScale) {
                RaidIntroOverlay(
                    hud = hud,
                    onSkip = { skipClicks++ },
                )
            }
        }

        // 1.0x checks
        assertMinTouchSizeByTag("raid_intro_skip_button")
        val topBar1x = composeRule.onNodeWithTag("raid_intro_top_bar").getUnclippedBoundsInRoot().height
        val bottomBar1x = composeRule.onNodeWithTag("raid_intro_bottom_bar").getUnclippedBoundsInRoot().height
        val stageText1x =
            composeRule.onNodeWithText("BASE TRANSFORMATION · SYSTEMS ONLINE").getUnclippedBoundsInRoot().height
        assertTrue("Expected top letterbox bar >= 48dp at 1.0x ($topBar1x)", topBar1x >= 47.5.dp)
        assertTrue("Expected bottom letterbox bar >= 54dp at 1.0x ($bottomBar1x)", bottomBar1x >= 53.5.dp)
        composeRule.onNodeWithTag("raid_intro_skip_button").performClick()
        assertEquals(1, skipClicks)

        // 2.0x checks
        fontScale = 2.0f
        composeRule.waitForIdle()

        assertMinTouchSizeByTag("raid_intro_skip_button")
        val topBar2x = composeRule.onNodeWithTag("raid_intro_top_bar").getUnclippedBoundsInRoot().height
        val bottomBar2x = composeRule.onNodeWithTag("raid_intro_bottom_bar").getUnclippedBoundsInRoot().height
        val stageText2x =
            composeRule.onNodeWithText("BASE TRANSFORMATION · SYSTEMS ONLINE").getUnclippedBoundsInRoot().height
        assertTrue(
            "Expected top letterbox bar to preserve or expand height at 2.0x ($topBar2x >= $topBar1x)",
            topBar2x >= topBar1x,
        )
        assertTrue(
            "Expected bottom letterbox bar to preserve or expand height at 2.0x ($bottomBar2x >= $bottomBar1x)",
            bottomBar2x >= bottomBar1x,
        )
        assertTrue(
            "Expected stage label text to preserve or expand height at 2.0x ($stageText2x >= $stageText1x)",
            stageText2x >= stageText1x,
        )
        assertTrue(
            "Expected bottom letterbox bar ($bottomBar2x) to comfortably contain scaled stage text ($stageText2x)",
            bottomBar2x >= stageText2x + 10.dp,
        )
        composeRule.onNodeWithText("CHAPTER 6 • RED CITADEL FINAL STAND").assertIsDisplayed()
        composeRule.onNodeWithText("BASE TRANSFORMATION · SYSTEMS ONLINE").assertIsDisplayed()
        composeRule.onNodeWithTag("raid_intro_skip_button").performClick()
        assertEquals(2, skipClicks)
    }

    @Test
    fun enemyGalleryOverlay_badgesAndStatBarsScaleWithoutTruncationAt1xAnd2x() {
        var fontScale by mutableFloatStateOf(1.0f)

        composeRule.setContent {
            LandscapeScaledHost(fontScale = fontScale) {
                EnemyGalleryContent()
            }
        }

        // 1.0x checks
        composeRule.onNodeWithTag("enemy_gallery_root").assertIsDisplayed()
        composeRule.onNodeWithTag("enemy_gallery_detail_card").assertIsDisplayed()
        val initialEnemy = EnemyArchetype.CYBORG_TROOPER
        composeRule.onNodeWithText(initialEnemy.movementStyle).assertIsDisplayed()
        composeRule.onNodeWithText(initialEnemy.abilityBadge).assertIsDisplayed()
        composeRule.onNodeWithText("ARMOR").assertIsDisplayed()
        composeRule.onNodeWithText("THREAT").assertIsDisplayed()

        // 2.0x checks
        fontScale = 2.0f
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("enemy_gallery_tile_CYBORG_SHIELD_GUARD").performClick()
        val guard = EnemyArchetype.CYBORG_SHIELD_GUARD
        composeRule.onNodeWithText(guard.label.uppercase()).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(guard.abilityBadge).performScrollTo().assertIsDisplayed()
        composeRule
            .onNode(hasText("CYBORG") and hasAnyAncestor(hasTestTag("enemy_gallery_detail_card")))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(guard.movementStyle).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("HP").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("SPD").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("ARMOR").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("DMG").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("THREAT").performScrollTo().assertIsDisplayed()
    }
}

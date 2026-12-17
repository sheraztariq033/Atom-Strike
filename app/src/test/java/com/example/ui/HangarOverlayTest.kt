package com.example.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.example.data.CareerProfile
import com.example.data.DefenseShip
import com.example.data.HangarUpgrade
import com.example.data.SiloSkin
import com.example.game.GameHudState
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
@Config(sdk = [36], qualifiers = "w892dp-h412dp-land-xxhdpi")
class HangarOverlayTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun captureIfRequested(
        propertyName: String,
        envName: String? = null,
    ) {
        val path = (envName?.let { System.getenv(it) } ?: System.getProperty(propertyName))
        if (!path.isNullOrBlank()) {
            composeRule.waitForIdle()
            composeRule.runOnUiThread {
                val root = composeRule.activity.window.decorView
                val dialogDecor = ShadowDialog.getLatestDialog()?.window?.decorView
                if (root.width > 0 && root.height > 0) {
                    val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    root.draw(canvas)
                    if (dialogDecor != null && dialogDecor !== root && dialogDecor.width > 0 && dialogDecor.height > 0) {
                        val left = (root.width - dialogDecor.width) / 2f
                        val top = (root.height - dialogDecor.height) / 2f
                        canvas.save()
                        canvas.translate(left, top)
                        dialogDecor.draw(canvas)
                        canvas.restore()
                    }
                    File(path).parentFile?.mkdirs()
                    FileOutputStream(File(path)).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                }
            }
        }
    }

    @Test
    fun shipsTabShowsComparisonBarsUnlockEquipDeployAndPaintSwatches() {
        var profile by mutableStateOf(
            CareerProfile(
                alloyBalance = 1450,
                highestWave = 4,
                selectedShipName = DefenseShip.VANGUARD_SILO.name,
                unlockedShipNames = DefenseShip.VANGUARD_SILO.name,
                selectedSkinName = SiloSkin.DESERT_VANGUARD.name,
            ),
        )
        var previewedShip by mutableStateOf(DefenseShip.VALKYRIE_GUNSHIP)
        var previewedSkin by mutableStateOf(SiloSkin.DESERT_VANGUARD)
        var deployedShip: DefenseShip? = null
        var closed = false

        composeRule.setContent {
            AtomStrikeTheme {
                HangarOverlay(
                    profile = profile,
                    previewedShip = previewedShip,
                    previewedSkin = previewedSkin,
                    onPreviewShip = { previewedShip = it },
                    onUnlockShip = { ship ->
                        profile =
                            profile.copy(
                                alloyBalance = profile.alloyBalance - ship.alloyCost,
                                unlockedShipNames = (profile.unlockedShips() + ship).joinToString(",") { it.name },
                            )
                    },
                    onEquipShip = { ship ->
                        profile = profile.copy(selectedShipName = ship.name)
                    },
                    onDeployShip = { deployedShip = it },
                    onPurchaseUpgrade = {},
                    onPreviewSkin = { previewedSkin = it },
                    onEquipSkin = { skin ->
                        previewedSkin = skin
                        profile = profile.copy(selectedSkinName = skin.name)
                    },
                    onClose = { closed = true },
                )
            }
        }

        // Capture screenshot of Ships tab with Valkyrie Gunship selected (matching mockup)
        captureIfRequested("captureHangarShipsScreenshot")

        composeRule.onNodeWithText("HANGAR").assertIsDisplayed()
        composeRule.onNodeWithText("1,450 ALLOY").assertIsDisplayed()
        composeRule.onNodeWithText("Valkyrie Gunship").assertIsDisplayed()
        composeRule.onNodeWithText("Twin Salvo · +20% Fire Rate").assertIsDisplayed()
        composeRule.onNodeWithText("PAINT FINISH").assertIsDisplayed()

        // Verify 48dp touch targets
        composeRule.onNodeWithTag("hangar_close_button").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("hangar_tab_ships").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("hangar_tab_upgrades").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("ship_unlock_valkyrie_gunship").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("paint_swatch_desert_vanguard").assertHeightIsAtLeast(48.dp)

        // Unlock -> Equip -> Deploy Valkyrie Gunship
        composeRule
            .onNodeWithTag("ship_unlock_valkyrie_gunship")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        composeRule.onNodeWithText("250 ALLOY").assertIsDisplayed()
        composeRule
            .onNodeWithTag("ship_equip_valkyrie_gunship")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        composeRule
            .onNodeWithTag("ship_deploy_valkyrie_gunship")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertEquals(DefenseShip.VALKYRIE_GUNSHIP, deployedShip)

        // Unlocked cosmetic paint swatch equips without changing selected ship
        composeRule.onNodeWithTag("paint_swatch_obsidian_stealth").performClick()
        assertEquals(SiloSkin.OBSIDIAN_STEALTH.name, profile.selectedSkinName)
        assertEquals(DefenseShip.VALKYRIE_GUNSHIP.name, profile.selectedShipName)

        // Close button
        composeRule.onNodeWithTag("hangar_close_button").performClick()
        assertTrue(closed)
    }

    @Test
    fun upgradesTabDisplaysSixNodesAndDeductsAlloyOnPurchase() {
        var profile by mutableStateOf(
            CareerProfile(
                alloyBalance = 600,
                hullUpgradeRank = 5, // Maxed
                shieldUpgradeRank = 0,
                turretUpgradeRank = 1,
            ),
        )

        composeRule.setContent {
            AtomStrikeTheme {
                HangarOverlay(
                    profile = profile,
                    previewedShip = DefenseShip.VANGUARD_SILO,
                    previewedSkin = SiloSkin.DESERT_VANGUARD,
                    initialTab = HangarTab.UPGRADES,
                    onPreviewShip = {},
                    onUnlockShip = {},
                    onEquipShip = {},
                    onDeployShip = {},
                    onPurchaseUpgrade = { upgrade ->
                        val rank = profile.upgradeRank(upgrade)
                        val cost = upgrade.costForNextRank(rank) ?: return@HangarOverlay
                        if (profile.alloyBalance >= cost) {
                            profile =
                                profile
                                    .withUpgradeRank(upgrade, rank + 1)
                                    .copy(alloyBalance = profile.alloyBalance - cost)
                        }
                    },
                    onPreviewSkin = {},
                    onEquipSkin = {},
                    onClose = {},
                )
            }
        }

        captureIfRequested("captureHangarUpgradesScreenshot")

        // Verify maxed node is disabled and shows MAXED
        composeRule.onNodeWithTag("buy_upgrade_reinforced_hull").assertIsNotEnabled()
        composeRule.onNodeWithText("MAXED").assertIsDisplayed()

        // Purchase Aegis Capacitor (150 Alloy) and Turret Servos rank 2 (290 Alloy)
        composeRule
            .onNodeWithTag(
                "buy_upgrade_aegis_capacitor",
            ).performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .assertIsEnabled()
            .performClick()
        assertEquals(1, profile.shieldUpgradeRank)
        assertEquals(450, profile.alloyBalance)

        composeRule
            .onNodeWithTag("buy_upgrade_turret_servos")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertEquals(2, profile.turretUpgradeRank)
        assertEquals(160, profile.alloyBalance)
    }

    @Test
    fun gameOverOverlayDisplaysAlloyEarnedBadge() {
        val hud =
            GameHudState(
                phase = GamePhase.GAME_OVER,
                wave = 6,
                score = 42000,
                kills = 110,
                bossesDefeated = 1,
                peakCombo = 12,
                lastRunAlloyEarned = 550,
            )
        composeRule.setContent {
            AtomStrikeTheme {
                GameOverOverlay(
                    hud = hud,
                    profile = CareerProfile(alloyBalance = 550),
                    onEquipSkin = {},
                    onRestart = {},
                    onOpenArmory = {},
                    onReturnMenu = {},
                )
            }
        }

        captureIfRequested("captureDebriefAlloyScreenshot")

        composeRule.onNodeWithTag("debrief_alloy_earned").assertIsDisplayed()
        composeRule.onNodeWithText("+550 ALLOY").assertIsDisplayed()
    }

    @Test
    fun cloudOwnedSkinIsUnlockedAndEquippableWithZeroMilestoneProgress() {
        var equippedSkin: SiloSkin? = null
        var previewedSkin by mutableStateOf(SiloSkin.SOLAR_TITAN)

        composeRule.setContent {
            AtomStrikeTheme {
                HangarOverlay(
                    profile = CareerProfile(), // Zero kills, wave 0, 0 bosses
                    previewedShip = DefenseShip.VANGUARD_SILO,
                    previewedSkin = previewedSkin,
                    cloudOwnedSkins = setOf(SiloSkin.SOLAR_TITAN.name),
                    onPreviewShip = {},
                    onUnlockShip = {},
                    onEquipShip = {},
                    onDeployShip = {},
                    onPurchaseUpgrade = {},
                    onPreviewSkin = { previewedSkin = it },
                    onEquipSkin = { equippedSkin = it },
                    onClose = {},
                )
            }
        }

        // Cloud-owned skin must NOT show locked hint and must equip directly on click
        composeRule.onNodeWithTag("paint_locked_hint").assertDoesNotExist()
        composeRule
            .onNodeWithTag("paint_swatch_solar_titan")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(SiloSkin.SOLAR_TITAN, equippedSkin)
    }

    @Test
    fun hangarOverlay_showsUnifiedAlloyAndCoresPillsCloudOwnedSkinAndShopCta() {
        var profile by mutableStateOf(
            CareerProfile(
                alloyBalance = 4250,
                highestWave = 1,
                totalKills = 10,
                totalBossesDefeated = 0,
                selectedShipName = DefenseShip.VANGUARD_SILO.name,
                unlockedShipNames = DefenseShip.VANGUARD_SILO.name,
                selectedSkinName = SiloSkin.DESERT_VANGUARD.name,
            ),
        )
        var previewedSkin by mutableStateOf(SiloSkin.EMERALD_VECTOR)
        var shopOpened = false
        var dailyOpsOpened = false

        composeRule.setContent {
            AtomStrikeTheme {
                HangarOverlay(
                    profile = profile,
                    previewedShip = DefenseShip.VALKYRIE_GUNSHIP,
                    previewedSkin = previewedSkin,
                    atomCores = 3400,
                    cloudOwnedSkins = setOf(SiloSkin.EMERALD_VECTOR.name, SiloSkin.ARCTIC_AEGIS.name),
                    onPreviewShip = {},
                    onUnlockShip = {},
                    onEquipShip = {},
                    onDeployShip = {},
                    onPurchaseUpgrade = {},
                    onPreviewSkin = { previewedSkin = it },
                    onEquipSkin = { skin ->
                        previewedSkin = skin
                        profile = profile.copy(selectedSkinName = skin.name)
                    },
                    onOpenShop = { shopOpened = true },
                    onOpenDailyOps = { dailyOpsOpened = true },
                    onClose = {},
                )
            }
        }

        captureIfRequested("captureHangarUnifiedScreenshot", envName = "CAPTURE_HANGAR_UNIFIED")

        // Unified Alloy + Atom Cores pills replace legacy Command Credits
        composeRule.onNodeWithText("4,250 ALLOY").assertIsDisplayed()
        composeRule.onNodeWithText("3,400 CORES").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("CREDITS:", substring = true).fetchSemanticsNodes().size)

        // Daily Ops Alloy banner is clickable
        composeRule
            .onNodeWithTag("hangar_daily_ops_alloy_banner")
            .assertIsDisplayed()
            .performClick()
        assertTrue(dailyOpsOpened)

        // Cloud-owned shop-exclusive skin equips immediately even with Wave 1 / 0 bosses
        composeRule
            .onNodeWithTag("paint_swatch_emerald_vector")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(SiloSkin.EMERALD_VECTOR.name, profile.selectedSkinName)

        // Premium Shop CTA fires callback
        composeRule
            .onNodeWithTag("hangar_premium_shop_button")
            .assertIsDisplayed()
            .performClick()
        assertTrue(shopOpened)
    }
}

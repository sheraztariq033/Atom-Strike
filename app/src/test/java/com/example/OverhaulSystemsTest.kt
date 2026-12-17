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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.audio.ProceduralSoundEngine
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.DefenseShip
import com.example.data.DifficultyMode
import com.example.data.EnemyArchetype
import com.example.data.HangarUpgradeRanks
import com.example.data.SiloSkin
import com.example.data.StoryCampaignCatalog
import com.example.data.UpgradeCatalog
import com.example.data.UpgradeId
import com.example.data.WeatherPhase
import com.example.game.CityLayoutGenerator
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.game.GameSimulation
import com.example.game.ModularBaseState
import com.example.game.PropKind
import com.example.game.TacticalWeaponController
import com.example.game.WeaponSystemState
import com.example.game.WeatherParticleSystem
import com.example.ui.CodexOverlay
import com.example.ui.CombatHud
import com.example.ui.MapsOverlay
import com.example.ui.RaidIntroOverlay
import com.example.ui.TitleOverlay
import com.example.ui.UpgradeDraftOverlay
import com.example.ui.theme.AtomStrikeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
@Config(sdk = [36], qualifiers = "w844dp-h390dp-land-xxhdpi")
class OverhaulSystemsTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun maybeSaveScreenshot(
        fileName: String,
        isDialogModal: Boolean = false,
    ) {
        val dir = System.getenv("CAPTURE_OVERHAUL_SCREENSHOTS") ?: System.getProperty("captureOverhaulScreenshots")
        if (dir.isNullOrBlank()) return
        composeRule.waitForIdle()
        Thread.sleep(180L)
        composeRule.waitForIdle()
        val outDir = File(dir)
        outDir.mkdirs()
        composeRule.runOnUiThread {
            val root = composeRule.activity.window.decorView
            if (root.width > 0 && root.height > 0) {
                val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                root.draw(canvas)
                if (isDialogModal) {
                    val dialogDecor = ShadowDialog.getLatestDialog()?.window?.decorView
                    if (dialogDecor != null && dialogDecor.width > 0 && dialogDecor.height > 0) {
                        dialogDecor.draw(canvas)
                    }
                }
                FileOutputStream(File(outDir, fileName)).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
        }
    }

    @Test
    fun storyCampaignCatalog_coversSixDistinctArchitecturalCities() {
        val chapters = StoryCampaignCatalog.chapters
        assertEquals(6, chapters.size)
        val maps = chapters.map { it.map }
        assertEquals(
            listOf(
                BattleMap.NEW_YORK,
                BattleMap.TOKYO,
                BattleMap.LONDON,
                BattleMap.PARIS,
                BattleMap.CAIRO,
                BattleMap.NEO_MOSCOW,
            ),
            maps,
        )

        val nyKinds = CityLayoutGenerator.generate(BattleMap.NEW_YORK, 101L).map { it.kind }.toSet()
        val tokyoKinds = CityLayoutGenerator.generate(BattleMap.TOKYO, 102L).map { it.kind }.toSet()
        val londonKinds = CityLayoutGenerator.generate(BattleMap.LONDON, 103L).map { it.kind }.toSet()
        val parisKinds = CityLayoutGenerator.generate(BattleMap.PARIS, 104L).map { it.kind }.toSet()
        val cairoKinds = CityLayoutGenerator.generate(BattleMap.CAIRO, 105L).map { it.kind }.toSet()
        val moscowKinds = CityLayoutGenerator.generate(BattleMap.NEO_MOSCOW, 106L).map { it.kind }.toSet()

        assertTrue("New York must include ART_DECO_TOWER", PropKind.ART_DECO_TOWER in nyKinds)
        assertTrue("New York must include SUSPENSION_BRIDGE", PropKind.SUSPENSION_BRIDGE in nyKinds)
        assertTrue("Tokyo must include PAGODA_MEGATOWER", PropKind.PAGODA_MEGATOWER in tokyoKinds)
        assertTrue("Tokyo must include MONORAIL_VIADUCT", PropKind.MONORAIL_VIADUCT in tokyoKinds)
        assertTrue("London must include GOTHIC_CITADEL", PropKind.GOTHIC_CITADEL in londonKinds)
        assertTrue("Paris must include HAUSSMANN_BLOCK", PropKind.HAUSSMANN_BLOCK in parisKinds)
        assertTrue("Paris must include STONE_ARCH_BRIDGE", PropKind.STONE_ARCH_BRIDGE in parisKinds)
        assertTrue("Cairo must include OBELISK_SPIRE", PropKind.OBELISK_SPIRE in cairoKinds)
        assertTrue("Cairo must include PYRAMID_MONUMENT", PropKind.PYRAMID_MONUMENT in cairoKinds)
        assertTrue("Neo-Moscow must include FORTRESS_DOME", PropKind.FORTRESS_DOME in moscowKinds)
    }

    @Test
    fun weatherParticleSystem_supportsAllEightDynamicWeatherPhases() {
        assertEquals(8, WeatherPhase.entries.size)
        for (phase in WeatherPhase.entries) {
            val profile = WeatherParticleSystem.resolveProfile(phase, BattleMap.TOKYO)
            assertTrue("Expected non-negative particle count for $phase", profile.activeCount >= 0)
        }
    }

    @Test
    fun tacticalWeaponController_enforcesAmmoHeatOverheatReloadAndUpgradeScaling() {
        val weapon = TacticalWeaponController()
        weapon.reset(HangarUpgradeRanks(), emptyMap())
        val baseCap = weapon.maxAmmo
        assertTrue("Base magazine should be bounded", baseCap in 4..16)

        // Rapid fire drains ammo and raises heat
        var fired = 0
        while (weapon.consumeShot()) {
            fired++
            if (fired > 40) break
        }
        assertTrue("Weapon should stop firing once magazine or thermal cap is reached", fired in 1..baseCap)
        assertTrue("Heat should rise after rapid fire", weapon.heat > 0.25f)

        // Stepping time cools heat and completes reload
        repeat(60) { weapon.step(0.1f) }
        assertFalse("Weapon should finish overheating after cooling", weapon.isOverheated)
        assertEquals("Magazine should be full after reload", weapon.maxAmmo, weapon.ammo)

        // Upgrades expand magazine capacity
        weapon.recomputeUpgrades(
            hangar = HangarUpgradeRanks(fireRateRank = 3, warheadRank = 3),
            stacks = mapOf(UpgradeId.RAPID_AUTOLOADER to 2, UpgradeId.TWIN_SALVO to 1),
            refillAmmo = true,
        )
        assertTrue("Upgraded magazine must exceed base magazine", weapon.maxAmmo > baseCap)
    }

    @Test
    fun modularBaseState_progressesAcrossUpgradesLikeTransformerModules() {
        val base = ModularBaseState.compute(HangarUpgradeRanks(), emptyMap())
        assertEquals(0, base.totalModuleLevel)

        val upgraded =
            ModularBaseState.compute(
                hangar = HangarUpgradeRanks(hullRank = 2, shieldRank = 2, turretRank = 2, warheadRank = 2, reactorRank = 2),
                inRunUpgrades =
                    mapOf(
                        UpgradeId.REPAIR_NANOBOTS to 2,
                        UpgradeId.AEGIS_CAPACITOR to 2,
                        UpgradeId.CIWS_RAILGUNS to 2,
                        UpgradeId.CLUSTER_MUNITIONS to 2,
                        UpgradeId.OVERCLOCK_TURRET_OVERDRIVE to 1,
                        UpgradeId.SUPERWEAPON_REACTOR to 2,
                    ),
                transformProgress = 1f,
                upgradePulse = 0.7f,
            )
        assertTrue("Armor tier should grow", upgraded.armorPlateTier >= 2)
        assertTrue("Turret pod tier should grow", upgraded.turretPodTier >= 2)
        assertTrue("Missile rack tier should grow", upgraded.missilePodTier >= 2)
        assertTrue("Shield emitter tier should grow", upgraded.shieldEmitterTier >= 2)
        assertTrue("Reactor spire tier should grow", upgraded.reactorCoreTier >= 2)
        assertTrue("Total module level must reflect mounted attachments", upgraded.totalModuleLevel >= 10)
    }

    @Test
    fun raidIntroAndJoystickAiming_flowSmoothlyIntoCombatWithDefaultReticle() {
        val soundEngine = ProceduralSoundEngine(composeRule.activity.applicationContext)
        val sim = GameSimulation(soundEngine)
        try {
            sim.startStoryChapter(chapterNumber = 2, playRaidIntro = true)
            sim.drainPendingCommands()
            sim.step(0.05f)
            assertEquals(GamePhase.RAID_INTRO, sim.phase)
            assertTrue("Raid intro should spawn marching preview formation", sim.enemies.isNotEmpty())

            // Skip cleanly hands off to PLAYING wave 1 with a valid default aim target
            sim.skipRaidIntro()
            sim.drainPendingCommands()
            sim.step(0.05f)
            assertEquals(GamePhase.PLAYING, sim.phase)
            val defaultX = sim.aimWorldX
            val defaultZ = sim.aimWorldZ
            assertTrue("Default aim target should point downrange", defaultZ < 0f)

            // Joystick steering smoothly moves aim coordinates
            sim.setJoystickAim(normX = 0.85f, normY = -0.65f, firing = false)
            sim.drainPendingCommands()
            repeat(15) { sim.step(0.03f) }
            assertNotEquals("Joystick input must steer aim X", defaultX, sim.aimWorldX)
            assertNotEquals("Joystick input must steer aim Z", defaultZ, sim.aimWorldZ)
        } finally {
            soundEngine.release()
        }
    }

    @Test
    fun enemyArchetypeRoster_includesAllFourAnimatedCyborgAndHoverUnits() {
        val names = EnemyArchetype.entries.map { it.name }.toSet()
        assertTrue("CYBORG_TROOPER missing", "CYBORG_TROOPER" in names)
        assertTrue("CYBORG_BERSERKER missing", "CYBORG_BERSERKER" in names)
        assertTrue("CYBORG_SHIELD_GUARD missing", "CYBORG_SHIELD_GUARD" in names)
        assertTrue("HOVER_DRONE missing", "HOVER_DRONE" in names)
        assertEquals(21, EnemyArchetype.entries.size)
        assertTrue(EnemyArchetype.CYBORG_TROOPER.isCyborg)
        assertTrue(EnemyArchetype.CYBORG_BERSERKER.isCyborg)
        assertTrue(EnemyArchetype.CYBORG_SHIELD_GUARD.isCyborg)
        assertTrue(EnemyArchetype.HOVER_DRONE.isAerial)
    }

    @Test
    fun captureAndVerify_overhaulLandscapeScreens() {
        val profile =
            CareerProfile(
                totalKills = 540,
                totalBossesDefeated = 9,
                highestWave = 16,
                highestScore = 186_400,
                totalRuns = 15,
                alloyBalance = 1_250,
                selectedSkinName = SiloSkin.DESERT_VANGUARD.name,
                selectedDifficultyName = DifficultyMode.STANDARD.name,
                selectedMapName = BattleMap.TOKYO.name,
                highestStoryChapterUnlocked = 4,
                completedStoryChaptersCsv = "1,2,3",
            )

        // 1. PUBG-style Clean Landscape Lobby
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
                        reducedMotionEnabled = false,
                        onSelectDifficulty = {},
                        onPlayNow = {},
                        onOpenMaps = {},
                        onOpenArmory = {},
                        onOpenCodex = {},
                        onOpenLeaderboard = {},
                        onToggleSfx = {},
                        onToggleHaptics = {},
                        onToggleReducedMotion = {},
                    )
                }
            }
        }
        composeRule.onNodeWithText("ATOM STRIKE").assertIsDisplayed()
        maybeSaveScreenshot("overhaul_lobby.png")
    }

    @Test
    fun captureAndVerify_storyCampaignMapsOverlay() {
        var launchedChapter = -1
        composeRule.setContent {
            AtomStrikeTheme {
                Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0B1422))) {
                    MapsOverlay(
                        selectedMap = BattleMap.CAIRO,
                        highestStoryChapterUnlocked = 5,
                        completedStoryChapters = setOf(1, 2, 3, 4),
                        onSelectMap = {},
                        onLaunchStoryChapter = { launchedChapter = it },
                        onDeployNow = {},
                        onClose = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("maps_filter_story").assertIsDisplayed()
        composeRule.onNodeWithTag("story_chapter_card_1").assertIsDisplayed().performClick()
        assertEquals(-1, launchedChapter)
        composeRule.onNodeWithTag("maps_deploy_button").assertIsDisplayed().performClick()
        assertEquals(1, launchedChapter)
        maybeSaveScreenshot("overhaul_story_maps.png", isDialogModal = true)
    }

    @Test
    fun captureAndVerify_raidIntroOverlay() {
        var skipped = false
        composeRule.setContent {
            AtomStrikeTheme {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color(0xFF1A1026), Color(0xFF0A1424)))),
                ) {
                    RaidIntroOverlay(
                        hud =
                            GameHudState(
                                phase = GamePhase.RAID_INTRO,
                                selectedMap = BattleMap.NEO_MOSCOW,
                                raidIntroProgress = 0.45f,
                                raidIntroStageLabel = "BASE TRANSFORMATION · SYSTEMS ONLINE",
                                storyChapterNumber = 6,
                                storyChapterCodeName = "RED CITADEL FINAL STAND",
                            ),
                        onSkip = { skipped = true },
                    )
                }
            }
        }
        composeRule.onNodeWithTag("raid_intro_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("raid_intro_skip_button").assertIsDisplayed().performClick()
        assertTrue(skipped)
        maybeSaveScreenshot("overhaul_raid_intro.png")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w800dp-h360dp-land-xhdpi")
    fun captureAndVerify_combatHudDefaultTouchAimAndIntegratedReloadDock() {
        var reloadClicks = 0
        composeRule.setContent {
            AtomStrikeTheme {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color(0xFF0E1B2B), Color(0xFF1A2838)))),
                ) {
                    CombatHud(
                        hud =
                            GameHudState(
                                phase = GamePhase.PLAYING,
                                wave = 4,
                                score = 24_800,
                                hull = 92f,
                                maxHull = 120f,
                                shield = 45f,
                                maxShield = 60f,
                                selectedMap = BattleMap.CAIRO,
                                weatherPhase = WeatherPhase.SANDSTORM,
                                weaponState =
                                    WeaponSystemState(
                                        ammo = 7,
                                        maxAmmo = 10,
                                        heat = 0.58f,
                                        isOverheated = false,
                                        isReloading = false,
                                        reloadProgress = 1f,
                                    ),
                                modularBase =
                                    ModularBaseState(
                                        armorPlateTier = 2,
                                        turretPodTier = 2,
                                        missilePodTier = 1,
                                        shieldEmitterTier = 2,
                                        reactorCoreTier = 1,
                                    ),
                            ),
                        sfxEnabled = true,
                        onPause = {},
                        onToggleSfx = {},
                        onFireSuperweapon = {},
                        onSelectWarhead = {},
                        onJoystickAim = { _, _, _ -> },
                        onFireAtCurrentAim = {},
                        onReloadWeapon = { reloadClicks++ },
                    )
                }
            }
        }
        composeRule.onNodeWithTag("aim_joystick_pad").assertDoesNotExist()
        composeRule.onNodeWithTag("aim_fire_button").assertDoesNotExist()
        composeRule.onNodeWithTag("hud_weapon_telemetry").assertDoesNotExist()
        composeRule.onNodeWithText("MOD T", substring = true).assertDoesNotExist()

        val dockBounds = composeRule.onNodeWithTag("hud_warhead_dock").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            "Expected bottom-left warhead dock height < 115.dp on 360dp landscape, got ${dockBounds.height}",
            dockBounds.height < 115.dp,
        )

        composeRule
            .onNodeWithTag("hud_reload_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertContentDescriptionContains("Reload weapon")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "7 of 10 rounds"))
            .performClick()
        assertEquals(1, reloadClicks)

        maybeSaveScreenshot("overhaul_combat_hud.png")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w800dp-h360dp-land-xhdpi")
    fun captureAndVerify_combatHudWithOptInCompactJoystick() {
        var fireClicks = 0
        composeRule.setContent {
            AtomStrikeTheme {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color(0xFF0E1B2B), Color(0xFF1A2838)))),
                ) {
                    CombatHud(
                        hud =
                            GameHudState(
                                phase = GamePhase.PLAYING,
                                wave = 4,
                                score = 24_800,
                                hull = 92f,
                                maxHull = 120f,
                                shield = 45f,
                                maxShield = 60f,
                                selectedMap = BattleMap.CAIRO,
                                weatherPhase = WeatherPhase.SANDSTORM,
                                weaponState =
                                    WeaponSystemState(
                                        ammo = 7,
                                        maxAmmo = 10,
                                        heat = 0.58f,
                                        isOverheated = false,
                                        isReloading = false,
                                        reloadProgress = 1f,
                                    ),
                            ),
                        sfxEnabled = true,
                        joystickControlEnabled = true,
                        onPause = {},
                        onToggleSfx = {},
                        onFireSuperweapon = {},
                        onSelectWarhead = {},
                        onJoystickAim = { _, _, _ -> },
                        onFireAtCurrentAim = { fireClicks++ },
                        onReloadWeapon = {},
                    )
                }
            }
        }
        val padBounds =
            composeRule
                .onNodeWithTag("aim_joystick_pad")
                .assertIsDisplayed()
                .assertContentDescriptionContains("Aim joystick")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Ready"))
                .getUnclippedBoundsInRoot()
        assertEquals(84.dp.value, padBounds.width.value, 1.5f)
        assertEquals(84.dp.value, padBounds.height.value, 1.5f)

        val fireBounds =
            composeRule
                .onNodeWithTag("aim_fire_button")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .assertContentDescriptionContains("Fire weapon")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Ready"))
                .getUnclippedBoundsInRoot()
        assertEquals(48.dp.value, fireBounds.width.value, 1.5f)
        assertEquals(48.dp.value, fireBounds.height.value, 1.5f)

        composeRule.onNodeWithTag("hud_warhead_dock").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_reload_button").assertIsDisplayed()
        composeRule.onNodeWithTag("aim_fire_button").performClick()
        assertEquals(1, fireClicks)

        maybeSaveScreenshot("overhaul_combat_hud_joystick.png")
    }

    @Test
    fun aimFireButtonRemainsClickableDuringReloadAndOverheat_andShowsDeniedFeedback() {
        var fireTaps = 0
        composeRule.setContent {
            AtomStrikeTheme {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color(0xFF14243B), Color(0xFF1D334A)))),
                ) {
                    CombatHud(
                        hud =
                            GameHudState(
                                phase = GamePhase.PLAYING,
                                wave = 1,
                                score = 450,
                                waveEnemiesRemaining = 5,
                                deniedFireSeq = 1,
                                deniedFireReason = com.example.game.DeniedFireReason.RELOADING,
                                weaponState =
                                    WeaponSystemState(
                                        ammo = 0,
                                        maxAmmo = 6,
                                        heat = 0.72f,
                                        isOverheated = false,
                                        isReloading = true,
                                        reloadProgress = 0.45f,
                                    ),
                            ),
                        sfxEnabled = true,
                        joystickControlEnabled = true,
                        onPause = {},
                        onToggleSfx = {},
                        onFireSuperweapon = {},
                        onSelectWarhead = {},
                        onJoystickAim = { _, _, _ -> },
                        onFireAtCurrentAim = { fireTaps += 1 },
                        onReloadWeapon = {},
                    )
                }
            }
        }
        composeRule.onNodeWithText("LOAD").assertIsDisplayed()
        composeRule.onNodeWithTag("aim_fire_button").assertIsDisplayed().performClick()
        assertEquals(1, fireTaps)
        maybeSaveScreenshot("overhaul_combat_hud_denied_reload.png")
    }

    @Test
    fun captureAndVerify_compactFloatingUpgradeDock() {
        var picked: UpgradeId? = null
        val choices =
            listOf(
                UpgradeCatalog.all.first { it.id == UpgradeId.CLUSTER_MUNITIONS },
                UpgradeCatalog.all.first { it.id == UpgradeId.CIWS_RAILGUNS },
                UpgradeCatalog.all.first { it.id == UpgradeId.AEGIS_CAPACITOR },
            )
        composeRule.setContent {
            AtomStrikeTheme {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color(0xFF14243B), Color(0xFF1D334A)))),
                ) {
                    UpgradeDraftOverlay(
                        hud =
                            GameHudState(
                                phase = GamePhase.UPGRADE_DRAFT,
                                wave = 3,
                                upgradeChoices = choices,
                                canRerollDraft = true,
                                draftRerollsRemaining = 1,
                            ),
                        onPickUpgrade = { picked = it.id },
                        onReroll = {},
                        onSkip = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("upgrade_card_0").assertIsDisplayed()
        composeRule.onNodeWithTag("upgrade_card_1").assertIsDisplayed()
        composeRule.onNodeWithTag("upgrade_card_2").assertIsDisplayed()
        maybeSaveScreenshot("overhaul_upgrade_dock.png", isDialogModal = true)
        composeRule.onNodeWithTag("upgrade_card_1").performClick()
        assertEquals(UpgradeId.CIWS_RAILGUNS, picked)
    }

    @Test
    fun captureAndVerify_detailedEnemyGalleryInCodex() {
        composeRule.setContent {
            AtomStrikeTheme {
                Box(modifier = Modifier.fillMaxSize().background(Color(0xFF09121F))) {
                    CodexOverlay(onClose = {})
                }
            }
        }
        composeRule.onNodeWithTag("enemy_gallery_root").assertIsDisplayed()
        composeRule.onNodeWithTag("enemy_gallery_detail_card").assertIsDisplayed()
        composeRule.onNodeWithTag("enemy_gallery_tile_CYBORG_SHIELD_GUARD").assertIsDisplayed().performClick()
        maybeSaveScreenshot("overhaul_enemy_gallery.png", isDialogModal = true)
    }
}

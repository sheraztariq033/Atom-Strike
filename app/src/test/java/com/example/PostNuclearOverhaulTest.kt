package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.audio.ProceduralSoundEngine
import com.example.data.AtomStrikeDatabase
import com.example.data.BattleMap
import com.example.data.BulkBuyMode
import com.example.data.CareerProfile
import com.example.data.DifficultyMode
import com.example.data.EnemyArchetype
import com.example.data.GameRepository
import com.example.data.PurchaseResult
import com.example.data.SettlementBranch
import com.example.data.SettlementCatalog
import com.example.data.SettlementCombatBonuses
import com.example.data.SettlementProgressEntity
import com.example.data.SettlementUpgradeMath
import com.example.data.SiloSkin
import com.example.data.StrongholdTier
import com.example.data.VillainCategory
import com.example.data.VillainCodexCatalog
import com.example.game.EarthGlobeMath
import com.example.game.EnemyUnit
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.game.GameSimulation
import com.example.game.GlobeInertia
import com.example.game.GlobePinHitCandidate
import com.example.game.SimulationListener
import com.example.ui.EarthGlobeOverlay
import com.example.ui.EnemyGalleryContent
import com.example.ui.RaidIntroOverlay
import com.example.ui.SettlementUpgradesOverlay
import com.example.ui.TitleOverlay
import com.example.ui.theme.AtomStrikeTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class PostNuclearOverhaulTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun maybeSaveScreenshot(
        fileName: String,
        isDialogModal: Boolean = false,
    ) {
        val dir = System.getenv("CAPTURE_OVERHAUL_SCREENSHOTS") ?: System.getProperty("captureOverhaulScreenshots")
        if (dir.isNullOrBlank()) return
        composeRule.waitForIdle()
        Thread.sleep(160L)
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
    fun settlementUpgradeSystem_supports1200UpgradesPerAreaWithBulkBuyAndMilestones() {
        assertEquals(6, SettlementBranch.entries.size)
        assertEquals(200, SettlementBranch.MAX_LEVEL_PER_BRANCH)
        assertEquals(1_200, SettlementBranch.TOTAL_UPGRADES_PER_AREA)

        // Cost scales monotonically across levels 0..199
        val cost0 = SettlementBranch.FORTIFICATION.costForLevel(0)
        val cost50 = SettlementBranch.FORTIFICATION.costForLevel(50)
        val cost150 = SettlementBranch.FORTIFICATION.costForLevel(150)
        assertTrue(cost0 > 0)
        assertTrue(cost50 > cost0)
        assertTrue(cost150 > cost50)

        // Bulk-buy x1, x10, x100, and MAX respect alloy balance & level 200 cap
        val x10 =
            SettlementUpgradeMath.quoteBulkPurchase(
                branch = SettlementBranch.WEAPONS_TURRETS,
                currentLevel = 10,
                alloyBalance = 1_000_000,
                mode = BulkBuyMode.X10,
            )
        assertEquals(10, x10.levelsToBuy)
        assertEquals(20, x10.targetLevel)
        assertTrue(x10.canAfford)
        assertTrue(x10.totalCost > 0)

        val x100 =
            SettlementUpgradeMath.quoteBulkPurchase(
                branch = SettlementBranch.TERRAFORMING_BIODOME,
                currentLevel = 150,
                alloyBalance = 50_000_000,
                mode = BulkBuyMode.X100,
            )
        assertEquals(50, x100.levelsToBuy)
        assertEquals(200, x100.targetLevel)
        assertTrue(x100.canAfford)

        val maxAffordable =
            SettlementUpgradeMath.quoteBulkPurchase(
                branch = SettlementBranch.REACTOR_HARVESTERS,
                currentLevel = 0,
                alloyBalance = 500,
                mode = BulkBuyMode.MAX,
            )
        assertTrue("MAX should purchase at least 1 level when affordable", maxAffordable.levelsToBuy >= 1)
        assertTrue("MAX cost must not exceed budget", maxAffordable.totalCost <= 500)
        assertTrue(maxAffordable.canAfford)

        // Stronghold evolution tiers span 1..6 and advance with total upgrades & terraforming
        assertEquals(6, StrongholdTier.entries.size)
        val tier1 = StrongholdTier.forProgress(totalUpgrades = 0, terraformingPercent = 0)
        val tier4 = StrongholdTier.forProgress(totalUpgrades = 600, terraformingPercent = 65)
        val tier6 = StrongholdTier.forProgress(totalUpgrades = 1_100, terraformingPercent = 96)
        assertEquals(StrongholdTier.BASTION_OUTPOST, tier1)
        assertEquals(StrongholdTier.WORLD_TREE_SANCTUARY, tier4)
        assertEquals(StrongholdTier.SKY_BASTION_EDEN, tier6)

        // Milestones exist for every branch
        for (branch in SettlementBranch.entries) {
            val next = branch.nextMilestone(currentLevel = 0)
            assertNotNull("Expected milestone for $branch", next)
        }
    }

    @Test
    fun catalogs_haveValidBundledArtworkResourcesAndFullCoverage() {
        val resources = composeRule.activity.resources

        assertEquals(21, EnemyArchetype.entries.size)
        for (archetype in EnemyArchetype.entries) {
            assertTrue("Missing portraitRes for $archetype", archetype.portraitRes != 0)
            val resName = resources.getResourceEntryName(archetype.portraitRes)
            assertTrue("Unexpected empty resName for $archetype", resName.isNotBlank())
        }

        assertTrue("Expected at least 32 villain codex entries", VillainCodexCatalog.all.size >= 32)
        for (entry in VillainCodexCatalog.all) {
            assertTrue("Missing portraitRes for ${entry.id}", entry.portraitRes != 0)
            assertTrue(resources.getResourceEntryName(entry.portraitRes).isNotBlank())
        }

        for (tier in StrongholdTier.entries) {
            assertTrue("Missing artworkRes for $tier", tier.artworkRes != 0)
            assertTrue(resources.getResourceEntryName(tier.artworkRes).isNotBlank())
        }

        // Every BattleMap has a global settlement on the 3D Earth Globe
        assertEquals(BattleMap.entries.size, SettlementCatalog.settlements.size)
        for (map in BattleMap.entries) {
            val spec = SettlementCatalog.specFor(map)
            assertEquals(map, spec.map)
            assertTrue(spec.latDeg in -85f..85f)
            assertTrue(spec.lonDeg in -180f..180f)
        }
    }

    @Test
    fun earthGlobeMath_handlesProjectionRotationInertiaFocusSnapAndHitTesting() {
        val radius = 140f
        val cx = 240f
        val cy = 195f

        // Focus-snap Tokyo so it sits on the front center of the globe
        val tokyo = SettlementCatalog.specFor(BattleMap.TOKYO)
        val focusedRot = EarthGlobeMath.rotationToFocus(tokyo.latDeg, tokyo.lonDeg)
        val projectedTokyo =
            EarthGlobeMath.projectLatLon(
                latDeg = tokyo.latDeg,
                lonDeg = tokyo.lonDeg,
                rotation = focusedRot,
                centerX = cx,
                centerY = cy,
                radiusPx = radius,
            )
        assertTrue("Focused pin must be on front hemisphere", projectedTokyo.isVisible)
        assertTrue("Focused pin depthZ should be close to 1.0", projectedTokyo.depthZ > 0.9f)
        assertEquals(cx, projectedTokyo.screenX, 6f)
        assertEquals(cy, projectedTokyo.screenY, 6f)

        // Dragging updates yaw & pitch and clamps pitch safely
        val dragged =
            EarthGlobeMath.applyDragDelta(
                current = focusedRot,
                dragDeltaX = 80f,
                dragDeltaY = 600f,
                radiusPx = radius,
            )
        assertTrue("Pitch must stay clamped within safe bounds", dragged.pitchRad in -1.25f..1.25f)

        // Inertia decays smoothly toward zero
        val (rotAfter, inertiaAfter) =
            EarthGlobeMath.stepInertia(
                rotation = focusedRot,
                inertia = GlobeInertia(yawVelocityRadPerSec = 2.0f, pitchVelocityRadPerSec = -1.0f),
                dtSec = 0.04f,
            )
        assertTrue(rotAfter.yawRad != focusedRot.yawRad)
        assertTrue(kotlin.math.abs(inertiaAfter.yawVelocityRadPerSec) < 2.0f)

        // Hit-testing selects the visible pin nearest to tap
        val hit =
            EarthGlobeMath.hitTestPin(
                tapX = projectedTokyo.screenX + 4f,
                tapY = projectedTokyo.screenY - 3f,
                candidates = listOf(GlobePinHitCandidate(tokyo.map, projectedTokyo)),
                hitRadiusPx = 28f,
            )
        assertEquals(BattleMap.TOKYO, hit)
        assertTrue("Expected at least 6 stylized continents", EarthGlobeMath.continentPolygons.size >= 6)
    }

    @Test
    fun simulation_appliesSettlementBonusesAndEmitsStrongholdTerraformingHud() {
        val soundEngine = ProceduralSoundEngine(composeRule.activity.applicationContext)
        val sim = GameSimulation(soundEngine)
        try {
            val upgradedSettlement =
                SettlementProgressEntity(
                    mapName = BattleMap.TOKYO.name,
                    isReclaimed = true,
                    fortificationLevel = 110,
                    weaponsLevel = 100,
                    reactorLevel = 90,
                    terraformingLevel = 140,
                    countermeasuresLevel = 85,
                    orbitalLevel = 95,
                    terraformingPercent = 68,
                    strongholdTier = 4,
                    missionsCompleted = 6,
                )
            val bonuses = SettlementCombatBonuses.fromEntity(upgradedSettlement)
            assertTrue(bonuses.hullMultiplier > 1.2f)
            assertTrue(bonuses.damageMultiplier > 1.2f)
            assertTrue(bonuses.terraformingPercent >= 60)
            assertTrue(bonuses.strongholdTier.tierNumber >= 4)

            var latestHud: GameHudState? = null
            sim.listener =
                object : SimulationListener {
                    override fun onHudSnapshot(state: GameHudState) {
                        latestHud = state
                    }

                    override fun onRunEnded(
                        runId: Long,
                        score: Int,
                        wave: Int,
                        kills: Int,
                        bossesDefeated: Int,
                        difficulty: DifficultyMode,
                        skin: SiloSkin,
                        map: BattleMap,
                    ) = Unit
                }

            sim.setSettlementBonuses(bonuses)
            sim.selectMap(BattleMap.TOKYO)
            sim.startNewRun(playRaidIntro = false)
            sim.drainPendingCommands()
            repeat(5) { sim.step(0.05f) }

            val hud = requireNotNull(latestHud) { "Expected HUD snapshot from simulation" }
            assertEquals(bonuses.strongholdTier.tierNumber, hud.strongholdTier)
            assertEquals(bonuses.terraformingPercent, hud.terraformingPercent)
            assertEquals(upgradedSettlement.totalUpgradeLevels, hud.settlementTotalUpgrades)
            assertTrue("Upgraded maxHull should exceed base 100", hud.maxHull > 110f)
        } finally {
            soundEngine.release()
        }
    }

    @Test
    fun migration11To12_createsSettlementProgressTableAndPersistsUpgrades() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "migration_11_12_test.db"
            context.deleteDatabase(dbName)

            val dbFile = context.getDatabasePath(dbName)
            dbFile.parentFile?.mkdirs()

            // Create an authentic version 11 database directly from exported Room schema 11.json
            val schemaV11File = File("schemas/com.example.data.AtomStrikeDatabase/11.json")
            assertTrue("Expected schema 11.json at ${schemaV11File.absolutePath}", schemaV11File.exists())
            val schemaJson = JSONObject(schemaV11File.readText())
            val entities = schemaJson.getJSONObject("database").getJSONArray("entities")

            SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { sqlite ->
                for (i in 0 until entities.length()) {
                    val entityObj = entities.getJSONObject(i)
                    val tableName = entityObj.getString("tableName")
                    val createSql = entityObj.getString("createSql").replace("\${TABLE_NAME}", tableName)
                    sqlite.execSQL(createSql)
                }
                sqlite.execSQL(
                    """
                    INSERT INTO `career_profile` (
                        `id`, `totalKills`, `totalBossesDefeated`, `highestWave`, `highestScore`, `totalRuns`,
                        `selectedSkinName`, `selectedDifficultyName`, `selectedMapName`, `sfxEnabled`, `sfxVolume`,
                        `hapticsEnabled`, `reducedMotionEnabled`, `reducedFlashAndShake`, `alloyBalance`,
                        `hullUpgradeRank`, `fireRateUpgradeRank`, `warheadUpgradeRank`, `shieldUpgradeRank`,
                        `turretUpgradeRank`, `reactorUpgradeRank`, `selectedShipName`, `unlockedShipNames`,
                        `dailyBountyEpochDay`, `dailyBountyProgress`, `dailyBountyClaimed`, `loginStreakDays`,
                        `lastStreakRewardClaimedEpochDay`, `tutorialCompleted`, `commandCredits`, `currentStreak`,
                        `bestStreak`, `lastStreakEpochDay`, `completedContractsTotal`, `completedDailyOpsTotal`,
                        `unlockedBadges`, `highestStoryChapterUnlocked`, `completedStoryChaptersCsv`
                    ) VALUES (
                        1, 100, 2, 8, 45000, 4,
                        'DESERT_VANGUARD', 'STANDARD', 'TOKYO', 1, 1.0,
                        1, 0, 0, 25000,
                        0, 0, 0, 0,
                        0, 0, 'VANGUARD_MK1', 'VANGUARD_MK1',
                        0, 0, 0, 1,
                        0, 1, 0, 0,
                        0, 0, 0, 0,
                        '', 2, '1'
                    )
                    """.trimIndent(),
                )
                sqlite.version = 11
            }

            val migratedDb =
                Room
                    .databaseBuilder(context, AtomStrikeDatabase::class.java, dbName)
                    .addMigrations(*AtomStrikeDatabase.MIGRATIONS)
                    .allowMainThreadQueries()
                    .build()

            try {
                val repo = GameRepository(database = migratedDb)
                repo.ensureSettlementsInitialized()
                val initial = repo.settlements.first()
                assertEquals(BattleMap.entries.size, initial.size)

                // Unreclaimed sectors must reject upgrades until reclaimed through combat
                val blocked =
                    repo.purchaseSettlementUpgrade(
                        map = BattleMap.TOKYO,
                        branch = SettlementBranch.TERRAFORMING_BIODOME,
                        mode = BulkBuyMode.X10,
                    )
                assertTrue("Expected PurchaseResult.SettlementNotReclaimed, got $blocked", blocked is PurchaseResult.SettlementNotReclaimed)

                repo.recordSettlementMissionProgress(BattleMap.TOKYO, waveReached = 9, bossesDefeated = 1)

                val result =
                    repo.purchaseSettlementUpgrade(
                        map = BattleMap.TOKYO,
                        branch = SettlementBranch.TERRAFORMING_BIODOME,
                        mode = BulkBuyMode.X10,
                    )
                assertTrue("Expected PurchaseResult.Success, got $result", result is PurchaseResult.Success)
            } finally {
                migratedDb.close()
            }

            // Reopen and verify persistence
            val reopened =
                Room
                    .databaseBuilder(context, AtomStrikeDatabase::class.java, dbName)
                    .addMigrations(*AtomStrikeDatabase.MIGRATIONS)
                    .allowMainThreadQueries()
                    .build()
            try {
                val persisted = reopened.settlementProgressDao().getByMap(BattleMap.TOKYO.name)
                assertNotNull(persisted)
                assertEquals(10, persisted!!.terraformingLevel)
                assertTrue(persisted.isReclaimed)
                assertEquals(1, persisted.missionsCompleted)
            } finally {
                reopened.close()
                context.deleteDatabase(dbName)
            }
        }

    @Test
    fun captureAndVerify_earthGlobeOverlayLandscape() {
        val sampleSettlements =
            mapOf(
                BattleMap.NEW_YORK to
                    SettlementProgressEntity(
                        mapName = BattleMap.NEW_YORK.name,
                        isReclaimed = true,
                        fortificationLevel = 120,
                        weaponsLevel = 95,
                        reactorLevel = 80,
                        terraformingLevel = 140,
                        countermeasuresLevel = 100,
                        orbitalLevel = 75,
                        missionsCompleted = 7,
                    ),
                BattleMap.TOKYO to
                    SettlementProgressEntity(
                        mapName = BattleMap.TOKYO.name,
                        isReclaimed = true,
                        fortificationLevel = 85,
                        weaponsLevel = 72,
                        reactorLevel = 65,
                        terraformingLevel = 110,
                        countermeasuresLevel = 70,
                        orbitalLevel = 58,
                        terraformingPercent = 62,
                        strongholdTier = 4,
                        missionsCompleted = 5,
                    ),
                BattleMap.LONDON to
                    SettlementProgressEntity(
                        mapName = BattleMap.LONDON.name,
                        isReclaimed = true,
                        fortificationLevel = 45,
                        terraformingLevel = 60,
                        missionsCompleted = 3,
                    ),
            )
        var openedUpgradesFor: BattleMap? = null

        composeRule.setContent {
            AtomStrikeTheme {
                Box(modifier = Modifier.fillMaxSize().background(Color(0xFF060C16))) {
                    EarthGlobeOverlay(
                        selectedMap = BattleMap.TOKYO,
                        settlements = sampleSettlements,
                        alloyBalance = 18_450,
                        onSelectMap = {},
                        onOpenUpgrades = { openedUpgradesFor = it },
                        onDeployMission = {},
                        onClose = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("earth_globe_modal").assertIsDisplayed()
        composeRule.onNodeWithTag("earth_globe_canvas").assertIsDisplayed()
        composeRule.onNodeWithTag("globe_open_upgrades_button").assertIsDisplayed().performClick()
        assertEquals(BattleMap.TOKYO, openedUpgradesFor)
        maybeSaveScreenshot("earth_globe.png", isDialogModal = true)
    }

    @Test
    fun captureAndVerify_settlementUpgradesOverlayLandscape() {
        val tokyoSettlement =
            SettlementProgressEntity(
                mapName = BattleMap.TOKYO.name,
                isReclaimed = true,
                fortificationLevel = 115,
                weaponsLevel = 95,
                reactorLevel = 88,
                terraformingLevel = 145,
                countermeasuresLevel = 82,
                orbitalLevel = 90,
                terraformingPercent = 72,
                strongholdTier = 4,
                missionsCompleted = 6,
            )
        var purchasedBranch: SettlementBranch? = null
        var purchasedMode: BulkBuyMode? = null

        composeRule.setContent {
            AtomStrikeTheme {
                Box(modifier = Modifier.fillMaxSize().background(Color(0xFF060C16))) {
                    SettlementUpgradesOverlay(
                        map = BattleMap.TOKYO,
                        settlement = tokyoSettlement,
                        alloyBalance = 2_500_000,
                        onPurchaseUpgrade = { _, branch, mode ->
                            purchasedBranch = branch
                            purchasedMode = mode
                        },
                        onBackToGlobe = {},
                        onClose = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("settlement_upgrades_modal").assertIsDisplayed()
        composeRule.onNodeWithTag("bulk_buy_X100").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("upgrade_branch_FORTIFICATION").assertIsDisplayed().performClick()
        assertEquals(SettlementBranch.FORTIFICATION, purchasedBranch)
        assertEquals(BulkBuyMode.X100, purchasedMode)
        maybeSaveScreenshot("settlement_upgrades.png", isDialogModal = true)
    }

    @Test
    fun captureAndVerify_enemyGalleryOverlayLandscape() {
        composeRule.setContent {
            AtomStrikeTheme {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(Color(0xFF080F1B))
                            .padding(14.dp),
                ) {
                    EnemyGalleryContent(modifier = Modifier.fillMaxSize())
                }
            }
        }

        composeRule.onNodeWithTag("enemy_gallery_root").assertIsDisplayed()
        composeRule.onNodeWithTag("enemy_gallery_detail_card").assertIsDisplayed()
        composeRule.onNodeWithTag("enemy_gallery_search").assertIsDisplayed()
        composeRule.onNodeWithTag("enemy_gallery_cat_${VillainCategory.ALL.name}").assertIsDisplayed()
        composeRule.onNodeWithTag("enemy_gallery_faction_filter").assertIsDisplayed()
        composeRule.onNodeWithTag("enemy_gallery_area_filter").assertIsDisplayed()
        composeRule.onNodeWithTag("enemy_gallery_tier_filter").assertIsDisplayed()
        maybeSaveScreenshot("enemy_gallery.png")

        // Switch to the 1,200 Enemy Upgrades / Evolution Tiers inspector
        composeRule.onNodeWithTag("enemy_gallery_tab_evolution").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("enemy_evolution_inspector").assertIsDisplayed()
        maybeSaveScreenshot("enemy_evolution.png")
    }

    @Test
    fun captureAndVerify_raidIntroOverlordCardLandscape() {
        composeRule.setContent {
            AtomStrikeTheme {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xFF1A1026), Color(0xFF101C30), Color(0xFF08101C)),
                                ),
                            ),
                ) {
                    RaidIntroOverlay(
                        hud =
                            GameHudState(
                                phase = GamePhase.RAID_INTRO,
                                selectedMap = BattleMap.TOKYO,
                                raidIntroProgress = 0.45f,
                                raidIntroStageLabel = "CYBER-SAMURAI RAID FORCE INBOUND",
                                storyChapterNumber = 2,
                                storyChapterCodeName = "SHOGUN CIRCUIT BREACH",
                            ),
                        onSkip = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("raid_intro_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("raid_intro_overlord_card").assertIsDisplayed()
        maybeSaveScreenshot("raid_intro.png")
    }

    @Test
    fun captureAndVerify_titleHubWithGlobeButtonLandscape() {
        val profile =
            CareerProfile(
                totalKills = 620,
                totalBossesDefeated = 11,
                highestWave = 18,
                highestScore = 215_000,
                totalRuns = 16,
                alloyBalance = 18_450,
                selectedSkinName = SiloSkin.DESERT_VANGUARD.name,
                selectedDifficultyName = DifficultyMode.STANDARD.name,
                selectedMapName = BattleMap.TOKYO.name,
                highestStoryChapterUnlocked = 5,
                completedStoryChaptersCsv = "1,2,3,4",
            )
        var openedGlobe = false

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
                        onOpenEarthGlobe = { openedGlobe = true },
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
        composeRule.onNodeWithTag("earth_globe_button").assertIsDisplayed().performClick()
        assertTrue(openedGlobe)
        maybeSaveScreenshot("title_hub.png")
    }

    @Test
    fun earthGlobeOverlay_disablesUpgradeCtaForUnreclaimedSector() {
        var openedUpgrades = false
        composeRule.setContent {
            AtomStrikeTheme {
                Box(modifier = Modifier.fillMaxSize().background(Color(0xFF060C16))) {
                    EarthGlobeOverlay(
                        selectedMap = BattleMap.TOKYO,
                        settlements =
                            mapOf(
                                BattleMap.TOKYO to
                                    SettlementProgressEntity(
                                        mapName = BattleMap.TOKYO.name,
                                        isReclaimed = false,
                                    ),
                            ),
                        alloyBalance = 5_000,
                        onSelectMap = {},
                        onOpenUpgrades = { openedUpgrades = true },
                        onDeployMission = {},
                        onClose = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("globe_open_upgrades_button").assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithText("RECLAIM FIRST").assertIsDisplayed()
        assertFalse(openedUpgrades)
    }

    @Test
    fun recordCompletedRun_appliesReactorHarvesterAlloyMultiplier() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val db =
                Room
                    .inMemoryDatabaseBuilder(context, AtomStrikeDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            try {
                val repo = GameRepository(database = db)
                repo.ensureSettlementsInitialized()
                val baseRun =
                    repo.recordCompletedRun(
                        score = 4_000,
                        waveReached = 5,
                        kills = 30,
                        bossesDefeated = 1,
                        difficulty = DifficultyMode.STANDARD,
                        skin = SiloSkin.DESERT_VANGUARD,
                        map = BattleMap.NEW_YORK,
                    )
                // Upgrade REACTOR_HARVESTERS on reclaimed NEW_YORK to level 100 (+120% alloy)
                val boostedEntity =
                    db.settlementProgressDao().getByMap(BattleMap.NEW_YORK.name)!!.withBranchLevel(
                        SettlementBranch.REACTOR_HARVESTERS,
                        100,
                    )
                db.settlementProgressDao().upsert(boostedEntity)
                val boostedRun =
                    repo.recordCompletedRun(
                        score = 4_000,
                        waveReached = 5,
                        kills = 30,
                        bossesDefeated = 1,
                        difficulty = DifficultyMode.STANDARD,
                        skin = SiloSkin.DESERT_VANGUARD,
                        map = BattleMap.NEW_YORK,
                    )
                assertTrue(
                    "Expected Reactor Harvesters to boost Alloy (${boostedRun.alloyEarned} > ${baseRun.alloyEarned})",
                    boostedRun.alloyEarned > baseRun.alloyEarned,
                )
            } finally {
                db.close()
            }
        }

    @Test
    fun beginWave_reachesValkyrieAndCentaur_excludesGravityArchitect_andMarksAllSectorOverlordsAsBoss() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val soundEngine = ProceduralSoundEngine(context)
        try {
            val sim = GameSimulation(soundEngine)
            sim.setTutorialCompleted(true)
            val beginWaveMethod = GameSimulation::class.java.getDeclaredMethod("beginWave", Int::class.javaPrimitiveType)
            beginWaveMethod.isAccessible = true
            val pendingField = GameSimulation::class.java.getDeclaredField("pendingSpawns")
            pendingField.isAccessible = true

            // Check standard wave 6 spawns across multiple runs
            val seenRegular = mutableSetOf<EnemyArchetype>()
            for (trial in 0 until 8) {
                sim.returnToTitle()
                sim.setMap(BattleMap.NEW_YORK)
                sim.startNewRun(playRaidIntro = false)
                sim.drainPendingCommands()
                beginWaveMethod.invoke(sim, 6)
                @Suppress("UNCHECKED_CAST")
                val queue = pendingField.get(sim) as ArrayDeque<Any>
                for (entry in queue) {
                    val arch =
                        entry.javaClass
                            .getDeclaredField("archetype")
                            .apply { isAccessible = true }
                            .get(entry) as EnemyArchetype
                    seenRegular.add(arch)
                }
            }
            assertTrue("Expected VALKYRIE_DREADNOUGHT in standard waves", EnemyArchetype.VALKYRIE_DREADNOUGHT in seenRegular)
            assertTrue("Expected MECHA_CENTAUR in standard waves", EnemyArchetype.MECHA_CENTAUR in seenRegular)
            assertFalse("GRAVITY_ARCHITECT (boss) must not spawn in regular waves", EnemyArchetype.GRAVITY_ARCHITECT in seenRegular)

            // Verify every map's wave-5 sector overlord is flagged as isBoss = true
            for (map in BattleMap.entries) {
                sim.returnToTitle()
                sim.setMap(map)
                sim.startNewRun(playRaidIntro = false)
                sim.drainPendingCommands()
                beginWaveMethod.invoke(sim, 5)
                @Suppress("UNCHECKED_CAST")
                val queue = pendingField.get(sim) as ArrayDeque<Any>
                val bossEntry = queue.last()
                val arch =
                    bossEntry.javaClass
                        .getDeclaredField("archetype")
                        .apply { isAccessible = true }
                        .get(bossEntry) as EnemyArchetype
                val isBossFlag =
                    bossEntry.javaClass
                        .getDeclaredField("isBoss")
                        .apply { isAccessible = true }
                        .getBoolean(bossEntry)
                assertEquals(SettlementCatalog.specFor(map).overlordArchetype, arch)
                assertTrue("Expected wave 5 overlord on $map ($arch) to have isBoss=true", isBossFlag)
            }
        } finally {
            soundEngine.release()
        }
    }

    @Test
    fun stepEnemies_hoverUnitsStayAtHoverAltitudeNotHighFlight() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val soundEngine = ProceduralSoundEngine(context)
        try {
            val sim = GameSimulation(soundEngine)
            sim.setTutorialCompleted(true)
            sim.startNewRun(playRaidIntro = false)
            sim.enemies.clear()
            val chrono =
                EnemyUnit(
                    id = 9001,
                    archetype = EnemyArchetype.CHRONO_WEAVER,
                    x = 0f,
                    y = 2.4f,
                    z = -30f,
                    groundY = 0f,
                    hp = 600f,
                    maxHp = 600f,
                    isBoss = true,
                )
            sim.enemies.add(chrono)
            val stepEnemiesMethod = GameSimulation::class.java.getDeclaredMethod("stepEnemies", Float::class.javaPrimitiveType)
            stepEnemiesMethod.isAccessible = true
            stepEnemiesMethod.invoke(sim, 0.1f)
            val altitudeAboveGround = chrono.y - chrono.groundY
            assertTrue(
                "Expected hover unit CHRONO_WEAVER near hover altitude (~2.4f), got $altitudeAboveGround",
                altitudeAboveGround in 1.5f..3.5f,
            )
        } finally {
            soundEngine.release()
        }
    }
}

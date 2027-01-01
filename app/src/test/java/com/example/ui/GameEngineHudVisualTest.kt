package com.example.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.DifficultyMode
import com.example.data.WarheadMode
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.game.RadarBlip
import com.example.game.WeaponSystemState
import com.example.ui.theme.AtomStrikeTheme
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
@Config(sdk = [36], qualifiers = "w844dp-h390dp-land-xxhdpi")
class GameEngineHudVisualTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun maybeCaptureLandscapeScreenshot(fileName: String) {
        val dir = System.getenv("CAPTURE_GAME_ENGINE_UI_DIR")
        if (dir.isNullOrBlank()) return
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            val root = composeRule.activity.window.decorView
            if (root.width > 0 && root.height > 0) {
                val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                root.draw(canvas)
                val outDir = File(dir)
                outDir.mkdirs()
                FileOutputStream(File(outDir, fileName)).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
        }
    }

    @Test
    fun combatHud_rendersGameEngineGaugesRadarHitmarkerAndDiegeticHeatBarInLandscape() {
        val hud =
            GameHudState(
                phase = GamePhase.PLAYING,
                wave = 4,
                score = 24_850,
                kills = 42,
                combo = 6,
                overdriveActive = false,
                warheadMode = WarheadMode.THERMOBARIC,
                hull = 82f,
                maxHull = 100f,
                shield = 68f,
                maxShield = 100f,
                empCharge = 0.85f,
                laserCharge = 1.0f,
                nukeCharge = 0.55f,
                reticleActive = true,
                reticleX = 2.5f,
                reticleZ = -18f,
                activeBossName = "COLOSSUS DREADNOUGHT",
                activeBossHpFraction = 0.64f,
                waveEnemiesRemaining = 9,
                selectedMap = BattleMap.TOKYO,
                weaponState =
                    WeaponSystemState(
                        ammo = 14,
                        maxAmmo = 20,
                        heat = 0.68f,
                        isOverheated = false,
                        isReloading = false,
                    ),
                radarBlips =
                    listOf(
                        RadarBlip(normX = 0.25f, normZ = 0.22f, isBoss = true),
                        RadarBlip(normX = 0.62f, normZ = 0.35f, isAerial = true),
                        RadarBlip(normX = 0.44f, normZ = 0.52f, isElite = true),
                        RadarBlip(normX = 0.72f, normZ = 0.60f),
                        RadarBlip(normX = 0.31f, normZ = 0.66f),
                    ),
                hitmarkerAlpha = 0.92f,
                hitmarkerCrit = true,
                orbitYawDeg = 18f,
            )

        composeRule.setContent {
            AtomStrikeTheme {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xFF101826), Color(0xFF1A2232), Color(0xFF0E131D)),
                                ),
                            ),
                ) {
                    CombatHud(
                        hud = hud,
                        sfxEnabled = true,
                        onPause = {},
                        onToggleSfx = {},
                        onFireSuperweapon = {},
                        onSelectWarhead = {},
                        isPaused = true,
                    )
                }
            }
        }

        composeRule.onNodeWithTag("hud_vitals_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_shield_meter").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_hull_meter").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_wave_label").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_warhead_dock").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_drawer_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("pause_button").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_hitmarker").assertIsDisplayed()
        composeRule.onNodeWithTag("aim_joystick_pad").assertIsDisplayed()
        composeRule.onNodeWithTag("aim_fire_button").assertIsDisplayed()
        val joyBounds = composeRule.onNodeWithTag("aim_joystick_pad").fetchSemanticsNode().boundsInRoot
        val fireBounds = composeRule.onNodeWithTag("aim_fire_button").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue(
            "Virtual joystick must be anchored on the left and Fire button on the right",
            joyBounds.right < fireBounds.left,
        )

        maybeCaptureLandscapeScreenshot("hud_combat_landscape.png")

        // Expanding the collapsible top-right tactical drawer exposes radar, orbit azimuth, speed, SFX, and weather
        composeRule.onNodeWithTag("hud_drawer_toggle").performClick()
        composeRule.onNodeWithTag("hud_tactical_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_tactical_radar").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_orbit_azimuth_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_speed_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_sfx_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_weather_badge").assertIsDisplayed()
    }

    @Test
    fun titleOverlay_rendersChamferedGameEngineLobbyInLandscape() {
        composeRule.setContent {
            AtomStrikeTheme {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xFF0D1522), Color(0xFF1B273A), Color(0xFF0B1018)),
                                ),
                            ),
                ) {
                    TitleOverlay(
                        profile = CareerProfile(alloyBalance = 14_500, highestWave = 12, highestScore = 88_400),
                        selectedMap = BattleMap.TOKYO,
                        selectedDifficulty = DifficultyMode.HARDCORE,
                        atomCores = 420,
                        reducedMotionEnabled = true,
                        onSelectDifficulty = {},
                        onPlayNow = {},
                        onOpenMaps = {},
                        onOpenArmory = {},
                        onOpenCodex = {},
                        onOpenLeaderboard = {},
                        onToggleSfx = {},
                        onToggleHaptics = {},
                    )
                }
            }
        }

        // Minimal edge-anchored lobby leaves >=85% center showcase unobstructed
        composeRule.onNodeWithTag("title_minimal_brand").assertIsDisplayed()
        composeRule.onNodeWithTag("title_edge_icon_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("earth_globe_button").assertIsDisplayed()
        composeRule.onNodeWithTag("armory_button").assertIsDisplayed()
        composeRule.onNodeWithTag("shop_button").assertIsDisplayed()
        composeRule.onNodeWithTag("title_menu_drawer_button").assertIsDisplayed()
        composeRule.onNodeWithTag("title_primary_cta_group").assertIsDisplayed()
        maybeCaptureLandscapeScreenshot("title_lobby_landscape.png")

        // Secondary controls live cleanly inside the collapsible MENU drawer
        composeRule.onNodeWithTag("title_menu_drawer_button").performClick()
        composeRule.onNodeWithTag("title_menu_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("title_rpg_resource_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("title_map_banner").assertIsDisplayed()
    }
}

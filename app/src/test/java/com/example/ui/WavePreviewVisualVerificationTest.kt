package com.example.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.data.EnemyArchetype
import com.example.data.UpgradeCatalog
import com.example.data.UpgradeId
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.game.WavePreviewEnemyCount
import com.example.game.WavePreviewSummary
import com.example.ui.theme.AtomStrikeTheme
import com.example.ui.theme.ObsidianBackdrop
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
@Config(sdk = [36])
class WavePreviewVisualVerificationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun captureIfEnabled(fileName: String) {
        val dir = System.getenv("CAPTURE_SCREENSHOT_DIR") ?: return
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            val root = composeRule.activity.window.decorView
            if (root.width <= 0 || root.height <= 0) return@runOnUiThread
            val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            root.draw(canvas)
            val dialogDecor = ShadowDialog.getLatestDialog()?.window?.decorView
            if (dialogDecor != null && dialogDecor.width > 0 && dialogDecor.height > 0) {
                val dx = ((root.width - dialogDecor.width) / 2f).coerceAtLeast(0f)
                val dy = ((root.height - dialogDecor.height) / 2f).coerceAtLeast(0f)
                canvas.save()
                canvas.translate(dx, dy)
                dialogDecor.draw(canvas)
                canvas.restore()
            }
            val outFile = File(dir, fileName)
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    fun landscapeUpgradeDraftWave5BossPreview_rendersCleanly() {
        val choices =
            listOf(
                UpgradeCatalog.all.first { it.id == UpgradeId.REPAIR_NANOBOTS },
                UpgradeCatalog.all.first { it.id == UpgradeId.CLUSTER_MUNITIONS },
                UpgradeCatalog.all.first { it.id == UpgradeId.AEGIS_CAPACITOR },
            )
        val hud =
            GameHudState(
                phase = GamePhase.UPGRADE_DRAFT,
                wave = 4,
                hull = 84f,
                maxHull = 100f,
                shield = 100f,
                maxShield = 100f,
                upgradeChoices = choices,
                activeUpgrades =
                    mapOf(
                        UpgradeId.TWIN_SALVO to 1,
                        UpgradeId.CIWS_RAILGUNS to 2,
                    ),
                draftRerollsRemaining = 2,
                canRerollDraft = true,
                nextWavePreview =
                    WavePreviewSummary(
                        waveNumber = 5,
                        enemyCounts =
                            listOf(
                                WavePreviewEnemyCount(EnemyArchetype.COLOSSUS, 1),
                                WavePreviewEnemyCount(EnemyArchetype.VIPER, 4),
                                WavePreviewEnemyCount(EnemyArchetype.IRONCLAD, 3),
                                WavePreviewEnemyCount(EnemyArchetype.CYBORG_TROOPER, 5),
                            ),
                        totalEnemyCount = 13,
                        hasAerial = true,
                        hasArmored = true,
                        isBossWave = true,
                        bossName = EnemyArchetype.COLOSSUS.label,
                    ),
            )

        composeRule.setContent {
            AtomStrikeTheme {
                Box(modifier = Modifier.fillMaxSize().background(ObsidianBackdrop)) {
                    UpgradeDraftOverlay(
                        hud = hud,
                        onPickUpgrade = {},
                        onReroll = {},
                        onSkip = {},
                        onPause = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("draft_wave_preview_section").assertIsDisplayed()
        composeRule.onNodeWithTag("draft_boss_warning_badge").assertIsDisplayed()
        composeRule.onNodeWithText("1x COLOSSUS DREADNOUGHT").assertIsDisplayed()
        captureIfEnabled("upgrade_draft_wave5_landscape.png")
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    fun enemyGalleryColossusTacticalTip_rendersCleanly() {
        composeRule.setContent {
            AtomStrikeTheme {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(ObsidianBackdrop)
                            .padding(12.dp),
                ) {
                    EnemyGalleryContent()
                }
            }
        }

        composeRule.onNodeWithTag("enemy_gallery_tile_${EnemyArchetype.COLOSSUS.name}").performClick()
        composeRule.onNodeWithText(EnemyArchetype.COLOSSUS.tacticalTip).assertIsDisplayed()
        captureIfEnabled("enemy_gallery_tactical_tip.png")
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    fun pauseOverlayWithInstalledModulesAndCodexButton_rendersCleanly() {
        composeRule.setContent {
            AtomStrikeTheme {
                Box(modifier = Modifier.fillMaxSize().background(ObsidianBackdrop)) {
                    PauseOverlay(
                        sfxEnabled = true,
                        sfxVolume = 0.8f,
                        hapticsEnabled = true,
                        wave = 4,
                        score = 12_400,
                        kills = 52,
                        activeUpgrades =
                            mapOf(
                                UpgradeId.TWIN_SALVO to 1,
                                UpgradeId.CIWS_RAILGUNS to 2,
                                UpgradeId.AEGIS_CAPACITOR to 1,
                            ),
                        onToggleSfx = {},
                        onToggleHaptics = {},
                        onOpenCodex = {},
                        onResume = {},
                        onRestart = {},
                        onReturnMenu = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("pause_installed_modules_section").assertIsDisplayed()
        composeRule.onNodeWithText("SALVO x1").assertIsDisplayed()
        composeRule.onNodeWithText("CIWS x2").assertIsDisplayed()
        captureIfEnabled("pause_overlay_modules_codex.png")
    }
}

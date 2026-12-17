package com.example.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.example.BuildConfig
import com.example.GraphicsRecoveryBanner
import com.example.StorageRecoveryBanner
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
@Config(sdk = [36], qualifiers = "w412dp-h892dp-port-xxhdpi")
class SettingsOverlayTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun settingsOverlayRendersAllSectionsInvokesCallbacksAndDisplaysBuildVersion() {
        var sfxToggled = 0
        var hapticsToggled = 0
        var reducedFlashToggled = 0
        var reducedMotionToggled = 0
        var safeModeToggled = 0
        var diagnosticsCopied = 0
        var replayTrainingClicked = 0
        var closed = 0
        val liveVolumes = mutableListOf<Float>()
        val finishedVolumes = mutableListOf<Float>()

        composeRule.setContent {
            AtomStrikeTheme {
                SettingsOverlay(
                    sfxEnabled = true,
                    sfxVolume = 0.85f,
                    hapticsEnabled = true,
                    reducedFlashAndShake = false,
                    reducedMotionEnabled = false,
                    systemReducedMotion = false,
                    graphicsSafeMode = false,
                    storageSynced = true,
                    onToggleSfx = { sfxToggled++ },
                    onSfxVolumeChange = { liveVolumes.add(it) },
                    onSfxVolumeChangeFinished = { finishedVolumes.add(it) },
                    onToggleHaptics = { hapticsToggled++ },
                    onToggleReducedFlashAndShake = { reducedFlashToggled++ },
                    onToggleReducedMotion = { reducedMotionToggled++ },
                    onToggleGraphicsSafeMode = { safeModeToggled++ },
                    onCopyDiagnostics = { diagnosticsCopied++ },
                    onReplayTraining = { replayTrainingClicked++ },
                    onClose = { closed++ },
                )
            }
        }

        val screenshotPath = System.getenv("CAPTURE_SETTINGS_SCREENSHOT")
        if (!screenshotPath.isNullOrBlank()) {
            composeRule.waitForIdle()
            composeRule.runOnUiThread {
                val dialogDecor = ShadowDialog.getLatestDialog()?.window?.decorView
                val root = dialogDecor ?: composeRule.activity.window.decorView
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

        composeRule.onNodeWithText("SETTINGS").assertIsDisplayed()
        composeRule.onNodeWithText("AUDIO").assertIsDisplayed()
        composeRule.onNodeWithText("ACCESSIBILITY").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_sfx_volume_percent").assertTextEquals("85%")

        composeRule.onNodeWithTag("settings_sfx_switch").performClick()
        composeRule.onNodeWithTag("settings_haptics_switch").performClick()
        composeRule.onNodeWithTag("settings_reduced_flash_switch").performClick()
        composeRule.onNodeWithTag("settings_reduced_motion_switch").performClick()

        composeRule.onNodeWithTag("settings_sfx_volume_slider").performTouchInput {
            down(Offset(width * 0.85f, centerY))
            moveTo(Offset(width * 0.25f, centerY))
            up()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_graphics_safe_mode_switch").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_copy_diagnostics_button").performScrollTo().performClick()
        composeRule.onNodeWithText("COPIED").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_replay_training_button").performScrollTo().performClick()

        composeRule
            .onNodeWithTag("settings_version_info")
            .performScrollTo()
            .assertTextEquals("Atom Strike v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Local Save Synced")

        composeRule.onNodeWithTag("settings_close_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings_header_close_button").assertIsDisplayed().performClick()

        assertEquals(1, sfxToggled)
        assertEquals(1, hapticsToggled)
        assertEquals(1, reducedFlashToggled)
        assertEquals(1, reducedMotionToggled)
        assertEquals(1, safeModeToggled)
        assertEquals(1, diagnosticsCopied)
        assertEquals(1, replayTrainingClicked)
        assertEquals(2, closed)
        assertTrue(liveVolumes.isNotEmpty())
        assertTrue(finishedVolumes.isNotEmpty())
    }

    @Test
    fun settingsOverlayLocksReducedMotionSwitchWhenSystemReducedMotionIsEnabled() {
        var reducedMotionToggled = 0

        composeRule.setContent {
            AtomStrikeTheme {
                SettingsOverlay(
                    sfxEnabled = true,
                    sfxVolume = 0.8f,
                    hapticsEnabled = true,
                    reducedFlashAndShake = false,
                    reducedMotionEnabled = true,
                    systemReducedMotion = true,
                    graphicsSafeMode = false,
                    onToggleSfx = {},
                    onSfxVolumeChange = {},
                    onSfxVolumeChangeFinished = {},
                    onToggleHaptics = {},
                    onToggleReducedFlashAndShake = {},
                    onToggleReducedMotion = { reducedMotionToggled++ },
                    onToggleGraphicsSafeMode = {},
                    onCopyDiagnostics = {},
                    onReplayTraining = {},
                    onClose = {},
                )
            }
        }

        composeRule
            .onNodeWithTag("settings_reduced_motion_switch")
            .assertIsDisplayed()
            .assertIsOn()
            .assertIsNotEnabled()
            .performClick()

        composeRule.onNodeWithText("Enabled by system Remove animations setting").assertIsDisplayed()
        assertEquals(0, reducedMotionToggled)
    }

    @Test
    fun recoveryBannersExposeRetrySafeModeDiagnosticsAndDismissActions() {
        var storageRetried = 0
        var storageDismissed = 0
        var graphicsRetried = 0
        var safeModeEnabled = 0
        var diagnosticsCopied = 0
        var graphicsDismissed = 0

        composeRule.setContent {
            AtomStrikeTheme {
                androidx.compose.foundation.layout.Column {
                    StorageRecoveryBanner(
                        onRetry = { storageRetried++ },
                        onDismiss = { storageDismissed++ },
                    )
                    GraphicsRecoveryBanner(
                        onRetry = { graphicsRetried++ },
                        onEnableSafeMode = { safeModeEnabled++ },
                        onCopyDiagnostics = { diagnosticsCopied++ },
                        onDismiss = { graphicsDismissed++ },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("storage_recovery_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("storage_recovery_retry_button").performClick()
        composeRule.onNodeWithTag("storage_recovery_dismiss_button").performClick()

        composeRule.onNodeWithTag("graphics_recovery_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("graphics_recovery_retry_button").performClick()
        composeRule.onNodeWithTag("graphics_recovery_safe_mode_button").performClick()
        composeRule.onNodeWithTag("graphics_recovery_diagnostics_button").performClick()
        composeRule.onNodeWithTag("graphics_recovery_dismiss_button").performClick()

        assertEquals(1, storageRetried)
        assertEquals(1, storageDismissed)
        assertEquals(1, graphicsRetried)
        assertEquals(1, safeModeEnabled)
        assertEquals(1, diagnosticsCopied)
        assertEquals(1, graphicsDismissed)
    }
}

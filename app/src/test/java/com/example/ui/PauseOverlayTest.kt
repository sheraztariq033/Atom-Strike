package com.example.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.example.data.UpgradeId
import com.example.game.GamePhase
import com.example.ui.theme.AtomStrikeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PauseOverlayTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `pause overlay displays volume slider and reduced flash toggle and invokes callbacks`() {
        var sfxToggled = 0
        var hapticsToggled = 0
        var reducedFlashToggled = 0
        var settingsOpened = 0
        val liveVolumes = mutableListOf<Float>()
        val finishedVolumes = mutableListOf<Float>()

        composeRule.setContent {
            AtomStrikeTheme {
                PauseOverlay(
                    sfxEnabled = true,
                    sfxVolume = 0.75f,
                    hapticsEnabled = true,
                    reducedFlashAndShake = false,
                    onToggleSfx = { sfxToggled++ },
                    onSfxVolumeChange = { liveVolumes.add(it) },
                    onSfxVolumeChangeFinished = { finishedVolumes.add(it) },
                    onToggleHaptics = { hapticsToggled++ },
                    onToggleReducedFlashAndShake = { reducedFlashToggled++ },
                    onResume = {},
                    onRestart = {},
                    onReturnMenu = {},
                    onOpenSettings = { settingsOpened++ },
                )
            }
        }

        composeRule.onNodeWithText("COMMAND PAUSED").assertIsDisplayed()
        composeRule.onNodeWithTag("pause_settings_button").assertIsDisplayed().performClick()
        assertEquals(1, settingsOpened)
        composeRule.onNodeWithText("SFX Audio").assertIsDisplayed()
        composeRule.onNodeWithText("SFX Volume").assertIsDisplayed()
        composeRule.onNodeWithTag("pause_sfx_volume_percent").assertTextEquals("75%")
        composeRule.onNodeWithText("Haptic Blast").assertIsDisplayed()
        composeRule.onNodeWithText("Reduce Flash & Shake").assertIsDisplayed()

        composeRule.onNodeWithTag("pause_sfx_switch").performClick()
        composeRule.onNodeWithTag("pause_haptics_switch").performClick()
        composeRule.onNodeWithTag("pause_reduced_flash_switch").performClick()

        assertEquals(1, sfxToggled)
        assertEquals(1, hapticsToggled)
        assertEquals(1, reducedFlashToggled)

        composeRule.onNodeWithTag("pause_sfx_volume_slider").performTouchInput {
            down(Offset(width * 0.75f, centerY))
            moveTo(Offset(width * 0.25f, centerY))
            up()
        }
        composeRule.waitForIdle()

        assertTrue("Expected live volume callbacks during drag", liveVolumes.isNotEmpty())
        assertTrue("Expected finished volume callback after drag", finishedVolumes.isNotEmpty())
        assertTrue("Expected volume to decrease after drag", finishedVolumes.last() < 0.75f)
    }

    @Test
    fun `pause overlay displays installed modules and opens and closes codex while keeping paused phase`() {
        var phase = GamePhase.PAUSED
        var resumeCalls = 0

        composeRule.setContent {
            var activeModal by remember { mutableStateOf(ActiveModal.NONE) }
            AtomStrikeTheme {
                if (activeModal == ActiveModal.CODEX) {
                    CodexOverlay(
                        onClose = { activeModal = ActiveModal.NONE },
                        onReplayTraining = {},
                    )
                } else {
                    PauseOverlay(
                        sfxEnabled = true,
                        hapticsEnabled = true,
                        wave = 4,
                        score = 12_400,
                        kills = 52,
                        activeUpgrades =
                            mapOf(
                                UpgradeId.TWIN_SALVO to 1,
                                UpgradeId.CIWS_RAILGUNS to 2,
                                UpgradeId.OVERCLOCK_AEGIS_SURGE to 1,
                            ),
                        onToggleSfx = {},
                        onToggleHaptics = {},
                        onOpenCodex = { activeModal = ActiveModal.CODEX },
                        onResume = {
                            resumeCalls++
                            phase = GamePhase.PLAYING
                        },
                        onRestart = {},
                        onReturnMenu = {},
                    )
                }
            }
        }

        // Installed modules strip is displayed with expected stacks
        composeRule.onNodeWithTag("pause_installed_modules_section").assertIsDisplayed()
        composeRule.onNodeWithTag("pause_installed_module_twin_salvo").assertIsDisplayed()
        composeRule.onNodeWithText("SALVO x1").assertIsDisplayed()
        composeRule.onNodeWithTag("pause_installed_module_ciws_railguns").assertIsDisplayed()
        composeRule.onNodeWithText("CIWS x2").assertIsDisplayed()
        composeRule.onNodeWithTag("pause_installed_module_overclock_aegis_surge").assertIsDisplayed()
        composeRule.onNodeWithText("OC AEGIS +1").assertIsDisplayed()

        // Tap Field Intel / Codex button -> opens CodexOverlay
        composeRule
            .onNodeWithTag("pause_codex_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("codex_modal").assertIsDisplayed()
        assertEquals(GamePhase.PAUSED, phase)
        assertEquals(0, resumeCalls)

        // Close CodexOverlay -> returns cleanly to PauseOverlay with GamePhase.PAUSED intact
        composeRule.onNodeWithTag("codex_close_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("pause_modal").assertIsDisplayed()
        composeRule.onNodeWithTag("pause_installed_modules_section").assertIsDisplayed()
        assertEquals(GamePhase.PAUSED, phase)
        assertEquals(0, resumeCalls)
    }
}

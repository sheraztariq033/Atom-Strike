package com.example.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsToggleable
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.data.BattleMap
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
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FastForwardToggleUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var rootView: View? = null

    private fun setViewportContent(
        widthDp: Dp,
        heightDp: Dp,
        content: @Composable () -> Unit,
    ) {
        composeRule.setContent {
            rootView = LocalView.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = 1f, fontScale = 1f),
            ) {
                AtomStrikeTheme {
                    Box(modifier = Modifier.size(widthDp, heightDp)) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            content()
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun assertNoHorizontalOverlap(
        left: DpRect,
        right: DpRect,
        leftLabel: String,
        rightLabel: String,
    ) {
        assertTrue(
            "$leftLabel right (${left.right}) overlaps $rightLabel left (${right.left})",
            left.right <= right.left + 0.5.dp,
        )
    }

    private fun maybeSaveScreenshot(filename: String) {
        if (System.getenv("CAPTURE_FF_SCREENSHOTS") != "true") return
        val view = rootView ?: return
        if (view.width <= 0 || view.height <= 0) return
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        composeRule.runOnUiThread {
            val canvas = Canvas(bitmap)
            canvas.drawColor(android.graphics.Color.parseColor("#0B0E14"))
            view.draw(canvas)
            val dialogView = ShadowDialog.getLatestDialog()?.window?.decorView
            if (dialogView != null && dialogView.width > 0 && dialogView.height > 0) {
                dialogView.draw(canvas)
            }
        }
        val outFile = File("/tmp", filename)
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        bitmap.recycle()
    }

    private fun sampleHud(speedMultiplier: Float): GameHudState =
        GameHudState(
            phase = GamePhase.PLAYING,
            wave = 3,
            score = 6400,
            kills = 18,
            hull = 92f,
            maxHull = 100f,
            shield = 84f,
            maxShield = 100f,
            waveEnemiesRemaining = 12,
            selectedMap = BattleMap.NEW_YORK,
            combatSpeedMultiplier = speedMultiplier,
        )

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-mdpi")
    fun combatHud_standardViewport_speedToggleTogglesAndDoesNotOverlap() {
        var fastForward by mutableStateOf(false)
        var toggleCount = 0

        setViewportContent(widthDp = 800.dp, heightDp = 360.dp) {
            CombatHud(
                hud = sampleHud(if (fastForward) 2.0f else 1.0f),
                sfxEnabled = true,
                onPause = {},
                onToggleSfx = {},
                onToggleFastForward = {
                    toggleCount += 1
                    fastForward = !fastForward
                },
                onFireSuperweapon = {},
                onSelectWarhead = {},
            )
        }

        val drawerToggle = composeRule.onNodeWithTag("hud_drawer_toggle").assertIsDisplayed().getUnclippedBoundsInRoot()
        val pause = composeRule.onNodeWithTag("pause_button").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertNoHorizontalOverlap(drawerToggle, pause, "hud_drawer_toggle", "pause_button")

        composeRule.onNodeWithTag("hud_drawer_toggle").performClick()
        composeRule.waitForIdle()

        val speedNode = composeRule.onNodeWithTag("hud_speed_toggle")
        speedNode
            .assertIsDisplayed()
            .assertIsToggleable()
            .assertIsOff()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        composeRule.onNodeWithText("1X", useUnmergedTree = true).assertIsDisplayed()

        val weather = composeRule.onNodeWithTag("hud_weather_badge").assertIsDisplayed().getUnclippedBoundsInRoot()
        val speed = speedNode.getUnclippedBoundsInRoot()
        val sfx = composeRule.onNodeWithTag("hud_sfx_toggle").assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue("hud_speed_toggle width (${speed.width}) should be >= 48.dp", speed.width >= 47.5.dp)
        assertTrue("hud_speed_toggle height (${speed.height}) should be >= 48.dp", speed.height >= 47.5.dp)
        assertNoHorizontalOverlap(speed, sfx, "hud_speed_toggle", "hud_sfx_toggle")
        assertTrue(
            "hud_weather_badge top (${weather.top}) should not overlap speed bottom (${speed.bottom})",
            weather.top >= speed.bottom - 0.5.dp,
        )
        maybeSaveScreenshot("combat_hud_fast_forward_1x.png")

        speedNode.performClick()
        composeRule.waitForIdle()

        assertEquals(1, toggleCount)
        speedNode.assertIsOn()
        composeRule.onNodeWithText("2X", useUnmergedTree = true).assertIsDisplayed()
        maybeSaveScreenshot("combat_hud_fast_forward_2x.png")
    }

    @Test
    @Config(qualifiers = "w380dp-h720dp-port-mdpi")
    fun combatHud_narrowViewport_speedToggleDoesNotOverlapTopRightControls() {
        setViewportContent(widthDp = 380.dp, heightDp = 720.dp) {
            CombatHud(
                hud = sampleHud(2.0f),
                sfxEnabled = true,
                onPause = {},
                onToggleSfx = {},
                onToggleFastForward = {},
                onFireSuperweapon = {},
                onSelectWarhead = {},
            )
        }

        val drawerToggle = composeRule.onNodeWithTag("hud_drawer_toggle").assertIsDisplayed().getUnclippedBoundsInRoot()
        val pause = composeRule.onNodeWithTag("pause_button").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertNoHorizontalOverlap(drawerToggle, pause, "hud_drawer_toggle", "pause_button")
        assertTrue("pause_button right (${pause.right}) should stay inside 380.dp", pause.right <= 380.5.dp)

        composeRule.onNodeWithTag("hud_drawer_toggle").performClick()
        composeRule.waitForIdle()

        val weather = composeRule.onNodeWithTag("hud_weather_badge").assertIsDisplayed().getUnclippedBoundsInRoot()
        val speed = composeRule.onNodeWithTag("hud_speed_toggle").assertIsDisplayed().getUnclippedBoundsInRoot()
        val sfx = composeRule.onNodeWithTag("hud_sfx_toggle").assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue("hud_speed_toggle width (${speed.width}) should be >= 48.dp", speed.width >= 47.5.dp)
        assertTrue("hud_speed_toggle height (${speed.height}) should be >= 48.dp", speed.height >= 47.5.dp)
        assertNoHorizontalOverlap(speed, sfx, "hud_speed_toggle", "hud_sfx_toggle")
        assertTrue(
            "hud_weather_badge top (${weather.top}) should not overlap speed bottom (${speed.bottom})",
            weather.top >= speed.bottom - 0.5.dp,
        )
    }

    @Test
    @Config(qualifiers = "w800dp-h400dp-land-mdpi")
    fun pauseOverlay_fastForwardSwitchTogglesState() {
        var fastForward by mutableStateOf(false)

        setViewportContent(widthDp = 800.dp, heightDp = 400.dp) {
            PauseOverlay(
                sfxEnabled = true,
                hapticsEnabled = true,
                fastForwardEnabled = fastForward,
                onToggleSfx = {},
                onToggleHaptics = {},
                onToggleFastForward = { fastForward = !fastForward },
                onResume = {},
                onRestart = {},
                onReturnMenu = {},
            )
        }

        val ffSwitch = composeRule.onNodeWithTag("pause_fast_forward_switch")
        ffSwitch
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsToggleable()
            .assertIsOff()

        ffSwitch.performClick()
        composeRule.waitForIdle()

        assertTrue(fastForward)
        ffSwitch.assertIsOn()
        maybeSaveScreenshot("pause_overlay_fast_forward.png")
    }
}

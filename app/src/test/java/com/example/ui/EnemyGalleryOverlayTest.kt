package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.example.data.EnemyArchetype
import com.example.ui.theme.AtomStrikeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w800dp-h360dp-land-xhdpi")
class EnemyGalleryOverlayTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun displaysExactTacticalTipForAllArchetypesWithoutClipping() {
        composeRule.setContent {
            AtomStrikeTheme {
                Box(modifier = Modifier.size(width = 760.dp, height = 300.dp)) {
                    EnemyGalleryContent()
                }
            }
        }

        EnemyArchetype.entries.forEach { archetype ->
            composeRule
                .onNodeWithTag("enemy_gallery_grid")
                .performScrollToNode(hasTestTag("enemy_gallery_tile_${archetype.name}"))
            composeRule
                .onNodeWithTag("enemy_gallery_tile_${archetype.name}")
                .performClick()

            composeRule.waitForIdle()

            composeRule
                .onNodeWithTag("enemy_gallery_tactical_tip_card")
                .performScrollTo()
                .assertIsDisplayed()

            composeRule
                .onNodeWithText(archetype.tacticalTip, substring = false)
                .performScrollTo()
                .assertIsDisplayed()
        }
    }

    @Test
    fun `EnemyGalleryContent does not recompose across 60 animation frames and updates on tile tap`() {
        composeRule.mainClock.autoAdvance = false

        var composeCount = 0
        composeRule.setContent {
            AtomStrikeTheme {
                CompositionLocalProvider(LocalReducedMotion provides false) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        EnemyGalleryContent(
                            onCompose = { composeCount++ },
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        val initialBaseline = composeCount
        assertTrue("Expected initial composition", initialBaseline >= 1)

        repeat(60) {
            composeRule.mainClock.advanceTimeBy(16L)
        }
        composeRule.waitForIdle()

        assertEquals(
            "EnemyGalleryContent must record zero extra recompositions across 60 frames with motion enabled",
            initialBaseline,
            composeCount,
        )

        // Tap another tile and confirm detail card updates and recomposes once
        composeRule
            .onNodeWithTag("enemy_gallery_tile_${EnemyArchetype.CYBORG_SHIELD_GUARD.name}")
            .assertIsDisplayed()
            .performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(EnemyArchetype.CYBORG_SHIELD_GUARD.label.uppercase()).assertIsDisplayed()
        val afterTapBaseline = composeCount
        assertTrue("Expected recomposition after selecting a new tile", afterTapBaseline > initialBaseline)

        repeat(60) {
            composeRule.mainClock.advanceTimeBy(16L)
        }
        composeRule.waitForIdle()

        assertEquals(
            "EnemyGalleryContent must record zero extra recompositions after selecting a new tile",
            afterTapBaseline,
            composeCount,
        )
    }

    @Test
    fun `EnemyGalleryContent renders static phase 0_5f and does not recompose when reduced motion is enabled`() {
        composeRule.mainClock.autoAdvance = false

        var composeCount = 0
        var latestPhaseProvider: (() -> Float)? = null

        composeRule.setContent {
            AtomStrikeTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    latestPhaseProvider = rememberEnemyGalleryPhaseProvider(LocalReducedMotion.current)
                    Box(modifier = Modifier.fillMaxSize()) {
                        EnemyGalleryContent(
                            onCompose = { composeCount++ },
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        val initialBaseline = composeCount
        assertEquals(0.5f, requireNotNull(latestPhaseProvider).invoke(), 0.0001f)

        repeat(60) {
            composeRule.mainClock.advanceTimeBy(16L)
        }
        composeRule.waitForIdle()

        assertEquals(0.5f, requireNotNull(latestPhaseProvider).invoke(), 0.0001f)
        assertEquals(
            "EnemyGalleryContent must record zero extra recompositions across 60 frames with reduced motion enabled",
            initialBaseline,
            composeCount,
        )
    }

    @Test
    fun `EnemyGalleryContent cleanly toggles reduced motion at runtime without leaking frame recompositions`() {
        composeRule.mainClock.autoAdvance = false

        var reducedMotion by mutableStateOf(false)
        var composeCount = 0
        var latestPhaseProvider: (() -> Float)? = null

        composeRule.setContent {
            AtomStrikeTheme {
                CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
                    latestPhaseProvider = rememberEnemyGalleryPhaseProvider(LocalReducedMotion.current)
                    Box(modifier = Modifier.fillMaxSize()) {
                        EnemyGalleryContent(
                            onCompose = { composeCount++ },
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        val motionBaseline = composeCount
        val initialPhase = requireNotNull(latestPhaseProvider).invoke()
        repeat(60) {
            composeRule.mainClock.advanceTimeBy(16L)
        }
        composeRule.waitForIdle()
        val animatedPhaseAfterFrames = requireNotNull(latestPhaseProvider).invoke()

        assertEquals(
            "Motion-enabled gallery must not recompose during animation frames",
            motionBaseline,
            composeCount,
        )
        assertTrue(
            "Expected animation phase to advance when motion is enabled (initial=$initialPhase, after=$animatedPhaseAfterFrames)",
            animatedPhaseAfterFrames > initialPhase,
        )

        // Toggle reduced motion on at runtime
        composeRule.runOnIdle {
            reducedMotion = true
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        val reducedBaseline = composeCount
        assertTrue("Expected recomposition when toggling LocalReducedMotion to true", reducedBaseline > motionBaseline)
        assertEquals(0.5f, requireNotNull(latestPhaseProvider).invoke(), 0.0001f)

        repeat(60) {
            composeRule.mainClock.advanceTimeBy(16L)
        }
        composeRule.waitForIdle()
        assertEquals(0.5f, requireNotNull(latestPhaseProvider).invoke(), 0.0001f)
        assertEquals(
            "Reduced-motion gallery must not recompose during animation frames",
            reducedBaseline,
            composeCount,
        )

        // Toggle reduced motion back off at runtime
        composeRule.runOnIdle {
            reducedMotion = false
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        val resumedBaseline = composeCount
        assertTrue("Expected recomposition when toggling LocalReducedMotion back to false", resumedBaseline > reducedBaseline)
        val resumedInitialPhase = requireNotNull(latestPhaseProvider).invoke()

        repeat(60) {
            composeRule.mainClock.advanceTimeBy(16L)
        }
        composeRule.waitForIdle()
        val resumedPhaseAfterFrames = requireNotNull(latestPhaseProvider).invoke()

        assertEquals(
            "Resumed motion-enabled gallery must not recompose during animation frames",
            resumedBaseline,
            composeCount,
        )
        assertTrue(
            "Expected animation phase to resume advancing after toggling reduced motion off",
            resumedPhaseAfterFrames > resumedInitialPhase,
        )
    }
}

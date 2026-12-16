package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.example.data.EnemyArchetype
import com.example.ui.theme.AtomStrikeTheme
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
    fun displaysExactTacticalTipForAllNineArchetypesWithoutClipping() {
        composeRule.setContent {
            AtomStrikeTheme {
                Box(modifier = Modifier.size(width = 760.dp, height = 300.dp)) {
                    EnemyGalleryContent()
                }
            }
        }

        EnemyArchetype.entries.forEach { archetype ->
            composeRule
                .onNodeWithTag("enemy_gallery_tile_${archetype.name}")
                .performScrollTo()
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
}

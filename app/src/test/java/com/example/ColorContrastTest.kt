package com.example

import androidx.compose.ui.graphics.Color
import com.example.data.BattleMap
import com.example.data.DifficultyMode
import com.example.data.EnemyArchetype
import com.example.ui.GalleryDetailCardBg
import com.example.ui.GalleryTileBg
import com.example.ui.ShopCardSurface
import com.example.ui.ShopHeroSurface
import com.example.ui.ShopModalSurface
import com.example.ui.TACTICAL_BADGE_MAX_FILL_ALPHA
import com.example.ui.TACTICAL_BADGE_MIN_FILL_ALPHA
import com.example.ui.TacticalBadgeTextColor
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.AtomStrikeColorScheme
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonGlass
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.ObsidianBackdrop
import com.example.ui.theme.OrdnanceAmber
import com.example.ui.theme.PrototypeGold
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SupplyEmerald
import com.example.ui.theme.WarheadOrange
import com.example.ui.theme.WarmCarbonBorder
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Verifies WCAG 2.2 AA contrast thresholds for every shared theme token pair,
 * interactive border surface pairing, tinted badge/tab pairing, and all eight
 * [BattleMap] accent badges.
 */
class ColorContrastTest {
    private companion object {
        const val MIN_NORMAL_TEXT_CONTRAST = 4.5
        const val MIN_NON_TEXT_CONTRAST = 3.0
    }

    @Test
    fun materialColorSchemePairs_meetWcagAaNormalTextContrast() {
        val scheme = AtomStrikeColorScheme
        val pairs =
            listOf(
                "onPrimary on primary" to (scheme.onPrimary to scheme.primary),
                "onPrimaryContainer on primaryContainer" to (scheme.onPrimaryContainer to scheme.primaryContainer),
                "onSecondary on secondary" to (scheme.onSecondary to scheme.secondary),
                "onSecondaryContainer on secondaryContainer" to (scheme.onSecondaryContainer to scheme.secondaryContainer),
                "onTertiary on tertiary" to (scheme.onTertiary to scheme.tertiary),
                "onError on error" to (scheme.onError to scheme.error),
                "onBackground on background" to (scheme.onBackground to scheme.background),
                "onSurface on surface" to (scheme.onSurface to scheme.surface),
                "onSurfaceVariant on surfaceVariant" to (scheme.onSurfaceVariant to scheme.surfaceVariant),
            )

        for ((label, pair) in pairs) {
            assertContrastAtLeast(label, pair.first, pair.second, MIN_NORMAL_TEXT_CONTRAST)
        }
    }

    @Test
    fun hudTextTokens_meetWcagAaContrastOnAllDarkSurfaces() {
        val carbonGlassOpaque = compositeOver(CarbonGlass, ObsidianBackdrop)
        val carbonElevated85 = compositeOver(CarbonElevated.copy(alpha = 0.85f), ObsidianBackdrop)

        val surfaces =
            listOf(
                "ObsidianBackdrop" to ObsidianBackdrop,
                "CarbonSurface" to CarbonSurface,
                "CarbonElevated" to CarbonElevated,
                "CarbonElevated@85%" to carbonElevated85,
                "CarbonGlass" to carbonGlassOpaque,
            )
        val textTokens =
            listOf(
                "HudTextPrimary" to HudTextPrimary,
                "HudTextSecondary" to HudTextSecondary,
                "HudTextMuted" to HudTextMuted,
            )

        for ((textName, textColor) in textTokens) {
            for ((surfaceName, surfaceColor) in surfaces) {
                assertContrastAtLeast(
                    "$textName on $surfaceName",
                    textColor,
                    surfaceColor,
                    MIN_NORMAL_TEXT_CONTRAST,
                )
            }
        }
    }

    @Test
    fun carbonBorderAndOutline_meetWcagAaNonTextContrast() {
        val carbonGlassOpaque = compositeOver(CarbonGlass, ObsidianBackdrop)
        val carbonBorder75OnGlass = compositeOver(CarbonBorder.copy(alpha = 0.75f), carbonGlassOpaque)

        val borderPairs =
            listOf(
                "CarbonBorder on CarbonElevated" to (CarbonBorder to CarbonElevated),
                "CarbonBorder on CarbonSurface" to (CarbonBorder to CarbonSurface),
                "CarbonBorder on CarbonGlass" to (CarbonBorder to carbonGlassOpaque),
                "CarbonBorder@75% on CarbonGlass" to (carbonBorder75OnGlass to carbonGlassOpaque),
                "scheme.outline on scheme.surface" to (AtomStrikeColorScheme.outline to AtomStrikeColorScheme.surface),
                "scheme.outline on scheme.surfaceVariant" to (AtomStrikeColorScheme.outline to AtomStrikeColorScheme.surfaceVariant),
            )

        for ((label, pair) in borderPairs) {
            assertContrastAtLeast(label, pair.first, pair.second, MIN_NON_TEXT_CONTRAST)
        }
    }

    @Test
    fun tacticalBadgesAndSelectedCodexTabs_meetWcagAaContrast() {
        val codexCardSurface = compositeOver(CarbonElevated.copy(alpha = 0.92f), CarbonSurface)
        val accents =
            listOf(
                "SignalCrimson" to SignalCrimson,
                "WarheadOrange" to WarheadOrange,
                "OrdnanceAmber" to OrdnanceAmber,
                "AegisCyan" to AegisCyan,
                "SupplyEmerald" to SupplyEmerald,
                "PrototypeGold" to PrototypeGold,
            )
        val fillAlphas = listOf(TACTICAL_BADGE_MIN_FILL_ALPHA, 0.18f, 0.20f, TACTICAL_BADGE_MAX_FILL_ALPHA)

        for ((accentName, accentColor) in accents) {
            for (alpha in fillAlphas) {
                val badgeBgOnCard = compositeOver(accentColor.copy(alpha = alpha), codexCardSurface)
                assertContrastAtLeast(
                    "TacticalBadgeTextColor on $accentName@${(alpha * 100).toInt()}% (Codex card)",
                    TacticalBadgeTextColor,
                    badgeBgOnCard,
                    MIN_NORMAL_TEXT_CONTRAST,
                )

                val tabBgOnSurface = compositeOver(accentColor.copy(alpha = alpha), CarbonSurface)
                assertContrastAtLeast(
                    "HudTextPrimary on $accentName@${(alpha * 100).toInt()}% (Codex tab)",
                    HudTextPrimary,
                    tabBgOnSurface,
                    MIN_NORMAL_TEXT_CONTRAST,
                )
            }
        }
    }

    @Test
    fun allTenBattleMapAccentBadges_meetWcagAaContrast() {
        val carbonGlassOpaque = compositeOver(CarbonGlass, ObsidianBackdrop)
        assertTrue("Expected 10 BattleMap entries", BattleMap.entries.size == 10)

        for (map in BattleMap.entries) {
            val accent = Color(map.accentHex.toInt())

            // Tactical bonus badge rendered on selected (CarbonElevated) and unselected (CarbonGlass) cards
            val selectedBadgeBg = compositeOver(accent.copy(alpha = TACTICAL_BADGE_MIN_FILL_ALPHA), CarbonElevated)
            assertContrastAtLeast(
                "${map.name} TacticalBadge (selected card)",
                TacticalBadgeTextColor,
                selectedBadgeBg,
                MIN_NORMAL_TEXT_CONTRAST,
            )

            val unselectedBadgeBg = compositeOver(accent.copy(alpha = TACTICAL_BADGE_MIN_FILL_ALPHA), carbonGlassOpaque)
            assertContrastAtLeast(
                "${map.name} TacticalBadge (unselected card)",
                TacticalBadgeTextColor,
                unselectedBadgeBg,
                MIN_NORMAL_TEXT_CONTRAST,
            )

            // Deploy button preserves ObsidianBackdrop text on solid map accent
            assertContrastAtLeast(
                "${map.name} deploy button (ObsidianBackdrop on accent)",
                ObsidianBackdrop,
                accent,
                MIN_NORMAL_TEXT_CONTRAST,
            )

            // Reroll District button in MapsAndCodexOverlays: HudTextPrimary text & icon over 16% accent on CarbonElevated@90%
            val seedCardBg = compositeOver(CarbonElevated.copy(alpha = 0.90f), CarbonSurface)
            val rerollBtnBg = compositeOver(accent.copy(alpha = 0.16f), seedCardBg)
            assertContrastAtLeast(
                "${map.name} Reroll District button text (HudTextPrimary on 16% accent)",
                HudTextPrimary,
                rerollBtnBg,
                MIN_NORMAL_TEXT_CONTRAST,
            )
            assertContrastAtLeast(
                "${map.name} Reroll District refresh icon (HudTextPrimary on 16% accent)",
                HudTextPrimary,
                rerollBtnBg,
                MIN_NON_TEXT_CONTRAST,
            )
        }
    }

    @Test
    fun shopOverlayBorders_meetWcagAaNonTextContrast() {
        val shopBorderPairs =
            listOf(
                "WarmCarbonBorder on ShopModalSurface" to (WarmCarbonBorder to ShopModalSurface),
                "WarmCarbonBorder on ShopHeroSurface" to (WarmCarbonBorder to ShopHeroSurface),
                "WarmCarbonBorder on ShopCardSurface" to (WarmCarbonBorder to ShopCardSurface),
                "WarmCarbonBorder on ObsidianBackdrop (Atom Cores pill)" to (WarmCarbonBorder to ObsidianBackdrop),
            )

        for ((label, pair) in shopBorderPairs) {
            assertContrastAtLeast(label, pair.first, pair.second, MIN_NON_TEXT_CONTRAST)
        }
    }

    @Test
    fun dailyOpsOverlayTrackAndDifficultyChip_meetWcagAaContrast() {
        val dailyOpsContainerBg = compositeOver(CarbonSurface.copy(alpha = 0.96f), ObsidianBackdrop)
        val dailyOpCardBg = compositeOver(ObsidianBackdrop.copy(alpha = 0.62f), dailyOpsContainerBg)

        // Contract progress track border on ObsidianBackdrop
        assertContrastAtLeast(
            "DailyOps contract progress track border (CarbonBorder on ObsidianBackdrop)",
            CarbonBorder,
            ObsidianBackdrop,
            MIN_NON_TEXT_CONTRAST,
        )

        // Difficulty TacticalBadge for every DifficultyMode
        for (difficulty in DifficultyMode.entries) {
            val accent = if (difficulty == DifficultyMode.STANDARD) OrdnanceAmber else SignalCrimson
            val chipBg = compositeOver(accent.copy(alpha = 0.16f), dailyOpCardBg)
            assertContrastAtLeast(
                "DailyOps ${difficulty.name} TacticalBadge text",
                TacticalBadgeTextColor,
                chipBg,
                MIN_NORMAL_TEXT_CONTRAST,
            )
        }
    }

    @Test
    fun enemyGalleryOverlayAllNineArchetypes_meetWcagAaContrast() {
        assertTrue("Expected 9 EnemyArchetype entries", EnemyArchetype.entries.size == 9)

        val unselectedTileBg = compositeOver(GalleryTileBg, CarbonSurface)
        val detailCardBg = compositeOver(GalleryDetailCardBg, CarbonSurface)

        // Unselected roster tile border
        assertContrastAtLeast(
            "EnemyGallery unselected roster tile border (CarbonBorder on GalleryTileBg)",
            CarbonBorder,
            unselectedTileBg,
            MIN_NON_TEXT_CONTRAST,
        )

        // Static dossier TacticalBadges (ability & CYBORG)
        val abilityBadgeBg = compositeOver(Color(0xFF42E8FF).copy(alpha = 0.18f), detailCardBg)
        assertContrastAtLeast(
            "EnemyGallery ability TacticalBadge text",
            TacticalBadgeTextColor,
            abilityBadgeBg,
            MIN_NORMAL_TEXT_CONTRAST,
        )
        val cyborgBadgeBg = compositeOver(Color(0xFFFF4D8D).copy(alpha = 0.18f), detailCardBg)
        assertContrastAtLeast(
            "EnemyGallery CYBORG TacticalBadge text",
            TacticalBadgeTextColor,
            cyborgBadgeBg,
            MIN_NORMAL_TEXT_CONTRAST,
        )

        for (enemy in EnemyArchetype.entries) {
            val accent = Color(enemy.accentHex)

            // Unselected roster tile roleTag (accent on GalleryTileBg)
            assertContrastAtLeast(
                "${enemy.name} unselected roleTag (accent on GalleryTileBg)",
                accent,
                unselectedTileBg,
                MIN_NORMAL_TEXT_CONTRAST,
            )

            // Selected roster tile roleTag (HudTextPrimary on 22% accent fill)
            val selectedTileBg = compositeOver(accent.copy(alpha = 0.22f), CarbonSurface)
            assertContrastAtLeast(
                "${enemy.name} selected roleTag (HudTextPrimary on 22% accent)",
                HudTextPrimary,
                selectedTileBg,
                MIN_NORMAL_TEXT_CONTRAST,
            )

            // Dossier roleClass TacticalBadge (HudTextPrimary on 18% accent fill)
            val roleBadgeBg = compositeOver(accent.copy(alpha = 0.18f), detailCardBg)
            assertContrastAtLeast(
                "${enemy.name} dossier role TacticalBadge text",
                TacticalBadgeTextColor,
                roleBadgeBg,
                MIN_NORMAL_TEXT_CONTRAST,
            )
        }
    }

    private fun assertContrastAtLeast(
        label: String,
        foreground: Color,
        background: Color,
        minimumRatio: Double,
    ) {
        val opaqueBg = if (background.alpha < 1f) compositeOver(background, ObsidianBackdrop) else background
        val opaqueFg = if (foreground.alpha < 1f) compositeOver(foreground, opaqueBg) else foreground
        val ratio = contrastRatio(opaqueFg, opaqueBg)
        assertTrue(
            "$label contrast ${"%.2f".format(ratio)}:1 is below WCAG minimum ${"%.1f".format(minimumRatio)}:1",
            ratio >= minimumRatio,
        )
    }

    private fun compositeOver(
        foreground: Color,
        background: Color,
    ): Color {
        val fgAlpha = foreground.alpha
        val bgAlpha = background.alpha
        val outAlpha = fgAlpha + bgAlpha * (1f - fgAlpha)
        if (outAlpha <= 0f) return Color.Transparent
        val r = (foreground.red * fgAlpha + background.red * bgAlpha * (1f - fgAlpha)) / outAlpha
        val g = (foreground.green * fgAlpha + background.green * bgAlpha * (1f - fgAlpha)) / outAlpha
        val b = (foreground.blue * fgAlpha + background.blue * bgAlpha * (1f - fgAlpha)) / outAlpha
        return Color(red = r, green = g, blue = b, alpha = outAlpha)
    }

    private fun contrastRatio(
        color1: Color,
        color2: Color,
    ): Double {
        val l1 = relativeLuminance(color1)
        val l2 = relativeLuminance(color2)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        val r = linearizeChannel(color.red.toDouble())
        val g = linearizeChannel(color.green.toDouble())
        val b = linearizeChannel(color.blue.toDouble())
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun linearizeChannel(channel: Double): Double =
        if (channel <= 0.04045) {
            channel / 12.92
        } else {
            ((channel + 0.055) / 1.055).pow(2.4)
        }
}

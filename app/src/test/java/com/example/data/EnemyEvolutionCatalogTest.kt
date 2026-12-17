package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the Post-Nuclear Earth progression & content scale requirements:
 * 1. >= 1,000 distinct enemy types in [EnemyRosterCatalog] (deterministic, unique IDs & names).
 * 2. >= 1,000 player upgrades per area in [SettlementBranch].
 * 3. >= 1,000 enemy upgrade/evolution tiers in [EnemyEvolutionCatalog].
 */
class EnemyEvolutionCatalogTest {
    @Test
    fun enemyRosterCatalog_exposesOver1000DistinctDeterministicEnemyTypes() {
        val all = EnemyRosterCatalog.all
        assertTrue(
            "Expected >= 1,000 distinct enemy types, got ${all.size}",
            all.size >= EnemyRosterCatalog.MIN_REQUIRED_ENEMY_TYPES,
        )
        assertEquals(all.size, EnemyRosterCatalog.totalEnemyTypes)

        // Every enemy type has a unique deterministic ID and unique display name
        assertEquals("Enemy IDs must be globally unique", all.size, all.map { it.id }.toSet().size)
        assertEquals("Enemy names must be globally unique", all.size, all.map { it.name }.toSet().size)

        // All 6 post-nuclear factions and all 10 Earth Globe areas are covered
        val factionsPresent = all.map { it.faction }.toSet()
        assertEquals(EnemyFaction.entries.toSet(), factionsPresent)

        for (map in BattleMap.entries) {
            val regional = EnemyRosterCatalog.forArea(map)
            assertTrue("Expected regional enemy variants for $map", regional.size >= 50)
        }

        // Every entry has valid artwork portrait, stats, attachment loadout, and lore
        for (enemy in all) {
            assertTrue("Missing portraitRes for ${enemy.id}", enemy.portraitRes != 0)
            assertTrue("Invalid HP for ${enemy.id}", enemy.baseHp > 0f)
            assertTrue("Invalid speed for ${enemy.id}", enemy.speed > 0f)
            assertTrue("Invalid damage for ${enemy.id}", enemy.damagePerHit > 0f)
            assertTrue("Invalid tier for ${enemy.id}", enemy.evolutionTier in 1..5)
            assertTrue("Missing attachment loadout for ${enemy.id}", enemy.attachmentLoadout.isNotBlank())
            assertTrue("Missing lore for ${enemy.id}", enemy.lore.isNotBlank())
        }

        // Multi-axis search & filter works deterministically
        val tokyoOmega =
            EnemyRosterCatalog.filter(
                query = "Omega",
                area = BattleMap.TOKYO,
            )
        assertTrue("Expected Omega-class variants in Tokyo", tokyoOmega.isNotEmpty())
        assertTrue(tokyoOmega.all { it.nativeArea == BattleMap.TOKYO && it.name.contains("Omega", ignoreCase = true) })
    }

    @Test
    fun playerAndEnemyUpgrades_bothExposeOver1000UpgradesPerAreaAndEvolutionTiers() {
        // Player ("Us"): >= 1,000 upgrades per area/settlement
        assertTrue(
            "Expected >= 1,000 player upgrades per area, got ${SettlementBranch.TOTAL_UPGRADES_PER_AREA}",
            SettlementBranch.TOTAL_UPGRADES_PER_AREA >= 1_000,
        )
        assertEquals(6, SettlementBranch.entries.size)
        assertEquals(1_200, SettlementBranch.TOTAL_UPGRADES_PER_AREA)

        // Enemies: >= 1,000 enemy upgrade / evolution tiers
        val enemyTiers = EnemyEvolutionCatalog.allTiers
        assertTrue(
            "Expected >= 1,000 enemy upgrade/evolution tiers, got ${enemyTiers.size}",
            enemyTiers.size >= EnemyEvolutionCatalog.MIN_REQUIRED_ENEMY_UPGRADES,
        )
        assertEquals(EnemyEvolutionBranch.TOTAL_ENEMY_UPGRADES, enemyTiers.size)
        assertEquals(enemyTiers.size, enemyTiers.map { it.id }.toSet().size)
        assertEquals((1..enemyTiers.size).toList(), enemyTiers.map { it.tierIndex })

        for (branch in EnemyEvolutionBranch.entries) {
            val branchTiers = EnemyEvolutionCatalog.byBranch(branch)
            assertEquals(EnemyEvolutionBranch.MAX_LEVEL_PER_BRANCH, branchTiers.size)
            assertTrue("Expected milestones in $branch", branchTiers.any { it.isMilestone })
        }

        // Sector threat escalation profile preserves 1.0x starter baseline and escalates cleanly across Earth
        val starterProfile =
            EnemyEvolutionCatalog.computeSectorThreatProfile(
                map = BattleMap.NEW_YORK,
                reclaimedSettlementCount = 1,
                wave = 1,
                settlementTotalUpgrades = 0,
            )
        assertEquals(1, starterProfile.totalEvolutionLevel)
        assertEquals(1.0f, starterProfile.hpMultiplier, 0.0001f)
        assertEquals(1.0f, starterProfile.damageMultiplier, 0.0001f)
        assertEquals(1.0f, starterProfile.speedMultiplier, 0.0001f)

        val endgameProfile =
            EnemyEvolutionCatalog.computeSectorThreatProfile(
                map = BattleMap.EMERALD_WASTELAND,
                reclaimedSettlementCount = 9,
                wave = 20,
                settlementTotalUpgrades = 900,
            )
        assertTrue("Endgame evolution level should exceed 800", endgameProfile.totalEvolutionLevel > 800)
        assertTrue("Endgame HP multiplier should scale up", endgameProfile.hpMultiplier > 1.8f)
        assertTrue("Endgame DMG multiplier should scale up", endgameProfile.damageMultiplier > 1.4f)
        assertTrue("Endgame SPD multiplier should scale up", endgameProfile.speedMultiplier > 1.1f)
        assertEquals(EnemyEvolutionBranch.entries.size, endgameProfile.branchLevels.size)
    }
}

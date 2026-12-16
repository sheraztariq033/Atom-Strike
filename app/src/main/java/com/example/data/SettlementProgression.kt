package com.example.data

import androidx.annotation.DrawableRes
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.R
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 6 visual Stronghold Evolution Tiers mapped directly to the bundled stronghold artwork.
 * Players evolve each reclaimed human settlement from a fortified Bastion into a lush
 * World-Tree Bio-Sanctuary, a Titan-Walker Mobile Citadel, and finally an Airborne Sky-Bastion.
 */
enum class StrongholdTier(
    val tierNumber: Int,
    val title: String,
    val subtitle: String,
    val minTotalUpgrades: Int,
    val minTerraformingPercent: Int,
    @DrawableRes val artworkRes: Int,
    val accentHex: Long,
) {
    BASTION_OUTPOST(
        tierNumber = 1,
        title = "Bastion Outpost",
        subtitle = "Fortified perimeter walls & initial shelter dome",
        minTotalUpgrades = 0,
        minTerraformingPercent = 0,
        artworkRes = R.drawable.art_stronghold_bastion,
        accentHex = 0xFF4CD7F6,
    ),
    SANCTUARY_CITADEL(
        tierNumber = 2,
        title = "Sanctuary Citadel",
        subtitle = "Reinforced bastion turrets & purified courtyard gardens",
        minTotalUpgrades = 120,
        minTerraformingPercent = 15,
        artworkRes = R.drawable.art_stronghold_bastion,
        accentHex = 0xFF39E68B,
    ),
    OVERCHARGED_WAR_CITADEL(
        tierNumber = 3,
        title = "Overcharged War-Citadel",
        subtitle = "Energized orbital lightning spire & dual missile batteries",
        minTotalUpgrades = 320,
        minTerraformingPercent = 35,
        artworkRes = R.drawable.art_stronghold_warcitadel,
        accentHex = 0xFFFFB020,
    ),
    WORLD_TREE_SANCTUARY(
        tierNumber = 4,
        title = "World-Tree Bio-Sanctuary",
        subtitle = "Living emerald canopy & triple iridescent bio-domes",
        minTotalUpgrades = 560,
        minTerraformingPercent = 60,
        artworkRes = R.drawable.art_stronghold_worldtree,
        accentHex = 0xFF34E89E,
    ),
    TITAN_WALKER_CITADEL(
        tierNumber = 5,
        title = "Titan-Walker Citadel",
        subtitle = "Six-legged mobile fortress carrying a lush safe haven",
        minTotalUpgrades = 840,
        minTerraformingPercent = 80,
        artworkRes = R.drawable.art_stronghold_walker,
        accentHex = 0xFFFF7A2F,
    ),
    SKY_BASTION_EDEN(
        tierNumber = 6,
        title = "Sky-Bastion Orbital Eden",
        subtitle = "Airborne floating utopia above a restored green Earth",
        minTotalUpgrades = 1080,
        minTerraformingPercent = 95,
        artworkRes = R.drawable.art_stronghold_skycitadel,
        accentHex = 0xFFB388FF,
    ),
    ;

    companion object {
        fun forProgress(
            totalUpgrades: Int,
            terraformingPercent: Int,
        ): StrongholdTier =
            entries
                .lastOrNull { totalUpgrades >= it.minTotalUpgrades && terraformingPercent >= it.minTerraformingPercent }
                ?: BASTION_OUTPOST

        fun nextTier(current: StrongholdTier): StrongholdTier? = entries.firstOrNull { it.tierNumber == current.tierNumber + 1 }
    }
}

/**
 * 6 deep upgrade branches per settlement × 200 levels each = 1,200 upgrade levels per area
 * (12,000 total upgrades across all 10 global settlements on Post-Nuclear Earth).
 */
enum class SettlementBranch(
    val shortLabel: String,
    val displayName: String,
    val description: String,
    val bonusUnitLabel: String,
    val maxLevel: Int = MAX_LEVEL_PER_BRANCH,
    val baseCost: Int,
    val costGrowth: Float,
    val accentHex: Long,
    val milestones: List<BranchMilestone>,
) {
    FORTIFICATION(
        shortLabel = "FORTIFY",
        displayName = "Stronghold Fortification",
        description = "Reinforce bunker bulkheads, perimeter walls, and visual citadel armor tiers.",
        bonusUnitLabel = "+1.5% Max Hull / Lv",
        baseCost = 20,
        costGrowth = 1.032f,
        accentHex = 0xFFFFB020,
        milestones =
            listOf(
                BranchMilestone(20, "Outer Wall Ramparts", "+25% Hull Armor"),
                BranchMilestone(50, "Reactive Bastion Plating", "Unlocks Tier 2 Citadel Armor"),
                BranchMilestone(100, "Citadel Twin Towers", "+60% Structural Integrity"),
                BranchMilestone(150, "Walker Leg Hydraulics", "Prepares Mobile Fortress Frame"),
                BranchMilestone(200, "Aegis Sky-Hull", "Max Fortification Evolution"),
            ),
    ),
    WEAPONS_TURRETS(
        shortLabel = "WEAPONS",
        displayName = "Turrets & Weapon Systems",
        description = "Upgrade automated CIWS railguns, twin-salvo barrels, and warhead yield.",
        bonusUnitLabel = "+1.8% Weapon & Turret DMG / Lv",
        baseCost = 24,
        costGrowth = 1.033f,
        accentHex = 0xFFFF5722,
        milestones =
            listOf(
                BranchMilestone(20, "Twin Rotary Barrels", "+20% CIWS Fire Rate"),
                BranchMilestone(50, "Depleted Uranium Shells", "+35% Warhead Impact"),
                BranchMilestone(100, "Tri-Barrel Rail Batteries", "+1 Bonus Salvo"),
                BranchMilestone(150, "Siege Plasma Cannons", "+75% Anti-Armor Penetration"),
                BranchMilestone(200, "Apex Sky-Turret Array", "Maximum Firepower"),
            ),
    ),
    REACTOR_HARVESTERS(
        shortLabel = "REACTOR",
        displayName = "Reactor & Harvesters",
        description = "Expand fusion cores and automated alloy harvesters to accelerate progression.",
        bonusUnitLabel = "+1.5% Charge & Alloy Yield / Lv",
        baseCost = 22,
        costGrowth = 1.030f,
        accentHex = 0xFF4CD7F6,
        milestones =
            listOf(
                BranchMilestone(20, "Salvage Drone Bay", "+20% Alloy Harvest"),
                BranchMilestone(50, "Fusion Capacitor Grid", "+30% Superweapon Charge"),
                BranchMilestone(100, "Zero-Point Collector", "+50% Mission Alloy Bonus"),
                BranchMilestone(150, "Orbital Relay Spire", "Rapid EMP & Beam Overclock"),
                BranchMilestone(200, "Infinite Sun Core", "Peak Reactor Output"),
            ),
    ),
    TERRAFORMING_BIODOME(
        shortLabel = "TERRAFORM",
        displayName = "Terraforming & Bio-Dome",
        description = "Purify nuclear fallout, plant emerald forests, and build lush green bio-domes.",
        bonusUnitLabel = "+0.5% Greenery & Regen / Lv",
        baseCost = 18,
        costGrowth = 1.028f,
        accentHex = 0xFF34E89E,
        milestones =
            listOf(
                BranchMilestone(20, "Soil Purifier Array", "10% Lush Greenery · Fallout Cleared"),
                BranchMilestone(50, "Hydroponic Bio-Domes", "25% Lush Greenery · +25% Hull Regen"),
                BranchMilestone(100, "Emerald Forest Canopy", "50% Lush Greenery · Living Perimeter"),
                BranchMilestone(150, "World-Tree Root Network", "75% Lush Greenery · Waterfalls Restored"),
                BranchMilestone(200, "Eden Safe Haven", "100% Terraformed Green Biosphere"),
            ),
    ),
    COUNTERMEASURES(
        shortLabel = "COUNTER",
        displayName = "Anti-Cyborg Countermeasures",
        description = "Deploy EMP disruptors, cryo-shatter rounds, and bio-scanners against mutants.",
        bonusUnitLabel = "+1.6% Crit vs Cyborgs & Mutants / Lv",
        baseCost = 25,
        costGrowth = 1.032f,
        accentHex = 0xFFFF4D8D,
        milestones =
            listOf(
                BranchMilestone(20, "EMP Arc Inductors", "+25% Stun Duration"),
                BranchMilestone(50, "Cryo-Nano Coolant", "+35% Cryo Shatter Crit"),
                BranchMilestone(100, "Neural Jammer Pulse", "-20% Cyborg Attack Speed"),
                BranchMilestone(150, "Bio-Toxin Neutralizer", "+50% DMG vs Bio-Horrors"),
                BranchMilestone(200, "Omega Override Matrix", "Apex Counter-Machine Suite"),
            ),
    ),
    ORBITAL_TACTICAL(
        shortLabel = "ORBITAL",
        displayName = "Orbital & Tactical Systems",
        description = "Fortify hexagonal energy domes, orbital beam relays, and defender air wings.",
        bonusUnitLabel = "+1.6% Shield Dome & Orbital DMG / Lv",
        baseCost = 26,
        costGrowth = 1.034f,
        accentHex = 0xFFB388FF,
        milestones =
            listOf(
                BranchMilestone(20, "Hex-Lattice Shield Dome", "+30% Max Shield"),
                BranchMilestone(50, "Interceptor Escort Wing", "+25% Aerial Defense"),
                BranchMilestone(100, "Dual Orbital Beam Lenses", "+45% Orbital Laser DMG"),
                BranchMilestone(150, "Stratospheric Strike Grid", "Enhanced Atom Strike Yield"),
                BranchMilestone(200, "Planetary Aegis Network", "Full Orbital Supremacy"),
            ),
    ),
    ;

    fun costForLevel(currentLevel: Int): Int {
        val lv = currentLevel.coerceIn(0, maxLevel - 1)
        val raw = baseCost * costGrowth.toDouble().pow(lv.toDouble()) + lv * 6.0
        return raw.roundToInt().coerceAtLeast(baseCost)
    }

    fun nextMilestone(currentLevel: Int): BranchMilestone? = milestones.firstOrNull { it.requiredLevel > currentLevel }

    fun reachedMilestoneCount(currentLevel: Int): Int = milestones.count { currentLevel >= it.requiredLevel }

    companion object {
        const val MAX_LEVEL_PER_BRANCH = 200
        const val TOTAL_UPGRADES_PER_AREA = 6 * MAX_LEVEL_PER_BRANCH // 1,200 upgrades per settlement
    }
}

data class BranchMilestone(
    val requiredLevel: Int,
    val title: String,
    val rewardSummary: String,
)

enum class BulkBuyMode(
    val label: String,
    val requestedLevels: Int,
) {
    X1("x1", 1),
    X10("x10", 10),
    X100("x100", 100),
    MAX("MAX", SettlementBranch.MAX_LEVEL_PER_BRANCH),
}

data class BulkPurchaseQuote(
    val levelsToBuy: Int,
    val totalCost: Int,
    val targetLevel: Int,
    val isMaxed: Boolean,
    val canAfford: Boolean,
)

object SettlementUpgradeMath {
    /**
     * Computes exact bulk upgrade levels and Alloy cost for x1, x10, x100, or MAX
     * in O(levelsToBuy) time (at most 200 iterations — microseconds, zero UI lag).
     */
    fun quoteBulkPurchase(
        branch: SettlementBranch,
        currentLevel: Int,
        alloyBalance: Int,
        mode: BulkBuyMode,
    ): BulkPurchaseQuote {
        val clampedLevel = currentLevel.coerceIn(0, branch.maxLevel)
        if (clampedLevel >= branch.maxLevel) {
            return BulkPurchaseQuote(
                levelsToBuy = 0,
                totalCost = 0,
                targetLevel = branch.maxLevel,
                isMaxed = true,
                canAfford = false,
            )
        }
        val remaining = branch.maxLevel - clampedLevel
        if (mode == BulkBuyMode.MAX) {
            var bought = 0
            var total = 0L
            while (bought < remaining) {
                val nextCost = branch.costForLevel(clampedLevel + bought).toLong()
                if (total + nextCost > alloyBalance.toLong()) break
                total += nextCost
                bought++
            }
            if (bought == 0) {
                val firstCost = branch.costForLevel(clampedLevel)
                return BulkPurchaseQuote(
                    levelsToBuy = 1,
                    totalCost = firstCost,
                    targetLevel = clampedLevel + 1,
                    isMaxed = false,
                    canAfford = false,
                )
            }
            return BulkPurchaseQuote(
                levelsToBuy = bought,
                totalCost = total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                targetLevel = clampedLevel + bought,
                isMaxed = false,
                canAfford = true,
            )
        }

        val count = mode.requestedLevels.coerceAtMost(remaining)
        var total = 0L
        for (i in 0 until count) {
            total += branch.costForLevel(clampedLevel + i).toLong()
        }
        val safeTotal = total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return BulkPurchaseQuote(
            levelsToBuy = count,
            totalCost = safeTotal,
            targetLevel = clampedLevel + count,
            isMaxed = false,
            canAfford = alloyBalance.toLong() >= total,
        )
    }

    /**
     * Converts Terraforming branch level (0..200) + bio-seed mission bonuses into 0..100% lush greenery.
     */
    fun computeTerraformingPercent(
        terraformingLevel: Int,
        bioSeedsInvested: Int,
        isReclaimed: Boolean,
    ): Int {
        if (!isReclaimed) return 0
        val fromUpgrades = (terraformingLevel.coerceIn(0, SettlementBranch.MAX_LEVEL_PER_BRANCH) * 0.45f)
        val fromSeeds = (bioSeedsInvested.coerceAtLeast(0) * 2.5f).coerceAtMost(10f)
        return (fromUpgrades + fromSeeds).roundToInt().coerceIn(0, 100)
    }
}

/**
 * Combat multipliers derived from the active settlement's 1,200-upgrade progression & terraforming greenery.
 */
data class SettlementCombatBonuses(
    val hullMultiplier: Float = 1f,
    val shieldMultiplier: Float = 1f,
    val damageMultiplier: Float = 1f,
    val turretDpsMultiplier: Float = 1f,
    val chargeMultiplier: Float = 1f,
    val alloyRewardMultiplier: Float = 1f,
    val antiCyborgMultiplier: Float = 1f,
    val strongholdTier: StrongholdTier = StrongholdTier.BASTION_OUTPOST,
    val terraformingPercent: Int = 0,
    val totalUpgrades: Int = 0,
) {
    companion object {
        fun fromEntity(entity: SettlementProgressEntity?): SettlementCombatBonuses {
            if (entity == null) return SettlementCombatBonuses()
            val tier = entity.strongholdTierEnum()
            return SettlementCombatBonuses(
                hullMultiplier = 1f + entity.fortificationLevel * 0.015f,
                shieldMultiplier = 1f + entity.orbitalLevel * 0.016f,
                damageMultiplier = 1f + entity.weaponsLevel * 0.018f,
                turretDpsMultiplier = 1f + entity.weaponsLevel * 0.016f,
                chargeMultiplier = 1f + entity.reactorLevel * 0.015f,
                alloyRewardMultiplier = 1f + entity.reactorLevel * 0.012f,
                antiCyborgMultiplier = 1f + entity.countermeasuresLevel * 0.016f,
                strongholdTier = tier,
                terraformingPercent = entity.terraformingPercent.coerceIn(0, 100),
                totalUpgrades = entity.totalUpgradeLevels,
            )
        }
    }
}

/**
 * Room entity persisting each global settlement's reclamation status, 1,200 upgrade levels,
 * Stronghold Evolution Tier, and Terraforming Greenery %.
 */
@Entity(tableName = "settlement_progress")
data class SettlementProgressEntity(
    @PrimaryKey val mapName: String,
    val isReclaimed: Boolean = false,
    val missionsCompleted: Int = 0,
    val bossDefeated: Boolean = false,
    val fortificationLevel: Int = 0,
    val weaponsLevel: Int = 0,
    val reactorLevel: Int = 0,
    val terraformingLevel: Int = 0,
    val countermeasuresLevel: Int = 0,
    val orbitalLevel: Int = 0,
    val terraformingPercent: Int = 0,
    val strongholdTier: Int = 1,
    val bioSeedsInvested: Int = 0,
) {
    val totalUpgradeLevels: Int
        get() =
            fortificationLevel +
                weaponsLevel +
                reactorLevel +
                terraformingLevel +
                countermeasuresLevel +
                orbitalLevel

    fun levelFor(branch: SettlementBranch): Int =
        when (branch) {
            SettlementBranch.FORTIFICATION -> fortificationLevel
            SettlementBranch.WEAPONS_TURRETS -> weaponsLevel
            SettlementBranch.REACTOR_HARVESTERS -> reactorLevel
            SettlementBranch.TERRAFORMING_BIODOME -> terraformingLevel
            SettlementBranch.COUNTERMEASURES -> countermeasuresLevel
            SettlementBranch.ORBITAL_TACTICAL -> orbitalLevel
        }.coerceIn(0, branch.maxLevel)

    fun withBranchLevel(
        branch: SettlementBranch,
        newLevel: Int,
    ): SettlementProgressEntity {
        val clamped = newLevel.coerceIn(0, branch.maxLevel)
        val updated =
            when (branch) {
                SettlementBranch.FORTIFICATION -> copy(fortificationLevel = clamped)
                SettlementBranch.WEAPONS_TURRETS -> copy(weaponsLevel = clamped)
                SettlementBranch.REACTOR_HARVESTERS -> copy(reactorLevel = clamped)
                SettlementBranch.TERRAFORMING_BIODOME -> copy(terraformingLevel = clamped)
                SettlementBranch.COUNTERMEASURES -> copy(countermeasuresLevel = clamped)
                SettlementBranch.ORBITAL_TACTICAL -> copy(orbitalLevel = clamped)
            }
        val nextGreen =
            SettlementUpgradeMath.computeTerraformingPercent(
                terraformingLevel = updated.terraformingLevel,
                bioSeedsInvested = updated.bioSeedsInvested,
                isReclaimed = updated.isReclaimed,
            )
        val nextTier =
            StrongholdTier.forProgress(
                totalUpgrades = updated.totalUpgradeLevels,
                terraformingPercent = nextGreen,
            )
        return updated.copy(
            terraformingPercent = nextGreen,
            strongholdTier = nextTier.tierNumber,
        )
    }

    fun strongholdTierEnum(): StrongholdTier =
        StrongholdTier.entries.firstOrNull { it.tierNumber == strongholdTier }
            ?: StrongholdTier.forProgress(totalUpgradeLevels, terraformingPercent)
}

/**
 * Static geographic, narrative, and tactical metadata for each Post-Nuclear Earth settlement
 * pinned onto the interactive 3D Earth Globe.
 */
data class EarthSettlementSpec(
    val map: BattleMap,
    val settlementName: String,
    val regionName: String,
    val latDeg: Float,
    val lonDeg: Float,
    val startingReclaimed: Boolean,
    val prerequisiteMap: BattleMap?,
    val overlordArchetype: EnemyArchetype,
    val overlordTitle: String,
    val storyLore: String,
    val terraformGoalLabel: String,
)

object SettlementCatalog {
    const val POST_NUCLEAR_PROLOGUE =
        "2094 · AFTER THE ATOMIC COLLAPSE: Only scattered human survivors remain. " +
            "Cyborg war machines and mutated bio-horrors rule the scorched continents. " +
            "Defend Haven Alpha, destroy the occupying overlords one by one, reclaim Earth's sectors, " +
            "and terraform the wasteland back into a lush green home."

    val settlements: List<EarthSettlementSpec> =
        listOf(
            EarthSettlementSpec(
                map = BattleMap.NEW_YORK,
                settlementName = "Haven Alpha · New York",
                regionName = "North America East",
                latDeg = 40.7f,
                lonDeg = -74.0f,
                startingReclaimed = true,
                prerequisiteMap = null,
                overlordArchetype = EnemyArchetype.JUGGERNAUT_EXCAVATOR,
                overlordTitle = "Juggernaut Excavator",
                storyLore =
                    "Humanity's last surviving bastion rising from Manhattan's ruins. " +
                        "Fortify its walls and plant the first emerald bio-dome.",
                terraformGoalLabel = "Restore Central Park Biosphere",
            ),
            EarthSettlementSpec(
                map = BattleMap.LONDON,
                settlementName = "Thames Bastion · London",
                regionName = "Western Europe",
                latDeg = 51.5f,
                lonDeg = -0.1f,
                startingReclaimed = false,
                prerequisiteMap = BattleMap.NEW_YORK,
                overlordArchetype = EnemyArchetype.GESTALT_SWARM_HIVE,
                overlordTitle = "Gestalt Swarm Hive",
                storyLore = "A flooded river corridor overrun by toxic nanite hives. Purge the swarm to open Europe's reclamation route.",
                terraformGoalLabel = "Purify Thames River Basin",
            ),
            EarthSettlementSpec(
                map = BattleMap.PARIS,
                settlementName = "Seine Sanctuary · Paris",
                regionName = "Central Europe",
                latDeg = 48.8f,
                lonDeg = 2.3f,
                startingReclaimed = false,
                prerequisiteMap = BattleMap.LONDON,
                overlordArchetype = EnemyArchetype.CHRONO_WEAVER,
                overlordTitle = "The Chrono-Weaver",
                storyLore = "Clockwork exo-overlords warp time around the shattered iron spire. Shatter their temporal loom.",
                terraformGoalLabel = "Regrow Champ-de-Mars Groves",
            ),
            EarthSettlementSpec(
                map = BattleMap.CAIRO,
                settlementName = "Heliopolis Oasis · Cairo",
                regionName = "North Africa",
                latDeg = 30.0f,
                lonDeg = 31.2f,
                startingReclaimed = false,
                prerequisiteMap = BattleMap.PARIS,
                overlordArchetype = EnemyArchetype.CYBER_SERPENT,
                overlordTitle = "Cyber-Serpent Behemoth",
                storyLore =
                    "Irradiated desert dunes patrolled by armored serpentine war rigs. " +
                        "Reclaim the solar collectors and green the Nile.",
                terraformGoalLabel = "Revive Nile Delta Oasis",
            ),
            EarthSettlementSpec(
                map = BattleMap.NEO_MOSCOW,
                settlementName = "Iron Frost Citadel · Moscow",
                regionName = "Eurasia North",
                latDeg = 55.7f,
                lonDeg = 37.6f,
                startingReclaimed = false,
                prerequisiteMap = BattleMap.CAIRO,
                overlordArchetype = EnemyArchetype.PLASMA_FORGE_TITAN,
                overlordTitle = "Plasma Forge Titan",
                storyLore = "Nuclear winter locks the northern steppe while molten foundry mechs smelt human scrap. Break the siege.",
                terraformGoalLabel = "Thaw Boreal Pine Taiga",
            ),
            EarthSettlementSpec(
                map = BattleMap.TOKYO,
                settlementName = "Minato Sky-Arcology · Tokyo",
                regionName = "East Asia",
                latDeg = 35.7f,
                lonDeg = 139.7f,
                startingReclaimed = false,
                prerequisiteMap = BattleMap.NEO_MOSCOW,
                overlordArchetype = EnemyArchetype.SKY_FORTRESS_CARRIER,
                overlordTitle = "Sky-Fortress Carrier",
                storyLore = "Cybernetic dreadnoughts hover above neon-scarred towers. Seize the Pacific skies to launch the Orbital Eden.",
                terraformGoalLabel = "Bloom Sakura Sky-Gardens",
            ),
            EarthSettlementSpec(
                map = BattleMap.RED_CANYON,
                settlementName = "Mesa Seed-Vault · Red Canyon",
                regionName = "North America West",
                latDeg = 36.1f,
                lonDeg = -112.1f,
                startingReclaimed = false,
                prerequisiteMap = BattleMap.NEW_YORK,
                overlordArchetype = EnemyArchetype.MECHA_CENTAUR,
                overlordTitle = "Mecha-Centaur Cavalry",
                storyLore = "An ancient subterranean seed vault buried beneath scorched red sandstone. Recover the heirloom flora.",
                terraformGoalLabel = "Irrigate Canyon Terraces",
            ),
            EarthSettlementSpec(
                map = BattleMap.GLACIER_OUTPOST,
                settlementName = "Aurora Cryo-Ark · Arctic",
                regionName = "Greenland Ice Shelf",
                latDeg = 69.0f,
                lonDeg = -42.0f,
                startingReclaimed = false,
                prerequisiteMap = BattleMap.LONDON,
                overlordArchetype = EnemyArchetype.TESLA_STORM_RIG,
                overlordTitle = "Tesla Storm Generator",
                storyLore = "Mobile EMP storm rigs destabilize Earth's polar climate. Neutralize them to restore clean rainfall.",
                terraformGoalLabel = "Stabilize Polar Freshwater",
            ),
            EarthSettlementSpec(
                map = BattleMap.OBSIDIAN_CALDERA,
                settlementName = "Andes Geothermal Core",
                regionName = "South America",
                latDeg = -16.5f,
                lonDeg = -68.1f,
                startingReclaimed = false,
                prerequisiteMap = BattleMap.RED_CANYON,
                overlordArchetype = EnemyArchetype.GRAVITY_ARCHITECT,
                overlordTitle = "Gravity Engine Architect",
                storyLore =
                    "Volcanic ash chokes the southern hemisphere around an alien-grade gravity engine. " +
                        "Harness its power for humanity.",
                terraformGoalLabel = "Reclaim Cloud-Forest Ridge",
            ),
            EarthSettlementSpec(
                map = BattleMap.EMERALD_WASTELAND,
                settlementName = "Outback Bio-Spire · Australis",
                regionName = "Oceania",
                latDeg = -25.3f,
                lonDeg = 133.8f,
                startingReclaimed = false,
                prerequisiteMap = BattleMap.TOKYO,
                overlordArchetype = EnemyArchetype.RADIATION_LEVIATHAN,
                overlordTitle = "Radiation Leviathan",
                storyLore =
                    "Mutated post-nuclear apex creatures guard a runaway bio-ruin. " +
                        "Tame the mutation to complete Earth's rebirth.",
                terraformGoalLabel = "Expand Southern Rainforest",
            ),
        )

    fun specFor(map: BattleMap): EarthSettlementSpec = settlements.firstOrNull { it.map == map } ?: settlements.first()

    fun defaultEntities(): List<SettlementProgressEntity> =
        settlements.map { spec ->
            SettlementProgressEntity(
                mapName = spec.map.name,
                isReclaimed = spec.startingReclaimed,
                terraformingPercent = if (spec.startingReclaimed) 8 else 0,
                strongholdTier = 1,
                bioSeedsInvested = if (spec.startingReclaimed) 2 else 0,
            )
        }
}

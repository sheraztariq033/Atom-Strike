package com.example.data

enum class DifficultyMode(
    val displayName: String,
    val subtitle: String,
    val enemyHpMultiplier: Float,
    val enemySpeedMultiplier: Float,
    val spawnRateMultiplier: Float,
    val scoreMultiplier: Float
) {
    STANDARD(
        displayName = "STANDARD",
        subtitle = "Balanced tactical waves",
        enemyHpMultiplier = 1.0f,
        enemySpeedMultiplier = 1.0f,
        spawnRateMultiplier = 1.0f,
        scoreMultiplier = 1.0f
    ),
    HARDCORE(
        displayName = "HARDCORE",
        subtitle = "1.45x Armor • 1.5x Score",
        enemyHpMultiplier = 1.45f,
        enemySpeedMultiplier = 1.15f,
        spawnRateMultiplier = 1.25f,
        scoreMultiplier = 1.5f
    ),
    OVERDRIVE(
        displayName = "OVERDRIVE",
        subtitle = "Relentless swarm • 2x Score",
        enemyHpMultiplier = 1.75f,
        enemySpeedMultiplier = 1.3f,
        spawnRateMultiplier = 1.55f,
        scoreMultiplier = 2.0f
    )
}

enum class SiloSkin(
    val displayName: String,
    val description: String,
    val unlockRuleText: String,
    val armorR: Float,
    val armorG: Float,
    val armorB: Float,
    val trimR: Float,
    val trimG: Float,
    val trimB: Float,
    val shieldR: Float,
    val shieldG: Float,
    val shieldB: Float,
    val metallic: Float,
    val roughness: Float
) {
    DESERT_VANGUARD(
        displayName = "Desert Vanguard",
        description = "Standard gunmetal bunker plating with cyan geodesic dome.",
        unlockRuleText = "Unlocked by default",
        armorR = 0.42f, armorG = 0.46f, armorB = 0.50f,
        trimR = 0.88f, trimG = 0.54f, trimB = 0.16f,
        shieldR = 0.18f, shieldG = 0.88f, shieldB = 1.0f,
        metallic = 0.72f, roughness = 0.36f
    ),
    OBSIDIAN_STEALTH(
        displayName = "Obsidian Stealth",
        description = "Matte radar-absorbing carbon armor with crimson shield lattice.",
        unlockRuleText = "Reach Wave 4 in any mode",
        armorR = 0.14f, armorG = 0.16f, armorB = 0.20f,
        trimR = 0.98f, trimG = 0.22f, trimB = 0.28f,
        shieldR = 1.0f, shieldG = 0.28f, shieldB = 0.36f,
        metallic = 0.85f, roughness = 0.28f
    ),
    ARCTIC_AEGIS(
        displayName = "Arctic Aegis",
        description = "Ceramic-titanium composite alloy with emerald plasma dome.",
        unlockRuleText = "Defeat 1 Colossus Boss",
        armorR = 0.82f, armorG = 0.86f, armorB = 0.90f,
        trimR = 0.15f, trimG = 0.78f, trimB = 0.62f,
        shieldR = 0.22f, shieldG = 1.0f, shieldB = 0.74f,
        metallic = 0.55f, roughness = 0.25f
    ),
    SOLAR_TITAN(
        displayName = "Solar Titan",
        description = "Gilded alloy reactor fortress with incandescent amber barrier.",
        unlockRuleText = "Destroy 150 robotic invaders",
        armorR = 0.88f, armorG = 0.68f, armorB = 0.24f,
        trimR = 1.0f, trimG = 0.86f, trimB = 0.42f,
        shieldR = 1.0f, shieldG = 0.76f, shieldB = 0.22f,
        metallic = 0.92f, roughness = 0.22f
    );

    fun isUnlocked(bestWave: Int, totalBosses: Int, totalKills: Int): Boolean = when (this) {
        DESERT_VANGUARD -> true
        OBSIDIAN_STEALTH -> bestWave >= 4
        ARCTIC_AEGIS -> totalBosses >= 1
        SOLAR_TITAN -> totalKills >= 150
    }

    fun unlockProgressFraction(bestWave: Int, totalBosses: Int, totalKills: Int): Float = when (this) {
        DESERT_VANGUARD -> 1f
        OBSIDIAN_STEALTH -> (bestWave / 4f).coerceIn(0f, 1f)
        ARCTIC_AEGIS -> (totalBosses / 1f).coerceIn(0f, 1f)
        SOLAR_TITAN -> (totalKills / 150f).coerceIn(0f, 1f)
    }

    fun unlockProgressLabel(bestWave: Int, totalBosses: Int, totalKills: Int): String = when (this) {
        DESERT_VANGUARD -> "Ready"
        OBSIDIAN_STEALTH -> "Wave ${bestWave.coerceAtMost(4)} / 4"
        ARCTIC_AEGIS -> "Bosses ${totalBosses.coerceAtMost(1)} / 1"
        SOLAR_TITAN -> "Kills ${totalKills.coerceAtMost(150)} / 150"
    }
}

enum class WeatherPhase(val displayName: String) {
    CANYON_NOON("HIGH NOON"),
    CRIMSON_DUSK("CRIMSON DUSK"),
    SANDSTORM("SANDSTORM"),
    TACTICAL_NIGHT("NIGHT OPS")
}

enum class EnemyArchetype(
    val label: String,
    val baseHp: Float,
    val speed: Float,
    val scoreValue: Int,
    val damagePerHit: Float,
    val hitRadius: Float,
    val attackRange: Float,
    val isAerial: Boolean = false,
    val isBoss: Boolean = false
) {
    ARACHNID("Arachnid Stalker", 38f, 4.6f, 25, 6f, 1.15f, 5.2f),
    IRONCLAD("Ironclad Walker", 115f, 2.5f, 65, 14f, 1.65f, 8.0f),
    VIPER("Viper Interceptor", 52f, 7.6f, 55, 9f, 1.35f, 7.2f, isAerial = true),
    MORTAR("Siege Mortar", 95f, 1.9f, 85, 18f, 1.55f, 18.5f),
    COLOSSUS("Colossus Dreadnought", 780f, 1.35f, 650, 28f, 3.3f, 12.5f, isBoss = true)
}

enum class SuperweaponType(val label: String, val shortCode: String, val chargeRequired: Float) {
    EMP_PULSE("EMP PULSE", "EMP", 100f),
    ORBITAL_LASER("ORBITAL BEAM", "BEAM", 140f),
    ATOM_STRIKE("ATOM STRIKE", "NUKE", 220f)
}

enum class WarheadMode(
    val label: String,
    val shortName: String,
    val tagline: String,
    val damageMult: Float,
    val radiusMult: Float,
    val cooldownMult: Float,
    val flightSpeedMult: Float
) {
    THERMOBARIC("THERMOBARIC HE", "HE", "Heavy Blast", 1.0f, 1.15f, 1.0f, 1.0f),
    CRYO_SHATTER("CRYO-SHATTER", "CRYO", "Freeze +50% Crit", 0.62f, 1.35f, 1.05f, 1.08f),
    RAIL_LANCE("RAIL-LANCE", "RAIL", "2.2x Precision", 2.15f, 0.56f, 0.85f, 2.35f)
}

enum class UpgradeRarity(val label: String) {
    COMMON("STANDARD"),
    RARE("TACTICAL"),
    EPIC("PROTOTYPE")
}

enum class UpgradeId {
    TWIN_SALVO,
    THERMOBARIC_BLAST,
    WARHEAD_PAYLOAD,
    RAPID_AUTOLOADER,
    CLUSTER_MUNITIONS,
    CIWS_RAILGUNS,
    AEGIS_CAPACITOR,
    REPAIR_NANOBOTS,
    POD_OVERCHARGE,
    SUPERWEAPON_REACTOR
}

data class UpgradeDefinition(
    val id: UpgradeId,
    val title: String,
    val description: String,
    val statDelta: String,
    val rarity: UpgradeRarity,
    val maxStacks: Int
)

object UpgradeCatalog {
    val all: List<UpgradeDefinition> = listOf(
        UpgradeDefinition(
            id = UpgradeId.TWIN_SALVO,
            title = "Multi-Tube Salvo",
            description = "Fires an additional ballistic warhead per strike toward surrounding hostiles.",
            statDelta = "+1 Missile / Salvo",
            rarity = UpgradeRarity.EPIC,
            maxStacks = 3
        ),
        UpgradeDefinition(
            id = UpgradeId.CLUSTER_MUNITIONS,
            title = "Cluster Submunitions",
            description = "Primary warheads split into 3 incendiary bomblets on detonation.",
            statDelta = "+3 Cluster Bomblets",
            rarity = UpgradeRarity.EPIC,
            maxStacks = 2
        ),
        UpgradeDefinition(
            id = UpgradeId.THERMOBARIC_BLAST,
            title = "Thermobaric Core",
            description = "Expands warhead detonation radius and scorch shockwave.",
            statDelta = "+25% Blast Radius",
            rarity = UpgradeRarity.RARE,
            maxStacks = 4
        ),
        UpgradeDefinition(
            id = UpgradeId.WARHEAD_PAYLOAD,
            title = "Depleted Uranium Tip",
            description = "Boosts direct and splash armor-piercing warhead damage.",
            statDelta = "+30% Missile Damage",
            rarity = UpgradeRarity.COMMON,
            maxStacks = 5
        ),
        UpgradeDefinition(
            id = UpgradeId.RAPID_AUTOLOADER,
            title = "Hydraulic Autoloader",
            description = "Reduces missile launch tube cycling delay for faster barrages.",
            statDelta = "+22% Fire Rate",
            rarity = UpgradeRarity.COMMON,
            maxStacks = 4
        ),
        UpgradeDefinition(
            id = UpgradeId.CIWS_RAILGUNS,
            title = "CIWS Flank Railguns",
            description = "Supercharges automated flank turrets with faster tracking and higher damage.",
            statDelta = "+45% Turret DPS",
            rarity = UpgradeRarity.RARE,
            maxStacks = 4
        ),
        UpgradeDefinition(
            id = UpgradeId.AEGIS_CAPACITOR,
            title = "Aegis Shield Capacitor",
            description = "Increases maximum geodesic shield capacity and recharge rate.",
            statDelta = "+40 Shield & Regen",
            rarity = UpgradeRarity.RARE,
            maxStacks = 4
        ),
        UpgradeDefinition(
            id = UpgradeId.REPAIR_NANOBOTS,
            title = "Bunker Structural Repair",
            description = "Immediately restores 45% Silo Hull integrity and boosts max armor.",
            statDelta = "+45% Hull & +25 Max HP",
            rarity = UpgradeRarity.COMMON,
            maxStacks = 5
        ),
        UpgradeDefinition(
            id = UpgradeId.POD_OVERCHARGE,
            title = "Volatile Supply Pods",
            description = "Detonating supply pods creates massive EMP blasts and extra superweapon charge.",
            statDelta = "+50% Pod Blast & Charge",
            rarity = UpgradeRarity.RARE,
            maxStacks = 3
        ),
        UpgradeDefinition(
            id = UpgradeId.SUPERWEAPON_REACTOR,
            title = "Fusion Charge Core",
            description = "Accelerates charge gain for EMP Pulse, Orbital Beam, and Atom Strike.",
            statDelta = "+35% Charge Speed",
            rarity = UpgradeRarity.EPIC,
            maxStacks = 3
        )
    )
}

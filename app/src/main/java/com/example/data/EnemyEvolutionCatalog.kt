package com.example.data

import androidx.annotation.DrawableRes
import kotlin.math.roundToInt

/**
 * 6 Post-Nuclear Factions / Orders contesting the scorched continents of Earth.
 */
enum class EnemyFaction(
    val shortLabel: String,
    val displayName: String,
    val accentHex: Long,
    val loreTag: String,
) {
    IRON_SYNDICATE(
        shortLabel = "IRON SYNDICATE",
        displayName = "Iron Syndicate",
        accentHex = 0xFFFFB020,
        loreTag = "Armored cyborg warlords & heavy siege walkers",
    ),
    FALLOUT_HIVEMIND(
        shortLabel = "HIVEMIND",
        displayName = "Fallout Hivemind",
        accentHex = 0xFF34E89E,
        loreTag = "Mutagenic nanite swarms & bio-cybernetic horrors",
    ),
    SKY_ARMADA(
        shortLabel = "SKY ARMADA",
        displayName = "Sky Armada",
        accentHex = 0xFF60C8FF,
        loreTag = "Stratospheric bombers, VTOL interceptors & carriers",
    ),
    CHRONO_ORDER(
        shortLabel = "CHRONO ORDER",
        displayName = "Chrono Order",
        accentHex = 0xFFC084FC,
        loreTag = "Exo-tech overlords wielding gravity & temporal looms",
    ),
    ASH_FORGE_CARTEL(
        shortLabel = "ASH-FORGE",
        displayName = "Ash-Forge Cartel",
        accentHex = 0xFFFF6B35,
        loreTag = "Molten smelter titans & wasteland scrap harvesters",
    ),
    EMERALD_MUTANTS(
        shortLabel = "MUTANT PACK",
        displayName = "Emerald Mutants",
        accentHex = 0xFFFF4D6D,
        loreTag = "Irradiated apex predators fused with reactor scrap",
    ),
}

/**
 * 8 Elemental, Radiation, and Cybernetic Mutation Strains applied across base enemy frames.
 */
enum class EnemyMutationStrain(
    val prefix: String,
    val badgeLabel: String,
    val skinHex: Long,
    val attachmentTag: String,
    val mutatorEffect: String,
    val hpMult: Float,
    val speedMult: Float,
    val damageMult: Float,
    val armorDelta: Int,
    val tierDelta: Int,
) {
    STANDARD_CHASSIS(
        prefix = "Mk-I",
        badgeLabel = "MK-I FRAME",
        skinHex = 0xFF8FA8C8,
        attachmentTag = "Standard Riveted Plating",
        mutatorEffect = "Balanced combat chassis with standard ballistic armor.",
        hpMult = 1.00f,
        speedMult = 1.00f,
        damageMult = 1.00f,
        armorDelta = 0,
        tierDelta = 0,
    ),
    RAD_ISOTOPE(
        prefix = "Isotope",
        badgeLabel = "RAD-ISOTOPE",
        skinHex = 0xFF39E68B,
        attachmentTag = "Glowing Cobalt-60 Vents",
        mutatorEffect = "Emits radioactive fallout aura that erodes outer shields.",
        hpMult = 1.18f,
        speedMult = 1.02f,
        damageMult = 1.16f,
        armorDelta = 1,
        tierDelta = 0,
    ),
    CRYO_WASTELAND(
        prefix = "Cryo-Core",
        badgeLabel = "CRYO-CORE",
        skinHex = 0xFF38E8FF,
        attachmentTag = "Subzero Coolant Fins",
        mutatorEffect = "Liquid-nitrogen armor resists thermal blast splash.",
        hpMult = 1.14f,
        speedMult = 0.96f,
        damageMult = 1.12f,
        armorDelta = 1,
        tierDelta = 0,
    ),
    PLASMA_OVERCLOCK(
        prefix = "Plasma-Forged",
        badgeLabel = "PLASMA",
        skinHex = 0xFFFF6B35,
        attachmentTag = "Superheated Crucible Coils",
        mutatorEffect = "Overclocked thermal ordnance deals +24% siege damage.",
        hpMult = 1.12f,
        speedMult = 1.05f,
        damageMult = 1.24f,
        armorDelta = 0,
        tierDelta = 1,
    ),
    EMP_VOLTAIC(
        prefix = "Voltaic",
        badgeLabel = "EMP ARC",
        skinHex = 0xFF9E7BFF,
        attachmentTag = "Twin Parabolic Arc Dishes",
        mutatorEffect = "Discharges high-voltage arcs that disrupt CIWS targeting.",
        hpMult = 1.10f,
        speedMult = 1.08f,
        damageMult = 1.20f,
        armorDelta = 0,
        tierDelta = 1,
    ),
    NANITE_SWARM(
        prefix = "Nanite-Woven",
        badgeLabel = "NANITE REGEN",
        skinHex = 0xFFA3E635,
        attachmentTag = "Self-Repairing Bio-Mesh",
        mutatorEffect = "Reconstructs damaged hull plates between missile volleys.",
        hpMult = 1.28f,
        speedMult = 1.00f,
        damageMult = 1.10f,
        armorDelta = 1,
        tierDelta = 1,
    ),
    GRAV_PHASE(
        prefix = "Grav-Phased",
        badgeLabel = "GRAV-PHASE",
        skinHex = 0xFFC084FC,
        attachmentTag = "Gyroscopic Deflector Rings",
        mutatorEffect = "Warps local gravity to accelerate approach and deflect shrapnel.",
        hpMult = 1.22f,
        speedMult = 1.16f,
        damageMult = 1.18f,
        armorDelta = 1,
        tierDelta = 1,
    ),
    APEX_OMEGA(
        prefix = "Omega-Class",
        badgeLabel = "OMEGA APEX",
        skinHex = 0xFFFFD166,
        attachmentTag = "Gilded Reactor Crown + Dual Pods",
        mutatorEffect = "Apex post-nuclear fusion frame with overclocked hull & weapons.",
        hpMult = 1.42f,
        speedMult = 1.12f,
        damageMult = 1.35f,
        armorDelta = 2,
        tierDelta = 2,
    ),
}

/**
 * 4 Tactical Combat Roles / 3D Attachment Loadouts multiplying enemy diversity.
 */
enum class EnemyTacticalRole(
    val rolePrefix: String,
    val badgeLabel: String,
    val attachmentAddon: String,
    val hpMult: Float,
    val speedMult: Float,
    val damageMult: Float,
    val scoreMult: Float,
) {
    VANGUARD_ASSAULT(
        rolePrefix = "Vanguard",
        badgeLabel = "VANGUARD",
        attachmentAddon = "Reactive Front Bulkhead",
        hpMult = 1.05f,
        speedMult = 1.04f,
        damageMult = 1.00f,
        scoreMult = 1.00f,
    ),
    SIEGE_BREAKER(
        rolePrefix = "Siege",
        badgeLabel = "SIEGE BREAKER",
        attachmentAddon = "Twin Shoulder Mortar Pods",
        hpMult = 1.24f,
        speedMult = 0.88f,
        damageMult = 1.26f,
        scoreMult = 1.18f,
    ),
    FLANK_STALKER(
        rolePrefix = "Stalker",
        badgeLabel = "FLANK STALKER",
        attachmentAddon = "Vectored Thruster Fins",
        hpMult = 0.88f,
        speedMult = 1.24f,
        damageMult = 1.10f,
        scoreMult = 1.12f,
    ),
    COMMAND_OVERLORD(
        rolePrefix = "Command",
        badgeLabel = "COMMAND UNIT",
        attachmentAddon = "Tactical Relay Halo & Crest",
        hpMult = 1.32f,
        speedMult = 0.98f,
        damageMult = 1.22f,
        scoreMult = 1.35f,
    ),
}

/**
 * A single distinct enemy type within the 1,000+ Post-Nuclear Earth Hostile Catalog.
 */
data class ExpandedEnemyType(
    val id: String,
    val name: String,
    val baseCodexId: String,
    val faction: EnemyFaction,
    val category: VillainCategory,
    val mutationStrain: EnemyMutationStrain,
    val tacticalRole: EnemyTacticalRole,
    val nativeArea: BattleMap,
    val evolutionTier: Int,
    val linkedArchetype: EnemyArchetype,
    @DrawableRes val portraitRes: Int,
    val visualSkinHex: Long,
    val attachmentLoadout: String,
    val baseHp: Float,
    val speed: Float,
    val armorRating: Int,
    val damagePerHit: Float,
    val threatStars: Int,
    val scoreValue: Int,
    val abilityTag: String,
    val mutatorSummary: String,
    val lore: String,
    val isBoss: Boolean,
    val isAerial: Boolean,
    val isCyborg: Boolean,
)

/**
 * Deterministic catalog of 1,088 distinct post-nuclear enemy types (34 artwork-backed base designs
 * × 8 elemental/radiation/cybernetic mutation strains × 4 tactical roles/3D loadouts) mapped across
 * all 6 factions and all 10 Post-Nuclear Earth globe sectors.
 */
object EnemyRosterCatalog {
    const val MIN_REQUIRED_ENEMY_TYPES = 1_000

    val all: List<ExpandedEnemyType> by lazy { buildCatalog() }

    val totalEnemyTypes: Int
        get() = all.size

    fun forArea(map: BattleMap): List<ExpandedEnemyType> = all.filter { it.nativeArea == map }

    fun filter(
        query: String = "",
        category: VillainCategory = VillainCategory.ALL,
        faction: EnemyFaction? = null,
        area: BattleMap? = null,
        evolutionTier: Int? = null,
    ): List<ExpandedEnemyType> {
        val trimmed = query.trim().lowercase()
        return all.filter { enemy ->
            (category == VillainCategory.ALL || enemy.category == category) &&
                (faction == null || enemy.faction == faction) &&
                (area == null || enemy.nativeArea == area) &&
                (evolutionTier == null || enemy.evolutionTier == evolutionTier) &&
                (
                    trimmed.isEmpty() ||
                        enemy.name.lowercase().contains(trimmed) ||
                        enemy.faction.displayName
                            .lowercase()
                            .contains(trimmed) ||
                        enemy.mutationStrain.badgeLabel
                            .lowercase()
                            .contains(trimmed) ||
                        enemy.tacticalRole.badgeLabel
                            .lowercase()
                            .contains(trimmed) ||
                        enemy.abilityTag.lowercase().contains(trimmed) ||
                        enemy.nativeArea.displayName
                            .lowercase()
                            .contains(trimmed)
                )
        }
    }

    private fun factionFor(
        base: VillainCodexEntry,
        strain: EnemyMutationStrain,
    ): EnemyFaction =
        when (base.category) {
            VillainCategory.CYBORG_MECH -> {
                if (strain == EnemyMutationStrain.PLASMA_OVERCLOCK) {
                    EnemyFaction.ASH_FORGE_CARTEL
                } else {
                    EnemyFaction.IRON_SYNDICATE
                }
            }

            VillainCategory.BIO_HORROR -> {
                EnemyFaction.FALLOUT_HIVEMIND
            }

            VillainCategory.AERIAL_ARMADA -> {
                EnemyFaction.SKY_ARMADA
            }

            VillainCategory.APEX_OVERLORD -> {
                EnemyFaction.CHRONO_ORDER
            }

            VillainCategory.SIEGE_RIG -> {
                if (strain == EnemyMutationStrain.EMP_VOLTAIC || strain == EnemyMutationStrain.GRAV_PHASE) {
                    EnemyFaction.CHRONO_ORDER
                } else {
                    EnemyFaction.ASH_FORGE_CARTEL
                }
            }

            VillainCategory.MUTANT_CREATURE -> {
                EnemyFaction.EMERALD_MUTANTS
            }

            VillainCategory.ALL -> {
                EnemyFaction.IRON_SYNDICATE
            }
        }

    private fun buildCatalog(): List<ExpandedEnemyType> {
        val maps = BattleMap.entries
        val baseDesigns = VillainCodexCatalog.all
        val strains = EnemyMutationStrain.entries
        val roles = EnemyTacticalRole.entries
        val result = ArrayList<ExpandedEnemyType>(baseDesigns.size * strains.size * roles.size)

        baseDesigns.forEachIndexed { baseIdx, base ->
            val cleanBaseName = base.name.removePrefix("The ").trim()
            strains.forEachIndexed { strainIdx, strain ->
                roles.forEachIndexed { roleIdx, role ->
                    val nativeMap = maps[(baseIdx * 3 + strainIdx * 5 + roleIdx * 2) % maps.size]
                    val faction = factionFor(base, strain)
                    val tier =
                        (
                            base.evolutionTier + strain.tierDelta +
                                if (role ==
                                    EnemyTacticalRole.COMMAND_OVERLORD
                                ) {
                                    1
                                } else {
                                    0
                                }
                        ).coerceIn(1, 5)
                    val hp = (110f + base.hpRating * 3.4f) * strain.hpMult * role.hpMult
                    val spd = ((base.speedRating / 10f).coerceIn(2.0f, 11.5f) * strain.speedMult * role.speedMult).coerceIn(1.8f, 14.0f)
                    val armor = ((base.armorRating / 20).coerceIn(1, 5) + strain.armorDelta).coerceIn(1, 5)
                    val dmg = ((base.damageRating / 3.4f).coerceIn(6f, 30f) * strain.damageMult * role.damageMult)
                    val stars = (base.threatStars + if (strain == EnemyMutationStrain.APEX_OMEGA) 1 else 0).coerceIn(1, 5)
                    val score = (stars * 125 * role.scoreMult * (1f + strainIdx * 0.08f)).roundToInt()
                    val fullName = "${strain.prefix} ${role.rolePrefix} $cleanBaseName"
                    val uniqueId = "${base.id}__${strain.name.lowercase()}__${role.name.lowercase()}"
                    val loadout = "${strain.attachmentTag} · ${role.attachmentAddon}"
                    val combinedLore =
                        "${base.lore} Deployed by ${faction.displayName} in ${nativeMap.displayName}. ${strain.mutatorEffect}"

                    result.add(
                        ExpandedEnemyType(
                            id = uniqueId,
                            name = fullName,
                            baseCodexId = base.id,
                            faction = faction,
                            category = base.category,
                            mutationStrain = strain,
                            tacticalRole = role,
                            nativeArea = nativeMap,
                            evolutionTier = tier,
                            linkedArchetype = base.linkedArchetype,
                            portraitRes = base.portraitRes,
                            visualSkinHex = if (strain == EnemyMutationStrain.STANDARD_CHASSIS) base.accentHex else strain.skinHex,
                            attachmentLoadout = loadout,
                            baseHp = hp,
                            speed = spd,
                            armorRating = armor,
                            damagePerHit = dmg,
                            threatStars = stars,
                            scoreValue = score,
                            abilityTag = "${base.abilityTag} · ${strain.badgeLabel}",
                            mutatorSummary = strain.mutatorEffect,
                            lore = combinedLore,
                            isBoss = base.category == VillainCategory.APEX_OVERLORD || role == EnemyTacticalRole.COMMAND_OVERLORD,
                            isAerial = base.category == VillainCategory.AERIAL_ARMADA || base.linkedArchetype.isAerial,
                            isCyborg = base.category == VillainCategory.CYBORG_MECH || base.linkedArchetype.isCyborg,
                        ),
                    )
                }
            }
        }
        return result
    }
}

/**
 * 6 Enemy Evolution / Escalation Branches × 200 levels each = 1,200 Enemy Upgrade Levels.
 * Mirrors the player's 1,200-upgrade-per-area progression so hostile forces visibly and
 * mechanically evolve as survivors reclaim Post-Nuclear Earth.
 */
enum class EnemyEvolutionBranch(
    val shortLabel: String,
    val displayName: String,
    val description: String,
    val effectUnitLabel: String,
    val accentHex: Long,
    val maxLevel: Int = MAX_LEVEL_PER_BRANCH,
    val milestones: List<BranchMilestone>,
) {
    CYBORG_ARMOR_PLATING(
        shortLabel = "ARMOR",
        displayName = "Adaptive Cyborg Plating",
        description = "Hostile frames bolt reactive carbide plates and ablative shells onto war rigs.",
        effectUnitLabel = "+0.35% Hostile Hull & Armor / Lv",
        accentHex = 0xFFFFB020,
        milestones =
            listOf(
                BranchMilestone(20, "Scrap-Welded Exo-Plates", "Visual riveted armor shields on ground rigs"),
                BranchMilestone(50, "Reactive Carbide Hulls", "+18% Resistance vs Splash Shrapnel"),
                BranchMilestone(100, "Hex-Lattice Chassis", "Cyborgs deploy personal deflection barriers"),
                BranchMilestone(150, "Obsidian Alloy Bulkheads", "Heavy siege units resist standard rail hits"),
                BranchMilestone(200, "Omega Aegis Carapace", "Peak Cybernetic Armor Evolution"),
            ),
    ),
    WEAPON_OVERCLOCKS(
        shortLabel = "WEAPONS",
        displayName = "Hostile Weapon Overclocks",
        description = "Enemy squads retrofit superheated plasma barrels, rail mortars, and arc coils.",
        effectUnitLabel = "+0.30% Hostile Firepower / Lv",
        accentHex = 0xFFFF5722,
        milestones =
            listOf(
                BranchMilestone(20, "Twin Rotary Retrofits", "Faster hostile volley cadence"),
                BranchMilestone(50, "Plasma-Tipped Munitions", "Incendiary tracer fire on bunker walls"),
                BranchMilestone(100, "EMP Arc Inductors", "Hostile salvos drain shield recharge briefly"),
                BranchMilestone(150, "Siege Rail Batteries", "Long-range mortar & walker barrage boost"),
                BranchMilestone(200, "Supernova Core Overdrive", "Maximum Hostile Ordnance Evolution"),
            ),
    ),
    MUTATION_STRAINS(
        shortLabel = "MUTATION",
        displayName = "Fallout Mutation Strains",
        description = "Irradiated bio-horrors and mutant packs adapt with faster limbs and regen.",
        effectUnitLabel = "+0.18% Speed & Bio-Regen / Lv",
        accentHex = 0xFF34E89E,
        milestones =
            listOf(
                BranchMilestone(20, "Cobalt-60 Adaptation", "Glowing emerald veins on mutant units"),
                BranchMilestone(50, "Hyper-Metabolic Sprint", "Pack hunters surge across nuclear craters"),
                BranchMilestone(100, "Nanite-Tissue Fusion", "Bio-horrors knit carapace between strikes"),
                BranchMilestone(150, "Toxic Spore Plume", "Mutants release corrosive fallout clouds"),
                BranchMilestone(200, "Apex Leviathan Genome", "Peak Post-Nuclear Mutation Evolution"),
            ),
    ),
    HIVE_REINFORCEMENTS(
        shortLabel = "HIVE",
        displayName = "Hive & Swarm Reinforcements",
        description = "Autonomous drone bays and drop-pods coordinate multi-lane assaults.",
        effectUnitLabel = "+0.25% Swarm Coordination / Lv",
        accentHex = 0xFF4CD7F6,
        milestones =
            listOf(
                BranchMilestone(20, "Micro-Drone Escorts", "Carrier rigs launch flanking scout drones"),
                BranchMilestone(50, "Orbital Drop-Pod Relays", "Surprise pod landings behind the frontline"),
                BranchMilestone(100, "Neural Link Formations", "Coordinated ground + aerial pincer waves"),
                BranchMilestone(150, "Stratospheric Air Wings", "Valkyrie bombers escort heavy siege titans"),
                BranchMilestone(200, "Planetary Hive Nexus", "Full Global Swarm Synchronization"),
            ),
    ),
    APEX_BOSS_PROTOCOLS(
        shortLabel = "OVERLORD",
        displayName = "Apex Overlord Protocols",
        description = "Sector overlords unlock gravity rings, temporal looms, and flagship shields.",
        effectUnitLabel = "+0.40% Boss Resilience & Bounty / Lv",
        accentHex = 0xFFC084FC,
        milestones =
            listOf(
                BranchMilestone(20, "Overlord Command Aura", "Nearby cyborgs gain synchronized fire rate"),
                BranchMilestone(50, "Kinetic Obelisk Shields", "Bosses project rotating alloy shields"),
                BranchMilestone(100, "Chrono-Warp Protocol", "Overlords briefly hasten advancing squads"),
                BranchMilestone(150, "Sky-Fortress Flagship", "Apex bosses deploy escort interceptors"),
                BranchMilestone(200, "Omega Singularity Engine", "Ultimate Sector Overlord Protocol"),
            ),
    ),
    REGIONAL_THREAT_ESCALATION(
        shortLabel = "REGIONAL",
        displayName = "Regional Threat Escalation",
        description = "Occupying factions fortify unliberated continents as humanity expands.",
        effectUnitLabel = "+0.28% Sector Threat & Alloy Loot / Lv",
        accentHex = 0xFFFF4D6D,
        milestones =
            listOf(
                BranchMilestone(20, "Wasteland Garrison Alert", "Regional variants patrol every continent"),
                BranchMilestone(50, "Continental Siege Grid", "Multi-faction alliances form across oceans"),
                BranchMilestone(100, "Fallout Storm Front", "Radiation storms amplify regional defenders"),
                BranchMilestone(150, "Doomsday Counter-Offensive", "Elite Omega variants lead regional waves"),
                BranchMilestone(200, "Final Earth Reclamation", "Maximum Planetary Escalation Tier"),
            ),
    ),
    ;

    fun tierTitle(level: Int): String {
        val lv = level.coerceIn(1, maxLevel)
        val stage =
            when {
                lv >= 180 -> "Omega"
                lv >= 140 -> "Apex"
                lv >= 100 -> "Prime"
                lv >= 60 -> "Overclocked"
                lv >= 25 -> "Reinforced"
                else -> "Prototype"
            }
        return "$stage $displayName Mk-$lv"
    }

    fun visualTag(level: Int): String {
        val milestone = milestones.lastOrNull { level >= it.requiredLevel }
        return milestone?.title ?: "Baseline Frame Lv.$level"
    }

    companion object {
        const val MAX_LEVEL_PER_BRANCH = 200
        const val TOTAL_ENEMY_UPGRADES = 6 * MAX_LEVEL_PER_BRANCH // 1,200 enemy upgrade/evolution tiers
    }
}

/**
 * A single deterministic entry in the 1,200-tier Enemy Evolution / Upgrade Catalog.
 */
data class EnemyEvolutionTierEntry(
    val id: String,
    val tierIndex: Int,
    val branch: EnemyEvolutionBranch,
    val branchLevel: Int,
    val title: String,
    val visualMutationTag: String,
    val effectSummary: String,
    val hpBonusPercent: Int,
    val damageBonusPercent: Int,
    val speedBonusPercent: Int,
    val isMilestone: Boolean,
)

/**
 * Active combat & Sector Threat Intel snapshot derived from the 1,200-level Enemy Evolution system.
 */
data class EnemyEvolutionCombatProfile(
    val map: BattleMap = BattleMap.NEW_YORK,
    val totalEvolutionLevel: Int = 1,
    val maxEvolutionLevel: Int = EnemyEvolutionBranch.TOTAL_ENEMY_UPGRADES,
    val hpMultiplier: Float = 1.0f,
    val damageMultiplier: Float = 1.0f,
    val speedMultiplier: Float = 1.0f,
    val stageLabel: String = "STAGE I · WASTELAND SCOUTS",
    val visualMutationBadge: String = "MK-I SCRAP PLATING",
    val regionalVariantCount: Int = 0,
    val branchLevels: Map<EnemyEvolutionBranch, Int> = emptyMap(),
)

object EnemyEvolutionCatalog {
    const val MIN_REQUIRED_ENEMY_UPGRADES = 1_000

    val allTiers: List<EnemyEvolutionTierEntry> by lazy { buildAllTiers() }

    val totalEnemyUpgrades: Int
        get() = allTiers.size

    fun byBranch(branch: EnemyEvolutionBranch): List<EnemyEvolutionTierEntry> = allTiers.filter { it.branch == branch }

    /**
     * Computes a deterministic Sector Enemy Evolution Profile (1..1,200) for the given
     * Earth Globe sector, player reclamation progress, wave number, and settlement upgrades.
     *
     * Note: Baseline Wave 1 at Haven Alpha (NEW_YORK) with 0 upgrades keeps combat multipliers
     * at exactly 1.0f so starter balance and baseline simulation tests remain untouched.
     */
    fun computeSectorThreatProfile(
        map: BattleMap,
        reclaimedSettlementCount: Int = 1,
        wave: Int = 1,
        settlementTotalUpgrades: Int = 0,
    ): EnemyEvolutionCombatProfile {
        val sectorIndex = BattleMap.entries.indexOf(map).coerceAtLeast(0) // 0..9
        val reclaimedBonus = (reclaimedSettlementCount - 1).coerceAtLeast(0) * 32
        val waveBonus = (wave - 1).coerceAtLeast(0) * 14
        val upgradeEscalation = (settlementTotalUpgrades / 4).coerceAtLeast(0)
        val rawLevel =
            (1 + sectorIndex * 72 + reclaimedBonus + waveBonus + upgradeEscalation)
                .coerceIn(1, EnemyEvolutionBranch.TOTAL_ENEMY_UPGRADES)

        val branchLevels =
            EnemyEvolutionBranch.entries.associateWith { branch ->
                val branchOffset = (branch.ordinal * 7 + sectorIndex * 5) % 19
                val perBranch = ((rawLevel / 6) + branchOffset - 6).coerceIn(0, EnemyEvolutionBranch.MAX_LEVEL_PER_BRANCH)
                if (rawLevel == 1) 0 else perBranch
            }

        val effectiveEscalation = (rawLevel - 1).coerceAtLeast(0)
        // Bounded fair scaling: 1.00x at level 1, up to ~2.45x HP / 1.75x DMG / 1.24x SPD at level 1,200
        val hpMult = 1.0f + (effectiveEscalation / 1_200f) * 1.45f
        val dmgMult = 1.0f + (effectiveEscalation / 1_200f) * 0.75f
        val spdMult = 1.0f + (effectiveEscalation / 1_200f) * 0.24f

        val stageLabel =
            when {
                rawLevel >= 1_000 -> "STAGE VI · OMEGA APOCALYPSE"
                rawLevel >= 750 -> "STAGE V · APEX OVERLORD"
                rawLevel >= 500 -> "STAGE IV · FALLOUT LEGION"
                rawLevel >= 260 -> "STAGE III · CYBORG SIEGE"
                rawLevel >= 90 -> "STAGE II · MUTANT VANGUARD"
                else -> "STAGE I · WASTELAND SCOUTS"
            }

        val visualBadge =
            when {
                rawLevel >= 1_000 -> "OMEGA CROWN + GRAV HALO"
                rawLevel >= 750 -> "APEX PLASMA REACTOR"
                rawLevel >= 500 -> "NANITE BIO-CARAPACE"
                rawLevel >= 260 -> "EMP ARC + HEX PLATING"
                rawLevel >= 90 -> "ISOTOPE REINFORCED"
                else -> "MK-I SCRAP PLATING"
            }

        return EnemyEvolutionCombatProfile(
            map = map,
            totalEvolutionLevel = rawLevel,
            maxEvolutionLevel = EnemyEvolutionBranch.TOTAL_ENEMY_UPGRADES,
            hpMultiplier = hpMult,
            damageMultiplier = dmgMult,
            speedMultiplier = spdMult,
            stageLabel = stageLabel,
            visualMutationBadge = visualBadge,
            regionalVariantCount = EnemyRosterCatalog.forArea(map).size,
            branchLevels = branchLevels,
        )
    }

    private fun buildAllTiers(): List<EnemyEvolutionTierEntry> {
        val result = ArrayList<EnemyEvolutionTierEntry>(EnemyEvolutionBranch.TOTAL_ENEMY_UPGRADES)
        var globalIndex = 1
        for (branch in EnemyEvolutionBranch.entries) {
            val milestoneLevels = branch.milestones.map { it.requiredLevel }.toSet()
            for (lv in 1..branch.maxLevel) {
                val hpPct =
                    when (branch) {
                        EnemyEvolutionBranch.CYBORG_ARMOR_PLATING -> (lv * 0.35f).roundToInt()
                        EnemyEvolutionBranch.APEX_BOSS_PROTOCOLS -> (lv * 0.40f).roundToInt()
                        EnemyEvolutionBranch.REGIONAL_THREAT_ESCALATION -> (lv * 0.28f).roundToInt()
                        else -> (lv * 0.12f).roundToInt()
                    }
                val dmgPct =
                    when (branch) {
                        EnemyEvolutionBranch.WEAPON_OVERCLOCKS -> (lv * 0.30f).roundToInt()
                        EnemyEvolutionBranch.HIVE_REINFORCEMENTS -> (lv * 0.25f).roundToInt()
                        EnemyEvolutionBranch.APEX_BOSS_PROTOCOLS -> (lv * 0.22f).roundToInt()
                        else -> (lv * 0.10f).roundToInt()
                    }
                val spdPct =
                    when (branch) {
                        EnemyEvolutionBranch.MUTATION_STRAINS -> (lv * 0.18f).roundToInt()
                        EnemyEvolutionBranch.HIVE_REINFORCEMENTS -> (lv * 0.12f).roundToInt()
                        else -> (lv * 0.05f).roundToInt()
                    }
                val milestone = branch.milestones.firstOrNull { it.requiredLevel == lv }
                val effectSummary =
                    if (milestone != null) {
                        "MILESTONE: ${milestone.title} — ${milestone.rewardSummary}"
                    } else {
                        "${branch.effectUnitLabel} · Cumulative +$hpPct% HP / +$dmgPct% DMG / +$spdPct% SPD"
                    }

                result.add(
                    EnemyEvolutionTierEntry(
                        id = "${branch.name.lowercase()}_lv_$lv",
                        tierIndex = globalIndex++,
                        branch = branch,
                        branchLevel = lv,
                        title = branch.tierTitle(lv),
                        visualMutationTag = branch.visualTag(lv),
                        effectSummary = effectSummary,
                        hpBonusPercent = hpPct,
                        damageBonusPercent = dmgPct,
                        speedBonusPercent = spdPct,
                        isMilestone = lv in milestoneLevels,
                    ),
                )
            }
        }
        return result
    }
}

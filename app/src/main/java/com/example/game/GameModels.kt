package com.example.game

import com.example.data.BattleMap
import com.example.data.DailyOperationConfig
import com.example.data.DefenseShip
import com.example.data.DifficultyMode
import com.example.data.EliteTrait
import com.example.data.EnemyArchetype
import com.example.data.MilestoneBadge
import com.example.data.SiloSkin
import com.example.data.SuperweaponType
import com.example.data.UpgradeDefinition
import com.example.data.UpgradeId
import com.example.data.WarheadMode
import com.example.data.WaveMutator
import com.example.data.WeatherPhase

enum class GamePhase {
    TITLE,
    RAID_INTRO,
    PLAYING,
    PAUSED,
    UPGRADE_DRAFT,
    CHAPTER_VICTORY,
    GAME_OVER,
}

enum class DefeatSource(
    val displayName: String,
    val tacticalTip: String,
    val archetype: EnemyArchetype?,
) {
    ARACHNID(
        displayName = EnemyArchetype.ARACHNID.label,
        tacticalTip = EnemyArchetype.ARACHNID.tacticalTip,
        archetype = EnemyArchetype.ARACHNID,
    ),
    CYBORG_TROOPER(
        displayName = EnemyArchetype.CYBORG_TROOPER.label,
        tacticalTip = EnemyArchetype.CYBORG_TROOPER.tacticalTip,
        archetype = EnemyArchetype.CYBORG_TROOPER,
    ),
    CYBORG_BERSERKER(
        displayName = EnemyArchetype.CYBORG_BERSERKER.label,
        tacticalTip = EnemyArchetype.CYBORG_BERSERKER.tacticalTip,
        archetype = EnemyArchetype.CYBORG_BERSERKER,
    ),
    CYBORG_SHIELD_GUARD(
        displayName = EnemyArchetype.CYBORG_SHIELD_GUARD.label,
        tacticalTip = EnemyArchetype.CYBORG_SHIELD_GUARD.tacticalTip,
        archetype = EnemyArchetype.CYBORG_SHIELD_GUARD,
    ),
    IRONCLAD(
        displayName = EnemyArchetype.IRONCLAD.label,
        tacticalTip = EnemyArchetype.IRONCLAD.tacticalTip,
        archetype = EnemyArchetype.IRONCLAD,
    ),
    HOVER_DRONE(
        displayName = EnemyArchetype.HOVER_DRONE.label,
        tacticalTip = EnemyArchetype.HOVER_DRONE.tacticalTip,
        archetype = EnemyArchetype.HOVER_DRONE,
    ),
    VIPER(
        displayName = EnemyArchetype.VIPER.label,
        tacticalTip = EnemyArchetype.VIPER.tacticalTip,
        archetype = EnemyArchetype.VIPER,
    ),
    MORTAR(
        displayName = EnemyArchetype.MORTAR.label,
        tacticalTip = EnemyArchetype.MORTAR.tacticalTip,
        archetype = EnemyArchetype.MORTAR,
    ),
    COLOSSUS(
        displayName = EnemyArchetype.COLOSSUS.label,
        tacticalTip = EnemyArchetype.COLOSSUS.tacticalTip,
        archetype = EnemyArchetype.COLOSSUS,
    ),
    JUGGERNAUT_EXCAVATOR(
        displayName = EnemyArchetype.JUGGERNAUT_EXCAVATOR.label,
        tacticalTip = EnemyArchetype.JUGGERNAUT_EXCAVATOR.tacticalTip,
        archetype = EnemyArchetype.JUGGERNAUT_EXCAVATOR,
    ),
    GESTALT_SWARM_HIVE(
        displayName = EnemyArchetype.GESTALT_SWARM_HIVE.label,
        tacticalTip = EnemyArchetype.GESTALT_SWARM_HIVE.tacticalTip,
        archetype = EnemyArchetype.GESTALT_SWARM_HIVE,
    ),
    CYBER_SERPENT(
        displayName = EnemyArchetype.CYBER_SERPENT.label,
        tacticalTip = EnemyArchetype.CYBER_SERPENT.tacticalTip,
        archetype = EnemyArchetype.CYBER_SERPENT,
    ),
    GRAVITY_ARCHITECT(
        displayName = EnemyArchetype.GRAVITY_ARCHITECT.label,
        tacticalTip = EnemyArchetype.GRAVITY_ARCHITECT.tacticalTip,
        archetype = EnemyArchetype.GRAVITY_ARCHITECT,
    ),
    PLASMA_FORGE_TITAN(
        displayName = EnemyArchetype.PLASMA_FORGE_TITAN.label,
        tacticalTip = EnemyArchetype.PLASMA_FORGE_TITAN.tacticalTip,
        archetype = EnemyArchetype.PLASMA_FORGE_TITAN,
    ),
    MECHA_CENTAUR(
        displayName = EnemyArchetype.MECHA_CENTAUR.label,
        tacticalTip = EnemyArchetype.MECHA_CENTAUR.tacticalTip,
        archetype = EnemyArchetype.MECHA_CENTAUR,
    ),
    VALKYRIE_DREADNOUGHT(
        displayName = EnemyArchetype.VALKYRIE_DREADNOUGHT.label,
        tacticalTip = EnemyArchetype.VALKYRIE_DREADNOUGHT.tacticalTip,
        archetype = EnemyArchetype.VALKYRIE_DREADNOUGHT,
    ),
    TESLA_STORM_RIG(
        displayName = EnemyArchetype.TESLA_STORM_RIG.label,
        tacticalTip = EnemyArchetype.TESLA_STORM_RIG.tacticalTip,
        archetype = EnemyArchetype.TESLA_STORM_RIG,
    ),
    CHRONO_WEAVER(
        displayName = EnemyArchetype.CHRONO_WEAVER.label,
        tacticalTip = EnemyArchetype.CHRONO_WEAVER.tacticalTip,
        archetype = EnemyArchetype.CHRONO_WEAVER,
    ),
    SKY_FORTRESS_CARRIER(
        displayName = EnemyArchetype.SKY_FORTRESS_CARRIER.label,
        tacticalTip = EnemyArchetype.SKY_FORTRESS_CARRIER.tacticalTip,
        archetype = EnemyArchetype.SKY_FORTRESS_CARRIER,
    ),
    MUTANT_STALKER_HOUND(
        displayName = EnemyArchetype.MUTANT_STALKER_HOUND.label,
        tacticalTip = EnemyArchetype.MUTANT_STALKER_HOUND.tacticalTip,
        archetype = EnemyArchetype.MUTANT_STALKER_HOUND,
    ),
    RADIATION_LEVIATHAN(
        displayName = EnemyArchetype.RADIATION_LEVIATHAN.label,
        tacticalTip = EnemyArchetype.RADIATION_LEVIATHAN.tacticalTip,
        archetype = EnemyArchetype.RADIATION_LEVIATHAN,
    ),
    METEOR_STRIKE(
        displayName = "Meteor Strike",
        tacticalTip = "Intercept falling meteors mid-air with Rail-Lance or Thermobaric HE before they impact near the silo.",
        archetype = null,
    ),
    ;

    companion object {
        fun fromArchetype(archetype: EnemyArchetype): DefeatSource =
            when (archetype) {
                EnemyArchetype.ARACHNID -> ARACHNID
                EnemyArchetype.CYBORG_TROOPER -> CYBORG_TROOPER
                EnemyArchetype.CYBORG_BERSERKER -> CYBORG_BERSERKER
                EnemyArchetype.CYBORG_SHIELD_GUARD -> CYBORG_SHIELD_GUARD
                EnemyArchetype.IRONCLAD -> IRONCLAD
                EnemyArchetype.HOVER_DRONE -> HOVER_DRONE
                EnemyArchetype.VIPER -> VIPER
                EnemyArchetype.MORTAR -> MORTAR
                EnemyArchetype.COLOSSUS -> COLOSSUS
                EnemyArchetype.JUGGERNAUT_EXCAVATOR -> JUGGERNAUT_EXCAVATOR
                EnemyArchetype.GESTALT_SWARM_HIVE -> GESTALT_SWARM_HIVE
                EnemyArchetype.CYBER_SERPENT -> CYBER_SERPENT
                EnemyArchetype.GRAVITY_ARCHITECT -> GRAVITY_ARCHITECT
                EnemyArchetype.PLASMA_FORGE_TITAN -> PLASMA_FORGE_TITAN
                EnemyArchetype.MECHA_CENTAUR -> MECHA_CENTAUR
                EnemyArchetype.VALKYRIE_DREADNOUGHT -> VALKYRIE_DREADNOUGHT
                EnemyArchetype.TESLA_STORM_RIG -> TESLA_STORM_RIG
                EnemyArchetype.CHRONO_WEAVER -> CHRONO_WEAVER
                EnemyArchetype.SKY_FORTRESS_CARRIER -> SKY_FORTRESS_CARRIER
                EnemyArchetype.MUTANT_STALKER_HOUND -> MUTANT_STALKER_HOUND
                EnemyArchetype.RADIATION_LEVIATHAN -> RADIATION_LEVIATHAN
            }
    }
}

data class ProjectedEnemyBar(
    val id: Int,
    val screenX: Float,
    val screenY: Float,
    val hpFraction: Float,
    val isFrozen: Boolean,
    val isBoss: Boolean,
    val isElite: Boolean = false,
    val eliteTrait: EliteTrait? = null,
)

data class FloatingTextEvent(
    val id: Int,
    val text: String,
    val worldX: Float,
    val worldY: Float,
    val worldZ: Float,
    val colorHex: Long,
    val isLarge: Boolean = false,
    var elapsed: Float = 0f,
    val duration: Float = 1.05f,
)

data class ProjectedFloatingText(
    val id: Int,
    val text: String,
    val screenX: Float,
    val screenY: Float,
    val alpha: Float,
    val colorHex: Long,
    val isLarge: Boolean,
)

data class ScreenRouteState(
    val phase: GamePhase = GamePhase.TITLE,
    val selectedMap: BattleMap = BattleMap.TOKYO,
    val selectedSkin: SiloSkin = SiloSkin.DESERT_VANGUARD,
    val difficulty: DifficultyMode = DifficultyMode.STANDARD,
)

data class ProjectedOverlayState(
    val projectedBars: List<ProjectedEnemyBar> = emptyList(),
    val projectedPopups: List<ProjectedFloatingText> = emptyList(),
)

enum class OnboardingStep(
    val stepNumber: Int,
    val totalSteps: Int = 4,
) {
    DRAG_FIRE(1),
    CRYO_SHATTER(2),
    FUEL_DEPOT(3),
    SUPERWEAPON(4),
}

data class ProjectedTacticalCallout(
    val label: String,
    val screenX: Float,
    val screenY: Float,
    val isPulsingRing: Boolean = false,
    val accentHex: Long = 0xFF2CE6FF,
)

data class OnboardingUiState(
    val step: OnboardingStep,
    val promptText: String,
    val highlightedWarhead: WarheadMode? = null,
    val highlightedSuperweapon: SuperweaponType? = null,
    val worldCallout: ProjectedTacticalCallout? = null,
)

enum class DeniedFireReason {
    NONE,
    RELOADING,
    OVERHEATED,
}

data class SuperweaponChargingNotice(
    val type: SuperweaponType,
    val percent: Int,
)

data class WavePreviewEnemyCount(
    val archetype: EnemyArchetype,
    val count: Int,
)

data class WavePreviewSummary(
    val waveNumber: Int,
    val enemyCounts: List<WavePreviewEnemyCount> = emptyList(),
    val totalEnemyCount: Int = 0,
    val hasAerial: Boolean = false,
    val hasArmored: Boolean = false,
    val isBossWave: Boolean = false,
    val bossName: String? = null,
)

data class GameHudState(
    val phase: GamePhase = GamePhase.TITLE,
    val wave: Int = 1,
    val score: Int = 0,
    val kills: Int = 0,
    val bossesDefeated: Int = 0,
    val combo: Int = 0,
    val peakCombo: Int = 0,
    val overdriveActive: Boolean = false,
    val overdriveFraction: Float = 0f,
    val warheadMode: WarheadMode = WarheadMode.THERMOBARIC,
    val hull: Float = 100f,
    val maxHull: Float = 100f,
    val shield: Float = 100f,
    val maxShield: Float = 100f,
    val reloadProgress: Float = 1f,
    val empCharge: Float = 0f,
    val laserCharge: Float = 0f,
    val nukeCharge: Float = 0f,
    val orbitalLaserActive: Boolean = false,
    val orbitalLaserAutoSweep: Boolean = false,
    val reticleActive: Boolean = false,
    val reticleX: Float = 0f,
    val reticleZ: Float = -12f,
    val lockedTargetLabel: String? = null,
    val lockedTargetIndex: Int = -1,
    val availableTargetCount: Int = 0,
    val activeBossName: String? = null,
    val activeBossHpFraction: Float = 0f,
    val meteorStormActive: Boolean = false,
    val waveEnemiesRemaining: Int = 0,
    val waveBannerText: String? = null,
    val upgradeChoices: List<UpgradeDefinition> = emptyList(),
    val activeUpgrades: Map<UpgradeId, Int> = emptyMap(),
    val draftRerollsRemaining: Int = 0,
    val canRerollDraft: Boolean = false,
    val canUseRewardedReroll: Boolean = false,
    val canUseBonusDraftReroll: Boolean = false,
    val canUseSecondWindRevive: Boolean = false,
    val debriefAtomCoresEarned: Int = 0,
    val runId: String = "",
    val selectedSkin: SiloSkin = SiloSkin.DESERT_VANGUARD,
    val selectedShip: DefenseShip = DefenseShip.VANGUARD_SILO,
    val selectedMap: BattleMap = BattleMap.NEW_YORK,
    val activeSeed: Long = TerrainHeightfield.DEFAULT_SEED,
    val autoRandomizeDistrict: Boolean = true,
    val difficulty: DifficultyMode = DifficultyMode.STANDARD,
    val activeDailyOperation: DailyOperationConfig? = null,
    val isNewHighScore: Boolean = false,
    val newlyUnlockedSkins: List<SiloSkin> = emptyList(),
    val lastRunAlloyEarned: Int = 0,
    val newlyCompletedContractTitles: List<String> = emptyList(),
    val streakAdvancedToDay: Int? = null,
    val dailyOpBonusCredits: Int = 0,
    val newlyUnlockedBadges: List<MilestoneBadge> = emptyList(),
    val defeatSource: DefeatSource? = null,
    val calloutBanner: String? = null,
    val chargingNotice: SuperweaponChargingNotice? = null,
    val salvosFiredInRun: Int = 0,
    val bufferedFireActive: Boolean = false,
    val bufferedInputSeq: Int = 0,
    val deniedFireSeq: Int = 0,
    val deniedFireReason: DeniedFireReason = DeniedFireReason.NONE,
    val onboarding: OnboardingUiState? = null,
    val activeMutators: List<WaveMutator> = emptyList(),
    val nextWaveMutators: List<WaveMutator> = emptyList(),
    val nextWavePreview: WavePreviewSummary? = null,
    val weatherPhase: WeatherPhase = WeatherPhase.CANYON_NOON,
    val weaponState: WeaponSystemState = WeaponSystemState(),
    val modularBase: ModularBaseState = ModularBaseState(),
    val storyChapterNumber: Int? = null,
    val storyChapterCodeName: String? = null,
    val storyChapterTargetWaves: Int? = null,
    val storyChapterRewardAlloy: Int = 0,
    val storyChapterFirstClear: Boolean = false,
    val nextStoryChapterNumber: Int? = null,
    val raidIntroProgress: Float = 0f,
    val raidIntroStageLabel: String? = null,
    val strongholdTier: Int = 1,
    val terraformingPercent: Int = 0,
    val settlementTotalUpgrades: Int = 0,
    val combatSpeedMultiplier: Float = 1.0f,
    val radarBlips: List<RadarBlip> = emptyList(),
    val hitmarkerAlpha: Float = 0f,
    val hitmarkerCrit: Boolean = false,
    val orbitYawDeg: Float = 0f,
)

data class RadarBlip(
    val normX: Float,
    val normZ: Float,
    val isBoss: Boolean = false,
    val isAerial: Boolean = false,
    val isElite: Boolean = false,
)

class EnemyUnit(
    val id: Int,
    val archetype: EnemyArchetype,
    var x: Float,
    var y: Float,
    var z: Float,
    var groundY: Float = y,
    var yaw: Float = 0f,
    var hp: Float,
    val maxHp: Float,
    var animPhase: Float = 0f,
    var attackCooldown: Float = 1.0f,
    var stunTimer: Float = 0f,
    var freezeTimer: Float = 0f,
    var hitFlash: Float = 0f,
    var strafeSign: Float = 1f,
    var telegraphTimer: Float = 0f,
    val eliteTrait: EliteTrait? = null,
    val isBoss: Boolean = archetype.isBoss,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var vz: Float = 0f,
    var pitchDeg: Float = 0f,
    var rollDeg: Float = 0f,
    var knockbackMass: Float =
        if (archetype.isBoss) {
            8.5f
        } else if (archetype.isAerial) {
            1.4f
        } else {
            2.2f
        },
    var mocapRig: MocapRigState? = null,
) {
    val isElite: Boolean
        get() = eliteTrait != null

    fun ensureMocapRig(): MocapRigState {
        val existing = mocapRig
        if (existing != null) return existing
        val profile = MocapRigProfile.forArchetype(archetype)
        val cape =
            if (profile.hasClothCape) {
                ClothChainState.createChain(
                    anchorX = x,
                    anchorY = y + 1.65f,
                    anchorZ = z,
                    nodeCount = 5,
                    segmentLength = 0.36f,
                    width = 0.65f,
                    colorR = if (isElite) 0.92f else 0.72f,
                    colorG = if (isElite) 0.56f else 0.16f,
                    colorB = if (isElite) 0.14f else 0.22f,
                )
            } else {
                null
            }
        val created = MocapRigState(profile = profile, gaitCycle = animPhase, clothCape = cape)
        mocapRig = created
        return created
    }
}

enum class WarheadKind {
    STANDARD,
    CRYO,
    RAIL,
    CLUSTER_CHILD,
    NUKE,
}

class MissileProjectile(
    val id: Int,
    val kind: WarheadKind,
    val startX: Float,
    val startY: Float,
    val startZ: Float,
    val targetX: Float,
    val targetY: Float,
    val targetZ: Float,
    val apexHeight: Float,
    val duration: Float,
    val damage: Float,
    val blastRadius: Float,
    var elapsed: Float = 0f,
    var x: Float = startX,
    var y: Float = startY,
    var z: Float = startZ,
    var dirX: Float = 0f,
    var dirY: Float = 1f,
    var dirZ: Float = 0f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var vz: Float = 0f,
    var useBallisticPhysics: Boolean = false,
)

class EnemyShot(
    var x: Float,
    var y: Float,
    var z: Float,
    val targetX: Float,
    val targetY: Float,
    val targetZ: Float,
    val startX: Float,
    val startY: Float,
    val startZ: Float,
    val duration: Float,
    val damage: Float,
    val isLaserBolt: Boolean,
    val source: DefeatSource = DefeatSource.ARACHNID,
    var elapsed: Float = 0f,
)

class SupplyPod(
    val id: Int,
    var x: Float,
    var y: Float,
    var z: Float,
    val groundY: Float,
    var landed: Boolean = false,
    var lifetime: Float = 20f,
    var pulsePhase: Float = 0f,
)

class FuelDepot(
    val id: Int,
    val x: Float,
    val y: Float,
    val z: Float,
    var pulsePhase: Float = 0f,
)

enum class PropKind {
    BOULDER,
    RADAR_TOWER,
    SKYSCRAPER,
    ART_DECO_TOWER,
    PAGODA_MEGATOWER,
    GOTHIC_CITADEL,
    HAUSSMANN_BLOCK,
    OBELISK_SPIRE,
    FORTRESS_DOME,
    BRIDGE_ARCH,
    SUSPENSION_BRIDGE,
    STONE_ARCH_BRIDGE,
    MONORAIL_VIADUCT,
    STREET_PYLON,
    INDUSTRIAL_STACK,
    CRYSTAL_SPIRE,
    LAVA_VENT,
    ANCIENT_RUIN,
    EMPIRE_SPIRE,
    TOKYO_TOWER,
    BIG_BEN_TOWER,
    EIFFEL_TOWER,
    PYRAMID_MONUMENT,
}

class CanyonProp(
    val x: Float,
    val y: Float,
    val z: Float,
    val scaleX: Float,
    val scaleY: Float,
    val scaleZ: Float,
    val yawDeg: Float,
    val kind: PropKind,
    val accentVariant: Int = 0,
)

internal inline fun MutableList<CanyonProp>.addTerrainProp(
    x: Float,
    z: Float,
    sx: Float,
    sy: Float,
    sz: Float,
    yaw: Float,
    kind: PropKind,
    variant: Int = 0,
    heightAt: (Float, Float) -> Float,
) {
    add(CanyonProp(x, heightAt(x, z), z, sx, sy, sz, yaw, kind, variant))
}

class MeteorStrike(
    val id: Int,
    val targetX: Float,
    val targetY: Float,
    val targetZ: Float,
    val startX: Float,
    val startY: Float,
    val startZ: Float,
    val duration: Float,
    var elapsed: Float = 0f,
    var x: Float = startX,
    var y: Float = startY,
    var z: Float = startZ,
)

class ExplosionVfx(
    val x: Float,
    val y: Float,
    val z: Float,
    val maxRadius: Float,
    val duration: Float,
    val r: Float,
    val g: Float,
    val b: Float,
    val isNuke: Boolean = false,
    var elapsed: Float = 0f,
)

class ShockwaveRing(
    val x: Float,
    val y: Float,
    val z: Float,
    val maxRadius: Float,
    val duration: Float,
    val r: Float,
    val g: Float,
    val b: Float,
    var elapsed: Float = 0f,
)

enum class VfxLayerKind {
    GENERIC,
    CONTACT_SPARK,
    SMOKE_TRAIL,
}

class DebrisParticle(
    var x: Float,
    var y: Float,
    var z: Float,
    var vx: Float,
    var vy: Float,
    var vz: Float,
    var size: Float,
    val r: Float,
    val g: Float,
    val b: Float,
    val lifetime: Float,
    var elapsed: Float = 0f,
    val affectedByGravity: Boolean = true,
    val layerKind: VfxLayerKind = VfxLayerKind.GENERIC,
)

/**
 * Subtle translucent speed rail / motion streak spawned on fast impacts, rail-lance shots,
 * knockback launches, and rapid unit dashes.
 */
class SpeedRailRibbon(
    val startX: Float,
    val startY: Float,
    val startZ: Float,
    val endX: Float,
    val endY: Float,
    val endZ: Float,
    val r: Float,
    val g: Float,
    val b: Float,
    val width: Float = 0.22f,
    val maxAlpha: Float = 0.42f,
    val duration: Float = 0.24f,
    var elapsed: Float = 0f,
)

class BeamTracer(
    val x1: Float,
    val y1: Float,
    val z1: Float,
    val x2: Float,
    val y2: Float,
    val z2: Float,
    val r: Float,
    val g: Float,
    val b: Float,
    val width: Float,
    val duration: Float,
    var elapsed: Float = 0f,
)

class ScorchCrater(
    val x: Float,
    val z: Float,
    val radius: Float,
    var heat: Float = 1f,
)

class ShieldRipple(
    val dirX: Float,
    val dirY: Float,
    val dirZ: Float,
    var elapsed: Float = 0f,
    val duration: Float = 0.65f,
)

class TargetReticle(
    var x: Float,
    var y: Float,
    var z: Float,
    val r: Float = 1.0f,
    val g: Float = 0.72f,
    val b: Float = 0.18f,
    val radius: Float = 3.2f,
    var elapsed: Float = 0f,
    val duration: Float = 0.55f,
)

class AtmosphereParams(
    var sunDirX: Float = 0.45f,
    var sunDirY: Float = 0.72f,
    var sunDirZ: Float = 0.52f,
    var sunR: Float = 1.0f,
    var sunG: Float = 0.88f,
    var sunB: Float = 0.72f,
    var sunIntensity: Float = 3.2f,
    var skyZenithR: Float = 0.22f,
    var skyZenithG: Float = 0.34f,
    var skyZenithB: Float = 0.54f,
    var skyHorizonR: Float = 0.88f,
    var skyHorizonG: Float = 0.58f,
    var skyHorizonB: Float = 0.36f,
    var fogR: Float = 0.76f,
    var fogG: Float = 0.46f,
    var fogB: Float = 0.28f,
    var fogDensity: Float = 0.014f,
    var ambientSkyR: Float = 0.36f,
    var ambientSkyG: Float = 0.38f,
    var ambientSkyB: Float = 0.46f,
    var ambientGroundR: Float = 0.34f,
    var ambientGroundG: Float = 0.18f,
    var ambientGroundB: Float = 0.10f,
    var dustIntensity: Float = 0.35f,
)

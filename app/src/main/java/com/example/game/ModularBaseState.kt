package com.example.game

import com.example.data.HangarUpgradeRanks
import com.example.data.UpgradeId

/**
 * Visible transformer-like modular defense structure state.
 * Each tier (0..3) physically mounts and animates mechanical modules onto the player's hold/base:
 * armor plates, articulated turret pods, unfolding VLS missile racks, shield emitter pylons, and reactor spire.
 */
data class ModularBaseState(
    val armorPlateTier: Int = 0,
    val turretPodTier: Int = 0,
    val missilePodTier: Int = 0,
    val shieldEmitterTier: Int = 0,
    val reactorCoreTier: Int = 0,
    val transformProgress: Float = 1f,
    val upgradePulse: Float = 0f,
) {
    val totalModuleLevel: Int
        get() = armorPlateTier + turretPodTier + missilePodTier + shieldEmitterTier + reactorCoreTier

    companion object {
        fun compute(
            hangar: HangarUpgradeRanks,
            inRunUpgrades: Map<UpgradeId, Int>,
            transformProgress: Float = 1f,
            upgradePulse: Float = 0f,
        ): ModularBaseState {
            val armorScore = hangar.hullRank + (inRunUpgrades[UpgradeId.REPAIR_NANOBOTS] ?: 0)
            val turretScore =
                hangar.turretRank +
                    (inRunUpgrades[UpgradeId.CIWS_RAILGUNS] ?: 0) +
                    (inRunUpgrades[UpgradeId.OVERCLOCK_TURRET_OVERDRIVE] ?: 0)
            val missileScore =
                hangar.warheadRank +
                    hangar.fireRateRank +
                    (inRunUpgrades[UpgradeId.TWIN_SALVO] ?: 0) * 2 +
                    (inRunUpgrades[UpgradeId.CLUSTER_MUNITIONS] ?: 0) * 2 +
                    (inRunUpgrades[UpgradeId.THERMOBARIC_BLAST] ?: 0) +
                    (inRunUpgrades[UpgradeId.WARHEAD_PAYLOAD] ?: 0)
            val shieldScore =
                hangar.shieldRank +
                    (inRunUpgrades[UpgradeId.AEGIS_CAPACITOR] ?: 0) +
                    (inRunUpgrades[UpgradeId.OVERCLOCK_AEGIS_SURGE] ?: 0)
            val reactorScore =
                hangar.reactorRank +
                    (inRunUpgrades[UpgradeId.SUPERWEAPON_REACTOR] ?: 0) +
                    (inRunUpgrades[UpgradeId.OVERCLOCK_FUSION_CATALYST] ?: 0)

            fun toTier(score: Int): Int =
                when {
                    score >= 5 -> 3
                    score >= 3 -> 2
                    score >= 1 -> 1
                    else -> 0
                }

            return ModularBaseState(
                armorPlateTier = toTier(armorScore),
                turretPodTier = toTier(turretScore),
                missilePodTier = toTier(missileScore),
                shieldEmitterTier = toTier(shieldScore),
                reactorCoreTier = toTier(reactorScore),
                transformProgress = transformProgress.coerceIn(0f, 1f),
                upgradePulse = upgradePulse.coerceIn(0f, 1f),
            )
        }
    }
}

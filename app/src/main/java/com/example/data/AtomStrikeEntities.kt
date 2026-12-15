package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "high_scores")
data class HighScoreRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val score: Int,
    val waveReached: Int,
    val kills: Int,
    val bossesDefeated: Int,
    val difficultyName: String,
    val skinName: String,
    val mapName: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "career_profile")
data class CareerProfile(
    @PrimaryKey val id: Int = 1,
    val totalKills: Int = 0,
    val totalBossesDefeated: Int = 0,
    val highestWave: Int = 0,
    val highestScore: Int = 0,
    val totalRuns: Int = 0,
    val selectedSkinName: String = SiloSkin.DESERT_VANGUARD.name,
    val selectedDifficultyName: String = DifficultyMode.STANDARD.name,
    val selectedMapName: String = BattleMap.NEO_TOKYO.name,
    val sfxEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val reducedMotionEnabled: Boolean = false,
    val dailyBountyEpochDay: Long = 0L,
    val dailyBountyProgress: Int = 0,
    val dailyBountyClaimed: Boolean = false,
    val loginStreakDays: Int = 0,
    val sfxVolume: Float = 1.0f,
    val reducedFlashAndShake: Boolean = false,
    val alloyBalance: Int = 0,
    val selectedShipName: String = DefenseShip.VANGUARD_SILO.name,
    val unlockedShipNames: String = DefenseShip.VANGUARD_SILO.name,
    val hullUpgradeRank: Int = 0,
    val shieldUpgradeRank: Int = 0,
    val fireRateUpgradeRank: Int = 0,
    val turretUpgradeRank: Int = 0,
    val warheadUpgradeRank: Int = 0,
    val reactorUpgradeRank: Int = 0
) {
    fun unlockedShips(): Set<DefenseShip> {
        val parsed = unlockedShipNames
            .split(',')
            .mapNotNull { token ->
                val trimmed = token.trim()
                DefenseShip.entries.firstOrNull { it.name == trimmed }
            }
            .toSet()
        return parsed + DefenseShip.VANGUARD_SILO
    }

    fun selectedShip(): DefenseShip {
        val unlocked = unlockedShips()
        val candidate = DefenseShip.entries.firstOrNull { it.name == selectedShipName }
        return if (candidate != null && candidate in unlocked) candidate else DefenseShip.VANGUARD_SILO
    }

    fun upgradeRank(upgrade: HangarUpgrade): Int = when (upgrade) {
        HangarUpgrade.REINFORCED_HULL -> hullUpgradeRank
        HangarUpgrade.AEGIS_CAPACITOR -> shieldUpgradeRank
        HangarUpgrade.AUTOLOADER_SERVOS -> fireRateUpgradeRank
        HangarUpgrade.TURRET_SERVOS -> turretUpgradeRank
        HangarUpgrade.WARHEAD_ALLOY -> warheadUpgradeRank
        HangarUpgrade.REACTOR_CORE -> reactorUpgradeRank
    }.coerceIn(0, upgrade.maxRank)

    fun withUpgradeRank(upgrade: HangarUpgrade, newRank: Int): CareerProfile {
        val clamped = newRank.coerceIn(0, upgrade.maxRank)
        return when (upgrade) {
            HangarUpgrade.REINFORCED_HULL -> copy(hullUpgradeRank = clamped)
            HangarUpgrade.AEGIS_CAPACITOR -> copy(shieldUpgradeRank = clamped)
            HangarUpgrade.AUTOLOADER_SERVOS -> copy(fireRateUpgradeRank = clamped)
            HangarUpgrade.TURRET_SERVOS -> copy(turretUpgradeRank = clamped)
            HangarUpgrade.WARHEAD_ALLOY -> copy(warheadUpgradeRank = clamped)
            HangarUpgrade.REACTOR_CORE -> copy(reactorUpgradeRank = clamped)
        }
    }

    fun hangarUpgradesSnapshot(): HangarUpgradeRanks = HangarUpgradeRanks(
        hullRank = hullUpgradeRank.coerceIn(0, HangarUpgrade.REINFORCED_HULL.maxRank),
        shieldRank = shieldUpgradeRank.coerceIn(0, HangarUpgrade.AEGIS_CAPACITOR.maxRank),
        fireRateRank = fireRateUpgradeRank.coerceIn(0, HangarUpgrade.AUTOLOADER_SERVOS.maxRank),
        turretRank = turretUpgradeRank.coerceIn(0, HangarUpgrade.TURRET_SERVOS.maxRank),
        warheadRank = warheadUpgradeRank.coerceIn(0, HangarUpgrade.WARHEAD_ALLOY.maxRank),
        reactorRank = reactorUpgradeRank.coerceIn(0, HangarUpgrade.REACTOR_CORE.maxRank)
    )
}

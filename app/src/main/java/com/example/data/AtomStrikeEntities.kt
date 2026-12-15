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
    val reducedFlashAndShake: Boolean = false
)

@Entity(tableName = "monetization_cache")
data class MonetizationCacheEntity(
    @PrimaryKey val id: Int = 1,
    val uid: String = "",
    val pilotDisplayName: String = "",
    val isSignedIn: Boolean = false,
    val atomCores: Int = 0,
    val removeAdsOwned: Boolean = false,
    val ownedSkinsCsv: String = "",
    val bonusDraftRerolls: Int = 0,
    val lastSyncedEpochMs: Long = 0L
) {
    fun ownedSkinsSet(): Set<String> =
        ownedSkinsCsv.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

    companion object {
        fun encodeSkins(skins: Collection<String>): String =
            skins.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted().joinToString(",")
    }
}

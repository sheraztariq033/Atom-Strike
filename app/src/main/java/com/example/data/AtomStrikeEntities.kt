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
    val commandCredits: Int = 0,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val lastStreakEpochDay: Long = -1L,
    val lastStreakRewardClaimedEpochDay: Long = -1L,
    val completedContractsTotal: Int = 0,
    val completedDailyOpsTotal: Int = 0,
    val unlockedBadges: String = ""
)

@Entity(tableName = "daily_contracts")
data class DailyContractRecord(
    @PrimaryKey val id: String,
    val epochDay: Long,
    val slotIndex: Int,
    val templateId: String,
    val title: String,
    val metricType: String,
    val targetMapName: String? = null,
    val targetValue: Int,
    val progress: Int = 0,
    val rewardCredits: Int,
    val isClaimed: Boolean = false
) {
    val isCompleted: Boolean
        get() = progress >= targetValue

    val isClaimable: Boolean
        get() = isCompleted && !isClaimed
}

@Entity(tableName = "daily_operations")
data class DailyOperationRecord(
    @PrimaryKey val epochDay: Long,
    val codeName: String,
    val seed: Long,
    val seedDisplayCode: String,
    val mapName: String,
    val difficultyName: String,
    val modifierId: String,
    val modifierLabel: String,
    val scoreBonusPercent: Int,
    val rewardCredits: Int = 250,
    val bestScore: Int = 0,
    val bestWave: Int = 0,
    val attempts: Int = 0,
    val isCompleted: Boolean = false,
    val completionRewardClaimed: Boolean = false
)

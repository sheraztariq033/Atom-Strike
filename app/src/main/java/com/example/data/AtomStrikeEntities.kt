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
    val atomCoresBalance: Int = 0,
    val removeAdsOwned: Boolean = false,
    val starterBundleClaimed: Boolean = false,
    val purchasedSkinIds: String = "",
    val bonusDraftRerolls: Int = 0
) {
    fun purchasedSkins(): Set<SiloSkin> {
        if (purchasedSkinIds.isBlank()) return emptySet()
        return purchasedSkinIds.split(',')
            .mapNotNull { token ->
                val trimmed = token.trim()
                if (trimmed.isEmpty()) null else SiloSkin.entries.firstOrNull { it.name == trimmed }
            }
            .toSet()
    }

    fun isSkinOwned(skin: SiloSkin): Boolean =
        skin.isUnlocked(highestWave, totalBossesDefeated, totalKills) || skin in purchasedSkins()
}

@Entity(tableName = "purchase_ledger")
data class PurchaseLedgerRecord(
    @PrimaryKey val purchaseToken: String,
    val productId: String,
    val orderId: String,
    val quantity: Int = 1,
    val state: String,
    val coresGranted: Int = 0,
    val timestampMs: Long = System.currentTimeMillis()
)

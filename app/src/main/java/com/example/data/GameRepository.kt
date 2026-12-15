package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class RunSaveResult(
    val isNewHighScore: Boolean,
    val newlyUnlockedSkins: List<SiloSkin>,
    val alloyEarned: Int = 0
)

sealed interface PurchaseResult {
    data class Success(val profile: CareerProfile) : PurchaseResult
    data object InsufficientAlloy : PurchaseResult
    data object AlreadyUnlocked : PurchaseResult
    data object MaxRankReached : PurchaseResult
}

class GameRepository(
    private val highScoreDao: HighScoreDao,
    private val careerProfileDao: CareerProfileDao,
    private val epochDayProvider: () -> Long = { currentUtcEpochDay() }
) {
    private val writeMutex = Mutex()

    val topScores: Flow<List<HighScoreRecord>> = highScoreDao.observeTopScores()

    val careerProfile: Flow<CareerProfile> = careerProfileDao.observeProfile()
        .map { it ?: CareerProfile() }

    companion object {
        fun calculateAlloyEarned(
            waveReached: Int,
            kills: Int,
            bossesDefeated: Int,
            difficulty: DifficultyMode
        ): Int {
            val safeWave = waveReached.coerceAtLeast(0)
            val safeKills = kills.coerceAtLeast(0)
            val safeBosses = bossesDefeated.coerceAtLeast(0)
            if (safeWave == 0 && safeKills == 0 && safeBosses == 0) return 0
            val base = safeWave * 35 + safeKills * 2 + safeBosses * 120
            return (base * difficulty.scoreMultiplier).toInt().coerceAtLeast(25)
        }
    }

    suspend fun ensureProfileInitialized(): CareerProfile {
        val existing = careerProfileDao.getProfileOnce()
        if (existing != null) return existing
        val initial = CareerProfile()
        careerProfileDao.upsertProfile(initial)
        return initial
    }

    suspend fun selectSkin(skin: SiloSkin) = writeMutex.withLock {
        val current = ensureProfileInitialized()
        careerProfileDao.upsertProfile(current.copy(selectedSkinName = skin.name))
    }

    suspend fun selectDifficulty(difficulty: DifficultyMode) = writeMutex.withLock {
        val current = ensureProfileInitialized()
        careerProfileDao.upsertProfile(current.copy(selectedDifficultyName = difficulty.name))
    }

    suspend fun selectMap(map: BattleMap) = writeMutex.withLock {
        val current = ensureProfileInitialized()
        careerProfileDao.upsertProfile(current.copy(selectedMapName = map.name))
    }

    suspend fun setSfxEnabled(enabled: Boolean) = writeMutex.withLock {
        val current = ensureProfileInitialized()
        careerProfileDao.upsertProfile(current.copy(sfxEnabled = enabled))
    }

    suspend fun setHapticsEnabled(enabled: Boolean) = writeMutex.withLock {
        val current = ensureProfileInitialized()
        careerProfileDao.upsertProfile(current.copy(hapticsEnabled = enabled))
    }

    suspend fun setReducedMotionEnabled(enabled: Boolean) = writeMutex.withLock {
        val current = ensureProfileInitialized()
        careerProfileDao.upsertProfile(current.copy(reducedMotionEnabled = enabled))
    }

    suspend fun selectShip(ship: DefenseShip): CareerProfile = writeMutex.withLock {
        val current = ensureProfileInitialized()
        if (ship !in current.unlockedShips()) {
            return@withLock current
        }
        val updated = current.copy(selectedShipName = ship.name)
        careerProfileDao.upsertProfile(updated)
        updated
    }

    suspend fun unlockShip(ship: DefenseShip): PurchaseResult = writeMutex.withLock {
        val current = ensureProfileInitialized()
        val unlocked = current.unlockedShips()
        if (ship in unlocked) {
            return@withLock PurchaseResult.AlreadyUnlocked
        }
        if (current.alloyBalance < ship.alloyCost) {
            return@withLock PurchaseResult.InsufficientAlloy
        }
        val nextUnlocked = (unlocked + ship).joinToString(",") { it.name }
        val updated = current.copy(
            alloyBalance = (current.alloyBalance - ship.alloyCost).coerceAtLeast(0),
            unlockedShipNames = nextUnlocked
        )
        careerProfileDao.upsertProfile(updated)
        PurchaseResult.Success(updated)
    }

    suspend fun purchaseHangarUpgrade(upgrade: HangarUpgrade): PurchaseResult = writeMutex.withLock {
        val current = ensureProfileInitialized()
        val currentRank = current.upgradeRank(upgrade)
        val cost = upgrade.costForNextRank(currentRank) ?: return@withLock PurchaseResult.MaxRankReached
        if (current.alloyBalance < cost) {
            return@withLock PurchaseResult.InsufficientAlloy
        }
        val updated = current
            .withUpgradeRank(upgrade, currentRank + 1)
            .copy(alloyBalance = (current.alloyBalance - cost).coerceAtLeast(0))
        careerProfileDao.upsertProfile(updated)
        PurchaseResult.Success(updated)
    }

    suspend fun claimDailyBounty(): Boolean = writeMutex.withLock {
        val current = ensureProfileInitialized()
        val today = epochDayProvider()
        val state = DailyBountyCatalog.resolveState(current, today)
        if (!state.isClaimable) return@withLock false

        careerProfileDao.upsertProfile(
            current.copy(
                dailyBountyEpochDay = today,
                dailyBountyProgress = state.progress,
                dailyBountyClaimed = true
            )
        )
        true
    }

    suspend fun recordCompletedRun(
        score: Int,
        waveReached: Int,
        kills: Int,
        bossesDefeated: Int,
        difficulty: DifficultyMode,
        skin: SiloSkin,
        map: BattleMap = BattleMap.NEO_TOKYO
    ): RunSaveResult = writeMutex.withLock {
        val before = ensureProfileInitialized()
        val previouslyUnlocked = SiloSkin.entries.filter {
            it.isUnlocked(before.highestWave, before.totalBossesDefeated, before.totalKills)
        }.toSet()

        val alloyEarned = calculateAlloyEarned(waveReached, kills, bossesDefeated, difficulty)

        val today = epochDayProvider()
        val sameDay = before.dailyBountyEpochDay == today
        val consecutiveDay = before.dailyBountyEpochDay == today - 1L
        val nextStreakDays = when {
            sameDay -> before.loginStreakDays.coerceAtLeast(1)
            consecutiveDay -> before.loginStreakDays + 1
            else -> 1
        }
        val baseProgress = if (sameDay) before.dailyBountyProgress else 0
        val alreadyClaimed = sameDay && before.dailyBountyClaimed
        val todayBounty = DailyBountyCatalog.forEpochDay(today)
        val nextProgress = todayBounty.advanceProgress(
            currentProgress = baseProgress,
            kills = kills,
            waveReached = waveReached,
            bossesDefeated = bossesDefeated,
            score = score
        )

        val updated = before.copy(
            totalKills = before.totalKills + kills,
            totalBossesDefeated = before.totalBossesDefeated + bossesDefeated,
            highestWave = maxOf(before.highestWave, waveReached),
            highestScore = maxOf(before.highestScore, score),
            totalRuns = before.totalRuns + 1,
            alloyBalance = before.alloyBalance + alloyEarned,
            dailyBountyEpochDay = today,
            dailyBountyProgress = nextProgress,
            dailyBountyClaimed = alreadyClaimed,
            loginStreakDays = nextStreakDays
        )
        careerProfileDao.upsertProfile(updated)

        if (score > 0) {
            highScoreDao.insertScore(
                HighScoreRecord(
                    score = score,
                    waveReached = waveReached,
                    kills = kills,
                    bossesDefeated = bossesDefeated,
                    difficultyName = difficulty.name,
                    skinName = skin.name,
                    mapName = map.name
                )
            )
        }

        val nowUnlocked = SiloSkin.entries.filter {
            it.isUnlocked(updated.highestWave, updated.totalBossesDefeated, updated.totalKills) &&
                it !in previouslyUnlocked
        }

        RunSaveResult(
            isNewHighScore = score > before.highestScore && score > 0,
            newlyUnlockedSkins = nowUnlocked,
            alloyEarned = alloyEarned
        )
    }
}

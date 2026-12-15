package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class RunSaveResult(
    val isNewHighScore: Boolean,
    val newlyUnlockedSkins: List<SiloSkin>,
    val coresEarned: Int = 0
)

class GameRepository(
    private val highScoreDao: HighScoreDao,
    private val careerProfileDao: CareerProfileDao,
    private val purchaseLedgerDao: PurchaseLedgerDao? = null,
    private val epochDayProvider: () -> Long = { currentUtcEpochDay() }
) {
    val topScores: Flow<List<HighScoreRecord>> = highScoreDao.observeTopScores()

    val careerProfile: Flow<CareerProfile> = careerProfileDao.observeProfile()
        .map { it ?: CareerProfile() }

    suspend fun ensureProfileInitialized(): CareerProfile {
        val existing = careerProfileDao.getProfileOnce()
        if (existing != null) return existing
        val initial = CareerProfile()
        careerProfileDao.upsertProfile(initial)
        return initial
    }

    suspend fun selectSkin(skin: SiloSkin) {
        val current = ensureProfileInitialized()
        careerProfileDao.upsertProfile(current.copy(selectedSkinName = skin.name))
    }

    suspend fun selectDifficulty(difficulty: DifficultyMode) {
        val current = ensureProfileInitialized()
        careerProfileDao.upsertProfile(current.copy(selectedDifficultyName = difficulty.name))
    }

    suspend fun selectMap(map: BattleMap) {
        val current = ensureProfileInitialized()
        careerProfileDao.upsertProfile(current.copy(selectedMapName = map.name))
    }

    suspend fun setSfxEnabled(enabled: Boolean) {
        val current = ensureProfileInitialized()
        careerProfileDao.upsertProfile(current.copy(sfxEnabled = enabled))
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        val current = ensureProfileInitialized()
        careerProfileDao.upsertProfile(current.copy(hapticsEnabled = enabled))
    }

    suspend fun setReducedMotionEnabled(enabled: Boolean) {
        val current = ensureProfileInitialized()
        careerProfileDao.upsertProfile(current.copy(reducedMotionEnabled = enabled))
    }

    suspend fun addAtomCores(amount: Int): CareerProfile {
        val current = ensureProfileInitialized()
        if (amount <= 0) return current
        val updated = current.copy(atomCoresBalance = current.atomCoresBalance + amount)
        careerProfileDao.upsertProfile(updated)
        return updated
    }

    /**
     * Persists a verified Play Billing purchase grant idempotently by [purchaseToken].
     * Returns true if this token was newly granted, false if it was already recorded.
     */
    suspend fun recordPurchaseGrant(
        purchaseToken: String,
        productId: String,
        orderId: String,
        coresDelta: Int = 0,
        unlockRemoveAds: Boolean = false,
        markStarterBundleClaimed: Boolean = false,
        unlockSkins: Set<SiloSkin> = emptySet(),
        bonusRerollsDelta: Int = 0,
        state: String = "GRANTED"
    ): Boolean {
        val existing = purchaseLedgerDao?.getByToken(purchaseToken)
        val current = ensureProfileInitialized()
        val mergedSkins = (current.purchasedSkins() + unlockSkins)
            .map { it.name }
            .sorted()
            .joinToString(",")

        if (existing != null) {
            // Re-ensure durable non-consumable entitlements are reflected without double-granting cores.
            val reconciled = current.copy(
                removeAdsOwned = current.removeAdsOwned || unlockRemoveAds,
                starterBundleClaimed = current.starterBundleClaimed || markStarterBundleClaimed,
                purchasedSkinIds = mergedSkins
            )
            if (reconciled != current) {
                careerProfileDao.upsertProfile(reconciled)
            }
            return false
        }

        purchaseLedgerDao?.insert(
            PurchaseLedgerRecord(
                purchaseToken = purchaseToken,
                productId = productId,
                orderId = orderId,
                quantity = 1,
                state = state,
                coresGranted = coresDelta
            )
        )

        val updated = current.copy(
            atomCoresBalance = current.atomCoresBalance + coresDelta.coerceAtLeast(0),
            removeAdsOwned = current.removeAdsOwned || unlockRemoveAds,
            starterBundleClaimed = current.starterBundleClaimed || markStarterBundleClaimed,
            purchasedSkinIds = mergedSkins,
            bonusDraftRerolls = current.bonusDraftRerolls + bonusRerollsDelta.coerceAtLeast(0)
        )
        careerProfileDao.upsertProfile(updated)
        return true
    }

    suspend fun claimDailyBounty(): Boolean {
        val current = ensureProfileInitialized()
        val today = epochDayProvider()
        val state = DailyBountyCatalog.resolveState(current, today)
        if (!state.isClaimable) return false

        careerProfileDao.upsertProfile(
            current.copy(
                dailyBountyEpochDay = today,
                dailyBountyProgress = state.progress,
                dailyBountyClaimed = true
            )
        )
        return true
    }

    suspend fun recordCompletedRun(
        score: Int,
        waveReached: Int,
        kills: Int,
        bossesDefeated: Int,
        difficulty: DifficultyMode,
        skin: SiloSkin,
        map: BattleMap = BattleMap.NEO_TOKYO
    ): RunSaveResult {
        val before = ensureProfileInitialized()
        val previouslyUnlocked = SiloSkin.entries.filter { before.isSkinOwned(it) }.toSet()
        val coresEarned = calculateRunCores(score, waveReached, bossesDefeated)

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
            atomCoresBalance = before.atomCoresBalance + coresEarned,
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
            updated.isSkinOwned(it) && it !in previouslyUnlocked
        }

        return RunSaveResult(
            isNewHighScore = score > before.highestScore && score > 0,
            newlyUnlockedSkins = nowUnlocked,
            coresEarned = coresEarned
        )
    }

    companion object {
        fun calculateRunCores(score: Int, waveReached: Int, bossesDefeated: Int): Int {
            if (score <= 0) return 0
            return (score / 250 + waveReached * 5 + bossesDefeated * 25).coerceAtLeast(10)
        }
    }
}

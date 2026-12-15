package com.example.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class RunSaveResult(
    val isNewHighScore: Boolean,
    val newlyUnlockedSkins: List<SiloSkin>,
    val coresEarned: Int = 0
)

open class GameRepository(
    private val database: AtomStrikeDatabase?,
    private val highScoreDao: HighScoreDao,
    private val careerProfileDao: CareerProfileDao,
    private val purchaseLedgerDao: PurchaseLedgerDao? = null,
    private val runCheckpointDao: RunCheckpointDao? = null,
    private val epochDayProvider: () -> Long = { currentUtcEpochDay() }
) {
    private val checkpointMutex = Mutex()

    constructor(
        database: AtomStrikeDatabase,
        epochDayProvider: () -> Long = { currentUtcEpochDay() }
    ) : this(
        database = database,
        highScoreDao = database.highScoreDao(),
        careerProfileDao = database.careerProfileDao(),
        purchaseLedgerDao = database.purchaseLedgerDao(),
        runCheckpointDao = database.runCheckpointDao(),
        epochDayProvider = epochDayProvider
    )

    constructor(
        highScoreDao: HighScoreDao,
        careerProfileDao: CareerProfileDao,
        epochDayProvider: () -> Long = { currentUtcEpochDay() }
    ) : this(
        database = null,
        highScoreDao = highScoreDao,
        careerProfileDao = careerProfileDao,
        epochDayProvider = epochDayProvider
    )

    open val topScores: Flow<List<HighScoreRecord>> = highScoreDao.observeTopScores()

    open fun observeScores(difficulty: DifficultyMode?): Flow<List<HighScoreRecord>> =
        if (difficulty == null) {
            highScoreDao.observeTopScores()
        } else {
            highScoreDao.observeScoresByDifficulty(difficulty.name)
        }

    open val careerProfile: Flow<CareerProfile> = careerProfileDao.observeProfile()
        .map { it ?: CareerProfile() }

    open val savedCheckpoint: Flow<RunCheckpoint?> = runCheckpointDao?.observeCheckpoint()
        ?.map { entity ->
            if (entity == null) {
                null
            } else {
                val decoded = RunCheckpointCodec.fromEntityOrNull(entity)
                if (decoded == null) {
                    checkpointMutex.withLock {
                        runCheckpointDao.clearCheckpoint()
                    }
                }
                decoded
            }
        } ?: flowOf(null)

    open suspend fun saveCheckpoint(checkpoint: RunCheckpoint) {
        val dao = runCheckpointDao ?: return
        checkpointMutex.withLock {
            dao.upsertCheckpoint(RunCheckpointCodec.toEntity(checkpoint))
        }
    }

    open suspend fun clearCheckpoint() {
        val dao = runCheckpointDao ?: return
        checkpointMutex.withLock {
            dao.clearCheckpoint()
        }
    }

    open suspend fun loadValidCheckpointOnce(): RunCheckpoint? {
        val dao = runCheckpointDao ?: return null
        return checkpointMutex.withLock {
            val entity = dao.getCheckpointOnce() ?: return@withLock null
            val decoded = RunCheckpointCodec.fromEntityOrNull(entity)
            if (decoded == null) {
                dao.clearCheckpoint()
            }
            decoded
        }
    }

    open suspend fun ensureProfileInitialized(): CareerProfile {
        careerProfileDao.insertProfileIfMissing(CareerProfile())
        return careerProfileDao.getProfileOnce() ?: CareerProfile()
    }

    open suspend fun selectSkin(skin: SiloSkin) {
        careerProfileDao.insertProfileIfMissing(CareerProfile())
        careerProfileDao.updateSelectedSkin(skin.name)
    }

    open suspend fun selectDifficulty(difficulty: DifficultyMode) {
        careerProfileDao.insertProfileIfMissing(CareerProfile())
        careerProfileDao.updateSelectedDifficulty(difficulty.name)
    }

    open suspend fun selectMap(map: BattleMap) {
        careerProfileDao.insertProfileIfMissing(CareerProfile())
        careerProfileDao.updateSelectedMap(map.name)
    }

    open suspend fun setSfxEnabled(enabled: Boolean) {
        careerProfileDao.insertProfileIfMissing(CareerProfile())
        careerProfileDao.updateSfxEnabled(enabled)
    }

    open suspend fun setHapticsEnabled(enabled: Boolean) {
        careerProfileDao.insertProfileIfMissing(CareerProfile())
        careerProfileDao.updateHapticsEnabled(enabled)
    }

    open suspend fun setSfxVolume(volume: Float) {
        val clamped = if (volume.isNaN()) 0f else volume.coerceIn(0f, 1f)
        careerProfileDao.insertProfileIfMissing(CareerProfile())
        careerProfileDao.updateSfxVolume(clamped)
    }

    open suspend fun setReducedFlashAndShake(enabled: Boolean) {
        careerProfileDao.insertProfileIfMissing(CareerProfile())
        careerProfileDao.updateReducedFlashAndShake(enabled)
    }

    open suspend fun setReducedMotionEnabled(enabled: Boolean) {
        careerProfileDao.insertProfileIfMissing(CareerProfile())
        careerProfileDao.updateReducedMotionEnabled(enabled)
    }

    open suspend fun addAtomCores(amount: Int): CareerProfile {
        val addBlock: suspend () -> CareerProfile = {
            val current = ensureProfileInitialized()
            if (amount <= 0) {
                current
            } else {
                careerProfileDao.addAtomCores(amount)
                careerProfileDao.getProfileOnce()
                    ?: current.copy(atomCoresBalance = current.atomCoresBalance + amount)
            }
        }
        return if (database != null) {
            database.withTransaction { addBlock() }
        } else {
            addBlock()
        }
    }

    /**
     * Persists a verified Play Billing purchase grant idempotently by [purchaseToken].
     * Returns true if this token was newly granted, false if it was already recorded.
     */
    open suspend fun recordPurchaseGrant(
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
        val grantBlock: suspend () -> Boolean = {
            val existing = purchaseLedgerDao?.getByToken(purchaseToken)
            val current = ensureProfileInitialized()
            val mergedSkins = (current.purchasedSkins() + unlockSkins)
                .map { it.name }
                .sorted()
                .joinToString(",")

            if (existing != null) {
                // Re-ensure durable non-consumable entitlements are reflected without double-granting cores.
                val needsReconcile =
                    (unlockRemoveAds && !current.removeAdsOwned) ||
                        (markStarterBundleClaimed && !current.starterBundleClaimed) ||
                        mergedSkins != current.purchasedSkinIds
                if (needsReconcile) {
                    careerProfileDao.applyPurchaseEntitlements(
                        coresDelta = 0,
                        unlockRemoveAds = unlockRemoveAds,
                        markStarterBundleClaimed = markStarterBundleClaimed,
                        purchasedSkinIds = mergedSkins,
                        bonusRerollsDelta = 0
                    )
                }
                false
            } else {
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

                careerProfileDao.applyPurchaseEntitlements(
                    coresDelta = coresDelta.coerceAtLeast(0),
                    unlockRemoveAds = unlockRemoveAds,
                    markStarterBundleClaimed = markStarterBundleClaimed,
                    purchasedSkinIds = mergedSkins,
                    bonusRerollsDelta = bonusRerollsDelta.coerceAtLeast(0)
                )
                true
            }
        }
        return if (database != null) {
            database.withTransaction { grantBlock() }
        } else {
            grantBlock()
        }
    }

    open suspend fun claimDailyBounty(): Boolean {
        val claimBlock: suspend () -> Boolean = {
            val current = ensureProfileInitialized()
            val today = epochDayProvider()
            val state = DailyBountyCatalog.resolveState(current, today)
            if (!state.isClaimable) {
                false
            } else {
                careerProfileDao.updateDailyBountyClaimed(
                    epochDay = today,
                    progress = state.progress
                )
                true
            }
        }
        return if (database != null) {
            database.withTransaction { claimBlock() }
        } else {
            claimBlock()
        }
    }

    open suspend fun recordCompletedRun(
        score: Int,
        waveReached: Int,
        kills: Int,
        bossesDefeated: Int,
        difficulty: DifficultyMode,
        skin: SiloSkin,
        map: BattleMap = BattleMap.NEO_TOKYO
    ): RunSaveResult {
        val runBlock: suspend () -> RunSaveResult = {
            careerProfileDao.insertProfileIfMissing(CareerProfile())
            val before = careerProfileDao.getProfileOnce() ?: CareerProfile()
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

            careerProfileDao.recordRunAggregates(
                score = score,
                waveReached = waveReached,
                kills = kills,
                bossesDefeated = bossesDefeated,
                coresEarned = coresEarned,
                dailyBountyEpochDay = today,
                dailyBountyProgress = nextProgress,
                dailyBountyClaimed = alreadyClaimed,
                loginStreakDays = nextStreakDays
            )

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

            val updated = careerProfileDao.getProfileOnce() ?: before.copy(
                totalKills = before.totalKills + kills,
                totalBossesDefeated = before.totalBossesDefeated + bossesDefeated,
                highestWave = maxOf(before.highestWave, waveReached),
                highestScore = maxOf(before.highestScore, score),
                totalRuns = before.totalRuns + 1,
                atomCoresBalance = before.atomCoresBalance + coresEarned
            )

            val nowUnlocked = SiloSkin.entries.filter {
                updated.isSkinOwned(it) && it !in previouslyUnlocked
            }

            RunSaveResult(
                isNewHighScore = score > before.highestScore && score > 0,
                newlyUnlockedSkins = nowUnlocked,
                coresEarned = coresEarned
            )
        }

        return if (database != null) {
            database.withTransaction { runBlock() }
        } else {
            runBlock()
        }
    }

    companion object {
        fun calculateRunCores(score: Int, waveReached: Int, bossesDefeated: Int): Int {
            if (score <= 0) return 0
            return (score / 250 + waveReached * 5 + bossesDefeated * 25).coerceAtLeast(10)
        }
    }
}

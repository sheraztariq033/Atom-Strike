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
    val alloyEarned: Int = 0
)

sealed interface PurchaseResult {
    data class Success(val profile: CareerProfile) : PurchaseResult
    data object InsufficientAlloy : PurchaseResult
    data object AlreadyUnlocked : PurchaseResult
    data object MaxRankReached : PurchaseResult
}

open class GameRepository(
    private val database: AtomStrikeDatabase?,
    private val highScoreDao: HighScoreDao,
    private val careerProfileDao: CareerProfileDao,
    private val runCheckpointDao: RunCheckpointDao? = null,
    private val epochDayProvider: () -> Long = { currentUtcEpochDay() }
) {
    private val checkpointMutex = Mutex()
    private val writeMutex = Mutex()

    constructor(
        database: AtomStrikeDatabase,
        epochDayProvider: () -> Long = { currentUtcEpochDay() }
    ) : this(
        database = database,
        highScoreDao = database.highScoreDao(),
        careerProfileDao = database.careerProfileDao(),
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

    open suspend fun ensureProfileInitialized(): CareerProfile {
        careerProfileDao.insertProfileIfMissing(CareerProfile())
        val existing = careerProfileDao.getProfileOnce() ?: CareerProfile()
        val migratedMap = BattleMap.fromSavedName(existing.selectedMapName)
        if (existing.selectedMapName != migratedMap.name) {
            careerProfileDao.updateSelectedMap(migratedMap.name)
            return existing.copy(selectedMapName = migratedMap.name)
        }
        return existing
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

    open suspend fun setTutorialCompleted(completed: Boolean) {
        careerProfileDao.insertProfileIfMissing(CareerProfile())
        careerProfileDao.updateTutorialCompleted(completed)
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

    open suspend fun selectShip(ship: DefenseShip): CareerProfile = writeMutex.withLock {
        val block: suspend () -> CareerProfile = {
            val current = ensureProfileInitialized()
            if (ship !in current.unlockedShips()) {
                current
            } else {
                careerProfileDao.updateSelectedShip(ship.name)
                current.copy(selectedShipName = ship.name)
            }
        }
        if (database != null) {
            database.withTransaction { block() }
        } else {
            block()
        }
    }

    open suspend fun unlockShip(ship: DefenseShip): PurchaseResult = writeMutex.withLock {
        val block: suspend () -> PurchaseResult = {
            val current = ensureProfileInitialized()
            val unlocked = current.unlockedShips()
            if (ship in unlocked) {
                PurchaseResult.AlreadyUnlocked
            } else if (current.alloyBalance < ship.alloyCost) {
                PurchaseResult.InsufficientAlloy
            } else {
                val nextAlloy = (current.alloyBalance - ship.alloyCost).coerceAtLeast(0)
                val nextUnlocked = (unlocked + ship).joinToString(",") { it.name }
                careerProfileDao.updateShipUnlock(nextAlloy, nextUnlocked)
                PurchaseResult.Success(
                    current.copy(
                        alloyBalance = nextAlloy,
                        unlockedShipNames = nextUnlocked
                    )
                )
            }
        }
        if (database != null) {
            database.withTransaction { block() }
        } else {
            block()
        }
    }

    open suspend fun purchaseHangarUpgrade(upgrade: HangarUpgrade): PurchaseResult = writeMutex.withLock {
        val block: suspend () -> PurchaseResult = {
            val current = ensureProfileInitialized()
            val currentRank = current.upgradeRank(upgrade)
            val cost = upgrade.costForNextRank(currentRank)
            if (cost == null) {
                PurchaseResult.MaxRankReached
            } else if (current.alloyBalance < cost) {
                PurchaseResult.InsufficientAlloy
            } else {
                val updated = current
                    .withUpgradeRank(upgrade, currentRank + 1)
                    .copy(alloyBalance = (current.alloyBalance - cost).coerceAtLeast(0))
                careerProfileDao.updateHangarUpgrades(
                    alloyBalance = updated.alloyBalance,
                    hullUpgradeRank = updated.hullUpgradeRank,
                    shieldUpgradeRank = updated.shieldUpgradeRank,
                    fireRateUpgradeRank = updated.fireRateUpgradeRank,
                    turretUpgradeRank = updated.turretUpgradeRank,
                    warheadUpgradeRank = updated.warheadUpgradeRank,
                    reactorUpgradeRank = updated.reactorUpgradeRank
                )
                PurchaseResult.Success(updated)
            }
        }
        if (database != null) {
            database.withTransaction { block() }
        } else {
            block()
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
        map: BattleMap = BattleMap.NEW_YORK
    ): RunSaveResult {
        val runBlock: suspend () -> RunSaveResult = {
            careerProfileDao.insertProfileIfMissing(CareerProfile())
            val before = careerProfileDao.getProfileOnce() ?: CareerProfile()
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

            careerProfileDao.recordRunAggregates(
                score = score,
                waveReached = waveReached,
                kills = kills,
                bossesDefeated = bossesDefeated,
                alloyEarned = alloyEarned,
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
                alloyBalance = before.alloyBalance + alloyEarned
            )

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

        return if (database != null) {
            database.withTransaction { runBlock() }
        } else {
            runBlock()
        }
    }
}

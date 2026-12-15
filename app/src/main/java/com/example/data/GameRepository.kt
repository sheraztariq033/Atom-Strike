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
)

open class GameRepository(
    private val database: AtomStrikeDatabase?,
    private val highScoreDao: HighScoreDao,
    private val careerProfileDao: CareerProfileDao,
    private val runCheckpointDao: RunCheckpointDao? = null,
    private val epochDayProvider: () -> Long = { currentUtcEpochDay() },
) {
    private val checkpointMutex = Mutex()

    constructor(
        database: AtomStrikeDatabase,
        epochDayProvider: () -> Long = { currentUtcEpochDay() },
    ) : this(
        database = database,
        highScoreDao = database.highScoreDao(),
        careerProfileDao = database.careerProfileDao(),
        runCheckpointDao = database.runCheckpointDao(),
        epochDayProvider = epochDayProvider,
    )

    constructor(
        highScoreDao: HighScoreDao,
        careerProfileDao: CareerProfileDao,
        epochDayProvider: () -> Long = { currentUtcEpochDay() },
    ) : this(
        database = null,
        highScoreDao = highScoreDao,
        careerProfileDao = careerProfileDao,
        epochDayProvider = epochDayProvider,
    )

    open val topScores: Flow<List<HighScoreRecord>> = highScoreDao.observeTopScores()

    open fun observeScores(difficulty: DifficultyMode?): Flow<List<HighScoreRecord>> =
        if (difficulty == null) {
            highScoreDao.observeTopScores()
        } else {
            highScoreDao.observeScoresByDifficulty(difficulty.name)
        }

    open val careerProfile: Flow<CareerProfile> =
        careerProfileDao
            .observeProfile()
            .map { it ?: CareerProfile() }

    open val savedCheckpoint: Flow<RunCheckpoint?> =
        runCheckpointDao
            ?.observeCheckpoint()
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
                    progress = state.progress,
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
        map: BattleMap = BattleMap.NEW_YORK,
    ): RunSaveResult {
        val runBlock: suspend () -> RunSaveResult = {
            careerProfileDao.insertProfileIfMissing(CareerProfile())
            val before = careerProfileDao.getProfileOnce() ?: CareerProfile()
            val previouslyUnlocked =
                SiloSkin.entries
                    .filter {
                        it.isUnlocked(before.highestWave, before.totalBossesDefeated, before.totalKills)
                    }.toSet()

            val today = epochDayProvider()
            val sameDay = before.dailyBountyEpochDay == today
            val consecutiveDay = before.dailyBountyEpochDay == today - 1L
            val nextStreakDays =
                when {
                    sameDay -> before.loginStreakDays.coerceAtLeast(1)
                    consecutiveDay -> before.loginStreakDays + 1
                    else -> 1
                }
            val baseProgress = if (sameDay) before.dailyBountyProgress else 0
            val alreadyClaimed = sameDay && before.dailyBountyClaimed
            val todayBounty = DailyBountyCatalog.forEpochDay(today)
            val nextProgress =
                todayBounty.advanceProgress(
                    currentProgress = baseProgress,
                    kills = kills,
                    waveReached = waveReached,
                    bossesDefeated = bossesDefeated,
                    score = score,
                )

            careerProfileDao.recordRunAggregates(
                score = score,
                waveReached = waveReached,
                kills = kills,
                bossesDefeated = bossesDefeated,
                dailyBountyEpochDay = today,
                dailyBountyProgress = nextProgress,
                dailyBountyClaimed = alreadyClaimed,
                loginStreakDays = nextStreakDays,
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
                        mapName = map.name,
                    ),
                )
            }

            val updated =
                careerProfileDao.getProfileOnce() ?: before.copy(
                    totalKills = before.totalKills + kills,
                    totalBossesDefeated = before.totalBossesDefeated + bossesDefeated,
                    highestWave = maxOf(before.highestWave, waveReached),
                    highestScore = maxOf(before.highestScore, score),
                    totalRuns = before.totalRuns + 1,
                )

            val nowUnlocked =
                SiloSkin.entries.filter {
                    it.isUnlocked(updated.highestWave, updated.totalBossesDefeated, updated.totalKills) &&
                        it !in previouslyUnlocked
                }

            RunSaveResult(
                isNewHighScore = score > before.highestScore && score > 0,
                newlyUnlockedSkins = nowUnlocked,
            )
        }

        return if (database != null) {
            database.withTransaction { runBlock() }
        } else {
            runBlock()
        }
    }
}

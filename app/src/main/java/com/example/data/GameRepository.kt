package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class RunSaveResult(
    val isNewHighScore: Boolean,
    val newlyUnlockedSkins: List<SiloSkin>
)

class GameRepository(
    private val highScoreDao: HighScoreDao,
    private val careerProfileDao: CareerProfileDao,
    private val runCheckpointDao: RunCheckpointDao? = null,
    private val epochDayProvider: () -> Long = { currentUtcEpochDay() }
) {
    private val checkpointMutex = Mutex()

    val topScores: Flow<List<HighScoreRecord>> = highScoreDao.observeTopScores()

    val careerProfile: Flow<CareerProfile> = careerProfileDao.observeProfile()
        .map { it ?: CareerProfile() }

    val savedCheckpoint: Flow<RunCheckpoint?> = runCheckpointDao?.observeCheckpoint()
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

    suspend fun saveCheckpoint(checkpoint: RunCheckpoint) {
        val dao = runCheckpointDao ?: return
        checkpointMutex.withLock {
            dao.upsertCheckpoint(RunCheckpointCodec.toEntity(checkpoint))
        }
    }

    suspend fun clearCheckpoint() {
        val dao = runCheckpointDao ?: return
        checkpointMutex.withLock {
            dao.clearCheckpoint()
        }
    }

    suspend fun loadValidCheckpointOnce(): RunCheckpoint? {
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
        val previouslyUnlocked = SiloSkin.entries.filter {
            it.isUnlocked(before.highestWave, before.totalBossesDefeated, before.totalKills)
        }.toSet()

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

        return RunSaveResult(
            isNewHighScore = score > before.highestScore && score > 0,
            newlyUnlockedSkins = nowUnlocked
        )
    }
}

package com.example.data

import kotlinx.coroutines.flow.Flow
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
    private val runCheckpointDao: RunCheckpointDao
) {
    private val checkpointMutex = Mutex()

    val topScores: Flow<List<HighScoreRecord>> = highScoreDao.observeTopScores()

    val careerProfile: Flow<CareerProfile> = careerProfileDao.observeProfile()
        .map { it ?: CareerProfile() }

    val savedCheckpoint: Flow<RunCheckpoint?> = runCheckpointDao.observeCheckpoint()
        .map { entity ->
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
        }

    suspend fun saveCheckpoint(checkpoint: RunCheckpoint) {
        checkpointMutex.withLock {
            runCheckpointDao.upsertCheckpoint(RunCheckpointCodec.toEntity(checkpoint))
        }
    }

    suspend fun clearCheckpoint() {
        checkpointMutex.withLock {
            runCheckpointDao.clearCheckpoint()
        }
    }

    suspend fun loadValidCheckpointOnce(): RunCheckpoint? {
        return checkpointMutex.withLock {
            val entity = runCheckpointDao.getCheckpointOnce() ?: return@withLock null
            val decoded = RunCheckpointCodec.fromEntityOrNull(entity)
            if (decoded == null) {
                runCheckpointDao.clearCheckpoint()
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

    suspend fun setSfxEnabled(enabled: Boolean) {
        val current = ensureProfileInitialized()
        careerProfileDao.upsertProfile(current.copy(sfxEnabled = enabled))
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        val current = ensureProfileInitialized()
        careerProfileDao.upsertProfile(current.copy(hapticsEnabled = enabled))
    }

    suspend fun recordCompletedRun(
        score: Int,
        waveReached: Int,
        kills: Int,
        bossesDefeated: Int,
        difficulty: DifficultyMode,
        skin: SiloSkin
    ): RunSaveResult {
        val before = ensureProfileInitialized()
        val previouslyUnlocked = SiloSkin.entries.filter {
            it.isUnlocked(before.highestWave, before.totalBossesDefeated, before.totalKills)
        }.toSet()

        val updated = before.copy(
            totalKills = before.totalKills + kills,
            totalBossesDefeated = before.totalBossesDefeated + bossesDefeated,
            highestWave = maxOf(before.highestWave, waveReached),
            highestScore = maxOf(before.highestScore, score),
            totalRuns = before.totalRuns + 1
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
                    skinName = skin.name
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

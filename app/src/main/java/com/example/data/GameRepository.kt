package com.example.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class RunSaveResult(
    val isNewHighScore: Boolean,
    val newlyUnlockedSkins: List<SiloSkin>
)

open class GameRepository(
    private val database: AtomStrikeDatabase?,
    private val highScoreDao: HighScoreDao,
    private val careerProfileDao: CareerProfileDao
) {
    constructor(database: AtomStrikeDatabase) : this(
        database = database,
        highScoreDao = database.highScoreDao(),
        careerProfileDao = database.careerProfileDao()
    )

    constructor(
        highScoreDao: HighScoreDao,
        careerProfileDao: CareerProfileDao
    ) : this(
        database = null,
        highScoreDao = highScoreDao,
        careerProfileDao = careerProfileDao
    )

    open val topScores: Flow<List<HighScoreRecord>> = highScoreDao.observeTopScores()

    open val careerProfile: Flow<CareerProfile> = careerProfileDao.observeProfile()
        .map { it ?: CareerProfile() }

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

    open suspend fun setReducedMotionEnabled(enabled: Boolean) {
        careerProfileDao.insertProfileIfMissing(CareerProfile())
        careerProfileDao.updateReducedMotionEnabled(enabled)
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
            val previouslyUnlocked = SiloSkin.entries.filter {
                it.isUnlocked(before.highestWave, before.totalBossesDefeated, before.totalKills)
            }.toSet()

            careerProfileDao.recordRunAggregates(
                score = score,
                waveReached = waveReached,
                kills = kills,
                bossesDefeated = bossesDefeated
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
                totalRuns = before.totalRuns + 1
            )

            val nowUnlocked = SiloSkin.entries.filter {
                it.isUnlocked(updated.highestWave, updated.totalBossesDefeated, updated.totalKills) &&
                    it !in previouslyUnlocked
            }

            RunSaveResult(
                isNewHighScore = score > before.highestScore && score > 0,
                newlyUnlockedSkins = nowUnlocked
            )
        }

        return if (database != null) {
            database.withTransaction { runBlock() }
        } else {
            runBlock()
        }
    }
}

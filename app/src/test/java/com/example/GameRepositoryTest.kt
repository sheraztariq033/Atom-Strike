package com.example

import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.CareerProfileDao
import com.example.data.DifficultyMode
import com.example.data.GameRepository
import com.example.data.HighScoreDao
import com.example.data.HighScoreRecord
import com.example.data.SiloSkin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameRepositoryTest {

    private class FakeHighScoreDao : HighScoreDao {
        private val scores = MutableStateFlow<List<HighScoreRecord>>(emptyList())
        private var nextId = 1L

        val insertedRecords: List<HighScoreRecord>
            get() = scores.value

        override fun observeTopScores(): Flow<List<HighScoreRecord>> =
            scores.map { list ->
                list.sortedWith(compareByDescending<HighScoreRecord> { it.score }.thenByDescending { it.waveReached })
                    .take(50)
            }

        override fun observeScoresByDifficulty(difficulty: String): Flow<List<HighScoreRecord>> =
            scores.map { list ->
                list.filter { it.difficultyName == difficulty }
                    .sortedWith(compareByDescending<HighScoreRecord> { it.score }.thenByDescending { it.waveReached })
                    .take(30)
            }

        override suspend fun insertScore(record: HighScoreRecord): Long {
            val id = if (record.id == 0L) nextId++ else record.id
            scores.value = scores.value + record.copy(id = id)
            return id
        }

        override suspend fun clearAll() {
            scores.value = emptyList()
        }
    }

    private class FakeCareerProfileDao : CareerProfileDao {
        private val profile = MutableStateFlow<CareerProfile?>(null)

        override fun observeProfile(): Flow<CareerProfile?> = profile

        override suspend fun getProfileOnce(): CareerProfile? = profile.value

        override suspend fun insertProfileIfMissing(profile: CareerProfile): Long {
            if (this.profile.value == null) {
                this.profile.value = profile
                return 1L
            }
            return -1L
        }

        override suspend fun updateSelectedSkin(skinName: String) {
            profile.value = (profile.value ?: CareerProfile()).copy(selectedSkinName = skinName)
        }

        override suspend fun updateSelectedDifficulty(difficultyName: String) {
            profile.value = (profile.value ?: CareerProfile()).copy(selectedDifficultyName = difficultyName)
        }

        override suspend fun updateSelectedMap(mapName: String) {
            profile.value = (profile.value ?: CareerProfile()).copy(selectedMapName = mapName)
        }

        override suspend fun updateSfxEnabled(enabled: Boolean) {
            profile.value = (profile.value ?: CareerProfile()).copy(sfxEnabled = enabled)
        }

        override suspend fun updateHapticsEnabled(enabled: Boolean) {
            profile.value = (profile.value ?: CareerProfile()).copy(hapticsEnabled = enabled)
        }

        override suspend fun updateReducedMotionEnabled(enabled: Boolean) {
            profile.value = (profile.value ?: CareerProfile()).copy(reducedMotionEnabled = enabled)
        }

        override suspend fun recordRunAggregates(
            score: Int,
            waveReached: Int,
            kills: Int,
            bossesDefeated: Int
        ) {
            val current = profile.value ?: CareerProfile()
            profile.value = current.copy(
                totalKills = current.totalKills + kills,
                totalBossesDefeated = current.totalBossesDefeated + bossesDefeated,
                highestWave = maxOf(current.highestWave, waveReached),
                highestScore = maxOf(current.highestScore, score),
                totalRuns = current.totalRuns + 1
            )
        }
    }

    @Test
    fun selectMap_persistsSelectedMapNameOnCareerProfile() = runTest {
        val highScoreDao = FakeHighScoreDao()
        val profileDao = FakeCareerProfileDao()
        val repository = GameRepository(highScoreDao, profileDao)

        repository.selectDifficulty(DifficultyMode.HARDCORE)
        repository.selectMap(BattleMap.IRON_METROPOLIS)

        val saved = profileDao.getProfileOnce()
        assertEquals(BattleMap.IRON_METROPOLIS.name, saved?.selectedMapName)
        assertEquals(DifficultyMode.HARDCORE.name, saved?.selectedDifficultyName)
    }

    @Test
    fun recordCompletedRun_persistsMapNameOnHighScoreRecord() = runTest {
        val highScoreDao = FakeHighScoreDao()
        val profileDao = FakeCareerProfileDao()
        val repository = GameRepository(highScoreDao, profileDao)

        val result = repository.recordCompletedRun(
            score = 84_500,
            waveReached = 9,
            kills = 132,
            bossesDefeated = 1,
            difficulty = DifficultyMode.OVERDRIVE,
            skin = SiloSkin.DESERT_VANGUARD,
            map = BattleMap.OBSIDIAN_CALDERA
        )

        assertTrue(result.isNewHighScore)
        assertEquals(1, highScoreDao.insertedRecords.size)
        val record = highScoreDao.insertedRecords.single()
        assertEquals(84_500, record.score)
        assertEquals(DifficultyMode.OVERDRIVE.name, record.difficultyName)
        assertEquals(BattleMap.OBSIDIAN_CALDERA.name, record.mapName)
    }
}

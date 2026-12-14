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
import kotlinx.coroutines.flow.first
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
                    .take(50)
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

        override suspend fun upsertProfile(profile: CareerProfile) {
            this.profile.value = profile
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

    @Test
    fun observeScores_queriesPerDifficultyUpTo50Records() = runTest {
        val highScoreDao = FakeHighScoreDao()
        val profileDao = FakeCareerProfileDao()
        val repository = GameRepository(highScoreDao, profileDao)

        for (i in 1..55) {
            repository.recordCompletedRun(
                score = 200_000 + i * 100,
                waveReached = 14,
                kills = 180,
                bossesDefeated = 2,
                difficulty = DifficultyMode.OVERDRIVE,
                skin = SiloSkin.DESERT_VANGUARD,
                map = BattleMap.SOLAR_CITADEL
            )
        }
        for (i in 1..5) {
            repository.recordCompletedRun(
                score = 20_000 + i * 100,
                waveReached = 5,
                kills = 70,
                bossesDefeated = 1,
                difficulty = DifficultyMode.STANDARD,
                skin = SiloSkin.DESERT_VANGUARD,
                map = BattleMap.EMERALD_WASTELAND
            )
        }

        assertEquals(50, repository.observeScores(null).first().size)
        assertEquals(50, repository.observeScores(DifficultyMode.OVERDRIVE).first().size)
        val standard = repository.observeScores(DifficultyMode.STANDARD).first()
        assertEquals(5, standard.size)
        assertTrue(standard.all { it.difficultyName == DifficultyMode.STANDARD.name })
        assertTrue(standard.all { it.mapName == BattleMap.EMERALD_WASTELAND.name })
    }
}

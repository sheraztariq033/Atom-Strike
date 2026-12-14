package com.example

import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.CareerProfileDao
import com.example.data.DefenseShip
import com.example.data.DifficultyMode
import com.example.data.GameRepository
import com.example.data.HangarUpgrade
import com.example.data.HighScoreDao
import com.example.data.HighScoreRecord
import com.example.data.PurchaseResult
import com.example.data.SiloSkin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertTrue(result.alloyEarned > 0)
        assertEquals(result.alloyEarned, profileDao.getProfileOnce()?.alloyBalance)
        assertEquals(1, highScoreDao.insertedRecords.size)
        val record = highScoreDao.insertedRecords.single()
        assertEquals(84_500, record.score)
        assertEquals(DifficultyMode.OVERDRIVE.name, record.difficultyName)
        assertEquals(BattleMap.OBSIDIAN_CALDERA.name, record.mapName)
    }

    @Test
    fun unlockShip_validatesAlloyAndPreventsDuplicateUnlock() = runTest {
        val highScoreDao = FakeHighScoreDao()
        val profileDao = FakeCareerProfileDao()
        profileDao.upsertProfile(CareerProfile(alloyBalance = 1400))
        val repository = GameRepository(highScoreDao, profileDao)

        // Cannot unlock Aegis Cruiser (2,500 Alloy) with 1,400 Alloy
        assertEquals(PurchaseResult.InsufficientAlloy, repository.unlockShip(DefenseShip.AEGIS_CRUISER))
        assertEquals(1400, profileDao.getProfileOnce()?.alloyBalance)

        // Cannot select locked ship
        repository.selectShip(DefenseShip.VALKYRIE_GUNSHIP)
        assertEquals(DefenseShip.VANGUARD_SILO, profileDao.getProfileOnce()?.selectedShip())

        // Unlock Valkyrie Gunship (1,200 Alloy)
        val unlockResult = repository.unlockShip(DefenseShip.VALKYRIE_GUNSHIP)
        assertTrue(unlockResult is PurchaseResult.Success)
        assertEquals(200, profileDao.getProfileOnce()?.alloyBalance)
        assertTrue(DefenseShip.VALKYRIE_GUNSHIP in profileDao.getProfileOnce()!!.unlockedShips())

        // Duplicate unlock rejected without deducting Alloy
        assertEquals(PurchaseResult.AlreadyUnlocked, repository.unlockShip(DefenseShip.VALKYRIE_GUNSHIP))
        assertEquals(200, profileDao.getProfileOnce()?.alloyBalance)

        // Selecting unlocked ship succeeds
        repository.selectShip(DefenseShip.VALKYRIE_GUNSHIP)
        assertEquals(DefenseShip.VALKYRIE_GUNSHIP, profileDao.getProfileOnce()?.selectedShip())
    }

    @Test
    fun purchaseHangarUpgrade_deductsAlloyAndCapsAtMaxRank() = runTest {
        val highScoreDao = FakeHighScoreDao()
        val profileDao = FakeCareerProfileDao()
        profileDao.upsertProfile(CareerProfile(alloyBalance = 200))
        val repository = GameRepository(highScoreDao, profileDao)

        // Rank 0 -> 1 costs 150 Alloy
        val firstBuy = repository.purchaseHangarUpgrade(HangarUpgrade.AEGIS_CAPACITOR)
        assertTrue(firstBuy is PurchaseResult.Success)
        assertEquals(1, profileDao.getProfileOnce()?.shieldUpgradeRank)
        assertEquals(50, profileDao.getProfileOnce()?.alloyBalance)

        // Rank 1 -> 2 costs 270 Alloy, fails with 50 Alloy (never goes negative)
        assertEquals(PurchaseResult.InsufficientAlloy, repository.purchaseHangarUpgrade(HangarUpgrade.AEGIS_CAPACITOR))
        assertEquals(1, profileDao.getProfileOnce()?.shieldUpgradeRank)
        assertEquals(50, profileDao.getProfileOnce()?.alloyBalance)

        // Max rank (5) rejects further purchases
        profileDao.upsertProfile(CareerProfile(alloyBalance = 5000, shieldUpgradeRank = 5))
        assertEquals(PurchaseResult.MaxRankReached, repository.purchaseHangarUpgrade(HangarUpgrade.AEGIS_CAPACITOR))
        assertEquals(5, profileDao.getProfileOnce()?.shieldUpgradeRank)
        assertEquals(5000, profileDao.getProfileOnce()?.alloyBalance)
        assertFalse(HangarUpgrade.AEGIS_CAPACITOR.costForNextRank(5) != null)
    }
}

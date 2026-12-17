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
import kotlinx.coroutines.flow.first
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
                list
                    .sortedWith(compareByDescending<HighScoreRecord> { it.score }.thenByDescending { it.waveReached })
                    .take(50)
            }

        override fun observeScoresByDifficulty(difficulty: String): Flow<List<HighScoreRecord>> =
            scores.map { list ->
                list
                    .filter { it.difficultyName == difficulty }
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

        override suspend fun updateSfxVolume(volume: Float) {
            profile.value = (profile.value ?: CareerProfile()).copy(sfxVolume = volume)
        }

        override suspend fun updateReducedFlashAndShake(enabled: Boolean) {
            profile.value = (profile.value ?: CareerProfile()).copy(reducedFlashAndShake = enabled)
        }

        override suspend fun updateReducedMotionEnabled(enabled: Boolean) {
            profile.value = (profile.value ?: CareerProfile()).copy(reducedMotionEnabled = enabled)
        }

        override suspend fun updateTutorialCompleted(completed: Boolean) {
            profile.value = (profile.value ?: CareerProfile()).copy(tutorialCompleted = completed)
        }

        override suspend fun updateJoystickControlEnabled(enabled: Boolean) {
            profile.value = (profile.value ?: CareerProfile()).copy(joystickControlEnabled = enabled)
        }

        override suspend fun updateFastForwardEnabled(enabled: Boolean) {
            profile.value = (profile.value ?: CareerProfile()).copy(fastForwardEnabled = enabled)
        }

        fun seedProfile(profile: CareerProfile) {
            this.profile.value = profile
        }

        override suspend fun updateSelectedShip(shipName: String) {
            profile.value = (profile.value ?: CareerProfile()).copy(selectedShipName = shipName)
        }

        override suspend fun updateStoryProgress(
            highestUnlocked: Int,
            completedCsv: String,
            rewardAlloy: Int,
        ) {
            val current = profile.value ?: CareerProfile()
            profile.value =
                current.copy(
                    highestStoryChapterUnlocked = highestUnlocked,
                    completedStoryChaptersCsv = completedCsv,
                    alloyBalance = current.alloyBalance + rewardAlloy,
                )
        }

        override suspend fun updateShipUnlock(
            alloyBalance: Int,
            unlockedShipNames: String,
        ) {
            profile.value =
                (profile.value ?: CareerProfile()).copy(
                    alloyBalance = alloyBalance,
                    unlockedShipNames = unlockedShipNames,
                )
        }

        override suspend fun updateHangarUpgrades(
            alloyBalance: Int,
            hullUpgradeRank: Int,
            shieldUpgradeRank: Int,
            fireRateUpgradeRank: Int,
            turretUpgradeRank: Int,
            warheadUpgradeRank: Int,
            reactorUpgradeRank: Int,
        ) {
            profile.value =
                (profile.value ?: CareerProfile()).copy(
                    alloyBalance = alloyBalance,
                    hullUpgradeRank = hullUpgradeRank,
                    shieldUpgradeRank = shieldUpgradeRank,
                    fireRateUpgradeRank = fireRateUpgradeRank,
                    turretUpgradeRank = turretUpgradeRank,
                    warheadUpgradeRank = warheadUpgradeRank,
                    reactorUpgradeRank = reactorUpgradeRank,
                )
        }

        override suspend fun recordRunAggregates(
            score: Int,
            waveReached: Int,
            kills: Int,
            bossesDefeated: Int,
            alloyEarned: Int,
        ) {
            val current = profile.value ?: CareerProfile()
            profile.value =
                current.copy(
                    totalKills = current.totalKills + kills,
                    totalBossesDefeated = current.totalBossesDefeated + bossesDefeated,
                    highestWave = maxOf(current.highestWave, waveReached),
                    highestScore = maxOf(current.highestScore, score),
                    totalRuns = current.totalRuns + 1,
                    alloyBalance = current.alloyBalance + alloyEarned,
                )
        }

        override suspend fun resetCurrentStreak() {
            profile.value = (profile.value ?: CareerProfile()).copy(currentStreak = 0)
        }

        override suspend fun addAlloy(alloyDelta: Int) {
            val current = profile.value ?: CareerProfile()
            profile.value = current.copy(alloyBalance = current.alloyBalance + alloyDelta)
        }

        override suspend fun applyStreakRewardClaim(
            alloyDelta: Int,
            currentStreak: Int,
            bestStreak: Int,
            epochDay: Long,
            unlockedBadges: String,
        ) {
            val current = profile.value ?: CareerProfile()
            profile.value =
                current.copy(
                    alloyBalance = current.alloyBalance + alloyDelta,
                    currentStreak = currentStreak,
                    bestStreak = bestStreak,
                    lastStreakEpochDay = epochDay,
                    lastStreakRewardClaimedEpochDay = epochDay,
                    unlockedBadges = unlockedBadges,
                )
        }

        override suspend fun applyContractRewardClaim(
            alloyDelta: Int,
            unlockedBadges: String,
        ) {
            val current = profile.value ?: CareerProfile()
            profile.value =
                current.copy(
                    alloyBalance = current.alloyBalance + alloyDelta,
                    completedContractsTotal = current.completedContractsTotal + 1,
                    unlockedBadges = unlockedBadges,
                )
        }

        override suspend fun applyDailyOpsRunUpdates(
            alloyDelta: Int,
            currentStreak: Int,
            bestStreak: Int,
            lastStreakEpochDay: Long,
            completedDailyOpsDelta: Int,
            unlockedBadges: String,
        ) {
            val current = profile.value ?: CareerProfile()
            profile.value =
                current.copy(
                    alloyBalance = current.alloyBalance + alloyDelta,
                    currentStreak = currentStreak,
                    bestStreak = bestStreak,
                    lastStreakEpochDay = lastStreakEpochDay,
                    completedDailyOpsTotal = current.completedDailyOpsTotal + completedDailyOpsDelta,
                    unlockedBadges = unlockedBadges,
                )
        }
    }

    @Test
    fun selectMap_persistsSelectedMapNameOnCareerProfile() =
        runTest {
            val highScoreDao = FakeHighScoreDao()
            val profileDao = FakeCareerProfileDao()
            val repository = GameRepository(highScoreDao, profileDao)

            repository.selectDifficulty(DifficultyMode.HARDCORE)
            repository.selectMap(BattleMap.LONDON)

            val saved = profileDao.getProfileOnce()
            assertEquals(BattleMap.LONDON.name, saved?.selectedMapName)
            assertEquals(DifficultyMode.HARDCORE.name, saved?.selectedDifficultyName)
        }

    @Test
    fun ensureProfileInitialized_migratesLegacyCityNameWithoutResettingCareer() =
        runTest {
            val highScoreDao = FakeHighScoreDao()
            val profileDao = FakeCareerProfileDao()
            profileDao.insertProfileIfMissing(
                CareerProfile(
                    totalKills = 420,
                    totalBossesDefeated = 5,
                    highestWave = 14,
                    highestScore = 128_000,
                    totalRuns = 11,
                    selectedMapName = "IRON_METROPOLIS",
                ),
            )
            val repository = GameRepository(highScoreDao, profileDao)

            val loaded = repository.ensureProfileInitialized()

            assertEquals(BattleMap.LONDON.name, loaded.selectedMapName)
            assertEquals(420, loaded.totalKills)
            assertEquals(128_000, loaded.highestScore)
            assertEquals(11, loaded.totalRuns)
        }

    @Test
    fun recordCompletedRun_persistsMapNameOnHighScoreRecord() =
        runTest {
            val highScoreDao = FakeHighScoreDao()
            val profileDao = FakeCareerProfileDao()
            val repository = GameRepository(highScoreDao, profileDao)

            val result =
                repository.recordCompletedRun(
                    score = 84_500,
                    waveReached = 9,
                    kills = 132,
                    bossesDefeated = 1,
                    difficulty = DifficultyMode.OVERDRIVE,
                    skin = SiloSkin.DESERT_VANGUARD,
                    map = BattleMap.OBSIDIAN_CALDERA,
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
    fun unlockShip_validatesAlloyAndPreventsDuplicateUnlock() =
        runTest {
            val highScoreDao = FakeHighScoreDao()
            val profileDao = FakeCareerProfileDao()
            profileDao.seedProfile(CareerProfile(alloyBalance = 1400))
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
    fun purchaseHangarUpgrade_deductsAlloyAndCapsAtMaxRank() =
        runTest {
            val highScoreDao = FakeHighScoreDao()
            val profileDao = FakeCareerProfileDao()
            profileDao.seedProfile(CareerProfile(alloyBalance = 200))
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
            profileDao.seedProfile(CareerProfile(alloyBalance = 5000, shieldUpgradeRank = 5))
            assertEquals(PurchaseResult.MaxRankReached, repository.purchaseHangarUpgrade(HangarUpgrade.AEGIS_CAPACITOR))
            assertEquals(5, profileDao.getProfileOnce()?.shieldUpgradeRank)
            assertEquals(5000, profileDao.getProfileOnce()?.alloyBalance)
            assertFalse(HangarUpgrade.AEGIS_CAPACITOR.costForNextRank(5) != null)
        }

    @Test
    fun observeScores_queriesPerDifficultyUpTo50Records() =
        runTest {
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
                    map = BattleMap.NEW_YORK,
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
                    map = BattleMap.EMERALD_WASTELAND,
                )
            }

            assertEquals(50, repository.observeScores(null).first().size)
            assertEquals(50, repository.observeScores(DifficultyMode.OVERDRIVE).first().size)
            val standard = repository.observeScores(DifficultyMode.STANDARD).first()
            assertEquals(5, standard.size)
            assertTrue(standard.all { it.difficultyName == DifficultyMode.STANDARD.name })
            assertTrue(standard.all { it.mapName == BattleMap.EMERALD_WASTELAND.name })
        }

    @Test
    fun recordCompletedRun_incrementsUnifiedDailyOpsStreakOncePerUtcDayAndAwardsAlloy() =
        runTest {
            val highScoreDao = FakeHighScoreDao()
            val profileDao = FakeCareerProfileDao()
            var currentDay = 20_000L
            val repository = GameRepository(highScoreDao, profileDao) { currentDay }

            // First run of day 20000: advances unified Daily Ops streak to 1
            val run1 =
                repository.recordCompletedRun(
                    score = 20_000,
                    waveReached = 4,
                    kills = 35,
                    bossesDefeated = 0,
                    difficulty = DifficultyMode.STANDARD,
                    skin = SiloSkin.DESERT_VANGUARD,
                )
            val afterRun1 = profileDao.getProfileOnce()!!
            assertEquals(1, afterRun1.currentStreak)
            assertEquals(20_000L, afterRun1.lastStreakEpochDay)
            assertEquals(run1.alloyEarned, afterRun1.alloyBalance)

            // Second run same UTC day: streak remains 1
            repository.recordCompletedRun(
                score = 35_000,
                waveReached = 6,
                kills = 55,
                bossesDefeated = 1,
                difficulty = DifficultyMode.STANDARD,
                skin = SiloSkin.DESERT_VANGUARD,
            )
            val afterRun2 = profileDao.getProfileOnce()!!
            assertEquals(1, afterRun2.currentStreak)

            // Claim Day 1 streak reward -> adds directly to alloyBalance
            val alloyBeforeClaim = afterRun2.alloyBalance
            val day1Claim = repository.claimDailyStreakReward()
            assertTrue(day1Claim != null && day1Claim.creditsAwarded == 50)
            assertEquals(alloyBeforeClaim + 50, profileDao.getProfileOnce()!!.alloyBalance)
            assertEquals(0, profileDao.getProfileOnce()!!.commandCredits)

            // Next UTC day (20001): increments unified streak to 2
            currentDay = 20_001L
            repository.recordCompletedRun(
                score = 18_000,
                waveReached = 5,
                kills = 40,
                bossesDefeated = 0,
                difficulty = DifficultyMode.STANDARD,
                skin = SiloSkin.DESERT_VANGUARD,
            )
            val afterNextDay = profileDao.getProfileOnce()!!
            assertEquals(2, afterNextDay.currentStreak)
            assertEquals(20_001L, afterNextDay.lastStreakEpochDay)

            // Skip 2 days (20004): streak resets to 1
            currentDay = 20_004L
            repository.recordCompletedRun(
                score = 10_000,
                waveReached = 3,
                kills = 20,
                bossesDefeated = 0,
                difficulty = DifficultyMode.STANDARD,
                skin = SiloSkin.DESERT_VANGUARD,
            )
            val afterGap = profileDao.getProfileOnce()!!
            assertEquals(1, afterGap.currentStreak)
            assertEquals(20_004L, afterGap.lastStreakEpochDay)
        }

    @Test
    fun setJoystickControlEnabled_persistsToggleState() =
        runTest {
            val highScoreDao = FakeHighScoreDao()
            val profileDao = FakeCareerProfileDao()
            val repository = GameRepository(highScoreDao, profileDao)

            assertFalse(profileDao.getProfileOnce()?.joystickControlEnabled ?: false)
            repository.setJoystickControlEnabled(true)
            assertTrue(profileDao.getProfileOnce()!!.joystickControlEnabled)
            repository.setJoystickControlEnabled(false)
            assertFalse(profileDao.getProfileOnce()!!.joystickControlEnabled)
        }

    @Test
    fun grantPurchasedAlloy_incrementsAlloyBalance() =
        runTest {
            val highScoreDao = FakeHighScoreDao()
            val profileDao = FakeCareerProfileDao()
            val repository = GameRepository(highScoreDao, profileDao)

            val updated = repository.grantPurchasedAlloy(500)
            assertEquals(500, updated.alloyBalance)
            assertEquals(500, profileDao.getProfileOnce()!!.alloyBalance)

            val ignored = repository.grantPurchasedAlloy(0)
            assertEquals(500, ignored.alloyBalance)
        }
}

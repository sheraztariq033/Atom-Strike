package com.example.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

data class RunSaveResult(
    val isNewHighScore: Boolean,
    val newlyUnlockedSkins: List<SiloSkin>,
    val newlyCompletedContracts: List<DailyContractRecord> = emptyList(),
    val streakAdvancedToDay: Int? = null,
    val dailyOpCompleted: Boolean = false,
    val dailyOpBonusCredits: Int = 0,
    val newlyUnlockedBadges: List<MilestoneBadge> = emptyList()
)

data class DailySyncSnapshot(
    val epochDay: Long,
    val profile: CareerProfile,
    val contracts: List<DailyContractRecord>,
    val operation: DailyOperationRecord
)

@OptIn(ExperimentalCoroutinesApi::class)
class GameRepository(
    private val highScoreDao: HighScoreDao,
    private val careerProfileDao: CareerProfileDao,
    private val dailyOpsDao: DailyOpsDao = InMemoryDailyOpsDao(),
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val epochDayProvider: (() -> Long)? = null
) {
    constructor(
        highScoreDao: HighScoreDao,
        careerProfileDao: CareerProfileDao,
        epochDayProvider: () -> Long
    ) : this(
        highScoreDao = highScoreDao,
        careerProfileDao = careerProfileDao,
        dailyOpsDao = InMemoryDailyOpsDao(),
        clockMillis = { epochDayProvider() * 86_400_000L },
        epochDayProvider = epochDayProvider
    )

    private fun currentEpochDay(): Long =
        epochDayProvider?.invoke() ?: DailyOpsGenerator.currentUtcEpochDay(clockMillis())

    private val _activeEpochDay = MutableStateFlow(currentEpochDay())
    val activeEpochDay: StateFlow<Long> = _activeEpochDay.asStateFlow()

    val topScores: Flow<List<HighScoreRecord>> = highScoreDao.observeTopScores()

    val careerProfile: Flow<CareerProfile> = careerProfileDao.observeProfile()
        .map { it ?: CareerProfile() }

    val dailyContracts: Flow<List<DailyContractRecord>> = _activeEpochDay.flatMapLatest { day ->
        dailyOpsDao.observeContractsForDay(day)
    }

    val dailyOperation: Flow<DailyOperationRecord?> = _activeEpochDay.flatMapLatest { day ->
        dailyOpsDao.observeOperationForDay(day)
    }

    suspend fun ensureProfileInitialized(): CareerProfile {
        val existing = careerProfileDao.getProfileOnce()
        if (existing != null) return existing
        val initial = CareerProfile()
        careerProfileDao.upsertProfile(initial)
        return initial
    }

    suspend fun ensureDailyStateSynced(nowMillis: Long = clockMillis()): DailySyncSnapshot {
        val today = DailyOpsGenerator.currentUtcEpochDay(nowMillis)
        var profile = ensureProfileInitialized()

        // Reset streak if player missed more than one UTC calendar day
        if (profile.lastStreakEpochDay != -1L && today - profile.lastStreakEpochDay > 1L && profile.currentStreak != 0) {
            profile = profile.copy(currentStreak = 0)
            careerProfileDao.upsertProfile(profile)
        }

        // Ensure today's 3 deterministic contracts exist
        var contracts = dailyOpsDao.getContractsForDay(today)
        if (contracts.size < 3) {
            val generated = DailyOpsGenerator.generateContracts(today)
            val existingById = contracts.associateBy { it.id }
            val merged = generated.map { existingById[it.id] ?: it }
            dailyOpsDao.upsertContracts(merged)
            dailyOpsDao.pruneOldContracts(today - 7L)
            contracts = merged
        }

        // Ensure today's deterministic Daily Operation exists
        var operation = dailyOpsDao.getOperationForDay(today)
        if (operation == null) {
            operation = DailyOpsGenerator.generateOperation(today)
            dailyOpsDao.upsertOperation(operation)
        }

        if (_activeEpochDay.value != today) {
            _activeEpochDay.value = today
        }

        return DailySyncSnapshot(
            epochDay = today,
            profile = profile,
            contracts = contracts,
            operation = operation
        )
    }

    suspend fun claimDailyStreakReward(nowMillis: Long = clockMillis()): StreakClaimResult? {
        val sync = ensureDailyStateSynced(nowMillis)
        val today = sync.epochDay
        val current = sync.profile

        if (current.lastStreakRewardClaimedEpochDay == today) {
            return null
        }

        val (nextStreak, nextBestStreak) = advanceStreakForDay(current, today)
        val dayInCycle = ((nextStreak - 1) % 7) + 1
        val rewardCredits = DailyOpsGenerator.streakRewardCredits(dayInCycle)

        val existingBadges = MilestoneBadge.parseSet(current.unlockedBadges)
        val newlyUnlockedBadge = if (dayInCycle == 7 && MilestoneBadge.STREAK_7_SILO !in existingBadges) {
            MilestoneBadge.STREAK_7_SILO
        } else {
            null
        }
        val updatedBadges = if (newlyUnlockedBadge != null) {
            MilestoneBadge.serializeSet(existingBadges + newlyUnlockedBadge)
        } else {
            current.unlockedBadges
        }

        val updated = current.copy(
            commandCredits = current.commandCredits + rewardCredits,
            currentStreak = nextStreak,
            bestStreak = nextBestStreak,
            lastStreakEpochDay = today,
            lastStreakRewardClaimedEpochDay = today,
            unlockedBadges = updatedBadges
        )
        careerProfileDao.upsertProfile(updated)

        return StreakClaimResult(
            dayNumber = dayInCycle,
            creditsAwarded = rewardCredits,
            newStreak = nextStreak,
            unlockedBadge = newlyUnlockedBadge
        )
    }

    suspend fun claimContractReward(
        contractId: String,
        nowMillis: Long = clockMillis()
    ): ContractClaimResult? {
        val sync = ensureDailyStateSynced(nowMillis)
        val contract = dailyOpsDao.getContractById(contractId) ?: return null
        if (!contract.isClaimable) return null

        dailyOpsDao.upsertContract(contract.copy(isClaimed = true))

        val current = sync.profile
        val nextClaimedTotal = current.completedContractsTotal + 1
        val existingBadges = MilestoneBadge.parseSet(current.unlockedBadges)
        val newlyUnlockedBadge = if (nextClaimedTotal >= 3 && MilestoneBadge.CONTRACT_HUNTER !in existingBadges) {
            MilestoneBadge.CONTRACT_HUNTER
        } else {
            null
        }
        val updatedBadges = if (newlyUnlockedBadge != null) {
            MilestoneBadge.serializeSet(existingBadges + newlyUnlockedBadge)
        } else {
            current.unlockedBadges
        }

        careerProfileDao.upsertProfile(
            current.copy(
                commandCredits = current.commandCredits + contract.rewardCredits,
                completedContractsTotal = nextClaimedTotal,
                unlockedBadges = updatedBadges
            )
        )

        return ContractClaimResult(
            contractId = contract.id,
            creditsAwarded = contract.rewardCredits,
            unlockedBadge = newlyUnlockedBadge
        )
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
        val today = currentEpochDay()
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
        map: BattleMap = BattleMap.NEO_TOKYO,
        dailyOperationEpochDay: Long? = null
    ): RunSaveResult {
        val sync = ensureDailyStateSynced()
        val today = sync.epochDay
        val before = sync.profile
        val previouslyUnlocked = SiloSkin.entries.filter {
            it.isUnlocked(before.highestWave, before.totalBossesDefeated, before.totalKills)
        }.toSet()

        // Advance login streak once per UTC day on first completed run
        val streakWasAlreadyActiveToday = before.lastStreakEpochDay == today
        val (nextStreak, nextBestStreak) = advanceStreakForDay(before, today)
        val streakAdvancedToDay = if (!streakWasAlreadyActiveToday) {
            ((nextStreak - 1) % 7) + 1
        } else {
            null
        }

        // Evaluate daily contracts
        val newlyCompletedContracts = mutableListOf<DailyContractRecord>()
        val updatedContracts = sync.contracts.map { contract ->
            val nextProgress = evaluateContractProgress(
                contract = contract,
                kills = kills,
                waveReached = waveReached,
                bossesDefeated = bossesDefeated,
                map = map
            )
            if (nextProgress != contract.progress) {
                val updatedContract = contract.copy(progress = nextProgress)
                if (!contract.isCompleted && updatedContract.isCompleted) {
                    newlyCompletedContracts.add(updatedContract)
                }
                updatedContract
            } else {
                contract
            }
        }
        if (updatedContracts != sync.contracts) {
            dailyOpsDao.upsertContracts(updatedContracts)
        }

        // Evaluate Seeded Daily Operation completion
        var dailyOpCompletedNow = false
        var dailyOpBonusCredits = 0
        var nextCompletedDailyOpsTotal = before.completedDailyOpsTotal
        val newlyUnlockedBadges = mutableListOf<MilestoneBadge>()
        var badgeSet = MilestoneBadge.parseSet(before.unlockedBadges)

        if (dailyOperationEpochDay != null) {
            val opRecord = dailyOpsDao.getOperationForDay(dailyOperationEpochDay)
                ?: DailyOpsGenerator.generateOperation(dailyOperationEpochDay)
            val firstCompletion = !opRecord.isCompleted && (score > 0 || waveReached >= 1)
            val updatedOp = opRecord.copy(
                attempts = opRecord.attempts + 1,
                bestScore = maxOf(opRecord.bestScore, score),
                bestWave = maxOf(opRecord.bestWave, waveReached),
                isCompleted = opRecord.isCompleted || firstCompletion,
                completionRewardClaimed = opRecord.completionRewardClaimed || firstCompletion
            )
            dailyOpsDao.upsertOperation(updatedOp)
            if (firstCompletion) {
                dailyOpCompletedNow = true
                dailyOpBonusCredits = opRecord.rewardCredits
                nextCompletedDailyOpsTotal += 1
                if (MilestoneBadge.DAILY_OP_VICTOR !in badgeSet) {
                    badgeSet = badgeSet + MilestoneBadge.DAILY_OP_VICTOR
                    newlyUnlockedBadges.add(MilestoneBadge.DAILY_OP_VICTOR)
                }
            }
        }

        // Evaluate inline Daily Bounty & login streak counter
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
        val nextBountyProgress = todayBounty.advanceProgress(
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
            dailyBountyProgress = nextBountyProgress,
            dailyBountyClaimed = alreadyClaimed,
            loginStreakDays = nextStreakDays,
            commandCredits = before.commandCredits + dailyOpBonusCredits,
            currentStreak = nextStreak,
            bestStreak = nextBestStreak,
            lastStreakEpochDay = today,
            completedDailyOpsTotal = nextCompletedDailyOpsTotal,
            unlockedBadges = MilestoneBadge.serializeSet(badgeSet)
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
            newlyUnlockedSkins = nowUnlocked,
            newlyCompletedContracts = newlyCompletedContracts,
            streakAdvancedToDay = streakAdvancedToDay,
            dailyOpCompleted = dailyOpCompletedNow,
            dailyOpBonusCredits = dailyOpBonusCredits,
            newlyUnlockedBadges = newlyUnlockedBadges
        )
    }

    private fun advanceStreakForDay(profile: CareerProfile, today: Long): Pair<Int, Int> {
        val nextStreak = when {
            profile.lastStreakEpochDay == today -> profile.currentStreak.coerceAtLeast(1)
            profile.lastStreakEpochDay == today - 1L -> profile.currentStreak + 1
            else -> 1
        }
        return nextStreak to maxOf(profile.bestStreak, nextStreak)
    }

    private fun evaluateContractProgress(
        contract: DailyContractRecord,
        kills: Int,
        waveReached: Int,
        bossesDefeated: Int,
        map: BattleMap
    ): Int {
        val metric = ContractMetricType.entries.firstOrNull { it.name == contract.metricType }
            ?: return contract.progress
        val updated = when (metric) {
            ContractMetricType.KILLS -> contract.progress + kills
            ContractMetricType.WAVE_REACHED -> maxOf(contract.progress, waveReached)
            ContractMetricType.BOSSES_DEFEATED -> contract.progress + bossesDefeated
            ContractMetricType.MAP_WAVE_REACHED -> {
                if (contract.targetMapName == map.name) maxOf(contract.progress, waveReached)
                else contract.progress
            }
            ContractMetricType.MAP_KILLS -> {
                if (contract.targetMapName == map.name) contract.progress + kills
                else contract.progress
            }
        }
        return updated.coerceAtMost(contract.targetValue)
    }
}

private class InMemoryDailyOpsDao : DailyOpsDao {
    private val contracts = MutableStateFlow<Map<String, DailyContractRecord>>(emptyMap())
    private val operations = MutableStateFlow<Map<Long, DailyOperationRecord>>(emptyMap())

    override fun observeContractsForDay(epochDay: Long): Flow<List<DailyContractRecord>> =
        contracts.map { map ->
            map.values.filter { it.epochDay == epochDay }.sortedBy { it.slotIndex }
        }

    override suspend fun getContractsForDay(epochDay: Long): List<DailyContractRecord> =
        contracts.value.values.filter { it.epochDay == epochDay }.sortedBy { it.slotIndex }

    override suspend fun getContractById(id: String): DailyContractRecord? =
        contracts.value[id]

    override suspend fun upsertContracts(contracts: List<DailyContractRecord>) {
        val next = this.contracts.value.toMutableMap()
        contracts.forEach { next[it.id] = it }
        this.contracts.value = next
    }

    override suspend fun upsertContract(contract: DailyContractRecord) {
        val next = this.contracts.value.toMutableMap()
        next[contract.id] = contract
        this.contracts.value = next
    }

    override suspend fun pruneOldContracts(minEpochDay: Long) {
        this.contracts.value = this.contracts.value.filterValues { it.epochDay >= minEpochDay }
    }

    override fun observeOperationForDay(epochDay: Long): Flow<DailyOperationRecord?> =
        operations.map { it[epochDay] }

    override suspend fun getOperationForDay(epochDay: Long): DailyOperationRecord? =
        operations.value[epochDay]

    override suspend fun upsertOperation(operation: DailyOperationRecord) {
        val next = this.operations.value.toMutableMap()
        next[operation.epochDay] = operation
        this.operations.value = next
    }
}

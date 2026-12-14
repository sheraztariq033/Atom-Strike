package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface HighScoreDao {
    @Query("SELECT * FROM high_scores ORDER BY score DESC, waveReached DESC LIMIT 50")
    fun observeTopScores(): Flow<List<HighScoreRecord>>

    @Query("SELECT * FROM high_scores WHERE difficultyName = :difficulty ORDER BY score DESC, waveReached DESC LIMIT 30")
    fun observeScoresByDifficulty(difficulty: String): Flow<List<HighScoreRecord>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScore(record: HighScoreRecord): Long

    @Query("DELETE FROM high_scores")
    suspend fun clearAll()
}

@Dao
interface CareerProfileDao {
    @Query("SELECT * FROM career_profile WHERE id = 1")
    fun observeProfile(): Flow<CareerProfile?>

    @Query("SELECT * FROM career_profile WHERE id = 1")
    suspend fun getProfileOnce(): CareerProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: CareerProfile)
}

@Dao
interface DailyOpsDao {
    @Query("SELECT * FROM daily_contracts WHERE epochDay = :epochDay ORDER BY slotIndex ASC")
    fun observeContractsForDay(epochDay: Long): Flow<List<DailyContractRecord>>

    @Query("SELECT * FROM daily_contracts WHERE epochDay = :epochDay ORDER BY slotIndex ASC")
    suspend fun getContractsForDay(epochDay: Long): List<DailyContractRecord>

    @Query("SELECT * FROM daily_contracts WHERE id = :id LIMIT 1")
    suspend fun getContractById(id: String): DailyContractRecord?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContracts(contracts: List<DailyContractRecord>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContract(contract: DailyContractRecord)

    @Query("DELETE FROM daily_contracts WHERE epochDay < :minEpochDay")
    suspend fun pruneOldContracts(minEpochDay: Long)

    @Query("SELECT * FROM daily_operations WHERE epochDay = :epochDay LIMIT 1")
    fun observeOperationForDay(epochDay: Long): Flow<DailyOperationRecord?>

    @Query("SELECT * FROM daily_operations WHERE epochDay = :epochDay LIMIT 1")
    suspend fun getOperationForDay(epochDay: Long): DailyOperationRecord?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOperation(operation: DailyOperationRecord)
}

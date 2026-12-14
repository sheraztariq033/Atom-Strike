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
interface PurchaseLedgerDao {
    @Query("SELECT * FROM purchase_ledger ORDER BY timestampMs DESC")
    fun observeLedger(): Flow<List<PurchaseLedgerRecord>>

    @Query("SELECT * FROM purchase_ledger WHERE purchaseToken = :purchaseToken LIMIT 1")
    suspend fun getByToken(purchaseToken: String): PurchaseLedgerRecord?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(record: PurchaseLedgerRecord): Long
}

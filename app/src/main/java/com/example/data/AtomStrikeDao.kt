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
interface RunCheckpointDao {
    @Query("SELECT * FROM saved_run_checkpoint WHERE id = 1")
    fun observeCheckpoint(): Flow<SavedRunCheckpoint?>

    @Query("SELECT * FROM saved_run_checkpoint WHERE id = 1")
    suspend fun getCheckpointOnce(): SavedRunCheckpoint?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCheckpoint(checkpoint: SavedRunCheckpoint)

    @Query("DELETE FROM saved_run_checkpoint")
    suspend fun clearCheckpoint()
}

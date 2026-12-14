package com.example.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GameRepositoryTest {

    private lateinit var database: AtomStrikeDatabase
    private lateinit var repository: GameRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AtomStrikeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = GameRepository(database.highScoreDao(), database.careerProfileDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `setSfxVolume persists clamped volume values`() = runTest {
        repository.setSfxVolume(0.65f)
        assertEquals(0.65f, repository.ensureProfileInitialized().sfxVolume, 0.0001f)

        repository.setSfxVolume(1.8f)
        assertEquals(1.0f, repository.ensureProfileInitialized().sfxVolume, 0.0001f)

        repository.setSfxVolume(-0.3f)
        assertEquals(0f, repository.ensureProfileInitialized().sfxVolume, 0.0001f)

        repository.setSfxVolume(Float.NaN)
        assertEquals(0f, repository.ensureProfileInitialized().sfxVolume, 0.0001f)
    }

    @Test
    fun `setReducedFlashAndShake persists toggle without clobbering other fields`() = runTest {
        repository.setSfxVolume(0.4f)
        repository.setHapticsEnabled(false)

        repository.setReducedFlashAndShake(true)
        val enabledProfile = repository.ensureProfileInitialized()
        assertTrue(enabledProfile.reducedFlashAndShake)
        assertEquals(0.4f, enabledProfile.sfxVolume, 0.0001f)
        assertFalse(enabledProfile.hapticsEnabled)

        repository.setReducedFlashAndShake(false)
        assertFalse(repository.ensureProfileInitialized().reducedFlashAndShake)
    }
}

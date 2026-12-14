package com.example.audio

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProceduralSoundEngineTest {

    private lateinit var engine: ProceduralSoundEngine

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        engine = ProceduralSoundEngine(context)
    }

    @After
    fun tearDown() {
        engine.release()
    }

    @Test
    fun `computeEffectiveVolume scales effect volume by master sfxVolume`() {
        engine.sfxVolume = 0.5f
        assertEquals(0.4f, engine.computeEffectiveVolume(0.8f), 0.0001f)
    }

    @Test
    fun `computeEffectiveVolume returns zero when sfxVolume is zero`() {
        engine.sfxVolume = 0f
        assertEquals(0f, engine.computeEffectiveVolume(1.0f), 0.0001f)
    }

    @Test
    fun `computeEffectiveVolume clamps out of range master and effect volumes`() {
        engine.sfxVolume = 2.5f
        assertEquals(1.0f, engine.computeEffectiveVolume(1.5f), 0.0001f)

        engine.sfxVolume = -0.4f
        assertEquals(0f, engine.computeEffectiveVolume(0.9f), 0.0001f)

        engine.sfxVolume = 0.75f
        assertEquals(0f, engine.computeEffectiveVolume(-0.2f), 0.0001f)
    }

    @Test
    fun `computeEffectiveVolume treats NaN inputs as zero`() {
        engine.sfxVolume = Float.NaN
        assertEquals(0f, engine.computeEffectiveVolume(0.8f), 0.0001f)

        engine.sfxVolume = 0.8f
        assertEquals(0f, engine.computeEffectiveVolume(Float.NaN), 0.0001f)
    }
}

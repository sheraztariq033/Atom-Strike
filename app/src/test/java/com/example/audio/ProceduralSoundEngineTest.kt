package com.example.audio

import android.content.Context
import android.content.ContextWrapper
import android.media.SoundPool
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProceduralSoundEngineTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        clearCacheDir()
    }

    private fun clearCacheDir() {
        context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    @Test
    fun `computeEffectiveVolume scales effect volume by master sfxVolume`() {
        val engine =
            ProceduralSoundEngine(
                context = context,
                ioDispatcher = UnconfinedTestDispatcher(),
            )
        try {
            engine.sfxVolume = 0.5f
            assertEquals(0.4f, engine.computeEffectiveVolume(0.8f), 0.0001f)
        } finally {
            engine.release()
        }
    }

    @Test
    fun `computeEffectiveVolume returns zero when sfxVolume is zero`() {
        val engine =
            ProceduralSoundEngine(
                context = context,
                ioDispatcher = UnconfinedTestDispatcher(),
            )
        try {
            engine.sfxVolume = 0f
            assertEquals(0f, engine.computeEffectiveVolume(1.0f), 0.0001f)
        } finally {
            engine.release()
        }
    }

    @Test
    fun `computeEffectiveVolume clamps out of range master and effect volumes`() {
        val engine =
            ProceduralSoundEngine(
                context = context,
                ioDispatcher = UnconfinedTestDispatcher(),
            )
        try {
            engine.sfxVolume = 2.5f
            assertEquals(1.0f, engine.computeEffectiveVolume(1.5f), 0.0001f)

            engine.sfxVolume = -0.4f
            assertEquals(0f, engine.computeEffectiveVolume(0.9f), 0.0001f)

            engine.sfxVolume = 0.75f
            assertEquals(0f, engine.computeEffectiveVolume(-0.2f), 0.0001f)
        } finally {
            engine.release()
        }
    }

    @Test
    fun `computeEffectiveVolume treats NaN inputs as zero`() {
        val engine =
            ProceduralSoundEngine(
                context = context,
                ioDispatcher = UnconfinedTestDispatcher(),
            )
        try {
            engine.sfxVolume = Float.NaN
            assertEquals(0f, engine.computeEffectiveVolume(0.8f), 0.0001f)

            engine.sfxVolume = 0.8f
            assertEquals(0f, engine.computeEffectiveVolume(Float.NaN), 0.0001f)
        } finally {
            engine.release()
        }
    }

    @Test
    fun `cold start generates versioned WAV files and loads UI_CLICK first`() =
        runBlocking {
            val engine =
                ProceduralSoundEngine(
                    context = context,
                    ioDispatcher = UnconfinedTestDispatcher(),
                )
            engine.initJob.join()

            try {
                assertEquals(SoundEffect.entries.size, engine.synthesizedCount)
                val expectedTotalBytes = SoundEffect.entries.sumOf { ProceduralSoundEngine.expectedWavByteSize(it) }
                assertEquals(224_288L, expectedTotalBytes)
                assertEquals(expectedTotalBytes, engine.bytesWritten)

                for (effect in SoundEffect.entries) {
                    val file = engine.cacheFileFor(effect)
                    assertTrue("Expected cache file for $effect to exist", file.isFile)
                    assertEquals(
                        "sfx_v${ProceduralSoundEngine.CACHE_VERSION}_${effect.name.lowercase()}.wav",
                        file.name,
                    )
                    val expectedSize = ProceduralSoundEngine.expectedWavByteSize(effect)
                    assertEquals("Unexpected WAV size for $effect", expectedSize, file.length())
                    assertValidWavHeader(file, expectedSize)
                }

                // No leftover temporary files should remain after atomic rename
                val tmpFiles = context.cacheDir.listFiles { f -> f.name.endsWith(".tmp") }.orEmpty()
                assertTrue("Expected no leftover .tmp files, found: ${tmpFiles.map { it.name }}", tmpFiles.isEmpty())

                // UI_CLICK must be loaded first so early menu taps can play immediately
                val uiClickId = engine.soundIds[SoundEffect.UI_CLICK]
                assertTrue("UI_CLICK should have a valid sound ID", uiClickId != null && uiClickId > 0)
                val otherIds =
                    SoundEffect.entries
                        .filter { it != SoundEffect.UI_CLICK }
                        .mapNotNull { engine.soundIds[it] }
                assertEquals(SoundEffect.entries.size - 1, otherIds.size)
                assertTrue(
                    "Expected UI_CLICK sound ID ($uiClickId) to be loaded before all other effects ($otherIds)",
                    otherIds.all { uiClickId!! < it },
                )
            } finally {
                engine.release()
            }
        }

    @Test
    fun `warm start reuses validated cached WAV files without synthesis or disk writes`() =
        runBlocking {
            val coldEngine =
                ProceduralSoundEngine(
                    context = context,
                    ioDispatcher = UnconfinedTestDispatcher(),
                )
            coldEngine.initJob.join()
            val originalSnapshots =
                SoundEffect.entries.associateWith { effect ->
                    val file = coldEngine.cacheFileFor(effect)
                    file.lastModified() to file.readBytes()
                }
            coldEngine.release()

            val warmEngine =
                ProceduralSoundEngine(
                    context = context,
                    ioDispatcher = UnconfinedTestDispatcher(),
                )
            warmEngine.initJob.join()

            try {
                assertEquals(0, warmEngine.synthesizedCount)
                assertEquals(0L, warmEngine.bytesWritten)
                assertEquals(SoundEffect.entries.size, warmEngine.soundIds.size)

                for (effect in SoundEffect.entries) {
                    val file = warmEngine.cacheFileFor(effect)
                    val (expectedMtime, expectedBytes) = originalSnapshots.getValue(effect)
                    assertEquals("Cached file mtime should be unchanged for $effect", expectedMtime, file.lastModified())
                    assertArrayEquals("Cached file bytes should be unchanged for $effect", expectedBytes, file.readBytes())
                }
            } finally {
                warmEngine.release()
            }
        }

    @Test
    fun `corrupted and missing cached files are recovered while valid files are reused`() =
        runBlocking {
            val coldEngine =
                ProceduralSoundEngine(
                    context = context,
                    ioDispatcher = UnconfinedTestDispatcher(),
                )
            coldEngine.initJob.join()
            val expectedUiClickBytes = coldEngine.cacheFileFor(SoundEffect.UI_CLICK).readBytes()
            val expectedExplosionBytes = coldEngine.cacheFileFor(SoundEffect.EXPLOSION).readBytes()
            val expectedLaserBytes = coldEngine.cacheFileFor(SoundEffect.LASER).readBytes()
            coldEngine.release()

            // Truncate UI_CLICK, bloat EXPLOSION, and delete LASER
            val uiClickFile = File(context.cacheDir, "sfx_v${ProceduralSoundEngine.CACHE_VERSION}_ui_click.wav")
            uiClickFile.writeBytes(ByteArray(20) { 0x55 })

            val explosionFile = File(context.cacheDir, "sfx_v${ProceduralSoundEngine.CACHE_VERSION}_explosion.wav")
            explosionFile.writeBytes(expectedExplosionBytes + ByteArray(64) { 0x7F })

            val laserFile = File(context.cacheDir, "sfx_v${ProceduralSoundEngine.CACHE_VERSION}_laser.wav")
            assertTrue(laserFile.delete())

            val recoveryEngine =
                ProceduralSoundEngine(
                    context = context,
                    ioDispatcher = UnconfinedTestDispatcher(),
                )
            recoveryEngine.initJob.join()

            try {
                assertEquals(3, recoveryEngine.synthesizedCount)
                val expectedRecoveredBytes =
                    ProceduralSoundEngine.expectedWavByteSize(SoundEffect.UI_CLICK) +
                        ProceduralSoundEngine.expectedWavByteSize(SoundEffect.EXPLOSION) +
                        ProceduralSoundEngine.expectedWavByteSize(SoundEffect.LASER)
                assertEquals(expectedRecoveredBytes, recoveryEngine.bytesWritten)

                assertArrayEquals(expectedUiClickBytes, uiClickFile.readBytes())
                assertArrayEquals(expectedExplosionBytes, explosionFile.readBytes())
                assertArrayEquals(expectedLaserBytes, laserFile.readBytes())

                val tmpFiles = context.cacheDir.listFiles { f -> f.name.endsWith(".tmp") }.orEmpty()
                assertTrue("Expected no leftover .tmp files after recovery", tmpFiles.isEmpty())
            } finally {
                recoveryEngine.release()
            }
        }

    @Test
    fun `per-sound readiness gates playback until load succeeds and skips failed loads`() =
        runBlocking {
            val engine =
                ProceduralSoundEngine(
                    context = context,
                    ioDispatcher = UnconfinedTestDispatcher(),
                )
            engine.initJob.join()

            try {
                val pool = requireNotNull(engine.soundPool)
                val shadowPool = shadowOf(pool)
                val uiClickPath = engine.cacheFileFor(SoundEffect.UI_CLICK).absolutePath
                val launchPath = engine.cacheFileFor(SoundEffect.LAUNCH).absolutePath

                // Before OnLoadCompleteListener fires, play() must not invoke SoundPool.play()
                engine.play(SoundEffect.UI_CLICK)
                engine.play(SoundEffect.LAUNCH)
                assertFalse("UI_CLICK should not play before load completes", shadowPool.wasPathPlayed(uiClickPath))
                assertFalse("LAUNCH should not play before load completes", shadowPool.wasPathPlayed(launchPath))

                // Simulate SoundPool completing decode of UI_CLICK only (status == 0)
                shadowPool.notifyPathLoaded(uiClickPath, true)
                engine.play(SoundEffect.UI_CLICK)
                engine.play(SoundEffect.LAUNCH)
                assertTrue("UI_CLICK should play immediately once loaded", shadowPool.wasPathPlayed(uiClickPath))
                assertFalse("LAUNCH should still not play before its own load completes", shadowPool.wasPathPlayed(launchPath))

                // Simulate SoundPool reporting non-zero failure status for LAUNCH
                shadowPool.notifyPathLoaded(launchPath, false)
                val launchId = requireNotNull(engine.soundIds[SoundEffect.LAUNCH])
                assertFalse("Failed sound ID must not be marked ready", engine.loadedSoundIds.contains(launchId))
                engine.play(SoundEffect.LAUNCH)
                assertFalse("Failed sound must be skipped without crashing", shadowPool.wasPathPlayed(launchPath))
            } finally {
                engine.release()
            }
        }

    @Test
    fun `release cancels coroutine scope clears state and prevents further loading or playback`() =
        runBlocking {
            // Case 1: release() called before queued init coroutine executes
            val pendingDispatcher = StandardTestDispatcher()
            val pendingEngine =
                ProceduralSoundEngine(
                    context = context,
                    ioDispatcher = pendingDispatcher,
                )

            pendingEngine.release()

            assertFalse("Coroutine scope should be cancelled on release", pendingEngine.scope.isActive)
            assertTrue("Init job should be cancelled on release", pendingEngine.initJob.isCancelled)
            assertNull("SoundPool should be cleared on release", pendingEngine.soundPool)
            assertTrue("soundIds should be empty on release", pendingEngine.soundIds.isEmpty())
            assertTrue("loadedSoundIds should be empty on release", pendingEngine.loadedSoundIds.isEmpty())

            pendingDispatcher.scheduler.advanceUntilIdle()
            assertEquals(0, pendingEngine.synthesizedCount)
            assertEquals(0L, pendingEngine.bytesWritten)

            // Case 2: release() called after full init clears maps and blocks subsequent play()
            val activeEngine =
                ProceduralSoundEngine(
                    context = context,
                    ioDispatcher = UnconfinedTestDispatcher(),
                )
            activeEngine.initJob.join()
            val pool = requireNotNull(activeEngine.soundPool)
            val shadowPool = shadowOf(pool)
            val uiClickPath = activeEngine.cacheFileFor(SoundEffect.UI_CLICK).absolutePath
            shadowPool.notifyPathLoaded(uiClickPath, true)
            assertTrue(activeEngine.loadedSoundIds.isNotEmpty())

            activeEngine.release()

            assertFalse(activeEngine.scope.isActive)
            assertNull(activeEngine.soundPool)
            assertTrue(activeEngine.soundIds.isEmpty())
            assertTrue(activeEngine.loadedSoundIds.isEmpty())

            activeEngine.play(SoundEffect.UI_CLICK)
            assertFalse("play() after release must be a no-op", shadowPool.wasPathPlayed(uiClickPath))
        }

    @Test
    fun `cold vs warm startup benchmark skips 950ms delay and eliminates warm-start writes`() =
        runBlocking {
            // Warm up JIT once so timing comparison reflects actual synthesis/IO cost
            val warmup = ProceduralSoundEngine(context)
            warmup.initJob.join()
            warmup.release()

            // Measure cold start using the public constructor (real Dispatchers.IO, no 950ms delay)
            clearCacheDir()
            val coldStartNanos = System.nanoTime()
            val coldEngine = ProceduralSoundEngine(context)
            coldEngine.initJob.join()
            val coldElapsedNanos = System.nanoTime() - coldStartNanos
            val coldSynthesized = coldEngine.synthesizedCount
            val coldBytesWritten = coldEngine.bytesWritten
            coldEngine.release()

            // Measure warm start using the public constructor with populated cache
            val warmStartNanos = System.nanoTime()
            val warmEngine = ProceduralSoundEngine(context)
            warmEngine.initJob.join()
            val warmElapsedNanos = System.nanoTime() - warmStartNanos
            val warmSynthesized = warmEngine.synthesizedCount
            val warmBytesWritten = warmEngine.bytesWritten
            warmEngine.release()

            val coldMs = coldElapsedNanos / 1_000_000.0
            val warmMs = warmElapsedNanos / 1_000_000.0
            println(
                "ProceduralSoundEngine benchmark: " +
                    "cold=%.2fms (synthesized=%d, bytes=%d), warm=%.2fms (synthesized=%d, bytes=%d)"
                        .format(coldMs, coldSynthesized, coldBytesWritten, warmMs, warmSynthesized, warmBytesWritten),
            )

            assertEquals(SoundEffect.entries.size, coldSynthesized)
            assertEquals(224_288L, coldBytesWritten)
            assertEquals(0, warmSynthesized)
            assertEquals(0L, warmBytesWritten)
            assertTrue("Cold start should not incur the old 950ms delay (took %.2fms)".format(coldMs), coldMs < 950.0)
            assertTrue("Warm start should not incur the old 950ms delay (took %.2fms)".format(warmMs), warmMs < 950.0)
            assertTrue(
                "Expected warm start (%.2fms) to be faster than cold start (%.2fms)".format(warmMs, coldMs),
                warmElapsedNanos < coldElapsedNanos,
            )
        }

    @Test
    @Config(sdk = [24, 30, 31, 36])
    fun `triggerHaptic resolves vibrator via typed system service lookup and vibrates`() {
        val requestedClasses = mutableListOf<Class<*>>()
        val trackingContext =
            object : ContextWrapper(context) {
                override fun getSystemServiceName(serviceClass: Class<*>): String? {
                    requestedClasses.add(serviceClass)
                    return super.getSystemServiceName(serviceClass)
                }
            }
        val expectedVibrator =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                context.getSystemService(Vibrator::class.java)
            }
        val shadowVibrator = shadowOf(requireNotNull(expectedVibrator))
        shadowVibrator.setHasVibrator(true)

        val engine =
            ProceduralSoundEngine(
                context = trackingContext,
                ioDispatcher = StandardTestDispatcher(),
            )
        try {
            engine.triggerHaptic(HapticEvent.EXPLOSION)

            val expectedClass =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    VibratorManager::class.java
                } else {
                    Vibrator::class.java
                }
            assertEquals(listOf(expectedClass), requestedClasses)
            assertTrue("Expected vibrator to be active after triggerHaptic", shadowVibrator.isVibrating)
        } finally {
            engine.release()
        }
    }

    @Test
    @Config(sdk = [24, 30, 31, 36])
    fun `triggerHaptic exits safely when vibrator system service returns null`() {
        val nullServiceContext =
            object : ContextWrapper(context) {
                override fun getSystemService(name: String): Any? = null
            }
        val engine =
            ProceduralSoundEngine(
                context = nullServiceContext,
                ioDispatcher = StandardTestDispatcher(),
            )
        try {
            for (event in HapticEvent.entries) {
                engine.triggerHaptic(event)
            }
        } finally {
            engine.release()
        }
    }

    @Test
    @Config(sdk = [24, 30, 31, 36])
    fun `triggerHaptic exits safely when device lacks vibration hardware`() {
        val vibrator =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                context.getSystemService(Vibrator::class.java)
            }
        val shadowVibrator = shadowOf(requireNotNull(vibrator))
        shadowVibrator.setHasVibrator(false)

        val engine =
            ProceduralSoundEngine(
                context = context,
                ioDispatcher = StandardTestDispatcher(),
            )
        try {
            engine.triggerHaptic(HapticEvent.ATOM_NUKE)
            assertFalse("Expected no vibration when hardware lacks a vibrator", shadowVibrator.isVibrating)
        } finally {
            engine.release()
        }
    }

    private fun assertValidWavHeader(
        file: File,
        expectedSize: Long,
    ) {
        val bytes = file.readBytes()
        assertEquals(expectedSize.toInt(), bytes.size)
        val header =
            ByteBuffer
                .wrap(bytes, 0, ProceduralSoundEngine.WAV_HEADER_SIZE)
                .order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(bytes, 0, 4))
        assertEquals(expectedSize.toInt() - 8, header.getInt(4))
        assertEquals("WAVE", String(bytes, 8, 4))
        assertEquals("fmt ", String(bytes, 12, 4))
        assertEquals(16, header.getInt(16))
        assertEquals(1.toShort(), header.getShort(20)) // PCM
        assertEquals(1.toShort(), header.getShort(22)) // Mono
        assertEquals(ProceduralSoundEngine.SAMPLE_RATE, header.getInt(24))
        assertEquals("data", String(bytes, 36, 4))
        assertEquals(expectedSize.toInt() - ProceduralSoundEngine.WAV_HEADER_SIZE, header.getInt(40))
    }
}

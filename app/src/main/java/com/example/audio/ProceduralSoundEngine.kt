package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class SoundEffect {
    LAUNCH,
    EXPLOSION,
    NUKE,
    TURRET,
    EMP,
    LASER,
    SHIELD_HIT,
    SUPPLY_POD,
    BOSS_ALARM,
    UPGRADE_CHIME,
    UI_CLICK,
}

enum class HapticEvent {
    TAP_FIRE,
    EXPLOSION,
    SHIELD_HIT,
    EMP_PULSE,
    ORBITAL_TICK,
    ATOM_NUKE,
}

class ProceduralSoundEngine(
    private val context: Context,
) {
    @Volatile
    var sfxEnabled: Boolean = true

    @Volatile
    var hapticsEnabled: Boolean = true

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var soundPool: SoundPool? = null
    private val soundIds = mutableMapOf<SoundEffect, Int>()

    @Volatile
    private var isReady = false

    @Volatile
    private var isReleased = false

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    init {
        scope.launch {
            kotlinx.coroutines.delay(950L)
            if (isReleased) return@launch
            val attrs =
                AudioAttributes
                    .Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            val pool =
                SoundPool
                    .Builder()
                    .setMaxStreams(12)
                    .setAudioAttributes(attrs)
                    .build()
            soundPool = pool
            generateAndLoadAll(pool)
            isReady = true
        }
    }

    fun play(
        effect: SoundEffect,
        volume: Float = 0.85f,
        pitchVariance: Float = 0.08f,
    ) {
        if (!sfxEnabled || !isReady || isReleased) return
        val pool = soundPool ?: return
        val id = soundIds[effect] ?: return
        val rate = (1.0f + (Random.nextFloat() * 2f - 1f) * pitchVariance).coerceIn(0.6f, 1.5f)
        pool.play(id, volume, volume, 1, 0, rate)
    }

    fun triggerHaptic(event: HapticEvent) {
        if (!hapticsEnabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect =
                    when (event) {
                        HapticEvent.TAP_FIRE -> {
                            VibrationEffect.createOneShot(14L, 70)
                        }

                        HapticEvent.EXPLOSION -> {
                            VibrationEffect.createOneShot(32L, 145)
                        }

                        HapticEvent.SHIELD_HIT -> {
                            VibrationEffect.createWaveform(
                                longArrayOf(0, 22, 18, 26),
                                intArrayOf(0, 120, 0, 95),
                                -1,
                            )
                        }

                        HapticEvent.EMP_PULSE -> {
                            VibrationEffect.createWaveform(
                                longArrayOf(0, 40, 25, 80),
                                intArrayOf(0, 180, 40, 220),
                                -1,
                            )
                        }

                        HapticEvent.ORBITAL_TICK -> {
                            VibrationEffect.createOneShot(20L, 110)
                        }

                        HapticEvent.ATOM_NUKE -> {
                            VibrationEffect.createWaveform(
                                longArrayOf(0, 80, 35, 160, 40, 120),
                                intArrayOf(0, 255, 90, 255, 120, 190),
                                -1,
                            )
                        }
                    }
                vib.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(
                    when (event) {
                        HapticEvent.TAP_FIRE -> 12L
                        HapticEvent.EXPLOSION -> 30L
                        HapticEvent.ATOM_NUKE -> 220L
                        else -> 35L
                    },
                )
            }
        } catch (_: Throwable) {
            // Gracefully ignore haptic errors on devices without motor
        }
    }

    fun release() {
        isReleased = true
        try {
            soundPool?.release()
            soundPool = null
        } catch (_: Throwable) {
        }
    }

    private fun generateAndLoadAll(pool: SoundPool) {
        val sampleRate = 22050
        loadGenerated(pool, SoundEffect.LAUNCH, synthesizeLaunch(sampleRate), sampleRate)
        loadGenerated(pool, SoundEffect.EXPLOSION, synthesizeExplosion(sampleRate, 0.52f, 1.0f), sampleRate)
        loadGenerated(pool, SoundEffect.NUKE, synthesizeNuke(sampleRate), sampleRate)
        loadGenerated(pool, SoundEffect.TURRET, synthesizeTurret(sampleRate), sampleRate)
        loadGenerated(pool, SoundEffect.EMP, synthesizeEmp(sampleRate), sampleRate)
        loadGenerated(pool, SoundEffect.LASER, synthesizeLaser(sampleRate), sampleRate)
        loadGenerated(pool, SoundEffect.SHIELD_HIT, synthesizeShieldHit(sampleRate), sampleRate)
        loadGenerated(pool, SoundEffect.SUPPLY_POD, synthesizeSupplyPod(sampleRate), sampleRate)
        loadGenerated(pool, SoundEffect.BOSS_ALARM, synthesizeBossAlarm(sampleRate), sampleRate)
        loadGenerated(pool, SoundEffect.UPGRADE_CHIME, synthesizeUpgradeChime(sampleRate), sampleRate)
        loadGenerated(pool, SoundEffect.UI_CLICK, synthesizeUiClick(sampleRate), sampleRate)
    }

    private fun loadGenerated(
        pool: SoundPool,
        effect: SoundEffect,
        pcm: ShortArray,
        sampleRate: Int,
    ) {
        if (isReleased) return
        val file = File(context.cacheDir, "sfx_${effect.name.lowercase()}.wav")
        writeWavFile(file, pcm, sampleRate)
        val id = pool.load(file.absolutePath, 1)
        soundIds[effect] = id
    }

    private fun synthesizeLaunch(sr: Int): ShortArray {
        val n = (sr * 0.28f).toInt()
        val out = ShortArray(n)
        var lp = 0f
        val rng = Random(101)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / sr
            val env = (t / 0.03f).coerceAtMost(1f) * exp(-t * 8.5f)
            val noise = rng.nextFloat() * 2f - 1f
            lp += (noise - lp) * (0.14f + 0.35f * (1f - t / 0.28f))
            val freq = 110.0 + 320.0 * (1.0 - t / 0.28)
            phase += 2.0 * PI * freq / sr
            val sample = (lp * 0.72f + sin(phase).toFloat() * 0.28f) * env
            out[i] = (sample.coerceIn(-1f, 1f) * 28000f).toInt().toShort()
        }
        return out
    }

    private fun synthesizeExplosion(
        sr: Int,
        duration: Float,
        gain: Float,
    ): ShortArray {
        val n = (sr * duration).toInt()
        val out = ShortArray(n)
        val rng = Random(202)
        var lp1 = 0f
        var lp2 = 0f
        var subPhase = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / sr
            val env = (t / 0.008f).coerceAtMost(1f) * exp(-t * 5.6f)
            val noise = rng.nextFloat() * 2f - 1f
            lp1 += (noise - lp1) * 0.16f
            lp2 += (lp1 - lp2) * 0.08f
            val subFreq = 115.0 * exp(-t * 4.2) + 32.0
            subPhase += 2.0 * PI * subFreq / sr
            val crack = if (t < 0.045f) noise * (1f - t / 0.045f) * 0.45f else 0f
            val sample = ((lp2 * 1.15f + sin(subPhase).toFloat() * 0.55f + crack) * env * gain)
            out[i] = (sample.coerceIn(-1f, 1f) * 31000f).toInt().toShort()
        }
        return out
    }

    private fun synthesizeNuke(sr: Int): ShortArray {
        val n = (sr * 1.25f).toInt()
        val out = ShortArray(n)
        val rng = Random(303)
        var lp1 = 0f
        var lp2 = 0f
        var subPhase = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / sr
            val attack = (t / 0.015f).coerceAtMost(1f)
            val decay = exp(-t * 2.1f)
            val noise = rng.nextFloat() * 2f - 1f
            lp1 += (noise - lp1) * 0.11f
            lp2 += (lp1 - lp2) * 0.055f
            val subFreq = 88.0 * exp(-t * 2.2) + 26.0
            subPhase += 2.0 * PI * subFreq / sr
            val shock = if (t < 0.09f) noise * (1f - t / 0.09f) * 0.6f else 0f
            val sample = (lp2 * 1.4f + sin(subPhase).toFloat() * 0.72f + shock) * attack * decay
            out[i] = (sample.coerceIn(-1f, 1f) * 32000f).toInt().toShort()
        }
        return out
    }

    private fun synthesizeTurret(sr: Int): ShortArray {
        val n = (sr * 0.085f).toInt()
        val out = ShortArray(n)
        val rng = Random(404)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / sr
            val env = exp(-t * 42f)
            val freq = 820.0 * exp(-t * 26.0) + 180.0
            phase += 2.0 * PI * freq / sr
            val noise = (rng.nextFloat() * 2f - 1f) * 0.35f
            val sample = (sin(phase).toFloat() * 0.65f + noise) * env
            out[i] = (sample.coerceIn(-1f, 1f) * 19000f).toInt().toShort()
        }
        return out
    }

    private fun synthesizeEmp(sr: Int): ShortArray {
        val n = (sr * 0.62f).toInt()
        val out = ShortArray(n)
        var phase = 0.0
        var modPhase = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / sr
            val env = (t / 0.012f).coerceAtMost(1f) * exp(-t * 4.4f)
            val freq = 940.0 * exp(-t * 5.2) + 65.0
            phase += 2.0 * PI * freq / sr
            modPhase += 2.0 * PI * 48.0 / sr
            val sample = sin(phase + sin(modPhase) * 2.2).toFloat() * env
            out[i] = (sample.coerceIn(-1f, 1f) * 29000f).toInt().toShort()
        }
        return out
    }

    private fun synthesizeLaser(sr: Int): ShortArray {
        val n = (sr * 0.45f).toInt()
        val out = ShortArray(n)
        val rng = Random(606)
        var p1 = 0.0
        var p2 = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / sr
            val env = (t / 0.03f).coerceAtMost(1f) * ((0.45f - t) / 0.08f).coerceIn(0f, 1f)
            p1 += 2.0 * PI * 195.0 / sr
            p2 += 2.0 * PI * 585.0 / sr
            val buzz = (sin(p1) * 0.5 + sin(p2) * 0.32 + (rng.nextFloat() * 2f - 1f) * 0.18).toFloat()
            out[i] = ((buzz * env).coerceIn(-1f, 1f) * 22000f).toInt().toShort()
        }
        return out
    }

    private fun synthesizeShieldHit(sr: Int): ShortArray {
        val n = (sr * 0.24f).toInt()
        val out = ShortArray(n)
        var p1 = 0.0
        var p2 = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / sr
            val env = exp(-t * 15f)
            p1 += 2.0 * PI * (480.0 + 180.0 * exp(-t * 20.0)) / sr
            p2 += 2.0 * PI * 1120.0 / sr
            val sample = (sin(p1).toFloat() * 0.65f + sin(p2).toFloat() * 0.35f) * env
            out[i] = (sample.coerceIn(-1f, 1f) * 24000f).toInt().toShort()
        }
        return out
    }

    private fun synthesizeSupplyPod(sr: Int): ShortArray {
        val n = (sr * 0.36f).toInt()
        val out = ShortArray(n)
        var p1 = 0.0
        var p2 = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / sr
            val env = exp(-t * 7.5f)
            p1 += 2.0 * PI * 523.25 / sr
            p2 += 2.0 * PI * 783.99 / sr
            val boom = sin(2.0 * PI * (95.0 * exp(-t * 6.0) + 40.0) * t).toFloat() * 0.45f
            val chime = (sin(p1).toFloat() * 0.35f + sin(p2).toFloat() * 0.35f)
            out[i] = (((boom + chime) * env).coerceIn(-1f, 1f) * 27000f).toInt().toShort()
        }
        return out
    }

    private fun synthesizeBossAlarm(sr: Int): ShortArray {
        val n = (sr * 0.85f).toInt()
        val out = ShortArray(n)
        var p1 = 0.0
        var p2 = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / sr
            val pulse = if (t < 0.36f || (t in 0.44f..0.82f)) 1f else 0.08f
            val localEnv = pulse * (1f - t * 0.35f)
            p1 += 2.0 * PI * 142.0 / sr
            p2 += 2.0 * PI * 213.0 / sr
            val horn = (sin(p1) * 0.6 + sin(p2) * 0.4).toFloat()
            val clipped = (horn * 1.4f).coerceIn(-0.9f, 0.9f)
            out[i] = ((clipped * localEnv).coerceIn(-1f, 1f) * 24000f).toInt().toShort()
        }
        return out
    }

    private fun synthesizeUpgradeChime(sr: Int): ShortArray {
        val n = (sr * 0.38f).toInt()
        val out = ShortArray(n)
        val notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.5)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / sr
            val idx = ((t / 0.085f).toInt()).coerceIn(0, notes.lastIndex)
            val localT = t - idx * 0.085f
            val env = exp(-localT * 10f) * (1f - (t / 0.38f) * 0.3f)
            phase += 2.0 * PI * notes[idx] / sr
            out[i] = ((sin(phase).toFloat() * env).coerceIn(-1f, 1f) * 22000f).toInt().toShort()
        }
        return out
    }

    private fun synthesizeUiClick(sr: Int): ShortArray {
        val n = (sr * 0.04f).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / sr
            val env = exp(-t * 90f)
            val s = sin(2.0 * PI * 1400.0 * t).toFloat() * env
            out[i] = (s * 18000f).toInt().toShort()
        }
        return out
    }

    private fun writeWavFile(
        file: File,
        pcm: ShortArray,
        sampleRate: Int,
    ) {
        val dataSize = pcm.size * 2
        val header =
            ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray())
                putInt(36 + dataSize)
                put("WAVE".toByteArray())
                put("fmt ".toByteArray())
                putInt(16)
                putShort(1) // PCM
                putShort(1) // Mono
                putInt(sampleRate)
                putInt(sampleRate * 2)
                putShort(2)
                putShort(16)
                put("data".toByteArray())
                putInt(dataSize)
            }
        val body = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm) body.putShort(s)
        FileOutputStream(file).use { fos ->
            fos.write(header.array())
            fos.write(body.array())
        }
    }
}

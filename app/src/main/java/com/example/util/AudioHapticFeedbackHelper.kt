package com.example.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Attention-retaining, warm harmonic sound engine + ultra-gentle haptic feedback
 * for quizzes, flashcards, and learning milestones.
 *
 * Uses synthesized PCM WAV chimes cached in cacheDir/sfx_v1 and played via SoundPool
 * for <10ms offline latency with zero external asset dependencies.
 *
 * Psychoacoustic profile:
 * - Success: ascending major triad marimba chime (1-2.5 kHz sweet spot, positive cue)
 * - Error: soft muted descending low interval (260-330 Hz, calm & non-punishing)
 * - Flip: subtle airy wooden tick (~55 ms)
 * - Reward/Finish: warm 4-note ascending major arpeggio (C5-E5-G5-C6)
 */
object AudioHapticFeedbackHelper {

    private const val TAG = "AudioHapticFeedback"
    private const val SAMPLE_RATE = 22050
    private const val PREFS_NAME = "bibliobf_audio_prefs"
    private const val KEY_MUTED = "sound_feedback_muted"
    private const val SFX_DIR = "sfx_v1"

    @Volatile
    var isSoundMuted: Boolean = false

    @Volatile
    private var prefsLoaded = false

    @Volatile
    private var isInitializing = false

    @Volatile
    private var soundPool: SoundPool? = null

    private var soundSuccessId: Int = 0
    private var soundErrorId: Int = 0
    private var soundFlipId: Int = 0
    private var soundRewardId: Int = 0
    private var soundTapId: Int = 0

    private val loadedIds = mutableSetOf<Int>()
    private val initExecutor = Executors.newSingleThreadExecutor()

    fun ensureInitialized(context: Context) {
        val appCtx = context.applicationContext
        if (!prefsLoaded) {
            try {
                isSoundMuted = appCtx
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getBoolean(KEY_MUTED, false)
                prefsLoaded = true
            } catch (_: Throwable) {}
        }

        if (soundPool != null || isInitializing) return
        isInitializing = true

        initExecutor.execute {
            try {
                val dir = File(appCtx.cacheDir, SFX_DIR).apply { mkdirs() }
                val successFile = ensureWav(dir, "sfx_success_v1.wav") { buildSuccessChime() }
                val errorFile = ensureWav(dir, "sfx_error_v1.wav") { buildErrorTone() }
                val flipFile = ensureWav(dir, "sfx_flip_v1.wav") { buildFlipTick() }
                val rewardFile = ensureWav(dir, "sfx_reward_v1.wav") { buildRewardArpeggio() }
                val tapFile = ensureWav(dir, "sfx_tap_v1.wav") { buildSoftTapTick() }

                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()

                val pool = SoundPool.Builder()
                    .setMaxStreams(4)
                    .setAudioAttributes(attrs)
                    .build()

                pool.setOnLoadCompleteListener { _, sampleId, status ->
                    if (status == 0) {
                        synchronized(loadedIds) { loadedIds.add(sampleId) }
                    }
                }

                soundSuccessId = pool.load(successFile.absolutePath, 1)
                soundErrorId = pool.load(errorFile.absolutePath, 1)
                soundFlipId = pool.load(flipFile.absolutePath, 1)
                soundRewardId = pool.load(rewardFile.absolutePath, 1)
                soundTapId = pool.load(tapFile.absolutePath, 1)

                soundPool = pool
            } catch (e: Throwable) {
                Log.w(TAG, "SoundPool init error: ${e.message}")
            } finally {
                isInitializing = false
            }
        }
    }

    fun setMuted(context: Context, muted: Boolean) {
        isSoundMuted = muted
        prefsLoaded = true
        try {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_MUTED, muted)
                .apply()
        } catch (_: Throwable) {}
    }

    fun isMuted(context: Context): Boolean {
        if (!prefsLoaded) {
            try {
                isSoundMuted = context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getBoolean(KEY_MUTED, false)
                prefsLoaded = true
            } catch (_: Throwable) {}
        }
        return isSoundMuted
    }

    /**
     * Bright ascending harmonic chime when answering correctly or mastering a card.
     */
    fun playSuccess(context: Context, withHaptic: Boolean = true) {
        ensureInitialized(context)
        if (withHaptic) vibrateSoft(context, 14L, 55)
        playSample(context, soundSuccessId, volume = 0.72f)
    }

    /**
     * Soft, calm, non-punishing low double note on incorrect answers.
     */
    fun playError(context: Context, withHaptic: Boolean = true) {
        ensureInitialized(context)
        if (withHaptic) vibrateSoft(context, 18L, 48)
        playSample(context, soundErrorId, volume = 0.60f)
    }

    /**
     * Subtle crisp card-flip tick.
     */
    fun playFlip(context: Context, withHaptic: Boolean = true) {
        ensureInitialized(context)
        if (withHaptic) vibrateTick(context)
        playSample(context, soundFlipId, volume = 0.48f)
    }

    /**
     * Celebratory 4-note major arpeggio when completing a quiz or flashcard deck.
     */
    fun playReward(context: Context, withHaptic: Boolean = true) {
        ensureInitialized(context)
        if (withHaptic) vibrateGentleDouble(context)
        playSample(context, soundRewardId, volume = 0.80f)
    }

    /**
     * Very soft selection feedback.
     */
    fun playSoftTap(context: Context, withSound: Boolean = false) {
        ensureInitialized(context)
        vibrateTick(context)
        if (withSound) {
            playSample(context, soundTapId, volume = 0.30f)
        }
    }

    private fun playSample(context: Context, sampleId: Int, volume: Float) {
        if (isMuted(context)) return
        if (isDeviceSilent(context)) return
        val pool = soundPool ?: return
        if (sampleId == 0) return
        val isReady = synchronized(loadedIds) { sampleId in loadedIds }
        if (!isReady) return
        try {
            pool.play(sampleId, volume, volume, 1, 0, 1.0f)
        } catch (e: Throwable) {
            Log.w(TAG, "Sound play failed: ${e.message}")
        }
    }

    private fun isDeviceSilent(context: Context): Boolean {
        return try {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val ringerSilent = audio?.ringerMode != AudioManager.RINGER_MODE_NORMAL
            val mediaMuted = (audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 1) <= 0
            ringerSilent && mediaMuted
        } catch (_: Throwable) {
            false
        }
    }

    internal fun vibrateTick(context: Context) {
        try {
            val vibrator = getVibrator(context) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(8L, 32))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(8L)
            }
        } catch (_: Throwable) {}
    }

    internal fun vibrateSoft(context: Context, durationMs: Long, amplitude: Int) {
        try {
            val vibrator = getVibrator(context) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val safeAmp = if (vibrator.hasAmplitudeControl()) amplitude.coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs.coerceIn(6L, 22L), safeAmp))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs.coerceIn(6L, 18L))
            }
        } catch (_: Throwable) {}
    }

    internal fun vibrateGentleDouble(context: Context) {
        try {
            val vibrator = getVibrator(context) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val timings = longArrayOf(0, 12, 48, 16)
                val amplitudes = if (vibrator.hasAmplitudeControl()) {
                    intArrayOf(0, 45, 0, 72)
                } else {
                    intArrayOf(0, VibrationEffect.DEFAULT_AMPLITUDE, 0, VibrationEffect.DEFAULT_AMPLITUDE)
                }
                vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(longArrayOf(0, 12, 48, 14), -1)
            }
        } catch (_: Throwable) {}
    }

    private fun getVibrator(context: Context): Vibrator? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                mgr?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (_: Throwable) {
            null
        }
    }

    // -------------------------------------------------------------------------
    // Procedural Harmonic PCM-16 WAV Synthesis (offline, zero external assets)
    // -------------------------------------------------------------------------

    private fun ensureWav(dir: File, name: String, generator: () -> ShortArray): File {
        val file = File(dir, name)
        if (!file.exists() || file.length() < 64L) {
            val pcm = generator()
            writeWavFile(file, pcm, SAMPLE_RATE)
        }
        return file
    }

    /** Ascending bright major chime (E5 -> A5 -> C#6) with soft bell overtones. */
    private fun buildSuccessChime(): ShortArray {
        val notes = listOf(
            Triple(659.25, 0.00, 0.16), // E5
            Triple(880.00, 0.065, 0.22), // A5
            Triple(1318.51, 0.125, 0.26) // E6 sparkle
        )
        return renderLayeredNotes(totalSeconds = 0.39, notes = notes, overtoneGain = 0.25, decayRate = 10.5, masterGain = 0.62)
    }

    /** Gentle muted descending interval (E4 -> C4), calm and informative. */
    private fun buildErrorTone(): ShortArray {
        val notes = listOf(
            Triple(329.63, 0.00, 0.13), // E4
            Triple(261.63, 0.09, 0.17)  // C4
        )
        return renderLayeredNotes(totalSeconds = 0.28, notes = notes, overtoneGain = 0.08, decayRate = 12.0, masterGain = 0.48)
    }

    /** Subtle warm card-flip click (~65ms). */
    private fun buildFlipTick(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.07).toInt()
        val out = ShortArray(totalSamples)
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val freq = 720.0 + 420.0 * exp(-t * 48.0)
            val env = (1.0 - exp(-t * 600.0)) * exp(-t * 62.0)
            val sample = (sin(2.0 * PI * freq * t) * 0.7 + sin(4.0 * PI * freq * t) * 0.2) * env * 0.55
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    /** Celebratory warm 4-note major arpeggio (C5 - E5 - G5 - C6). */
    private fun buildRewardArpeggio(): ShortArray {
        val notes = listOf(
            Triple(523.25, 0.00, 0.20),  // C5
            Triple(659.25, 0.085, 0.22), // E5
            Triple(783.99, 0.17, 0.24),  // G5
            Triple(1046.50, 0.255, 0.36) // C6
        )
        return renderLayeredNotes(totalSeconds = 0.63, notes = notes, overtoneGain = 0.22, decayRate = 7.8, masterGain = 0.66)
    }

    /** Ultra-soft woodblock selection tick (~35ms). */
    private fun buildSoftTapTick(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.04).toInt()
        val out = ShortArray(totalSamples)
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = (1.0 - exp(-t * 900.0)) * exp(-t * 110.0)
            val sample = sin(2.0 * PI * 980.0 * t) * env * 0.38
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun renderLayeredNotes(
        totalSeconds: Double,
        notes: List<Triple<Double, Double, Double>>,
        overtoneGain: Double,
        decayRate: Double,
        masterGain: Double
    ): ShortArray {
        val totalSamples = (SAMPLE_RATE * totalSeconds).toInt()
        val mix = DoubleArray(totalSamples)
        for ((freq, startSec, durSec) in notes) {
            val startIdx = (startSec * SAMPLE_RATE).toInt().coerceAtLeast(0)
            val len = (durSec * SAMPLE_RATE).toInt()
            for (j in 0 until len) {
                val idx = startIdx + j
                if (idx >= totalSamples) break
                val t = j.toDouble() / SAMPLE_RATE
                val attack = (1.0 - exp(-t * 320.0))
                val decay = exp(-t * decayRate)
                val env = attack * decay
                val fundamental = sin(2.0 * PI * freq * t)
                val harmonic2 = sin(2.0 * PI * (freq * 2.0) * t) * overtoneGain
                val harmonic3 = sin(2.0 * PI * (freq * 3.0) * t) * (overtoneGain * 0.35)
                mix[idx] += (fundamental + harmonic2 + harmonic3) * env
            }
        }
        var peak = 0.0
        for (v in mix) {
            val a = kotlin.math.abs(v)
            if (a > peak) peak = a
        }
        val norm = if (peak > 0.0001) (masterGain / peak) else 1.0
        return ShortArray(totalSamples) { i ->
            val scaled = (mix[i] * norm * Short.MAX_VALUE).toInt()
            scaled.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun writeWavFile(file: File, pcmData: ShortArray, sampleRate: Int) {
        val byteDataSize = pcmData.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + byteDataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(1) // Mono
            putInt(sampleRate)
            putInt(sampleRate * 2) // Byte rate
            putShort(2) // Block align
            putShort(16) // Bits per sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(byteDataSize)
        }.array()

        val buffer = ByteBuffer.allocate(byteDataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcmData) buffer.putShort(s)

        val outStream = ByteArrayOutputStream(44 + byteDataSize)
        outStream.write(header)
        outStream.write(buffer.array())

        FileOutputStream(file).use { fos ->
            fos.write(outStream.toByteArray())
            fos.flush()
        }
    }
}

package com.example.util

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

/**
 * Provides gentle, tasteful haptic vibrations and subtle audio tones
 * for learning interactions (quizzes, flashcard mastery, XP rewards).
 */
object AudioHapticFeedbackHelper {

    private const val TAG = "AudioHapticFeedback"

    private var toneGenerator: ToneGenerator? = null
    var isSoundMuted: Boolean = false

    init {
        try {
            // Volume 85/100 on STREAM_MUSIC: Clearly audible and dynamic for quizzes
            toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 85)
        } catch (e: Throwable) {
            Log.w(TAG, "ToneGenerator init exception: ${e.message}")
        }
    }

    /**
     * Subtle positive feedback when answering a quiz question correctly
     */
    fun playSuccess(context: Context) {
        vibrate(context, 35)
        if (!isSoundMuted) {
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_ACK, 80)
            } catch (_: Throwable) {}
        }
    }

    /**
     * Gentle tactile feedback on incorrect answers without harsh noise
     */
    fun playError(context: Context) {
        vibrate(context, 50)
        if (!isSoundMuted) {
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_NACK, 90)
            } catch (_: Throwable) {}
        }
    }

    /**
     * Rewarding celebration feedback when completing a quiz or gaining XP
     */
    fun playReward(context: Context) {
        vibratePattern(context, longArrayOf(0, 30, 40, 45))
        if (!isSoundMuted) {
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
            } catch (_: Throwable) {}
        }
    }

    /**
     * Soft tap feedback for card flips or option selections
     */
    fun playSoftTap(context: Context) {
        vibrate(context, 18)
    }

    private fun vibrate(context: Context, durationMs: Long) {
        try {
            val vibrator = getVibrator(context) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(
                        durationMs,
                        VibrationEffect.DEFAULT_AMPLITUDE
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
        } catch (_: Throwable) {}
    }

    private fun vibratePattern(context: Context, timings: LongArray) {
        try {
            val vibrator = getVibrator(context) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(timings, -1)
            }
        } catch (_: Throwable) {}
    }

    private fun getVibrator(context: Context): Vibrator? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vibratorManager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (_: Throwable) {
            null
        }
    }
}

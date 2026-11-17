package com.example.util

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Centralized helper for tasteful, tactile vibrations and sensory feedback across the application.
 */
object HapticHelper {

    private fun getVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vibratorManager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    /**
     * Subtle tick when tapping buttons or interactive cards.
     */
    fun click(context: Context) {
        try {
            val v = getVibrator(context) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(20L)
            }
        } catch (_: Exception) {}
    }

    /**
     * Tactile feedback when a 3D flashcard is flipped.
     */
    fun flip(context: Context) {
        try {
            val v = getVibrator(context) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(25L)
            }
        } catch (_: Exception) {}
    }

    /**
     * Positive celebratory double-tap vibration for correct quiz answers or mastery.
     */
    fun success(context: Context) {
        try {
            val v = getVibrator(context) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val timings = longArrayOf(0, 35, 60, 45)
                val amplitudes = intArrayOf(0, 180, 0, 255)
                v.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(longArrayOf(0, 35, 60, 45), -1)
            }
        } catch (_: Exception) {}
    }

    /**
     * Gentle warning buzz for incorrect quiz choices.
     */
    fun error(context: Context) {
        try {
            val v = getVibrator(context) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(70L, 160))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(70L)
            }
        } catch (_: Exception) {}
    }

    // Convenience aliases for intuitive call sites
    fun performClick(context: Context) = click(context)
    fun performCardFlip(context: Context) = flip(context)
    fun performSuccess(context: Context) = success(context)
    fun performError(context: Context) = error(context)
}


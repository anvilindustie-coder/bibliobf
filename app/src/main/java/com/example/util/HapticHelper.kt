package com.example.util

import android.content.Context

/**
 * Centralized sensory feedback helper.
 * Delegates to [AudioHapticFeedbackHelper] so quizzes and flashcards get
 * crisp harmonic sound cues paired with ultra-gentle, non-annoying vibrations.
 */
object HapticHelper {

    /**
     * Ultra-light tick when tapping buttons or interactive cards.
     */
    fun click(context: Context) {
        AudioHapticFeedbackHelper.vibrateTick(context)
    }

    /**
     * Gentle tactile tick + subtle airy click when a flashcard flips.
     */
    fun flip(context: Context) {
        AudioHapticFeedbackHelper.playFlip(context, withHaptic = true)
    }

    /**
     * Bright positive harmonic chime + gentle micro-pulse for correct answers or mastery.
     */
    fun success(context: Context) {
        AudioHapticFeedbackHelper.playSuccess(context, withHaptic = true)
    }

    /**
     * Soft muted low tone + gentle micro-pulse for incorrect choices.
     */
    fun error(context: Context) {
        AudioHapticFeedbackHelper.playError(context, withHaptic = true)
    }

    /**
     * Warm celebratory arpeggio + gentle double tick on quiz/deck completion.
     */
    fun reward(context: Context) {
        AudioHapticFeedbackHelper.playReward(context, withHaptic = true)
    }

    // Convenience aliases for existing call sites
    fun performClick(context: Context) = click(context)
    fun performCardFlip(context: Context) = flip(context)
    fun performSuccess(context: Context) = success(context)
    fun performError(context: Context) = error(context)
    fun performReward(context: Context) = reward(context)
}

package com.example.util

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Gives Coris a concrete, motivating utility: students can spend 25 Coris to activate
 * a "Bouclier de flamme" (streak freeze) that protects their revision streak for 1 missed day.
 */
object StreakFreezeManager {
    private const val PREFS_NAME = "bibliobf_coris_rewards_prefs"
    const val STREAK_FREEZE_COST_CORIS = 25

    private fun spentKey(userId: String) = "coris_spent_${userId.ifBlank { "default" }}"
    private fun freezeCountKey(userId: String) = "freeze_charges_${userId.ifBlank { "default" }}"
    private fun freezeLastUsedDayKey(userId: String) = "freeze_last_day_${userId.ifBlank { "default" }}"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getSpentCoris(context: Context, userId: String): Int {
        return prefs(context).getInt(spentKey(userId), 0).coerceAtLeast(0)
    }

    fun getFreezeCharges(context: Context, userId: String): Int {
        return prefs(context).getInt(freezeCountKey(userId), 0).coerceAtLeast(0)
    }

    fun isFreezeActiveToday(context: Context, userId: String): Boolean {
        val lastDay = prefs(context).getString(freezeLastUsedDayKey(userId), null) ?: return false
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return lastDay == today
    }

    fun purchaseStreakFreeze(
        context: Context,
        userId: String,
        currentAvailableCoris: Int
    ): Boolean {
        if (currentAvailableCoris < STREAK_FREEZE_COST_CORIS) return false
        val p = prefs(context)
        val newSpent = getSpentCoris(context, userId) + STREAK_FREEZE_COST_CORIS
        val newCharges = getFreezeCharges(context, userId) + 1
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        p.edit()
            .putInt(spentKey(userId), newSpent)
            .putInt(freezeCountKey(userId), newCharges)
            .putString(freezeLastUsedDayKey(userId), today)
            .apply()
        return true
    }

    /**
     * Checks whether a missed yesterday can be bridged by an unused shield charge.
     */
    fun hasActiveShieldForStreak(context: Context, userId: String): Boolean {
        return getFreezeCharges(context, userId) > 0 || isFreezeActiveToday(context, userId)
    }

    fun consumeOneChargeIfNeeded(context: Context, userId: String): Boolean {
        val charges = getFreezeCharges(context, userId)
        if (charges <= 0) return false
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val lastUsed = prefs(context).getString(freezeLastUsedDayKey(userId), null)
        if (lastUsed == today) return true
        val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterdayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(yesterday.time)
        if (lastUsed == yesterdayStr) return true
        prefs(context).edit()
            .putInt(freezeCountKey(userId), (charges - 1).coerceAtLeast(0))
            .putString(freezeLastUsedDayKey(userId), today)
            .apply()
        return true
    }
}

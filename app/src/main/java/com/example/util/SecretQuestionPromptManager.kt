package com.example.util

import android.content.Context
import com.example.data.model.UserEntity
import java.util.UUID

/**
 * Coordinates displaying the account secret-question setup popup strictly on the 2nd app launch
 * after registration (when not already configured), with a clean option to postpone.
 */
object SecretQuestionPromptManager {
    private const val PREFS_NAME = "bibliobf_secret_recovery_prompt"

    @Volatile
    private var currentProcessBootToken: String = UUID.randomUUID().toString()

    /**
     * Marks that [userId] registered during the current app process launch (Launch #1),
     * preventing the secret-question popup from appearing immediately on the 1st session.
     */
    fun markRegisteredInCurrentLaunch(context: Context, userId: String) {
        if (userId.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putInt("launch_count_$userId", 1)
            .putString("last_boot_$userId", currentProcessBootToken)
            .putBoolean("prompt_handled_$userId", false)
            .putBoolean("prompt_deferred_$userId", false)
            .apply()
    }

    /**
     * Records a cold app launch for [user] if not yet counted for the active process boot token,
     * and returns true ONLY on the 2nd app launch when no secret question has been saved yet.
     */
    fun evaluateAndShouldShowOnLaunch(context: Context, user: UserEntity?): Boolean {
        if (user == null || user.id.isBlank()) return false
        if (user.role.equals("ADMIN", ignoreCase = true)) return false
        if (user.secretQuestion.isNotBlank() && user.secretAnswerHash.isNotBlank()) return false

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val userId = user.id
        val lastBoot = prefs.getString("last_boot_$userId", null)
        var launchCount = prefs.getInt("launch_count_$userId", 0)

        if (lastBoot != currentProcessBootToken) {
            launchCount += 1
            prefs.edit()
                .putInt("launch_count_$userId", launchCount)
                .putString("last_boot_$userId", currentProcessBootToken)
                .apply()
        }

        val alreadyHandled = prefs.getBoolean("prompt_handled_$userId", false)
        return launchCount == 2 && !alreadyHandled
    }

    fun isFirstLaunchSession(context: Context, userId: String): Boolean {
        if (userId.isBlank()) return false
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val launchCount = prefs.getInt("launch_count_$userId", 0)
        val lastBoot = prefs.getString("last_boot_$userId", null)
        return launchCount == 1 && lastBoot == currentProcessBootToken
    }

    fun markHandled(context: Context, userId: String, deferred: Boolean) {
        if (userId.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean("prompt_handled_$userId", true)
            .putBoolean("prompt_deferred_$userId", deferred)
            .apply()
    }

    /**
     * Test helper to simulate closing and reopening the application in a new process.
     */
    fun simulateNewAppLaunchForTest(newToken: String = UUID.randomUUID().toString()) {
        currentProcessBootToken = newToken
    }
}

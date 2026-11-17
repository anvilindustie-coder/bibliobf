package com.example.util

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coordinates overlays and post-authentication suppression so that:
 * 1. Two modal popups NEVER stack or overlap across NavGraph and HomeScreen.
 * 2. Fresh sign-ups and account reconnects do not immediately ambush the student
 *    with "Welcome Back", "Composition Promo", or stale "+50 XP" trophy popups.
 */
object UiOverlayCoordinator {
    private const val POST_AUTH_GRACE_MS = 90_000L

    private val _isHomePopupActive = MutableStateFlow(false)
    val isHomePopupActive: StateFlow<Boolean> = _isHomePopupActive.asStateFlow()

    @Volatile
    private var lastAuthUserId: String? = null

    @Volatile
    private var lastAuthTimestampMs: Long = 0L

    @Volatile
    private var lastAuthIsNewUser: Boolean = false

    @Volatile
    private var promoSuppressedForCurrentAuthSession: Boolean = false

    fun setHomePopupActive(active: Boolean) {
        _isHomePopupActive.value = active
    }

    fun markAuthenticated(userId: String, isNewUser: Boolean) {
        if (userId.isBlank()) return
        lastAuthUserId = userId
        lastAuthTimestampMs = System.currentTimeMillis()
        lastAuthIsNewUser = isNewUser
        promoSuppressedForCurrentAuthSession = true
    }

    fun isWithinPostAuthGrace(userId: String? = null): Boolean {
        val ts = lastAuthTimestampMs
        if (ts <= 0L) return false
        if (userId != null && lastAuthUserId != null && userId != lastAuthUserId) return false
        return (System.currentTimeMillis() - ts) < POST_AUTH_GRACE_MS
    }

    fun shouldSuppressPromoForAuthSession(userId: String): Boolean {
        if (!promoSuppressedForCurrentAuthSession) return false
        if (lastAuthUserId != null && lastAuthUserId != userId) return false
        return true
    }

    fun resetForTest() {
        _isHomePopupActive.value = false
        lastAuthUserId = null
        lastAuthTimestampMs = 0L
        lastAuthIsNewUser = false
        promoSuppressedForCurrentAuthSession = false
    }
}

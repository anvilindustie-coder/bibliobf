package com.example.util

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Tracks whether the application UI is actively in the foreground so notifications
 * route cleanly as in-app popups while inside the app, and as Android system
 * notifications when the app is closed or backgrounded.
 */
object AppForegroundTracker {
    private val foregroundFlag = AtomicBoolean(false)
    private val routeEligibleFlag = AtomicBoolean(false)

    val isInForeground: Boolean
        get() = foregroundFlag.get()

    val canShowInAppPopup: Boolean
        get() = foregroundFlag.get() && routeEligibleFlag.get()

    fun setForeground(inForeground: Boolean) {
        foregroundFlag.set(inForeground)
    }

    fun setRouteEligibleForPopup(eligible: Boolean) {
        routeEligibleFlag.set(eligible)
    }
}

data class InAppNotificationBanner(
    val id: String,
    val title: String,
    val message: String,
    val category: String,
    val targetDocId: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Thread-safe deduplicated FIFO queue for live in-app notification popups.
 */
object InAppNotificationPopupManager {
    private val queue = ArrayDeque<InAppNotificationBanner>()
    private val seenIds = LinkedHashSet<String>()

    private val _currentBanner = MutableStateFlow<InAppNotificationBanner?>(null)
    val currentBanner: StateFlow<InAppNotificationBanner?> = _currentBanner.asStateFlow()

    @Synchronized
    fun enqueueBanner(banner: InAppNotificationBanner) {
        if (banner.id.isBlank()) return
        if (!seenIds.add(banner.id)) return
        if (seenIds.size > 200) {
            val iterator = seenIds.iterator()
            repeat(50) {
                if (iterator.hasNext()) {
                    iterator.next()
                    iterator.remove()
                }
            }
        }
        if (_currentBanner.value == null) {
            _currentBanner.value = banner
        } else {
            queue.addLast(banner)
        }
    }

    @Synchronized
    fun dismissCurrent() {
        _currentBanner.value = if (queue.isNotEmpty()) queue.removeFirst() else null
    }

    @Synchronized
    fun clearAll() {
        queue.clear()
        _currentBanner.value = null
    }
}

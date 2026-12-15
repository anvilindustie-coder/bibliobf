package com.example.util

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

data class AdminBroadcastPopup(
    val id: String,
    val title: String,
    val message: String,
    val style: String = "INFO", // INFO, URGENT, EXAM_ALERT, RECOMMENDATION
    val targetDocId: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Gère les popups modaux diffusés par l'administration (ciblés Tous / Classe / Élève).
 * Utilise un stockage persistant des IDs déjà fermés sur l'appareil pour garantir que chaque
 * élève voie le popup exactement jusqu'à ce qu'il appuie sur Fermer / Compris, même si l'app
 * était fermée au moment de l'envoi.
 */
object AdminPopupManager {
    private const val PREFS_NAME = "bibliobf_admin_popups"
    private const val CATEGORY_PREFIX = "ADMIN_POPUP|"
    private const val CATEGORY_EXACT = "ADMIN_POPUP"
    private const val MAX_STORED_DISMISSED = 150

    private val queue = ArrayDeque<AdminBroadcastPopup>()
    private val _currentPopup = MutableStateFlow<AdminBroadcastPopup?>(null)
    val currentPopup: StateFlow<AdminBroadcastPopup?> = _currentPopup.asStateFlow()

    fun isAdminPopupCategory(category: String?): Boolean {
        val clean = category?.trim()?.uppercase().orEmpty()
        return clean == CATEGORY_EXACT || clean.startsWith(CATEGORY_PREFIX)
    }

    fun buildPopupCategory(style: String): String {
        val cleanStyle = style.trim().uppercase().ifBlank { "INFO" }
        return "$CATEGORY_PREFIX$cleanStyle"
    }

    fun extractStyle(category: String?): String {
        val clean = category?.trim()?.uppercase().orEmpty()
        if (!clean.startsWith(CATEGORY_PREFIX)) return "INFO"
        return clean.removePrefix(CATEGORY_PREFIX).trim().ifBlank { "INFO" }
    }

    private fun prefsKey(userId: String?): String {
        val cleanUid = userId?.trim()?.takeIf { it.isNotBlank() } ?: "device_guest"
        return "dismissed_popups_$cleanUid"
    }

    private fun readDismissedIds(context: Context, userId: String?): MutableList<String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(prefsKey(userId), null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            MutableList(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }.toMutableList()
        } catch (_: Throwable) {
            mutableListOf()
        }
    }

    fun hasPopupBeenDismissed(context: Context, popupId: String, userId: String?): Boolean {
        if (popupId.isBlank()) return true
        return readDismissedIds(context, userId).contains(popupId)
    }

    @Synchronized
    fun enqueueIfNotDismissed(
        context: Context,
        popup: AdminBroadcastPopup,
        userId: String?
    ) {
        if (popup.id.isBlank()) return
        if (hasPopupBeenDismissed(context, popup.id, userId)) return
        if (_currentPopup.value?.id == popup.id || queue.any { it.id == popup.id }) return

        if (_currentPopup.value == null) {
            _currentPopup.value = popup
        } else {
            queue.addLast(popup)
        }
    }

    @Synchronized
    fun markDismissed(
        context: Context,
        popupId: String,
        userId: String?
    ) {
        if (popupId.isNotBlank()) {
            val list = readDismissedIds(context, userId)
            if (!list.contains(popupId)) {
                list.add(popupId)
            }
            val trimmed = if (list.size > MAX_STORED_DISMISSED) {
                list.takeLast(MAX_STORED_DISMISSED)
            } else {
                list
            }
            val arr = JSONArray().apply { trimmed.forEach { put(it) } }
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(prefsKey(userId), arr.toString())
                .apply()
        }

        if (_currentPopup.value?.id == popupId) {
            _currentPopup.value = if (queue.isNotEmpty()) queue.removeFirst() else null
        } else {
            queue.removeAll { it.id == popupId }
        }
    }

    @Synchronized
    fun clearSessionQueueForTest() {
        queue.clear()
        _currentPopup.value = null
    }
}

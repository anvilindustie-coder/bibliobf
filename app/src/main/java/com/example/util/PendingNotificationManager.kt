package com.example.util

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object PendingNotificationManager {
    private val _pendingDocId = MutableStateFlow<String?>(null)
    val pendingDocId = _pendingDocId.asStateFlow()

    fun setPendingDocId(docId: String?) {
        if (!docId.isNullOrBlank()) {
            _pendingDocId.value = docId
        }
    }

    fun consumePendingDocId(): String? {
        val current = _pendingDocId.value
        _pendingDocId.value = null
        return current
    }

    fun hasPendingDoc(): Boolean = _pendingDocId.value != null
}

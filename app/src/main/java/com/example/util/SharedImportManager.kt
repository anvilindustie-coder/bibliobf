package com.example.util

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object SharedImportManager {
    private val _pendingSharedUris = MutableStateFlow<List<Uri>>(emptyList())
    val pendingSharedUris = _pendingSharedUris.asStateFlow()

    fun setPendingUris(uris: List<Uri>) {
        _pendingSharedUris.value = uris
    }

    fun consumePendingUris(): List<Uri> {
        val current = _pendingSharedUris.value
        _pendingSharedUris.value = emptyList()
        return current
    }

    fun clearPending() {
        _pendingSharedUris.value = emptyList()
    }

    fun hasPending(): Boolean = _pendingSharedUris.value.isNotEmpty()
}

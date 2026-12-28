package com.example.ui.screens.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import kotlinx.coroutines.launch

@Composable
fun NotificationsScreen(
    repository: BibliobfRepository,
    authRepository: AuthRepository,
    onNavigateBack: () -> Unit,
    onNavigateToDoc: (String) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val currentUser by authRepository.getCurrentUserFlow().collectAsStateWithLifecycle(initialValue = null)
    val userId = currentUser?.id ?: "student_mohamed_1"
    val grade = currentUser?.gradeLevel ?: "3e"

    val notifications by repository.getNotifications(userId).collectAsStateWithLifecycle(initialValue = emptyList())
    val documentRequests by repository.getStudentDocumentRequests(userId).collectAsStateWithLifecycle(initialValue = emptyList())

    LaunchedEffect(userId) {
        repository.ensureInitialRealNotifications(userId, grade)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
    ) {
        NotificationsTrayModal(
            notifications = notifications,
            isAdmin = currentUser?.role.equals("ADMIN", ignoreCase = true),
            onDismiss = onNavigateBack,
            onMarkAllAsRead = {
                coroutineScope.launch {
                    repository.markAllNotificationsAsRead(userId)
                }
            },
            onClearAll = {
                coroutineScope.launch {
                    repository.deleteAllNotificationsForUser(userId)
                }
            },
            onNotificationClick = { notif ->
                coroutineScope.launch {
                    repository.markNotificationAsRead(notif.id)
                }
                if (!notif.targetDocId.isNullOrBlank()) {
                    onNavigateToDoc(notif.targetDocId)
                }
            },
            onMarkNotificationAsRead = { notifId ->
                coroutineScope.launch {
                    repository.markNotificationAsRead(notifId)
                }
            },
            documentRequests = documentRequests,
            onOpenFulfilledDocument = { req ->
                val docId = req.fulfilledDocId
                if (!docId.isNullOrBlank()) {
                    coroutineScope.launch { repository.markRequestNotified(req.id) }
                    onNavigateToDoc(docId)
                }
            },
            onDeleteDocumentRequest = { requestId ->
                coroutineScope.launch {
                    repository.deleteDocumentRequest(requestId)
                }
            }
        )
    }
}

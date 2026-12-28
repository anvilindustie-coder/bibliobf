package com.example.ui.screens.notifications

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DocumentRequestEntity
import com.example.data.model.NotificationEntity
import com.example.ui.theme.ThemeState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tiroir modale des notifications et suivi des demandes de documents in-app,
 * incluant un lecteur complet de notification au clic (ne ferme plus sans lire).
 */
@Composable
fun NotificationsTrayModal(
    notifications: List<NotificationEntity>,
    onDismiss: () -> Unit,
    onMarkAllAsRead: () -> Unit,
    onClearAll: () -> Unit,
    onNotificationClick: (NotificationEntity) -> Unit,
    onMarkNotificationAsRead: (String) -> Unit = {},
    documentRequests: List<DocumentRequestEntity> = emptyList(),
    onOpenFulfilledDocument: (DocumentRequestEntity) -> Unit = {},
    onDeleteDocumentRequest: (String) -> Unit = {},
    isAdmin: Boolean = false
) {
    val visibleNotifications = remember(notifications, isAdmin) {
        if (isAdmin) notifications else notifications.filter { it.type != "ADMIN_ALERT" }
    }
    val isDark = ThemeState.isDarkMode
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Alertes, 1 = Mes demandes
    var selectedNotification by remember { mutableStateOf<NotificationEntity?>(null) }
    val fulfilledCount = remember(documentRequests) { documentRequests.count { it.status == "FULFILLED" } }
    val unreadCount = remember(visibleNotifications) { visibleNotifications.count { !it.isRead } }

    BackHandler(enabled = selectedNotification != null) {
        selectedNotification = null
    }

    Dialog(
        onDismissRequest = {
            if (selectedNotification != null) {
                selectedNotification = null
            } else {
                onDismiss()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.6f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.93f)
                    .widthIn(max = 560.dp)
                    .fillMaxHeight(0.80f)
                    .shadow(24.dp, RoundedCornerShape(26.dp))
                    .clickable(enabled = false) {},
                shape = RoundedCornerShape(26.dp),
                color = if (isDark) Color(0xFF1E293B) else Color.White,
                border = BorderStroke(
                    1.dp,
                    if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
                )
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // -------------------------------------------------------------
                    // 1. EN-TÊTE VIOLETTE ARRONDI
                    // -------------------------------------------------------------
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                        color = Color(0xFF8B5CF6)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xFF7C3AED), Color(0xFF6D28D9))
                                    )
                                )
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color.White.copy(alpha = 0.22f),
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .let { mod ->
                                                if (selectedNotification != null) {
                                                    mod.clickable { selectedNotification = null }
                                                } else {
                                                    mod
                                                }
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (selectedNotification != null) {
                                                    Icons.AutoMirrored.Filled.ArrowBack
                                                } else {
                                                    Icons.Filled.Notifications
                                                },
                                                contentDescription = if (selectedNotification != null) "Retour aux notifications" else null,
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(10.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (selectedNotification != null) {
                                                "Lecture du message"
                                            } else {
                                                "Notifications"
                                            },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 17.sp,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (selectedNotification == null) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable(enabled = selectedTab == 0 && unreadCount > 0) {
                                                        onMarkAllAsRead()
                                                    }
                                                    .padding(vertical = 2.dp)
                                            ) {
                                                if (selectedTab == 0 && unreadCount > 0) {
                                                    Icon(
                                                        imageVector = Icons.Filled.DoneAll,
                                                        contentDescription = null,
                                                        tint = Color.White.copy(alpha = 0.9f),
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                }
                                                Text(
                                                    text = when {
                                                        selectedTab == 1 -> "$fulfilledCount disponible${if (fulfilledCount > 1) "s" else ""}"
                                                        unreadCount > 0 -> "Tout marquer comme lu ($unreadCount)"
                                                        else -> "Toutes lues"
                                                    },
                                                    fontSize = 11.5.sp,
                                                    color = Color.White.copy(alpha = 0.88f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        } else {
                                            Text(
                                                text = formatRelativeTimestamp(selectedNotification!!.timestamp),
                                                fontSize = 11.5.sp,
                                                color = Color.White.copy(alpha = 0.85f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.White.copy(alpha = 0.22f),
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onDismiss() }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Fermer",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            if (selectedNotification == null) {
                                Spacer(modifier = Modifier.height(10.dp))

                                // Sélecteur d'onglets : Alertes | Mes demandes
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White.copy(alpha = 0.16f))
                                        .padding(3.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    val tab0Selected = selectedTab == 0
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { selectedTab = 0 },
                                        color = if (tab0Selected) Color.White else Color.Transparent,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "Alertes (${visibleNotifications.size})",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (tab0Selected) Color(0xFF6D28D9) else Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    val tab1Selected = selectedTab == 1
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { selectedTab = 1 },
                                        color = if (tab1Selected) Color.White else Color.Transparent,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(vertical = 8.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Demandes (${documentRequests.size})",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (tab1Selected) Color(0xFF6D28D9) else Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (fulfilledCount > 0) {
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .size(7.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(0xFF10B981))
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // -------------------------------------------------------------
                    // 2. CORPS PRINCIPAL (LISTE OU LECTEUR COMPLET)
                    // -------------------------------------------------------------
                    AnimatedContent(
                        targetState = selectedNotification,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        transitionSpec = {
                            if (targetState != null) {
                                (slideInHorizontally(tween(220)) { it / 3 } + fadeIn(tween(200)))
                                    .togetherWith(slideOutHorizontally(tween(180)) { -it / 4 } + fadeOut(tween(160)))
                            } else {
                                (slideInHorizontally(tween(220)) { -it / 3 } + fadeIn(tween(200)))
                                    .togetherWith(slideOutHorizontally(tween(180)) { it / 4 } + fadeOut(tween(160)))
                            }
                        },
                        label = "notif_detail_transition"
                    ) { activeNotif ->
                        if (activeNotif != null) {
                            NotificationReaderView(
                                notif = activeNotif,
                                isDark = isDark,
                                onBackToList = { selectedNotification = null },
                                onOpenLinkedTarget = { onNotificationClick(activeNotif) }
                            )
                        } else if (selectedTab == 0) {
                            if (visibleNotifications.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            imageVector = Icons.Filled.NotificationsNone,
                                            contentDescription = null,
                                            tint = Color(0xFF8B5CF6),
                                            modifier = Modifier.size(44.dp)
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = "Aucune notification",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Tes rappels de devoirs, encouragements et nouveaux cours apparaîtront ici.",
                                            fontSize = 12.sp,
                                            color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(vertical = 4.dp)
                                ) {
                                    items(visibleNotifications, key = { it.id }) { notif ->
                                        NotificationRowItem(
                                            notif = notif,
                                            isDark = isDark,
                                            onClick = {
                                                if (!notif.isRead) {
                                                    onMarkNotificationAsRead(notif.id)
                                                }
                                                selectedNotification = notif.copy(isRead = true)
                                            }
                                        )
                                        HorizontalDivider(
                                            color = if (isDark) Color(0xFF334155).copy(alpha = 0.5f) else Color(0xFFF1F5F9),
                                            thickness = 1.dp
                                        )
                                    }
                                }
                            }
                        } else {
                            if (documentRequests.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            imageVector = Icons.Filled.LibraryBooks,
                                            contentDescription = null,
                                            tint = Color(0xFF8B5CF6),
                                            modifier = Modifier.size(44.dp)
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = "Aucune demande envoyée",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Si un cours ou devoir est manquant lors d'une recherche, tu peux le demander et suivre son statut ici.",
                                            fontSize = 12.sp,
                                            color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(documentRequests, key = { it.id }) { req ->
                                        DocumentRequestStatusCard(
                                            request = req,
                                            isDark = isDark,
                                            onOpenDocument = { onOpenFulfilledDocument(req) },
                                            onDelete = { onDeleteDocumentRequest(req.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // -------------------------------------------------------------
                    // 3. PIED DE PAGE (UNIQUEMENT SUR LA LISTE)
                    // -------------------------------------------------------------
                    if (selectedNotification == null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC),
                            border = BorderStroke(
                                0.5.dp,
                                if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (selectedTab == 0) {
                                        "${visibleNotifications.size} alerte${if (visibleNotifications.size > 1) "s" else ""}"
                                    } else {
                                        "${documentRequests.size} demande${if (documentRequests.size > 1) "s" else ""}"
                                    },
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
                                )

                                if (selectedTab == 0 && visibleNotifications.isNotEmpty()) {
                                    IconButton(
                                        onClick = onClearAll,
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Effacer les notifications",
                                            tint = Color(0xFFEF4444),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationReaderView(
    notif: NotificationEntity,
    isDark: Boolean,
    onBackToList: () -> Unit,
    onOpenLinkedTarget: () -> Unit
) {
    val visual = resolveNotificationVisual(notif)
    val hasDocTarget = !notif.targetDocId.isNullOrBlank()
    val hasActionPopup = notif.type in listOf("CAURIS", "STREAK", "HOMEWORK")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = visual.iconBg
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = visual.icon,
                            contentDescription = null,
                            tint = visual.iconColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = visual.categoryLabel,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = visual.iconColor,
                            maxLines = 1
                        )
                    }
                }

                Text(
                    text = formatFullDate(notif.timestamp),
                    fontSize = 11.5.sp,
                    color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                    maxLines = 1
                )
            }

            Text(
                text = notif.title,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 24.sp,
                color = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC),
                border = BorderStroke(1.dp, if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = notif.message.ifBlank { "Aucun détail supplémentaire." },
                    fontSize = 14.5.sp,
                    lineHeight = 22.sp,
                    color = if (isDark) Color(0xFFE2E8F0) else Color(0xFF334155),
                    modifier = Modifier.padding(16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onBackToList,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Retour", fontWeight = FontWeight.SemiBold, maxLines = 1)
            }

            if (hasDocTarget || hasActionPopup) {
                Button(
                    onClick = onOpenLinkedTarget,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (hasDocTarget) "Ouvrir" else "Consulter",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private data class NotificationVisualStyle(
    val iconBg: Color,
    val iconColor: Color,
    val icon: ImageVector,
    val categoryLabel: String
)

private fun resolveNotificationVisual(notif: NotificationEntity): NotificationVisualStyle {
    return when {
        notif.title.contains("expire", ignoreCase = true) || notif.type == "EXAM_ALERT" || notif.type == "URGENT" -> {
            NotificationVisualStyle(
                iconBg = Color(0xFFFEF08A).copy(alpha = 0.35f),
                iconColor = Color(0xFFCA8A04),
                icon = Icons.Filled.Notifications,
                categoryLabel = "Alerte examen"
            )
        }
        notif.title.contains("devoir", ignoreCase = true) || notif.type == "RECOMMENDATION" -> {
            NotificationVisualStyle(
                iconBg = Color(0xFFE0F2FE),
                iconColor = Color(0xFF0284C7),
                icon = Icons.Filled.AutoStories,
                categoryLabel = "Nouveau cours"
            )
        }
        notif.title.contains("cauris", ignoreCase = true) || notif.title.contains("argent", ignoreCase = true) || notif.type == "CAURIS" -> {
            NotificationVisualStyle(
                iconBg = Color(0xFFDCFCE7),
                iconColor = Color(0xFF16A34A),
                icon = Icons.Filled.MonetizationOn,
                categoryLabel = "Cauris & Bonus"
            )
        }
        notif.title.contains("badge", ignoreCase = true) -> {
            NotificationVisualStyle(
                iconBg = Color(0xFFFEF3C7),
                iconColor = Color(0xFFD97706),
                icon = Icons.Filled.EmojiEvents,
                categoryLabel = "Accomplissement"
            )
        }
        notif.type == "STREAK" -> {
            NotificationVisualStyle(
                iconBg = Color(0xFFFFEDD5),
                iconColor = Color(0xFFEA580C),
                icon = Icons.Filled.LocalFireDepartment,
                categoryLabel = "Motivation"
            )
        }
        else -> {
            NotificationVisualStyle(
                iconBg = Color(0xFFEDE9FE),
                iconColor = Color(0xFF7C3AED),
                icon = Icons.Filled.EditNote,
                categoryLabel = "Rappel d'étude"
            )
        }
    }
}

@Composable
fun DocumentRequestStatusCard(
    request: DocumentRequestEntity,
    isDark: Boolean,
    onOpenDocument: () -> Unit,
    onDelete: () -> Unit
) {
    val isFulfilled = request.status == "FULFILLED"
    val isRejected = request.status == "REJECTED"
    val statusLabel = when (request.status) {
        "FULFILLED" -> "Disponible"
        "REJECTED" -> "Indisponible"
        else -> "En attente"
    }
    val statusColor = when (request.status) {
        "FULFILLED" -> Color(0xFF10B981)
        "REJECTED" -> Color(0xFFEF4444)
        else -> Color(0xFFF59E0B)
    }
    val statusIcon = when (request.status) {
        "FULFILLED" -> Icons.Filled.CheckCircle
        "REJECTED" -> Icons.Filled.Cancel
        else -> Icons.Filled.Schedule
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC),
        border = BorderStroke(
            1.dp,
            if (isFulfilled) statusColor.copy(alpha = 0.45f)
            else if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = statusColor.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = statusLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusColor
                        )
                    }
                }

                Text(
                    text = formatRelativeTimestamp(request.requestedAt),
                    fontSize = 11.sp,
                    color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = request.queryTitle,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                color = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = if (isFulfilled && !request.fulfilledDocTitle.isNullOrBlank()) {
                    "Document prêt : ${request.fulfilledDocTitle}"
                } else if (isRejected) {
                    "Non trouvé pour ${request.studentGrade}"
                } else {
                    "Classe : ${request.studentGrade} • En cours de traitement"
                },
                fontSize = 11.5.sp,
                color = if (isFulfilled) Color(0xFF10B981)
                else if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isFulfilled && !request.fulfilledDocId.isNullOrBlank()) {
                    Button(
                        onClick = onOpenDocument,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Ouvrir", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Supprimer cette demande",
                        tint = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationRowItem(
    notif: NotificationEntity,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val visual = resolveNotificationVisual(notif)
    val relativeTime = formatRelativeTimestamp(notif.timestamp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(
                if (!notif.isRead) {
                    if (isDark) Color(0xFF334155).copy(alpha = 0.35f) else Color(0xFFF5F3FF)
                } else Color.Transparent
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = visual.iconBg,
            modifier = Modifier.size(42.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = visual.icon,
                    contentDescription = null,
                    tint = visual.iconColor,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!notif.isRead) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF7C3AED))
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = notif.title,
                        fontWeight = if (!notif.isRead) FontWeight.Bold else FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A),
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = relativeTime,
                    fontSize = 11.sp,
                    color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                    modifier = Modifier.padding(start = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(3.dp))

            Text(
                text = notif.message,
                fontSize = 12.sp,
                color = if (isDark) Color(0xFFCBD5E1) else Color(0xFF475569),
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

fun formatRelativeTimestamp(timestamp: Long): String {
    val diff = (System.currentTimeMillis() - timestamp).coerceAtLeast(0L)
    val minutes = diff / (60 * 1000)
    val hours = diff / (60 * 60 * 1000)
    val days = diff / (24 * 60 * 60 * 1000)

    return when {
        minutes < 5 -> "À l'instant"
        minutes < 60 -> "Il y a ${minutes}m"
        hours < 24 -> "Il y a ${hours}h"
        days == 1L -> "Il y a 1j"
        days < 7 -> "Il y a ${days}j"
        else -> "Il y a ${days / 7} sem."
    }
}

private fun formatFullDate(timestamp: Long): String {
    return try {
        val sdf = SimpleDateFormat("dd/MM/yyyy • HH:mm", Locale.FRENCH)
        sdf.format(Date(timestamp))
    } catch (_: Exception) {
        formatRelativeTimestamp(timestamp)
    }
}

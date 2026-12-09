package com.example.ui.screens.notifications

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DocumentRequestEntity
import com.example.data.model.NotificationEntity
import com.example.ui.theme.ThemeState

/**
 * Tiroir modale des notifications et suivi des demandes de documents in-app
 */
@Composable
fun NotificationsTrayModal(
    notifications: List<NotificationEntity>,
    onDismiss: () -> Unit,
    onMarkAllAsRead: () -> Unit,
    onClearAll: () -> Unit,
    onNotificationClick: (NotificationEntity) -> Unit,
    documentRequests: List<DocumentRequestEntity> = emptyList(),
    onOpenFulfilledDocument: (DocumentRequestEntity) -> Unit = {},
    onDeleteDocumentRequest: (String) -> Unit = {}
) {
    val isDark = ThemeState.isDarkMode
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Alertes, 1 = Mes demandes
    val fulfilledCount = remember(documentRequests) { documentRequests.count { it.status == "FULFILLED" } }

    Dialog(
        onDismissRequest = onDismiss,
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
                    .fillMaxWidth(0.92f)
                    .fillMaxHeight(0.78f)
                    .shadow(24.dp, RoundedCornerShape(26.dp))
                    .clickable(enabled = false) {}, // Évite de fermer au clic sur le contenu
                shape = RoundedCornerShape(26.dp),
                color = if (isDark) Color(0xFF1E293B) else Color.White,
                border = BorderStroke(
                    1.dp,
                    if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
                )
            ) {
                Column(modifier = Modifier.fillMaxSize()) {

                    // -------------------------------------------------------------
                    // 1. EN-TÊTE VIOLETTE ARROUNDIE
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
                                        listOf(Color(0xFF8B5CF6), Color(0xFF7C3AED))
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
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color.White.copy(alpha = 0.22f),
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.Notifications,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(10.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Notifications & Suivi",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 17.sp,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (selectedTab == 0) "Tout marquer comme lu" else "$fulfilledCount disponible${if (fulfilledCount > 1) "s" else ""}",
                                            fontSize = 11.5.sp,
                                            color = Color.White.copy(alpha = 0.85f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.clickable(enabled = selectedTab == 0) {
                                                onMarkAllAsRead()
                                            }
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.White.copy(alpha = 0.22f),
                                    modifier = Modifier
                                        .size(40.dp)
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
                                        modifier = Modifier.padding(vertical = 7.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Alertes (${notifications.size})",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (tab0Selected) Color(0xFF6D28D9) else Color.White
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
                                        modifier = Modifier.padding(vertical = 7.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Mes demandes (${documentRequests.size})",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (tab1Selected) Color(0xFF6D28D9) else Color.White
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

                    // -------------------------------------------------------------
                    // 2. CONTENU SELON L'ONGLET ACTIF
                    // -------------------------------------------------------------
                    if (selectedTab == 0) {
                        if (notifications.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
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
                                        text = "Tes rappels de devoirs et nouveaux cours apparaîtront ici.",
                                        fontSize = 12.sp,
                                        color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentPadding = PaddingValues(vertical = 4.dp)
                            ) {
                                items(notifications, key = { it.id }) { notif ->
                                    NotificationRowItem(
                                        notif = notif,
                                        isDark = isDark,
                                        onClick = { onNotificationClick(notif) }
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
                                    .weight(1f)
                                    .fillMaxWidth()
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
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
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

                    // -------------------------------------------------------------
                    // 3. PIED DE PAGE
                    // -------------------------------------------------------------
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
                                    "${notifications.size}/20"
                                } else {
                                    "${documentRequests.size} demande${if (documentRequests.size > 1) "s" else ""}"
                                },
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
                            )

                            if (selectedTab == 0 && notifications.isNotEmpty()) {
                                IconButton(
                                    onClick = onClearAll,
                                    modifier = Modifier.size(32.dp)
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
                            imageVector = Icons.Filled.MenuBook,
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
    // Calcul de l'icône et des couleurs selon le type de notification
    val (iconBg, iconColor, imageVector) = when {
        notif.title.contains("expire", ignoreCase = true) || notif.type == "EXAM_ALERT" -> {
            Triple(Color(0xFFFEF08A).copy(alpha = 0.35f), Color(0xFFCA8A04), Icons.Filled.Notifications)
        }
        notif.title.contains("devoir", ignoreCase = true) || notif.type == "RECOMMENDATION" -> {
            Triple(Color(0xFFE0F2FE), Color(0xFF0284C7), Icons.Filled.EditNote)
        }
        notif.title.contains("cauris", ignoreCase = true) || notif.title.contains("argent", ignoreCase = true) -> {
            Triple(Color(0xFFDCFCE7), Color(0xFF16A34A), Icons.Filled.MonetizationOn)
        }
        notif.title.contains("badge", ignoreCase = true) -> {
            Triple(Color(0xFFFEF3C7), Color(0xFFD97706), Icons.Filled.EmojiEvents)
        }
        else -> {
            Triple(Color(0xFFFFEDD5), Color(0xFFEA580C), Icons.Filled.LocalFireDepartment)
        }
    }

    // Horodatage relatif propre ("Il y a 2h", "Il y a 10h", "Il y a 1j")
    val relativeTime = formatRelativeTimestamp(notif.timestamp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(
                if (!notif.isRead) {
                    if (isDark) Color(0xFF334155).copy(alpha = 0.35f) else Color(0xFFF1F5F9).copy(alpha = 0.6f)
                } else Color.Transparent
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Icône de type dans un carré arrondi
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = iconBg,
            modifier = Modifier.size(42.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = imageVector,
                    contentDescription = null,
                    tint = iconColor,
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
                Text(
                    text = notif.title,
                    fontWeight = if (!notif.isRead) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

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

/**
 * Formate un timestamp en temps relatif réaliste ("Il y a 2h", "Il y a 10h", "Il y a 1j", etc.)
 */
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

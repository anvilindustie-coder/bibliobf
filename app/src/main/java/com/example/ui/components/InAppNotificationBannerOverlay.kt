package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.AcademicBluePrimary
import com.example.ui.theme.BibliobfGreen
import com.example.ui.theme.BibliobfOrange
import com.example.ui.theme.BibliobfPurple
import com.example.ui.theme.BibliobfYellow
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.theme.ThemeState
import com.example.util.InAppNotificationBanner
import com.example.util.InAppNotificationPopupManager
import kotlinx.coroutines.delay

@Composable
fun InAppNotificationBannerOverlay(
    visibleOnCurrentRoute: Boolean,
    onOpenNotification: (InAppNotificationBanner) -> Unit,
    modifier: Modifier = Modifier,
    isAdminUser: Boolean = false
) {
    val activeBanner by InAppNotificationPopupManager.currentBanner.collectAsStateWithLifecycle()
    val blockedAdminBanner = activeBanner?.category == "ADMIN_ALERT" && !isAdminUser
    val shouldShow = visibleOnCurrentRoute && activeBanner != null && !blockedAdminBanner

    LaunchedEffect(activeBanner?.id, visibleOnCurrentRoute, isAdminUser) {
        if (blockedAdminBanner) {
            InAppNotificationPopupManager.dismissCurrent()
        } else if (shouldShow && activeBanner != null) {
            delay(6500L)
            InAppNotificationPopupManager.dismissCurrent()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = shouldShow,
            enter = slideInVertically(
                initialOffsetY = { -it },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut()
        ) {
            activeBanner?.let { banner ->
                InAppNotificationPopupCard(
                    banner = banner,
                    onClick = {
                        InAppNotificationPopupManager.dismissCurrent()
                        onOpenNotification(banner)
                    },
                    onDismiss = {
                        InAppNotificationPopupManager.dismissCurrent()
                    }
                )
            }
        }
    }
}

@Composable
private fun InAppNotificationPopupCard(
    banner: InAppNotificationBanner,
    onClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = ThemeState.isDarkMode
    val surfaceColor = if (isDark) DarkGlassSurface else LightGlassSurface
    val titleColor = if (isDark) DarkTextPrimary else LightTextPrimary
    val bodyColor = if (isDark) DarkTextSecondary else LightTextSecondary

    val (accentColor, iconVector) = when (banner.category.uppercase()) {
        "NEW_DOCUMENT", "RECOMMENDATION" -> AcademicBluePrimary to Icons.Filled.AutoStories
        "STUDY_REMINDER" -> BibliobfOrange to Icons.AutoMirrored.Filled.MenuBook
        "MOTIVATION", "STREAK" -> BibliobfGreen to Icons.Filled.TrendingUp
        "GOALS" -> BibliobfYellow to Icons.Filled.Flag
        "COMMUNITY" -> BibliobfPurple to Icons.Filled.Groups
        "URGENT", "EXAM_ALERT", "IMPORTANT" -> Color(0xFFEF4444) to Icons.Filled.Campaign
        else -> AcademicBluePrimary to Icons.Filled.NotificationsActive
    }

    Surface(
        modifier = Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .shadow(elevation = 12.dp, shape = RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("in_app_notification_banner"),
        shape = RoundedCornerShape(18.dp),
        color = surfaceColor,
        tonalElevation = 6.dp,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = banner.title,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = banner.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (banner.message.isNotBlank()) {
                    Text(
                        text = banner.message,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 12.sp,
                        color = bodyColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(2.dp))

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("in_app_notification_dismiss_btn")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Fermer la notification",
                    tint = bodyColor,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

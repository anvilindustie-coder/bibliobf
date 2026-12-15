package com.example.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DataSaverOn
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.EducationTaxonomy
import com.example.data.model.UserSettingsEntity
import com.example.data.repository.BibliobfRepository
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LanguageState
import com.example.ui.theme.AcademicBluePrimary
import com.example.ui.theme.BibliobfCyan
import com.example.ui.theme.BibliobfGreen
import com.example.ui.theme.BibliobfPurple
import com.example.ui.theme.BibliobfRed
import com.example.ui.theme.BibliobfYellow
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.ElectricBlueGlow
import com.example.ui.theme.ElectricBluePrimary
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.theme.ThemeState
import com.example.util.SmartNotificationManager
import com.example.util.TtsHelper
import kotlinx.coroutines.launch

@Composable
private fun SettingsModalShell(
    title: String,
    subtitle: String? = null,
    icon: ImageVector,
    accent: Color,
    isDark: Boolean,
    onDismiss: () -> Unit,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .widthIn(max = 520.dp)
                .heightIn(max = 650.dp),
            shape = RoundedCornerShape(26.dp),
            color = if (isDark) Color(0xFF0F172A) else Color.White,
            border = BorderStroke(
                if (ThemeState.highContrast) 2.dp else 1.dp,
                if (ThemeState.highContrast) (if (isDark) Color.White else Color.Black)
                else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
            ),
            shadowElevation = 16.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    accent.copy(alpha = if (isDark) 0.24f else 0.11f),
                                    ElectricBluePrimary.copy(alpha = if (isDark) 0.12f else 0.05f)
                                )
                            )
                        )
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 17.sp,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = AppStrings.t("action_close"),
                            tint = if (isDark) DarkTextSecondary else LightTextSecondary
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                ) {
                    content()
                }

                if (footer != null) {
                    HorizontalDivider(color = if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        footer()
                    }
                }
            }
        }
    }
}

@Composable
private fun ModalSwitchRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    accent: Color,
    isDark: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC),
        border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}

// -------------------------------------------------------------
// 1. SMART NOTIFICATIONS DIALOG
// -------------------------------------------------------------

@Composable
fun SmartNotificationsSettingsDialog(
    settings: UserSettingsEntity,
    isDark: Boolean,
    onSave: (UserSettingsEntity) -> Unit,
    onTestNotification: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var systemAllowed by remember { mutableStateOf(SmartNotificationManager.areSystemNotificationsEnabled(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                systemAllowed = SmartNotificationManager.areSystemNotificationsEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var notifsEnabled by remember { mutableStateOf(settings.notificationsEnabled) }
    var studyReminders by remember { mutableStateOf(settings.studyRemindersEnabled) }
    var motivation by remember { mutableStateOf(settings.motivationEnabled) }
    var recommendations by remember { mutableStateOf(settings.recommendationsEnabled) }
    var community by remember { mutableStateOf(settings.communityEnabled) }
    var goals by remember { mutableStateOf(settings.goalsEnabled) }
    var important by remember { mutableStateOf(settings.importantEnabled) }

    var freqMode by remember { mutableStateOf(settings.frequencyMode) }
    var morning by remember { mutableStateOf(settings.morningEnabled) }
    var afternoon by remember { mutableStateOf(settings.afternoonEnabled) }
    var evening by remember { mutableStateOf(settings.eveningEnabled) }
    var quietHours by remember { mutableStateOf(settings.quietHoursEnabled) }

    var allowedDaysSet by remember {
        mutableStateOf(
            settings.allowedDays.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
        )
    }

    val daysMap = listOf(1 to "L", 2 to "M", 3 to "M", 4 to "J", 5 to "V", 6 to "S", 7 to "D")

    SettingsModalShell(
        title = AppStrings.t("settings_row_notifications"),
        subtitle = if (!systemAllowed) "Permission Android requise" else if (notifsEnabled) "Rappels actifs" else "En pause",
        icon = if (notifsEnabled && systemAllowed) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsOff,
        accent = if (!systemAllowed) BibliobfRed else BibliobfYellow,
        isDark = isDark,
        onDismiss = onDismiss,
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(AppStrings.t("action_close"), maxLines = 1)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        val updated = settings.copy(
                            notificationsEnabled = notifsEnabled,
                            studyRemindersEnabled = studyReminders,
                            motivationEnabled = motivation,
                            recommendationsEnabled = recommendations,
                            communityEnabled = community,
                            goalsEnabled = goals,
                            importantEnabled = important,
                            frequencyMode = freqMode,
                            morningEnabled = morning,
                            afternoonEnabled = afternoon,
                            eveningEnabled = evening,
                            quietHoursEnabled = quietHours,
                            allowedDays = allowedDaysSet.sorted().joinToString(",")
                        )
                        onSave(updated)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(AppStrings.t("action_save"), fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                }
            }
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!systemAllowed) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = BibliobfRed.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, BibliobfRed.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = AppStrings.t("settings_notif_system_disabled"),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = BibliobfRed,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            )
                            Button(
                                onClick = { openAppNotificationSettings(context) },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = BibliobfRed),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Text(
                                    text = AppStrings.t("settings_notif_enable_android"),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            item {
                ModalSwitchRow(
                    icon = if (notifsEnabled) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsOff,
                    title = "Activer les notifications",
                    checked = notifsEnabled,
                    accent = ElectricBlueGlow,
                    isDark = isDark,
                    onCheckedChange = { notifsEnabled = it }
                )
            }

            if (notifsEnabled) {
                item {
                    Text(
                        text = "Catégories",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = ElectricBlueGlow,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ModalSwitchRow(Icons.Filled.MenuBook, "Rappels d'étude", studyReminders, ElectricBlueGlow, isDark) { studyReminders = it }
                        ModalSwitchRow(Icons.Filled.TrendingUp, "Motivation", motivation, BibliobfYellow, isDark) { motivation = it }
                        ModalSwitchRow(Icons.Filled.AutoStories, "Cours recommandés", recommendations, BibliobfCyan, isDark) { recommendations = it }
                        ModalSwitchRow(Icons.Filled.Flag, "Objectifs", goals, BibliobfGreen, isDark) { goals = it }
                        ModalSwitchRow(Icons.Filled.Groups, "Communauté", community, BibliobfPurple, isDark) { community = it }
                        ModalSwitchRow(Icons.Filled.Campaign, "Examens & alertes", important, BibliobfRed, isDark) { important = it }
                    }
                }

                item {
                    Text(
                        text = "Créneaux",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = ElectricBlueGlow,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SlotPillButton(
                            label = "Matin",
                            icon = Icons.Filled.WbSunny,
                            selected = morning,
                            isDark = isDark,
                            modifier = Modifier.weight(1f),
                            onClick = { morning = !morning }
                        )
                        SlotPillButton(
                            label = "Midi",
                            icon = Icons.Filled.LightMode,
                            selected = afternoon,
                            isDark = isDark,
                            modifier = Modifier.weight(1f),
                            onClick = { afternoon = !afternoon }
                        )
                        SlotPillButton(
                            label = "Soir",
                            icon = Icons.Filled.NightsStay,
                            selected = evening,
                            isDark = isDark,
                            modifier = Modifier.weight(1f),
                            onClick = { evening = !evening }
                        )
                    }
                }

                item {
                    Text(
                        text = "Jours actifs",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = ElectricBlueGlow,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        daysMap.forEach { (id, label) ->
                            val selected = allowedDaysSet.contains(id)
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        allowedDaysSet = if (selected) {
                                            if (allowedDaysSet.size > 1) allowedDaysSet - id else allowedDaysSet
                                        } else {
                                            allowedDaysSet + id
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (selected) ElectricBluePrimary else (if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)),
                                    border = BorderStroke(1.dp, if (selected) ElectricBlueGlow else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))),
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = label,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) Color.White else (if (isDark) DarkTextSecondary else LightTextSecondary)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "Fréquence",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = ElectricBlueGlow,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("MINIMAL" to "Min", "LOW" to "Faible", "NORMAL" to "Normal", "FREQUENT" to "Fréq.").forEach { (mode, label) ->
                            val selected = freqMode == mode
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) ElectricBluePrimary else (if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)),
                                border = BorderStroke(1.dp, if (selected) ElectricBlueGlow else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { freqMode = mode }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                                    Text(
                                        text = label,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) Color.White else (if (isDark) DarkTextPrimary else LightTextPrimary),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    ModalSwitchRow(
                        icon = Icons.Filled.NightsStay,
                        title = "Mode nuit (22h - 06h)",
                        checked = quietHours,
                        accent = BibliobfPurple,
                        isDark = isDark,
                        onCheckedChange = { quietHours = it }
                    )
                }

                item {
                    OutlinedButton(
                        onClick = { onTestNotification(null) },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = AppStrings.t("settings_btn_test_notif"),
                            fontWeight = FontWeight.Bold,
                            color = ElectricBlueGlow,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SlotPillButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) ElectricBluePrimary else (if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)),
        border = BorderStroke(1.dp, if (selected) ElectricBlueGlow else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))),
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else (if (isDark) DarkTextSecondary else LightTextSecondary),
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) Color.White else (if (isDark) DarkTextPrimary else LightTextPrimary),
                maxLines = 1
            )
        }
    }
}

private fun openAppNotificationSettings(context: Context) {
    try {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Ouvrez les paramètres Android pour activer les notifications.", Toast.LENGTH_SHORT).show()
    }
}

// -------------------------------------------------------------
// 2. ACCESSIBILITY DIALOG
// -------------------------------------------------------------

@Composable
fun AccessibilitySettingsDialog(
    settings: UserSettingsEntity,
    isDark: Boolean,
    onSave: (UserSettingsEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedTextSize by remember { mutableStateOf(settings.textSize) }
    var highContrast by remember { mutableStateOf(settings.highContrast) }
    var reduceAnimations by remember { mutableStateOf(settings.reduceAnimations) }
    var largeTouchTargets by remember { mutableStateOf(settings.largeTouchTargets) }
    var ttsSpeed by remember { mutableFloatStateOf(settings.ttsVoiceSpeed.coerceIn(0.7f, 1.5f)) }
    val isTtsPlaying = TtsHelper.isSpeaking

    LaunchedEffect(Unit) { TtsHelper.init(context) }

    SettingsModalShell(
        title = AppStrings.t("settings_row_accessibility"),
        subtitle = "Lecture & confort",
        icon = Icons.Filled.AccessibilityNew,
        accent = BibliobfPurple,
        isDark = isDark,
        onDismiss = {
            TtsHelper.stop()
            onDismiss()
        },
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = {
                        TtsHelper.stop()
                        onDismiss()
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(AppStrings.t("action_cancel"), maxLines = 1)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        TtsHelper.stop()
                        onSave(
                            settings.copy(
                                textSize = selectedTextSize,
                                highContrast = highContrast,
                                reduceAnimations = reduceAnimations,
                                largeTouchTargets = largeTouchTargets,
                                ttsVoiceSpeed = ttsSpeed
                            )
                        )
                        onDismiss()
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BibliobfPurple),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(AppStrings.t("action_apply"), fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = AppStrings.t("settings_text_size"),
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = BibliobfPurple,
                maxLines = 1
            )

            val sizeOptions = listOf(
                "SMALL" to AppStrings.t("settings_text_size_small"),
                "NORMAL" to AppStrings.t("settings_text_size_normal"),
                "LARGE" to AppStrings.t("settings_text_size_large"),
                "EXTRA_LARGE" to AppStrings.t("settings_text_size_xlarge")
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sizeOptions.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { (code, label) ->
                            val selected = selectedTextSize == code
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) BibliobfPurple else (if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC)),
                                border = BorderStroke(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) BibliobfPurple else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { selectedTextSize = code }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                    }
                                    Text(
                                        text = label,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) Color.White else (if (isDark) DarkTextPrimary else LightTextPrimary),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val previewFontSize = when (selectedTextSize) {
                "SMALL" -> 12.sp
                "LARGE" -> 16.5.sp
                "EXTRA_LARGE" -> 18.5.sp
                else -> 14.sp
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = BibliobfPurple.copy(alpha = if (isDark) 0.14f else 0.08f),
                border = BorderStroke(1.dp, BibliobfPurple.copy(alpha = 0.28f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Aperçu de lecture scolaire",
                    fontSize = previewFontSize,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    modifier = Modifier.padding(12.dp)
                )
            }

            ModalSwitchRow(Icons.Filled.Contrast, AppStrings.t("settings_high_contrast"), highContrast, BibliobfPurple, isDark) { highContrast = it }
            ModalSwitchRow(Icons.Filled.Speed, AppStrings.t("settings_reduce_animations"), reduceAnimations, BibliobfPurple, isDark) { reduceAnimations = it }
            ModalSwitchRow(Icons.Filled.TouchApp, AppStrings.t("settings_large_touch"), largeTouchTargets, BibliobfPurple, isDark) { largeTouchTargets = it }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC),
                border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = AppStrings.t("settings_tts_speed"),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = BibliobfPurple.copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = "${String.format(java.util.Locale.US, "%.1f", ttsSpeed)}x",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = BibliobfPurple,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Slider(
                        value = ttsSpeed,
                        onValueChange = { ttsSpeed = it },
                        valueRange = 0.7f..1.5f,
                        colors = SliderDefaults.colors(thumbColor = BibliobfPurple, activeTrackColor = BibliobfPurple),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (isTtsPlaying) {
                                TtsHelper.stop()
                            } else {
                                TtsHelper.speak(
                                    text = "Bienvenue sur BiblioBF.",
                                    rate = ttsSpeed,
                                    context = context
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BibliobfPurple),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp)
                    ) {
                        Icon(
                            imageVector = if (isTtsPlaying) Icons.Filled.Stop else Icons.Filled.RecordVoiceOver,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isTtsPlaying) AppStrings.t("settings_btn_stop_tts") else AppStrings.t("settings_btn_test_tts"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------
// 3. APPEARANCE DIALOG (SVG ICONS ONLY, ZERO EMOJIS)
// -------------------------------------------------------------

@Composable
fun AppearanceSettingsDialog(
    currentMode: String,
    isDark: Boolean,
    onSelectMode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    SettingsModalShell(
        title = AppStrings.t("settings_row_theme"),
        subtitle = "Thème d'affichage",
        icon = Icons.Filled.Palette,
        accent = BibliobfPurple,
        isDark = isDark,
        onDismiss = onDismiss,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(AppStrings.t("action_close"), maxLines = 1)
                }
            }
        }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ThemeOptionCard(
                title = AppStrings.t("settings_theme_system_opt"),
                icon = Icons.Filled.BrightnessAuto,
                accent = BibliobfCyan,
                isSelected = currentMode == "SYSTEM",
                isDark = isDark,
                onClick = { onSelectMode("SYSTEM") }
            )
            ThemeOptionCard(
                title = AppStrings.t("settings_theme_light_opt"),
                icon = Icons.Filled.LightMode,
                accent = BibliobfYellow,
                isSelected = currentMode == "LIGHT",
                isDark = isDark,
                onClick = { onSelectMode("LIGHT") }
            )
            ThemeOptionCard(
                title = AppStrings.t("settings_theme_dark_opt"),
                icon = Icons.Filled.DarkMode,
                accent = BibliobfPurple,
                isSelected = currentMode == "DARK",
                isDark = isDark,
                onClick = { onSelectMode("DARK") }
            )
        }
    }
}

@Composable
private fun ThemeOptionCard(
    title: String,
    icon: ImageVector,
    accent: Color,
    isSelected: Boolean,
    isDark: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) accent.copy(alpha = if (isDark) 0.20f else 0.12f)
        else (if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC)),
        border = BorderStroke(
            if (isSelected) 1.5.dp else 1.dp,
            if (isSelected) accent else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
        ),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = title,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isSelected) {
                Icon(imageVector = Icons.Filled.CheckCircle, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
        }
    }
}

// -------------------------------------------------------------
// 4. STUDY GOALS DIALOG
// -------------------------------------------------------------

@Composable
fun StudyGoalsSettingsDialog(
    currentGoal: Int,
    preferredSubjects: String,
    userGrade: String,
    userSeries: String,
    isDark: Boolean,
    onSave: (Int, String) -> Unit,
    onDismiss: () -> Unit
) {
    var goalPages by remember { mutableFloatStateOf(currentGoal.coerceIn(10, 150).toFloat()) }
    val availableSubjectsList = remember(userGrade, userSeries) {
        EducationTaxonomy.getSubjectsForProfile(userGrade, userSeries)
    }
    var selectedSubjectsSet by remember(preferredSubjects, availableSubjectsList) {
        val saved = preferredSubjects.split(",", ";")
            .map { EducationTaxonomy.normalizeSubjectName(it) }
            .filter { it.isNotBlank() }
            .toSet()
        mutableStateOf(saved)
    }

    SettingsModalShell(
        title = AppStrings.t("settings_row_study_goals"),
        subtitle = "$userGrade • ${userSeries.ifBlank { "Général" }}",
        icon = Icons.Filled.MenuBook,
        accent = BibliobfGreen,
        isDark = isDark,
        onDismiss = onDismiss,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(AppStrings.t("action_cancel"), maxLines = 1)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onSave(goalPages.toInt(), selectedSubjectsSet.joinToString(", ")) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BibliobfGreen),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(AppStrings.t("action_save"), fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isDark) Color(0xFF1E293B) else Color(0xFFF0FDF4),
                border = BorderStroke(1.dp, BibliobfGreen.copy(alpha = 0.28f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = AppStrings.t("settings_weekly_goal"),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(shape = RoundedCornerShape(10.dp), color = BibliobfGreen) {
                            Text(
                                text = "${goalPages.toInt()} p./sem",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalIconButton(
                            onClick = { goalPages = (goalPages - 10f).coerceAtLeast(10f) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(Icons.Filled.Remove, contentDescription = "Diminuer", modifier = Modifier.size(18.dp))
                        }
                        Slider(
                            value = goalPages,
                            onValueChange = { goalPages = it },
                            valueRange = 10f..150f,
                            colors = SliderDefaults.colors(
                                thumbColor = BibliobfGreen,
                                activeTrackColor = BibliobfGreen,
                                inactiveTrackColor = BibliobfGreen.copy(alpha = 0.22f)
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalIconButton(
                            onClick = { goalPages = (goalPages + 10f).coerceAtMost(150f) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Augmenter", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = AppStrings.t("field_subjects"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    maxLines = 1
                )
                Surface(shape = RoundedCornerShape(8.dp), color = BibliobfGreen.copy(alpha = 0.15f)) {
                    Text(
                        text = "${selectedSubjectsSet.size}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = BibliobfGreen,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            availableSubjectsList.chunked(2).forEach { rowSubjects ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowSubjects.forEach { sub ->
                        val isSelected = selectedSubjectsSet.contains(sub)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) BibliobfGreen else (if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)),
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) BibliobfGreen else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedSubjectsSet = if (isSelected) selectedSubjectsSet - sub else selectedSubjectsSet + sub
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Filled.AddCircleOutline,
                                    contentDescription = null,
                                    tint = if (isSelected) Color.White else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = sub,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else (if (isDark) DarkTextPrimary else LightTextPrimary),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (rowSubjects.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------
// 5. STORAGE DIALOG
// -------------------------------------------------------------

@Composable
fun StorageSettingsDialog(
    repository: BibliobfRepository,
    settings: UserSettingsEntity,
    isDark: Boolean,
    onSave: (UserSettingsEntity) -> Unit,
    onClearCache: suspend () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cacheSizeMb by remember { mutableStateOf("Calcul...") }
    var downloadedDocsSizeMb by remember { mutableStateOf("Calcul...") }
    var wifiOnly by remember { mutableStateOf(settings.wifiOnlyDownload) }
    var dataSavings by remember { mutableStateOf(settings.dataSavingsMode) }

    suspend fun refreshSizes() {
        val cacheBytes = repository.calculateCacheSizeBytes(context)
        val docsBytes = repository.calculateDownloadedDocsSizeBytes(context)
        cacheSizeMb = String.format(java.util.Locale.US, "%.1f Mo", cacheBytes / (1024f * 1024f))
        downloadedDocsSizeMb = String.format(java.util.Locale.US, "%.1f Mo", docsBytes / (1024f * 1024f))
    }

    LaunchedEffect(Unit) { refreshSizes() }

    SettingsModalShell(
        title = AppStrings.t("settings_storage_title"),
        subtitle = "Hors-ligne & cache",
        icon = Icons.Filled.Storage,
        accent = ElectricBlueGlow,
        isDark = isDark,
        onDismiss = onDismiss,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(AppStrings.t("action_close"), fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                }
            }
        }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ElectricBluePrimary.copy(alpha = if (isDark) 0.14f else 0.08f),
                border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = AppStrings.t("settings_storage_offline_docs"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Text(downloadedDocsSizeMb, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ElectricBlueGlow)
                    }
                    HorizontalDivider(color = ElectricBluePrimary.copy(alpha = 0.16f))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = AppStrings.t("settings_storage_cache_thumbs"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Text(cacheSizeMb, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ElectricBlueGlow)
                    }
                }
            }

            ModalSwitchRow(Icons.Filled.Wifi, AppStrings.t("settings_storage_wifi_only"), wifiOnly, ElectricBlueGlow, isDark) {
                wifiOnly = it
                onSave(settings.copy(wifiOnlyDownload = it))
            }

            ModalSwitchRow(Icons.Filled.DataSaverOn, AppStrings.t("settings_storage_data_saver"), dataSavings, ElectricBlueGlow, isDark) {
                dataSavings = it
                onSave(settings.copy(dataSavingsMode = it))
            }

            Button(
                onClick = {
                    scope.launch {
                        onClearCache()
                        refreshSizes()
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BibliobfRed),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(AppStrings.t("settings_storage_clear_cache"), fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
            }
        }
    }
}

// -------------------------------------------------------------
// 6. PRIVACY & PERMISSIONS DIALOG
// -------------------------------------------------------------

@Composable
fun PrivacySettingsDialog(
    context: Context,
    isDark: Boolean,
    onDismiss: () -> Unit
) {
    SettingsModalShell(
        title = AppStrings.t("settings_privacy_title"),
        subtitle = "Sécurité & droits",
        icon = Icons.Filled.Security,
        accent = ElectricBluePrimary,
        isDark = isDark,
        onDismiss = onDismiss,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(AppStrings.t("action_understood"), fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PrivacyDetailCard(
                icon = Icons.Filled.School,
                title = "Données scolaires",
                description = "Nom, classe, établissement et favoris uniquement pour adapter vos cours.",
                accent = ElectricBluePrimary,
                isDark = isDark
            )
            PrivacyDetailCard(
                icon = Icons.Filled.Lock,
                title = "Confidentialité",
                description = "Aucune revente de données, zéro publicité ciblée, échanges chiffrés.",
                accent = BibliobfGreen,
                isDark = isDark
            )
            PrivacyDetailCard(
                icon = Icons.Filled.CameraAlt,
                title = "Autorisations",
                description = "Caméra (scan OCR), notifications (rappels) et stockage hors-ligne.",
                accent = BibliobfYellow,
                isDark = isDark
            )
            PrivacyDetailCard(
                icon = Icons.Filled.DeleteForever,
                title = "Contrôle total",
                description = "Suppression complète du compte possible à tout moment dans Paramètres.",
                accent = BibliobfRed,
                isDark = isDark
            )

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = {
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://bibliobf.netlify.app/privacy")).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        Toast.makeText(context, "https://bibliobf.netlify.app/privacy", Toast.LENGTH_LONG).show()
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Filled.Public, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(AppStrings.t("settings_privacy_online_policy"), fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
            }

            OutlinedButton(
                onClick = {
                    try {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        Toast.makeText(context, "Impossible d'ouvrir les paramètres.", Toast.LENGTH_SHORT).show()
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(AppStrings.t("settings_btn_open_permissions"), fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun PrivacyDetailCard(
    icon: ImageVector,
    title: String,
    description: String,
    accent: Color,
    isDark: Boolean
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = if (isDark) 0.10f else 0.06f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(17.dp))
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                )
            }
        }
    }
}

// -------------------------------------------------------------
// 7. LANGUAGE DIALOG
// -------------------------------------------------------------

@Composable
fun LanguageSettingsDialog(
    currentLang: String,
    isDark: Boolean,
    onSelectLang: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember(currentLang) { mutableStateOf(LanguageState.normalizeSupportedCode(currentLang)) }

    SettingsModalShell(
        title = AppStrings.t("settings_language_dialog_title"),
        subtitle = LanguageState.getLanguageItem(selected).nativeName,
        icon = Icons.Filled.Language,
        accent = BibliobfCyan,
        isDark = isDark,
        onDismiss = onDismiss,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(AppStrings.t("action_cancel"), maxLines = 1)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onSelectLang(selected) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BibliobfCyan),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(AppStrings.t("action_apply"), fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                }
            }
        }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LanguageState.supportedLanguages.forEach { item ->
                val isChosen = selected == item.code
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isChosen) BibliobfCyan.copy(alpha = if (isDark) 0.18f else 0.10f)
                    else (if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC)),
                    border = BorderStroke(
                        if (isChosen) 1.5.dp else 1.dp,
                        if (isChosen) BibliobfCyan else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { selected = item.code }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isChosen) AcademicBluePrimary else (if (isDark) Color(0xFF0F172A) else Color(0xFFE2E8F0))
                            ) {
                                Text(
                                    text = item.flagEmoji,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isChosen) Color.White else (if (isDark) DarkTextPrimary else LightTextPrimary),
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = item.nativeName,
                                fontSize = 14.5.sp,
                                fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = if (isChosen) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (isChosen) BibliobfCyan else (if (isDark) DarkTextSecondary else LightTextSecondary),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

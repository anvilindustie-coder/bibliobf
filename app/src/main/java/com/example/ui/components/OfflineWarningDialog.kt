package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.*

@Composable
fun OfflineWarningDialog(
    onDismiss: () -> Unit,
    onGoToDownloads: () -> Unit,
    featureName: String = "cette fonctionnalité en ligne"
) {
    val isDark = ThemeState.isDarkMode

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = if (isDark) Color(0xEB111A2E) else Color(0xF5FFFFFF),
            border = BorderStroke(1.5.dp, if (isDark) DarkGlassBorder else ElectricBlueGlow.copy(alpha = 0.5f)),
            shadowElevation = 16.dp,
            modifier = Modifier.padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Offline icon badge
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(BibliobfYellow.copy(alpha = 0.15f))
                        .border(1.5.dp, BibliobfYellow.copy(alpha = 0.6f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudOff,
                        contentDescription = "Hors-Ligne",
                        tint = BibliobfYellow,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Mode Hors-Ligne Actif",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Vous n'avez pas de connexion Internet. L'accès à $featureName nécessite des données mobiles ou du Wi-Fi.\n\nVos documents déjà téléchargés restent 100% accessibles et consultables sans connexion !",
                    fontSize = 13.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                    textAlign = TextAlign.Center,
                    lineHeight = 19.sp
                )

                Spacer(modifier = Modifier.height(20.dp))

                // Action buttons
                LiquidGlassButton(
                    text = "Voir mes téléchargements hors-ligne",
                    onClick = {
                        onDismiss()
                        onGoToDownloads()
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder)
                ) {
                    Text(
                        text = "Fermer",
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                    )
                }
            }
        }
    }
}

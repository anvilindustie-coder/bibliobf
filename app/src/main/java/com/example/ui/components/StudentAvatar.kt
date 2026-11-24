package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ui.theme.AcademicBluePrimary
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.SkyBlueLight
import com.example.ui.theme.ThemeState
import java.io.File

/**
 * Composant d'avatar élève universel et résilient.
 * Gère automatiquement :
 * - Les chemins de fichiers internes locaux (/data/user/0/.../avatar_xxx.jpg)
 * - Les références Firestore (firestore://file/...) et URL Web distantes (https://...)
 * - Les données Base64 (data:image/jpeg;base64,...)
 * - Le mode hors-ligne sans connexion
 * - L'affichage élégant des initiales si aucune photo n'est disponible
 * - Le badge d'édition (appareil photo) optionnel.
 */
@Composable
fun StudentAvatar(
    photoUri: String?,
    fullName: String?,
    modifier: Modifier = Modifier,
    size: Dp = 80.dp,
    borderWidth: Dp = 2.dp,
    showEditBadge: Boolean = false,
    onEditClick: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val isDark = ThemeState.isDarkMode
    val context = LocalContext.current

    // Décodage Base64 si applicable
    val decodedBitmap: Bitmap? = remember(photoUri) {
        if (!photoUri.isNullOrBlank() && photoUri.startsWith("data:image")) {
            try {
                val base64Data = photoUri.substringAfter("base64,")
                val bytes = Base64.decode(base64Data, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } catch (_: Throwable) {
                null
            }
        } else null
    }

    val localFile: File? = remember(photoUri) {
        if (!photoUri.isNullOrBlank() && photoUri.startsWith("/")) {
            val f = File(photoUri)
            if (f.exists() && f.length() > 0) f else null
        } else null
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(SkyBlueLight, AcademicBluePrimary)
                    )
                )
                .border(
                    borderWidth,
                    if (isDark) SkyBlueLight else Color(0xFFBAE6FD),
                    CircleShape
                )
                .clickable(enabled = onClick != null) { onClick?.invoke() },
            contentAlignment = Alignment.Center
        ) {
            when {
                decodedBitmap != null -> {
                    Image(
                        bitmap = decodedBitmap.asImageBitmap(),
                        contentDescription = fullName ?: "Photo de profil",
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                }
                localFile != null -> {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(localFile)
                            .crossfade(true)
                            .build(),
                        contentDescription = fullName ?: "Photo de profil",
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                }
                !photoUri.isNullOrBlank() -> {
                    val isFirestoreRef = photoUri.startsWith("firestore://", ignoreCase = true)
                    var resolvedRemoteFile by remember(photoUri) {
                        mutableStateOf<File?>(null)
                    }
                    if (isFirestoreRef) {
                        LaunchedEffect(photoUri) {
                            resolvedRemoteFile = com.example.util.PdfThumbnailHelper.resolveRemoteMediaToFile(
                                context,
                                photoUri,
                                cacheSubDir = "avatars"
                            )
                        }
                    }
                    val activeModel: Any? = if (isFirestoreRef) resolvedRemoteFile else photoUri
                    if (activeModel != null) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(activeModel)
                                .crossfade(true)
                                .build(),
                            contentDescription = fullName ?: "Photo de profil",
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        StudentInitialsText(fullName = fullName, size = size)
                    }
                }
                else -> {
                    StudentInitialsText(fullName = fullName, size = size)
                }
            }
        }

        // Badge appareil photo optionnel
        if (showEditBadge) {
            val badgeSize = (size.value * 0.35f).coerceIn(24f, 36f).dp
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 2.dp, y = 2.dp)
                    .size(badgeSize)
                    .clip(CircleShape)
                    .background(AcademicBluePrimary)
                    .border(1.5.dp, Color.White, CircleShape)
                    .clickable { onEditClick?.invoke() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.CameraAlt,
                    contentDescription = "Changer la photo",
                    tint = Color.White,
                    modifier = Modifier.size((badgeSize.value * 0.55f).dp)
                )
            }
        }
    }
}

@Composable
private fun StudentInitialsText(fullName: String?, size: Dp) {
    val initials = fullName
        ?.split(" ")
        ?.filter { it.isNotBlank() }
        ?.take(2)
        ?.mapNotNull { it.firstOrNull()?.uppercaseChar() }
        ?.joinToString("")

    Text(
        text = if (!initials.isNullOrBlank()) initials else "BF",
        color = Color.White,
        fontSize = (size.value * 0.32f).sp,
        fontWeight = FontWeight.Black
    )
}

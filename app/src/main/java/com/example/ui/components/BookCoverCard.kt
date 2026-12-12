package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.DocumentEntity
import com.example.ui.theme.*
import com.example.util.PdfThumbnailHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun PdfCoverView(
    document: DocumentEntity,
    modifier: Modifier = Modifier,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    showTopStartRatingBadge: Boolean = true,
    showBottomStartPdfBadge: Boolean = true,
    showBottomEndPageBadge: Boolean = true
) {
    val context = LocalContext.current
    val isDark = ThemeState.isDarkMode

    var currentBitmap by remember(document.id) {
        mutableStateOf<Bitmap?>(PdfThumbnailHelper.getFromMemory(document.id))
    }
    val initialLocalThumb = remember(document.id) {
        PdfThumbnailHelper.getLocalCoverFile(context, document.id)
    }
    val directCoilCoverUrl = remember(document.id, document.coverUrl) {
        val raw = document.coverUrl?.trim().orEmpty()
        raw.takeIf {
            it.startsWith("http://", ignoreCase = true) ||
                it.startsWith("https://", ignoreCase = true) ||
                (it.startsWith("/") && File(it).exists())
        }
    }

    // Garder un modèle stable tant que la vue est montée pour éviter le switch AsyncImage -> flicker
    var isResolvingLocal by remember(document.id) {
        mutableStateOf(currentBitmap == null && initialLocalThumb == null && directCoilCoverUrl == null)
    }
    var coilFailed by remember(document.id, directCoilCoverUrl) { mutableStateOf(false) }
    var coilLoading by remember(document.id, directCoilCoverUrl) { mutableStateOf(false) }

    LaunchedEffect(document.id, document.coverUrl, document.pdfUrl, document.imageUrisJson) {
        if (currentBitmap != null) return@LaunchedEffect

        if (initialLocalThumb != null || directCoilCoverUrl == null) {
            // Décodage mémoire rapide (ou extraction/téléchargement Firestore/Scan) sans double-modèle Coil
            val bmp = withContext(Dispatchers.IO) {
                PdfThumbnailHelper.loadCoverBitmapOrCreate(context, document)
            }
            if (bmp != null) {
                currentBitmap = bmp
            }
            isResolvingLocal = false
        } else {
            // URL HTTP directe : laisser Coil afficher sans interruption, et mettre en cache disque silencieusement en arrière-plan pour le mode hors-ligne
            withContext(Dispatchers.IO) {
                PdfThumbnailHelper.ensureCoverDownloadedAndSaved(context, document)
            }
        }
    }

    val placeholderBg = if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
            .background(placeholderBg),
        contentAlignment = Alignment.Center
    ) {
        val activeBmp = currentBitmap
        when {
            activeBmp != null -> {
                Image(
                    bitmap = activeBmp.asImageBitmap(),
                    contentDescription = "Page 1 du document ${document.title}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            directCoilCoverUrl != null && !coilFailed -> {
                val request = remember(document.id, directCoilCoverUrl) {
                    ImageRequest.Builder(context)
                        .data(directCoilCoverUrl)
                        .memoryCacheKey("cover_${document.id.trim()}")
                        .diskCacheKey("cover_${document.id.trim()}")
                        .crossfade(160)
                        .build()
                }
                if (coilLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(rememberShimmerBrush(isDark))
                    )
                }
                AsyncImage(
                    model = request,
                    contentDescription = "Page 1 du document ${document.title}",
                    contentScale = ContentScale.Crop,
                    onLoading = { coilLoading = true },
                    onSuccess = { coilLoading = false },
                    onError = {
                        coilLoading = false
                        coilFailed = true
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            isResolvingLocal -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(rememberShimmerBrush(isDark))
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Filled.PictureAsPdf,
                            contentDescription = null,
                            tint = SlateBluePrimary.copy(alpha = 0.6f),
                            modifier = Modifier.size(30.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Page 1", fontSize = 10.sp, color = SlateBluePrimary.copy(alpha = 0.8f), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Dégradé sombre pour les badges
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.40f)),
                        startY = 60f
                    )
                )
        )

        // Bouton favori
        if (onToggleFavorite != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(onClick = onToggleFavorite),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = "Favori",
                    tint = if (isFavorite) BibliobfRed else Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Badge Note Étoile (en haut à gauche) - Uniquement si le document a été évalué
        if (showTopStartRatingBadge && document.rating > 0f) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
                shape = RoundedCornerShape(6.dp),
                color = Color.Black.copy(alpha = 0.65f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = "Note",
                        tint = BibliobfYellow,
                        modifier = Modifier.size(10.dp)
                    )
                    Spacer(modifier = Modifier.width(2.5.dp))
                    Text(
                        text = String.format(java.util.Locale.US, "%.1f", document.rating),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }

        // Badge rouge PDF
        if (showBottomStartPdfBadge) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 8.dp, bottom = 8.dp),
                shape = RoundedCornerShape(4.dp),
                color = Color(0xFFDC2626)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PictureAsPdf,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(10.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("PDF", fontSize = 8.5.sp, fontWeight = FontWeight.Black, color = Color.White)
                }
            }
        }

        // Badge nombre de pages
        if (showBottomEndPageBadge && document.pageCount > 0) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 8.dp, bottom = 8.dp),
                shape = RoundedCornerShape(4.dp),
                color = Color.Black.copy(alpha = 0.65f)
            ) {
                Text(
                    text = "${document.pageCount} p.",
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookCoverCard(
    document: DocumentEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onDeleteDownload: (() -> Unit)? = null
) {
    val isDark = ThemeState.isDarkMode

    val cardBorder = when {
        isSelected -> BorderStroke(2.dp, ElectricBluePrimary)
        isSelectionMode -> BorderStroke(1.5.dp, if (isDark) SkyBlueLight.copy(alpha = 0.5f) else AcademicBluePrimary.copy(alpha = 0.5f))
        else -> BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder)
    }

    val cardBg = when {
        isSelected -> if (isDark) Color(0xFF1E293B).copy(alpha = 0.95f) else Color(0xFFE0F2FE)
        else -> if (isDark) DarkGlassSurface else LightGlassSurface
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .border(cardBorder, RoundedCornerShape(16.dp))
            .testTag("book_cover_card_${document.id}"),
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        shadowElevation = if (isSelected) 4.dp else (if (isDark) 0.dp else 2.5.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
            ) {
                PdfCoverView(
                    document = document,
                    modifier = Modifier.fillMaxSize(),
                    isFavorite = isFavorite,
                    onToggleFavorite = if (!isSelectionMode) onToggleFavorite else null
                )

                // Selection Checkbox Badge (Top-End)
                if (isSelectionMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) ElectricBluePrimary else Color.Black.copy(alpha = 0.6f))
                            .border(1.5.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Sélectionné",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else if (onDeleteDownload != null) {
                    // Small Delete Icon Button for Downloaded Documents
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFDC2626).copy(alpha = 0.85f))
                            .clickable { onDeleteDownload() }
                            .testTag("btn_delete_download_${document.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Supprimer le téléchargement",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(
                    text = com.example.util.PdfStorageManager.formatDisplayTitle(document),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 16.sp
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "${com.example.util.GradeMatcher.formatCompactGradeBadge(document.gradeLevel)} • ${document.subject}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isDark) SkyBlueLight else AcademicBluePrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(5.dp))
                // Ligne de statistiques : Note et Téléchargements
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (document.rating > 0f) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = "Note",
                                tint = BibliobfYellow,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = String.format(java.util.Locale.US, "%.1f/5", document.rating),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color(0xFFFDE047) else Color(0xFFB45309)
                            )
                        }
                    } else {
                        Text(
                            text = com.example.ui.i18n.AppStrings.t("common_not_rated"),
                            fontSize = 10.sp,
                            color = if (isDark) DarkTextTertiary else LightTextTertiary
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.FileDownload,
                            contentDescription = "Téléchargements",
                            tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "${document.downloadCount} ${com.example.ui.i18n.AppStrings.t("common_downloads_short")}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${document.fileSizeFormatted} • ${document.year}",
                        fontSize = 10.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                        maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (onDeleteDownload != null && !isSelectionMode) {
                        Text(
                            text = "Supprimer",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFEF4444),
                            modifier = Modifier.clickable { onDeleteDownload() }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CompactBookRowItem(
    document: DocumentEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onDeleteDownload: (() -> Unit)? = null
) {
    val isDark = ThemeState.isDarkMode

    val cardBorder = when {
        isSelected -> BorderStroke(2.dp, ElectricBluePrimary)
        isSelectionMode -> BorderStroke(1.5.dp, if (isDark) SkyBlueLight.copy(alpha = 0.5f) else AcademicBluePrimary.copy(alpha = 0.5f))
        else -> BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder)
    }

    val cardBg = when {
        isSelected -> if (isDark) Color(0xFF1E293B).copy(alpha = 0.95f) else Color(0xFFE0F2FE)
        else -> if (isDark) DarkGlassSurface else LightGlassSurface
    }

    Surface(
        modifier = modifier
            .width(135.dp)
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .border(cardBorder, RoundedCornerShape(14.dp))
            .testTag("compact_book_${document.id}"),
        shape = RoundedCornerShape(14.dp),
        color = cardBg,
        shadowElevation = if (isSelected) 4.dp else (if (isDark) 0.dp else 2.5.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
            ) {
                PdfCoverView(
                    document = document,
                    modifier = Modifier.fillMaxSize(),
                    isFavorite = isFavorite,
                    onToggleFavorite = if (!isSelectionMode) onToggleFavorite else null
                )

                // Selection Checkbox Badge
                if (isSelectionMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) ElectricBluePrimary else Color.Black.copy(alpha = 0.6f))
                            .border(1.5.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Sélectionné",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                } else if (onDeleteDownload != null) {
                    // Small Delete Icon Button for Downloaded Documents
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp)
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFDC2626).copy(alpha = 0.85f))
                            .clickable { onDeleteDownload() }
                            .testTag("btn_delete_download_${document.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Supprimer le téléchargement",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(
                    text = com.example.util.PdfStorageManager.formatDisplayTitle(document),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${com.example.util.GradeMatcher.formatCompactGradeBadge(document.gradeLevel)} • ${document.subject}",
                    fontSize = 9.5.sp,
                    color = if (isDark) SkyBlueLight else AcademicBluePrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                // Ligne de statistiques : Note et Téléchargements avec protection contre déformation
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (document.rating > 0f) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = "Note",
                                tint = BibliobfYellow,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = String.format(java.util.Locale.US, "%.1f", document.rating),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color(0xFFFDE047) else Color(0xFFB45309),
                                maxLines = 1
                            )
                        }
                    } else {
                        Text(
                            text = "Non noté",
                            fontSize = 8.5.sp,
                            color = if (isDark) DarkTextTertiary else LightTextTertiary,
                            maxLines = 1,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FileDownload,
                            contentDescription = "Téléchargements",
                            tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = "${document.downloadCount}",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary,
                            maxLines = 1
                        )
                    }
                }
                val isScannedDoc = document.imageUrisJson != null || document.id.startsWith("doc_scan_")
                val formattedSubtitle = remember(document.publicationDateMillis, isScannedDoc, document.year, document.fileSizeFormatted) {
                    if (isScannedDoc) {
                        val sdf = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.FRANCE)
                        sdf.format(java.util.Date(document.publicationDateMillis))
                    } else {
                        "${document.fileSizeFormatted} • ${document.year}"
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formattedSubtitle,
                        fontSize = 8.5.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                        maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (onDeleteDownload != null && !isSelectionMode) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Supprimer",
                            tint = Color(0xFFEF4444),
                            modifier = Modifier
                                .size(13.dp)
                                .clickable { onDeleteDownload() }
                        )
                    }
                }
            }
        }
    }
}

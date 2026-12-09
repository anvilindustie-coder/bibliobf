package com.example.ui.screens.learn

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AstuceEntity
import com.example.data.seed.AstucesCategories
import com.example.data.seed.parseRichAstuceContent
import com.example.ui.theme.*
import com.example.util.HapticHelper
import com.example.util.SafePdfRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream

/**
 * Lecteur d'astuce optimisé pour mobile :
 * - En-tête clair avec niveau scolaire, catégorie et durée
 * - Plusieurs visuels compacts intégrés sans remplir tout l'écran
 * - Structure pédagogique complète : Introduction, Objectifs, Résumé, Étapes détaillées, Erreurs à éviter et Conclusion
 */
@Composable
fun AstuceNativeReaderView(
    astuce: AstuceEntity,
    onBack: () -> Unit,
    onToggleFavorite: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val isDark = ThemeState.isDarkMode
    var isFav by remember(astuce.id) { mutableStateOf(astuce.isFavorite) }

    val richContent = remember(astuce.stepsJson) {
        parseRichAstuceContent(astuce.stepsJson)
    }
    val keyPoints = remember(astuce.keyPointsJson) {
        parseJsonStringList(astuce.keyPointsJson)
    }
    val categoryMeta = remember(astuce.category) {
        AstucesCategories.findMeta(astuce.category)
    }
    val accentColor = remember(categoryMeta) {
        Color(categoryMeta?.accentHex ?: 0xFF0284C7L)
    }

    val pdfFile = remember(astuce.pdfUri) {
        resolvePdfFile(context, astuce.pdfUri)
    }
    var pdfBitmaps by remember(pdfFile) { mutableStateOf<List<Bitmap>>(emptyList()) }
    var isRenderingPdf by remember(pdfFile) { mutableStateOf(pdfFile != null) }

    LaunchedEffect(pdfFile) {
        if (pdfFile != null && pdfFile.exists()) {
            withContext(Dispatchers.IO) {
                try {
                    val safeRenderer = SafePdfRenderer.open(pdfFile)
                    if (safeRenderer != null) {
                        val bmps = mutableListOf<Bitmap>()
                        for (i in 0 until safeRenderer.pageCount) {
                            safeRenderer.renderPage(i, targetDensityWidth = 1080)?.let { bmps.add(it) }
                        }
                        pdfBitmaps = bmps
                    }
                } catch (_: Exception) {
                } finally {
                    isRenderingPdf = false
                }
            }
        } else {
            isRenderingPdf = false
        }
    }

    val bgColor = if (isDark) DarkBackground else LightBackground
    val cardBg = if (isDark) DarkGlassSurfaceCard else Color.White
    val textPrimary = if (isDark) DarkTextPrimary else LightTextPrimary
    val textSecondary = if (isDark) DarkTextSecondary else LightTextSecondary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    HapticHelper.performClick(context)
                    onBack()
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(cardBg)
                    .testTag("astuce_reader_back_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Retour aux astuces",
                    tint = textPrimary
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = categoryMeta?.shortTitle ?: astuce.category,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = textPrimary
                    ),
                    maxLines = 1
                )
                Text(
                    text = astuce.gradeLevel,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = textSecondary,
                        fontSize = 11.5.sp
                    ),
                    maxLines = 1
                )
            }

            IconButton(
                onClick = {
                    HapticHelper.performClick(context)
                    isFav = !isFav
                    onToggleFavorite(isFav)
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(cardBg)
            ) {
                Icon(
                    imageVector = if (isFav) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = if (isFav) "Retirer des favoris" else "Ajouter aux favoris",
                    tint = if (isFav) accentColor else textSecondary
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Titre + En-tête compact + Badges
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = cardBg,
                    tonalElevation = 1.dp,
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = accentColor.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = astuce.category,
                                    color = accentColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)
                            ) {
                                Text(
                                    text = "${astuce.readingTimeMinutes} min • ${astuce.difficultyLevel}",
                                    color = textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Text(
                            text = astuce.title,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                color = textPrimary,
                                fontSize = 20.sp,
                                lineHeight = 26.sp
                            )
                        )

                        if (astuce.subtitle.isNotBlank()) {
                            Text(
                                text = astuce.subtitle,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = textSecondary,
                                    lineHeight = 20.sp
                                )
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isDark) Color(0xFF122C26) else Color(0xFFECFDF5)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.School,
                                    contentDescription = null,
                                    tint = Color(0xFF16A34A),
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Public concerné : ${astuce.gradeLevel}",
                                    color = if (isDark) Color(0xFF86EFAC) else Color(0xFF166534),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        // Première scène visuelle compacte (ne remplit pas tout l'écran)
                        if (!astuce.thumbnailUri.isNullOrBlank()) {
                            AstuceInlineIllustration(
                                uri = astuce.thumbnailUri,
                                caption = richContent.heroCaption.takeIf { it.isNotBlank() },
                                contentDescription = astuce.title,
                                maxHeight = 166.dp
                            )
                        }
                    }
                }
            }

            // Document joint éventuel (ajout manuel)
            if (pdfBitmaps.isNotEmpty()) {
                items(pdfBitmaps.indices.toList()) { pageIdx ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color.White,
                        shadowElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Image(
                            bitmap = pdfBitmaps[pageIdx].asImageBitmap(),
                            contentDescription = "Page ${pageIdx + 1}",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else if (isRenderingPdf) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = accentColor)
                    }
                }
            } else {
                // 2. Introduction (le problème rencontré)
                if (richContent.introduction.isNotBlank()) {
                    item {
                        ReaderSectionCard(
                            title = "Pourquoi cette méthode change tout",
                            icon = Icons.Filled.Psychology,
                            accent = accentColor,
                            containerColor = cardBg,
                            titleColor = textPrimary
                        ) {
                            Text(
                                text = richContent.introduction,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = textPrimary.copy(alpha = 0.9f),
                                    lineHeight = 22.sp
                                )
                            )
                        }
                    }
                }

                // 3. Objectifs de l'astuce
                if (richContent.objectives.isNotEmpty()) {
                    item {
                        ReaderSectionCard(
                            title = "Objectifs à atteindre",
                            icon = Icons.Filled.TrackChanges,
                            accent = Color(0xFF0284C7),
                            containerColor = if (isDark) Color(0xFF132238) else Color(0xFFE0F2FE),
                            titleColor = if (isDark) Color(0xFFE0F2FE) else Color(0xFF0C4A6E)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                richContent.objectives.forEach { obj ->
                                    Row(verticalAlignment = Alignment.Top) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = Color(0xFF0284C7),
                                            modifier = Modifier
                                                .size(18.dp)
                                                .padding(top = 2.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = obj,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                color = if (isDark) Color(0xFFCBD5E1) else Color(0xFF0F172A),
                                                lineHeight = 20.sp
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. Résumé du thème / article & points essentiels
                if (astuce.contentSummary.isNotBlank() || keyPoints.isNotEmpty()) {
                    item {
                        ReaderSectionCard(
                            title = "Résumé & points essentiels",
                            icon = Icons.Filled.AutoStories,
                            accent = Color(0xFF4F46E5),
                            containerColor = if (isDark) Color(0xFF1D1E38) else Color(0xFFEEF2FF),
                            titleColor = if (isDark) Color(0xFFE0E7FF) else Color(0xFF1E1B4B)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (astuce.contentSummary.isNotBlank()) {
                                    Text(
                                        text = astuce.contentSummary,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = if (isDark) Color(0xFFCBD5E1) else Color(0xFF1E293B),
                                            lineHeight = 22.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    )
                                }
                                keyPoints.forEach { point ->
                                    Row(verticalAlignment = Alignment.Top) {
                                        Box(
                                            modifier = Modifier
                                                .padding(top = 7.dp)
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF4F46E5))
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = point,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                color = if (isDark) Color(0xFFE2E8F0) else Color(0xFF334155),
                                                lineHeight = 20.sp
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 5. Étapes pratiques et conseils détaillés (+ visuels intégrés)
                if (richContent.steps.isNotEmpty()) {
                    item {
                        Text(
                            text = "Étapes pratiques et conseils détaillés",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = textPrimary,
                                fontSize = 17.sp
                            ),
                            modifier = Modifier.padding(top = 4.dp, start = 2.dp)
                        )
                    }

                    items(richContent.steps.indices.toList()) { idx ->
                        val step = richContent.steps[idx]
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = cardBg,
                            tonalElevation = 1.dp,
                            shadowElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(accentColor),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${idx + 1}",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = step.title,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = textPrimary,
                                            fontSize = 15.5.sp,
                                            lineHeight = 20.sp
                                        )
                                    )
                                }

                                Text(
                                    text = step.description,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = textSecondary,
                                        lineHeight = 22.sp
                                    )
                                )

                                // Visuel compact intégré au cœur de l'étape
                                if (!step.imageUri.isNullOrBlank()) {
                                    AstuceInlineIllustration(
                                        uri = step.imageUri,
                                        caption = step.imageCaption,
                                        contentDescription = step.title,
                                        maxHeight = 158.dp
                                    )
                                }
                            }
                        }
                    }
                }

                // 6. Erreurs à éviter
                if (richContent.mistakesToAvoid.isNotEmpty()) {
                    item {
                        ReaderSectionCard(
                            title = "Erreurs fréquentes à éviter",
                            icon = Icons.Filled.WarningAmber,
                            accent = Color(0xFFDC2626),
                            containerColor = if (isDark) Color(0xFF2D1920) else Color(0xFFFEF2F2),
                            titleColor = if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                richContent.mistakesToAvoid.forEach { err ->
                                    Row(verticalAlignment = Alignment.Top) {
                                        Icon(
                                            imageVector = Icons.Filled.Cancel,
                                            contentDescription = null,
                                            tint = Color(0xFFDC2626),
                                            modifier = Modifier
                                                .size(17.dp)
                                                .padding(top = 2.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = err,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                color = if (isDark) Color(0xFFFEE2E2) else Color(0xFF7F1D1D),
                                                lineHeight = 20.sp
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 7. Conclusion & Conseil à retenir
                if (richContent.conclusion.isNotBlank() || astuce.bonusTip.isNotBlank()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (isDark) Color(0xFF2B2112) else Color(0xFFFEF3C7),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    if (isDark) Color(0xFF78350F) else Color(0xFFFDE68A),
                                    RoundedCornerShape(20.dp)
                                )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.EmojiObjects,
                                        contentDescription = null,
                                        tint = Color(0xFFD97706),
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Conclusion & conseil à retenir",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = if (isDark) Color(0xFFFCD34D) else Color(0xFF92400E),
                                            fontSize = 15.sp
                                        )
                                    )
                                }

                                if (richContent.conclusion.isNotBlank()) {
                                    Text(
                                        text = richContent.conclusion,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = if (isDark) Color(0xFFFEF3C7) else Color(0xFF78350F),
                                            lineHeight = 21.sp
                                        )
                                    )
                                }

                                if (astuce.bonusTip.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isDark) Color(0xFF3F2E14) else Color.White.copy(alpha = 0.8f)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Star,
                                                contentDescription = null,
                                                tint = Color(0xFFF59E0B),
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = astuce.bonusTip,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isDark) Color.White else Color(0xFF78350F),
                                                    lineHeight = 19.sp
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bouton Favori en bas de lecture
            item {
                Button(
                    onClick = {
                        HapticHelper.performClick(context)
                        isFav = !isFav
                        onToggleFavorite(isFav)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isFav) Color(0xFF334155) else accentColor
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Icon(
                        imageVector = if (isFav) Icons.Filled.BookmarkAdded else Icons.Filled.Bookmark,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isFav) "Enregistré dans mes favoris" else "Ajouter aux favoris",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    containerColor: Color,
    titleColor: Color,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(21.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = titleColor,
                        fontSize = 15.5.sp
                    )
                )
            }
            content()
        }
    }
}

private fun parseJsonStringList(jsonStr: String): List<String> {
    if (jsonStr.isBlank()) return emptyList()
    return try {
        val arr = JSONArray(jsonStr)
        buildList {
            for (i in 0 until arr.length()) {
                val v = arr.optString(i, "").trim()
                if (v.isNotBlank()) add(v)
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun resolvePdfFile(context: Context, uriString: String?): File? {
    if (uriString.isNullOrBlank()) return null
    return try {
        when {
            uriString.startsWith("file://") || uriString.startsWith("/") -> {
                File(uriString.removePrefix("file://")).takeIf { it.exists() }
            }
            uriString.startsWith("content://") -> {
                val uri = Uri.parse(uriString)
                val dir = File(context.cacheDir, "astuces_cache").apply { if (!exists()) mkdirs() }
                val tempFile = File(dir, "astuce_${System.currentTimeMillis()}.pdf")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempFile).use { output -> input.copyTo(output) }
                }
                tempFile.takeIf { it.exists() }
            }
            else -> File(context.filesDir, uriString).takeIf { it.exists() }
        }
    } catch (_: Exception) {
        null
    }
}

package com.example.ui.screens.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DocumentEntity
import com.example.ui.components.PdfCoverView
import com.example.ui.theme.*

/**
 * Palette distinctive par matière scolaire pour guider immédiatement l'œil de l'élève.
 */
fun getSubjectAccentColor(subject: String): Color {
    val s = subject.lowercase()
    return when {
        s.contains("math") -> Color(0xFF0284C7) // Sky / Deep Blue
        s.contains("physique") || s.contains("chimie") || s == "pc" -> Color(0xFFD97706) // Ambre / Orange
        s.contains("svt") || s.contains("biolog") || s.contains("vie") -> Color(0xFF059669) // Émeraude
        s.contains("français") || s.contains("francais") || s.contains("littérat") || s.contains("roman") -> Color(0xFF16A34A) // Vert forêt
        s.contains("philo") -> Color(0xFF7C3AED) // Violet
        s.contains("histoire") || s.contains("géo") -> Color(0xFFEA580C) // Mandarine
        s.contains("anglais") || s.contains("english") -> Color(0xFF2563EB) // Bleu roi
        s.contains("allemand") -> Color(0xFFB45309) // Cuivre
        s.contains("électro") || s.contains("techniq") || s.contains("mécaniq") || s.contains("génie") -> Color(0xFF0D9488) // Turquoise
        s.contains("compta") || s.contains("écono") -> Color(0xFF047857) // Vert financier
        else -> Color(0xFF0EA5E9)
    }
}

/**
 * Grande carte vedette « Coup de projecteur » personnalisée pour la classe de l'élève.
 */
@Composable
fun FeaturedDocumentHeroCard(
    document: DocumentEntity,
    userGrade: String,
    onOpenDoc: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = ThemeState.isDarkMode
    val subjectColor = getSubjectAccentColor(document.subject)

    val gradientBrush = Brush.linearGradient(
        colors = if (isDark) {
            listOf(
                Color(0xFF0F172A),
                Color(0xFF1E293B),
                subjectColor.copy(alpha = 0.15f)
            )
        } else {
            listOf(
                Color(0xFFF0F9FF),
                Color(0xFFFFFFFF),
                subjectColor.copy(alpha = 0.08f)
            )
        }
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpenDoc)
            .border(
                BorderStroke(
                    1.2.dp,
                    if (isDark) subjectColor.copy(alpha = 0.4f) else subjectColor.copy(alpha = 0.35f)
                ),
                RoundedCornerShape(18.dp)
            )
            .testTag("featured_hero_card_${document.id}"),
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent,
        shadowElevation = if (isDark) 0.dp else 3.dp
    ) {
        Box(modifier = Modifier.background(gradientBrush)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                // Header badge row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFF59E0B).copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = Color(0xFFF59E0B),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = "SUGGESTION PHARE RÉVISION",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.4.sp,
                            color = if (isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = subjectColor.copy(alpha = 0.15f),
                        border = BorderStroke(0.8.dp, subjectColor.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = "Spécial $userGrade",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = subjectColor,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Core content row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Miniature de couverture
                    Box(
                        modifier = Modifier
                            .width(88.dp)
                            .height(122.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                1.dp,
                                if (isDark) DarkGlassBorder else Color(0xFFE2E8F0),
                                RoundedCornerShape(12.dp)
                            )
                    ) {
                        PdfCoverView(
                            document = document,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Spacer(modifier = Modifier.width(13.dp))

                    // Infos du document
                    Column(
                        modifier = Modifier.weight(1f)
                    ) {
                        // Badge de matière & type
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = subjectColor.copy(alpha = 0.15f)
                            ) {
                                Text(
                                    text = document.subject,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = subjectColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            val docTypeLabel = if (document.docType.isNotBlank()) document.docType else "Document"
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (isDark) Color(0x33334155) else Color(0xFFF1F5F9)
                            ) {
                                Text(
                                    text = docTypeLabel,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                    maxLines = 1
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = com.example.util.PdfStorageManager.formatDisplayTitle(document),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 18.sp
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        val authorOrYear = if (document.authorName.isNotBlank() && !document.authorName.contains("admin", ignoreCase = true)) {
                            "${document.authorName} • ${document.year}"
                        } else {
                            "Programme officiel BF • ${document.year}"
                        }
                        Text(
                            text = authorOrYear,
                            fontSize = 10.5.sp,
                            color = if (isDark) DarkTextTertiary else LightTextTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        // Meta details
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (document.rating > 0f) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.Star,
                                        contentDescription = null,
                                        tint = Color(0xFFF59E0B),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = String.format(java.util.Locale.US, "%.1f", document.rating),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) Color(0xFFFDE047) else Color(0xFFB45309)
                                    )
                                }
                            }

                            Text(
                                text = "${document.pageCount} pages",
                                fontSize = 10.5.sp,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                fontWeight = FontWeight.Medium
                            )

                            Text(
                                text = document.fileSizeFormatted,
                                fontSize = 10.5.sp,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Bouton d'action direct
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = subjectColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenDoc)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 9.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MenuBook,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Consulter et réviser ce document",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Carte de suggestion riche présentée dans le flux vertical de l'accueil.
 * Lisible, informative, avec couverture, métadonnées complètes et bouton d'action.
 */
@Composable
fun SuggestedDocumentCard(
    document: DocumentEntity,
    onClick: () -> Unit,
    onReadClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = ThemeState.isDarkMode
    val subjectColor = getSubjectAccentColor(document.subject)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .border(
                BorderStroke(
                    1.dp,
                    if (isDark) DarkGlassBorder else LightGlassBorder
                ),
                RoundedCornerShape(16.dp)
            )
            .testTag("suggested_doc_card_${document.id}"),
        shape = RoundedCornerShape(16.dp),
        color = if (isDark) DarkGlassSurface else LightGlassSurface,
        shadowElevation = if (isDark) 0.dp else 1.5.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Miniature de couverture à gauche
            Box(
                modifier = Modifier
                    .width(80.dp)
                    .height(110.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(
                        0.8.dp,
                        if (isDark) DarkGlassBorder else Color(0xFFCBD5E1),
                        RoundedCornerShape(10.dp)
                    )
            ) {
                PdfCoverView(
                    document = document,
                    modifier = Modifier.fillMaxSize(),
                    showBottomEndPageBadge = false
                )

                // Badge de format / pages au pied de l'image
                Surface(
                    shape = RoundedCornerShape(topStart = 6.dp),
                    color = Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier.align(Alignment.BottomEnd)
                ) {
                    Text(
                        text = "${document.pageCount} p.",
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.5.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Colonne de détails à droite
            Column(
                modifier = Modifier.weight(1f)
            ) {
                // Badges matière et classe
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = subjectColor.copy(alpha = 0.15f),
                        border = BorderStroke(0.6.dp, subjectColor.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = document.subject,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = subjectColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isDark) Color(0x331E293B) else Color(0xFFF1F5F9),
                        modifier = Modifier.widthIn(max = 120.dp)
                    ) {
                        Text(
                            text = com.example.util.GradeMatcher.formatCompactGradeBadge(document.gradeLevel),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (document.docType.isNotBlank() && !document.docType.equals("Livre", ignoreCase = true)) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (document.docType.contains("Corrigé", ignoreCase = true)) {
                                Color(0xFF10B981).copy(alpha = 0.15f)
                            } else {
                                if (isDark) Color(0x2238BDF8) else Color(0x150EA5E9)
                            }
                        ) {
                            Text(
                                text = document.docType,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (document.docType.contains("Corrigé", ignoreCase = true)) {
                                    Color(0xFF10B981)
                                } else {
                                    if (isDark) SkyBlueLight else AcademicBluePrimary
                                },
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(5.dp))

                // Titre
                Text(
                    text = com.example.util.PdfStorageManager.formatDisplayTitle(document),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 17.sp
                )

                Spacer(modifier = Modifier.height(3.dp))

                // Établissement ou Source
                val isScanned = document.imageUrisJson != null || document.id.startsWith("doc_scan_")
                val authorInfo = when {
                    isScanned -> "Épreuve scannée de lycée • ${document.year}"
                    document.authorName.isNotBlank() && !document.authorName.contains("admin", ignoreCase = true) -> "${document.authorName} • ${document.year}"
                    else -> "Fascicule officiel Faso • ${document.year}"
                }
                Text(
                    text = authorInfo,
                    fontSize = 10.sp,
                    color = if (isDark) DarkTextTertiary else LightTextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Ligne stats et bouton d'action
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (document.rating > 0f) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Star,
                                    contentDescription = null,
                                    tint = Color(0xFFF59E0B),
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(2.5.dp))
                                Text(
                                    text = String.format(java.util.Locale.US, "%.1f", document.rating),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDark) Color(0xFFFDE047) else Color(0xFFB45309)
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.FileDownload,
                                contentDescription = null,
                                tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "${document.downloadCount}",
                                fontSize = 10.sp,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Text(
                            text = document.fileSizeFormatted,
                            fontSize = 9.5.sp,
                            color = if (isDark) DarkTextTertiary else LightTextTertiary
                        )
                    }

                    // Bouton Ouvrir / Consulter
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isDark) Color(0xFF1E293B) else Color(0xFFE0F2FE),
                        border = BorderStroke(0.7.dp, if (isDark) DarkGlassBorder else Color(0xFFBAE6FD)),
                        modifier = Modifier.clickable {
                            if (onReadClick != null) onReadClick() else onClick()
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Consulter",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) SkyBlueLight else AcademicBluePrimary
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Chip interactif pour filtrer les suggestions de documents par sous-catégorie.
 */
@Composable
fun SuggestionCategoryPill(
    label: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val isDark = ThemeState.isDarkMode

    val bgColor by animateColorAsState(
        targetValue = if (isSelected) {
            AcademicBluePrimary
        } else {
            if (isDark) DarkGlassSurface else LightGlassSurface
        },
        animationSpec = tween(180),
        label = "sugg_pill_bg"
    )

    val contentColor by animateColorAsState(
        targetValue = if (isSelected) {
            Color.White
        } else {
            if (isDark) DarkTextSecondary else LightTextSecondary
        },
        animationSpec = tween(180),
        label = "sugg_pill_content"
    )

    val borderColor by animateColorAsState(
        targetValue = if (isSelected) {
            AcademicBluePrimary
        } else {
            if (isDark) DarkGlassBorder else LightGlassBorder
        },
        animationSpec = tween(180),
        label = "sugg_pill_border"
    )

    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .border(BorderStroke(1.dp, borderColor), RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        shadowElevation = if (isSelected && !isDark) 2.dp else 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                color = contentColor
            )
        }
    }
}

/**
 * Carte compacte en grille (2 éléments par ligne) pour afficher un maximum de suggestions.
 */
@Composable
fun CompactGridSuggestedCard(
    document: DocumentEntity,
    onClick: () -> Unit,
    onReadClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = ThemeState.isDarkMode
    val subjectColor = getSubjectAccentColor(document.subject)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .border(
                BorderStroke(
                    1.dp,
                    if (isDark) DarkGlassBorder else LightGlassBorder
                ),
                RoundedCornerShape(14.dp)
            )
            .testTag("compact_suggested_card_${document.id}"),
        shape = RoundedCornerShape(14.dp),
        color = if (isDark) DarkGlassSurface else LightGlassSurface,
        shadowElevation = if (isDark) 0.dp else 1.5.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            // Couverture élégante en haut
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
                    .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                    .background(if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9))
            ) {
                PdfCoverView(
                    document = document,
                    modifier = Modifier.fillMaxSize(),
                    showTopStartRatingBadge = false
                )

                // Badge classe / niveau en haut à gauche (compact, une seule ligne, sans chevauchement)
                Surface(
                    shape = RoundedCornerShape(bottomEnd = 8.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .widthIn(max = 104.dp)
                ) {
                    Text(
                        text = com.example.util.GradeMatcher.formatCompactGradeBadge(document.gradeLevel),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                // Badge note étoile en haut à droite si noté (aucun chevauchement avec PDF / pages en bas)
                if (document.rating > 0f) {
                    Surface(
                        shape = RoundedCornerShape(bottomStart = 8.dp),
                        color = Color.Black.copy(alpha = 0.7f),
                        modifier = Modifier.align(Alignment.TopEnd)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(10.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = String.format(java.util.Locale.US, "%.1f", document.rating),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            // Détails du document en bas
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 9.dp, vertical = 8.dp)
            ) {
                // Badge matière
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = subjectColor.copy(alpha = 0.14f),
                    border = BorderStroke(0.5.dp, subjectColor.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = document.subject,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = subjectColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Titre du document (2 lignes max, sans suffixe .pdf technique)
                Text(
                    text = com.example.util.PdfStorageManager.formatDisplayTitle(document),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 15.sp
                )

                Spacer(modifier = Modifier.height(4.dp))

                // Auteur ou type
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (document.authorName.isNotBlank()) document.authorName else document.docType,
                        fontSize = 10.sp,
                        color = if (isDark) DarkTextTertiary else LightTextTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (document.pageCount > 0) {
                        Text(
                            text = "${document.pageCount} p.",
                            fontSize = 9.5.sp,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

package com.example.ui.components

import android.graphics.Bitmap
import com.example.util.HapticHelper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DocumentEntity
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.PdfStorageManager
import com.example.util.PdfThumbnailHelper
import coil.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// =========================================================================
// 1. PROFESSIONAL ARCHITECTURAL BACKGROUND
// =========================================================================
@Composable
fun LiquidGlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = ThemeState.isDarkMode

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (isDark) DarkBackground else LightBackground)
    ) {
        content()
    }
}

// =========================================================================
// 2. LIQUID GLASS SURFACE / CARD (CLEAN & DEFINED)
// =========================================================================
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    borderGlowColor: Color = if (ThemeState.isDarkMode) DarkGlassBorder else LightGlassBorder,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = ThemeState.isDarkMode
    val highContrast = ThemeState.highContrast
    val largeTouch = ThemeState.largeTouchTargets
    val shape = RoundedCornerShape(cornerRadius)

    val borderWidth = if (highContrast) 1.8.dp else 1.dp
    val borderColor = when {
        highContrast && isDark -> Color.White.copy(alpha = 0.85f)
        highContrast && !isDark -> Color(0xFF0F172A)
        else -> if (isDark) DarkGlassBorder else LightGlassBorder
    }
    val surfaceColor = when {
        highContrast && isDark -> Color(0xFF0B1120)
        highContrast && !isDark -> Color.White
        else -> if (isDark) DarkGlassSurface else LightGlassSurface
    }

    val sizedModifier = if (onClick != null && largeTouch) {
        modifier.defaultMinSize(minHeight = 56.dp)
    } else {
        modifier
    }

    val baseModifier = if (onClick != null) {
        sizedModifier
            .clip(shape)
            .clickable(onClick = onClick)
    } else {
        sizedModifier.clip(shape)
    }

    Surface(
        modifier = baseModifier
            .border(
                BorderStroke(borderWidth, borderColor),
                shape = shape
            ),
        shape = shape,
        color = surfaceColor,
        shadowElevation = if (isDark || highContrast) 0.dp else 2.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp)
        ) {
            content()
        }
    }
}

// =========================================================================
// 3. REACTIVE & ANIMATED BOTTOM NAVIGATION DOCK
// =========================================================================
@Composable
fun BibliobfBottomBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit
) {
    val isDark = ThemeState.isDarkMode

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .heightIn(min = 64.dp)
                .testTag("bibliobf_bottom_bar"),
            shape = RoundedCornerShape(24.dp),
            color = if (isDark) Color(0xEE1E293B) else Color(0xF7FFFFFF),
            border = BorderStroke(
                width = 1.dp,
                color = if (isDark) Color(0x3338BDF8) else Color(0x220284C7)
            ),
            shadowElevation = 14.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val context = LocalContext.current
                val isHome = currentRoute == "home" || currentRoute == null
                val isLib = currentRoute == "library" || currentRoute?.startsWith("library") == true
                val isLearn = currentRoute == "learn" || currentRoute?.startsWith("learn") == true
                val isProf = currentRoute == "profile" || currentRoute?.startsWith("profile") == true

                BottomNavGlassItem(
                    title = AppStrings.t("nav_home"),
                    icon = Icons.Filled.Home,
                    unselectedIcon = Icons.Outlined.Home,
                    isSelected = isHome,
                    onClick = {
                        HapticHelper.performClick(context)
                        onNavigate("home")
                    },
                    testTag = "nav_home",
                    modifier = Modifier.weight(1f)
                )

                BottomNavGlassItem(
                    title = AppStrings.t("nav_library"),
                    icon = Icons.Filled.CollectionsBookmark,
                    unselectedIcon = Icons.Outlined.CollectionsBookmark,
                    isSelected = isLib,
                    onClick = {
                        HapticHelper.performClick(context)
                        onNavigate("library")
                    },
                    testTag = "nav_library",
                    modifier = Modifier.weight(1f)
                )

                // Center Animated Action Button
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF38BDF8), Color(0xFF0EA5E9))
                            )
                        )
                        .clickable {
                            HapticHelper.performClick(context)
                            onNavigate("upload")
                        }
                        .testTag("nav_add_document"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = AppStrings.t("action_share"),
                        tint = Color.White,
                        modifier = Modifier.size(23.dp)
                    )
                }

                BottomNavGlassItem(
                    title = AppStrings.t("nav_learn"),
                    icon = Icons.Filled.School,
                    unselectedIcon = Icons.Outlined.School,
                    isSelected = isLearn,
                    onClick = {
                        HapticHelper.performClick(context)
                        onNavigate("learn")
                    },
                    testTag = "nav_learn",
                    modifier = Modifier.weight(1f)
                )

                BottomNavGlassItem(
                    title = AppStrings.t("nav_profile"),
                    icon = Icons.Filled.Person,
                    unselectedIcon = Icons.Outlined.Person,
                    isSelected = isProf,
                    onClick = {
                        HapticHelper.performClick(context)
                        onNavigate("profile")
                    },
                    testTag = "nav_profile",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun BibliobfNavigationRail(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = ThemeState.isDarkMode
    val context = LocalContext.current
    val isHome = currentRoute == "home" || currentRoute == null
    val isLib = currentRoute == "library" || currentRoute?.startsWith("library") == true
    val isLearn = currentRoute == "learn" || currentRoute?.startsWith("learn") == true
    val isProf = currentRoute == "profile" || currentRoute?.startsWith("profile") == true

    Surface(
        modifier = modifier
            .fillMaxHeight()
            .width(84.dp)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 10.dp, top = 12.dp, bottom = 12.dp)
            .testTag("bibliobf_navigation_rail"),
        shape = RoundedCornerShape(24.dp),
        color = if (isDark) Color(0xEE1E293B) else Color(0xF7FFFFFF),
        border = BorderStroke(
            width = 1.dp,
            color = if (isDark) Color(0x3338BDF8) else Color(0x220284C7)
        ),
        shadowElevation = 10.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 14.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
        ) {
            BottomNavGlassItem(
                title = AppStrings.t("nav_home"),
                icon = Icons.Filled.Home,
                unselectedIcon = Icons.Outlined.Home,
                isSelected = isHome,
                onClick = {
                    HapticHelper.performClick(context)
                    onNavigate("home")
                },
                testTag = "rail_nav_home",
                modifier = Modifier.fillMaxWidth()
            )

            BottomNavGlassItem(
                title = AppStrings.t("nav_library"),
                icon = Icons.Filled.CollectionsBookmark,
                unselectedIcon = Icons.Outlined.CollectionsBookmark,
                isSelected = isLib,
                onClick = {
                    HapticHelper.performClick(context)
                    onNavigate("library")
                },
                testTag = "rail_nav_library",
                modifier = Modifier.fillMaxWidth()
            )

            Box(
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF38BDF8), Color(0xFF0EA5E9))
                        )
                    )
                    .clickable {
                        HapticHelper.performClick(context)
                        onNavigate("upload")
                    }
                    .testTag("rail_nav_add_document"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = AppStrings.t("action_share"),
                    tint = Color.White,
                    modifier = Modifier.size(23.dp)
                )
            }

            BottomNavGlassItem(
                title = AppStrings.t("nav_learn"),
                icon = Icons.Filled.School,
                unselectedIcon = Icons.Outlined.School,
                isSelected = isLearn,
                onClick = {
                    HapticHelper.performClick(context)
                    onNavigate("learn")
                },
                testTag = "rail_nav_learn",
                modifier = Modifier.fillMaxWidth()
            )

            BottomNavGlassItem(
                title = AppStrings.t("nav_profile"),
                icon = Icons.Filled.Person,
                unselectedIcon = Icons.Outlined.Person,
                isSelected = isProf,
                onClick = {
                    HapticHelper.performClick(context)
                    onNavigate("profile")
                },
                testTag = "rail_nav_profile",
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun BottomNavGlassItem(
    title: String,
    icon: ImageVector,
    unselectedIcon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val isDark = ThemeState.isDarkMode

    val animDuration = if (ThemeState.reduceAnimations) 0 else 140

    // Snappy transitions for instant, lag-free dock navigation
    val scale by animateFloatAsState(
        targetValue = if (isSelected && !ThemeState.reduceAnimations) 1.10f else 1.0f,
        animationSpec = tween(durationMillis = animDuration),
        label = "tab_scale"
    )

    val contentColor by animateColorAsState(
        targetValue = if (isSelected) {
            if (isDark) Color(0xFF38BDF8) else Color(0xFF0EA5E9)
        } else {
            if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
        },
        animationSpec = tween(durationMillis = animDuration),
        label = "tab_color"
    )

    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 52.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 4.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(
                    if (isSelected) {
                        if (isDark) Color(0xFF1E293B) else Color(0xFFEFF6FF)
                    } else {
                        Color.Transparent
                    }
                )
                .padding(horizontal = 10.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isSelected) icon else unselectedIcon,
                contentDescription = title,
                tint = contentColor,
                modifier = Modifier
                    .size(20.dp)
                    .scale(scale)
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = title,
            fontSize = 9.5.sp,
            letterSpacing = (-0.2).sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// =========================================================================
// 4. DOCUMENT GLASS CARD
// =========================================================================
@Composable
fun DocumentCard(
    document: DocumentEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showReadingProgress: Float? = null,
    onQuickRead: (() -> Unit)? = null
) {
    val isDark = ThemeState.isDarkMode
    val context = LocalContext.current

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
    var isResolvingLocal by remember(document.id) {
        mutableStateOf(currentBitmap == null && initialLocalThumb == null && directCoilCoverUrl == null)
    }
    var coverLoadFailed by remember(document.id, directCoilCoverUrl) { mutableStateOf(false) }

    LaunchedEffect(document.id, document.coverUrl, document.pdfUrl, document.imageUrisJson) {
        if (currentBitmap != null) return@LaunchedEffect
        if (initialLocalThumb != null || directCoilCoverUrl == null) {
            val bmp = withContext(Dispatchers.IO) {
                PdfThumbnailHelper.loadCoverBitmapOrCreate(context, document)
            }
            if (bmp != null) {
                currentBitmap = bmp
            }
            isResolvingLocal = false
        } else {
            withContext(Dispatchers.IO) {
                PdfThumbnailHelper.ensureCoverDownloadedAndSaved(context, document)
            }
        }
    }

    LiquidGlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("doc_card_${document.id}"),
        cornerRadius = 16.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp, 70.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9))
                    .border(
                        1.dp,
                        if (isDark) Color(0xFF222F44) else Color(0xFFD6DFEB),
                        RoundedCornerShape(8.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                val activeBmp = currentBitmap
                when {
                    activeBmp != null -> {
                        Image(
                            bitmap = activeBmp.asImageBitmap(),
                            contentDescription = "Aperçu ${document.title}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))
                        )
                    }
                    directCoilCoverUrl != null && !coverLoadFailed -> {
                        val request = remember(document.id, directCoilCoverUrl) {
                            coil.request.ImageRequest.Builder(context)
                                .data(directCoilCoverUrl)
                                .memoryCacheKey("cover_${document.id.trim()}")
                                .diskCacheKey("cover_${document.id.trim()}")
                                .crossfade(160)
                                .build()
                        }
                        AsyncImage(
                            model = request,
                            contentDescription = "Aperçu ${document.title}",
                            contentScale = ContentScale.Crop,
                            onError = { coverLoadFailed = true },
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))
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
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "PDF",
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Black,
                                color = Color(0xFFDC2626)
                            )
                            Icon(
                                imageVector = Icons.Filled.PictureAsPdf,
                                contentDescription = null,
                                tint = Color(0xFFDC2626),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = PdfStorageManager.formatDisplayTitle(document),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(3.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${com.example.util.GradeMatcher.formatCompactGradeBadge(document.gradeLevel)} • ${document.subject} • ${document.year}",
                        fontSize = 12.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Category Badge
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = when (document.category) {
                    "Sujet", "Examen" -> if (isDark) Color(0xFF3B1818) else Color(0xFFFEE2E2)
                    "Corrigé" -> if (isDark) Color(0xFF1E293B) else Color(0xFFEFF6FF)
                    else -> if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)
                },
                border = BorderStroke(
                    1.dp,
                    when (document.category) {
                        "Sujet", "Examen" -> if (isDark) Color(0xFF7F1D1D) else Color(0xFFFCA5A5)
                        "Corrigé" -> if (isDark) SkyBlueLight else Color(0xFFBAE6FD)
                        else -> if (isDark) Color(0xFF334155) else Color(0xFFCBD5E1)
                    }
                ),
                modifier = Modifier.padding(start = 6.dp)
            ) {
                Text(
                    text = document.category,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = when (document.category) {
                        "Sujet", "Examen" -> if (isDark) Color(0xFFF87171) else Color(0xFFDC2626)
                        "Corrigé" -> if (isDark) SkyBlueLight else SkyBlueOnContainer
                        else -> if (isDark) Color(0xFF94A3B8) else Color(0xFF475569)
                    },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Metadata row: Star rating, downloads count, and duration/pages
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (document.rating > 0f) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = "Note",
                    tint = if (document.rating > 0f) BibliobfYellow else (if (isDark) DarkTextTertiary else LightTextTertiary),
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = if (document.rating > 0f) String.format(java.util.Locale.US, "%.1f", document.rating) else "-",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (document.rating > 0f) (if (isDark) DarkTextPrimary else LightTextPrimary) else (if (isDark) DarkTextTertiary else LightTextTertiary)
                )

                Spacer(modifier = Modifier.width(12.dp))

                Icon(
                    imageVector = Icons.Filled.FileDownload,
                    contentDescription = "Téléchargements",
                    tint = if (isDark) DarkTextSecondary else LightTextSecondary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = "${document.downloadCount}",
                    fontSize = 12.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                )

                Spacer(modifier = Modifier.width(12.dp))

                Text(
                    text = "${document.pageCount} pages",
                    fontSize = 11.sp,
                    color = if (isDark) DarkTextTertiary else LightTextTertiary
                )
            }

            if (onQuickRead != null) {
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onQuickRead)
                        .testTag("quick_read_${document.id}"),
                    color = if (isDark) Color(0xFF1E293B) else SkyBlueContainer,
                    border = BorderStroke(1.dp, if (isDark) Color(0xFF334155) else Color(0xFFBAE6FD))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MenuBook,
                            contentDescription = null,
                            tint = if (isDark) SkyBlueLight else SkyBlueOnContainer,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Lire",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) Color(0xFFF8FAFC) else SkyBlueOnContainer
                        )
                    }
                }
            }
        }

        if (showReadingProgress != null) {
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { showReadingProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = if (isDark) SkyBlueLight else AcademicBluePrimary,
                trackColor = if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0)
            )
        }
    }
}

// =========================================================================
// 5. CATEGORY ACTION CARDS (ACCUEIL)
// =========================================================================
@Composable
fun CategoryActionCard(
    title: String,
    icon: ImageVector,
    backgroundColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val isDark = ThemeState.isDarkMode

    Surface(
        modifier = modifier
            .aspectRatio(1.15f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .border(
                BorderStroke(
                    1.dp,
                    if (isDark) DarkGlassBorder else Color(0xFFD6DFEB)
                ),
                shape = RoundedCornerShape(16.dp)
            )
            .testTag(testTag),
        shape = RoundedCornerShape(16.dp),
        color = if (isDark) DarkGlassSurface else Color(0xFFFFFFFF),
        shadowElevation = if (isDark) 0.dp else 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color(0xFF0F172A) else Color(0xFFEFF6FF))
                    .border(1.dp, if (isDark) DarkGlassBorder else Color(0xFFBFDBFE), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// =========================================================================
// 6. LIQUID GLASS BUTTON
// =========================================================================
@Composable
fun LiquidGlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    gradient: Brush = LiquidBlueGradient,
    isLoading: Boolean = false,
    testTag: String? = null
) {
    Surface(
        modifier = (if (testTag != null) modifier.testTag(testTag) else modifier)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = !isLoading, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 3.dp
    ) {
        Box(
            modifier = Modifier
                .background(gradient)
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

// =========================================================================
// 7. EMPTY STATE VIEW
// =========================================================================
@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    description: String,
    actionButtonText: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = ThemeState.isDarkMode

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(if (isDark) Color(0xFF1E293B) else Color(0xFFEFF6FF))
                .border(1.dp, if (isDark) Color(0xFF334155) else Color(0xFFBFDBFE), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isDark) Color(0xFF38BDF8) else Color(0xFF1E3A8A),
                modifier = Modifier.size(32.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (isDark) DarkTextPrimary else LightTextPrimary
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isDark) DarkTextSecondary else LightTextSecondary,
            lineHeight = 20.sp
        )

        if (actionButtonText != null && onAction != null) {
            Spacer(modifier = Modifier.height(16.dp))
            LiquidGlassButton(
                text = actionButtonText,
                onClick = onAction
            )
        }
    }
}

// =========================================================================
// 8. GLOBAL NETWORK ERROR & RETRY COMPONENTS
// =========================================================================
@Composable
fun NetworkErrorState(
    message: String = "Aucune connexion Internet. Vérifiez votre réseau pour actualiser.",
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    EmptyStateView(
        icon = Icons.Outlined.CloudOff,
        title = "Problème de connexion",
        description = message,
        actionButtonText = "Réessayer",
        onAction = onRetry,
        modifier = modifier
    )
}

@Composable
fun NetworkErrorBanner(
    message: String,
    onRetry: () -> Unit,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = ThemeState.isDarkMode

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        color = if (isDark) Color(0xFF2C1515) else Color(0xFFFEF2F2),
        border = BorderStroke(1.dp, if (isDark) Color(0xFF7F1D1D) else Color(0xFFFECACA)),
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.WifiOff,
                contentDescription = null,
                tint = Color(0xFFDC2626),
                modifier = Modifier.size(20.dp)
            )

            Spacer(modifier = Modifier.width(10.dp))

            Text(
                text = message,
                fontSize = 12.5.sp,
                color = if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B),
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.width(8.dp))

            TextButton(
                onClick = onRetry,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "Réessayer",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFDC2626)
                )
            }
        }
    }
}

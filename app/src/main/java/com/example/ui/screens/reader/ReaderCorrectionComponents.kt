package com.example.ui.screens.reader

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.DocumentCorrectionItem
import com.example.ui.theme.SlateBluePrimary
import com.example.util.PdfStorageManager
import com.example.util.RobustPdfRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class CorrectionDisplayMode {
    SUBJECT_ONLY,
    SWITCHED_CORRECTION,
    OVERLAY_CORRECTION
}

/**
 * Petit bouton "in one" dans la barre supérieure du lecteur permettant de :
 * - Basculer Sujet <-> Corrigé
 * - Superposer le corrigé par-dessus le sujet
 * - Sélectionner un des corrigés si plusieurs sont joints
 */
@Composable
fun ReaderCorrectionAllInOneButton(
    corrections: List<DocumentCorrectionItem>,
    activeMode: CorrectionDisplayMode,
    activeCorrectionIndex: Int,
    onSetMode: (CorrectionDisplayMode) -> Unit,
    onSelectCorrection: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onRequestAiCorrection: (() -> Unit)? = null
) {
    if (corrections.isEmpty()) return

    var menuExpanded by remember { mutableStateOf(false) }
    val isShowingCorrection = activeMode != CorrectionDisplayMode.SUBJECT_ONLY

    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = if (isShowingCorrection) Color(0xFF10B981) else Color(0x3338BDF8),
            border = BorderStroke(
                1.dp,
                if (isShowingCorrection) Color(0xFF34D399) else Color(0x8838BDF8)
            ),
            modifier = Modifier
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(18.dp))
                .clickable { menuExpanded = true }
                .testTag("btn_reader_correction_in_one")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = when (activeMode) {
                        CorrectionDisplayMode.SWITCHED_CORRECTION -> Icons.Filled.SwapHoriz
                        CorrectionDisplayMode.OVERLAY_CORRECTION -> Icons.Filled.Layers
                        CorrectionDisplayMode.SUBJECT_ONLY -> Icons.Filled.FactCheck
                    },
                    contentDescription = "Corrigé",
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = when (activeMode) {
                        CorrectionDisplayMode.SWITCHED_CORRECTION -> "Corrigé"
                        CorrectionDisplayMode.OVERLAY_CORRECTION -> "Superposé"
                        CorrectionDisplayMode.SUBJECT_ONLY -> if (corrections.size > 1) "Corrigés (${corrections.size})" else "Corrigé"
                    },
                    color = Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false }
        ) {
            if (activeMode != CorrectionDisplayMode.SUBJECT_ONLY) {
                DropdownMenuItem(
                    text = { Text("Revenir au Sujet", fontWeight = FontWeight.SemiBold) },
                    leadingIcon = { Icon(Icons.Filled.MenuBook, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onSetMode(CorrectionDisplayMode.SUBJECT_ONLY)
                    }
                )
            }

            if (activeMode != CorrectionDisplayMode.SWITCHED_CORRECTION) {
                DropdownMenuItem(
                    text = { Text("Basculer sur le corrigé", fontWeight = FontWeight.SemiBold) },
                    leadingIcon = { Icon(Icons.Filled.SwapHoriz, contentDescription = null, tint = Color(0xFF10B981)) },
                    onClick = {
                        menuExpanded = false
                        onSetMode(CorrectionDisplayMode.SWITCHED_CORRECTION)
                    }
                )
            }

            if (activeMode != CorrectionDisplayMode.OVERLAY_CORRECTION) {
                DropdownMenuItem(
                    text = { Text("Superposer par-dessus", fontWeight = FontWeight.SemiBold) },
                    leadingIcon = { Icon(Icons.Filled.Layers, contentDescription = null, tint = SlateBluePrimary) },
                    onClick = {
                        menuExpanded = false
                        onSetMode(CorrectionDisplayMode.OVERLAY_CORRECTION)
                    }
                )
            }

            if (corrections.size > 1) {
                HorizontalDivider()
                corrections.forEachIndexed { idx, corr ->
                    val isSelected = idx == activeCorrectionIndex
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = corr.title,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isSelected) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (isSelected) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onSelectCorrection(idx)
                            if (activeMode == CorrectionDisplayMode.SUBJECT_ONLY) {
                                onSetMode(CorrectionDisplayMode.SWITCHED_CORRECTION)
                            }
                        }
                    )
                }
            }

            if (onRequestAiCorrection != null) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Corrigé détaillé par l'IA", fontWeight = FontWeight.SemiBold) },
                    leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = Color(0xFF38BDF8)) },
                    onClick = {
                        menuExpanded = false
                        onRequestAiCorrection()
                    }
                )
            }
        }
    }
}

/**
 * Bouton compact "Corrigé" affiché dans le lecteur pour les sujets sans corrigé joint :
 * redirige directement vers l'IA qui analyse toutes les pages et leurs images/schémas.
 */
@Composable
fun ReaderAiCorrectionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag("btn_reader_correction_ai"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0x3338BDF8),
            border = BorderStroke(1.dp, Color(0x8838BDF8))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = "Demander le corrigé à l'assistant",
                    tint = Color(0xFF7DD3FC),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Corrigé",
                    color = Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Visionneuse générique d'un corrigé (PDF ou Photos) utilisable en plein écran (mode Basculer)
 * ou dans le panneau flottant superposé (mode Superposer).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CorrectionContentViewer(
    correction: DocumentCorrectionItem,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    if (correction.isPdf) {
        var renderer by remember(correction.id) { mutableStateOf<RobustPdfRenderer?>(null) }
        var pageCount by remember(correction.id) { mutableIntStateOf(0) }
        var isLoading by remember(correction.id) { mutableStateOf(true) }
        var errorMsg by remember(correction.id) { mutableStateOf<String?>(null) }

        DisposableEffect(correction.id) {
            onDispose {
                renderer?.close()
                renderer = null
            }
        }

        LaunchedEffect(correction.id, correction.pdfUrl, correction.localPdfId) {
            isLoading = true
            errorMsg = null
            withContext(Dispatchers.IO) {
                val key = correction.localPdfId ?: correction.id
                val res = PdfStorageManager.downloadOrLoadPdfByKey(
                    context = context,
                    cacheKeyId = key,
                    remoteUrl = correction.pdfUrl
                )
                val file = res.getOrNull()
                if (file != null && file.exists()) {
                    val r = RobustPdfRenderer(file)
                    if (r.pageCount > 0) {
                        withContext(Dispatchers.Main) {
                            renderer?.close()
                            renderer = r
                            pageCount = r.pageCount
                            isLoading = false
                        }
                        return@withContext
                    } else {
                        r.close()
                    }
                }
                withContext(Dispatchers.Main) {
                    errorMsg = "Impossible de charger le fichier PDF du corrigé."
                    isLoading = false
                }
            }
        }

        Box(modifier = modifier.fillMaxSize()) {
            when {
                isLoading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(color = Color(0xFF10B981))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Chargement du corrigé...", color = Color.White, fontSize = 13.sp)
                    }
                }
                errorMsg != null -> {
                    Text(
                        text = errorMsg ?: "",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(20.dp)
                    )
                }
                else -> {
                    val r = renderer
                    if (r != null && pageCount > 0) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val density = LocalDensity.current
                        val renderWidth = with(density) { maxWidth.roundToPx() }.coerceIn(500, 1080)
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            items(pageCount) { pageIdx ->
                                var bmp by remember(r, pageIdx) { mutableStateOf<Bitmap?>(r.getCachedBitmap(pageIdx)) }
                                val ratio = remember(r, pageIdx) { r.getPageAspectRatio(pageIdx) }
                                LaunchedEffect(r, pageIdx, renderWidth) {
                                    if (bmp == null || bmp?.isRecycled == true) {
                                        bmp = r.renderPage(pageIdx, renderWidth)
                                    }
                                }
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(ratio),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = CardDefaults.cardColors(containerColor = Color.White)
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        val b = bmp
                                        if (b != null && !b.isRecycled) {
                                            Image(
                                                bitmap = b.asImageBitmap(),
                                                contentDescription = "Page corrigé ${pageIdx + 1}",
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Fit
                                            )
                                        } else {
                                            CircularProgressIndicator(
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .align(Alignment.Center),
                                                strokeWidth = 2.dp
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
    } else {
        val paths = correction.imagePaths
        if (paths.isEmpty()) {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Aucune page photo pour ce corrigé.", color = Color.White)
            }
        } else {
            val pagerState = rememberPagerState(initialPage = 0, pageCount = { paths.size })
            val scope = rememberCoroutineScope()
            Box(modifier = modifier.fillMaxSize()) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { pageIdx ->
                    val path = paths.getOrNull(pageIdx) ?: return@HorizontalPager
                    val pageContext = androidx.compose.ui.platform.LocalContext.current
                    var resolvedFile by remember(path) {
                        mutableStateOf(File(path).takeIf { it.exists() && it.length() > 50 })
                    }
                    LaunchedEffect(path) {
                        if (resolvedFile == null) {
                            resolvedFile = com.example.util.PdfThumbnailHelper.resolveRemoteMediaToFile(pageContext, path)
                        }
                    }
                    val model: Any = resolvedFile ?: path
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        AsyncImage(
                            model = model,
                            contentDescription = "Page ${pageIdx + 1} du corrigé",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                if (paths.size > 1) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xCC0F172A),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    if (pagerState.currentPage > 0) {
                                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                    }
                                },
                                enabled = pagerState.currentPage > 0,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Filled.ChevronLeft, contentDescription = "Précédent", tint = Color.White)
                            }
                            Text(
                                text = "Page ${pagerState.currentPage + 1} / ${paths.size}",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                            IconButton(
                                onClick = {
                                    if (pagerState.currentPage < paths.size - 1) {
                                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                                    }
                                },
                                enabled = pagerState.currentPage < paths.size - 1,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Filled.ChevronRight, contentDescription = "Suivant", tint = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Panneau flottant superposé affichant le corrigé par-dessus le sujet avec option agrandir/réduire et fermer.
 */
@Composable
fun ReaderCorrectionOverlayPanel(
    corrections: List<DocumentCorrectionItem>,
    activeIndex: Int,
    onSelectCorrection: (Int) -> Unit,
    onSwitchFullScreen: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeCorrection = corrections.getOrNull(activeIndex) ?: return
    var isExpandedHeight by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        color = Color(0xFF0F172A),
        border = BorderStroke(1.dp, Color(0x5510B981)),
        shadowElevation = 14.dp,
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight(if (isExpandedHeight) 0.78f else 0.48f)
            .testTag("panel_correction_overlay")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Drag / Header bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1E293B))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.FactCheck,
                    contentDescription = null,
                    tint = Color(0xFF34D399),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = activeCorrection.title,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { isExpandedHeight = !isExpandedHeight },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = if (isExpandedHeight) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                        contentDescription = if (isExpandedHeight) "Réduire le corrigé" else "Agrandir le corrigé",
                        tint = Color.White
                    )
                }
                IconButton(
                    onClick = onSwitchFullScreen,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.OpenInFull,
                        contentDescription = "Afficher en plein écran",
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("btn_close_correction_overlay")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Fermer le corrigé superposé",
                        tint = Color.White
                    )
                }
            }

            if (corrections.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF111827))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    corrections.forEachIndexed { idx, corr ->
                        val selected = idx == activeIndex
                        Surface(
                            shape = CircleShape,
                            color = if (selected) Color(0xFF10B981) else Color(0xFF1E293B),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onSelectCorrection(idx) }
                        ) {
                            Text(
                                text = corr.title,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color(0xFF020617))
            ) {
                CorrectionContentViewer(correction = activeCorrection)
            }
        }
    }
}

package com.example.ui.screens.learn

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ai.AiEducationalTutor
import com.example.data.ai.AiServiceException
import com.example.data.local.StudySummarySheet
import com.example.data.local.SummarySection
import com.example.data.local.SummarySheetStore
import com.example.data.model.DocumentEntity
import com.example.data.repository.BibliobfRepository
import com.example.ui.theme.*
import com.example.util.AppErrorReporter
import com.example.util.DocumentContentExtractor
import com.example.util.DocumentTitleResolver
import com.example.util.HapticHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SummaryTealAccent = Color(0xFF0D9488)
private val SummaryTealDark = Color(0xFF14B8A6)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentSummaryGeneratorSheet(
    doc: DocumentEntity,
    repository: BibliobfRepository,
    preferredStartPage: Int = 0,
    onDismiss: () -> Unit,
    onSheetReady: (StudySummarySheet) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isDark = ThemeState.isDarkMode
    val accent = if (isDark) SummaryTealDark else SummaryTealAccent
    val sheetBg = if (isDark) Color(0xFF0F172A) else Color.White
    val cardBg = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC)
    val borderCol = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary

    val displayTitle = remember(doc) { DocumentTitleResolver.resolveDisplayTitle(doc) }
    var userDirective by remember { mutableStateOf("") }
    var isGenerating by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var statusText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var generationJob by remember { mutableStateOf<Job?>(null) }

    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(220),
        label = "summary_gen_progress"
    )

    fun cancelGeneration() {
        generationJob?.cancel()
        generationJob = null
        isGenerating = false
        progress = 0f
        statusText = ""
    }

    DisposableEffect(Unit) {
        onDispose { generationJob?.cancel() }
    }

    BackHandler(enabled = isGenerating) {
        cancelGeneration()
    }

    fun triggerGeneration() {
        if (isGenerating) return
        HapticHelper.performClick(context)
        isGenerating = true
        progress = 0.06f
        errorMessage = null
        statusText = "Extraction rapide (1 à 2 pages)..."

        generationJob = coroutineScope.launch {
            val tutor = AiEducationalTutor(context)
            try {
                val hydratedDoc = repository.ensureDocumentHydrated(doc.id) ?: doc
                // Short extraction (targetItemCount = 6 -> 1 to 2 pages max) for speed on weak mobile networks
                val extractedResult = DocumentContentExtractor.extractRealContent(
                    context = context,
                    doc = hydratedDoc,
                    preferredStartPage = preferredStartPage,
                    targetItemCount = 6,
                    onProgress = { p, label ->
                        progress = p.coerceIn(0.06f, 0.44f)
                        statusText = label
                    }
                )
                val extracted = extractedResult.getOrElse { err ->
                    SummarySheetStore.recordFailure(context, err.message.orEmpty())
                    throw IllegalStateException(err.message ?: "Contenu du document inaccessible.")
                }

                val sheet = tutor.generateSummarySheet(
                    sourceId = hydratedDoc.id,
                    title = displayTitle,
                    contentOrSummary = extracted.textContent,
                    grade = hydratedDoc.gradeLevel.ifBlank { "Tous niveaux" },
                    subject = hydratedDoc.subject.ifBlank { "Général" },
                    pagesExtracted = extracted.pagesAnalysed,
                    pageBitmaps = extracted.pageBitmaps,
                    userDirective = userDirective,
                    onProgress = { p, label ->
                        progress = p.coerceIn(0.45f, 0.98f)
                        statusText = label
                    }
                )
                progress = 1f
                HapticHelper.performSuccess(context)
                isGenerating = false
                generationJob = null
                onSheetReady(sheet)
            } catch (ce: CancellationException) {
                isGenerating = false
                generationJob = null
                progress = 0f
                throw ce
            } catch (ae: AiServiceException) {
                isGenerating = false
                generationJob = null
                progress = 0f
                errorMessage = ae.userFriendlyMessage.replace("**", "")
            } catch (e: Exception) {
                isGenerating = false
                generationJob = null
                progress = 0f
                val msg = e.message.orEmpty()
                if (msg.contains("n'est pas accessible", ignoreCase = true) ||
                    msg.contains("contient pas assez", ignoreCase = true) ||
                    msg.contains("Contenu réel", ignoreCase = true) ||
                    msg.contains("Impossible de télécharger", ignoreCase = true) ||
                    msg.contains("protégé ou illisible", ignoreCase = true) ||
                    msg.contains("Connexion Internet requise", ignoreCase = true)
                ) {
                    errorMessage = msg
                } else {
                    AppErrorReporter.reportNonFatal(
                        context = context,
                        category = "AI",
                        title = "Erreur création Fiche résumé",
                        details = msg,
                        docId = doc.id,
                        docTitle = displayTitle,
                        screen = "DocumentSummaryGeneratorSheet",
                        throwable = e
                    )
                    errorMessage = tutor.formatAiErrorMessage(e, "fr").replace("**", "")
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (isGenerating) cancelGeneration()
            onDismiss()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = sheetBg,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        modifier = Modifier.testTag("sheet_generate_summary")
    ) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Summarize,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Fiche résumé ultra-légère",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Black,
                            color = primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = displayTitle,
                            fontSize = 12.5.sp,
                            color = secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            if (isGenerating) cancelGeneration()
                            onDismiss()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_close_summary_sheet")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Fermer", tint = primaryText)
                    }
                }

                // Info card highlighting speed + offline durability
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, borderCol),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Bolt, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Extraction rapide : 1 à 2 pages analysées par défaut",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryText
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.OfflinePin, contentDescription = null, tint = BibliobfGreen, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Sauvegarde automatique hors ligne pour relire sans connexion",
                                fontSize = 12.5.sp,
                                color = secondaryText
                            )
                        }
                    }
                }

                // Optional directive
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Précision (optionnelle)",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = secondaryText
                    )
                    OutlinedTextField(
                        value = userDirective,
                        onValueChange = { userDirective = it },
                        placeholder = { Text("Ex : Formules, définitions, méthode d'exercice...") },
                        enabled = !isGenerating,
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Filled.EditNote, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                        },
                        trailingIcon = {
                            if (userDirective.isNotBlank() && !isGenerating) {
                                IconButton(onClick = { userDirective = "" }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Effacer", modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accent,
                            unfocusedBorderColor = borderCol
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_summary_directive")
                    )
                }

                // Progress card
                AnimatedVisibility(visible = isGenerating) {
                    val percentInt = (animatedProgress * 100).toInt().coerceIn(0, 100)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = accent.copy(alpha = if (isDark) 0.14f else 0.08f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("summary_progress_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = accent
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = statusText.ifBlank { "Préparation en cours..." },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "$percentInt%",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = accent
                                )
                            }
                            LinearProgressIndicator(
                                progress = { animatedProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = accent,
                                trackColor = borderCol.copy(alpha = 0.6f)
                            )
                        }
                    }
                }

                // Error card with quick retry button
                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = BibliobfRed.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, BibliobfRed.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("summary_error_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = BibliobfRed, modifier = Modifier.size(18.dp))
                                Text(
                                    text = errorMessage!!,
                                    fontSize = 12.5.sp,
                                    color = if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            OutlinedButton(
                                onClick = { triggerGeneration() },
                                border = BorderStroke(1.dp, BibliobfRed.copy(alpha = 0.55f)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_summary_quick_retry")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, tint = BibliobfRed, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Réessayer rapidement",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BibliobfRed
                                )
                            }
                        }
                    }
                }

                // Action button
                if (isGenerating) {
                    OutlinedButton(
                        onClick = { cancelGeneration() },
                        border = BorderStroke(1.dp, BibliobfRed.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("btn_cancel_summary_gen")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = null, tint = BibliobfRed, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Annuler", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = BibliobfRed)
                    }
                } else {
                    Button(
                        onClick = { triggerGeneration() },
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("btn_launch_summary_gen")
                    ) {
                        Icon(Icons.Filled.Summarize, contentDescription = null, modifier = Modifier.size(19.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Générer la fiche résumé",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StudySummaryReaderDialog(
    sheet: StudySummarySheet,
    onDismiss: () -> Unit,
    onDelete: (String) -> Unit,
    onRegenerate: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val isDark = ThemeState.isDarkMode
    val accent = if (isDark) SummaryTealDark else SummaryTealAccent
    val bgColor = if (isDark) Color(0xFF0B1120) else Color(0xFFF8FAFC)
    val cardColor = if (isDark) Color(0xFF1E293B) else Color.White
    val borderCol = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary

    val sections = remember(sheet.markdownContent) {
        SummarySheetStore.parseSummarySections(sheet.markdownContent)
    }
    var collapsedIndices by remember(sheet.id) { mutableStateOf(setOf<Int>()) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val formattedDate = remember(sheet.createdAtMillis) {
        SimpleDateFormat("dd MMM yyyy", Locale.FRENCH).format(Date(sheet.createdAtMillis))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor),
            color = bgColor
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top bar
                Surface(
                    color = cardColor,
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_close_summary_reader")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Fermer la fiche", tint = primaryText)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sheet.title,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.OfflinePin,
                                    contentDescription = "Disponible hors ligne",
                                    tint = BibliobfGreen,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Hors ligne • ${sheet.pagesExtracted} p. • $formattedDate",
                                    fontSize = 11.5.sp,
                                    color = secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                val text = SummarySheetStore.exportPlainText(sheet)
                                clipboardManager.setText(AnnotatedString(text))
                                Toast.makeText(context, "Fiche copiée !", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_copy_summary")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copier", tint = primaryText)
                        }
                        IconButton(
                            onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, sheet.title)
                                    putExtra(Intent.EXTRA_TEXT, SummarySheetStore.exportPlainText(sheet))
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(shareIntent, "Partager la fiche résumé"))
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_share_summary")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = "Partager", tint = primaryText)
                        }
                    }
                }

                // Body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Metadata chips
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = accent.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = sheet.subject,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = accent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cardColor,
                            border = BorderStroke(1.dp, borderCol)
                        ) {
                            Text(
                                text = sheet.gradeLevel,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryText,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    // Collapsible section cards
                    sections.forEachIndexed { idx, section ->
                        val isCollapsed = idx in collapsedIndices
                        SummarySectionCard(
                            section = section,
                            accent = accent,
                            cardColor = cardColor,
                            borderCol = borderCol,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            isCollapsed = isCollapsed,
                            onToggle = {
                                collapsedIndices = if (isCollapsed) {
                                    collapsedIndices - idx
                                } else {
                                    collapsedIndices + idx
                                }
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Bottom actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (onRegenerate != null) {
                            OutlinedButton(
                                onClick = onRegenerate,
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_regenerate_summary")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Régénérer", color = accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = { showDeleteConfirm = true },
                            border = BorderStroke(1.dp, BibliobfRed.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_delete_summary")
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = BibliobfRed, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Supprimer", color = BibliobfRed, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Supprimer cette fiche ?", fontWeight = FontWeight.Bold) },
            text = { Text("Elle ne sera plus disponible hors ligne sur cet appareil.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(sheet.id)
                    }
                ) {
                    Text("Supprimer", color = BibliobfRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Annuler")
                }
            }
        )
    }
}

@Composable
private fun SummarySectionCard(
    section: SummarySection,
    accent: Color,
    cardColor: Color,
    borderCol: Color,
    primaryText: Color,
    secondaryText: Color,
    isCollapsed: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardColor,
        border = BorderStroke(1.dp, borderCol),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Text(
                        text = section.title,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryText
                    )
                }
                Icon(
                    imageVector = if (isCollapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                    contentDescription = if (isCollapsed) "Déplier" else "Replier",
                    tint = secondaryText
                )
            }
            AnimatedVisibility(visible = !isCollapsed) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    section.lines.forEach { line ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 7.dp)
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.7f))
                            )
                            Text(
                                text = formatInlineBold(line),
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                color = primaryText,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatInlineBold(text: String): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    while (cursor < text.length) {
        val start = text.indexOf("**", cursor)
        if (start < 0) {
            append(text.substring(cursor))
            break
        }
        val end = text.indexOf("**", start + 2)
        if (end < 0) {
            append(text.substring(cursor))
            break
        }
        if (start > cursor) {
            append(text.substring(cursor, start))
        }
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
            append(text.substring(start + 2, end))
        }
        cursor = end + 2
    }
}

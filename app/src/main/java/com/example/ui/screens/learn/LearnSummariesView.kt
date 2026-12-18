package com.example.ui.screens.learn

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.StudySummarySheet
import com.example.data.local.SummarySheetStore
import com.example.data.model.DocumentEntity
import com.example.data.repository.BibliobfRepository
import com.example.ui.theme.*
import com.example.util.DocumentTitleResolver
import com.example.util.HapticHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val LearnSummaryTeal = Color(0xFF0D9488)
private val LearnSummaryTealDark = Color(0xFF14B8A6)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnSummariesView(
    repository: BibliobfRepository,
    userId: String,
    userGrade: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val isDark = ThemeState.isDarkMode
    val accent = if (isDark) LearnSummaryTealDark else LearnSummaryTeal
    val bgColor = if (isDark) Color(0xFF090E1D) else Color(0xFFF8FAFC)
    val cardBg = if (isDark) Color(0xFF1E293B) else Color.White
    val borderCol = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary

    LaunchedEffect(Unit) {
        SummarySheetStore.reloadFromPrefs(context)
    }

    val allSheets by SummarySheetStore.sheetsFlow.collectAsStateWithLifecycle()
    val allDocs by repository.getAllVisibleDocuments().collectAsStateWithLifecycle(initialValue = emptyList())

    var searchQuery by remember { mutableStateOf("") }
    var activeSheet by remember { mutableStateOf<StudySummarySheet?>(null) }
    var showDocPicker by remember { mutableStateOf(false) }
    var docForGeneration by remember { mutableStateOf<DocumentEntity?>(null) }

    val filteredSheets = remember(allSheets, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.FRENCH)
        if (q.isBlank()) allSheets
        else allSheets.filter {
            it.title.lowercase(Locale.FRENCH).contains(q) ||
                it.subject.lowercase(Locale.FRENCH).contains(q) ||
                it.markdownContent.lowercase(Locale.FRENCH).contains(q)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("btn_summaries_back")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Retour",
                    tint = primaryText
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Fiches résumé",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryText
                )
                Text(
                    text = "${allSheets.size} fiche(s) enregistrée(s) hors ligne",
                    fontSize = 12.sp,
                    color = secondaryText
                )
            }
            FilledTonalButton(
                onClick = {
                    HapticHelper.performClick(context)
                    showDocPicker = true
                },
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = accent.copy(alpha = 0.16f),
                    contentColor = accent
                ),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .padding(end = 8.dp)
                    .testTag("btn_new_summary_from_learn")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Créer", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        // Offline search bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Rechercher une fiche hors ligne...") },
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = secondaryText) },
            trailingIcon = {
                if (searchQuery.isNotBlank()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Effacer", tint = secondaryText)
                    }
                }
            },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = accent,
                unfocusedBorderColor = borderCol,
                focusedContainerColor = cardBg,
                unfocusedContainerColor = cardBg
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp)
                .testTag("input_search_summaries")
        )

        if (filteredSheets.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Summarize,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Text(
                        text = if (searchQuery.isNotBlank()) "Aucune fiche trouvée" else "Aucune fiche résumé pour le moment",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryText,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Choisis un cours pour créer une synthèse ultra-légère (1 à 2 pages) lisible 100 % hors ligne.",
                        fontSize = 13.sp,
                        color = secondaryText,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = { showDocPicker = true },
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_empty_create_summary")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Créer ma première fiche", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredSheets, key = { it.id }) { sheet ->
                    val dateLabel = remember(sheet.createdAtMillis) {
                        SimpleDateFormat("dd MMM", Locale.FRENCH).format(Date(sheet.createdAtMillis))
                    }
                    val previewLine = remember(sheet.markdownContent) {
                        SummarySheetStore.parseSummarySections(sheet.markdownContent)
                            .firstOrNull()?.lines?.firstOrNull()
                            ?.replace("**", "")
                            .orEmpty()
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, borderCol),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                HapticHelper.performClick(context)
                                activeSheet = sheet
                            }
                            .testTag("summary_sheet_card_${sheet.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(accent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Summarize,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = sheet.title,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (previewLine.isNotBlank()) {
                                    Text(
                                        text = previewLine,
                                        fontSize = 12.sp,
                                        color = secondaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.OfflinePin,
                                        contentDescription = "Hors ligne",
                                        tint = BibliobfGreen,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "${sheet.subject} • ${sheet.pagesExtracted} p. • $dateLabel",
                                        fontSize = 11.5.sp,
                                        color = secondaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Ouvrir",
                                tint = secondaryText
                            )
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(20.dp)) }
            }
        }
    }

    if (showDocPicker) {
        SummaryDocumentPickerModal(
            allDocs = allDocs,
            userGrade = userGrade,
            onDismiss = { showDocPicker = false },
            onSelectDoc = { selectedDoc ->
                showDocPicker = false
                docForGeneration = selectedDoc
            }
        )
    }

    val targetDoc = docForGeneration
    if (targetDoc != null) {
        DocumentSummaryGeneratorSheet(
            doc = targetDoc,
            repository = repository,
            onDismiss = { docForGeneration = null },
            onSheetReady = { created ->
                docForGeneration = null
                activeSheet = created
            }
        )
    }

    val currentSheet = activeSheet
    if (currentSheet != null) {
        val matchingDoc = remember(currentSheet.sourceDocId, allDocs) {
            currentSheet.sourceDocId?.let { sid -> allDocs.firstOrNull { it.id == sid } }
        }
        StudySummaryReaderDialog(
            sheet = currentSheet,
            onDismiss = { activeSheet = null },
            onDelete = { id ->
                SummarySheetStore.deleteSheet(context, id)
                activeSheet = null
            },
            onRegenerate = matchingDoc?.let { doc ->
                {
                    activeSheet = null
                    docForGeneration = doc
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SummaryDocumentPickerModal(
    allDocs: List<DocumentEntity>,
    userGrade: String,
    onDismiss: () -> Unit,
    onSelectDoc: (DocumentEntity) -> Unit
) {
    val isDark = ThemeState.isDarkMode
    val accent = if (isDark) LearnSummaryTealDark else LearnSummaryTeal
    val sheetBg = if (isDark) Color(0xFF0F172A) else Color.White
    val cardBg = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC)
    val borderCol = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary

    var query by remember { mutableStateOf("") }
    val rankedDocs = remember(allDocs, query, userGrade) {
        val normalized = java.text.Normalizer.normalize(query.trim().lowercase(Locale.FRENCH), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        filterAndRankGeneratorPickerDocs(
            allDocs = allDocs,
            filterName = "ALL",
            normalizedQuery = normalized,
            userGrade = userGrade,
            userSeries = "",
            preferredSubjectsRaw = "",
            readDocIds = emptySet(),
            readTimestamps = emptyMap(),
            favoriteDocIds = emptySet(),
            downloadedDocIds = emptySet()
        ).take(35)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = sheetBg,
        modifier = Modifier.testTag("sheet_summary_doc_picker")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Choisir un document à résumer",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = primaryText
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Rechercher un cours, sujet, matière...") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = secondaryText) },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent,
                    unfocusedBorderColor = borderCol
                ),
                modifier = Modifier.fillMaxWidth()
            )
            if (rankedDocs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Aucun document correspondant.", color = secondaryText, fontSize = 13.5.sp)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    items(rankedDocs, key = { it.id }) { doc ->
                        val title = remember(doc) { DocumentTitleResolver.resolveDisplayTitle(doc) }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = cardBg,
                            border = BorderStroke(1.dp, borderCol),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectDoc(doc) }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Filled.Description, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = title,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${doc.subject} • ${doc.gradeLevel}",
                                        fontSize = 11.5.sp,
                                        color = secondaryText,
                                        maxLines = 1
                                    )
                                }
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = secondaryText)
                            }
                        }
                    }
                }
            }
        }
    }
}

package com.example.ui.components

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ai.AiDocClassifier
import com.example.data.model.AdminBatchPdfItem
import com.example.data.model.UserEntity
import com.example.data.repository.BibliobfRepository
import com.example.ui.theme.*
import com.example.util.PdfThumbnailHelper
import com.example.util.SharedImportManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private data class ParsedDocItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val uri: Uri,
    val originalFileName: String,
    val bytes: ByteArray = ByteArray(0),
    val title: String,
    val pageCount: Int,
    val fileSizeFormatted: String,
    val isRoman: Boolean,
    val author: String = "Mhd Sissaogo",
    val category: String = "Roman burkinabè",
    val gradeLevel: String = "Tous niveaux",
    val subject: String = "Français",
    val docType: String = "Sujet",
    val isExpanded: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedImportVerificationSheet(
    uris: List<Uri>,
    currentUser: UserEntity?,
    repository: BibliobfRepository,
    onDismiss: () -> Unit,
    onImportCompleted: (count: Int, isNovels: Boolean) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isDark = ThemeState.isDarkMode
    val isAdmin = currentUser?.role == "ADMIN"

    // Parsing state
    var isAnalyzing by remember { mutableStateOf(true) }
    val parsedItems = remember { mutableStateListOf<ParsedDocItem>() }

    // Global Mode: true = Romans / Littérature, false = Documents Scolaires & Cours
    var globalIsRomanMode by remember { mutableStateOf(true) }

    // Novel metadata
    val defaultAuthor = remember(currentUser) {
        if (isAdmin) "Mhd Sissaogo"
        else currentUser?.fullName?.ifBlank { "Mhd Sissaogo" } ?: "Mhd Sissaogo"
    }
    var novelAuthor by remember { mutableStateOf(defaultAuthor) }
    var selectedNovelGenre by remember { mutableStateOf("Roman burkinabè") }
    var selectedNovelTarget by remember { mutableStateOf("Tous niveaux") }

    // Educational document metadata
    var selectedGrade by remember { mutableStateOf(currentUser?.gradeLevel ?: "Tous niveaux") }
    var selectedSubject by remember { mutableStateOf("Français") }
    var selectedDocType by remember { mutableStateOf("Sujet") }

    // Taxonomy options for batch and individual customization
    val novelGenres = remember {
        listOf(
            "Roman burkinabè",
            "Littérature africaine",
            "Classique mondial",
            "Roman d'aventure",
            "Romance & Jeunesse",
            "Conte & Théâtre",
            "Policier & Enquête",
            "Science-Fiction"
        )
    }
    val novelTargets = remember {
        listOf("Tous niveaux", "Collège", "Lycée", "Série A (Littéraire)", "Supérieur")
    }
    val subjectsList = remember {
        listOf("Français", "Mathématiques", "Physique-Chimie", "SVT", "Histoire-Géo", "Anglais", "Philosophie")
    }
    val gradesList = remember {
        listOf("Tous niveaux", "6e", "5e", "4e", "3e (BEPC)", "2nde", "1ère", "Tle A", "Tle D", "Tle C")
    }
    val docTypesList = remember {
        listOf("Sujet", "Corrigé", "Cours", "Devoir", "Fiche")
    }

    // Import progress state
    var isImporting by remember { mutableStateOf(false) }
    var importProgressCurrent by remember { mutableIntStateOf(0) }
    var importProgressTotal by remember { mutableIntStateOf(0) }
    var currentImportingName by remember { mutableStateOf("") }

    // Parse incoming URIs in background on launch
    LaunchedEffect(uris) {
        if (uris.isEmpty()) {
            isAnalyzing = false
            return@LaunchedEffect
        }
        isAnalyzing = true
        withContext(Dispatchers.IO) {
            val loaded = mutableListOf<ParsedDocItem>()
            for (uri in uris) {
                try {
                    var fileName = "Document_${System.currentTimeMillis()}.pdf"
                    var fileSize: Long = 0L
                    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex != -1 && cursor.moveToFirst()) {
                            fileName = cursor.getString(nameIndex) ?: fileName
                        }
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIndex != -1 && cursor.moveToFirst()) {
                            fileSize = cursor.getLong(sizeIndex)
                        }
                    }

                    val header = ByteArray(4)
                    val isValidPdf = try {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            val readCount = stream.read(header, 0, 4)
                            readCount == 4 &&
                                    header[0] == '%'.code.toByte() &&
                                    header[1] == 'P'.code.toByte() &&
                                    header[2] == 'D'.code.toByte() &&
                                    header[3] == 'F'.code.toByte()
                        } ?: false
                    } catch (_: Throwable) {
                        false
                    }

                    if (isValidPdf) {
                        val cleanName = fileName
                            .removeSuffix(".pdf")
                            .removeSuffix(".PDF")
                            .replace("_", " ")
                            .replace("-", " ")
                            .trim()

                        val pageCount = PdfThumbnailHelper.getExactPageCountFromUri(context, uri)
                        val sizeMb = fileSize / (1024.0 * 1024.0)
                        val sizeFormatted = if (sizeMb >= 1.0) String.format(Locale.US, "%.1f Mo", sizeMb) else "${(fileSize / 1024).coerceAtLeast(1)} Ko"

                        val classifier = AiDocClassifier()
                        val classified = classifier.analyzeDocument(cleanName)

                        val lower = cleanName.lowercase()
                        val detectedAsRoman = classified.category == "Littérature" ||
                                lower.contains("roman") || lower.contains("conte") ||
                                lower.contains("litterature") || lower.contains("littérature") ||
                                lower.contains("poesie") || lower.contains("poésie") ||
                                lower.contains("théâtre") || lower.contains("theatre") ||
                                lower.contains("oeuvre") || lower.contains("œuvre") ||
                                lower.contains("nazi boni") || lower.contains("mariama ba")

                        loaded.add(
                            ParsedDocItem(
                                uri = uri,
                                originalFileName = fileName,
                                bytes = ByteArray(0),
                                title = classified.title.ifBlank { cleanName },
                                pageCount = pageCount,
                                fileSizeFormatted = sizeFormatted,
                                isRoman = detectedAsRoman,
                                author = if (detectedAsRoman) defaultAuthor else (if (isAdmin) "Mhd Sissaogo" else (currentUser?.fullName ?: "Mhd Sissaogo")),
                                category = if (detectedAsRoman) "Roman burkinabè" else (if (classified.gradeLevel.startsWith("3")) "BEPC" else if (classified.gradeLevel.startsWith("T") || classified.gradeLevel.startsWith("1")) "BAC" else "Scolaire"),
                                gradeLevel = if (detectedAsRoman) "Tous niveaux" else (classified.gradeLevel.ifBlank { currentUser?.gradeLevel ?: "Tous niveaux" }),
                                subject = if (detectedAsRoman) "Littérature" else (classified.subject.ifBlank { "Français" }),
                                docType = if (detectedAsRoman) "Roman" else (classified.docType.ifBlank { "Sujet" }),
                                isExpanded = false
                            )
                        )
                    }
                } catch (e: Exception) {
                    android.util.Log.e("SharedImport", "Erreur lecture fichier partagé: ${e.message}")
                }
            }

            withContext(Dispatchers.Main) {
                globalIsRomanMode = if (loaded.isNotEmpty()) loaded.all { it.isRoman } else false
                parsedItems.clear()
                parsedItems.addAll(loaded)
                isAnalyzing = false
            }
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = {
            if (!isImporting) {
                SharedImportManager.clearPending()
                onDismiss()
            }
        },
        sheetState = sheetState,
        containerColor = if (isDark) DarkGlassSurface else LightSurface,
        scrimColor = Color.Black.copy(alpha = 0.55f),
        dragHandle = {
            Surface(
                modifier = Modifier.padding(vertical = 10.dp),
                color = if (isDark) Color(0xFF475569) else Color(0xFFCBD5E1),
                shape = RoundedCornerShape(3.dp)
            ) {
                Box(modifier = Modifier.size(width = 44.dp, height = 4.dp))
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
                .testTag("panel_shared_import_verification")
        ) {
            // 1. HEADER
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (globalIsRomanMode) BibliobfGreenPrimary.copy(alpha = 0.2f)
                            else SlateBluePrimary.copy(alpha = 0.2f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (globalIsRomanMode) Icons.Filled.AutoStories else Icons.Filled.MoveToInbox,
                        contentDescription = null,
                        tint = if (globalIsRomanMode) BibliobfGreenPrimary else SlateBluePrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Vérification des documents reçus",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isAnalyzing) "Analyse des fichiers..." else "${parsedItems.size} fichier(s) prêt(s) à être importé(s)",
                        fontSize = 12.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                    )
                }

                if (!isImporting) {
                    IconButton(
                        onClick = {
                            SharedImportManager.clearPending()
                            onDismiss()
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Fermer", tint = Color.Gray, modifier = Modifier.size(20.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (isAnalyzing) {
                // LOADING STATE
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(
                            color = BibliobfGreenPrimary,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Lecture et vérification des PDF reçus...",
                            fontSize = 13.sp,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                        )
                    }
                }
            } else if (parsedItems.isEmpty()) {
                // EMPTY / INVALID STATE
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC),
                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.3f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(36.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Aucun document PDF valide détecté",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Vérifiez que les fichiers partagés sont bien au format PDF lisible.",
                            fontSize = 12.sp,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = {
                                SharedImportManager.clearPending()
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SlateBluePrimary)
                        ) {
                            Text("Fermer")
                        }
                    }
                }
            } else {
                // CONTENT FORM
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 2. INTELLIGENT AUTO-DETECTION SUMMARY
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9),
                            border = BorderStroke(1.dp, if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = SlateBluePrimary.copy(alpha = 0.15f),
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.AutoAwesome,
                                            contentDescription = null,
                                            tint = SlateBluePrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Détection automatique par document",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Chaque document scolaire a détecté automatiquement sa classe, sa matière et son type. Vous pouvez vérifier et ajuster chaque document individuellement ci-dessous.",
                                        fontSize = 11.sp,
                                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                        lineHeight = 15.sp
                                    )
                                }
                            }
                        }
                    }

                    // 4. VERIFICATION OF EACH DOCUMENT ("on vérifie avant de laisser passer")
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Vérifier les documents (${parsedItems.size}) :",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Ajustez individuellement au besoin",
                                fontSize = 10.5.sp,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                            )
                        }
                    }

                    itemsIndexed(parsedItems, key = { _, item -> item.id }) { index, item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isDark) Color(0xFF1E293B) else Color(0xFFFFFFFF),
                            border = BorderStroke(
                                1.dp,
                                if (item.isRoman) BibliobfGreenPrimary.copy(alpha = 0.45f)
                                else if (isDark) Color(0xFF334155) else Color(0xFFCBD5E1)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (item.isRoman) BibliobfGreenPrimary.copy(alpha = 0.15f) else SlateBluePrimary.copy(alpha = 0.15f),
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (item.isRoman) Icons.Filled.AutoStories else Icons.Filled.PictureAsPdf,
                                                    contentDescription = null,
                                                    tint = if (item.isRoman) BibliobfGreenPrimary else SlateBluePrimary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        Column {
                                            Text(
                                                text = item.originalFileName,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "${item.fileSizeFormatted} • ${item.pageCount} page(s)",
                                                fontSize = 10.5.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                                            )
                                        }
                                    }

                                    // Individual Roman / Scolaire Toggle badge (SVG icons, no emojis)
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (item.isRoman) BibliobfGreenPrimary.copy(alpha = 0.2f) else SlateBluePrimary.copy(alpha = 0.2f),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                val newIsRoman = !item.isRoman
                                                parsedItems[index] = if (newIsRoman) {
                                                    item.copy(
                                                        isRoman = true,
                                                        category = "Roman burkinabè",
                                                        gradeLevel = "Tous niveaux",
                                                        subject = "Littérature",
                                                        docType = "Roman",
                                                        author = item.author.ifBlank { defaultAuthor }
                                                    )
                                                } else {
                                                    val reclassified = AiDocClassifier().analyzeDocument(item.originalFileName)
                                                    item.copy(
                                                        isRoman = false,
                                                        category = reclassified.category.ifBlank { "Scolaire" },
                                                        gradeLevel = reclassified.gradeLevel.ifBlank { currentUser?.gradeLevel ?: "Tous niveaux" },
                                                        subject = reclassified.subject.ifBlank { "Français" },
                                                        docType = reclassified.docType.ifBlank { "Sujet" },
                                                        author = if (isAdmin) "Mhd Sissaogo" else (currentUser?.fullName ?: "Mhd Sissaogo")
                                                    )
                                                }
                                            }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (item.isRoman) Icons.Filled.AutoStories else Icons.Filled.School,
                                                contentDescription = null,
                                                tint = if (item.isRoman) BibliobfGreenPrimary else SlateBluePrimary,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = if (item.isRoman) "Roman" else "Scolaire",
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (item.isRoman) BibliobfGreenPrimary else SlateBluePrimary
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(4.dp))

                                    // Expand / Collapse customization
                                    IconButton(
                                        onClick = {
                                            parsedItems[index] = item.copy(isExpanded = !item.isExpanded)
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (item.isExpanded) Icons.Filled.ExpandLess else Icons.Filled.Tune,
                                            contentDescription = if (item.isExpanded) "Réduire" else "Personnaliser",
                                            tint = if (item.isExpanded) (if (item.isRoman) BibliobfGreenPrimary else SlateBluePrimary) else Color.Gray,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    // Remove button (Trash)
                                    IconButton(
                                        onClick = { parsedItems.removeAt(index) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.DeleteOutline,
                                            contentDescription = "Ne pas importer",
                                            tint = Color(0xFFEF4444),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                // Editable Title Field
                                OutlinedTextField(
                                    value = item.title,
                                    onValueChange = { newTitle ->
                                        parsedItems[index] = item.copy(title = newTitle)
                                    },
                                    label = { Text("Titre final du document #${index + 1}", fontSize = 10.5.sp) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(8.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = if (item.isRoman) BibliobfGreenPrimary else SlateBluePrimary
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )

                                // Detected metadata badges directly visible on the card
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp)
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (item.isRoman) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = BibliobfGreenPrimary.copy(alpha = 0.15f)
                                        ) {
                                            Text(
                                                text = item.category,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = BibliobfGreenPrimary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                        if (item.author.isNotBlank()) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
                                            ) {
                                                Text(
                                                    text = item.author,
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    } else {
                                        // Matière
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = SlateBluePrimary.copy(alpha = 0.15f)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.MenuBook,
                                                    contentDescription = null,
                                                    tint = SlateBluePrimary,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = item.subject,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = SlateBluePrimary
                                                )
                                            }
                                        }

                                        // Classe
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = Color(0xFF0284C7).copy(alpha = 0.15f)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.School,
                                                    contentDescription = null,
                                                    tint = Color(0xFF0284C7),
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = item.gradeLevel,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFF0284C7)
                                                )
                                            }
                                        }

                                        // Type
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = Color(0xFFF59E0B).copy(alpha = 0.15f)
                                        ) {
                                            Text(
                                                text = item.docType,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFFD97706),
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    // Toggle expand button to customize
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                parsedItems[index] = item.copy(isExpanded = !item.isExpanded)
                                            }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (item.isExpanded) Icons.Filled.ExpandLess else Icons.Filled.Tune,
                                                contentDescription = null,
                                                tint = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(
                                                text = if (item.isExpanded) "Fermer" else "Modifier",
                                                fontSize = 10.5.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                                            )
                                        }
                                    }
                                }

                                // Individual Customization Section
                                AnimatedVisibility(visible = item.isExpanded) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 10.dp)
                                            .background(
                                                if (isDark) Color(0xFF0F172A).copy(alpha = 0.7f) else Color(0xFFF1F5F9),
                                                RoundedCornerShape(8.dp)
                                            )
                                            .padding(10.dp)
                                    ) {
                                        if (item.isRoman) {
                                            Text(
                                                text = "Auteur de ce livre :",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            OutlinedTextField(
                                                value = item.author,
                                                onValueChange = { newAuthor ->
                                                    parsedItems[index] = item.copy(author = newAuthor)
                                                },
                                                placeholder = { Text("Auteur (ex: Nazi Boni, Mhd Sissaogo)") },
                                                singleLine = true,
                                                shape = RoundedCornerShape(8.dp),
                                                colors = OutlinedTextFieldDefaults.colors(
                                                    focusedBorderColor = BibliobfGreenPrimary
                                                ),
                                                modifier = Modifier.fillMaxWidth()
                                            )

                                            Spacer(modifier = Modifier.height(8.dp))

                                            Text(
                                                text = "Genre littéraire :",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                novelGenres.forEach { genre ->
                                                    val isSel = item.category == genre
                                                    FilterChip(
                                                        selected = isSel,
                                                        onClick = { parsedItems[index] = item.copy(category = genre) },
                                                        label = { Text(genre, fontSize = 10.5.sp) },
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = BibliobfGreenPrimary,
                                                            selectedLabelColor = Color.White
                                                        )
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(8.dp))

                                            Text(
                                                text = "Public recommandé :",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                novelTargets.forEach { target ->
                                                    val isSel = item.gradeLevel == target
                                                    FilterChip(
                                                        selected = isSel,
                                                        onClick = { parsedItems[index] = item.copy(gradeLevel = target) },
                                                        label = { Text(target, fontSize = 10.5.sp) },
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = BibliobfGreenPrimary,
                                                            selectedLabelColor = Color.White
                                                        )
                                                    )
                                                }
                                            }
                                        } else {
                                            Text(
                                                text = "Classe / Niveau :",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                gradesList.forEach { gr ->
                                                    val isSel = item.gradeLevel == gr
                                                    FilterChip(
                                                        selected = isSel,
                                                        onClick = { parsedItems[index] = item.copy(gradeLevel = gr) },
                                                        label = { Text(gr, fontSize = 10.5.sp) },
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = SlateBluePrimary,
                                                            selectedLabelColor = Color.White
                                                        )
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(8.dp))

                                            Text(
                                                text = "Matière :",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                subjectsList.forEach { subj ->
                                                    val isSel = item.subject == subj
                                                    FilterChip(
                                                        selected = isSel,
                                                        onClick = { parsedItems[index] = item.copy(subject = subj) },
                                                        label = { Text(subj, fontSize = 10.5.sp) },
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = SlateBluePrimary,
                                                            selectedLabelColor = Color.White
                                                        )
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(8.dp))

                                            Text(
                                                text = "Type de document :",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                docTypesList.forEach { dt ->
                                                    val isSel = item.docType == dt
                                                    FilterChip(
                                                        selected = isSel,
                                                        onClick = { parsedItems[index] = item.copy(docType = dt) },
                                                        label = { Text(dt, fontSize = 10.5.sp) },
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = SlateBluePrimary,
                                                            selectedLabelColor = Color.White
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
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 5. PROGRESS OR ACTION BUTTONS
                if (isImporting) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        LinearProgressIndicator(
                            progress = {
                                if (importProgressTotal > 0) importProgressCurrent.toFloat() / importProgressTotal else 0f
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = if (globalIsRomanMode) BibliobfGreenPrimary else SlateBluePrimary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Importation $importProgressCurrent / $importProgressTotal : $currentImportingName...",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (globalIsRomanMode) BibliobfGreenPrimary else SlateBluePrimary
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                SharedImportManager.clearPending()
                                onDismiss()
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(0.4f)
                        ) {
                            Text("Annuler", fontSize = 13.sp)
                        }

                        Button(
                            onClick = {
                                if (parsedItems.isEmpty()) return@Button
                                isImporting = true
                                importProgressTotal = parsedItems.size
                                importProgressCurrent = 0

                                coroutineScope.launch {
                                    val batchToImport = parsedItems.map { p ->
                                        val cleanTitle = p.title.ifBlank { p.originalFileName.removeSuffix(".pdf").removeSuffix(".PDF") }
                                        AdminBatchPdfItem(
                                            originalFileName = p.originalFileName,
                                            fileBytes = ByteArray(0),
                                            sourceUri = p.uri,
                                            title = cleanTitle,
                                            subject = if (p.isRoman) "Littérature" else p.subject,
                                            gradeLevel = p.gradeLevel,
                                            docType = if (p.isRoman) "Roman" else p.docType,
                                            category = if (p.isRoman) p.category else (if (p.gradeLevel.startsWith("3")) "BEPC" else if (p.gradeLevel.startsWith("T") || p.gradeLevel.startsWith("1")) "BAC" else "Scolaire"),
                                            year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR),
                                            description = if (p.isRoman) "Roman ${p.category} certifié et disponible sur BiblioBF."
                                            else "Document scolaire certifié sur BiblioBF (${p.subject} - ${p.gradeLevel}).",
                                            pageCount = p.pageCount,
                                            fileSizeFormatted = p.fileSizeFormatted,
                                            author = if (p.isRoman) p.author.ifBlank { "Mhd Sissaogo" }
                                            else (if (isAdmin) "Mhd Sissaogo" else (currentUser?.fullName ?: "Mhd Sissaogo"))
                                        )
                                    }

                                    val count = repository.importSharedExternalDocuments(
                                        context = context,
                                        items = batchToImport,
                                        uploaderId = currentUser?.id ?: (if (isAdmin) "admin_master_sissaogo" else "shared_user"),
                                        uploaderName = if (isAdmin) "Mhd Sissaogo" else (currentUser?.fullName ?: "Mhd Sissaogo"),
                                        isAdmin = isAdmin,
                                        onProgress = { current, total, name ->
                                            importProgressCurrent = current
                                            importProgressTotal = total
                                            currentImportingName = name
                                        }
                                    )

                                    withContext(Dispatchers.Main) {
                                        isImporting = false
                                        SharedImportManager.clearPending()
                                        val toastMsg = if (batchToImport.all { it.category.contains("Roman") || it.subject == "Littérature" }) {
                                            "$count roman(s) vérifié(s) et importé(s) dans la bibliothèque !"
                                        } else {
                                            "$count document(s) vérifié(s) et classé(s) avec succès !"
                                        }
                                        Toast.makeText(context, toastMsg, Toast.LENGTH_LONG).show()
                                        onImportCompleted(count, globalIsRomanMode)
                                        onDismiss()
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (globalIsRomanMode) BibliobfGreenPrimary else SlateBluePrimary
                            ),
                            modifier = Modifier
                                .weight(0.6f)
                                .testTag("btn_confirm_import_batch")
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Laisser passer (${parsedItems.size})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

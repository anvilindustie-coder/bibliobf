package com.example.ui.screens.admin

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AstuceEntity
import com.example.data.model.FlashcardDeckEntity
import com.example.data.model.FlashcardItemEntity
import com.example.data.model.QuizEntity
import com.example.data.model.QuizQuestionEntity
import com.example.data.repository.BibliobfRepository
import com.example.util.HapticHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminLearningToolsManagementView(
    repository: BibliobfRepository,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var selectedSubSection by remember { mutableIntStateOf(0) } // 0: Astuces, 1: Flashcards, 2: Quiz

    // Data streams
    val allAstuces by repository.getAllAstuces().collectAsStateWithLifecycle(initialValue = emptyList())
    val allDecks by repository.getAllFlashcardDecks().collectAsStateWithLifecycle(initialValue = emptyList())
    val allQuizzes by repository.getAllQuizzes().collectAsStateWithLifecycle(initialValue = emptyList())

    // Dialog states
    var showAddAstuceDialog by remember { mutableStateOf(false) }
    var showImportAstucesDialog by remember { mutableStateOf(false) }
    var showAddDeckDialog by remember { mutableStateOf(false) }
    var showImportFlashcardsDialog by remember { mutableStateOf(false) }
    var showAddQuizDialog by remember { mutableStateOf(false) }
    var showImportQuizDialog by remember { mutableStateOf(false) }

    // Universal Package Importer states
    var showUniversalPackageImportDialog by remember { mutableStateOf(false) }
    var packageJsonInput by remember { mutableStateOf("") }
    var packageAnalysisResult by remember { mutableStateOf<com.example.data.repository.EducationalPackageImportResult?>(null) }

    val jsonFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                try {
                    val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                    val analysis = repository.analyzeEducationalPackageJson(content)
                    withContext(Dispatchers.Main) {
                        packageJsonInput = content
                        packageAnalysisResult = analysis
                        showUniversalPackageImportDialog = true
                        Toast.makeText(context, "Fichier JSON chargé !", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Erreur lecture fichier: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Universal Package Importer Banner
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF0F172A),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Inventory2,
                            contentDescription = null,
                            tint = Color(0xFF818CF8),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Importer un Package JSON",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 15.sp
                        )
                    }
                    Text(
                        text = "Importez des fichiers complets (Quiz, Flashcards, Astuces)",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp
                    )
                }

                Button(
                    onClick = {
                        packageJsonInput = ""
                        packageAnalysisResult = null
                        showUniversalPackageImportDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6366F1)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Importer", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Sub-tabs (Astuces, Flashcards, Quiz)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFE2E8F0))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val tabs = listOf("Astuces (${allAstuces.size})", "Flashcards (${allDecks.size})", "Quiz (${allQuizzes.size})")
            tabs.forEachIndexed { index, title ->
                val isSelected = selectedSubSection == index
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            HapticHelper.performClick(context)
                            selectedSubSection = index
                        },
                    color = if (isSelected) Color(0xFF0F172A) else Color.Transparent,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = title,
                        color = if (isSelected) Color.White else Color(0xFF475569),
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        when (selectedSubSection) {
            0 -> {
                // ASTUCES SECTION
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { showAddAstuceDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF6D00)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Nouvelle Astuce", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = { showImportAstucesDialog = true },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Importer JSON", fontSize = 12.sp)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (allAstuces.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Aucune astuce enregistrée.\nCliquez sur 'Nouvelle Astuce' ou 'Importer JSON' pour en ajouter.",
                            color = Color.Gray,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 20.dp)
                    ) {
                        items(allAstuces, key = { it.id }) { astuce ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White,
                                shadowElevation = 1.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = astuce.title,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = Color(0xFF0F172A)
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "${astuce.category} • ${astuce.gradeLevel} • ${astuce.readingTimeMinutes} min • ${astuce.difficultyLevel}",
                                            fontSize = 12.sp,
                                            color = Color(0xFF64748B)
                                        )
                                        if (!astuce.pdfUri.isNullOrBlank()) {
                                            Text(
                                                text = "Document attaché (lecture fluide intégrée)",
                                                fontSize = 11.sp,
                                                color = Color(0xFF16A34A),
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = {
                                            coroutineScope.launch {
                                                repository.deleteAstuce(astuce.id)
                                                snackbarHostState.showSnackbar("Astuce supprimée")
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Supprimer", tint = Color(0xFFEF4444))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                // FLASHCARDS SECTION
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { showAddDeckDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Nouveau Paquet", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = { showImportFlashcardsDialog = true },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Importer JSON", fontSize = 12.sp)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (allDecks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Aucun paquet de flashcards.\nAjoutez des paquets manuellement ou importez-les par fichier JSON.",
                            color = Color.Gray,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 20.dp)
                    ) {
                        items(allDecks, key = { it.id }) { deck ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White,
                                shadowElevation = 1.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = deck.title,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = Color(0xFF0F172A)
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "${deck.gradeLevel} • ${deck.subject} • ${deck.cardCount} cartes",
                                            fontSize = 12.sp,
                                            color = Color(0xFF64748B)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            coroutineScope.launch {
                                                repository.deleteFlashcardDeck(deck.id)
                                                snackbarHostState.showSnackbar("Paquet supprimé")
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Supprimer", tint = Color(0xFFEF4444))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                // QUIZ SECTION
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { showAddQuizDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Nouveau Quiz", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = { showImportQuizDialog = true },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Importer JSON", fontSize = 12.sp)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (allQuizzes.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Aucun quiz enregistré.\nCréez un quiz manuellement ou importez-en plusieurs via JSON.",
                            color = Color.Gray,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 20.dp)
                    ) {
                        items(allQuizzes, key = { it.id }) { quiz ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White,
                                shadowElevation = 1.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = quiz.title,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = Color(0xFF0F172A)
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "${quiz.gradeLevel} • ${quiz.subject} • ${quiz.totalQuestions} questions",
                                            fontSize = 12.sp,
                                            color = Color(0xFF64748B)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            coroutineScope.launch {
                                                repository.deleteQuiz(quiz.id)
                                                snackbarHostState.showSnackbar("Quiz supprimé")
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Supprimer", tint = Color(0xFFEF4444))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------
    // MODAL DIALOGS: ADD ASTUCE
    // -------------------------------------------------------------
    if (showAddAstuceDialog) {
        var title by remember { mutableStateOf("") }
        var subtitle by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("Révision") }
        var gradeLevel by remember { mutableStateOf("Tous") }
        var readingTime by remember { mutableStateOf("3") }
        var difficulty by remember { mutableStateOf("Facile") }
        var selectedPdfUri by remember { mutableStateOf<String?>(null) }
        var selectedPdfName by remember { mutableStateOf("") }
        var thumbnailUri by remember { mutableStateOf<String?>(null) }
        var thumbnailName by remember { mutableStateOf("") }
        var customImageUrl by remember { mutableStateOf("") }
        var summary by remember { mutableStateOf("") }
        var bonusTip by remember { mutableStateOf("") }

        val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                coroutineScope.launch(Dispatchers.IO) {
                    try {
                        val fileName = "astuce_thumb_${System.currentTimeMillis()}.png"
                        val destFile = File(context.filesDir, fileName)
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(destFile).use { output ->
                                input.copyTo(output)
                            }
                        }
                        withContext(Dispatchers.Main) {
                            thumbnailUri = destFile.absolutePath
                            thumbnailName = fileName
                            Toast.makeText(context, "Miniature sélectionnée !", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "Erreur sélection image: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }

        val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                coroutineScope.launch(Dispatchers.IO) {
                    try {
                        val fileName = "astuce_doc_${System.currentTimeMillis()}.pdf"
                        val destFile = File(context.filesDir, fileName)
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(destFile).use { output ->
                                input.copyTo(output)
                            }
                        }
                        withContext(Dispatchers.Main) {
                            selectedPdfUri = destFile.absolutePath
                            selectedPdfName = fileName
                            Toast.makeText(context, "Document attaché avec succès !", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "Erreur attachement document: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }

        Dialog(
            onDismissRequest = { showAddAstuceDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .fillMaxHeight(0.9f),
                shape = RoundedCornerShape(24.dp),
                color = Color.White
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Ajouter une Astuce", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        IconButton(onClick = { showAddAstuceDialog = false }) {
                            Icon(Icons.Filled.Close, contentDescription = "Fermer")
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Titre de l'astuce") },
                        placeholder = { Text("Ex: 5 astuces pour mieux réviser ses cours") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = subtitle,
                        onValueChange = { subtitle = it },
                        label = { Text("Sous-titre / Court résumé") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = category,
                            onValueChange = { category = it },
                            label = { Text("Catégorie") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = gradeLevel,
                            onValueChange = { gradeLevel = it },
                            label = { Text("Niveau") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = readingTime,
                            onValueChange = { readingTime = it },
                            label = { Text("Durée (min)") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = difficulty,
                            onValueChange = { difficulty = it },
                            label = { Text("Difficulté") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Thumbnail / Illustration picker
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { imagePicker.launch("image/*") },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (thumbnailUri != null) Color(0xFF10B981) else Color(0xFF334155)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (thumbnailUri != null) "Miniature choisie ✓" else "Image / Miniature",
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }

                        // Document attachment button
                        Button(
                            onClick = { pdfPicker.launch("application/pdf") },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selectedPdfUri != null) Color(0xFF16A34A) else Color(0xFF0F172A)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (selectedPdfUri != null) "Document ✓" else "Attacher PDF",
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = customImageUrl,
                        onValueChange = { customImageUrl = it },
                        label = { Text("Ou URL d'image (Web HTTPS)") },
                        placeholder = { Text("https://.../mon_illustration.png") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = summary,
                        onValueChange = { summary = it },
                        label = { Text("Contenu rédigé / Note d'explication") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = bonusTip,
                        onValueChange = { bonusTip = it },
                        label = { Text("Astuce bonus (optionnel)") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    Button(
                        onClick = {
                            if (title.isNotBlank()) {
                                coroutineScope.launch {
                                    val resolvedThumbnail = customImageUrl.trim().ifBlank { thumbnailUri }
                                    val astuce = AstuceEntity(
                                        title = title.trim(),
                                        subtitle = subtitle.trim(),
                                        category = category.trim().ifBlank { "Révision" },
                                        gradeLevel = gradeLevel.trim().ifBlank { "Tous" },
                                        readingTimeMinutes = readingTime.toIntOrNull() ?: 3,
                                        difficultyLevel = difficulty.trim().ifBlank { "Facile" },
                                        thumbnailUri = resolvedThumbnail,
                                        pdfUri = selectedPdfUri,
                                        contentSummary = summary.trim(),
                                        bonusTip = bonusTip.trim()
                                    )
                                    repository.saveAstuce(astuce)
                                    showAddAstuceDialog = false
                                    snackbarHostState.showSnackbar("Astuce ajoutée avec succès !")
                                }
                            }
                        },
                        enabled = title.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF6D00)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text("Enregistrer l'astuce", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------
    // MODAL DIALOGS: IMPORT ASTUCES (JSON)
    // -------------------------------------------------------------
    if (showImportAstucesDialog) {
        var jsonText by remember { mutableStateOf("") }
        val sampleAstuceJson = """[
  {
    "title": "5 astuces pour mieux réviser ses cours",
    "subtitle": "Méthodes simples et efficaces pour retenir l'essentiel",
    "category": "Révision",
    "gradeLevel": "Tous",
    "readingTimeMinutes": 3,
    "difficultyLevel": "Facile",
    "contentSummary": "Réviser régulièrement par tranches de 25 minutes est le secret des élèves majors.",
    "keyPointsJson": "[\"Réviser régulièrement est la clé de la réussite\", \"Une bonne méthode vaut mieux qu'un long temps de révision\", \"Varier les techniques aide à mieux mémoriser\"]",
    "bonusTip": "Teste-toi régulièrement avec des quiz ou des flashcards."
  }
]"""

        Dialog(
            onDismissRequest = { showImportAstucesDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .fillMaxHeight(0.85f),
                shape = RoundedCornerShape(24.dp),
                color = Color.White
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Importer des Astuces (JSON)", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        IconButton(onClick = { showImportAstucesDialog = false }) {
                            Icon(Icons.Filled.Close, contentDescription = "Fermer")
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        "Collez un tableau JSON contenant vos astuces. Le système les intègre directement dans la base de données sans mise à jour d'application.",
                        fontSize = 12.sp,
                        color = Color(0xFF64748B)
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    TextButton(onClick = { jsonText = sampleAstuceJson }) {
                        Text("Charger le modèle d'exemple", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedTextField(
                        value = jsonText,
                        onValueChange = { jsonText = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        placeholder = { Text("Collez votre JSON ici...") },
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = {
                            coroutineScope.launch {
                                val count = repository.importAstucesFromJson(jsonText)
                                showImportAstucesDialog = false
                                snackbarHostState.showSnackbar("$count astuce(s) importée(s) avec succès !")
                            }
                        },
                        enabled = jsonText.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Importer dans l'application", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------
    // MODAL DIALOGS: ADD / IMPORT FLASHCARDS
    // -------------------------------------------------------------
    if (showImportFlashcardsDialog) {
        var jsonText by remember { mutableStateOf("") }
        val sampleFlashcardJson = """[
  {
    "title": "Théorème de Pythagore",
    "gradeLevel": "3e",
    "subject": "Mathématiques",
    "items": [
      {
        "question": "Qu'est-ce que l'égalité de Pythagore dans un triangle rectangle en A ?",
        "answer": "BC² = AB² + AC² (le carré de l'hypoténuse est égal à la somme des carrés des deux autres côtés)."
      },
      {
        "question": "À quoi sert la réciproque de Pythagore ?",
        "answer": "Elle permet de démontrer qu'un triangle est rectangle."
      }
    ]
  }
]"""

        Dialog(
            onDismissRequest = { showImportFlashcardsDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .fillMaxHeight(0.85f),
                shape = RoundedCornerShape(24.dp),
                color = Color.White
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Importer Flashcards (JSON)", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        IconButton(onClick = { showImportFlashcardsDialog = false }) {
                            Icon(Icons.Filled.Close, contentDescription = "Fermer")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    TextButton(onClick = { jsonText = sampleFlashcardJson }) {
                        Text("Charger le modèle d'exemple", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedTextField(
                        value = jsonText,
                        onValueChange = { jsonText = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        placeholder = { Text("Collez le JSON des flashcards ici...") },
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = {
                            coroutineScope.launch {
                                val count = repository.importFlashcardsFromJson(jsonText)
                                showImportFlashcardsDialog = false
                                snackbarHostState.showSnackbar("$count paquet(s) de flashcards importé(s) !")
                            }
                        },
                        enabled = jsonText.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Importer les Flashcards", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------
    // MODAL DIALOGS: IMPORT QUIZ
    // -------------------------------------------------------------
    if (showImportQuizDialog) {
        var jsonText by remember { mutableStateOf("") }
        val sampleQuizJson = """[
  {
    "title": "Quiz Mathématiques 3e - Théorèmes",
    "gradeLevel": "3e",
    "subject": "Mathématiques",
    "questions": [
      {
        "questionText": "Dans un triangle ABC rectangle en A, quelle est l'hypoténuse ?",
        "optionA": "Le côté BC",
        "optionB": "Le côté AB",
        "optionC": "Le côté AC",
        "optionD": "La hauteur issue de A",
        "correctOptionIndex": 0,
        "explanation": "L'hypoténuse est toujours le côté opposé à l'angle droit."
      }
    ]
  }
]"""

        Dialog(
            onDismissRequest = { showImportQuizDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .fillMaxHeight(0.85f),
                shape = RoundedCornerShape(24.dp),
                color = Color.White
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Importer Quiz (JSON)", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        IconButton(onClick = { showImportQuizDialog = false }) {
                            Icon(Icons.Filled.Close, contentDescription = "Fermer")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    TextButton(onClick = { jsonText = sampleQuizJson }) {
                        Text("Charger le modèle d'exemple", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedTextField(
                        value = jsonText,
                        onValueChange = { jsonText = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        placeholder = { Text("Collez le JSON des quiz ici...") },
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = {
                            coroutineScope.launch {
                                val count = repository.importQuizzesFromJson(jsonText)
                                showImportQuizDialog = false
                                snackbarHostState.showSnackbar("$count quiz importé(s) avec succès !")
                            }
                        },
                        enabled = jsonText.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Importer les Quiz", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------
    // MODAL DIALOGS: ADD SINGLE FLASHCARD DECK (WITH QUESTIONS JSON)
    // -------------------------------------------------------------
    if (showAddDeckDialog) {
        var deckTitle by remember { mutableStateOf("") }
        var deckSubject by remember { mutableStateOf("Mathématiques") }
        var deckGrade by remember { mutableStateOf("3e") }
        var cardsJson by remember { mutableStateOf("") }
        val sampleCards = """[
  {
    "question": "Qu'est-ce qu'une équation ?",
    "answer": "Une égalité contenant une ou plusieurs inconnues à déterminer."
  },
  {
    "question": "Formule de l'aire d'un triangle ?",
    "answer": "(Base × Hauteur) / 2"
  }
]"""

        Dialog(
            onDismissRequest = { showAddDeckDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .fillMaxHeight(0.9f),
                shape = RoundedCornerShape(24.dp),
                color = Color.White
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Nouveau Paquet Flashcards", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        IconButton(onClick = { showAddDeckDialog = false }) {
                            Icon(Icons.Filled.Close, contentDescription = "Fermer")
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    OutlinedTextField(
                        value = deckTitle,
                        onValueChange = { deckTitle = it },
                        label = { Text("Titre du paquet") },
                        placeholder = { Text("Ex: Équations & Inéquations") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = deckSubject,
                            onValueChange = { deckSubject = it },
                            label = { Text("Matière") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = deckGrade,
                            onValueChange = { deckGrade = it },
                            label = { Text("Classe / Niveau") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Cartes mémoires (JSON)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        TextButton(onClick = { cardsJson = sampleCards }) {
                            Text("Exemple", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedTextField(
                        value = cardsJson,
                        onValueChange = { cardsJson = it },
                        label = { Text("Collez les questions/réponses générées par l'IA") },
                        placeholder = { Text(sampleCards) },
                        minLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Button(
                        onClick = {
                            if (deckTitle.isNotBlank()) {
                                coroutineScope.launch {
                                    val deckId = java.util.UUID.randomUUID().toString()
                                    val items = mutableListOf<FlashcardItemEntity>()
                                    if (cardsJson.isNotBlank()) {
                                        try {
                                            val arr = org.json.JSONArray(cardsJson.trim())
                                            for (k in 0 until arr.length()) {
                                                val c = arr.getJSONObject(k)
                                                items.add(
                                                    FlashcardItemEntity(
                                                        deckId = deckId,
                                                        question = c.getString("question"),
                                                        answer = c.getString("answer")
                                                    )
                                                )
                                            }
                                        } catch (e: Exception) {
                                            android.util.Log.e("AdminDeck", "Erreur JSON cartes: ${e.message}")
                                        }
                                    }
                                    val deck = FlashcardDeckEntity(
                                        id = deckId,
                                        title = deckTitle.trim(),
                                        gradeLevel = deckGrade.trim().ifBlank { "3e" },
                                        subject = deckSubject.trim().ifBlank { "Mathématiques" },
                                        cardCount = items.size
                                    )
                                    repository.saveDeckWithItems(deck, items)
                                    showAddDeckDialog = false
                                    snackbarHostState.showSnackbar("Paquet « ${deck.title} » créé avec ${items.size} carte(s) !")
                                }
                            }
                        },
                        enabled = deckTitle.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text("Enregistrer le paquet", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------
    // MODAL DIALOGS: ADD SINGLE QUIZ (WITH QUESTIONS JSON)
    // -------------------------------------------------------------
    if (showAddQuizDialog) {
        var quizTitle by remember { mutableStateOf("") }
        var quizSubject by remember { mutableStateOf("Histoire-Géo") }
        var quizGrade by remember { mutableStateOf("3e") }
        var quizDifficulty by remember { mutableStateOf("MOYEN") }
        var quizDuration by remember { mutableStateOf("10") }
        var questionsJson by remember { mutableStateOf("") }
        val sampleQuestions = """[
  {
    "questionText": "Quelle est la capitale politique du Burkina Faso ?",
    "optionA": "Bobo-Dioulasso",
    "optionB": "Ouagadougou",
    "optionC": "Koudougou",
    "optionD": "Banfora",
    "correctOptionIndex": 1,
    "explanation": "Ouagadougou est la capitale du Burkina Faso."
  }
]"""

        Dialog(
            onDismissRequest = { showAddQuizDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .fillMaxHeight(0.9f),
                shape = RoundedCornerShape(24.dp),
                color = Color.White
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Nouveau Quiz", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        IconButton(onClick = { showAddQuizDialog = false }) {
                            Icon(Icons.Filled.Close, contentDescription = "Fermer")
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    OutlinedTextField(
                        value = quizTitle,
                        onValueChange = { quizTitle = it },
                        label = { Text("Titre du quiz") },
                        placeholder = { Text("Ex: Quiz Histoire - Révolution d'août 1984") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = quizSubject,
                            onValueChange = { quizSubject = it },
                            label = { Text("Matière") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = quizGrade,
                            onValueChange = { quizGrade = it },
                            label = { Text("Classe / Niveau") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = quizDifficulty,
                            onValueChange = { quizDifficulty = it },
                            label = { Text("Difficulté (FACILE/MOYEN/DIFFICILE)") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = quizDuration,
                            onValueChange = { quizDuration = it },
                            label = { Text("Durée (min)") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Questions du quiz (JSON)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        TextButton(onClick = { questionsJson = sampleQuestions }) {
                            Text("Exemple", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedTextField(
                        value = questionsJson,
                        onValueChange = { questionsJson = it },
                        label = { Text("Collez les questions générées par l'IA") },
                        placeholder = { Text(sampleQuestions) },
                        minLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Button(
                        onClick = {
                            if (quizTitle.isNotBlank()) {
                                coroutineScope.launch {
                                    val quizId = java.util.UUID.randomUUID().toString()
                                    val questions = mutableListOf<QuizQuestionEntity>()
                                    if (questionsJson.isNotBlank()) {
                                        try {
                                            val arr = org.json.JSONArray(questionsJson.trim())
                                            for (k in 0 until arr.length()) {
                                                val q = arr.getJSONObject(k)
                                                questions.add(
                                                    QuizQuestionEntity(
                                                        quizId = quizId,
                                                        questionText = q.getString("questionText"),
                                                        optionA = q.getString("optionA"),
                                                        optionB = q.getString("optionB"),
                                                        optionC = q.getString("optionC"),
                                                        optionD = q.getString("optionD"),
                                                        correctOptionIndex = q.optInt("correctOptionIndex", q.optInt("correctOption", 0)),
                                                        explanation = q.optString("explanation", "")
                                                    )
                                                )
                                            }
                                        } catch (e: Exception) {
                                            android.util.Log.e("AdminQuiz", "Erreur JSON questions: ${e.message}")
                                        }
                                    }
                                    val quiz = QuizEntity(
                                        id = quizId,
                                        title = quizTitle.trim(),
                                        gradeLevel = quizGrade.trim().ifBlank { "3e" },
                                        subject = quizSubject.trim().ifBlank { "Histoire-Géo" },
                                        totalQuestions = questions.size
                                    )
                                    repository.saveQuizWithQuestions(quiz, questions)
                                    showAddQuizDialog = false
                                    snackbarHostState.showSnackbar("Quiz « ${quiz.title} » créé avec ${questions.size} question(s) !")
                                }
                            }
                        },
                        enabled = quizTitle.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text("Enregistrer le quiz", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------
    // MODAL DIALOG: UNIVERSAL PACKAGE IMPORTER
    // -------------------------------------------------------------
    if (showUniversalPackageImportDialog) {
        val samplePackageJson = """{
  "schemaVersion": "1.0",
  "platform": "BiblioBF",
  "contentType": "educational_package",
  "metadata": {
    "title": "Cours complet de Physique-Chimie",
    "subject": "Physique-Chimie",
    "gradeLevel": "3e",
    "sourceDocument": "Cours_3e.pdf"
  },
  "quizzes": [
    {
      "title": "Quiz - Les Atomes et Ions",
      "questions": [
        {
          "questionText": "Quel est le symbole chimique du Carbone ?",
          "optionA": "C",
          "optionB": "Ca",
          "optionC": "Co",
          "optionD": "Cl",
          "correctOptionIndex": 0,
          "explanation": "Le symbole du Carbone est C."
        }
      ]
    }
  ],
  "flashcards": [
    {
      "title": "Formules de Chimie",
      "cards": [
        {
          "question": "Masse volumique ?",
          "answer": "ρ = m / V"
        }
      ]
    }
  ],
  "tips": [
    {
      "title": "Comment mémoriser le tableau périodique ?",
      "category": "Mémoire",
      "readingTimeMinutes": 3,
      "contentSummary": "Utilise des phrases mnémotechniques simples."
    }
  ]
}"""

        Dialog(
            onDismissRequest = { showUniversalPackageImportDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.95f)
                    .fillMaxHeight(0.9f),
                shape = RoundedCornerShape(24.dp),
                color = Color.White
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.FileUpload, contentDescription = null, tint = Color(0xFF6366F1), modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Importer des contenus (JSON)", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        }
                        IconButton(onClick = { showUniversalPackageImportDialog = false }) {
                            Icon(Icons.Filled.Close, contentDescription = "Fermer")
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { jsonFilePicker.launch("*/*") },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F172A)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Choisir un fichier .json", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {
                                packageJsonInput = samplePackageJson
                                packageAnalysisResult = repository.analyzeEducationalPackageJson(samplePackageJson)
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Exemple Package", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = packageJsonInput,
                        onValueChange = { text ->
                            packageJsonInput = text
                            packageAnalysisResult = if (text.isNotBlank()) repository.analyzeEducationalPackageJson(text) else null
                        },
                        label = { Text("Coller ou éditer le contenu JSON") },
                        placeholder = { Text("Collez votre JSON de Quiz, Flashcards, Astuces ou Package complet...") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Analysis Preview Card
                    val analysis = packageAnalysisResult
                    if (analysis != null) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (analysis.errorMessage != null) Color(0xFFFEF2F2) else Color(0xFFF0FDF4),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (analysis.errorMessage != null) Color(0xFFFCA5A5) else Color(0xFF86EFAC)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                if (analysis.errorMessage != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Warning, contentDescription = null, tint = Color(0xFFDC2626), modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(analysis.errorMessage, color = Color(0xFF991B1B), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Filled.Analytics,
                                            contentDescription = null,
                                            tint = Color(0xFF166534),
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("APERÇU DE L'IMPORTATION", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF166534))
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    if (!analysis.metadataTitle.isNullOrBlank()) {
                                        Text("Document: ${analysis.metadataTitle}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF15803D))
                                    }
                                    if (!analysis.metadataSubject.isNullOrBlank() || !analysis.metadataGradeLevel.isNullOrBlank()) {
                                        Text("Matière: ${analysis.metadataSubject ?: "Général"} • Classe: ${analysis.metadataGradeLevel ?: "Tous"}", fontSize = 12.sp, color = Color(0xFF16A34A))
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.Psychology, contentDescription = null, tint = Color(0xFF166534), modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Quiz: ${analysis.quizzesCount}", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.Style, contentDescription = null, tint = Color(0xFF166534), modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Flashcards: ${analysis.flashcardsCount}", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.Lightbulb, contentDescription = null, tint = Color(0xFF166534), modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Astuces: ${analysis.astucesCount}", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    Button(
                        onClick = {
                            coroutineScope.launch {
                                val res = repository.importEducationalPackageFromJson(packageJsonInput)
                                if (res.errorMessage != null) {
                                    snackbarHostState.showSnackbar(res.errorMessage)
                                } else {
                                    showUniversalPackageImportDialog = false
                                    snackbarHostState.showSnackbar("✓ Importation réussie : ${res.quizzesCount} quiz, ${res.flashcardsCount} flashcards, ${res.astucesCount} astuce(s) !")
                                }
                            }
                        },
                        enabled = analysis != null && analysis.errorMessage == null && analysis.totalCount > 0,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6366F1)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text(
                            text = if (analysis != null && analysis.totalCount > 0) "Confirmer l'importation (${analysis.totalCount} éléments)" else "Confirmer l'importation",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}


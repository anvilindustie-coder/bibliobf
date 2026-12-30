package com.example.ui.screens.learn

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.QuizEntity
import com.example.data.model.QuizQuestionEntity
import com.example.data.repository.BibliobfRepository
import com.example.ui.theme.*
import com.example.util.DocumentStudyRegenerator
import com.example.util.HapticHelper
import com.example.util.StudyCoverageMode
import com.example.util.StudyPageCoverageStore
import com.example.util.StudyShareHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

enum class QuizPlayMode {
    TRAINING,
    EXAM
}

private fun formatQuizSeconds(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return if (mins > 0) "${mins}m ${secs.toString().padStart(2, '0')}s" else "${secs}s"
}

private fun computeBurkinaMention(noteOn20: Double): Pair<String, Color> {
    return when {
        noteOn20 >= 16.0 -> "Très Bien" to Color(0xFF10B981)
        noteOn20 >= 14.0 -> "Bien" to Color(0xFF0284C7)
        noteOn20 >= 12.0 -> "Assez Bien" to Color(0xFF0D9488)
        noteOn20 >= 10.0 -> "Passable" to Color(0xFFD97706)
        else -> "À revoir" to Color(0xFFEF4444)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnQuizView(
    repository: BibliobfRepository,
    userId: String,
    initialGrade: String = "3e",
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isDark = ThemeState.isDarkMode

    val bgColor = if (isDark) DarkGlassSurface else Color(0xFFF8FAFC)
    val cardBg = if (isDark) Color(0xFF1E293B) else Color.White
    val primaryTextColor = if (isDark) DarkTextPrimary else Color(0xFF0F172A)
    val secondaryTextColor = if (isDark) DarkTextSecondary else Color(0xFF64748B)
    val borderColorDefault = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)

    val allQuizzes by repository.getAllQuizzes().collectAsStateWithLifecycle(initialValue = emptyList())

    var selectedSubjectFilter by remember { mutableStateOf("Tous") }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchVisible by remember { mutableStateOf(false) }

    // Mode selection state before launching quiz
    var pendingQuizForModeChoice by remember { mutableStateOf<QuizEntity?>(null) }
    var pendingQuestionsForModeChoice by remember { mutableStateOf<List<QuizQuestionEntity>>(emptyList()) }
    var showDocGeneratorSheet by remember { mutableStateOf(false) }

    // Active Quiz Session
    var activeQuizForPlay by remember { mutableStateOf<QuizEntity?>(null) }
    var activeQuestions by remember { mutableStateOf<List<QuizQuestionEntity>>(emptyList()) }
    var playMode by remember { mutableStateOf(QuizPlayMode.TRAINING) }
    var currentQuestionIndex by remember { mutableIntStateOf(0) }
    var userAnswersMap by remember { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    var revealedQuestions by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var correctScore by remember { mutableIntStateOf(0) }
    var isQuizFinished by remember { mutableStateOf(false) }
    var examDurationSeconds by remember { mutableIntStateOf(90) }
    var timeLeftSeconds by remember { mutableIntStateOf(90) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var isSoundMuted by remember { mutableStateOf(com.example.util.AudioHapticFeedbackHelper.isMuted(context)) }
    LaunchedEffect(Unit) {
        com.example.util.AudioHapticFeedbackHelper.ensureInitialized(context)
    }

    // Page-rotating quiz regeneration state
    var isRegeneratingQuiz by remember { mutableStateOf(false) }
    var regenQuizProgress by remember { mutableFloatStateOf(0f) }
    var regenQuizStatus by remember { mutableStateOf("") }
    var regenQuizError by remember { mutableStateOf<String?>(null) }
    var regenQuizJob by remember { mutableStateOf<Job?>(null) }
    var regenCoverageVersion by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onDispose {
            regenQuizJob?.cancel()
        }
    }

    var srsVersion by remember { mutableIntStateOf(0) }

    fun finishQuizSession(finalAnswers: Map<Int, Int>) {
        val quiz = activeQuizForPlay ?: return
        val computedScore = activeQuestions.indices.count { idx ->
            finalAnswers[idx] == activeQuestions[idx].correctOptionIndex
        }
        activeQuestions.forEachIndexed { idx, q ->
            if (finalAnswers[idx] == q.correctOptionIndex) {
                com.example.util.SpacedRepetitionStore.recordQuizHit(context, userId, q.questionText)
            } else {
                com.example.util.SpacedRepetitionStore.recordQuizMiss(
                    context, userId, quiz.title, quiz.subject, q
                )
            }
        }
        srsVersion++
        correctScore = computedScore
        isQuizFinished = true
        com.example.util.AudioHapticFeedbackHelper.playReward(context)
        coroutineScope.launch {
            repository.recordQuizAttempt(
                userId = userId,
                quizId = quiz.id,
                score = computedScore,
                totalQuestions = activeQuestions.size,
                elapsedSeconds = elapsedSeconds.coerceAtLeast(15)
            )
        }
    }

    fun startQuizSession(quiz: QuizEntity, questions: List<QuizQuestionEntity>, chosenMode: QuizPlayMode) {
        val examTime = maxOf(60, questions.size * 35)
        activeQuizForPlay = quiz
        activeQuestions = questions
        playMode = chosenMode
        currentQuestionIndex = 0
        userAnswersMap = emptyMap()
        revealedQuestions = emptySet()
        correctScore = 0
        isQuizFinished = false
        examDurationSeconds = examTime
        timeLeftSeconds = examTime
        elapsedSeconds = 0
        pendingQuizForModeChoice = null
        pendingQuestionsForModeChoice = emptyList()
        regenQuizError = null
        regenQuizStatus = ""
        regenQuizProgress = 0f
    }

    fun triggerRegenerateNextPages(quiz: QuizEntity, currentQs: List<QuizQuestionEntity>) {
        val docId = quiz.sourceId?.takeIf { it.isNotBlank() } ?: return
        if (isRegeneratingQuiz) return
        HapticHelper.performClick(context)
        isRegeneratingQuiz = true
        regenQuizProgress = 0.06f
        regenQuizStatus = "Recherche d'autres pages..."
        regenQuizError = null

        regenQuizJob = coroutineScope.launch {
            try {
                val res = DocumentStudyRegenerator.regenerateQuizFromNextPages(
                    context = context,
                    repository = repository,
                    userId = userId,
                    sourceId = docId,
                    fallbackGrade = quiz.gradeLevel.ifBlank { initialGrade },
                    fallbackSubject = quiz.subject.ifBlank { "Général" },
                    targetCount = currentQs.size.coerceIn(3, 50),
                    currentQuestions = currentQs,
                    onProgress = { progress, status ->
                        regenQuizProgress = progress.coerceIn(0f, 1f)
                        regenQuizStatus = status
                    }
                )
                isRegeneratingQuiz = false
                regenQuizJob = null
                res.onSuccess { generated ->
                    regenCoverageVersion++
                    HapticHelper.performSuccess(context)
                    val toastMsg = when {
                        generated.cycleReset && generated.pagesLabel.isNotBlank() ->
                            "Nouveau cycle : ${generated.pagesLabel}"
                        generated.pagesLabel.isNotBlank() ->
                            "Nouvelles questions (${generated.pagesLabel})"
                        else -> "Nouvelles questions prêtes !"
                    }
                    Toast.makeText(context, toastMsg, Toast.LENGTH_LONG).show()
                    startQuizSession(generated.quiz, generated.questions, playMode)
                }.onFailure { err ->
                    HapticHelper.performError(context)
                    regenQuizError = err.message ?: "Impossible de régénérer le quiz pour le moment."
                }
            } catch (e: CancellationException) {
                isRegeneratingQuiz = false
                regenQuizJob = null
                throw e
            }
        }
    }

    LaunchedEffect(activeQuizForPlay, isQuizFinished, playMode) {
        if (activeQuizForPlay != null && !isQuizFinished) {
            if (playMode == QuizPlayMode.EXAM) {
                timeLeftSeconds = examDurationSeconds
                elapsedSeconds = 0
                while (timeLeftSeconds > 0 && !isQuizFinished) {
                    kotlinx.coroutines.delay(1000L)
                    if (!isQuizFinished) {
                        timeLeftSeconds--
                        elapsedSeconds++
                    }
                }
                if (timeLeftSeconds <= 0 && !isQuizFinished) {
                    finishQuizSession(userAnswersMap)
                }
            } else {
                elapsedSeconds = 0
                while (!isQuizFinished && activeQuizForPlay != null) {
                    kotlinx.coroutines.delay(1000L)
                    if (!isQuizFinished) {
                        elapsedSeconds++
                    }
                }
            }
        }
    }

    val subjectFilters = listOf("Tous", "Mathématiques", "Physique-Chimie", "SVT", "Français", "Histoire-Géo", "Anglais", "Philosophie", "Électrotechnique", "Informatique")

    val filteredQuizzes = remember(allQuizzes, selectedSubjectFilter, searchQuery) {
        allQuizzes.filter { quiz ->
            val matchesSubject = selectedSubjectFilter == "Tous" || quiz.subject.equals(selectedSubjectFilter, ignoreCase = true)
            val matchesSearch = searchQuery.isBlank() || quiz.title.contains(searchQuery, ignoreCase = true)
            matchesSubject && matchesSearch
        }
    }

    // Intercept Back button for open modal or active quiz
    BackHandler(enabled = isRegeneratingQuiz || showDocGeneratorSheet || pendingQuizForModeChoice != null || activeQuizForPlay != null) {
        when {
            isRegeneratingQuiz -> {
                regenQuizJob?.cancel()
                regenQuizJob = null
                isRegeneratingQuiz = false
                regenQuizStatus = ""
                regenQuizProgress = 0f
            }
            showDocGeneratorSheet -> showDocGeneratorSheet = false
            pendingQuizForModeChoice != null -> pendingQuizForModeChoice = null
            activeQuizForPlay != null -> activeQuizForPlay = null
        }
    }

    val currentActiveQuiz = activeQuizForPlay
    if (currentActiveQuiz != null && activeQuestions.isNotEmpty()) {
        // Active Quiz Play Screen (full-screen, tablet-centered)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor)
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp, bottom = 16.dp)
        ) {
            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { activeQuizForPlay = null },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color(0xFF334155) else Color(0xFFF1F5F9))
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Retour",
                        tint = primaryTextColor
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentActiveQuiz.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = primaryTextColor
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${currentActiveQuiz.subject} • ${if (playMode == QuizPlayMode.EXAM) "Examen chrono" else "Entraînement"}",
                        style = MaterialTheme.typography.bodySmall.copy(color = secondaryTextColor),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Timer badge
                val isUrgentExam = playMode == QuizPlayMode.EXAM && timeLeftSeconds <= 20
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = when {
                        isUrgentExam -> Color(0xFFFEE2E2)
                        playMode == QuizPlayMode.EXAM -> Color(0xFFE0F2FE)
                        else -> Color(0xFFDCFCE7)
                    },
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (playMode == QuizPlayMode.EXAM) Icons.Default.Timer else Icons.Default.School,
                            contentDescription = null,
                            tint = when {
                                isUrgentExam -> Color(0xFFDC2626)
                                playMode == QuizPlayMode.EXAM -> Color(0xFF0284C7)
                                else -> Color(0xFF16A34A)
                            },
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (playMode == QuizPlayMode.EXAM) formatQuizSeconds(timeLeftSeconds) else formatQuizSeconds(elapsedSeconds),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    isUrgentExam -> Color(0xFFDC2626)
                                    playMode == QuizPlayMode.EXAM -> Color(0xFF0284C7)
                                    else -> Color(0xFF16A34A)
                                }
                            )
                        )
                    }
                }

                // Sound Toggle Button (48dp touch target, persisted)
                IconButton(
                    onClick = {
                        isSoundMuted = !isSoundMuted
                        com.example.util.AudioHapticFeedbackHelper.setMuted(context, isSoundMuted)
                        if (!isSoundMuted) HapticHelper.performClick(context)
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color(0xFF334155) else Color(0xFFF1F5F9))
                        .testTag("learn_quiz_sound_toggle")
                ) {
                    Icon(
                        imageVector = if (isSoundMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                        contentDescription = if (isSoundMuted) "Activer le son" else "Couper le son",
                        tint = if (isSoundMuted) Color(0xFF94A3B8) else Color(0xFF0284C7),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (isQuizFinished) {
                val totalQ = activeQuestions.size.coerceAtLeast(1)
                val noteOn20 = (correctScore.toDouble() / totalQ.toDouble()) * 20.0
                val formattedNote = String.format(Locale.FRANCE, "%.1f", noteOn20)
                val (mentionText, mentionColor) = computeBurkinaMention(noteOn20)
                val earnedXp = correctScore * 10 + (if (playMode == QuizPlayMode.EXAM && noteOn20 >= 10.0) 15 else 0)
                val earnedCoris = if (correctScore >= (totalQ * 0.7)) 3 else 1

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("quiz_results_review_list"),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = cardBg,
                            border = BorderStroke(1.dp, borderColorDefault),
                            shadowElevation = 2.dp
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape)
                                        .background(mentionColor.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.EmojiEvents,
                                        contentDescription = null,
                                        tint = mentionColor,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                Text(
                                    text = if (playMode == QuizPlayMode.EXAM) "Examen Terminé !" else "Entraînement Terminé !",
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = primaryTextColor
                                    )
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "$formattedNote / 20",
                                        style = MaterialTheme.typography.headlineMedium.copy(
                                            fontWeight = FontWeight.ExtraBold,
                                            color = mentionColor
                                        )
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = mentionColor.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = mentionText,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            color = mentionColor,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(4.dp))

                                Text(
                                    text = "$correctScore / $totalQ bonnes réponses • Temps : ${formatQuizSeconds(elapsedSeconds)}",
                                    fontSize = 13.sp,
                                    color = secondaryTextColor
                                )

                                Spacer(modifier = Modifier.height(16.dp))

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC))
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceAround
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("+$earnedXp XP", fontWeight = FontWeight.Bold, color = Color(0xFF6366F1), fontSize = 17.sp)
                                        Text("Expérience", fontSize = 11.5.sp, color = secondaryTextColor)
                                    }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text("+$earnedCoris", fontWeight = FontWeight.Bold, color = Color(0xFFFFB300), fontSize = 17.sp)
                                            Icon(
                                                imageVector = Icons.Filled.Stars,
                                                contentDescription = "Coris bonus",
                                                tint = Color(0xFFFFB300),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Text("Coris bonus", fontSize = 11.5.sp, color = secondaryTextColor)
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                val missedIndexedLearn = remember(activeQuestions, userAnswersMap) {
                                    activeQuestions.mapIndexedNotNull { idx, q ->
                                        if (userAnswersMap[idx] != q.correctOptionIndex) idx to q else null
                                    }
                                }
                                if (missedIndexedLearn.isEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = Color(0xFF10B981).copy(alpha = if (isDark) 0.16f else 0.10f),
                                        border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = Color(0xFF10B981),
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = "Toutes les notions testées sont maîtrisées.",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isDark) Color(0xFF6EE7B7) else Color(0xFF065F46)
                                            )
                                        }
                                    }
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = Color(0xFFEF4444).copy(alpha = if (isDark) 0.14f else 0.08f),
                                        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.28f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("learn_quiz_weak_points_card")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(13.dp),
                                            verticalArrangement = Arrangement.spacedBy(7.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Lightbulb,
                                                        contentDescription = null,
                                                        tint = Color(0xFFEF4444),
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Text(
                                                        text = "Points à renforcer",
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = Color(0xFFEF4444)
                                                    )
                                                }
                                                Text(
                                                    text = "${missedIndexedLearn.size} à revoir",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = secondaryTextColor
                                                )
                                            }
                                            missedIndexedLearn.take(4).forEach { (idx, q) ->
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(6.dp)
                                                            .clip(CircleShape)
                                                            .background(Color(0xFFEF4444))
                                                    )
                                                    Text(
                                                        text = "Q${idx + 1} · ${com.example.ui.components.extractQuizFocusLabel(q.questionText)}",
                                                        fontSize = 12.sp,
                                                        color = primaryTextColor,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                val sourceDocId = currentActiveQuiz.sourceId?.takeIf { it.isNotBlank() }
                                val coverageSummary = remember(sourceDocId, userId, regenCoverageVersion, isQuizFinished) {
                                    if (sourceDocId != null) {
                                        StudyPageCoverageStore.getCoverageSummary(
                                            context = context,
                                            userId = userId,
                                            sourceId = sourceDocId,
                                            mode = StudyCoverageMode.QUIZ
                                        )
                                    } else null
                                }
                                val coverageBadgeText = coverageSummary?.formatBadgeText()

                                if (sourceDocId != null) {
                                    if (coverageBadgeText != null) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (coverageSummary.allPagesCovered) {
                                                Color(0xFF10B981).copy(alpha = 0.14f)
                                            } else {
                                                Color(0xFF0284C7).copy(alpha = 0.12f)
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center
                                            ) {
                                                Icon(
                                                    imageVector = if (coverageSummary.allPagesCovered) Icons.Default.CheckCircle else Icons.Default.AutoStories,
                                                    contentDescription = null,
                                                    tint = if (coverageSummary.allPagesCovered) Color(0xFF10B981) else Color(0xFF0284C7),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = coverageBadgeText,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (coverageSummary.allPagesCovered) Color(0xFF10B981) else Color(0xFF0284C7),
                                                    maxLines = 2,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                    }

                                    if (isRegeneratingQuiz) {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = Color(0xFF0284C7).copy(alpha = if (isDark) 0.16f else 0.08f),
                                            border = BorderStroke(1.dp, Color(0xFF0284C7).copy(alpha = 0.35f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 10.dp)
                                                .testTag("quiz_regen_progress_card")
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                                            modifier = Modifier.size(16.dp),
                                                            strokeWidth = 2.dp,
                                                            color = Color(0xFF0284C7)
                                                        )
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Text(
                                                            text = regenQuizStatus.ifBlank { "Préparation d'autres pages..." },
                                                            fontSize = 12.5.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = primaryTextColor,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        text = "${(regenQuizProgress * 100).toInt().coerceIn(0, 100)}%",
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color(0xFF0284C7)
                                                    )
                                                }
                                                LinearProgressIndicator(
                                                    progress = { regenQuizProgress.coerceIn(0f, 1f) },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(6.dp)
                                                        .clip(RoundedCornerShape(3.dp)),
                                                    color = Color(0xFF0284C7),
                                                    trackColor = borderColorDefault
                                                )
                                            }
                                        }
                                    } else {
                                        if (!regenQuizError.isNullOrBlank()) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = Color(0xFFEF4444).copy(alpha = 0.12f),
                                                border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.35f)),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(bottom = 10.dp)
                                            ) {
                                                Text(
                                                    text = regenQuizError.orEmpty(),
                                                    fontSize = 12.sp,
                                                    color = if (isDark) Color(0xFFFCA5A5) else Color(0xFFB91C1C),
                                                    modifier = Modifier.padding(10.dp)
                                                )
                                            }
                                        }

                                        val regenLabel = if (coverageSummary?.allPagesCovered == true) {
                                            "Nouveau cycle de questions"
                                        } else {
                                            "Nouvelles questions (autres pages)"
                                        }
                                        Button(
                                            onClick = { triggerRegenerateNextPages(currentActiveQuiz, activeQuestions) },
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 10.dp)
                                                .heightIn(min = 48.dp)
                                                .testTag("quiz_regenerate_next_pages_button")
                                        ) {
                                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = regenLabel,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            HapticHelper.performClick(context)
                                            startQuizSession(currentActiveQuiz, activeQuestions, playMode)
                                        },
                                        enabled = !isRegeneratingQuiz,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("quiz_restart_same_button")
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            "Recommencer",
                                            color = primaryTextColor,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            HapticHelper.performClick(context)
                                            activeQuizForPlay = null
                                        },
                                        enabled = !isRegeneratingQuiz,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Text(
                                            "Liste des quiz",
                                            color = primaryTextColor,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    OutlinedIconButton(
                                        onClick = {
                                            HapticHelper.performClick(context)
                                            StudyShareHelper.shareQuizScore(
                                                context = context,
                                                quizTitle = currentActiveQuiz.title,
                                                scoreOn20Text = formattedNote,
                                                mentionText = mentionText,
                                                correctCount = correctScore,
                                                totalQuestions = totalQ,
                                                gradeLevel = currentActiveQuiz.gradeLevel
                                            )
                                        },
                                        enabled = !isRegeneratingQuiz,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, borderColorDefault),
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("quiz_share_score_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Share,
                                            contentDescription = "Partager mon score",
                                            tint = primaryTextColor,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = "Correction détaillée ($totalQ questions)",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = primaryTextColor
                            ),
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    itemsIndexed(activeQuestions, key = { _, q -> q.id }) { idx, q ->
                        val options = listOf(q.optionA, q.optionB, q.optionC, q.optionD)
                        val chosenIdx = userAnswersMap[idx]
                        val isCorrect = chosenIdx != null && chosenIdx == q.correctOptionIndex
                        val letters = listOf("A", "B", "C", "D")
                        val statusColor = when {
                            isCorrect -> Color(0xFF10B981)
                            chosenIdx == null -> Color(0xFFF59E0B)
                            else -> Color(0xFFEF4444)
                        }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = cardBg,
                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f))
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Question ${idx + 1}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                        color = statusColor
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = statusColor.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = when {
                                                isCorrect -> "Correct"
                                                chosenIdx == null -> "Non répondu"
                                                else -> "Incorrect"
                                            },
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = statusColor,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = q.questionText,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = primaryTextColor,
                                    lineHeight = 20.sp
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                if (chosenIdx != null) {
                                    val chosenLetter = letters.getOrElse(chosenIdx) { "?" }
                                    val chosenText = options.getOrElse(chosenIdx) { "" }
                                    Text(
                                        text = "Ta réponse : $chosenLetter. $chosenText",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (isCorrect) Color(0xFF10B981) else Color(0xFFEF4444)
                                    )
                                }

                                if (!isCorrect) {
                                    val rightLetter = letters.getOrElse(q.correctOptionIndex) { "?" }
                                    val rightText = options.getOrElse(q.correctOptionIndex) { "" }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = "Bonne réponse : $rightLetter. $rightText",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF10B981)
                                    )
                                }

                                if (q.explanation.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = q.explanation,
                                        fontSize = 12.sp,
                                        color = secondaryTextColor,
                                        lineHeight = 17.sp
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // Interactive Question Display
                val question = activeQuestions.getOrNull(currentQuestionIndex)
                if (question != null) {
                    val options = remember(question.id) {
                        listOf(question.optionA, question.optionB, question.optionC, question.optionD)
                    }
                    val selectedOptionIndex = userAnswersMap[currentQuestionIndex]
                    val hasRevealed = playMode == QuizPlayMode.TRAINING && revealedQuestions.contains(currentQuestionIndex)

                    Column(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 12.dp)
                        ) {
                            item {
                                val progress = (currentQuestionIndex + 1).toFloat() / activeQuestions.size.toFloat()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Question ${currentQuestionIndex + 1} / ${activeQuestions.size}",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            color = Color(0xFF0284C7),
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                    Text(
                                        text = if (playMode == QuizPlayMode.EXAM) {
                                            "Répondu : ${userAnswersMap.size}/${activeQuestions.size}"
                                        } else {
                                            "Score : $correctScore"
                                        },
                                        style = MaterialTheme.typography.labelMedium.copy(color = secondaryTextColor)
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = Color(0xFF0284C7),
                                    trackColor = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
                                )
                            }

                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(18.dp),
                                    color = cardBg,
                                    border = BorderStroke(1.dp, borderColorDefault),
                                    shadowElevation = 1.dp
                                ) {
                                    Text(
                                        text = question.questionText,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = primaryTextColor,
                                            fontSize = 15.sp,
                                            lineHeight = 22.sp
                                        ),
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }

                            items(options.indices.toList()) { index ->
                                val optionText = options[index]
                                val isSelected = selectedOptionIndex == index
                                val isCorrectAnswer = index == question.correctOptionIndex

                                val containerColor = when {
                                    hasRevealed && isCorrectAnswer -> if (isDark) Color(0xFF064E3B) else Color(0xFFDCFCE7)
                                    hasRevealed && isSelected && !isCorrectAnswer -> if (isDark) Color(0xFF7F1D1D) else Color(0xFFFEE2E2)
                                    isSelected -> if (isDark) Color(0xFF0C4A6E) else Color(0xFFE0F2FE)
                                    else -> cardBg
                                }

                                val optBorderColor = when {
                                    hasRevealed && isCorrectAnswer -> Color(0xFF16A34A)
                                    hasRevealed && isSelected && !isCorrectAnswer -> Color(0xFFDC2626)
                                    isSelected -> Color(0xFF0284C7)
                                    else -> borderColorDefault
                                }

                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(enabled = !hasRevealed) {
                                            userAnswersMap = userAnswersMap + (currentQuestionIndex to index)
                                            if (playMode == QuizPlayMode.TRAINING) {
                                                revealedQuestions = revealedQuestions + currentQuestionIndex
                                                if (isCorrectAnswer) {
                                                    correctScore++
                                                    com.example.util.AudioHapticFeedbackHelper.playSuccess(context)
                                                } else {
                                                    com.example.util.AudioHapticFeedbackHelper.playError(context)
                                                }
                                            } else {
                                                HapticHelper.performClick(context)
                                            }
                                        },
                                    shape = RoundedCornerShape(14.dp),
                                    color = containerColor,
                                    border = BorderStroke(1.5.dp, optBorderColor),
                                    shadowElevation = 1.dp
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val letter = when (index) {
                                            0 -> "A"
                                            1 -> "B"
                                            2 -> "C"
                                            else -> "D"
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when {
                                                        hasRevealed && isCorrectAnswer -> Color(0xFF16A34A)
                                                        hasRevealed && isSelected -> Color(0xFFDC2626)
                                                        isSelected -> Color(0xFF0284C7)
                                                        else -> if (isDark) Color(0xFF334155) else Color(0xFFF1F5F9)
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = letter,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected || (hasRevealed && isCorrectAnswer)) Color.White else secondaryTextColor,
                                                fontSize = 13.sp
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(10.dp))

                                        Text(
                                            text = optionText,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                color = primaryTextColor,
                                                fontSize = 13.5.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                            ),
                                            modifier = Modifier.weight(1f)
                                        )

                                        if (hasRevealed) {
                                            if (isCorrectAnswer) {
                                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF16A34A))
                                            } else if (isSelected) {
                                                Icon(Icons.Default.Cancel, contentDescription = null, tint = Color(0xFFDC2626))
                                            }
                                        }
                                    }
                                }
                            }

                            if (hasRevealed) {
                                item {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isDark) Color(0xFF0F172A) else Color(0xFFF1F5F9)
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Default.Info,
                                                    contentDescription = null,
                                                    tint = Color(0xFF0284C7),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Explication :",
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color(0xFF0284C7)
                                                    )
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = question.explanation.ifBlank { "Bonne réponse ! Continue ainsi." },
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    color = if (isDark) DarkTextSecondary else Color(0xFF334155),
                                                    lineHeight = 18.sp
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // PINNED BOTTOM ACTION BAR
                        if (playMode == QuizPlayMode.EXAM) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        HapticHelper.performClick(context)
                                        if (currentQuestionIndex > 0) currentQuestionIndex--
                                    },
                                    enabled = currentQuestionIndex > 0,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text(
                                        "Précédent",
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                val isLast = currentQuestionIndex + 1 >= activeQuestions.size
                                Button(
                                    onClick = {
                                        HapticHelper.performClick(context)
                                        if (!isLast) {
                                            currentQuestionIndex++
                                        } else {
                                            finishQuizSession(userAnswersMap)
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isLast) Color(0xFF10B981) else Color(0xFF0284C7)
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1.3f)
                                        .heightIn(min = 48.dp)
                                        .testTag("btn_exam_next_or_finish")
                                ) {
                                    Text(
                                        text = if (isLast) "Terminer l'examen" else "Suivant >",
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        } else if (hasRevealed) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Button(
                                onClick = {
                                    HapticHelper.performClick(context)
                                    if (currentQuestionIndex + 1 < activeQuestions.size) {
                                        currentQuestionIndex++
                                    } else {
                                        finishQuizSession(userAnswersMap)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_next_question")
                            ) {
                                Text(
                                    text = if (currentQuestionIndex + 1 < activeQuestions.size) "Question Suivante >" else "Voir mes Résultats",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = Color.White),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
        }
    } else {
        // Quiz Catalog List Screen
        Column(
            modifier = modifier
                .fillMaxSize()
                .statusBarsPadding()
                .background(bgColor)
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        HapticHelper.performClick(context)
                        onBack()
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color(0xFF334155) else Color(0xFFF1F5F9))
                        .testTag("quiz_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Retour",
                        tint = primaryTextColor
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Quiz Interactifs",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = primaryTextColor
                        )
                    )
                    Text(
                        text = "Entraînement libre ou Examen chrono !",
                        style = MaterialTheme.typography.bodySmall.copy(color = secondaryTextColor)
                    )
                }

                IconButton(
                    onClick = {
                        HapticHelper.performClick(context)
                        isSearchVisible = !isSearchVisible
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color(0xFF334155) else Color(0xFFF1F5F9))
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "Rechercher",
                        tint = primaryTextColor
                    )
                }
            }

            AnimatedVisibility(visible = isSearchVisible) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Rechercher un quiz...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = cardBg,
                        unfocusedContainerColor = cardBg
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Banner
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF0284C7), Color(0xFF0EA5E9), Color(0xFF38BDF8))
                                )
                            )
                            .padding(20.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.25f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Psychology,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(16.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Nos quiz pour s'entraîner",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        fontSize = 17.sp
                                    )
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Choisis le mode Entraînement libre ou défie-toi en Examen chronométré noté sur 20.",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = Color.White.copy(alpha = 0.9f),
                                        lineHeight = 16.sp
                                    )
                                )
                            }
                        }
                    }
                }

                // Action principale : Créer un quiz depuis le contenu réel d'un document
                item {
                    Button(
                        onClick = {
                            HapticHelper.performClick(context)
                            showDocGeneratorSheet = true
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isDark) SkyBlueLight else Color(0xFF0284C7),
                            contentColor = if (isDark) Color(0xFF0F172A) else Color.White
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .heightIn(min = 50.dp)
                            .testTag("btn_quiz_create_from_doc")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoStories,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Créer depuis un document",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Spaced-repetition error review card (J+1 -> J+3 -> J+7)
                item {
                    val srsAll = remember(userId, srsVersion, activeQuizForPlay) {
                        com.example.util.SpacedRepetitionStore.loadQuizEntries(context, userId)
                    }
                    val srsDue = remember(srsAll) {
                        val now = System.currentTimeMillis()
                        srsAll.filter { it.nextReviewAt <= now }
                    }
                    if (srsAll.isNotEmpty()) {
                        val isDue = srsDue.isNotEmpty()
                        val accent = if (isDue) Color(0xFFF59E0B) else Color(0xFF0284C7)
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = accent.copy(alpha = if (isDark) 0.16f else 0.10f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.38f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .testTag("srs_quiz_review_card")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Replay,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isDue) {
                                            "${srsDue.size} erreur${if (srsDue.size > 1) "s" else ""} à revoir aujourd'hui"
                                        } else {
                                            "Révision espacée (${srsAll.size})"
                                        },
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = primaryTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (isDue) "Rappel J+1 / J+3 / J+7 pour ancrer tes acquis"
                                        else "Prochaine révision programmée (tu peux anticiper)",
                                        fontSize = 11.5.sp,
                                        color = secondaryTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Button(
                                    onClick = {
                                        val session = com.example.util.SpacedRepetitionStore.buildQuizReviewSession(
                                            context = context,
                                            userId = userId,
                                            gradeLevel = initialGrade,
                                            includeUpcoming = true
                                        )
                                        if (session != null) {
                                            HapticHelper.performClick(context)
                                            startQuizSession(session.first, session.second, QuizPlayMode.TRAINING)
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Réviser", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White)
                                }
                            }
                        }
                    }
                }

                // Filter chips (Matières uniquement, plus de restriction de classe)
                item {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(subjectFilters) { s ->
                            val isSelected = selectedSubjectFilter == s
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable {
                                        HapticHelper.performClick(context)
                                        selectedSubjectFilter = s
                                    },
                                color = if (isSelected) Color(0xFF0EA5E9) else (if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Text(
                                    text = s,
                                    color = if (isSelected) Color.White else primaryTextColor,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // Quizzes List or Empty State
                if (filteredQuizzes.isEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 24.dp),
                            shape = RoundedCornerShape(20.dp),
                            color = cardBg,
                            border = BorderStroke(1.dp, borderColorDefault),
                            shadowElevation = 1.dp
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(60.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF0284C7).copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Psychology,
                                        contentDescription = null,
                                        tint = Color(0xFF0284C7),
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = "Vous n'avez pas encore créé de quiz",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = primaryTextColor
                                    ),
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Créez votre propre quiz sur mesure en choisissant un document ou une leçon !",
                                    fontSize = 12.5.sp,
                                    color = secondaryTextColor,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = {
                                        HapticHelper.performClick(context)
                                        showDocGeneratorSheet = true
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isDark) SkyBlueLight else Color(0xFF0284C7),
                                        contentColor = if (isDark) Color(0xFF0F172A) else Color.White
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("btn_quiz_empty_create")
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Créer mon premier quiz",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(filteredQuizzes, key = { it.id }) { quiz ->
                        val openModeSelector = {
                            HapticHelper.performClick(context)
                            coroutineScope.launch {
                                val questions = repository.getQuestionsForQuizDirect(quiz.id)
                                if (questions.isNotEmpty()) {
                                    pendingQuestionsForModeChoice = questions
                                    pendingQuizForModeChoice = quiz
                                } else {
                                    Toast.makeText(
                                        context,
                                        "Ce quiz ne contient pas encore de questions.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { openModeSelector() }
                                .testTag("quiz_item_${quiz.id}"),
                            shape = RoundedCornerShape(20.dp),
                            color = cardBg,
                            border = BorderStroke(1.dp, borderColorDefault),
                            shadowElevation = 2.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (isDark) Color(0xFF0C4A6E) else Color(0xFFE0F2FE)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Psychology,
                                        contentDescription = null,
                                        tint = Color(0xFF0284C7),
                                        modifier = Modifier.size(28.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = quiz.title,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = primaryTextColor,
                                            fontSize = 15.sp
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "${quiz.subject} • ${quiz.totalQuestions} questions",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = secondaryTextColor,
                                            fontSize = 12.sp
                                        )
                                    )
                                }

                                Button(
                                    onClick = { openModeSelector() },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(
                                        text = "Lancer",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Dialog choix du mode : Entraînement libre vs Examen chrono
    pendingQuizForModeChoice?.let { quiz ->
        val estSeconds = maxOf(60, pendingQuestionsForModeChoice.size * 35)
        AlertDialog(
            onDismissRequest = { pendingQuizForModeChoice = null },
            containerColor = cardBg,
            title = {
                Column {
                    Text(
                        text = "Choisir le mode",
                        fontWeight = FontWeight.Bold,
                        color = primaryTextColor
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${quiz.title} (${pendingQuestionsForModeChoice.size} questions)",
                        fontSize = 12.5.sp,
                        color = secondaryTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isDark) Color(0xFF064E3B).copy(alpha = 0.45f) else Color(0xFFECFDF5),
                        border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                startQuizSession(quiz, pendingQuestionsForModeChoice, QuizPlayMode.TRAINING)
                            }
                            .testTag("btn_mode_training")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF10B981).copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.School,
                                    contentDescription = null,
                                    tint = Color(0xFF10B981)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Entraînement libre",
                                    fontWeight = FontWeight.Bold,
                                    color = primaryTextColor,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = "Sans limite de temps. Réponse et explication immédiates après chaque question.",
                                    fontSize = 11.5.sp,
                                    color = secondaryTextColor,
                                    lineHeight = 15.sp
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isDark) Color(0xFF0C4A6E).copy(alpha = 0.45f) else Color(0xFFE0F2FE),
                        border = BorderStroke(1.dp, Color(0xFF0284C7).copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                startQuizSession(quiz, pendingQuestionsForModeChoice, QuizPlayMode.EXAM)
                            }
                            .testTag("btn_mode_exam")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF0284C7).copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Timer,
                                    contentDescription = null,
                                    tint = Color(0xFF0284C7)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Examen chrono (${formatQuizSeconds(estSeconds)})",
                                    fontWeight = FontWeight.Bold,
                                    color = primaryTextColor,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = "Conditions réelles : chrono strict, navigation libre, note sur 20 et correction complète à la fin.",
                                    fontSize = 11.5.sp,
                                    color = secondaryTextColor,
                                    lineHeight = 15.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { pendingQuizForModeChoice = null }) {
                    Text("Annuler", color = secondaryTextColor)
                }
            }
        )
    }

    if (showDocGeneratorSheet) {
        DocumentGeneratorPickerSheet(
            targetType = DocumentGeneratorTarget.QUIZ,
            repository = repository,
            userId = userId,
            userGrade = initialGrade,
            onDismiss = { showDocGeneratorSheet = false },
            onQuizGenerated = { quiz, questions ->
                showDocGeneratorSheet = false
                pendingQuestionsForModeChoice = questions
                pendingQuizForModeChoice = quiz
            }
        )
    }
}

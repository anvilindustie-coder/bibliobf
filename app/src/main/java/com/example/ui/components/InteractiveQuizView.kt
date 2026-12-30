package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.QuizEntity
import com.example.data.model.QuizQuestionEntity
import com.example.util.AudioHapticFeedbackHelper
import com.example.util.HapticHelper
import com.example.util.StudyShareHelper

private enum class QuizReviewFilter { ALL, WRONG, RIGHT }

@Composable
fun InteractiveQuizView(
    quiz: QuizEntity,
    questions: List<QuizQuestionEntity>,
    onQuizCompleted: (score: Int, total: Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onRegenerateNextPages: (() -> Unit)? = null,
    isRegenerating: Boolean = false,
    regenerateLabel: String? = null,
    coverageInfo: String? = null,
    regenerateProgress: Float = 0f,
    regenerateStatus: String? = null,
    regenerateError: String? = null,
    userId: String = ""
) {
    val context = LocalContext.current
    // Match the app's actual active theme instead of the device system theme
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    val successColor = if (isDark) Color(0xFF4ADE80) else Color(0xFF15803D)
    val successContainer = if (isDark) Color(0xFF0F2D1C) else Color(0xFFDCFCE7)
    val onSuccessContainer = if (isDark) Color(0xFFECFDF5) else Color(0xFF052E16)
    val errorColor = if (isDark) Color(0xFFF87171) else Color(0xFFB91C1C)
    val errorContainer = if (isDark) Color(0xFF3A1616) else Color(0xFFFEE2E2)
    val onErrorContainer = if (isDark) Color(0xFFFEF2F2) else Color(0xFF450A0A)
    val amberColor = if (isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
    val amberContainer = if (isDark) Color(0xFF35270B) else Color(0xFFFEF3C7)
    val onBadgeAccent = if (isDark) Color(0xFF0F172A) else Color.White

    if (questions.isEmpty()) {
        Card(
            modifier = modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Aucune question disponible",
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onClose,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Fermer")
                }
            }
        }
        return
    }

    var activeDeck by remember(questions) { mutableStateOf(questions) }
    var currentIndex by remember(activeDeck) { mutableIntStateOf(0) }
    var selectedOptionIndex by remember(activeDeck, currentIndex) { mutableStateOf<Int?>(null) }
    var hasAnswered by remember(activeDeck, currentIndex) { mutableStateOf(false) }
    var answersByIndex by remember(activeDeck) { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    var currentStreak by remember(activeDeck) { mutableIntStateOf(0) }
    var bestStreak by remember(activeDeck) { mutableIntStateOf(0) }
    var isFinished by remember(activeDeck) { mutableStateOf(false) }
    var reviewFilter by remember(activeDeck) { mutableStateOf(QuizReviewFilter.ALL) }
    var isSoundMuted by remember { mutableStateOf(AudioHapticFeedbackHelper.isMuted(context)) }

    val scrollState = rememberScrollState()
    LaunchedEffect(Unit) {
        AudioHapticFeedbackHelper.ensureInitialized(context)
    }
    LaunchedEffect(isFinished, currentIndex) {
        scrollState.scrollTo(0)
    }
    LaunchedEffect(hasAnswered) {
        if (hasAnswered) {
            kotlinx.coroutines.delay(140L)
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    val safeIndex = currentIndex.coerceIn(0, activeDeck.lastIndex)
    val currentQuestion = activeDeck[safeIndex]
    val correctCount = remember(answersByIndex, activeDeck) {
        activeDeck.indices.count { idx ->
            answersByIndex[idx] == activeDeck[idx].correctOptionIndex
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
            ) {
                if (!isFinished) {
                    // FIXED TOP HEADER
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                modifier = Modifier.weight(1f, fill = false)
                            ) {
                                Text(
                                    text = quiz.title.ifBlank { "Quiz de révision" },
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        isSoundMuted = !isSoundMuted
                                        AudioHapticFeedbackHelper.setMuted(context, isSoundMuted)
                                        if (!isSoundMuted) HapticHelper.performClick(context)
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("quiz_sound_toggle_button")
                                ) {
                                    Icon(
                                        imageVector = if (isSoundMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                        contentDescription = if (isSoundMuted) "Activer le son" else "Couper le son",
                                        tint = if (isSoundMuted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        HapticHelper.performClick(context)
                                        onClose()
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("quiz_close_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Fermer le quiz",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                // Live progress stats row (Question counter, score, streak)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Question ${safeIndex + 1} sur ${activeDeck.size}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (currentStreak >= 2) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = amberContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Bolt,
                                        contentDescription = "Série en cours",
                                        tint = amberColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "x$currentStreak",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = amberColor
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = successContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Bonnes réponses",
                                    tint = successColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "$correctCount",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = successColor
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Segmented Progress Bar (per-question live color feedback)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    activeDeck.indices.forEach { idx ->
                        val ans = answersByIndex[idx]
                        val segColor by animateColorAsState(
                            targetValue = when {
                                ans != null && ans == activeDeck[idx].correctOptionIndex -> successColor
                                ans != null && ans != activeDeck[idx].correctOptionIndex -> errorColor
                                idx == safeIndex -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            label = "quiz_seg_$idx"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(segColor)
                        )
                    }
                }

                    Spacer(modifier = Modifier.height(10.dp))
                } // end fixed top header

                // SCROLLABLE MIDDLE CONTENT (Options + explanation never push buttons off-screen)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                // Question Statement Card
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.42f else 0.5f)
                ) {
                    Text(
                        text = currentQuestion.questionText,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            lineHeight = 23.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(16.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Options (A, B, C, D)
                val options = listOf(
                    0 to currentQuestion.optionA,
                    1 to currentQuestion.optionB,
                    2 to currentQuestion.optionC,
                    3 to currentQuestion.optionD
                )

                options.forEach { (index, text) ->
                    val isSelected = selectedOptionIndex == index
                    val isCorrect = index == currentQuestion.correctOptionIndex

                    val targetBorder = when {
                        !hasAnswered && isSelected -> MaterialTheme.colorScheme.primary
                        hasAnswered && isCorrect -> successColor
                        hasAnswered && isSelected && !isCorrect -> errorColor
                        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                    }
                    val targetContainer = when {
                        !hasAnswered && isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDark) 0.38f else 0.45f)
                        hasAnswered && isCorrect -> successContainer
                        hasAnswered && isSelected && !isCorrect -> errorContainer
                        else -> MaterialTheme.colorScheme.surface
                    }
                    val borderColor by animateColorAsState(targetBorder, label = "opt_border_$index")
                    val containerColor by animateColorAsState(targetContainer, label = "opt_bg_$index")

                    val badgeBg = when {
                        hasAnswered && isCorrect -> successColor
                        hasAnswered && isSelected && !isCorrect -> errorColor
                        isSelected -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                    val badgeFg = when {
                        hasAnswered && (isCorrect || isSelected) -> onBadgeAccent
                        isSelected -> MaterialTheme.colorScheme.onPrimary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val optionTextColor = when {
                        hasAnswered && isCorrect -> onSuccessContainer
                        hasAnswered && isSelected && !isCorrect -> onErrorContainer
                        else -> MaterialTheme.colorScheme.onSurface
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = !hasAnswered) {
                                HapticHelper.performClick(context)
                                selectedOptionIndex = index
                            }
                            .testTag("quiz_option_$index"),
                        shape = RoundedCornerShape(14.dp),
                        color = containerColor,
                        border = BorderStroke(if (isSelected || (hasAnswered && isCorrect)) 2.dp else 1.dp, borderColor)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val letter = ('A' + index).toString()
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(badgeBg)
                            ) {
                                if (hasAnswered && isCorrect) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Bonne réponse",
                                        tint = onBadgeAccent,
                                        modifier = Modifier.size(17.dp)
                                    )
                                } else if (hasAnswered && isSelected && !isCorrect) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Mauvaise réponse",
                                        tint = onBadgeAccent,
                                        modifier = Modifier.size(17.dp)
                                    )
                                } else {
                                    Text(
                                        text = letter,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        color = badgeFg
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = text,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isSelected || (hasAnswered && isCorrect)) FontWeight.SemiBold else FontWeight.Normal,
                                    lineHeight = 20.sp
                                ),
                                color = optionTextColor,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Explanation banner after answering
                AnimatedVisibility(
                    visible = hasAnswered,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut()
                ) {
                    val isCorrect = selectedOptionIndex == currentQuestion.correctOptionIndex
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = if (isCorrect) successContainer else errorContainer,
                        border = BorderStroke(1.dp, (if (isCorrect) successColor else errorColor).copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isCorrect) Icons.Default.CheckCircle else Icons.Default.Lightbulb,
                                    contentDescription = null,
                                    tint = if (isCorrect) successColor else errorColor,
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    text = if (isCorrect) "Bonne réponse !" else "Pas tout à fait — retiens ceci :",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isCorrect) successColor else errorColor
                                )
                            }
                            if (currentQuestion.explanation.isNotBlank()) {
                                Text(
                                    text = currentQuestion.explanation,
                                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                    color = if (isCorrect) onSuccessContainer else onErrorContainer
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                } // end scrollable middle area

                // PINNED BOTTOM ACTION BAR (always visible regardless of explanation height)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                    ) {
                        if (!hasAnswered) {
                            Button(
                                onClick = {
                                    val chosen = selectedOptionIndex
                                    if (chosen != null) {
                                        hasAnswered = true
                                        answersByIndex = answersByIndex + (safeIndex to chosen)
                                        val isCorrect = chosen == currentQuestion.correctOptionIndex
                                        if (userId.isNotBlank()) {
                                            if (isCorrect) {
                                                com.example.util.SpacedRepetitionStore.recordQuizHit(
                                                    context, userId, currentQuestion.questionText
                                                )
                                            } else {
                                                com.example.util.SpacedRepetitionStore.recordQuizMiss(
                                                    context, userId, quiz.title, quiz.subject, currentQuestion
                                                )
                                            }
                                        }
                                        if (isCorrect) {
                                            currentStreak++
                                            if (currentStreak > bestStreak) bestStreak = currentStreak
                                            HapticHelper.performSuccess(context)
                                        } else {
                                            currentStreak = 0
                                            HapticHelper.performError(context)
                                        }
                                    }
                                },
                                enabled = selectedOptionIndex != null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .testTag("quiz_validate_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(
                                    text = "Valider ma réponse",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            Button(
                                onClick = {
                                    if (safeIndex + 1 < activeDeck.size) {
                                        HapticHelper.performClick(context)
                                        currentIndex = safeIndex + 1
                                    } else {
                                        isFinished = true
                                        AudioHapticFeedbackHelper.playReward(context)
                                        val finalScore = activeDeck.indices.count { idx ->
                                            answersByIndex[idx] == activeDeck[idx].correctOptionIndex
                                        }
                                        onQuizCompleted(finalScore, activeDeck.size)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .testTag("quiz_next_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(
                                    text = if (safeIndex + 1 < activeDeck.size) "Question suivante" else "Voir le bilan",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            } else {
                // FINAL SUMMARY SCREEN ("BILAN DU QUIZ")
                val total = activeDeck.size
                val wrongCount = (total - correctCount).coerceAtLeast(0)
                val pct = if (total > 0) ((correctCount * 100f) / total).toInt() else 0
                val ringColor = when {
                    pct >= 80 -> successColor
                    pct >= 50 -> amberColor
                    else -> errorColor
                }
                val appreciation = when {
                    pct == 100 -> "Parfait ! Maîtrise totale."
                    pct >= 80 -> "Excellent travail !"
                    pct >= 50 -> "Bon niveau, encore un effort !"
                    else -> "Révise les points ci-dessous."
                }
                val animatedSweep by animateFloatAsState(
                    targetValue = (pct / 100f) * 360f,
                    animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
                    label = "quiz_score_sweep"
                )
                val trackColor = MaterialTheme.colorScheme.surfaceVariant

                val wrongQuestions = remember(activeDeck, answersByIndex) {
                    activeDeck.filterIndexed { idx, q ->
                        answersByIndex[idx] != q.correctOptionIndex
                    }
                }

                // Header row (pinned at top of summary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Bilan du quiz",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                HapticHelper.performClick(context)
                                StudyShareHelper.shareQuizPercentScore(
                                    context = context,
                                    quizTitle = quiz.title,
                                    percent = pct,
                                    correctCount = correctCount,
                                    totalQuestions = total,
                                    gradeLevel = quiz.gradeLevel
                                )
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("interactive_quiz_share_score_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Partager mon score",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = {
                                HapticHelper.performClick(context)
                                onClose()
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Fermer le bilan",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Scrollable summary body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 18.dp, vertical = 6.dp)
                ) {
                // Circular Score Gauge
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(116.dp)
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokePx = 11.dp.toPx()
                            val inset = strokePx / 2f
                            val arcSize = Size(size.width - strokePx, size.height - strokePx)
                            val topLeft = Offset(inset, inset)
                            drawArc(
                                color = trackColor,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = ringColor,
                                startAngle = -90f,
                                sweepAngle = animatedSweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round)
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "$pct%",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = ringColor
                            )
                            Text(
                                text = "$correctCount / $total",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (pct >= 80) {
                            Icon(
                                imageVector = Icons.Default.EmojiEvents,
                                contentDescription = null,
                                tint = ringColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = appreciation,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Compact Stats Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuizSummaryStatPill(
                        label = "Réussies",
                        value = "$correctCount",
                        accent = successColor,
                        bg = successContainer,
                        modifier = Modifier.weight(1f)
                    )
                    QuizSummaryStatPill(
                        label = "À revoir",
                        value = "$wrongCount",
                        accent = errorColor,
                        bg = errorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    QuizSummaryStatPill(
                        label = "Série max",
                        value = "$bestStreak",
                        accent = amberColor,
                        bg = amberContainer,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Weak-point focus recap (or mastery praise at 100%)
                Spacer(modifier = Modifier.height(14.dp))
                val missedIndexed = remember(activeDeck, answersByIndex) {
                    activeDeck.mapIndexedNotNull { idx, q ->
                        if (answersByIndex[idx] != q.correctOptionIndex) idx to q else null
                    }
                }
                if (missedIndexed.isEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = successContainer,
                        border = BorderStroke(1.dp, successColor.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = successColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Toutes les notions testées sont maîtrisées.",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = onSuccessContainer
                            )
                        }
                    }
                } else {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quiz_weak_points_card"),
                        shape = RoundedCornerShape(16.dp),
                        color = errorContainer.copy(alpha = if (isDark) 0.55f else 0.65f),
                        border = BorderStroke(1.dp, errorColor.copy(alpha = 0.30f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                        tint = errorColor,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Text(
                                        text = "Points à renforcer",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = errorColor
                                    )
                                }
                                Text(
                                    text = "${missedIndexed.size} à revoir",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = onErrorContainer.copy(alpha = 0.8f)
                                )
                            }
                            missedIndexed.take(4).forEach { (idx, q) ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(errorColor)
                                    )
                                    Text(
                                        text = "Q${idx + 1} · ${extractQuizFocusLabel(q.questionText)}",
                                        fontSize = 12.sp,
                                        color = onErrorContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Filter chips for the Question-by-Question Review
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = reviewFilter == QuizReviewFilter.ALL,
                        onClick = { reviewFilter = QuizReviewFilter.ALL },
                        label = { Text("Toutes ($total)", fontSize = 12.sp) },
                        modifier = Modifier.testTag("quiz_filter_all")
                    )
                    FilterChip(
                        selected = reviewFilter == QuizReviewFilter.WRONG,
                        onClick = { reviewFilter = QuizReviewFilter.WRONG },
                        label = { Text("À revoir ($wrongCount)", fontSize = 12.sp) },
                        modifier = Modifier.testTag("quiz_filter_wrong")
                    )
                    FilterChip(
                        selected = reviewFilter == QuizReviewFilter.RIGHT,
                        onClick = { reviewFilter = QuizReviewFilter.RIGHT },
                        label = { Text("OK ($correctCount)", fontSize = 12.sp) },
                        modifier = Modifier.testTag("quiz_filter_right")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Question-by-Question Review List
                val filteredEntries = activeDeck.mapIndexed { idx, q ->
                    Triple(idx, q, answersByIndex[idx])
                }.filter { (_, q, chosen) ->
                    when (reviewFilter) {
                        QuizReviewFilter.ALL -> true
                        QuizReviewFilter.WRONG -> chosen != q.correctOptionIndex
                        QuizReviewFilter.RIGHT -> chosen == q.correctOptionIndex
                    }
                }

                if (filteredEntries.isEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    ) {
                        Text(
                            text = if (reviewFilter == QuizReviewFilter.WRONG) {
                                "Aucune erreur sur ce quiz !"
                            } else {
                                "Aucune question dans ce filtre."
                            },
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        filteredEntries.forEach { (idx, q, chosen) ->
                            val isRight = chosen == q.correctOptionIndex
                            val opts = listOf(q.optionA, q.optionB, q.optionC, q.optionD)
                            val chosenText = chosen?.let { opts.getOrNull(it) } ?: "Non répondu"
                            val correctText = opts.getOrNull(q.correctOptionIndex).orEmpty()
                            val chosenLetter = chosen?.let { ('A' + it).toString() } ?: "-"
                            val correctLetter = ('A' + q.correctOptionIndex).toString()

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("quiz_review_item_$idx"),
                                shape = RoundedCornerShape(14.dp),
                                color = if (isRight) successContainer.copy(alpha = 0.45f) else errorContainer.copy(alpha = 0.45f),
                                border = BorderStroke(
                                    1.dp,
                                    (if (isRight) successColor else errorColor).copy(alpha = 0.35f)
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(13.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isRight) Icons.Default.CheckCircle else Icons.Default.Cancel,
                                            contentDescription = if (isRight) "Correct" else "Incorrect",
                                            tint = if (isRight) successColor else errorColor,
                                            modifier = Modifier
                                                .padding(top = 1.dp)
                                                .size(18.dp)
                                        )
                                        Text(
                                            text = "Q${idx + 1}. ${q.questionText}",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            lineHeight = 18.sp
                                        )
                                    }

                                    Text(
                                        text = "Ta réponse : $chosenLetter. $chosenText",
                                        fontSize = 12.5.sp,
                                        color = if (isRight) successColor else errorColor,
                                        fontWeight = FontWeight.Medium
                                    )
                                    if (!isRight) {
                                        Text(
                                            text = "Bonne réponse : $correctLetter. $correctText",
                                            fontSize = 12.5.sp,
                                            color = successColor,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    if (q.explanation.isNotBlank()) {
                                        Text(
                                            text = q.explanation,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            lineHeight = 17.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Retry Missed Questions button (when at least 1 error)
                if (wrongQuestions.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = {
                            HapticHelper.performClick(context)
                            activeDeck = wrongQuestions
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("quiz_retry_wrong_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = errorContainer,
                            contentColor = errorColor
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Revoir mes erreurs (${wrongQuestions.size})",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // Optional regeneration from other pages of the same source document
                if (onRegenerateNextPages != null) {
                    if (!coverageInfo.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoStories,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = coverageInfo,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                    if (isRegenerating) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .testTag("interactive_quiz_regen_progress")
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
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = regenerateStatus?.takeIf { it.isNotBlank() } ?: "Préparation d'autres pages...",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${(regenerateProgress * 100).toInt().coerceIn(0, 100)}%",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { regenerateProgress.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                )
                            }
                        }
                    } else {
                        if (!regenerateError.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = errorContainer,
                                border = BorderStroke(1.dp, errorColor.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                            ) {
                                Text(
                                    text = regenerateError,
                                    fontSize = 12.sp,
                                    color = onErrorContainer,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                        Button(
                            onClick = {
                                HapticHelper.performClick(context)
                                onRegenerateNextPages()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("interactive_quiz_regenerate_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = regenerateLabel ?: "Nouvelles questions (autres pages)",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                } // end scrollable summary body

                // Pinned bottom Replay / Terminer row
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                HapticHelper.performClick(context)
                                if (activeDeck !== questions) {
                                    activeDeck = questions
                                } else {
                                    currentIndex = 0
                                    selectedOptionIndex = null
                                    hasAnswered = false
                                    answersByIndex = emptyMap()
                                    currentStreak = 0
                                    bestStreak = 0
                                    reviewFilter = QuizReviewFilter.ALL
                                    isFinished = false
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("quiz_replay_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Rejouer", fontWeight = FontWeight.SemiBold)
                        }

                        Button(
                            onClick = {
                                HapticHelper.performClick(context)
                                onClose()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("quiz_finish_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Terminer", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun QuizSummaryStatPill(
    label: String,
    value: String,
    accent: Color,
    bg: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = bg
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accent
            )
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal fun extractQuizFocusLabel(questionText: String): String {
    val cleaned = questionText
        .replace(Regex("^(Quelle est|Quel est|Quels sont|Quelles sont|Que vaut|Que signifie|Comment|Pourquoi|Parmi les|Dans quel|Dans quelle|Laquelle|Lequel)\\s+", RegexOption.IGNORE_CASE), "")
        .replace(Regex("[?？:!]+$"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
    val candidate = cleaned.ifBlank { questionText.trim() }
    return if (candidate.length > 46) {
        candidate.take(45).substringBeforeLast(' ', candidate.take(45)).trimEnd(',', ';', ':') + "…"
    } else {
        candidate
    }
}

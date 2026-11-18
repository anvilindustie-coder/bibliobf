package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DailyActivityEntity
import com.example.data.model.UserStats
import com.example.ui.theme.AcademicBluePrimary
import com.example.ui.theme.BibliobfGreenPrimary
import com.example.ui.theme.ThemeState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class CompanionMilestone(
    val stageIndex: Int,
    val minDays: Int,
    val badgeLabel: String,
    val title: String,
    val shortTitle: String,
    val description: String,
    val challengeReward: String,
    val accentColor: Color
)

data class RegularityStats(
    val regularityPercent: Int,
    val activeDaysInWindow: Int,
    val windowDays: Int,
    val effectiveEvolutionDays: Int,
    val currentStage: CompanionMilestone,
    val nextMilestone: CompanionMilestone?,
    val currentChallengeTargetDays: Int,
    val currentChallengeStartDays: Int,
    val challengeProgress: Float,
    val regularityLabel: String
)

val COMPANION_MILESTONES = listOf(
    CompanionMilestone(
        stageIndex = 0,
        minDays = 0,
        badgeLabel = "0–2 j",
        title = "Œuf Doré en Éveil",
        shortTitle = "Œuf Doré",
        description = "Votre compagnon attend ses 3 premiers jours de révision régulière pour éclore.",
        challengeReward = "Éclosion du poussin + titre Persévérant",
        accentColor = Color(0xFFD97706)
    ),
    CompanionMilestone(
        stageIndex = 1,
        minDays = 3,
        badgeLabel = "3 j",
        title = "Poussin Éclos",
        shortTitle = "Poussin",
        description = "Félicitations ! L'œuf a éclos au 3e jour. Maintenez le cap jusqu'au 7e jour.",
        challengeReward = "Plumage doré complet & crête d'étude",
        accentColor = Color(0xFFF59E0B)
    ),
    CompanionMilestone(
        stageIndex = 2,
        minDays = 7,
        badgeLabel = "7 j",
        title = "Poussin Curieux",
        shortTitle = "Curieux",
        description = "Une semaine entière d'effort ! Votre poussin gagne sa crête et étudie avec vous.",
        challengeReward = "Toque académique au palier 14 jours",
        accentColor = Color(0xFFEA580C)
    ),
    CompanionMilestone(
        stageIndex = 3,
        minDays = 14,
        minDaysLabelOrUnused = Unit,
        badgeLabel = "14 j",
        title = "Jeune Érudit",
        shortTitle = "Érudit",
        description = "Deux semaines d'assiduité ! Coiffé de son mortier académique, il vise l'envol.",
        challengeReward = "Ailes d'Aigle du Savoir au palier 30 jours",
        accentColor = Color(0xFF2563EB)
    ),
    CompanionMilestone(
        stageIndex = 4,
        minDays = 30,
        badgeLabel = "30 j",
        title = "Aigle du Savoir",
        shortTitle = "Aigle",
        description = "Un mois complet d'apprentissage constant. Votre régularité force l'admiration.",
        challengeReward = "Aura légendaire du Phénix à 60 jours",
        accentColor = Color(0xFF7C3AED)
    ),
    CompanionMilestone(
        stageIndex = 5,
        minDays = 60,
        badgeLabel = "60 j+",
        title = "Phénix du Faso",
        shortTitle = "Phénix",
        description = "Sommet absolu d'assiduité ! Continuez par cycles de 30 jours pour préserver la flamme.",
        challengeReward = "Maîtrise légendaire continue",
        accentColor = Color(0xFF059669)
    )
)

private fun CompanionMilestone(
    stageIndex: Int,
    minDays: Int,
    minDaysLabelOrUnused: Unit,
    badgeLabel: String,
    title: String,
    shortTitle: String,
    description: String,
    challengeReward: String,
    accentColor: Color
) = CompanionMilestone(
    stageIndex = stageIndex,
    minDays = minDays,
    badgeLabel = badgeLabel,
    title = title,
    shortTitle = shortTitle,
    description = description,
    challengeReward = challengeReward,
    accentColor = accentColor
)

fun computeRegularityStats(
    activeStreakDays: Int,
    dailyActivities: List<DailyActivityEntity>,
    accountCreatedAtMillis: Long? = null
): RegularityStats {
    val safeStreak = activeStreakDays.coerceAtLeast(0)
    val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    val activeDayKeys = dailyActivities
        .filter { it.minutesSpent > 0 || it.docsReadCount > 0 || it.quizzesCompleted > 0 || it.flashcardsReviewed > 0 }
        .map { it.dayKey }
        .toSet()

    val daysSinceCreated = if (accountCreatedAtMillis != null && accountCreatedAtMillis > 0L) {
        val elapsedDays = ((System.currentTimeMillis() - accountCreatedAtMillis) / 86_400_000L).toInt() + 1
        elapsedDays.coerceIn(1, 30)
    } else {
        7
    }
    val windowDays = maxOf(7, minOf(30, maxOf(daysSinceCreated, safeStreak)))

    val cal = Calendar.getInstance()
    val recentWindowKeys = (0 until windowDays).map {
        val key = dayFormat.format(cal.time)
        cal.add(Calendar.DAY_OF_YEAR, -1)
        key
    }.toSet()

    val loggedActiveInWindow = activeDayKeys.count { it in recentWindowKeys }
    val activeDaysInWindow = maxOf(loggedActiveInWindow, safeStreak.coerceAtMost(windowDays))
    val regularityPercent = ((activeDaysInWindow.toFloat() / windowDays.toFloat()) * 100f)
        .roundToInt()
        .coerceIn(0, 100)

    // Regularity boosts visual/companion vitality when user accumulates consistent active days across weeks
    val totalActiveHistoryDays = maxOf(activeDayKeys.size, safeStreak)
    val regularityGrowthBonus = if (regularityPercent >= 80 && totalActiveHistoryDays >= 7) 1 else 0
    val effectiveDays = maxOf(safeStreak, totalActiveHistoryDays + regularityGrowthBonus)

    val currentStage = COMPANION_MILESTONES.lastOrNull { effectiveDays >= it.minDays }
        ?: COMPANION_MILESTONES.first()
    val nextMilestone = COMPANION_MILESTONES.firstOrNull { it.minDays > currentStage.minDays }

    val (challengeStart, challengeTarget) = if (nextMilestone != null) {
        currentStage.minDays to nextMilestone.minDays
    } else {
        // After 60j+, ongoing recurring 30-day mastery challenges (60->90, 90->120, ...)
        val cycleBase = 60 + ((effectiveDays - 60) / 30) * 30
        cycleBase to (cycleBase + 30)
    }

    val span = (challengeTarget - challengeStart).coerceAtLeast(1)
    val progress = ((effectiveDays - challengeStart).toFloat() / span.toFloat()).coerceIn(0f, 1f)

    val regularityLabel = when {
        regularityPercent >= 85 -> "Assiduité exemplaire"
        regularityPercent >= 60 -> "Très bon rythme"
        regularityPercent >= 35 -> "Progression régulière"
        else -> "À renforcer"
    }

    return RegularityStats(
        regularityPercent = regularityPercent,
        activeDaysInWindow = activeDaysInWindow,
        windowDays = windowDays,
        effectiveEvolutionDays = effectiveDays,
        currentStage = currentStage,
        nextMilestone = nextMilestone,
        currentChallengeTargetDays = challengeTarget,
        currentChallengeStartDays = challengeStart,
        challengeProgress = progress,
        regularityLabel = regularityLabel
    )
}

/**
 * Custom vector cowrie shell icon (Coris Burkinabè) replacing emoji symbols.
 */
@Composable
fun CowrieShellIcon(
    modifier: Modifier = Modifier,
    shellColor: Color = Color(0xFFFDE68A),
    rimColor: Color = Color(0xFFB45309)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f

        // Outer ivory-gold cowrie oval
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFFBEB), shellColor, rimColor.copy(alpha = 0.7f)),
                center = Offset(cx * 0.85f, cy * 0.8f),
                radius = w * 0.65f
            ),
            topLeft = Offset(w * 0.14f, h * 0.08f),
            size = Size(w * 0.72f, h * 0.84f)
        )
        drawOval(
            color = rimColor,
            topLeft = Offset(w * 0.14f, h * 0.08f),
            size = Size(w * 0.72f, h * 0.84f),
            style = Stroke(width = w * 0.07f)
        )

        // Central curved slit
        val slitPath = Path().apply {
            moveTo(cx, h * 0.22f)
            quadraticTo(cx - w * 0.06f, cy, cx, h * 0.78f)
        }
        drawPath(
            path = slitPath,
            color = rimColor,
            style = Stroke(width = w * 0.08f, cap = StrokeCap.Round)
        )

        // Characteristic cowrie ridges along the opening
        for (i in 0..4) {
            val y = h * (0.28f + i * 0.11f)
            drawLine(
                color = rimColor.copy(alpha = 0.85f),
                start = Offset(cx - w * 0.13f, y),
                end = Offset(cx - w * 0.03f, y),
                strokeWidth = w * 0.045f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = rimColor.copy(alpha = 0.85f),
                start = Offset(cx + w * 0.03f, y),
                end = Offset(cx + w * 0.13f, y),
                strokeWidth = w * 0.045f,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Animated Jetpack Compose Canvas drawing of the evolving egg / chick / scholar / phoenix companion.
 */
@Composable
fun AnimatedPoussinCompanionCanvas(
    stageIndex: Int,
    regularityPercent: Int,
    modifier: Modifier = Modifier,
    sizeDp: Dp = 84.dp
) {
    val reduceMotion = ThemeState.reduceAnimations
    val infiniteTransition = rememberInfiniteTransition(label = "poussin_companion")

    val rawWave by infiniteTransition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "wave"
    )
    val rawWing by infiniteTransition.animateFloat(
        initialValue = -12f,
        targetValue = 12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "wing"
    )
    val rawGlow by infiniteTransition.animateFloat(
        initialValue = 0.82f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow"
    )
    val rawBlink by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600),
            repeatMode = RepeatMode.Restart
        ),
        label = "blink"
    )

    val wave = if (reduceMotion) 0f else rawWave
    val wingAngle = if (reduceMotion) 0f else rawWing
    val glowScale = if (reduceMotion) 0.92f else rawGlow
    val isBlinking = !reduceMotion && rawBlink > 0.93f

    Canvas(modifier = modifier.size(sizeDp)) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val bobY = wave * h * 0.032f

        val stageColor = when (stageIndex) {
            0 -> Color(0xFFF59E0B)
            1 -> Color(0xFFFBBF24)
            2 -> Color(0xFFEA580C)
            3 -> Color(0xFF2563EB)
            4 -> Color(0xFF7C3AED)
            else -> Color(0xFF10B981)
        }

        // Warm atmospheric aura scaled by stage & regularity
        val auraAlpha = (0.16f + (regularityPercent / 500f)).coerceIn(0.16f, 0.36f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(stageColor.copy(alpha = auraAlpha), Color.Transparent),
                center = Offset(cx, cy),
                radius = w * 0.50f * glowScale
            ),
            radius = w * 0.50f * glowScale,
            center = Offset(cx, cy)
        )

        // Ground shadow
        drawOval(
            color = Color(0x220F172A),
            topLeft = Offset(cx - w * 0.24f, h * 0.83f),
            size = Size(w * 0.48f, h * 0.08f)
        )

        if (stageIndex == 0) {
            // Stage 0: Golden wobbling cracked egg
            rotate(degrees = wave * 5f, pivot = Offset(cx, h * 0.72f)) {
                drawEggStage(w, h, cx, cy + bobY * 0.5f)
            }
        } else {
            drawBirdCompanion(
                stageIndex = stageIndex,
                w = w,
                h = h,
                cx = cx,
                cy = cy + bobY,
                wingAngle = wingAngle,
                isBlinking = isBlinking,
                highRegularity = regularityPercent >= 70
            )
        }
    }
}

private fun DrawScope.drawEggStage(w: Float, h: Float, cx: Float, cy: Float) {
    val eggW = w * 0.46f
    val eggH = h * 0.58f
    val top = cy - eggH * 0.45f
    val left = cx - eggW / 2f

    // Egg body
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFFBEB), Color(0xFFFDE68A), Color(0xFFF59E0B)),
            center = Offset(cx - eggW * 0.14f, top + eggH * 0.30f),
            radius = eggH * 0.75f
        ),
        topLeft = Offset(left, top),
        size = Size(eggW, eggH)
    )
    drawOval(
        color = Color(0xFFB45309),
        topLeft = Offset(left, top),
        size = Size(eggW, eggH),
        style = Stroke(width = w * 0.025f)
    )

    // Zigzag crack showing imminent hatch toward day 3
    val crack = Path().apply {
        moveTo(left + eggW * 0.14f, cy - eggH * 0.04f)
        lineTo(cx - eggW * 0.12f, cy + eggH * 0.04f)
        lineTo(cx, cy - eggH * 0.05f)
        lineTo(cx + eggW * 0.16f, cy + eggH * 0.05f)
        lineTo(left + eggW * 0.88f, cy - eggH * 0.03f)
    }
    drawPath(
        path = crack,
        color = Color(0xFF92400E),
        style = Stroke(width = w * 0.024f, cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawBirdCompanion(
    stageIndex: Int,
    w: Float,
    h: Float,
    cx: Float,
    cy: Float,
    wingAngle: Float,
    isBlinking: Boolean,
    highRegularity: Boolean
) {
    val growthScale = when (stageIndex) {
        1 -> 0.88f
        2 -> 0.96f
        3 -> 1.00f
        4 -> 1.06f
        else -> 1.10f
    }
    val bodyR = w * 0.22f * growthScale
    val headR = w * 0.17f * growthScale
    val bodyY = cy + h * 0.07f
    val headY = bodyY - bodyR * 0.92f

    val plumageLight = when {
        stageIndex >= 5 -> Color(0xFFFEF08A)
        stageIndex >= 4 -> Color(0xFFFDE047)
        else -> Color(0xFFFEF08A)
    }
    val plumageMain = when {
        stageIndex >= 5 -> Color(0xFFF59E0B)
        stageIndex >= 4 -> Color(0xFFEAB308)
        else -> Color(0xFFFACC15)
    }
    val plumageDeep = when {
        stageIndex >= 5 -> Color(0xFFEA580C)
        else -> Color(0xFFD97706)
    }

    // Phoenix tail halo for Stage 5
    if (stageIndex >= 5) {
        val tailColors = listOf(Color(0xFFEF4444), Color(0xFFF59E0B), Color(0xFF10B981))
        for (i in -2..2) {
            val angle = -90f + i * 24f + wingAngle * 0.35f
            val rad = Math.toRadians(angle.toDouble())
            val start = Offset(cx, bodyY + bodyR * 0.3f)
            val end = Offset(
                cx + (cos(rad) * w * 0.42f).toFloat(),
                bodyY + (sin(rad) * h * 0.36f).toFloat()
            )
            drawLine(
                color = tailColors[(i + 2) % tailColors.size].copy(alpha = 0.65f),
                start = start,
                end = end,
                strokeWidth = w * 0.045f,
                cap = StrokeCap.Round
            )
        }
    }

    // Feet (from stage 2+)
    if (stageIndex >= 2) {
        val footY = bodyY + bodyR * 0.88f
        drawLine(
            color = Color(0xFFEA580C),
            start = Offset(cx - bodyR * 0.36f, bodyY + bodyR * 0.55f),
            end = Offset(cx - bodyR * 0.36f, footY),
            strokeWidth = w * 0.032f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color(0xFFEA580C),
            start = Offset(cx + bodyR * 0.36f, bodyY + bodyR * 0.55f),
            end = Offset(cx + bodyR * 0.36f, footY),
            strokeWidth = w * 0.032f,
            cap = StrokeCap.Round
        )
    }

    // Left and right animated wings
    val wingSpan = if (stageIndex >= 4) bodyR * 1.15f else bodyR * 0.72f
    rotate(degrees = -22f - wingAngle, pivot = Offset(cx - bodyR * 0.72f, bodyY - bodyR * 0.1f)) {
        drawOval(
            brush = Brush.linearGradient(listOf(plumageMain, plumageDeep)),
            topLeft = Offset(cx - bodyR * 0.72f - wingSpan, bodyY - bodyR * 0.25f),
            size = Size(wingSpan, bodyR * 0.78f)
        )
    }
    rotate(degrees = 22f + wingAngle, pivot = Offset(cx + bodyR * 0.72f, bodyY - bodyR * 0.1f)) {
        drawOval(
            brush = Brush.linearGradient(listOf(plumageMain, plumageDeep)),
            topLeft = Offset(cx + bodyR * 0.72f, bodyY - bodyR * 0.25f),
            size = Size(wingSpan, bodyR * 0.78f)
        )
    }

    // Round plump body
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(plumageLight, plumageMain, plumageDeep),
            center = Offset(cx - bodyR * 0.2f, bodyY - bodyR * 0.2f),
            radius = bodyR * 1.4f
        ),
        topLeft = Offset(cx - bodyR, bodyY - bodyR * 0.9f),
        size = Size(bodyR * 2f, bodyR * 1.85f)
    )

    // Stage 1 cracked bottom eggshell cradle
    if (stageIndex == 1) {
        val shellPath = Path().apply {
            moveTo(cx - bodyR * 1.05f, bodyY + bodyR * 0.08f)
            lineTo(cx - bodyR * 0.6f, bodyY + bodyR * 0.28f)
            lineTo(cx - bodyR * 0.2f, bodyY + bodyR * 0.04f)
            lineTo(cx + bodyR * 0.2f, bodyY + bodyR * 0.28f)
            lineTo(cx + bodyR * 0.65f, bodyY + bodyR * 0.06f)
            lineTo(cx + bodyR * 1.05f, bodyY + bodyR * 0.18f)
            quadraticTo(cx + bodyR * 0.85f, bodyY + bodyR * 1.05f, cx, bodyY + bodyR * 1.05f)
            quadraticTo(cx - bodyR * 0.85f, bodyY + bodyR * 1.05f, cx - bodyR * 1.05f, bodyY + bodyR * 0.08f)
            close()
        }
        drawPath(shellPath, Color(0xFFFEF3C7))
        drawPath(shellPath, Color(0xFFD97706), style = Stroke(width = w * 0.02f))
    }

    // Head circle
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(plumageLight, plumageMain),
            center = Offset(cx - headR * 0.2f, headY - headR * 0.2f),
            radius = headR * 1.4f
        ),
        radius = headR,
        center = Offset(cx, headY)
    )

    // Cute tuft crest for Stage 2+
    if (stageIndex in 2..2 || stageIndex >= 4) {
        val crest = Path().apply {
            moveTo(cx - headR * 0.18f, headY - headR * 0.85f)
            quadraticTo(cx - headR * 0.05f, headY - headR * 1.55f, cx + headR * 0.08f, headY - headR * 0.92f)
            quadraticTo(cx + headR * 0.26f, headY - headR * 1.45f, cx + headR * 0.25f, headY - headR * 0.82f)
            close()
        }
        drawPath(crest, color = plumageDeep)
    }

    // Academic graduation mortarboard cap for Stage 3+
    if (stageIndex >= 3) {
        val capY = headY - headR * 0.88f
        val capTop = Path().apply {
            moveTo(cx, capY - headR * 0.42f)
            lineTo(cx + headR * 1.05f, capY)
            lineTo(cx, capY + headR * 0.36f)
            lineTo(cx - headR * 1.05f, capY)
            close()
        }
        drawPath(capTop, color = if (stageIndex >= 5) Color(0xFF065F46) else Color(0xFF1E3A8A))
        drawRect(
            color = Color(0xFF172554),
            topLeft = Offset(cx - headR * 0.48f, capY + headR * 0.08f),
            size = Size(headR * 0.96f, headR * 0.26f)
        )
        // Golden tassel
        drawLine(
            color = Color(0xFFFBBF24),
            start = Offset(cx + headR * 0.90f, capY + headR * 0.04f),
            end = Offset(cx + headR * 0.98f, capY + headR * 0.56f),
            strokeWidth = w * 0.025f,
            cap = StrokeCap.Round
        )
        drawCircle(
            color = Color(0xFFFBBF24),
            radius = w * 0.028f,
            center = Offset(cx + headR * 0.98f, capY + headR * 0.58f)
        )
    }

    // Rosy cheeks
    drawCircle(
        color = Color(0xFFFCA5A5).copy(alpha = 0.65f),
        radius = headR * 0.17f,
        center = Offset(cx - headR * 0.52f, headY + headR * 0.18f)
    )
    drawCircle(
        color = Color(0xFFFCA5A5).copy(alpha = 0.65f),
        radius = headR * 0.17f,
        center = Offset(cx + headR * 0.52f, headY + headR * 0.18f)
    )

    // Expressive eyes
    val eyeOffsetX = headR * 0.36f
    val eyeY = headY - headR * 0.06f
    if (isBlinking) {
        drawLine(
            color = Color(0xFF0F172A),
            start = Offset(cx - eyeOffsetX - headR * 0.12f, eyeY),
            end = Offset(cx - eyeOffsetX + headR * 0.12f, eyeY),
            strokeWidth = w * 0.024f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color(0xFF0F172A),
            start = Offset(cx + eyeOffsetX - headR * 0.12f, eyeY),
            end = Offset(cx + eyeOffsetX + headR * 0.12f, eyeY),
            strokeWidth = w * 0.024f,
            cap = StrokeCap.Round
        )
    } else {
        drawCircle(color = Color(0xFF0F172A), radius = headR * 0.13f, center = Offset(cx - eyeOffsetX, eyeY))
        drawCircle(color = Color(0xFF0F172A), radius = headR * 0.13f, center = Offset(cx + eyeOffsetX, eyeY))
        drawCircle(color = Color.White, radius = headR * 0.048f, center = Offset(cx - eyeOffsetX - headR * 0.04f, eyeY - headR * 0.04f))
        drawCircle(color = Color.White, radius = headR * 0.048f, center = Offset(cx + eyeOffsetX - headR * 0.04f, eyeY - headR * 0.04f))
    }

    // Orange triangle beak
    val beak = Path().apply {
        moveTo(cx - headR * 0.18f, headY + headR * 0.10f)
        lineTo(cx + headR * 0.18f, headY + headR * 0.10f)
        lineTo(cx, headY + headR * 0.38f)
        close()
    }
    drawPath(beak, color = Color(0xFFEA580C))

    // High-regularity sparkles around the companion
    if (highRegularity) {
        val sparkOffset = w * 0.36f
        val sparkY = headY - headR * 0.55f
        drawLine(
            color = Color(0xFFFBBF24),
            start = Offset(cx - sparkOffset - w * 0.03f, sparkY),
            end = Offset(cx - sparkOffset + w * 0.03f, sparkY),
            strokeWidth = w * 0.02f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color(0xFFFBBF24),
            start = Offset(cx - sparkOffset, sparkY - w * 0.03f),
            end = Offset(cx - sparkOffset, sparkY + w * 0.03f),
            strokeWidth = w * 0.02f,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Clickable Streak & Evolving Companion Card inside ProfileStatsTab.
 */
@Composable
fun EvolvingStreakCompanionCard(
    stats: UserStats,
    regularity: RegularityStats,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val stage = regularity.currentStage
    val nextMilestone = regularity.nextMilestone
    val isDark = ThemeState.isDarkMode

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .testTag("card_streak_companion"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, stage.accentColor.copy(alpha = 0.30f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LocalFireDepartment,
                            contentDescription = null,
                            tint = stage.accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "SÉRIE ACTUELLE",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = stats.activeStreakDays.toString(),
                            fontSize = 42.sp,
                            fontWeight = FontWeight.Black,
                            fontStyle = FontStyle.Italic,
                            color = stage.accentColor
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (stats.activeStreakDays > 1) "JOURS" else "JOUR",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Regularity indicator badge
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BibliobfGreenPrimary.copy(alpha = if (isDark) 0.22f else 0.12f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Insights,
                                contentDescription = null,
                                tint = BibliobfGreenPrimary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Régularité : ${regularity.regularityPercent}%",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = BibliobfGreenPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Animated Vector Chick Companion
                Box(
                    modifier = Modifier
                        .size(92.dp)
                        .clip(CircleShape)
                        .background(
                            stage.accentColor.copy(alpha = if (isDark) 0.16f else 0.11f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedPoussinCompanionCanvas(
                        stageIndex = stage.stageIndex,
                        regularityPercent = regularity.regularityPercent,
                        sizeDp = 82.dp
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Evolution stage headline & tap affordance
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stage.title,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Black,
                    color = stage.accentColor,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(4.dp))

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "NIVEAU ${stats.currentLevel} • STADE ${stage.stageIndex + 1}/6",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Voir l'évolution du poussin",
                            tint = stage.accentColor,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Dynamic progressive challenge header
            val challengeTitle = if (nextMilestone != null) {
                "DÉFI : ${nextMilestone.shortTitle.uppercase(Locale.FRENCH)} (${nextMilestone.minDays} J)"
            } else {
                "DÉFI MAÎTRISE : PALIER ${regularity.currentChallengeTargetDays} J"
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.GpsFixed,
                        contentDescription = null,
                        tint = stage.accentColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = challengeTitle,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = stage.accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = "${regularity.effectiveEvolutionDays} / ${regularity.currentChallengeTargetDays} j",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            LinearProgressIndicator(
                progress = { regularity.challengeProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp)),
                color = stage.accentColor,
                trackColor = stage.accentColor.copy(alpha = 0.16f)
            )
        }
    }
}

/**
 * Interactive Companion Detail Dialog showing enlarged animated chick, regularity score,
 * active challenge, and full 3j / 7j / 14j / 30j / 60j+ roadmap.
 */
@Composable
fun StreakCompanionDetailDialog(
    stats: UserStats,
    regularity: RegularityStats,
    onDismiss: () -> Unit
) {
    val stage = regularity.currentStage
    val nextMilestone = regularity.nextMilestone
    val isDark = ThemeState.isDarkMode

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .testTag("dialog_streak_companion_detail"),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = stage.accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Évolution du Compagnon",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("btn_close_companion_dialog")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Fermer"
                        )
                    }
                }

                // Hero Companion Stage Showcase
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = stage.accentColor.copy(alpha = if (isDark) 0.14f else 0.08f),
                    border = BorderStroke(1.dp, stage.accentColor.copy(alpha = 0.30f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AnimatedPoussinCompanionCanvas(
                            stageIndex = stage.stageIndex,
                            regularityPercent = regularity.regularityPercent,
                            sizeDp = 124.dp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stage.title,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            color = stage.accentColor,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stage.description,
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            lineHeight = 17.sp
                        )
                    }
                }

                // 3 Metrics Row: Série | Régularité | Prochain Objectif
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompanionMetricChip(
                        label = "Série active",
                        value = "${stats.activeStreakDays} j",
                        color = stage.accentColor,
                        modifier = Modifier.weight(1f)
                    )
                    CompanionMetricChip(
                        label = "Régularité",
                        value = "${regularity.regularityPercent}%",
                        color = BibliobfGreenPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    CompanionMetricChip(
                        label = "Jours actifs",
                        value = "${regularity.activeDaysInWindow}/${regularity.windowDays} j",
                        color = AcademicBluePrimary,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Active Challenge Box
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val remainingDays = (regularity.currentChallengeTargetDays - regularity.effectiveEvolutionDays).coerceAtLeast(0)
                        Text(
                            text = if (nextMilestone != null) {
                                "Prochain défi : ${nextMilestone.title} (${nextMilestone.minDays} j)"
                            } else {
                                "Défi Maîtrise Continue : Atteindre ${regularity.currentChallengeTargetDays} jours"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${regularity.regularityLabel} • Encore $remainingDays jour(s) pour valider ce palier.",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LinearProgressIndicator(
                            progress = { regularity.challengeProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = stage.accentColor,
                            trackColor = stage.accentColor.copy(alpha = 0.16f)
                        )
                    }
                }

                // Roadmap of all Milestones (3j, 7j, 14j, 30j, 60j+)
                Text(
                    text = "Feuille de route d'évolution",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                val displayMilestones = remember { COMPANION_MILESTONES.filter { it.minDays > 0 } }
                displayMilestones.forEach { milestone ->
                    val unlocked = regularity.effectiveEvolutionDays >= milestone.minDays
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (unlocked) {
                            milestone.accentColor.copy(alpha = if (isDark) 0.18f else 0.10f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (unlocked) milestone.accentColor.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AnimatedPoussinCompanionCanvas(
                                stageIndex = milestone.stageIndex,
                                regularityPercent = if (unlocked) regularity.regularityPercent else 40,
                                sizeDp = 44.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = milestone.accentColor.copy(alpha = 0.18f)
                                    ) {
                                        Text(
                                            text = milestone.badgeLabel,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Black,
                                            color = milestone.accentColor,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        text = milestone.title,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = milestone.challengeReward,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = if (unlocked) Icons.Filled.CheckCircle else Icons.Filled.Lock,
                                contentDescription = if (unlocked) "Débloqué" else "Verrouillé",
                                tint = if (unlocked) BibliobfGreenPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = stage.accentColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text("Continuer mes révisions", fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun CompanionMetricChip(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = color.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = color,
                maxLines = 1
            )
            Text(
                text = label,
                fontSize = 10.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

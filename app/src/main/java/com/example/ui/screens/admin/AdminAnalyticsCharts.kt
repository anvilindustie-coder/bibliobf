package com.example.ui.screens.admin

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.*
import com.example.util.AppAnalyticsManager
import kotlin.math.roundToInt

private enum class DailyChartMode {
    BOTH, OPENS, CONSULTATIONS
}

@Composable
fun AdminDailyMetricsChartCard(
    opens14Days: List<AppAnalyticsManager.DailyPoint>,
    consultations14Days: List<AppAnalyticsManager.DailyPoint>,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    var mode by remember { mutableStateOf(DailyChartMode.BOTH) }
    val pointCount = maxOf(opens14Days.size, consultations14Days.size).coerceAtLeast(1)
    var selectedIdx by remember(pointCount) { mutableIntStateOf((pointCount - 1).coerceAtLeast(0)) }

    val totalOpens14 = remember(opens14Days) { opens14Days.sumOf { it.count } }
    val totalConsults14 = remember(consultations14Days) { consultations14Days.sumOf { it.count } }

    val openColor = ElectricBluePrimary
    val consultColor = BibliobfGreen
    val gridColor = if (isDark) Color(0x3394A3B8) else Color(0x3364748B)
    val textPrimary = if (isDark) DarkTextPrimary else LightTextPrimary
    val textSecondary = if (isDark) DarkTextSecondary else LightTextSecondary

    LiquidGlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("admin_daily_metrics_chart_card"),
        cornerRadius = 20.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ElectricBluePrimary.copy(alpha = 0.14f),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.ShowChart,
                                contentDescription = null,
                                tint = ElectricBlueGlow,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Ouvertures & Consultations (14j)",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Activité quotidienne mesurée sur les appareils",
                            fontSize = 11.sp,
                            color = textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Mode selector pills with comfortable spacing & >=48dp interactive target
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val modes = listOf(
                    DailyChartMode.BOTH to "Vue globale",
                    DailyChartMode.OPENS to "Ouvertures ($totalOpens14)",
                    DailyChartMode.CONSULTATIONS to "Consultations ($totalConsults14)"
                )
                modes.forEach { (itemMode, label) ->
                    val selected = mode == itemMode
                    val pillColor = when {
                        !selected -> if (isDark) Color(0x331E293B) else Color(0xFFF1F5F9)
                        itemMode == DailyChartMode.CONSULTATIONS -> consultColor.copy(alpha = 0.18f)
                        else -> ElectricBluePrimary.copy(alpha = 0.18f)
                    }
                    val borderColor = when {
                        !selected -> if (isDark) DarkGlassBorder else LightGlassBorder
                        itemMode == DailyChartMode.CONSULTATIONS -> consultColor
                        else -> ElectricBluePrimary
                    }
                    val labelColor = when {
                        !selected -> textSecondary
                        itemMode == DailyChartMode.CONSULTATIONS -> consultColor
                        else -> ElectricBlueGlow
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = pillColor,
                        border = BorderStroke(1.dp, borderColor),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { mode = itemMode }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = labelColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            val maxVal = remember(opens14Days, consultations14Days, mode) {
                val rawMax = when (mode) {
                    DailyChartMode.OPENS -> opens14Days.maxOfOrNull { it.count } ?: 0L
                    DailyChartMode.CONSULTATIONS -> consultations14Days.maxOfOrNull { it.count } ?: 0L
                    DailyChartMode.BOTH -> maxOf(
                        opens14Days.maxOfOrNull { it.count } ?: 0L,
                        consultations14Days.maxOfOrNull { it.count } ?: 0L
                    )
                }
                rawMax.coerceAtLeast(4L)
            }

            // Selected day pill readout
            val safeIdx = selectedIdx.coerceIn(0, (pointCount - 1).coerceAtLeast(0))
            val selOpen = opens14Days.getOrNull(safeIdx)
            val selConsult = consultations14Days.getOrNull(safeIdx)
            val selLabel = selOpen?.shortLabel ?: selConsult?.shortLabel ?: "--/--"

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isDark) Color(0x330F172A) else Color(0xFFF1F5F9),
                border = BorderStroke(0.8.dp, if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Jour : $selLabel",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = textPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(openColor)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "${selOpen?.count ?: 0L} ouv.",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = openColor
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(consultColor)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "${selConsult?.count ?: 0L} consult.",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = consultColor
                            )
                        }
                    }
                }
            }

            // Interactive Canvas bar + trend chart
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .height(150.dp)
                        .padding(end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    Text("$maxVal", fontSize = 9.5.sp, color = textSecondary)
                    Text("${maxVal / 2}", fontSize = 9.5.sp, color = textSecondary)
                    Text("0", fontSize = 9.5.sp, color = textSecondary)
                }

                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(150.dp)
                        .pointerInput(pointCount) {
                            detectTapGestures { offset ->
                                val slotW = size.width.toFloat() / pointCount.toFloat()
                                val tapped = (offset.x / slotW).toInt().coerceIn(0, pointCount - 1)
                                selectedIdx = tapped
                            }
                        }
                ) {
                    val w = size.width
                    val h = size.height
                    val topPad = 10.dp.toPx()
                    val bottomPad = 6.dp.toPx()
                    val chartH = (h - topPad - bottomPad).coerceAtLeast(10f)

                    // Horizontal dashed reference lines
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                    listOf(0f, 0.5f, 1f).forEach { frac ->
                        val y = topPad + chartH * frac
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = if (frac < 1f) dashEffect else null
                        )
                    }

                    val slotW = w / pointCount.toFloat()
                    // Highlight selected day column
                    val selX = safeIdx * slotW
                    drawRoundRect(
                        color = ElectricBluePrimary.copy(alpha = if (isDark) 0.14f else 0.08f),
                        topLeft = Offset(selX + 2.dp.toPx(), topPad - 4.dp.toPx()),
                        size = Size((slotW - 4.dp.toPx()).coerceAtLeast(4f), chartH + 6.dp.toPx()),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )

                    val opensPoints = mutableListOf<Offset>()
                    val consultPoints = mutableListOf<Offset>()

                    for (i in 0 until pointCount) {
                        val openVal = opens14Days.getOrNull(i)?.count ?: 0L
                        val consultVal = consultations14Days.getOrNull(i)?.count ?: 0L
                        val openH = (openVal.toFloat() / maxVal.toFloat()) * chartH
                        val consultH = (consultVal.toFloat() / maxVal.toFloat()) * chartH

                        val centerX = i * slotW + slotW / 2f
                        opensPoints.add(Offset(centerX, topPad + chartH - openH))
                        consultPoints.add(Offset(centerX, topPad + chartH - consultH))

                        when (mode) {
                            DailyChartMode.BOTH -> {
                                val barW = (slotW * 0.30f).coerceIn(4f, 11.dp.toPx())
                                val gap = 2.dp.toPx()
                                if (openH > 0f) {
                                    drawRoundRect(
                                        color = if (i == safeIdx) openColor else openColor.copy(alpha = 0.72f),
                                        topLeft = Offset(centerX - barW - gap / 2f, topPad + chartH - openH),
                                        size = Size(barW, openH),
                                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                                    )
                                }
                                if (consultH > 0f) {
                                    drawRoundRect(
                                        color = if (i == safeIdx) consultColor else consultColor.copy(alpha = 0.78f),
                                        topLeft = Offset(centerX + gap / 2f, topPad + chartH - consultH),
                                        size = Size(barW, consultH),
                                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                                    )
                                }
                            }
                            DailyChartMode.OPENS -> {
                                val barW = (slotW * 0.52f).coerceIn(5f, 16.dp.toPx())
                                if (openH > 0f) {
                                    drawRoundRect(
                                        brush = Brush.verticalGradient(
                                            listOf(
                                                if (i == safeIdx) ElectricBlueGlow else openColor,
                                                openColor.copy(alpha = 0.45f)
                                            )
                                        ),
                                        topLeft = Offset(centerX - barW / 2f, topPad + chartH - openH),
                                        size = Size(barW, openH),
                                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                                    )
                                }
                            }
                            DailyChartMode.CONSULTATIONS -> {
                                val barW = (slotW * 0.52f).coerceIn(5f, 16.dp.toPx())
                                if (consultH > 0f) {
                                    drawRoundRect(
                                        brush = Brush.verticalGradient(
                                            listOf(
                                                consultColor,
                                                consultColor.copy(alpha = 0.45f)
                                            )
                                        ),
                                        topLeft = Offset(centerX - barW / 2f, topPad + chartH - consultH),
                                        size = Size(barW, consultH),
                                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                                    )
                                }
                            }
                        }
                    }

                    // Overlay smooth trend curve when viewing a single series
                    val activePts = when (mode) {
                        DailyChartMode.OPENS -> opensPoints
                        DailyChartMode.CONSULTATIONS -> consultPoints
                        DailyChartMode.BOTH -> null
                    }
                    val activeColor = if (mode == DailyChartMode.CONSULTATIONS) consultColor else ElectricBlueGlow
                    if (activePts != null && activePts.size >= 2) {
                        val linePath = Path().apply {
                            moveTo(activePts.first().x, activePts.first().y)
                            for (i in 1 until activePts.size) {
                                val prev = activePts[i - 1]
                                val curr = activePts[i]
                                val cx = (prev.x + curr.x) / 2f
                                cubicTo(cx, prev.y, cx, curr.y, curr.x, curr.y)
                            }
                        }
                        drawPath(
                            path = linePath,
                            color = activeColor,
                            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        val pt = activePts[safeIdx]
                        drawCircle(color = activeColor, radius = 4.5.dp.toPx(), center = pt)
                        drawCircle(color = Color.White, radius = 2.dp.toPx(), center = pt)
                    }
                }
            }

            // Bottom date ticks (4 evenly spaced labels)
            val tickIndices = remember(pointCount) {
                if (pointCount <= 4) (0 until pointCount).toList()
                else listOf(0, pointCount / 3, (pointCount * 2) / 3, pointCount - 1)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                tickIndices.forEach { idx ->
                    val lbl = opens14Days.getOrNull(idx)?.shortLabel
                        ?: consultations14Days.getOrNull(idx)?.shortLabel
                        ?: ""
                    Text(
                        text = lbl,
                        fontSize = 10.sp,
                        fontWeight = if (idx == safeIdx) FontWeight.Bold else FontWeight.Normal,
                        color = if (idx == safeIdx) ElectricBlueGlow else textSecondary
                    )
                }
            }
        }
    }
}

@Composable
fun AdminRetentionCard(
    retention: AppAnalyticsManager.RetentionReport,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val textPrimary = if (isDark) DarkTextPrimary else LightTextPrimary
    val textSecondary = if (isDark) DarkTextSecondary else LightTextSecondary
    val curveColor = BibliobfPurple
    val gridColor = if (isDark) Color(0x3394A3B8) else Color(0x3364748B)

    LiquidGlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("admin_retention_card"),
        cornerRadius = 20.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BibliobfPurple.copy(alpha = 0.14f),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.Timeline,
                                contentDescription = null,
                                tint = BibliobfPurple,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Rétention & Fidélité Élèves",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Calculée sur ${retention.totalUsers} compte(s) élève(s) réel(s)",
                            fontSize = 11.sp,
                            color = textSecondary
                        )
                    }
                }
            }

            // 3 Retention KPI Badges
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RetentionKpiPill(
                    label = "Rétention J+1",
                    percent = retention.day1Percent,
                    detail = "${retention.retainedD1Count}/${retention.eligibleD1Count}",
                    accent = ElectricBluePrimary,
                    isDark = isDark,
                    modifier = Modifier.weight(1f)
                )
                RetentionKpiPill(
                    label = "Rétention J+7",
                    percent = retention.day7Percent,
                    detail = "${retention.retainedD7Count}/${retention.eligibleD7Count}",
                    accent = BibliobfPurple,
                    isDark = isDark,
                    modifier = Modifier.weight(1f)
                )
                RetentionKpiPill(
                    label = "Actifs (7j)",
                    percent = retention.weeklyActivePercent,
                    detail = "${retention.active7dCount}/${retention.totalUsers}",
                    accent = BibliobfGreen,
                    isDark = isDark,
                    modifier = Modifier.weight(1f)
                )
            }

            // Retention Curve Canvas (J0 -> J+1 -> J+3 -> J+7 -> J+14 -> J+30)
            val steps = retention.curve
            if (steps.isNotEmpty()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(125.dp)
                        .padding(horizontal = 6.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    val topPad = 12.dp.toPx()
                    val bottomPad = 10.dp.toPx()
                    val chartH = (h - topPad - bottomPad).coerceAtLeast(10f)
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

                    listOf(0f, 0.5f, 1f).forEach { frac ->
                        val y = topPad + chartH * frac
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = if (frac < 1f) dashEffect else null
                        )
                    }

                    val pts = steps.mapIndexed { idx, step ->
                        val x = if (steps.size == 1) w / 2f else (idx.toFloat() / (steps.size - 1).toFloat()) * w
                        val y = topPad + chartH * (1f - (step.percent / 100f).coerceIn(0f, 1f))
                        Offset(x, y)
                    }

                    if (pts.size >= 2) {
                        val curvePath = Path().apply {
                            moveTo(pts.first().x, pts.first().y)
                            for (i in 1 until pts.size) {
                                val prev = pts[i - 1]
                                val curr = pts[i]
                                val cx = (prev.x + curr.x) / 2f
                                cubicTo(cx, prev.y, cx, curr.y, curr.x, curr.y)
                            }
                        }
                        val fillPath = Path().apply {
                            addPath(curvePath)
                            lineTo(pts.last().x, topPad + chartH)
                            lineTo(pts.first().x, topPad + chartH)
                            close()
                        }
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                listOf(curveColor.copy(alpha = 0.28f), curveColor.copy(alpha = 0.02f)),
                                startY = topPad,
                                endY = topPad + chartH
                            )
                        )
                        drawPath(
                            path = curvePath,
                            color = curveColor,
                            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }

                    pts.forEach { pt ->
                        drawCircle(color = curveColor, radius = 5.dp.toPx(), center = pt)
                        drawCircle(color = Color.White, radius = 2.2.dp.toPx(), center = pt)
                    }
                }

                // Labels & percentages aligned cleanly beneath nodes
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    steps.forEach { step ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${step.percent.roundToInt()}%",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = curveColor
                            )
                            Text(
                                text = step.label,
                                fontSize = 10.sp,
                                color = textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RetentionKpiPill(
    label: String,
    percent: Float,
    detail: String,
    accent: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = if (isDark) 0.14f else 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${percent.roundToInt()}%",
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                color = accent
            )
            Text(
                text = "$detail élève(s)",
                fontSize = 10.sp,
                color = if (isDark) DarkTextTertiary else LightTextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun AdminCityActivityCard(
    cities: List<AppAnalyticsManager.CityActivityItem>,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    var showAllCities by remember { mutableStateOf(false) }
    val textPrimary = if (isDark) DarkTextPrimary else LightTextPrimary
    val textSecondary = if (isDark) DarkTextSecondary else LightTextSecondary
    val displayedCities = remember(cities, showAllCities) {
        if (showAllCities) cities else cities.take(7)
    }
    val maxScore = remember(cities) {
        cities.maxOfOrNull { it.totalEngagementScore }?.coerceAtLeast(1L) ?: 1L
    }

    LiquidGlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("admin_city_activity_card"),
        cornerRadius = 20.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BibliobfTeal.copy(alpha = 0.14f),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.LocationCity,
                                contentDescription = null,
                                tint = BibliobfTeal,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Activité par Ville",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = textPrimary
                        )
                        Text(
                            text = "Ouvertures, consultations et élèves inscrits",
                            fontSize = 11.sp,
                            color = textSecondary
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BibliobfTeal.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "${cities.size} ville(s)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = BibliobfTeal,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (displayedCities.isEmpty()) {
                Text(
                    text = "Aucune activité géographique enregistrée pour le moment.",
                    fontSize = 12.sp,
                    color = textSecondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    displayedCities.forEachIndexed { idx, city ->
                        val ratio = (city.totalEngagementScore.toFloat() / maxScore.toFloat()).coerceIn(0.06f, 1f)
                        val barColor = when (idx) {
                            0 -> ElectricBluePrimary
                            1 -> BibliobfTeal
                            2 -> BibliobfPurple
                            else -> ElectricBlueGlow.copy(alpha = 0.85f)
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isDark) Color(0x331E293B) else Color(0xFFF8FAFC),
                            border = BorderStroke(0.8.dp, if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = barColor.copy(alpha = 0.18f),
                                            modifier = Modifier.size(22.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = "${idx + 1}",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = barColor
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = city.cityName,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "${city.studentsCount} élève(s)",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = barColor
                                    )
                                }

                                // Proportional horizontal progress bar
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (isDark) Color(0xFF0F172A) else Color(0xFFE2E8F0))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(ratio)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(barColor.copy(alpha = 0.75f), barColor)
                                                )
                                            )
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${city.opensCount} ouverture(s)",
                                        fontSize = 10.5.sp,
                                        color = textSecondary
                                    )
                                    Text(
                                        text = "${city.consultationsCount} consultation(s)",
                                        fontSize = 10.5.sp,
                                        color = textSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = cities.size > 7) {
                    TextButton(
                        onClick = { showAllCities = !showAllCities },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = if (showAllCities) "Réduire la liste" else "Voir toutes les villes (${cities.size})",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

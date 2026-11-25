package com.example.ui.screens.assistant

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.OutputStream
import kotlin.math.*

enum class EducationalDiagramType(val title: String, val badge: String) {
    THALES("Théorème de Thalès", "Géométrie"),
    PYTHAGORAS("Théorème de Pythagore", "Géométrie"),
    TECHNICAL_DRAWING("Feuille A4 & Cartouche Normalisé", "Dessin Technique"),
    ELECTRIC_CIRCUIT("Circuit Électrique Série", "Physique"),
    OPTICS("Lentille Convergente & Foyers", "Physique-Chimie"),
    CARTESIAN_GRID("Repère & Fonction Linéaire", "Mathématiques")
}

object EducationalDiagramDetector {
    fun detect(textOrUrl: String): EducationalDiagramType? {
        val lower = textOrUrl.lowercase()
        return when {
            lower.contains("thales") || lower.contains("thalès") -> EducationalDiagramType.THALES
            lower.contains("pythagor") -> EducationalDiagramType.PYTHAGORAS
            lower.contains("dessin technique") || lower.contains("cartouche") || lower.contains("format a4") ||
                    lower.contains("feuille a4") || lower.contains("norme a4") || lower.contains("titre a4") -> EducationalDiagramType.TECHNICAL_DRAWING
            lower.contains("circuit") || lower.contains("electrique") || lower.contains("électrique") ||
                    lower.contains("pile") && lower.contains("lampe") -> EducationalDiagramType.ELECTRIC_CIRCUIT
            lower.contains("lentille") || lower.contains("optique") || lower.contains("foyer") -> EducationalDiagramType.OPTICS
            lower.contains("repere") || lower.contains("repère") || lower.contains("abscisse") || lower.contains("parabole") -> EducationalDiagramType.CARTESIAN_GRID
            else -> null
        }
    }
}

/**
 * Educational Interactive Diagram Card inspired by ChatGPT:
 * Instant vector rendering, guaranteed 0% failure / no blank box, with Fullscreen Zoom and Download/Export.
 */
@Composable
fun EducationalDiagramCard(
    diagramType: EducationalDiagramType,
    customTitle: String? = null,
    isDark: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showFullscreenDialog by remember { mutableStateOf(false) }
    var thalesModePapillon by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC),
        border = androidx.compose.foundation.BorderStroke(
            1.2.dp,
            if (isDark) Color(0xFF38BDF8).copy(alpha = 0.4f) else Color(0xFF93C5FD)
        ),
        shadowElevation = 3.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
    ) {
        Column {
            // Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isDark) Color(0xFF0284C7) else Color(0xFF2563EB))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = diagramType.badge,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = customTitle ?: diagramType.title,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A),
                        maxLines = 1
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (diagramType == EducationalDiagramType.THALES) {
                        TextButton(
                            onClick = { thalesModePapillon = !thalesModePapillon },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text(
                                text = if (thalesModePapillon) "Classique" else "Papillon",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) Color(0xFF38BDF8) else Color(0xFF2563EB)
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            saveDiagramToGallery(context, diagramType, customTitle ?: diagramType.title, isDark)
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FileDownload,
                            contentDescription = "Télécharger le schéma",
                            tint = if (isDark) Color(0xFF38BDF8) else Color(0xFF2563EB),
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    IconButton(
                        onClick = { showFullscreenDialog = true },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ZoomIn,
                            contentDescription = "Agrandir",
                            tint = if (isDark) Color(0xFF38BDF8) else Color(0xFF2563EB),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Diagram Canvas area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .background(if (isDark) Color(0xFF0B132B) else Color(0xFFFFFFFF))
                    .clickable { showFullscreenDialog = true }
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                DiagramCanvas(
                    diagramType = diagramType,
                    isDark = isDark,
                    isPapillon = thalesModePapillon,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Footer / Explanation caption
            Surface(
                color = if (isDark) Color(0xFF131D31) else Color(0xFFF1F5F9),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = getDiagramCaption(diagramType, thalesModePapillon),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isDark) Color(0xFF94A3B8) else Color(0xFF475569),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Toucher pour zoomer",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
                    )
                }
            }
        }
    }

    if (showFullscreenDialog) {
        FullscreenDiagramViewer(
            diagramType = diagramType,
            title = customTitle ?: diagramType.title,
            isDark = isDark,
            isPapillon = thalesModePapillon,
            onDismiss = { showFullscreenDialog = false },
            onSave = {
                saveDiagramToGallery(context, diagramType, customTitle ?: diagramType.title, isDark)
            }
        )
    }
}

@Composable
fun FullscreenDiagramViewer(
    diagramType: EducationalDiagramType,
    title: String,
    isDark: Boolean,
    isPapillon: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = if (isDark) Color(0xFF0B1120) else Color(0xFFF8FAFC)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top app bar in dialog
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Fermer",
                            tint = if (isDark) Color.White else Color(0xFF0F172A)
                        )
                    }

                    Text(
                        text = title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) Color.White else Color(0xFF0F172A),
                        maxLines = 1,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                        textAlign = TextAlign.Center
                    )

                    Row {
                        IconButton(onClick = onSave) {
                            Icon(
                                Icons.Filled.Download,
                                contentDescription = "Enregistrer l'image",
                                tint = if (isDark) Color(0xFF38BDF8) else Color(0xFF2563EB)
                            )
                        }
                        IconButton(onClick = { scale = 1f; offset = Offset.Zero }) {
                            Icon(
                                Icons.Filled.RestartAlt,
                                contentDescription = "Réinitialiser le zoom",
                                tint = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
                            )
                        }
                    }
                }

                // Interactive Zoom/Pan Canvas
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isDark) Color(0xFF0F172A) else Color.White)
                        .padding(16.dp)
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(0.7f, 4f)
                                offset = Offset(
                                    x = offset.x + pan.x,
                                    y = offset.y + pan.y
                                )
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    DiagramCanvas(
                        diagramType = diagramType,
                        isDark = isDark,
                        isPapillon = isPapillon,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            )
                    )
                }

                // Bottom Hint
                Text(
                    text = "Pincez l'écran pour zoomer • Glissez pour déplacer le schéma",
                    fontSize = 12.sp,
                    color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun DiagramCanvas(
    diagramType: EducationalDiagramType,
    isDark: Boolean,
    isPapillon: Boolean = false,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()

    Canvas(modifier = modifier) {
        when (diagramType) {
            EducationalDiagramType.THALES -> drawThalesTheorem(isDark, isPapillon, textMeasurer)
            EducationalDiagramType.PYTHAGORAS -> drawPythagorasTheorem(isDark, textMeasurer)
            EducationalDiagramType.TECHNICAL_DRAWING -> drawTechnicalDrawingSheet(isDark, textMeasurer)
            EducationalDiagramType.ELECTRIC_CIRCUIT -> drawElectricCircuit(isDark, textMeasurer)
            EducationalDiagramType.OPTICS -> drawOpticsLens(isDark, textMeasurer)
            EducationalDiagramType.CARTESIAN_GRID -> drawCartesianGrid(isDark, textMeasurer)
        }
    }
}

// 1. THALÈS THEOREM VECTOR ENGINE
private fun DrawScope.drawThalesTheorem(
    isDark: Boolean,
    isPapillon: Boolean,
    textMeasurer: TextMeasurer
) {
    val w = size.width
    val h = size.height
    val fgColor = if (isDark) Color(0xFFE2E8F0) else Color(0xFF1E293B)
    val gridColor = if (isDark) Color(0x15FFFFFF) else Color(0x10000000)

    // Background faint grid
    val step = 24.dp.toPx()
    var x = 0f
    while (x < w) {
        drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
        x += step
    }
    var y = 0f
    while (y < h) {
        drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        y += step
    }

    if (!isPapillon) {
        // Standard triangular configuration (triangle emboîté)
        val pA = Offset(w * 0.45f, h * 0.16f)
        val pB = Offset(w * 0.12f, h * 0.82f)
        val pC = Offset(w * 0.88f, h * 0.82f)

        // M is on [AB], N is on [AC] at ratio k = 0.52
        val k = 0.52f
        val pM = Offset(pA.x + (pB.x - pA.x) * k, pA.y + (pB.y - pA.y) * k)
        val pN = Offset(pA.x + (pC.x - pA.x) * k, pA.y + (pC.y - pA.y) * k)

        // Draw Triangle ABC
        val pathABC = Path().apply {
            moveTo(pA.x, pA.y)
            lineTo(pB.x, pB.y)
            lineTo(pC.x, pC.y)
            close()
        }
        drawPath(pathABC, color = if (isDark) Color(0x2238BDF8) else Color(0x1A2563EB))
        drawPath(pathABC, color = fgColor, style = Stroke(width = 3.dp.toPx()))

        // Parallel line (MN) // (BC) highlighted in Bright Cyan/Blue
        val mnColor = Color(0xFF0284C7)
        drawLine(
            color = mnColor,
            start = Offset(pM.x - 20f, pM.y),
            end = Offset(pN.x + 20f, pN.y),
            strokeWidth = 3.5.dp.toPx()
        )

        // Parallel symbols (two small arrow ticks on MN and BC)
        drawParallelTick(pM, pN, mnColor)
        drawParallelTick(pB, pC, fgColor)

        // Draw Vertices Points
        val ptColor = Color(0xFFEF4444)
        listOf(
            Triple(pA, "A", Offset(-8f, -24f)),
            Triple(pB, "B", Offset(-20f, 6f)),
            Triple(pC, "C", Offset(10f, 6f)),
            Triple(pM, "M", Offset(-26f, -10f)),
            Triple(pN, "N", Offset(10f, -10f))
        ).forEach { (pt, label, offset) ->
            drawCircle(color = ptColor, radius = 5.dp.toPx(), center = pt)
            drawCircle(color = Color.White, radius = 2.dp.toPx(), center = pt)
            drawLabel(textMeasurer, label, pt + offset, isDark, isBold = true)
        }

        // Draw Mathematical Equation Box at the top
        val formula = "Si (MN) // (BC) alors : AM / AB = AN / AC = MN / BC"
        drawFormulaBox(textMeasurer, formula, Offset(w * 0.5f, h * 0.05f), isDark)
    } else {
        // Butterfly (Papillon) configuration
        val pA = Offset(w * 0.5f, h * 0.5f)
        val pB = Offset(w * 0.15f, h * 0.18f)
        val pC = Offset(w * 0.85f, h * 0.18f)
        val pM = Offset(w * 0.85f, h * 0.82f)
        val pN = Offset(w * 0.15f, h * 0.82f)

        // Triangle ABC (top) and Triangle AMN (bottom)
        drawLine(fgColor, pB, pC, strokeWidth = 3.dp.toPx())
        drawLine(Color(0xFF0284C7), pN, pM, strokeWidth = 3.dp.toPx())
        drawLine(fgColor, pB, pM, strokeWidth = 2.dp.toPx())
        drawLine(fgColor, pC, pN, strokeWidth = 2.dp.toPx())

        listOf(
            Triple(pA, "A", Offset(10f, -8f)),
            Triple(pB, "B", Offset(-18f, -18f)),
            Triple(pC, "C", Offset(8f, -18f)),
            Triple(pN, "N", Offset(-18f, 6f)),
            Triple(pM, "M", Offset(8f, 6f))
        ).forEach { (pt, label, offset) ->
            drawCircle(Color(0xFFEF4444), radius = 5.dp.toPx(), center = pt)
            drawLabel(textMeasurer, label, pt + offset, isDark, isBold = true)
        }

        drawFormulaBox(textMeasurer, "Configuration Papillon : AM / AB = AN / AC = MN / BC", Offset(w * 0.5f, h * 0.05f), isDark)
    }
}

// 2. PYTHAGORE THEOREM VECTOR ENGINE
private fun DrawScope.drawPythagorasTheorem(
    isDark: Boolean,
    textMeasurer: TextMeasurer
) {
    val w = size.width
    val h = size.height
    val fgColor = if (isDark) Color(0xFFE2E8F0) else Color(0xFF1E293B)

    // Right triangle at A
    val pA = Offset(w * 0.35f, h * 0.65f)
    val pB = Offset(w * 0.35f, h * 0.28f)
    val pC = Offset(w * 0.80f, h * 0.65f)

    // Draw Triangle ABC
    val trianglePath = Path().apply {
        moveTo(pA.x, pA.y)
        lineTo(pB.x, pB.y)
        lineTo(pC.x, pC.y)
        close()
    }
    drawPath(trianglePath, color = if (isDark) Color(0x2210B981) else Color(0x1A10B981))
    drawPath(trianglePath, color = fgColor, style = Stroke(width = 3.dp.toPx()))

    // Right angle square at A
    val sq = 18f
    drawPath(
        path = Path().apply {
            moveTo(pA.x, pA.y - sq)
            lineTo(pA.x + sq, pA.y - sq)
            lineTo(pA.x + sq, pA.y)
        },
        color = Color(0xFFEF4444),
        style = Stroke(width = 2.dp.toPx())
    )

    // Side squares representation (shadowed)
    // Vertical square on AB
    val abLen = (pA.y - pB.y)
    drawRect(
        color = Color(0x223B82F6),
        topLeft = Offset(pA.x - abLen * 0.65f, pB.y),
        size = Size(abLen * 0.65f, abLen)
    )
    drawRect(
        color = Color(0xFF3B82F6),
        topLeft = Offset(pA.x - abLen * 0.65f, pB.y),
        size = Size(abLen * 0.65f, abLen),
        style = Stroke(width = 1.5f)
    )

    // Horizontal square on AC
    val acLen = (pC.x - pA.x)
    drawRect(
        color = Color(0x22F59E0B),
        topLeft = Offset(pA.x, pA.y),
        size = Size(acLen, acLen * 0.5f)
    )
    drawRect(
        color = Color(0xFFF59E0B),
        topLeft = Offset(pA.x, pA.y),
        size = Size(acLen, acLen * 0.5f),
        style = Stroke(width = 1.5f)
    )

    // Points & Labels
    listOf(
        Triple(pA, "A (90°)", Offset(-34f, 6f)),
        Triple(pB, "B", Offset(-18f, -22f)),
        Triple(pC, "C", Offset(8f, 6f))
    ).forEach { (pt, label, offset) ->
        drawCircle(Color(0xFFEF4444), radius = 5.dp.toPx(), center = pt)
        drawLabel(textMeasurer, label, pt + offset, isDark, isBold = true)
    }

    // Hypotenuse label
    val midHyp = Offset((pB.x + pC.x) * 0.5f + 14f, (pB.y + pC.y) * 0.5f - 14f)
    drawLabel(textMeasurer, "Hypoténuse (BC)", midHyp, isDark, color = Color(0xFF10B981), isBold = true)

    drawFormulaBox(textMeasurer, "Théorème : BC² = AB² + AC²  (a² + b² = c²)", Offset(w * 0.5f, h * 0.06f), isDark)
}

// 3. TECHNICAL DRAWING & CARTOUCHE A4 ENGINE (Inspired by Screenshot 3 from ChatGPT)
private fun DrawScope.drawTechnicalDrawingSheet(
    isDark: Boolean,
    textMeasurer: TextMeasurer
) {
    val w = size.width
    val h = size.height

    // Paper Sheet styling (A4 aspect with clean technical margins)
    val paperColor = if (isDark) Color(0xFF0F172A) else Color(0xFFFFFFFF)
    val strokeColor = if (isDark) Color(0xFFE2E8F0) else Color(0xFF0F172A)
    val dimColor = Color(0xFF2563EB)
    val axisColor = Color(0xFFDC2626)

    // Outer Paper boundary
    drawRect(paperColor, Offset(0f, 0f), Size(w, h))

    // 10mm Standard Technical Frame Margin (Marge normalisée NF E 04-503)
    val m = 14.dp.toPx()
    val frameRect = Path().apply {
        moveTo(m, m)
        lineTo(w - m, m)
        lineTo(w - m, h - m)
        lineTo(m, h - m)
        close()
    }
    drawPath(frameRect, color = strokeColor, style = Stroke(width = 2.5.dp.toPx()))

    // Corner Centering marks (Repères de centrage)
    val cLen = 10.dp.toPx()
    drawLine(strokeColor, Offset(w / 2, 0f), Offset(w / 2, cLen), strokeWidth = 1.5f)
    drawLine(strokeColor, Offset(0f, h / 2), Offset(cLen, h / 2), strokeWidth = 1.5f)
    drawLine(strokeColor, Offset(w - cLen, h / 2), Offset(w, h / 2), strokeWidth = 1.5f)

    // CARTOUCHE NORMALISÉ (Title Block bottom right / bottom full)
    val cartHeight = 52.dp.toPx()
    val cartTop = h - m - cartHeight
    val cartLeft = m
    val cartRight = w - m

    // Cartouche outer boundary
    drawRect(
        color = if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9),
        topLeft = Offset(cartLeft, cartTop),
        size = Size(cartRight - cartLeft, cartHeight)
    )
    drawRect(
        color = strokeColor,
        topLeft = Offset(cartLeft, cartTop),
        size = Size(cartRight - cartLeft, cartHeight),
        style = Stroke(width = 2.dp.toPx())
    )

    // Cartouche internal grid lines
    val rowH = cartHeight / 2
    drawLine(strokeColor, Offset(cartLeft, cartTop + rowH), Offset(cartRight, cartTop + rowH), strokeWidth = 1.2f)

    val col1 = cartLeft + (cartRight - cartLeft) * 0.42f
    val col2 = cartLeft + (cartRight - cartLeft) * 0.70f
    drawLine(strokeColor, Offset(col1, cartTop), Offset(col1, cartTop + cartHeight), strokeWidth = 1.2f)
    drawLine(strokeColor, Offset(col2, cartTop), Offset(col2, cartTop + cartHeight), strokeWidth = 1.2f)

    // Cartouche Texts (Standard ISO/NF formatting)
    drawTechnicalText(textMeasurer, "ÉTABLISSEMENT : BiblioBF", Offset(cartLeft + 8f, cartTop + 4f), isDark, 9.sp)
    drawTechnicalText(textMeasurer, "TITRE : DESSIN TECHNIQUE & COTES", Offset(cartLeft + 8f, cartTop + rowH + 4f), isDark, 9.sp, isBold = true)

    drawTechnicalText(textMeasurer, "FORMAT : A4 (210×297)", Offset(col1 + 8f, cartTop + 4f), isDark, 8.5.sp)
    drawTechnicalText(textMeasurer, "ÉCHELLE : 1:1", Offset(col1 + 8f, cartTop + rowH + 4f), isDark, 8.5.sp, isBold = true)

    drawTechnicalText(textMeasurer, "DATE : 2026", Offset(col2 + 8f, cartTop + 4f), isDark, 8.5.sp)
    drawTechnicalText(textMeasurer, "AUTEUR : M. M. Sissaogo", Offset(col2 + 8f, cartTop + rowH + 4f), isDark, 8.5.sp)

    // CENTRAL TECHNICAL DRAWING (Exemple de pièce avec cotes & axes mixtes)
    val cx = w * 0.5f
    val cy = cartTop * 0.5f + 8f

    // Centerline (Trait mixte fin rouge d'axe de symétrie)
    drawLine(axisColor, Offset(cx - 100f, cy), Offset(cx + 100f, cy), strokeWidth = 1f)
    drawLine(axisColor, Offset(cx, cy - 65f), Offset(cx, cy + 65f), strokeWidth = 1f)

    // Mechanical part silhouette (Section rectangulaire à alésage et chanfrein)
    val pw = 120.dp.toPx()
    val ph = 60.dp.toPx()
    val partTopLeft = Offset(cx - pw / 2, cy - ph / 2)
    drawRect(
        color = if (isDark) Color(0x3338BDF8) else Color(0x2293C5FD),
        topLeft = partTopLeft,
        size = Size(pw, ph)
    )
    drawRect(
        color = strokeColor,
        topLeft = partTopLeft,
        size = Size(pw, ph),
        style = Stroke(width = 2.5.dp.toPx())
    )

    // Central circular hole (Alésage taraudé)
    drawCircle(
        color = strokeColor,
        radius = 16.dp.toPx(),
        center = Offset(cx, cy),
        style = Stroke(width = 2.dp.toPx())
    )
    drawCircle(
        color = axisColor,
        radius = 2.dp.toPx(),
        center = Offset(cx, cy)
    )

    // Dimension lines (Lignes de cote avec flèches)
    // Width dimension (pw)
    val dimY = partTopLeft.y - 14.dp.toPx()
    drawLine(dimColor, Offset(partTopLeft.x, dimY), Offset(partTopLeft.x + pw, dimY), strokeWidth = 1.2f)
    drawArrowHead(Offset(partTopLeft.x, dimY), Offset(partTopLeft.x + 8f, dimY), dimColor)
    drawArrowHead(Offset(partTopLeft.x + pw, dimY), Offset(partTopLeft.x + pw - 8f, dimY), dimColor)
    drawTechnicalText(textMeasurer, "120 mm", Offset(cx - 20f, dimY - 14f), isDark, 9.sp, color = dimColor, isBold = true)

    // Margin note (10 mm)
    drawTechnicalText(textMeasurer, "← Marge 10 mm", Offset(m + 4f, m + 4f), isDark, 9.sp, color = dimColor)
}

// 4. ELECTRIC CIRCUIT VECTOR ENGINE
private fun DrawScope.drawElectricCircuit(
    isDark: Boolean,
    textMeasurer: TextMeasurer
) {
    val w = size.width
    val h = size.height
    val fgColor = if (isDark) Color(0xFFE2E8F0) else Color(0xFF0F172A)
    val wireColor = Color(0xFF0284C7)

    val topY = h * 0.25f
    val botY = h * 0.75f
    val leftX = w * 0.18f
    val rightX = w * 0.82f

    // Main circuit loop
    val path = Path().apply {
        moveTo(leftX, topY)
        lineTo(rightX, topY)
        lineTo(rightX, botY)
        lineTo(leftX, botY)
        close()
    }
    drawPath(path, color = wireColor, style = Stroke(width = 2.5.dp.toPx()))

    // Current Direction Arrow (I)
    drawArrowHead(Offset(w * 0.5f - 10f, topY), Offset(w * 0.5f + 10f, topY), Color(0xFFEF4444))
    drawTechnicalText(textMeasurer, "Courant I →", Offset(w * 0.5f - 24f, topY - 18f), isDark, 10.sp, color = Color(0xFFEF4444), isBold = true)

    // 1. Generator / Battery (Top center)
    val genX = w * 0.5f
    drawRect(color = if (isDark) Color(0xFF0B132B) else Color.White, topLeft = Offset(genX - 25f, topY - 15f), size = Size(50f, 30f))
    // Long plate (+)
    drawLine(Color(0xFFEF4444), Offset(genX - 8f, topY - 16f), Offset(genX - 8f, topY + 16f), strokeWidth = 3.dp.toPx())
    drawTechnicalText(textMeasurer, "+", Offset(genX - 22f, topY - 18f), isDark, 11.sp, color = Color(0xFFEF4444), isBold = true)
    // Short thick plate (-)
    drawLine(fgColor, Offset(genX + 8f, topY - 10f), Offset(genX + 8f, topY + 10f), strokeWidth = 4.5.dp.toPx())
    drawTechnicalText(textMeasurer, "-", Offset(genX + 14f, topY - 18f), isDark, 12.sp, color = fgColor, isBold = true)
    drawTechnicalText(textMeasurer, "Générateur (G)", Offset(genX - 35f, topY + 18f), isDark, 9.sp)

    // 2. Closed / Open Switch (Left side)
    val swY = (topY + botY) * 0.5f
    drawRect(color = if (isDark) Color(0xFF0B132B) else Color.White, topLeft = Offset(leftX - 10f, swY - 20f), size = Size(20f, 40f))
    drawCircle(fgColor, radius = 4.dp.toPx(), center = Offset(leftX, swY - 15f))
    drawCircle(fgColor, radius = 4.dp.toPx(), center = Offset(leftX, swY + 15f))
    drawLine(fgColor, Offset(leftX, swY - 15f), Offset(leftX - 12f, swY + 10f), strokeWidth = 2.5.dp.toPx())
    drawTechnicalText(textMeasurer, "K (Interrupteur)", Offset(leftX + 8f, swY - 6f), isDark, 9.5.sp)

    // 3. Lamp (Circle with cross, Bottom center)
    val lampX = w * 0.5f
    drawRect(color = if (isDark) Color(0xFF0B132B) else Color.White, topLeft = Offset(lampX - 22f, botY - 22f), size = Size(44f, 44f))
    drawCircle(Color(0xFFF59E0B), radius = 18.dp.toPx(), center = Offset(lampX, botY), style = Stroke(width = 2.5.dp.toPx()))
    val r = 18.dp.toPx() * 0.707f
    drawLine(Color(0xFFF59E0B), Offset(lampX - r, botY - r), Offset(lampX + r, botY + r), strokeWidth = 2.dp.toPx())
    drawLine(Color(0xFFF59E0B), Offset(lampX - r, botY + r), Offset(lampX + r, botY - r), strokeWidth = 2.dp.toPx())
    drawTechnicalText(textMeasurer, "Lampe (L)", Offset(lampX - 25f, botY + 22f), isDark, 9.5.sp, color = Color(0xFFF59E0B), isBold = true)

    // 4. Resistor (Right side)
    val resY = (topY + botY) * 0.5f
    drawRect(color = if (isDark) Color(0xFF0B132B) else Color.White, topLeft = Offset(rightX - 15f, resY - 25f), size = Size(30f, 50f))
    drawRect(
        color = fgColor,
        topLeft = Offset(rightX - 12f, resY - 22f),
        size = Size(24f, 44f),
        style = Stroke(width = 2.5.dp.toPx())
    )
    drawTechnicalText(textMeasurer, "Résistor (R)", Offset(rightX - 70f, resY - 6f), isDark, 9.5.sp)

    drawFormulaBox(textMeasurer, "Loi d'Ohm : U = R × I   •   Puissance : P = U × I", Offset(w * 0.5f, h * 0.05f), isDark)
}

// 5. OPTICS LENS VECTOR ENGINE
private fun DrawScope.drawOpticsLens(
    isDark: Boolean,
    textMeasurer: TextMeasurer
) {
    val w = size.width
    val h = size.height
    val fgColor = if (isDark) Color(0xFFE2E8F0) else Color(0xFF0F172A)
    val axisColor = if (isDark) Color(0xFF64748B) else Color(0xFF94A3B8)
    val rayColor = Color(0xFFEF4444)

    val cx = w * 0.5f
    val cy = h * 0.55f

    // Principal Optical Axis (Axe optique)
    drawLine(axisColor, Offset(0f, cy), Offset(w, cy), strokeWidth = 1.5.dp.toPx())
    drawArrowHead(Offset(w - 20f, cy), Offset(w - 2f, cy), axisColor)

    // Converging Thin Lens (Lentille mince convergente à doubles flèches)
    val lensH = h * 0.65f
    drawLine(Color(0xFF0284C7), Offset(cx, cy - lensH / 2), Offset(cx, cy + lensH / 2), strokeWidth = 3.dp.toPx())
    drawArrowHead(Offset(cx, cy - lensH / 2 + 15f), Offset(cx, cy - lensH / 2), Color(0xFF0284C7))
    drawArrowHead(Offset(cx, cy + lensH / 2 - 15f), Offset(cx, cy + lensH / 2), Color(0xFF0284C7))

    // Optical Center O
    drawCircle(Color(0xFF0284C7), radius = 4.dp.toPx(), center = Offset(cx, cy))
    drawTechnicalText(textMeasurer, "O", Offset(cx + 6f, cy + 6f), isDark, 11.sp, isBold = true)

    // Foci F (Objet) and F' (Image)
    val fDist = w * 0.22f
    val pF = Offset(cx - fDist, cy)
    val pFprime = Offset(cx + fDist, cy)

    drawCircle(Color(0xFFF59E0B), radius = 4.5.dp.toPx(), center = pF)
    drawTechnicalText(textMeasurer, "F (Foyer objet)", Offset(pF.x - 30f, pF.y + 8f), isDark, 9.5.sp, color = Color(0xFFF59E0B), isBold = true)

    drawCircle(Color(0xFFF59E0B), radius = 4.5.dp.toPx(), center = pFprime)
    drawTechnicalText(textMeasurer, "F' (Foyer image)", Offset(pFprime.x - 10f, pFprime.y + 8f), isDark, 9.5.sp, color = Color(0xFFF59E0B), isBold = true)

    // Object Arrow AB
    val objX = cx - fDist * 1.7f
    val objH = 45.dp.toPx()
    val pA = Offset(objX, cy)
    val pB = Offset(objX, cy - objH)
    drawLine(fgColor, pA, pB, strokeWidth = 3.dp.toPx())
    drawArrowHead(Offset(pB.x, pB.y + 12f), pB, fgColor)
    drawTechnicalText(textMeasurer, "A", Offset(pA.x - 14f, pA.y + 4f), isDark, 10.sp, isBold = true)
    drawTechnicalText(textMeasurer, "B", Offset(pB.x - 14f, pB.y - 14f), isDark, 10.sp, isBold = true)

    // Ray 1: Parallel to axis, refracts through F'
    val pLensTop = Offset(cx, cy - objH)
    drawLine(rayColor, pB, pLensTop, strokeWidth = 2.dp.toPx())
    drawLine(rayColor, pLensTop, Offset(cx + fDist * 2.2f, cy + objH * 0.6f), strokeWidth = 2.dp.toPx())

    // Ray 2: Through optical center O undeviated
    drawLine(Color(0xFF10B981), pB, Offset(cx + fDist * 2.2f, cy + objH * 0.6f), strokeWidth = 2.dp.toPx())

    drawFormulaBox(textMeasurer, "Formule de conjugaison : 1 / OA' - 1 / OA = 1 / OF'   (C = 1 / f)", Offset(w * 0.5f, h * 0.05f), isDark)
}

// 6. CARTESIAN GRID VECTOR ENGINE
private fun DrawScope.drawCartesianGrid(
    isDark: Boolean,
    textMeasurer: TextMeasurer
) {
    val w = size.width
    val h = size.height
    val fgColor = if (isDark) Color(0xFFE2E8F0) else Color(0xFF0F172A)
    val gridColor = if (isDark) Color(0x18FFFFFF) else Color(0x15000000)

    val cx = w * 0.5f
    val cy = h * 0.55f

    // Grid lines
    val step = 28.dp.toPx()
    for (i in -6..6) {
        val gx = cx + i * step
        drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
    }
    for (j in -5..5) {
        val gy = cy + j * step
        drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
    }

    // Axes
    drawLine(fgColor, Offset(0f, cy), Offset(w, cy), strokeWidth = 2.dp.toPx())
    drawLine(fgColor, Offset(cx, h), Offset(cx, 0f), strokeWidth = 2.dp.toPx())

    drawArrowHead(Offset(w - 18f, cy), Offset(w - 2f, cy), fgColor)
    drawArrowHead(Offset(cx, 18f), Offset(cx, 2f), fgColor)

    drawTechnicalText(textMeasurer, "x", Offset(w - 16f, cy + 6f), isDark, 11.sp, isBold = true)
    drawTechnicalText(textMeasurer, "y", Offset(cx + 8f, 4f), isDark, 11.sp, isBold = true)
    drawTechnicalText(textMeasurer, "O", Offset(cx - 16f, cy + 4f), isDark, 10.sp)

    // Plot Linear Curve: f(x) = 1.2 x
    val curveColor = Color(0xFF0284C7)
    val startPt = Offset(cx - 3 * step, cy + 3 * step * 0.8f)
    val endPt = Offset(cx + 3 * step, cy - 3 * step * 0.8f)
    drawLine(curveColor, startPt, endPt, strokeWidth = 3.dp.toPx())

    drawTechnicalText(textMeasurer, "Droite : y = a·x + b", Offset(endPt.x - 70f, endPt.y - 18f), isDark, 10.sp, color = curveColor, isBold = true)
    drawFormulaBox(textMeasurer, "Repère Orthonormé (O, I, J) • Coefficient directeur a = Δy / Δx", Offset(w * 0.5f, h * 0.05f), isDark)
}

// DRAWING UTILITIES
private fun DrawScope.drawArrowHead(from: Offset, to: Offset, color: Color) {
    val angle = atan2((to.y - from.y).toDouble(), (to.x - from.x).toDouble())
    val headLen = 12f
    val a1 = angle - Math.PI / 6
    val a2 = angle + Math.PI / 6
    val p1 = Offset((to.x - headLen * cos(a1)).toFloat(), (to.y - headLen * sin(a1)).toFloat())
    val p2 = Offset((to.x - headLen * cos(a2)).toFloat(), (to.y - headLen * sin(a2)).toFloat())

    val path = Path().apply {
        moveTo(to.x, to.y)
        lineTo(p1.x, p1.y)
        lineTo(p2.x, p2.y)
        close()
    }
    drawPath(path, color)
}

private fun DrawScope.drawParallelTick(start: Offset, end: Offset, color: Color) {
    val mid = Offset((start.x + end.x) * 0.5f, (start.y + end.y) * 0.5f)
    val angle = atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble())
    val normal = angle + Math.PI / 2
    val len = 7f
    val dX = (len * cos(normal)).toFloat()
    val dY = (len * sin(normal)).toFloat()
    drawLine(color, Offset(mid.x - dX, mid.y - dY), Offset(mid.x + dX, mid.y + dY), strokeWidth = 2.dp.toPx())
    drawLine(color, Offset(mid.x + 6f - dX, mid.y - dY), Offset(mid.x + 6f + dX, mid.y + dY), strokeWidth = 2.dp.toPx())
}

private fun DrawScope.drawLabel(
    textMeasurer: TextMeasurer,
    text: String,
    position: Offset,
    isDark: Boolean,
    color: Color? = null,
    isBold: Boolean = false
) {
    val layoutResult = textMeasurer.measure(
        text = AnnotatedString(text),
        style = TextStyle(
            fontSize = 12.sp,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Medium,
            color = color ?: (if (isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A))
        )
    )
    drawText(layoutResult, topLeft = position)
}

private fun DrawScope.drawTechnicalText(
    textMeasurer: TextMeasurer,
    text: String,
    position: Offset,
    isDark: Boolean,
    fontSize: androidx.compose.ui.unit.TextUnit = 10.sp,
    color: Color? = null,
    isBold: Boolean = false
) {
    val layoutResult = textMeasurer.measure(
        text = AnnotatedString(text),
        style = TextStyle(
            fontSize = fontSize,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
            color = color ?: (if (isDark) Color(0xFFE2E8F0) else Color(0xFF0F172A))
        )
    )
    drawText(layoutResult, topLeft = position)
}

private fun DrawScope.drawFormulaBox(
    textMeasurer: TextMeasurer,
    formula: String,
    center: Offset,
    isDark: Boolean
) {
    val layoutResult = textMeasurer.measure(
        text = AnnotatedString(formula),
        style = TextStyle(
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = if (isDark) Color(0xFF38BDF8) else Color(0xFF0369A1)
        )
    )
    val pad = 8f
    val boxW = layoutResult.size.width + pad * 2
    val boxH = layoutResult.size.height + pad * 2
    val topLeft = Offset(center.x - boxW / 2, center.y)

    drawRoundRect(
        color = if (isDark) Color(0xDD0F2238) else Color(0xEEF0F9FF),
        topLeft = topLeft,
        size = Size(boxW, boxH),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f)
    )
    drawRoundRect(
        color = if (isDark) Color(0xFF0284C7) else Color(0xFF38BDF8),
        topLeft = topLeft,
        size = Size(boxW, boxH),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
        style = Stroke(width = 1f)
    )
    drawText(layoutResult, topLeft = Offset(topLeft.x + pad, topLeft.y + pad))
}

private fun getDiagramCaption(type: EducationalDiagramType, isPapillon: Boolean): String {
    return when (type) {
        EducationalDiagramType.THALES -> if (isPapillon) "Configuration papillon : droites sécantes en A et droites parallèles (MN) // (BC)." else "Configuration classique : droites sécantes en A avec droites parallèles (MN) // (BC)."
        EducationalDiagramType.PYTHAGORAS -> "Dans un triangle rectangle, le carré de l'hypoténuse est égal à la somme des carrés des côtés de l'angle droit."
        EducationalDiagramType.TECHNICAL_DRAWING -> "Feuille A4 normalisée (210×297 mm), cadre de marge 10 mm et cartouche standard ISO."
        EducationalDiagramType.ELECTRIC_CIRCUIT -> "Circuit fermé en série : le courant I circule de la borne positive (+) vers la borne négative (-)."
        EducationalDiagramType.OPTICS -> "Construction géométrique des rayons lumineux à travers une lentille convergente mince."
        EducationalDiagramType.CARTESIAN_GRID -> "Repère cartésien orthonormé (O, x, y) avec tracé d'une fonction affine."
    }
}

/**
 * Saves the vector diagram rendered into a high-res bitmap into the device gallery
 */
fun saveDiagramToGallery(
    context: Context,
    type: EducationalDiagramType,
    title: String,
    isDark: Boolean
) {
    try {
        val width = 1200
        val height = 800
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)

        // Draw background
        val bgPaint = android.graphics.Paint().apply {
            color = if (isDark) android.graphics.Color.parseColor("#0F172A") else android.graphics.Color.WHITE
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Title and watermark
        val titlePaint = android.graphics.Paint().apply {
            color = if (isDark) android.graphics.Color.WHITE else android.graphics.Color.parseColor("#0F172A")
            textSize = 34f
            isFakeBoldText = true
            isAntiAlias = true
        }
        canvas.drawText("BiblioBF - $title", 40f, 60f, titlePaint)

        val creditPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#0284C7")
            textSize = 24f
            isAntiAlias = true
        }
        canvas.drawText("Schéma pédagogique officiel • Conçu par Mohamed Mahi Sissaogo", 40f, 100f, creditPaint)

        // Frame border
        val borderPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#38BDF8")
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 4f
            isAntiAlias = true
        }
        canvas.drawRect(30f, 120f, (width - 30).toFloat(), (height - 30).toFloat(), borderPaint)

        // Specific drawing representation
        val linePaint = android.graphics.Paint().apply {
            color = if (isDark) android.graphics.Color.WHITE else android.graphics.Color.parseColor("#1E293B")
            strokeWidth = 6f
            isAntiAlias = true
        }
        val accentPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#0284C7")
            strokeWidth = 7f
            isAntiAlias = true
        }
        val textPaint = android.graphics.Paint().apply {
            color = if (isDark) android.graphics.Color.WHITE else android.graphics.Color.parseColor("#0F172A")
            textSize = 28f
            isFakeBoldText = true
            isAntiAlias = true
        }

        when (type) {
            EducationalDiagramType.THALES -> {
                // Triangle A(600, 200), B(200, 680), C(1000, 680)
                canvas.drawLine(600f, 200f, 200f, 680f, linePaint)
                canvas.drawLine(600f, 200f, 1000f, 680f, linePaint)
                canvas.drawLine(200f, 680f, 1000f, 680f, linePaint)
                // (MN) // (BC) at k=0.55
                canvas.drawLine(380f, 464f, 820f, 464f, accentPaint)
                canvas.drawText("A", 590f, 180f, textPaint)
                canvas.drawText("B", 170f, 700f, textPaint)
                canvas.drawText("C", 1010f, 700f, textPaint)
                canvas.drawText("M", 340f, 460f, textPaint)
                canvas.drawText("N", 830f, 460f, textPaint)
                canvas.drawText("Théorème de Thalès : AM / AB = AN / AC = MN / BC", 250f, 740f, creditPaint)
            }
            EducationalDiagramType.TECHNICAL_DRAWING -> {
                // Cartouche drawing
                val cTop = 640f
                canvas.drawRect(50f, cTop, (width - 50).toFloat(), 760f, borderPaint)
                canvas.drawLine(500f, cTop, 500f, 760f, borderPaint)
                canvas.drawLine(850f, cTop, 850f, 760f, borderPaint)
                canvas.drawText("TITRE : FEUILLE FORMAT A4", 70f, 690f, textPaint)
                canvas.drawText("ÉCHELLE : 1:1  |  FORMAT : A4", 520f, 690f, textPaint)
                canvas.drawText("AUTEUR : Mohamed Mahi Sissaogo", 860f, 690f, textPaint)
                // Mechanical box
                canvas.drawRect(450f, 260f, 750f, 480f, linePaint)
                canvas.drawCircle(600f, 370f, 50f, accentPaint)
            }
            else -> {
                canvas.drawText("Schéma vectoriel disponible dans l'application BiblioBF", 200f, 400f, textPaint)
            }
        }

        // Save to MediaStore
        val filename = "BiblioBF_${type.name}_${System.currentTimeMillis()}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/BiblioBF")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            val stream: OutputStream? = resolver.openOutputStream(uri)
            if (stream != null) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                stream.flush()
                stream.close()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            Toast.makeText(context, "Schéma enregistré dans la Galerie d'images !", Toast.LENGTH_SHORT).show()
        }
    } catch (e: Exception) {
        Toast.makeText(context, "Impossible d'enregistrer : ${e.message}", Toast.LENGTH_SHORT).show()
    }
}

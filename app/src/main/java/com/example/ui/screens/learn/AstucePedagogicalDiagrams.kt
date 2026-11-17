package com.example.ui.screens.learn

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ThemeState

/**
 * Schémas et comparatifs pédagogiques vectoriels intégrés dans les étapes des 36 astuces.
 * Hauteur compacte (~135–155.dp) pour enrichir la lecture mobile sans occuper tout l'écran.
 */
@Composable
fun AstuceDiagramCard(
    diagramKey: String,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isDark = ThemeState.isDarkMode
    val cardBg = if (isDark) Color(0xFF162133) else Color(0xFFF0F9FF)
    val borderCol = if (isDark) Color(0xFF2B3D5B) else Color(0xFFBAE6FD)
    val titleCol = if (isDark) Color(0xFFE2E8F0) else Color(0xFF0F172A)
    val subCol = if (isDark) Color(0xFF94A3B8) else Color(0xFF475569)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        modifier = modifier
            .border(1.dp, borderCol, RoundedCornerShape(16.dp))
    ) {
        if (compact) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = diagramKey.replace("_", " ").replaceFirstChar { it.uppercase() },
                    color = titleCol,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )
            }
            return@Surface
        }

        when (diagramKey) {
            "pomodoro_cycle" -> PomodoroDiagram(titleCol, subCol, isDark)
            "memory_spacing_curve", "same_day_recall" -> MemoryCurveDiagram(diagramKey == "same_day_recall", titleCol, subCol, isDark)
            "fiche_vs_course" -> SplitComparisonDiagram(
                leftTitle = "À éviter : Cours recopié",
                leftLines = listOf("Longs paragraphes serrés", "Tout est surligné en fluo", "Aucun exemple chiffré"),
                rightTitle = "Réussi : Fiche structurée",
                rightLines = listOf("Titres & mots-clés courts", "Formules encadrées", "1 exemple + 1 schéma"),
                titleCol = titleCol,
                subCol = subCol,
                isDark = isDark
            )
            "desk_tidy_checklist" -> SplitComparisonDiagram(
                leftTitle = "Bureau encombré",
                leftLines = listOf("Téléphone devant les yeux", "Brouillons et miettes", "Lumière faible le soir"),
                rightTitle = "Espace optimal",
                rightLines = listOf("1 cahier + trousse prête", "Chaise droite, table nette", "Éclairage clair sans ombre"),
                titleCol = titleCol,
                subCol = subCol,
                isDark = isDark
            )
            "phone_focus_split" -> SplitComparisonDiagram(
                leftTitle = "Téléphone à côté",
                leftLines = listOf("Alertes toutes les 4 min", "Concentration cassée", "2 h pour peu de progrès"),
                rightTitle = "Téléphone éloigné",
                rightLines = listOf("Mode Ne pas déranger actif", "Esprit calme et continu", "Même travail fini en 45 min"),
                titleCol = titleCol,
                subCol = subCol,
                isDark = isDark
            )
            "drawing_a4_cartouche" -> DrawingA4CartoucheDiagram(titleCol, subCol, isDark)
            "electrotech_ohms_power" -> ElectrotechCircuitDiagram(titleCol, subCol, isDark)
            "writing_lines_posture" -> WritingLinesDiagram(titleCol, subCol, isDark)
            "multiplication_grid_tricks" -> MultiplicationTricksDiagram(titleCol, subCol, isDark)
            "weekly_planner_grid" -> WeeklyPlannerDiagram(titleCol, subCol, isDark)
            else -> GenericProcessFlowDiagram(diagramKey, titleCol, subCol, isDark)
        }
    }
}

@Composable
private fun PomodoroDiagram(titleCol: Color, subCol: Color, isDark: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = "Rythme d'un cycle complet (4 blocs)",
            color = titleCol,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Canvas(modifier = Modifier.size(64.dp)) {
                val radius = size.minDimension / 2f - 4.dp.toPx()
                val center = Offset(size.width / 2f, size.height / 2f)
                drawCircle(
                    color = if (isDark) Color(0xFF1E293B) else Color.White,
                    radius = radius,
                    center = center
                )
                drawArc(
                    color = Color(0xFFEF4444),
                    startAngle = -90f,
                    sweepAngle = 210f,
                    useCenter = true,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2, radius * 2)
                )
                drawArc(
                    color = Color(0xFF10B981),
                    startAngle = 120f,
                    sweepAngle = 45f,
                    useCenter = true,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2, radius * 2)
                )
                drawCircle(
                    color = titleCol,
                    radius = radius,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StepPill("25 min Effort", Color(0xFFEF4444), Modifier.weight(1f))
                    StepPill("5 min Pause", Color(0xFF10B981), Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StepPill("× 4 Cycles", Color(0xFF0284C7), Modifier.weight(1f))
                    StepPill("20 min Repos", Color(0xFF7C3AED), Modifier.weight(1f))
                }
                Text(
                    text = "Primaire : 15 min • Collège/BEP : 25 min • Lycée : 30–40 min",
                    color = subCol,
                    fontSize = 10.5.sp
                )
            }
        }
    }
}

@Composable
private fun MemoryCurveDiagram(isSameDay: Boolean, titleCol: Color, subCol: Color, isDark: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = if (isSameDay) "Effet de la relecture le soir même (15 min)" else "Courbe d'oubli vs Répétition espacée",
            color = titleCol,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
        ) {
            val w = size.width
            val h = size.height
            // Axes
            drawLine(subCol.copy(alpha = 0.5f), Offset(12f, h - 10f), Offset(w - 8f, h - 10f), 2f)
            drawLine(subCol.copy(alpha = 0.5f), Offset(12f, 8f), Offset(12f, h - 10f), 2f)

            // Decay without revision (coral dashed feel)
            val forgetPath = Path().apply {
                moveTo(16f, 16f)
                cubicTo(w * 0.25f, h * 0.65f, w * 0.5f, h * 0.8f, w - 16f, h * 0.85f)
            }
            drawPath(forgetPath, color = Color(0xFFEF4444).copy(alpha = 0.7f), style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))

            // Spaced recall boosts (sky blue/teal)
            val recallPath = Path().apply {
                moveTo(16f, 16f)
                lineTo(w * 0.22f, h * 0.34f)
                lineTo(w * 0.24f, 14f)
                lineTo(w * 0.48f, h * 0.30f)
                lineTo(w * 0.50f, 14f)
                lineTo(w * 0.76f, h * 0.24f)
                lineTo(w * 0.78f, 14f)
                lineTo(w - 16f, h * 0.18f)
            }
            drawPath(recallPath, color = Color(0xFF0284C7), style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round))

            listOf(w * 0.24f, w * 0.50f, w * 0.78f).forEach { x ->
                drawCircle(Color(0xFF10B981), radius = 5.dp.toPx(), center = Offset(x, 14f))
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Cours (J0)", color = subCol, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            Text("Soir / J+1", color = Color(0xFF0284C7), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("Rappel J+3", color = Color(0xFF0284C7), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("Acquis J+7", color = Color(0xFF10B981), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SplitComparisonDiagram(
    leftTitle: String,
    leftLines: List<String>,
    rightTitle: String,
    rightLines: List<String>,
    titleCol: Color,
    subCol: Color,
    isDark: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (isDark) Color(0xFF311B24) else Color(0xFFFEF2F2),
            modifier = Modifier.weight(1f)
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(leftTitle, color = Color(0xFFDC2626), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                leftLines.forEach { line ->
                    Text("✗ $line", color = titleCol, fontSize = 10.5.sp, lineHeight = 14.sp)
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (isDark) Color(0xFF122C26) else Color(0xFFECFDF5),
            modifier = Modifier.weight(1f)
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(rightTitle, color = Color(0xFF059669), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                rightLines.forEach { line ->
                    Text("✓ $line", color = titleCol, fontSize = 10.5.sp, lineHeight = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun DrawingA4CartoucheDiagram(titleCol: Color, subCol: Color, isDark: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // A4 Frame & Bottom-Right Cartouche Canvas
        Canvas(
            modifier = Modifier
                .width(126.dp)
                .height(92.dp)
        ) {
            // Sheet
            drawRoundRect(
                color = Color.White,
                cornerRadius = CornerRadius(6f, 6f),
                size = size
            )
            // Outer edge
            drawRect(color = Color(0xFF94A3B8), style = Stroke(width = 1.5f))
            // 10mm normalized inner frame
            val m = 10.dp.toPx()
            drawRect(
                color = Color(0xFF0F172A),
                topLeft = Offset(m, m),
                size = Size(size.width - m * 2, size.height - m * 2),
                style = Stroke(width = 2.dp.toPx())
            )
            // Piece view sketch
            drawRect(
                color = Color(0xFF0284C7),
                topLeft = Offset(m + 10.dp.toPx(), m + 8.dp.toPx()),
                size = Size(44.dp.toPx(), 26.dp.toPx()),
                style = Stroke(width = 1.8.dp.toPx())
            )
            // Symmetry axis (dash-dot feel)
            drawLine(
                color = Color(0xFFEF4444),
                start = Offset(m + 4.dp.toPx(), m + 21.dp.toPx()),
                end = Offset(m + 60.dp.toPx(), m + 21.dp.toPx()),
                strokeWidth = 1.2.dp.toPx()
            )
            // Cartouche bottom-right
            val cw = 48.dp.toPx()
            val ch = 22.dp.toPx()
            val cx = size.width - m - cw
            val cy = size.height - m - ch
            drawRect(
                color = Color(0xFFFEF3C7),
                topLeft = Offset(cx, cy),
                size = Size(cw, ch)
            )
            drawRect(
                color = Color(0xFF0F172A),
                topLeft = Offset(cx, cy),
                size = Size(cw, ch),
                style = Stroke(width = 1.8.dp.toPx())
            )
            drawLine(Color(0xFF0F172A), Offset(cx, cy + ch / 2), Offset(cx + cw, cy + ch / 2), 1.dp.toPx())
            drawLine(Color(0xFF0F172A), Offset(cx + cw / 2, cy + ch / 2), Offset(cx + cw / 2, cy + ch), 1.dp.toPx())
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Norme Feuille A4 (210 × 297 mm)", color = titleCol, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text("• Cadre tracé en trait fort à 10 mm des bords", color = subCol, fontSize = 10.5.sp)
            Text("• Cartouche en bas à droite : Titre, Échelle, Date, Nom", color = subCol, fontSize = 10.5.sp)
            Text("• Trait fort = arête vue • Trait fin = cote / axe", color = Color(0xFF0284C7), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ElectrotechCircuitDiagram(titleCol: Color, subCol: Color, isDark: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Canvas(
            modifier = Modifier
                .width(124.dp)
                .height(88.dp)
        ) {
            val left = 16.dp.toPx()
            val right = size.width - 14.dp.toPx()
            val top = 16.dp.toPx()
            val bottom = size.height - 16.dp.toPx()
            val wireCol = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)

            // Circuit loop
            drawRect(
                color = wireCol,
                topLeft = Offset(left, top),
                size = Size(right - left, bottom - top),
                style = Stroke(width = 2.dp.toPx())
            )
            // Generator circle (left)
            drawCircle(Color(0xFFFEF3C7), radius = 12.dp.toPx(), center = Offset(left, (top + bottom) / 2))
            drawCircle(Color(0xFFD97706), radius = 12.dp.toPx(), center = Offset(left, (top + bottom) / 2), style = Stroke(2.dp.toPx()))
            // Resistor R rectangle (top)
            val rx = (left + right) / 2 - 16.dp.toPx()
            drawRect(Color.White, topLeft = Offset(rx, top - 7.dp.toPx()), size = Size(32.dp.toPx(), 14.dp.toPx()))
            drawRect(Color(0xFF0F172A), topLeft = Offset(rx, top - 7.dp.toPx()), size = Size(32.dp.toPx(), 14.dp.toPx()), style = Stroke(2.dp.toPx()))
            // Current arrow I
            drawLine(Color(0xFFEF4444), Offset(left + 16.dp.toPx(), top - 11.dp.toPx()), Offset(left + 36.dp.toPx(), top - 11.dp.toPx()), 2.dp.toPx())
            // Voltmeter parallel at bottom
            drawCircle(Color(0xFFDCFCE7), radius = 10.dp.toPx(), center = Offset((left + right) / 2, bottom))
            drawCircle(Color(0xFF16A34A), radius = 10.dp.toPx(), center = Offset((left + right) / 2, bottom), style = Stroke(2.dp.toPx()))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Lois fondamentales exactes", color = titleCol, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text("• Loi d'Ohm : U = R × I  (V = Ω × A)", color = titleCol, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text("• Puissance : P = U × I  (W = V × A)", color = titleCol, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text("• Toujours convertir mA → A et kΩ → Ω !", color = Color(0xFFD97706), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun WritingLinesDiagram(titleCol: Color, subCol: Color, isDark: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Repères d'écriture sur lignes et 3 réflexes anti-fautes", color = titleCol, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = Color.White,
            modifier = Modifier.fillMaxWidth()
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                val h = size.height
                // Ruled lines
                drawLine(Color(0xFFCBD5E1), Offset(0f, h * 0.22f), Offset(size.width, h * 0.22f), 1.5f)
                drawLine(Color(0xFFCBD5E1), Offset(0f, h * 0.45f), Offset(size.width, h * 0.45f), 1.5f)
                drawLine(Color(0xFF2563EB), Offset(0f, h * 0.72f), Offset(size.width, h * 0.72f), 2.5f)
                drawLine(Color(0xFFCBD5E1), Offset(0f, h * 0.94f), Offset(size.width, h * 0.94f), 1.5f)
                // Clean cursive wave sitting on main blue line
                val p = Path().apply {
                    moveTo(16f, h * 0.72f)
                    for (i in 0 until 8) {
                        val x = 16f + i * 32f
                        quadraticTo(x + 8f, h * 0.42f, x + 16f, h * 0.72f)
                        quadraticTo(x + 24f, h * 0.48f, x + 32f, h * 0.72f)
                    }
                }
                drawPath(p, Color(0xFF1E3A8A), style = Stroke(width = 2.4f, cap = StrokeCap.Round))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StepPill("1. Majuscule & Point", Color(0xFF0284C7), Modifier.weight(1f))
            StepPill("2. Accords pluriel (s/x)", Color(0xFF16A34A), Modifier.weight(1f))
            StepPill("3. Verbe & Sujet", Color(0xFF7C3AED), Modifier.weight(1f))
        }
    }
}

@Composable
private fun MultiplicationTricksDiagram(titleCol: Color, subCol: Color, isDark: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Astuces qui divisent l'effort par deux", color = titleCol, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isDark) Color(0xFF1E293B) else Color.White,
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(9.dp)) {
                    Text("3 × 4 = 4 × 3 = 12", color = Color(0xFF16A34A), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    Text("L'ordre ne change rien !", color = subCol, fontSize = 10.sp)
                }
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isDark) Color(0xFF1E293B) else Color.White,
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(9.dp)) {
                    Text("×2 = double • ×5 = 0 ou 5", color = Color(0xFF0284C7), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("×10 = ajoute un 0 à droite", color = subCol, fontSize = 10.sp)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StepPill("Lundi : lire dans l'ordre", Color(0xFF0284C7), Modifier.weight(1f))
            StepPill("Mercredi : cartes mélangées", Color(0xFFD97706), Modifier.weight(1f))
        }
    }
}

@Composable
private fun WeeklyPlannerDiagram(titleCol: Color, subCol: Color, isDark: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Structure d'une journée équilibrée après l'école", color = titleCol, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            StepPill("Repos & Tâches", Color(0xFF0D9488), Modifier.weight(1f))
            StepPill("Devoirs ciblés", Color(0xFF0284C7), Modifier.weight(1f))
            StepPill("Pause / Sport", Color(0xFFEA580C), Modifier.weight(1f))
            StepPill("Sac + Sommeil", Color(0xFF4F46E5), Modifier.weight(1f))
        }
        Text(
            text = "Garde toujours 1 créneau libre le mercredi ou samedi pour absorber les imprévus.",
            color = subCol,
            fontSize = 10.5.sp
        )
    }
}

@Composable
private fun GenericProcessFlowDiagram(diagramKey: String, titleCol: Color, subCol: Color, isDark: Boolean) {
    val spec = resolveProcessSpec(diagramKey)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(spec.heading, color = titleCol, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            spec.steps.forEachIndexed { idx, label ->
                val col = when (idx) {
                    0 -> Color(0xFF0284C7)
                    1 -> Color(0xFF0D9488)
                    2 -> Color(0xFFD97706)
                    else -> Color(0xFF16A34A)
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isDark) col.copy(alpha = 0.22f) else col.copy(alpha = 0.12f),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(col),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${idx + 1}", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = label,
                            color = titleCol,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            lineHeight = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        Text(spec.footer, color = subCol, fontSize = 10.5.sp)
    }
}

@Composable
private fun StepPill(text: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.14f),
        modifier = modifier
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
        )
    }
}

private data class ProcessSpec(
    val heading: String,
    val steps: List<String>,
    val footer: String
)

private fun resolveProcessSpec(key: String): ProcessSpec {
    return when (key) {
        "spaced_revision_plan" -> ProcessSpec(
            "Plan d'attaque sur 4 jours avant un devoir",
            listOf("J-4 Comprendre", "J-3 Fiches clés", "J-2 Exercices", "J-1 Relecture"),
            "Chaque nuit consolide ce qui a été travaillé dans la journée sans stress."
        )
        "group_study_roles" -> ProcessSpec(
            "Organisation efficace d'un groupe de 3 à 4 élèves",
            listOf("Lire seul avant", "Partager parts", "Expliquer", "Quiz croisé"),
            "Expliquer une notion à un camarade vérifie qu'on l'a vraiment comprise."
        )
        "exam_retroplanning" -> ProcessSpec(
            "Préparation d'examen officiel (4 à 6 semaines)",
            listOf("Lister chapitres", "Cibler faibles", "Annales chrono", "Repos J-1"),
            "Traiter au moins deux anciens sujets montre en main élimine la surprise le jour J."
        )
        "chores_time_blocks" -> ProcessSpec(
            "Enchaînement équilibré entre maison et devoirs",
            listOf("Goûter & pause", "Tâches maison", "Bloc devoirs", "Détente"),
            "Dialoguer calmement avec ses parents aide à protéger les créneaux d'examen."
        )
        "reading_vocab_habit" -> ProcessSpec(
            "Routine de lecture active (15 min par jour)",
            listOf("Choisir livre", "Lire 15 min", "Noter 2 mots", "Résumer oral"),
            "En 1 mois, ce petit rythme apporte plus de 30 nouveaux mots maîtrisés."
        )
        "respectful_dialogue" -> ProcessSpec(
            "Attitude posée avec parents et enseignants",
            listOf("Saluer & écouter", "Rester calme", "Expliquer faits", "Assumer & agir"),
            "Parler calmement après l'émotion permet toujours d'être mieux entendu."
        )
        "five_min_rule_steps" -> ProcessSpec(
            "Briser la paresse grâce à la règle des 5 minutes",
            listOf("Ouvrir cahier", "5 min faciles", "Cocher progrès", "Prendre élan"),
            "L'action déclenche la motivation : le plus dur est seulement la première minute."
        )
        "note_taking_layout" -> ProcessSpec(
            "Architecture d'une page de cours lisible",
            listOf("Date & Titre", "Plans I / 1 / -", "Abréviations", "Exemples encadrés"),
            "Laisser de l'espace blanc entre deux parties rend la relecture rapide."
        )
        "unlock_hard_topic" -> ProcessSpec(
            "Méthode pour débloquer une leçon difficile",
            listOf("Cibler blocage", "Revoir base", "Exemple concret", "Question & Exos"),
            "9 blocages sur 10 disparaissent dès qu'on retrouve le prérequis manquant."
        )
        "class_participation_steps" -> ProcessSpec(
            "Participer avec justesse en salle de classe",
            listOf("Écouter tout", "Lever la main", "Question claire", "Noter correction"),
            "Une bonne question profite à toute la classe et évite de garder un doute."
        )
        "catchup_notes_flow" -> ProcessSpec(
            "Plan express de rattrapage après une absence",
            listOf("Lister cours", "Cahier + BiblioBF", "Comprendre", "Faire exercices"),
            "Agir dans les 48 h du retour empêche tout retard durable."
        )
        "backpack_checklist" -> ProcessSpec(
            "Contrôle rapide du cartable à 20 h la veille",
            listOf("Emploi du temps", "Livres du jour", "Trousse & règles", "EPI / Tenue"),
            "Les grands cahiers contre le dos protègent la colonne vertébrale."
        )
        "chunk_tasks_progress" -> ProcessSpec(
            "Transformer un gros devoir en petites victoires",
            listOf("Lire & planifier", "Partie A (15m)", "Partie B (15m)", "Relire à J-2"),
            "Une date limite personnelle 2 jours avant supprime la panique."
        )
        "goal_action_ladder" -> ProcessSpec(
            "Passer d'un souhait à un objectif atteint",
            listOf("Objectif chiffré", "Délai précis", "Actions / sem.", "Bilan dimanche"),
            "Mesurer ses résultats chaque semaine permet d'ajuster rapidement."
        )
        "subject_binders_system" -> ProcessSpec(
            "Zéro mélange entre matières et feuilles volantes",
            listOf("1 Couleur/matière", "Cours • Exos • DS", "Dater feuilles", "Tri le samedi"),
            "Garder ses devoirs corrigés aide énormément à préparer les compositions."
        )
        "sleep_memory_cycle" -> ProcessSpec(
            "Protéger son sommeil pour muscler la mémoire",
            listOf("Sac prêt 20h", "Zéro écran 21h", "8–9 h de nuit", "Réveil frais"),
            "La nuit transforme les notes fragiles du jour en connaissances solides."
        )
        "study_sport_balance" -> ProcessSpec(
            "Équilibre hebdomadaire Études, Sport & Loisirs",
            listOf("Priorité cours", "2–3× Sport/sem.", "Vraies pauses", "Sommeil fixe"),
            "Bouger régulièrement oxygène le cerveau et évite le surmenage."
        )
        "reading_syllables_steps" -> ProcessSpec(
            "Progression douce vers la lecture fluide",
            listOf("Lettres & sons", "Syllabes (m+a)", "Mots entiers", "Courtes phrases"),
            "Suivre avec le doigt évite de sauter des lignes ou d'inverser les sons."
        )
        "homework_autonomy_steps" -> ProcessSpec(
            "Réflexes d'autonomie pour réussir seul ses devoirs",
            listOf("Lire 2 fois", "Voir l'exemple", "Essai brouillon", "Relecture finale"),
            "Commencer par les exercices faciles donne l'élan pour réussir la suite."
        )
        "school_rules_pillars" -> ProcessSpec(
            "Règles d'or d'une classe calme et respectueuse",
            listOf("Ponctualité", "Écoute calme", "Soin matériel", "Zéro moquerie"),
            "Le respect mutuel rend l'école sûre et agréable pour tous les élèves."
        )
        "curiosity_loop" -> ProcessSpec(
            "Cultiver la curiosité scientifique et littéraire",
            listOf("Observer", "Dire Pourquoi ?", "Lire / Tester", "Partager"),
            "Chaque objet du quotidien cache une belle question à explorer."
        )
        "workshop_tp_workflow" -> ProcessSpec(
            "Procédure rigoureuse d'atelier technique (BEP/CAP)",
            listOf("Lire gamme", "Porter les EPI", "Poste ordonné", "Contrôle final"),
            "Ne jamais mettre sous tension sans vérification préalable de l'enseignant."
        )
        "mechanics_method_steps" -> ProcessSpec(
            "Chaîne infaillible en mécanique et physique appliquée",
            listOf("Croquis & Données", "Conversions SI", "Formule lettres", "Calcul + Unité"),
            "Convertir mm → m, g → kg et km/h → m/s avant d'appliquer toute formule."
        )
        "workshop_epi_safety" -> ProcessSpec(
            "Réflexes sécurité machines et outillage d'atelier",
            listOf("Bon outil sain", "EPI conformes", "Pièce bridée", "Balayette & tri"),
            "Toujours couper l'alimentation avant tout réglage ; jamais de copeaux à main nue."
        )
        "internship_stage_cycle" -> ProcessSpec(
            "Réussir son stage en entreprise du 1er jour au jury",
            listOf("CV & Dossier", "Ponctualité pro", "Carnet quotidien", "Rapport clair"),
            "10 minutes de notes chaque soir construisent 80 % du rapport final."
        )
        else -> ProcessSpec(
            "Méthode en 4 étapes claires",
            listOf("Préparer", "Comprendre", "Pratiquer", "Vérifier"),
            "Avancer étape par étape garantit un résultat propre et durable."
        )
    }
}

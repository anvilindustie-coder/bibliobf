package com.example.ui.screens.onboarding

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import com.example.ui.theme.AcademicBluePrimary
import com.example.ui.theme.BibliobfGreen
import com.example.ui.theme.BibliobfYellow
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.LightBackground
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SkyBlueContainer
import com.example.ui.theme.SkyBlueLight

/**
 * Jetons visuels alignés fidèlement avec le thème BiblioBF (Color.kt / BibliobfComponents.kt).
 */
internal object OnboardingPalette {
    val BiblioBlue = Color(0xFF0284C7) // Bleu lisible et fort contraste sur cartes/boutons
    val BiblioBlueBright = AcademicBluePrimary // #0EA5E9
    val SkyBlue = SkyBlueLight // #38BDF8
    val SoftBlueBg = SkyBlueContainer // #E0F2FE
    val SoftBlueTint = Color(0xFFBAE6FD)
    val GreenAccent = BibliobfGreen // #10B981
    val SoftGreenBg = Color(0xFFD1FAE5)
    val YellowAccent = Color(0xFFFACC15)
    val AmberStroke = BibliobfYellow // #F59E0B
    val SoftYellowBg = Color(0xFFFEF3C7)
    val InkOutlineLight = Color(0xFF0F172A)
    val InkOutlineDark = Color(0xFFE2E8F0)

    val CardBgLight = Color(0xFFFFFFFF)
    val CardBgDark = DarkGlassSurface // #1E293B
    val CardBorderLight = Color(0xFFD6EAFB)
    val CardBorderDark = DarkGlassBorder // #334155

    val TextPrimaryLight = Color(0xFF0F172A)
    val TextPrimaryDark = Color(0xFFF8FAFC)
    val TextSecondaryLight = Color(0xFF334155)
    val TextSecondaryDark = Color(0xFFCBD5E1)
}

internal data class OnboardingPageVisualTheme(
    val topStartLight: Color,
    val topMidLight: Color,
    val topEndLight: Color,
    val topStartDark: Color,
    val topMidDark: Color,
    val haloLight: Color,
    val haloDark: Color,
    val accentColor: Color
)

internal fun onboardingPageTheme(page: Int): OnboardingPageVisualTheme = when (page) {
    0 -> OnboardingPageVisualTheme(
        topStartLight = Color(0xFF0369A1),
        topMidLight = Color(0xFF0EA5E9),
        topEndLight = Color(0xFF7DD3FC),
        topStartDark = Color(0xFF082F49),
        topMidDark = Color(0xFF0C4A6E),
        haloLight = Color(0xFFFFFFFF),
        haloDark = Color(0xFF38BDF8),
        accentColor = Color(0xFF0284C7)
    )
    1 -> OnboardingPageVisualTheme(
        topStartLight = Color(0xFF0E7490),
        topMidLight = Color(0xFF06B6D4),
        topEndLight = Color(0xFF67E8F9),
        topStartDark = Color(0xFF083344),
        topMidDark = Color(0xFF155E75),
        haloLight = Color(0xFFFFFFFF),
        haloDark = Color(0xFF22D3EE),
        accentColor = Color(0xFF0891B2)
    )
    2 -> OnboardingPageVisualTheme(
        topStartLight = Color(0xFF047857),
        topMidLight = Color(0xFF10B981),
        topEndLight = Color(0xFF6EE7B7),
        topStartDark = Color(0xFF064E3B),
        topMidDark = Color(0xFF065F46),
        haloLight = Color(0xFFFFFFFF),
        haloDark = Color(0xFF34D399),
        accentColor = Color(0xFF059669)
    )
    else -> OnboardingPageVisualTheme(
        topStartLight = Color(0xFF1D4ED8),
        topMidLight = Color(0xFF2563EB),
        topEndLight = Color(0xFF60A5FA),
        topStartDark = Color(0xFF172554),
        topMidDark = Color(0xFF1E3A8A),
        haloLight = Color(0xFFFFFFFF),
        haloDark = Color(0xFF60A5FA),
        accentColor = Color(0xFF2563EB)
    )
}

/**
 * Arrière-plan coloré et dynamique par page BiblioBF :
 * haut riche et lumineux mettant en valeur les illustrations PNG sans fond,
 * transition douce vers la zone de lecture contrastée.
 */
@Composable
internal fun OnboardingAtmosphericBackground(
    currentPage: Int,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val pageTheme = onboardingPageTheme(currentPage)
    val topColor = if (isDark) pageTheme.topStartDark else pageTheme.topStartLight
    val midColor = if (isDark) pageTheme.topMidDark else pageTheme.topMidLight
    val endColor = if (isDark) DarkBackground else pageTheme.topEndLight

    val bgBrush = if (isDark) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.00f to topColor,
                0.42f to midColor,
                0.78f to DarkBackground,
                1.00f to Color(0xFF070D18)
            )
        )
    } else {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.00f to topColor,
                0.34f to midColor,
                0.62f to endColor,
                1.00f to LightBackground
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgBrush)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val orb1 = if (isDark) pageTheme.haloDark.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.22f)
            val orb2 = if (isDark) BibliobfYellow.copy(alpha = 0.08f) else BibliobfYellow.copy(alpha = 0.16f)
            val orb3 = if (isDark) BibliobfGreen.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.14f)

            drawCircle(
                color = orb1,
                radius = size.width * 0.48f,
                center = Offset(size.width * 0.88f, size.height * 0.08f)
            )
            drawCircle(
                color = orb3,
                radius = size.width * 0.34f,
                center = Offset(size.width * 0.08f, size.height * 0.28f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(orb2, Color.Transparent),
                    center = Offset(size.width * 0.84f, size.height * 0.42f),
                    radius = size.width * 0.38f
                ),
                radius = size.width * 0.38f,
                center = Offset(size.width * 0.84f, size.height * 0.42f)
            )
        }

        content()
    }
}

internal enum class Onboarding2DIconType {
    COURS,
    SUJETS,
    EXAMENS_CORRIGES,
    ROMANS,
    ASSISTANT_EXPLICATIONS,
    ASSISTANT_QUESTIONS,
    ASSISTANT_EXERCICES,
    ASSISTANT_ILLUSTRATIONS,
    ASSISTANT_REVISIONS,
    ASTUCES,
    QUIZ,
    FLASHCARDS,
    METHODES,
    COMMUNAUTE_CLASSE,
    COMMUNAUTE_RYTHME,
    COMMUNAUTE_ENTRAIDE
}

/**
 * Scène 2D transparente grand format posée sur un halo lumineux et des accents graphiques propres.
 */
@Composable
internal fun OnboardingHeroIllustration(
    drawableRes: Int,
    pageIndex: Int,
    contentDescription: String,
    isDark: Boolean,
    translationXPx: Float,
    translationYPxProvider: () -> Float,
    scale: Float,
    modifier: Modifier = Modifier
) {
    val pageTheme = onboardingPageTheme(pageIndex)
    Box(
        modifier = modifier.graphicsLayer {
            translationX = translationXPx
            translationY = translationYPxProvider()
            scaleX = scale
            scaleY = scale
        },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = size.minDimension
            val center = Offset(size.width / 2f, size.height * 0.54f)

            // Halo circulaire doux derrière le personnage
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        if (isDark) pageTheme.haloDark.copy(alpha = 0.24f) else pageTheme.haloLight.copy(alpha = 0.72f),
                        if (isDark) pageTheme.haloDark.copy(alpha = 0.08f) else pageTheme.haloLight.copy(alpha = 0.28f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = minDim * 0.56f
                ),
                radius = minDim * 0.56f,
                center = center
            )

            // Anneau décoratif léger
            drawCircle(
                color = if (isDark) pageTheme.haloDark.copy(alpha = 0.26f) else Color.White.copy(alpha = 0.45f),
                radius = minDim * 0.44f,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )

            // Petits points géométriques BiblioBF discrets
            drawCircle(
                color = OnboardingPalette.YellowAccent.copy(alpha = if (isDark) 0.55f else 0.85f),
                radius = 4.5.dp.toPx(),
                center = Offset(size.width * 0.16f, size.height * 0.22f)
            )
            drawCircle(
                color = OnboardingPalette.GreenAccent.copy(alpha = if (isDark) 0.55f else 0.85f),
                radius = 4.dp.toPx(),
                center = Offset(size.width * 0.84f, size.height * 0.24f)
            )
            drawCircle(
                color = Color.White.copy(alpha = if (isDark) 0.28f else 0.65f),
                radius = 3.dp.toPx(),
                center = Offset(size.width * 0.12f, size.height * 0.66f)
            )
        }

        Image(
            painter = painterResource(id = drawableRes),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Icône 2D dessinée dans le style vectoriel de l'application.
 */
@Composable
internal fun Onboarding2DIcon(
    type: Onboarding2DIconType,
    isDark: Boolean,
    size: Dp = 26.dp,
    modifier: Modifier = Modifier
) {
    val strokeColor = if (isDark) OnboardingPalette.InkOutlineDark else OnboardingPalette.InkOutlineLight
    val paperFill = if (isDark) Color(0xFF1E293B) else Color.White
    val blueFill = OnboardingPalette.BiblioBlueBright
    val deepBlueFill = OnboardingPalette.BiblioBlue
    val skyFill = OnboardingPalette.SkyBlue
    val greenFill = OnboardingPalette.GreenAccent
    val yellowFill = OnboardingPalette.YellowAccent

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokePx = (w * 0.068f).coerceAtLeast(1.8f)
        val stroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (type) {
            Onboarding2DIconType.COURS -> {
                val leftPage = Path().apply {
                    moveTo(w * 0.50f, h * 0.28f)
                    quadraticTo(w * 0.30f, h * 0.18f, w * 0.12f, h * 0.24f)
                    lineTo(w * 0.12f, h * 0.78f)
                    quadraticTo(w * 0.30f, h * 0.72f, w * 0.50f, h * 0.82f)
                    close()
                }
                val rightPage = Path().apply {
                    moveTo(w * 0.50f, h * 0.28f)
                    quadraticTo(w * 0.70f, h * 0.18f, w * 0.88f, h * 0.24f)
                    lineTo(w * 0.88f, h * 0.78f)
                    quadraticTo(w * 0.70f, h * 0.72f, w * 0.50f, h * 0.82f)
                    close()
                }
                drawPath(leftPage, color = OnboardingPalette.SoftBlueTint)
                drawPath(rightPage, color = paperFill)
                drawPath(leftPage, color = strokeColor, style = stroke)
                drawPath(rightPage, color = strokeColor, style = stroke)
                drawLine(deepBlueFill, Offset(w * 0.21f, h * 0.42f), Offset(w * 0.41f, h * 0.44f), strokePx * 0.85f, StrokeCap.Round)
                drawLine(deepBlueFill, Offset(w * 0.21f, h * 0.56f), Offset(w * 0.39f, h * 0.58f), strokePx * 0.85f, StrokeCap.Round)
                drawLine(blueFill, Offset(w * 0.59f, h * 0.44f), Offset(w * 0.79f, h * 0.42f), strokePx * 0.85f, StrokeCap.Round)
                drawLine(greenFill, Offset(w * 0.59f, h * 0.58f), Offset(w * 0.76f, h * 0.56f), strokePx * 0.85f, StrokeCap.Round)
            }

            Onboarding2DIconType.SUJETS -> {
                drawRoundRect(
                    color = paperFill,
                    topLeft = Offset(w * 0.20f, h * 0.12f),
                    size = Size(w * 0.60f, h * 0.76f),
                    cornerRadius = CornerRadius(w * 0.10f)
                )
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(w * 0.20f, h * 0.12f),
                    size = Size(w * 0.60f, h * 0.76f),
                    cornerRadius = CornerRadius(w * 0.10f),
                    style = stroke
                )
                drawRoundRect(
                    color = skyFill.copy(alpha = 0.50f),
                    topLeft = Offset(w * 0.29f, h * 0.24f),
                    size = Size(w * 0.42f, h * 0.12f),
                    cornerRadius = CornerRadius(w * 0.04f)
                )
                drawLine(strokeColor, Offset(w * 0.30f, h * 0.48f), Offset(w * 0.70f, h * 0.48f), strokePx * 0.8f, StrokeCap.Round)
                drawLine(strokeColor, Offset(w * 0.30f, h * 0.61f), Offset(w * 0.66f, h * 0.61f), strokePx * 0.8f, StrokeCap.Round)
                drawLine(deepBlueFill, Offset(w * 0.30f, h * 0.74f), Offset(w * 0.52f, h * 0.74f), strokePx * 0.85f, StrokeCap.Round)
            }

            Onboarding2DIconType.EXAMENS_CORRIGES -> {
                drawRoundRect(
                    color = paperFill,
                    topLeft = Offset(w * 0.16f, h * 0.14f),
                    size = Size(w * 0.56f, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.10f)
                )
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(w * 0.16f, h * 0.14f),
                    size = Size(w * 0.56f, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.10f),
                    style = stroke
                )
                drawLine(deepBlueFill, Offset(w * 0.26f, h * 0.32f), Offset(w * 0.60f, h * 0.32f), strokePx * 0.85f, StrokeCap.Round)
                drawLine(strokeColor, Offset(w * 0.26f, h * 0.46f), Offset(w * 0.55f, h * 0.46f), strokePx * 0.8f, StrokeCap.Round)
                drawLine(strokeColor, Offset(w * 0.26f, h * 0.60f), Offset(w * 0.44f, h * 0.60f), strokePx * 0.8f, StrokeCap.Round)
                val cx = w * 0.72f
                val cy = h * 0.68f
                val r = w * 0.20f
                drawCircle(color = greenFill, radius = r, center = Offset(cx, cy))
                drawCircle(color = strokeColor, radius = r, center = Offset(cx, cy), style = stroke)
                val check = Path().apply {
                    moveTo(cx - r * 0.42f, cy + r * 0.04f)
                    lineTo(cx - r * 0.10f, cy + r * 0.36f)
                    lineTo(cx + r * 0.46f, cy - r * 0.32f)
                }
                drawPath(check, color = Color.White, style = Stroke(width = strokePx * 0.95f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            Onboarding2DIconType.ROMANS -> {
                drawRoundRect(
                    color = blueFill,
                    topLeft = Offset(w * 0.22f, h * 0.14f),
                    size = Size(w * 0.56f, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.10f)
                )
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(w * 0.22f, h * 0.14f),
                    size = Size(w * 0.56f, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.10f),
                    style = stroke
                )
                drawLine(strokeColor, Offset(w * 0.35f, h * 0.14f), Offset(w * 0.35f, h * 0.86f), strokePx * 0.9f)
                drawRoundRect(
                    color = paperFill,
                    topLeft = Offset(w * 0.43f, h * 0.30f),
                    size = Size(w * 0.26f, h * 0.18f),
                    cornerRadius = CornerRadius(w * 0.04f)
                )
                val bookmark = Path().apply {
                    moveTo(w * 0.56f, h * 0.14f)
                    lineTo(w * 0.68f, h * 0.14f)
                    lineTo(w * 0.68f, h * 0.34f)
                    lineTo(w * 0.62f, h * 0.27f)
                    lineTo(w * 0.56f, h * 0.34f)
                    close()
                }
                drawPath(bookmark, color = yellowFill)
                drawPath(bookmark, color = strokeColor, style = Stroke(width = strokePx * 0.75f, join = StrokeJoin.Round))
            }

            Onboarding2DIconType.ASSISTANT_EXPLICATIONS -> {
                drawRoundRect(
                    color = OnboardingPalette.SoftBlueTint,
                    topLeft = Offset(w * 0.14f, h * 0.26f),
                    size = Size(w * 0.72f, h * 0.54f),
                    cornerRadius = CornerRadius(w * 0.09f)
                )
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(w * 0.14f, h * 0.26f),
                    size = Size(w * 0.72f, h * 0.54f),
                    cornerRadius = CornerRadius(w * 0.09f),
                    style = stroke
                )
                drawLine(strokeColor, Offset(w * 0.50f, h * 0.26f), Offset(w * 0.50f, h * 0.80f), strokePx * 0.85f)
                drawLine(deepBlueFill, Offset(w * 0.23f, h * 0.44f), Offset(w * 0.41f, h * 0.44f), strokePx * 0.85f, StrokeCap.Round)
                drawLine(deepBlueFill, Offset(w * 0.23f, h * 0.58f), Offset(w * 0.39f, h * 0.58f), strokePx * 0.85f, StrokeCap.Round)
                drawCircle(color = yellowFill, radius = w * 0.11f, center = Offset(w * 0.68f, h * 0.50f))
                drawCircle(color = strokeColor, radius = w * 0.11f, center = Offset(w * 0.68f, h * 0.50f), style = Stroke(strokePx * 0.75f))
            }

            Onboarding2DIconType.ASSISTANT_QUESTIONS -> {
                val bubble = Path().apply {
                    moveTo(w * 0.20f, h * 0.18f)
                    lineTo(w * 0.80f, h * 0.18f)
                    quadraticTo(w * 0.88f, h * 0.18f, w * 0.88f, h * 0.28f)
                    lineTo(w * 0.88f, h * 0.62f)
                    quadraticTo(w * 0.88f, h * 0.72f, w * 0.80f, h * 0.72f)
                    lineTo(w * 0.44f, h * 0.72f)
                    lineTo(w * 0.28f, h * 0.86f)
                    lineTo(w * 0.31f, h * 0.72f)
                    lineTo(w * 0.20f, h * 0.72f)
                    quadraticTo(w * 0.12f, h * 0.72f, w * 0.12f, h * 0.62f)
                    lineTo(w * 0.12f, h * 0.28f)
                    quadraticTo(w * 0.12f, h * 0.18f, w * 0.20f, h * 0.18f)
                    close()
                }
                drawPath(bubble, color = OnboardingPalette.SoftBlueTint)
                drawPath(bubble, color = strokeColor, style = stroke)
                drawCircle(color = deepBlueFill, radius = w * 0.055f, center = Offset(w * 0.34f, h * 0.45f))
                drawCircle(color = greenFill, radius = w * 0.055f, center = Offset(w * 0.50f, h * 0.45f))
                drawCircle(color = yellowFill, radius = w * 0.055f, center = Offset(w * 0.66f, h * 0.45f))
            }

            Onboarding2DIconType.ASSISTANT_EXERCICES -> {
                drawRoundRect(
                    color = paperFill,
                    topLeft = Offset(w * 0.16f, h * 0.16f),
                    size = Size(w * 0.68f, h * 0.68f),
                    cornerRadius = CornerRadius(w * 0.14f)
                )
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(w * 0.16f, h * 0.16f),
                    size = Size(w * 0.68f, h * 0.68f),
                    cornerRadius = CornerRadius(w * 0.14f),
                    style = stroke
                )
                val check = Path().apply {
                    moveTo(w * 0.30f, h * 0.52f)
                    lineTo(w * 0.44f, h * 0.66f)
                    lineTo(w * 0.70f, h * 0.35f)
                }
                drawPath(check, color = greenFill, style = Stroke(width = strokePx * 1.25f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            Onboarding2DIconType.ASSISTANT_ILLUSTRATIONS -> {
                val triangle = Path().apply {
                    moveTo(w * 0.20f, h * 0.80f)
                    lineTo(w * 0.20f, h * 0.20f)
                    lineTo(w * 0.82f, h * 0.80f)
                    close()
                }
                drawPath(triangle, color = skyFill.copy(alpha = 0.50f))
                drawPath(triangle, color = strokeColor, style = stroke)
                drawRect(
                    color = yellowFill,
                    topLeft = Offset(w * 0.20f, h * 0.66f),
                    size = Size(w * 0.14f, h * 0.14f)
                )
                drawRect(
                    color = strokeColor,
                    topLeft = Offset(w * 0.20f, h * 0.66f),
                    size = Size(w * 0.14f, h * 0.14f),
                    style = Stroke(strokePx * 0.7f)
                )
            }

            Onboarding2DIconType.ASSISTANT_REVISIONS -> {
                drawRoundRect(
                    color = paperFill,
                    topLeft = Offset(w * 0.14f, h * 0.18f),
                    size = Size(w * 0.72f, h * 0.64f),
                    cornerRadius = CornerRadius(w * 0.12f)
                )
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(w * 0.14f, h * 0.18f),
                    size = Size(w * 0.72f, h * 0.64f),
                    cornerRadius = CornerRadius(w * 0.12f),
                    style = stroke
                )
                val trend = Path().apply {
                    moveTo(w * 0.26f, h * 0.64f)
                    lineTo(w * 0.44f, h * 0.50f)
                    lineTo(w * 0.56f, h * 0.56f)
                    lineTo(w * 0.74f, h * 0.34f)
                }
                drawPath(trend, color = deepBlueFill, style = Stroke(width = strokePx * 1.15f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawCircle(color = greenFill, radius = w * 0.06f, center = Offset(w * 0.74f, h * 0.34f))
            }

            Onboarding2DIconType.ASTUCES -> {
                drawCircle(color = yellowFill, radius = w * 0.24f, center = Offset(w * 0.50f, h * 0.40f))
                drawCircle(color = strokeColor, radius = w * 0.24f, center = Offset(w * 0.50f, h * 0.40f), style = stroke)
                drawRoundRect(
                    color = paperFill,
                    topLeft = Offset(w * 0.39f, h * 0.63f),
                    size = Size(w * 0.22f, h * 0.16f),
                    cornerRadius = CornerRadius(w * 0.05f)
                )
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(w * 0.39f, h * 0.63f),
                    size = Size(w * 0.22f, h * 0.16f),
                    cornerRadius = CornerRadius(w * 0.05f),
                    style = Stroke(strokePx * 0.85f)
                )
                drawLine(OnboardingPalette.AmberStroke, Offset(w * 0.50f, h * 0.06f), Offset(w * 0.50f, h * 0.12f), strokePx * 0.8f, StrokeCap.Round)
                drawLine(OnboardingPalette.AmberStroke, Offset(w * 0.16f, h * 0.36f), Offset(w * 0.22f, h * 0.38f), strokePx * 0.8f, StrokeCap.Round)
                drawLine(OnboardingPalette.AmberStroke, Offset(w * 0.84f, h * 0.36f), Offset(w * 0.78f, h * 0.38f), strokePx * 0.8f, StrokeCap.Round)
            }

            Onboarding2DIconType.QUIZ -> {
                drawRoundRect(
                    color = paperFill,
                    topLeft = Offset(w * 0.16f, h * 0.14f),
                    size = Size(w * 0.68f, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.12f)
                )
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(w * 0.16f, h * 0.14f),
                    size = Size(w * 0.68f, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.12f),
                    style = stroke
                )
                drawCircle(color = greenFill, radius = w * 0.075f, center = Offset(w * 0.32f, h * 0.36f))
                drawLine(strokeColor, Offset(w * 0.45f, h * 0.36f), Offset(w * 0.72f, h * 0.36f), strokePx * 0.85f, StrokeCap.Round)
                drawCircle(color = deepBlueFill, radius = w * 0.075f, center = Offset(w * 0.32f, h * 0.62f))
                drawLine(strokeColor, Offset(w * 0.45f, h * 0.62f), Offset(w * 0.68f, h * 0.62f), strokePx * 0.85f, StrokeCap.Round)
            }

            Onboarding2DIconType.FLASHCARDS -> {
                drawRoundRect(
                    color = OnboardingPalette.SoftBlueTint,
                    topLeft = Offset(w * 0.26f, h * 0.14f),
                    size = Size(w * 0.56f, h * 0.56f),
                    cornerRadius = CornerRadius(w * 0.10f)
                )
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(w * 0.26f, h * 0.14f),
                    size = Size(w * 0.56f, h * 0.56f),
                    cornerRadius = CornerRadius(w * 0.10f),
                    style = stroke
                )
                drawRoundRect(
                    color = paperFill,
                    topLeft = Offset(w * 0.16f, h * 0.28f),
                    size = Size(w * 0.58f, h * 0.58f),
                    cornerRadius = CornerRadius(w * 0.10f)
                )
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(w * 0.16f, h * 0.28f),
                    size = Size(w * 0.58f, h * 0.58f),
                    cornerRadius = CornerRadius(w * 0.10f),
                    style = stroke
                )
                drawLine(deepBlueFill, Offset(w * 0.28f, h * 0.50f), Offset(w * 0.62f, h * 0.50f), strokePx * 0.9f, StrokeCap.Round)
                drawLine(yellowFill, Offset(w * 0.28f, h * 0.66f), Offset(w * 0.52f, h * 0.66f), strokePx * 0.9f, StrokeCap.Round)
            }

            Onboarding2DIconType.METHODES -> {
                drawRoundRect(
                    color = paperFill,
                    topLeft = Offset(w * 0.20f, h * 0.18f),
                    size = Size(w * 0.60f, h * 0.68f),
                    cornerRadius = CornerRadius(w * 0.10f)
                )
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(w * 0.20f, h * 0.18f),
                    size = Size(w * 0.60f, h * 0.68f),
                    cornerRadius = CornerRadius(w * 0.10f),
                    style = stroke
                )
                drawLine(deepBlueFill, Offset(w * 0.34f, h * 0.12f), Offset(w * 0.34f, h * 0.24f), strokePx, StrokeCap.Round)
                drawLine(deepBlueFill, Offset(w * 0.50f, h * 0.12f), Offset(w * 0.50f, h * 0.24f), strokePx, StrokeCap.Round)
                drawLine(deepBlueFill, Offset(w * 0.66f, h * 0.12f), Offset(w * 0.66f, h * 0.24f), strokePx, StrokeCap.Round)
                drawLine(greenFill, Offset(w * 0.31f, h * 0.44f), Offset(w * 0.68f, h * 0.44f), strokePx * 0.85f, StrokeCap.Round)
                drawLine(strokeColor, Offset(w * 0.31f, h * 0.58f), Offset(w * 0.68f, h * 0.58f), strokePx * 0.8f, StrokeCap.Round)
                drawLine(strokeColor, Offset(w * 0.31f, h * 0.72f), Offset(w * 0.54f, h * 0.72f), strokePx * 0.8f, StrokeCap.Round)
            }

            Onboarding2DIconType.COMMUNAUTE_CLASSE -> {
                val cap = Path().apply {
                    moveTo(w * 0.50f, h * 0.20f)
                    lineTo(w * 0.88f, h * 0.40f)
                    lineTo(w * 0.50f, h * 0.60f)
                    lineTo(w * 0.12f, h * 0.40f)
                    close()
                }
                drawPath(cap, color = blueFill)
                drawPath(cap, color = strokeColor, style = stroke)
                val base = Path().apply {
                    moveTo(w * 0.28f, h * 0.50f)
                    lineTo(w * 0.28f, h * 0.72f)
                    quadraticTo(w * 0.50f, h * 0.82f, w * 0.72f, h * 0.72f)
                    lineTo(w * 0.72f, h * 0.50f)
                }
                drawPath(base, color = skyFill)
                drawPath(base, color = strokeColor, style = stroke)
                drawLine(yellowFill, Offset(w * 0.84f, h * 0.42f), Offset(w * 0.84f, h * 0.70f), strokePx * 0.9f, StrokeCap.Round)
            }

            Onboarding2DIconType.COMMUNAUTE_RYTHME -> {
                drawCircle(color = OnboardingPalette.SoftBlueTint, radius = w * 0.36f, center = Offset(w * 0.50f, h * 0.50f))
                drawCircle(color = strokeColor, radius = w * 0.36f, center = Offset(w * 0.50f, h * 0.50f), style = stroke)
                drawLine(deepBlueFill, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.50f, h * 0.29f), strokePx, StrokeCap.Round)
                drawLine(greenFill, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.68f, h * 0.54f), strokePx, StrokeCap.Round)
                drawCircle(color = strokeColor, radius = w * 0.045f, center = Offset(w * 0.50f, h * 0.50f))
            }

            Onboarding2DIconType.COMMUNAUTE_ENTRAIDE -> {
                drawCircle(color = skyFill, radius = w * 0.13f, center = Offset(w * 0.35f, h * 0.34f))
                drawCircle(color = strokeColor, radius = w * 0.13f, center = Offset(w * 0.35f, h * 0.34f), style = stroke)
                drawCircle(color = yellowFill, radius = w * 0.13f, center = Offset(w * 0.65f, h * 0.34f))
                drawCircle(color = strokeColor, radius = w * 0.13f, center = Offset(w * 0.65f, h * 0.34f), style = stroke)

                val bodyLeft = Path().apply {
                    moveTo(w * 0.15f, h * 0.78f)
                    quadraticTo(w * 0.16f, h * 0.54f, w * 0.35f, h * 0.54f)
                    quadraticTo(w * 0.52f, h * 0.54f, w * 0.53f, h * 0.78f)
                    close()
                }
                val bodyRight = Path().apply {
                    moveTo(w * 0.47f, h * 0.78f)
                    quadraticTo(w * 0.48f, h * 0.54f, w * 0.65f, h * 0.54f)
                    quadraticTo(w * 0.84f, h * 0.54f, w * 0.85f, h * 0.78f)
                    close()
                }
                drawPath(bodyLeft, color = blueFill)
                drawPath(bodyLeft, color = strokeColor, style = stroke)
                drawPath(bodyRight, color = greenFill)
                drawPath(bodyRight, color = strokeColor, style = stroke)
            }
        }
    }
}

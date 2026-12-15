package com.example.ui.screens.splash

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SplashScreen(
    onAnimationFinished: () -> Unit
) {
    val isDark = ThemeState.isDarkMode
    var startAnimation by remember { mutableStateOf(false) }

    // Launch entrance animations immediately on mount
    LaunchedEffect(Unit) {
        startAnimation = true
        // Keep splash animation elegant & smooth for ~2.6 seconds before transitioning
        delay(2600)
        onAnimationFinished()
    }

    // Spring-loaded Logo Scaling
    val logoScale by animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0.15f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "logoScale"
    )

    // Logo Alpha
    val logoAlpha by animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0f,
        animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing),
        label = "logoAlpha"
    )

    // Title Offset and Alpha
    val textAlpha by animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0f,
        animationSpec = tween(durationMillis = 900, delayMillis = 400, easing = LinearOutSlowInEasing),
        label = "textAlpha"
    )

    val textOffsetY by animateDpAsState(
        targetValue = if (startAnimation) 0.dp else 24.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "textOffsetY"
    )

    // Subtitle & Tagline entrance
    val subtitleAlpha by animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0f,
        animationSpec = tween(durationMillis = 800, delayMillis = 700, easing = LinearOutSlowInEasing),
        label = "subtitleAlpha"
    )

    // Infinite breathing glow & ripple loops
    val infiniteTransition = rememberInfiniteTransition(label = "infiniteWaves")
    
    val pulseGlow by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseGlow"
    )

    val waveRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "waveRotation"
    )

    val shimmerProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerProgress"
    )

    // Background Gradient definitions
    val bgGradient = if (isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF070D18),
                Color(0xFF0F172A),
                Color(0xFF0B1120),
                Color(0xFF030712)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFFF0F9FF),
                Color(0xFFE0F2FE),
                Color(0xFFF8FAFC),
                Color(0xFFFFFFFF)
            )
        )
    }

    val primaryColor = AcademicBluePrimary
    val accentGlowColor = SkyBlueLight
    val goldBurkina = BibliobfYellow
    val greenBurkina = BibliobfGreen

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgGradient)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                // Instant skip when user taps
                onAnimationFinished()
            }
            .testTag("screen_splash"),
        contentAlignment = Alignment.Center
    ) {
        // Background Decorative Pulsing Light Ripples & Particles
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (isDark) 0.55f else 0.35f)
        ) {
            val center = Offset(size.width / 2f, size.height / 2f - 40.dp.toPx())
            val baseRadius = size.width.coerceAtMost(size.height) * 0.32f

            // Dynamic concentric glowing rings
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.25f),
                        primaryColor.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = baseRadius * 1.8f * pulseGlow
                ),
                center = center,
                radius = baseRadius * 1.8f * pulseGlow
            )

            // Orbital Ring 1
            drawCircle(
                color = accentGlowColor.copy(alpha = 0.2f),
                center = center,
                radius = baseRadius * 1.25f * pulseGlow,
                style = Stroke(width = 1.5.dp.toPx())
            )

            // Orbital Ring 2 (Dashed aesthetic orbit)
            val orbitRadius = baseRadius * 1.6f
            for (i in 0 until 12) {
                val angle = Math.toRadians((waveRotation + i * 30).toDouble())
                val x = center.x + (orbitRadius * cos(angle)).toFloat()
                val y = center.y + (orbitRadius * sin(angle)).toFloat()
                val dotColor = if (i % 3 == 0) goldBurkina else if (i % 3 == 1) greenBurkina else primaryColor
                drawCircle(
                    color = dotColor.copy(alpha = 0.45f * pulseGlow),
                    radius = if (i % 3 == 0) 4.dp.toPx() else 2.5.dp.toPx(),
                    center = Offset(x, y)
                )
            }
        }

        // Center Content: Glowing Animated Emblem & Titles
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // 1. Logo Emblem Container with dynamic glow & official PNG icon
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .scale(logoScale)
                    .alpha(logoAlpha)
            ) {
                // Outer Blur Glow Ambient
                Box(
                    modifier = Modifier
                        .size(170.dp)
                        .scale(pulseGlow)
                        .blur(32.dp)
                        .background(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    primaryColor.copy(alpha = 0.65f),
                                    accentGlowColor.copy(alpha = 0.35f),
                                    Color.Transparent
                                )
                            ),
                            shape = CircleShape
                        )
                )

                // Outer Rotating Glass Ring
                Box(
                    modifier = Modifier
                        .size(150.dp)
                        .rotate(waveRotation)
                        .border(
                            width = 2.dp,
                            brush = Brush.sweepGradient(
                                listOf(
                                    primaryColor.copy(alpha = 0.85f),
                                    accentGlowColor.copy(alpha = 0.45f),
                                    goldBurkina.copy(alpha = 0.75f),
                                    greenBurkina.copy(alpha = 0.55f),
                                    primaryColor.copy(alpha = 0.85f)
                                )
                            ),
                            shape = CircleShape
                        )
                )

                // Main Emblem Card featuring icone_biblio_bf
                Surface(
                    modifier = Modifier
                        .size(124.dp)
                        .testTag("splash_logo_icon"),
                    shape = RoundedCornerShape(34.dp),
                    color = Color(0xFF0024B8),
                    shadowElevation = 20.dp,
                    border = androidx.compose.foundation.BorderStroke(
                        width = 1.5.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                primaryColor.copy(alpha = 0.85f),
                                accentGlowColor.copy(alpha = 0.55f)
                            )
                        )
                    )
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.icone_biblio_bf),
                            contentDescription = "Logo BiblioBF",
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(34.dp))
                                .scale(pulseGlow * 0.98f),
                            contentScale = ContentScale.Crop
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // 2. Animated App Title & Burkina Flag Tag
            Column(
                modifier = Modifier
                    .offset(y = textOffsetY)
                    .alpha(textAlpha),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "Biblio",
                        fontSize = 38.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp,
                        color = if (isDark) Color.White else Color(0xFF0F172A)
                    )
                    Text(
                        text = "BF",
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.5).sp,
                        color = primaryColor
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Canvas(
                        modifier = Modifier
                            .size(width = 30.dp, height = 20.dp)
                            .clip(RoundedCornerShape(4.dp))
                    ) {
                        val halfH = size.height / 2f
                        drawRect(color = Color(0xFFEF2B2D), size = androidx.compose.ui.geometry.Size(size.width, halfH))
                        drawRect(
                            color = Color(0xFF009E49),
                            topLeft = Offset(0f, halfH),
                            size = androidx.compose.ui.geometry.Size(size.width, halfH)
                        )
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val outerR = size.minDimension * 0.28f
                        val innerR = outerR * 0.40f
                        val starPath = androidx.compose.ui.graphics.Path()
                        for (i in 0 until 10) {
                            val r = if (i % 2 == 0) outerR else innerR
                            val angle = Math.toRadians(-90.0 + i * 36.0)
                            val px = cx + (r * cos(angle)).toFloat()
                            val py = cy + (r * sin(angle)).toFloat()
                            if (i == 0) starPath.moveTo(px, py) else starPath.lineTo(px, py)
                        }
                        starPath.close()
                        drawPath(starPath, color = Color(0xFFFCD116))
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // National Education Pill Badge
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = primaryColor.copy(alpha = if (isDark) 0.18f else 0.1f),
                    border = androidx.compose.foundation.BorderStroke(
                        width = 1.dp,
                        color = primaryColor.copy(alpha = 0.35f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.School,
                            contentDescription = null,
                            tint = primaryColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Bibliothèque Scolaire & Universitaire",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) SkyBlueLight else SkyBlueOnContainer
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 3. Subtitle Tagline
            Text(
                text = "Tous vos cours, devoirs & examens nationaux\naccessibles 100% hors-ligne",
                textAlign = TextAlign.Center,
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Normal,
                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                modifier = Modifier
                    .alpha(subtitleAlpha)
                    .padding(horizontal = 16.dp)
            )
        }

        // Bottom Pulsing Loading Bar & Version Tag
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 36.dp)
                .alpha(subtitleAlpha),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Sleek Shimmer Line
            Box(
                modifier = Modifier
                    .width(140.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(0.35f)
                        .offset(x = (shimmerProgress * 140).dp - 35.dp)
                        .background(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    primaryColor,
                                    accentGlowColor,
                                    Color.Transparent
                                )
                            )
                        )
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "BURKINA FASO • ÉDITION 2026",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp,
                color = if (isDark) DarkTextTertiary else LightTextTertiary
            )
        }
    }
}

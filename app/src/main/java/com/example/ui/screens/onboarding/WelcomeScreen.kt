package com.example.ui.screens.onboarding

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.*
import com.example.util.NetworkHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

/**
 * High-end presentation model for PowerPoint/Keynote-style onboarding slides.
 */
private data class PresentationSlide(
    val id: Int,
    val badgeText: String,
    val badgeIcon: ImageVector,
    val primaryColor: Color,
    val secondaryColor: Color,
    val imageResId: Int,
    val floatingTag1: String,
    val floatingTag2: String,
    val title: String,
    val subtitle: String,
    val bullets: List<SlideBullet>
)

private data class SlideBullet(
    val icon: ImageVector,
    val title: String,
    val description: String
)

@Composable
fun WelcomeScreen(
    onNavigateToAuth: (isSignUp: Boolean) -> Unit
) {
    val context = LocalContext.current
    val isOnline by remember(context) { NetworkHelper.observeNetwork(context) }
        .collectAsStateWithLifecycle(initialValue = NetworkHelper.isOnline(context))
    val isDark = ThemeState.isDarkMode
    val coroutineScope = rememberCoroutineScope()

    // 4 richly illustrated, animated presentation slides
    val slides = remember {
        listOf(
            PresentationSlide(
                id = 0,
                badgeText = "PROGRAMME NATIONAL BURKINA FASO",
                badgeIcon = Icons.Filled.Verified,
                primaryColor = Color(0xFF0EA5E9), // Sky Blue
                secondaryColor = Color(0xFF38BDF8),
                imageResId = R.drawable.onboarding_library_1786750924660,
                floatingTag1 = "📚 +500 Annales & Cours",
                floatingTag2 = "⚡ 100% Hors-Ligne",
                title = "Toute votre scolarité dans votre poche",
                subtitle = "Accédez instantanément aux manuels officiels, fascicules et corrigés types de la 6e à la Terminale, conformes au programme MENAPLN.",
                bullets = listOf(
                    SlideBullet(
                        icon = Icons.Filled.School,
                        title = "Cours & Fascicules Officiels",
                        description = "Maths, SVT, PC, Français, Histoire-Géo, Philo et toutes séries."
                    ),
                    SlideBullet(
                        icon = Icons.Filled.WorkspacePremium,
                        title = "Annales Complètes BEPC & BAC",
                        description = "Sujets d'examens officiels avec corrections pas-à-pas."
                    ),
                    SlideBullet(
                        icon = Icons.Filled.OfflinePin,
                        title = "Mode Révision 100% Hors-Ligne",
                        description = "Téléchargez vos fiches et révisez partout, même sans connexion."
                    )
                )
            ),
            PresentationSlide(
                id = 1,
                badgeText = "INTELLIGENCE ARTIFICIELLE ÉDUCATIVE",
                badgeIcon = Icons.Filled.SmartToy,
                primaryColor = Color(0xFF14B8A6), // Teal Emerald
                secondaryColor = Color(0xFF0D9488),
                imageResId = R.drawable.onboarding_ai_tutor_1786750938473,
                floatingTag1 = "🤖 Tuteur IA Disponible 24h/24",
                floatingTag2 = "💡 Démarche Pas-à-Pas",
                title = "Votre tuteur scolaire intelligent 24h/24",
                subtitle = "Une incompréhension sur un exercice, une formule ou un cours ? Posez votre question et recevez une explication claire et pédagogique.",
                bullets = listOf(
                    SlideBullet(
                        icon = Icons.Filled.Psychology,
                        title = "Méthodologie & Raisonnement",
                        description = "Comprenez le principe étape par étape plutôt que la simple solution."
                    ),
                    SlideBullet(
                        icon = Icons.Filled.Calculate,
                        title = "Sciences & Formules Détaillées",
                        description = "Théorèmes, équations mathématiques et réactions chimiques expliqués."
                    ),
                    SlideBullet(
                        icon = Icons.Filled.AutoAwesome,
                        title = "Pédagogie Calibrée par Classe",
                        description = "Du collège au lycée, des réponses adaptées à votre niveau."
                    )
                )
            ),
            PresentationSlide(
                id = 2,
                badgeText = "PROGRESSION & STATISTIQUES",
                badgeIcon = Icons.Filled.Timeline,
                primaryColor = Color(0xFFF59E0B), // Amber Gold
                secondaryColor = Color(0xFFD97706),
                imageResId = R.drawable.onboarding_progress_1786750950345,
                floatingTag1 = "📊 Pics d'Étude 7 Jours",
                floatingTag2 = "🏆 Trophées & Badges",
                title = "Suivez vos progrès & débloquez des trophées",
                subtitle = "Gardez votre motivation au plus haut avec des statistiques graphiques sur vos temps de lecture et vos séries d'assiduité.",
                bullets = listOf(
                    SlideBullet(
                        icon = Icons.Filled.BarChart,
                        title = "Graphiques de Régularité",
                        description = "Visualisez vos pics de révision sur 7 jours et vos temps d'étude."
                    ),
                    SlideBullet(
                        icon = Icons.Filled.MilitaryTech,
                        title = "Badges & Trophées d'Excellence",
                        description = "Débloquez les titres de Major, Assidu et Maître des Révisions."
                    ),
                    SlideBullet(
                        icon = Icons.Filled.Lightbulb,
                        title = "Conseils & Phrases Inspirantes",
                        description = "Chaque jour, des encouragements ciblés pour rester concentré."
                    )
                )
            ),
            PresentationSlide(
                id = 3,
                badgeText = "EXCELLENCE & SOLIDARITÉ NATIONALE",
                badgeIcon = Icons.Filled.EmojiEvents,
                primaryColor = Color(0xFF6366F1), // Royal Indigo
                secondaryColor = Color(0xFF8B5CF6),
                imageResId = R.drawable.img_banner_exam_success_1787227457652,
                floatingTag1 = "🎓 Objectif Mention",
                floatingTag2 = "🇧🇫 Gratuit & Ouvert",
                title = "Votre passeport pour décrocher votre diplôme",
                subtitle = "Rejoignez la communauté des élèves de Ouagadougou, Bobo-Dioulasso, Koudougou, Kaya et de toutes les régions du Burkina Faso.",
                bullets = listOf(
                    SlideBullet(
                        icon = Icons.Filled.Stars,
                        title = "Préparation aux Sessions d'Examen",
                        description = "Arrivez serein et confiant pour affronter les épreuves du BEPC et BAC."
                    ),
                    SlideBullet(
                        icon = Icons.Filled.Groups,
                        title = "Partage & Entraide Scolaire",
                        description = "Partagez et accédez aux meilleures fiches et devoirs corrigés."
                    ),
                    SlideBullet(
                        icon = Icons.Filled.Favorite,
                        title = "Projet 100% Libre et Bénévole",
                        description = "Tous les cours et outils sont gratuits pour chaque enfant du pays."
                    )
                )
            )
        )
    }

    val pagerState = rememberPagerState(pageCount = { slides.size })
    val currentSlide = slides[pagerState.currentPage.coerceIn(0, slides.size - 1)]

    // Dynamic background tint that smoothly adapts as slides change
    val animatedBgColor by animateColorAsState(
        targetValue = currentSlide.primaryColor.copy(alpha = if (isDark) 0.10f else 0.05f),
        animationSpec = tween(durationMillis = 500),
        label = "bgColorAnim"
    )

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(animatedBgColor)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(paddingValues)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // =============================================================
                // 1. TOP PRESENTATION STORY BAR & HEADER
                // =============================================================
                PresentationTopBar(
                    slideCount = slides.size,
                    currentSlideIndex = pagerState.currentPage,
                    currentSlideColor = currentSlide.primaryColor,
                    isDark = isDark,
                    onSkip = {
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(
                                page = slides.size - 1,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
                            )
                        }
                    },
                    onDotClick = { targetIndex ->
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(
                                page = targetIndex,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
                            )
                        }
                    }
                )

                // =============================================================
                // 2. MAIN HORIZONTAL PAGER WITH 3D POWERPOINT ZOOM & PUSH EFFECT
                // =============================================================
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) { pageIndex ->
                    val slide = slides[pageIndex]

                    // Calculate page offset for high-end PowerPoint slide animation
                    val pageOffset = ((pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction)
                    val absOffset = pageOffset.absoluteValue.coerceIn(0f, 1f)

                    // 3D rotation, scaling and depth transformation
                    val scale = 1f - (absOffset * 0.12f)
                    val alpha = 1f - (absOffset * 0.65f)
                    val rotationY = pageOffset * -12f

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                this.scaleX = scale
                                this.scaleY = scale
                                this.alpha = alpha
                                this.rotationY = rotationY
                                this.cameraDistance = 16f * density
                            }
                    ) {
                        SlidePresentationContent(
                            slide = slide,
                            isDark = isDark,
                            isActive = pagerState.currentPage == pageIndex,
                            pageOffset = pageOffset
                        )
                    }
                }

                // =============================================================
                // 3. BOTTOM PRESENTATION NAVIGATION DOCK
                // =============================================================
                PresentationBottomDock(
                    pagerState = pagerState,
                    slideCount = slides.size,
                    currentSlide = currentSlide,
                    isOnline = isOnline,
                    isDark = isDark,
                    onPreviousClick = {
                        if (pagerState.currentPage > 0) {
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(
                                    page = pagerState.currentPage - 1,
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
                                )
                            }
                        }
                    },
                    onNextClick = {
                        if (pagerState.currentPage < slides.size - 1) {
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(
                                    page = pagerState.currentPage + 1,
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
                                )
                            }
                        }
                    },
                    onSignUp = { onNavigateToAuth(true) },
                    onLogin = { onNavigateToAuth(false) }
                )
            }
        }
    }
}

/**
 * Top Segmented Presentation Progress Bar + Logo & Slide Counter
 */
@Composable
private fun PresentationTopBar(
    slideCount: Int,
    currentSlideIndex: Int,
    currentSlideColor: Color,
    isDark: Boolean,
    onSkip: () -> Unit,
    onDotClick: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        // Segmented Progress Bars (PowerPoint / Keynote slide tracker)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(slideCount) { idx ->
                val isCompleted = idx < currentSlideIndex
                val isCurrent = idx == currentSlideIndex
                val barColor = when {
                    isCurrent -> currentSlideColor
                    isCompleted -> currentSlideColor.copy(alpha = 0.55f)
                    else -> if (isDark) Color(0x33FFFFFF) else Color(0x22000000)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.5.dp)
                        .clip(CircleShape)
                        .background(barColor)
                        .clickable { onDotClick(idx) }
                )
            }
        }

        // Header Action Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // App Logo Pill
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isDark) Color(0x331E293B) else Color(0x18007AFF),
                border = BorderStroke(1.dp, currentSlideColor.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.icone_biblio_bf),
                        contentDescription = null,
                        modifier = Modifier
                            .size(19.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        contentScale = ContentScale.Fit
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "BiblioBF 🇧🇫",
                        fontWeight = FontWeight.Black,
                        fontSize = 12.sp,
                        color = currentSlideColor
                    )
                }
            }

            // Skip Button (hidden on the last slide)
            if (currentSlideIndex < slideCount - 1) {
                TextButton(
                    onClick = onSkip,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Passer",
                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = if (isDark) DarkTextSecondary else LightTextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(48.dp))
            }
        }
    }
}

/**
 * Slide Presentation Body with Staggered PowerPoint-style Reveal
 */
@Composable
private fun SlidePresentationContent(
    slide: PresentationSlide,
    isDark: Boolean,
    isActive: Boolean,
    pageOffset: Float
) {
    // Staggered animation triggers when slide becomes active
    var showBadge by remember { mutableStateOf(false) }
    var showHero by remember { mutableStateOf(false) }
    var showTitle by remember { mutableStateOf(false) }
    var showBullets by remember { mutableStateOf(false) }

    LaunchedEffect(isActive) {
        if (isActive) {
            showBadge = true
            delay(70)
            showHero = true
            delay(90)
            showTitle = true
            delay(120)
            showBullets = true
        } else {
            showBadge = false
            showHero = false
            showTitle = false
            showBullets = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. TOP CATEGORY BADGE (Slides down with bounce)
        AnimatedVisibility(
            visible = showBadge,
            enter = fadeIn(animationSpec = tween(280)) + slideInVertically(
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                initialOffsetY = { -it / 2 }
            )
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = slide.primaryColor.copy(alpha = if (isDark) 0.22f else 0.12f),
                border = BorderStroke(1.dp, slide.primaryColor.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = slide.badgeIcon,
                        contentDescription = null,
                        tint = slide.primaryColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = slide.badgeText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        color = slide.primaryColor,
                        letterSpacing = 0.6.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 2. HERO VISUAL SHOWCASE CARD (Parallax depth + breathing animation)
        AnimatedVisibility(
            visible = showHero,
            enter = fadeIn(animationSpec = tween(350)) + scaleIn(
                animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
                initialScale = 0.88f
            )
        ) {
            SlideHeroShowcaseCard(
                slide = slide,
                isDark = isDark,
                pageOffset = pageOffset
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 3. TITLE & SUBTITLE (Keynote typography)
        AnimatedVisibility(
            visible = showTitle,
            enter = fadeIn(animationSpec = tween(300)) + slideInVertically(
                animationSpec = tween(350, easing = FastOutSlowInEasing),
                initialOffsetY = { it / 3 }
            )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = slide.title,
                    fontSize = 21.sp,
                    lineHeight = 27.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = slide.subtitle,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 4. STAGGERED BULLET POINTS (Like PowerPoint animated points)
        AnimatedVisibility(
            visible = showBullets,
            enter = fadeIn(animationSpec = tween(300))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                slide.bullets.forEachIndexed { index, bullet ->
                    StaggeredPresentationBullet(
                        bullet = bullet,
                        index = index,
                        accentColor = slide.primaryColor,
                        isDark = isDark
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

/**
 * Hero Card with Visual Artwork, Ambient Glow, and Floating Chips
 */
@Composable
private fun SlideHeroShowcaseCard(
    slide: PresentationSlide,
    isDark: Boolean,
    pageOffset: Float
) {
    val infiniteTransition = rememberInfiniteTransition(label = "heroFloating")
    val floatOffset by infiniteTransition.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floatingAnim"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .shadow(
                elevation = if (isDark) 12.dp else 6.dp,
                shape = RoundedCornerShape(24.dp),
                spotColor = slide.primaryColor.copy(alpha = 0.45f)
            ),
        shape = RoundedCornerShape(24.dp),
        color = if (isDark) Color(0xFF1E293B) else Color.White,
        border = BorderStroke(1.5.dp, slide.primaryColor.copy(alpha = 0.4f))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Main Image
            Image(
                painter = painterResource(id = slide.imageResId),
                contentDescription = slide.title,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // Parallax effect as user swipes
                        translationX = pageOffset * 40f
                    },
                contentScale = ContentScale.Crop
            )

            // Dynamic Gradient Overlay for contrast and readability
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.15f),
                                Color.Black.copy(alpha = 0.65f)
                            )
                        )
                    )
            )

            // Top-Left Floating Pill
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, slide.primaryColor.copy(alpha = 0.8f)),
                modifier = Modifier
                    .padding(start = 12.dp, top = 12.dp)
                    .align(Alignment.TopStart)
                    .graphicsLayer { translationY = floatOffset }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(slide.primaryColor)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = slide.floatingTag1,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            // Bottom-Right Floating Pill
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.8f)),
                modifier = Modifier
                    .padding(end = 12.dp, bottom = 12.dp)
                    .align(Alignment.BottomEnd)
                    .graphicsLayer { translationY = -floatOffset }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = Color(0xFF10B981),
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = slide.floatingTag2,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    }
}

/**
 * Presentation Bullet Point with Staggered Entrance Animation
 */
@Composable
private fun StaggeredPresentationBullet(
    bullet: SlideBullet,
    index: Int,
    accentColor: Color,
    isDark: Boolean
) {
    var isRevealed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(index * 90L)
        isRevealed = true
    }

    AnimatedVisibility(
        visible = isRevealed,
        enter = fadeIn(animationSpec = tween(280)) + slideInHorizontally(
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
            initialOffsetX = { -it / 3 }
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = if (isDark) Color(0x331E293B) else Color(0x0C007AFF),
            border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Icon Box
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accentColor.copy(alpha = if (isDark) 0.22f else 0.15f))
                        .border(1.dp, accentColor.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = bullet.icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bullet.title,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = bullet.description,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                    )
                }
            }
        }
    }
}

/**
 * Bottom Dock with Animated Slide Dots, Previous/Next, and Sign Up / Login Actions
 */
@Composable
private fun PresentationBottomDock(
    pagerState: PagerState,
    slideCount: Int,
    currentSlide: PresentationSlide,
    isOnline: Boolean,
    isDark: Boolean,
    onPreviousClick: () -> Unit,
    onNextClick: () -> Unit,
    onSignUp: () -> Unit,
    onLogin: () -> Unit
) {
    val isLastPage = pagerState.currentPage == slideCount - 1

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Fluid Slide Indicator Dots
        Row(
            modifier = Modifier.padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(slideCount) { idx ->
                val isSelected = pagerState.currentPage == idx
                val targetWidth = if (isSelected) 30.dp else 8.dp
                val width by animateDpAsState(
                    targetValue = targetWidth,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                    label = "dotWidth"
                )
                val dotColor = if (isSelected) {
                    currentSlide.primaryColor
                } else {
                    if (isDark) Color(0x44FFFFFF) else Color(0x33000000)
                }

                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                        .height(7.dp)
                        .width(width)
                )
            }
        }

        if (!isLastPage) {
            // Navigation Controls: [Précédent] and [Suivant]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Previous Button
                if (pagerState.currentPage > 0) {
                    OutlinedButton(
                        onClick = onPreviousClick,
                        modifier = Modifier
                            .weight(0.4f)
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (isDark) DarkTextPrimary else LightTextPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Précédent",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retour", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                // Next Button
                Button(
                    onClick = onNextClick,
                    modifier = Modifier
                        .weight(if (pagerState.currentPage > 0) 0.6f else 1f)
                        .height(52.dp)
                        .testTag("btn_welcome_next"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = currentSlide.primaryColor)
                ) {
                    Text(
                        text = "Continuer",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else {
            // Final Slide Actions: Sign Up & Login
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (!isOnline) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFEF4444).copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.WifiOff,
                                contentDescription = null,
                                tint = Color(0xFFEF4444),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Aucune connexion Internet • Connexion requise",
                                color = Color(0xFFEF4444),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Primary CTA: Inscription
                Button(
                    onClick = onSignUp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("btn_welcome_signup"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = currentSlide.primaryColor)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PersonAdd,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Créer mon compte scolaire",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Secondary CTA: Connexion
                OutlinedButton(
                    onClick = onLogin,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("btn_welcome_login"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, currentSlide.primaryColor),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = currentSlide.primaryColor)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Login,
                        contentDescription = null,
                        tint = currentSlide.primaryColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "J'ai déjà un compte • Se connecter",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

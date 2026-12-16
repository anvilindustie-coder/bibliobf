package com.example.ui.screens.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.ThemeState
import com.example.util.HapticHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private data class OnboardingViewportMetrics(
    val isTinyHeight: Boolean,
    val isCompactHeight: Boolean,
    val isTallHeight: Boolean,
    val isNarrowWidth: Boolean,
    val isWideWidth: Boolean,
    val fontScale: Float
)

@Composable
fun WelcomeScreen(
    onNavigateToAuth: (isSignUp: Boolean) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isDark = ThemeState.isDarkMode
    val reduceMotion = ThemeState.reduceAnimations
    val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.45f)

    val pagerState = rememberPagerState(pageCount = { 4 })

    BackHandler(enabled = pagerState.currentPage > 0) {
        coroutineScope.launch {
            pagerState.animateScrollToPage(
                page = pagerState.currentPage - 1,
                animationSpec = if (reduceMotion) tween(0) else spring(
                    dampingRatio = 0.85f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    val floatOffsetState = if (reduceMotion) {
        remember { mutableFloatStateOf(0f) }
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "onboarding_float")
        infiniteTransition.animateFloat(
            initialValue = -3f,
            targetValue = 3f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2700, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "illustration_float"
        )
    }

    OnboardingAtmosphericBackground(
        currentPage = pagerState.currentPage,
        isDark = isDark,
        modifier = Modifier.testTag("onboarding_container")
    ) {
        val activeTheme = onboardingPageTheme(pagerState.currentPage)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val metrics = OnboardingViewportMetrics(
                isTinyHeight = maxHeight < 540.dp,
                isCompactHeight = maxHeight < 690.dp,
                isTallHeight = maxHeight >= 850.dp,
                isNarrowWidth = maxWidth < 360.dp,
                isWideWidth = maxWidth >= 600.dp,
                fontScale = fontScale
            )
            val isLandscapeSplit = maxWidth >= 560.dp && maxHeight < 480.dp
            val horizontalPad = if (metrics.isNarrowWidth) 12.dp else 16.dp
            val maxContentWidth = if (isLandscapeSplit) 860.dp else if (metrics.isWideWidth) 580.dp else 480.dp

            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 1. EN-TÊTE : Logo BiblioBF + Raccourci Passer
                OnboardingHeaderBar(
                    isDark = isDark,
                    accentColor = activeTheme.accentColor,
                    metrics = metrics,
                    onSkip = {
                        HapticHelper.performClick(context)
                        onNavigateToAuth(true)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = maxContentWidth)
                        .padding(
                            horizontal = horizontalPad,
                            vertical = when {
                                metrics.isTinyHeight -> 2.dp
                                metrics.isCompactHeight -> 4.dp
                                else -> 8.dp
                            }
                        )
                )

                // 2. PAGER FLUIDE AVEC PARALLAXE SUR LES 4 ÉCRANS
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { pageIndex ->
                    val pageOffset = ((pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction)
                    val absOffset = pageOffset.absoluteValue.coerceIn(0f, 1f)
                    val contentAlpha = if (reduceMotion) 1f else (1f - absOffset * 0.45f).coerceIn(0.2f, 1f)

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("onboarding_page_$pageIndex"),
                        contentAlignment = Alignment.Center
                    ) {
                        OnboardingSlideContent(
                            pageIndex = pageIndex,
                            isCurrentPage = pagerState.currentPage == pageIndex,
                            pageOffset = pageOffset,
                            contentAlpha = contentAlpha,
                            isDark = isDark,
                            reduceMotion = reduceMotion,
                            floatOffsetProvider = { floatOffsetState.value },
                            viewportMetrics = metrics,
                            isLandscapeSplit = isLandscapeSplit,
                            maxContentWidth = maxContentWidth,
                            horizontalPad = horizontalPad
                        )
                    }
                }

                // 3. ZONE INFÉRIEURE : 4 points + boutons Retour / Continuer
                OnboardingBottomControls(
                    currentPage = pagerState.currentPage,
                    isDark = isDark,
                    accentColor = activeTheme.accentColor,
                    reduceMotion = reduceMotion,
                    metrics = metrics,
                    onBack = {
                        HapticHelper.performClick(context)
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(
                                page = (pagerState.currentPage - 1).coerceAtLeast(0),
                                animationSpec = tween(durationMillis = if (reduceMotion) 0 else 280, easing = FastOutSlowInEasing)
                            )
                        }
                    },
                    onNextOrStart = {
                        HapticHelper.performClick(context)
                        if (pagerState.currentPage < 3) {
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(
                                    page = pagerState.currentPage + 1,
                                    animationSpec = tween(durationMillis = if (reduceMotion) 0 else 280, easing = FastOutSlowInEasing)
                                )
                            }
                        } else {
                            onNavigateToAuth(true)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = maxContentWidth)
                        .padding(
                            horizontal = horizontalPad,
                            vertical = if (metrics.isTinyHeight) 6.dp else if (metrics.isCompactHeight) 8.dp else 10.dp
                        )
                )
            }
        }
    }
}

@Composable
private fun OnboardingHeaderBar(
    isDark: Boolean,
    accentColor: Color,
    metrics: OnboardingViewportMetrics,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val logoSize = if (metrics.isTinyHeight) 34.dp else 38.dp
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(11.dp),
                color = Color(0xFF0024B8),
                border = BorderStroke(1.5.dp, Color.White.copy(alpha = if (isDark) 0.25f else 0.75f)),
                shadowElevation = if (isDark) 0.dp else 3.dp
            ) {
                Image(
                    painter = painterResource(id = R.drawable.icone_biblio_bf),
                    contentDescription = "Logo BiblioBF",
                    modifier = Modifier
                        .size(logoSize)
                        .clip(RoundedCornerShape(11.dp)),
                    contentScale = ContentScale.Crop
                )
            }
            Spacer(modifier = Modifier.width(if (metrics.isNarrowWidth) 8.dp else 10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "BiblioBF",
                    fontSize = if (metrics.isTinyHeight) 16.5.sp else 18.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = Color.White
                )
                Text(
                    text = "Bibliothèque éducative",
                    fontSize = if (metrics.isTinyHeight) 10.5.sp else 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = Color.White.copy(alpha = 0.88f)
                )
            }
        }

        Surface(
            onClick = onSkip,
            shape = RoundedCornerShape(20.dp),
            color = if (isDark) OnboardingPalette.CardBgDark.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.95f),
            border = BorderStroke(
                1.dp,
                if (isDark) OnboardingPalette.CardBorderDark else Color.White
            ),
            shadowElevation = if (isDark) 0.dp else 3.dp,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("onboarding_skip_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = if (metrics.isNarrowWidth) 12.dp else 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Passer",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    color = if (isDark) OnboardingPalette.SkyBlue else accentColor
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Passer l'introduction",
                    tint = if (isDark) OnboardingPalette.SkyBlue else accentColor,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun OnboardingSlideContent(
    pageIndex: Int,
    isCurrentPage: Boolean,
    pageOffset: Float,
    contentAlpha: Float,
    isDark: Boolean,
    reduceMotion: Boolean,
    floatOffsetProvider: () -> Float,
    viewportMetrics: OnboardingViewportMetrics,
    isLandscapeSplit: Boolean,
    maxContentWidth: Dp,
    horizontalPad: Dp
) {
    val entryProgress = remember(pageIndex) { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(isCurrentPage, reduceMotion) {
        if (reduceMotion) {
            entryProgress.snapTo(1f)
        } else if (isCurrentPage) {
            entryProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
            )
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = maxContentWidth)
            .padding(horizontal = horizontalPad),
        contentAlignment = Alignment.Center
    ) {
        val narrowWidth = maxWidth < 340.dp || viewportMetrics.isNarrowWidth
        val slideVeryCompact = maxHeight < 380.dp || viewportMetrics.isTinyHeight
        val slideCompact = maxHeight < 510.dp || viewportMetrics.isCompactHeight
        val fontShrink = ((viewportMetrics.fontScale - 1f) * 38f).dp
        val baseIllustrationHeight: Dp = when {
            slideVeryCompact -> (maxHeight * 0.34f).coerceIn(100.dp, 150.dp)
            slideCompact -> (maxHeight * 0.40f).coerceIn(155.dp, 225.dp)
            viewportMetrics.isTallHeight -> (maxHeight * 0.45f).coerceIn(220.dp, 295.dp)
            else -> (maxHeight * 0.42f).coerceIn(185.dp, 255.dp)
        }
        val illustrationHeight = (baseIllustrationHeight - fontShrink).coerceAtLeast(96.dp)

        val (drawableRes, imgDescription) = when (pageIndex) {
            0 -> R.drawable.img_onboarding_library to "Jeune lycéen africain utilisant BiblioBF sur smartphone entouré de livres"
            1 -> R.drawable.img_onboarding_assistant to "Jeune étudiant africain utilisant l'assistant pédagogique BiblioBF"
            2 -> R.drawable.img_onboarding_learn to "Jeune étudiant africain révisant avec livres, flashcards et quiz"
            else -> R.drawable.img_onboarding_community to "Trois jeunes étudiants africains de la communauté BiblioBF"
        }

        val heroParallaxX = if (reduceMotion) 0f else pageOffset * -42f
        val heroScale = if (reduceMotion) {
            1f
        } else {
            (0.95f + 0.05f * entryProgress.value) * (1f - pageOffset.absoluteValue.coerceIn(0f, 1f) * 0.05f)
        }
        val bodyParallaxX = if (reduceMotion) 0f else pageOffset * 18f
        val bodySlideY = if (reduceMotion) 0f else (1f - entryProgress.value) * 16f
        val pageTheme = onboardingPageTheme(pageIndex)

        val panelBackground = if (isDark) Color(0xEC0F172A) else Color(0xF5FFFFFF)
        val panelBorder = if (isDark) pageTheme.haloDark.copy(alpha = 0.25f) else Color.White

        if (isLandscapeSplit) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OnboardingHeroIllustration(
                    drawableRes = drawableRes,
                    pageIndex = pageIndex,
                    contentDescription = imgDescription,
                    isDark = isDark,
                    translationXPx = heroParallaxX,
                    translationYPxProvider = floatOffsetProvider,
                    scale = heroScale,
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight(0.92f)
                        .graphicsLayer { alpha = contentAlpha }
                )

                Surface(
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            alpha = contentAlpha * entryProgress.value
                            translationX = bodyParallaxX
                            translationY = bodySlideY
                        },
                    shape = RoundedCornerShape(24.dp),
                    color = panelBackground,
                    border = BorderStroke(1.dp, panelBorder),
                    shadowElevation = if (isDark) 0.dp else 6.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        OnboardingPageBodyCopy(
                            pageIndex = pageIndex,
                            isDark = isDark,
                            compact = true,
                            veryCompact = true,
                            narrow = narrowWidth,
                            active = isCurrentPage,
                            reduceMotion = reduceMotion
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = if (slideVeryCompact) 2.dp else 4.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(
                    space = if (slideVeryCompact) 6.dp else if (slideCompact) 8.dp else 10.dp,
                    alignment = Alignment.CenterVertically
                )
            ) {
                OnboardingHeroIllustration(
                    drawableRes = drawableRes,
                    pageIndex = pageIndex,
                    contentDescription = imgDescription,
                    isDark = isDark,
                    translationXPx = heroParallaxX,
                    translationYPxProvider = floatOffsetProvider,
                    scale = heroScale,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(illustrationHeight)
                        .graphicsLayer { alpha = contentAlpha }
                )

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = contentAlpha * entryProgress.value
                            translationX = bodyParallaxX
                            translationY = bodySlideY
                        },
                    shape = RoundedCornerShape(24.dp),
                    color = panelBackground,
                    border = BorderStroke(1.dp, panelBorder),
                    shadowElevation = if (isDark) 0.dp else 6.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = if (narrowWidth) 12.dp else 16.dp,
                                vertical = if (slideVeryCompact) 10.dp else if (slideCompact) 13.dp else 16.dp
                            )
                    ) {
                        OnboardingPageBodyCopy(
                            pageIndex = pageIndex,
                            isDark = isDark,
                            compact = slideCompact,
                            veryCompact = slideVeryCompact,
                            narrow = narrowWidth,
                            active = isCurrentPage,
                            reduceMotion = reduceMotion
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingPageBodyCopy(
    pageIndex: Int,
    isDark: Boolean,
    compact: Boolean,
    veryCompact: Boolean,
    narrow: Boolean,
    active: Boolean,
    reduceMotion: Boolean
) {
    when (pageIndex) {
        0 -> Screen1LibraryContent(
            isDark = isDark,
            compact = compact,
            veryCompact = veryCompact,
            narrow = narrow,
            active = active,
            reduceMotion = reduceMotion
        )
        1 -> Screen2AssistantContent(
            isDark = isDark,
            compact = compact,
            veryCompact = veryCompact,
            narrow = narrow,
            active = active,
            reduceMotion = reduceMotion
        )
        2 -> Screen3LearnContent(
            isDark = isDark,
            compact = compact,
            veryCompact = veryCompact,
            narrow = narrow,
            active = active,
            reduceMotion = reduceMotion
        )
        else -> Screen4CommunityContent(
            isDark = isDark,
            compact = compact,
            veryCompact = veryCompact,
            narrow = narrow,
            active = active,
            reduceMotion = reduceMotion
        )
    }
}

@Composable
private fun OnboardingTitleBlock(
    prefix: String,
    highlight: String,
    suffix: String = "",
    subtitle: String,
    isDark: Boolean,
    compact: Boolean,
    veryCompact: Boolean
) {
    val primaryTextColor = if (isDark) OnboardingPalette.TextPrimaryDark else OnboardingPalette.TextPrimaryLight
    val highlightColor = if (isDark) OnboardingPalette.SkyBlue else OnboardingPalette.BiblioBlue
    val secondaryTextColor = if (isDark) OnboardingPalette.TextSecondaryDark else OnboardingPalette.TextSecondaryLight

    val titleSize = when {
        veryCompact -> 17.5.sp
        compact -> 19.5.sp
        else -> 21.5.sp
    }
    val titleLineHeight = when {
        veryCompact -> 21.5.sp
        compact -> 24.5.sp
        else -> 26.5.sp
    }
    val subtitleSize = when {
        veryCompact -> 11.5.sp
        compact -> 12.5.sp
        else -> 13.5.sp
    }
    val subtitleLineHeight = when {
        veryCompact -> 15.5.sp
        compact -> 17.sp
        else -> 18.5.sp
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = buildAnnotatedString {
                append(prefix)
                withStyle(SpanStyle(color = highlightColor)) {
                    append(highlight)
                }
                append(suffix)
            },
            fontSize = titleSize,
            lineHeight = titleLineHeight,
            letterSpacing = (-0.3).sp,
            fontWeight = FontWeight.ExtraBold,
            color = primaryTextColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(if (veryCompact) 5.dp else 7.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(26.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(OnboardingPalette.BiblioBlueBright)
            )
            Box(
                modifier = Modifier
                    .width(10.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(OnboardingPalette.GreenAccent)
            )
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(OnboardingPalette.YellowAccent)
            )
        }

        Spacer(modifier = Modifier.height(if (veryCompact) 5.dp else if (compact) 7.dp else 9.dp))

        Text(
            text = subtitle,
            fontSize = subtitleSize,
            lineHeight = subtitleLineHeight,
            fontWeight = FontWeight.Medium,
            color = secondaryTextColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(0.95f)
        )
    }
}

@Composable
private fun StaggeredItemMotion(
    index: Int,
    active: Boolean,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(active, reduceMotion) {
        if (reduceMotion) {
            progress.snapTo(1f)
        } else if (active) {
            delay(index * 35L)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
            )
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            alpha = progress.value
            translationY = if (reduceMotion) 0f else (1f - progress.value) * 14f
            val s = if (reduceMotion) 1f else 0.96f + 0.04f * progress.value
            scaleX = s
            scaleY = s
        }
    ) {
        content()
    }
}

@Composable
private fun Screen1LibraryContent(
    isDark: Boolean,
    compact: Boolean,
    veryCompact: Boolean,
    narrow: Boolean,
    active: Boolean,
    reduceMotion: Boolean
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (veryCompact) 8.dp else if (compact) 10.dp else 12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        OnboardingTitleBlock(
            prefix = "",
            highlight = "+1 000 000 de cours et sujets",
            suffix = ", toujours avec vous",
            subtitle = "Cours, sujets, astuces et bien plus encore pour réussir vos études !",
            isDark = isDark,
            compact = compact,
            veryCompact = veryCompact
        )

        OnboardingTwoByTwoGrid(
            items = listOf(
                Feature2DItem("Cours", Onboarding2DIconType.COURS, AccentTone.BLUE),
                Feature2DItem("Sujets", Onboarding2DIconType.SUJETS, AccentTone.SKY),
                Feature2DItem("Examens & Corrigés", Onboarding2DIconType.EXAMENS_CORRIGES, AccentTone.GREEN),
                Feature2DItem("Romans", Onboarding2DIconType.ROMANS, AccentTone.YELLOW)
            ),
            isDark = isDark,
            compact = compact,
            veryCompact = veryCompact,
            narrow = narrow,
            active = active,
            reduceMotion = reduceMotion
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Screen2AssistantContent(
    isDark: Boolean,
    compact: Boolean,
    veryCompact: Boolean,
    narrow: Boolean,
    active: Boolean,
    reduceMotion: Boolean
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (veryCompact) 8.dp else if (compact) 10.dp else 12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        OnboardingTitleBlock(
            prefix = "Votre ",
            highlight = "assistant pédagogique",
            suffix = " intelligent",
            subtitle = "Posez vos questions, comprenez vos cours et progressez à votre rythme grâce à votre assistant.",
            isDark = isDark,
            compact = compact,
            veryCompact = veryCompact
        )

        val features = listOf(
            Feature2DItem("Explications des cours", Onboarding2DIconType.ASSISTANT_EXPLICATIONS, AccentTone.BLUE),
            Feature2DItem("Réponses aux questions", Onboarding2DIconType.ASSISTANT_QUESTIONS, AccentTone.SKY),
            Feature2DItem("Aide aux exercices", Onboarding2DIconType.ASSISTANT_EXERCICES, AccentTone.GREEN),
            Feature2DItem("Illustrations pédagogiques", Onboarding2DIconType.ASSISTANT_ILLUSTRATIONS, AccentTone.YELLOW),
            Feature2DItem("Soutien aux révisions", Onboarding2DIconType.ASSISTANT_REVISIONS, AccentTone.BLUE)
        )

        val pillGap = if (veryCompact || narrow) 6.dp else 8.dp
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(pillGap, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(pillGap)
        ) {
            features.forEachIndexed { index, item ->
                StaggeredItemMotion(
                    index = index,
                    active = active,
                    reduceMotion = reduceMotion
                ) {
                    Feature2DPill(
                        item = item,
                        isDark = isDark,
                        compact = compact,
                        veryCompact = veryCompact,
                        narrow = narrow
                    )
                }
            }
        }
    }
}

@Composable
private fun Screen3LearnContent(
    isDark: Boolean,
    compact: Boolean,
    veryCompact: Boolean,
    narrow: Boolean,
    active: Boolean,
    reduceMotion: Boolean
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (veryCompact) 8.dp else if (compact) 10.dp else 12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        OnboardingTitleBlock(
            prefix = "Apprendre ",
            highlight = "autrement",
            subtitle = "Découvrez des méthodes efficaces pour mieux comprendre, mémoriser et réussir.",
            isDark = isDark,
            compact = compact,
            veryCompact = veryCompact
        )

        OnboardingTwoByTwoGrid(
            items = listOf(
                Feature2DItem("Astuces intelligentes", Onboarding2DIconType.ASTUCES, AccentTone.YELLOW),
                Feature2DItem("Quiz interactifs", Onboarding2DIconType.QUIZ, AccentTone.GREEN),
                Feature2DItem("Flashcards", Onboarding2DIconType.FLASHCARDS, AccentTone.BLUE),
                Feature2DItem("Méthodes de travail", Onboarding2DIconType.METHODES, AccentTone.SKY)
            ),
            isDark = isDark,
            compact = compact,
            veryCompact = veryCompact,
            narrow = narrow,
            active = active,
            reduceMotion = reduceMotion
        )
    }
}

@Composable
private fun Screen4CommunityContent(
    isDark: Boolean,
    compact: Boolean,
    veryCompact: Boolean,
    narrow: Boolean,
    active: Boolean,
    reduceMotion: Boolean
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (veryCompact) 8.dp else if (compact) 10.dp else 12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        OnboardingTitleBlock(
            prefix = "Rejoignez la ",
            highlight = "communauté BiblioBF",
            subtitle = "Retrouvez les ressources adaptées à votre classe et démarrez vos révisions dès maintenant.",
            isDark = isDark,
            compact = compact,
            veryCompact = veryCompact
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (narrow) 6.dp else 8.dp)
        ) {
            val items = listOf(
                Feature2DItem("Selon votre classe", Onboarding2DIconType.COMMUNAUTE_CLASSE, AccentTone.BLUE),
                Feature2DItem("À votre rythme", Onboarding2DIconType.COMMUNAUTE_RYTHME, AccentTone.GREEN),
                Feature2DItem("Entraide élèves", Onboarding2DIconType.COMMUNAUTE_ENTRAIDE, AccentTone.YELLOW)
            )
            items.forEachIndexed { index, item ->
                StaggeredItemMotion(
                    index = index,
                    active = active,
                    reduceMotion = reduceMotion,
                    modifier = Modifier.weight(1f)
                ) {
                    Feature2DVerticalTile(
                        item = item,
                        isDark = isDark,
                        compact = compact,
                        veryCompact = veryCompact,
                        narrow = narrow,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

private enum class AccentTone {
    BLUE,
    SKY,
    GREEN,
    YELLOW
}

private data class Feature2DItem(
    val label: String,
    val iconType: Onboarding2DIconType,
    val tone: AccentTone
)

private fun badgeBackground(tone: AccentTone, isDark: Boolean): Color = when (tone) {
    AccentTone.BLUE -> if (isDark) Color(0x330EA5E9) else OnboardingPalette.SoftBlueBg
    AccentTone.SKY -> if (isDark) Color(0x3338BDF8) else Color(0xFFE0F2FE)
    AccentTone.GREEN -> if (isDark) Color(0x3310B981) else OnboardingPalette.SoftGreenBg
    AccentTone.YELLOW -> if (isDark) Color(0x33FACC15) else OnboardingPalette.SoftYellowBg
}

@Composable
private fun OnboardingTwoByTwoGrid(
    items: List<Feature2DItem>,
    isDark: Boolean,
    compact: Boolean,
    veryCompact: Boolean,
    narrow: Boolean,
    active: Boolean,
    reduceMotion: Boolean
) {
    val gap = if (narrow || veryCompact) 7.dp else 9.dp
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            StaggeredItemMotion(0, active, reduceMotion, modifier = Modifier.weight(1f)) {
                Feature2DHorizontalCard(item = items[0], isDark = isDark, compact = compact, veryCompact = veryCompact, narrow = narrow, modifier = Modifier.fillMaxWidth())
            }
            StaggeredItemMotion(1, active, reduceMotion, modifier = Modifier.weight(1f)) {
                Feature2DHorizontalCard(item = items[1], isDark = isDark, compact = compact, veryCompact = veryCompact, narrow = narrow, modifier = Modifier.fillMaxWidth())
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            StaggeredItemMotion(2, active, reduceMotion, modifier = Modifier.weight(1f)) {
                Feature2DHorizontalCard(item = items[2], isDark = isDark, compact = compact, veryCompact = veryCompact, narrow = narrow, modifier = Modifier.fillMaxWidth())
            }
            StaggeredItemMotion(3, active, reduceMotion, modifier = Modifier.weight(1f)) {
                Feature2DHorizontalCard(item = items[3], isDark = isDark, compact = compact, veryCompact = veryCompact, narrow = narrow, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Feature2DHorizontalCard(
    item: Feature2DItem,
    isDark: Boolean,
    compact: Boolean,
    veryCompact: Boolean,
    narrow: Boolean,
    modifier: Modifier = Modifier
) {
    val iconBoxSize = when {
        veryCompact -> 28.dp
        compact -> 31.dp
        else -> 34.dp
    }
    val iconSize = when {
        veryCompact -> 17.dp
        compact -> 19.dp
        else -> 21.dp
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(15.dp),
        color = if (isDark) OnboardingPalette.CardBgDark else OnboardingPalette.CardBgLight,
        border = BorderStroke(
            1.dp,
            if (isDark) OnboardingPalette.CardBorderDark else OnboardingPalette.CardBorderLight
        ),
        shadowElevation = if (isDark) 0.dp else 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (narrow) 8.dp else 10.dp,
                    vertical = if (veryCompact) 6.dp else if (compact) 7.5.dp else 9.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(iconBoxSize)
                    .clip(RoundedCornerShape(10.dp))
                    .background(badgeBackground(item.tone, isDark)),
                contentAlignment = Alignment.Center
            ) {
                Onboarding2DIcon(
                    type = item.iconType,
                    isDark = isDark,
                    size = iconSize
                )
            }
            Spacer(modifier = Modifier.width(if (narrow) 7.dp else 9.dp))
            Text(
                text = item.label,
                fontSize = if (veryCompact || narrow) 11.5.sp else if (compact) 12.sp else 12.5.sp,
                lineHeight = if (veryCompact) 14.sp else 15.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) OnboardingPalette.TextPrimaryDark else OnboardingPalette.TextPrimaryLight,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun Feature2DPill(
    item: Feature2DItem,
    isDark: Boolean,
    compact: Boolean,
    veryCompact: Boolean,
    narrow: Boolean
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isDark) OnboardingPalette.CardBgDark else OnboardingPalette.CardBgLight,
        border = BorderStroke(
            1.dp,
            if (isDark) OnboardingPalette.CardBorderDark else OnboardingPalette.CardBorderLight
        ),
        shadowElevation = if (isDark) 0.dp else 2.dp
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (veryCompact || narrow) 9.dp else 11.dp,
                vertical = if (veryCompact) 5.5.dp else if (compact) 6.5.dp else 7.5.dp
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(if (veryCompact) 23.dp else if (compact) 25.dp else 27.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(badgeBackground(item.tone, isDark)),
                contentAlignment = Alignment.Center
            ) {
                Onboarding2DIcon(
                    type = item.iconType,
                    isDark = isDark,
                    size = if (veryCompact) 16.dp else if (compact) 18.dp else 19.dp
                )
            }
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = item.label,
                fontSize = if (veryCompact || narrow) 11.5.sp else 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) OnboardingPalette.TextPrimaryDark else OnboardingPalette.TextPrimaryLight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun Feature2DVerticalTile(
    item: Feature2DItem,
    isDark: Boolean,
    compact: Boolean,
    veryCompact: Boolean,
    narrow: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(15.dp),
        color = if (isDark) OnboardingPalette.CardBgDark else OnboardingPalette.CardBgLight,
        border = BorderStroke(
            1.dp,
            if (isDark) OnboardingPalette.CardBorderDark else OnboardingPalette.CardBorderLight
        ),
        shadowElevation = if (isDark) 0.dp else 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (narrow) 5.dp else 7.dp,
                    vertical = if (veryCompact) 7.dp else if (compact) 9.dp else 11.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(if (veryCompact) 30.dp else if (compact) 33.dp else 36.dp)
                    .clip(CircleShape)
                    .background(badgeBackground(item.tone, isDark)),
                contentAlignment = Alignment.Center
            ) {
                Onboarding2DIcon(
                    type = item.iconType,
                    isDark = isDark,
                    size = if (veryCompact) 18.dp else if (compact) 20.dp else 22.dp
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = item.label,
                fontSize = if (veryCompact || narrow) 10.5.sp else 11.5.sp,
                lineHeight = if (veryCompact || narrow) 13.5.sp else 14.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) OnboardingPalette.TextPrimaryDark else OnboardingPalette.TextPrimaryLight,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OnboardingBottomControls(
    currentPage: Int,
    isDark: Boolean,
    accentColor: Color,
    reduceMotion: Boolean,
    metrics: OnboardingViewportMetrics,
    onBack: () -> Unit,
    onNextOrStart: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 4 points indicateurs de progression
        Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = if (metrics.isTinyHeight) 6.dp else 10.dp)
        ) {
            repeat(4) { index ->
                val isSelected = currentPage == index
                val dotWidth by animateDpAsState(
                    targetValue = if (isSelected) 24.dp else 7.5.dp,
                    animationSpec = tween(durationMillis = if (reduceMotion) 0 else 220, easing = FastOutSlowInEasing),
                    label = "indicator_width"
                )
                val dotColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        accentColor
                    } else if (isDark) {
                        Color(0xFF334155)
                    } else {
                        accentColor.copy(alpha = 0.28f)
                    },
                    animationSpec = tween(durationMillis = if (reduceMotion) 0 else 220),
                    label = "indicator_color"
                )

                Box(
                    modifier = Modifier
                        .height(7.5.dp)
                        .width(dotWidth)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
        }

        // Boutons confortables avec cible tactile >= 48dp (Retour absent sur l'écran 1)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (currentPage == 0) {
                Spacer(modifier = Modifier.weight(1f))
            }
            if (currentPage > 0) {
                Surface(
                    onClick = onBack,
                    shape = RoundedCornerShape(14.dp),
                    color = if (isDark) OnboardingPalette.CardBgDark else Color.White,
                    contentColor = if (isDark) OnboardingPalette.TextPrimaryDark else OnboardingPalette.TextSecondaryLight,
                    border = BorderStroke(
                        1.dp,
                        if (isDark) OnboardingPalette.CardBorderDark else OnboardingPalette.CardBorderLight
                    ),
                    shadowElevation = if (isDark) 0.dp else 2.dp,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("onboarding_back_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Retour à l'écran précédent",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Retour",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
            }

            Surface(
                onClick = onNextOrStart,
                shape = RoundedCornerShape(14.dp),
                color = accentColor,
                contentColor = Color.White,
                shadowElevation = if (isDark) 0.dp else 3.dp,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("onboarding_next_button")
            ) {
                AnimatedContent(
                    targetState = if (currentPage == 3) "Commencer" else "Continuer",
                    transitionSpec = {
                        if (reduceMotion) {
                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        } else {
                            fadeIn(tween(200)) togetherWith fadeOut(tween(140))
                        }
                    },
                    label = "next_button_label"
                ) { labelText ->
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = labelText,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
    }
}

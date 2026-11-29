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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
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

@Composable
fun WelcomeScreen(
    onNavigateToAuth: (isSignUp: Boolean) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isDark = ThemeState.isDarkMode
    val reduceMotion = ThemeState.reduceAnimations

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

    val floatOffset = if (reduceMotion) {
        0f
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "onboarding_float")
        val value by infiniteTransition.animateFloat(
            initialValue = -4f,
            targetValue = 4f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2700, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "illustration_float"
        )
        value
    }

    OnboardingAtmosphericBackground(
        isDark = isDark,
        modifier = Modifier.testTag("onboarding_container")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. EN-TÊTE : Logo BiblioBF + Raccourci Passer
            OnboardingHeaderBar(
                isDark = isDark,
                onSkip = {
                    HapticHelper.performClick(context)
                    onNavigateToAuth(true)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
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
                        floatOffset = floatOffset
                    )
                }
            }

            // 3. ZONE INFÉRIEURE : 4 points élastiques + boutons discrets Retour / Continuer
            OnboardingBottomControls(
                currentPage = pagerState.currentPage,
                isDark = isDark,
                reduceMotion = reduceMotion,
                onBack = {
                    HapticHelper.performClick(context)
                    coroutineScope.launch {
                        pagerState.animateScrollToPage(
                            page = (pagerState.currentPage - 1).coerceAtLeast(0),
                            animationSpec = if (reduceMotion) tween(0) else spring(
                                dampingRatio = 0.85f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                    }
                },
                onNextOrStart = {
                    HapticHelper.performClick(context)
                    if (pagerState.currentPage < 3) {
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(
                                page = pagerState.currentPage + 1,
                                animationSpec = if (reduceMotion) tween(0) else spring(
                                    dampingRatio = 0.85f,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                        }
                    } else {
                        onNavigateToAuth(true)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            )
        }
    }
}

@Composable
private fun OnboardingHeaderBar(
    isDark: Boolean,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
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
                shape = RoundedCornerShape(12.dp),
                color = if (isDark) OnboardingPalette.CardBgDark else Color.White,
                shadowElevation = if (isDark) 0.dp else 2.dp
            ) {
                Image(
                    painter = painterResource(id = R.drawable.icone_biblio_bf),
                    contentDescription = "Logo BiblioBF",
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "BiblioBF",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (isDark) OnboardingPalette.SkyBlue else OnboardingPalette.BiblioBlue
                )
                Text(
                    text = "Bibliothèque éducative",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (isDark) OnboardingPalette.TextSecondaryDark else OnboardingPalette.TextSecondaryLight
                )
            }
        }

        Surface(
            onClick = onSkip,
            shape = RoundedCornerShape(20.dp),
            color = if (isDark) OnboardingPalette.CardBgDark else Color.White.copy(alpha = 0.92f),
            border = BorderStroke(
                1.dp,
                if (isDark) OnboardingPalette.CardBorderDark else OnboardingPalette.CardBorderLight
            ),
            shadowElevation = if (isDark) 0.dp else 2.dp,
            modifier = Modifier.testTag("onboarding_skip_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Passer",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    color = if (isDark) OnboardingPalette.SkyBlue else OnboardingPalette.BiblioBlue
                )
                Spacer(modifier = Modifier.width(5.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Passer l'introduction",
                    tint = if (isDark) OnboardingPalette.SkyBlue else OnboardingPalette.BiblioBlue,
                    modifier = Modifier.size(16.dp)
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
    floatOffset: Float
) {
    val entryProgress = remember(pageIndex) { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(isCurrentPage, reduceMotion) {
        if (reduceMotion) {
            entryProgress.snapTo(1f)
        } else if (isCurrentPage) {
            entryProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 560.dp)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        val narrowWidth = maxWidth < 360.dp
        val compactHeight = maxHeight < 520.dp
        val veryCompact = maxHeight < 420.dp
        val illustrationHeight: Dp = if (compactHeight) {
            (maxHeight * 0.34f).coerceIn(130.dp, 210.dp)
        } else {
            (maxHeight * 0.45f).coerceIn(220.dp, 315.dp)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = if (veryCompact) 4.dp else 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (compactHeight) Arrangement.spacedBy(if (veryCompact) 6.dp else 10.dp) else Arrangement.SpaceEvenly
        ) {
            val (drawableRes, imgDescription) = when (pageIndex) {
                0 -> R.drawable.img_onboarding_library to "Jeune lycéen africain bien coiffé utilisant BiblioBF sur smartphone entouré de livres"
                1 -> R.drawable.img_onboarding_assistant to "Jeune étudiant africain bien coiffé utilisant l'assistant pédagogique BiblioBF"
                2 -> R.drawable.img_onboarding_learn to "Jeune étudiant africain bien coiffé révisant avec livres, flashcards et quiz"
                else -> R.drawable.img_onboarding_community to "Trois jeunes étudiants africains bien coiffés de la communauté BiblioBF"
            }

            val heroParallaxX = if (reduceMotion) 0f else pageOffset * -48f
            val heroScale = if (reduceMotion) {
                1f
            } else {
                (0.94f + 0.06f * entryProgress.value) * (1f - pageOffset.absoluteValue.coerceIn(0f, 1f) * 0.06f)
            }

            // Grande illustration sans bordure, fondue avec l'arrière-plan bleu ciel
            OnboardingHeroIllustration(
                drawableRes = drawableRes,
                contentDescription = imgDescription,
                isDark = isDark,
                translationXPx = heroParallaxX,
                translationYPx = floatOffset,
                scale = heroScale,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(illustrationHeight)
                    .graphicsLayer { alpha = contentAlpha }
            )

            // Contenu textuel + cartes propres avec parallaxe douce et entrée fluide
            val bodyParallaxX = if (reduceMotion) 0f else pageOffset * 20f
            val bodySlideY = if (reduceMotion) 0f else (1f - entryProgress.value) * 24f

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .graphicsLayer {
                        alpha = contentAlpha * entryProgress.value
                        translationX = bodyParallaxX
                        translationY = bodySlideY
                    }
            ) {
                when (pageIndex) {
                    0 -> Screen1LibraryContent(isDark = isDark, compact = compactHeight, narrow = narrowWidth, active = isCurrentPage, reduceMotion = reduceMotion)
                    1 -> Screen2AssistantContent(isDark = isDark, compact = compactHeight, active = isCurrentPage, reduceMotion = reduceMotion)
                    2 -> Screen3LearnContent(isDark = isDark, compact = compactHeight, narrow = narrowWidth, active = isCurrentPage, reduceMotion = reduceMotion)
                    else -> Screen4CommunityContent(isDark = isDark, compact = compactHeight, narrow = narrowWidth, active = isCurrentPage, reduceMotion = reduceMotion)
                }
            }
        }
    }
}

@Composable
private fun OnboardingTitleBlock(
    prefix: String,
    highlight: String,
    suffix: String = "",
    subtitle: String,
    isDark: Boolean,
    compact: Boolean
) {
    val primaryTextColor = if (isDark) OnboardingPalette.TextPrimaryDark else OnboardingPalette.TextPrimaryLight
    val highlightColor = if (isDark) OnboardingPalette.SkyBlue else OnboardingPalette.BiblioBlue
    val secondaryTextColor = if (isDark) OnboardingPalette.TextSecondaryDark else OnboardingPalette.TextSecondaryLight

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
            fontSize = if (compact) 22.sp else 26.sp,
            lineHeight = if (compact) 27.sp else 32.5.sp,
            letterSpacing = (-0.3).sp,
            fontWeight = FontWeight.ExtraBold,
            color = primaryTextColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(32.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(OnboardingPalette.BiblioBlueBright)
            )
            Box(
                modifier = Modifier
                    .width(13.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(OnboardingPalette.GreenAccent)
            )
            Box(
                modifier = Modifier
                    .width(8.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(OnboardingPalette.YellowAccent)
            )
        }

        Spacer(modifier = Modifier.height(if (compact) 8.dp else 11.dp))

        Text(
            text = subtitle,
            fontSize = if (compact) 13.5.sp else 15.5.sp,
            lineHeight = if (compact) 19.sp else 22.sp,
            fontWeight = FontWeight.Medium,
            color = secondaryTextColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(0.96f)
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
            delay(index * 45L)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.80f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            alpha = progress.value
            translationY = if (reduceMotion) 0f else (1f - progress.value) * 18f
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
    narrow: Boolean,
    active: Boolean,
    reduceMotion: Boolean
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 11.dp else 16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        OnboardingTitleBlock(
            prefix = "",
            highlight = "+1 000 000 de documents",
            suffix = " à votre disposition",
            subtitle = "Cours, sujets, astuces et bien plus encore pour réussir vos études !",
            isDark = isDark,
            compact = compact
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
    active: Boolean,
    reduceMotion: Boolean
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 11.dp else 16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        OnboardingTitleBlock(
            prefix = "Votre ",
            highlight = "assistant pédagogique",
            suffix = " intelligent",
            subtitle = "Posez vos questions, comprenez vos cours et progressez à votre rythme grâce à votre assistant.",
            isDark = isDark,
            compact = compact
        )

        val features = listOf(
            Feature2DItem("Explications des cours", Onboarding2DIconType.ASSISTANT_EXPLICATIONS, AccentTone.BLUE),
            Feature2DItem("Réponses aux questions", Onboarding2DIconType.ASSISTANT_QUESTIONS, AccentTone.SKY),
            Feature2DItem("Aide aux exercices", Onboarding2DIconType.ASSISTANT_EXERCICES, AccentTone.GREEN),
            Feature2DItem("Illustrations pédagogiques", Onboarding2DIconType.ASSISTANT_ILLUSTRATIONS, AccentTone.YELLOW),
            Feature2DItem("Soutien aux révisions", Onboarding2DIconType.ASSISTANT_REVISIONS, AccentTone.BLUE)
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            features.forEachIndexed { index, item ->
                StaggeredItemMotion(
                    index = index,
                    active = active,
                    reduceMotion = reduceMotion
                ) {
                    Feature2DPill(item = item, isDark = isDark, compact = compact)
                }
            }
        }
    }
}

@Composable
private fun Screen3LearnContent(
    isDark: Boolean,
    compact: Boolean,
    narrow: Boolean,
    active: Boolean,
    reduceMotion: Boolean
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 11.dp else 16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        OnboardingTitleBlock(
            prefix = "Apprendre ",
            highlight = "autrement",
            subtitle = "Découvrez des méthodes efficaces pour mieux comprendre, mémoriser et réussir.",
            isDark = isDark,
            compact = compact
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
    narrow: Boolean,
    active: Boolean,
    reduceMotion: Boolean
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 11.dp else 16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        OnboardingTitleBlock(
            prefix = "Rejoignez la ",
            highlight = "communauté BiblioBF",
            subtitle = "Retrouvez les ressources adaptées à votre classe et démarrez vos révisions dès maintenant.",
            isDark = isDark,
            compact = compact
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (narrow) 8.dp else 10.dp)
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
    narrow: Boolean,
    active: Boolean,
    reduceMotion: Boolean
) {
    val gap = if (narrow) 10.dp else 12.dp
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            StaggeredItemMotion(0, active, reduceMotion, modifier = Modifier.weight(1f)) {
                Feature2DHorizontalCard(item = items[0], isDark = isDark, compact = compact, narrow = narrow, modifier = Modifier.fillMaxWidth())
            }
            StaggeredItemMotion(1, active, reduceMotion, modifier = Modifier.weight(1f)) {
                Feature2DHorizontalCard(item = items[1], isDark = isDark, compact = compact, narrow = narrow, modifier = Modifier.fillMaxWidth())
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            StaggeredItemMotion(2, active, reduceMotion, modifier = Modifier.weight(1f)) {
                Feature2DHorizontalCard(item = items[2], isDark = isDark, compact = compact, narrow = narrow, modifier = Modifier.fillMaxWidth())
            }
            StaggeredItemMotion(3, active, reduceMotion, modifier = Modifier.weight(1f)) {
                Feature2DHorizontalCard(item = items[3], isDark = isDark, compact = compact, narrow = narrow, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Feature2DHorizontalCard(
    item: Feature2DItem,
    isDark: Boolean,
    compact: Boolean,
    narrow: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = if (isDark) OnboardingPalette.CardBgDark else OnboardingPalette.CardBgLight,
        border = BorderStroke(
            1.dp,
            if (isDark) OnboardingPalette.CardBorderDark else OnboardingPalette.CardBorderLight
        ),
        shadowElevation = if (isDark) 0.dp else 3.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (narrow) 10.dp else 13.dp,
                    vertical = if (compact) 9.dp else 13.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 34.dp else 42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(badgeBackground(item.tone, isDark)),
                contentAlignment = Alignment.Center
            ) {
                Onboarding2DIcon(
                    type = item.iconType,
                    isDark = isDark,
                    size = if (compact) 21.dp else 26.dp
                )
            }
            Spacer(modifier = Modifier.width(if (narrow) 8.dp else 11.dp))
            Text(
                text = item.label,
                fontSize = if (compact) 12.sp else if (narrow) 13.5.sp else 14.5.sp,
                lineHeight = if (compact) 15.sp else 18.sp,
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
    compact: Boolean
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isDark) OnboardingPalette.CardBgDark else OnboardingPalette.CardBgLight,
        border = BorderStroke(
            1.dp,
            if (isDark) OnboardingPalette.CardBorderDark else OnboardingPalette.CardBorderLight
        ),
        shadowElevation = if (isDark) 0.dp else 2.dp
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 11.dp else 14.dp,
                vertical = if (compact) 8.dp else 10.dp
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 28.dp else 32.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(badgeBackground(item.tone, isDark)),
                contentAlignment = Alignment.Center
            ) {
                Onboarding2DIcon(type = item.iconType, isDark = isDark, size = if (compact) 19.dp else 22.dp)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = item.label,
                fontSize = if (compact) 12.5.sp else 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) OnboardingPalette.TextPrimaryDark else OnboardingPalette.TextPrimaryLight,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun Feature2DVerticalTile(
    item: Feature2DItem,
    isDark: Boolean,
    compact: Boolean,
    narrow: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = if (isDark) OnboardingPalette.CardBgDark else OnboardingPalette.CardBgLight,
        border = BorderStroke(
            1.dp,
            if (isDark) OnboardingPalette.CardBorderDark else OnboardingPalette.CardBorderLight
        ),
        shadowElevation = if (isDark) 0.dp else 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (narrow) 6.dp else 8.dp, vertical = if (compact) 10.dp else 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 36.dp else 44.dp)
                    .clip(CircleShape)
                    .background(badgeBackground(item.tone, isDark)),
                contentAlignment = Alignment.Center
            ) {
                Onboarding2DIcon(type = item.iconType, isDark = isDark, size = if (compact) 21.dp else 25.dp)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = item.label,
                fontSize = if (compact) 11.5.sp else 13.sp,
                lineHeight = if (compact) 14.5.sp else 16.5.sp,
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
    reduceMotion: Boolean,
    onBack: () -> Unit,
    onNextOrStart: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 4 points indicateurs de progression avec ressort doux
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 14.dp)
        ) {
            repeat(4) { index ->
                val isSelected = currentPage == index
                val dotWidth by animateDpAsState(
                    targetValue = if (isSelected) 28.dp else 8.5.dp,
                    animationSpec = if (reduceMotion) tween(0) else spring(
                        dampingRatio = 0.72f,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "indicator_width"
                )
                val dotColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        OnboardingPalette.BiblioBlue
                    } else if (isDark) {
                        Color(0xFF334155)
                    } else {
                        Color(0xFFBAE6FD)
                    },
                    animationSpec = tween(durationMillis = if (reduceMotion) 0 else 250),
                    label = "indicator_color"
                )

                Box(
                    modifier = Modifier
                        .height(8.5.dp)
                        .width(dotWidth)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
        }

        // Boutons confortables et lisibles (Retour absent sur l'écran 1)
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
                    shape = RoundedCornerShape(16.dp),
                    color = if (isDark) OnboardingPalette.CardBgDark else Color.White,
                    contentColor = if (isDark) OnboardingPalette.TextPrimaryDark else OnboardingPalette.TextSecondaryLight,
                    border = BorderStroke(
                        1.dp,
                        if (isDark) OnboardingPalette.CardBorderDark else OnboardingPalette.CardBorderLight
                    ),
                    shadowElevation = if (isDark) 0.dp else 2.dp,
                    modifier = Modifier.testTag("onboarding_back_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Retour à l'écran précédent",
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Retour",
                            fontSize = 14.5.sp,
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
                shape = RoundedCornerShape(16.dp),
                color = OnboardingPalette.BiblioBlue,
                contentColor = Color.White,
                shadowElevation = if (isDark) 0.dp else 3.dp,
                modifier = Modifier.testTag("onboarding_next_button")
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
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = labelText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

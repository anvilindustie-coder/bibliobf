package com.example.ui.components

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AcademicBluePrimary
import com.example.ui.theme.SkyBlueLight
import com.example.ui.theme.ThemeState
import com.example.util.AiCorrectionPromptHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val BUBBLE_PREFS_NAME = "bibliobf_ui_prefs"
private const val KEY_BUBBLE_RIGHT = "ai_bubble_on_right"
private const val KEY_BUBBLE_Y_FRAC = "ai_bubble_y_frac"

/**
 * Shared process-wide state so the floating AI bubble preserves its exact position
 * and asleep/dimmed state across screen transitions, and gently wakes up only when
 * continuous scrolling suggests the student may be looking for help.
 */
object FloatingAiBubbleState {
    var isIdleDimmed by mutableStateOf(false)
    var isOnRightEdge by mutableStateOf(true)
    var yFrac by mutableFloatStateOf(0.72f)
    var positionLoadedFromPrefs by mutableStateOf(false)

    var activeScrollPromptRoute by mutableStateOf<String?>(null)
    var scrollSuggestionTick by mutableIntStateOf(0)

    private val suggestedRoutesInSession = mutableSetOf<String>()
    private var lastScrollRouteKey: String? = null
    private var lastScrollEventMs: Long = 0L
    private var scrollBurstCount: Int = 0

    internal fun normalizeRouteKey(route: String?): String {
        return route?.lowercase()?.substringBefore("/")?.substringBefore("?").orEmpty()
    }

    /**
     * Call from scrollable screens (Library, Learn, Detail, etc.) when the user scrolls.
     * After repeated continuous scrolling bursts on the same screen, triggers a single
     * polite contextual suggestion pill (at most once per route per session).
     */
    fun notifyScrollActivity(route: String) {
        val key = normalizeRouteKey(route)
        if (key.isBlank() || key in suggestedRoutesInSession) return

        val now = System.currentTimeMillis()
        if (key != lastScrollRouteKey || (now - lastScrollEventMs) > 4000L) {
            lastScrollRouteKey = key
            scrollBurstCount = 1
            lastScrollEventMs = now
            return
        }

        // Ignore duplicate rapid ticks inside the same gesture window
        if ((now - lastScrollEventMs) < 320L) return

        lastScrollEventMs = now
        scrollBurstCount++
        if (scrollBurstCount >= 4) {
            suggestedRoutesInSession.add(key)
            activeScrollPromptRoute = key
            scrollSuggestionTick++
            scrollBurstCount = 0
        }
    }
}

/**
 * Floating, throwable AI Assistant bubble shown across non-reading, non-home screens.
 * - Preserves exact position and asleep/dimmed state across route transitions.
 * - Does NOT pop a predefined message on every screen entry.
 * - Gently expands once per route if continuous scrolling suggests the student is searching.
 * - Tapping the circular bubble opens the assistant silently (no auto-sent message).
 * - Tapping the expanded suggestion pill opens the assistant with that question posted
 *   by the AI itself (assistant bubble), so the student simply replies.
 */
@Composable
fun FloatingAiBubbleOverlay(
    currentRoute: String?,
    onOpenAssistant: (contextPrompt: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.applicationContext.getSharedPreferences(BUBBLE_PREFS_NAME, Context.MODE_PRIVATE)
    }

    // Hydrate saved edge/vertical position once per process
    LaunchedEffect(Unit) {
        if (!FloatingAiBubbleState.positionLoadedFromPrefs) {
            FloatingAiBubbleState.isOnRightEdge = prefs.getBoolean(KEY_BUBBLE_RIGHT, true)
            FloatingAiBubbleState.yFrac = prefs.getFloat(KEY_BUBBLE_Y_FRAC, 0.72f).coerceIn(0f, 1f)
            FloatingAiBubbleState.positionLoadedFromPrefs = true
        }
    }

    val routeKey = remember(currentRoute) { FloatingAiBubbleState.normalizeRouteKey(currentRoute) }
    val promptForRoute = remember(routeKey) { resolveContextualPrompt(routeKey) }
    val isDark = ThemeState.isDarkMode
    val coroutineScope = rememberCoroutineScope()

    var isExpanded by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var isFlinging by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }

    // On route change, collapse any open pill WITHOUT waking up an already asleep/dimmed bubble
    LaunchedEffect(routeKey) {
        isExpanded = false
    }

    // Gently offer help ONLY when continuous scrolling triggers on this route
    LaunchedEffect(FloatingAiBubbleState.scrollSuggestionTick) {
        val tick = FloatingAiBubbleState.scrollSuggestionTick
        val targetRoute = FloatingAiBubbleState.activeScrollPromptRoute
        if (tick > 0 && targetRoute != null && targetRoute == routeKey && promptForRoute != null) {
            if (!isDragging && !isFlinging) {
                FloatingAiBubbleState.isIdleDimmed = false
                isExpanded = true
                delay(4800L)
                isExpanded = false
                interactionTick++
            }
        }
    }

    // Gently lower opacity when untouched and collapsed; stays dimmed across route changes once asleep
    LaunchedEffect(interactionTick, isExpanded, isDragging, isFlinging) {
        if (isExpanded || isDragging || isFlinging) {
            FloatingAiBubbleState.isIdleDimmed = false
        } else if (!FloatingAiBubbleState.isIdleDimmed) {
            delay(3800L)
            FloatingAiBubbleState.isIdleDimmed = true
        }
    }

    val isIdleDimmed = FloatingAiBubbleState.isIdleDimmed
    val bubbleAlpha by animateFloatAsState(
        targetValue = when {
            isDragging || isFlinging || isExpanded -> 1f
            isIdleDimmed -> 0.44f
            else -> 0.94f
        },
        animationSpec = tween(durationMillis = if (isIdleDimmed) 450 else 180),
        label = "floating_ai_alpha"
    )

    val containerColor = if (isDark) Color(0xFF1E293B) else AcademicBluePrimary
    val contentColor = if (isDark) SkyBlueLight else Color.White
    val borderColor = if (isDark) SkyBlueLight.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.25f)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val bubbleSizeDp = 52.dp
        val edgeMarginDp = 12.dp
        val topMinDp = 72.dp
        val bottomSafeDp = 20.dp

        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val bubbleSizePx = with(density) { bubbleSizeDp.toPx() }
        val edgeMarginPx = with(density) { edgeMarginDp.toPx() }
        val topMinPx = with(density) { topMinDp.toPx() }
        val bottomSafePx = with(density) { bottomSafeDp.toPx() }

        val minX = edgeMarginPx
        val maxX = (maxWidthPx - bubbleSizePx - edgeMarginPx).coerceAtLeast(minX)
        val minY = topMinPx
        val maxY = (maxHeightPx - bubbleSizePx - bottomSafePx).coerceAtLeast(minY)
        val yRange = (maxY - minY).coerceAtLeast(1f)

        var initialized by remember { mutableStateOf(false) }
        val isOnRightEdge = FloatingAiBubbleState.isOnRightEdge
        val initialYFrac = FloatingAiBubbleState.yFrac.coerceIn(0f, 1f)

        val animX = remember { Animatable(if (isOnRightEdge) maxX else minX) }
        val animY = remember { Animatable((minY + yRange * initialYFrac).coerceIn(minY, maxY)) }
        val squashX = remember { Animatable(1f) }
        val squashY = remember { Animatable(1f) }

        // Restore shared position and clamp cleanly on rotation / split-screen / tablet unfold
        LaunchedEffect(maxX, maxY, isOnRightEdge) {
            val targetX = if (FloatingAiBubbleState.isOnRightEdge) maxX else minX
            if (!initialized) {
                animX.snapTo(targetX)
                val restoredY = (minY + yRange * FloatingAiBubbleState.yFrac.coerceIn(0f, 1f))
                    .coerceIn(minY, maxY)
                animY.snapTo(restoredY)
                initialized = true
            } else if (!isDragging && !isFlinging) {
                animX.snapTo(targetX)
                animY.snapTo(animY.value.coerceIn(minY, maxY))
            }
        }

        val maxPillWidth = (maxWidth - 32.dp).coerceIn(180.dp, 290.dp)

        fun persistPosition(onRight: Boolean, targetY: Float) {
            val frac = ((targetY - minY) / yRange).coerceIn(0f, 1f)
            FloatingAiBubbleState.isOnRightEdge = onRight
            FloatingAiBubbleState.yFrac = frac
            prefs.edit()
                .putBoolean(KEY_BUBBLE_RIGHT, onRight)
                .putFloat(KEY_BUBBLE_Y_FRAC, frac)
                .apply()
        }

        fun launchThrowAndBounce(velocityX: Float, velocityY: Float) {
            isFlinging = true
            FloatingAiBubbleState.isIdleDimmed = false
            val clampedVx = velocityX.coerceIn(-4600f, 4600f)
            val clampedVy = velocityY.coerceIn(-4200f, 4200f)

            val snapRight = when {
                clampedVx > 420f -> true
                clampedVx < -420f -> false
                else -> (animX.value + bubbleSizePx / 2f) >= (maxWidthPx / 2f)
            }
            val targetX = if (snapRight) maxX else minX
            val projectedY = (animY.value + clampedVy * 0.24f).coerceIn(minY, maxY)

            persistPosition(snapRight, projectedY)

            val throwStrength = ((abs(clampedVx) + abs(clampedVy)) / 3600f).coerceIn(0.25f, 1f)

            coroutineScope.launch {
                val xJob = launch {
                    animX.animateTo(
                        targetValue = targetX,
                        animationSpec = spring(
                            dampingRatio = 0.48f,
                            stiffness = 380f
                        ),
                        initialVelocity = clampedVx
                    )
                }
                val yJob = launch {
                    animY.animateTo(
                        targetValue = projectedY,
                        animationSpec = spring(
                            dampingRatio = 0.56f,
                            stiffness = 340f
                        ),
                        initialVelocity = clampedVy
                    )
                }
                // Playful squash-and-stretch impulse simulating a soft rubber ball impact
                val squashJob = launch {
                    delay((110L + (1f - throwStrength) * 40f).toLong())
                    squashX.snapTo(1f - 0.14f * throwStrength)
                    squashY.snapTo(1f + 0.14f * throwStrength)
                    launch {
                        squashX.animateTo(
                            1f,
                            spring(dampingRatio = 0.42f, stiffness = 520f)
                        )
                    }
                    squashY.animateTo(
                        1f,
                        spring(dampingRatio = 0.42f, stiffness = 520f)
                    )
                }

                xJob.join()
                yJob.join()
                squashJob.join()
                isFlinging = false
                interactionTick++
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            val anchoredRight = isOnRightEdge && !isDragging && !isFlinging
            val rowModifier = if (anchoredRight) {
                Modifier
                    .offset {
                        IntOffset(
                            x = 0,
                            y = animY.value.roundToInt()
                        )
                    }
                    .align(Alignment.TopEnd)
                    .padding(end = edgeMarginDp)
            } else {
                Modifier
                    .offset {
                        IntOffset(
                            x = animX.value.roundToInt(),
                            y = animY.value.roundToInt()
                        )
                    }
                    .align(Alignment.TopStart)
            }

            val dragHandlerModifier = Modifier.pointerInput(maxX, maxY) {
                val velocityTracker = VelocityTracker()
                detectDragGestures(
                    onDragStart = {
                        velocityTracker.resetTracking()
                        isDragging = true
                        isFlinging = false
                        isExpanded = false
                        FloatingAiBubbleState.isIdleDimmed = false
                        coroutineScope.launch {
                            animX.stop()
                            animY.stop()
                            squashX.animateTo(1.08f, spring(stiffness = Spring.StiffnessMediumLow))
                            squashY.animateTo(1.08f, spring(stiffness = Spring.StiffnessMediumLow))
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        val v = velocityTracker.calculateVelocity()
                        launchThrowAndBounce(v.x, v.y)
                    },
                    onDragEnd = {
                        isDragging = false
                        val v = velocityTracker.calculateVelocity()
                        launchThrowAndBounce(v.x, v.y)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val rawNextX = animX.value + dragAmount.x
                        val rawNextY = animY.value + dragAmount.y
                        val elasticX = when {
                            rawNextX < minX -> minX + (rawNextX - minX) * 0.28f
                            rawNextX > maxX -> maxX + (rawNextX - maxX) * 0.28f
                            else -> rawNextX
                        }
                        val elasticY = when {
                            rawNextY < minY -> minY + (rawNextY - minY) * 0.28f
                            rawNextY > maxY -> maxY + (rawNextY - maxY) * 0.28f
                            else -> rawNextY
                        }
                        coroutineScope.launch {
                            animX.snapTo(elasticX)
                            animY.snapTo(elasticY)
                        }
                        velocityTracker.addPosition(
                            change.uptimeMillis,
                            androidx.compose.ui.geometry.Offset(elasticX, elasticY)
                        )
                    }
                )
            }

            Row(
                modifier = rowModifier
                    .alpha(bubbleAlpha)
                    .then(dragHandlerModifier),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (anchoredRight) {
                    ExpandablePromptPill(
                        visible = isExpanded && promptForRoute != null,
                        promptText = promptForRoute.orEmpty(),
                        containerColor = containerColor,
                        contentColor = contentColor,
                        borderColor = borderColor,
                        expandFromEnd = true,
                        maxPillWidth = maxPillWidth - bubbleSizeDp,
                        onClick = {
                            isExpanded = false
                            interactionTick++
                            val opener = promptForRoute?.let { AiCorrectionPromptHelper.encodeAiOpener(it) }
                            onOpenAssistant(opener)
                        }
                    )
                }

                // Tapping the circular bubble opens the assistant silently (NO auto-sent user message!)
                Surface(
                    shape = CircleShape,
                    color = containerColor,
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier
                        .size(bubbleSizeDp)
                        .graphicsLayer {
                            scaleX = squashX.value
                            scaleY = squashY.value
                        }
                        .shadow(elevation = if (isDragging || isFlinging) 12.dp else 5.dp, shape = CircleShape)
                        .clickable {
                            val wasExpanded = isExpanded && promptForRoute != null
                            isExpanded = false
                            FloatingAiBubbleState.isIdleDimmed = false
                            interactionTick++
                            if (wasExpanded) {
                                onOpenAssistant(AiCorrectionPromptHelper.encodeAiOpener(promptForRoute!!))
                            } else {
                                onOpenAssistant(null)
                            }
                        }
                        .testTag("floating_ai_bubble")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.SmartToy,
                            contentDescription = "Assistant intelligent",
                            tint = contentColor,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                if (!anchoredRight && !isDragging && !isFlinging) {
                    ExpandablePromptPill(
                        visible = isExpanded && promptForRoute != null,
                        promptText = promptForRoute.orEmpty(),
                        containerColor = containerColor,
                        contentColor = contentColor,
                        borderColor = borderColor,
                        expandFromEnd = false,
                        maxPillWidth = maxPillWidth - bubbleSizeDp,
                        onClick = {
                            isExpanded = false
                            interactionTick++
                            val opener = promptForRoute?.let { AiCorrectionPromptHelper.encodeAiOpener(it) }
                            onOpenAssistant(opener)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandablePromptPill(
    visible: Boolean,
    promptText: String,
    containerColor: Color,
    contentColor: Color,
    borderColor: Color,
    expandFromEnd: Boolean,
    maxPillWidth: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)) + expandHorizontally(
            animationSpec = tween(260),
            expandFrom = if (expandFromEnd) Alignment.End else Alignment.Start
        ),
        exit = fadeOut(tween(200)) + shrinkHorizontally(
            animationSpec = tween(220),
            shrinkTowards = if (expandFromEnd) Alignment.End else Alignment.Start
        )
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = 6.dp,
            modifier = Modifier
                .widthIn(max = maxPillWidth.coerceAtLeast(150.dp))
                .height(44.dp)
                .clickable(onClick = onClick)
                .testTag("floating_ai_prompt_pill")
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 14.dp)
            ) {
                Text(
                    text = promptText,
                    color = contentColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun resolveContextualPrompt(routeKey: String?): String? {
    if (routeKey.isNullOrBlank()) return null
    val r = routeKey.lowercase()
    return when {
        r.startsWith("library") -> "Tu cherches un sujet précis ? Dis-moi lequel."
        r.startsWith("detail") || r.startsWith("document") -> "Tu veux qu'on voie ce document ensemble ?"
        r.startsWith("search") -> "Que cherches-tu exactement ? Je peux t'aider."
        r.startsWith("learn") -> "Quel chapitre veux-tu réviser aujourd'hui ?"
        r.startsWith("novels") -> "Quel roman ou thème t'intéresse ?"
        r.startsWith("upload") -> "Tu as besoin d'aide pour publier ce fichier ?"
        r.startsWith("profile") -> "Veux-tu qu'on organise ta révision de la semaine ?"
        else -> null
    }
}

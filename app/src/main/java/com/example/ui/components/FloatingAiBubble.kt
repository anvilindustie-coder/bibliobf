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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val BUBBLE_PREFS_NAME = "bibliobf_ui_prefs"
private const val KEY_BUBBLE_RIGHT = "ai_bubble_on_right"
private const val KEY_BUBBLE_Y_FRAC = "ai_bubble_y_frac"

/**
 * Floating, throwable AI Assistant bubble shown across non-reading, non-home screens.
 * - Tracks drag velocity so throwing the bubble flings it smoothly across the screen
 *   and bounces elastically against the left/right/top/bottom safe bounds.
 * - Plays a subtle squash-and-stretch impact bounce when settling on an edge.
 * - Remembers the user's preferred edge and vertical height across app restarts.
 * - Gently lowers opacity when idle so it never distracts.
 * - Temporarily expands into a sleek contextual pill with a short French prompt,
 *   then automatically collapses back into its compact bubble.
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
    val promptForRoute = remember(currentRoute) { resolveContextualPrompt(currentRoute) }
    val isDark = ThemeState.isDarkMode
    val coroutineScope = rememberCoroutineScope()

    var isExpanded by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var isFlinging by remember { mutableStateOf(false) }
    var isIdleDimmed by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }

    // Temporarily expand once per eligible route change, then collapse back into the bubble
    LaunchedEffect(currentRoute) {
        if (currentRoute == null || promptForRoute == null) {
            isExpanded = false
            return@LaunchedEffect
        }
        isIdleDimmed = false
        isExpanded = false
        delay(650L)
        if (!isDragging && !isFlinging) {
            isExpanded = true
            delay(4200L)
            isExpanded = false
            interactionTick++
        }
    }

    // Gently lower opacity when untouched and collapsed
    LaunchedEffect(interactionTick, isExpanded, isDragging, isFlinging) {
        if (isExpanded || isDragging || isFlinging) {
            isIdleDimmed = false
        } else {
            delay(3800L)
            isIdleDimmed = true
        }
    }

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
        var isOnRightEdge by remember { mutableStateOf(prefs.getBoolean(KEY_BUBBLE_RIGHT, true)) }
        val savedYFrac = remember { prefs.getFloat(KEY_BUBBLE_Y_FRAC, 0.72f).coerceIn(0f, 1f) }

        val animX = remember { Animatable(maxX) }
        val animY = remember { Animatable((minY + yRange * savedYFrac).coerceIn(minY, maxY)) }
        val squashX = remember { Animatable(1f) }
        val squashY = remember { Animatable(1f) }

        // Restore saved position and clamp cleanly on rotation / split-screen / tablet unfold
        LaunchedEffect(maxX, maxY) {
            val targetX = if (isOnRightEdge) maxX else minX
            if (!initialized) {
                animX.snapTo(targetX)
                val initialY = (minY + yRange * prefs.getFloat(KEY_BUBBLE_Y_FRAC, 0.72f).coerceIn(0f, 1f))
                    .coerceIn(minY, maxY)
                animY.snapTo(initialY)
                initialized = true
            } else if (!isDragging && !isFlinging) {
                animX.snapTo(targetX)
                animY.snapTo(animY.value.coerceIn(minY, maxY))
            }
        }

        val maxPillWidth = (maxWidth - 32.dp).coerceIn(180.dp, 290.dp)

        fun persistPosition(onRight: Boolean, targetY: Float) {
            val frac = ((targetY - minY) / yRange).coerceIn(0f, 1f)
            prefs.edit()
                .putBoolean(KEY_BUBBLE_RIGHT, onRight)
                .putFloat(KEY_BUBBLE_Y_FRAC, frac)
                .apply()
        }

        fun launchThrowAndBounce(velocityX: Float, velocityY: Float) {
            isFlinging = true
            isIdleDimmed = false
            val clampedVx = velocityX.coerceIn(-4600f, 4600f)
            val clampedVy = velocityY.coerceIn(-4200f, 4200f)

            val snapRight = when {
                clampedVx > 420f -> true
                clampedVx < -420f -> false
                else -> (animX.value + bubbleSizePx / 2f) >= (maxWidthPx / 2f)
            }
            val targetX = if (snapRight) maxX else minX
            val projectedY = (animY.value + clampedVy * 0.24f).coerceIn(minY, maxY)

            isOnRightEdge = snapRight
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
            // While idle & snapped to the right edge, anchor with TopEnd so the contextual pill expands cleanly left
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
                        isIdleDimmed = false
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
                        // Allow slight elastic overscroll beyond bounds while dragging so it feels springy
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
                            onOpenAssistant(promptForRoute)
                        }
                    )
                }

                // Compact circular AI bubble with physics squash-and-stretch (>= 48dp touch target)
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
                            isExpanded = false
                            isIdleDimmed = false
                            interactionTick++
                            onOpenAssistant(promptForRoute)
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
                            onOpenAssistant(promptForRoute)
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

private fun resolveContextualPrompt(route: String?): String? {
    if (route.isNullOrBlank()) return null
    val r = route.lowercase()
    return when {
        r.startsWith("library") -> "Besoin d'aide pour choisir un sujet ?"
        r.startsWith("detail") || r.startsWith("document") -> "Tu veux un résumé ou des explications ?"
        r.startsWith("search") -> "Dis-moi ce que tu cherches, je t'aide."
        r.startsWith("learn") -> "Un point difficile à éclaircir ?"
        r.startsWith("novels") -> "Besoin d'aide sur ce roman ?"
        r.startsWith("upload") -> "Une question avant de partager ?"
        r.startsWith("profile") -> "Je t'aide à organiser ta révision ?"
        else -> null
    }
}

package com.example.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.BadgeEntity
import com.example.ui.theme.ThemeState
import kotlin.random.Random

@Composable
fun BadgeCelebrationDialog(
    badge: BadgeEntity,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isDark = ThemeState.isDarkMode

    // Declencher les retours haptiques / vibrations douces de succes lors de l'ouverture
    LaunchedEffect(badge.code) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vibratorManager?.defaultVibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK))
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (vibrator?.hasVibrator() == true) {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(150)
                }
            }
        } catch (_: Exception) {}
    }

    // Animation de rebond du trophee
    var isLaunched by remember { mutableStateOf(false) }
    val scaleAnim by animateFloatAsState(
        targetValue = if (isLaunched) 1.0f else 0.2f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "scaleSpring"
    )
    val rotationAnim by animateFloatAsState(
        targetValue = if (isLaunched) 0f else -30f,
        animationSpec = tween(600, easing = EaseOutBack),
        label = "rotation"
    )

    // Animation de rotation continue du rayon de lumiere dore
    val infiniteTransition = rememberInfiniteTransition(label = "sunburst")
    val sunburstRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sunburstRotation"
    )

    LaunchedEffect(Unit) {
        isLaunched = true
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.75f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            // Particules d'etoiles / confettis animes en arriere-plan
            ConfettiBackgroundParticles()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .clickable(enabled = false) {},
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Carte Principale du Badge
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .scale(scaleAnim)
                        .shadow(24.dp, shape = RoundedCornerShape(28.dp), ambientColor = Color(0xFFF59E0B)),
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color(0xFF1E293B) else Color.White
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // En-tete Trophee avec Halo Dore
                            Box(
                                modifier = Modifier
                                    .size(130.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                // Halo rayonnant dore anime
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .rotate(sunburstRotation)
                                ) {
                                    val radius = size.minDimension / 2
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                Color(0xFFF59E0B).copy(alpha = 0.35f),
                                                Color(0xFFFBBF24).copy(alpha = 0.15f),
                                                Color.Transparent
                                            )
                                        ),
                                        radius = radius
                                    )
                                }

                                // Cercle principal dore
                                Box(
                                    modifier = Modifier
                                        .size(90.dp)
                                        .rotate(rotationAnim)
                                        .shadow(12.dp, shape = CircleShape, spotColor = Color(0xFFF59E0B))
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(
                                                    Color(0xFFFBBF24),
                                                    Color(0xFFF59E0B),
                                                    Color(0xFFD97706)
                                                )
                                            )
                                        )
                                        .border(3.dp, Color(0xFFFEF3C7), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = getBadgeIcon(badge.iconName),
                                        contentDescription = badge.title,
                                        modifier = Modifier.size(48.dp),
                                        tint = Color.White
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            // Etiquette "NOUVEAU TROPHEE DEBLOQUE"
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = Color(0xFFFEF3C7),
                                border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.EmojiEvents,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = Color(0xFFD97706)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "TROPHÉE DÉBLOQUÉ !",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = 1.sp
                                        ),
                                        color = Color(0xFFB45309)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // Titre du badge
                            Text(
                                text = badge.title,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 22.sp
                                ),
                                color = if (isDark) Color.White else Color(0xFF0F172A),
                                textAlign = TextAlign.Center
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            // Description du badge
                            Text(
                                text = badge.description,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                                color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )

                            Spacer(modifier = Modifier.height(20.dp))

                            // Pilules de recompenses (XP + Cauris)
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0xFFEFF6FF),
                                    border = BorderStroke(1.dp, Color(0xFF3B82F6).copy(alpha = 0.3f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Bolt,
                                            contentDescription = null,
                                            tint = Color(0xFF1D4ED8),
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "+50 XP",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            ),
                                            color = Color(0xFF1D4ED8)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0xFFFFFBEB),
                                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.3f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Stars,
                                            contentDescription = null,
                                            tint = Color(0xFFB45309),
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "+25 Cauris",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            ),
                                            color = Color(0xFFB45309)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(24.dp))

                            // Bouton de confirmation principal
                            Button(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .shadow(8.dp, shape = RoundedCornerShape(16.dp), spotColor = Color(0xFF0284C7)),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF0284C7),
                                    contentColor = Color.White
                                )
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Formidable !",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfettiBackgroundParticles() {
    val particles = remember {
        List(35) {
            ConfettiParticle(
                x = Random.nextFloat(),
                y = Random.nextFloat(),
                size = Random.nextFloat() * 12f + 6f,
                color = when (Random.nextInt(4)) {
                    0 -> Color(0xFFF59E0B)
                    1 -> Color(0xFF3B82F6)
                    2 -> Color(0xFF10B981)
                    else -> Color(0xFFEC4899)
                },
                speed = Random.nextFloat() * 0.4f + 0.2f
            )
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "confettiAnim")
    val animationProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(4000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "confettiY"
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height

        particles.forEach { p ->
            val currentY = ((p.y + animationProgress * p.speed) % 1.0f) * height
            val currentX = p.x * width + Math.sin((currentY / 50.0)).toFloat() * 15f

            drawCircle(
                color = p.color,
                radius = p.size,
                center = Offset(currentX, currentY)
            )
        }
    }
}

private data class ConfettiParticle(
    val x: Float,
    val y: Float,
    val size: Float,
    val color: Color,
    val speed: Float
)

private fun getBadgeIcon(iconName: String): ImageVector {
    return when (iconName.lowercase()) {
        "auto_stories", "book" -> Icons.Default.AutoStories
        "menu_book", "read" -> Icons.Default.MenuBook
        "school" -> Icons.Default.School
        "emoji_events", "trophy" -> Icons.Default.EmojiEvents
        "cloud_upload", "upload" -> Icons.Default.CloudUpload
        "share" -> Icons.Default.Share
        "volunteer_activism" -> Icons.Default.VolunteerActivism
        "timer" -> Icons.Default.Timer
        "hourglass_bottom" -> Icons.Default.HourglassBottom
        "psychology" -> Icons.Default.Psychology
        "military_tech" -> Icons.Default.MilitaryTech
        "local_fire_department", "streak" -> Icons.Default.LocalFireDepartment
        "whatshot" -> Icons.Default.Whatshot
        "favorite" -> Icons.Default.Favorite
        "download" -> Icons.Default.Download
        else -> Icons.Default.Stars
    }
}

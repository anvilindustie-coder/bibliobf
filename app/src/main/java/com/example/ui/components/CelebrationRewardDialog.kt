package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.ThemeState

/**
 * Type de récompense / célébration affiché dans le pop-up
 */
enum class RewardPopupType {
    STREAK,           // Série quotidienne d'assiduité (flamme orange)
    BADGE_UNLOCKED,   // Déblocage de badge (trophée doré)
    CAURIS_MONETIZATION, // Rappel de partage pour gagner des cauris (argent)
    HOMEWORK_REMINDER // Rappel de devoirs / épreuves
}

data class RewardPopupData(
    val type: RewardPopupType,
    val title: String,
    val subtitle: String,
    val rewardPillText: String, // ex: "⚡ +10 XP" ou "🐚 +50 Cauris"
    val bannerTitle: String? = null, // ex: "⏰ 2 devoirs expirent bientôt"
    val bannerMessage: String? = null,
    val buttonText: String = "Continuer",
    val onAction: (() -> Unit)? = null
)

/**
 * Pop-up de célébration et de récompense inspiré fidèlement de la capture utilisateur
 * avec bannière flottante en haut et modale blanche/arrondie au centre.
 */
@Composable
fun CelebrationRewardDialog(
    data: RewardPopupData,
    onDismiss: () -> Unit
) {
    val isDark = ThemeState.isDarkMode

    // Animation d'entrée douce et de pulsation de l'icône
    val infiniteTransition = rememberInfiniteTransition(label = "pulseAnim")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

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
                .background(Color.Black.copy(alpha = 0.65f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .clickable(enabled = false) {}, // Empêcher le clic de fermer quand on tape sur le contenu
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // -------------------------------------------------------------
                // 1. BANNIÈRE FLOTTANTE EN HAUT (Optionnelle, style toast violet)
                // -------------------------------------------------------------
                if (!data.bannerTitle.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 20.dp)
                            .shadow(12.dp, RoundedCornerShape(18.dp)),
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF8B5CF6)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xFF8B5CF6), Color(0xFF6D28D9))
                                    )
                                )
                                .padding(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0xFFFEF08A).copy(alpha = 0.25f),
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(text = "⏰", fontSize = 18.sp)
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = data.bannerTitle,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = Color.White
                                        )
                                        if (!data.bannerMessage.isNullOrBlank()) {
                                            Text(
                                                text = data.bannerMessage,
                                                fontSize = 11.sp,
                                                color = Color.White.copy(alpha = 0.85f),
                                                lineHeight = 15.sp
                                            )
                                        }
                                    }
                                }

                                IconButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Fermer",
                                        tint = Color.White.copy(alpha = 0.8f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            // Ligne de progression subtile
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.2f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.6f)
                                        .height(3.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }
                }

                // -------------------------------------------------------------
                // 2. MODALE PRINCIPALE (STYLE CAPTURE 2 : CARTE BLANCHE TRÈS ARRONDIE)
                // -------------------------------------------------------------
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(24.dp, RoundedCornerShape(32.dp)),
                    shape = RoundedCornerShape(32.dp),
                    color = if (isDark) Color(0xFF1E293B) else Color.White,
                    border = BorderStroke(
                        1.dp,
                        if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 26.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Grande icône centrale animée
                        Box(
                            modifier = Modifier
                                .size(90.dp)
                                .scale(pulseScale)
                                .clip(CircleShape)
                                .background(
                                    when (data.type) {
                                        RewardPopupType.STREAK -> Color(0xFFFFF7ED)
                                        RewardPopupType.BADGE_UNLOCKED -> Color(0xFFFEF3C7)
                                        RewardPopupType.CAURIS_MONETIZATION -> Color(0xFFECFDF5)
                                        RewardPopupType.HOMEWORK_REMINDER -> Color(0xFFEFF6FF)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when (data.type) {
                                    RewardPopupType.STREAK -> Icons.Filled.LocalFireDepartment
                                    RewardPopupType.BADGE_UNLOCKED -> Icons.Filled.EmojiEvents
                                    RewardPopupType.CAURIS_MONETIZATION -> Icons.Filled.MonetizationOn
                                    RewardPopupType.HOMEWORK_REMINDER -> Icons.Filled.EditNote
                                },
                                contentDescription = null,
                                tint = when (data.type) {
                                    RewardPopupType.STREAK -> Color(0xFFEA580C)
                                    RewardPopupType.BADGE_UNLOCKED -> Color(0xFFD97706)
                                    RewardPopupType.CAURIS_MONETIZATION -> Color(0xFF059669)
                                    RewardPopupType.HOMEWORK_REMINDER -> Color(0xFF2563EB)
                                },
                                modifier = Modifier.size(44.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        // Titre principal percutant
                        Text(
                            text = data.title,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A),
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        // Description d'encouragement
                        Text(
                            text = data.subtitle,
                            fontSize = 13.5.sp,
                            color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        // Pilule de récompense vive
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = when (data.type) {
                                RewardPopupType.STREAK -> Color(0xFFFFF7ED)
                                RewardPopupType.BADGE_UNLOCKED -> Color(0xFFFEF3C7)
                                RewardPopupType.CAURIS_MONETIZATION -> Color(0xFFECFDF5)
                                RewardPopupType.HOMEWORK_REMINDER -> Color(0xFFEFF6FF)
                            },
                            border = BorderStroke(
                                1.dp,
                                when (data.type) {
                                    RewardPopupType.STREAK -> Color(0xFFFDBA74)
                                    RewardPopupType.BADGE_UNLOCKED -> Color(0xFFFCD34D)
                                    RewardPopupType.CAURIS_MONETIZATION -> Color(0xFF6EE7B7)
                                    RewardPopupType.HOMEWORK_REMINDER -> Color(0xFF93C5FD)
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = when (data.type) {
                                        RewardPopupType.STREAK -> Icons.Filled.Bolt
                                        RewardPopupType.BADGE_UNLOCKED -> Icons.Filled.EmojiEvents
                                        RewardPopupType.CAURIS_MONETIZATION -> Icons.Filled.Stars
                                        RewardPopupType.HOMEWORK_REMINDER -> Icons.Filled.Schedule
                                    },
                                    contentDescription = null,
                                    tint = when (data.type) {
                                        RewardPopupType.STREAK -> Color(0xFFEA580C)
                                        RewardPopupType.BADGE_UNLOCKED -> Color(0xFFD97706)
                                        RewardPopupType.CAURIS_MONETIZATION -> Color(0xFF059669)
                                        RewardPopupType.HOMEWORK_REMINDER -> Color(0xFF2563EB)
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = data.rewardPillText,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Black,
                                    color = when (data.type) {
                                        RewardPopupType.STREAK -> Color(0xFFEA580C)
                                        RewardPopupType.BADGE_UNLOCKED -> Color(0xFFD97706)
                                        RewardPopupType.CAURIS_MONETIZATION -> Color(0xFF059669)
                                        RewardPopupType.HOMEWORK_REMINDER -> Color(0xFF2563EB)
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Petite pastille ronde décorative
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(
                                    when (data.type) {
                                        RewardPopupType.STREAK -> Color(0xFFEA580C)
                                        RewardPopupType.BADGE_UNLOCKED -> Color(0xFFD97706)
                                        RewardPopupType.CAURIS_MONETIZATION -> Color(0xFF059669)
                                        RewardPopupType.HOMEWORK_REMINDER -> Color(0xFF2563EB)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when (data.type) {
                                    RewardPopupType.STREAK -> Icons.Filled.LocalFireDepartment
                                    RewardPopupType.BADGE_UNLOCKED -> Icons.Filled.EmojiEvents
                                    RewardPopupType.CAURIS_MONETIZATION -> Icons.Filled.MonetizationOn
                                    RewardPopupType.HOMEWORK_REMINDER -> Icons.Filled.School
                                },
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        // Grand bouton d'action orange vif
                        Button(
                            onClick = {
                                data.onAction?.invoke()
                                onDismiss()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp),
                            shape = RoundedCornerShape(26.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = when (data.type) {
                                    RewardPopupType.CAURIS_MONETIZATION -> Color(0xFF10B981)
                                    else -> Color(0xFFFF6B00)
                                }
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp, pressedElevation = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = data.buttonText,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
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
                    }
                }
            }
        }
    }
}

/**
 * Convenience overload accepting RewardPopupType directly
 */
@Composable
fun CelebrationRewardDialog(
    type: RewardPopupType,
    onDismiss: () -> Unit,
    onAction: (() -> Unit)? = null
) {
    val data = remember(type) {
        when (type) {
            RewardPopupType.STREAK -> RewardPopupData(
                type = RewardPopupType.STREAK,
                title = "Série d'Études Active !",
                subtitle = "Félicitations pour votre assiduité quotidienne dans vos révisions !",
                rewardPillText = "+10 XP",
                bannerTitle = "Flamme Quotidienne Allumée",
                bannerMessage = "Votre série progresse chaque jour sur BiblioBF",
                buttonText = "Continuer",
                onAction = onAction
            )
            RewardPopupType.BADGE_UNLOCKED -> RewardPopupData(
                type = RewardPopupType.BADGE_UNLOCKED,
                title = "Nouveau Badge Débloqué !",
                subtitle = "Vos efforts ont porté leurs fruits. Vous remportez un nouveau titre d'excellence.",
                rewardPillText = "Badge Obtenu",
                bannerTitle = "Félicitations !",
                bannerMessage = "Consultez votre profil pour voir vos réussites",
                buttonText = "Super !",
                onAction = onAction
            )
            RewardPopupType.CAURIS_MONETIZATION -> RewardPopupData(
                type = RewardPopupType.CAURIS_MONETIZATION,
                title = "Gagnez des Cauris en Argent !",
                subtitle = "Téléversez vos anciens devoirs et fiches d'exercices. Chaque document validé vous rapporte 50 Cauris échangeables contre du cash !",
                rewardPillText = "+50 Cauris",
                bannerTitle = "Monétisation Solidaire",
                bannerMessage = "Aidez vos camarades et recevez de l'argent réel",
                buttonText = "Partager un document",
                onAction = onAction
            )
            RewardPopupType.HOMEWORK_REMINDER -> RewardPopupData(
                type = RewardPopupType.HOMEWORK_REMINDER,
                title = "Devoirs à Rendre Bientôt !",
                subtitle = "Deux devoirs officiels et sujets trimestriels pour votre classe arrivent à échéance dans 48h.",
                rewardPillText = "2 devoirs",
                bannerTitle = "2 devoirs expirent bientôt",
                bannerMessage = "Ne tardez pas pour réviser avant la fin de semaine",
                buttonText = "Consulter les devoirs",
                onAction = onAction
            )
        }
    }
    CelebrationRewardDialog(data = data, onDismiss = onDismiss)
}


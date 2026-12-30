package com.example.ui.screens.profile

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.BadgeEntity
import com.example.data.model.DailyActivityEntity
import com.example.data.model.LeagueLeaderboardData
import com.example.data.model.LeaguePlayerSummary
import com.example.data.model.UserEntity
import com.example.data.model.UserStats
import com.example.ui.components.CowrieShellIcon
import com.example.ui.components.EvolvingStreakCompanionCard
import com.example.ui.components.StreakCompanionDetailDialog
import com.example.ui.components.StudentAvatar
import com.example.ui.components.computeRegularityStats
import com.example.ui.theme.*

// Visual palette inspired directly by the user's mockups
val DarkHeroNavyTop = Color(0xFF141738)
val DarkHeroNavyBottom = Color(0xFF22275A)
val CardMetricBg = Color(0xFF252A5E).copy(alpha = 0.65f)
val TabActiveBg = Color(0xFF1E2243)
val OrangeFlame = Color(0xFFF97316)
val GoldenCowrie = Color(0xFFD97706)
val PurpleAccent = Color(0xFF8B5CF6)
val GreenPromotion = Color(0xFF10B981)
val RedRelegation = Color(0xFFEF4444)

enum class ProfileTab(val label: String, val icon: ImageVector) {
    STATS("Stats", Icons.Filled.BarChart),
    BADGES("Badges", Icons.Filled.MilitaryTech),
    LEAGUE("Ligue", Icons.Filled.EmojiEvents),
    INVITE("Inviter", Icons.Filled.CardGiftcard)
}

/**
 * 1. HERO PROFILE CARD (Directly mirroring mockup 1 & 2)
 */
@Composable
fun HeroProfileHeaderCard(
    user: UserEntity?,
    stats: UserStats,
    onNavigateToSettings: () -> Unit,
    onChangePhoto: () -> Unit = {},
    displayedCorisOverride: Int? = null,
    onCorisSpent: (Int) -> Unit = {}
) {
    val fullName = user?.fullName?.ifBlank { "Adama Bikienga" } ?: "Adama Bikienga"
    val gradeLevel = user?.gradeLevel?.ifBlank { "BEPC" } ?: "BEPC"
    val seriesOrOption = user?.seriesOrOption?.ifBlank { "Enseignement Général" } ?: "Enseignement Général"
    val currentLevel = stats.currentLevel
    val levelTitle = stats.levelTitle
    val totalXp = stats.totalXp
    val nextThreshold = stats.nextLevelThreshold.coerceAtLeast(1)
    val progress = (totalXp.toFloat() / nextThreshold).coerceIn(0f, 1f)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(12.dp, RoundedCornerShape(26.dp))
            .testTag("hero_profile_card"),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(DarkHeroNavyTop, DarkHeroNavyBottom)
                    )
                )
                .padding(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Top Row: Avatar + Info + Settings
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Avatar with Camera button
                    Box(modifier = Modifier.size(70.dp)) {
                        StudentAvatar(
                            photoUri = user?.profilePhotoUri,
                            fullName = fullName,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .border(2.dp, Color(0xFF818CF8), CircleShape)
                        )

                        // Camera icon at bottom-right of avatar
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF3B82F6))
                                .align(Alignment.BottomEnd)
                                .clickable { onChangePhoto() }
                                .border(1.5.dp, DarkHeroNavyTop, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PhotoCamera,
                                contentDescription = "Changer la photo",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    // Name + Badges
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = fullName,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        // 1. Classe de l'élève (Badge)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF3B82F6).copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, Color(0xFF60A5FA).copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.School,
                                    contentDescription = null,
                                    tint = Color(0xFF93C5FD),
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "Classe : $gradeLevel",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFDBEAFE),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        // 2. Établissement de l'élève
                        val schoolName = user?.schoolName?.ifBlank { "Lycée Philippe Zinda Kaboré" } ?: "Lycée Philippe Zinda Kaboré"
                        val city = user?.city?.ifBlank { "Ouagadougou" } ?: "Ouagadougou"
                        val displaySchool = if (schoolName.contains(city, ignoreCase = true)) schoolName else "$schoolName • $city"

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AccountBalance,
                                contentDescription = null,
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = displaySchool,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFFE2E8F0),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Settings Button
                    IconButton(
                        onClick = onNavigateToSettings,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .testTag("btn_profile_settings")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = "Paramètres",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // XP Progress Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$totalXp XP",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFCBD5E1),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(end = 8.dp)
                    )
                    Text(
                        text = "$nextThreshold XP → Niv. ${currentLevel + 1}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF94A3B8),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = PurpleAccent,
                    trackColor = Color.White.copy(alpha = 0.15f)
                )

                Spacer(modifier = Modifier.height(16.dp))

                // 4 Metric Counters Grid (Série | Coris | XP | Rang) - SVG / Vector Icons
                // Compact Coris utility state (hoisted so MetricCounterBox updates immediately)
                val shieldContext = androidx.compose.ui.platform.LocalContext.current
                val shieldUserId = user?.id.orEmpty()
                var shieldVersion by remember(shieldUserId) { mutableIntStateOf(0) }
                var sessionCorisDelta by remember(shieldUserId, stats.corisBalance) { mutableIntStateOf(0) }
                val freezeCharges = remember(shieldUserId, shieldVersion) {
                    com.example.util.StreakFreezeManager.getFreezeCharges(shieldContext, shieldUserId)
                }
                val isShieldActiveToday = remember(shieldUserId, shieldVersion) {
                    com.example.util.StreakFreezeManager.isFreezeActiveToday(shieldContext, shieldUserId)
                }
                val displayedCoris = (displayedCorisOverride ?: (stats.corisBalance - sessionCorisDelta)).coerceAtLeast(0)
                val canAffordShield = displayedCoris >= com.example.util.StreakFreezeManager.STREAK_FREEZE_COST_CORIS
                val shieldActive = freezeCharges > 0 || isShieldActiveToday

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricCounterBox(
                        modifier = Modifier.weight(1f),
                        iconContent = {
                            Icon(
                                imageVector = Icons.Filled.LocalFireDepartment,
                                contentDescription = "Série",
                                tint = Color(0xFFFB923C),
                                modifier = Modifier.size(19.dp)
                            )
                        },
                        count = stats.activeStreakDays.toString(),
                        label = "SÉRIE"
                    )

                    MetricCounterBox(
                        modifier = Modifier.weight(1f),
                        iconContent = {
                            CowrieShellIcon(modifier = Modifier.size(19.dp))
                        },
                        count = displayedCoris.toString(),
                        label = "CORIS"
                    )

                    MetricCounterBox(
                        modifier = Modifier.weight(1f),
                        iconContent = {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = "XP",
                                tint = Color(0xFFFACC15),
                                modifier = Modifier.size(19.dp)
                            )
                        },
                        count = totalXp.toString(),
                        label = "XP"
                    )

                    MetricCounterBox(
                        modifier = Modifier.weight(1f),
                        iconContent = {
                            Icon(
                                imageVector = Icons.Filled.EmojiEvents,
                                contentDescription = "Rang",
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(19.dp)
                            )
                        },
                        count = if (stats.userRankInLeague > 0) "#${stats.userRankInLeague}" else "—",
                        label = "RANG"
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (shieldUserId.isNotBlank()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !shieldActive && canAffordShield) {
                                val bought = com.example.util.StreakFreezeManager.purchaseStreakFreeze(
                                    context = shieldContext,
                                    userId = shieldUserId,
                                    currentAvailableCoris = displayedCoris
                                )
                                if (bought) {
                                    sessionCorisDelta += com.example.util.StreakFreezeManager.STREAK_FREEZE_COST_CORIS
                                    onCorisSpent(com.example.util.StreakFreezeManager.STREAK_FREEZE_COST_CORIS)
                                    shieldVersion++
                                    android.widget.Toast.makeText(
                                        shieldContext,
                                        "Bouclier de série activé !",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            .testTag("btn_buy_streak_shield"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (shieldActive) {
                            Color(0xFF10B981).copy(alpha = 0.2f)
                        } else {
                            Color.White.copy(alpha = 0.08f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (shieldActive) Color(0xFF34D399).copy(alpha = 0.45f) else Color.White.copy(alpha = 0.14f)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shield,
                                    contentDescription = "Bouclier de série",
                                    tint = if (shieldActive) Color(0xFF34D399) else Color(0xFF93C5FD),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (shieldActive) {
                                        "Bouclier de série actif"
                                    } else {
                                        "Protéger ma série"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = if (shieldActive) {
                                    "Actif"
                                } else {
                                    "${com.example.util.StreakFreezeManager.STREAK_FREEZE_COST_CORIS} Coris"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    shieldActive -> Color(0xFF6EE7B7)
                                    canAffordShield -> Color(0xFFFDE047)
                                    else -> Color.White.copy(alpha = 0.55f)
                                }
                            )
                        }
                    }
                }

                // Season XP Banner
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.08f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.EmojiEvents,
                                contentDescription = null,
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "XP DE SAISON",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFCBD5E1),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Text(
                            text = "${stats.seasonXp} · global $totalXp",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCounterBox(
    modifier: Modifier = Modifier,
    iconContent: @Composable () -> Unit,
    count: String,
    label: String
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = CardMetricBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            iconContent()
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = count,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF94A3B8),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * 2. TAB SELECTOR ROW (Stats, Badges, Ligue, Inviter)
 */
@Composable
fun ProfileTabRowSelector(
    selectedTab: ProfileTab,
    onTabSelected: (ProfileTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .shadow(4.dp, RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ProfileTab.values().forEach { tab ->
                val isSelected = (tab == selectedTab)
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) TabActiveBg else Color.Transparent,
                    animationSpec = tween(200)
                )
                val contentColor = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = bgColor,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onTabSelected(tab) }
                        .testTag("tab_${tab.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 9.dp, horizontal = 2.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = tab.label,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * 3. STATS TAB CONTENT (Mockup 1 & 2)
 */
@Composable
fun ProfileStatsTab(
    stats: UserStats,
    user: UserEntity?,
    dailyActivities: List<DailyActivityEntity> = emptyList(),
    studyStats: com.example.data.model.StudyStatsEntity? = null,
    badges: List<BadgeEntity> = emptyList(),
    displayedCorisOverride: Int? = null,
    onOpenBadges: () -> Unit = {}
) {
    val effectiveCoris = (displayedCorisOverride ?: stats.corisBalance).coerceAtLeast(0)
    val regularity = remember(stats.activeStreakDays, dailyActivities, user?.createdAt) {
        computeRegularityStats(
            activeStreakDays = stats.activeStreakDays,
            dailyActivities = dailyActivities,
            accountCreatedAtMillis = user?.createdAt
        )
    }
    var showCompanionDetail by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Two side-by-side cards: Coris & Rang National
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Coris Card
            Card(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = 95.dp),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFEF3C7)),
                        contentAlignment = Alignment.Center
                    ) {
                        CowrieShellIcon(modifier = Modifier.size(22.dp))
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "CORIS",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        Text(
                            text = effectiveCoris.toString(),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }

            // Rang National Card
            Card(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = 95.dp),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1E1B4B)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EmojiEvents,
                            contentDescription = null,
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "RANG",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        Text(
                            text = if (stats.userRankInLeague > 0) "#${stats.userRankInLeague}" else "Non classé",
                            fontSize = if (stats.userRankInLeague > 0) 19.sp else 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Animated Evolving Streak & Poussin Companion Card (3j, 7j, 14j, 30j, 60j+)
        EvolvingStreakCompanionCard(
            stats = stats,
            regularity = regularity,
            onClick = { showCompanionDetail = true }
        )

        if (showCompanionDetail) {
            StreakCompanionDetailDialog(
                stats = stats,
                regularity = regularity,
                onDismiss = { showCompanionDetail = false }
            )
        }

        // Cap Examen & Mention (CEP, BEPC, BAC, BEP, CAP) + Prochain badge mérité
        val gradeText = user?.gradeLevel.orEmpty()
        val examLabel = when {
            gradeText.contains("CM2", ignoreCase = true) -> "CEP"
            gradeText.contains("3e", ignoreCase = true) -> "BEPC"
            gradeText.contains("Tle", ignoreCase = true) || gradeText.contains("Terminale", ignoreCase = true) -> "BAC"
            gradeText.contains("BEP", ignoreCase = true) -> "BEP"
            gradeText.contains("CAP", ignoreCase = true) -> "CAP"
            else -> null
        }
        val quizCount = studyStats?.quizzesCompleted ?: 0
        val totalAns = studyStats?.totalQuestionsAnswered ?: 0
        val correctAns = studyStats?.correctAnswersCount ?: 0
        val avgOn20 = if (totalAns > 0) (correctAns.toFloat() / totalAns.toFloat()) * 20f else null
        val mentionPair = when {
            avgOn20 == null -> "À lancer" to Color(0xFF6366F1)
            avgOn20 >= 16f -> "Très Bien" to Color(0xFF10B981)
            avgOn20 >= 14f -> "Bien" to Color(0xFF0EA5E9)
            avgOn20 >= 12f -> "Assez Bien" to Color(0xFFF59E0B)
            avgOn20 >= 10f -> "Passable" to Color(0xFFF97316)
            else -> "À renforcer" to Color(0xFFEF4444)
        }
        val formattedAvg = avgOn20?.let { String.format(java.util.Locale.FRANCE, "%.1f/20", it) } ?: "—/20"

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("card_exam_mention_goal"),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, mentionPair.second.copy(alpha = 0.28f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(mentionPair.second.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.School,
                                contentDescription = null,
                                tint = mentionPair.second,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = if (examLabel != null) "CAP $examLabel • MENTION" else "OBJECTIF MENTION",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (examLabel != null) "Suivi de tes révisions" else "Progression des quiz",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = mentionPair.second.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = mentionPair.first,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = mentionPair.second,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = { ((avgOn20 ?: 0f) / 20f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = mentionPair.second,
                    trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (quizCount > 0) "Moyenne quiz : $formattedAvg ($quizCount quiz)" else "Fais ton 1er quiz pour estimer ta mention",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (avgOn20 != null && avgOn20 < 16f) {
                        val nextTarget = when {
                            avgOn20 < 10f -> "10"
                            avgOn20 < 12f -> "12"
                            avgOn20 < 14f -> "14"
                            else -> "16"
                        }
                        Text(
                            text = "Cap $nextTarget/20",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = mentionPair.second
                        )
                    }
                }
            }
        }

        // Prochain badge mérité à portée de main
        val nextBadge = remember(badges) {
            badges
                .filter { !it.isUnlocked && it.targetThreshold > 0 }
                .maxByOrNull { it.currentProgress.toFloat() / it.targetThreshold.toFloat() }
        }
        if (nextBadge != null) {
            val remaining = (nextBadge.targetThreshold - nextBadge.currentProgress).coerceAtLeast(1)
            val badgeProgress = (nextBadge.currentProgress.toFloat() / nextBadge.targetThreshold.toFloat()).coerceIn(0f, 1f)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenBadges() }
                    .testTag("card_next_badge_goal"),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MilitaryTech,
                                contentDescription = null,
                                tint = Color(0xFFD97706),
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "Prochain badge : ${nextBadge.title}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = nextBadge.description,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = "${nextBadge.currentProgress.coerceAtMost(nextBadge.targetThreshold)}/${nextBadge.targetThreshold}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFFD97706)
                        )
                    }
                    LinearProgressIndicator(
                        progress = { badgeProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = Color(0xFFF59E0B),
                        trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )
                    Text(
                        text = "Encore $remaining pour décrocher ce badge",
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Additional Real Statistics Summary
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Détail de vos activités réelles",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    StatSummaryRowItem(
                        icon = Icons.Filled.Timer,
                        label = "Lecture",
                        value = "${stats.readingTimeMinutes} min",
                        color = Color(0xFF3B82F6)
                    )
                    StatSummaryRowItem(
                        icon = Icons.Filled.Quiz,
                        label = "Quiz",
                        value = "$quizCount",
                        color = Color(0xFFF59E0B)
                    )
                    StatSummaryRowItem(
                        icon = Icons.Filled.CloudDownload,
                        label = "Hors-ligne",
                        value = "${stats.documentsDownloadedCount}",
                        color = Color(0xFF10B981)
                    )
                    StatSummaryRowItem(
                        icon = Icons.Filled.CloudUpload,
                        label = "Publiés",
                        value = "${stats.documentsPublishedCount}",
                        color = Color(0xFF8B5CF6)
                    )
                }
            }
        }
    }
}

@Composable
private fun StatSummaryRowItem(
    icon: ImageVector,
    label: String,
    value: String,
    color: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = value, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(text = label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * 4. BADGES TAB CONTENT (Mockup 4)
 */
@Composable
fun ProfileBadgesTab(
    badges: List<BadgeEntity>,
    stats: UserStats
) {
    val unlockedCount = badges.count { it.isUnlocked }
    val totalCount = badges.size.coerceAtLeast(1)
    var selectedBadgeForDialog by remember { mutableStateOf<BadgeEntity?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Progression Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.TrendingUp,
                    contentDescription = null,
                    tint = Color(0xFF2563EB),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "PROGRESSION",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFEFF6FF)
            ) {
                Text(
                    text = "$unlockedCount/$totalCount OBTENUS",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF2563EB),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        // 2-column grid of badges
        badges.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pair.forEach { badge ->
                    BadgeCardItem(
                        badge = badge,
                        modifier = Modifier.weight(1f),
                        onClick = { selectedBadgeForDialog = badge }
                    )
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }

    // Modal popup celebration/info when tapping any badge
    selectedBadgeForDialog?.let { badge ->
        val isUnlocked = badge.isUnlocked
        AlertDialog(
            onDismissRequest = { selectedBadgeForDialog = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(if (isUnlocked) Color(0xFFDCFCE7) else Color(0xFFF1F5F9)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isUnlocked) Icons.Filled.MilitaryTech else Icons.Filled.Lock,
                            contentDescription = null,
                            tint = if (isUnlocked) Color(0xFF15803D) else Color(0xFF64748B),
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = badge.title,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = badge.description,
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        lineHeight = 19.sp
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isUnlocked) Color(0xFFDCFCE7) else Color(0xFFFEF3C7)
                    ) {
                        Text(
                            text = if (isUnlocked) "Badge débloqué avec succès !" else "Progression : ${badge.currentProgress.coerceAtMost(badge.targetThreshold)}/${badge.targetThreshold}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isUnlocked) Color(0xFF15803D) else Color(0xFFB45309),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { selectedBadgeForDialog = null },
                    colors = ButtonDefaults.buttonColors(containerColor = if (isUnlocked) Color(0xFF10B981) else Color(0xFF6366F1)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isUnlocked) "Super !" else "Compris", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
fun BadgeCardItem(
    badge: BadgeEntity,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {}
) {
    val isUnlocked = badge.isUnlocked
    val progressPercent = if (badge.targetThreshold > 0) {
        (badge.currentProgress.toFloat() / badge.targetThreshold.toFloat()).coerceIn(0f, 1f)
    } else 0f

    // Clamp current progress so that completed badges don't show overflow like 260/15
    val displayProgress = if (isUnlocked) badge.targetThreshold else badge.currentProgress.coerceAtMost(badge.targetThreshold)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isUnlocked) {
                Color(0xFFF0FDF4) // Soft mint green for great contrast and readability
            } else {
                Color(0xFFF8FAFC) // Slate light card for unobtained badges
            }
        ),
        border = BorderStroke(
            width = if (isUnlocked) 1.5.dp else 1.dp,
            color = if (isUnlocked) Color(0xFF10B981) else Color(0xFFE2E8F0)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Badge Icon with high-contrast background
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            if (isUnlocked) Color(0xFFDCFCE7)
                            else Color(0xFFE2E8F0)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    val iconVector = when {
                        badge.code.contains("READ") -> Icons.Filled.MenuBook
                        badge.code.contains("UPLOAD") -> Icons.Filled.RocketLaunch
                        badge.code.contains("TIME") -> Icons.Filled.Timer
                        badge.code.contains("STREAK") -> Icons.Filled.LocalFireDepartment
                        else -> Icons.Filled.CheckCircle
                    }
                    Icon(
                        imageVector = iconVector,
                        contentDescription = null,
                        tint = if (isUnlocked) Color(0xFF15803D) else Color(0xFF64748B),
                        modifier = Modifier.size(19.dp)
                    )
                }

                // Status Indicator
                if (isUnlocked) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFFDCFCE7),
                        border = BorderStroke(0.8.dp, Color(0xFF86EFAC))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = Color(0xFF15803D),
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = "OBTENU",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = Color(0xFF15803D)
                            )
                        }
                    }
                } else {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = Color(0xFF94A3B8),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Title with 2 full lines - no ellipsis cutoff!
            Text(
                text = badge.title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFF0F172A),
                maxLines = 2,
                minLines = 2,
                lineHeight = 16.sp
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Description
            Text(
                text = badge.description,
                fontSize = 10.sp,
                color = Color(0xFF475569),
                maxLines = 2,
                minLines = 2,
                lineHeight = 13.5.sp
            )

            Spacer(modifier = Modifier.height(8.dp))

            LinearProgressIndicator(
                progress = { progressPercent },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = if (isUnlocked) Color(0xFF10B981) else Color(0xFF6366F1),
                trackColor = Color(0xFFE2E8F0)
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${displayProgress}/${badge.targetThreshold}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF64748B)
                )
                Text(
                    text = if (isUnlocked) "100%" else "${(progressPercent * 100).toInt()}%",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isUnlocked) Color(0xFF15803D) else Color(0xFF64748B)
                )
            }
        }
    }
}

/**
 * Filtres pour le classement de la ligue (demandés par l'utilisateur) :
 * 1. Sa classe
 * 2. L'établissement
 * 3. La ville
 * 4. Global
 */
enum class LeagueRankFilter(val label: String, val icon: ImageVector) {
    CLASS("Sa classe", Icons.Filled.School),
    SCHOOL("Établissement", Icons.Filled.AccountBalance),
    CITY("Sa ville", Icons.Filled.LocationOn),
    GLOBAL("Global", Icons.Filled.Public)
}

/**
 * 5. LEAGUE TAB CONTENT (Mockup 3)
 */
@Composable
fun ProfileLeagueTab(
    leagueData: LeagueLeaderboardData,
    currentUser: UserEntity?
) {
    var activeFilter by remember { mutableStateOf(LeagueRankFilter.CLASS) }

    // Filtrage dynamique des joueurs selon le filtre sélectionné
    val myGrade = currentUser?.gradeLevel?.trim() ?: ""
    val mySchool = currentUser?.schoolName?.trim() ?: ""
    val myCity = currentUser?.city?.trim() ?: ""

    val filteredPlayers = remember(leagueData.players, activeFilter, currentUser) {
        // Exclude anyone with 0 XP per user request ("les gens qui ont 0 ne les met pas")
        val activePlayers = leagueData.players.filter { it.xp > 0 }
        val rawList = when (activeFilter) {
            LeagueRankFilter.CLASS -> {
                if (myGrade.isNotBlank()) {
                    activePlayers.filter { it.gradeLevel.equals(myGrade, ignoreCase = true) }
                } else activePlayers
            }
            LeagueRankFilter.SCHOOL -> {
                if (mySchool.isNotBlank()) {
                    activePlayers.filter { it.schoolName.isNotBlank() && it.schoolName.equals(mySchool, ignoreCase = true) }
                } else activePlayers
            }
            LeagueRankFilter.CITY -> {
                if (myCity.isNotBlank()) {
                    activePlayers.filter { it.city.isNotBlank() && it.city.equals(myCity, ignoreCase = true) }
                } else activePlayers
            }
            LeagueRankFilter.GLOBAL -> activePlayers
        }

        // S'assurer que le joueur connecté est inclus seulement s'il a > 0 XP
        val withCurrentUser = if (currentUser != null && rawList.none { it.userId == currentUser.id }) {
            val userSummary = leagueData.players.find { it.userId == currentUser.id }
            if (userSummary != null && userSummary.xp > 0) {
                val matches = when (activeFilter) {
                    LeagueRankFilter.CLASS -> myGrade.isBlank() || userSummary.gradeLevel.equals(myGrade, ignoreCase = true)
                    LeagueRankFilter.SCHOOL -> mySchool.isBlank() || userSummary.schoolName.equals(mySchool, ignoreCase = true)
                    LeagueRankFilter.CITY -> myCity.isBlank() || userSummary.city.equals(myCity, ignoreCase = true)
                    LeagueRankFilter.GLOBAL -> true
                }
                if (matches) rawList + userSummary else rawList
            } else rawList
        } else rawList

        val sorted = withCurrentUser.sortedWith(compareByDescending<LeaguePlayerSummary> { it.xp }.thenBy { it.fullName })

        sorted.mapIndexed { index, player ->
            val rank = index + 1
            player.copy(
                rank = rank,
                isPromoted = (rank <= 3 && sorted.size >= 4),
                isRelegated = false
            )
        }
    }

    val myPlayer = filteredPlayers.find { it.isCurrentUser }
    val myDisplayRank = myPlayer?.rank ?: 1

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Big League Banner Card (Indigo gradient with circular arc)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(8.dp, RoundedCornerShape(22.dp)),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Color.Transparent)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF6366F1), Color(0xFF8B5CF6))
                        )
                    )
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        // League emblem badge
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoStories,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        Column {
                            Text(
                                text = "MA LIGUE",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                            Text(
                                text = leagueData.leagueName,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (myPlayer != null && myPlayer.xp > 0) "#$myDisplayRank" else "Non classé",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = "• ${leagueData.userWeeklyXp} XP",
                                    fontSize = 11.5.sp,
                                    color = Color.White.copy(alpha = 0.9f)
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Reset Timer Capsule
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Black.copy(alpha = 0.25f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Timer,
                                    contentDescription = null,
                                    tint = Color(0xFFFDE047),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = leagueData.timeRemainingText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }

                        // Icon-only share rank button
                        val leagueShareContext = androidx.compose.ui.platform.LocalContext.current
                        IconButton(
                            onClick = {
                                val scopeName = when (activeFilter) {
                                    LeagueRankFilter.CLASS -> currentUser?.gradeLevel?.takeIf { it.isNotBlank() }?.let { "classe $it" } ?: "ma classe"
                                    LeagueRankFilter.SCHOOL -> currentUser?.schoolName?.takeIf { it.isNotBlank() } ?: "mon école"
                                    LeagueRankFilter.CITY -> currentUser?.city?.takeIf { it.isNotBlank() } ?: "ma ville"
                                    LeagueRankFilter.GLOBAL -> "Burkina Faso"
                                }
                                com.example.util.StudyShareHelper.shareLeagueRank(
                                    context = leagueShareContext,
                                    rank = if (myPlayer != null && myPlayer.xp > 0) myDisplayRank else 0,
                                    leagueName = leagueData.leagueName,
                                    scopeLabel = scopeName,
                                    weeklyXp = leagueData.userWeeklyXp
                                )
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_league_share_rank")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = "Partager mon classement",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // 4 Filtres à la place des échelons (Classe, Établissement, Ville, Global)
        // Défilement horizontal fluide pour ne jamais déformer l'interface sur aucun écran
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LeagueRankFilter.values().forEach { filter ->
                val isSelected = (filter == activeFilter)
                val chipLabel = when (filter) {
                    LeagueRankFilter.CLASS -> {
                        val g = currentUser?.gradeLevel?.trim()
                        if (!g.isNullOrBlank()) "Classe ($g)" else "Sa classe"
                    }
                    LeagueRankFilter.SCHOOL -> {
                        val s = currentUser?.schoolName?.trim()
                        if (!s.isNullOrBlank()) {
                            if (s.length > 18) s.take(16) + "..." else s
                        } else "Établissement"
                    }
                    LeagueRankFilter.CITY -> {
                        val c = currentUser?.city?.trim()
                        if (!c.isNullOrBlank()) c else "Sa ville"
                    }
                    LeagueRankFilter.GLOBAL -> "Global"
                }

                FilterChip(
                    selected = isSelected,
                    onClick = { activeFilter = filter },
                    label = {
                        Text(
                            text = chipLabel,
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                            maxLines = 1
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = filter.icon,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                        selectedLabelColor = MaterialTheme.colorScheme.primary,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.primary,
                        containerColor = MaterialTheme.colorScheme.surface,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        selectedBorderColor = MaterialTheme.colorScheme.primary,
                        borderWidth = 1.dp,
                        selectedBorderWidth = 1.5.dp
                    ),
                    shape = RoundedCornerShape(18.dp)
                )
            }
        }

        // Leaderboard List Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.EmojiEvents,
                                contentDescription = null,
                                tint = Color(0xFFF59E0B),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = when (activeFilter) {
                                    LeagueRankFilter.CLASS -> "Classement Classe • ${currentUser?.gradeLevel ?: ""}"
                                    LeagueRankFilter.SCHOOL -> "Classement Établissement"
                                    LeagueRankFilter.CITY -> "Classement Ville • ${currentUser?.city ?: ""}"
                                    LeagueRankFilter.GLOBAL -> "Classement National"
                                },
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (filteredPlayers.size >= 4) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ArrowDropUp,
                                contentDescription = null,
                                tint = GreenPromotion,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Top 3",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = GreenPromotion
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Peer competition motivator strip (XP gap to pass the classmate just ahead)
                if (myPlayer != null && filteredPlayers.size >= 2) {
                    val playerAbove = filteredPlayers.find { it.rank == myDisplayRank - 1 }
                    val motivatorText = if (myDisplayRank == 1) {
                        "1er de ce classement — garde ton avance cette semaine !"
                    } else if (playerAbove != null) {
                        val gapXp = (playerAbove.xp - myPlayer.xp).coerceAtLeast(0) + 1
                        val firstNameAbove = playerAbove.fullName.trim().substringBefore(" ").ifBlank { "le #${playerAbove.rank}" }
                        "Plus que $gapXp XP pour dépasser $firstNameAbove (#${playerAbove.rank})"
                    } else {
                        null
                    }
                    if (motivatorText != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (myDisplayRank == 1) {
                                GreenPromotion.copy(alpha = 0.12f)
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .testTag("league_xp_gap_strip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (myDisplayRank == 1) Icons.Filled.EmojiEvents else Icons.Filled.TrendingUp,
                                    contentDescription = null,
                                    tint = if (myDisplayRank == 1) GreenPromotion else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = motivatorText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (myDisplayRank == 1) GreenPromotion else MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (filteredPlayers.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Filled.School,
                                contentDescription = null,
                                tint = SlateBluePrimary,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Aucun élève trouvé dans ce filtre",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Sois le premier à accumuler des points XP !",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    filteredPlayers.forEach { player ->
                        PlayerLeaderboardRow(player = player)
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                            thickness = 0.5.dp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerLeaderboardRow(player: LeaguePlayerSummary) {
    val isMe = player.isCurrentUser

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (isMe) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                else Color.Transparent
            )
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Rank indicator
        Box(
            modifier = Modifier.width(28.dp),
            contentAlignment = Alignment.Center
        ) {
            when (player.rank) {
                1 -> Icon(
                    imageVector = Icons.Filled.WorkspacePremium,
                    contentDescription = "1er",
                    tint = Color(0xFFF59E0B),
                    modifier = Modifier.size(22.dp)
                )
                2 -> Icon(
                    imageVector = Icons.Filled.WorkspacePremium,
                    contentDescription = "2e",
                    tint = Color(0xFF94A3B8),
                    modifier = Modifier.size(20.dp)
                )
                3 -> Icon(
                    imageVector = Icons.Filled.WorkspacePremium,
                    contentDescription = "3e",
                    tint = Color(0xFFB45309),
                    modifier = Modifier.size(19.dp)
                )
                else -> Text(
                    text = "${player.rank}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Avatar
        StudentAvatar(
            photoUri = player.profilePhotoUri,
            fullName = player.fullName,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
        )

        Spacer(modifier = Modifier.width(10.dp))

        // Name & School
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = player.fullName,
                    fontSize = 13.5.sp,
                    fontWeight = if (isMe) FontWeight.ExtraBold else FontWeight.Bold,
                    color = if (isMe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isMe) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            text = "VOUS",
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (player.schoolName.isNotBlank() || player.city.isNotBlank()) {
                val details = listOf(player.schoolName, player.city).filter { it.isNotBlank() }.joinToString(" • ")
                Text(
                    text = details,
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // XP Amount
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "${player.xp} XP",
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (player.isPromoted) {
                Icon(
                    imageVector = Icons.Filled.ArrowDropUp,
                    contentDescription = "Promotion",
                    tint = GreenPromotion,
                    modifier = Modifier.size(20.dp)
                )
            } else if (player.isRelegated) {
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = "Relégation",
                    tint = RedRelegation,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/**
 * 6. INVITE TAB CONTENT (Mockup "Inviter")
 */
@Composable
fun ProfileInviteTab(
    userId: String,
    corisBalance: Int,
    onInviteShared: () -> Unit
) {
    val context = LocalContext.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFFEF3C7)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.CardGiftcard,
                    contentDescription = null,
                    tint = Color(0xFFD97706),
                    modifier = Modifier.size(38.dp)
                )
            }

            Text(
                text = "Invitez vos camarades",
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Text(
                text = "Partagez BiblioBF avec vos camarades de classe et amis pour réviser ensemble les examens et concours nationaux.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFFF0FDF4),
                border = BorderStroke(1.dp, Color(0xFFBBF7D0))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CowrieShellIcon(modifier = Modifier.size(26.dp))
                    Column {
                        Text(
                            text = "+5 Coris par partage réussi",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF166534)
                        )
                        Text(
                            text = "Vos Coris actuels : $corisBalance Coris",
                            fontSize = 11.5.sp,
                            color = Color(0xFF15803D)
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val sendIntent = Intent().apply {
                        action = Intent.ACTION_SEND
                        putExtra(
                            Intent.EXTRA_TEXT,
                            "Rejoins-moi sur BiblioBF pour réviser gratuitement les cours, annales, devoirs et romans scolaires du Burkina Faso ! Télécharge l'application sur le Play Store : https://play.google.com/store/apps/details?id=com.mhdsissaogo.bibliobf.com"
                        )
                        type = "text/plain"
                    }
                    try {
                        val shareIntent = Intent.createChooser(sendIntent, "Inviter via...").apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(shareIntent)
                        onInviteShared()
                    } catch (_: Exception) {
                        android.widget.Toast.makeText(
                            context,
                            "Aucune application de partage disponible.",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("btn_invite_share"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SlateBluePrimary)
            ) {
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Partager avec mes camarades",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

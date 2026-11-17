package com.example.ui.screens.learn

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurfaceCard
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.theme.ThemeState

@DrawableRes
fun resolveAstuceDrawableRes(uri: String?): Int? {
    if (uri.isNullOrBlank()) return null
    val key = uri.removePrefix("drawable://").trim()
    return when (key) {
        "astuce_rev_desk_1794846923389" -> R.drawable.astuce_rev_desk_1794846923389
        "astuce_rev_pomodoro_1794846946580" -> R.drawable.astuce_rev_pomodoro_1794846946580
        "astuce_memorize_cards_1794846990444" -> R.drawable.astuce_memorize_cards_1794846990444
        "astuce_fiche_clean_1794846989504" -> R.drawable.astuce_fiche_clean_1794846989504
        "astuce_rev_group_1794846947527" -> R.drawable.astuce_rev_group_1794846947527
        "astuce_exam_prep_1794846991104" -> R.drawable.astuce_exam_prep_1794846991104
        "astuce_desk_compare_1794846990909" -> R.drawable.astuce_desk_compare_1794846990909
        "astuce_home_chores_1794846949103" -> R.drawable.astuce_home_chores_1794846949103
        "astuce_home_study_1794846924331" -> R.drawable.astuce_home_study_1794846924331
        "astuce_read_corner_1794846969646" -> R.drawable.astuce_read_corner_1794846969646
        "astuce_respect_talk_1794846969529" -> R.drawable.astuce_respect_talk_1794846969529
        "astuce_motivate_check_1794846992889" -> R.drawable.astuce_motivate_check_1794846992889
        "astuce_note_closeup_1794846993371" -> R.drawable.astuce_note_closeup_1794846993371
        "astuce_tutor_board_1794846992047" -> R.drawable.astuce_tutor_board_1794846992047
        "astuce_same_day_1794846993901" -> R.drawable.astuce_same_day_1794846993901
        "astuce_class_note_1794846923763" -> R.drawable.astuce_class_note_1794846923763
        "astuce_catchup_app_1794846970120" -> R.drawable.astuce_catchup_app_1794846970120
        "astuce_bag_ready_1794846969697" -> R.drawable.astuce_bag_ready_1794846969697
        "astuce_weekly_grid_1794847013466" -> R.drawable.astuce_weekly_grid_1794847013466
        "astuce_break_tasks_1794847013516" -> R.drawable.astuce_break_tasks_1794847013516
        "astuce_goals_board_1794847014332" -> R.drawable.astuce_goals_board_1794847014332
        "astuce_org_plan_1794846922889" -> R.drawable.astuce_org_plan_1794846922889
        "astuce_sleep_rest_1794846949480" -> R.drawable.astuce_sleep_rest_1794846949480
        "astuce_sport_study_1794847015170" -> R.drawable.astuce_sport_study_1794847015170
        "astuce_prim_read_1794846923883" -> R.drawable.astuce_prim_read_1794846923883
        "astuce_prim_mult_1794847015095" -> R.drawable.astuce_prim_mult_1794847015095
        "astuce_prim_write_1794847015603" -> R.drawable.astuce_prim_write_1794847015603
        "astuce_prim_auto_1794847034067" -> R.drawable.astuce_prim_auto_1794847034067
        "astuce_prim_rules_1794847035060" -> R.drawable.astuce_prim_rules_1794847035060
        "astuce_prim_science_1794846970744" -> R.drawable.astuce_prim_science_1794846970744
        "astuce_tech_tp_1794847036127" -> R.drawable.astuce_tech_tp_1794847036127
        "astuce_tech_draft_1794846949334" -> R.drawable.astuce_tech_draft_1794846949334
        "astuce_tech_work_1794846930842" -> R.drawable.astuce_tech_work_1794846930842
        "astuce_tech_meca_1794847036263" -> R.drawable.astuce_tech_meca_1794847036263
        "astuce_tech_tools_1794847036058" -> R.drawable.astuce_tech_tools_1794847036058
        "astuce_tech_stage_1794846949689" -> R.drawable.astuce_tech_stage_1794846949689
        else -> null
    }
}

/**
 * Miniature carrée/compacte utilisée sur les cartes avant de cliquer sur une astuce.
 */
@Composable
fun AstuceCardThumbnail(
    thumbnailUri: String?,
    categoryColor: Color,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val drawableRes = resolveAstuceDrawableRes(thumbnailUri)
    Box(
        modifier = modifier
            .size(86.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(categoryColor.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center
    ) {
        when {
            drawableRes != null -> {
                Image(
                    painter = painterResource(id = drawableRes),
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            !thumbnailUri.isNullOrBlank() && thumbnailUri.startsWith("diagram://") -> {
                AstuceDiagramCard(
                    diagramKey = thumbnailUri.removePrefix("diagram://"),
                    compact = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
            !thumbnailUri.isNullOrBlank() -> {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(thumbnailUri)
                        .crossfade(true)
                        .build(),
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                Icon(
                    imageVector = Icons.Filled.Lightbulb,
                    contentDescription = contentDescription,
                    tint = categoryColor,
                    modifier = Modifier.size(36.dp)
                )
            }
        }
    }
}

/**
 * Illustration intégrée à taille modérée (ne remplit pas tout l'écran) pour le lecteur d'astuce.
 */
@Composable
fun AstuceInlineIllustration(
    uri: String?,
    caption: String?,
    contentDescription: String,
    maxHeight: Dp = 166.dp,
    modifier: Modifier = Modifier
) {
    if (uri.isNullOrBlank()) return
    val isDark = ThemeState.isDarkMode
    val drawableRes = resolveAstuceDrawableRes(uri)

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when {
            drawableRes != null -> {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isDark) DarkGlassSurfaceCard else Color.White,
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(maxHeight)
                ) {
                    Image(
                        painter = painterResource(id = drawableRes),
                        contentDescription = contentDescription,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(16.dp))
                    )
                }
            }
            uri.startsWith("diagram://") -> {
                AstuceDiagramCard(
                    diagramKey = uri.removePrefix("diagram://"),
                    compact = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 128.dp, max = maxHeight)
                )
            }
            else -> {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isDark) DarkGlassSurfaceCard else Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(maxHeight)
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(uri)
                            .crossfade(true)
                            .build(),
                        contentDescription = contentDescription,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(16.dp))
                    )
                }
            }
        }

        if (!caption.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    fontStyle = FontStyle.Italic
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            )
        }
    }
}

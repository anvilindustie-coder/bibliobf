package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.EducationTaxonomy
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*

@Composable
fun GradePickerDialog(
    currentGrade: String,
    onGradeSelected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = ThemeState.isDarkMode

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (isDark) Color(0xFF0F172A) else Color.White,
        shape = RoundedCornerShape(22.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color(0xFF1E293B) else SkyBlueContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.School,
                        contentDescription = null,
                        tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = AppStrings.t("settings_grade_dialog_title"),
                        fontWeight = FontWeight.Black,
                        fontSize = 17.sp,
                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                    )
                    Text(
                        text = AppStrings.t("grade_picker_subtitle"),
                        fontSize = 11.5.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                    )
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = AppStrings.t("grade_picker_desc"),
                    fontSize = 12.5.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                    lineHeight = 17.sp
                )
                Spacer(modifier = Modifier.height(14.dp))

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(260.dp)
                ) {
                    items(EducationTaxonomy.GRADE_LEVELS) { grade ->
                        val isSelected = grade.equals(currentGrade, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) {
                                AcademicBluePrimary
                            } else if (isDark) {
                                Color(0xFF1E293B)
                            } else {
                                SkyBlueContainer
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) {
                                    SkyBlueLight
                                } else if (isDark) {
                                    DarkGlassBorder
                                } else {
                                    Color(0xFFBAE6FD)
                                }
                            ),
                            modifier = Modifier
                                .clickable {
                                    onGradeSelected(grade)
                                    onDismiss()
                                }
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(vertical = 12.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = grade,
                                        fontWeight = if (isSelected) FontWeight.Black else FontWeight.Bold,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (isSelected) Color.White else (if (isDark) DarkTextPrimary else LightTextPrimary)
                                    )
                                    if (isSelected) {
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = AppStrings.t("action_cancel"),
                    color = if (isDark) SkyBlueLight else AcademicBluePrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}


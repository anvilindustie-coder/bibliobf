package com.example.ui.screens.learn

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AstuceEntity
import com.example.data.repository.BibliobfRepository
import com.example.data.seed.AstuceCategoryMeta
import com.example.data.seed.AstucesCategories
import com.example.ui.theme.*
import com.example.util.HapticHelper
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnAstucesView(
    repository: BibliobfRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isDark = ThemeState.isDarkMode

    val allAstuces by repository.getAllAstuces().collectAsStateWithLifecycle(initialValue = emptyList())

    var selectedCategory by remember { mutableStateOf("Tous") }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchVisible by remember { mutableStateOf(false) }

    var activeAstuceForReading by remember { mutableStateOf<AstuceEntity?>(null) }

    val extraCategories = remember(allAstuces) {
        val officialTitles = AstucesCategories.all.map { it.title.lowercase() }.toSet()
        allAstuces.map { it.category.trim() }
            .filter { it.isNotBlank() && it.lowercase() !in officialTitles }
            .distinct()
    }

    val filteredAstuces = remember(allAstuces, selectedCategory, searchQuery) {
        allAstuces.filter { astuce ->
            val matchesCategory = when (selectedCategory) {
                "Tous" -> true
                "Favoris" -> astuce.isFavorite
                else -> astuce.category.equals(selectedCategory, ignoreCase = true)
            }
            val matchesSearch = searchQuery.isBlank() ||
                astuce.title.contains(searchQuery, ignoreCase = true) ||
                astuce.subtitle.contains(searchQuery, ignoreCase = true) ||
                astuce.category.contains(searchQuery, ignoreCase = true) ||
                astuce.gradeLevel.contains(searchQuery, ignoreCase = true) ||
                astuce.contentSummary.contains(searchQuery, ignoreCase = true)
            matchesCategory && matchesSearch
        }
    }

    BackHandler(enabled = activeAstuceForReading != null) {
        activeAstuceForReading = null
    }

    if (activeAstuceForReading != null) {
        AstuceNativeReaderView(
            astuce = activeAstuceForReading!!,
            onBack = { activeAstuceForReading = null },
            onToggleFavorite = { isFav ->
                coroutineScope.launch {
                    repository.toggleAstuceFavorite(activeAstuceForReading!!.id, isFav)
                    activeAstuceForReading = activeAstuceForReading?.copy(isFavorite = isFav)
                }
            }
        )
        return
    }

    val bgColor = if (isDark) DarkBackground else LightBackground
    val cardBg = if (isDark) DarkGlassSurfaceCard else Color.White
    val subtleBg = if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)
    val textPrimary = if (isDark) DarkTextPrimary else LightTextPrimary
    val textSecondary = if (isDark) DarkTextSecondary else LightTextSecondary
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    HapticHelper.performClick(context)
                    onBack()
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(cardBg)
                    .border(1.dp, borderColor, CircleShape)
                    .testTag("astuces_back_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Retour",
                    tint = textPrimary
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Astuces",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        color = textPrimary
                    )
                )
                Text(
                    text = "Guides pratiques illustrés • Primaire au Supérieur",
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = textSecondary,
                        fontSize = 11.5.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = {
                    HapticHelper.performClick(context)
                    isSearchVisible = !isSearchVisible
                    if (!isSearchVisible) searchQuery = ""
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (isSearchVisible) AcademicBluePrimary.copy(alpha = 0.14f) else cardBg)
                    .border(1.dp, borderColor, CircleShape)
            ) {
                Icon(
                    imageVector = if (isSearchVisible) Icons.Default.Close else Icons.Outlined.Search,
                    contentDescription = if (isSearchVisible) "Fermer la recherche" else "Rechercher une astuce",
                    tint = if (isSearchVisible) AcademicBluePrimary else textPrimary
                )
            }
        }

        // Barre de recherche dépliable
        AnimatedVisibility(visible = isSearchVisible) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        "Rechercher un thème, niveau (CAP, CM2, Lycée)...",
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = textSecondary
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Effacer")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = cardBg,
                    unfocusedContainerColor = cardBg,
                    focusedBorderColor = AcademicBluePrimary,
                    unfocusedBorderColor = borderColor,
                    focusedTextColor = textPrimary,
                    unfocusedTextColor = textPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(top = 4.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Hero Banner BiblioBF
            item(key = "astuces_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF0369A1), Color(0xFF0EA5E9))
                            )
                        )
                        .padding(18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoStories,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Méthodes pour réussir",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    fontSize = 17.sp
                                )
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Résumés par thème, étapes détaillées et scènes pratiques.",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = Color.White.copy(alpha = 0.92f),
                                    lineHeight = 16.sp
                                )
                            )
                        }
                    }
                }
            }

            // Chips de catégories
            item(key = "astuces_chips") {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "chip_tous") {
                        CategoryFilterChip(
                            label = "Tous",
                            isSelected = selectedCategory == "Tous",
                            accentColor = AcademicBluePrimary,
                            isDark = isDark,
                            onClick = {
                                HapticHelper.performClick(context)
                                selectedCategory = "Tous"
                            }
                        )
                    }

                    item(key = "chip_favoris") {
                        CategoryFilterChip(
                            label = "Favoris",
                            isSelected = selectedCategory == "Favoris",
                            accentColor = Color(0xFFF59E0B),
                            isDark = isDark,
                            onClick = {
                                HapticHelper.performClick(context)
                                selectedCategory = "Favoris"
                            }
                        )
                    }

                    items(AstucesCategories.all, key = { it.id }) { meta ->
                        CategoryFilterChip(
                            label = meta.shortTitle,
                            isSelected = selectedCategory.equals(meta.title, ignoreCase = true),
                            accentColor = Color(meta.accentHex),
                            isDark = isDark,
                            onClick = {
                                HapticHelper.performClick(context)
                                selectedCategory = meta.title
                            }
                        )
                    }

                    items(extraCategories, key = { "extra_$it" }) { extraCat ->
                        CategoryFilterChip(
                            label = extraCat,
                            isSelected = selectedCategory.equals(extraCat, ignoreCase = true),
                            accentColor = AcademicBluePrimary,
                            isDark = isDark,
                            onClick = {
                                HapticHelper.performClick(context)
                                selectedCategory = extraCat
                            }
                        )
                    }
                }
            }

            if (filteredAstuces.isEmpty()) {
                item(key = "empty_state") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        shape = RoundedCornerShape(20.dp),
                        color = cardBg,
                        tonalElevation = 1.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(AcademicBluePrimary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (selectedCategory == "Favoris") Icons.Filled.BookmarkBorder else Icons.Filled.Lightbulb,
                                    contentDescription = null,
                                    tint = AcademicBluePrimary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = when {
                                    selectedCategory == "Favoris" -> "Aucun favori enregistré"
                                    searchQuery.isNotBlank() -> "Aucun guide trouvé"
                                    else -> "Chargement des astuces..."
                                },
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = textPrimary
                                )
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = when {
                                    selectedCategory == "Favoris" -> "Appuie sur le signet d'une astuce pour la garder à portée de main avant tes devoirs."
                                    searchQuery.isNotBlank() -> "Essaie un autre mot-clé comme « fiche », « Pomodoro », « CAP » ou « lecture »."
                                    else -> "Les guides pédagogiques sont en cours de préparation."
                                },
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = textSecondary,
                                    lineHeight = 18.sp
                                ),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else if (selectedCategory == "Tous" && searchQuery.isBlank()) {
                // Vue structurée par thème avec résumé du chapitre/thème avant ses 6 cartes
                AstucesCategories.all.forEach { meta ->
                    val catAstuces = filteredAstuces.filter {
                        it.category.equals(meta.title, ignoreCase = true)
                    }
                    if (catAstuces.isNotEmpty()) {
                        item(key = "theme_header_${meta.id}") {
                            ThemeSummaryCard(
                                meta = meta,
                                isDark = isDark
                            )
                        }
                        items(catAstuces, key = { it.id }) { astuce ->
                            AstuceItemCard(
                                astuce = astuce,
                                onClick = {
                                    HapticHelper.performClick(context)
                                    activeAstuceForReading = astuce
                                },
                                onToggleBookmark = {
                                    HapticHelper.performClick(context)
                                    coroutineScope.launch {
                                        repository.toggleAstuceFavorite(astuce.id, !astuce.isFavorite)
                                    }
                                }
                            )
                        }
                    }
                }

                // Eventuelles astuces ajoutées hors des thèmes principaux
                val officialTitles = AstucesCategories.all.map { it.title.lowercase() }.toSet()
                val customAstuces = filteredAstuces.filter { it.category.lowercase() !in officialTitles }
                if (customAstuces.isNotEmpty()) {
                    item(key = "theme_header_extra") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = subtleBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Autres conseils",
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                    items(customAstuces, key = { it.id }) { astuce ->
                        AstuceItemCard(
                            astuce = astuce,
                            onClick = {
                                HapticHelper.performClick(context)
                                activeAstuceForReading = astuce
                            },
                            onToggleBookmark = {
                                HapticHelper.performClick(context)
                                coroutineScope.launch {
                                    repository.toggleAstuceFavorite(astuce.id, !astuce.isFavorite)
                                }
                            }
                        )
                    }
                }
            } else {
                // Vue catégorie unique, favoris ou recherche
                val selectedMeta = AstucesCategories.findMeta(selectedCategory)
                if (selectedMeta != null) {
                    item(key = "selected_theme_header_${selectedMeta.id}") {
                        ThemeSummaryCard(
                            meta = selectedMeta,
                            isDark = isDark
                        )
                    }
                }

                items(filteredAstuces, key = { it.id }) { astuce ->
                    AstuceItemCard(
                        astuce = astuce,
                        onClick = {
                            HapticHelper.performClick(context)
                            activeAstuceForReading = astuce
                        },
                        onToggleBookmark = {
                            HapticHelper.performClick(context)
                            coroutineScope.launch {
                                repository.toggleAstuceFavorite(astuce.id, !astuce.isFavorite)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryFilterChip(
    label: String,
    isSelected: Boolean,
    accentColor: Color,
    isDark: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        color = when {
            isSelected -> accentColor
            isDark -> Color(0xFF1E293B)
            else -> Color(0xFFE2E8F0)
        },
        shape = RoundedCornerShape(20.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Text(
                text = label,
                color = when {
                    isSelected -> Color.White
                    isDark -> Color(0xFFE2E8F0)
                    else -> Color(0xFF1E293B)
                },
                fontSize = 12.5.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

/**
 * Carte d'introduction et de résumé pour chaque chapitre/thème dans la liste.
 */
@Composable
private fun ThemeSummaryCard(
    meta: AstuceCategoryMeta,
    isDark: Boolean
) {
    val accent = Color(meta.accentHex)
    val cardBg = if (isDark) Color(0xFF172235) else accent.copy(alpha = 0.08f)
    val borderCol = if (isDark) accent.copy(alpha = 0.35f) else accent.copy(alpha = 0.25f)
    val titleCol = if (isDark) DarkTextPrimary else Color(0xFF0F172A)
    val bodyCol = if (isDark) Color(0xFFCBD5E1) else Color(0xFF334155)
    val themeIcon = when (meta.id) {
        "cat_revision" -> Icons.Filled.MenuBook
        "cat_maison" -> Icons.Filled.Home
        "cat_classe" -> Icons.Filled.School
        "cat_organisation" -> Icons.Filled.EventNote
        "cat_primaire" -> Icons.Filled.AutoAwesome
        else -> Icons.Filled.Build
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cardBg,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
            .border(1.dp, borderCol, RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = themeIcon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Text(
                    text = meta.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        color = titleCol,
                        fontSize = 14.5.sp,
                        lineHeight = 19.sp
                    ),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.School,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Public : ${meta.targetPublic}",
                    color = accent,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = meta.themeSummary,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = bodyCol,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp
                )
            )
        }
    }
}

/**
 * Carte d'astuce avec miniature visuelle visible avant le clic, niveau scolaire et durée de lecture.
 */
@Composable
private fun AstuceItemCard(
    astuce: AstuceEntity,
    onClick: () -> Unit,
    onToggleBookmark: () -> Unit
) {
    val isDark = ThemeState.isDarkMode
    val meta = remember(astuce.category) { AstucesCategories.findMeta(astuce.category) }
    val accent = Color(meta?.accentHex ?: 0xFF0284C7L)
    val cardBg = if (isDark) DarkGlassSurfaceCard else Color.White
    val borderCol = if (isDark) DarkGlassBorder else LightGlassBorder
    val titleCol = if (isDark) DarkTextPrimary else LightTextPrimary
    val subCol = if (isDark) DarkTextSecondary else LightTextSecondary
    val chevronBg = if (isDark) Color(0xFF0F172A) else Color(0xFFF1F5F9)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, borderCol, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("astuce_card_${astuce.id}"),
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        shadowElevation = if (isDark) 0.dp else 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Miniature visible avant de cliquer
            AstuceCardThumbnail(
                thumbnailUri = astuce.thumbnailUri,
                categoryColor = accent,
                contentDescription = astuce.title
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = accent.copy(alpha = if (isDark) 0.22f else 0.12f)
                    ) {
                        Text(
                            text = meta?.shortTitle ?: astuce.category,
                            color = if (isDark) Color(0xFFE0F2FE) else accent,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }

                    IconButton(
                        onClick = onToggleBookmark,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (astuce.isFavorite) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = if (astuce.isFavorite) "Retirer des favoris" else "Ajouter aux favoris",
                            tint = if (astuce.isFavorite) accent else subCol,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Text(
                    text = astuce.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = titleCol,
                        fontSize = 14.5.sp,
                        lineHeight = 19.sp
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (astuce.subtitle.isNotBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = astuce.subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = subCol,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Icon(
                            imageVector = Icons.Default.School,
                            contentDescription = null,
                            tint = Color(0xFF16A34A),
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = astuce.gradeLevel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isDark) Color(0xFF86EFAC) else Color(0xFF15803D),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text("•", color = subCol, fontSize = 11.sp)

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AccessTime,
                            contentDescription = null,
                            tint = subCol,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "${astuce.readingTimeMinutes} min",
                            fontSize = 11.sp,
                            color = subCol
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(chevronBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Lire l'astuce",
                    tint = subCol,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

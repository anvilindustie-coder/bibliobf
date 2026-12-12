package com.example.ui.screens.admin

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.RemoteSchoolsManager
import com.example.data.model.SchoolDirectory
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminSchoolsSection(
    snackbarHostState: SnackbarHostState,
    isDark: Boolean
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val customSchools by RemoteSchoolsManager.customSchoolsFlow.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        RemoteSchoolsManager.startRealtimeListener(context)
        RemoteSchoolsManager.refreshIfNeeded(context, force = true)
    }

    val allCities = remember(customSchools) {
        SchoolDirectory.getAllCities(customSchools).filterNot { it == "Autre ville" }
    }

    var selectedCity by remember(allCities) {
        mutableStateOf(allCities.firstOrNull() ?: "Ouagadougou")
    }
    var useCustomCity by remember { mutableStateOf(false) }
    var customCityInput by remember { mutableStateOf("") }
    var cityDropdownExpanded by remember { mutableStateOf(false) }

    var newSchoolName by remember { mutableStateOf("") }
    var newSchoolSigle by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }

    var browseSearchQuery by remember { mutableStateOf("") }
    var showBuiltInList by remember { mutableStateOf(true) }

    val effectiveCity = remember(useCustomCity, customCityInput, selectedCity) {
        val raw = if (useCustomCity) customCityInput else selectedCity
        SchoolDirectory.canonicalizeCityName(raw)
    }

    val previewDisplay = remember(newSchoolName, newSchoolSigle) {
        RemoteSchoolsManager.formatEstablishmentDisplay(newSchoolName, newSchoolSigle)
    }

    val totalCustomCount = remember(customSchools) {
        customSchools.values.sumOf { it.size }
    }

    val builtInSchoolsForCity = remember(effectiveCity) {
        if (effectiveCity.isBlank()) emptyList()
        else SchoolDirectory.getBuiltInSchoolsForCity(effectiveCity)
    }
    val customSchoolsForCity = remember(effectiveCity, customSchools) {
        if (effectiveCity.isBlank()) emptyList()
        else customSchools[effectiveCity].orEmpty()
    }

    val filteredCustomSchools = remember(customSchoolsForCity, browseSearchQuery) {
        val q = browseSearchQuery.trim().lowercase()
        if (q.isBlank()) customSchoolsForCity
        else customSchoolsForCity.filter { it.lowercase().contains(q) }
    }
    val filteredBuiltInSchools = remember(builtInSchoolsForCity, browseSearchQuery) {
        val q = browseSearchQuery.trim().lowercase()
        if (q.isBlank()) builtInSchoolsForCity
        else builtInSchoolsForCity.filter { it.lowercase().contains(q) }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_schools_section")
    ) {
        item {
            LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Apartment,
                                contentDescription = null,
                                tint = ElectricBlueGlow,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Villes & Établissements",
                                fontWeight = FontWeight.Black,
                                fontSize = 16.sp,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                if (isSyncing) return@OutlinedButton
                                isSyncing = true
                                coroutineScope.launch {
                                    val synced = RemoteSchoolsManager.refreshIfNeeded(context, force = true)
                                    isSyncing = false
                                    val count = synced.values.sumOf { it.size }
                                    snackbarHostState.showSnackbar("Catalogue synchronisé ($count ajout(s) Cloud).")
                                }
                            },
                            enabled = !isSyncing,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("btn_admin_sync_schools")
                        ) {
                            if (isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = ElectricBlueGlow
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Sync,
                                    contentDescription = "Synchroniser les établissements",
                                    tint = ElectricBlueGlow,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Sync Cloud",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = ElectricBlueGlow
                            )
                        }
                    }

                    Text(
                        text = "Ajoutez un établissement ou une nouvelle ville : il apparaîtra automatiquement dans les suggestions des élèves pour cette ville.",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = ElectricBluePrimary.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "${allCities.size} villes",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = ElectricBlueGlow,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = BibliobfGreen.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "$totalCustomCount ajout(s) Cloud",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color(0xFF6EE7B7) else Color(0xFF047857),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Card: Add establishment + sync
        item {
            LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Ajouter un établissement",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                    )

                    // City selector
                    ExposedDropdownMenuBox(
                        expanded = cityDropdownExpanded,
                        onExpandedChange = { cityDropdownExpanded = !cityDropdownExpanded }
                    ) {
                        OutlinedTextField(
                            value = if (useCustomCity) "Nouvelle ville..." else selectedCity,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Ville *") },
                            leadingIcon = {
                                Icon(Icons.Filled.LocationCity, contentDescription = null, tint = ElectricBlueGlow)
                            },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = cityDropdownExpanded)
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                                .testTag("dropdown_admin_school_city")
                        )

                        ExposedDropdownMenu(
                            expanded = cityDropdownExpanded,
                            onDismissRequest = { cityDropdownExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "+ Ajouter une nouvelle ville",
                                        fontWeight = FontWeight.Bold,
                                        color = ElectricBlueGlow
                                    )
                                },
                                onClick = {
                                    useCustomCity = true
                                    cityDropdownExpanded = false
                                }
                            )
                            HorizontalDivider()
                            allCities.forEach { c ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            c,
                                            fontWeight = if (!useCustomCity && c == selectedCity) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        useCustomCity = false
                                        selectedCity = c
                                        cityDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = useCustomCity) {
                        OutlinedTextField(
                            value = customCityInput,
                            onValueChange = { customCityInput = it },
                            label = { Text("Nom de la nouvelle ville *") },
                            placeholder = { Text("Ex : Pouytenga, Toma, Bittou...") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_admin_new_city")
                        )
                    }

                    OutlinedTextField(
                        value = newSchoolName,
                        onValueChange = { newSchoolName = it },
                        label = { Text("Nom de l'établissement *") },
                        placeholder = { Text("Ex : Lycée Municipal de Tanghin") },
                        leadingIcon = {
                            Icon(Icons.Filled.School, contentDescription = null, tint = ElectricBlueGlow)
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_admin_school_name")
                    )

                    OutlinedTextField(
                        value = newSchoolSigle,
                        onValueChange = { newSchoolSigle = it },
                        label = { Text("Sigle / Abréviation (optionnel)") },
                        placeholder = { Text("Ex : LMT, LPZK, PMK...") },
                        leadingIcon = {
                            Icon(Icons.Filled.Tag, contentDescription = null, tint = ElectricBlueGlow)
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_admin_school_sigle")
                    )

                    AnimatedVisibility(visible = previewDisplay.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ElectricBluePrimary.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.30f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Aperçu élève : $previewDisplay (${effectiveCity.ifBlank { "Ville" }})",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ElectricBlueGlow,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (isSaving) return@Button
                            isSaving = true
                            coroutineScope.launch {
                                val res = RemoteSchoolsManager.addEstablishmentAndSync(
                                    context = context,
                                    city = effectiveCity,
                                    establishmentName = newSchoolName,
                                    sigle = newSchoolSigle
                                )
                                isSaving = false
                                res.fold(
                                    onSuccess = { addedDisplay ->
                                        if (useCustomCity && effectiveCity.isNotBlank()) {
                                            selectedCity = effectiveCity
                                            useCustomCity = false
                                            customCityInput = ""
                                        }
                                        newSchoolName = ""
                                        newSchoolSigle = ""
                                        snackbarHostState.showSnackbar("Ajouté et synchronisé : $addedDisplay ($effectiveCity)")
                                    },
                                    onFailure = { err ->
                                        snackbarHostState.showSnackbar(err.message ?: "Erreur lors de l'ajout.")
                                    }
                                )
                            }
                        },
                        enabled = !isSaving && newSchoolName.isNotBlank() && effectiveCity.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SlateBluePrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_admin_add_school")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Filled.CloudUpload,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = if (isSaving) "Synchronisation..." else "Ajouter et synchroniser",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }

        // City Browser Header & Search
        item {
            LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (effectiveCity.isBlank()) "Établissements"
                            else "Catalogue : $effectiveCity (${customSchoolsForCity.size + builtInSchoolsForCity.size})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedTextField(
                        value = browseSearchQuery,
                        onValueChange = { browseSearchQuery = it },
                        placeholder = { Text("Filtrer par nom ou sigle dans $effectiveCity...") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = ElectricBlueGlow) },
                        trailingIcon = {
                            if (browseSearchQuery.isNotBlank()) {
                                IconButton(onClick = { browseSearchQuery = "" }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Effacer")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_admin_school_filter")
                    )
                }
            }
        }

        // Custom Cloud-synced establishments (editable/deletable)
        if (filteredCustomSchools.isNotEmpty()) {
            item {
                Text(
                    text = "Ajouts administrateur synchronisés (${filteredCustomSchools.size})",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) Color(0xFF6EE7B7) else Color(0xFF047857),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            items(filteredCustomSchools, key = { "custom_${effectiveCity}_$it" }) { school ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isDark) Color(0xFF1E293B) else Color.White,
                    border = BorderStroke(1.dp, BibliobfGreen.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(BibliobfGreen.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudDone,
                                contentDescription = null,
                                tint = BibliobfGreen,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = school,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                            )
                            Text(
                                text = "Cloud • Synchronisé",
                                fontSize = 10.5.sp,
                                color = if (isDark) Color(0xFF6EE7B7) else Color(0xFF047857),
                                fontWeight = FontWeight.Medium
                            )
                        }
                        IconButton(
                            onClick = {
                                coroutineScope.launch {
                                    val res = RemoteSchoolsManager.removeCustomEstablishmentAndSync(
                                        context = context,
                                        city = effectiveCity,
                                        establishmentDisplay = school
                                    )
                                    res.fold(
                                        onSuccess = {
                                            snackbarHostState.showSnackbar("Établissement retiré : $school")
                                        },
                                        onFailure = { err ->
                                            snackbarHostState.showSnackbar(err.message ?: "Erreur lors de la suppression.")
                                        }
                                    )
                                }
                            },
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Retirer l'établissement",
                                tint = BibliobfRed
                            )
                        }
                    }
                }
            }
        }

        // Built-in directory toggle & list
        if (filteredBuiltInSchools.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showBuiltInList = !showBuiltInList }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Répertoire intégré (${filteredBuiltInSchools.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                    )
                    Icon(
                        imageVector = if (showBuiltInList) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = "Afficher ou masquer",
                        tint = ElectricBlueGlow
                    )
                }
            }

            if (showBuiltInList) {
                items(filteredBuiltInSchools, key = { "builtin_${effectiveCity}_$it" }) { school ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isDark) Color(0xFF0F172A).copy(alpha = 0.72f) else Color(0xFFF8FAFC),
                        border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Apartment,
                                contentDescription = null,
                                tint = SlateBluePrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = school,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            val sigle = SchoolDirectory.extractSigle(school)
                            if (sigle.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = SlateBluePrimary.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = sigle,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SlateBluePrimary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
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

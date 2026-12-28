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
import com.example.data.model.AdminUserSummary
import com.example.data.model.RemoteSchoolsManager
import com.example.data.model.SchoolDirectory
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.*
import com.example.util.AppAnalyticsManager
import kotlinx.coroutines.launch
import java.util.Locale

private data class SchoolEditTarget(
    val city: String,
    val display: String,
    val isBuiltIn: Boolean
)

private data class SchoolDeleteTarget(
    val city: String,
    val display: String,
    val isBuiltIn: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminSchoolsSection(
    snackbarHostState: SnackbarHostState,
    isDark: Boolean,
    userSummaries: List<AdminUserSummary> = emptyList(),
    initialCity: String? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val customSchools by RemoteSchoolsManager.customSchoolsFlow.collectAsStateWithLifecycle()
    val hiddenBuiltIn by RemoteSchoolsManager.hiddenBuiltInFlow.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        RemoteSchoolsManager.getCustomSchoolsSnapshot(context)
        RemoteSchoolsManager.getHiddenBuiltInSnapshot(context)
        RemoteSchoolsManager.startRealtimeListener(context)
        RemoteSchoolsManager.refreshIfNeeded(context, force = true)
    }

    // Aggregate student counts per normalized city
    val studentsByCity = remember(userSummaries) {
        val map = mutableMapOf<String, Int>()
        userSummaries.forEach { s ->
            val raw = s.user.city.trim()
            if (raw.isNotBlank()) {
                val norm = AppAnalyticsManager.normalizeCityName(raw)
                map[norm] = (map[norm] ?: 0) + 1
            }
        }
        map
    }

    // Aggregate student counts per normalized school name
    val studentsBySchoolNorm = remember(userSummaries) {
        val map = mutableMapOf<String, Int>()
        userSummaries.forEach { s ->
            val raw = s.user.schoolName.trim()
            if (raw.isNotBlank()) {
                val norm = SchoolDirectory.normalizeForComparison(raw)
                map[norm] = (map[norm] ?: 0) + 1
            }
        }
        map
    }

    val allCities = remember(customSchools, studentsByCity) {
        val dirCities = SchoolDirectory.getAllCities(customSchools).filterNot { it == "Autre ville" }
        val studentCities = studentsByCity.keys.filterNot {
            it.equals("Non renseignée", ignoreCase = true) || it.equals("Autre ville", ignoreCase = true)
        }
        val combined = LinkedHashMap<String, String>()
        dirCities.forEach { combined.putIfAbsent(SchoolDirectory.normalizeForComparison(it), it) }
        studentCities.forEach { combined.putIfAbsent(SchoolDirectory.normalizeForComparison(it), it) }
        combined.values.toList()
    }

    var viewMode by remember { mutableIntStateOf(0) } // 0 = Établissements, 1 = Villes
    var selectedCity by remember(allCities, initialCity) {
        val initial = initialCity?.let { SchoolDirectory.canonicalizeCityName(it) }
            ?.takeIf { it.isNotBlank() && it != "Non renseignée" }
        mutableStateOf(
            if (initial != null && allCities.any { it.equals(initial, ignoreCase = true) }) {
                allCities.first { it.equals(initial, ignoreCase = true) }
            } else {
                allCities.firstOrNull() ?: "Ouagadougou"
            }
        )
    }

    LaunchedEffect(initialCity) {
        if (!initialCity.isNullOrBlank() && initialCity != "Non renseignée") {
            val canonical = SchoolDirectory.canonicalizeCityName(initialCity)
            val matched = allCities.firstOrNull { it.equals(canonical, ignoreCase = true) } ?: canonical
            selectedCity = matched
            viewMode = 0
        }
    }

    var useCustomCity by remember { mutableStateOf(false) }
    var customCityInput by remember { mutableStateOf("") }
    var cityDropdownExpanded by remember { mutableStateOf(false) }
    var showAddForm by remember { mutableStateOf(false) }

    var newSchoolName by remember { mutableStateOf("") }
    var newSchoolSigle by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }

    var browseSearchQuery by remember { mutableStateOf("") }
    var citySearchQuery by remember { mutableStateOf("") }
    var showBuiltInList by remember { mutableStateOf(true) }

    var editTarget by remember { mutableStateOf<SchoolEditTarget?>(null) }
    var deleteTarget by remember { mutableStateOf<SchoolDeleteTarget?>(null) }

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

    val builtInSchoolsForCity = remember(effectiveCity, hiddenBuiltIn) {
        if (effectiveCity.isBlank()) emptyList()
        else SchoolDirectory.getBuiltInSchoolsForCity(effectiveCity, hiddenMap = hiddenBuiltIn)
    }
    val customSchoolsForCity = remember(effectiveCity, customSchools) {
        if (effectiveCity.isBlank()) emptyList()
        else customSchools.entries
            .filter { (k, _) ->
                SchoolDirectory.normalizeForComparison(k) == SchoolDirectory.normalizeForComparison(effectiveCity)
            }
            .flatMap { it.value }
            .distinct()
    }

    val filteredCustomSchools = remember(customSchoolsForCity, browseSearchQuery) {
        val q = browseSearchQuery.trim().lowercase(Locale.FRENCH)
        if (q.isBlank()) customSchoolsForCity
        else customSchoolsForCity.filter { it.lowercase(Locale.FRENCH).contains(q) }
    }
    val filteredBuiltInSchools = remember(builtInSchoolsForCity, browseSearchQuery) {
        val q = browseSearchQuery.trim().lowercase(Locale.FRENCH)
        if (q.isBlank()) builtInSchoolsForCity
        else builtInSchoolsForCity.filter { it.lowercase(Locale.FRENCH).contains(q) }
    }

    val filteredCities = remember(allCities, citySearchQuery, studentsByCity) {
        val q = citySearchQuery.trim().lowercase(Locale.FRENCH)
        allCities
            .filter { q.isBlank() || it.lowercase(Locale.FRENCH).contains(q) }
            .sortedWith(
                compareByDescending<String> { studentsByCity[AppAnalyticsManager.normalizeCityName(it)] ?: 0 }
                    .thenBy { it.lowercase(Locale.FRENCH) }
            )
    }

    val textPrimary = if (isDark) DarkTextPrimary else LightTextPrimary
    val textSecondary = if (isDark) DarkTextSecondary else LightTextSecondary

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding()
            .testTag("admin_schools_section")
    ) {
        // Header Card
        item {
            LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                color = textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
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
                                text = "Sync",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = ElectricBlueGlow
                            )
                        }
                    }

                    Text(
                        text = "Consultez toutes les villes avec leur nombre d'élèves, puis ajoutez, modifiez ou masquez des établissements.",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = textSecondary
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

                    // 2-Mode Switcher
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val tabs = listOf(
                            0 to "Établissements",
                            1 to "Villes (${allCities.size})"
                        )
                        tabs.forEach { (idx, label) ->
                            val selected = viewMode == idx
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) SlateBluePrimary else if (isDark) Color(0x331E293B) else Color(0xFFF1F5F9),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) SlateBluePrimary else if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { viewMode = idx }
                                    .testTag("tab_schools_mode_$idx")
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                    Text(
                                        text = label,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) Color.White else textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (viewMode == 1) {
            // --- VILLES OVERVIEW ---
            item {
                OutlinedTextField(
                    value = citySearchQuery,
                    onValueChange = { citySearchQuery = it },
                    placeholder = { Text("Rechercher une ville...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = BibliobfTeal) },
                    trailingIcon = {
                        if (citySearchQuery.isNotBlank()) {
                            IconButton(
                                onClick = { citySearchQuery = "" },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Effacer")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_admin_cities_search")
                )
            }

            item {
                Button(
                    onClick = {
                        useCustomCity = true
                        showAddForm = true
                        viewMode = 0
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BibliobfTeal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_admin_add_new_city")
                ) {
                    Icon(Icons.Filled.AddLocationAlt, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Ajouter une nouvelle ville & école", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                }
            }

            items(filteredCities, key = { "city_overview_$it" }) { city ->
                val normCity = AppAnalyticsManager.normalizeCityName(city)
                val studentCount = studentsByCity[normCity] ?: 0
                val builtInCount = SchoolDirectory.getBuiltInSchoolsForCity(city, hiddenMap = hiddenBuiltIn).size
                val customCount = customSchools.entries
                    .filter { (k, _) -> SchoolDirectory.normalizeForComparison(k) == SchoolDirectory.normalizeForComparison(city) }
                    .sumOf { it.value.size }
                val totalSchools = builtInCount + customCount

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isDark) Color(0xFF1E293B) else Color.White,
                    border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            selectedCity = city
                            useCustomCity = false
                            viewMode = 0
                        }
                        .testTag("city_overview_card_$city")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(BibliobfTeal.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.LocationCity,
                                contentDescription = null,
                                tint = BibliobfTeal,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = city,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$totalSchools école(s)" +
                                    (if (customCount > 0) " • $customCount ajout(s) Cloud" else ""),
                                fontSize = 11.5.sp,
                                color = textSecondary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = ElectricBluePrimary.copy(alpha = if (studentCount > 0) 0.16f else 0.08f)
                        ) {
                            Text(
                                text = "$studentCount élève(s)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (studentCount > 0) ElectricBlueGlow else textSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            Icons.Filled.ChevronRight,
                            contentDescription = "Gérer les écoles de $city",
                            tint = textSecondary
                        )
                    }
                }
            }
        } else {
            // --- ÉTABLISSEMENTS MANAGEMENT ---
            item {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showAddForm = !showAddForm }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.AddCircleOutline, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Ajouter un établissement",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    color = textPrimary
                                )
                            }
                            Icon(
                                imageVector = if (showAddForm) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Afficher ou masquer le formulaire",
                                tint = ElectricBlueGlow
                            )
                        }

                        AnimatedVisibility(visible = showAddForm) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                            text = "Aperçu : $previewDisplay (${effectiveCity.ifBlank { "Ville" }})",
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
                                                    showAddForm = false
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
                                        Icon(Icons.Filled.CloudUpload, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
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
                }
            }

            // City selector + search filter card
            item {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val cityStudents = studentsByCity[AppAnalyticsManager.normalizeCityName(effectiveCity)] ?: 0
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (effectiveCity.isBlank()) "Établissements"
                                    else "$effectiveCity (${customSchoolsForCity.size + builtInSchoolsForCity.size})",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$cityStudents élève(s) inscrit(s) dans cette ville",
                                    fontSize = 11.5.sp,
                                    color = textSecondary
                                )
                            }
                            TextButton(
                                onClick = { viewMode = 1 },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Changer ville", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ElectricBlueGlow)
                            }
                        }

                        OutlinedTextField(
                            value = browseSearchQuery,
                            onValueChange = { browseSearchQuery = it },
                            placeholder = { Text("Filtrer par nom ou sigle dans $effectiveCity...") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = ElectricBlueGlow) },
                            trailingIcon = {
                                if (browseSearchQuery.isNotBlank()) {
                                    IconButton(
                                        onClick = { browseSearchQuery = "" },
                                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    ) {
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
                        text = "Ajouts / modifications Cloud (${filteredCustomSchools.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) Color(0xFF6EE7B7) else Color(0xFF047857),
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                items(filteredCustomSchools, key = { "custom_${effectiveCity}_$it" }) { school ->
                    val count = studentsBySchoolNorm[SchoolDirectory.normalizeForComparison(school)] ?: 0
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isDark) Color(0xFF1E293B) else Color.White,
                        border = BorderStroke(1.dp, BibliobfGreen.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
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
                                    color = textPrimary
                                )
                                Text(
                                    text = "Cloud • $count élève(s)",
                                    fontSize = 10.5.sp,
                                    color = if (isDark) Color(0xFF6EE7B7) else Color(0xFF047857),
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            IconButton(
                                onClick = {
                                    editTarget = SchoolEditTarget(
                                        city = effectiveCity,
                                        display = school,
                                        isBuiltIn = false
                                    )
                                },
                                modifier = Modifier
                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("btn_edit_school")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "Modifier l'établissement",
                                    tint = BibliobfPurple
                                )
                            }
                            IconButton(
                                onClick = {
                                    deleteTarget = SchoolDeleteTarget(
                                        city = effectiveCity,
                                        display = school,
                                        isBuiltIn = false
                                    )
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

            // Built-in directory toggle & list (now editable & hideable too!)
            if (filteredBuiltInSchools.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showBuiltInList = !showBuiltInList }
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Répertoire intégré (${filteredBuiltInSchools.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = textSecondary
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
                        val count = studentsBySchoolNorm[SchoolDirectory.normalizeForComparison(school)] ?: 0
                        val sigle = SchoolDirectory.extractSigle(school)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isDark) Color(0xFF0F172A).copy(alpha = 0.72f) else Color(0xFFF8FAFC),
                            border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Apartment,
                                    contentDescription = null,
                                    tint = SlateBluePrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = school,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = textPrimary
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (sigle.isNotBlank()) {
                                            Text(
                                                text = sigle,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = SlateBluePrimary
                                            )
                                        }
                                        if (count > 0) {
                                            Text(
                                                text = "• $count élève(s)",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = ElectricBlueGlow
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        editTarget = SchoolEditTarget(
                                            city = effectiveCity,
                                            display = school,
                                            isBuiltIn = true
                                        )
                                    },
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = "Modifier l'établissement",
                                        tint = BibliobfPurple,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        deleteTarget = SchoolDeleteTarget(
                                            city = effectiveCity,
                                            display = school,
                                            isBuiltIn = true
                                        )
                                    },
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Masquer l'établissement",
                                        tint = BibliobfRed.copy(alpha = 0.85f),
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

    // --- Edit School Dialog ---
    editTarget?.let { target ->
        val initialSigle = remember(target.display) { SchoolDirectory.extractSigle(target.display) }
        val initialBaseName = remember(target.display, initialSigle) {
            if (initialSigle.isNotBlank()) {
                target.display.replace(Regex("\\s*\\(${Regex.escape(initialSigle)}\\)\\s*$"), "").trim()
            } else target.display
        }
        var editedName by remember(target) { mutableStateOf(initialBaseName) }
        var editedSigle by remember(target) { mutableStateOf(initialSigle) }
        var editedCity by remember(target) { mutableStateOf(target.city) }
        var cityMenuExpanded by remember { mutableStateOf(false) }
        var useNewCityInDialog by remember { mutableStateOf(false) }
        var newCityInDialog by remember { mutableStateOf("") }
        var isUpdating by remember { mutableStateOf(false) }

        val targetCityEffective = if (useNewCityInDialog) newCityInDialog.trim() else editedCity

        AlertDialog(
            onDismissRequest = { if (!isUpdating) editTarget = null },
            title = {
                Text(
                    text = "Modifier l'établissement",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editedName,
                        onValueChange = { editedName = it },
                        label = { Text("Nom de l'établissement *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editedSigle,
                        onValueChange = { editedSigle = it },
                        label = { Text("Sigle (optionnel)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    ExposedDropdownMenuBox(
                        expanded = cityMenuExpanded,
                        onExpandedChange = { cityMenuExpanded = !cityMenuExpanded }
                    ) {
                        OutlinedTextField(
                            value = if (useNewCityInDialog) "Nouvelle ville..." else editedCity,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Ville *") },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = cityMenuExpanded)
                            },
                            singleLine = true,
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = cityMenuExpanded,
                            onDismissRequest = { cityMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("+ Nouvelle ville", color = ElectricBlueGlow, fontWeight = FontWeight.Bold) },
                                onClick = {
                                    useNewCityInDialog = true
                                    cityMenuExpanded = false
                                }
                            )
                            HorizontalDivider()
                            allCities.forEach { c ->
                                DropdownMenuItem(
                                    text = { Text(c) },
                                    onClick = {
                                        useNewCityInDialog = false
                                        editedCity = c
                                        cityMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    AnimatedVisibility(visible = useNewCityInDialog) {
                        OutlinedTextField(
                            value = newCityInDialog,
                            onValueChange = { newCityInDialog = it },
                            label = { Text("Nom de la nouvelle ville *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isUpdating) return@Button
                        isUpdating = true
                        coroutineScope.launch {
                            val res = if (target.isBuiltIn) {
                                RemoteSchoolsManager.replaceBuiltInEstablishmentAndSync(
                                    context = context,
                                    oldCity = target.city,
                                    oldDisplay = target.display,
                                    newCity = targetCityEffective,
                                    newName = editedName,
                                    newSigle = editedSigle
                                )
                            } else {
                                RemoteSchoolsManager.updateCustomEstablishmentAndSync(
                                    context = context,
                                    oldCity = target.city,
                                    oldDisplay = target.display,
                                    newCity = targetCityEffective,
                                    newName = editedName,
                                    newSigle = editedSigle
                                )
                            }
                            isUpdating = false
                            res.fold(
                                onSuccess = { updated ->
                                    selectedCity = SchoolDirectory.canonicalizeCityName(targetCityEffective)
                                    editTarget = null
                                    snackbarHostState.showSnackbar("Établissement mis à jour : $updated")
                                },
                                onFailure = { err ->
                                    snackbarHostState.showSnackbar(err.message ?: "Erreur lors de la modification.")
                                }
                            )
                        }
                    },
                    enabled = !isUpdating && editedName.isNotBlank() && targetCityEffective.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = SlateBluePrimary)
                ) {
                    Text(if (isUpdating) "Enregistrement..." else "Enregistrer", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { editTarget = null },
                    enabled = !isUpdating
                ) {
                    Text("Annuler")
                }
            }
        )
    }

    // --- Delete / Hide School Confirmation Dialog ---
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = {
                Text(
                    text = if (target.isBuiltIn) "Masquer l'établissement ?" else "Retirer l'établissement ?",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Text(
                    text = if (target.isBuiltIn) {
                        "« ${target.display} » sera masqué des suggestions pour ${target.city} sur tous les appareils."
                    } else {
                        "Voulez-vous supprimer « ${target.display} » de ${target.city} ?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            val res = if (target.isBuiltIn) {
                                RemoteSchoolsManager.hideBuiltInEstablishmentAndSync(
                                    context = context,
                                    city = target.city,
                                    establishmentDisplay = target.display
                                )
                            } else {
                                RemoteSchoolsManager.removeCustomEstablishmentAndSync(
                                    context = context,
                                    city = target.city,
                                    establishmentDisplay = target.display
                                )
                            }
                            deleteTarget = null
                            res.fold(
                                onSuccess = {
                                    snackbarHostState.showSnackbar(
                                        if (target.isBuiltIn) "Masqué : ${target.display}"
                                        else "Retiré : ${target.display}"
                                    )
                                },
                                onFailure = { err ->
                                    snackbarHostState.showSnackbar(err.message ?: "Erreur lors de l'opération.")
                                }
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BibliobfRed)
                ) {
                    Text(if (target.isBuiltIn) "Masquer" else "Supprimer", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Annuler")
                }
            }
        )
    }
}

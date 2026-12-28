package com.example.ui.screens.admin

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.AdminUserSummary
import com.example.data.model.UserEntity
import com.example.ui.components.StudentAvatar
import com.example.ui.theme.*
import com.example.util.AppAnalyticsManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class AdminPeopleFilter {
    data object AllUsers : AdminPeopleFilter()
    data object ActiveReaders : AdminPeopleFilter()
    data object StudyTime : AdminPeopleFilter()
    data object TotalReads : AdminPeopleFilter()
    data object TotalDownloads : AdminPeopleFilter()
    data class Opens(val todayOnly: Boolean = false) : AdminPeopleFilter()
    data class NewOpens(val todayOnly: Boolean = false) : AdminPeopleFilter()
    data class Consultations(val todayOnly: Boolean = false) : AdminPeopleFilter()
    data object Active7Days : AdminPeopleFilter()
    data object RetentionD1 : AdminPeopleFilter()
    data object RetentionD7 : AdminPeopleFilter()
    data class DayActivity(val dayKey: String, val shortLabel: String) : AdminPeopleFilter()
    data class City(val cityName: String) : AdminPeopleFilter()
}

private data class ResolvedPersonRow(
    val userId: String,
    val fullName: String,
    val gradeLevel: String,
    val city: String,
    val schoolName: String,
    val email: String,
    val photoUri: String?,
    val metricLabel: String,
    val subMetricLabel: String,
    val accent: Color,
    val sortValue: Long,
    val matchedUser: UserEntity?
)

@Composable
fun AdminPeopleBreakdownDialog(
    filter: AdminPeopleFilter,
    userSummaries: List<AdminUserSummary>,
    analyticsReport: AppAnalyticsManager.AdminAnalyticsReport,
    isDark: Boolean,
    onDismiss: () -> Unit,
    onNotifyUser: (UserEntity) -> Unit,
    onEditUser: (UserEntity) -> Unit,
    onManageCitySchools: ((String) -> Unit)? = null
) {
    var searchQuery by remember(filter) { mutableStateOf("") }
    val nowMs = remember { System.currentTimeMillis() }
    val todayKey = remember(nowMs) { AppAnalyticsManager.formatDayKey(nowMs) }
    val todayEpochDay = remember(todayKey) { AppAnalyticsManager.parseDayKeyToEpochDay(todayKey) ?: (nowMs / 86_400_000L) }

    val surfaceBg = if (isDark) Color(0xFF0F172A) else Color.White
    val cardBg = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC)
    val borderColor = if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)
    val textPrimary = if (isDark) DarkTextPrimary else LightTextPrimary
    val textSecondary = if (isDark) DarkTextSecondary else LightTextSecondary

    val (title, subtitle, accentColor, aggregateNote) = remember(filter, analyticsReport, userSummaries, todayKey) {
        when (filter) {
            is AdminPeopleFilter.AllUsers -> Quad(
                "Élèves inscrits",
                "${userSummaries.size} compte(s) enregistré(s)",
                ElectricBlueGlow,
                null
            )
            is AdminPeopleFilter.ActiveReaders -> Quad(
                "Lecteurs actifs",
                "Élèves ayant au moins une lecture, un téléchargement ou du temps d'étude",
                BibliobfGreen,
                null
            )
            is AdminPeopleFilter.StudyTime -> Quad(
                "Temps d'étude cumulé",
                "Classé par durée totale de lecture",
                BibliobfOrange,
                null
            )
            is AdminPeopleFilter.TotalReads -> Quad(
                "Lectures totales",
                "Élèves ayant consulté des documents",
                ElectricBluePrimary,
                null
            )
            is AdminPeopleFilter.TotalDownloads -> Quad(
                "Téléchargements",
                "Élèves ayant téléchargé des ressources",
                BibliobfTeal,
                null
            )
            is AdminPeopleFilter.Opens -> Quad(
                if (filter.todayOnly) "Ouvertures aujourd'hui" else "Ouvertures de l'application",
                "Comptes identifiés avec activité d'ouverture",
                ElectricBlueGlow,
                if (analyticsReport.totalOpens > 0L) {
                    "Total global : ${analyticsReport.totalOpens} ouverture(s) (${analyticsReport.opensToday} aujourd'hui). Les ouvertures anonymes ou antérieures à cette mise à jour restent comptabilisées dans le total."
                } else null
            )
            is AdminPeopleFilter.NewOpens -> Quad(
                if (filter.todayOnly) "Nouvelles ouvertures (auj.)" else "Nouvelles ouvertures",
                "Premières ouvertures et inscriptions récentes",
                BibliobfOrange,
                if (analyticsReport.totalNewOpens > 0L) {
                    "Total global : ${analyticsReport.totalNewOpens} première(s) ouverture(s) (${analyticsReport.newOpensToday} aujourd'hui). Les appareils sans compte restent dans le total agrégé."
                } else null
            )
            is AdminPeopleFilter.Consultations -> Quad(
                if (filter.todayOnly) "Consultations aujourd'hui" else "Consultations de documents",
                "Élèves ayant ouvert des fiches et PDF",
                BibliobfGreen,
                if (analyticsReport.totalConsultations > 0L) {
                    "Total global : ${analyticsReport.totalConsultations} consultation(s) (${analyticsReport.consultationsToday} aujourd'hui). Les consultations antérieures ou hors compte restent dans le total."
                } else null
            )
            is AdminPeopleFilter.Active7Days -> Quad(
                "Actifs (7 derniers jours)",
                "${analyticsReport.retention.active7dCount} / ${analyticsReport.retention.totalUsers} compte(s)",
                BibliobfPurple,
                null
            )
            is AdminPeopleFilter.RetentionD1 -> Quad(
                "Rétention J+1",
                "${analyticsReport.retention.retainedD1Count} retenu(s) sur ${analyticsReport.retention.eligibleD1Count} éligible(s)",
                ElectricBluePrimary,
                "Élèves revenus au moins 1 jour après leur inscription."
            )
            is AdminPeopleFilter.RetentionD7 -> Quad(
                "Rétention J+7",
                "${analyticsReport.retention.retainedD7Count} retenu(s) sur ${analyticsReport.retention.eligibleD7Count} éligible(s)",
                BibliobfPurple,
                "Élèves revenus au moins 7 jours après leur inscription."
            )
            is AdminPeopleFilter.DayActivity -> {
                val opens = analyticsReport.opens14Days.firstOrNull { it.dayKey == filter.dayKey }?.count ?: 0L
                val newOpens = analyticsReport.newOpens14Days.firstOrNull { it.dayKey == filter.dayKey }?.count ?: 0L
                val consults = analyticsReport.consultations14Days.firstOrNull { it.dayKey == filter.dayKey }?.count ?: 0L
                Quad(
                    "Activité du ${filter.shortLabel}",
                    "$opens ouv. • $newOpens nouv. • $consults consult.",
                    ElectricBlueGlow,
                    "Les événements anonymes ou antérieurs à la collecte nominative restent visibles dans les compteurs du jour."
                )
            }
            is AdminPeopleFilter.City -> {
                val cityStat = analyticsReport.cityLeaderboard.firstOrNull {
                    it.cityName.equals(filter.cityName, ignoreCase = true)
                }
                Quad(
                    "Ville : ${filter.cityName}",
                    "${cityStat?.studentsCount ?: 0} élève(s) • ${cityStat?.opensCount ?: 0L} ouv. • ${cityStat?.consultationsCount ?: 0L} consult.",
                    BibliobfTeal,
                    null
                )
            }
        }
    }

    val allRows = remember(filter, userSummaries, analyticsReport, todayKey, todayEpochDay, nowMs) {
        val summaryById = userSummaries.associateBy { it.user.id }
        val actById = analyticsReport.userActivityMap
        val combinedIds = (summaryById.keys + actById.keys).toList()

        fun buildRow(
            uid: String,
            metricLabel: String,
            subLabel: String,
            accent: Color,
            sortValue: Long
        ): ResolvedPersonRow {
            val s = summaryById[uid]
            val u = s?.user
            val a = actById[uid]
            val name = u?.fullName?.takeIf { it.isNotBlank() }
                ?: a?.displayName?.takeIf { it.isNotBlank() }
                ?: "Élève (${uid.take(6)})"
            val grade = u?.gradeLevel?.takeIf { it.isNotBlank() } ?: a?.gradeLevel.orEmpty()
            val cityRaw = u?.city?.takeIf { it.isNotBlank() } ?: a?.city.orEmpty()
            val city = if (cityRaw.isBlank()) "Non renseignée" else AppAnalyticsManager.normalizeCityName(cityRaw)
            val school = u?.schoolName?.takeIf { it.isNotBlank() } ?: a?.schoolName.orEmpty()
            return ResolvedPersonRow(
                userId = uid,
                fullName = name,
                gradeLevel = grade,
                city = city,
                schoolName = school,
                email = u?.email.orEmpty(),
                photoUri = u?.profilePhotoUri,
                metricLabel = metricLabel,
                subMetricLabel = subLabel,
                accent = accent,
                sortValue = sortValue,
                matchedUser = u
            )
        }

        val rows = when (filter) {
            is AdminPeopleFilter.AllUsers -> {
                userSummaries.map { s ->
                    val reg = formatShortDate(s.user.createdAt)
                    buildRow(
                        uid = s.user.id,
                        metricLabel = if (s.user.gradeLevel.isNotBlank()) s.user.gradeLevel else "Compte",
                        subLabel = if (reg.isNotBlank()) "Inscrit le $reg" else "Score : ${s.activityScore}",
                        accent = ElectricBlueGlow,
                        sortValue = s.user.createdAt
                    )
                }
            }
            is AdminPeopleFilter.ActiveReaders -> {
                userSummaries.filter {
                    it.readDocumentsCount > 0 || it.totalReadingTimeSeconds > 0 || it.downloadsCount > 0
                }.map { s ->
                    buildRow(
                        uid = s.user.id,
                        metricLabel = "${s.readDocumentsCount} lu(s)",
                        subLabel = formatDurationCompact(s.totalReadingTimeSeconds.toLong()) +
                            if (s.downloadsCount > 0) " • ${s.downloadsCount} téléch." else "",
                        accent = BibliobfGreen,
                        sortValue = (s.readDocumentsCount * 1000L) + s.totalReadingTimeSeconds.toLong()
                    )
                }
            }
            is AdminPeopleFilter.StudyTime -> {
                userSummaries.filter { it.totalReadingTimeSeconds > 0 }.map { s ->
                    buildRow(
                        uid = s.user.id,
                        metricLabel = formatDurationCompact(s.totalReadingTimeSeconds.toLong()),
                        subLabel = "${s.readDocumentsCount} doc(s) lu(s)",
                        accent = BibliobfOrange,
                        sortValue = s.totalReadingTimeSeconds.toLong()
                    )
                }
            }
            is AdminPeopleFilter.TotalReads -> {
                userSummaries.filter { it.readDocumentsCount > 0 }.map { s ->
                    buildRow(
                        uid = s.user.id,
                        metricLabel = "${s.readDocumentsCount} lecture(s)",
                        subLabel = formatDurationCompact(s.totalReadingTimeSeconds.toLong()),
                        accent = ElectricBluePrimary,
                        sortValue = s.readDocumentsCount.toLong()
                    )
                }
            }
            is AdminPeopleFilter.TotalDownloads -> {
                userSummaries.filter { it.downloadsCount > 0 }.map { s ->
                    buildRow(
                        uid = s.user.id,
                        metricLabel = "${s.downloadsCount} téléch.",
                        subLabel = "${s.readDocumentsCount} lecture(s)",
                        accent = BibliobfTeal,
                        sortValue = s.downloadsCount.toLong()
                    )
                }
            }
            is AdminPeopleFilter.Opens -> {
                combinedIds.mapNotNull { uid ->
                    val a = actById[uid]
                    val s = summaryById[uid]
                    val lastOpen = maxOf(a?.lastOpenAt ?: 0L, s?.lastActiveTimestamp ?: 0L)
                    val opens = a?.openCount ?: 0L
                    val matches = if (filter.todayOnly) {
                        a?.lastOpenDayKey == todayKey || (lastOpen > 0L && AppAnalyticsManager.formatDayKey(lastOpen) == todayKey)
                    } else {
                        opens > 0L || lastOpen > 0L
                    }
                    if (!matches) null
                    else buildRow(
                        uid = uid,
                        metricLabel = if (opens > 0L) "$opens ouv." else "Actif",
                        subLabel = formatLastSeen(lastOpen),
                        accent = ElectricBlueGlow,
                        sortValue = lastOpen
                    )
                }
            }
            is AdminPeopleFilter.NewOpens -> {
                combinedIds.mapNotNull { uid ->
                    val a = actById[uid]
                    val s = summaryById[uid]
                    val firstMs = when {
                        (a?.firstOpenAt ?: 0L) > 0L -> a!!.firstOpenAt
                        (s?.user?.createdAt ?: 0L) > 0L -> s!!.user.createdAt
                        else -> 0L
                    }
                    val firstDay = a?.newOpenDayKey?.takeIf { it.isNotBlank() }
                        ?: if (firstMs > 0L) AppAnalyticsManager.formatDayKey(firstMs) else ""
                    val matches = if (filter.todayOnly) {
                        firstDay == todayKey
                    } else {
                        firstMs > 0L || firstDay.isNotBlank()
                    }
                    if (!matches) null
                    else buildRow(
                        uid = uid,
                        metricLabel = if (firstDay.isNotBlank()) firstDay.takeLast(5).split("-").reversed().joinToString("/") else "Nouveau",
                        subLabel = if ((a?.openCount ?: 0L) > 0L) "${a?.openCount} ouv. cumulée(s)" else "1re arrivée",
                        accent = BibliobfOrange,
                        sortValue = firstMs
                    )
                }
            }
            is AdminPeopleFilter.Consultations -> {
                combinedIds.mapNotNull { uid ->
                    val a = actById[uid]
                    val s = summaryById[uid]
                    val consults = maxOf(a?.consultCount ?: 0L, s?.readDocumentsCount?.toLong() ?: 0L)
                    val lastConsult = maxOf(a?.lastConsultAt ?: 0L, if ((s?.readDocumentsCount ?: 0) > 0) s?.lastActiveTimestamp ?: 0L else 0L)
                    val matches = if (filter.todayOnly) {
                        a?.lastConsultDayKey == todayKey || (lastConsult > 0L && AppAnalyticsManager.formatDayKey(lastConsult) == todayKey)
                    } else {
                        consults > 0L || lastConsult > 0L
                    }
                    if (!matches) null
                    else buildRow(
                        uid = uid,
                        metricLabel = "$consults consult.",
                        subLabel = if (lastConsult > 0L) formatLastSeen(lastConsult) else "Lectures cumulées",
                        accent = BibliobfGreen,
                        sortValue = if (lastConsult > 0L) lastConsult else consults
                    )
                }
            }
            is AdminPeopleFilter.Active7Days -> {
                userSummaries.filter { s ->
                    val a = actById[s.user.id]
                    val lastMs = maxOf(s.lastActiveTimestamp, a?.lastOpenAt ?: 0L, a?.lastConsultAt ?: 0L)
                    val lastEpoch = listOfNotNull(
                        if (lastMs > 0L) AppAnalyticsManager.parseDayKeyToEpochDay(AppAnalyticsManager.formatDayKey(lastMs)) else null,
                        a?.lastOpenDayKey?.takeIf { it.isNotBlank() }?.let(AppAnalyticsManager::parseDayKeyToEpochDay),
                        a?.lastConsultDayKey?.takeIf { it.isNotBlank() }?.let(AppAnalyticsManager::parseDayKeyToEpochDay)
                    ).maxOrNull()
                    (lastEpoch != null && (todayEpochDay - lastEpoch) in 0L..6L) ||
                        (lastMs > 0L && (nowMs - lastMs) in 0L..(7L * 86_400_000L))
                }.map { s ->
                    val a = actById[s.user.id]
                    val lastMs = maxOf(s.lastActiveTimestamp, a?.lastOpenAt ?: 0L, a?.lastConsultAt ?: 0L)
                    buildRow(
                        uid = s.user.id,
                        metricLabel = formatLastSeenShort(lastMs),
                        subLabel = "${s.readDocumentsCount} lu(s) • ${formatDurationCompact(s.totalReadingTimeSeconds.toLong())}",
                        accent = BibliobfPurple,
                        sortValue = lastMs
                    )
                }
            }
            is AdminPeopleFilter.RetentionD1, is AdminPeopleFilter.RetentionD7 -> {
                val thresholdDays = if (filter is AdminPeopleFilter.RetentionD1) 1L else 7L
                userSummaries.filter { s ->
                    val a = actById[s.user.id]
                    val createdMs = if (s.user.createdAt > 0L) s.user.createdAt else nowMs
                    val regDay = AppAnalyticsManager.parseDayKeyToEpochDay(AppAnalyticsManager.formatDayKey(createdMs))
                        ?: (createdMs / 86_400_000L)
                    val ageDays = (todayEpochDay - regDay).coerceAtLeast(0L)
                    if (ageDays < thresholdDays) return@filter false

                    val activeDays = mutableSetOf<Long>()
                    val lastMs = maxOf(s.lastActiveTimestamp, a?.lastOpenAt ?: 0L, a?.lastConsultAt ?: 0L)
                    if (lastMs > 0L) {
                        AppAnalyticsManager.parseDayKeyToEpochDay(AppAnalyticsManager.formatDayKey(lastMs))?.let(activeDays::add)
                    }
                    a?.lastOpenDayKey?.takeIf { it.isNotBlank() }?.let {
                        AppAnalyticsManager.parseDayKeyToEpochDay(it)?.let(activeDays::add)
                    }
                    a?.lastConsultDayKey?.takeIf { it.isNotBlank() }?.let {
                        AppAnalyticsManager.parseDayKeyToEpochDay(it)?.let(activeDays::add)
                    }
                    activeDays.any { (it - regDay) >= thresholdDays }
                }.map { s ->
                    val a = actById[s.user.id]
                    val lastMs = maxOf(s.lastActiveTimestamp, a?.lastOpenAt ?: 0L, a?.lastConsultAt ?: 0L)
                    buildRow(
                        uid = s.user.id,
                        metricLabel = "Retenu J+${thresholdDays}",
                        subLabel = "Inscrit ${formatShortDate(s.user.createdAt)} • ${formatLastSeenShort(lastMs)}",
                        accent = if (thresholdDays == 1L) ElectricBluePrimary else BibliobfPurple,
                        sortValue = lastMs
                    )
                }
            }
            is AdminPeopleFilter.DayActivity -> {
                combinedIds.mapNotNull { uid ->
                    val a = actById[uid]
                    val s = summaryById[uid]
                    val opened = a?.lastOpenDayKey == filter.dayKey ||
                        ((a?.lastOpenAt ?: 0L) > 0L && AppAnalyticsManager.formatDayKey(a!!.lastOpenAt) == filter.dayKey)
                    val isNew = a?.newOpenDayKey == filter.dayKey ||
                        ((s?.user?.createdAt ?: 0L) > 0L && AppAnalyticsManager.formatDayKey(s!!.user.createdAt) == filter.dayKey)
                    val consulted = a?.lastConsultDayKey == filter.dayKey ||
                        ((a?.lastConsultAt ?: 0L) > 0L && AppAnalyticsManager.formatDayKey(a!!.lastConsultAt) == filter.dayKey)
                    val activeLegacy = (s?.lastActiveTimestamp ?: 0L) > 0L &&
                        AppAnalyticsManager.formatDayKey(s!!.lastActiveTimestamp) == filter.dayKey

                    if (!opened && !isNew && !consulted && !activeLegacy) null
                    else {
                        val tags = buildList {
                            if (isNew) add("Nouveau")
                            if (opened || activeLegacy) add("Ouverture")
                            if (consulted) add("Consultation")
                        }
                        val lastMs = maxOf(a?.lastOpenAt ?: 0L, a?.lastConsultAt ?: 0L, s?.lastActiveTimestamp ?: 0L)
                        buildRow(
                            uid = uid,
                            metricLabel = tags.firstOrNull() ?: "Actif",
                            subLabel = tags.joinToString(" • "),
                            accent = when {
                                consulted -> BibliobfGreen
                                isNew -> BibliobfOrange
                                else -> ElectricBlueGlow
                            },
                            sortValue = lastMs
                        )
                    }
                }
            }
            is AdminPeopleFilter.City -> {
                val targetNorm = AppAnalyticsManager.normalizeCityName(filter.cityName)
                combinedIds.mapNotNull { uid ->
                    val s = summaryById[uid]
                    val a = actById[uid]
                    val rawCity = s?.user?.city?.takeIf { it.isNotBlank() } ?: a?.city.orEmpty()
                    val normCity = if (rawCity.isBlank()) "Non renseignée" else AppAnalyticsManager.normalizeCityName(rawCity)
                    if (!normCity.equals(targetNorm, ignoreCase = true)) null
                    else {
                        val reads = maxOf(s?.readDocumentsCount?.toLong() ?: 0L, a?.consultCount ?: 0L)
                        val opens = a?.openCount ?: 0L
                        buildRow(
                            uid = uid,
                            metricLabel = if (reads > 0L) "$reads lu(s)" else if (opens > 0L) "$opens ouv." else "Inscrit",
                            subLabel = formatDurationCompact((s?.totalReadingTimeSeconds ?: 0).toLong()),
                            accent = BibliobfTeal,
                            sortValue = reads * 100L + opens * 10L + (s?.totalReadingTimeSeconds ?: 0).toLong()
                        )
                    }
                }
            }
        }

        rows.sortedByDescending { it.sortValue }
    }

    val displayedRows = remember(allRows, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.FRENCH)
        if (q.isBlank()) allRows
        else allRows.filter { r ->
            r.fullName.lowercase(Locale.FRENCH).contains(q) ||
                r.city.lowercase(Locale.FRENCH).contains(q) ||
                r.schoolName.lowercase(Locale.FRENCH).contains(q) ||
                r.gradeLevel.lowercase(Locale.FRENCH).contains(q) ||
                r.email.lowercase(Locale.FRENCH).contains(q)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
                .testTag("admin_people_breakdown_dialog"),
            shape = RoundedCornerShape(22.dp),
            color = surfaceBg,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(accentColor.copy(alpha = if (isDark) 0.14f else 0.08f))
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                            color = textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle,
                            fontSize = 11.5.sp,
                            color = textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("btn_close_people_modal")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Fermer", tint = textPrimary)
                    }
                }

                // Search bar + optional city shortcut
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Filtrer par nom, ville, école ou classe...", fontSize = 12.5.sp) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = accentColor) },
                        trailingIcon = {
                            if (searchQuery.isNotBlank()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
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
                            .testTag("input_people_modal_search")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${displayedRows.size} personne(s) identifiée(s)",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = textSecondary
                        )
                        if (filter is AdminPeopleFilter.City && onManageCitySchools != null && filter.cityName != "Non renseignée") {
                            TextButton(
                                onClick = {
                                    onDismiss()
                                    onManageCitySchools(filter.cityName)
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_manage_city_schools")
                            ) {
                                Icon(Icons.Filled.Apartment, contentDescription = null, tint = BibliobfTeal, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Gérer les écoles", color = BibliobfTeal, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }

                HorizontalDivider(color = borderColor, thickness = 0.8.dp)

                // List of matching people
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (displayedRows.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp, horizontal = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Filled.PersonSearch,
                                    contentDescription = null,
                                    tint = textSecondary.copy(alpha = 0.6f),
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    text = "Aucun compte nominatif trouvé pour ce critère",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = textPrimary
                                )
                                Text(
                                    text = "Les ouvertures et consultations effectuées après cette mise à jour s'afficheront ici automatiquement avec l'identité de l'élève.",
                                    fontSize = 11.5.sp,
                                    color = textSecondary
                                )
                            }
                        }
                    } else {
                        items(displayedRows, key = { "modal_person_${it.userId}" }) { row ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cardBg,
                                border = BorderStroke(0.8.dp, borderColor),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        StudentAvatar(
                                            photoUri = row.photoUri,
                                            fullName = row.fullName,
                                            size = 40.dp,
                                            borderWidth = 1.dp
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = row.fullName,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val metaParts = listOfNotNull(
                                                row.gradeLevel.takeIf { it.isNotBlank() },
                                                row.schoolName.takeIf { it.isNotBlank() },
                                                row.city.takeIf { it.isNotBlank() && it != "Non renseignée" }
                                            )
                                            Text(
                                                text = if (metaParts.isNotEmpty()) metaParts.joinToString(" • ") else "Profil incomplet",
                                                fontSize = 11.sp,
                                                color = textSecondary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (row.email.isNotBlank()) {
                                                Text(
                                                    text = row.email,
                                                    fontSize = 10.sp,
                                                    color = textSecondary.copy(alpha = 0.8f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column(horizontalAlignment = Alignment.End) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = row.accent.copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = row.metricLabel,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = row.accent,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                    maxLines = 1
                                                )
                                            }
                                            if (row.subMetricLabel.isNotBlank()) {
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = row.subMetricLabel,
                                                    fontSize = 9.5.sp,
                                                    color = textSecondary,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }

                                    if (row.matchedUser != null) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    onDismiss()
                                                    onNotifyUser(row.matchedUser)
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                            ) {
                                                Icon(Icons.Filled.Send, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Notifier", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = ElectricBlueGlow)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    onDismiss()
                                                    onEditUser(row.matchedUser)
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                            ) {
                                                Icon(Icons.Filled.Edit, contentDescription = null, tint = BibliobfPurple, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Modifier", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = BibliobfPurple)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!aggregateNote.isNullOrBlank()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = accentColor.copy(alpha = 0.08f),
                                border = BorderStroke(0.8.dp, accentColor.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        Icons.Filled.Info,
                                        contentDescription = null,
                                        tint = accentColor,
                                        modifier = Modifier.size(16.dp).padding(top = 1.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = aggregateNote,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                        color = textSecondary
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

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

private fun formatDurationCompact(seconds: Long): String {
    if (seconds <= 0L) return "0 min"
    val h = seconds / 3600L
    val m = (seconds % 3600L) / 60L
    return when {
        h > 0L && m > 0L -> "${h}h ${m}m"
        h > 0L -> "${h}h"
        else -> "${maxOf(1L, m)} min"
    }
}

private fun formatShortDate(millis: Long): String {
    if (millis <= 0L) return ""
    return runCatching {
        SimpleDateFormat("dd/MM/yyyy", Locale.FRENCH).format(Date(millis))
    }.getOrDefault("")
}

private fun formatLastSeen(millis: Long): String {
    if (millis <= 0L) return "Date inconnue"
    return "Vu ${formatLastSeenShort(millis)}"
}

private fun formatLastSeenShort(millis: Long): String {
    if (millis <= 0L) return "Inconnu"
    val diffMin = ((System.currentTimeMillis() - millis) / 60_000L).coerceAtLeast(0L)
    return when {
        diffMin < 2L -> "à l'instant"
        diffMin < 60L -> "il y a ${diffMin}m"
        diffMin < 24L * 60L -> "il y a ${diffMin / 60L}h"
        diffMin < 7L * 24L * 60L -> "il y a ${diffMin / (24L * 60L)}j"
        else -> formatShortDate(millis)
    }
}

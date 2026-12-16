package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AdminUserSummary
import com.example.data.model.UserEntity
import com.example.util.AppAnalyticsManager
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppAnalyticsManagerTest {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("bibliobf_app_analytics", Context.MODE_PRIVATE).edit().clear().commit()
        AppAnalyticsManager.clearInMemoryStateForTests()
    }

    @After
    fun teardown() {
        AppAnalyticsManager.clearInMemoryStateForTests()
        context.getSharedPreferences("bibliobf_app_analytics", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun normalizeCityName_standardizesBurkinabeCitiesCleanly() {
        assertEquals("Ouagadougou", AppAnalyticsManager.normalizeCityName("ouaga"))
        assertEquals("Ouagadougou", AppAnalyticsManager.normalizeCityName("  OUAGADOUGOU  "))
        assertEquals("Bobo-Dioulasso", AppAnalyticsManager.normalizeCityName("bobo dioulasso"))
        assertEquals("Bobo-Dioulasso", AppAnalyticsManager.normalizeCityName("Bobo"))
        assertEquals("Koudougou", AppAnalyticsManager.normalizeCityName("Koudougou "))
        assertEquals("Fada N'Gourma", AppAnalyticsManager.normalizeCityName("fada"))
        assertEquals("Non renseignée", AppAnalyticsManager.normalizeCityName("   "))
    }

    @Test
    fun recordAppOpenAndConsultation_tracksDeltasAndDeduplicatesCooldowns() {
        val baseTime = 1_765_000_000_000L // fixed timestamp
        AppAnalyticsManager.recordAppOpen(context, userId = "u1", city = "ouaga", nowMillis = baseTime)
        // Within 15-min cooldown -> should NOT increment again
        AppAnalyticsManager.recordAppOpen(context, userId = "u1", city = "ouaga", nowMillis = baseTime + 60_000L)
        // After 15-min cooldown -> SHOULD increment
        AppAnalyticsManager.recordAppOpen(context, userId = "u1", city = "bobo", nowMillis = baseTime + 20L * 60_000L)

        AppAnalyticsManager.recordDocumentConsultation(context, userId = "u1", city = "ouaga", docId = "doc_math", nowMillis = baseTime)
        // Duplicate same user+doc within 3 mins -> ignored
        AppAnalyticsManager.recordDocumentConsultation(context, userId = "u1", city = "ouaga", docId = "doc_math", nowMillis = baseTime + 30_000L)
        // Different doc -> counted
        AppAnalyticsManager.recordDocumentConsultation(context, userId = "u1", city = "ouaga", docId = "doc_svt", nowMillis = baseTime + 45_000L)

        val snap = AppAnalyticsManager.getCurrentSnapshot(context)
        assertEquals(2L, snap.totalOpens)
        assertEquals(2L, snap.totalConsultations)
        assertEquals(1L, snap.cityStats["Ouagadougou"]?.opens)
        assertEquals(2L, snap.cityStats["Ouagadougou"]?.consultations)
        assertEquals(1L, snap.cityStats["Bobo-Dioulasso"]?.opens)
    }

    @Test
    fun computeRetentionReport_calculatesD1D7AndWeeklyActiveAccurately() {
        val dayMs = 86_400_000L
        val nowMs = 1_765_500_000_000L // arbitrary fixed day
        val day0Key = AppAnalyticsManager.formatDayKey(nowMs - 10L * dayMs)
        val day1Key = AppAnalyticsManager.formatDayKey(nowMs - 9L * dayMs)
        val day8Key = AppAnalyticsManager.formatDayKey(nowMs - 2L * dayMs)

        // Student A: registered 10 days ago, active J+1 AND J+8 (within last 7 days)
        val studentA = AdminUserSummary(
            user = UserEntity(id = "uA", fullName = "Awa", city = "Ouagadougou", createdAt = nowMs - 10L * dayMs),
            totalReadingTimeSeconds = 1200,
            readDocumentsCount = 4,
            lastActiveTimestamp = nowMs - 2L * dayMs
        )
        // Student B: registered 10 days ago, active only on registration day (churned)
        val studentB = AdminUserSummary(
            user = UserEntity(id = "uB", fullName = "Issa", city = "Bobo-Dioulasso", createdAt = nowMs - 10L * dayMs),
            totalReadingTimeSeconds = 120,
            readDocumentsCount = 1,
            lastActiveTimestamp = nowMs - 10L * dayMs
        )
        // Student C: registered today (eligible for J0 & WAU, NOT eligible for J+1 or J+7)
        val studentC = AdminUserSummary(
            user = UserEntity(id = "uC", fullName = "Moussa", city = "Koudougou", createdAt = nowMs),
            totalReadingTimeSeconds = 300,
            readDocumentsCount = 1,
            lastActiveTimestamp = nowMs
        )

        val dailyByUser = mapOf(
            "uA" to mapOf(day0Key to 10, day1Key to 15, day8Key to 20),
            "uB" to mapOf(day0Key to 5),
            "uC" to mapOf(AppAnalyticsManager.formatDayKey(nowMs) to 5)
        )

        val snapshot = AppAnalyticsManager.AnalyticsSnapshot(
            totalOpens = 15L,
            totalConsultations = 9L,
            dailyOpens = mapOf(AppAnalyticsManager.formatDayKey(nowMs) to 4L),
            dailyConsultations = mapOf(AppAnalyticsManager.formatDayKey(nowMs) to 3L),
            cityStats = mapOf(
                "Ouagadougou" to AppAnalyticsManager.CityCounter(opens = 10L, consultations = 6L),
                "Bobo-Dioulasso" to AppAnalyticsManager.CityCounter(opens = 3L, consultations = 2L)
            )
        )

        val report = AppAnalyticsManager.buildAdminAnalyticsReport(
            snapshot = snapshot,
            userSummaries = listOf(studentA, studentB, studentC),
            nowMillis = nowMs,
            dailyActivityByUser = dailyByUser
        )

        // Eligible for J+1 and J+7 = uA and uB (2 students); retained = uA (1 student) -> 50%
        assertEquals(2, report.retention.eligibleD1Count)
        assertEquals(1, report.retention.retainedD1Count)
        assertEquals(50, report.retention.day1Percent.roundToInt())
        assertEquals(2, report.retention.eligibleD7Count)
        assertEquals(1, report.retention.retainedD7Count)
        assertEquals(50, report.retention.day7Percent.roundToInt())

        // Active in last 7 days = uA and uC (2 of 3)
        assertEquals(2, report.retention.active7dCount)
        assertEquals(3, report.retention.totalUsers)
        assertEquals(67, report.retention.weeklyActivePercent.roundToInt())

        // 14-day series has 14 points and city leaderboard puts Ouagadougou #1
        assertEquals(14, report.opens14Days.size)
        assertEquals(14, report.consultations14Days.size)
        assertEquals("Ouagadougou", report.cityLeaderboard.first().cityName)
        assertEquals(10L, report.cityLeaderboard.first().opensCount)
    }

    @Test
    fun newOpens_searchQueries_andDocReads_trackAndMergeCorrectly() {
        val baseTime = 1_765_000_000_000L
        val todayKey = AppAnalyticsManager.formatDayKey(baseTime)

        // First open marks both totalOpens=1 and totalNewOpens=1
        AppAnalyticsManager.recordAppOpen(context, userId = null, city = "Kaya", nowMillis = baseTime)
        // Second open after cooldown increments totalOpens=2, but totalNewOpens stays 1
        AppAnalyticsManager.recordAppOpen(context, userId = "u1", city = "Kaya", nowMillis = baseTime + 20L * 60_000L)

        // Document consultation increments docReads[docId]
        AppAnalyticsManager.recordDocumentConsultation(context, userId = "u1", city = "Kaya", docId = "doc_elec_1", nowMillis = baseTime)

        // Search queries: ignore short <3, deduplicate repeats within 10min, track 0-result count
        AppAnalyticsManager.recordSearchQuery(context, rawQuery = "ab", resultsCount = 0, nowMillis = baseTime)
        AppAnalyticsManager.recordSearchQuery(context, rawQuery = "Électrotechnique BEP", resultsCount = 0, nowMillis = baseTime)
        AppAnalyticsManager.recordSearchQuery(context, rawQuery = "electrotechnique bep", resultsCount = 0, nowMillis = baseTime + 60_000L)
        AppAnalyticsManager.recordSearchQuery(context, rawQuery = "Physique Terminale", resultsCount = 5, nowMillis = baseTime + 60_000L)

        val snap = AppAnalyticsManager.getCurrentSnapshot(context)
        assertEquals(2L, snap.totalOpens)
        assertEquals(1L, snap.totalNewOpens)
        assertEquals(1L, snap.dailyNewOpens[todayKey])
        assertEquals(1L, snap.docReads["doc_elec_1"])
        assertEquals(2, snap.searchQueries.size)
        val elecStat = snap.searchQueries["electrotechnique bep"]
        assertNotNull(elecStat)
        assertEquals(1L, elecStat!!.count)
        assertEquals(1L, elecStat.zeroResultCount)

        val report = AppAnalyticsManager.buildAdminAnalyticsReport(
            snapshot = snap,
            userSummaries = emptyList(),
            nowMillis = baseTime
        )
        assertEquals(1L, report.totalNewOpens)
        assertEquals(1L, report.newOpensToday)
        assertEquals(14, report.newOpens14Days.size)
        assertEquals(2, report.topSearchQueries.size)
        assertEquals(1L, report.docReadsOverlay["doc_elec_1"])
    }
}

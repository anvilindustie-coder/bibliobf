package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.firebase.FirebaseService
import com.example.data.local.BibliobfDatabase
import com.example.data.model.UserEntity
import com.example.data.repository.AuthRepository
import com.example.util.UserStatsCloudPersistence
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuthRestAndSignInTest {

    private lateinit var context: Context
    private lateinit var db: BibliobfDatabase
    private lateinit var firebaseService: FirebaseService
    private lateinit var authRepository: AuthRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, BibliobfDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        firebaseService = FirebaseService(context)
        authRepository = AuthRepository(
            userDao = db.userDao(),
            context = context,
            firebaseService = firebaseService
        )
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun parseRestUserDocument_handlesLightweightProjectedLoginPayload() {
        val docJson = JSONObject(
            """
            {
              "name": "projects/biblio-bf-79bf5/databases/db/documents/bibliobf_users/user_123",
              "fields": {
                "id": {"stringValue": "user_123"},
                "email": {"stringValue": "abdoul_sana_123@bibliobf.bf"},
                "fullName": {"stringValue": "Abdoul SANA"},
                "fullNameLower": {"stringValue": "abdoul sana"},
                "password": {"stringValue": "03ac674216f3e15c761ee1a5e255f067953623c8b388b4459e13f978d7c846f4"},
                "gradeLevel": {"stringValue": "BEP 1"},
                "schoolName": {"stringValue": "Lycée Professionnel Régional de Kaya"},
                "city": {"stringValue": "Kaya"},
                "seriesOrOption": {"stringValue": "Enseignement Professionnel (BEP)"},
                "role": {"stringValue": "USER"},
                "isVerified": {"booleanValue": true},
                "isProfileCompleted": {"booleanValue": true},
                "readingGoalPagesPerWeek": {"integerValue": "35"},
                "createdAt": {"integerValue": "1793916699374"}
              }
            }
            """.trimIndent()
        )

        val user = firebaseService.parseRestUserDocument(docJson, restoreProgressToLocal = false)
        assertNotNull(user)
        assertEquals("user_123", user!!.id)
        assertEquals("Abdoul SANA", user.fullName)
        assertEquals("BEP 1", user.gradeLevel)
        assertEquals("Kaya", user.city)
        assertEquals(35, user.readingGoalPagesPerWeek)
        assertTrue(user.isVerified)
        assertTrue(user.isProfileCompleted)
    }

    @Test
    fun parseRestUserDocument_restoresFullStatsFavoritesAndDailyActivityWhenHydrating() {
        val uid = "user_hydrate_456"
        val docJson = JSONObject(
            """
            {
              "name": "projects/biblio-bf-79bf5/databases/db/documents/bibliobf_users/$uid",
              "fields": {
                "id": {"stringValue": "$uid"},
                "fullName": {"stringValue": "Awa Ouedraogo"},
                "password": {"stringValue": "hash_abc"},
                "gradeLevel": {"stringValue": "3e"},
                "role": {"stringValue": "USER"},
                "totalXp": {"integerValue": "240"},
                "currentLevel": {"integerValue": "3"},
                "corisBalance": {"integerValue": "45"},
                "favoriteDocIds": {
                  "arrayValue": {
                    "values": [
                      {"stringValue": "doc_math_1"},
                      {"stringValue": "doc_pc_2"}
                    ]
                  }
                },
                "dailyActivityMap": {
                  "mapValue": {
                    "fields": {
                      "2026-11-24": {"integerValue": "22"}
                    }
                  }
                }
              }
            }
            """.trimIndent()
        )

        val user = firebaseService.parseRestUserDocument(docJson, restoreProgressToLocal = true)
        assertNotNull(user)
        val snap = UserStatsCloudPersistence.getSnapshot(context, uid)
        assertEquals(240, snap.totalXp)
        assertEquals(3, snap.currentLevel)
        assertEquals(45, snap.corisBalance)
        assertEquals(listOf("doc_math_1", "doc_pc_2"), UserStatsCloudPersistence.getFavoriteDocIds(context, uid))
        assertEquals(22, UserStatsCloudPersistence.getDailyActivityMap(context, uid)["2026-11-24"])
    }

    @Test
    fun signInSimple_authenticatesLocalUserImmediatelyWithoutBlocking() = runBlocking {
        val localUser = UserEntity(
            id = "local_abdoul_1",
            email = "abdoul@bibliobf.bf",
            fullName = "Abdoul SANA",
            password = java.security.MessageDigest.getInstance("SHA-256")
                .digest("12345".toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) },
            gradeLevel = "BEP 1",
            schoolName = "LPRK",
            city = "Kaya",
            seriesOrOption = "BEP",
            isProfileCompleted = true
        )
        db.userDao().insertUser(localUser)

        val res = authRepository.signInSimple("Abdoul SANA", "12345")
        assertTrue(res.isSuccess)
        assertEquals("local_abdoul_1", res.getOrNull()?.id)
        assertEquals("local_abdoul_1", authRepository.currentUserId.value)
    }

    @Test
    fun signUpSimple_doesNotSaveLocallyWhenOffline() = runBlocking {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val shadowCm = org.robolectric.Shadows.shadowOf(cm)
        @Suppress("DEPRECATION")
        shadowCm.setActiveNetworkInfo(null)

        val countBefore = db.userDao().getAllUsersDirect().size
        val res = authRepository.signUpSimple(
            fullName = "Mariam Kaboré",
            gradeLevel = "3e",
            schoolName = "Lycée Privé Naaba Koanga de Kaya",
            password = "secret123",
            city = "Kaya"
        )
        assertTrue(res.isFailure)
        val msg = res.exceptionOrNull()?.message.orEmpty()
        assertFalse(msg.contains("VPN", ignoreCase = true))
        assertFalse(msg.contains("serveur", ignoreCase = true))
        assertEquals(countBefore, db.userDao().getAllUsersDirect().size)
    }

    @Test
    fun appUpdateChecker_neverPromptsUpToDateUsersAndRespectsCooldown() {
        val now = 1_700_000_000_000L
        assertFalse(
            com.example.util.AppUpdateChecker.evaluateShouldPrompt(
                remoteCode = 4,
                currentCode = 4,
                dismissedVersionCode = 0,
                dismissedAtMillis = 0L,
                nowMillis = now
            )
        )
        assertFalse(
            com.example.util.AppUpdateChecker.evaluateShouldPrompt(
                remoteCode = 3,
                currentCode = 4,
                dismissedVersionCode = 0,
                dismissedAtMillis = 0L,
                nowMillis = now
            )
        )
        assertTrue(
            com.example.util.AppUpdateChecker.evaluateShouldPrompt(
                remoteCode = 5,
                currentCode = 4,
                dismissedVersionCode = 0,
                dismissedAtMillis = 0L,
                nowMillis = now
            )
        )
        assertFalse(
            com.example.util.AppUpdateChecker.evaluateShouldPrompt(
                remoteCode = 5,
                currentCode = 4,
                dismissedVersionCode = 5,
                dismissedAtMillis = now - 60_000L,
                nowMillis = now
            )
        )
        assertTrue(
            com.example.util.AppUpdateChecker.evaluateShouldPrompt(
                remoteCode = 6,
                currentCode = 4,
                dismissedVersionCode = 5,
                dismissedAtMillis = now - 60_000L,
                nowMillis = now
            )
        )
    }

    @Test
    fun normalizeAndMatchScoreFlexibleName_handlesAccentsSpacesOrderAndSubstrings() {
        assertEquals("abdoul sana", firebaseService.normalizeLookupText("  Abdoul   SANA "))
        assertEquals("awa ouedraogo", firebaseService.normalizeLookupText("Awa Ouédraogo"))

        // Exact normalized match -> score 3
        assertEquals(3, firebaseService.matchScoreFlexibleName("Awa Ouédraogo", "awa   ouedraogo", allowSubstring = false))
        // Reversed word order -> score 2
        assertEquals(2, firebaseService.matchScoreFlexibleName("Abdoul SANA", "SANA Abdoul", allowSubstring = false))
        // Partial / substring -> score 1 only when allowSubstring = true
        assertEquals(1, firebaseService.matchScoreFlexibleName("Abdoul SANA", "Abdoul", allowSubstring = true))
        assertEquals(0, firebaseService.matchScoreFlexibleName("Abdoul SANA", "Abdoul", allowSubstring = false))
    }

    @Test
    fun signInSimple_supportsAccentsAndReversedNamesOffline() = runBlocking {
        val hash = java.security.MessageDigest.getInstance("SHA-256")
            .digest("12345".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        val localUser = UserEntity(
            id = "local_awa_1",
            email = "awa@bibliobf.bf",
            fullName = "Awa Ouédraogo",
            password = hash,
            gradeLevel = "3e",
            schoolName = "Lycée Zinda",
            city = "Ouagadougou",
            seriesOrOption = "Enseignement Général",
            isProfileCompleted = true
        )
        db.userDao().insertUser(localUser)

        // Login with reversed order and no accent
        val resReordered = authRepository.signInSimple("ouedraogo   awa", "12345")
        assertTrue(resReordered.isSuccess)
        assertEquals("local_awa_1", resReordered.getOrNull()?.id)

        // Login with partial first name (fuzzy match)
        val resPartial = authRepository.signInSimple("Awa", "12345")
        assertTrue(resPartial.isSuccess)
        assertEquals("local_awa_1", resPartial.getOrNull()?.id)
    }

    @Test
    fun appUpdateChecker_repromptsWhenAdminRepublishesSameVersion() {
        val now = 1_700_000_000_000L
        // Dismissed at t0 for version 6 published at t0 - 10_000
        assertFalse(
            com.example.util.AppUpdateChecker.evaluateShouldPrompt(
                remoteCode = 6,
                currentCode = 5,
                dismissedVersionCode = 6,
                dismissedAtMillis = now - 5_000L,
                nowMillis = now,
                remoteUpdatedAtMillis = now - 10_000L,
                dismissedUpdatedAtMillis = now - 10_000L
            )
        )
        // Admin republishes same version 6 with newer updatedAt -> must re-prompt immediately
        assertTrue(
            com.example.util.AppUpdateChecker.evaluateShouldPrompt(
                remoteCode = 6,
                currentCode = 5,
                dismissedVersionCode = 6,
                dismissedAtMillis = now - 5_000L,
                nowMillis = now,
                remoteUpdatedAtMillis = now - 1_000L,
                dismissedUpdatedAtMillis = now - 10_000L
            )
        )
    }

    @Test
    fun adminPopupManager_categoryParsingQueueAndDismissalPersistence() {
        val uid = "student_popup_test_${System.currentTimeMillis()}"
        com.example.util.AdminPopupManager.clearSessionQueueForTest()

        val catUrgent = com.example.util.AdminPopupManager.buildPopupCategory("URGENT")
        assertTrue(com.example.util.AdminPopupManager.isAdminPopupCategory(catUrgent))
        assertEquals("URGENT", com.example.util.AdminPopupManager.extractStyle(catUrgent))
        assertFalse(com.example.util.AdminPopupManager.isAdminPopupCategory("SYSTEM"))

        val p1 = com.example.util.AdminBroadcastPopup(
            id = "popup_1",
            title = "Examen blanc",
            message = "Sujets disponibles",
            style = "EXAM_ALERT"
        )
        val p2 = com.example.util.AdminBroadcastPopup(
            id = "popup_2",
            title = "Maintenance",
            message = "Courte coupure ce soir",
            style = "INFO"
        )

        com.example.util.AdminPopupManager.enqueueIfNotDismissed(context, p1, uid)
        com.example.util.AdminPopupManager.enqueueIfNotDismissed(context, p2, uid)
        assertEquals("popup_1", com.example.util.AdminPopupManager.currentPopup.value?.id)

        // Dismiss first -> second becomes active
        com.example.util.AdminPopupManager.markDismissed(context, "popup_1", uid)
        assertEquals("popup_2", com.example.util.AdminPopupManager.currentPopup.value?.id)
        assertTrue(com.example.util.AdminPopupManager.hasPopupBeenDismissed(context, "popup_1", uid))

        // Re-enqueueing popup_1 must be ignored
        com.example.util.AdminPopupManager.enqueueIfNotDismissed(context, p1, uid)
        assertEquals("popup_2", com.example.util.AdminPopupManager.currentPopup.value?.id)

        com.example.util.AdminPopupManager.markDismissed(context, "popup_2", uid)
        assertNull(com.example.util.AdminPopupManager.currentPopup.value)
        com.example.util.AdminPopupManager.clearSessionQueueForTest()
    }
}


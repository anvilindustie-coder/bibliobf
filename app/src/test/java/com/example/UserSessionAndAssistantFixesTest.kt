package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AiEducationalTutor
import com.example.data.ai.ChatMessage
import com.example.data.local.BibliobfDatabase
import com.example.data.model.UserEntity
import com.example.data.repository.BibliobfRepository
import com.example.ui.screens.assistant.calculateContextualSuggestions
import com.example.util.CloudUserStatsSnapshot
import com.example.util.EducationalImageHelper
import com.example.util.SecretQuestionPromptManager
import com.example.util.UiOverlayCoordinator
import com.example.util.UserStatsCloudPersistence
import com.example.util.WelcomeBackManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UserSessionAndAssistantFixesTest {

    private lateinit var context: Context
    private lateinit var db: BibliobfDatabase
    private lateinit var repository: BibliobfRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, BibliobfDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = BibliobfRepository(
            documentDao = db.documentDao(),
            readingDao = db.readingDao(),
            interactionDao = db.interactionDao(),
            badgeDao = db.badgeDao(),
            notificationDao = db.notificationDao(),
            userDao = db.userDao(),
            chatMessageDao = db.chatMessageDao(),
            subjectDao = db.subjectDao(),
            documentRequestDao = db.documentRequestDao(),
            documentCommentDao = db.documentCommentDao(),
            educationalVideoDao = db.educationalVideoDao(),
            quizDao = db.quizDao(),
            flashcardDao = db.flashcardDao(),
            studyStatsDao = db.studyStatsDao(),
            astuceDao = db.astuceDao(),
            context = context,
            dailyActivityDao = db.dailyActivityDao()
        )
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun secretQuestionPrompt_showsOnlyOnSecondAppLaunch_thenStops() {
        val user = UserEntity(
            id = "u_second_launch",
            email = "bep@bibliobf.local",
            fullName = "Ogf Sawadogo",
            gradeLevel = "BEP 1",
            secretQuestion = "",
            secretAnswerHash = ""
        )

        // Launch 1: registration completes -> prompt MUST NOT show during 1st session
        SecretQuestionPromptManager.simulateNewAppLaunchForTest("boot_1")
        SecretQuestionPromptManager.markRegisteredInCurrentLaunch(context, user.id)
        assertFalse(SecretQuestionPromptManager.evaluateAndShouldShowOnLaunch(context, user))

        // Launch 2: user closes & reopens app -> prompt MUST appear
        SecretQuestionPromptManager.simulateNewAppLaunchForTest("boot_2")
        assertTrue(SecretQuestionPromptManager.evaluateAndShouldShowOnLaunch(context, user))
        // Repeated evaluation in same Launch 2 still returns true until handled
        assertTrue(SecretQuestionPromptManager.evaluateAndShouldShowOnLaunch(context, user))

        // User chooses "Plus tard" (or saves) -> handled
        SecretQuestionPromptManager.markHandled(context, user.id, deferred = true)
        assertFalse(SecretQuestionPromptManager.evaluateAndShouldShowOnLaunch(context, user))

        // Launch 3: does not nag again
        SecretQuestionPromptManager.simulateNewAppLaunchForTest("boot_3")
        assertFalse(SecretQuestionPromptManager.evaluateAndShouldShowOnLaunch(context, user))
    }

    @Test
    fun userStatsCloudPersistence_roundTripsNotesAndSurvivesReconnect() = runBlocking {
        val userId = "u_xp_persist_1"
        val original = CloudUserStatsSnapshot(
            totalXp = 1450,
            currentLevel = 2,
            activeStreakDays = 5,
            readingTimeMinutes = 120,
            documentsReadCount = 5,
            documentsDownloadedCount = 4,
            documentsPublishedCount = 1,
            pagesReadCount = 42,
            quizzesCompleted = 3,
            flashcardsMastered = 12,
            sharesCount = 2,
            corisBalance = 35
        )
        val encoded = "pwd:abc|sq:Q|sa:A|" + UserStatsCloudPersistence.encodeNotesParts(original).joinToString("|")
        val parsed = UserStatsCloudPersistence.parseFromNotes(encoded)
        assertNotNull(parsed)
        assertEquals(1450, parsed!!.totalXp)
        assertEquals(2, parsed.currentLevel)
        assertEquals(5, parsed.activeStreakDays)
        assertEquals(3, parsed.quizzesCompleted)
        assertEquals(12, parsed.flashcardsMastered)
        assertEquals(35, parsed.corisBalance)

        // Save restored snapshot even with empty Room reading tables (simulating fresh reconnect)
        UserStatsCloudPersistence.mergeAndSaveSnapshot(context, userId, parsed)
        val stats = repository.getUserStats(userId).first()
        assertEquals(1450, stats.totalXp)
        assertEquals(2, stats.currentLevel)
        assertEquals("INTERMÉDIAIRE", stats.levelTitle)
        assertEquals(5, stats.activeStreakDays)
        assertEquals(35, stats.corisBalance)
    }

    @Test
    fun ensureInitialRealNotifications_doesNotSeedFakeHomeworkExpiryAlert() = runBlocking {
        val userId = "u_notif_clean"
        repository.ensureInitialRealNotifications(userId, "BEP 1")
        val notifs = db.notificationDao().getNotificationsForUser(userId).first()
        assertTrue(notifs.none { it.id.startsWith("notif_hw_expire_") || it.title.contains("devoirs expirent", ignoreCase = true) })
    }

    @Test
    fun contextualSuggestions_forBepNeverSuggestThalesOrBepc() {
        val welcomeOnly = listOf(ChatMessage(id = "welcome_msg", text = "Bonjour", isUser = false))
        for (seed in 0..5) {
            val bepSuggestions = calculateContextualSuggestions(
                messages = welcomeOnly,
                userGrade = "BEP 1",
                seed = seed,
                userSeries = "Électrotechnique"
            )
            val joined = bepSuggestions.joinToString(" ").lowercase()
            assertFalse("BEP pool seed=$seed leaked Thalès: $joined", joined.contains("thalès") || joined.contains("thales"))
            assertFalse("BEP pool seed=$seed leaked BEPC: $joined", joined.contains("bepc"))
        }

        val college3eSuggestions = calculateContextualSuggestions(
            messages = welcomeOnly,
            userGrade = "3e",
            seed = 0,
            userSeries = "Enseignement Général"
        )
        assertTrue(college3eSuggestions.any { it.contains("BEPC", ignoreCase = true) })
    }

    @Test
    fun imageHelper_normalizesMobileTyposAndResolvesPresidentCoteDivoire() = runBlocking {
        val raw = "mon5re mo8 limage du pres8dent de la. cote divoit"
        val normalized = EducationalImageHelper.normalizeSearchQuery(raw)
        assertEquals("president cote d'ivoire", normalized)

        val resolved = EducationalImageHelper.resolveVerifiedWikimediaImage(raw)
        assertNotNull(resolved)
        assertTrue(resolved!!.contains("Alassane_Ouattara"))
    }

    @Test
    fun imageHelper_validatesExtensionlessSearchCdnUrlsAndUnescapesHtml() {
        assertTrue(EducationalImageHelper.isSupportedRasterUrl("https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcR123"))
        assertTrue(EducationalImageHelper.isSupportedRasterUrl("https://tse1.mm.bing.net/th?id=OIP.xyz123"))
        assertTrue(EducationalImageHelper.isSupportedRasterUrl("https://images.unsplash.com/photo-1558494949?w=800"))
        assertFalse(EducationalImageHelper.isSupportedRasterUrl("https://www.gstatic.com/images/branding/googlelogo/2x/googlelogo.png"))

        val escaped = """https:\/\/example.com\/img.jpg?a\u003d1\u0026b\x3d2"""
        assertEquals("https://example.com/img.jpg?a=1&b=2", EducationalImageHelper.unescapeHtmlImageUrl(escaped))

        val relaxed = EducationalImageHelper.buildRelaxedSearchQueries("nouveau president actuel burkina faso")
        assertTrue(relaxed.isNotEmpty())
        assertTrue(relaxed.any { it == "president burkina faso" })
    }

    @Test
    fun aiTutor_detectsExplicitImageRequestsAndFrenchLanguageAccurately() {
        assertTrue(AiEducationalTutor.isExplicitImageRequest("mon5re mo8 limage du pres8dent de la. cote divoit"))
        assertTrue(AiEducationalTutor.isExplicitImageRequest("photo d'Alassane Ouattara"))
        assertTrue(AiEducationalTutor.isExplicitImageRequest("show me a picture of Thomas Sankara"))
        assertFalse(AiEducationalTutor.isExplicitImageRequest("[Photo] Résous cette photo d'exercice"))
        assertFalse(AiEducationalTutor.isExplicitImageRequest("Explique la photosynthèse en SVT"))

        // Even when device language defaults to "en", French queries resolve to "fr"
        assertEquals("fr", AiEducationalTutor.detectResponseLanguage("mon5re mo8 limage du pres8dent de la. cote divoit", "en"))
        assertEquals("en", AiEducationalTutor.detectResponseLanguage("What is the capital of Burkina Faso", "fr"))
    }

    @Test
    fun postAuthPopupsAndPassiveStudySession_doNotTriggerWelcomeOrFirstReadBadge() = runBlocking {
        val userId = "u_reconnect_quiet"
        // Simulate passive 30-second study session history row via repository
        repository.recordAppStudySession(userId, 30)
        assertEquals(0, db.readingDao().getReadDocumentsCount(userId).first())
        assertEquals(0, db.readingDao().getUserReadCountDirect(userId))
        assertNull(repository.newlyUnlockedBadgeFlow.value)

        // Auth session just happened -> welcome & promo popups must be suppressed
        WelcomeBackManager.markUserSessionStarted(context, userId)
        UiOverlayCoordinator.markAuthenticated(userId, isNewUser = true)
        assertTrue(UiOverlayCoordinator.isWithinPostAuthGrace(userId))
        assertTrue(UiOverlayCoordinator.shouldSuppressPromoForAuthSession(userId))
        val welcomeSummary = WelcomeBackManager.evaluateWelcomeBack(
            context,
            UserEntity(id = userId, email = "test@bibliobf.local", fullName = "Test User", gradeLevel = "BEP 1")
        )
        assertNull(welcomeSummary)

        // Silent sync must never emit celebration badge popup
        repository.syncAndRefreshBadges(userId, emitCelebration = false)
        assertNull(repository.newlyUnlockedBadgeFlow.value)
    }
}

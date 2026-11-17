package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.BibliobfDatabase
import com.example.data.model.DocumentEntity
import com.example.data.model.UserEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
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
class GapClosureFeaturesTest {

    private lateinit var context: Context
    private lateinit var db: BibliobfDatabase
    private lateinit var authRepository: AuthRepository
    private lateinit var repository: BibliobfRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, BibliobfDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        authRepository = AuthRepository(
            userDao = db.userDao(),
            context = context
        )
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
    fun secretAnswerNormalization_isCaseAccentAndWhitespaceInsensitive() {
        val h1 = authRepository.hashSecretAnswer("Ouagadougou")
        val h2 = authRepository.hashSecretAnswer("  óuàgadougou  ")
        val h3 = authRepository.hashSecretAnswer("OUAGADOUGOU")
        assertTrue(h1.isNotBlank())
        assertEquals(h1, h2)
        assertEquals(h1, h3)
    }

    @Test
    fun resetPasswordWithSecretAnswer_updatesPasswordAndRejectsWrongAnswer() = runBlocking {
        val userId = "u_test_reset_1"
        val user = UserEntity(
            id = userId,
            email = "test_student@bibliobf.local",
            fullName = "Moussa Traore",
            gradeLevel = "Bac Pro 1",
            schoolName = "Lycée Technique de Kaya",
            city = "Kaya",
            seriesOrOption = "Électrotechnique",
            password = "old_hash",
            secretQuestion = "Dans quelle ville es-tu né(e) ?",
            secretAnswerHash = authRepository.hashSecretAnswer("Kaya"),
            isProfileCompleted = true
        )
        db.userDao().insertUser(user)

        val lookup = authRepository.lookupSecretQuestionForReset("Moussa Traore")
        assertTrue(lookup.isSuccess)
        assertEquals("Dans quelle ville es-tu né(e) ?", lookup.getOrNull()?.secretQuestion)

        val wrongResult = authRepository.resetPasswordWithSecretAnswer(
            userId = userId,
            secretAnswer = "Bobo",
            newPassword = "newpass123"
        )
        assertTrue(wrongResult.isFailure)

        val rightResult = authRepository.resetPasswordWithSecretAnswer(
            userId = userId,
            secretAnswer = "  káyà ",
            newPassword = "newpass123"
        )
        assertTrue(rightResult.isSuccess)
        val updated = rightResult.getOrNull()!!
        assertNotEquals("old_hash", updated.password)
    }

    @Test
    fun reconcilePendingRequests_fulfillsMatchingDocumentAndCreatesStudentNotification() = runBlocking {
        val studentId = "student_req_1"
        val sent = repository.requestMissingDocument(
            queryTitle = "Annales Electrotechnique Bac Pro",
            studentId = studentId,
            studentName = "Aminata Ouedraogo",
            studentGrade = "Bac Pro 1"
        )
        assertTrue(sent)

        val doc = DocumentEntity(
            id = "doc_elec_1",
            title = "Annales Electrotechnique Bac Pro 2025",
            subject = "Électrotechnique",
            gradeLevel = "Bac Pro 1",
            category = "Annales",
            docType = "Sujet",
            description = "Sujet corrigé complet",
            pdfUrl = "https://example.com/elec.pdf",
            pageCount = 12,
            year = 2025,
            publicationDateMillis = System.currentTimeMillis()
        )
        repository.reconcilePendingRequestsWithDocuments(listOf(doc))

        val requests = repository.getStudentDocumentRequests(studentId).first()
        assertEquals(1, requests.size)
        assertEquals("FULFILLED", requests.first().status)
        assertEquals("doc_elec_1", requests.first().fulfilledDocId)

        val notifs = db.notificationDao().getNotificationsForUser(studentId).first()
        assertTrue(notifs.any { it.targetDocId == "doc_elec_1" })
    }

    @Test
    fun weeklyActivity_returnsSevenRealDaysAndRecordsQuizActivity() = runBlocking {
        val studentId = "student_stats_1"
        repository.recordQuizAttempt(
            userId = studentId,
            quizId = "quiz_test_1",
            score = 8,
            totalQuestions = 10,
            elapsedSeconds = 180
        )

        val days = repository.get7DaysReadingActivity(studentId).first()
        assertEquals(7, days.size)
        val today = days.last()
        assertTrue(today.isToday)
        assertTrue(today.minutesSpent >= 3)
        assertEquals(1, today.quizzesCompleted)
        assertFalse(days.any { it.dayKey.startsWith("2026-09-") })
    }
}

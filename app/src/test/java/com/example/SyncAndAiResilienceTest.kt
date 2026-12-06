package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AiEducationalTutor
import com.example.data.firebase.FirebaseService
import com.example.data.local.BibliobfDatabase
import com.example.data.model.DocumentEntity
import com.example.data.seed.DatabaseSeeder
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
class SyncAndAiResilienceTest {

    private lateinit var context: Context
    private lateinit var db: BibliobfDatabase
    private lateinit var firebaseService: FirebaseService
    private lateinit var aiTutor: AiEducationalTutor

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, BibliobfDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        firebaseService = FirebaseService(context)
        aiTutor = AiEducationalTutor()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun parseRestDocumentSnapshot_parsesActiveAndHiddenDocumentsCleanly() {
        val activeJson = JSONObject(
            """
            {
              "name": "projects/biblio-bf-79bf5/databases/db/documents/bibliobf_documents/doc_bep1_elec",
              "fields": {
                "id": {"stringValue": "doc_bep1_elec"},
                "title": {"stringValue": "Doc Mécanique & Électrotechnique BEP 1"},
                "description": {"stringValue": "Cours complet et exercices corrigés"},
                "subject": {"stringValue": "Électrotechnique"},
                "gradeLevel": {"stringValue": "BEP 1"},
                "docType": {"stringValue": "Cours"},
                "category": {"stringValue": "BEP"},
                "year": {"integerValue": "2025"},
                "updatedAt": {"integerValue": "1764800000000"},
                "isHidden": {"booleanValue": false}
              }
            }
            """.trimIndent()
        )
        val (doc, isHidden, updatedAt) = firebaseService.parseRestDocumentSnapshot(activeJson)
        assertFalse(isHidden)
        assertEquals(1764800000000L, updatedAt)
        assertNotNull(doc)
        assertEquals("doc_bep1_elec", doc!!.id)
        assertEquals("BEP 1", doc.gradeLevel)
        assertEquals("Électrotechnique", doc.subject)

        val hiddenJson = JSONObject(
            """
            {
              "name": "projects/biblio-bf-79bf5/databases/db/documents/bibliobf_documents/doc_removed",
              "fields": {
                "title": {"stringValue": "Document Supprimé"},
                "isHidden": {"booleanValue": true},
                "updatedAt": {"integerValue": "1764800100000"}
              }
            }
            """.trimIndent()
        )
        val (hiddenDoc, hiddenFlag, hiddenUpdatedAt) = firebaseService.parseRestDocumentSnapshot(hiddenJson)
        assertNull(hiddenDoc)
        assertTrue(hiddenFlag)
        assertEquals(1764800100000L, hiddenUpdatedAt)
    }

    @Test
    fun deleteTestAndJunkDocuments_preservesFrenchTitlesStartingWithDoc() = runBlocking {
        val realDoc = DocumentEntity(
            id = "real_bep_doc_1",
            title = "Doc Mécanique BEP 1 Appliquée",
            description = "Support de révision BEP",
            subject = "Mécanique",
            gradeLevel = "BEP 1",
            docType = "Cours",
            category = "BEP",
            year = 2025
        )
        val junkNumericDoc = DocumentEntity(
            id = "junk_numeric_1",
            title = "Doc 1749281720000",
            description = "Test numeric upload",
            subject = "Mathématiques",
            gradeLevel = "3e",
            docType = "Sujet",
            category = "BEPC",
            year = 2025
        )
        db.documentDao().insertDocuments(listOf(realDoc, junkNumericDoc))
        db.documentDao().deleteTestAndJunkDocuments()

        val remainingIds = db.documentDao().getAllDocumentIds()
        assertTrue(remainingIds.contains("real_bep_doc_1"))
        assertFalse(remainingIds.contains("junk_numeric_1"))
    }

    @Test
    fun seedStarterCurriculumDocumentsIfEmpty_populatesEmptyDbOnlyOnce() = runBlocking {
        assertTrue(db.documentDao().getAllDocumentIds().isEmpty())
        DatabaseSeeder.seedStarterCurriculumDocumentsIfEmpty(db.documentDao())
        val firstIds = db.documentDao().getAllDocumentIds()
        assertTrue(firstIds.size >= 8)

        // Idempotent when non-empty
        DatabaseSeeder.seedStarterCurriculumDocumentsIfEmpty(db.documentDao())
        assertEquals(firstIds.size, db.documentDao().getAllDocumentIds().size)
    }

    @Test
    fun aiTutor_neverTreats403AppCheckOr400AsTransientAndFormatsRealErrors() = runBlocking {
        assertFalse(
            aiTutor.isTransientErrorDetails(
                isRequestTimeoutOrQuota = false,
                isServerException = true,
                message = "HTTP 403 App Check token is invalid."
            )
        )
        val formatted403 = aiTutor.formatAiErrorMessage(
            IllegalStateException("HTTP 403 App Check token is invalid."),
            "fr"
        )
        assertTrue(formatted403.contains("App Check") || formatted403.contains("403"))
        assertFalse(formatted403.contains("Ta connexion fonctionne bien"))

        assertFalse(
            aiTutor.isTransientErrorDetails(
                isRequestTimeoutOrQuota = false,
                isServerException = true,
                message = "HTTP 400 Invalid argument: thinking_level MINIMAL"
            )
        )
        val formatted400 = aiTutor.formatAiErrorMessage(
            IllegalArgumentException("HTTP 400 Invalid argument"),
            "fr"
        )
        assertTrue(formatted400.contains("400"))

        assertTrue(aiTutor.isTransientErrorDetails(false, true, "HTTP 429 Too Many Requests"))
        assertTrue(aiTutor.isTransientErrorDetails(false, true, "HTTP 503 Service Unavailable"))
        assertTrue(aiTutor.isTransientErrorDetails(true, false, "quota exceeded"))
        assertTrue(aiTutor.isTransientErrorDetails(true, false, "deadline exceeded"))
    }

    @Test
    fun aiTutor_buildLeanDynamicContextPreventsDocumentHallucinationWhenCatalogEmpty() {
        val emptyCatalogHeader = aiTutor.buildLeanDynamicContext(
            question = "Donne moi un document de physique BEP 1",
            userGrade = "BEP 1",
            userName = "Ali",
            activeDocTitle = null,
            activeSubject = null,
            activePageContent = null,
            languageCode = "fr",
            isExplicitImageReq = false,
            availableDocumentsContext = "",
            availableAstucesContext = null
        )
        assertTrue(emptyCatalogHeader.contains("Aucun document correspondant"))
        assertTrue(emptyCatalogHeader.contains("sans inventer"))

        val realCatalogHeader = aiTutor.buildLeanDynamicContext(
            question = "Donne moi un document de physique BEP 1",
            userGrade = "BEP 1",
            userName = "Ali",
            activeDocTitle = null,
            activeSubject = null,
            activePageContent = null,
            languageCode = "fr",
            isExplicitImageReq = false,
            availableDocumentsContext = "ID: starter_pc_elec | Titre: Loi d'Ohm | Classe: BEP 1",
            availableAstucesContext = null
        )
        assertTrue(realCatalogHeader.contains("starter_pc_elec"))
        assertTrue(realCatalogHeader.contains("[DOC_CARD:id]"))
    }

    @Test
    fun ensureFirebaseApp_initializesDefaultAppUnderRobolectric() {
        val app = com.example.util.ensureFirebaseApp(context)
        assertNotNull(app)
        assertTrue(com.google.firebase.FirebaseApp.getApps(context).isNotEmpty())
        assertEquals(app!!.name, com.google.firebase.FirebaseApp.getInstance().name)
    }

    @Test
    fun lightweightProjection_includesCoverUrlAndScannedImages() {
        val projected = firebaseService.lightweightDocProjectedFieldsJson().toString()
        assertTrue(projected.contains("\"coverUrl\""))
        assertTrue(projected.contains("\"imageUrisJson\""))
    }

    @Test
    fun repositoryMergeHydratedFields_preservesLocalCoverAndSamplePagesWhenIncomingIsLightweight() {
        val repo = com.example.data.repository.BibliobfRepository(
            documentDao = db.documentDao(),
            readingDao = db.readingDao(),
            interactionDao = db.interactionDao(),
            badgeDao = db.badgeDao(),
            notificationDao = db.notificationDao(),
            userDao = db.userDao(),
            chatMessageDao = db.chatMessageDao(),
            context = context,
            firebaseService = firebaseService
        )
        val existingHydrated = DocumentEntity(
            id = "doc_bep1_elec",
            title = "Cours Électrotechnique BEP 1",
            description = "Description",
            subject = "Électrotechnique",
            gradeLevel = "BEP 1",
            docType = "Cours",
            category = "BEP",
            year = 2025,
            pdfUrl = "https://example.com/cours.pdf",
            coverUrl = "https://example.com/cover.webp",
            pdfSamplePagesJson = "[{\"textBody\":\"La loi d'Ohm relie tension U, résistance R et intensité I par U = R × I.\"}]",
            imageUrisJson = "[\"https://example.com/page1.jpg\"]",
            correctionsJson = "[{\"title\":\"Corrigé officiel\"}]"
        )
        val lightweightIncoming = existingHydrated.copy(
            title = "Cours Électrotechnique BEP 1 (Maj)",
            coverUrl = null,
            pdfSamplePagesJson = "",
            imageUrisJson = null,
            correctionsJson = null
        )

        val merged = repo.mergeHydratedFields(existing = existingHydrated, incoming = lightweightIncoming)
        assertEquals("Cours Électrotechnique BEP 1 (Maj)", merged.title)
        assertEquals("https://example.com/cover.webp", merged.coverUrl)
        assertTrue(merged.pdfSamplePagesJson.contains("loi d'Ohm"))
        assertEquals("[\"https://example.com/page1.jpg\"]", merged.imageUrisJson)
        assertEquals("[{\"title\":\"Corrigé officiel\"}]", merged.correctionsJson)
    }

    @Test
    fun quizEligibilityHelper_extractsStructuredJsonPagesWhileRejectingDescriptionClones() {
        val structuredJson = """
            [
              {
                "title": "Chapitre 1 : La loi d'Ohm en courant continu",
                "sectionHeader": "I. Définition et formule",
                "textBody": "Aux bornes d'un conducteur ohmique, la tension U est proportionnelle à l'intensité I : U = R × I.",
                "exercises": [
                  {
                    "instructions": "Calculer la résistance R pour U = 12 V et I = 0,5 A.",
                    "questions": ["Quelle est la valeur exacte de R en ohms ?"],
                    "solutionPreview": "R = U / I = 12 / 0,5 = 24 ohms."
                  }
                ]
              }
            ]
        """.trimIndent()
        val extracted = com.example.util.QuizEligibilityHelper.extractCleanSampleBodyText(
            pdfSamplePagesJson = structuredJson,
            description = "Fiche de cours physique BEP 1"
        )
        assertTrue(extracted.contains("U = R × I"))
        assertTrue(extracted.contains("24 ohms"))

        val clonedDescJson = """
            [
              {
                "textBody": "Voici un document très utile pour réviser efficacement les épreuves de fin d'année scolaire."
              }
            ]
        """.trimIndent()
        val rejected = com.example.util.QuizEligibilityHelper.extractCleanSampleBodyText(
            pdfSamplePagesJson = clonedDescJson,
            description = "Voici un document très utile pour réviser efficacement les épreuves de fin d'année scolaire."
        )
        assertTrue(rejected.isBlank())
    }
}


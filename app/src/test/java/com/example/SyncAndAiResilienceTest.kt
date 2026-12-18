package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AiEducationalTutor
import com.example.data.firebase.FirebaseService
import com.example.data.local.BibliobfDatabase
import com.example.data.model.DocumentEntity
import com.example.data.seed.DatabaseSeeder
import kotlinx.coroutines.flow.first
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
    fun aiTutor_neverTreats403AppCheckOr400AsTransientAndFormatsSilentStudentMessages() = runBlocking {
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
        val forbiddenTerms = listOf("403", "401", "400", "429", "503", "App Check", "GEMINI_API_KEY", "BIBLIOBF_GEMINI_KEY", "api-keys.json", "HTTP", "AIza", "AQ.")
        forbiddenTerms.forEach { term ->
            assertFalse("Student message must not leak '$term': $formatted403", formatted403.contains(term, ignoreCase = true))
        }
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
        forbiddenTerms.forEach { term ->
            assertFalse("Student message must not leak '$term': $formatted400", formatted400.contains(term, ignoreCase = true))
        }
        assertTrue(formatted400.contains("Reformule", ignoreCase = true) || formatted400.contains("Demande", ignoreCase = true))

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
        assertFalse(app.options.recaptchaSiteKey.isNullOrBlank())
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

    @Test
    fun geminiRest_resolveApiKeyRejectsPlaceholdersAndAcceptsRealKeys() {
        assertNull(AiEducationalTutor.resolveConfiguredGeminiApiKey(""))
        assertNull(AiEducationalTutor.resolveConfiguredGeminiApiKey("   "))
        assertNull(AiEducationalTutor.resolveConfiguredGeminiApiKey("YOUR_GEMINI_API_KEY"))
        assertNull(AiEducationalTutor.resolveConfiguredGeminiApiKey("GEMINI_API_KEY_DEFAULT_VALUE"))
        assertNull(AiEducationalTutor.resolveConfiguredGeminiApiKey("REPLACE_WITH_KEY"))
        assertEquals(
            "AIzaSyDummyValidTestKey12345",
            AiEducationalTutor.resolveConfiguredGeminiApiKey("  AIzaSyDummyValidTestKey12345  ")
        )
    }

    @Test
    fun geminiRest_ssePayloadParserSkipsThoughtsAndThrowsOnErrorObject() {
        val sseJson = """
            {
              "candidates": [
                {
                  "content": {
                    "role": "model",
                    "parts": [
                      {"text": "Internal reasoning step...", "thought": true},
                      {"text": "Bonjour ! Voici la réponse."}
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        assertEquals("Bonjour ! Voici la réponse.", AiEducationalTutor.parseGeminiSseDataPayload(sseJson))
        assertEquals("", AiEducationalTutor.parseGeminiSseDataPayload("[DONE]"))

        val errJson = """{"error":{"code":403,"message":"API key not valid."}}"""
        try {
            AiEducationalTutor.parseGeminiSseDataPayload(errJson)
            fail("Expected GeminiRestException")
        } catch (e: com.example.data.ai.GeminiRestException) {
            assertEquals(403, e.httpCode)
            assertTrue(e.message!!.contains("API key not valid"))
        }
    }

    @Test
    fun geminiRest_buildsValidRequestJsonAndFormatsKeyErrorsCleanly() = runBlocking {
        val payload = aiTutor.buildGeminiRestChatRequestJson(
            dynamicContextHeader = "[LANGUE OBLIGATOIRE: français]",
            question = "Explique U = R * I",
            chatHistory = emptyList(),
            imageBase64 = "data:image/jpeg;base64,/9j/4AAQ",
            imageMimeType = "image/jpeg",
            thinkingLevel = "low"
        )
        val genCfg = payload.getJSONObject("generationConfig")
        assertEquals(512, genCfg.getJSONObject("thinkingConfig").getInt("thinkingBudget"))
        val parts = payload.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        assertEquals(2, parts.length())
        assertEquals("/9j/4AAQ", parts.getJSONObject(1).getJSONObject("inlineData").getString("data"))

        val rest403 = com.example.data.ai.GeminiRestException(403, "HTTP 403 API key invalid")
        assertFalse(aiTutor.isTransientAiFailure(rest403))
        val rest403Msg = aiTutor.formatAiErrorMessage(rest403, "fr")
        assertFalse(rest403Msg.contains("GEMINI_API_KEY"))
        assertFalse(rest403Msg.contains("api-keys.json"))
        assertFalse(rest403Msg.contains("App Check"))
        assertFalse(rest403Msg.contains("403"))
        assertTrue(rest403Msg.isNotBlank())

        val rest429 = com.example.data.ai.GeminiRestException(429, "HTTP 429 Resource exhausted")
        assertTrue(aiTutor.isTransientAiFailure(rest429))
        val rest429Msg = aiTutor.formatAiErrorMessage(rest429, "fr")
        assertFalse(rest429Msg.contains("429"))
        assertTrue(rest429Msg.contains("affluence", ignoreCase = true) || rest429Msg.contains("réessaie", ignoreCase = true))
    }

    @Test
    fun sanitizeFirestoreId_enforcesFirestoreRuleCharactersAndNonEmptyFallback() {
        val ruleRegex = Regex("^[a-zA-Z0-9_.@-]+$")
        val messyIds = listOf(
            "user 123/abc?é&",
            "../etc/passwd",
            "élève@école bf!",
            "   ",
            "",
            "a".repeat(250)
        )
        messyIds.forEach { raw ->
            val sanitized = firebaseService.sanitizeFirestoreId(raw)
            assertTrue("Expected non-blank sanitized ID for '$raw'", sanitized.isNotBlank())
            assertTrue("Sanitized ID '$sanitized' exceeds maxLen", sanitized.length <= 160)
            assertTrue(
                "Sanitized ID '$sanitized' violates firestore.rules isValidId",
                ruleRegex.matches(sanitized)
            )
        }
        assertEquals("user.name_1@bf-edu", firebaseService.sanitizeFirestoreId("user.name_1@bf-edu"))
    }

    @Test
    fun parseRestUserDocument_parsesDailyActivityIntegersAndDoubles() {
        val uid = "test_user_daily_${System.currentTimeMillis()}"
        val userJson = JSONObject(
            """
            {
              "name": "projects/biblio-bf-79bf5/databases/db/documents/bibliobf_users/$uid",
              "fields": {
                "id": {"stringValue": "$uid"},
                "email": {"stringValue": "eleve@bibliobf.bf"},
                "fullName": {"stringValue": "Awa Ouédraogo"},
                "gradeLevel": {"stringValue": "Tle D"},
                "readingGoalPagesPerWeek": {"doubleValue": 45.0},
                "dailyActivityMap": {
                  "mapValue": {
                    "fields": {
                      "2026-12-08": {"integerValue": "25"},
                      "2026-12-09": {"doubleValue": 42.0}
                    }
                  }
                }
              }
            }
            """.trimIndent()
        )

        val parsed = firebaseService.parseRestUserDocument(userJson, restoreProgressToLocal = true)
        assertNotNull(parsed)
        assertEquals(uid, parsed!!.id)
        assertEquals(45, parsed.readingGoalPagesPerWeek)

        val dailyMap = com.example.util.UserStatsCloudPersistence.getDailyActivityMap(context, uid)
        assertEquals(25, dailyMap["2026-12-08"])
        assertEquals(42, dailyMap["2026-12-09"])
    }

    @Test
    fun roomMigrations_upgradeV12SchemaToV16WithoutDataLoss() = runBlocking {
        val dbName = "test_migration_v12_to_v16.db"
        context.deleteDatabase(dbName)
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val rawDb = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            rawDb.execSQL("""
                CREATE TABLE `users` (
                    `id` TEXT NOT NULL PRIMARY KEY,
                    `email` TEXT NOT NULL,
                    `fullName` TEXT NOT NULL,
                    `password` TEXT NOT NULL,
                    `gradeLevel` TEXT NOT NULL,
                    `schoolName` TEXT NOT NULL,
                    `city` TEXT NOT NULL,
                    `seriesOrOption` TEXT NOT NULL,
                    `preferredSubjects` TEXT NOT NULL,
                    `profilePhotoUri` TEXT,
                    `role` TEXT NOT NULL,
                    `isVerified` INTEGER NOT NULL,
                    `isProfileCompleted` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL
                )
            """.trimIndent())
            rawDb.execSQL("""
                INSERT INTO `users` (`id`, `email`, `fullName`, `password`, `gradeLevel`, `schoolName`, `city`, `seriesOrOption`, `preferredSubjects`, `profilePhotoUri`, `role`, `isVerified`, `isProfileCompleted`, `createdAt`)
                VALUES ('u_v12', 'u@bf.org', 'Issa Kaboré', '', '3e', 'Lycée Zinda', 'Ouagadougou', 'Général', '', NULL, 'USER', 1, 1, 1700000000000)
            """.trimIndent())

            rawDb.execSQL("""
                CREATE TABLE `documents` (
                    `id` TEXT NOT NULL PRIMARY KEY,
                    `title` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `subject` TEXT NOT NULL,
                    `gradeLevel` TEXT NOT NULL,
                    `docType` TEXT NOT NULL,
                    `category` TEXT NOT NULL,
                    `year` INTEGER NOT NULL,
                    `sessionTour` TEXT NOT NULL,
                    `authorName` TEXT NOT NULL,
                    `authorId` TEXT NOT NULL,
                    `downloadCount` INTEGER NOT NULL,
                    `readCount` INTEGER NOT NULL,
                    `rating` REAL NOT NULL,
                    `pageCount` INTEGER NOT NULL,
                    `durationOrCoeff` TEXT NOT NULL,
                    `fileSizeFormatted` TEXT NOT NULL,
                    `isVerifiedByAdmin` INTEGER NOT NULL,
                    `isHidden` INTEGER NOT NULL,
                    `publicationDateMillis` INTEGER NOT NULL,
                    `contentKeywords` TEXT NOT NULL,
                    `pdfSamplePagesJson` TEXT NOT NULL,
                    `pdfUrl` TEXT,
                    `imageUrisJson` TEXT
                )
            """.trimIndent())
            rawDb.execSQL("CREATE INDEX `index_documents_gradeLevel` ON `documents` (`gradeLevel`)")
            rawDb.execSQL("CREATE INDEX `index_documents_subject` ON `documents` (`subject`)")
            rawDb.execSQL("CREATE INDEX `index_documents_docType` ON `documents` (`docType`)")
            rawDb.execSQL("CREATE INDEX `index_documents_category` ON `documents` (`category`)")
            rawDb.execSQL("""
                INSERT INTO `documents` (`id`, `title`, `description`, `subject`, `gradeLevel`, `docType`, `category`, `year`, `sessionTour`, `authorName`, `authorId`, `downloadCount`, `readCount`, `rating`, `pageCount`, `durationOrCoeff`, `fileSizeFormatted`, `isVerifiedByAdmin`, `isHidden`, `publicationDateMillis`, `contentKeywords`, `pdfSamplePagesJson`, `pdfUrl`, `imageUrisJson`)
                VALUES ('doc_v12', 'Annales Maths BEPC', 'Sujet officiel', 'Mathématiques', '3e', 'Sujet', 'BEPC', 2024, '1er Tour', 'Admin', 'admin_1', 12, 40, 4.5, 6, '2h', '1.2 Mo', 1, 0, 1700000000000, '', '[]', 'https://example.com/bepc.pdf', NULL)
            """.trimIndent())

            rawDb.execSQL("CREATE TABLE `reading_progress` (`id` TEXT NOT NULL PRIMARY KEY, `userId` TEXT NOT NULL, `docId` TEXT NOT NULL, `lastPageRead` INTEGER NOT NULL, `totalPages` INTEGER NOT NULL, `isCompleted` INTEGER NOT NULL, `lastReadTimestamp` INTEGER NOT NULL, `readingTimeSeconds` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE UNIQUE INDEX `index_reading_progress_userId_docId` ON `reading_progress` (`userId`, `docId`)")
            rawDb.execSQL("CREATE TABLE `bookmarks` (`id` TEXT NOT NULL PRIMARY KEY, `userId` TEXT NOT NULL, `docId` TEXT NOT NULL, `pageNumber` INTEGER NOT NULL, `title` TEXT NOT NULL, `note` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE UNIQUE INDEX `index_bookmarks_userId_docId_pageNumber` ON `bookmarks` (`userId`, `docId`, `pageNumber`)")
            rawDb.execSQL("CREATE TABLE `highlights` (`id` TEXT NOT NULL PRIMARY KEY, `userId` TEXT NOT NULL, `docId` TEXT NOT NULL, `pageNumber` INTEGER NOT NULL, `selectedText` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `note` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE TABLE `favorites` (`id` TEXT NOT NULL PRIMARY KEY, `userId` TEXT NOT NULL, `docId` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE UNIQUE INDEX `index_favorites_userId_docId` ON `favorites` (`userId`, `docId`)")
            rawDb.execSQL("CREATE TABLE `downloads` (`id` TEXT NOT NULL PRIMARY KEY, `userId` TEXT NOT NULL, `docId` TEXT NOT NULL, `localFilePath` TEXT NOT NULL, `fileSizeFormatted` TEXT NOT NULL, `downloadedAt` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE UNIQUE INDEX `index_downloads_userId_docId` ON `downloads` (`userId`, `docId`)")
            rawDb.execSQL("CREATE TABLE `reports` (`id` TEXT NOT NULL PRIMARY KEY, `docId` TEXT NOT NULL, `docTitle` TEXT NOT NULL, `reporterUserId` TEXT NOT NULL, `reporterUserName` TEXT NOT NULL, `publisherId` TEXT NOT NULL, `publisherName` TEXT NOT NULL, `reason` TEXT NOT NULL, `details` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `status` TEXT NOT NULL)")
            rawDb.execSQL("CREATE TABLE `badges` (`id` TEXT NOT NULL PRIMARY KEY, `code` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `iconName` TEXT NOT NULL, `isUnlocked` INTEGER NOT NULL, `unlockedAt` INTEGER, `targetThreshold` INTEGER NOT NULL, `currentProgress` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE TABLE `notifications` (`id` TEXT NOT NULL PRIMARY KEY, `userId` TEXT NOT NULL, `title` TEXT NOT NULL, `message` TEXT NOT NULL, `type` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `isRead` INTEGER NOT NULL, `targetDocId` TEXT)")
            rawDb.execSQL("CREATE TABLE `chat_sessions` (`id` TEXT NOT NULL PRIMARY KEY, `userId` TEXT NOT NULL, `title` TEXT NOT NULL, `previewText` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `messageCount` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE TABLE `chat_messages` (`id` TEXT NOT NULL PRIMARY KEY, `sessionId` TEXT NOT NULL, `userId` TEXT NOT NULL, `text` TEXT NOT NULL, `isUser` INTEGER NOT NULL, `timestamp` INTEGER NOT NULL, `imageUri` TEXT, `imageBase64` TEXT)")
            rawDb.execSQL("CREATE INDEX `index_chat_messages_sessionId` ON `chat_messages` (`sessionId`)")
            rawDb.execSQL("CREATE INDEX `index_chat_messages_userId` ON `chat_messages` (`userId`)")
            rawDb.execSQL("CREATE TABLE `user_settings` (`userId` TEXT NOT NULL PRIMARY KEY, `notificationsEnabled` INTEGER NOT NULL, `studyRemindersEnabled` INTEGER NOT NULL, `motivationEnabled` INTEGER NOT NULL, `recommendationsEnabled` INTEGER NOT NULL, `communityEnabled` INTEGER NOT NULL, `goalsEnabled` INTEGER NOT NULL, `importantEnabled` INTEGER NOT NULL, `frequencyMode` TEXT NOT NULL, `maxNotificationsPerDay` INTEGER NOT NULL, `minIntervalHours` INTEGER NOT NULL, `allowedDays` TEXT NOT NULL, `morningEnabled` INTEGER NOT NULL, `morningStart` TEXT NOT NULL, `morningEnd` TEXT NOT NULL, `afternoonEnabled` INTEGER NOT NULL, `afternoonStart` TEXT NOT NULL, `afternoonEnd` TEXT NOT NULL, `eveningEnabled` INTEGER NOT NULL, `eveningStart` TEXT NOT NULL, `eveningEnd` TEXT NOT NULL, `quietHoursEnabled` INTEGER NOT NULL, `quietStart` TEXT NOT NULL, `quietEnd` TEXT NOT NULL, `messageTone` TEXT NOT NULL, `textSize` TEXT NOT NULL, `language` TEXT NOT NULL, `highContrast` INTEGER NOT NULL, `reduceAnimations` INTEGER NOT NULL, `largeTouchTargets` INTEGER NOT NULL, `screenReaderSupport` INTEGER NOT NULL, `ttsVoiceSpeed` REAL NOT NULL, `themeMode` TEXT NOT NULL, `autoDownloadOffline` INTEGER NOT NULL, `wifiOnlyDownload` INTEGER NOT NULL, `dataSavingsMode` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE TABLE `sent_notification_logs` (`id` TEXT NOT NULL PRIMARY KEY, `userId` TEXT NOT NULL, `category` TEXT NOT NULL, `title` TEXT NOT NULL, `message` TEXT NOT NULL, `targetDocId` TEXT, `sentAt` INTEGER NOT NULL, `wasOpened` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE INDEX `index_sent_notification_logs_userId` ON `sent_notification_logs` (`userId`)")
            rawDb.execSQL("CREATE INDEX `index_sent_notification_logs_sentAt` ON `sent_notification_logs` (`sentAt`)")
            rawDb.execSQL("CREATE TABLE `document_ratings` (`id` TEXT NOT NULL PRIMARY KEY, `userId` TEXT NOT NULL, `docId` TEXT NOT NULL, `rating` INTEGER NOT NULL, `timestamp` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE UNIQUE INDEX `index_document_ratings_userId_docId` ON `document_ratings` (`userId`, `docId`)")
            rawDb.execSQL("CREATE TABLE `subjects` (`id` TEXT NOT NULL PRIMARY KEY, `name` TEXT NOT NULL, `code` TEXT NOT NULL, `isTechnical` INTEGER NOT NULL, `targetGrades` TEXT NOT NULL, `iconName` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `description` TEXT NOT NULL, `isDefault` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE UNIQUE INDEX `index_subjects_name` ON `subjects` (`name`)")
            rawDb.execSQL("CREATE TABLE `document_requests` (`id` TEXT NOT NULL PRIMARY KEY, `queryTitle` TEXT NOT NULL, `studentId` TEXT NOT NULL, `studentName` TEXT NOT NULL, `studentGrade` TEXT NOT NULL, `requestedAt` INTEGER NOT NULL, `status` TEXT NOT NULL, `fulfilledDocId` TEXT, `fulfilledDocTitle` TEXT, `isNotified` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE INDEX `index_document_requests_requestedAt` ON `document_requests` (`requestedAt`)")
            rawDb.execSQL("CREATE INDEX `index_document_requests_queryTitle` ON `document_requests` (`queryTitle`)")
            rawDb.execSQL("CREATE TABLE `document_comments` (`id` TEXT NOT NULL PRIMARY KEY, `docId` TEXT NOT NULL, `userId` TEXT NOT NULL, `userName` TEXT NOT NULL, `userGrade` TEXT NOT NULL, `text` TEXT NOT NULL, `parentId` TEXT, `replyToUserName` TEXT, `createdAtMillis` INTEGER NOT NULL, `likesCount` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE INDEX `index_document_comments_docId` ON `document_comments` (`docId`)")
            rawDb.execSQL("CREATE INDEX `index_document_comments_parentId` ON `document_comments` (`parentId`)")
            rawDb.execSQL("CREATE INDEX `index_document_comments_createdAtMillis` ON `document_comments` (`createdAtMillis`)")
            rawDb.version = 12
        } finally {
            rawDb.close()
        }

        val migratedDb = Room.databaseBuilder(context, BibliobfDatabase::class.java, dbName)
            .addMigrations(
                BibliobfDatabase.MIGRATION_6_7,
                BibliobfDatabase.MIGRATION_7_8,
                BibliobfDatabase.MIGRATION_8_9,
                BibliobfDatabase.MIGRATION_9_10,
                BibliobfDatabase.MIGRATION_10_11,
                BibliobfDatabase.MIGRATION_11_12,
                BibliobfDatabase.MIGRATION_12_13,
                BibliobfDatabase.MIGRATION_13_14,
                BibliobfDatabase.MIGRATION_14_15,
                BibliobfDatabase.MIGRATION_15_16
            )
            .allowMainThreadQueries()
            .build()
        try {
            val preservedUser = migratedDb.userDao().getUserById("u_v12").first()
            assertNotNull("Existing v12 user should survive migration to v16", preservedUser)
            assertEquals("Issa Kaboré", preservedUser!!.fullName)
            assertEquals(30, preservedUser.readingGoalPagesPerWeek)

            val preservedDoc = migratedDb.documentDao().getDocumentByIdDirect("doc_v12")
            assertNotNull("Existing v12 document should survive migration to v16", preservedDoc)
            assertEquals("Annales Maths BEPC", preservedDoc!!.title)
            assertNull(preservedDoc.correctionsJson)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun vertexExpressKey_routesToAiPlatformAndAdaptsThinkingBudgetForGemini25() {
        val aqKey = "AQ.Ab8RN6DummyExpressKeyExample12345"
        val aizaKey = "AIzaSyDummyDeveloperKeyExample12345"

        assertTrue(AiEducationalTutor.isVertexExpressApiKey(aqKey))
        assertFalse(AiEducationalTutor.isVertexExpressApiKey(aizaKey))

        val vertexUrl = AiEducationalTutor.buildGeminiRestEndpointUrl(aqKey, "gemini-2.5-flash")
        assertTrue(vertexUrl.startsWith("https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-2.5-flash:streamGenerateContent"))
        assertFalse(vertexUrl.contains("key="))

        val devUrl = AiEducationalTutor.buildGeminiRestEndpointUrl(aizaKey, "gemini-4-hydrogen")
        assertTrue(devUrl.startsWith("https://generativelanguage.googleapis.com/v1beta/models/gemini-4-hydrogen:streamGenerateContent"))

        val gemini25Payload = aiTutor.buildGeminiRestChatRequestJson(
            dynamicContextHeader = "[LANGUE OBLIGATOIRE: français]",
            question = "Explique Pythagore",
            chatHistory = emptyList(),
            imageBase64 = null,
            thinkingLevel = "minimal",
            modelName = "gemini-2.5-flash"
        )
        val genCfg25 = gemini25Payload.getJSONObject("generationConfig")
        val thinking25 = genCfg25.getJSONObject("thinkingConfig")
        assertTrue(thinking25.has("thinkingBudget"))
        assertEquals(0, thinking25.getInt("thinkingBudget"))
        assertFalse(thinking25.has("thinkingLevel"))

        val gemini35Payload = aiTutor.buildGeminiRestChatRequestJson(
            dynamicContextHeader = "[LANGUE OBLIGATOIRE: français]",
            question = "Explique Pythagore",
            chatHistory = emptyList(),
            imageBase64 = null,
            thinkingLevel = "low",
            modelName = "gemini-3.5-flash"
        )
        val thinking35 = gemini35Payload.getJSONObject("generationConfig").getJSONObject("thinkingConfig")
        assertEquals("low", thinking35.getString("thinkingLevel"))

        val latestPayload = aiTutor.buildGeminiRestChatRequestJson(
            dynamicContextHeader = "[LANGUE OBLIGATOIRE: français]",
            question = "Explique Pythagore",
            chatHistory = emptyList(),
            imageBase64 = null,
            thinkingLevel = "low",
            modelName = "gemini-flash-lite-latest"
        )
        assertFalse(latestPayload.getJSONObject("generationConfig").has("thinkingConfig"))
    }

    @Test
    fun remoteApiKeyManager_parsesGithubAndFirestorePayloadsAndRotatesFailedKeys() {
        com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()
        try {
            val jsonObjPayload = """
                {
                  "_comment": "ignore me",
                  "remoteConfigUrl": "https://raw.githubusercontent.com/user/repo/main/api-keys.json",
                  "keys": [
                    "YOUR_PRIMARY_GEMINI_API_KEY",
                    "AIzaSyValidPrimaryKey0000000000000001",
                    "AQ.Ab8RN6ValidBackupExpressKey00000002"
                  ]
                }
            """.trimIndent()

            val parsedObj = com.example.data.ai.RemoteApiKeyManager.parseRemoteKeysPayload(jsonObjPayload)
            assertEquals(2, parsedObj.keys.size)
            assertEquals("AIzaSyValidPrimaryKey0000000000000001", parsedObj.keys[0])
            assertEquals("AQ.Ab8RN6ValidBackupExpressKey00000002", parsedObj.keys[1])
            assertEquals(
                "https://raw.githubusercontent.com/user/repo/main/api-keys.json",
                parsedObj.remoteConfigUrl
            )

            val b64Inner = android.util.Base64.encodeToString(
                """["AQ.Ab8RN6EncodedKeyFromGithub00000003"]""".toByteArray(),
                android.util.Base64.NO_WRAP
            )
            val parsedB64 = com.example.data.ai.RemoteApiKeyManager.parseRemoteKeysPayload(
                """{"keys_b64": "$b64Inner"}"""
            )
            assertEquals(listOf("AQ.Ab8RN6EncodedKeyFromGithub00000003"), parsedB64.keys)

            val firestoreDoc = JSONObject(
                """
                {
                  "fields": {
                    "remoteConfigUrl": {"stringValue": "https://bibliobf.example.workers.dev/api-keys.json"},
                    "apiKeys": {
                      "arrayValue": {
                        "values": [
                          {"stringValue": "YOUR_BACKUP_GEMINI_API_KEY"},
                          {"stringValue": "AIzaSyFirestoreLiveKey00000000000004"}
                        ]
                      }
                    }
                  }
                }
                """.trimIndent()
            )
            val parsedFs = com.example.data.ai.RemoteApiKeyManager.parseFirestoreAiConfigDocument(firestoreDoc)
            assertEquals(listOf("AIzaSyFirestoreLiveKey00000000000004"), parsedFs.keys)
            assertEquals("https://bibliobf.example.workers.dev/api-keys.json", parsedFs.remoteConfigUrl)

            // Health rotation test via SharedPreferences cache
            context.getSharedPreferences("bibliobf_remote_ai_keys", Context.MODE_PRIVATE).edit()
                .putString(
                    "cached_remote_keys_json",
                    """["AIzaSyKeyOne0000000000000000000001","AQ.Ab8RN6KeyTwo000000000000000000002"]"""
                )
                .commit()
            com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()

            val initial = com.example.data.ai.RemoteApiKeyManager.getOrderedCandidateKeys(context)
            assertTrue(initial.indexOf("AIzaSyKeyOne0000000000000000000001") < initial.indexOf("AQ.Ab8RN6KeyTwo000000000000000000002"))
            val builtInKeys = com.example.data.ai.RemoteApiKeyManager.splitAndFilterKeys(com.example.BuildConfig.GEMINI_API_KEY)
            if (builtInKeys.isNotEmpty()) {
                assertEquals(builtInKeys.first(), initial.first())
            }

            // Simulate HTTP 403 on KeyOne -> excluded immediately from ordered candidates
            com.example.data.ai.RemoteApiKeyManager.markKeyFailed(context, "AIzaSyKeyOne0000000000000000000001", 403)
            val after403 = com.example.data.ai.RemoteApiKeyManager.getOrderedCandidateKeys(context)
            assertFalse(after403.contains("AIzaSyKeyOne0000000000000000000001"))
            assertTrue(after403.contains("AQ.Ab8RN6KeyTwo000000000000000000002"))

            // Simulate HTTP 429 cooldown on KeyTwo -> pushed behind healthy keys during cooldown
            com.example.data.ai.RemoteApiKeyManager.markKeyFailed(
                context,
                "AQ.Ab8RN6KeyTwo000000000000000000002",
                429,
                nowMillis = 1_000_000L
            )
            val healthList = com.example.data.ai.RemoteApiKeyManager.getKeyHealthStatus(
                context,
                nowMillis = 1_010_000L
            )
            val key1Status = healthList.first { it.rawKey == "AIzaSyKeyOne0000000000000000000001" }
            val key2Status = healthList.first { it.rawKey == "AQ.Ab8RN6KeyTwo000000000000000000002" }
            assertEquals("Gemini AI", key1Status.providerLabel)
            assertEquals(com.example.data.ai.RemoteApiKeyManager.KeyStatus.REJECTED, key1Status.status)
            assertEquals("Vertex Express", key2Status.providerLabel)
            assertEquals(com.example.data.ai.RemoteApiKeyManager.KeyStatus.COOLDOWN_429, key2Status.status)

            val afterCooldownExpiry = com.example.data.ai.RemoteApiKeyManager.getOrderedCandidateKeys(
                context,
                nowMillis = 1_120_000L
            )
            assertTrue(afterCooldownExpiry.contains("AQ.Ab8RN6KeyTwo000000000000000000002"))

            // Key-level HTTP 400 (API_KEY_INVALID / quota / billing) must trigger failover, whereas normal prompt 400 does not
            assertTrue(AiEducationalTutor.isKeyLevelHttpFailure(400, "API key not valid. Please pass a valid API key."))
            assertTrue(AiEducationalTutor.isKeyLevelHttpFailure(400, "Billing account not configured"))
            assertTrue(AiEducationalTutor.isKeyLevelHttpFailure(429, "Quota exceeded"))
            assertFalse(AiEducationalTutor.isKeyLevelHttpFailure(400, "Invalid image encoding"))
        } finally {
            com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()
        }
    }

    @Test
    fun remoteApiKeyManager_recordsTelemetryAndResolvesWorkingRoutes() {
        context.getSharedPreferences("bibliobf_remote_ai_keys", Context.MODE_PRIVATE).edit().clear().commit()
        com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()
        try {
            val aqKey = "AQ.Ab8RN6TelemetryTestKey00000000001"
            com.example.data.ai.RemoteApiKeyManager.recordAttemptResult(
                context = context,
                apiKey = aqKey,
                httpCode = 200,
                endpointLabel = "Vertex v1",
                modelName = "gemini-2.5-flash",
                succeeded = true
            )
            com.example.data.ai.RemoteApiKeyManager.recordAttemptResult(
                context = context,
                apiKey = aqKey,
                httpCode = 429,
                endpointLabel = "Vertex v1",
                modelName = "gemini-2.5-flash",
                succeeded = false,
                diagnostic = "HTTP 429 quota"
            )
            com.example.data.ai.RemoteApiKeyManager.rememberWorkingRouteForKey(
                context = context,
                apiKey = aqKey,
                baseUrl = com.example.data.ai.RemoteApiKeyManager.ENDPOINT_VERTEX_V1BETA1,
                modelName = "gemini-2.5-flash-lite"
            )

            val summary = com.example.data.ai.RemoteApiKeyManager.getTelemetrySummary(context)
            assertEquals(2L, summary.totalRequests)
            assertEquals(1L, summary.totalSuccesses)
            assertEquals(1L, summary.totalQuota429s)
            assertEquals(0L, summary.totalErrors)
            val keyMetric = summary.perKeyMetrics.single()
            assertEquals("Vertex Express", keyMetric.providerLabel)
            assertEquals(429, keyMetric.lastHttpCode)

            val routeOrder = AiEducationalTutor.resolveBaseUrlOrderForKey(context, aqKey)
            assertEquals(com.example.data.ai.RemoteApiKeyManager.ENDPOINT_VERTEX_V1BETA1, routeOrder.first())
            assertTrue(routeOrder.contains(com.example.data.ai.RemoteApiKeyManager.ENDPOINT_VERTEX_V1))
            assertTrue(routeOrder.contains(com.example.data.ai.RemoteApiKeyManager.ENDPOINT_GEMINI_V1BETA))
        } finally {
            com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()
            context.getSharedPreferences("bibliobf_remote_ai_keys", Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    @Test
    fun appErrorReporter_redactsCredentialsAndDeduplicatesRapidRepeats() {
        com.example.util.AppErrorReporter.clearDedupForTests()
        val raw = "Failed calling https://host?key=AIzaSySecretToken12345678 and AQ.Ab8RN6SecretVertex00001 with Bearer abcdefgh12345678"
        val clean = com.example.util.AppErrorReporter.sanitizeSensitiveText(raw)
        assertFalse(clean.contains("AIzaSySecretToken"))
        assertFalse(clean.contains("AQ.Ab8RN6SecretVertex"))
        assertFalse(clean.contains("abcdefgh12345678"))
        assertTrue(clean.contains("[KEY_REDACTED]"))
        assertTrue(clean.contains("[VERTEX_KEY_REDACTED]"))

        val fp1 = com.example.util.AppErrorReporter.buildFingerprintId("DOCUMENT", "PDF illisible", "doc_1")
        val fp2 = com.example.util.AppErrorReporter.buildFingerprintId("document", "PDF illisible", "doc_1")
        assertEquals(fp1, fp2)

        assertTrue(com.example.util.AppErrorReporter.shouldEmit("AI|doc_1|err", nowMs = 1_000_000L))
        assertFalse(com.example.util.AppErrorReporter.shouldEmit("AI|doc_1|err", nowMs = 1_060_000L))
        assertTrue(com.example.util.AppErrorReporter.shouldEmit("AI|doc_1|err", nowMs = 1_700_000L))
    }

    @Test
    fun thumbnailHelper_doesNotDownloadRemotePdfWhenCoverMissing() = runBlocking {
        val docWithoutCover = DocumentEntity(
            id = "doc_no_cover_no_download",
            title = "Cours Maths 3e",
            description = "Cours complet",
            subject = "Mathématiques",
            gradeLevel = "3e",
            docType = "Cours",
            category = "BEPC",
            year = 2025,
            pdfUrl = "http://127.0.0.1:1/never_download_full_pdf.pdf",
            coverUrl = null
        )
        val result = com.example.util.PdfThumbnailHelper.ensureCoverDownloadedAndSaved(context, docWithoutCover)
        assertNull(result)
        assertFalse(com.example.util.PdfThumbnailHelper.isCoverOnGithubOrRelay(null))
        assertFalse(com.example.util.PdfThumbnailHelper.isCoverOnGithubOrRelay("https://old.supabase.co/storage/v1/cover.png"))
        assertTrue(com.example.util.PdfThumbnailHelper.isCoverOnGithubOrRelay("https://raw.githubusercontent.com/user/repo/main/thumbnails/thumb.webp"))
    }

    @Test
    fun generatorPicker_filtersNovelsInDefaultBrowseAndPrioritizesStudentCoursework() {
        val novel1 = DocumentEntity(
            id = "novel_horla",
            title = "Roman Maupassant le Horla",
            description = "Roman fantastique",
            subject = "Littérature",
            gradeLevel = "Tous niveaux",
            docType = "Livre",
            category = "Littérature",
            year = 2023,
            publicationDateMillis = 5000L
        )
        val novel2 = DocumentEntity(
            id = "novel_theme",
            title = "Theme le ROMAN",
            description = "Etude du roman",
            subject = "Littérature",
            gradeLevel = "Tous niveaux",
            docType = "Roman",
            category = "Roman",
            year = 2023,
            publicationDateMillis = 4900L
        )
        val mathCourse3e = DocumentEntity(
            id = "math_3e",
            title = "Théorème de Thalès - Cours et Exercices",
            description = "Cours complet 3e",
            subject = "Mathématiques",
            gradeLevel = "3e",
            docType = "Cours",
            category = "BEPC",
            year = 2025,
            publicationDateMillis = 2000L
        )
        val svtBepc = DocumentEntity(
            id = "svt_3e",
            title = "Sujet BEPC SVT 2024",
            description = "Sujet officiel",
            subject = "SVT",
            gradeLevel = "3e",
            docType = "Sujet",
            category = "BEPC",
            year = 2024,
            publicationDateMillis = 3000L
        )
        val otherGradeDoc = DocumentEntity(
            id = "philo_tle",
            title = "La conscience - Cours Terminale",
            description = "Philo Tle",
            subject = "Philosophie",
            gradeLevel = "Terminale A",
            docType = "Cours",
            category = "BAC",
            year = 2025,
            publicationDateMillis = 6000L
        )

        val defaultRanked = com.example.ui.screens.learn.filterAndRankGeneratorPickerDocs(
            allDocs = listOf(novel1, novel2, otherGradeDoc, svtBepc, mathCourse3e),
            filterName = "ALL",
            normalizedQuery = "",
            userGrade = "3e",
            userSeries = "Général",
            preferredSubjectsRaw = "Mathématiques",
            readDocIds = emptySet(),
            readTimestamps = emptyMap(),
            favoriteDocIds = emptySet(),
            downloadedDocIds = emptySet()
        )
        assertFalse(defaultRanked.any { it.id == "novel_horla" })
        assertFalse(defaultRanked.any { it.id == "novel_theme" })
        assertEquals("math_3e", defaultRanked.first().id)
        assertEquals("svt_3e", defaultRanked[1].id)

        // Explicit search still allows finding a novel if the student searches for it
        val explicitNovelSearch = com.example.ui.screens.learn.filterAndRankGeneratorPickerDocs(
            allDocs = listOf(novel1, mathCourse3e),
            filterName = "ALL",
            normalizedQuery = "horla",
            userGrade = "3e",
            userSeries = "Général",
            preferredSubjectsRaw = "Mathématiques",
            readDocIds = emptySet(),
            readTimestamps = emptyMap(),
            favoriteDocIds = emptySet(),
            downloadedDocIds = emptySet()
        )
        assertEquals(listOf("novel_horla"), explicitNovelSearch.map { it.id })
    }

    @Test
    fun remoteApiKeyManager_disabledKeysAreParsedExcludedAndShownInHealthStatus() {
        com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()
        val prefs = context.getSharedPreferences("bibliobf_remote_ai_keys", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        try {
            val keyActive = "AIzaSyActiveTestKey000000000000001"
            val keyDisabled = "AQ.Ab8RN6DisabledTestKey0000000002"

            val firestoreDoc = JSONObject(
                """
                {
                  "fields": {
                    "apiKeys": {
                      "arrayValue": {
                        "values": [
                          {"stringValue": "$keyActive"},
                          {"stringValue": "$keyDisabled"}
                        ]
                      }
                    },
                    "disabledKeys": {
                      "arrayValue": {
                        "values": [
                          {"stringValue": "$keyDisabled"}
                        ]
                      }
                    }
                  }
                }
                """.trimIndent()
            )
            val parsed = com.example.data.ai.RemoteApiKeyManager.parseFirestoreAiConfigDocument(firestoreDoc)
            assertTrue(parsed.hasDisabledField)
            assertEquals(setOf(keyDisabled), parsed.disabledKeys)
            assertEquals(listOf(keyActive, keyDisabled), parsed.keys)

            prefs.edit()
                .putString("cached_remote_keys_json", """["$keyActive","$keyDisabled"]""")
                .putString("disabled_remote_keys_json", """["$keyDisabled"]""")
                .commit()
            com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()

            val candidates = com.example.data.ai.RemoteApiKeyManager.getOrderedCandidateKeys(context)
            assertTrue(candidates.contains(keyActive))
            assertFalse(candidates.contains(keyDisabled))

            val health = com.example.data.ai.RemoteApiKeyManager.getKeyHealthStatus(context)
            val activeInfo = health.first { it.rawKey == keyActive }
            val disabledInfo = health.first { it.rawKey == keyDisabled }
            assertTrue(activeInfo.isEnabled)
            assertEquals(com.example.data.ai.RemoteApiKeyManager.KeyStatus.ACTIVE, activeInfo.status)
            assertFalse(disabledInfo.isEnabled)
            assertEquals(com.example.data.ai.RemoteApiKeyManager.KeyStatus.DISABLED, disabledInfo.status)
        } finally {
            com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun remoteApiKeyManager_adminCrudTelemetryAndRoutingWorkReliably() = runBlocking {
        val prefs = context.getSharedPreferences("bibliobf_remote_ai_keys", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()
        try {
            val geminiKey = "AIzaSyAdminTestKey00000000000001"
            val vertexKey = "AQ.Ab8RN6AdminTestKey000000000002"

            val addResult = com.example.data.ai.RemoteApiKeyManager.addConfiguredKey(context, "$geminiKey\n$vertexKey")
            assertTrue(addResult.isSuccess)
            val afterAdd = com.example.data.ai.RemoteApiKeyManager.getOrderedCandidateKeys(context)
            assertTrue(afterAdd.contains(geminiKey))
            assertTrue(afterAdd.contains(vertexKey))

            val disableResult = com.example.data.ai.RemoteApiKeyManager.setKeyEnabled(context, geminiKey, false)
            assertTrue(disableResult.isSuccess)
            val afterDisable = com.example.data.ai.RemoteApiKeyManager.getOrderedCandidateKeys(context)
            assertFalse(afterDisable.contains(geminiKey))
            assertTrue(afterDisable.contains(vertexKey))

            val enableResult = com.example.data.ai.RemoteApiKeyManager.setKeyEnabled(context, geminiKey, true)
            assertTrue(enableResult.isSuccess)
            assertTrue(com.example.data.ai.RemoteApiKeyManager.getOrderedCandidateKeys(context).contains(geminiKey))

            val deleteResult = com.example.data.ai.RemoteApiKeyManager.deleteConfiguredKey(context, vertexKey)
            assertTrue(deleteResult.isSuccess)
            assertFalse(com.example.data.ai.RemoteApiKeyManager.getOrderedCandidateKeys(context).contains(vertexKey))

            val invalidUrlSync = com.example.data.ai.RemoteApiKeyManager.syncRemoteConfigUrlNow(context, "http://insecure.example.com/keys.json")
            assertTrue(invalidUrlSync.isFailure)

            val aqUrls = AiEducationalTutor.resolveBaseUrlOrderForKey(context, vertexKey)
            assertEquals(com.example.data.ai.RemoteApiKeyManager.ENDPOINT_VERTEX_V1, aqUrls.first())
            val aizaUrls = AiEducationalTutor.resolveBaseUrlOrderForKey(context, geminiKey)
            assertEquals(com.example.data.ai.RemoteApiKeyManager.ENDPOINT_GEMINI_V1BETA, aizaUrls.first())

            val aizaModels = AiEducationalTutor.resolveModelOrderForKey(geminiKey, context)
            assertEquals("gemini-2.5-flash", aizaModels.first())
            val aqModels = AiEducationalTutor.resolveModelOrderForKey(vertexKey, context)
            assertEquals("gemini-2.5-flash-lite", aqModels.first())

            // Re-add vertexKey with a cached working route -> sorts ahead of untested geminiKey
            com.example.data.ai.RemoteApiKeyManager.addConfiguredKey(context, "$geminiKey\n$vertexKey")
            com.example.data.ai.RemoteApiKeyManager.rememberWorkingRouteForKey(
                context = context,
                apiKey = vertexKey,
                baseUrl = com.example.data.ai.RemoteApiKeyManager.ENDPOINT_GEMINI_V1BETA,
                modelName = "gemini-2.5-flash-lite"
            )
            val reordered = com.example.data.ai.RemoteApiKeyManager.getOrderedCandidateKeys(context)
            assertTrue(reordered.indexOf(vertexKey) < reordered.indexOf(geminiKey))

            val noKeyMsg = aiTutor.formatAiErrorMessage(com.example.data.ai.NoAdminApiKeyException(), "fr")
            val forbiddenTerms = listOf("403", "401", "400", "429", "503", "App Check", "GEMINI_API_KEY", "BIBLIOBF_GEMINI_KEY", "api-keys.json", "HTTP", "AIza", "AQ.")
            forbiddenTerms.forEach { term ->
                assertFalse("NoAdminApiKey message must not leak '$term': $noKeyMsg", noKeyMsg.contains(term, ignoreCase = true))
            }
            assertTrue(noKeyMsg.contains("administrateur", ignoreCase = true))
        } finally {
            com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun aiAssistantRoute_andDocumentExtractorMessages_handlePercentAndNetworkState() {
        val route = com.example.ui.navigation.Screen.AiAssistant.createRoute(
            docId = "doc_123",
            question = "Explique 100%\nde ce chapitre"
        )
        assertTrue(route.startsWith("ai_assistant?docId=doc_123&question="))
        val encodedQuestion = route.substringAfter("&question=")
        val decodedOnce = android.net.Uri.decode(encodedQuestion)
        assertEquals("Explique 100% de ce chapitre", decodedOnce)

        val onlineMsg = com.example.util.DocumentContentExtractor.buildUnavailableContentMessage(isOnline = true)
        assertFalse(onlineMsg.contains("vérifie ta connexion", ignoreCase = true))
        assertFalse(onlineMsg.contains("Connexion Internet requise", ignoreCase = true))
        assertTrue(onlineMsg.contains("réseau actuel", ignoreCase = true))

        val offlineMsg = com.example.util.DocumentContentExtractor.buildUnavailableContentMessage(isOnline = false)
        assertTrue(offlineMsg.contains("Connexion Internet requise", ignoreCase = true))

        val unreadableMsg = com.example.util.DocumentContentExtractor.buildUnavailableContentMessage(
            isOnline = true,
            reason = com.example.util.DocumentContentExtractor.ExtractionFailureReason.PDF_UNREADABLE
        )
        assertTrue(unreadableMsg.contains("protégé ou illisible", ignoreCase = true))
        assertFalse(unreadableMsg.contains("Impossible de télécharger", ignoreCase = true))
    }

    @Test
    fun pdfStorageManager_urlEncodingAndMirrorFallbackWorkWithoutDoubleEncoding() {
        val docWithSpacesAndAccents = DocumentEntity(
            id = "doc_electrotech_1",
            title = "Technologie d'électrotechnique BEP",
            description = "Cours",
            subject = "Électrotechnique",
            gradeLevel = "BEP 1",
            docType = "Cours",
            category = "BEP",
            year = 2025,
            pdfUrl = "https://raw.githubusercontent.com/anvilindustrie-coder/bibliobf/main/pdfs/technologie d'électrotechnique%20BEP.pdf"
        )
        val candidates = com.example.util.PdfStorageManager.buildCandidateUrls(docWithSpacesAndAccents)
        assertTrue(candidates.isNotEmpty())
        val firstEncoded = candidates.first()
        assertFalse(firstEncoded.contains(" "))
        assertFalse(firstEncoded.contains("%2520"))
        assertTrue(firstEncoded.contains("technologie%20d'"))
        assertTrue(candidates.any {
            it.startsWith("https://cdn.jsdelivr.net/gh/anvilindustrie-coder/bibliobf@main/pdfs/")
        })

        val refsHeadsMirror = com.example.util.PdfStorageManager.buildJsDelivrMirrorUrl(
            "https://raw.githubusercontent.com/org/repo/refs/heads/main/docs/file.pdf"
        )
        assertEquals("https://cdn.jsdelivr.net/gh/org/repo@main/docs/file.pdf", refsHeadsMirror)
    }

    @Test
    fun pdfStorageManager_fallbackDoesNotPolluteDownloadsCache_andExtractorDistinguishesUnreadablePdf() = runBlocking<Unit> {
        val docId = "doc_fallback_isolation_test"
        com.example.util.PdfStorageManager.deleteCachedPdf(context, docId)
        try {
            val offlineDoc = DocumentEntity(
                id = docId,
                title = "Automatisme BEP",
                description = "Cours automatisme",
                subject = "Automatisme",
                gradeLevel = "BEP",
                docType = "Cours",
                category = "BEP",
                year = 2025,
                pdfUrl = null
            )
            val fallbackRes = com.example.util.PdfStorageManager.downloadOrLoadPdf(context, offlineDoc)
            // Under Android runtime createEducationalPdfFallback succeeds in cacheDir/pdf_fallback;
            // under Robolectric ShadowPdfDocument.writeTo is a no-op, so either way downloads/ must remain empty.
            if (fallbackRes.isSuccess) {
                val fallbackFile = fallbackRes.getOrThrow()
                assertTrue(fallbackFile.exists())
                assertTrue(fallbackFile.absolutePath.contains("pdf_fallback"))
                val safeRenderer = com.example.util.SafePdfRenderer.open(fallbackFile)
                if (safeRenderer != null) {
                    try {
                        val bmp = safeRenderer.renderPage(0, targetDensityWidth = 720, cacheResult = false)
                        assertNotNull(bmp)
                        assertEquals(android.graphics.Bitmap.Config.ARGB_8888, bmp!!.config)
                        bmp.recycle()
                    } finally {
                        safeRenderer.close()
                    }
                }
            }
            assertFalse(com.example.util.PdfStorageManager.isPdfCached(context, docId))
            assertNull(com.example.util.PdfStorageManager.getLocalFile(context, docId))

            // If a corrupted %PDF- file is placed in downloads/, extraction must never blame network download
            val corruptId = "doc_corrupt_local_pdf_test"
            com.example.util.PdfStorageManager.saveLocalPdfBytes(
                context,
                corruptId,
                "%PDF-1.4\n%corrupted_body_not_renderable_padding_bytes_to_exceed_minimum_50_bytes_threshold".toByteArray()
            )
            val corruptDoc = offlineDoc.copy(id = corruptId, title = "Corrupted Local PDF")
            val extractRes = com.example.util.DocumentContentExtractor.extractRealContent(context, corruptDoc)
            assertTrue(extractRes.isFailure)
            val errMsg = extractRes.exceptionOrNull()?.message.orEmpty()
            assertTrue(errMsg.contains("protégé ou illisible", ignoreCase = true))
            assertFalse(errMsg.contains("Impossible de télécharger", ignoreCase = true))
            com.example.util.PdfStorageManager.deleteCachedPdf(context, corruptId)
        } finally {
            com.example.util.PdfStorageManager.deleteCachedPdf(context, docId)
        }
    }

    @Test
    fun adminToStudent_firestoreRestRoundTrip_propagatesKeysAndSurfacesPermissionErrors() {
        val prefs = context.getSharedPreferences("bibliobf_remote_ai_keys", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()

        var storedDocumentJson: String? = null
        var forceForbidden = false
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/projects/test/databases/(default)/documents/bibliobf_meta/ai_config") { exchange ->
            if (forceForbidden) {
                val err = """{"error":{"code":403,"message":"Missing or insufficient permissions."}}""".toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(403, err.size.toLong())
                exchange.responseBody.use { it.write(err) }
                return@createContext
            }
            when (exchange.requestMethod.uppercase()) {
                "PATCH" -> {
                    storedDocumentJson = exchange.requestBody.bufferedReader().readText()
                    val respBytes = storedDocumentJson!!.toByteArray()
                    exchange.responseHeaders.add("Content-Type", "application/json")
                    exchange.sendResponseHeaders(200, respBytes.size.toLong())
                    exchange.responseBody.use { it.write(respBytes) }
                }
                "GET" -> {
                    val body = storedDocumentJson ?: """{"fields":{}}"""
                    val respBytes = body.toByteArray()
                    exchange.responseHeaders.add("Content-Type", "application/json")
                    exchange.sendResponseHeaders(200, respBytes.size.toLong())
                    exchange.responseBody.use { it.write(respBytes) }
                }
                else -> exchange.sendResponseHeaders(405, -1)
            }
        }
        server.start()
        try {
            val endpoint = "http://127.0.0.1:${server.address.port}/v1/projects/test/databases/(default)/documents/bibliobf_meta/ai_config?key=test"
            val adminKeyActive = "AIzaSyAdminCloudSyncTestKey0000001"
            val adminKeyPaused = "AQ.Ab8RN6AdminCloudTestKey0000002"
            val updatedAt = 1_766_000_000_123L

            val patchResult = com.example.data.ai.RemoteApiKeyManager.patchAiConfigToFirestoreRestUrl(
                endpoint = endpoint,
                cleanKeys = listOf(adminKeyActive, adminKeyPaused),
                disabledKeys = setOf(adminKeyPaused),
                remoteConfigUrl = "https://example.com/api-keys.json",
                updatedAt = updatedAt
            )
            assertTrue("Admin PATCH to Firestore REST must succeed", patchResult.isSuccess)
            assertNotNull(storedDocumentJson)

            // Verify schema strictly matches firestore.rules isValidAiConfigMeta allowlist
            val fieldsObj = org.json.JSONObject(storedDocumentJson!!).getJSONObject("fields")
            val allowedFields = setOf("apiKeys", "disabledKeys", "remoteConfigUrl", "updatedAt")
            val fieldNames = fieldsObj.keys().asSequence().toSet()
            assertEquals(allowedFields, fieldNames)

            // Simulate a fresh student device fetching from Firestore REST
            com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()
            val fetched = com.example.data.ai.RemoteApiKeyManager.fetchFromFirestoreRestAtUrl(endpoint)
            assertNotNull("Student fetch must parse published ai_config", fetched)
            assertEquals(listOf(adminKeyActive, adminKeyPaused), fetched!!.keys)
            assertTrue(fetched.hasDisabledField)
            assertEquals(setOf(adminKeyPaused), fetched.disabledKeys)
            assertEquals("https://example.com/api-keys.json", fetched.remoteConfigUrl)
            assertEquals(
                com.example.data.ai.RemoteApiKeyManager.CloudSyncState.SYNCED,
                com.example.data.ai.RemoteApiKeyManager.cloudSyncStatusFlow.value.state
            )

            // Verify HTTP 403 permission error is surfaced, never silently ignored
            forceForbidden = true
            val denied = com.example.data.ai.RemoteApiKeyManager.fetchFromFirestoreRestAtUrl(endpoint)
            assertNull(denied)
            val errStatus = com.example.data.ai.RemoteApiKeyManager.cloudSyncStatusFlow.value
            assertEquals(com.example.data.ai.RemoteApiKeyManager.CloudSyncState.CLOUD_ERROR, errStatus.state)
            assertTrue(errStatus.lastError.orEmpty().contains("403"))

            // Verify speculative/nonexistent models are absent from default routing
            val speculative = setOf("gemini-4-hydrogen", "gemini-3.8-flash", "gemini-3.5-flash-lite")
            val defaultAizaModels = AiEducationalTutor.resolveModelOrderForKey(adminKeyActive, context)
            val defaultAqModels = AiEducationalTutor.resolveModelOrderForKey(adminKeyPaused, context)
            assertTrue(defaultAizaModels.none { it in speculative })
            assertTrue(defaultAqModels.none { it in speculative })
            assertTrue(defaultAizaModels.contains("gemini-2.5-flash"))
            assertTrue(defaultAqModels.contains("gemini-2.5-flash-lite"))
        } finally {
            server.stop(0)
            com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun multiKeyRoundRobin_fastKeyFirstFailover_andAdaptiveExtractionLimitsWork() = runBlocking {
        val prefs = context.getSharedPreferences("bibliobf_remote_ai_keys", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()
        try {
            val k1 = "AIzaSyRoundRobinTestKeyOne0000001"
            val k2 = "AIzaSyRoundRobinTestKeyTwo0000002"
            val k3 = "AIzaSyRoundRobinTestKeyThr0000003"
            com.example.data.ai.RemoteApiKeyManager.addConfiguredKey(context, "$k1,$k2,$k3")
            listOf(k1, k2, k3).forEach { k ->
                com.example.data.ai.RemoteApiKeyManager.rememberWorkingRouteForKey(
                    context = context,
                    apiKey = k,
                    baseUrl = com.example.data.ai.RemoteApiKeyManager.ENDPOINT_GEMINI_V1BETA,
                    modelName = "gemini-2.5-flash"
                )
            }

            // 1) Round-robin rotates across all 3 healthy keys instead of hammering key #1
            val firstTurn = com.example.data.ai.RemoteApiKeyManager.getOrderedCandidateKeys(context, advanceRoundRobin = true)
            val secondTurn = com.example.data.ai.RemoteApiKeyManager.getOrderedCandidateKeys(context, advanceRoundRobin = true)
            val thirdTurn = com.example.data.ai.RemoteApiKeyManager.getOrderedCandidateKeys(context, advanceRoundRobin = true)
            assertEquals(setOf(k1, k2, k3), setOf(firstTurn.first(), secondTurn.first(), thirdTurn.first()))

            // 2) Two-phase key-first failover: k1 fails with HTTP 500 -> immediately jumps to k2 (only 1 call on k1!)
            val attemptedOrder = mutableListOf<String>()
            val out = StringBuilder()
            val err = aiTutor.executeRestStreamWithKeys(
                effectiveCtx = context,
                keys = listOf(k1, k2, k3),
                timeoutMs = 20_000L,
                fastFirstAttemptTimeoutMs = 10_000L,
                requestFactory = { _, _ -> org.json.JSONObject() },
                hasPartialOutput = { out.isNotEmpty() },
                onTextChunk = { out.append(it) },
                attemptOverride = { key, _, model, _, _, onChunk ->
                    attemptedOrder.add("$key:$model")
                    if (key == k1) {
                        throw com.example.data.ai.GeminiRestException(500, "HTTP 500 temporary error")
                    }
                    onChunk("""{"questions":[]}""")
                    true
                }
            )
            assertNull("Failover to k2 must succeed cleanly", err)
            assertEquals(2, attemptedOrder.size)
            assertTrue(attemptedOrder[0].startsWith("$k1:"))
            assertTrue(attemptedOrder[1].startsWith("$k2:"))

            // k1 was put into short cooldown after HTTP 500 so healthy keys sort ahead of it
            val after500 = com.example.data.ai.RemoteApiKeyManager.getOrderedCandidateKeys(context, advanceRoundRobin = false)
            assertEquals(k1, after500.last())

            // 3) Adaptive minimal extraction page limits match user specification (1-2 normal, 5-10 max big docs)
            assertEquals(1, com.example.util.DocumentContentExtractor.computeAdaptivePageLimit(totalPages = 1, targetItemCount = 10))
            assertEquals(2, com.example.util.DocumentContentExtractor.computeAdaptivePageLimit(totalPages = 12, targetItemCount = 5))
            assertEquals(2, com.example.util.DocumentContentExtractor.computeAdaptivePageLimit(totalPages = 20, targetItemCount = 10))
            assertEquals(5, com.example.util.DocumentContentExtractor.computeAdaptivePageLimit(totalPages = 20, targetItemCount = 20))
            assertEquals(10, com.example.util.DocumentContentExtractor.computeAdaptivePageLimit(totalPages = 35, targetItemCount = 30))
            assertEquals(5, com.example.util.DocumentContentExtractor.computeAdaptivePageLimit(totalPages = 12, targetItemCount = 30))
            assertEquals(2, com.example.util.DocumentContentExtractor.computeAdaptivePageLimit(totalPages = 4, targetItemCount = 30))
        } finally {
            com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun structuredJsonRecovery_andIncompleteFailoverPreventionWork() = runBlocking {
        // 1) Completeness checks
        val completeQuizJson = """{"questions":[{"question":"Q1","a":"1","b":"2","c":"3","d":"4","correctIndex":0,"explanation":"ok"}]}"""
        val completeBareArray = """[{"question":"Q1","a":"1","b":"2","c":"3","d":"4","correctIndex":1,"explanation":"ok"}]"""
        val fencedQuizJson = "```json\n$completeQuizJson\n```"
        val truncatedQuizJson = """
            {"questions":[
              {"question":"Quelle est la loi d'Ohm ?","a":"U = R × I","b":"U = R / I","c":"U = I / R","d":"U = R + I","correctIndex":0,"explanation":"Formule dite \"fondamentale\" en électricité.","meta":{"level":"BEP"}},
              {"question":"Quelle est l'unité de la tension ?","a":"Ampère","b":"Volt","c":"Watt","d":"Ohm","correctIndex":1,"explanation":"Le volt (V)."},
              {"question":"Quelle est la puissance électrique ?","a":"P = U × I","b":"incompl
        """.trimIndent()

        assertTrue(AiEducationalTutor.isCompleteStructuredJson(completeQuizJson))
        assertTrue(AiEducationalTutor.isCompleteStructuredJson(completeBareArray))
        assertTrue(AiEducationalTutor.isCompleteStructuredJson(fencedQuizJson))
        assertFalse(AiEducationalTutor.isCompleteStructuredJson(truncatedQuizJson))
        assertFalse(AiEducationalTutor.isCompleteStructuredJson(""))

        // 2) Tolerant Quiz parser (standard, fenced, variant wrapper, bare array, truncated with escaped quotes & nested object)
        assertEquals(1, AiEducationalTutor.parseQuizItemsFromRawJson(completeQuizJson).size)
        assertEquals(1, AiEducationalTutor.parseQuizItemsFromRawJson(fencedQuizJson).size)
        assertEquals(1, AiEducationalTutor.parseQuizItemsFromRawJson("""{"qcm":[{"question":"Q?","options":["A","B","C","D"],"correctIndex":2}]}""").size)
        assertEquals(1, AiEducationalTutor.parseQuizItemsFromRawJson(completeBareArray).size)
        val salvagedQuiz = AiEducationalTutor.parseQuizItemsFromRawJson(truncatedQuizJson)
        assertEquals(2, salvagedQuiz.size)
        assertEquals("Quelle est la loi d'Ohm ?", salvagedQuiz[0].getString("question"))
        assertTrue(salvagedQuiz[0].getString("explanation").contains("\"fondamentale\""))
        assertEquals("Quelle est l'unité de la tension ?", salvagedQuiz[1].getString("question"))

        // 3) Tolerant Flashcards parser (cards, flashcards, front/back, recto/verso, truncated stream)
        assertEquals(1, AiEducationalTutor.parseFlashcardItemsFromRawJson("""{"cards":[{"question":"U = ?","answer":"R × I"}]}""").size)
        assertEquals(1, AiEducationalTutor.parseFlashcardItemsFromRawJson("""{"flashcards":[{"front":"P = ?","back":"U × I"}]}""").size)
        assertEquals(1, AiEducationalTutor.parseFlashcardItemsFromRawJson("""[{"recto":"R","verso":"Ohm"}]""").size)
        val truncatedCardsJson = """
            {"cards":[
              {"question":"Définition de la tension","answer":"Différence de potentiel \"U\" en volts."},
              {"question":"Définition du courant","answer":"Débit de charges électriques en ampères."},
              {"question":"Carte coupée","answ
        """.trimIndent()
        val salvagedCards = AiEducationalTutor.parseFlashcardItemsFromRawJson(truncatedCardsJson)
        assertEquals(2, salvagedCards.size)
        assertEquals("Définition de la tension", salvagedCards[0].getString("question"))
        assertEquals("Définition du courant", salvagedCards[1].getString("question"))

        // 4) Incomplete output must NOT short-circuit as success and MUST reset buffer before retrying next key
        val prefs = context.getSharedPreferences("bibliobf_remote_ai_keys", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()
        try {
            val k1 = "AIzaSyJsonRecoveryTestKeyOne00001"
            val k2 = "AIzaSyJsonRecoveryTestKeyTwo00002"
            com.example.data.ai.RemoteApiKeyManager.addConfiguredKey(context, "$k1,$k2")

            val output = StringBuilder()
            var resetCount = 0
            val attempts = mutableListOf<String>()
            val err = aiTutor.executeRestStreamWithKeys(
                effectiveCtx = context,
                keys = listOf(k1, k2),
                timeoutMs = 10_000L,
                fastFirstAttemptTimeoutMs = 5_000L,
                requestFactory = { _, _ -> org.json.JSONObject() },
                hasPartialOutput = { output.isNotEmpty() },
                onAttemptReset = {
                    resetCount++
                    output.setLength(0)
                },
                outputIsAcceptable = {
                    AiEducationalTutor.isCompleteStructuredJson(output.toString()) &&
                        AiEducationalTutor.parseQuizItemsFromRawJson(output.toString()).isNotEmpty()
                },
                onTextChunk = { output.append(it) },
                attemptOverride = { key, _, _, _, _, onChunk ->
                    attempts.add(key)
                    if (key == k1) {
                        // Simulate stream closing cleanly on slow 4G+ right after truncated JSON
                        onChunk(truncatedQuizJson)
                        true
                    } else {
                        onChunk(completeQuizJson)
                        true
                    }
                }
            )
            assertNull("Retry on k2 after incomplete JSON on k1 must succeed", err)
            assertEquals(listOf(k1, k2), attempts)
            assertTrue(resetCount >= 2)
            assertTrue(AiEducationalTutor.isCompleteStructuredJson(output.toString()))
            assertEquals(completeQuizJson, output.toString())
        } finally {
            com.example.data.ai.RemoteApiKeyManager.clearSessionHealthForTests()
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun summarySheetStore_offlinePersistenceSectionsAndAdminMetricsWork() {
        com.example.data.local.SummarySheetStore.clearForTests(context)
        try {
            val sampleMarkdown = """
                ## L'essentiel en 3 points
                - La tension U est proportionnelle à l'intensité I.
                - La résistance R s'exprime en ohms.
                **Définitions et formules clés**
                - **U = R × I** (avec ${'$'}V${'$'})
                - P = U × I (en watts)
            """.trimIndent()

            val sections = com.example.data.local.SummarySheetStore.parseSummarySections(sampleMarkdown)
            assertEquals(2, sections.size)
            assertEquals("L'essentiel en 3 points", sections[0].title)
            assertEquals(2, sections[0].lines.size)
            assertEquals("Définitions et formules clés", sections[1].title)
            assertFalse(sections[1].lines[0].contains("$"))

            // Fallback when plain unheaded text is received
            val fallbackSections = com.example.data.local.SummarySheetStore.parseSummarySections("Un résumé simple sans titre.")
            assertEquals(1, fallbackSections.size)
            assertEquals("Un résumé simple sans titre.", fallbackSections[0].lines[0])

            val sheet = com.example.data.local.StudySummarySheet(
                id = "sum_test_1",
                sourceDocId = "doc_elec_1",
                title = "Fiche : Loi d'Ohm",
                subject = "Physique-Chimie",
                gradeLevel = "3e",
                pagesExtracted = 2,
                markdownContent = sampleMarkdown,
                createdAtMillis = 1_766_000_000_000L
            )
            com.example.data.local.SummarySheetStore.saveSheet(context, sheet)
            com.example.data.local.SummarySheetStore.reloadFromPrefs(context)

            val loaded = com.example.data.local.SummarySheetStore.getSheetsForDocument(context, "doc_elec_1")
            assertEquals(1, loaded.size)
            assertEquals("Fiche : Loi d'Ohm", loaded[0].title)
            assertEquals(2, loaded[0].pagesExtracted)

            val exported = com.example.data.local.SummarySheetStore.exportPlainText(sheet)
            assertTrue(exported.contains("Fiche : Loi d'Ohm"))
            assertTrue(exported.contains("2 page(s)"))
            assertFalse(exported.contains("$"))

            com.example.data.local.SummarySheetStore.recordSuccess(context)
            com.example.data.local.SummarySheetStore.recordFailure(context, "Timeout 4G+")
            com.example.data.local.SummarySheetStore.reloadFromPrefs(context)
            val metrics = com.example.data.local.SummarySheetStore.getMetrics(context)
            assertEquals(2L, metrics.generatedCount)
            assertEquals(1L, metrics.successCount)
            assertEquals(1L, metrics.failureCount)
            assertEquals("Timeout 4G+", metrics.lastErrorSnippet)

            com.example.data.local.SummarySheetStore.deleteSheet(context, "sum_test_1")
            assertTrue(com.example.data.local.SummarySheetStore.getSheets(context).isEmpty())

            // Verify summary payload uses plain text (no strict responseMimeType or responseSchema)
            val req = aiTutor.buildGeminiRestPlainSummaryRequestJson(
                promptText = "Résume ce cours",
                pageBitmaps = emptyList(),
                thinkingLevel = "minimal",
                modelName = "gemini-2.5-flash"
            )
            val genCfg = req.getJSONObject("generationConfig")
            assertFalse(genCfg.has("responseMimeType"))
            assertFalse(genCfg.has("responseSchema"))
            assertEquals(0, genCfg.getJSONObject("thinkingConfig").getInt("thinkingBudget"))
        } finally {
            com.example.data.local.SummarySheetStore.clearForTests(context)
        }
    }
}

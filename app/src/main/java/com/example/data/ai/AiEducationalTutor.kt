package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException

class AiServiceException(
    val userFriendlyMessage: String,
    cause: Throwable? = null
) : Exception(userFriendlyMessage, cause)

data class ChatMessage(
    val id: String = "msg_${System.currentTimeMillis()}",
    val text: String,
    val isUser: Boolean,
    val timestamp: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false,
    val imageBase64: String? = null,
    val imageUri: String? = null
)

class AiEducationalTutor(private val context: Context? = null) {

    init {
        context?.let { initAppContext(it) }
    }

    companion object {
        @Volatile
        private var appContext: Context? = null

        fun initAppContext(ctx: Context) {
            appContext = ctx.applicationContext ?: ctx
        }

        private fun ensureFirebaseReady(ctx: Context?, languageCode: String = "fr") {
            val effectiveCtx = (ctx ?: appContext)?.let { it.applicationContext ?: it }
            if (effectiveCtx != null) {
                appContext = effectiveCtx
                com.example.util.ensureFirebaseApp(effectiveCtx)
            }
            val hasDefaultApp = try {
                FirebaseApp.getInstance()
                true
            } catch (_: Throwable) {
                false
            }
            if (!hasDefaultApp) {
                if (effectiveCtx != null) {
                    com.example.util.ensureFirebaseApp(effectiveCtx)
                }
                val stillMissing = try {
                    FirebaseApp.getInstance()
                    false
                } catch (_: Throwable) {
                    true
                }
                if (stillMissing) {
                    throw AiServiceException(
                        if (languageCode.trim().lowercase() == "en") {
                            "⚠️ **Assistant temporarily unavailable**\n\nPlease restart the app and try again."
                        } else {
                            "⚠️ **Assistant momentanément indisponible**\n\nVeuillez redémarrer l'application puis réessayer."
                        }
                    )
                }
            }
        }

        /**
         * Detects whether the user is explicitly asking the assistant to display/find an image,
         * photo, portrait, illustration, map, or flag (handling mobile digit-for-letter typos).
         * Returns false when the user is merely talking about a photo they attached ("cette photo").
         */
        fun isExplicitImageRequest(question: String): Boolean {
            val trimmed = question.trim()
            if (trimmed.isBlank()) return false
            val withoutPrefix = trimmed
                .removePrefix("[Photo]")
                .removePrefix("[photo]")
                .trim()
            if (withoutPrefix.isBlank()) return false

            val lower = java.text.Normalizer.normalize(withoutPrefix.lowercase(), java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")

            // Exclude attached-homework photo prompts ("analyse cette photo", "resous cet exercice", etc.)
            if (lower.contains("cette photo") || lower.contains("cette image") ||
                lower.contains("this photo") || lower.contains("this image") ||
                lower.contains("exercice photographie") || lower.contains("photo d'exercice") ||
                lower.contains("photo jointe")
            ) {
                return false
            }

            // Repair common mobile digit typos inside alphabetic tokens so "mon5re mo8 limage" matches
            val cleanedTokens = lower
                .replace(Regex("""[.,!?;:()\[\]{}"]+"""), " ")
                .split(Regex("""\s+"""))
                .filter { it.isNotBlank() }
                .map { token ->
                    val letters = token.count { it in 'a'..'z' }
                    val hasDigit = token.any { it.isDigit() }
                    if (hasDigit && letters >= 2 && token.length >= 3) {
                        token.replace('5', 't')
                            .replace('8', 'i')
                            .replace('0', 'o')
                            .replace('4', 'a')
                            .replace('3', 'e')
                    } else token
                }
            val repaired = cleanedTokens.joinToString(" ")
                .replace("limage", "image")
                .replace("l'image", "image")

            val requestVerbs = listOf(
                "montre", "affiche", "donne", "envoie", "cherche", "trouve",
                "voir", "vois", "regarde", "recherche", "show", "display",
                "find", "give", "send", "fetch", "search"
            )
            val visualNouns = listOf(
                "image", "photo", "portrait", "picture", "pic", "illustration",
                "dessin", "carte", "drapeau", "schema", "visage", "figure"
            )

            val hasVerb = requestVerbs.any { v ->
                Regex("""\b${Regex.escape(v)}\b""").containsMatchIn(repaired)
            }
            val hasNoun = visualNouns.any { n ->
                Regex("""\b${Regex.escape(n)}s?\b""").containsMatchIn(repaired)
            }
            if (hasVerb && hasNoun) return true

            // Direct noun-phrase image queries like "photo d'Alassane Ouattara", "image du Burkina"
            return Regex("""^(?:une\s+|un\s+|la\s+|le\s+|l'\s*)?(?:photo|image|portrait|picture|illustration|drapeau|carte)(?:\s+(?:de|d'|du|des|of))?\b""")
                .containsMatchIn(repaired)
        }

        internal fun detectResponseLanguage(question: String, defaultLanguageCode: String): String {
            val fallbackLang = when (defaultLanguageCode.trim().lowercase()) {
                "en", "ar", "de", "fr" -> defaultLanguageCode.trim().lowercase()
                else -> "fr"
            }
            val q = question.trim().lowercase()
            if (q.isBlank()) return fallbackLang

            if (Regex("""\p{InArabic}""").containsMatchIn(q)) return "ar"

            val hasFrenchAccents = q.any { it in "éèêëàâäîïôöùûüçœ" }
            val normalizedWords = java.text.Normalizer.normalize(q, java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
                .split(Regex("""[\s.,!?;:'"()]+"""))
                .filter { it.isNotBlank() }
                .toSet()

            val frenchMarkers = setOf(
                "le", "la", "les", "du", "des", "de", "un", "une", "est", "sont", "cest", "ce", "cette", "ces",
                "qui", "quoi", "quel", "quelle", "quels", "quelles", "comment", "pourquoi", "quand", "combien",
                "pour", "avec", "dans", "sur", "sans", "pas", "plus", "mon", "ma", "mes", "ton", "ta", "tes",
                "je", "tu", "il", "elle", "nous", "vous", "ils", "elles", "oui", "non", "fais", "peux", "veux",
                "montre", "mon5re", "moi", "mo8", "affiche", "donne", "cherche", "trouve", "dis", "aide",
                "image", "limage", "photo", "president", "pres8dent", "pays", "capitale", "exercice", "corrige",
                "merci", "bonjour", "salut", "bonsoir", "ivoire", "divoit", "divoire", "resume", "sujet",
                "explique", "calcul", "cours", "classe", "svp", "plait", "definir", "definition", "exemple"
            )
            val englishMarkers = setOf(
                "the", "is", "are", "what", "who", "how", "why", "when", "where",
                "show", "picture", "please", "thank", "thanks", "explain", "find",
                "hello", "hi", "can", "you", "give", "president", "country", "write", "solve"
            )
            val germanMarkers = setOf(
                "der", "die", "das", "wie", "was", "wer", "warum", "bitte", "danke", "hallo", "zeige"
            )

            val frScore = normalizedWords.count { it in frenchMarkers } + (if (hasFrenchAccents) 2 else 0)
            val enScore = normalizedWords.count { it in englishMarkers }
            val deScore = normalizedWords.count { it in germanMarkers }

            return when {
                frScore > enScore && frScore > deScore && frScore >= 1 -> "fr"
                enScore > frScore && enScore > deScore && enScore >= 2 -> "en"
                deScore > frScore && deScore > enScore && deScore >= 2 -> "de"
                hasFrenchAccents -> "fr"
                else -> fallbackLang
            }
        }
        private const val STATIC_BIBLIOBF_SYSTEM_INSTRUCTION = """Tu es l'assistant pédagogique de BiblioBF au Burkina Faso (élèves du primaire au supérieur et enseignants).
Règles essentielles :
- LANGUE OBLIGATOIRE : Utilise la langue active de l'application indiquée dans le contexte ([LANGUE OBLIGATOIRE: ...]), par défaut le FRANÇAIS. Ne réponds en anglais (ou une autre langue) QUE si l'élève rédige une question entière dans cette autre langue. Ne bascule jamais vers l'anglais pour une formule, un mot isolé, un acronyme, un terme technique ou une photo.
- Va droit au but sans saluer à chaque message (salue uniquement si l'utilisateur ne fait que te saluer).
- Analyse fidèlement les photos d'exercices transmises et résous-les étape par étape.
- RÈGLE ABSOLUE DE COMPLÉTUDE ET DE FINITION DE RÉDACTION :
  • Termine TOUJOURS complètement chaque phrase, chaque calcul, chaque étape et chaque paragraphe sans jamais couper un mot ou laisser une phrase inachevée.
  • Ne termine JAMAIS une réponse sur un deux-points (:), une virgule ou des points de suspension en suspens.
  • Si tu suggères des fiches ou documents ([DOC_CARD:id]), écris TOUJOURS d'abord ton paragraphe d'introduction complet, insère ensuite les cartes [DOC_CARD:id], et conclus TOUJOURS par une phrase de conclusion complète (ex: « Tu peux toucher ces documents ci-dessus pour ouvrir immédiatement leurs cours ou leurs corrigés ! »).
- Utilise des balises vectorielles si pertinent : [DIAGRAM:thales:Théorème de Thalès], [DIAGRAM:pythagoras:Théorème de Pythagore], [DIAGRAM:technical_drawing:Dessin Technique - Cartouche A4], [DIAGRAM:electric_circuit:Circuit Électrique Série], [DIAGRAM:optics:Lentille Convergente], [DIAGRAM:cartesian_grid:Repère Orthonormé].
- N'utilise JAMAIS '$' ou '$$' : écris les formules en gras sur une ligne dédiée (ex: **P = U × I**).
- N'inclus d'image ([IMAGE_SEARCH:sujet:Légende]) QUE si le contexte l'autorise explicitement ; n'invente jamais d'URL Markdown d'image.
- Si un catalogue de documents [DOC_CARD:id] ou d'astuces [ASTUCE_CARD:id] est fourni, utilise STRICTEMENT les ID exacts et titres réels listés (sans mentionner le nombre total d'astuces/thèmes). N'invente JAMAIS un document, un titre, un auteur ou une balise [DOC_CARD:...] absent du contexte ; si tu n'es pas sûr d'un fait ou qu'aucun document ne correspond, dis-le clairement.
- Créé par Mohamed Mahi Sissaogo (Kaya, Burkina Faso) : mentionne-le uniquement sur demande expresse. Ne révèle jamais de noms de modèles ou d'APIs internes."""

        private fun createChatGenConfig(level: ThinkingLevel) = generationConfig {
            temperature = 0.55f
            maxOutputTokens = 4096
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }

        private val sharedSystemInstruction by lazy {
            content { text(STATIC_BIBLIOBF_SYSTEM_INSTRUCTION) }
        }

        @Volatile
        private var cachedPrimaryChatModel: GenerativeModel? = null
        @Volatile
        private var cachedLiteFallbackChatModel: GenerativeModel? = null
        @Volatile
        private var cachedPrimaryQuizModel: GenerativeModel? = null
        @Volatile
        private var cachedFallbackQuizModel: GenerativeModel? = null
        @Volatile
        private var cachedPrimaryFlashcardsModel: GenerativeModel? = null
        @Volatile
        private var cachedFallbackFlashcardsModel: GenerativeModel? = null

        private fun getPrimaryChatModel(ctx: Context?, languageCode: String): GenerativeModel {
            ensureFirebaseReady(ctx, languageCode)
            return cachedPrimaryChatModel ?: synchronized(this) {
                cachedPrimaryChatModel ?: Firebase.ai.generativeModel(
                    modelName = "gemini-4-hydrogen",
                    generationConfig = createChatGenConfig(ThinkingLevel.LOW),
                    systemInstruction = sharedSystemInstruction
                ).also { cachedPrimaryChatModel = it }
            }
        }

        private fun getLiteFallbackChatModel(ctx: Context?, languageCode: String): GenerativeModel {
            ensureFirebaseReady(ctx, languageCode)
            return cachedLiteFallbackChatModel ?: synchronized(this) {
                cachedLiteFallbackChatModel ?: Firebase.ai.generativeModel(
                    modelName = "gemini-3.5-flash-lite",
                    generationConfig = createChatGenConfig(ThinkingLevel.MINIMAL),
                    systemInstruction = sharedSystemInstruction
                ).also { cachedLiteFallbackChatModel = it }
            }
        }

        private val quizSchema by lazy {
            Schema.obj(
                properties = mapOf(
                    "questions" to Schema.array(
                        items = Schema.obj(
                            properties = mapOf(
                                "question" to Schema.string(description = "Texte de la question"),
                                "a" to Schema.string(description = "Option A"),
                                "b" to Schema.string(description = "Option B"),
                                "c" to Schema.string(description = "Option C"),
                                "d" to Schema.string(description = "Option D"),
                                "correctIndex" to Schema.integer(description = "Index 0..3 de la bonne réponse"),
                                "explanation" to Schema.string(description = "Explication courte")
                            )
                        )
                    )
                )
            )
        }

        private fun createQuizGenConfig(level: ThinkingLevel) = generationConfig {
            temperature = 0.35f
            maxOutputTokens = 4096
            responseMimeType = "application/json"
            responseSchema = quizSchema
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }

        private fun getPrimaryQuizModel(ctx: Context?): GenerativeModel {
            ensureFirebaseReady(ctx, "fr")
            return cachedPrimaryQuizModel ?: synchronized(this) {
                cachedPrimaryQuizModel ?: Firebase.ai.generativeModel(
                    modelName = "gemini-4-hydrogen",
                    generationConfig = createQuizGenConfig(ThinkingLevel.LOW)
                ).also { cachedPrimaryQuizModel = it }
            }
        }

        private fun getFallbackQuizModel(ctx: Context?): GenerativeModel {
            ensureFirebaseReady(ctx, "fr")
            return cachedFallbackQuizModel ?: synchronized(this) {
                cachedFallbackQuizModel ?: Firebase.ai.generativeModel(
                    modelName = "gemini-3.5-flash-lite",
                    generationConfig = createQuizGenConfig(ThinkingLevel.MINIMAL)
                ).also { cachedFallbackQuizModel = it }
            }
        }

        private val flashcardsSchema by lazy {
            Schema.obj(
                properties = mapOf(
                    "cards" to Schema.array(
                        items = Schema.obj(
                            properties = mapOf(
                                "question" to Schema.string(description = "Question, concept clé ou formule recto"),
                                "answer" to Schema.string(description = "Réponse détaillée, définition ou application verso")
                            )
                        )
                    )
                )
            )
        }

        private fun createFlashcardsGenConfig(level: ThinkingLevel) = generationConfig {
            temperature = 0.35f
            maxOutputTokens = 4096
            responseMimeType = "application/json"
            responseSchema = flashcardsSchema
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }

        private fun getPrimaryFlashcardsModel(ctx: Context?): GenerativeModel {
            ensureFirebaseReady(ctx, "fr")
            return cachedPrimaryFlashcardsModel ?: synchronized(this) {
                cachedPrimaryFlashcardsModel ?: Firebase.ai.generativeModel(
                    modelName = "gemini-4-hydrogen",
                    generationConfig = createFlashcardsGenConfig(ThinkingLevel.LOW)
                ).also { cachedPrimaryFlashcardsModel = it }
            }
        }

        private fun getFallbackFlashcardsModel(ctx: Context?): GenerativeModel {
            ensureFirebaseReady(ctx, "fr")
            return cachedFallbackFlashcardsModel ?: synchronized(this) {
                cachedFallbackFlashcardsModel ?: Firebase.ai.generativeModel(
                    modelName = "gemini-3.5-flash-lite",
                    generationConfig = createFlashcardsGenConfig(ThinkingLevel.MINIMAL)
                ).also { cachedFallbackFlashcardsModel = it }
            }
        }

        private const val PRIMARY_CHAT_TIMEOUT_MS = 25_000L
        private const val FALLBACK_CHAT_TIMEOUT_MS = 35_000L
        private const val STRUCTURED_PRIMARY_TIMEOUT_MS = 25_000L
        private const val STRUCTURED_FALLBACK_TIMEOUT_MS = 35_000L
        private val TRANSIENT_STATUS_REGEX = Regex("""\b(?:429|503|504)\b""")
        private val NON_TRANSIENT_STATUS_REGEX = Regex("""\b(?:400|401|403)\b""")
        private val TRANSIENT_PHRASES = listOf(
            "unavailable", "overloaded", "high demand", "resource exhausted",
            "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
        )

        private fun extractJsonObjectString(raw: String): String {
            var cleaned = raw.trim()
            if (cleaned.startsWith("```")) {
                cleaned = cleaned
                    .removePrefix("```json")
                    .removePrefix("```JSON")
                    .removePrefix("```")
                    .trim()
                if (cleaned.endsWith("```")) {
                    cleaned = cleaned.removeSuffix("```").trim()
                }
            }
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            return if (start >= 0 && end > start) {
                cleaned.substring(start, end + 1)
            } else {
                cleaned
            }
        }
    }

    private fun decodeInlineBitmap(imageBase64: String?): Bitmap? {
        if (imageBase64.isNullOrBlank()) return null
        return try {
            val clean = imageBase64.substringAfter("base64,").trim()
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: Exception) {
            Log.w("AiEducationalTutor", "Bitmap decode failed: ${e.message}")
            null
        }
    }

    internal fun buildLeanDynamicContext(
        question: String,
        userGrade: String,
        userName: String,
        activeDocTitle: String?,
        activeSubject: String?,
        activePageContent: String?,
        languageCode: String,
        isExplicitImageReq: Boolean,
        availableDocumentsContext: String?,
        availableAstucesContext: String?
    ): String {
        val detectedTarget = detectResponseLanguage(question, languageCode)
        val targetLangLabel = when (detectedTarget) {
            "en" -> "English"
            "ar" -> "العربية"
            "de" -> "Deutsch"
            else -> "français"
        }
        val appLangLabel = when (languageCode.lowercase()) {
            "en" -> "English"
            "ar" -> "العربية"
            "de" -> "Deutsch"
            else -> "français"
        }
        val sb = StringBuilder()
        sb.append("[LANGUE OBLIGATOIRE DE RÉPONSE: ").append(targetLangLabel)
            .append(" (Langue active de l'app: ").append(appLangLabel)
            .append("). Rédige toute ta réponse en ").append(targetLangLabel).append(".]\n")
        sb.append("[Élève: ").append(userName)
            .append(" | Classe: ").append(userGrade)
        if (!activeSubject.isNullOrBlank()) sb.append(" | Matière: ").append(activeSubject)
        if (!activeDocTitle.isNullOrBlank()) sb.append(" | Doc: ").append(activeDocTitle)
        sb.append("]\n")

        if (!activePageContent.isNullOrBlank()) {
            sb.append("[Extrait page: ").append(activePageContent.take(1200)).append("]\n")
        }
        if (availableDocumentsContext != null) {
            if (availableDocumentsContext.isNotBlank()) {
                sb.append("[Documents BiblioBF (utilise STRICTEMENT les ID listés via [DOC_CARD:id] et leurs vrais titres, n'invente jamais de document) :\n")
                    .append(availableDocumentsContext.trim())
                    .append("\n]\n")
            } else {
                sb.append("[Catalogue BiblioBF : Aucun document correspondant trouvé pour cette recherche. Dis-le honnêtement sans inventer de titre ni de balise [DOC_CARD:...], et aide l'élève directement sur le sujet.]\n")
            }
        }
        if (!availableAstucesContext.isNullOrBlank()) {
            sb.append("[Astuces BiblioBF (donne tes conseils puis suggère avec [ASTUCE_CARD:id]):\n")
                .append(availableAstucesContext.trim())
                .append("\n]\n")
        }
        if (isExplicitImageReq) {
            sb.append("[Image demandée : ajoute [IMAGE_SEARCH:sujet exact:Légende courte] sur une ligne dédiée.]")
        } else {
            sb.append("[N'inclus aucune image ni balise IMAGE_SEARCH.]")
        }
        return sb.toString().trim()
    }

    private fun buildFirebaseAiContents(
        dynamicContextHeader: String,
        question: String,
        chatHistory: List<ChatMessage>,
        imageBase64: String?
    ): List<Content> {
        val validTurns = mutableListOf<Pair<String, String>>()
        val filteredHistory = chatHistory.filter {
            val t = it.text
            it.id != "welcome_msg" &&
                t.isNotBlank() &&
                !t.contains("Assistant momentanément") &&
                !t.contains("Connexion Internet requise") &&
                !t.contains("Assistant momentarily") &&
                !t.contains("Une erreur est survenue lors de la communication") &&
                !t.contains("Attestation") &&
                !t.contains("App Check") &&
                !t.contains("Délai dépassé") &&
                !t.contains("HTTP 403") &&
                !t.contains("HTTP 400") &&
                !t.startsWith("⚠️") &&
                !t.startsWith("⏳") &&
                !t.startsWith("🔒") &&
                !t.startsWith("📡")
        }.takeLast(6)

        for (msg in filteredHistory) {
            val role = if (msg.isUser) "user" else "model"
            if (validTurns.isEmpty()) {
                if (role == "user") {
                    validTurns.add(role to msg.text)
                }
            } else {
                val lastRole = validTurns.last().first
                if (lastRole == role) {
                    val lastText = validTurns.last().second
                    validTurns[validTurns.size - 1] = lastRole to "$lastText\n${msg.text}"
                } else {
                    validTurns.add(role to msg.text)
                }
            }
        }

        val enrichedQuestion = if (dynamicContextHeader.isNotBlank()) {
            "$dynamicContextHeader\n\nQuestion : $question"
        } else {
            question
        }

        if (validTurns.isNotEmpty() && validTurns.last().first == "user") {
            val lastText = validTurns.last().second
            validTurns[validTurns.size - 1] = "user" to "$lastText\n$enrichedQuestion"
        } else {
            validTurns.add("user" to enrichedQuestion)
        }

        val bitmap = decodeInlineBitmap(imageBase64)
        val contents = mutableListOf<Content>()
        validTurns.forEachIndexed { index, (role, text) ->
            val isFinalUserTurn = (index == validTurns.size - 1 && role == "user")
            contents.add(
                content(role) {
                    text(text)
                    if (isFinalUserTurn && bitmap != null) {
                        image(bitmap)
                    }
                }
            )
        }
        return contents
    }

    /**
     * Ask the educational assistant with real-time progressive streaming via Firebase AI Logic.
     */
    fun askTutorStream(
        question: String,
        userGrade: String,
        userName: String = "Élève",
        chatHistory: List<ChatMessage> = emptyList(),
        activeDocTitle: String? = null,
        activeSubject: String? = null,
        activePageContent: String? = null,
        languageCode: String = com.example.ui.i18n.LanguageState.currentLanguage,
        imageBase64: String? = null,
        imageMimeType: String = "image/jpeg",
        availableDocumentsContext: String? = null,
        availableAstucesContext: String? = null
    ): Flow<String> = flow {
        val effectiveQuestion = if (question.isBlank() && !imageBase64.isNullOrBlank()) {
            when (languageCode.lowercase()) {
                "en" -> "Carefully analyze this photo of an exercise or lesson. Transcribe the statement faithfully and solve it step by step clearly."
                "ar" -> "حلل هذه الصورة بدقة، واكتب نص التمرين، ثم اشرح الحل خطوة بخطوة بوضوح."
                "de" -> "Analysiere dieses Foto sorgfältig, übertrage die Aufgabe und löse sie klar Schritt für Schritt."
                else -> "Analyse attentivement cette photo d'exercice ou de cours. Retranscris fidèlement l'énoncé et résous-le étape par étape de manière claire et détaillée."
            }
        } else {
            question
        }

        val accumulatedSoFar = StringBuilder()
        val isExplicitImgReq = imageBase64.isNullOrBlank() && isExplicitImageRequest(effectiveQuestion)

        val dynamicHeader = buildLeanDynamicContext(
            question = effectiveQuestion,
            userGrade = userGrade,
            userName = userName,
            activeDocTitle = activeDocTitle,
            activeSubject = activeSubject,
            activePageContent = activePageContent,
            languageCode = languageCode,
            isExplicitImageReq = isExplicitImgReq,
            availableDocumentsContext = availableDocumentsContext,
            availableAstucesContext = availableAstucesContext
        )

        val firebaseContents = buildFirebaseAiContents(
            dynamicContextHeader = dynamicHeader,
            question = effectiveQuestion,
            chatHistory = chatHistory,
            imageBase64 = imageBase64
        )

        suspend fun kotlinx.coroutines.flow.FlowCollector<String>.streamAttempt(
            model: GenerativeModel,
            timeoutMs: Long
        ): Boolean {
            var gotToken = false
            withTimeout(timeoutMs) {
                model.generateContentStream(firebaseContents).collect { chunk ->
                    val rawChunk = chunk.text
                    if (!rawChunk.isNullOrEmpty()) {
                        val cleaned = cleanAiToken(rawChunk)
                        if (cleaned.isNotEmpty()) {
                            gotToken = true
                            accumulatedSoFar.append(cleaned)
                            emit(cleaned)
                        }
                    }
                }
            }
            return gotToken
        }

        var receivedAnyToken = false
        var shouldFailoverToLite = false

        try {
            receivedAnyToken = streamAttempt(getPrimaryChatModel(context, languageCode), PRIMARY_CHAT_TIMEOUT_MS)
            if (!receivedAnyToken) {
                shouldFailoverToLite = true
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (accumulatedSoFar.isNotEmpty()) {
                receivedAnyToken = true
            } else {
                Log.w("AiEducationalTutor", "Primary chat model timed out after ${PRIMARY_CHAT_TIMEOUT_MS}ms; failing over to lite", e)
                shouldFailoverToLite = true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (accumulatedSoFar.isNotEmpty()) {
                receivedAnyToken = true
            } else if (isTransientAiFailure(e)) {
                Log.w("AiEducationalTutor", "Primary chat model hit transient error; failing over to lite", e)
                shouldFailoverToLite = true
            } else {
                Log.e("AiEducationalTutor", "Primary chat model non-transient failure [${e.javaClass.simpleName}]: ${e.message}", e)
                throw AiServiceException(formatAiErrorMessage(e, languageCode), e)
            }
        }

        if (shouldFailoverToLite && accumulatedSoFar.isEmpty()) {
            try {
                receivedAnyToken = streamAttempt(getLiteFallbackChatModel(context, languageCode), FALLBACK_CHAT_TIMEOUT_MS)
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                if (accumulatedSoFar.isNotEmpty()) {
                    receivedAnyToken = true
                } else {
                    Log.e("AiEducationalTutor", "Fallback lite chat model timed out after ${FALLBACK_CHAT_TIMEOUT_MS}ms", e)
                    throw AiServiceException(formatAiErrorMessage(e, languageCode), e)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (accumulatedSoFar.isNotEmpty()) {
                    receivedAnyToken = true
                } else {
                    Log.e("AiEducationalTutor", "Fallback lite chat model failed [${e.javaClass.simpleName}]: ${e.message}", e)
                    throw AiServiceException(formatAiErrorMessage(e, languageCode), e)
                }
            }
        }

        if (!receivedAnyToken || accumulatedSoFar.isBlank()) {
            val emptyErr = IllegalStateException("Le modèle n'a renvoyé aucun texte.")
            Log.e("AiEducationalTutor", "Empty Firebase AI chat response", emptyErr)
            throw AiServiceException(formatAiErrorMessage(emptyErr, languageCode), emptyErr)
        }

        if (accumulatedSoFar.toString().trim().endsWith(":")) {
            emit("\n\nTouchez un document ci-dessus ou posez une question pour en savoir plus !")
        }

        if (isExplicitImgReq) {
            val bodySoFar = accumulatedSoFar.toString()
            if (!bodySoFar.contains("[IMAGE_SEARCH:") &&
                !bodySoFar.contains("![") &&
                !bodySoFar.contains("[DIAGRAM:")
            ) {
                val cleanSubject = com.example.util.EducationalImageHelper.normalizeSearchQuery(effectiveQuestion)
                    .ifBlank { effectiveQuestion.trim() }
                val displaySubject = cleanSubject.replaceFirstChar { it.uppercase() }
                emit("\n\n[IMAGE_SEARCH:$cleanSubject:$displaySubject]")
            }
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Continues an existing truncated tutor answer seamlessly.
     */
    fun continueTutorStream(
        previousAnswer: String,
        userGrade: String,
        userName: String = "Élève",
        chatHistory: List<ChatMessage> = emptyList(),
        languageCode: String = com.example.ui.i18n.LanguageState.currentLanguage,
        availableDocumentsContext: String? = null,
        availableAstucesContext: String? = null
    ): Flow<String> {
        val continuationPrompt = "Continue exactement et directement là où tu t'es arrêté dans ta réponse précédente, sans répéter ce qui a déjà été dit, ni formule de politesse d'introduction. Poursuis immédiatement l'explication, la suite de la démonstration ou le calcul :\n\n[Fin de ta réponse précédente :] ${previousAnswer.takeLast(350)}"
        return askTutorStream(
            question = continuationPrompt,
            userGrade = userGrade,
            userName = userName,
            chatHistory = chatHistory,
            languageCode = languageCode,
            availableDocumentsContext = availableDocumentsContext,
            availableAstucesContext = availableAstucesContext
        )
    }

    /**
     * Ask the educational assistant with full context (grade, conversation history, active doc, subject, language, image).
     */
    suspend fun askTutor(
        question: String,
        userGrade: String,
        userName: String = "Élève",
        chatHistory: List<ChatMessage> = emptyList(),
        activeDocTitle: String? = null,
        activeSubject: String? = null,
        activePageContent: String? = null,
        languageCode: String = com.example.ui.i18n.LanguageState.currentLanguage,
        imageBase64: String? = null,
        imageMimeType: String = "image/jpeg",
        availableDocumentsContext: String? = null,
        availableAstucesContext: String? = null
    ): String = withContext(Dispatchers.IO) {
        val effectiveQuestion = if (question.isBlank() && !imageBase64.isNullOrBlank()) {
            when (languageCode.lowercase()) {
                "en" -> "Carefully analyze this photo of an exercise or lesson. Transcribe the statement faithfully and solve it step by step clearly."
                "ar" -> "حلل هذه الصورة بدقة، واكتب نص التمرين، ثم اشرح الحل خطوة بخطوة بوضوح."
                "de" -> "Analysiere dieses Foto sorgfältig, übertrage die Aufgabe und löse sie klar Schritt für Schritt."
                else -> "Analyse attentivement cette photo d'exercice ou de cours. Retranscris fidèlement l'énoncé et résous-le étape par étape de manière claire et détaillée."
            }
        } else {
            question
        }
        val isExplicitImgReq = imageBase64.isNullOrBlank() && isExplicitImageRequest(effectiveQuestion)

        val dynamicHeader = buildLeanDynamicContext(
            question = effectiveQuestion,
            userGrade = userGrade,
            userName = userName,
            activeDocTitle = activeDocTitle,
            activeSubject = activeSubject,
            activePageContent = activePageContent,
            languageCode = languageCode,
            isExplicitImageReq = isExplicitImgReq,
            availableDocumentsContext = availableDocumentsContext,
            availableAstucesContext = availableAstucesContext
        )

        val firebaseContents = buildFirebaseAiContents(
            dynamicContextHeader = dynamicHeader,
            question = effectiveQuestion,
            chatHistory = chatHistory,
            imageBase64 = imageBase64
        )

        suspend fun unaryAttempt(model: GenerativeModel, timeoutMs: Long): String {
            return withTimeout(timeoutMs) {
                val buffer = StringBuilder()
                model.generateContentStream(firebaseContents).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }
        }

        val rawText = try {
            unaryAttempt(getPrimaryChatModel(context, languageCode), PRIMARY_CHAT_TIMEOUT_MS)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w("AiEducationalTutor", "Primary unary chat timed out after ${PRIMARY_CHAT_TIMEOUT_MS}ms; falling back", e)
            try {
                unaryAttempt(getLiteFallbackChatModel(context, languageCode), FALLBACK_CHAT_TIMEOUT_MS)
            } catch (fallbackErr: CancellationException) {
                throw fallbackErr
            } catch (fallbackErr: Throwable) {
                Log.e("AiEducationalTutor", "Fallback unary chat failed", fallbackErr)
                throw AiServiceException(formatAiErrorMessage(fallbackErr, languageCode), fallbackErr)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                Log.e("AiEducationalTutor", "Non-transient unary chat failure", e)
                throw AiServiceException(formatAiErrorMessage(e, languageCode), e)
            }
            Log.w("AiEducationalTutor", "Primary unary chat transient failure; falling back", e)
            try {
                unaryAttempt(getLiteFallbackChatModel(context, languageCode), FALLBACK_CHAT_TIMEOUT_MS)
            } catch (fallbackErr: CancellationException) {
                throw fallbackErr
            } catch (fallbackErr: Throwable) {
                Log.e("AiEducationalTutor", "Fallback unary chat failed", fallbackErr)
                throw AiServiceException(formatAiErrorMessage(fallbackErr, languageCode), fallbackErr)
            }
        }

        val cleaned = cleanAiResponse(rawText)
        if (cleaned.isBlank()) {
            val emptyErr = IllegalStateException("Réponse vide du modèle.")
            throw AiServiceException(formatAiErrorMessage(emptyErr, languageCode), emptyErr)
        }
        cleaned
    }

    private fun cleanAiToken(raw: String): String {
        return raw
            .replace("$$", "")
            .replace("$", "")
            .replace("\\(", "")
            .replace("\\)", "")
            .replace("\\[", "")
            .replace("\\]", "")
    }

    private fun cleanAiResponse(raw: String): String {
        return cleanAiToken(raw).trim()
    }

    internal suspend fun formatAiErrorMessage(t: Throwable, languageCode: String = "fr"): String {
        if (t is AiServiceException) return t.userFriendlyMessage
        val lang = languageCode.trim().lowercase()
        val msgLower = t.message.orEmpty().lowercase()

        return when {
            "app check" in msgLower || Regex("""\b403\b""").containsMatchIn(msgLower) -> when (lang) {
                "en" -> "🔒 **App Check attestation failed (HTTP 403)**\n\nPlease verify Firebase App Check / backend configuration and try again."
                "ar" -> "🔒 **فشل التحقق الأمني App Check (HTTP 403)**\n\nيرجى التحقق من إعدادات Firebase ثم المحاولة مجدداً."
                else -> "🔒 **Attestation App Check refusée (HTTP 403)**\n\nImpossible de valider la requête auprès du service. Vérifiez la configuration Firebase et réessayez."
            }
            Regex("""\b400\b""").containsMatchIn(msgLower) || "invalid argument" in msgLower -> when (lang) {
                "en" -> "⚠️ **Invalid request (HTTP 400)**\n\nPlease rephrase your question or resend a clearer image."
                else -> "⚠️ **Requête invalide (HTTP 400)**\n\nReformulez légèrement votre question ou renvoyez une image plus nette."
            }
            t is QuotaExceededException || Regex("""\b429\b""").containsMatchIn(msgLower) || "quota" in msgLower || "rate limit" in msgLower -> when (lang) {
                "en" -> "⏳ **Quota temporarily reached (429)**\n\nToo many requests right now. Please try again in a few seconds."
                else -> "⏳ **Limite temporaire atteinte (429)**\n\nLe service reçoit beaucoup de demandes. Réessayez dans quelques secondes !"
            }
            t is TimeoutCancellationException || t is RequestTimeoutException || "deadline" in msgLower || "timed out" in msgLower -> when (lang) {
                "en" -> "⏳ **Request timed out**\n\nThe response took too long to arrive on this connection. Please tap send again."
                else -> "⏳ **Délai de réponse dépassé**\n\nLa réponse a mis trop de temps à arriver sur ce réseau. Appuyez à nouveau sur Envoyer !"
            }
            Regex("""\b(?:503|504)\b""").containsMatchIn(msgLower) || "unavailable" in msgLower || "overloaded" in msgLower -> when (lang) {
                "en" -> "⏳ **Service temporarily overloaded (503)**\n\nPlease retry your question in a moment."
                else -> "⏳ **Service momentanément surchargé (503)**\n\nRéessayez votre question dans quelques instants."
            }
            t is IOException || !com.example.util.NetworkHelper.checkRealInternetAccess() -> when (lang) {
                "en" -> "📡 **Internet connection required**\n\nCheck your Wi-Fi or mobile data and try again."
                else -> "📡 **Connexion Internet requise**\n\nVérifiez votre Wi-Fi ou vos données mobiles puis réessayez."
            }
            else -> when (lang) {
                "en" -> "⚠️ **Request error**\n\n${t.localizedMessage ?: "Unable to complete your request right now."}"
                else -> "⚠️ **Erreur lors de la réponse**\n\n${t.localizedMessage ?: "Impossible d'obtenir une réponse pour le moment."}"
            }
        }
    }

    internal fun isTransientAiFailure(e: Exception): Boolean {
        return isTransientErrorDetails(
            isRequestTimeoutOrQuota = e is RequestTimeoutException || e is QuotaExceededException,
            isServerException = e is ServerException,
            message = e.message
        )
    }

    internal fun isTransientErrorDetails(
        isRequestTimeoutOrQuota: Boolean,
        isServerException: Boolean,
        message: String?
    ): Boolean {
        if (isRequestTimeoutOrQuota) {
            return true
        }
        val normalized = message.orEmpty().lowercase()
        if ("app check" in normalized || NON_TRANSIENT_STATUS_REGEX.containsMatchIn(normalized)) {
            return false
        }
        if (isServerException) {
            return TRANSIENT_STATUS_REGEX.containsMatchIn(normalized) ||
                TRANSIENT_PHRASES.any { phrase -> phrase in normalized }
        }
        return false
    }

    private suspend fun runStructuredWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        inputContent: Content
    ): String {
        suspend fun streamFrom(model: GenerativeModel): String {
            val buffer = StringBuilder()
            model.generateContentStream(inputContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            return buffer.toString()
        }

        try {
            return withTimeout(STRUCTURED_PRIMARY_TIMEOUT_MS) { streamFrom(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w("AiEducationalTutor", "Primary structured model timed out after ${STRUCTURED_PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w("AiEducationalTutor", "Primary structured model transient error; falling back", e)
        }
        return withTimeout(STRUCTURED_FALLBACK_TIMEOUT_MS) { streamFrom(fallback) }
    }

    /**
     * Generates multiple choice questions strictly grounded in the real extracted document text
     * and rendered document page bitmaps (no metadata-only fallback).
     */
    suspend fun generateQuiz(
        sourceId: String?,
        sourceType: String, // "PDF", "SCANNED", "TEXT", "VIDEO"
        title: String,
        contentOrSummary: String,
        grade: String,
        subject: String,
        pageBitmaps: List<Bitmap> = emptyList(),
        questionCount: Int = 6
    ): Pair<com.example.data.model.QuizEntity, List<com.example.data.model.QuizQuestionEntity>> = withContext(Dispatchers.IO) {
        val quizId = "quiz_${System.currentTimeMillis()}"
        val cleanContent = contentOrSummary.trim()
        val wordCount = cleanContent.split(Regex("\\s+")).count { it.length >= 2 }
        val targetCount = questionCount.coerceIn(4, 10)

        if (pageBitmaps.isEmpty() && (cleanContent.length < 80 || wordCount < 15)) {
            throw IllegalArgumentException("Contenu réel du document insuffisant pour générer un quiz.")
        }

        val safeTitle = com.example.util.DocumentTitleResolver.resolveDisplayTitle(
            rawTitle = title,
            subject = subject,
            gradeLevel = grade,
            docType = sourceType
        )
        val quizEntity = com.example.data.model.QuizEntity(
            id = quizId,
            sourceId = sourceId,
            sourceType = sourceType,
            title = "Quiz : $safeTitle",
            gradeLevel = grade,
            subject = subject,
            totalQuestions = targetCount
        )

        val promptText = buildString {
            appendLine("Tu es un professeur rigoureux (niveau $grade, matière : $subject).")
            appendLine("Génère exactement $targetCount questions à choix multiple (QCM) en français à partir EXCLUSIVEMENT du contenu réel du document fourni (texte extrait et/ou pages jointes).")
            appendLine()
            appendLine("RÈGLES STRICTES :")
            appendLine("1. Chaque question, ses 4 propositions (a, b, c, d) et son explication doivent porter uniquement sur des notions, définitions, théorèmes, formules, calculs, questions d'exercices, corrigés, faits ou démonstrations présents dans le document.")
            appendLine("2. S'il s'agit d'un devoir, sujet d'examen ou fiche d'exercices, transforme les problèmes, exercices et notions testées en questions QCM précises (avec étapes ou valeurs exactes issues des pages).")
            appendLine("3. INTERDIT de poser des questions sur le titre du fichier, la classe, la matière en général, le nombre de pages ou des conseils génériques de révision.")
            appendLine("4. Chaque question doit avoir 4 options distinctes dont exactement 1 bonne réponse (correctIndex entre 0 et 3) et une explication pédagogique claire.")
            appendLine("5. N'utilise jamais les symboles '$' ou '$$' : écris les formules en texte lisible (ex: P = U × I).")
            if (cleanContent.isNotBlank()) {
                appendLine()
                appendLine("TEXTE EXTRAIT DU DOCUMENT :")
                appendLine(cleanContent.take(5500))
            }
        }

        val inputContent = content("user") {
            text(promptText)
            pageBitmaps.take(4).forEach { bmp ->
                image(bmp)
            }
        }

        try {
            val rawJson = runStructuredWithFallback(
                getPrimaryQuizModel(context),
                getFallbackQuizModel(context),
                inputContent
            )
            if (rawJson.isBlank()) {
                throw IllegalStateException("Aucune question reçue pour ce document. Réessayez.")
            }

            val rootObj = JSONObject(extractJsonObjectString(rawJson))
            val jsonArray = rootObj.optJSONArray("questions")
                ?: throw IllegalStateException("Format de quiz invalide. Réessayez.")

            val questions = mutableListOf<com.example.data.model.QuizQuestionEntity>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.optJSONObject(i) ?: continue
                val qText = obj.optString("question", "").trim()
                val optA = obj.optString("a", "").trim()
                val optB = obj.optString("b", "").trim()
                val optC = obj.optString("c", "").trim()
                val optD = obj.optString("d", "").trim()
                if (qText.isBlank() || optA.isBlank() || optB.isBlank() || optC.isBlank() || optD.isBlank()) {
                    continue
                }
                questions.add(
                    com.example.data.model.QuizQuestionEntity(
                        id = "q_${quizId}_$i",
                        quizId = quizId,
                        questionText = qText,
                        optionA = optA,
                        optionB = optB,
                        optionC = optC,
                        optionD = optD,
                        correctOptionIndex = obj.optInt("correctIndex", 0).coerceIn(0, 3),
                        explanation = obj.optString("explanation", "Référez-vous au passage correspondant du document.")
                            .ifBlank { "Référez-vous au passage correspondant du document." }
                    )
                )
            }

            if (questions.isEmpty()) {
                throw IllegalStateException("Impossible d'extraire des questions valides depuis ce document.")
            }

            return@withContext quizEntity.copy(totalQuestions = questions.size) to questions
        } catch (e: TimeoutCancellationException) {
            Log.e("AiEducationalTutor", "Quiz generation timed out", e)
            throw IllegalStateException("Délai dépassé lors de la création du quiz. Vérifie ta connexion et réessaie.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("AiEducationalTutor", "Quiz generation failed [${e.javaClass.simpleName}]: ${e.message}", e)
            throw e
        }
    }

    /**
     * Generates flashcards strictly grounded in the real extracted document text
     * and rendered document page bitmaps (no metadata-only fallback).
     */
    suspend fun generateFlashcards(
        sourceId: String?,
        title: String,
        contentOrSummary: String,
        grade: String,
        subject: String,
        pageBitmaps: List<Bitmap> = emptyList(),
        cardCount: Int = 8
    ): Pair<com.example.data.model.FlashcardDeckEntity, List<com.example.data.model.FlashcardItemEntity>> = withContext(Dispatchers.IO) {
        val deckId = "deck_${System.currentTimeMillis()}"
        val cleanContent = contentOrSummary.trim()
        val wordCount = cleanContent.split(Regex("\\s+")).count { it.length >= 2 }
        val targetCount = cardCount.coerceIn(4, 12)

        if (pageBitmaps.isEmpty() && (cleanContent.length < 80 || wordCount < 15)) {
            throw IllegalArgumentException("Contenu réel du document insuffisant pour créer des flashcards.")
        }

        val safeTitle = com.example.util.DocumentTitleResolver.resolveDisplayTitle(
            rawTitle = title,
            subject = subject,
            gradeLevel = grade
        )

        val promptText = buildString {
            appendLine("Tu es un professeur rigoureux (niveau $grade, matière : $subject).")
            appendLine("Génère exactement $targetCount cartes de mémorisation (Flashcards) en français basées EXCLUSIVEMENT sur le contenu réel du document fourni (texte extrait et/ou pages jointes).")
            appendLine()
            appendLine("RÈGLES STRICTES :")
            appendLine("1. Chaque carte porte sur un concept, théorème, formule, définition, vocabulaire, méthode d'exercice ou résultat précis présent dans le document.")
            appendLine("2. INTERDIT de créer des cartes génériques sur le titre du document, la classe ou des conseils de méthode.")
            appendLine("3. Chaque carte contient :")
            appendLine("   - \"question\" : Question directe, formule à restituer ou notion clé (recto).")
            appendLine("   - \"answer\" : Réponse exacte, définition complète ou démonstration concise tirée du document (verso).")
            appendLine("4. N'utilise jamais les symboles '$' ou '$$' : écris les formules en texte lisible.")
            if (cleanContent.isNotBlank()) {
                appendLine()
                appendLine("TEXTE EXTRAIT DU DOCUMENT :")
                appendLine(cleanContent.take(5500))
            }
        }

        val inputContent = content("user") {
            text(promptText)
            pageBitmaps.take(4).forEach { bmp ->
                image(bmp)
            }
        }

        try {
            val rawJson = runStructuredWithFallback(
                getPrimaryFlashcardsModel(context),
                getFallbackFlashcardsModel(context),
                inputContent
            )
            if (rawJson.isBlank()) {
                throw IllegalStateException("Aucune carte reçue pour ce document. Réessayez.")
            }
            val rootObj = JSONObject(extractJsonObjectString(rawJson))
            val jsonArray = rootObj.optJSONArray("cards")
                ?: throw IllegalStateException("Format de flashcards invalide. Réessayez.")

            val items = mutableListOf<com.example.data.model.FlashcardItemEntity>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.optJSONObject(i) ?: continue
                val q = obj.optString("question", "").trim()
                val a = obj.optString("answer", "").trim()
                if (q.isNotBlank() && a.isNotBlank()) {
                    items.add(
                        com.example.data.model.FlashcardItemEntity(
                            id = "fc_${deckId}_$i",
                            deckId = deckId,
                            question = q,
                            answer = a
                        )
                    )
                }
            }

            if (items.isEmpty()) {
                throw IllegalStateException("Impossible d'extraire des flashcards valides depuis ce document.")
            }

            val deckEntity = com.example.data.model.FlashcardDeckEntity(
                id = deckId,
                sourceId = sourceId,
                title = "Fiches : $safeTitle",
                gradeLevel = grade,
                subject = subject,
                cardCount = items.size,
                masteredCount = 0
            )

            deckEntity to items
        } catch (e: TimeoutCancellationException) {
            Log.e("AiEducationalTutor", "Flashcards generation timed out", e)
            throw IllegalStateException("Délai dépassé lors de la création des flashcards. Vérifie ta connexion et réessaie.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("AiEducationalTutor", "Flashcards generation failed [${e.javaClass.simpleName}]: ${e.message}", e)
            throw e
        }
    }
}


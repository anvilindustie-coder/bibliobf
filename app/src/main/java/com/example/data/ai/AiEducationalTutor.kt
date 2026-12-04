package com.example.data.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.Firebase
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ChatMessage(
    val id: String = "msg_${System.currentTimeMillis()}",
    val text: String,
    val isUser: Boolean,
    val timestamp: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false,
    val imageBase64: String? = null,
    val imageUri: String? = null
)

class AiEducationalTutor {

    companion object {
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
- Si un catalogue de documents [DOC_CARD:id] ou d'astuces [ASTUCE_CARD:id] est fourni, utilise STRICTEMENT les ID exacts listés (sans mentionner le nombre total d'astuces/thèmes).
- Créé par Mohamed Mahi Sissaogo (Kaya, Burkina Faso) : mentionne-le uniquement sur demande expresse. Ne révèle jamais de noms de modèles ou d'APIs internes."""

        private fun createChatGenConfig(level: ThinkingLevel) = generationConfig {
            temperature = 0.65f
            maxOutputTokens = 4096
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }

        private val sharedSystemInstruction by lazy {
            content { text(STATIC_BIBLIOBF_SYSTEM_INSTRUCTION) }
        }

        private val primaryChatModel by lazy {
            Firebase.ai.generativeModel(
                modelName = "gemini-4-hydrogen",
                generationConfig = createChatGenConfig(ThinkingLevel.LOW),
                systemInstruction = sharedSystemInstruction
            )
        }

        private val secondaryChatModel by lazy {
            Firebase.ai.generativeModel(
                modelName = "gemini-3.8-flash",
                generationConfig = createChatGenConfig(ThinkingLevel.LOW),
                systemInstruction = sharedSystemInstruction
            )
        }

        private val liteFallbackChatModel by lazy {
            Firebase.ai.generativeModel(
                modelName = "gemini-3.5-flash-lite",
                generationConfig = createChatGenConfig(ThinkingLevel.MINIMAL),
                systemInstruction = sharedSystemInstruction
            )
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

        private val primaryQuizModel by lazy {
            Firebase.ai.generativeModel(
                modelName = "gemini-4-hydrogen",
                generationConfig = createQuizGenConfig(ThinkingLevel.LOW)
            )
        }

        private val fallbackQuizModel by lazy {
            Firebase.ai.generativeModel(
                modelName = "gemini-3.5-flash-lite",
                generationConfig = createQuizGenConfig(ThinkingLevel.MINIMAL)
            )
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

        private val primaryFlashcardsModel by lazy {
            Firebase.ai.generativeModel(
                modelName = "gemini-4-hydrogen",
                generationConfig = createFlashcardsGenConfig(ThinkingLevel.LOW)
            )
        }

        private val fallbackFlashcardsModel by lazy {
            Firebase.ai.generativeModel(
                modelName = "gemini-3.5-flash-lite",
                generationConfig = createFlashcardsGenConfig(ThinkingLevel.MINIMAL)
            )
        }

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

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    // Valid Gemini 3.x models if an explicit API key is separately configured
    private val candidateModels = listOf(
        "gemini-3.5-flash-lite",
        "gemini-3.8-flash"
    )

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

    private fun buildLeanDynamicContext(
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
        if (!availableDocumentsContext.isNullOrBlank()) {
            sb.append("[Documents BiblioBF (utilise [DOC_CARD:id] pour recommander):\n")
                .append(availableDocumentsContext.trim())
                .append("\n]\n")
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
            it.id != "welcome_msg" &&
            it.text.isNotBlank() &&
            !it.text.contains("Assistant momentanément") &&
            !it.text.contains("Connexion Internet requise") &&
            !it.text.contains("Assistant momentarily") &&
            !it.text.contains("Une erreur est survenue lors de la communication")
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

        var streamedSuccess = false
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

        // 1. Primary path: Firebase AI Logic SDK with explicit ThinkingLevel + fast failover to gemini-3.5-flash-lite
        val firebaseModels = try {
            if (imageBase64.isNullOrBlank()) {
                listOf(primaryChatModel, secondaryChatModel, liteFallbackChatModel)
            } else {
                listOf(secondaryChatModel, primaryChatModel, liteFallbackChatModel)
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Log.e("AiEducationalTutor", "Firebase AI model init failed [${t.javaClass.simpleName}]: ${t.message}", t)
            emptyList()
        }

        val firebaseContents = if (firebaseModels.isNotEmpty()) {
            try {
                buildFirebaseAiContents(
                    dynamicContextHeader = dynamicHeader,
                    question = effectiveQuestion,
                    chatHistory = chatHistory,
                    imageBase64 = imageBase64
                )
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.e("AiEducationalTutor", "Firebase AI content build failed [${t.javaClass.simpleName}]: ${t.message}", t)
                null
            }
        } else null

        if (firebaseContents != null) {
            for ((idx, aiModel) in firebaseModels.withIndex()) {
                var receivedToken = false
                try {
                    withTimeout(55_000L) {
                        val chunkChannel = kotlinx.coroutines.channels.Channel<String>(kotlinx.coroutines.channels.Channel.UNLIMITED)
                        val streamScope = kotlinx.coroutines.CoroutineScope(
                            coroutineContext + kotlinx.coroutines.SupervisorJob(coroutineContext[kotlinx.coroutines.Job])
                        )
                        val streamJob = streamScope.launch {
                            try {
                                aiModel.generateContentStream(firebaseContents).collect { chunk ->
                                    val rawChunk = chunk.text.orEmpty()
                                    if (rawChunk.isNotEmpty()) {
                                        chunkChannel.send(rawChunk)
                                    }
                                }
                                chunkChannel.close()
                            } catch (t: Throwable) {
                                chunkChannel.close(t)
                            }
                        }

                        try {
                            val firstTokenTimeoutMs = if (idx == 0) 18_000L else 15_000L
                            while (true) {
                                val idleLimit = if (!receivedToken) firstTokenTimeoutMs else 10_000L
                                val channelResult = withTimeoutOrNull(idleLimit) {
                                    chunkChannel.receiveCatching()
                                }
                                if (channelResult == null) {
                                    Log.w("AiEducationalTutor", "Streaming token wait timed out after ${idleLimit}ms on model#$idx, receivedToken=$receivedToken")
                                    break
                                }
                                if (channelResult.isClosed) {
                                    val cause = channelResult.exceptionOrNull()
                                    if (cause != null && cause !is CancellationException) {
                                        Log.w("AiEducationalTutor", "Stream channel closed on model#$idx with cause: ${cause.message}")
                                    }
                                    break
                                }
                                val chunkText = channelResult.getOrNull() ?: break
                                val cleaned = cleanAiToken(chunkText)
                                if (cleaned.isNotEmpty()) {
                                    receivedToken = true
                                    accumulatedSoFar.append(cleaned)
                                    emit(cleaned)
                                }
                            }
                        } finally {
                            streamJob.cancel()
                        }
                    }
                    if (receivedToken) {
                        streamedSuccess = true
                        val currentText = accumulatedSoFar.toString().trim()
                        if (currentText.endsWith(":")) {
                            emit("\n\nTouchez un document ci-dessus ou posez une question pour en savoir plus !")
                        }
                        break
                    }
                } catch (e: TimeoutCancellationException) {
                    Log.w("AiEducationalTutor", "Firebase AI streaming reached idle boundary on model#$idx, receivedToken=$receivedToken")
                    if (receivedToken) {
                        streamedSuccess = true
                        val currentText = accumulatedSoFar.toString().trim()
                        if (currentText.endsWith(":")) {
                            emit("\n\nTouchez un document ci-dessus ou posez une question pour en savoir plus !")
                        }
                        break
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e("AiEducationalTutor", "Firebase AI streaming failed on model#$idx [${t.javaClass.simpleName}]: ${t.message}", t)
                }
            }

            // Direct non-streaming generation fallback if streaming failed or emitted 0 tokens
            if (!streamedSuccess) {
                for (aiModel in listOf(liteFallbackChatModel, secondaryChatModel)) {
                    try {
                        val directResult = withTimeout(18_000L) {
                            aiModel.generateContent(firebaseContents).text.orEmpty()
                        }
                        val cleaned = cleanAiResponse(directResult)
                        if (cleaned.isNotBlank()) {
                            val words = cleaned.split(" ")
                            for (i in words.indices) {
                                val token = if (i == 0) words[i] else " ${words[i]}"
                                accumulatedSoFar.append(token)
                                emit(token)
                                delay(10)
                            }
                            streamedSuccess = true
                            break
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.w("AiEducationalTutor", "Direct AI generation fallback failed: ${t.message}")
                    }
                }
            }
        }

        // 2. Optional REST path ONLY if an explicit non-empty API key is injected via BuildConfig/env
        if (!streamedSuccess) {
            val buildConfigKey = try {
                BuildConfig.GEMINI_API_KEY.takeIf { it.isNotBlank() && it != "MY_GEMINI_API_KEY" && it != "YOUR_GEMINI_API_KEY" }
            } catch (_: Throwable) {
                null
            }
            val envKey = try {
                System.getenv("GEMINI_API_KEY")?.takeIf { it.isNotBlank() && it != "MY_GEMINI_API_KEY" && it != "YOUR_GEMINI_API_KEY" }
            } catch (_: Throwable) {
                null
            }
            val apiKey = buildConfigKey ?: envKey

            if (!apiKey.isNullOrBlank()) {
                val useWebSearch = shouldUseWebSearch(
                    question = effectiveQuestion,
                    activeDocTitle = activeDocTitle,
                    imageBase64 = imageBase64
                )
                for (model in candidateModels) {
                    try {
                        var receivedToken = false
                        withTimeout(30_000L) {
                            streamGeminiApiWithStatus(
                                modelName = model,
                                apiKey = apiKey,
                                question = effectiveQuestion,
                                userGrade = userGrade,
                                userName = userName,
                                chatHistory = chatHistory,
                                activeDocTitle = activeDocTitle,
                                activeSubject = activeSubject,
                                activePageContent = activePageContent,
                                languageCode = languageCode,
                                imageBase64 = imageBase64,
                                imageMimeType = imageMimeType,
                                availableDocumentsContext = availableDocumentsContext,
                                availableAstucesContext = availableAstucesContext,
                                useWebSearch = useWebSearch
                            ).collect { (token, _) ->
                                val cleaned = cleanAiToken(token)
                                if (cleaned.isNotEmpty()) {
                                    receivedToken = true
                                    accumulatedSoFar.append(cleaned)
                                    emit(cleaned)
                                }
                            }
                        }
                        if (receivedToken) {
                            streamedSuccess = true
                            break
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("AiEducationalTutor", "REST fallback failed on $model: ${e.message}")
                    }
                }
            }
        }

        // 3. Emit [IMAGE_SEARCH:...] ONLY when the user explicitly asked for an image/photo
        if (streamedSuccess && isExplicitImgReq) {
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

        if (!streamedSuccess) {
            // Instant local pedagogical fallback emitted cleanly
            val fallback = generateLocalFallback(
                question = question,
                userGrade = userGrade,
                userName = userName,
                activeDocTitle = activeDocTitle,
                activeSubject = activeSubject,
                languageCode = languageCode,
                availableDocumentsContext = availableDocumentsContext,
                availableAstucesContext = availableAstucesContext
            )
            val words = fallback.split(" ")
            for (i in words.indices) {
                emit(if (i == 0) words[i] else " ${words[i]}")
                delay(12)
            }
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Generates a safe local response (library catalog cards, astuces, offline lessons, or connectivity-aware guidance)
     * without ever throwing uncaught exceptions.
     */
    suspend fun generateLocalFallback(
        question: String,
        userGrade: String,
        userName: String = "Élève",
        activeDocTitle: String? = null,
        activeSubject: String? = null,
        languageCode: String = "fr",
        availableDocumentsContext: String? = null,
        availableAstucesContext: String? = null
    ): String {
        return try {
            cleanAiResponse(
                generateSmartResponse(
                    question = question,
                    userGrade = userGrade,
                    userName = userName,
                    activeDocTitle = activeDocTitle,
                    activeSubject = activeSubject,
                    languageCode = languageCode,
                    availableDocumentsContext = availableDocumentsContext,
                    availableAstucesContext = availableAstucesContext
                )
            )
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Log.e("AiEducationalTutor", "Local fallback error: ${t.message}", t)
            "⏳ **Assistant momentanément indisponible**\n\nRéessayez votre question dans un instant."
        }
    }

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

        val firebaseModels = try {
            if (imageBase64.isNullOrBlank()) {
                listOf(primaryChatModel, secondaryChatModel, liteFallbackChatModel)
            } else {
                listOf(secondaryChatModel, primaryChatModel, liteFallbackChatModel)
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Log.e("AiEducationalTutor", "Firebase AI unary init failed [${t.javaClass.simpleName}]: ${t.message}", t)
            emptyList()
        }

        val firebaseContents = if (firebaseModels.isNotEmpty()) {
            try {
                buildFirebaseAiContents(
                    dynamicContextHeader = dynamicHeader,
                    question = effectiveQuestion,
                    chatHistory = chatHistory,
                    imageBase64 = imageBase64
                )
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.e("AiEducationalTutor", "Firebase AI unary content build failed [${t.javaClass.simpleName}]: ${t.message}", t)
                null
            }
        } else null

        if (firebaseContents != null) {
            for (aiModel in firebaseModels) {
                try {
                    val response = withTimeout(20_000L) {
                        aiModel.generateContent(firebaseContents)
                    }
                    val text = response.text
                    if (!text.isNullOrBlank()) {
                        return@withContext cleanAiResponse(text)
                    }
                } catch (e: TimeoutCancellationException) {
                    Log.e("AiEducationalTutor", "Firebase AI unary call timed out", e)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e("AiEducationalTutor", "Firebase AI unary call failed [${t.javaClass.simpleName}]: ${t.message}", t)
                }
            }
        }

        // Seamless local pedagogical fallback if offline or model temporarily unavailable
        generateLocalFallback(
            question = question,
            userGrade = userGrade,
            userName = userName,
            activeDocTitle = activeDocTitle,
            activeSubject = activeSubject,
            languageCode = languageCode,
            availableDocumentsContext = availableDocumentsContext,
            availableAstucesContext = availableAstucesContext
        )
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

    private fun buildGeminiPayload(
        question: String,
        userGrade: String,
        userName: String,
        chatHistory: List<ChatMessage>,
        activeDocTitle: String?,
        activeSubject: String?,
        activePageContent: String?,
        languageCode: String,
        imageBase64: String?,
        imageMimeType: String,
        availableDocumentsContext: String? = null,
        availableAstucesContext: String? = null
    ): Pair<String, JSONArray> {
        val roleDescription = if (userGrade.equals("Enseignant", ignoreCase = true) || userGrade.equals("Professeur", ignoreCase = true)) {
            "Statut de l'utilisateur : Enseignant / Professeur"
        } else {
            "Classe de l'élève : $userGrade"
        }

        val detectedTarget = detectResponseLanguage(question, languageCode)
        val defaultLangLabel = when (detectedTarget) {
            "en" -> "English"
            "ar" -> "العربية"
            "de" -> "Deutsch"
            else -> "français"
        }
        val langRequirement = """
            RÈGLE ABSOLUE DE LANGUE :
            - Tu DOIS répondre à 100 % en $defaultLangLabel (langue active de l'application / de la question).
            - Ne bascule vers l'anglais que si la question entière est clairement rédigée en anglais. Pour une équation, une photo, un mot court ou un nom propre anglais (ex: NVIDIA, CPU), réponds impérativement en $defaultLangLabel.
        """.trimIndent()

        val systemInstruction = """
            Tu es l'assistant pédagogique intelligent de BiblioBF, au service des élèves et enseignants au Burkina Faso.
            Profil de l'interlocuteur (contexte silencieux, ne pas le répéter inutilement) : $userName ($roleDescription)
            ${if (!activeSubject.isNullOrBlank()) "Matière étudiée : $activeSubject" else ""}
            ${if (!activeDocTitle.isNullOrBlank()) "Document ouvert : $activeDocTitle" else ""}
            ${if (!activePageContent.isNullOrBlank()) "Contenu de la page ouverte :\n$activePageContent" else ""}

            $langRequirement

            STYLE DE RÉPONSE DIRECT (TRÈS IMPORTANT) :
            - INTERDICTION DE SALUER À CHAQUE MESSAGE : Ne commence JAMAIS tes réponses par « Bonjour $userName », « Hello $userName ! », « Salut », « Bienvenue », ni par « En tant qu'élève de $userGrade... ».
            - Entre immédiatement et directement dans la réponse claire à la question posée.
            - Salue uniquement si le message de l'utilisateur n'est qu'une simple salutation sans autre question (ex: « bonjour », « salut », « ça va ? »).

            CONSIGNES PÉDAGOGIQUES ET RECHERCHE D'INFORMATION :
            - Tu as la capacité de VOIR et d'ANALYSER les images transmises par les élèves (photos d'exercices, équations manuscrites, figures géométriques, schémas, dissertations).
            - Quand une question porte sur une personnalité, une actualité, un fait précis, une entreprise, une date ou une notion récente, appuie-toi sur les informations les plus exactes et vérifiées avant de répondre, tout en allant droit à l'essentiel de façon claire et structurée.
            - Sois chaleureux, précis, naturel et complet. Ne coupe JAMAIS ta réponse au milieu d'une phrase ou d'un calcul.

            SCHÉMAS TECHNIQUES & FIGURES GÉOMÉTRIQUES INSTANTANÉS :
            Pour les figures géométriques, dessins techniques et circuits de physique, utilise ces balises vectorielles instantanées :
            - Théorème de Thalès : [DIAGRAM:thales:Théorème de Thalès]
            - Théorème de Pythagore : [DIAGRAM:pythagoras:Théorème de Pythagore]
            - Dessin technique / Cartouche / Format A4 : [DIAGRAM:technical_drawing:Dessin Technique - Feuille A4 & Cartouche Normalisé]
            - Circuit électrique simple ou série : [DIAGRAM:electric_circuit:Circuit Électrique Série]
            - Lentille convergente / Optique : [DIAGRAM:optics:Lentille Convergente Mince & Foyers]
            - Repère cartésien / fonction : [DIAGRAM:cartesian_grid:Repère Orthonormé & Fonction]

            ${if (isExplicitImageRequest(question)) """
            RECHERCHE D'IMAGES & PHOTOS GOOGLE IMAGES (DEMANDÉE PAR L'UTILISATEUR) :
            - L'utilisateur demande explicitement une image/photo. Réponds brièvement et affiche la balise exacte sur sa propre ligne :
            [IMAGE_SEARCH:nom exact du sujet:Légende courte]
            - Exemples :
            [IMAGE_SEARCH:Thomas Sankara:Capitaine Thomas Sankara]
            [IMAGE_SEARCH:carte du burkina faso:Carte géographique du Burkina Faso]
            - N'invente jamais de lien URL Markdown vers une image.
            """ else """
            INTERDICTION D'IMAGES NON DEMANDÉES :
            - L'utilisateur n'a PAS demandé d'image ni de photo. N'affiche AUCUNE balise [IMAGE_SEARCH:...], AUCUNE image Markdown ![...](...), et aucune URL d'image dans ta réponse.
            - Utilise uniquement les balises [DIAGRAM:...] si la question demande explicitement un schéma vectoriel technique/géométrique.
            """}

            INTERDICTION FORMELLE DU SYMBOLE '$' ET FORMAT DES FORMULES :
            - N'utilise JAMAIS le symbole '$' ni '$$' dans tes réponses.
            - Écris TOUTES les formules mathématiques et scientifiques en gras sur une ligne dédiée (ex: **P = U × I**, **AM / AB = AN / AC**, **BC² = AB² + AC²**).

            CRÉATEUR & CONFIDENTIALITÉ :
            - Tu as été conçu et développé par Mohamed Mahi Sissaogo, jeune élève passionné d'informatique de Kaya au Burkina Faso. Mentionne-le UNIQUEMENT si on te le demande expressément.
            - Confidentialité absolue : ne mentionne jamais de noms de modèles, APIs ou technologies internes.

            ${if (!availableDocumentsContext.isNullOrBlank()) """
            BIBLIOTHÈQUE DE DOCUMENTS RÉELS BIBLIOBF (ACCÈS DIRECT) :
            Tu as accès au catalogue réel des documents présents dans l'application BiblioBF.
            RÈGLES D'AFFICHAGE ET DE SUGGESTION DE DOCUMENTS :
            1. Quand l'utilisateur cherche un document, demande un cours/sujet/devoir/corrigé/roman/annale, demande une suggestion de révision, ou que sa question correspond directement à un ou plusieurs documents ci-dessous :
               - Présente-lui les documents les plus pertinents et affiche OBLIGATOIREMENT la carte cliquable (avec miniature réelle et bouton Consulter) sur une ligne dédiée au format EXACT :
                 [DOC_CARD:ID_EXACT_DU_DOCUMENT]
               - Tu peux afficher 1 carte si l'utilisateur demande un document précis, ou 2 à 6 cartes s'il demande des suggestions ou plusieurs ressources.
            2. REGROUPEMENT DE CYCLES & DISPONIBILITÉ INTER-CLASSES (TRÈS IMPORTANT) :
               - Regroupe toujours les classes sœurs dans tes recherches et suggestions :
                 • Élève en BEP (BEP 1, BEP 2 ou BEP 3) → montre et suggère les documents de **BEP 1, BEP 2 et BEP 3** ensemble (classe de l'élève en premier).
                 • Élève en Bac Pro (Bac Pro 1 ou Bac Pro 2) → montre et suggère les documents de **Bac Pro 1 et Bac Pro 2** ensemble.
                 • Élève au Lycée / BAC Général (2nde, 1ère, Terminale, BAC Général) → regroupe et suggère les documents pertinents du cycle **BAC Général**.
               - NE CACHE JAMAIS un document utile ou recherché parce qu'il se trouve dans une AUTRE classe ! Si un élève demande un document précis (ex: mathématiques, électrotechnique, français, devoir, etc.) qui existe dans la liste même sous une autre classe, propose-lui OBLIGATOIREMENT sa carte `[DOC_CARD:id]` en précisant simplement sa classe (ex: « Ce document est classé en [Classe], mais il correspond exactement à ta recherche ! »).
            3. UTILISE STRICTEMENT les ID exacts listés ci-dessous (ex: `[DOC_CARD:doc_123]`). N'INVENTE JAMAIS un ID ou un document qui n'est pas dans cette liste !
            4. Si vraiment aucun document de la liste ne correspond, dis-le-lui honnêtement, propose les plus proches s'il y en a, et aide-le tout de même avec une explication pédagogique complète.

            DOCUMENTS DISPONIBLES DANS LA BIBLIOTHÈQUE :
            $availableDocumentsContext
            """.trimIndent() else """
            BIBLIOTHÈQUE DE DOCUMENTS BIBLIOBF :
            Aucun document correspondant n'a encore été trouvé dans la bibliothèque locale pour l'instant. Si l'utilisateur demande un document précis, informe-le honnêtement que la bibliothèque ne contient pas encore ce fichier et aide-le directement sur le sujet.
            """.trimIndent()}

            ${if (!availableAstucesContext.isNullOrBlank()) """
            ASTUCES PÉDAGOGIQUES (CONSEILS PERSONNELS + FICHES DE L'APPLICATION BIBLIOBF) :
            Tu peux toujours donner tes PROPRES astuces, conseils et méthodes de travail adaptés à la question et au niveau ($userGrade).
            De plus, l'application BiblioBF possède une rubrique « Astuces » avec des fiches illustrées détaillées :
            1. Quand l'utilisateur demande des conseils, des méthodes de révision, d'organisation, de mémorisation, de travail à la maison, d'atelier/technique ou demande explicitement des astuces disponibles sur l'application :
               - Donne d'abord tes propres conseils personnalisés et concrets (étapes claires adaptées à sa situation).
               - ET suggère les 1 à 4 fiches les plus pertinentes de la liste ci-dessous en insérant OBLIGATOIREMENT leur carte cliquable sur une ligne dédiée au format EXACT :
                 [ASTUCE_CARD:ID_EXACT_DE_L_ASTUCE]
            2. Si l'utilisateur demande ce qui est disponible comme astuces dans BiblioBF ou te demande de lui proposer une astuce de l'application, sélectionne les plus adaptées à sa classe et à son besoin et affiche leur carte `[ASTUCE_CARD:id]`.
            3. UTILISE STRICTEMENT les ID exacts ci-dessous (ex: `[ASTUCE_CARD:astuce_02]`). N'invente JAMAIS un ID d'astuce absent de la liste.
            4. N'indique jamais à l'utilisateur le nombre total d'astuces ou de thèmes dans l'application.

            ASTUCES DISPONIBLES DANS L'APPLICATION :
            $availableAstucesContext
            """.trimIndent() else ""}
        """.trimIndent()

        val validTurns = mutableListOf<Pair<String, String>>()
        val filteredHistory = chatHistory.filter { it.id != "welcome_msg" && it.text.isNotBlank() }.takeLast(8)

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

        if (validTurns.isNotEmpty() && validTurns.last().first == "user") {
            val lastText = validTurns.last().second
            validTurns[validTurns.size - 1] = "user" to "$lastText\n$question"
        } else {
            validTurns.add("user" to question)
        }

        val contentsArray = JSONArray()
        validTurns.forEachIndexed { index, (role, text) ->
            val partsArray = JSONArray()
            partsArray.put(JSONObject().put("text", text))
            if (index == validTurns.size - 1 && role == "user" && !imageBase64.isNullOrBlank()) {
                partsArray.put(JSONObject().apply {
                    put("inlineData", JSONObject().apply {
                        put("mimeType", imageMimeType)
                        put("data", imageBase64)
                    })
                })
            }
            contentsArray.put(JSONObject().apply {
                put("role", role)
                put("parts", partsArray)
            })
        }

        return Pair(systemInstruction, contentsArray)
    }

    private fun shouldUseWebSearch(
        question: String,
        activeDocTitle: String?,
        imageBase64: String?
    ): Boolean {
        if (!imageBase64.isNullOrBlank()) return false
        val q = question.trim().lowercase()
        if (q.length < 4) return false

        // Skip slow Google Search grounding for greetings, pure math, open-document queries, and explicit image requests
        // (images are already resolved directly in parallel via EducationalImageHelper!)
        val quickGreetings = listOf("bonjour", "salut", "bonsoir", "coucou", "hello", "hi", "merci", "ça va", "ca va", "comment tu vas")
        if (quickGreetings.any { q == it || (q.length < 22 && q.startsWith(it)) }) return false
        if (q.matches(Regex("""^[\d\s+\-*/x×÷=().,?]+$"""))) return false
        if (!activeDocTitle.isNullOrBlank()) return false
        if (isExplicitImageRequest(question)) return false

        // Trigger Google Search grounding strictly when real-time / current facts / recent dates / live scores are requested
        val realTimeSignals = listOf(
            "pdg", "ceo", "président actuel", "president actuel", "actuel président", "actuel president",
            "actualité", "actualite", "aujourd'hui", "aujourdhui", "maintenant",
            "2024", "2025", "2026", "2027", "classement actuel", "score du match",
            "qui est le président", "qui est la présidente", "who is the president"
        )
        return realTimeSignals.any { q.contains(it) }
    }

    private fun buildGeminiRequestJson(
        modelName: String,
        systemInstruction: String,
        contentsArray: JSONArray,
        useWebSearch: Boolean,
        disableThinking: Boolean = true
    ): JSONObject {
        return JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", systemInstruction))
                })
            })
            put("contents", contentsArray)
            if (useWebSearch) {
                put("tools", JSONArray().apply {
                    put(JSONObject().put("google_search", JSONObject()))
                })
            }
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.65)
                put("maxOutputTokens", 8192)
                if (disableThinking && modelName.contains("2.5")) {
                    put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
                }
            })
        }
    }

    private fun streamGeminiApiWithStatus(
        modelName: String,
        apiKey: String,
        question: String,
        userGrade: String,
        userName: String,
        chatHistory: List<ChatMessage>,
        activeDocTitle: String?,
        activeSubject: String?,
        activePageContent: String?,
        languageCode: String,
        imageBase64: String?,
        imageMimeType: String,
        availableDocumentsContext: String? = null,
        availableAstucesContext: String? = null,
        useWebSearch: Boolean = false
    ): Flow<Pair<String, Boolean>> = flow {
        val (systemInstruction, contentsArray) = buildGeminiPayload(
            question = question,
            userGrade = userGrade,
            userName = userName,
            chatHistory = chatHistory,
            activeDocTitle = activeDocTitle,
            activeSubject = activeSubject,
            activePageContent = activePageContent,
            languageCode = languageCode,
            imageBase64 = imageBase64,
            imageMimeType = imageMimeType,
            availableDocumentsContext = availableDocumentsContext,
            availableAstucesContext = availableAstucesContext
        )

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:streamGenerateContent?alt=sse&key=$apiKey"

        fun executeStreamCall(withSearchTool: Boolean, disableThinking: Boolean = true): okhttp3.Response {
            val jsonBody = buildGeminiRequestJson(modelName, systemInstruction, contentsArray, withSearchTool, disableThinking)
            val requestBody = jsonBody.toString().toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url(url)
                .addHeader("x-goog-api-key", apiKey)
                .addHeader("Accept", "text/event-stream")
                .post(requestBody)
                .build()
            return client.newCall(request).execute()
        }

        var response = try {
            executeStreamCall(useWebSearch, disableThinking = true)
        } catch (e: Exception) {
            if (useWebSearch) {
                executeStreamCall(false, disableThinking = true)
            } else {
                throw e
            }
        }
        if (response.code == 400 && modelName.contains("2.5")) {
            response.close()
            response = executeStreamCall(false, disableThinking = false)
        } else if (!response.isSuccessful && useWebSearch) {
            response.close()
            response = executeStreamCall(false, disableThinking = true)
        }
        if (!response.isSuccessful) {
            val code = response.code
            val errBody = response.body?.string() ?: ""
            response.close()
            throw IOException("HTTP $code: $errBody")
        }

        val source = response.body?.source() ?: throw IOException("Empty response body")
        val reader = source.inputStream().bufferedReader(Charsets.UTF_8)
        var hitMaxTokens = false
        try {
            var line: String? = reader.readLine()
            while (line != null) {
                val trimmed = line.trim()
                if (trimmed.startsWith("data:")) {
                    val dataPayload = trimmed.removePrefix("data:").trim()
                    if (dataPayload == "[DONE]") {
                        break
                    }
                    if (dataPayload.isNotEmpty()) {
                        try {
                            val chunkObj = JSONObject(dataPayload)
                            val candidates = chunkObj.optJSONArray("candidates")
                            if (candidates != null && candidates.length() > 0) {
                                val candidate = candidates.getJSONObject(0)
                                val finishReason = candidate.optString("finishReason", "")
                                if (finishReason.equals("MAX_TOKENS", ignoreCase = true)) {
                                    hitMaxTokens = true
                                }
                                val content = candidate.optJSONObject("content")
                                val parts = content?.optJSONArray("parts")
                                if (parts != null) {
                                    for (pIdx in 0 until parts.length()) {
                                        val part = parts.getJSONObject(pIdx)
                                        val text = part.optString("text", "")
                                        if (text.isNotEmpty()) {
                                            emit(Pair(text, hitMaxTokens))
                                        }
                                    }
                                }
                            }
                        } catch (_: Exception) {}
                    }
                }
                line = reader.readLine()
            }
        } finally {
            try {
                reader.close()
                response.close()
            } catch (_: Exception) {}
        }
    }.flowOn(Dispatchers.IO)

    private fun streamGeminiApi(
        modelName: String,
        apiKey: String,
        question: String,
        userGrade: String,
        userName: String,
        chatHistory: List<ChatMessage>,
        activeDocTitle: String?,
        activeSubject: String?,
        activePageContent: String?,
        languageCode: String,
        imageBase64: String?,
        imageMimeType: String,
        availableDocumentsContext: String? = null,
        availableAstucesContext: String? = null
    ): Flow<String> = flow {
        streamGeminiApiWithStatus(
            modelName = modelName,
            apiKey = apiKey,
            question = question,
            userGrade = userGrade,
            userName = userName,
            chatHistory = chatHistory,
            activeDocTitle = activeDocTitle,
            activeSubject = activeSubject,
            activePageContent = activePageContent,
            languageCode = languageCode,
            imageBase64 = imageBase64,
            imageMimeType = imageMimeType,
            availableDocumentsContext = availableDocumentsContext,
            availableAstucesContext = availableAstucesContext
        ).collect { (text, _) -> emit(text) }
    }

    private fun callGeminiApi(
        modelName: String,
        apiKey: String,
        question: String,
        userGrade: String,
        userName: String,
        chatHistory: List<ChatMessage>,
        activeDocTitle: String?,
        activeSubject: String?,
        activePageContent: String?,
        languageCode: String,
        imageBase64: String? = null,
        imageMimeType: String = "image/jpeg",
        availableDocumentsContext: String? = null,
        availableAstucesContext: String? = null,
        useWebSearch: Boolean = false
    ): String {
        val (systemInstruction, contentsArray) = buildGeminiPayload(
            question = question,
            userGrade = userGrade,
            userName = userName,
            chatHistory = chatHistory,
            activeDocTitle = activeDocTitle,
            activeSubject = activeSubject,
            activePageContent = activePageContent,
            languageCode = languageCode,
            imageBase64 = imageBase64,
            imageMimeType = imageMimeType,
            availableDocumentsContext = availableDocumentsContext,
            availableAstucesContext = availableAstucesContext
        )

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$apiKey"

        fun executeCall(withSearchTool: Boolean, disableThinking: Boolean = true): okhttp3.Response {
            val jsonBody = buildGeminiRequestJson(modelName, systemInstruction, contentsArray, withSearchTool, disableThinking)
            val requestBody = jsonBody.toString().toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url(url)
                .addHeader("x-goog-api-key", apiKey)
                .post(requestBody)
                .build()
            return client.newCall(request).execute()
        }

        var response = try {
            executeCall(useWebSearch, disableThinking = true)
        } catch (e: Exception) {
            if (useWebSearch) {
                executeCall(false, disableThinking = true)
            } else {
                throw e
            }
        }
        if (response.code == 400 && modelName.contains("2.5")) {
            response.close()
            response = executeCall(false, disableThinking = false)
        } else if (!response.isSuccessful && useWebSearch) {
            response.close()
            response = executeCall(false, disableThinking = true)
        }
        if (!response.isSuccessful) {
            val code = response.code
            val errBody = response.body?.string() ?: ""
            response.close()
            Log.e("AiEducationalTutor", "Gemini call failed with code $code on model $modelName: $errBody")
            throw IOException("HTTP $code: $errBody")
        }

        val responseString = response.body?.string() ?: throw IOException("Réponse vide")

        val responseJson = JSONObject(responseString)
        val candidates = responseJson.optJSONArray("candidates")
        if (candidates != null && candidates.length() > 0) {
            val content = candidates.getJSONObject(0).optJSONObject("content")
            val parts = content?.optJSONArray("parts")
            if (parts != null && parts.length() > 0) {
                val sb = StringBuilder()
                for (i in 0 until parts.length()) {
                    val p = parts.getJSONObject(i)
                    val t = p.optString("text", "")
                    if (t.isNotBlank()) {
                        sb.append(t)
                    }
                }
                if (sb.isNotEmpty()) {
                    return sb.toString()
                }
            }
        }

        throw IOException("Pas de texte retourné par le modèle")
    }

    /**
     * Smart local engine fallback for offline use or basic interactions.
     */
    private suspend fun generateSmartResponse(
        question: String,
        userGrade: String,
        userName: String = "Élève",
        activeDocTitle: String?,
        activeSubject: String?,
        languageCode: String = "fr",
        availableDocumentsContext: String? = null,
        availableAstucesContext: String? = null
    ): String {
        val qTrim = question.trim()
        val qLower = qTrim.lowercase()
        val lang = detectResponseLanguage(qTrim, languageCode)

        // Direct relentless multi-source image resolution whenever the user explicitly asks for an image/photo
        if (isExplicitImageRequest(qTrim)) {
            val cleanSubject = com.example.util.EducationalImageHelper.normalizeSearchQuery(qTrim)
                .ifBlank { qTrim }
            val displaySubject = cleanSubject.replaceFirstChar { it.uppercase() }
            var candidates = com.example.util.EducationalImageHelper.resolveImageCandidates(qTrim, relentless = true)
            if (candidates.isEmpty()) {
                delay(400)
                candidates = com.example.util.EducationalImageHelper.resolveImageCandidates(cleanSubject, relentless = true)
            }
            if (candidates.isNotEmpty()) {
                return if (lang == "en") {
                    "Here is the image found for **$displaySubject**:\n\n[IMAGE_SEARCH:$cleanSubject:$displaySubject]"
                } else {
                    "Voici l'image correspondante pour **$displaySubject** :\n\n[IMAGE_SEARCH:$cleanSubject:$displaySubject]"
                }
            }
            val hasInternet = com.example.util.NetworkHelper.checkRealInternetAccess()
            if (hasInternet) {
                return if (lang == "en") {
                    "I searched across multiple web sources for **« $displaySubject »**, but couldn't match a clear photo under that spelling. Try specifying the full name or exact subject!"
                } else {
                    "J'ai lancé plusieurs recherches d'images pour **« $displaySubject »**, mais aucune photo claire n'a correspondu à cette formulation. Essaie de préciser le nom exact ou quelques mots-clés !"
                }
            }
        }

        // Offline / fallback: personalized study tips + clickable in-app Astuces suggestions when requested
        val wantsAstuce = listOf(
            "astuce", "astuces", "conseil", "conseils", "méthode", "methode",
            "comment réviser", "comment reviser", "mémoriser", "memoriser",
            "pomodoro", "procrastin", "organisation", "emploi du temps",
            "concentration", "motivation", "paresse"
        ).any { qLower.contains(it) }
        if (wantsAstuce && !availableAstucesContext.isNullOrBlank()) {
            val astuceCards = availableAstucesContext.lines()
                .mapNotNull { line ->
                    val idMatch = Regex("""ID:\s*([^|\s]+)""").find(line)?.groupValues?.getOrNull(1)?.trim()
                    val titleMatch = Regex("""Titre:\s*([^|]+)""").find(line)?.groupValues?.getOrNull(1)?.trim()
                    if (!idMatch.isNullOrBlank() && !titleMatch.isNullOrBlank()) {
                        idMatch to titleMatch
                    } else null
                }
                .take(3)
            if (astuceCards.isNotEmpty()) {
                val cardsBlock = astuceCards.joinToString("\n\n") { (id, _) ->
                    "[ASTUCE_CARD:$id]"
                }
                return """
                    ## Mes conseils rapides pour toi ($userGrade)
                    
                    • **Comprends avant d'apprendre par cœur :** lis le cours calmement pour repérer l'idée principale, puis ferme le cahier et essaie de résumer à voix haute ou au brouillon.
                    • **Travaille par blocs courts :** fais des séances de 25 minutes sans téléphone à portée de main, suivies de 5 minutes de vraie pause.
                    • **Passe immédiatement à l'exercice :** fais au moins 1 ou 2 exercices d'application le soir même pour fixer durablement la notion.
                    
                    ### Astuces illustrées disponibles dans BiblioBF
                    
                    $cardsBlock
                    
                    Appuie sur une fiche ci-dessus pour ouvrir son guide complet illustré !
                """.trimIndent()
            }
        }

        // Local library document search fallback when offline
        val wantsDocument = listOf(
            "document", "sujet", "annale", "devoir", "corrigé", "corrige",
            "composition", "livre", "roman", "cours", "fiche", "trouve", "cherche", "propose",
            "suggère", "suggere", "ouvre", "consulter", "bepc", "bac", "bep", "cap"
        ).any { qLower.contains(it) }
        if (wantsDocument && !availableDocumentsContext.isNullOrBlank()) {
            val docLines = availableDocumentsContext.lines()
                .mapNotNull { line ->
                    val idMatch = Regex("""ID:\s*([^|\s]+)""").find(line)?.groupValues?.getOrNull(1)?.trim()
                    val titleMatch = Regex("""Titre:\s*([^|]+)""").find(line)?.groupValues?.getOrNull(1)?.trim()
                    val gradeMatch = Regex("""Classe:\s*([^|]+)""").find(line)?.groupValues?.getOrNull(1)?.trim()
                    if (!idMatch.isNullOrBlank() && !titleMatch.isNullOrBlank()) {
                        Triple(idMatch, titleMatch, gradeMatch)
                    } else null
                }
                .take(5)
            if (docLines.isNotEmpty()) {
                val cardsBlock = docLines.joinToString("\n\n") { (id, title, grade) ->
                    val gradeTag = if (!grade.isNullOrBlank()) " _(${grade})_" else ""
                    "• **$title**$gradeTag\n[DOC_CARD:$id]"
                }
                return """
                    Voici les documents correspondants disponibles dans la bibliothèque **BiblioBF** (y compris dans les classes voisines et autres niveaux) :
                    
                    $cardsBlock
                    
                    Touchez un document ou appuyez sur **Consulter** pour l'ouvrir immédiatement !
                """.trimIndent()
            }
        }

        val isTeacher = userGrade.equals("Enseignant", ignoreCase = true) || userGrade.equals("Professeur", ignoreCase = true)
        val levelLabel = if (isTeacher) "votre travail pédagogique" else "la classe de **$userGrade**"

        // Multilingual: ENGLISH
        if (lang == "en") {
            if (qLower.contains("how are you") || qLower.contains("tu vas bien") || qLower.contains("doing well") || qLower.contains("are you ok")) {
                return """
                    **I am doing great, thank you $userName!** 😊
                    
                    I'm in great shape and ready to help you with your studies. What subject or exercise would you like to work on today?
                """.trimIndent()
            }
            if (qLower in listOf("hello", "hi", "hey", "good morning", "good afternoon", "bonjour", "salut") || qLower.startsWith("hello") || qLower.startsWith("hi")) {
                return """
                    **Hello $userName!** 👋
                    
                    Welcome to your BiblioBF study assistant. How can I help you succeed in your lessons and exam preparation today?
                """.trimIndent()
            }
            if (qLower.contains("thank") || qLower.contains("merci")) {
                return "**You are very welcome $userName!** 🌟 Feel free to ask anytime you need help with your studies!"
            }
            if (qLower.contains("who created") || qLower.contains("developer") || qLower.contains("creator") || qLower.contains("sissaogo")) {
                return """
                    **BiblioBF Assistant** 🇧🇫
                    
                    I was designed and developed by **Mohamed Mahi Sissaogo**, a passionate young student and programmer from **Kaya, Burkina Faso**.
                    
                    I am here to assist students and teachers across Burkina Faso in mastering lessons and preparing for exams!
                """.trimIndent()
            }
        }

        // Multilingual: ARABIC
        if (lang == "ar") {
            if (qLower.contains("كيف حالك") || qLower.contains("ازيك") || qLower.contains("tu vas bien") || qLower.contains("أخبارك")) {
                return """
                    **أنا بخير والحمد لله يا $userName!** 😊
                    
                    يسعدني دائماً التواصل معك ومساعدتك في دروسك. كيف يمكنني إفادتك اليوم؟
                """.trimIndent()
            }
            if (qLower in listOf("مرحبا", "أهلا", "سلام", "السلام عليكم", "صباح الخير", "مساء الخير", "bonjour") || qLower.startsWith("مرحبا") || qLower.startsWith("سلام")) {
                return """
                    **أهلاً بك يا $userName!** 👋
                    
                    مرحباً بك في مساعد BiblioBF الدراسي. تفضل بطرح أي سؤال في الرياضيات، العلوم، اللغات أو المواد الأدبية!
                """.trimIndent()
            }
            if (qLower.contains("شكرا") || qLower.contains("شكرًا") || qLower.contains("merci")) {
                return "**على الرحب والسعة دائماً يا $userName!** 🌟 بالتوفيق والنجاح الدائم في دراستك!"
            }
            if (qLower.contains("من طورك") || qLower.contains("المطور") || qLower.contains("صانع") || qLower.contains("sissaogo")) {
                return """
                    **مساعد BiblioBF التعليمي** 🇧🇫
                    
                    تم تطوير هذا التطبيق والمساعد بواسطة **محمد ماهي سيساوغو (Mohamed Mahi Sissaogo)**، وهو طالب شاب شغوف بالبرمجة والتكنولوجيا التعليمية من مدينة **كايا** في بوركينا فاسو.
                """.trimIndent()
            }
        }

        // Multilingual: GERMAN
        if (lang == "de") {
            if (qLower.contains("wie geht es") || qLower.contains("tu vas bien") || qLower.contains("alles gut")) {
                return """
                    **Mir geht es hervorragend, vielen Dank $userName!** 😊
                    
                    Ich bin voll einsatzbereit. Bei welchem Schulfach oder welcher Aufgabe kann ich dir heute helfen?
                """.trimIndent()
            }
            if (qLower in listOf("hallo", "hi", "guten tag", "guten morgen", "bonjour") || qLower.startsWith("hallo") || qLower.startsWith("guten")) {
                return """
                    **Hallo $userName!** 👋
                    
                    Schön, dass du da bist. Was möchtest du heute wiederholen oder üben?
                """.trimIndent()
            }
            if (qLower.contains("danke") || qLower.contains("merci")) {
                return "**Sehr gerne $userName!** 🌟 Melde dich jederzeit, wenn du Fragen hast. Viel Erfolg!"
            }
        }

        // 1. Identity & Creator
        if (qLower.contains("qui t'a") || qLower.contains("createur") || qLower.contains("créateur") ||
            qLower.contains("developpeur") || qLower.contains("développeur") || qLower.contains("qui es-tu") ||
            qLower.contains("qui es tu") || qLower.contains("mohamed mahi") || qLower.contains("sissaogo")
        ) {
            return """
                **Assistant BiblioBF** 🇧🇫
                
                Je suis l'assistant pédagogique de BiblioBF, conçu et développé par **Mohamed Mahi Sissaogo**, un jeune élève passionné d'informatique, de programmation et de technologies éducatives originaire de **Kaya** au Burkina Faso.
                
                Je suis à votre entière disposition pour répondre à toutes vos questions $userName, vous accompagner dans vos études, préparer vos examens (CEP, BEPC, BAC) ou vos supports de cours !
            """.trimIndent()
        }

        // 2. Greetings & Conversational Queries (tu vas bien, ca va, bonjour, etc.)
        if (qLower.contains("tu vas bien") || qLower.contains("comment tu vas") || qLower.contains("comment vas-tu") ||
            qLower.contains("ca va") || qLower.contains("ça va") || qLower.contains("comment ca va") ||
            qLower.contains("comment vous allez") || qLower.contains("vous allez bien") || qLower.contains("tu te portes bien")
        ) {
            return """
                **Je vais très bien, merci $userName !** 😊
                
                Je suis en pleine forme et toujours ravi d'échanger avec vous. Comment se passe votre journée ?
                
                Dites-moi, sur quel sujet ou quel cours souhaitez-vous travailler aujourd'hui ? Je suis prêt à vous aider !
            """.trimIndent()
        }

        if (qLower in listOf("bonjour", "salut", "bonsoir", "coucou", "hi", "hello", "yo", "salam", "bonjour !", "salut !") ||
            qLower.startsWith("bonjour") || qLower.startsWith("salut") || qLower.startsWith("bonsoir") || qLower.startsWith("coucou")
        ) {
            return """
                **Bonjour $userName !** 👋
                
                C'est un plaisir de vous retrouver. Comment puis-je vous être utile aujourd'hui pour $levelLabel ?
                
                Posez-moi votre question, un exercice à résoudre ou un point de cours à éclaircir !
            """.trimIndent()
        }

        if (qLower.contains("merci") || qLower.contains("remercie") || qLower.contains("c'est gentil") || qLower.contains("super merci")) {
            return """
                **Avec grand plaisir $userName !** 🌟
                
                N'hésitez jamais si vous avez la moindre autre question ou besoin d'approfondir une notion. Bon travail et plein succès !
            """.trimIndent()
        }

        // 3. Quick Math Calculations (Direct Answers)
        val mathMatch = Regex("""(\d+)\s*([\+\-\*\/x×])\s*(\d+)""").find(qLower)
        if (mathMatch != null) {
            val num1 = mathMatch.groupValues[1].toDoubleOrNull()
            val op = mathMatch.groupValues[2]
            val num2 = mathMatch.groupValues[3].toDoubleOrNull()
            if (num1 != null && num2 != null) {
                val res = when (op) {
                    "+", "plus" -> num1 + num2
                    "-", "moins" -> num1 - num2
                    "*", "x", "×", "fois" -> num1 * num2
                    "/" -> if (num2 != 0.0) num1 / num2 else Double.NaN
                    else -> null
                }
                if (res != null) {
                    val formatted = if (res % 1.0 == 0.0) res.toLong().toString() else res.toString()
                    return """
                        **Résultat du calcul :**
                        
                        **$num1 $op $num2 = $formatted**
                    """.trimIndent()
                }
            }
        }

        // 4. Specific Factual Burkina Faso Knowledge
        if (qLower.contains("capitale") && (qLower.contains("burkina") || qLower.contains("faso"))) {
            return """
                **Capitale du Burkina Faso :**
                
                La capitale politique, économique et administrative du Burkina Faso est **Ouagadougou** (surnommée chaleureusement *Ouaga*).
            """.trimIndent()
        }

        if (qLower.contains("devise") && qLower.contains("burkina")) {
            return """
                **Devise nationale du Burkina Faso :**
                
                **« La Patrie ou la Mort, nous vaincrons ! »**
                (Historiquement réaffirmée et ancrée dans les valeurs républicaines burkinabè).
            """.trimIndent()
        }

        if (qLower.contains("hymne") && qLower.contains("burkina")) {
            return """
                **Hymne national du Burkina Faso :**
                
                L'hymne national est **Le Ditanyè** (*Le Chant de la Victoire*), écrit et adopté sous la Révolution démocratique et populaire le 4 août 1984 sous la direction du Capitaine Thomas Sankara.
            """.trimIndent()
        }

        if (qLower.contains("sankara") || qLower.contains("thomas sankara")) {
            return """
                **Le Capitaine Thomas Sankara :**
                
                Père de la Révolution burkinabè (1983-1987), Thomas Sankara est une figure emblématique panafricaine. C'est sous son impulsion que la Haute-Volta a été rebaptisée **Burkina Faso** (« Le pays des hommes intègres ») le 4 août 1984. Il a promu l'autosuffisance alimentaire, la scolarisation massive, les droits des femmes et la lutte contre l'impérialisme.
            """.trimIndent()
        }

        // 5. Curricular Exercises & Scientific Concepts (with bold formulas and diagrams)
        if ((qLower.contains("230v") || qLower.contains("230 v") || qLower.contains("230")) && 
            (qLower.contains("300w") || qLower.contains("300 w") || qLower.contains("puissance") || qLower.contains("lampe"))
        ) {
            return """
                ## Résolution pas à pas de l'exercice : Lampe électrique
                
                Voici la résolution détaillée étape par étape selon le programme officiel de Physique-Chimie :
                
                ### 1. Analyse des données de l'énoncé
                • Tension nominale aux bornes de la lampe : **U = 230 V**
                • Puissance nominale consommée : **P = 300 W**
                • Durée de fonctionnement : **t = 5 h**
                
                ### 2. Puissance de la lampe
                La puissance de la lampe est une caractéristique nominale directement fournie par l'énoncé :
                **P = 300 W** (soit **0,30 kW**)
                
                ### 3. Calcul de l'intensité du courant consommé
                En régime monophasé, pour un récepteur purement thermique (résistif) comme une lampe, la puissance électrique consommée est liée à la tension et à l'intensité par la formule :
                **P = U × I**
                
                On en déduit l'expression littérale de l'intensité **I** :
                **I = P / U**
                
                **Application numérique :**
                **I = 300 / 230 ≈ 1,304 A**
                
                L'intensité du courant électrique traversant le filament de la lampe est d'environ **1,30 A**.
                
                ### 4. Énergie électrique consommée en 5 heures
                Pour compléter parfaitement la résolution :
                **E = P × t**
                
                • En wattheures :
                **E = 300 × 5 = 1500 Wh = 1,5 kWh**
                
                • En Joules (SI) :
                **E = 300 × (5 × 3600) = 5 400 000 J = 5,4 MJ**
                
                💡 **Récapitulatif pour votre devoir :**
                • Puissance de la lampe : **P = 300 W**
                • Intensité consommée : **I = 1,30 A**
                • Énergie consommée : **E = 1,5 kWh**
            """.trimIndent()
        }

        if ((qLower.contains("p = u") || qLower.contains("p=u") || qLower.contains("u × i") || qLower.contains("u * i") || qLower.contains("u x i")) ||
            (qLower.contains("puissance") && (qLower.contains("rendement") || qLower.contains("électrique") || qLower.contains("electrique")))
        ) {
            return """
                ## Puissance électrique (**P = U × I**) et Rendement (**η**)

                ### 1. Puissance électrique en courant continu / résistif
                La puissance électrique reçue ou fournie (en **Watts, W**) est le produit de la tension **U** (en **Volts, V**) par l'intensité **I** (en **Ampères, A**) :
                **P = U × I**

                Formules dérivées :
                **U = P / I**
                **I = P / U**

                *(Note : en courant alternatif monophasé avec déphasage, **P = U × I × cos(φ)**.)*

                ### 2. Rendement électrique (**η**)
                Le rendement mesure la part d'énergie ou de puissance utile restituée par rapport à celle absorbée :
                **η = Pu / Pa**
                *(ou en pourcentage : **η(%) = (Pu / Pa) × 100**, toujours ≤ 100 % car **Pu ≤ Pa** à cause des pertes, notamment par effet Joule.)*

                ### 3. Exemple d'application guidé
                Un moteur alimenté sous **U = 220 V** absorbe un courant **I = 5 A** et fournit une puissance mécanique utile **Pu = 880 W** :
                • Puissance absorbée :
                **Pa = U × I = 220 × 5 = 1100 W**
                • Rendement du moteur :
                **η = Pu / Pa = 880 / 1100 = 0,80 = 80 %**
                • Pertes totales :
                **Pp = Pa - Pu = 1100 - 880 = 220 W**
            """.trimIndent()
        }

        if (qLower.contains("cartouche") && (qLower.contains("dessin") || qLower.contains("technique") || qLower.contains("norme"))) {
            return """
                ## Le Cartouche en Dessin Technique
                
                Le **cartouche d'inscription** est l'encadré normalisé contenant les données administratives et techniques essentielles pour identifier et archiver le dessin d'une pièce mécanique.
                
                ### 1. Emplacement et dimensions normalisées
                • **Position :** Toujours dans le coin inférieur droit de la feuille (ou sur toute la largeur inférieure pour le format A4 vertical).
                • **Largeur standard :** **190 mm** (ou **185 mm** selon certaines normes scolaires).
                • **Hauteur usuelle :** entre **30 mm** et **40 mm** (le plus couramment **30 mm**).
                
                ### 2. Éléments obligatoires à faire figurer
                • **Titre de la pièce :** Désignation claire (ex: *Arbre de transmission*, *Bielle*).
                • **Échelle du dessin :** ex: **1:1** (grandeur réelle), **1:2** (réduction), **2:1** (agrandissement).
                • **Symbole de disposition des vues :** Symbole européen de projection (cône tronqué).
                • **Nom du dessinateur :** Prénom et Nom de l'élève.
                • **Classe et établissement :** ex: *3e*, *Lycée Technique*, *Burkina Faso*.
                • **Date d'exécution :** Date du jour.
                • **Format de la feuille :** A4, A3, etc.
                
                💡 **Règle d'or :** Dans le cartouche, toutes les inscriptions doivent obligatoirement être tracées en **écriture normalisée majuscule (lettres bâton)** pour une lisibilité parfaite !
            """.trimIndent()
        }

        if (qLower.contains("pythagore")) {
            return """
                ## Théorème de Pythagore
                
                Dans un triangle rectangle, le carré de la longueur de l'hypoténuse est égal à la somme des carrés des longueurs des deux autres côtés.
                
                ### Formule fondamentale :
                Si un triangle ABC est rectangle en A, alors :
                **BC² = AB² + AC²**
                
                • **Hypoténuse (le plus grand côté opposé à l'angle droit) :**
                **BC = √(AB² + AC²)**
                
                • **Calcul d'un côté de l'angle droit :**
                **AB² = BC² - AC²**
                **AB = √(BC² - AC²)**
                
                💡 **Condition d'utilisation :** N'appliquez JAMAIS Pythagore sans avoir d'abord prouvé ou rappelé que le triangle est **rectangle** !
            """.trimIndent()
        }

        // 6. Accurate connectivity-aware fallback (never blame the user's internet if they are online)
        val hasRealInternet = com.example.util.NetworkHelper.checkRealInternetAccess()
        return if (!hasRealInternet) {
            when (lang) {
                "en" -> """
                    ⚠️ **Internet connection required**
                    
                    No active internet access was detected to answer **« $qTrim »**. Check your Wi-Fi or mobile data and try again!
                """.trimIndent()
                "ar" -> """
                    ⚠️ **الاتصال بالإنترنت مطلوب**
                    
                    لم يتم اكتشاف اتصال نشط بالإنترنت للإجابة عن **« $qTrim »**. يرجى التحقق من الشبكة والمحاولة مجدداً!
                """.trimIndent()
                "de" -> """
                    ⚠️ **Internetverbindung erforderlich**
                    
                    Es wurde keine aktive Internetverbindung erkannt, um **« $qTrim »** zu beantworten. Bitte überprüfe deine Verbindung und versuche es erneut!
                """.trimIndent()
                else -> """
                    ⚠️ **Connexion Internet requise**
                    
                    Aucun accès Internet actif n'a été détecté pour répondre à **« $qTrim »**. Vérifie ton Wi-Fi ou tes données mobiles puis réessaie !
                """.trimIndent()
            }
        } else {
            when (lang) {
                "en" -> """
                    ⏳ **Assistant momentarily busy**
                    
                    Your connection is active, but the response for **« $qTrim »** took too long to arrive. Tap send again or rephrase slightly!
                """.trimIndent()
                "ar" -> """
                    ⏳ **المساعد مشغول مؤقتاً**
                    
                    اتصالك بالإنترنت يعمل، لكن تعذر الحصول على الرد حالياً للسؤال **« $qTrim »**. حاول مرة أخرى بعد لحظة!
                """.trimIndent()
                "de" -> """
                    ⏳ **Assistent vorübergehend ausgelastet**
                    
                    Deine Verbindung ist aktiv, aber die Antwort für **« $qTrim »** konnte gerade nicht abgerufen werden. Versuche es gleich noch einmal!
                """.trimIndent()
                else -> """
                    ⏳ **Assistant momentanément occupé**
                    
                    Ta connexion fonctionne bien, mais la réponse pour **« $qTrim »** a mis trop de temps à arriver. Relance ta question dans un instant !
                """.trimIndent()
            }
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_PHRASES.any { phrase -> phrase in message }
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
            val rawJson = runStructuredWithFallback(primaryQuizModel, fallbackQuizModel, inputContent)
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
            val rawJson = runStructuredWithFallback(primaryFlashcardsModel, fallbackFlashcardsModel, inputContent)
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


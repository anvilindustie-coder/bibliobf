package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.util.NetworkHelper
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

class AiServiceException(
    val userFriendlyMessage: String,
    cause: Throwable? = null
) : Exception(userFriendlyMessage, cause)

class GeminiRestException(
    val httpCode: Int,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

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

        private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
        private const val FALLBACK_LITE_MODEL_NAME = "gemini-3.5-flash-lite"
        private const val SAFETY_FLASH_MODEL_NAME = "gemini-3.8-flash"
        private const val EXPRESS_PRIMARY_MODEL_NAME = "gemini-2.5-flash"
        private const val EXPRESS_LITE_MODEL_NAME = "gemini-2.5-flash-lite"
        private const val LEGACY_FLASH_MODEL_NAME = "gemini-2.0-flash"

        private const val GEMINI_DEVELOPER_REST_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
        private const val VERTEX_EXPRESS_REST_BASE_URL = "https://aiplatform.googleapis.com/v1/publishers/google/models"

        @Volatile
        private var cachedWorkingDeveloperModel: String? = null

        @Volatile
        private var cachedWorkingVertexModel: String? = null

        private val restStreamingClient: OkHttpClient by lazy {
            NetworkHelper.vpnResilientHttp11Client.newBuilder()
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(35, TimeUnit.SECONDS)
                .build()
        }

        internal fun isVertexExpressApiKey(apiKey: String): Boolean {
            return apiKey.trim().startsWith("AQ.")
        }

        internal fun buildGeminiRestEndpointUrl(apiKey: String, modelName: String): String {
            val base = if (isVertexExpressApiKey(apiKey)) {
                VERTEX_EXPRESS_REST_BASE_URL
            } else {
                GEMINI_DEVELOPER_REST_BASE_URL
            }
            return "$base/$modelName:streamGenerateContent?alt=sse"
        }

        internal fun resolveModelOrderForKey(apiKey: String): List<String> {
            val rawOrder = if (isVertexExpressApiKey(apiKey)) {
                val cached = cachedWorkingVertexModel
                listOfNotNull(
                    cached,
                    EXPRESS_PRIMARY_MODEL_NAME,
                    EXPRESS_LITE_MODEL_NAME,
                    LEGACY_FLASH_MODEL_NAME
                )
            } else {
                val cached = cachedWorkingDeveloperModel
                listOfNotNull(
                    cached,
                    PRIMARY_MODEL_NAME,
                    FALLBACK_LITE_MODEL_NAME,
                    SAFETY_FLASH_MODEL_NAME,
                    EXPRESS_PRIMARY_MODEL_NAME,
                    EXPRESS_LITE_MODEL_NAME
                )
            }
            return rawOrder.distinct()
        }

        private fun rememberWorkingModelForKey(apiKey: String, modelName: String) {
            if (isVertexExpressApiKey(apiKey)) {
                cachedWorkingVertexModel = modelName
            } else {
                cachedWorkingDeveloperModel = modelName
            }
        }

        internal fun isKeyLevelHttpFailure(httpCode: Int, message: String?): Boolean {
            if (httpCode in setOf(401, 403, 429)) return true
            if (httpCode == 400) {
                val lower = message.orEmpty().lowercase()
                return "api key" in lower ||
                    "api_key" in lower ||
                    "quota" in lower ||
                    "billing" in lower ||
                    "permission" in lower ||
                    "location is not supported" in lower
            }
            return false
        }

        internal fun resolveConfiguredGeminiApiKey(rawKey: String = BuildConfig.GEMINI_API_KEY): String? {
            return RemoteApiKeyManager.splitAndFilterKeys(rawKey).firstOrNull()
        }

        internal fun parseGeminiSseDataPayload(jsonPayload: String): String {
            val trimmed = jsonPayload.trim()
            if (trimmed.isBlank() || trimmed == "[DONE]") return ""
            val obj = JSONObject(trimmed)
            val errObj = obj.optJSONObject("error")
            if (errObj != null) {
                val code = errObj.optInt("code", 500)
                val msg = errObj.optString("message", "Erreur de l'API Gemini")
                throw GeminiRestException(code, "HTTP $code $msg")
            }
            val candidates = obj.optJSONArray("candidates") ?: return ""
            if (candidates.length() == 0) return ""
            val content = candidates.optJSONObject(0)?.optJSONObject("content") ?: return ""
            val parts = content.optJSONArray("parts") ?: return ""
            val out = StringBuilder()
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                val text = part.optString("text", "")
                if (text.isNotEmpty()) {
                    out.append(text)
                }
            }
            return out.toString()
        }

        private fun buildRestQuizSchemaJson(): JSONObject = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("questions", JSONObject().apply {
                    put("type", "ARRAY")
                    put("items", JSONObject().apply {
                        put("type", "OBJECT")
                        put("properties", JSONObject().apply {
                            put("question", JSONObject().put("type", "STRING").put("description", "Texte de la question"))
                            put("a", JSONObject().put("type", "STRING").put("description", "Option A"))
                            put("b", JSONObject().put("type", "STRING").put("description", "Option B"))
                            put("c", JSONObject().put("type", "STRING").put("description", "Option C"))
                            put("d", JSONObject().put("type", "STRING").put("description", "Option D"))
                            put("correctIndex", JSONObject().put("type", "INTEGER").put("description", "Index 0..3 de la bonne réponse"))
                            put("explanation", JSONObject().put("type", "STRING").put("description", "Explication courte"))
                        })
                        put("required", JSONArray(listOf("question", "a", "b", "c", "d", "correctIndex", "explanation")))
                    })
                })
            })
            put("required", JSONArray(listOf("questions")))
        }

        private fun buildRestFlashcardsSchemaJson(): JSONObject = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("cards", JSONObject().apply {
                    put("type", "ARRAY")
                    put("items", JSONObject().apply {
                        put("type", "OBJECT")
                        put("properties", JSONObject().apply {
                            put("question", JSONObject().put("type", "STRING").put("description", "Question, concept clé ou formule recto"))
                            put("answer", JSONObject().put("type", "STRING").put("description", "Réponse détaillée, définition ou application verso"))
                        })
                        put("required", JSONArray(listOf("question", "answer")))
                    })
                })
            })
            put("required", JSONArray(listOf("cards")))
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

    private fun buildNormalizedChatTurns(
        dynamicContextHeader: String,
        question: String,
        chatHistory: List<ChatMessage>
    ): List<Pair<String, String>> {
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
                !t.contains("Clé API Gemini") &&
                !t.contains("Délai dépassé") &&
                !t.contains("HTTP 403") &&
                !t.contains("HTTP 401") &&
                !t.contains("HTTP 400") &&
                !t.startsWith("⚠️") &&
                !t.startsWith("⏳") &&
                !t.startsWith("🔒") &&
                !t.startsWith("🔑") &&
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
        return validTurns
    }

    private fun buildFirebaseAiContents(
        dynamicContextHeader: String,
        question: String,
        chatHistory: List<ChatMessage>,
        imageBase64: String?
    ): List<Content> {
        val validTurns = buildNormalizedChatTurns(dynamicContextHeader, question, chatHistory)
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

    private fun applyModelAwareThinkingConfig(
        generationConfig: JSONObject,
        modelName: String,
        thinkingLevel: String,
        omitThinkingConfig: Boolean
    ) {
        if (omitThinkingConfig) return
        when {
            modelName.startsWith("gemini-2.5") -> {
                val budget = if (thinkingLevel.equals("minimal", ignoreCase = true)) 0 else 512
                generationConfig.put("thinkingConfig", JSONObject().put("thinkingBudget", budget))
            }
            modelName.startsWith("gemini-2.0") -> {
                // Gemini 2.0 does not use thinkingConfig
            }
            else -> {
                generationConfig.put("thinkingConfig", JSONObject().put("thinkingLevel", thinkingLevel.lowercase()))
            }
        }
    }

    internal fun buildGeminiRestChatRequestJson(
        dynamicContextHeader: String,
        question: String,
        chatHistory: List<ChatMessage>,
        imageBase64: String?,
        imageMimeType: String = "image/jpeg",
        thinkingLevel: String = "low",
        omitThinkingConfig: Boolean = false,
        modelName: String = PRIMARY_MODEL_NAME
    ): JSONObject {
        val validTurns = buildNormalizedChatTurns(dynamicContextHeader, question, chatHistory)
        val cleanImageData = imageBase64
            ?.substringAfter("base64,")
            ?.replace("\n", "")
            ?.replace("\r", "")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
        val safeMime = imageMimeType.trim().ifBlank { "image/jpeg" }

        val contentsArray = JSONArray()
        validTurns.forEachIndexed { index, (role, text) ->
            val isFinalUserTurn = (index == validTurns.size - 1 && role == "user")
            val partsArray = JSONArray().apply {
                put(JSONObject().put("text", text))
                if (isFinalUserTurn && cleanImageData != null) {
                    put(
                        JSONObject().put(
                            "inlineData",
                            JSONObject()
                                .put("mimeType", safeMime)
                                .put("data", cleanImageData)
                        )
                    )
                }
            }
            contentsArray.put(
                JSONObject()
                    .put("role", role)
                    .put("parts", partsArray)
            )
        }

        val generationConfig = JSONObject()
            .put("temperature", 0.55)
            .put("maxOutputTokens", 4096)
        applyModelAwareThinkingConfig(generationConfig, modelName, thinkingLevel, omitThinkingConfig)

        val systemInstruction = JSONObject().put(
            "parts",
            JSONArray().put(JSONObject().put("text", STATIC_BIBLIOBF_SYSTEM_INSTRUCTION))
        )

        return JSONObject()
            .put("systemInstruction", systemInstruction)
            .put("contents", contentsArray)
            .put("generationConfig", generationConfig)
    }

    private fun encodeBitmapForRest(bitmap: Bitmap): String {
        val maxDim = maxOf(bitmap.width, bitmap.height)
        val scaled = if (maxDim > 1280 && bitmap.width > 0 && bitmap.height > 0) {
            val ratio = 1280f / maxDim.toFloat()
            val targetW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
            val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        } else {
            bitmap
        }
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 80, baos)
        if (scaled !== bitmap) {
            scaled.recycle()
        }
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    private fun buildGeminiRestStructuredRequestJson(
        promptText: String,
        pageBitmaps: List<Bitmap>,
        responseSchemaJson: JSONObject,
        thinkingLevel: String,
        omitThinkingConfig: Boolean = false,
        modelName: String = PRIMARY_MODEL_NAME
    ): JSONObject {
        val partsArray = JSONArray().apply {
            put(JSONObject().put("text", promptText))
            pageBitmaps.take(4).forEach { bmp ->
                val encoded = encodeBitmapForRest(bmp)
                if (encoded.isNotBlank()) {
                    put(
                        JSONObject().put(
                            "inlineData",
                            JSONObject()
                                .put("mimeType", "image/jpeg")
                                .put("data", encoded)
                        )
                    )
                }
            }
        }
        val contentsArray = JSONArray().put(
            JSONObject()
                .put("role", "user")
                .put("parts", partsArray)
        )
        val generationConfig = JSONObject()
            .put("temperature", 0.35)
            .put("maxOutputTokens", 4096)
            .put("responseMimeType", "application/json")
            .put("responseSchema", responseSchemaJson)
        applyModelAwareThinkingConfig(generationConfig, modelName, thinkingLevel, omitThinkingConfig)

        return JSONObject()
            .put("contents", contentsArray)
            .put("generationConfig", generationConfig)
    }

    private suspend fun streamGeminiRest(
        apiKey: String,
        modelName: String,
        requestJson: JSONObject,
        timeoutMs: Long,
        onChunk: suspend (String) -> Unit
    ): Boolean {
        val cleanKey = apiKey.trim()
        val url = buildGeminiRestEndpointUrl(cleanKey, modelName)
        val body = requestJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(url)
            .post(body)
            .header("x-goog-api-key", cleanKey)
            .header("Accept", "text/event-stream")
            .build()

        return withTimeout(timeoutMs) {
            val call = restStreamingClient.newCall(request)
            var gotText = false
            try {
                call.execute().use { response ->
                    val respBody = response.body
                    if (!response.isSuccessful || respBody == null) {
                        val rawErr = respBody?.string().orEmpty()
                        val apiMessage = runCatching {
                            JSONObject(rawErr).optJSONObject("error")?.optString("message", "").orEmpty()
                        }.getOrDefault("")
                        val detail = apiMessage.ifBlank { rawErr.take(240).ifBlank { response.message } }
                        throw GeminiRestException(response.code, "HTTP ${response.code} $detail")
                    }

                    val eventBuffer = StringBuilder()
                    respBody.charStream().buffered().use { reader ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val line = reader.readLine() ?: break
                            when {
                                line.startsWith("data:") -> {
                                    if (eventBuffer.isNotEmpty()) eventBuffer.append('\n')
                                    eventBuffer.append(line.removePrefix("data:").trimStart())
                                }
                                line.isBlank() -> {
                                    if (eventBuffer.isNotEmpty()) {
                                        val payload = eventBuffer.toString()
                                        eventBuffer.setLength(0)
                                        val delta = parseGeminiSseDataPayload(payload)
                                        if (delta.isNotEmpty()) {
                                            gotText = true
                                            onChunk(delta)
                                        }
                                    }
                                }
                            }
                        }
                        if (eventBuffer.isNotEmpty()) {
                            val delta = parseGeminiSseDataPayload(eventBuffer.toString())
                            if (delta.isNotEmpty()) {
                                gotText = true
                                onChunk(delta)
                            }
                        }
                    }
                }
            } finally {
                call.cancel()
            }
            gotText
        }
    }

    /**
     * Ask the educational assistant with real-time progressive streaming.
     * Uses direct Gemini Developer REST API whenever GEMINI_API_KEY is configured (works on cloned
     * APKs and physical devices without Firebase App Check), falling back to Firebase AI Logic otherwise.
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

        var receivedAnyToken = false
        val effectiveCtx = context ?: appContext
        RemoteApiKeyManager.prefetchIfNeeded(effectiveCtx)

        suspend fun emitCleanRestDelta(rawChunk: String) {
            val cleaned = cleanAiToken(rawChunk)
            if (cleaned.isNotEmpty()) {
                accumulatedSoFar.append(cleaned)
                emit(cleaned)
            }
        }

        suspend fun tryKeyPoolForChat(keys: List<String>, triedKeys: MutableSet<String>): Exception? {
            var lastErr: Exception? = null
            for (apiKey in keys) {
                if (!triedKeys.add(apiKey)) continue
                val modelsToTry = resolveModelOrderForKey(apiKey)
                for ((idx, modelName) in modelsToTry.withIndex()) {
                    val isFirstModel = idx == 0
                    val timeoutMs = if (isFirstModel) PRIMARY_CHAT_TIMEOUT_MS else FALLBACK_CHAT_TIMEOUT_MS
                    val thinkingLevel = if (isFirstModel) "low" else "minimal"
                    var omitThinking = false
                    var modelSucceeded = false
                    var shouldSwitchKey = false
                    var shouldStopAll = false

                    while (true) {
                        val payload = buildGeminiRestChatRequestJson(
                            dynamicContextHeader = dynamicHeader,
                            question = effectiveQuestion,
                            chatHistory = chatHistory,
                            imageBase64 = imageBase64,
                            imageMimeType = imageMimeType,
                            thinkingLevel = thinkingLevel,
                            omitThinkingConfig = omitThinking,
                            modelName = modelName
                        )
                        try {
                            val got = streamGeminiRest(
                                apiKey = apiKey,
                                modelName = modelName,
                                requestJson = payload,
                                timeoutMs = timeoutMs,
                                onChunk = ::emitCleanRestDelta
                            )
                            if (got || accumulatedSoFar.isNotEmpty()) {
                                receivedAnyToken = true
                                modelSucceeded = true
                                RemoteApiKeyManager.markKeySucceeded(apiKey)
                                rememberWorkingModelForKey(apiKey, modelName)
                            }
                            break
                        } catch (e: TimeoutCancellationException) {
                            currentCoroutineContext().ensureActive()
                            if (accumulatedSoFar.isNotEmpty()) {
                                receivedAnyToken = true
                                modelSucceeded = true
                            } else {
                                lastErr = e
                                Log.w("AiEducationalTutor", "REST chat timeout on $modelName", e)
                            }
                            break
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (accumulatedSoFar.isNotEmpty()) {
                                receivedAnyToken = true
                                modelSucceeded = true
                                break
                            }
                            lastErr = e
                            if (e is GeminiRestException) {
                                when {
                                    e.httpCode == 400 && !omitThinking &&
                                        e.message.orEmpty().lowercase().contains("thinking") -> {
                                        omitThinking = true
                                        continue
                                    }
                                    isKeyLevelHttpFailure(e.httpCode, e.message) -> {
                                        val codeToRecord = if (e.httpCode == 429) 429 else 403
                                        RemoteApiKeyManager.markKeyFailed(effectiveCtx, apiKey, codeToRecord)
                                        shouldSwitchKey = true
                                    }
                                    e.httpCode == 404 || isTransientAiFailure(e) -> {
                                        Log.w("AiEducationalTutor", "Model $modelName unavailable (HTTP ${e.httpCode}), trying next model")
                                    }
                                    else -> {
                                        shouldStopAll = true
                                    }
                                }
                            } else if (!isTransientAiFailure(e)) {
                                shouldStopAll = true
                            }
                            break
                        }
                    }

                    if (modelSucceeded || shouldSwitchKey || shouldStopAll) {
                        if (modelSucceeded) return null
                        if (shouldStopAll) throw AiServiceException(formatAiErrorMessage(lastErr!!, languageCode), lastErr)
                        break // Move immediately to next API key in pool
                    }
                }
            }
            return lastErr
        }

        val triedKeys = mutableSetOf<String>()
        var initialKeys = RemoteApiKeyManager.getOrderedCandidateKeys(effectiveCtx)
        if (initialKeys.isEmpty() && effectiveCtx != null) {
            initialKeys = RemoteApiKeyManager.forceRefreshNow(effectiveCtx)
        }

        var lastRestError = tryKeyPoolForChat(initialKeys, triedKeys)

        // If every cached key failed (e.g. key rotated on GitHub/Firestore), do one quick live fetch & retry
        if (!receivedAnyToken && accumulatedSoFar.isEmpty() && effectiveCtx != null) {
            val freshKeys = RemoteApiKeyManager.forceRefreshNow(effectiveCtx)
                .filter { it !in triedKeys }
            if (freshKeys.isNotEmpty()) {
                lastRestError = tryKeyPoolForChat(freshKeys, triedKeys)
            }
        }

        if (!receivedAnyToken && accumulatedSoFar.isEmpty()) {
            if (BuildConfig.DEBUG) {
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

                var shouldFailoverToLite = false

                try {
                    receivedAnyToken = streamAttempt(getPrimaryChatModel(context, languageCode), PRIMARY_CHAT_TIMEOUT_MS)
                    if (!receivedAnyToken) shouldFailoverToLite = true
                } catch (e: TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    if (accumulatedSoFar.isNotEmpty()) {
                        receivedAnyToken = true
                    } else {
                        shouldFailoverToLite = true
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (accumulatedSoFar.isNotEmpty()) {
                        receivedAnyToken = true
                    } else if (isTransientAiFailure(e)) {
                        shouldFailoverToLite = true
                    } else {
                        val effectiveErr = lastRestError ?: e
                        throw AiServiceException(formatAiErrorMessage(effectiveErr, languageCode), effectiveErr)
                    }
                }

                if (shouldFailoverToLite && accumulatedSoFar.isEmpty()) {
                    try {
                        receivedAnyToken = streamAttempt(getLiteFallbackChatModel(context, languageCode), FALLBACK_CHAT_TIMEOUT_MS)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (accumulatedSoFar.isNotEmpty()) {
                            receivedAnyToken = true
                        } else {
                            val effectiveErr = lastRestError ?: e
                            throw AiServiceException(formatAiErrorMessage(effectiveErr, languageCode), effectiveErr)
                        }
                    }
                }
            } else {
                val err = lastRestError ?: IllegalStateException("Aucune clé API Gemini valide n'est configurée.")
                throw AiServiceException(formatAiErrorMessage(err, languageCode), err)
            }
        }

        if (!receivedAnyToken || accumulatedSoFar.isBlank()) {
            val emptyErr = IllegalStateException("Le modèle n'a renvoyé aucun texte.")
            Log.e("AiEducationalTutor", "Empty AI chat response", emptyErr)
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
        val buffer = StringBuilder()
        askTutorStream(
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
        ).collect { chunk ->
            buffer.append(chunk)
        }
        val cleaned = cleanAiResponse(buffer.toString())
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

        if (t is GeminiRestException && (t.httpCode == 401 || t.httpCode == 403)) {
            return when (lang) {
                "en" -> "🔑 **Gemini API key rejected (HTTP ${t.httpCode})**\n\nUpdate your keys in GitHub (`api-keys.json`), Firestore (`ai_config`), or `BIBLIOBF_GEMINI_KEY` in Secrets (supports both `AIza...` and Vertex Express `AQ....` keys)."
                "ar" -> "🔑 **تم رفض مفتاح Gemini API (HTTP ${t.httpCode})**\n\nيرجى تحديث المفاتيح في GitHub أو Firestore أو `BIBLIOBF_GEMINI_KEY` ثم إعادة المحاولة."
                else -> "🔑 **Clé API Gemini refusée (HTTP ${t.httpCode})**\n\nMettez à jour votre clé dans GitHub (`api-keys.json`), dans l'espace Admin Cloud ou dans `BIBLIOBF_GEMINI_KEY` / `GEMINI_API_KEY` (les clés `AIza...` et Vertex Express `AQ....` sont toutes deux prises en charge)."
            }
        }

        return when {
            "app check" in msgLower || Regex("""\b403\b""").containsMatchIn(msgLower) -> {
                val missingKeyHint = if (resolveConfiguredGeminiApiKey() == null) {
                    when (lang) {
                        "en" -> "\n\nTip: Set `BIBLIOBF_GEMINI_KEY` in Secrets so the assistant also works on cloned APKs and physical phones."
                        else -> "\n\nConseil : configurez `BIBLIOBF_GEMINI_KEY` dans le panneau Secrets afin que l'assistant fonctionne aussi sur téléphone et APK cloné."
                    }
                } else ""
                when (lang) {
                    "en" -> "🔒 **App Check attestation failed (HTTP 403)**\n\nPlease verify Firebase App Check / backend configuration and try again.$missingKeyHint"
                    "ar" -> "🔒 **فشل التحقق الأمني App Check (HTTP 403)**\n\nيرجى التحقق من إعدادات Firebase ثم المحاولة مجدداً."
                    else -> "🔒 **Attestation App Check refusée (HTTP 403)**\n\nImpossible de valider la requête auprès du service. Vérifiez la configuration Firebase et réessayez.$missingKeyHint"
                }
            }
            Regex("""\b401\b""").containsMatchIn(msgLower) -> when (lang) {
                "en" -> "🔑 **Unauthorized API key (HTTP 401)**\n\nCheck `BIBLIOBF_GEMINI_KEY` / `GEMINI_API_KEY` in Secrets."
                else -> "🔑 **Clé API non autorisée (HTTP 401)**\n\nVérifiez votre clé `BIBLIOBF_GEMINI_KEY` dans le panneau Secrets."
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
        if (e is GeminiRestException) {
            if (e.httpCode in setOf(400, 401, 403, 404)) return false
            if (e.httpCode in setOf(429, 503, 504)) return true
        }
        return isTransientErrorDetails(
            isRequestTimeoutOrQuota = e is RequestTimeoutException || e is QuotaExceededException,
            isServerException = e is ServerException || e is GeminiRestException,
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
        promptText: String,
        pageBitmaps: List<Bitmap>,
        responseSchemaJson: JSONObject,
        firebasePrimary: () -> GenerativeModel,
        firebaseFallback: () -> GenerativeModel,
        firebaseInputContent: Content
    ): String {
        val effectiveCtx = context ?: appContext
        RemoteApiKeyManager.prefetchIfNeeded(effectiveCtx)

        suspend fun tryKeyPoolStructured(
            keys: List<String>,
            triedKeys: MutableSet<String>
        ): Pair<String?, Exception?> {
            var lastErr: Exception? = null
            for (apiKey in keys) {
                if (!triedKeys.add(apiKey)) continue
                val modelsToTry = resolveModelOrderForKey(apiKey)
                for ((idx, modelName) in modelsToTry.withIndex()) {
                    val isFirstModel = idx == 0
                    val timeoutMs = if (isFirstModel) STRUCTURED_PRIMARY_TIMEOUT_MS else STRUCTURED_FALLBACK_TIMEOUT_MS
                    val thinkingLevel = if (isFirstModel) "low" else "minimal"
                    var omitThinking = false
                    var shouldSwitchKey = false
                    var shouldStopAll = false

                    while (true) {
                        val payload = buildGeminiRestStructuredRequestJson(
                            promptText = promptText,
                            pageBitmaps = pageBitmaps,
                            responseSchemaJson = responseSchemaJson,
                            thinkingLevel = thinkingLevel,
                            omitThinkingConfig = omitThinking,
                            modelName = modelName
                        )
                        val out = StringBuilder()
                        try {
                            streamGeminiRest(
                                apiKey = apiKey,
                                modelName = modelName,
                                requestJson = payload,
                                timeoutMs = timeoutMs,
                                onChunk = { delta -> out.append(delta) }
                            )
                            val result = out.toString()
                            if (result.isNotBlank()) {
                                RemoteApiKeyManager.markKeySucceeded(apiKey)
                                rememberWorkingModelForKey(apiKey, modelName)
                                return result to null
                            }
                            break
                        } catch (e: TimeoutCancellationException) {
                            currentCoroutineContext().ensureActive()
                            lastErr = e
                            break
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            lastErr = e
                            if (e is GeminiRestException) {
                                when {
                                    e.httpCode == 400 && !omitThinking &&
                                        e.message.orEmpty().lowercase().contains("thinking") -> {
                                        omitThinking = true
                                        continue
                                    }
                                    isKeyLevelHttpFailure(e.httpCode, e.message) -> {
                                        val codeToRecord = if (e.httpCode == 429) 429 else 403
                                        RemoteApiKeyManager.markKeyFailed(effectiveCtx, apiKey, codeToRecord)
                                        shouldSwitchKey = true
                                    }
                                    e.httpCode == 404 || isTransientAiFailure(e) -> {
                                        // try next model
                                    }
                                    else -> {
                                        shouldStopAll = true
                                    }
                                }
                            } else if (!isTransientAiFailure(e)) {
                                shouldStopAll = true
                            }
                            break
                        }
                    }

                    if (shouldStopAll) {
                        throw AiServiceException(formatAiErrorMessage(lastErr!!, "fr"), lastErr)
                    }
                    if (shouldSwitchKey) break
                }
            }
            return null to lastErr
        }

        val triedKeys = mutableSetOf<String>()
        var initialKeys = RemoteApiKeyManager.getOrderedCandidateKeys(effectiveCtx)
        if (initialKeys.isEmpty() && effectiveCtx != null) {
            initialKeys = RemoteApiKeyManager.forceRefreshNow(effectiveCtx)
        }

        val (firstResult, firstErr) = tryKeyPoolStructured(initialKeys, triedKeys)
        if (!firstResult.isNullOrBlank()) return firstResult

        var finalErr = firstErr
        if (effectiveCtx != null) {
            val refreshed = RemoteApiKeyManager.forceRefreshNow(effectiveCtx)
                .filter { it !in triedKeys }
            if (refreshed.isNotEmpty()) {
                val (secondResult, secondErr) = tryKeyPoolStructured(refreshed, triedKeys)
                if (!secondResult.isNullOrBlank()) return secondResult
                if (secondErr != null) finalErr = secondErr
            }
        }

        if (!BuildConfig.DEBUG) {
            val err = finalErr ?: IllegalStateException("Aucune clé API Gemini valide n'est configurée.")
            throw AiServiceException(formatAiErrorMessage(err, "fr"), err)
        }

        suspend fun streamFrom(model: GenerativeModel): String {
            val buffer = StringBuilder()
            model.generateContentStream(firebaseInputContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            return buffer.toString()
        }

        try {
            return withTimeout(STRUCTURED_PRIMARY_TIMEOUT_MS) { streamFrom(firebasePrimary()) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w("AiEducationalTutor", "Primary structured model timed out after ${STRUCTURED_PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                val effectiveErr = finalErr ?: e
                throw AiServiceException(formatAiErrorMessage(effectiveErr, "fr"), effectiveErr)
            }
            Log.w("AiEducationalTutor", "Primary structured model transient error; falling back", e)
        }
        return try {
            withTimeout(STRUCTURED_FALLBACK_TIMEOUT_MS) { streamFrom(firebaseFallback()) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val effectiveErr = finalErr ?: e
            throw AiServiceException(formatAiErrorMessage(effectiveErr, "fr"), effectiveErr)
        }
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
                promptText = promptText,
                pageBitmaps = pageBitmaps,
                responseSchemaJson = buildRestQuizSchemaJson(),
                firebasePrimary = { getPrimaryQuizModel(context) },
                firebaseFallback = { getFallbackQuizModel(context) },
                firebaseInputContent = inputContent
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
                promptText = promptText,
                pageBitmaps = pageBitmaps,
                responseSchemaJson = buildRestFlashcardsSchemaJson(),
                firebasePrimary = { getPrimaryFlashcardsModel(context) },
                firebaseFallback = { getFallbackFlashcardsModel(context) },
                firebaseInputContent = inputContent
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


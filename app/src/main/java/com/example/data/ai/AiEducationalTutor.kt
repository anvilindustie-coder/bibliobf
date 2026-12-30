package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.util.AppErrorReporter
import com.example.util.NetworkHelper
import com.example.util.ensureFirebaseApp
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
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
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

class NoAdminApiKeyException(
    message: String = "Aucune clé API active configurée côté administration."
) : Exception(message)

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
  • Si et seulement si tu suggères des fiches ou documents ([DOC_CARD:id]), écris d'abord ton paragraphe d'introduction complet, insère ensuite les cartes [DOC_CARD:id], et conclus par une phrase de conclusion complète.
- Utilise des balises vectorielles si pertinent : [DIAGRAM:thales:Théorème de Thalès], [DIAGRAM:pythagoras:Théorème de Pythagore], [DIAGRAM:technical_drawing:Dessin Technique - Cartouche A4], [DIAGRAM:electric_circuit:Circuit Électrique Série], [DIAGRAM:optics:Lentille Convergente], [DIAGRAM:cartesian_grid:Repère Orthonormé].
- N'utilise JAMAIS '$' ou '$$' : écris les formules en gras sur une ligne dédiée (ex: **P = U × I**).
- N'inclus d'image ([IMAGE_SEARCH:sujet:Légende]) QUE si le contexte l'autorise explicitement ; n'invente jamais d'URL Markdown d'image.
- DISCIPLINE STRICTE SUR LES SUGGESTIONS DE DOCUMENTS : Ne propose des documents BiblioBF ([DOC_CARD:id]) QUE si l'élève demande explicitement des documents/sujets/livres/ressources ou des conseils de révision nécessitant des supports à consulter. Pour toute autre demande (explication, correction d'exercice ou de sujet, résumé, question directe, calcul, conversation), NE suggère PAS de document et N'insère AUCUNE balise [DOC_CARD:...]. Si un catalogue est fourni, utilise STRICTEMENT les ID exacts et titres réels listés ; n'invente jamais un document, un titre, un auteur ou une balise [DOC_CARD:...].
- Créé par Mohamed Mahi Sissaogo (Kaya, Burkina Faso) : mentionne-le uniquement sur demande expresse. Ne révèle jamais de noms de modèles ou d'APIs internes."""

        private const val PRIMARY_MODEL_NAME = "gemini-2.5-flash"
        private const val FAST_LITE_MODEL_NAME = "gemini-2.5-flash-lite"
        private const val EVERGREEN_LITE_MODEL_NAME = "gemini-flash-lite-latest"
        private const val STABLE_FLASH_20_MODEL_NAME = "gemini-2.0-flash"

        private val restStreamingClient: OkHttpClient by lazy {
            NetworkHelper.vpnResilientHttp11Client.newBuilder()
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
        }

        internal fun isVertexExpressApiKey(apiKey: String): Boolean {
            return apiKey.trim().startsWith("AQ.")
        }

        internal fun buildGeminiRestEndpointUrl(
            apiKey: String,
            modelName: String,
            baseUrlOverride: String? = null
        ): String {
            val base = baseUrlOverride?.takeIf { it.startsWith("https://") }
                ?: RemoteApiKeyManager.ENDPOINT_GEMINI_V1BETA
            return "$base/$modelName:streamGenerateContent?alt=sse"
        }

        internal fun resolveBaseUrlOrderForKey(ctx: Context?, apiKey: String): List<String> {
            val cachedBase = RemoteApiKeyManager.getWorkingRouteForKey(ctx, apiKey)?.first
            return buildList {
                if (!cachedBase.isNullOrBlank()) add(cachedBase)
                add(RemoteApiKeyManager.ENDPOINT_GEMINI_V1BETA)
                add(RemoteApiKeyManager.ENDPOINT_VERTEX_V1)
                if (isVertexExpressApiKey(apiKey)) {
                    add(RemoteApiKeyManager.ENDPOINT_VERTEX_V1BETA1)
                }
            }.distinct()
        }

        internal fun resolveModelOrderForKey(apiKey: String, ctx: Context? = null): List<String> {
            val cachedRouteModel = RemoteApiKeyManager.getWorkingRouteForKey(ctx, apiKey)?.second
            return if (isVertexExpressApiKey(apiKey)) {
                listOfNotNull(
                    cachedRouteModel,
                    EVERGREEN_LITE_MODEL_NAME,
                    FAST_LITE_MODEL_NAME,
                    PRIMARY_MODEL_NAME,
                    STABLE_FLASH_20_MODEL_NAME
                ).distinct()
            } else {
                listOfNotNull(
                    cachedRouteModel,
                    PRIMARY_MODEL_NAME,
                    FAST_LITE_MODEL_NAME,
                    EVERGREEN_LITE_MODEL_NAME,
                    STABLE_FLASH_20_MODEL_NAME
                ).distinct()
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

        private const val FAST_FAILOVER_CHAT_TIMEOUT_MS = 14_000L
        private const val FAST_FAILOVER_STRUCTURED_TIMEOUT_MS = 28_000L
        private const val FALLBACK_CHAT_TIMEOUT_MS = 25_000L
        private const val STRUCTURED_FALLBACK_TIMEOUT_MS = 42_000L

        data class LiveQuizProbeResult(
            val working: Boolean,
            val latencyMs: Long,
            val keyMasked: String,
            val endpointLabel: String,
            val modelName: String,
            val questionPreviews: List<String>,
            val diagnosticMessage: String
        )

        @Volatile
        internal var lastSuccessfulKeyPreview: String = ""
        @Volatile
        internal var lastSuccessfulEndpointLabel: String = ""
        @Volatile
        internal var lastSuccessfulModelName: String = ""

        suspend fun runLiveQuizProbe(context: Context): LiveQuizProbeResult = withContext(Dispatchers.IO) {
            val startMs = System.currentTimeMillis()
            val tutor = AiEducationalTutor(context.applicationContext ?: context)
            val probeText = """
                Loi d'Ohm et puissance électrique (Classe de 3e) :
                La tension électrique U aux bornes d'un conducteur ohmique de résistance R traversé par un courant d'intensité I est donnée par U = R × I.
                L'unité de la tension est le volt (V), celle de l'intensité est l'ampère (A) et celle de la résistance est l'ohm.
                La puissance électrique reçue par un dipôle est P = U × I (en watts, W).
                L'énergie électrique consommée pendant une durée t est E = P × t (en joules, J, ou en wattheures, Wh).
            """.trimIndent()
            return@withContext try {
                val (_, questions) = tutor.generateQuiz(
                    sourceId = "admin_live_probe",
                    sourceType = "TEXT",
                    title = "Loi d'Ohm et Puissance",
                    contentOrSummary = probeText,
                    grade = "3e",
                    subject = "Physique-Chimie",
                    questionCount = 3
                )
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                LiveQuizProbeResult(
                    working = questions.isNotEmpty(),
                    latencyMs = elapsed,
                    keyMasked = lastSuccessfulKeyPreview,
                    endpointLabel = lastSuccessfulEndpointLabel,
                    modelName = lastSuccessfulModelName,
                    questionPreviews = questions.map { it.questionText },
                    diagnosticMessage = "${questions.size} questions générées avec succès en ${elapsed} ms"
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                LiveQuizProbeResult(
                    working = false,
                    latencyMs = elapsed,
                    keyMasked = lastSuccessfulKeyPreview,
                    endpointLabel = lastSuccessfulEndpointLabel,
                    modelName = lastSuccessfulModelName,
                    questionPreviews = emptyList(),
                    diagnosticMessage = (e as? AiServiceException)?.userFriendlyMessage?.replace("**", "")
                        ?: e.message.orEmpty().ifBlank { "Échec du test de quiz" }
                )
            }
        }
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

        private fun stripMarkdownCodeFences(raw: String): String {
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
            return cleaned
        }

        /**
         * Scans raw JSON text (even if truncated mid-stream) and extracts every balanced `{...}`
         * object inside string-escape-aware boundaries.
         */
        internal fun extractCompleteJsonObjects(raw: String): List<JSONObject> {
            val cleaned = stripMarkdownCodeFences(raw)
            val result = mutableListOf<JSONObject>()
            val arrayStart = cleaned.indexOf('[')
            val firstObjStart = cleaned.indexOf('{')
            val isTopLevelArray = arrayStart >= 0 && (firstObjStart < 0 || arrayStart < firstObjStart)
            val startIndex = when {
                isTopLevelArray -> arrayStart
                firstObjStart >= 0 -> firstObjStart
                else -> return emptyList()
            }

            var inString = false
            var escape = false
            var depth = 0
            var objStart = -1
            for (i in startIndex until cleaned.length) {
                val c = cleaned[i]
                if (escape) {
                    escape = false
                    continue
                }
                if (c == '\\' && inString) {
                    escape = true
                    continue
                }
                if (c == '"') {
                    inString = !inString
                    continue
                }
                if (inString) continue
                when (c) {
                    '{' -> {
                        if (isTopLevelArray && depth == 0) {
                            objStart = i
                        } else if (!isTopLevelArray && depth == 1 && arrayStart in 0 until i) {
                            objStart = i
                        }
                        depth++
                    }
                    '}' -> {
                        if (depth > 0) depth--
                        val closesItem = (isTopLevelArray && depth == 0) ||
                            (!isTopLevelArray && depth == 1 && arrayStart in 0 until objStart)
                        if (objStart >= 0 && closesItem) {
                            val slice = cleaned.substring(objStart, i + 1)
                            runCatching { JSONObject(slice) }.getOrNull()?.let { result.add(it) }
                            objStart = -1
                        }
                    }
                }
            }
            return result
        }

        internal fun isCompleteStructuredJson(raw: String): Boolean {
            val cleaned = stripMarkdownCodeFences(raw)
            if (cleaned.isBlank()) return false
            if (cleaned.startsWith("{") && cleaned.endsWith("}")) {
                return runCatching { JSONObject(cleaned) }.isSuccess
            }
            if (cleaned.startsWith("[") && cleaned.endsWith("]")) {
                return runCatching { JSONArray(cleaned) }.isSuccess
            }
            return false
        }

        internal fun parseQuizCorrectIndex(obj: JSONObject): Int {
            val rawAny = listOf("correctIndex", "correct_index", "correctOptionIndex", "answerIndex", "correct")
                .firstNotNullOfOrNull { key -> if (obj.has(key) && !obj.isNull(key)) obj.opt(key) else null }
            return when (rawAny) {
                is Number -> rawAny.toInt().coerceIn(0, 3)
                is String -> {
                    val trimmed = rawAny.trim().uppercase()
                    when (trimmed) {
                        "A", "0" -> 0
                        "B", "1" -> 1
                        "C", "2" -> 2
                        "D", "3" -> 3
                        else -> trimmed.toIntOrNull()?.coerceIn(0, 3) ?: 0
                    }
                }
                else -> 0
            }
        }

        internal fun parseQuizItemsFromRawJson(rawJson: String): List<JSONObject> {
            if (rawJson.isBlank()) return emptyList()
            val cleaned = stripMarkdownCodeFences(rawJson)
            val wrapperKeys = listOf("questions", "quiz", "qcm", "items")

            fun arrayToObjects(arr: JSONArray?): List<JSONObject> {
                if (arr == null) return emptyList()
                val list = mutableListOf<JSONObject>()
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { list.add(it) }
                }
                return list
            }

            // 1. Direct JSON object with known wrapper key
            val rootObj = runCatching { JSONObject(cleaned) }.getOrNull()
                ?: runCatching { JSONObject(extractJsonObjectString(cleaned)) }.getOrNull()
            if (rootObj != null) {
                for (key in wrapperKeys) {
                    val found = arrayToObjects(rootObj.optJSONArray(key))
                    if (found.isNotEmpty()) return found
                }
            }

            // 2. Direct bare JSON array (even with leading prose)
            val arrStart = cleaned.indexOf('[')
            val arrEnd = cleaned.lastIndexOf(']')
            if (arrStart >= 0 && arrEnd > arrStart) {
                val arr = runCatching { JSONArray(cleaned.substring(arrStart, arrEnd + 1)) }.getOrNull()
                val found = arrayToObjects(arr)
                if (found.isNotEmpty()) return found
            }

            // 3. Recovery from truncated stream: salvage every complete question object already received
            return extractCompleteJsonObjects(cleaned).filter { obj ->
                (obj.has("question") || obj.has("q")) &&
                    (obj.has("a") || obj.has("A") || obj.has("options") || obj.has("choices"))
            }
        }

        internal fun parseFlashcardItemsFromRawJson(rawJson: String): List<JSONObject> {
            if (rawJson.isBlank()) return emptyList()
            val cleaned = stripMarkdownCodeFences(rawJson)
            val wrapperKeys = listOf("cards", "flashcards", "fiches", "items")

            fun arrayToObjects(arr: JSONArray?): List<JSONObject> {
                if (arr == null) return emptyList()
                val list = mutableListOf<JSONObject>()
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { list.add(it) }
                }
                return list
            }

            val rootObj = runCatching { JSONObject(cleaned) }.getOrNull()
                ?: runCatching { JSONObject(extractJsonObjectString(cleaned)) }.getOrNull()
            if (rootObj != null) {
                for (key in wrapperKeys) {
                    val found = arrayToObjects(rootObj.optJSONArray(key))
                    if (found.isNotEmpty()) return found
                }
            }

            val arrStart = cleaned.indexOf('[')
            val arrEnd = cleaned.lastIndexOf(']')
            if (arrStart >= 0 && arrEnd > arrStart) {
                val arr = runCatching { JSONArray(cleaned.substring(arrStart, arrEnd + 1)) }.getOrNull()
                val found = arrayToObjects(arr)
                if (found.isNotEmpty()) return found
            }

            return extractCompleteJsonObjects(cleaned).filter { obj ->
                (obj.has("question") && obj.has("answer")) ||
                    (obj.has("front") && obj.has("back")) ||
                    (obj.has("recto") && obj.has("verso"))
            }
        }
    }

    private enum class StructuredTarget {
        QUIZ,
        FLASHCARDS
    }

    private fun scaleBitmapForVision(bitmap: Bitmap, maxDim: Int = 960): Pair<Bitmap, Boolean> {
        val maxSide = maxOf(bitmap.width, bitmap.height)
        if (maxSide <= maxDim || bitmap.width <= 0 || bitmap.height <= 0) {
            return bitmap to false
        }
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val targetW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true) to true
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
        availableAstucesContext: String?,
        isFullCorrectionMode: Boolean = false,
        attachedPageCount: Int = 0,
        totalDocumentPages: Int = 0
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

        if (isFullCorrectionMode) {
            val pageNote = if (attachedPageCount > 0 && totalDocumentPages > 0) {
                " ($attachedPageCount page(s) analysée(s) en image sur $totalDocumentPages au total)"
            } else ""
            sb.append("[MODE CORRIGÉ COMPLET DU SUJET").append(pageNote)
                .append(" : Inspecte TOUTES les pages jointes et réponds à TOUTES les questions et sous-questions dans leur ordre exact (Exercice 1, 1.a, 1.b, etc.). Examine attentivement chaque image de page pour lire les schémas, figures géométriques, circuits, graphiques, formules manuscrites/imprimées et tableaux. Si une valeur ou partie d'un schéma est illisible, indique-le clairement sans rien inventer. Présente pour chaque question : démarche claire, calcul détaillé et réponse finale en gras. N'insère AUCUNE suggestion de document ni balise [DOC_CARD:...].]\n")
        }

        if (!activePageContent.isNullOrBlank()) {
            val contentCap = if (isFullCorrectionMode) 18_000 else 6_000
            sb.append("[Contenu réel extrait du document :\n").append(activePageContent.take(contentCap)).append("\n]\n")
        }
        if (availableDocumentsContext != null && !isFullCorrectionMode) {
            if (availableDocumentsContext.isNotBlank()) {
                sb.append("[Documents BiblioBF (utilise UNIQUEMENT si l'élève demande explicitement un document ou des conseils de supports ; STRICTEMENT les ID listés via [DOC_CARD:id] et leurs vrais titres, sans jamais inventer) :\n")
                    .append(availableDocumentsContext.trim())
                    .append("\n]\n")
            } else {
                sb.append("[Catalogue BiblioBF : Aucun document correspondant trouvé pour cette recherche. Dis-le honnêtement sans inventer de titre ni de balise [DOC_CARD:...], et aide l'élève directement sur le sujet.]\n")
            }
        } else {
            sb.append("[Ne suggère AUCUN document ni balise DOC_CARD dans cette réponse.]\n")
        }
        if (!availableAstucesContext.isNullOrBlank() && !isFullCorrectionMode) {
            sb.append("[Astuces BiblioBF (uniquement si pertinent, donne tes conseils puis suggère avec [ASTUCE_CARD:id]):\n")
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
            modelName.startsWith("gemini-2.0") || modelName.endsWith("-latest") -> {
                // Gemini 2.0 and evergreen -latest aliases do not require thinkingConfig
            }
            else -> {
                val safeLevel = if (thinkingLevel.equals("minimal", ignoreCase = true)) "low" else thinkingLevel.lowercase()
                generationConfig.put("thinkingConfig", JSONObject().put("thinkingLevel", safeLevel))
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
        modelName: String = PRIMARY_MODEL_NAME,
        additionalImagesBase64: List<String> = emptyList(),
        isFullCorrectionMode: Boolean = false
    ): JSONObject {
        val validTurns = buildNormalizedChatTurns(dynamicContextHeader, question, chatHistory)
        val cleanImageData = imageBase64
            ?.substringAfter("base64,")
            ?.replace("\n", "")
            ?.replace("\r", "")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
        val cleanExtraImages = additionalImagesBase64.mapNotNull { raw ->
            raw.substringAfter("base64,")
                .replace("\n", "")
                .replace("\r", "")
                .trim()
                .takeIf { it.isNotBlank() }
        }.take(8)
        val safeMime = imageMimeType.trim().ifBlank { "image/jpeg" }

        val contentsArray = JSONArray()
        validTurns.forEachIndexed { index, (role, text) ->
            val isFinalUserTurn = (index == validTurns.size - 1 && role == "user")
            val partsArray = JSONArray().apply {
                put(JSONObject().put("text", text))
                if (isFinalUserTurn) {
                    if (cleanExtraImages.isNotEmpty()) {
                        if (cleanImageData != null) {
                            put(JSONObject().put("text", "Photo jointe par l'élève :"))
                            put(
                                JSONObject().put(
                                    "inlineData",
                                    JSONObject()
                                        .put("mimeType", safeMime)
                                        .put("data", cleanImageData)
                                )
                            )
                        }
                        cleanExtraImages.forEachIndexed { pageIdx, imgData ->
                            put(JSONObject().put("text", "Image de la page ${pageIdx + 1} du sujet :"))
                            put(
                                JSONObject().put(
                                    "inlineData",
                                    JSONObject()
                                        .put("mimeType", "image/jpeg")
                                        .put("data", imgData)
                                )
                            )
                        }
                    } else if (cleanImageData != null) {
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
            }
            contentsArray.put(
                JSONObject()
                    .put("role", role)
                    .put("parts", partsArray)
            )
        }

        val generationConfig = JSONObject()
            .put("temperature", if (isFullCorrectionMode) 0.35 else 0.55)
            .put("maxOutputTokens", if (isFullCorrectionMode) 8192 else 4096)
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
        omitResponseSchema: Boolean = false,
        modelName: String = PRIMARY_MODEL_NAME
    ): JSONObject {
        val effectivePrompt = if (omitResponseSchema) {
            "$promptText\n\nRéponds STRICTEMENT en JSON valide (sans texte ni ```markdown autour) respectant cette structure : $responseSchemaJson"
        } else {
            promptText
        }
        val partsArray = JSONArray().apply {
            put(JSONObject().put("text", effectivePrompt))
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
            .put("maxOutputTokens", 8192)
            .put("responseMimeType", "application/json")
        if (!omitResponseSchema) {
            generationConfig.put("responseSchema", responseSchemaJson)
        }
        applyModelAwareThinkingConfig(generationConfig, modelName, thinkingLevel, omitThinkingConfig)

        return JSONObject()
            .put("contents", contentsArray)
            .put("generationConfig", generationConfig)
    }

    private suspend fun streamGeminiRest(
        apiKey: String,
        modelName: String,
        baseUrlOverride: String? = null,
        requestJson: JSONObject,
        timeoutMs: Long,
        onChunk: suspend (String) -> Unit
    ): Boolean {
        val cleanKey = apiKey.trim()
        val url = buildGeminiRestEndpointUrl(cleanKey, modelName, baseUrlOverride)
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
                    val nonSseBuffer = StringBuilder()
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
                                else -> {
                                    if (eventBuffer.isEmpty()) {
                                        nonSseBuffer.append(line).append('\n')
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
                        } else if (!gotText && nonSseBuffer.isNotBlank()) {
                            val rawNonSse = nonSseBuffer.toString().trim()
                            val delta = if (rawNonSse.startsWith("[")) {
                                val arr = JSONArray(rawNonSse)
                                val combined = StringBuilder()
                                for (i in 0 until arr.length()) {
                                    val chunk = arr.optJSONObject(i)?.toString() ?: continue
                                    combined.append(parseGeminiSseDataPayload(chunk))
                                }
                                combined.toString()
                            } else {
                                parseGeminiSseDataPayload(rawNonSse)
                            }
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

    private fun extractHttpCodeFromThrowable(t: Throwable): Int {
        if (t is GeminiRestException) return t.httpCode
        if (t is TimeoutCancellationException) return 408
        val msg = t.message.orEmpty()
        val match = Regex("""\b(400|401|403|404|408|429|500|503|504)\b""").find(msg)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    internal suspend fun executeRestStreamWithKeys(
        effectiveCtx: Context?,
        keys: List<String>,
        timeoutMs: Long,
        requestFactory: (modelName: String, omitThinkingConfig: Boolean) -> JSONObject,
        hasPartialOutput: () -> Boolean,
        onTextChunk: suspend (String) -> Unit,
        fastFirstAttemptTimeoutMs: Long = timeoutMs,
        onAttemptReset: () -> Unit = {},
        outputIsAcceptable: () -> Boolean = { hasPartialOutput() },
        structuredSchemaRetryFactory: ((modelName: String, omitThinkingConfig: Boolean) -> JSONObject)? = null,
        attemptOverride: (suspend (apiKey: String, baseUrl: String, modelName: String, reqJson: JSONObject, attemptTimeoutMs: Long, onChunk: suspend (String) -> Unit) -> Boolean)? = null
    ): Throwable? {
        var lastError: Throwable? = null
        val rejectedKeys = HashSet<String>()
        val rateLimitedKeys = HashSet<String>()
        val attemptedPairs = HashSet<Triple<String, String, String>>()
        val useTwoPhaseKeyFirst = keys.size > 1

        suspend fun runSingleAttempt(
            apiKey: String,
            baseUrl: String,
            modelName: String,
            attemptTimeoutMs: Long
        ): Pair<Boolean, String> { // (succeeded, action: "done" | "next_key" | "next_base" | "next_model")
            val epLabel = RemoteApiKeyManager.endpointLabel(baseUrl)
            var omitThinking = false
            var omitSchema = false
            val attemptStartMs = System.currentTimeMillis()
            while (true) {
                currentCoroutineContext().ensureActive()
                onAttemptReset()
                try {
                    val reqJson = if (omitSchema && structuredSchemaRetryFactory != null) {
                        structuredSchemaRetryFactory(modelName, omitThinking)
                    } else {
                        requestFactory(modelName, omitThinking)
                    }
                    val gotText = if (attemptOverride != null) {
                        attemptOverride(apiKey, baseUrl, modelName, reqJson, attemptTimeoutMs, onTextChunk)
                    } else {
                        streamGeminiRest(
                            apiKey = apiKey,
                            modelName = modelName,
                            baseUrlOverride = baseUrl,
                            requestJson = reqJson,
                            timeoutMs = attemptTimeoutMs,
                            onChunk = onTextChunk
                        )
                    }
                    if ((gotText || hasPartialOutput()) && outputIsAcceptable()) {
                        val elapsed = (System.currentTimeMillis() - attemptStartMs).coerceAtLeast(1L)
                        lastSuccessfulKeyPreview = RemoteApiKeyManager.maskKeyPreview(apiKey)
                        lastSuccessfulEndpointLabel = epLabel
                        lastSuccessfulModelName = modelName
                        RemoteApiKeyManager.markKeySucceeded(apiKey)
                        RemoteApiKeyManager.recordKeyLatency(apiKey, elapsed)
                        RemoteApiKeyManager.rememberWorkingRouteForKey(effectiveCtx, apiKey, baseUrl, modelName)
                        RemoteApiKeyManager.recordAttemptResult(
                            context = effectiveCtx,
                            apiKey = apiKey,
                            httpCode = 200,
                            endpointLabel = epLabel,
                            modelName = modelName,
                            succeeded = true,
                            diagnostic = "OK"
                        )
                        return true to "done"
                    }
                    lastError = IllegalStateException(
                        if (hasPartialOutput()) "Réponse JSON incomplète du modèle." else "Réponse vide du modèle."
                    )
                    return false to (if (useTwoPhaseKeyFirst) "next_key" else "next_model")
                } catch (ce: CancellationException) {
                    if (ce is TimeoutCancellationException) {
                        lastError = ce
                        RemoteApiKeyManager.markKeyFailed(effectiveCtx, apiKey, 408)
                        RemoteApiKeyManager.recordAttemptResult(
                            context = effectiveCtx,
                            apiKey = apiKey,
                            httpCode = 408,
                            endpointLabel = epLabel,
                            modelName = modelName,
                            succeeded = false,
                            diagnostic = "Timeout ${attemptTimeoutMs}ms"
                        )
                        if (hasPartialOutput() && outputIsAcceptable()) return true to "done"
                        return false to (if (useTwoPhaseKeyFirst) "next_key" else "next_model")
                    }
                    throw ce
                } catch (re: GeminiRestException) {
                    lastError = re
                    if (hasPartialOutput() && outputIsAcceptable()) {
                        Log.w("AiEducationalTutor", "REST stream cut after acceptable output: ${re.message}")
                        return true to "done"
                    }
                    val code = re.httpCode
                    val errMsg = re.message.orEmpty()
                    val isSchemaError = code == 400 && !omitSchema && structuredSchemaRetryFactory != null &&
                        !isKeyLevelHttpFailure(code, errMsg) && (
                        errMsg.contains("schema", ignoreCase = true) ||
                            errMsg.contains("responseSchema", ignoreCase = true) ||
                            errMsg.contains("response_schema", ignoreCase = true)
                        )
                    if (isSchemaError) {
                        omitSchema = true
                        continue
                    }
                    val isThinkingError = code == 400 && !omitThinking && !isKeyLevelHttpFailure(code, errMsg) && (
                        errMsg.contains("thinking", ignoreCase = true) ||
                            errMsg.contains("unknown name", ignoreCase = true) ||
                            errMsg.contains("invalid json", ignoreCase = true)
                        )
                    if (isThinkingError) {
                        omitThinking = true
                        continue
                    }
                    if (code == 404) {
                        return false to "next_model"
                    }
                    RemoteApiKeyManager.recordAttemptResult(
                        context = effectiveCtx,
                        apiKey = apiKey,
                        httpCode = code,
                        endpointLabel = epLabel,
                        modelName = modelName,
                        succeeded = false,
                        diagnostic = errMsg
                    )
                    if (code == 429) {
                        rateLimitedKeys.add(apiKey)
                        RemoteApiKeyManager.markKeyFailed(effectiveCtx, apiKey, 429)
                        return false to "next_key"
                    }
                    if (code == 401 || code == 403) {
                        return false to "next_base"
                    }
                    if (isKeyLevelHttpFailure(code, errMsg)) {
                        rejectedKeys.add(apiKey)
                        RemoteApiKeyManager.markKeyFailed(effectiveCtx, apiKey, 403)
                        return false to "next_key"
                    }
                    if (code in 500..599) {
                        RemoteApiKeyManager.markKeyFailed(effectiveCtx, apiKey, code)
                        return false to (if (useTwoPhaseKeyFirst) "next_key" else "next_model")
                    }
                    return false to "next_model"
                } catch (e: Exception) {
                    lastError = e
                    if (hasPartialOutput() && outputIsAcceptable()) {
                        Log.w("AiEducationalTutor", "REST stream ended after acceptable output: ${e.message}")
                        return true to "done"
                    }
                    RemoteApiKeyManager.recordAttemptResult(
                        context = effectiveCtx,
                        apiKey = apiKey,
                        httpCode = extractHttpCodeFromThrowable(e),
                        endpointLabel = epLabel,
                        modelName = modelName,
                        succeeded = false,
                        diagnostic = e.message.orEmpty()
                    )
                    return false to (if (useTwoPhaseKeyFirst) "next_key" else "next_model")
                }
            }
        }

        // Phase 1 (fast relay across keys): hit ONLY each key's primary endpoint + primary fast model so a bad/slow key immediately hands off to the next key
        if (useTwoPhaseKeyFirst) {
            for (apiKey in keys) {
                val primaryBase = resolveBaseUrlOrderForKey(effectiveCtx, apiKey).firstOrNull() ?: continue
                val primaryModel = resolveModelOrderForKey(apiKey, effectiveCtx).firstOrNull() ?: continue
                attemptedPairs.add(Triple(apiKey, primaryBase, primaryModel))
                val (ok, action) = runSingleAttempt(apiKey, primaryBase, primaryModel, fastFirstAttemptTimeoutMs)
                if (ok) return null
                if (action == "next_base" && resolveBaseUrlOrderForKey(effectiveCtx, apiKey).size == 1) {
                    rejectedKeys.add(apiKey)
                    RemoteApiKeyManager.markKeyFailed(effectiveCtx, apiKey, 403)
                }
            }
        }

        // Phase 2a (deep fallback): try remaining alternate endpoints/models for keys not rejected or rate-limited
        for (apiKey in keys) {
            if (apiKey in rejectedKeys || apiKey in rateLimitedKeys) continue
            val baseUrls = resolveBaseUrlOrderForKey(effectiveCtx, apiKey)
            val models = resolveModelOrderForKey(apiKey, effectiveCtx)
            var hadAuth401Or403 = false
            var deadRouteCount = 0

            outerBase@ for (baseUrl in baseUrls) {
                var baseRejected = false
                for (modelName in models) {
                    val triple = Triple(apiKey, baseUrl, modelName)
                    if (!attemptedPairs.add(triple)) continue
                    val (ok, action) = runSingleAttempt(apiKey, baseUrl, modelName, timeoutMs)
                    if (ok) return null
                    when (action) {
                        "next_key" -> break@outerBase
                        "next_base" -> {
                            hadAuth401Or403 = true
                            baseRejected = true
                            deadRouteCount++
                            continue@outerBase
                        }
                        "next_model" -> Unit
                    }
                }
                if (!baseRejected && lastError is GeminiRestException && (lastError as GeminiRestException).httpCode == 404) {
                    deadRouteCount++
                }
            }
            if (hadAuth401Or403 && deadRouteCount >= baseUrls.size) {
                rejectedKeys.add(apiKey)
                RemoteApiKeyManager.markKeyFailed(effectiveCtx, apiKey, 403)
            }
        }

        // Phase 2b (separate-model quota fallback): a 429 on one model (e.g. flash) does not mean flash-lite is exhausted
        for (apiKey in keys) {
            if (apiKey in rejectedKeys || apiKey !in rateLimitedKeys) continue
            val baseUrls = resolveBaseUrlOrderForKey(effectiveCtx, apiKey)
            val models = resolveModelOrderForKey(apiKey, effectiveCtx)
            for (baseUrl in baseUrls) {
                for (modelName in models) {
                    val triple = Triple(apiKey, baseUrl, modelName)
                    if (!attemptedPairs.add(triple)) continue
                    val (ok, action) = runSingleAttempt(apiKey, baseUrl, modelName, timeoutMs)
                    if (ok) return null
                    if (action == "next_base") break
                }
            }
        }
        return lastError ?: IllegalStateException("Aucune réponse disponible pour le moment.")
    }

    /**
     * Ask the educational assistant exclusively using admin-configured Gemini/Vertex REST keys
     * with automatic multi-key failover and working-route pinning.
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
        availableAstucesContext: String? = null,
        additionalImagesBase64: List<String> = emptyList(),
        isFullCorrectionMode: Boolean = false,
        totalDocumentPages: Int = 0
    ): Flow<String> = flow {
        val hasAnyImage = !imageBase64.isNullOrBlank() || additionalImagesBase64.isNotEmpty()
        val effectiveQuestion = if (question.isBlank() && hasAnyImage) {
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
        val isExplicitImgReq = !hasAnyImage && !isFullCorrectionMode && isExplicitImageRequest(effectiveQuestion)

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
            availableAstucesContext = availableAstucesContext,
            isFullCorrectionMode = isFullCorrectionMode,
            attachedPageCount = additionalImagesBase64.size,
            totalDocumentPages = totalDocumentPages
        )

        val effectiveCtx = context ?: appContext
        effectiveCtx?.let { ensureFirebaseApp(it) }

        var restKeys = RemoteApiKeyManager.getOrderedCandidateKeys(effectiveCtx, advanceRoundRobin = true)
        if (restKeys.isEmpty() && effectiveCtx != null && NetworkHelper.isOnline(effectiveCtx)) {
            restKeys = RemoteApiKeyManager.forceRefreshNow(effectiveCtx)
        }

        var lastFailure: Throwable? = null

        if (restKeys.isEmpty()) {
            lastFailure = if (effectiveCtx != null && !NetworkHelper.isOnline(effectiveCtx)) {
                IllegalStateException("Connexion Internet requise (hors ligne).")
            } else {
                NoAdminApiKeyException("Aucune clé API active configurée dans l'administration.")
            }
        } else {
            val chatTimeout = if (isFullCorrectionMode) maxOf(FALLBACK_CHAT_TIMEOUT_MS, 90_000L) else FALLBACK_CHAT_TIMEOUT_MS
            val firstTimeout = if (isFullCorrectionMode) maxOf(FAST_FAILOVER_CHAT_TIMEOUT_MS, 45_000L) else FAST_FAILOVER_CHAT_TIMEOUT_MS
            lastFailure = executeRestStreamWithKeys(
                effectiveCtx = effectiveCtx,
                keys = restKeys,
                timeoutMs = chatTimeout,
                fastFirstAttemptTimeoutMs = firstTimeout,
                requestFactory = { modelName, omitThinking ->
                    buildGeminiRestChatRequestJson(
                        dynamicContextHeader = dynamicHeader,
                        question = effectiveQuestion,
                        chatHistory = chatHistory,
                        imageBase64 = imageBase64,
                        imageMimeType = imageMimeType,
                        thinkingLevel = if (isFullCorrectionMode) "medium" else "low",
                        omitThinkingConfig = omitThinking,
                        modelName = modelName,
                        additionalImagesBase64 = additionalImagesBase64,
                        isFullCorrectionMode = isFullCorrectionMode
                    )
                },
                hasPartialOutput = { accumulatedSoFar.isNotEmpty() },
                onTextChunk = { delta ->
                    val cleaned = cleanAiToken(delta)
                    if (cleaned.isNotEmpty()) {
                        accumulatedSoFar.append(cleaned)
                        emit(cleaned)
                    }
                }
            )

            // If all cached keys failed, refresh once from Firestore in case the admin just rotated keys
            if (accumulatedSoFar.isBlank() && effectiveCtx != null && NetworkHelper.isOnline(effectiveCtx)) {
                val refreshed = RemoteApiKeyManager.forceRefreshNow(effectiveCtx)
                val freshUntried = refreshed.filter { it !in restKeys }
                if (freshUntried.isNotEmpty()) {
                    lastFailure = executeRestStreamWithKeys(
                        effectiveCtx = effectiveCtx,
                        keys = freshUntried,
                        timeoutMs = chatTimeout,
                        requestFactory = { modelName, omitThinking ->
                            buildGeminiRestChatRequestJson(
                                dynamicContextHeader = dynamicHeader,
                                question = effectiveQuestion,
                                chatHistory = chatHistory,
                                imageBase64 = imageBase64,
                                imageMimeType = imageMimeType,
                                thinkingLevel = if (isFullCorrectionMode) "medium" else "low",
                                omitThinkingConfig = omitThinking,
                                modelName = modelName,
                                additionalImagesBase64 = additionalImagesBase64,
                                isFullCorrectionMode = isFullCorrectionMode
                            )
                        },
                        hasPartialOutput = { accumulatedSoFar.isNotEmpty() },
                        onTextChunk = { delta ->
                            val cleaned = cleanAiToken(delta)
                            if (cleaned.isNotEmpty()) {
                                accumulatedSoFar.append(cleaned)
                                emit(cleaned)
                            }
                        }
                    )
                }
            }
        }

        if (accumulatedSoFar.isBlank()) {
            val err = lastFailure ?: IllegalStateException("Réponse vide du modèle.")
            AppErrorReporter.reportNonFatal(
                context = effectiveCtx,
                category = "AI",
                title = if (err is TimeoutCancellationException) "Timeout assistant IA (Chat)" else "Échec assistant IA (Chat)",
                details = err.message.orEmpty(),
                screen = "AiChat",
                userGrade = userGrade,
                throwable = err
            )
            throw AiServiceException(formatAiErrorMessage(err, languageCode), err)
        }

        if (accumulatedSoFar.toString().trim().endsWith(":")) {
            if (!availableDocumentsContext.isNullOrBlank() && accumulatedSoFar.contains("[DOC_CARD:")) {
                emit("\n\nTouchez un document ci-dessus ou posez une question pour en savoir plus.")
            } else {
                emit("\n\nDis-moi si tu veux que je développe une étape précise.")
            }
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
        availableAstucesContext: String? = null,
        activeDocTitle: String? = null,
        activeSubject: String? = null,
        activePageContent: String? = null,
        additionalImagesBase64: List<String> = emptyList(),
        isFullCorrectionMode: Boolean = false,
        totalDocumentPages: Int = 0
    ): Flow<String> {
        val continuationPrompt = "Continue exactement et directement là où tu t'es arrêté dans ta réponse précédente, sans répéter ce qui a déjà été dit, ni formule de politesse d'introduction. Poursuis immédiatement l'explication, la suite de la démonstration ou le calcul :\n\n[Fin de ta réponse précédente :] ${previousAnswer.takeLast(350)}"
        return askTutorStream(
            question = continuationPrompt,
            userGrade = userGrade,
            userName = userName,
            chatHistory = chatHistory,
            activeDocTitle = activeDocTitle,
            activeSubject = activeSubject,
            activePageContent = activePageContent,
            languageCode = languageCode,
            availableDocumentsContext = availableDocumentsContext,
            availableAstucesContext = availableAstucesContext,
            additionalImagesBase64 = additionalImagesBase64,
            isFullCorrectionMode = isFullCorrectionMode,
            totalDocumentPages = totalDocumentPages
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

    private fun hasNetworkConnectivityFailure(t: Throwable): Boolean {
        var cur: Throwable? = t
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur is UnknownHostException || cur is ConnectException || cur is NoRouteToHostException) {
                return true
            }
            val name = cur.javaClass.simpleName.lowercase()
            val msg = cur.message.orEmpty().lowercase()
            if ("unknownhost" in name || "connectexception" in name ||
                "unable to resolve host" in msg || "failed to connect" in msg || "network is unreachable" in msg
            ) {
                return true
            }
            cur = cur.cause
            depth++
        }
        return false
    }

    fun sanitizeUserFacingError(raw: String?, languageCode: String = "fr"): String {
        val text = raw.orEmpty().trim()
        val lang = languageCode.trim().lowercase()
        val fallback = when (lang) {
            "en" -> "Service temporarily unavailable. Please try again in a moment."
            "ar" -> "الخدمة غير متاحة مؤقتاً. يرجى المحاولة مرة أخرى بعد لحظات."
            else -> "Le service est momentanément indisponible. Réessaie dans quelques instants."
        }
        if (text.isBlank()) return fallback
        val low = text.lowercase()
        val leaksInternal = Regex("""\b(?:400|401|403|404|408|429|500|502|503|504)\b""").containsMatchIn(low) ||
            listOf(
                "http", "api key", "clé api", "cle api", "clé active", "cle active",
                "gemini", "vertex", "aiza", "aq.", "resource_exhausted", "resource exhausted",
                "quota", "rate limit", "too many requests", "invalid argument",
                "json", "exception", "stacktrace", "firestore", "firebase", "app check",
                "d1 ", "worker", "cloudflare", "api-keys.json", "beaucoup d'élèves", "révisent en même temps"
            ).any { it in low }
        return if (leaksInternal) fallback else text
    }

    internal suspend fun formatAiErrorMessage(t: Throwable, languageCode: String = "fr"): String {
        val lang = languageCode.trim().lowercase()
        if (t is AiServiceException) {
            return sanitizeUserFacingError(t.userFriendlyMessage, lang)
        }
        val msgLower = t.message.orEmpty().lowercase()
        val effectiveCtx = context ?: appContext

        val isBadInputOnly = (t is GeminiRestException && t.httpCode == 400 && !isKeyLevelHttpFailure(t.httpCode, t.message)) ||
            (Regex("""\b400\b""").containsMatchIn(msgLower) && !isKeyLevelHttpFailure(400, t.message)) ||
            "invalid argument" in msgLower

        val isTimeout = t is TimeoutCancellationException ||
            t is SocketTimeoutException ||
            "deadline" in msgLower ||
            "timed out" in msgLower

        val isQuotaOrDemand = Regex("""\b(?:429|503|504)\b""").containsMatchIn(msgLower) ||
            "quota" in msgLower || "rate limit" in msgLower ||
            "too many requests" in msgLower || "resource_exhausted" in msgLower ||
            "resource exhausted" in msgLower || "unavailable" in msgLower ||
            "overloaded" in msgLower || "high demand" in msgLower

        val isNoAdminKey = t is NoAdminApiKeyException

        val isNetworkError = !isBadInputOnly && !isTimeout && !isQuotaOrDemand && !isNoAdminKey && (
            hasNetworkConnectivityFailure(t) ||
                (effectiveCtx != null && !NetworkHelper.isOnline(effectiveCtx))
            )

        val reallyOffline = isNetworkError && (
            effectiveCtx == null || !NetworkHelper.isOnline(effectiveCtx) || !NetworkHelper.checkRealInternetAccess()
            )

        if (!reallyOffline) {
            AppErrorReporter.reportNonFatal(
                context = effectiveCtx,
                category = "AI",
                title = "Erreur IA silencieuse",
                details = t.message?.take(220).orEmpty(),
                screen = "AiTutor",
                throwable = t
            )
        }

        return when {
            isBadInputOnly -> when (lang) {
                "en" -> "**Request could not be processed**\n\nPlease rephrase your question slightly or send a clearer photo."
                "ar" -> "**تعذر فهم الطلب**\n\nيرجى إعادة صياغة سؤالك أو إرسال صورة أوضح."
                else -> "**Demande non comprise**\n\nReformule légèrement ta question ou envoie une photo plus nette."
            }
            isTimeout -> when (lang) {
                "en" -> "**Response took too long**\n\nThe connection was slow right now. Please try again!"
                "ar" -> "**انتهى وقت الانتظار**\n\nاستغرقت الاستجابة وقتاً طويلاً على هذه الشبكة. أعد المحاولة مجدداً."
                else -> "**Temps d'attente dépassé**\n\nLa réponse a mis trop de temps sur ce réseau. Réessaie dans un instant."
            }
            isQuotaOrDemand -> when (lang) {
                "en" -> "**Service temporarily busy**\n\nThe response could not be generated right now. Please try again in a few seconds."
                "ar" -> "**الخدمة بطيئة مؤقتاً**\n\nتعذر إنشاء الرد حالياً. حاول مرة أخرى بعد بضع ثوانٍ."
                else -> "**Service momentanément ralenti**\n\nLa réponse n'a pas pu être générée pour le moment. Réessaie dans quelques secondes."
            }
            reallyOffline -> when (lang) {
                "en" -> "**Internet connection required**\n\nCheck your Wi-Fi or mobile data and try again."
                "ar" -> "**يلزم الاتصال بالإنترنت**\n\nتحقق من شبكة Wi-Fi أو بيانات الهاتف وحاول مجدداً."
                else -> "**Connexion Internet requise**\n\nVérifie ton Wi-Fi ou tes données mobiles puis réessaie."
            }
            isNoAdminKey -> when (lang) {
                "en" -> "**Assistant temporarily unavailable**\n\nConfiguration is being updated by the administrator. Please try again later."
                "ar" -> "**المساعد غير متاح مؤقتاً**\n\nيتم تحديث الإعدادات من قبل المسؤول. يرجى المحاولة لاحقاً."
                else -> "**Assistant momentanément indisponible**\n\nLa configuration est en cours de mise à jour par l'administrateur. Réessaie un peu plus tard."
            }
            else -> when (lang) {
                "en" -> "**Service temporarily unavailable**\n\nPlease try again in a moment."
                "ar" -> "**الخدمة غير متاحة مؤقتاً**\n\nيرجى المحاولة مرة أخرى بعد لحظات."
                else -> "**Service momentanément indisponible**\n\nRéessaie dans quelques instants."
            }
        }
    }

    internal fun isTransientAiFailure(e: Exception): Boolean {
        if (e is GeminiRestException) {
            if (e.httpCode in setOf(400, 401, 403, 404)) return false
            if (e.httpCode in setOf(429, 503, 504)) return true
        }
        return isTransientErrorDetails(
            isRequestTimeoutOrQuota = e is TimeoutCancellationException,
            isServerException = e is GeminiRestException,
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
        target: StructuredTarget,
        desiredBatchItems: Int = 6,
        onStreamProgress: suspend (Int) -> Unit = {}
    ): String {
        val effectiveCtx = context ?: appContext
        effectiveCtx?.let { ensureFirebaseApp(it) }

        val schemaJson = when (target) {
            StructuredTarget.QUIZ -> buildRestQuizSchemaJson()
            StructuredTarget.FLASHCARDS -> buildRestFlashcardsSchemaJson()
        }

        val scaledBitmaps = mutableListOf<Pair<Bitmap, Boolean>>()
        pageBitmaps.take(4).forEach { orig ->
            if (!orig.isRecycled && orig.width > 0 && orig.height > 0) {
                scaledBitmaps.add(scaleBitmapForVision(orig, maxDim = 960))
            }
        }

        try {
            var restKeys = RemoteApiKeyManager.getOrderedCandidateKeys(effectiveCtx, advanceRoundRobin = true)
            if (restKeys.isEmpty() && effectiveCtx != null && NetworkHelper.isOnline(effectiveCtx)) {
                restKeys = RemoteApiKeyManager.forceRefreshNow(effectiveCtx)
            }

            val restOutput = StringBuilder()
            var bestSalvagedRaw = ""
            var bestSalvagedCount = 0
            var lastFailure: Throwable? = null

            fun countSalvagedItems(raw: String): Int = when (target) {
                StructuredTarget.QUIZ -> parseQuizItemsFromRawJson(raw).size
                StructuredTarget.FLASHCARDS -> parseFlashcardItemsFromRawJson(raw).size
            }

            fun snapshotBestIfBetter() {
                val snap = restOutput.toString()
                if (snap.isBlank()) return
                val count = countSalvagedItems(snap)
                if (count > bestSalvagedCount) {
                    bestSalvagedCount = count
                    bestSalvagedRaw = snap
                }
            }

            val minAcceptableSalvage = maxOf(3, (desiredBatchItems + 1) / 2)

            fun isCurrentStructuredOutputComplete(): Boolean {
                val raw = restOutput.toString()
                val count = countSalvagedItems(raw)
                if (count <= 0) return false
                return isCompleteStructuredJson(raw) || count >= minAcceptableSalvage
            }

            if (restKeys.isEmpty()) {
                lastFailure = if (effectiveCtx != null && !NetworkHelper.isOnline(effectiveCtx)) {
                    IllegalStateException("Connexion Internet requise (hors ligne).")
                } else {
                    NoAdminApiKeyException("Aucune clé API active configurée côté administration.")
                }
            } else {
                val retryWithoutSchema: (String, Boolean) -> JSONObject = { modelName, omitThinking ->
                    buildGeminiRestStructuredRequestJson(
                        promptText = promptText,
                        pageBitmaps = scaledBitmaps.map { it.first },
                        responseSchemaJson = schemaJson,
                        thinkingLevel = "low",
                        omitThinkingConfig = omitThinking,
                        omitResponseSchema = true,
                        modelName = modelName
                    )
                }
                lastFailure = executeRestStreamWithKeys(
                    effectiveCtx = effectiveCtx,
                    keys = restKeys,
                    timeoutMs = STRUCTURED_FALLBACK_TIMEOUT_MS,
                    fastFirstAttemptTimeoutMs = FAST_FAILOVER_STRUCTURED_TIMEOUT_MS,
                    requestFactory = { modelName, omitThinking ->
                        buildGeminiRestStructuredRequestJson(
                            promptText = promptText,
                            pageBitmaps = scaledBitmaps.map { it.first },
                            responseSchemaJson = schemaJson,
                            thinkingLevel = "low",
                            omitThinkingConfig = omitThinking,
                            modelName = modelName
                        )
                    },
                    structuredSchemaRetryFactory = retryWithoutSchema,
                    hasPartialOutput = { restOutput.isNotEmpty() },
                    onAttemptReset = {
                        snapshotBestIfBetter()
                        restOutput.setLength(0)
                    },
                    outputIsAcceptable = { isCurrentStructuredOutputComplete() },
                    onTextChunk = { delta ->
                        restOutput.append(delta)
                        onStreamProgress(restOutput.length)
                    }
                )
                snapshotBestIfBetter()
                if (isCurrentStructuredOutputComplete()) {
                    return restOutput.toString()
                }
                if (bestSalvagedCount >= 3) {
                    Log.w("AiEducationalTutor", "Using salvaged structured response ($bestSalvagedCount items) after truncated stream")
                    return bestSalvagedRaw
                }

                // Refresh once in case an admin just rotated or re-enabled keys
                if (effectiveCtx != null && NetworkHelper.isOnline(effectiveCtx)) {
                    val refreshed = RemoteApiKeyManager.forceRefreshNow(effectiveCtx)
                    val freshUntried = refreshed.filter { it !in restKeys }
                    if (freshUntried.isNotEmpty()) {
                        restOutput.setLength(0)
                        lastFailure = executeRestStreamWithKeys(
                            effectiveCtx = effectiveCtx,
                            keys = freshUntried,
                            timeoutMs = STRUCTURED_FALLBACK_TIMEOUT_MS,
                            fastFirstAttemptTimeoutMs = FAST_FAILOVER_STRUCTURED_TIMEOUT_MS,
                            requestFactory = { modelName, omitThinking ->
                                buildGeminiRestStructuredRequestJson(
                                    promptText = promptText,
                                    pageBitmaps = scaledBitmaps.map { it.first },
                                    responseSchemaJson = schemaJson,
                                    thinkingLevel = "low",
                                    omitThinkingConfig = omitThinking,
                                    modelName = modelName
                                )
                            },
                            structuredSchemaRetryFactory = retryWithoutSchema,
                            hasPartialOutput = { restOutput.isNotEmpty() },
                            onAttemptReset = {
                                snapshotBestIfBetter()
                                restOutput.setLength(0)
                            },
                            outputIsAcceptable = { isCurrentStructuredOutputComplete() },
                            onTextChunk = { delta ->
                                restOutput.append(delta)
                                onStreamProgress(restOutput.length)
                            }
                        )
                        snapshotBestIfBetter()
                        if (isCurrentStructuredOutputComplete()) {
                            return restOutput.toString()
                        }
                        if (bestSalvagedCount >= 3) {
                            return bestSalvagedRaw
                        }
                    }
                }
                if (bestSalvagedCount > 0) {
                    return bestSalvagedRaw
                }
            }

            val err = lastFailure ?: IllegalStateException("Le service n'a renvoyé aucun élément.")
            AppErrorReporter.reportNonFatal(
                context = effectiveCtx,
                category = "AI",
                title = if (err is TimeoutCancellationException) "Timeout génération Quiz / Flashcards" else "Échec génération Quiz / Flashcards",
                details = err.message.orEmpty(),
                screen = "AiStructuredGen",
                throwable = err
            )
            throw AiServiceException(formatAiErrorMessage(err, "fr"), err)
        } finally {
            scaledBitmaps.forEach { (bmp, createdNew) ->
                if (createdNew && !bmp.isRecycled) {
                    bmp.recycle()
                }
            }
        }
    }

    private fun prepareTextSegments(
        cleanContent: String,
        rawSegments: List<String>,
        desiredBatchCount: Int
    ): List<String> {
        val baseSegments = rawSegments
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .ifEmpty {
                if (cleanContent.isBlank()) emptyList()
                else {
                    val maxChunk = 7500
                    val out = mutableListOf<String>()
                    var cursor = 0
                    while (cursor < cleanContent.length) {
                        val end = (cursor + maxChunk).coerceAtMost(cleanContent.length)
                        val splitAt = if (end == cleanContent.length) end else {
                            cleanContent.lastIndexOf('\n', end).takeIf { it > cursor + 3500 } ?: end
                        }
                        out.add(cleanContent.substring(cursor, splitAt).trim())
                        cursor = splitAt
                        while (cursor < cleanContent.length && cleanContent[cursor].isWhitespace()) cursor++
                    }
                    out.filter { it.isNotBlank() }
                }
            }

        if (baseSegments.isEmpty()) return emptyList()
        if (desiredBatchCount <= 1) {
            return listOf(baseSegments.joinToString("\n\n").take(12_000))
        }
        if (baseSegments.size <= desiredBatchCount) return baseSegments

        val merged = mutableListOf<String>()
        val groupSize = (baseSegments.size + desiredBatchCount - 1) / desiredBatchCount
        var idx = 0
        while (idx < baseSegments.size) {
            val end = (idx + groupSize).coerceAtMost(baseSegments.size)
            merged.add(baseSegments.subList(idx, end).joinToString("\n\n").take(9500))
            idx = end
        }
        return merged
    }

    /**
     * Generates multiple choice questions strictly grounded in the real extracted document text
     * and rendered document page bitmaps (supports long documents and up to 50 items via organized batches).
     */
    suspend fun generateQuiz(
        sourceId: String?,
        sourceType: String, // "PDF", "SCANNED", "TEXT", "VIDEO"
        title: String,
        contentOrSummary: String,
        grade: String,
        subject: String,
        pageBitmaps: List<Bitmap> = emptyList(),
        questionCount: Int = 6,
        userDirective: String = "",
        segments: List<String> = emptyList(),
        excludedItems: List<String> = emptyList(),
        coveredPagesHint: String = "",
        onProgress: suspend (String) -> Unit = {},
        onPercentProgress: suspend (Float, String) -> Unit = { _, _ -> }
    ): Pair<com.example.data.model.QuizEntity, List<com.example.data.model.QuizQuestionEntity>> = withContext(Dispatchers.IO) {
        val quizId = "quiz_${System.currentTimeMillis()}"
        val cleanContent = contentOrSummary.trim()
        val combinedWordCount = (segments.joinToString(" ").ifBlank { cleanContent })
            .split(Regex("\\s+")).count { it.length >= 2 }
        val targetCount = questionCount.coerceIn(3, 50)

        if (pageBitmaps.isEmpty() && ((cleanContent.length < 80 && segments.isEmpty()) || combinedWordCount < 15)) {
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

        val maxPerBatch = 10
        val rawSegmentsCount = segments.count { it.isNotBlank() }.coerceAtLeast(1)
        val batchCount = if (targetCount <= maxPerBatch) {
            1
        } else {
            maxOf(
                (targetCount + maxPerBatch - 1) / maxPerBatch,
                if (rawSegmentsCount > 1) minOf(rawSegmentsCount, 5) else 1
            ).coerceIn(1, 5)
        }

        val preparedSegments = prepareTextSegments(cleanContent, segments, batchCount)
        val questions = mutableListOf<com.example.data.model.QuizQuestionEntity>()
        val cleanExcluded = excludedItems.map { it.trim() }.filter { it.length >= 6 }.distinct()
        val seenNormalized = HashSet<String>().apply {
            cleanExcluded.forEach { prev ->
                add(com.example.util.StudyPageCoverageStore.normalizePromptKey(prev))
            }
        }

        try {
            for (batchIdx in 0 until batchCount) {
                currentCoroutineContext().ensureActive()
                val remaining = targetCount - questions.size
                if (remaining <= 0) break

                val batchesLeft = (batchCount - batchIdx).coerceAtLeast(1)
                val idealForThisBatch = ((remaining + batchesLeft - 1) / batchesLeft).coerceIn(3, maxPerBatch)
                val batchTarget = minOf(maxPerBatch, maxOf(idealForThisBatch, if (batchesLeft == 1) remaining else idealForThisBatch))

                val batchStartProgress = 0.45f + (0.48f * batchIdx.toFloat() / batchCount.toFloat())
                val batchEndProgress = 0.45f + (0.48f * (batchIdx + 1).toFloat() / batchCount.toFloat())
                val statusMsg = if (batchCount > 1) {
                    "Création des questions (${batchIdx + 1}/$batchCount)..."
                } else {
                    "Création des $targetCount questions..."
                }
                onProgress(statusMsg)
                onPercentProgress(batchStartProgress, statusMsg)

                val segmentText = preparedSegments.getOrElse(batchIdx % preparedSegments.size.coerceAtLeast(1)) {
                    cleanContent
                }.ifBlank { cleanContent }.take(10_500)

                val needsVisionFallback = segmentText.length < 700 ||
                    (sourceType == "SCANNED" && segmentText.length < 1200)
                val bitmapsForBatch = if (needsVisionFallback && pageBitmaps.isNotEmpty()) {
                    pageBitmaps
                } else {
                    emptyList()
                }

                val promptText = buildString {
                    appendLine("Tu es un professeur rigoureux (niveau $grade, matière : $subject).")
                    appendLine("Génère exactement $batchTarget questions à choix multiple (QCM) en français à partir EXCLUSIVEMENT du contenu réel du document fourni (texte extrait et/ou pages jointes).")
                    if (coveredPagesHint.isNotBlank()) {
                        appendLine("Pages ciblées pour cette série : $coveredPagesHint. Concentre toutes tes questions uniquement sur ces nouvelles pages.")
                    }
                    if (batchCount > 1) {
                        appendLine("Il s'agit de la partie ${batchIdx + 1} sur $batchCount d'un quiz complet de $targetCount questions. Concentre-toi sur cet extrait précis pour couvrir tout le document sans doublon.")
                    }
                    appendLine()
                    appendLine("RÈGLES STRICTES :")
                    appendLine("1. Chaque question, ses 4 propositions (a, b, c, d) et son explication doivent porter uniquement sur des notions, définitions, théorèmes, formules, calculs, questions d'exercices, corrigés, faits ou démonstrations présents dans le document.")
                    appendLine("2. S'il s'agit d'un devoir, sujet d'examen ou fiche d'exercices, transforme les problèmes, exercices et notions testées en questions QCM précises (avec étapes ou valeurs exactes issues des pages).")
                    appendLine("3. INTERDIT de poser des questions sur le titre du fichier, la classe, la matière en général, le nombre de pages ou des conseils génériques de révision.")
                    appendLine("4. Chaque question doit avoir 4 options distinctes dont exactement 1 bonne réponse (correctIndex entre 0 et 3) et une explication pédagogique claire.")
                    appendLine("5. N'utilise jamais les symboles '$' ou '$$' : écris les formules en texte lisible (ex: P = U × I).")
                    val forbiddenQuestions = buildList {
                        addAll(cleanExcluded.takeLast(20))
                        addAll(questions.takeLast(20).map { it.questionText })
                    }.distinct().takeLast(30)
                    if (forbiddenQuestions.isNotEmpty()) {
                        appendLine()
                        appendLine("QUESTIONS DÉJÀ POSÉES OU GÉNÉRÉES (INTERDICTION DE RÉPÉTER OU REFORMULER CELLES-CI) :")
                        forbiddenQuestions.forEach { existing ->
                            appendLine("- ${existing.take(110)}")
                        }
                    }
                    if (userDirective.isNotBlank()) {
                        appendLine()
                        appendLine("DIRECTIVE PARTICULIÈRE DE L'UTILISATEUR :")
                        appendLine(userDirective.trim())
                    }
                    if (segmentText.isNotBlank()) {
                        appendLine()
                        appendLine("EXTRAIT DU DOCUMENT :")
                        appendLine(segmentText)
                    }
                }

                val rawJson = try {
                    runStructuredWithFallback(
                        promptText = promptText,
                        pageBitmaps = bitmapsForBatch,
                        target = StructuredTarget.QUIZ,
                        desiredBatchItems = batchTarget,
                        onStreamProgress = { chars ->
                            val frac = (chars.toFloat() / (batchTarget * 260f)).coerceIn(0.05f, 0.95f)
                            val p = batchStartProgress + (batchEndProgress - batchStartProgress) * frac
                            onPercentProgress(p, statusMsg)
                        }
                    )
                } catch (batchErr: Exception) {
                    if (batchErr is CancellationException) throw batchErr
                    if (questions.size >= 3) {
                        Log.w("AiEducationalTutor", "Secondary quiz batch ${batchIdx + 1} failed, keeping ${questions.size} questions: ${batchErr.message}")
                        break
                    }
                    throw batchErr
                }

                if (rawJson.isBlank()) {
                    if (questions.size >= 3) break
                    throw AiServiceException("Aucune question n'a pu être générée pour ce document. Réessaie dans un instant.")
                }

                val parsedObjects = parseQuizItemsFromRawJson(rawJson)
                if (parsedObjects.isEmpty()) {
                    AppErrorReporter.reportNonFatal(
                        context = context ?: appContext,
                        category = "AI",
                        title = "Format JSON Quiz invalide ou incomplet",
                        details = "len=${rawJson.length}, head=${rawJson.take(180).replace("\n", " ")}",
                        docId = sourceId.orEmpty(),
                        docTitle = safeTitle,
                        screen = "QuizGen"
                    )
                    if (questions.size >= 3) break
                    throw AiServiceException("La préparation du quiz a rencontré un souci. Réessaie dans un instant.")
                }

                for (obj in parsedObjects) {
                    if (questions.size >= targetCount) break
                    val qText = cleanAiToken(obj.optString("question", obj.optString("q", "")).trim())
                    val optionsArr = obj.optJSONArray("options") ?: obj.optJSONArray("choices")
                    val optA = cleanAiToken(obj.optString("a", obj.optString("A", optionsArr?.optString(0).orEmpty())).trim())
                    val optB = cleanAiToken(obj.optString("b", obj.optString("B", optionsArr?.optString(1).orEmpty())).trim())
                    val optC = cleanAiToken(obj.optString("c", obj.optString("C", optionsArr?.optString(2).orEmpty())).trim())
                    val optD = cleanAiToken(obj.optString("d", obj.optString("D", optionsArr?.optString(3).orEmpty())).trim())
                    if (qText.isBlank() || optA.isBlank() || optB.isBlank() || optC.isBlank() || optD.isBlank()) {
                        continue
                    }
                    val normKey = qText.lowercase().replace(Regex("[^a-z0-9àâéèêëîïôöùûüç]"), "")
                    if (!seenNormalized.add(normKey)) continue
                    val rawExpl = obj.optString("explanation", obj.optString("explication", obj.optString("correction", "")))
                    val nextIdx = questions.size
                    questions.add(
                        com.example.data.model.QuizQuestionEntity(
                            id = "q_${quizId}_$nextIdx",
                            quizId = quizId,
                            questionText = qText,
                            optionA = optA,
                            optionB = optB,
                            optionC = optC,
                            optionD = optD,
                            correctOptionIndex = parseQuizCorrectIndex(obj),
                            explanation = cleanAiToken(rawExpl).ifBlank { "Référez-vous au passage correspondant du document." }
                        )
                    )
                }
                onPercentProgress(batchEndProgress, statusMsg)
            }

            if (questions.isEmpty()) {
                throw AiServiceException("Impossible d'extraire des questions valides depuis ce document.")
            }

            onPercentProgress(0.98f, "Finalisation du quiz...")
            return@withContext quizEntity.copy(totalQuestions = questions.size) to questions
        } catch (e: TimeoutCancellationException) {
            if (questions.size >= 3) {
                return@withContext quizEntity.copy(totalQuestions = questions.size) to questions
            }
            Log.e("AiEducationalTutor", "Quiz generation timed out", e)
            throw AiServiceException("Délai dépassé lors de la création du quiz. Le réseau est lent ou le service est chargé, réessaie dans un instant.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AiServiceException) {
            if (questions.size >= 3) {
                return@withContext quizEntity.copy(totalQuestions = questions.size) to questions
            }
            throw e
        } catch (e: Exception) {
            if (questions.size >= 3) {
                return@withContext quizEntity.copy(totalQuestions = questions.size) to questions
            }
            Log.e("AiEducationalTutor", "Quiz generation failed [${e.javaClass.simpleName}]: ${e.message}", e)
            AppErrorReporter.reportNonFatal(
                context = context ?: appContext,
                category = "AI",
                title = "Erreur génération Quiz",
                throwable = e,
                docId = sourceId.orEmpty(),
                docTitle = safeTitle
            )
            throw AiServiceException(formatAiErrorMessage(e, "fr"), e)
        }
    }

    /**
     * Generates flashcards strictly grounded in the real extracted document text
     * and rendered document page bitmaps (supports long documents and up to 50 items via organized batches).
     */
    suspend fun generateFlashcards(
        sourceId: String?,
        title: String,
        contentOrSummary: String,
        grade: String,
        subject: String,
        pageBitmaps: List<Bitmap> = emptyList(),
        cardCount: Int = 8,
        userDirective: String = "",
        segments: List<String> = emptyList(),
        excludedItems: List<String> = emptyList(),
        coveredPagesHint: String = "",
        onProgress: suspend (String) -> Unit = {},
        onPercentProgress: suspend (Float, String) -> Unit = { _, _ -> }
    ): Pair<com.example.data.model.FlashcardDeckEntity, List<com.example.data.model.FlashcardItemEntity>> = withContext(Dispatchers.IO) {
        val deckId = "deck_${System.currentTimeMillis()}"
        val cleanContent = contentOrSummary.trim()
        val combinedWordCount = (segments.joinToString(" ").ifBlank { cleanContent })
            .split(Regex("\\s+")).count { it.length >= 2 }
        val targetCount = cardCount.coerceIn(3, 50)

        if (pageBitmaps.isEmpty() && ((cleanContent.length < 80 && segments.isEmpty()) || combinedWordCount < 15)) {
            throw IllegalArgumentException("Contenu réel du document insuffisant pour créer des flashcards.")
        }

        val safeTitle = com.example.util.DocumentTitleResolver.resolveDisplayTitle(
            rawTitle = title,
            subject = subject,
            gradeLevel = grade
        )

        val maxPerBatch = 10
        val rawSegmentsCount = segments.count { it.isNotBlank() }.coerceAtLeast(1)
        val batchCount = if (targetCount <= maxPerBatch) {
            1
        } else {
            maxOf(
                (targetCount + maxPerBatch - 1) / maxPerBatch,
                if (rawSegmentsCount > 1) minOf(rawSegmentsCount, 5) else 1
            ).coerceIn(1, 5)
        }

        val preparedSegments = prepareTextSegments(cleanContent, segments, batchCount)
        val items = mutableListOf<com.example.data.model.FlashcardItemEntity>()
        val cleanExcluded = excludedItems.map { it.trim() }.filter { it.length >= 6 }.distinct()
        val seenNormalized = HashSet<String>().apply {
            cleanExcluded.forEach { prev ->
                add(com.example.util.StudyPageCoverageStore.normalizePromptKey(prev))
            }
        }

        try {
            for (batchIdx in 0 until batchCount) {
                currentCoroutineContext().ensureActive()
                val remaining = targetCount - items.size
                if (remaining <= 0) break

                val batchesLeft = (batchCount - batchIdx).coerceAtLeast(1)
                val idealForThisBatch = ((remaining + batchesLeft - 1) / batchesLeft).coerceIn(3, maxPerBatch)
                val batchTarget = minOf(maxPerBatch, maxOf(idealForThisBatch, if (batchesLeft == 1) remaining else idealForThisBatch))

                val batchStartProgress = 0.45f + (0.48f * batchIdx.toFloat() / batchCount.toFloat())
                val batchEndProgress = 0.45f + (0.48f * (batchIdx + 1).toFloat() / batchCount.toFloat())
                val statusMsg = if (batchCount > 1) {
                    "Création des cartes (${batchIdx + 1}/$batchCount)..."
                } else {
                    "Création des $targetCount cartes..."
                }
                onProgress(statusMsg)
                onPercentProgress(batchStartProgress, statusMsg)

                val segmentText = preparedSegments.getOrElse(batchIdx % preparedSegments.size.coerceAtLeast(1)) {
                    cleanContent
                }.ifBlank { cleanContent }.take(10_500)

                val needsVisionFallback = segmentText.length < 700 || (batchIdx == 0 && segmentText.length < 1200)
                val bitmapsForBatch = if (needsVisionFallback && pageBitmaps.isNotEmpty()) {
                    pageBitmaps
                } else {
                    emptyList()
                }

                val promptText = buildString {
                    appendLine("Tu es un professeur rigoureux (niveau $grade, matière : $subject).")
                    appendLine("Génère exactement $batchTarget cartes de mémorisation (Flashcards) en français basées EXCLUSIVEMENT sur le contenu réel du document fourni (texte extrait et/ou pages jointes).")
                    if (coveredPagesHint.isNotBlank()) {
                        appendLine("Pages ciblées pour ce paquet : $coveredPagesHint. Concentre toutes tes cartes uniquement sur ces nouvelles pages.")
                    }
                    if (batchCount > 1) {
                        appendLine("Il s'agit de la partie ${batchIdx + 1} sur $batchCount d'un paquet complet de $targetCount cartes. Couvre spécifiquement cet extrait sans doublon.")
                    }
                    appendLine()
                    appendLine("RÈGLES STRICTES :")
                    appendLine("1. Chaque carte porte sur un concept, théorème, formule, définition, vocabulaire, méthode d'exercice ou résultat précis présent dans le document.")
                    appendLine("2. INTERDIT de créer des cartes génériques sur le titre du document, la classe ou des conseils de méthode.")
                    appendLine("3. Chaque carte contient :")
                    appendLine("   - \"question\" : Question directe, formule à restituer ou notion clé (recto).")
                    appendLine("   - \"answer\" : Réponse exacte, définition complète ou démonstration concise tirée du document (verso).")
                    appendLine("4. N'utilise jamais les symboles '$' ou '$$' : écris les formules en texte lisible.")
                    val forbiddenCards = buildList {
                        addAll(cleanExcluded.takeLast(20))
                        addAll(items.takeLast(20).map { it.question })
                    }.distinct().takeLast(30)
                    if (forbiddenCards.isNotEmpty()) {
                        appendLine()
                        appendLine("CARTES DÉJÀ CRÉÉES (INTERDICTION DE RÉPÉTER OU REFORMULER CELLES-CI) :")
                        forbiddenCards.forEach { existing ->
                            appendLine("- ${existing.take(100)}")
                        }
                    }
                    if (userDirective.isNotBlank()) {
                        appendLine()
                        appendLine("DIRECTIVE PARTICULIÈRE DE L'UTILISATEUR :")
                        appendLine(userDirective.trim())
                    }
                    if (segmentText.isNotBlank()) {
                        appendLine()
                        appendLine("EXTRAIT DU DOCUMENT :")
                        appendLine(segmentText)
                    }
                }

                val rawJson = try {
                    runStructuredWithFallback(
                        promptText = promptText,
                        pageBitmaps = bitmapsForBatch,
                        target = StructuredTarget.FLASHCARDS,
                        desiredBatchItems = batchTarget,
                        onStreamProgress = { chars ->
                            val frac = (chars.toFloat() / (batchTarget * 180f)).coerceIn(0.05f, 0.95f)
                            val p = batchStartProgress + (batchEndProgress - batchStartProgress) * frac
                            onPercentProgress(p, statusMsg)
                        }
                    )
                } catch (batchErr: Exception) {
                    if (batchErr is CancellationException) throw batchErr
                    if (items.size >= 3) {
                        Log.w("AiEducationalTutor", "Secondary flashcards batch ${batchIdx + 1} failed, keeping ${items.size} cards: ${batchErr.message}")
                        break
                    }
                    throw batchErr
                }

                if (rawJson.isBlank()) {
                    if (items.size >= 3) break
                    throw AiServiceException("Aucune carte n'a pu être créée pour ce document. Réessaie dans un instant.")
                }

                val parsedCards = parseFlashcardItemsFromRawJson(rawJson)
                if (parsedCards.isEmpty()) {
                    AppErrorReporter.reportNonFatal(
                        context = context ?: appContext,
                        category = "AI",
                        title = "Format JSON Flashcards invalide ou incomplet",
                        details = "len=${rawJson.length}, head=${rawJson.take(180).replace("\n", " ")}",
                        docId = sourceId.orEmpty(),
                        docTitle = safeTitle,
                        screen = "FlashcardsGen"
                    )
                    if (items.size >= 3) break
                    throw AiServiceException("La préparation des fiches a rencontré un souci. Réessaie dans un instant.")
                }

                for (obj in parsedCards) {
                    if (items.size >= targetCount) break
                    val q = cleanAiToken(obj.optString("question", obj.optString("front", obj.optString("recto", ""))).trim())
                    val a = cleanAiToken(obj.optString("answer", obj.optString("back", obj.optString("verso", ""))).trim())
                    if (q.isNotBlank() && a.isNotBlank()) {
                        val normKey = q.lowercase().replace(Regex("[^a-z0-9àâéèêëîïôöùûüç]"), "")
                        if (!seenNormalized.add(normKey)) continue
                        val nextIdx = items.size
                        items.add(
                            com.example.data.model.FlashcardItemEntity(
                                id = "fc_${deckId}_$nextIdx",
                                deckId = deckId,
                                question = q,
                                answer = a
                            )
                        )
                    }
                }
                onPercentProgress(batchEndProgress, statusMsg)
            }

            if (items.isEmpty()) {
                throw AiServiceException("Impossible d'extraire des flashcards valides depuis ce document.")
            }

            onPercentProgress(0.98f, "Finalisation des cartes...")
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
            if (items.size >= 3) {
                val partialDeck = com.example.data.model.FlashcardDeckEntity(
                    id = deckId,
                    sourceId = sourceId,
                    title = "Fiches : $safeTitle",
                    gradeLevel = grade,
                    subject = subject,
                    cardCount = items.size,
                    masteredCount = 0
                )
                return@withContext partialDeck to items
            }
            Log.e("AiEducationalTutor", "Flashcards generation timed out", e)
            throw AiServiceException("Délai dépassé lors de la création des flashcards. Le réseau est lent ou le service est chargé, réessaie dans un instant.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AiServiceException) {
            if (items.size >= 3) {
                val partialDeck = com.example.data.model.FlashcardDeckEntity(
                    id = deckId,
                    sourceId = sourceId,
                    title = "Fiches : $safeTitle",
                    gradeLevel = grade,
                    subject = subject,
                    cardCount = items.size,
                    masteredCount = 0
                )
                return@withContext partialDeck to items
            }
            throw e
        } catch (e: Exception) {
            if (items.size >= 3) {
                val partialDeck = com.example.data.model.FlashcardDeckEntity(
                    id = deckId,
                    sourceId = sourceId,
                    title = "Fiches : $safeTitle",
                    gradeLevel = grade,
                    subject = subject,
                    cardCount = items.size,
                    masteredCount = 0
                )
                return@withContext partialDeck to items
            }
            Log.e("AiEducationalTutor", "Flashcards generation failed [${e.javaClass.simpleName}]: ${e.message}", e)
            AppErrorReporter.reportNonFatal(
                context = context ?: appContext,
                category = "AI",
                title = "Erreur génération Flashcards",
                throwable = e,
                docId = sourceId.orEmpty(),
                docTitle = safeTitle
            )
            throw AiServiceException(formatAiErrorMessage(e, "fr"), e)
        }
    }
}



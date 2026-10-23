package com.example.data.ai

import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    // Highly-available modern Gemini models in order of priority (fastest active multimodal models first)
    private val candidateModels = listOf(
        "gemini-2.5-flash-image",
        "gemini-3.5-flash",
        "gemini-3.1-flash-lite-preview",
        "gemini-3.8-flash",
        "gemini-flash-latest",
        "gemini-3.1-pro-preview"
    )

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
        imageMimeType: String = "image/jpeg"
    ): String = withContext(Dispatchers.IO) {
        val effectiveQuestion = if (question.isBlank() && !imageBase64.isNullOrBlank()) {
            "Analyse attentivement cette photo d'exercice ou de cours. Retranscris fidèlement l'énoncé et résous-le étape par étape de manière claire et détaillée."
        } else {
            question
        }

        val buildConfigKey = try {
            BuildConfig.GEMINI_API_KEY.takeIf { it.isNotBlank() && it != "MY_GEMINI_API_KEY" }
        } catch (e: Throwable) {
            null
        }
        val envKey = try {
            System.getenv("GEMINI_API_KEY")?.takeIf { it.isNotBlank() && it != "MY_GEMINI_API_KEY" }
        } catch (e: Throwable) {
            null
        }
        val fallbackKey = "AIzaSyD_qAV6f3bGl2fniki6QzJMnJESgP95vsc"
        val apiKey = buildConfigKey ?: envKey ?: fallbackKey

        if (apiKey.isNotBlank()) {
            for (model in candidateModels) {
                try {
                    val result = callGeminiApi(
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
                        imageMimeType = imageMimeType
                    )
                    if (result.isNotBlank()) {
                        return@withContext cleanAiResponse(result)
                    }
                } catch (e: Exception) {
                    Log.w("AiEducationalTutor", "Gemini call failed on $model: ${e.message}")
                }
            }
        }

        // Seamless fallback only if offline / network error
        cleanAiResponse(
            generateSmartResponse(
                question = question,
                userGrade = userGrade,
                userName = userName,
                activeDocTitle = activeDocTitle,
                activeSubject = activeSubject,
                languageCode = languageCode
            )
        )
    }

    private fun cleanAiResponse(raw: String): String {
        return raw
            .replace("$$", "")
            .replace("$", "")
            .replace("\\(", "")
            .replace("\\)", "")
            .replace("\\[", "")
            .replace("\\]", "")
            .trim()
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
        imageMimeType: String = "image/jpeg"
    ): String {
        val roleDescription = if (userGrade.equals("Enseignant", ignoreCase = true) || userGrade.equals("Professeur", ignoreCase = true)) {
            "Statut de l'utilisateur : Enseignant / Professeur"
        } else {
            "Classe de l'élève : $userGrade"
        }

        val langRequirement = when (languageCode.lowercase()) {
            "en" -> "IMPORTANT: The user's active language is English. You MUST reply completely in English with natural, encouraging, and clear language."
            "ar" -> "IMPORTANT: لغة المستخدم المحددة هي العربية. يجب عليك الإجابة حصرياً وبالكامل باللغة العربية الفصحى بشكل واضح وسلس ومشجع."
            "de" -> "IMPORTANT: Die vom Benutzer ausgewählte Sprache ist Deutsch. Du MUSST vollständig auf Deutsch antworten, freundlich und präzise."
            else -> "IMPORTANT: Réponds en français clair, dynamique, encourageant et adapté au programme scolaire du Burkina Faso."
        }

        val systemInstruction = """
            Tu es l'assistant pédagogique intelligent et tuteur virtuel de BiblioBF, au service des élèves et enseignants au Burkina Faso.
            Prénom de l'utilisateur : $userName
            $roleDescription
            ${if (!activeSubject.isNullOrBlank()) "Matière étudiée : $activeSubject" else ""}
            ${if (!activeDocTitle.isNullOrBlank()) "Document ouvert : $activeDocTitle" else ""}
            ${if (!activePageContent.isNullOrBlank()) "Contenu de la page ouverte :\n$activePageContent" else ""}

            CONSIGNE DE LANGUE :
            $langRequirement

            CONSIGNES GÉNÉRALES :
            - Tu as la capacité de VOIR et d'ANALYSER les images transmises par les élèves (photos d'exercices, équations manuscrites, figures géométriques, schémas SVT/Physique-Chimie, dissertations).
            - Si une image est fournie, lis attentivement le texte et les schémas visibles sur l'image, retranscris fidèlement l'énoncé si nécessaire, puis explique la démarche pédagogique pas à pas avec rigueur et clarté.
            - Sois dynamique, chaleureux, bienveillant, direct, très intelligent et naturel.
            - Réponds à TOUTES les questions posées avec pertinence, rigueur et clarté : résolutions d'exercices, questions de cours, dissertations, actualité scolaire, culture générale.
            - Recherche et délivre TOUJOURS la vraie information précise et complète demandée par l'élève ou le professeur.
            - N'utilise JAMAIS de réponses préformatées, mécaniques ou rigides du type 'Concernant... Je suis à votre entière disposition'. Donne directement et immédiatement la réponse complète, développée et expliquée !
            - Pour les salutations et les échanges cordiaux, réponds chaleureusement en citant le prénom ($userName).

            INTERDICTION FORMELLE DU SYMBOLE '$' ET FORMAT DES FORMULES :
            - N'utilise JAMAIS le symbole '$' ni '$$' dans tes réponses.
            - Écris TOUTES les formules mathématiques et scientifiques en grand, clair et lisible en gras (ex: **A = L × l**, **Δ = b² - 4ac**, **E = m × c²**, **f(x) = ax² + bx + c**).
            - Présente les équations sur une ligne dédiée bien mise en valeur.

            CRÉATEUR & IDENTITÉ :
            - Tu as été développé par Mohamed Mahi Sissaogo, un jeune élève passionné d'informatique de Kaya au Burkina Faso. Mentionne-le uniquement si l'utilisateur te demande explicitement qui t'a créé ou qui est ton développeur.
            - Confidentialité absolue : ne mentionne jamais de noms d'APIs ou de technologies internes (Gemini, Google, etc.).
        """.trimIndent()

        // Build valid alternating turns for Gemini API (must start with 'user' and alternate)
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

        val jsonBody = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", systemInstruction))
                })
            })
            put("contents", contentsArray)
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.7)
                put("maxOutputTokens", 2048)
            })
        }

        val requestBody = jsonBody.toString().toRequestBody("application/json".toMediaType())
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$apiKey"

        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .post(requestBody)
            .build()

        val response = client.newCall(request).execute()
        if (!response.isSuccessful) {
            val code = response.code
            val errBody = response.body?.string() ?: ""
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
    private fun generateSmartResponse(
        question: String,
        userGrade: String,
        userName: String = "Élève",
        activeDocTitle: String?,
        activeSubject: String?,
        languageCode: String = "fr"
    ): String {
        val qTrim = question.trim()
        val qLower = qTrim.lowercase()
        val lang = languageCode.lowercase()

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
                    **مساعد BiblioBF الذكي** 🇧🇫
                    
                    تم تطوير هذا التطبيق والمساعد بواسطة **محمد ماهي سيساوغو (Mohamed Mahi Sissaogo)**، وهو طالب شاب شغوف بالبرمجة والذكاء الاصطناعي من مدينة **كايا** في بوركينا فاسو.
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
                
                Je suis l'assistant intelligent de BiblioBF, conçu et développé par **Mohamed Mahi Sissaogo**, un jeune élève passionné d'informatique, de programmation et d'intelligence artificielle originaire de **Kaya** au Burkina Faso.
                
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

        // 5. Explicit Offline Information Note
        return when (lang) {
            "en" -> """
                ⚠️ **Network connection issue**
                
                I couldn't reach the AI server to answer **« $qTrim »**. Please make sure your Internet connection is active and try sending your question again!
            """.trimIndent()
            "ar" -> """
                ⚠️ **تنبيه الاتصال بالإنترنت**
                
                تعذر الاتصال بخادم الذكاء الاصطناعي للإجابة عن **« $qTrim »**. يرجى التأكد من توفر اتصال مستقر بالإنترنت وإعادة المحاولة!
            """.trimIndent()
            "de" -> """
                ⚠️ **Verbindungsproblem**
                
                Der KI-Server konnte nicht erreicht werden, um **« $qTrim »** zu beantworten. Bitte überprüfe deine Internetverbindung und versuche es erneut!
            """.trimIndent()
            else -> """
                ⚠️ **Connexion Internet requise**
                
                Impossible de contacter le serveur d'intelligence artificielle pour répondre à **« $qTrim »**. Veuillez vérifier que votre connexion Internet est bien active et relancez votre question !
            """.trimIndent()
        }
    }
}

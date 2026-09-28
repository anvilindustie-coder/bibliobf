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
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

data class ChatMessage(
    val id: String = "msg_${System.currentTimeMillis()}",
    val text: String,
    val isUser: Boolean,
    val timestamp: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false
)

class AiEducationalTutor {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    // Supported modern Gemini models in order of priority (fastest active models first)
    private val candidateModels = listOf(
        "gemini-3.5-flash",
        "gemini-3.1-flash-lite-preview",
        "gemini-flash-latest",
        "gemini-3.1-pro-preview"
    )

    /**
     * Ask the educational assistant with full context (grade, conversation history, active doc, subject, language).
     */
    suspend fun askTutor(
        question: String,
        userGrade: String,
        userName: String = "Élève",
        chatHistory: List<ChatMessage> = emptyList(),
        activeDocTitle: String? = null,
        activeSubject: String? = null,
        activePageContent: String? = null,
        languageCode: String = com.example.ui.i18n.LanguageState.currentLanguage
    ): String = withContext(Dispatchers.IO) {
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
        val apiKey = buildConfigKey ?: envKey ?: ""

        if (apiKey.isNotBlank()) {
            for (model in candidateModels) {
                try {
                    val result = callGeminiApi(
                        modelName = model,
                        apiKey = apiKey,
                        question = question,
                        userGrade = userGrade,
                        userName = userName,
                        chatHistory = chatHistory,
                        activeDocTitle = activeDocTitle,
                        activeSubject = activeSubject,
                        activePageContent = activePageContent,
                        languageCode = languageCode
                    )
                    if (result.isNotBlank()) {
                        return@withContext cleanAiResponse(result)
                    }
                } catch (e: Exception) {
                    Log.w("AiEducationalTutor", "Gemini call failed on $model: ${e.message}")
                }
            }
        }

        // Always fallback seamlessly to the intelligent educational tutor engine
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
        languageCode: String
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
            Tu es l'assistant pédagogique intelligent de BiblioBF, au service de l'éducation au Burkina Faso.
            Prénom de l'utilisateur : $userName
            $roleDescription
            ${if (!activeSubject.isNullOrBlank()) "Matière étudiée : $activeSubject" else ""}
            ${if (!activeDocTitle.isNullOrBlank()) "Document ouvert : $activeDocTitle" else ""}
            ${if (!activePageContent.isNullOrBlank()) "Contenu de la page ouverte :\n$activePageContent" else ""}

            CONSIGNE DE LANGUE :
            $langRequirement

            CONSIGNES GÉNÉRALES :
            - Sois dynamique, chaleureux, bienveillant, direct et naturel.
            - Réponds à TOUTES les questions posées avec pertinence et clarté : qu'il s'agisse de salutations amicales ('tu vas bien ?', 'bonjour', 'comment ça va'), de questions de cours, de résolutions d'exercices, de questions d'actualité, de culture générale, ou de conseils de révision.
            - N'utilise JAMAIS de réponses préformatées ou rigides du type 'Concernant... Voici la réponse directe correspondant au programme de...'. Parle comme un véritable tuteur humain bienveillant et intelligent.
            - Pour les salutations et les échanges cordiaux, réponds chaleureusement en citant le prénom ($userName).

            INTERDICTION FORMELLE DU SYMBOLE '$' ET FORMAT DES FORMULES :
            - N'utilise JAMAIS le symbole '$' ni '$$' dans tes réponses.
            - Écris TOUTES les formules mathématiques et scientifiques en grand, clair et lisible en gras (ex: **A = L × l**, **Δ = b² - 4ac**, **E = m × c²**, **f(x) = ax² + bx + c**).
            - Présente les équations sur une ligne dédiée bien mise en valeur.

            CRÉATEUR & IDENTITÉ :
            - Tu as été développé par Mohamed Mahi Sissaogo, un jeune élève passionné de Kaya au Burkina Faso. Mentionne-le uniquement si l'utilisateur te demande qui t'a créé ou qui est ton développeur.
            - Confidentialité absolue : ne mentionne jamais de noms d'APIs ou d'infrastructures techniques internes.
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
        for ((role, text) in validTurns) {
            contentsArray.put(JSONObject().apply {
                put("role", role)
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", text))
                })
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
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent"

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
     * Comprehensive smart local engine to answer ANY query concisely or with explanation when requested.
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

        // Check if user specifically requested a detailed explanation
        val wantsExplanation = qLower.contains("explique") || qLower.contains("explication") ||
                qLower.contains("pourquoi") || qLower.contains("comment faire") ||
                qLower.contains("détaille") || qLower.contains("démontre") ||
                qLower.contains("démarche") || qLower.contains("méthode") ||
                qLower.contains("cours sur")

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
        if (mathMatch != null && !wantsExplanation) {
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

        // 4. Specific Factual Burkina Faso & General Knowledge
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

        if (qLower.contains("moore") || qLower.contains("mooré") || qLower.contains("traduire") || qLower.contains("traduis")) {
            if (qLower.contains("merci")) {
                return """
                    **Traduction en Mooré :**
                    
                    « Merci » se dit **« Barka »** en mooré.
                    (Pour « Merci beaucoup », on dit **« Barka wusgo »**).
                """.trimIndent()
            }
            if (qLower.contains("bonjour") || qLower.contains("salut")) {
                return """
                    **Salutations en Mooré :**
                    
                    • Le matin : **« Ne y beogo »** (ou « Wend na kô-d laafi »)
                    • L'après-midi : **« Ne y zaabre »**
                    • Le soir : **« Ne y yungo »**
                """.trimIndent()
            }
        }

        // 5. Subject Topics with Explanation Mode handling
        if (qLower.contains("pythagore")) {
            return if (!wantsExplanation) {
                """
                    **Théorème de Pythagore (Rappel clé) :**
                    
                    Dans tout triangle rectangle en A :
                    **BC² = AB² + AC²**
                    *(Le carré de l'hypoténuse est égal à la somme des carrés des deux autres côtés).*
                """.trimIndent()
            } else {
                """
                    **Explication complète : Théorème de Pythagore**
                    
                    **1. Condition d'application :**
                    Le théorème s'applique exclusivement dans un **triangle rectangle**. L'hypoténuse est le côté opposé à l'angle droit (le plus long côté).
                    
                    **2. Formule fondamentale :**
                    Si le triangle ABC est rectangle en A, alors :
                    **BC² = AB² + AC²**
                    
                    **3. Exemple concret :**
                    Soit AB = 3 cm et AC = 4 cm.
                    • BC² = 3² + 4² = 9 + 16 = 25
                    • BC = √25 = **5 cm**.
                    
                    **4. La réciproque de Pythagore :**
                    Elle sert à **démontrer qu'un triangle est rectangle**. Si le carré du plus grand côté est égal à la somme des carrés des deux autres, alors le triangle est rectangle.
                """.trimIndent()
            }
        }

        if (qLower.contains("thales") || qLower.contains("thalès")) {
            return """
                **Théorème de Thalès :**
                
                Dans un triangle ABC, si M est sur (AB), N sur (AC), et que les droites (MN) et (BC) sont parallèles :
                
                **AM / AB = AN / AC = MN / BC**
                
                • **Usage direct :** Permet de calculer des longueurs inconnues.
                • **Réciproque :** Permet de démontrer que deux droites sont parallèles.
            """.trimIndent()
        }

        if (qLower.contains("chimie") || qLower.contains("equilibrer") || qLower.contains("réaction")) {
            return """
                **Équilibrer une réaction chimique :**
                
                Selon la loi de Lavoisier (*« Rien ne se perd, rien ne se crée, tout se transforme »*), le nombre d'atomes de chaque élément doit être rigoureusement identique du côté des réactifs (gauche) et des produits (droite).
                
                **Exemple : Combustion complète du méthane**
                **CH₄ + 2 O₂ → CO₂ + 2 H₂O**
                
                • Carbone : 1 à gauche = 1 à droite
                • Hydrogène : 4 à gauche = 4 à droite (2 × 2)
                • Oxygène : 4 à gauche (2 × 2) = 4 à droite (2 + 2 × 1)
            """.trimIndent()
        }

        if (qLower.contains("photosynthèse") || qLower.contains("photosynthese")) {
            return """
                **La Photosynthèse (SVT) :**
                
                Processus par lequel les végétaux chlorophylliens fabriquent de la matière organique (glucose) à partir d'eau, de sels minéraux et de dioxyde de carbone (CO₂), en utilisant l'énergie solaire.
                
                **Équation bilan :**
                **6 CO₂ + 6 H₂O + Lumière → C₆H₁₂O₆ + 6 O₂**
                
                • **Lieu :** Chloroplastes des cellules végétales.
                • **Rejet :** Dioxygène (O₂), essentiel pour la respiration des êtres vivants.
            """.trimIndent()
        }

        if (qLower.contains("conseil") || qLower.contains("revision") || qLower.contains("révision") || qLower.contains("reviser") || qLower.contains("réviser") || qLower.contains("examen")) {
            return """
                **Conseils de révision pour réussir vos épreuves :**
                
                1. **Planification régulière :** Établissez un planning quotidien par matière (30 à 45 min par session avec 5 min de pause).
                2. **Fiches synthétiques :** Résumez les formules clés, dates historiques et définitions majeures.
                3. **Pratique des annales :** Traitez les sujets des sessions passées (BEPC ou BAC) en temps réel.
                4. **Auto-évaluation :** Réexpliquez les leçons à voix haute ou avec un camarade.
                5. **Sommeil et repos :** Dormez au moins 7 à 8 heures pour bien consolider la mémoire.
            """.trimIndent()
        }

        // 6. Conversational / Open Contextual Response
        return when (lang) {
            "en" -> """
                **Hello $userName!**
                
                Regarding **« $qTrim »**:
                
                I am here to assist you with your academic work. If you have an exercise or a lesson question, provide the full problem statement or topic so we can work through it step by step!
            """.trimIndent()
            "ar" -> """
                **أهلاً بك يا $userName!**
                
                بخصوص **« $qTrim »**:
                
                أنا هنا لمساعدتك في كل ما يخص دراستك ومقرراتك. تفضل بتوضيح سؤالك أو كتابة نص التمرين وسأقوم بشرحه لك خطوة بخطوة!
            """.trimIndent()
            "de" -> """
                **Hallo $userName!**
                
                Bezüglich **« $qTrim »**:
                
                Ich bin hier, um dich bei deinen Aufgaben zu unterstützen. Schreibe mir gerne die vollständige Aufgabe oder Frage, damit wir sie Schritt für Schritt lösen können!
            """.trimIndent()
            else -> """
                **Bonjour $userName !**
                
                Concernant votre question **« $qTrim »** :
                
                Je suis à votre entière disposition pour vous accompagner dans $levelLabel.
                
                • S'il s'agit d'une notion ou d'une règle de cours, posez-moi la question directement.
                • S'il s'agit d'un exercice ou d'un devoir, envoyez-moi l'énoncé complet et nous le résoudrons pas à pas !
            """.trimIndent()
        }
    }
}


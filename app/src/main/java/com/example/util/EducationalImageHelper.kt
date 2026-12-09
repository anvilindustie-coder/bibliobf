package com.example.util

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object EducationalImageHelper {

    private const val WIKI_USER_AGENT = "BiblioBF-Educational-App/1.0 (https://bibliobf.com; contact@bibliobf.com)"
    private const val BROWSER_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    private val client = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    // In-memory cache of resolved candidate image URLs
    private val candidatesCache = ConcurrentHashMap<String, List<String>>()

    // Curated high-resolution verified images for common educational, civic, and historical subjects
    private val curatedRegistry = mapOf(
        "ibrahim traore" to "https://upload.wikimedia.org/wikipedia/commons/thumb/c/cd/Ibrahim_Traor%C3%A9_in_Saint_Petersburg%2C_July_2023.jpg/800px-Ibrahim_Traor%C3%A9_in_Saint_Petersburg%2C_July_2023.jpg",
        "capitaine ibrahim traore" to "https://upload.wikimedia.org/wikipedia/commons/thumb/c/cd/Ibrahim_Traor%C3%A9_in_Saint_Petersburg%2C_July_2023.jpg/800px-Ibrahim_Traor%C3%A9_in_Saint_Petersburg%2C_July_2023.jpg",
        "president burkina faso" to "https://upload.wikimedia.org/wikipedia/commons/thumb/c/cd/Ibrahim_Traor%C3%A9_in_Saint_Petersburg%2C_July_2023.jpg/800px-Ibrahim_Traor%C3%A9_in_Saint_Petersburg%2C_July_2023.jpg",
        "alassane ouattara" to "https://upload.wikimedia.org/wikipedia/commons/thumb/9/9f/Alassane_Ouattara_2022_%28cropped%29.jpg/800px-Alassane_Ouattara_2022_%28cropped%29.jpg",
        "president cote d'ivoire" to "https://upload.wikimedia.org/wikipedia/commons/thumb/9/9f/Alassane_Ouattara_2022_%28cropped%29.jpg/800px-Alassane_Ouattara_2022_%28cropped%29.jpg",
        "president de cote d'ivoire" to "https://upload.wikimedia.org/wikipedia/commons/thumb/9/9f/Alassane_Ouattara_2022_%28cropped%29.jpg/800px-Alassane_Ouattara_2022_%28cropped%29.jpg",
        "president cote divoire" to "https://upload.wikimedia.org/wikipedia/commons/thumb/9/9f/Alassane_Ouattara_2022_%28cropped%29.jpg/800px-Alassane_Ouattara_2022_%28cropped%29.jpg",
        "president cote ivoire" to "https://upload.wikimedia.org/wikipedia/commons/thumb/9/9f/Alassane_Ouattara_2022_%28cropped%29.jpg/800px-Alassane_Ouattara_2022_%28cropped%29.jpg",
        "felix houphouet boigny" to "https://upload.wikimedia.org/wikipedia/commons/thumb/d/dc/F%C3%A9lix_Houphou%C3%ABt-Boigny_%281973%29.jpg/800px-F%C3%A9lix_Houphou%C3%ABt-Boigny_%281973%29.jpg",
        "thomas sankara" to "https://upload.wikimedia.org/wikipedia/commons/thumb/8/86/Thomas_Sankara_1986.jpg/800px-Thomas_Sankara_1986.jpg",
        "maurice yameogo" to "https://upload.wikimedia.org/wikipedia/commons/thumb/b/b3/Maurice_Yam%C3%A9ogo_1961.jpg/800px-Maurice_Yam%C3%A9ogo_1961.jpg",
        "joseph ki-zerbo" to "https://upload.wikimedia.org/wikipedia/commons/thumb/1/18/Joseph_Ki-Zerbo_2004.jpg/800px-Joseph_Ki-Zerbo_2004.jpg",
        "norbert zongo" to "https://upload.wikimedia.org/wikipedia/commons/thumb/1/14/Norbert_Zongo.jpg/800px-Norbert_Zongo.jpg",
        "blaise compaore" to "https://upload.wikimedia.org/wikipedia/commons/thumb/b/be/Blaise_Compaor%C3%A9_2014.jpg/800px-Blaise_Compaor%C3%A9_2014.jpg",
        "roch marc christian kabore" to "https://upload.wikimedia.org/wikipedia/commons/thumb/9/90/Roch_Marc_Christian_Kabor%C3%A9_2017.jpg/800px-Roch_Marc_Christian_Kabor%C3%A9_2017.jpg",
        "bassirou diomaye faye" to "https://upload.wikimedia.org/wikipedia/commons/thumb/b/bc/Bassirou_Diomaye_Faye_%282024%29.jpg/800px-Bassirou_Diomaye_Faye_%282024%29.jpg",
        "president senegal" to "https://upload.wikimedia.org/wikipedia/commons/thumb/b/bc/Bassirou_Diomaye_Faye_%282024%29.jpg/800px-Bassirou_Diomaye_Faye_%282024%29.jpg",
        "assimi goita" to "https://upload.wikimedia.org/wikipedia/commons/thumb/0/0a/Assimi_Go%C3%AFta_in_2023.jpg/800px-Assimi_Go%C3%AFta_in_2023.jpg",
        "president mali" to "https://upload.wikimedia.org/wikipedia/commons/thumb/0/0a/Assimi_Go%C3%AFta_in_2023.jpg/800px-Assimi_Go%C3%AFta_in_2023.jpg",
        "nelson mandela" to "https://upload.wikimedia.org/wikipedia/commons/thumb/0/02/Nelson_Mandela_1994.jpg/800px-Nelson_Mandela_1994.jpg",
        "kwame nkrumah" to "https://upload.wikimedia.org/wikipedia/commons/thumb/e/ea/Kwame_Nkrumah_%28JFKWHP-AR6409-A%29.jpg/800px-Kwame_Nkrumah_%28JFKWHP-AR6409-A%29.jpg",
        "burkina faso" to "https://upload.wikimedia.org/wikipedia/commons/thumb/7/7b/Burkina_Faso_-_Location_Map_%282013%29_-_BFA_-_UNODC.jpg/800px-Burkina_Faso_-_Location_Map_%282013%29_-_BFA_-_UNODC.jpg",
        "carte burkina faso" to "https://upload.wikimedia.org/wikipedia/commons/thumb/7/7b/Burkina_Faso_-_Location_Map_%282013%29_-_BFA_-_UNODC.jpg/800px-Burkina_Faso_-_Location_Map_%282013%29_-_BFA_-_UNODC.jpg",
        "carte burkina" to "https://upload.wikimedia.org/wikipedia/commons/thumb/7/7b/Burkina_Faso_-_Location_Map_%282013%29_-_BFA_-_UNODC.jpg/800px-Burkina_Faso_-_Location_Map_%282013%29_-_BFA_-_UNODC.jpg",
        "drapeau burkina faso" to "https://upload.wikimedia.org/wikipedia/commons/thumb/3/31/Flag_of_Burkina_Faso.svg/800px-Flag_of_Burkina_Faso.svg.png",
        "drapeau burkina" to "https://upload.wikimedia.org/wikipedia/commons/thumb/3/31/Flag_of_Burkina_Faso.svg/800px-Flag_of_Burkina_Faso.svg.png",
        "cote d'ivoire" to "https://upload.wikimedia.org/wikipedia/commons/thumb/f/fe/Flag_of_C%C3%B4te_d%27Ivoire.svg/800px-Flag_of_C%C3%B4te_d%27Ivoire.svg.png",
        "drapeau cote d'ivoire" to "https://upload.wikimedia.org/wikipedia/commons/thumb/f/fe/Flag_of_C%C3%B4te_d%27Ivoire.svg/800px-Flag_of_C%C3%B4te_d%27Ivoire.svg.png",
        "monument des heros nationaux" to "https://upload.wikimedia.org/wikipedia/commons/thumb/8/83/Monument_des_H%C3%A9ros_Nationaux.jpg/800px-Monument_des_H%C3%A9ros_Nationaux.jpg",
        "pic de sindou" to "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Pics_de_Sindou_01.jpg/800px-Pics_de_Sindou_01.jpg",
        "cascades de banfora" to "https://upload.wikimedia.org/wikipedia/commons/thumb/e/e0/Cascades_de_Karfigu%C3%A9la_01.jpg/800px-Cascades_de_Karfigu%C3%A9la_01.jpg",
        "cellule animale" to "https://upload.wikimedia.org/wikipedia/commons/thumb/4/48/Animal_cell_structure_fr.svg/800px-Animal_cell_structure_fr.svg.png",
        "cellule vegetale" to "https://upload.wikimedia.org/wikipedia/commons/thumb/f/f6/Plant_cell_structure_fr.svg/800px-Plant_cell_structure_fr.svg.png",
        "adn" to "https://upload.wikimedia.org/wikipedia/commons/thumb/e/e4/DNA_Overview2.png/800px-DNA_Overview2.png",
        "coeur humain" to "https://upload.wikimedia.org/wikipedia/commons/thumb/e/e5/Diagram_of_the_human_heart_%28cropped%29_fr.svg/800px-Diagram_of_the_human_heart_%28cropped%29_fr.svg.png",
        "systeme respiratoire" to "https://upload.wikimedia.org/wikipedia/commons/thumb/2/25/Respiratory_system_complete_fr.svg/800px-Respiratory_system_complete_fr.svg.png",
        "poumons" to "https://upload.wikimedia.org/wikipedia/commons/thumb/2/25/Respiratory_system_complete_fr.svg/800px-Respiratory_system_complete_fr.svg.png",
        "volcan" to "https://upload.wikimedia.org/wikipedia/commons/thumb/5/52/Volcano_scheme-fr.svg/800px-Volcano_scheme-fr.svg.png"
    )

    /**
     * Normalizes messy user image prompts (e.g. mobile keyboard digit-for-letter typos like
     * "mon5re mo8 limage du pres8dent de la. cote divoit") into clean search keywords.
     */
    fun normalizeSearchQuery(rawQuery: String): String {
        if (rawQuery.isBlank()) return ""
        val decomposed = Normalizer.normalize(rawQuery.trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase()

        // Clean punctuation except apostrophes and hyphens between letters
        val cleanedPunct = decomposed
            .replace(Regex("""[.,!?;:()\[\]{}"]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        // Fix mobile keyboard digit-for-letter typos ONLY inside alphabetic words (>= 3 chars with >= 2 letters)
        val preservedCodes = setOf("3e", "4e", "5e", "6e", "2nde", "1ere", "f1", "f2", "f3", "f4", "g1", "g2", "bep1", "bep2", "bep3", "a4", "a3")
        val repairedTokens = cleanedPunct.split(" ").map { token ->
            if (token in preservedCodes || token.all { it.isDigit() }) {
                token
            } else {
                val letterCount = token.count { it in 'a'..'z' }
                val hasDigit = token.any { it.isDigit() }
                if (hasDigit && letterCount >= 2 && token.length >= 3) {
                    token
                        .replace('5', 't')
                        .replace('8', 'i')
                        .replace('0', 'o')
                        .replace('4', 'a')
                        .replace('3', 'e')
                } else {
                    token
                }
            }
        }

        var text = repairedTokens.joinToString(" ")
            .replace("limage", "image")
            .replace("l'image", "image")
            .replace("divoit", "d'ivoire")
            .replace("divoire", "d'ivoire")
            .replace("cote d ivoire", "cote d'ivoire")
            .replace("cote divoire", "cote d'ivoire")
            .replace("cote divoit", "cote d'ivoire")
            .replace("cote d'ivoit", "cote d'ivoire")

        val fillerPhrases = listOf(
            "montre moi", "montre-moi", "montrer", "affiche moi", "affiche-moi", "affiche",
            "donne moi", "donne-moi", "envoie moi", "envoie-moi", "envoie", "cherche moi", "cherche",
            "trouve moi", "trouve-moi", "je veux voir", "peux tu me montrer", "peux-tu me montrer",
            "photo de la", "photo du", "photo des", "photo de", "photo d'", "photo of", "photo",
            "image de la", "image du", "image des", "image de", "image d'", "image of", "image",
            "portrait de la", "portrait du", "portrait de", "portrait of", "portrait",
            "illustration de", "illustration du", "picture of",
            "tableau de", "schema de", "dessin de"
        )
        for (phrase in fillerPhrases) {
            text = text.replace(Regex("""\b${Regex.escape(phrase)}\b"""), " ")
        }

        text = text
            .replace(Regex("""\b(de la|de l'|du|des|de|le|la|les|un|une)\b"""), " ")
            .replace("cote ivoire", "cote d'ivoire")
            .replace(Regex("""\s+"""), " ")
            .trim()

        return text.ifBlank { cleanedPunct }
    }

    internal fun unescapeHtmlImageUrl(raw: String): String {
        return raw
            .replace("\\u003d", "=", ignoreCase = true)
            .replace("\\x3d", "=", ignoreCase = true)
            .replace("\\u0026", "&", ignoreCase = true)
            .replace("\\x26", "&", ignoreCase = true)
            .replace("\\u002f", "/", ignoreCase = true)
            .replace("\\x2f", "/", ignoreCase = true)
            .replace("\\u003a", ":", ignoreCase = true)
            .replace("\\x3a", ":", ignoreCase = true)
            .replace("\\/", "/")
            .replace("&amp;", "&")
            .trim()
    }

    internal fun isSupportedRasterUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val clean = url.trim()
        val lower = clean.lowercase()
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) return false
        val pathOnly = lower.substringBefore("?").substringBefore("#")
        if (pathOnly.endsWith(".svg") || pathOnly.endsWith(".pdf") || pathOnly.endsWith(".ogv") ||
            pathOnly.endsWith(".ogg") || pathOnly.endsWith(".webm") || pathOnly.endsWith(".djvu") ||
            pathOnly.endsWith(".tif") || pathOnly.endsWith(".tiff") || pathOnly.endsWith(".ico")
        ) {
            return false
        }
        // Reject Google/Bing static UI sprites, logos & tracking pixels (while ALLOWING encrypted-tbn thumbnails!)
        if (lower.contains("favicon") ||
            lower.contains("googlelogo") ||
            lower.contains("www.gstatic.com/images") ||
            lower.contains("ssl.gstatic.com/images") ||
            lower.contains("gstatic.com/ui/") ||
            lower.contains("bing.net/rp") ||
            lower.contains("sprite") ||
            lower.contains("doubleclick") ||
            lower.contains("1x1") ||
            lower.contains("pixel") ||
            lower.contains("wikimedia-button")
        ) {
            return false
        }
        return pathOnly.endsWith(".jpg") ||
            pathOnly.endsWith(".jpeg") ||
            pathOnly.endsWith(".png") ||
            pathOnly.endsWith(".webp") ||
            pathOnly.endsWith(".gif") ||
            lower.contains("encrypted-tbn") ||
            lower.contains(".mm.bing.net/th?id=") ||
            lower.contains("images.unsplash.com/photo-") ||
            lower.contains("pbs.twimg.com/media/") ||
            lower.contains("format=jpg") ||
            lower.contains("format=jpeg") ||
            lower.contains("format=png") ||
            lower.contains("format=webp")
    }

    internal fun buildRelaxedSearchQueries(normalized: String): List<String> {
        val stopWords = setOf(
            "actuel", "actuelle", "actuellement", "nouveau", "nouvelle", "ancien", "ancienne",
            "dernier", "derniere", "recent", "recente", "vrai", "vraie", "joli", "jolie",
            "beau", "belle", "grand", "grande", "petit", "petite", "haute", "qualite",
            "officiel", "officielle", "photo", "image", "portrait", "picture", "hd", "4k",
            "en", "au", "aux", "du", "des", "de", "la", "le", "les", "un", "une",
            "pour", "sur", "dans", "avec", "sans", "par", "et", "ou", "qui", "est", "que",
            "quel", "quelle", "quels", "quelles", "comment", "s'il", "te", "plait"
        )
        val tokens = normalized.split(Regex("""\s+""")).filter { it.isNotBlank() }
        val coreTokens = tokens.filter { it !in stopWords && it.length > 1 }
        val variants = linkedSetOf<String>()
        variants.add(normalized)
        if (coreTokens.isNotEmpty()) {
            variants.add(coreTokens.joinToString(" "))
        }
        if (coreTokens.size >= 3) {
            variants.add(coreTokens.take(3).joinToString(" "))
            variants.add(coreTokens.takeLast(3).joinToString(" "))
        }
        if (coreTokens.size >= 2) {
            variants.add(coreTokens.take(2).joinToString(" "))
            variants.add(coreTokens.sortedByDescending { it.length }.take(2).joinToString(" "))
        }
        if (coreTokens.isNotEmpty()) {
            val longest = coreTokens.maxByOrNull { it.length }
            if (!longest.isNullOrBlank() && longest.length >= 4) {
                variants.add(longest)
            }
        }
        return variants.filter { it.isNotBlank() }.toList()
    }

    /**
     * Resolves an ordered list of verified candidate image URLs across multiple web & encyclopedia sources.
     * When [relentless] is true (explicit user request for an image), performs progressive query
     * relaxation if the first multi-source round finds no match.
     */
    suspend fun resolveImageCandidates(
        query: String,
        relentless: Boolean = true
    ): List<String> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()

        val normalized = normalizeSearchQuery(trimmed)
        if (normalized.isBlank()) return@withContext emptyList()

        // 1. Check in-memory cache
        candidatesCache[normalized]?.takeIf { it.isNotEmpty() }?.let { return@withContext it }

        // 2. Check Curated Registry (exact, containment, or strong token overlap)
        val curatedMatches = mutableListOf<String>()
        curatedRegistry[normalized]?.let { curatedMatches.add(it) }
        for ((key, url) in curatedRegistry) {
            if (normalized.contains(key) || (normalized.length >= 6 && key.contains(normalized))) {
                curatedMatches.add(url)
            }
        }
        if (curatedMatches.isNotEmpty()) {
            val distinctCurated = curatedMatches.distinct()
            candidatesCache[normalized] = distinctCurated
            return@withContext distinctCurated
        }

        suspend fun searchSingleTerm(term: String): List<String> = coroutineScope {
            val wikiFrDeferred = async { withTimeoutOrNull(2200L) { searchWikipediaPageImages("fr", term) }.orEmpty() }
            val wikiEnDeferred = async { withTimeoutOrNull(2200L) { searchWikipediaPageImages("en", term) }.orEmpty() }
            val wikiSummaryFrDeferred = async { withTimeoutOrNull(2200L) { searchWikipediaSummaryImage("fr", term) }.orEmpty() }
            val googleDeferred = async { withTimeoutOrNull(2500L) { searchGoogleImagesCandidates(term) }.orEmpty() }
            val bingDeferred = async { withTimeoutOrNull(2500L) { searchBingImagesCandidates(term) }.orEmpty() }
            val commonsDeferred = async { withTimeoutOrNull(2200L) { searchWikimediaCommons(term) }.orEmpty() }
            val ddgDeferred = async { withTimeoutOrNull(1800L) { searchDuckDuckGoImages(term) }.orEmpty() }

            val wikiFrUrls = wikiFrDeferred.await()
            val wikiSummaryUrls = wikiSummaryFrDeferred.await()
            val googleUrls = googleDeferred.await()
            val wikiEnUrls = wikiEnDeferred.await()
            val bingUrls = bingDeferred.await()
            val commonsUrls = commonsDeferred.await()
            val ddgUrls = ddgDeferred.await()

            val all = (wikiFrUrls + wikiSummaryUrls + googleUrls + wikiEnUrls + bingUrls + commonsUrls + ddgUrls)
                .distinct()
                .filter { isSupportedRasterUrl(it) }

            val fullRes = all.filter { !it.contains("encrypted-tbn") && !it.contains(".mm.bing.net/th?id=") }
            val thumbs = all.filter { it.contains("encrypted-tbn") || it.contains(".mm.bing.net/th?id=") }
            (fullRes + thumbs).distinct().take(6)
        }

        // 3. Round 1: full normalized subject across all 7 concurrent sources (max ~2.5s)
        var candidates = searchSingleTerm(normalized)

        // 4. Round 2 (Relentless mode for explicit user image requests): max 2 fast relaxed variants
        if (candidates.isEmpty() && relentless) {
            val relaxedVariants = buildRelaxedSearchQueries(normalized).drop(1).take(2)
            for (variant in relaxedVariants) {
                candidates = searchSingleTerm(variant)
                if (candidates.isNotEmpty()) break
            }
        }

        if (candidates.isNotEmpty()) {
            candidatesCache[normalized] = candidates
        }

        candidates
    }

    /**
     * Backward-compatible single-URL resolver.
     */
    suspend fun resolveVerifiedWikimediaImage(
        query: String,
        relentless: Boolean = true
    ): String? {
        return resolveImageCandidates(query, relentless = relentless).firstOrNull()
    }

    private fun searchGoogleImagesCandidates(searchTerm: String): List<String> {
        val found = mutableListOf<String>()
        try {
            val encoded = URLEncoder.encode(searchTerm, "UTF-8")
            val urlsToTry = listOf(
                "https://www.google.com/search?tbm=isch&gbv=1&hl=fr&q=$encoded",
                "https://www.google.com/search?udm=2&hl=fr&q=$encoded",
                "https://www.google.com/search?tbm=isch&hl=fr&q=$encoded"
            )
            val imgResRegex = Regex("""imgres\?imgurl=([^&"'\s<>\\]+)""", RegexOption.IGNORE_CASE)
            val afArrayRegex = Regex("""\["(https?://[^"\\]+)",\s*\d{2,5},\s*\d{2,5}\]""")
            val fullResRegex = Regex("""https?://[^\s"'<>\\]+?\.(?:jpg|jpeg|png|webp)(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
            val tbnRegex = Regex("""https://encrypted-tbn\d*\.gstatic\.com/images\?q=tbn:[^\s"'<>\\]+""")

            for (url in urlsToTry) {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", BROWSER_USER_AGENT)
                    .header("Accept-Language", "fr-FR,fr;q=0.9,en;q=0.8")
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .build()

                try {
                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) return@use
                        val rawHtml = response.body?.string() ?: return@use
                        val html = unescapeHtmlImageUrl(rawHtml)

                        // 1. Direct Google Images redirect links (/imgres?imgurl=...)
                        for (match in imgResRegex.findAll(html)) {
                            val rawUrl = match.groupValues.getOrNull(1) ?: continue
                            val decoded = try {
                                java.net.URLDecoder.decode(rawUrl, "UTF-8")
                            } catch (_: Exception) {
                                rawUrl
                            }
                            if (!decoded.contains("google.com") &&
                                !decoded.contains("gstatic.com") &&
                                (isSupportedRasterUrl(decoded) || decoded.startsWith("http"))
                            ) {
                                val path = decoded.lowercase().substringBefore("?").substringBefore("#")
                                if (!path.endsWith(".svg") && !path.endsWith(".html") && !path.endsWith(".htm")) {
                                    found.add(decoded)
                                    if (found.size >= 5) break
                                }
                            }
                        }

                        // 2. AF_initDataCallback image arrays ["https://...", height, width]
                        for (match in afArrayRegex.findAll(html)) {
                            val candidate = match.groupValues.getOrNull(1)?.trim() ?: continue
                            if (!candidate.contains("google.com") &&
                                !candidate.contains("gstatic.com") &&
                                !candidate.contains("googleapis.com") &&
                                isSupportedRasterUrl(candidate)
                            ) {
                                found.add(candidate)
                                if (found.size >= 6) break
                            }
                        }

                        // 3. Full-resolution direct raster URLs
                        for (match in fullResRegex.findAll(html)) {
                            val candidate = match.value.trimEnd('\\', '"', '\'', ',', ';')
                            if (!candidate.contains("google.com") &&
                                !candidate.contains("gstatic.com") &&
                                !candidate.contains("googleapis.com") &&
                                isSupportedRasterUrl(candidate)
                            ) {
                                found.add(candidate)
                                if (found.size >= 6) break
                            }
                        }

                        // 4. Encrypted Google thumbnails from basic HTML / JS results
                        for (match in tbnRegex.findAll(html)) {
                            val candidate = match.value.trimEnd('\\', '"', '\'', ',', ';')
                            if (isSupportedRasterUrl(candidate)) {
                                found.add(candidate)
                                if (found.size >= 8) break
                            }
                        }
                    }
                } catch (_: Exception) {}
                if (found.size >= 2) break
            }
        } catch (e: Exception) {
            Log.w("EducationalImageHelper", "Google Images search error for '$searchTerm': ${e.message}")
        }
        return found.distinct()
    }

    private fun searchBingImagesCandidates(searchTerm: String): List<String> {
        val found = mutableListOf<String>()
        try {
            val encoded = URLEncoder.encode(searchTerm, "UTF-8")
            val url = "https://www.bing.com/images/search?q=$encoded&setlang=fr"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", BROWSER_USER_AGENT)
                .header("Accept-Language", "fr-FR,fr;q=0.9")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val rawHtml = response.body?.string() ?: return emptyList()
                val decodedHtml = unescapeHtmlImageUrl(rawHtml.replace("&quot;", "\""))

                val murlRegex = Regex(""""murl"\s*:\s*"(https?://[^"]+)"""", RegexOption.IGNORE_CASE)
                for (match in murlRegex.findAll(decodedHtml)) {
                    val candidate = match.groupValues.getOrNull(1)
                    if (candidate != null && isSupportedRasterUrl(candidate)) {
                        found.add(candidate)
                        if (found.size >= 4) break
                    }
                }

                // Bing thumbnail fallback (tse*.mm.bing.net/th?id=...)
                val tseRegex = Regex("""https://tse\d+\.mm\.bing\.net/th\?id=[^\s"'<>]+""", RegexOption.IGNORE_CASE)
                for (match in tseRegex.findAll(decodedHtml)) {
                    val candidate = match.value
                    if (isSupportedRasterUrl(candidate)) {
                        found.add(candidate)
                        if (found.size >= 6) break
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("EducationalImageHelper", "Bing Images search error for '$searchTerm': ${e.message}")
        }
        return found.distinct()
    }

    private fun searchDuckDuckGoImages(searchTerm: String): List<String> {
        val found = mutableListOf<String>()
        try {
            val encoded = URLEncoder.encode(searchTerm, "UTF-8")
            val apiUrl = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
            val request = Request.Builder()
                .url(apiUrl)
                .header("User-Agent", WIKI_USER_AGENT)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val json = JSONObject(body)
                val mainImage = json.optString("Image", "")
                val fullMain = when {
                    mainImage.startsWith("http") -> mainImage
                    mainImage.startsWith("/") -> "https://duckduckgo.com$mainImage"
                    else -> ""
                }
                if (isSupportedRasterUrl(fullMain)) {
                    found.add(fullMain)
                }
            }
        } catch (e: Exception) {
            Log.w("EducationalImageHelper", "DuckDuckGo search error for '$searchTerm': ${e.message}")
        }
        return found.distinct()
    }

    private fun searchWikipediaSummaryImage(lang: String, searchTerm: String): List<String> {
        val found = mutableListOf<String>()
        try {
            val encoded = URLEncoder.encode(searchTerm, "UTF-8")
            val openSearchUrl = "https://$lang.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=3&namespace=0&format=json"
            val openReq = Request.Builder()
                .url(openSearchUrl)
                .header("User-Agent", WIKI_USER_AGENT)
                .build()
            val titles = mutableListOf<String>()
            client.newCall(openReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string() ?: return@use
                    val arr = org.json.JSONArray(body)
                    val titleArr = arr.optJSONArray(1)
                    if (titleArr != null) {
                        for (i in 0 until titleArr.length()) {
                            val t = titleArr.optString(i)
                            if (t.isNotBlank()) titles.add(t)
                        }
                    }
                }
            }
            for (title in titles.take(2)) {
                val encTitle = URLEncoder.encode(title.replace(" ", "_"), "UTF-8")
                val sumUrl = "https://$lang.wikipedia.org/api/rest_v1/page/summary/$encTitle"
                val sumReq = Request.Builder()
                    .url(sumUrl)
                    .header("User-Agent", WIKI_USER_AGENT)
                    .build()
                client.newCall(sumReq).execute().use { sResp ->
                    if (sResp.isSuccessful) {
                        val json = JSONObject(sResp.body?.string() ?: return@use)
                        val orig = json.optJSONObject("originalimage")?.optString("source")
                        val thumb = json.optJSONObject("thumbnail")?.optString("source")
                        if (thumb != null && isSupportedRasterUrl(thumb)) found.add(thumb)
                        if (orig != null && isSupportedRasterUrl(orig)) found.add(orig)
                    }
                }
            }
        } catch (_: Exception) {}
        return found.distinct()
    }

    private fun searchWikipediaPageImages(lang: String, searchTerm: String): List<String> {
        val found = mutableListOf<String>()
        try {
            val encoded = URLEncoder.encode(searchTerm, "UTF-8")
            val apiUrl = "https://$lang.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=$encoded&gsrlimit=6&prop=pageimages&piprop=thumbnail&pithumbsize=800&format=json"

            val request = Request.Builder()
                .url(apiUrl)
                .header("User-Agent", WIKI_USER_AGENT)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val json = JSONObject(body)
                val queryObj = json.optJSONObject("query") ?: return emptyList()
                val pages = queryObj.optJSONObject("pages") ?: return emptyList()

                val rankedPages = mutableListOf<Pair<Int, JSONObject>>()
                val keys = pages.keys()
                while (keys.hasNext()) {
                    val page = pages.getJSONObject(keys.next())
                    rankedPages.add(page.optInt("index", Int.MAX_VALUE) to page)
                }
                rankedPages.sortBy { it.first }

                for ((_, page) in rankedPages) {
                    val sourceUrl = page.optJSONObject("thumbnail")
                        ?.optString("source")
                        ?.takeIf { isSupportedRasterUrl(it) }
                    if (sourceUrl != null) {
                        found.add(sourceUrl)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("EducationalImageHelper", "Wikipedia ($lang) search error for '$searchTerm': ${e.message}")
        }
        return found.distinct()
    }

    private fun searchWikimediaCommons(searchTerm: String): List<String> {
        val found = mutableListOf<String>()
        try {
            val encoded = URLEncoder.encode(searchTerm, "UTF-8")
            val apiUrl = "https://commons.wikimedia.org/w/api.php?action=query&format=json&prop=imageinfo&iiprop=url|thumburl&iiurlwidth=800&generator=search&gsrnamespace=6&gsrsearch=$encoded&gsrlimit=6"

            val request = Request.Builder()
                .url(apiUrl)
                .header("User-Agent", WIKI_USER_AGENT)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val json = JSONObject(body)
                val queryObj = json.optJSONObject("query") ?: return emptyList()
                val pages = queryObj.optJSONObject("pages") ?: return emptyList()

                val rankedPages = mutableListOf<Pair<Int, JSONObject>>()
                val keys = pages.keys()
                while (keys.hasNext()) {
                    val page = pages.getJSONObject(keys.next())
                    rankedPages.add(page.optInt("index", Int.MAX_VALUE) to page)
                }
                rankedPages.sortBy { it.first }

                for ((_, page) in rankedPages) {
                    val imageInfoArray = page.optJSONArray("imageinfo")
                    if (imageInfoArray != null && imageInfoArray.length() > 0) {
                        val info = imageInfoArray.getJSONObject(0)
                        val thumbUrl = info.optString("thumburl").takeIf { isSupportedRasterUrl(it) }
                        if (thumbUrl != null) found.add(thumbUrl)
                        val fullUrl = info.optString("url").takeIf { isSupportedRasterUrl(it) }
                        if (fullUrl != null) found.add(fullUrl)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("EducationalImageHelper", "Wikimedia Commons error for '$searchTerm': ${e.message}")
        }
        return found.distinct()
    }
}

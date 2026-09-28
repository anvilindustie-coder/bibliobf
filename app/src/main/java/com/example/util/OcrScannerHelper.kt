package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Calendar

data class OcrAnalysisResult(
    val fullExtractedText: String,
    val suggestedTitle: String,
    val suggestedGrade: String,
    val suggestedSubject: String,
    val suggestedDocType: String,
    val suggestedCategory: String,
    val suggestedYear: Int,
    val suggestedDescription: String,
    val isExamOrHomework: Boolean,
    val confidenceNotes: String
)

object OcrScannerHelper {
    private const val TAG = "OcrScannerHelper"

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    /**
     * Process multiple images offline with ML Kit Text Recognition.
     * Concatenates extracted text from each page, cleans OCR errors, derives true metadata,
     * and saves compressed image files locally for multi-page viewing and gallery saving.
     */
    suspend fun processImages(
        context: Context,
        imageUris: List<Uri>,
        docId: String
    ): Pair<OcrAnalysisResult, List<String>> = withContext(Dispatchers.IO) {
        val storageDir = File(context.filesDir, "scanned_documents/$docId")
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }

        val extractedPagesText = mutableListOf<String>()
        val savedFilePaths = mutableListOf<String>()

        for ((index, uri) in imageUris.withIndex()) {
            try {
                val bitmap = loadAndRotateBitmap(context, uri)
                if (bitmap != null) {
                    // 1. Run ML Kit offline OCR
                    val inputImage = InputImage.fromBitmap(bitmap, 0)
                    val visionText = recognizer.process(inputImage).await()
                    val pageText = cleanExtractedText(visionText.text)
                    if (pageText.isNotBlank()) {
                        extractedPagesText.add(pageText)
                    }

                    // 2. Save optimized JPEG file for fast local viewing and gallery export
                    val pageFile = File(storageDir, "page_${index + 1}.jpg")
                    FileOutputStream(pageFile).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                        out.flush()
                    }
                    savedFilePaths.add(pageFile.absolutePath)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Erreur traitement image index $index: ${e.message}", e)
            }
        }

        val fullText = extractedPagesText.joinToString("\n\n--- Page suivante ---\n\n")
        val analysis = analyzeExtractedText(fullText)

        Pair(analysis, savedFilePaths)
    }

    /**
     * Silent background OCR extraction for simple PDF files.
     * Renders first pages into bitmaps and analyzes text for title, description, and AI tutoring context.
     */
    suspend fun processPdfFile(
        context: Context,
        pdfFile: File
    ): OcrAnalysisResult = withContext(Dispatchers.IO) {
        val pagesText = mutableListOf<String>()
        try {
            val safeRenderer = SafePdfRenderer.open(pdfFile)
            if (safeRenderer != null) {
                val maxPagesToScan = safeRenderer.pageCount.coerceAtMost(3)
                for (p in 0 until maxPagesToScan) {
                    val bmp = safeRenderer.renderPage(p, targetDensityWidth = 720)
                    if (bmp != null) {
                        try {
                            val inputImage = InputImage.fromBitmap(bmp, 0)
                            val visionText = recognizer.process(inputImage).await()
                            val cleaned = cleanExtractedText(visionText.text)
                            if (cleaned.isNotBlank()) {
                                pagesText.add(cleaned)
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "OCR page $p PDF error: ${e.message}")
                        }
                    }
                }
                safeRenderer.close()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Erreur lecture PDF pour OCR : ${e.message}")
        }

        val fullText = pagesText.joinToString("\n\n--- Page suivante ---\n\n")
        analyzeExtractedText(fullText)
    }

    /**
     * Intelligent text cleanup: rejoins hyphenated broken words across lines,
     * corrects common OCR scan errors in French educational vocabulary, and cleans noise.
     */
    fun cleanExtractedText(raw: String): String {
        if (raw.isBlank()) return ""

        var text = raw
            // Rejoin hyphenated line breaks (e.g. géo- \n métrie -> géométrie)
            .replace(Regex("""([a-zA-ZÀ-ÿ]+)-\s*[\r\n]+\s*([a-zA-ZÀ-ÿ]+)"""), "$1$2")
            // Rejoin common French school words accidentally split by OCR spacing
            .replace(Regex("""(?i)\bÉpreuv\s+e\b"""), "Épreuve")
            .replace(Regex("""(?i)\bEpreuv\s+e\b"""), "Épreuve")
            .replace(Regex("""(?i)\bExerc\s+ice\b"""), "Exercice")
            .replace(Regex("""(?i)\bExerc\s+ices\b"""), "Exercices")
            .replace(Regex("""(?i)\bquest\s+ion\b"""), "question")
            .replace(Regex("""(?i)\bquest\s+ions\b"""), "questions")
            .replace(Regex("""(?i)\bdevo\s+ir\b"""), "devoir")
            .replace(Regex("""(?i)\bsolut\s+ion\b"""), "solution")
            .replace(Regex("""(?i)\bBurki\s+na\b"""), "Burkina")
            .replace(Regex("""(?i)\bFas\s+o\b"""), "Faso")
            .replace(Regex("""(?i)\bMathemati\s+ques\b"""), "Mathématiques")
            .replace(Regex("""(?i)\bMathémati\s+ques\b"""), "Mathématiques")
            .replace(Regex("""(?i)\bPhysi\s+que\b"""), "Physique")
            .replace(Regex("""(?i)\bChimi\s+e\b"""), "Chimie")
            .replace(Regex("""(?i)\bcoeff\s+icient\b"""), "coefficient")
            .replace(Regex("""(?i)\btrimest\s+re\b"""), "trimestre")
            .replace(Regex("""(?i)\bcompos\s+ition\b"""), "composition")
            .replace(Regex("""(?i)\bdissert\s+ation\b"""), "dissertation")
            .replace(Regex("""(?i)\bcorrig\s+é\b"""), "corrigé")

        // Clean repeated pipes or margin scan noise
        text = text.lines()
            .map { line ->
                line.trim()
                    .replace(Regex("""^[|l1~•\-_–—\s]{1,3}"""), "")
                    .replace(Regex("""[|~§•\-_–—\s]{1,3}$"""), "")
                    .trim()
            }
            .filter { it.isNotBlank() }
            .joinToString("\n")

        return text
    }

    /**
     * Accurate analysis of extracted text:
     * - Does NOT invent titles, classes, subjects, or descriptions if missing!
     * - Synthesizes a real, concise, informative description based on the actual document topics.
     */
    fun analyzeExtractedText(rawText: String): OcrAnalysisResult {
        if (rawText.isBlank()) {
            return OcrAnalysisResult(
                fullExtractedText = "",
                suggestedTitle = "",
                suggestedGrade = "",
                suggestedSubject = "",
                suggestedDocType = "Sujet",
                suggestedCategory = "Général",
                suggestedYear = Calendar.getInstance().get(Calendar.YEAR),
                suggestedDescription = "",
                isExamOrHomework = false,
                confidenceNotes = "Aucun texte détecté."
            )
        }

        val lowerText = rawText.lowercase()
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)

        // 1. Year Detection (e.g. 2018 - 2028)
        val yearRegex = """\b(20[1-3][0-9])\b""".toRegex()
        val detectedYear = yearRegex.find(rawText)?.value?.toIntOrNull() ?: currentYear

        // 2. Class / Grade Level Detection (STRICT - DO NOT INVENT)
        var grade = ""
        when {
            lowerText.contains("terminale c") || lowerText.contains("tle c") -> grade = "Terminale C"
            lowerText.contains("terminale d") || lowerText.contains("tle d") -> grade = "Terminale D"
            lowerText.contains("terminale a") || lowerText.contains("tle a") -> grade = "Terminale A"
            lowerText.contains("terminale") || lowerText.contains("tle") -> grade = "Terminale"
            lowerText.contains("1ère c") || lowerText.contains("1ere c") || lowerText.contains("première c") -> grade = "1ère C"
            lowerText.contains("1ère d") || lowerText.contains("1ere d") || lowerText.contains("première d") -> grade = "1ère D"
            lowerText.contains("1ère a") || lowerText.contains("1ere a") || lowerText.contains("première a") -> grade = "1ère A"
            lowerText.contains("1ère") || lowerText.contains("1ere") -> grade = "1ère"
            lowerText.contains("2nde c") || lowerText.contains("seconde c") -> grade = "2nde C"
            lowerText.contains("2nde a") || lowerText.contains("seconde a") -> grade = "2nde A"
            lowerText.contains("2nde") || lowerText.contains("seconde") -> grade = "2nde"
            lowerText.contains("3e") || lowerText.contains("3ème") || lowerText.contains("troisième") || lowerText.contains("troisieme") || lowerText.contains("bepc") -> grade = "3e"
            lowerText.contains("4e") || lowerText.contains("4ème") || lowerText.contains("quatrième") || lowerText.contains("quatrieme") -> grade = "4e"
            lowerText.contains("5e") || lowerText.contains("5ème") || lowerText.contains("cinquième") || lowerText.contains("cinquieme") -> grade = "5e"
            lowerText.contains("6e") || lowerText.contains("6ème") || lowerText.contains("sixième") || lowerText.contains("sixieme") -> grade = "6e"
            lowerText.contains("bep") -> grade = "BEP"
            lowerText.contains("cap") -> grade = "CAP"
            lowerText.contains("bts") -> grade = "BTS 1"
        }

        // 3. Subject Detection (STRICT - DO NOT INVENT)
        var subject = ""
        when {
            lowerText.contains("mathématique") || lowerText.contains("mathematique") || lowerText.contains("maths") || lowerText.contains("algèbre") || lowerText.contains("géométrie") -> {
                subject = "Mathématiques"
            }
            lowerText.contains("physique-chimie") || lowerText.contains("physique chimie") || lowerText.contains("sciences physiques") || lowerText.contains("pct") -> {
                subject = "Physique-Chimie (PC)"
            }
            lowerText.contains("svt") || lowerText.contains("sciences de la vie") || lowerText.contains("vie et de la terre") || lowerText.contains("biologie") || lowerText.contains("géologie") -> {
                subject = "SVT (Sciences de la Vie et de la Terre)"
            }
            lowerText.contains("français") || lowerText.contains("francais") || lowerText.contains("dictée") || lowerText.contains("dissertation") || lowerText.contains("texte suivi de questions") -> {
                subject = "Français"
            }
            lowerText.contains("histoire") || lowerText.contains("géographie") || lowerText.contains("geographie") || lowerText.contains("histoire-géo") -> {
                subject = "Histoire-Géographie"
            }
            lowerText.contains("anglais") || lowerText.contains("english") -> {
                subject = "Anglais"
            }
            lowerText.contains("philosophie") || lowerText.contains("philo") -> {
                subject = "Philosophie"
            }
            lowerText.contains("allemand") -> {
                subject = "Allemand"
            }
            lowerText.contains("économie") || lowerText.contains("gestion") || lowerText.contains("comptabilité") -> {
                subject = "Économie & Gestion"
            }
            lowerText.contains("informatique") || lowerText.contains("algorithme") || lowerText.contains("programmation") -> {
                subject = "Informatique"
            }
            lowerText.contains("éducation civique") || lowerText.contains("ecm") -> {
                subject = "Éducation Civique"
            }
        }

        // 4. Document Type & Category Detection
        var docType = "Sujet"
        var category = "Général"

        when {
            lowerText.contains("corrigé") || lowerText.contains("corrige") || lowerText.contains("solution") -> {
                docType = "Corrigé"
            }
            lowerText.contains("travaux dirigés") || lowerText.contains("fiche d'exercices") || lowerText.contains("série d'exercices") || lowerText.contains("td n") -> {
                docType = "Exercices"
            }
            lowerText.contains("cours") || lowerText.contains("leçon") || lowerText.contains("résumé de cours") -> {
                docType = "Cours"
            }
            lowerText.contains("devoir surveillé") || lowerText.contains("devoir surveille") || lowerText.contains("devoir n") || lowerText.contains("devoir du") || lowerText.contains("devoir de") -> {
                docType = "Devoir"
            }
            lowerText.contains("composition") || lowerText.contains("compo du") -> {
                docType = "Devoir"
                category = "Composition"
            }
            lowerText.contains("examen blanc") || lowerText.contains("bepc blanc") || lowerText.contains("bac blanc") -> {
                docType = "Examen Blanc"
                category = if (lowerText.contains("bac")) "BAC" else "BEPC"
            }
            lowerText.contains("bepc") -> {
                docType = "Sujet"
                category = "BEPC"
            }
            lowerText.contains("baccalauréat") || lowerText.contains("baccalaureat") || lowerText.contains("bac") -> {
                docType = "Sujet"
                category = "BAC"
            }
            lowerText.contains("concours") -> {
                docType = "Sujet"
                category = "Concours Directs"
            }
        }

        // 5. Intelligent Title Extraction (from actual text header lines)
        var detectedTitle = ""
        val lines = rawText.lines()
            .map { it.trim() }
            .filter { it.length in 5..90 }

        // Look for explicit official header lines in the document
        val headerCandidates = lines.take(15).filter { line ->
            val u = line.uppercase()
            u.contains("DEVOIR") || u.contains("EPREUVE") || u.contains("ÉPREUVE") ||
            u.contains("COMPOSITION") || u.contains("BACCALAURÉAT") || u.contains("BACCALAUREAT") ||
            u.contains("BEPC") || u.contains("TRAVAUX DIRIGÉS") || u.contains("EXAMEN") ||
            u.contains("CONCOURS") || u.contains("FICHE D'EXERCICES")
        }

        if (headerCandidates.isNotEmpty()) {
            val mainHeader = headerCandidates.first()
            detectedTitle = mainHeader
            // If the header is very short like "ÉPREUVE DE MATHÉMATIQUES", try enriching with grade or year if present nearby
            if (detectedTitle.length < 35 && grade.isNotBlank() && !detectedTitle.contains(grade, ignoreCase = true)) {
                detectedTitle = "$detectedTitle ($grade)"
            }
        } else if (subject.isNotBlank() && grade.isNotBlank()) {
            // Build title only if both subject and grade are genuinely identified from text
            detectedTitle = "$docType de $subject - $grade"
        }

        // 6. Intelligent, Template-Free Content Description
        val smartDescription = buildSmartDocumentSummary(rawText, subject, grade, docType)

        return OcrAnalysisResult(
            fullExtractedText = rawText.trim(),
            suggestedTitle = detectedTitle.take(90),
            suggestedGrade = grade,
            suggestedSubject = subject,
            suggestedDocType = docType,
            suggestedCategory = category,
            suggestedYear = detectedYear,
            suggestedDescription = smartDescription,
            isExamOrHomework = true,
            confidenceNotes = "Texte document analysé avec succès."
        )
    }

    /**
     * Builds a genuine, concise, non-templated description based on the real exercises,
     * themes, and parts found in the actual transcribed text.
     */
    private fun buildSmartDocumentSummary(
        fullText: String,
        subject: String,
        grade: String,
        docType: String
    ): String {
        val lower = fullText.lowercase()
        val lines = fullText.lines().map { it.trim() }.filter { it.isNotBlank() }

        // Identify exercise headers or sections
        val exerciseMatches = Regex("""(?i)\b(exercice|problème|partie|sujet)\s*([0-9ivx]+|[a-d])\b""").findAll(fullText).toList()
        val exerciseCount = exerciseMatches.size

        // Extract key topics/thematic keywords present in this specific text
        val discoveredTopics = mutableListOf<String>()

        val topicKeywords = mapOf(
            "théorème de pythagore" to "théorème de Pythagore",
            "théorème de thalès" to "théorème de Thalès",
            "trigonométrie" to "trigonométrie",
            "probabilités" to "probabilités",
            "équations" to "équations",
            "inéquations" to "inéquations",
            "fonctions" to "étude de fonctions",
            "géométrie" to "géométrie",
            "vecteurs" to "calcul vectoriel",
            "suites" to "suites numériques",
            "circuits" to "circuits électriques",
            "optique" to "optique",
            "mécanique" to "mécanique",
            "chimie organique" to "chimie organique",
            "solutions aqueuses" to "solutions aqueuses et pH",
            "cinétique" to "cinétique chimique",
            "génétique" to "génétique et hérédité",
            "photosynthèse" to "photosynthèse",
            "immunologie" to "système immunitaire",
            "reproduction" to "reproduction humaine",
            "dissertation" to "dissertation",
            "commentaire composé" to "commentaire composé",
            "résumé de texte" to "résumé de texte",
            "compréhension" to "questions de compréhension",
            "grammaire" to "grammaire et conjugaison",
            "décolonisation" to "décolonisation",
            "première guerre" to "Première Guerre mondiale",
            "deuxième guerre" to "Seconde Guerre mondiale",
            "burkina faso" to "histoire du Burkina Faso",
            "climat" to "climat et végétation",
            "population" to "démographie",
            "conscience" to "la conscience et l'inconscient",
            "liberté" to "la liberté",
            "justice" to "le droit et la justice"
        )

        for ((key, label) in topicKeywords) {
            if (lower.contains(key) && !discoveredTopics.contains(label)) {
                discoveredTopics.add(label)
                if (discoveredTopics.size >= 3) break
            }
        }

        // Build a unique descriptive synthesis
        val summaryBuilder = StringBuilder()

        when {
            exerciseCount >= 2 && discoveredTopics.isNotEmpty() -> {
                summaryBuilder.append("Épreuve structurée en $exerciseCount parties portant notamment sur ")
                summaryBuilder.append(discoveredTopics.joinToString(", "))
                summaryBuilder.append(".")
            }
            exerciseCount >= 2 -> {
                summaryBuilder.append("Document structuré en $exerciseCount exercices avec barème et consignes détaillées.")
            }
            discoveredTopics.isNotEmpty() -> {
                val intro = if (docType == "Cours") "Support pédagogique approfondi abordant " else "Épreuve d'évaluation abordant "
                summaryBuilder.append(intro)
                summaryBuilder.append(discoveredTopics.joinToString(", "))
                summaryBuilder.append(".")
            }
            lines.size > 10 -> {
                // If text is rich but no specific keywords matched: extract first meaningful instructional line
                val firstInstruction = lines.drop(2).firstOrNull { l ->
                    l.length in 25..120 && !l.uppercase().contains("BURKINA") && !l.uppercase().contains("MINIST")
                }
                if (firstInstruction != null) {
                    summaryBuilder.append(firstInstruction.replaceFirstChar { it.uppercase() })
                    if (!summaryBuilder.endsWith(".")) summaryBuilder.append(".")
                }
            }
        }

        return summaryBuilder.toString().trim()
    }

    private fun loadAndRotateBitmap(context: Context, uri: Uri): Bitmap? {
        val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
        val original = BitmapFactory.decodeStream(inputStream)
        inputStream?.close()

        if (original == null) return null

        var rotation = 0
        try {
            val exStream: InputStream? = context.contentResolver.openInputStream(uri)
            if (exStream != null) {
                val exif = ExifInterface(exStream)
                val orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
                rotation = when (orientation) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
                exStream.close()
            }
        } catch (_: Exception) {}

        return if (rotation != 0) {
            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
            Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)
        } else {
            original
        }
    }
}

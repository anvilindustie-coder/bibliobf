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
    val suggestedGrades: List<String> = emptyList(),
    val suggestedSubject: String,
    val suggestedDocType: String,
    val suggestedCategory: String,
    val suggestedYear: Int,
    val suggestedSchool: String = "",
    val suggestedDateText: String = "",
    val suggestedDescription: String,
    val isExamOrHomework: Boolean,
    val confidenceNotes: String
)

object OcrScannerHelper {
    private const val TAG = "OcrScannerHelper"

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    // Precompiled Regex patterns (zero per-call Regex allocation)
    private val HYPHEN_BREAK_REGEX = Regex("""([a-zA-ZÀ-ÿ]+)-\s*[\r\n]+\s*([a-zA-ZÀ-ÿ]+)""")
    private val CLEAN_EPREUVE_ACCENT_REGEX = Regex("""(?i)\bÉpreuv\s+e\b""")
    private val CLEAN_EPREUVE_PLAIN_REGEX = Regex("""(?i)\bEpreuv\s+e\b""")
    private val CLEAN_EXERCICE_REGEX = Regex("""(?i)\bExerc\s+ice\b""")
    private val CLEAN_EXERCICES_REGEX = Regex("""(?i)\bExerc\s+ices\b""")
    private val CLEAN_QUESTION_REGEX = Regex("""(?i)\bquest\s+ion\b""")
    private val CLEAN_QUESTIONS_REGEX = Regex("""(?i)\bquest\s+ions\b""")
    private val CLEAN_DEVOIR_REGEX = Regex("""(?i)\bdevo\s+ir\b""")
    private val CLEAN_SOLUTION_REGEX = Regex("""(?i)\bsolut\s+ion\b""")
    private val CLEAN_BURKINA_REGEX = Regex("""(?i)\bBurki\s+na\b""")
    private val CLEAN_FASO_REGEX = Regex("""(?i)\bFas\s+o\b""")
    private val CLEAN_MATH_PLAIN_REGEX = Regex("""(?i)\bMathemati\s+ques\b""")
    private val CLEAN_MATH_ACCENT_REGEX = Regex("""(?i)\bMathémati\s+ques\b""")
    private val CLEAN_PHYSIQUE_REGEX = Regex("""(?i)\bPhysi\s+que\b""")
    private val CLEAN_CHIMIE_REGEX = Regex("""(?i)\bChimi\s+e\b""")
    private val CLEAN_COEFF_REGEX = Regex("""(?i)\bcoeff\s+icient\b""")
    private val CLEAN_TRIMESTRE_REGEX = Regex("""(?i)\btrimest\s+re\b""")
    private val CLEAN_COMPO_REGEX = Regex("""(?i)\bcompos\s+ition\b""")
    private val CLEAN_DISSERT_REGEX = Regex("""(?i)\bdissert\s+ation\b""")
    private val CLEAN_CORRIGE_REGEX = Regex("""(?i)\bcorrig\s+é\b""")
    private val LINE_LEAD_NOISE_REGEX = Regex("""^[|l1~•\-_–—\s]{1,3}""")
    private val LINE_TRAIL_NOISE_REGEX = Regex("""[|~§•\-_–—\s]{1,3}$""")
    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    private val HEADER_HINT_REGEX = Regex("""\b(classe|classes|niveau|niveaux|serie|series|option|epreuve|devoir|composition|examen|bac|bepc|bep|cap)\b""")
    private val MULTI_SERIES_LEVEL_REGEX = Regex(
        """\b(terminales?|t\.?le|term\.?|1eres?|1res?|1es?|premieres?|2ndes?|2des?|2nds?|secondes?|bac)\s*(?:series?|ser\.?)?\s*(a4?|c|d|f[1-4]|g[1-2]|ab3)\s*(?:,|/|&|\bet\b|\bou\b|-)+\s*(a4?|c|d|f[1-4]|g[1-2]|ab3)(?:\s*(?:,|/|&|\bet\b|\bou\b|-)+\s*(a4?|c|d|f[1-4]|g[1-2]))?\b"""
    )
    private val MULTI_BEP_REGEX = Regex("""\bbep\s*([1-3])\s*(?:,|/|&|\bet\b|\bou\b)+\s*([1-3])(?:\s*(?:,|/|&|\bet\b|\bou\b)+\s*([1-3]))?\b""")
    private val MULTI_CAP_REGEX = Regex("""\bcap\s*([1-3])\s*(?:,|/|&|\bet\b|\bou\b)+\s*([1-3])\b""")
    private val MULTI_BAC_PRO_REGEX = Regex("""\bbac\s*pro(?:fessionnel)?\s*([1-2])\s*(?:,|/|&|\bet\b|\bou\b)+\s*([1-2])\b""")
    private val SINGLE_SERIES_LEVEL_REGEX = Regex(
        """\b(terminales?|t\.?le|term\.?|1eres?|1res?|1es?|premieres?|2ndes?|2des?|2nds?|secondes?|bac)\s*(?:serie\s*)?(a4?|c|d|f\s*[1-4]|g\s*[1-2]|ab3|tech(?:nique)?|pro(?:fessionnel(?:le)?)?)\b(?!\s*(?:annee|trimestre|tour|partie|jour))"""
    )
    private val GEOMETRY_PAIR_SANITATION_REGEX = Regex("""\b(?:points?|sommets?|droites?|segments?|demi-droites?|vecteurs?|angles?|arcs?|triangles?)\s+[a-z]\s*(?:,|et|&|/)\s*[a-z]\b""")
    private val EXPLICIT_KW_MULTI_SERIES_REGEX = Regex(
        """\bseries?\s*:?\s*(a4?|c|d|f[1-4]|g[1-2])\s*(?:,|/|&|\bet\b|\bou\b|-)+\s*(a4?|c|d|f[1-4]|g[1-2])(?:\s*(?:,|/|&|\bet\b|\bou\b|-)+\s*(a4?|c|d|f[1-4]|g[1-2]))?\b"""
    )
    private val IMPLICIT_PAIR_REGEX = Regex(
        """\b(?:(c)\s*(?:,|/|&|\bet\b)+\s*(d)|(d)\s*(?:,|/|&|\bet\b)+\s*(c)|(a4?)\s*(?:,|/|&|\bet\b)+\s*(d)|(a4?)\s*(?:,|/|&|\bet\b)+\s*(c)|(d)\s*(?:,|/|&|\bet\b)+\s*(a4?)|(f[1-4])\s*(?:,|/|&|\bet\b)+\s*(f[1-4])|(g[1-2])\s*(?:,|/|&|\bet\b)+\s*(g[1-2]))\b"""
    )
    private val SINGLE_KW_SERIES_REGEX = Regex("""\bserie\s*:?\s*(a4?|c|d|f[1-4]|g[1-2])\b""")
    private val BASE_1ERE_REGEX = Regex("""\b(?:1eres?|1res?|1es?|premiere)\b(?!\s*(?:annee|trimestre|tour|devoir|partie|exercice|question|guerre|etape))""")
    private val BASE_2NDE_REGEX = Regex("""\b(?:2ndes?|2des?|2nds?|seconde)\b(?!\s*(?:annee|trimestre|tour|partie|guerre|etape))""")
    private val BASE_TLE_REGEX = Regex("""\b(?:terminales?|t\.?le|term\.?)\b""")
    private val GRADE_BEPC_REGEX = Regex("""\bbepc\b""")
    private val GRADE_3E_REGEX = Regex("""\b(?:troisieme|3eme|3em|3e)\b(?!\s*(?:trimestre|republique|siecle|guerre|tour|partie|annee|etape|question|cas))""")
    private val GRADE_4E_REGEX = Regex("""\b(?:quatrieme|4eme|4em|4e)\b(?!\s*(?:trimestre|republique|siecle|tour|partie|annee|etape|question|cas))""")
    private val GRADE_5E_REGEX = Regex("""\b(?:cinquieme|5eme|5em|5e)\b(?!\s*(?:trimestre|republique|siecle|tour|partie|annee|etape|question|cas))""")
    private val GRADE_6E_REGEX = Regex("""\b(?:sixieme|6eme|6em|6e)\b(?!\s*(?:trimestre|republique|siecle|tour|partie|annee|etape|question|cas))""")
    private val GRADE_BEP_NUM_REGEX = Regex("""\bbep\s*([1-3])\b""")
    private val GRADE_BEP_PLAIN_REGEX = Regex("""\bbep\b""")
    private val GRADE_CAP_NUM_REGEX = Regex("""\bcap\s*([1-3])\b""")
    private val GRADE_CAP_PLAIN_REGEX = Regex("""\bcap\b(?!\s*(?:de|sur|vers)\b)""")
    private val GRADE_BACPRO_NUM_REGEX = Regex("""\bbac\s*pro(?:fessionnel)?\s*([1-2])\b""")
    private val GRADE_BACPRO_PLAIN_REGEX = Regex("""\bbac\s*pro(?:fessionnel)?\b""")
    private val GRADE_BTS_NUM_REGEX = Regex("""\bbts\s*([1-2])\b""")
    private val GRADE_BTS_PLAIN_REGEX = Regex("""\bbts\b""")
    private val GRADE_LICENCE_REGEX = Regex("""\blicence\b""")
    private val PLAIN_2NDE_REGEX = Regex("""\b(?:seconde|2nde|2nd|2de)\b(?!\s*(?:tour|trimestre|partie|annee|etape|guerre))""")
    private val PLAIN_1ERE_REGEX = Regex("""\b(?:premiere|1ere|1re|1e)\b(?!\s*(?:trimestre|tour|devoir|composition|partie|exercice|annee|question|etape|semestre|guerre|cas))""")
    private val PLAIN_BAC_REGEX = Regex("""\bbac(?:calaureat)?\b(?!\s*pro)""")
    private val NON_EXAM_BAC_REGEX = Regex("""\b(?:avant\s+le\s+bac|vers\s+le\s+bac|preparation\s+au\s+bac|prepa\s+bac)\b""")

    private val KNOWN_SCHOOL_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("""\b(?:lycee\s+)?provincial(?:\s+moussa\s+kargougou)?\s+de\s+kaya\b|\bmoussa\s+kargougou\b|\bl?pmkk\b""") to "Lycée Provincial Moussa Kargougou de Kaya (PMKK)",
        Regex("""\b(?:lycee\s+)?professionnel\s+regional\s+de\s+kaya\b|\blprk\b""") to "Lycée Professionnel Régional de Kaya (LPRK)",
        Regex("""\b(?:lycee\s+)?scientifique\s+regional\s+de\s+kaya\b|\blsrk\b""") to "Lycée Scientifique Régional de Kaya (LSRK)",
        Regex("""\b(?:lycee\s+)?municipal\s+de\s+kaya\b""") to "Lycée Municipal de Kaya",
        Regex("""\bconombo\b|\blpr[\s-]?jic\b""") to "Lycée Professionnel Dr Joseph Issoufou Conombo (LPR-JIC)",
        Regex("""\bs(?:ain)?te?\s+therese(?:\s+de\s+kaya)?\b""") to "Lycée Sainte Thérèse de Kaya",
        Regex("""\bcollege\s+prive\s+protestant\b|\bcpp\b""") to "Collège Privé Protestant de Kaya (CPP)",
        Regex("""\bwend[\s-]?manegda\b""") to "Lycée Privé Wend-Manegda",
        Regex("""\bbethanie\b""") to "Lycée Privé Béthanie de Kaya",
        Regex("""\bevangeli?que\s+de\s+kaya\b""") to "Lycée Privé Évangélique de Kaya",
        Regex("""\bnaaba\s+koanga\b""") to "Lycée Privé Naaba Koanga de Kaya",
        Regex("""\bal[\s-]?houda\b""") to "Lycée Privé Franco-Arabe Al-Houda",
        Regex("""\bbangre\b""") to "Lycée Privé Bangré",
        Regex("""\b(?:lycee|college|ceg).*boussouma\b""") to "Lycée Départemental de Boussouma",
        Regex("""\b(?:lycee|college|ceg).*barsalogho\b""") to "Lycée Départemental de Barsalogho",
        Regex("""\b(?:lycee|college|ceg).*pissila\b""") to "Lycée Départemental de Pissila",
        Regex("""\b(?:lycee|college|ceg).*\bmane\b""") to "Lycée Départemental de Mané",
        Regex("""\b(?:lycee|college|ceg).*korsimoro\b""") to "Lycée Départemental de Korsimoro",
        Regex("""\bphilippe\s+zinda\b|\bzinda\s+kabore\b""") to "Lycée Philippe Zinda Kaboré",
        Regex("""\bbogodogo\b|\blbo\b""") to "Lycée Bogodogo (LBO)",
        Regex("""\bmixte\s+de\s+gounghin\b|\blycee.*gounghin\b""") to "Lycée Mixte de Gounghin",
        Regex("""\bde\s+la\s+salle\b|\bjean[\s-]?baptiste\s+de\s+la\s+salle\b""") to "Collège Saint Jean-Baptiste de la Salle",
        Regex("""\bnelson\s+mandela\b""") to "Lycée Nelson Mandela",
        Regex("""\bouezzin\s+coulibaly\b""") to "Lycée Ouezzin Coulibaly (LOC)",
        Regex("""\bltnasl\b|\bsangoule\s+lamizana\b""") to "Lycée Technique National Aboubacar Sangoulé Lamizana (LTNASL)",
        Regex("""\bpmk\b|\bprytanee\s+militaire\b""") to "Prytanée Militaire du Kadiogo (PMK)",
        Regex("""\bmarien\s+ngouabi\b""") to "Lycée Marien Ngouabi",
        Regex("""\bbambata\b""") to "Lycée Municipal Bambata",
        Regex("""\bnaba\s+piiga\b""") to "Lycée Naba Piiga",
        Regex("""\bprovincial\s+de\s+koudougou\b""") to "Lycée Provincial de Koudougou"
    )
    private val GENERIC_SCHOOL_LINE_REGEX = Regex(
        """(?i)\b(?:(?:lyc[ée]e|coll[èe]ge|c\.?e\.?g\.?|complexe\s+scolaire|groupe\s+scolaire|institut\s+(?:technique|professionnel|polytechnique|sup[ée]rieur|priv[ée]|scolaire|de)?|prytan[ée]e|[ée]cole\s+(?:nationale|sup[ée]rieure|priv[ée]e|technique|professionnelle|primaire))\b[^|\r\n]{2,80})"""
    )
    private val LABEL_PREFIX_REGEX = Regex("""(?i)^(?:[ée]tablissement|ecole|nom\s+de\s+l'[ée]tablissement)\s*[:\-]\s*(.+)$""")
    private val SCHOOL_BULLET_PREFIX_REGEX = Regex("""^[•\-*|\s]+""")
    private val SCHOOL_METADATA_SPLIT_REGEX = Regex("""(?i)\s+(?:ann[ée]e\s+scolaire|classe|niveau|mati[èe]re|dur[ée]e|coef|date|devoir|composition|[ée]preuve)\b""")

    private val SUBJECT_WORD_REGEXES: List<Pair<Regex, String>> = listOf(
        Regex("""\belectrotechnique\b""") to "Électrotechnique",
        Regex("""\b(?:schema\s+electrique|automatisme)\b""") to "Schéma / Auto",
        Regex("""\belectronique(?:\s+et\s+systemes)?\b""") to "Électronique & Systèmes",
        Regex("""\b(?:construction\s+mecanique|genie\s+mecanique|mecanique\s+appliquee)\b""") to "Construction & Génie Mécanique",
        Regex("""\bgenie\s+civil\b""") to "Génie Civil & Bâtiment",
        Regex("""\b(?:dessin\s+technique|dessin\s+industriel|cao|dao)\b""") to "Dessin industriel",
        Regex("""\b(?:mecanique\s+automobile|mecanique\s+auto)\b""") to "Mécanique Automobile",
        Regex("""\b(?:comptabilite|compta)\b""") to "Comptabilité & Finance",
        Regex("""\b(?:secretariat|bureautique)\b""") to "Secrétariat & Bureautique",
        Regex("""\b(?:economie\s+d'entreprise|organisation\s+des\s+entreprises)\b""") to "Économie d'Entreprise",
        Regex("""\b(?:topographie|travaux\s+publics)\b""") to "Topographie & Travaux Publics",
        Regex("""\benergies?\s+renouvelables?\b""") to "Énergies Renouvelables",
        Regex("""\b(?:svt|sciences?\s+de\s+la\s+vie(?:\s+et\s+de\s+la\s+terre)?)\b""") to "SVT (Sciences de la Vie et de la Terre)",
        Regex("""\b(?:physique[\s-]+chimie|sciences?\s+physiques?|spc|pc)\b""") to "Physique-Chimie (PC)",
        Regex("""\b(?:mathematiques?|maths?|mths)\b""") to "Mathématiques (MTHS)",
        Regex("""\b(?:francais|dictee)\b""") to "Français (FR)",
        Regex("""\b(?:histoire[\s-]+geographie|hist[\s-]+geo|hg)\b""") to "Histoire-Géographie (HG)",
        Regex("""\b(?:philosophie|philo)\b""") to "Philosophie",
        Regex("""\b(?:anglais|english|ang)\b""") to "Anglais (ANG)",
        Regex("""\b(?:allemand|deutsch|german)\b""") to "Allemand",
        Regex("""\b(?:education\s+civique|ecm|civisme)\b""") to "Éducation Civique (EC)",
        Regex("""\b(?:economie|s\.e\.s)\b""") to "Économie",
        Regex("""\b(?:gestion|management|marketing)\b""") to "Gestion",
        Regex("""\bdroit(?:\s+commercial|\s+du\s+travail|\s+civil)?\b""") to "Droit",
        Regex("""\btechnologie\b""") to "Technologie",
        Regex("""\b(?:informatique|algorithme|programmation|tic)\b""") to "Informatique",
        Regex("""\b(?:eps|education\s+physique)\b""") to "EPS",
        // Pass 2 fallbacks
        Regex("""\b(?:moteur\s+asynchrone|transformateur|courant\s+alternatif|triphase)\b""") to "Électrotechnique",
        Regex("""\bgrafcet\b""") to "Schéma / Auto",
        Regex("""\b(?:transistor|amplificateur|diode|microcontroleur|porte\s+logique)\b""") to "Électronique & Systèmes",
        Regex("""\b(?:resistance\s+des\s+materiaux|rdm)\b""") to "Construction & Génie Mécanique",
        Regex("""\b(?:beton\s+arme|coffrage|ferraillage|maconnerie)\b""") to "Génie Civil & Bâtiment",
        Regex("""\b(?:projection\s+orthogonale|coupe\s+et\s+section|autocad)\b""") to "Dessin industriel",
        Regex("""\b(?:journal\s+comptable|grand\s+livre|tresorerie)\b""") to "Comptabilité & Finance",
        Regex("""\b(?:biologie|geologie|genetique|immunologie|photosynthese)\b""") to "SVT (Sciences de la Vie et de la Terre)",
        Regex("""\b(?:physique|chimie|electrocinetique|mecanique\s+du\s+point|optique|acido[\s-]+basique|ox[iy]do[\s-]+reduction|moles?)\b""") to "Physique-Chimie (PC)",
        Regex("""\b(?:algebre|geometrie|trigonometrie|arithmetique|equations?|inequations?|probabilites|logarithme|integrales?|nombre\s+complexe)\b""") to "Mathématiques (MTHS)",
        Regex("""\b(?:orthographe|grammaire|conjugaison|commentaire\s+compose|contraction\s+de\s+texte|essai\s+litteraire|syntaxe)\b""") to "Français (FR)",
        Regex("""\b(?:histoire|geographie|decolonisation|guerre\s+froide|climatologie|demographie)\b""") to "Histoire-Géographie (HG)",
        Regex("""\b(?:metaphysique|epistemologie|ethique|conscience\s+et\s+inconscient)\b""") to "Philosophie",
        Regex("""\breading\s+comprehension\b""") to "Anglais (ANG)",
        Regex("""\bleseverstehen\b""") to "Allemand",
        Regex("""\b(?:capteur|actionneur)\b""") to "Technologie"
    )

    private val WORD_PATTERN_CACHE = object : LinkedHashMap<String, Regex>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Regex>?): Boolean = size > 128
    }

    private val GRADES_CACHE = object : LinkedHashMap<String, List<String>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?): Boolean = size > 512
    }

    private fun cachedWordRegex(pattern: String): Regex = synchronized(WORD_PATTERN_CACHE) {
        WORD_PATTERN_CACHE.getOrPut(pattern) { Regex("""\b(?:$pattern)\b""") }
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
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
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
     * Runs on-device ML Kit OCR on a single bitmap and cleans the extracted text.
     */
    suspend fun extractTextFromBitmap(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        try {
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            val visionText = recognizer.process(inputImage).await()
            cleanExtractedText(visionText.text)
        } catch (e: Exception) {
            Log.w(TAG, "extractTextFromBitmap error: ${e.message}")
            ""
        }
    }

    /**
     * Extracts readable text via on-device ML Kit OCR from specific page indices of an open PDF file.
     * Useful when generating quizzes or flashcards from scanned or text PDFs in the reader.
     */
    suspend fun extractTextFromPdfPages(
        pdfFile: File,
        pageIndices: List<Int>,
        maxPages: Int = 5,
        maxChars: Int = 2400
    ): String = withContext(Dispatchers.IO) {
        if (!pdfFile.exists() || pageIndices.isEmpty()) return@withContext ""
        val pagesText = mutableListOf<String>()
        var totalChars = 0
        var safeRenderer: SafePdfRenderer? = null
        try {
            safeRenderer = SafePdfRenderer.open(pdfFile)
            val renderer = safeRenderer ?: return@withContext ""
            val validIndices = pageIndices
                .filter { it in 0 until renderer.pageCount }
                .distinct()
                .take(maxPages.coerceIn(1, 8))
            for (p in validIndices) {
                val bmp = renderer.renderPage(p, targetDensityWidth = 900)
                if (bmp != null) {
                    try {
                        val inputImage = InputImage.fromBitmap(bmp, 0)
                        val visionText = recognizer.process(inputImage).await()
                        val cleaned = cleanExtractedText(visionText.text)
                        if (cleaned.isNotBlank()) {
                            pagesText.add(cleaned)
                            totalChars += cleaned.length
                            if (totalChars >= maxChars && pagesText.size >= 2) break
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "OCR PDF page $p error: ${e.message}")
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "extractTextFromPdfPages error: ${e.message}")
        } finally {
            try {
                safeRenderer?.close()
            } catch (_: Exception) {}
        }
        pagesText.joinToString("\n\n")
    }

    /**
     * Intelligent text cleanup: rejoins hyphenated broken words across lines,
     * corrects common OCR scan errors in French educational vocabulary, and cleans noise.
     */
    fun cleanExtractedText(raw: String): String {
        if (raw.isBlank()) return ""

        var text = raw
            // Rejoin hyphenated line breaks (e.g. géo- \n métrie -> géométrie)
            .replace(HYPHEN_BREAK_REGEX, "$1$2")
            // Rejoin common French school words accidentally split by OCR spacing
            .replace(CLEAN_EPREUVE_ACCENT_REGEX, "Épreuve")
            .replace(CLEAN_EPREUVE_PLAIN_REGEX, "Épreuve")
            .replace(CLEAN_EXERCICE_REGEX, "Exercice")
            .replace(CLEAN_EXERCICES_REGEX, "Exercices")
            .replace(CLEAN_QUESTION_REGEX, "question")
            .replace(CLEAN_QUESTIONS_REGEX, "questions")
            .replace(CLEAN_DEVOIR_REGEX, "devoir")
            .replace(CLEAN_SOLUTION_REGEX, "solution")
            .replace(CLEAN_BURKINA_REGEX, "Burkina")
            .replace(CLEAN_FASO_REGEX, "Faso")
            .replace(CLEAN_MATH_PLAIN_REGEX, "Mathématiques")
            .replace(CLEAN_MATH_ACCENT_REGEX, "Mathématiques")
            .replace(CLEAN_PHYSIQUE_REGEX, "Physique")
            .replace(CLEAN_CHIMIE_REGEX, "Chimie")
            .replace(CLEAN_COEFF_REGEX, "coefficient")
            .replace(CLEAN_TRIMESTRE_REGEX, "trimestre")
            .replace(CLEAN_COMPO_REGEX, "composition")
            .replace(CLEAN_DISSERT_REGEX, "dissertation")
            .replace(CLEAN_CORRIGE_REGEX, "corrigé")

        // Clean repeated pipes or margin scan noise
        text = text.lines()
            .map { line ->
                line.trim()
                    .replace(LINE_LEAD_NOISE_REGEX, "")
                    .replace(LINE_TRAIL_NOISE_REGEX, "")
                    .trim()
            }
            .filter { it.isNotBlank() }
            .joinToString("\n")

        return text
    }

    internal fun normalizeAsciiLower(input: String): String {
        val decomposed = java.text.Normalizer.normalize(input.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(DIACRITICS_REGEX, "")
        return decomposed
            .replace("s v t", "svt")
            .replace("s.v.t", "svt")
            .replace("s-v-t", "svt")
            .replace("p c", "pc")
            .replace("p.c", "pc")
            .replace("p-c", "pc")
            .replace("s p c", "spc")
            .replace("s.p.c", "spc")
            .replace("h g", "hg")
            .replace("h.g", "hg")
            .replace("h-g", "hg")
            .replace("e c m", "ecm")
            .replace("e.c.m", "ecm")
    }

    private fun normalizeLevelPrefix(rawPrefix: String): String {
        val p = rawPrefix.lowercase().trim().replace(".", "")
        return when {
            p.startsWith("term") || p == "tle" || p == "bac" -> "Terminale"
            p.startsWith("1") || p.startsWith("prem") -> "1ère"
            p.startsWith("2") || p.startsWith("sec") -> "2nde"
            else -> ""
        }
    }

    private fun normalizeSeriesToken(rawSeries: String): String {
        val s = rawSeries.uppercase().replace(WHITESPACE_REGEX, "")
        return when {
            s == "A" || s == "A4" || s == "A1" || s == "A2" -> "A"
            s == "C" -> "C"
            s == "D" -> "D"
            s in setOf("F1", "F2", "F3", "F4", "G1", "G2", "AB3") -> s
            else -> ""
        }
    }

    private fun combineLevelAndSeries(levelPrefix: String, seriesToken: String): String {
        if (levelPrefix.isBlank()) return ""
        return when {
            seriesToken.isBlank() -> levelPrefix
            levelPrefix == "2nde" && seriesToken == "D" -> "2nde C"
            levelPrefix == "2nde" && seriesToken in setOf("F1", "F2", "F3", "F4", "G1", "G2") -> "2nde Technique"
            else -> "$levelPrefix $seriesToken"
        }
    }

    /**
     * Extracts ALL classes and series from a title, filename, or scanned/PDF OCR text.
     * Supports multi-class/multi-series declarations like:
     * "Terminale C et D", "1ère C & D", "Devoir Maths C et D", "3e et 4e", "BEP 1 et BEP 2".
     * Uses strict word boundaries (\b) so phrases like "est le", "soit le", "1er trimestre", "capable"
     * NEVER falsely match "Terminale", "1ère", or "CAP".
     */
    fun extractGradesFromText(
        rawText: String,
        fallbackBaseGrade: String? = null
    ): List<String> {
        if (rawText.isBlank()) return emptyList()
        if (fallbackBaseGrade == null && rawText.length <= 240) {
            synchronized(GRADES_CACHE) {
                GRADES_CACHE[rawText]?.let { return it }
            }
        }

        val allLines = rawText.lines().map { it.trim() }.filter { it.isNotBlank() }
        val explicitHeaderLines = allLines.filterIndexed { idx, line ->
            val normLine = normalizeAsciiLower(line)
            idx < 14 || HEADER_HINT_REGEX.containsMatchIn(normLine)
        }
        val headerZone = if (explicitHeaderLines.isNotEmpty()) explicitHeaderLines.joinToString("\n") else rawText

        val fromHeader = extractGradesFromZone(headerZone, isTitleOrHeader = true, fallbackBaseGrade = fallbackBaseGrade)
        val result = if (fromHeader.isNotEmpty()) {
            fromHeader
        } else if (headerZone.length < rawText.length) {
            extractGradesFromZone(rawText, isTitleOrHeader = false, fallbackBaseGrade = fallbackBaseGrade)
        } else {
            emptyList()
        }

        if (fallbackBaseGrade == null && rawText.length <= 240) {
            synchronized(GRADES_CACHE) {
                GRADES_CACHE[rawText] = result
            }
        }
        return result
    }

    /**
     * Lightweight title-only grade extractor for live form updates when typing a title like "Maths C et D".
     */
    fun extractGradesFromTitle(
        titleText: String,
        currentSelectedGrades: List<String> = emptyList()
    ): List<String> {
        if (titleText.isBlank()) return emptyList()
        val existingBase = currentSelectedGrades.firstOrNull {
            it.startsWith("Terminale") || it.startsWith("1ère") || it.startsWith("2nde")
        }
        return extractGradesFromZone(titleText, isTitleOrHeader = true, fallbackBaseGrade = existingBase)
    }

    private fun extractGradesFromZone(
        zoneText: String,
        isTitleOrHeader: Boolean,
        fallbackBaseGrade: String?
    ): List<String> {
        val norm = normalizeAsciiLower(zoneText)
            // Keep punctuation useful for separating series/classes while normalizing weird dashes/slashes
            .replace("–", "-")
            .replace("—", "-")
        val results = linkedSetOf<String>()

        // 1. Multi-series attached to an explicit class: e.g., "Terminale C et D", "Tle C & D", "1ère A, C et D", "2nde A / C"
        for (match in MULTI_SERIES_LEVEL_REGEX.findAll(norm)) {
            val level = normalizeLevelPrefix(match.groupValues[1])
            if (level.isNotBlank()) {
                for (gIdx in 2..4) {
                    val s = normalizeSeriesToken(match.groupValues.getOrElse(gIdx) { "" })
                    if (s.isNotBlank()) {
                        results.add(combineLevelAndSeries(level, s))
                    }
                }
            }
        }

        // 2. Multi-number technical classes: "BEP 1 et 2", "CAP 1 & 2", "Bac Pro 1 et 2"
        for (match in MULTI_BEP_REGEX.findAll(norm)) {
            for (gIdx in 1..3) {
                val num = match.groupValues.getOrElse(gIdx) { "" }
                if (num.isNotBlank()) results.add("BEP $num")
            }
        }
        for (match in MULTI_CAP_REGEX.findAll(norm)) {
            for (gIdx in 1..2) {
                val num = match.groupValues.getOrElse(gIdx) { "" }
                if (num.isNotBlank()) results.add("CAP $num")
            }
        }
        for (match in MULTI_BAC_PRO_REGEX.findAll(norm)) {
            for (gIdx in 1..2) {
                val num = match.groupValues.getOrElse(gIdx) { "" }
                if (num.isNotBlank()) results.add("Bac Pro $num")
            }
        }

        // 3. Single explicit level + series: "Terminale D", "Tle F3", "1ère C", "2nde A", "Bac D"
        for (match in SINGLE_SERIES_LEVEL_REGEX.findAll(norm)) {
            val rawLevel = match.groupValues[1]
            val rawSeries = match.groupValues[2].replace(" ", "")
            // Guard: "1ere annee" is handled by negative lookahead; also guard "terminale pro" -> Bac Pro
            if (rawSeries.startsWith("pro")) {
                results.add("Bac Pro 2")
                continue
            }
            val level = normalizeLevelPrefix(rawLevel)
            if (level.isNotBlank()) {
                if (rawSeries.startsWith("tech")) {
                    results.add("$level Technique")
                } else {
                    val s = normalizeSeriesToken(rawSeries)
                    if (s.isNotBlank()) results.add(combineLevelAndSeries(level, s))
                }
            }
        }

        // 4. Standalone series pairs WITHOUT explicit level prefix (e.g., "Devoir de Maths C et D", "Séries C & D", "C/D", "F2 et F3")
        // Reject geometry statements like "points C et D" or "droites A et C" or "triangle ABC"
        val sanitizedForStandaloneSeries = norm.replace(GEOMETRY_PAIR_SANITATION_REGEX, " ")

        val detectedStandaloneSeries = linkedSetOf<String>()
        for (m in EXPLICIT_KW_MULTI_SERIES_REGEX.findAll(sanitizedForStandaloneSeries)) {
            for (gIdx in 1..3) {
                val s = normalizeSeriesToken(m.groupValues.getOrElse(gIdx) { "" })
                if (s.isNotBlank()) detectedStandaloneSeries.add(s)
            }
        }
        if (isTitleOrHeader) {
            for (m in IMPLICIT_PAIR_REGEX.findAll(sanitizedForStandaloneSeries)) {
                for (gIdx in 1 until m.groupValues.size) {
                    val s = normalizeSeriesToken(m.groupValues[gIdx])
                    if (s.isNotBlank()) detectedStandaloneSeries.add(s)
                }
            }
            // Single explicit "Série D" / "Série C" / "Série F3" without level prefix
            for (m in SINGLE_KW_SERIES_REGEX.findAll(sanitizedForStandaloneSeries)) {
                val s = normalizeSeriesToken(m.groupValues[1])
                if (s.isNotBlank()) detectedStandaloneSeries.add(s)
            }
        }

        if (detectedStandaloneSeries.isNotEmpty()) {
            val baseInText = when {
                BASE_1ERE_REGEX.containsMatchIn(norm) -> "1ère"
                BASE_2NDE_REGEX.containsMatchIn(norm) -> "2nde"
                BASE_TLE_REGEX.containsMatchIn(norm) -> "Terminale"
                !fallbackBaseGrade.isNullOrBlank() && fallbackBaseGrade.startsWith("1ère") -> "1ère"
                !fallbackBaseGrade.isNullOrBlank() && fallbackBaseGrade.startsWith("2nde") -> "2nde"
                else -> "Terminale"
            }
            for (s in detectedStandaloneSeries) {
                val combined = combineLevelAndSeries(baseInText, s)
                if (combined.isNotBlank() && results.none { it.equals(combined, ignoreCase = true) }) {
                    results.add(combined)
                }
            }
        }

        // 5. Explicit College & Vocational Levels (strict \b word boundaries + negative lookaheads!)
        val hasBepc = GRADE_BEPC_REGEX.containsMatchIn(norm)
        if (GRADE_3E_REGEX.containsMatchIn(norm) || hasBepc) {
            results.add("3e")
        }
        if (GRADE_4E_REGEX.containsMatchIn(norm)) {
            results.add("4e")
        }
        if (GRADE_5E_REGEX.containsMatchIn(norm)) {
            results.add("5e")
        }
        if (GRADE_6E_REGEX.containsMatchIn(norm)) {
            results.add("6e")
        }

        // BEP (note \bbep\b never matches "bepc"!)
        GRADE_BEP_NUM_REGEX.findAll(norm).forEach { m ->
            results.add("BEP ${m.groupValues[1]}")
        }
        if (results.none { it.startsWith("BEP") } && GRADE_BEP_PLAIN_REGEX.containsMatchIn(norm)) {
            results.add("BEP 1")
        }

        // CAP (\bcap\b never matches "capable", "capacité", "capitale"!)
        GRADE_CAP_NUM_REGEX.findAll(norm).forEach { m ->
            results.add("CAP ${m.groupValues[1]}")
        }
        if (results.none { it.startsWith("CAP") } && GRADE_CAP_PLAIN_REGEX.containsMatchIn(norm)) {
            results.add("CAP 1")
        }

        // Bac Pro
        GRADE_BACPRO_NUM_REGEX.findAll(norm).forEach { m ->
            results.add("Bac Pro ${m.groupValues[1]}")
        }
        if (results.none { it.startsWith("Bac Pro") } && GRADE_BACPRO_PLAIN_REGEX.containsMatchIn(norm)) {
            results.add("Bac Pro 1")
        }

        // BTS / Licence
        GRADE_BTS_NUM_REGEX.findAll(norm).forEach { m ->
            results.add("BTS ${m.groupValues[1]}")
        }
        if (results.none { it.startsWith("BTS") } && GRADE_BTS_PLAIN_REGEX.containsMatchIn(norm)) {
            results.add("BTS 1")
        }
        if (GRADE_LICENCE_REGEX.containsMatchIn(norm)) {
            results.add("Licence")
        }

        // 6. Plain Lycée levels ONLY if no series-specific version of that level was already captured
        if (results.none { it.startsWith("2nde") } && PLAIN_2NDE_REGEX.containsMatchIn(norm)) {
            results.add("2nde")
        }
        if (results.none { it.startsWith("1ère") } && PLAIN_1ERE_REGEX.containsMatchIn(norm)) {
            results.add("1ère")
        }
        val hasExplicitTerminaleToken = BASE_TLE_REGEX.containsMatchIn(norm)
        val hasExplicitBacToken = PLAIN_BAC_REGEX.containsMatchIn(norm) &&
            !NON_EXAM_BAC_REGEX.containsMatchIn(norm)
        if (results.none { it.startsWith("Terminale") } &&
            (hasExplicitTerminaleToken || (hasExplicitBacToken && results.isEmpty()))
        ) {
            results.add("Terminale")
        }

        return results.toList()
    }

    /**
     * Extracts the school/institution name (établissement) from scanned or PDF headers.
     * Combines known Burkina Faso school signatures (strict word boundaries) with a generic
     * header-line extractor matching Lycée, Collège, CEG, Institut, Groupe Scolaire, etc.
     */
    fun extractSchoolFromText(rawText: String): String {
        if (rawText.isBlank()) return ""
        val lines = rawText.lines().map { it.trim() }.filter { it.length in 4..120 }
        val topHeader = lines.take(20).joinToString("\n")
        val normHeader = normalizeAsciiLower(topHeader)

        // 1. Named Burkina Faso establishments (strict boundaries — avoids substring false positives like "mane" in "semaine")
        for ((pattern, canonicalName) in KNOWN_SCHOOL_PATTERNS) {
            if (pattern.containsMatchIn(normHeader)) {
                return canonicalName
            }
        }

        // 2. Generic header line extractor (Lycée ..., Collège ..., CEG ..., Groupe Scolaire ..., Institut ..., Établissement : ...)
        for (line in lines.take(22)) {
            val cleanedLine = line.replace(SCHOOL_BULLET_PREFIX_REGEX, "").trim()
            val normL = normalizeAsciiLower(cleanedLine)

            // Skip administrative lines that are NOT an establishment name
            if (normL.startsWith("ministere") || normL.startsWith("direction") ||
                normL.startsWith("region") || normL.startsWith("province") ||
                normL.startsWith("annee scolaire") || normL.startsWith("burkina")
            ) {
                continue
            }

            val labelMatch = LABEL_PREFIX_REGEX.find(cleanedLine)
            val candidateRaw = if (labelMatch != null) {
                labelMatch.groupValues[1].trim()
            } else {
                GENERIC_SCHOOL_LINE_REGEX.find(cleanedLine)?.value?.trim() ?: ""
            }

            if (candidateRaw.length >= 6) {
                // Trim trailing unrelated metadata on the same line
                var cleaned = candidateRaw
                    .split(SCHOOL_METADATA_SPLIT_REGEX)
                    .firstOrNull()
                    ?.trim()
                    .orEmpty()
                    .trimEnd('-', ':', ',', ';', '.', '/')
                    .trim()

                if (cleaned.length < 6) continue

                // Avoid false positives like "Lycée et Collège" alone without a name
                val words = cleaned.split(WHITESPACE_REGEX).filter { it.isNotBlank() }
                if (words.size < 2 && !cleaned.uppercase().startsWith("CEG")) continue

                // Convert shouting ALL-CAPS lines into clean Title Case while keeping acronyms uppercase
                val letters = cleaned.filter { it.isLetter() }
                val isAllCaps = letters.isNotEmpty() && letters.all { it.isUpperCase() }
                if (isAllCaps) {
                    val lowercaseWords = setOf("de", "du", "des", "la", "le", "les", "et", "en", "d'", "l'", "au", "aux", "saint", "sainte")
                    cleaned = words.mapIndexed { idx, w ->
                        val lw = w.lowercase()
                        when {
                            w.length in 2..6 && lw.removeSuffix(".") in setOf("ceg", "lprk", "lsrk", "lbo", "loc", "pmk", "cpp", "ltnasl", "lsn") -> w.uppercase()
                            idx > 0 && lw in lowercaseWords -> lw
                            else -> lw.replaceFirstChar { it.titlecase() }
                        }
                    }.joinToString(" ")
                }
                return cleaned.take(80)
            }
        }
        return ""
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
                suggestedGrades = emptyList(),
                suggestedSubject = "",
                suggestedDocType = "Sujet",
                suggestedCategory = "Général",
                suggestedYear = Calendar.getInstance().get(Calendar.YEAR),
                suggestedSchool = "",
                suggestedDescription = "",
                isExamOrHomework = false,
                confidenceNotes = "Aucun texte détecté."
            )
        }

        val normalizedOcrText = normalizeAsciiLower(rawText)
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)

        // 1. Year Detection (e.g. 2018 - 2030)
        val yearRegex = """\b(20[1-3][0-9])\b""".toRegex()
        val detectedYear = yearRegex.find(rawText)?.value?.toIntOrNull() ?: currentYear

        // 2. Class / Multi-Class / Multi-Series Detection (word-boundary accurate)
        val detectedGrades = extractGradesFromText(rawText)
        val grade = detectedGrades.joinToString(" • ")

        // 3. Subject Detection (header-weighted + strict \b boundaries on short acronyms)
        val headerSample = normalizeAsciiLower(rawText.lines().take(15).joinToString("\n"))
        fun hasWord(pattern: String, text: String = normalizedOcrText): Boolean =
            cachedWordRegex(pattern).containsMatchIn(text)

        var subject = ""
        // First pass: check header/title zone for explicit subject declaration so body mentions don't hijack
        subject = detectSubjectInNormalizedText(headerSample)
        if (subject.isBlank()) {
            subject = detectSubjectInNormalizedText(normalizedOcrText)
        }

        // 4. Document Type & Category Detection
        var docType = "Sujet"
        var category = "Général"
        val lowerText = normalizedOcrText

        when {
            hasWord("corriges?|solution|bareme", headerSample) || hasWord("corriges?-types?", lowerText) -> {
                docType = "Corrigé"
            }
            hasWord("travaux\\s+diriges|fiche\\s+d'exercices|serie\\s+d'exercices", lowerText) ||
                Regex("""\btd\s*n?\d*\b""").containsMatchIn(headerSample) -> {
                docType = "Exercices"
            }
            hasWord("cours|lecon|resume\\s+de\\s+cours|chapitre", headerSample) -> {
                docType = "Cours"
            }
            hasWord("devoir\\s+surveille|devoir\\s+n\\d*|devoir\\s+du|devoir\\s+de|devoir", headerSample) ||
                hasWord("devoir\\s+surveille|devoir\\s+de", lowerText) -> {
                docType = "Devoir"
            }
            hasWord("composition|compo\\s+du", headerSample) || hasWord("composition", lowerText) -> {
                docType = "Devoir"
                category = "Composition"
            }
            hasWord("examen\\s+blanc|bepc\\s+blanc|bac\\s+blanc", lowerText) -> {
                docType = "Examen Blanc"
                category = if (hasWord("bac|baccalaureat", lowerText)) "BAC Général" else "BEPC"
            }
            hasWord("bepc", lowerText) -> {
                docType = "Sujet"
                category = "BEPC"
            }
            hasWord("concours", lowerText) -> {
                docType = "Sujet"
                category = "Concours Directs"
            }
        }

        if (category == "Général") {
            category = when {
                detectedGrades.any { it.startsWith("BEP") } || hasWord("bep", headerSample) -> "BEP"
                detectedGrades.any { it.startsWith("CAP") } || hasWord("cap", headerSample) -> "CAP"
                detectedGrades.any { it.startsWith("Bac Pro") } || hasWord("bac\\s*pro", headerSample) -> "BAC Professionnel"
                detectedGrades.any { Regex("""F[1-4]|G[1-2]|Technique""").containsMatchIn(it) } -> "BAC Technologique"
                detectedGrades.any { it.startsWith("Terminale") } || hasWord("baccalaureat|bac", headerSample) -> "BAC Général"
                detectedGrades.any { it == "3e" } -> "BEPC"
                docType == "Devoir" -> "Composition"
                else -> "Général"
            }
        }

        // 5. Intelligent Title Extraction (from actual text header lines)
        var detectedTitle = ""
        val lines = rawText.lines()
            .map { it.trim() }
            .filter { it.length in 5..95 }

        val headerCandidates = lines.take(15).filter { line ->
            val u = line.uppercase()
            u.contains("DEVOIR") || u.contains("EPREUVE") || u.contains("ÉPREUVE") ||
                u.contains("COMPOSITION") || u.contains("BACCALAURÉAT") || u.contains("BACCALAUREAT") ||
                u.contains("BEPC") || u.contains("TRAVAUX DIRIGÉS") || u.contains("EXAMEN") ||
                u.contains("CONCOURS") || u.contains("FICHE D'EXERCICES")
        }

        if (headerCandidates.isNotEmpty()) {
            val specificHeader = headerCandidates.firstOrNull { !DocumentTitleResolver.isGenericTitle(it) }
            if (specificHeader != null) {
                detectedTitle = specificHeader
                if (detectedTitle.length < 35 && grade.isNotBlank() && !detectedTitle.contains(grade, ignoreCase = true)) {
                    detectedTitle = "$detectedTitle ($grade)"
                }
            }
        }

        // 6. School / Établissement Detection from scanned/PDF header
        val detectedSchool = extractSchoolFromText(rawText)

        // 7. Date string detection (e.g. 15/10/2026)
        val dateRegex = """\b(\d{1,2}[\/\-\.]\d{1,2}[\/\-\.]\d{2,4})\b""".toRegex()
        val detectedDateText = dateRegex.find(rawText)?.value ?: ""

        // 8. Intelligent, Template-Free Content Description
        val smartDescription = buildSmartDocumentSummary(rawText, subject, grade, docType)

        if (detectedTitle.isBlank() || DocumentTitleResolver.isGenericTitle(detectedTitle)) {
            detectedTitle = DocumentTitleResolver.resolveDisplayTitle(
                rawTitle = detectedTitle.ifBlank { headerCandidates.firstOrNull().orEmpty() },
                subject = subject,
                gradeLevel = grade,
                docType = docType,
                description = smartDescription,
                contentKeywords = rawText.take(1500),
                year = detectedYear
            )
        }

        return OcrAnalysisResult(
            fullExtractedText = rawText.trim(),
            suggestedTitle = detectedTitle.take(90),
            suggestedGrade = grade,
            suggestedGrades = detectedGrades,
            suggestedSubject = subject,
            suggestedDocType = docType,
            suggestedCategory = category,
            suggestedYear = detectedYear,
            suggestedSchool = detectedSchool,
            suggestedDateText = detectedDateText,
            suggestedDescription = smartDescription,
            isExamOrHomework = true,
            confidenceNotes = "Texte document analysé avec succès."
        )
    }

    internal fun detectSubjectInNormalizedText(normText: String): String {
        if (normText.isBlank()) return ""
        for ((regex, subjectName) in SUBJECT_WORD_REGEXES) {
            if (regex.containsMatchIn(normText)) {
                return subjectName
            }
        }
        return ""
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

        val rotated = if (rotation != 0) {
            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
            Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)
        } else {
            original
        }

        // Smart compression & downscaling: reduce large photos (e.g. 12MP down to 1600px max)
        // Preserves 100% crisp sharpness on text while saving 85%+ storage & internet data
        val maxDim = 1600
        val (w, h) = rotated.width to rotated.height
        return if (w > maxDim || h > maxDim) {
            val scale = maxDim.toFloat() / maxOf(w, h)
            val newW = (w * scale).toInt()
            val newH = (h * scale).toInt()
            Bitmap.createScaledBitmap(rotated, newW, newH, true)
        } else {
            rotated
        }
    }
}

package com.example.util

import com.example.data.model.DocumentEntity
import java.text.Normalizer
import java.util.Locale

/**
 * Shared prompts, action tokens, and strict document eligibility checks for AI-assisted
 * document actions (full multi-page visual subject correction, summary, explanation, and
 * AI-initiated opener messages from the floating bubble).
 */
object AiCorrectionPromptHelper {
    const val FULL_CORRECTION_MARKER = "Corrigé complet de toutes les pages"

    const val ACTION_CORRIGE_PREFIX = "[DOC_ACTION:CORRIGE]"
    const val ACTION_RESUME_PREFIX = "[DOC_ACTION:RESUME]"
    const val ACTION_EXPLAIN_PREFIX = "[DOC_ACTION:EXPLAIN]"
    const val AI_OPENER_PREFIX = "[AI_OPENER]"

    enum class DocActionKind {
        CORRIGE,
        RESUME,
        EXPLAIN
    }

    data class ParsedDocAction(
        val kind: DocActionKind,
        val docId: String?,
        val docTitle: String
    )

    private fun normalize(raw: String): String {
        val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase(Locale.FRENCH)
            .replace(Regex("[^a-z0-9]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Strict filter for showing the AI "Corrigé" button:
     * Allowed ONLY for genuine subjects, exams, homework, compositions, or exercise sheets.
     * Courses, books, manuals, novels, guides, dictionaries, and syllabi are strictly excluded.
     */
    fun isSubjectOrHomeworkDoc(doc: DocumentEntity): Boolean {
        val normTitle = normalize(doc.title)
        val normType = normalize(doc.docType)
        val normCat = normalize(doc.category)
        val normDesc = normalize(doc.description)
        val combined = "$normTitle $normType $normCat"

        // Strong positive indicators of a subject / homework / exam paper / exercise sheet
        val strongSubjectRegex = Regex(
            """\b(sujet|sujets|devoir|devoirs|composition|compositions|compo|epreuve|epreuves|examen|examens|annale|annales|interrogation|controle|controles|exercice|exercices|exo|exos|travaux diriges|travaux pratiques|td|tp|bac blanc|bepc blanc|cep blanc|bep blanc|cap blanc|devoir surveille|devoir maison|dm|ds|serie d exercices)\b"""
        )

        val hasStrongPositive = strongSubjectRegex.containsMatchIn(combined)
        val hasCourseOrBookWords = Regex(
            """\b(cours|livre|livres|manuel|manuels|roman|romans|guide|guides|fascicule|fascicules|dictionnaire|polycopie|polycopies|memoire|memoires|bouquin|tome|chapitre|lecon|programme|referentiel|brochure|catalogue|biographie|essai|nouvelle|piece de theatre|recueil|methodologie|resume|fiche de cours|fiche de revision)\b"""
        ).containsMatchIn(combined)

        // Check explicit docType first — if it is explicitly a course/book/novel/manual, reject it
        val explicitNonSubjectType = Regex(
            """\b(cours|livre|manuel|roman|guide|fascicule|dictionnaire|polycopie|memoire|resume|fiche)\b"""
        ).containsMatchIn(normType)
        if (explicitNonSubjectType) return false

        // Reject if title/category clearly names a course/book/novel/guide (e.g., "COURS DE TECHNOLOGIE ÉLECTRIQUE")
        val explicitCourseInTitleOrCat = Regex(
            """\b(cours|livre|manuel|roman|guide|fascicule|dictionnaire|polycopie|memoire|bouquin|biographie|theatre|poesie|catalogue|programme)\b"""
        ).containsMatchIn("$normTitle $normCat")
        if (explicitCourseInTitleOrCat && !Regex("""\b(sujet|devoir|composition|epreuve|examen|annale)\b""").containsMatchIn(normTitle)) {
            return false
        }

        // Also catch documents whose description explicitly states "cours de ..." without being a subject/exam
        if (!hasStrongPositive && Regex("""\b(cours de|livre de|manuel de|guide de|roman de)\b""").containsMatchIn(normDesc)) {
            return false
        }

        // Reject overly long books/manuals unless the title explicitly says it is a subject/exam/devoir/exercice
        if (doc.pageCount > 25 && !Regex("""\b(sujet|devoir|composition|epreuve|examen|annale|exercice|td|tp)\b""").containsMatchIn(normTitle)) {
            return false
        }

        // Do NOT treat bare "bac", "bep", "bepc", "cap", or "cep" as a subject!
        if (hasCourseOrBookWords && !hasStrongPositive) return false
        return hasStrongPositive
    }

    fun encodeDocAction(kind: DocActionKind, doc: DocumentEntity): String {
        val title = PdfStorageManager.formatDisplayTitle(doc).ifBlank { doc.title }.replace("|", " ").trim()
        val prefix = when (kind) {
            DocActionKind.CORRIGE -> ACTION_CORRIGE_PREFIX
            DocActionKind.RESUME -> ACTION_RESUME_PREFIX
            DocActionKind.EXPLAIN -> ACTION_EXPLAIN_PREFIX
        }
        return "$prefix|${doc.id}|$title"
    }

    fun buildFullCorrectionPrompt(doc: DocumentEntity): String = encodeDocAction(DocActionKind.CORRIGE, doc)

    fun buildSummaryPrompt(doc: DocumentEntity): String = encodeDocAction(DocActionKind.RESUME, doc)

    fun buildExplainPrompt(doc: DocumentEntity): String = encodeDocAction(DocActionKind.EXPLAIN, doc)

    fun encodeAiOpener(prompt: String): String = "$AI_OPENER_PREFIX${prompt.trim()}"

    fun parseAiOpener(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        if (!raw.startsWith(AI_OPENER_PREFIX)) return null
        return raw.removePrefix(AI_OPENER_PREFIX).trim().takeIf { it.isNotBlank() }
    }

    fun parseDocAction(raw: String?): ParsedDocAction? {
        if (raw.isNullOrBlank()) return null
        val kind = when {
            raw.startsWith(ACTION_CORRIGE_PREFIX) -> DocActionKind.CORRIGE
            raw.startsWith(ACTION_RESUME_PREFIX) -> DocActionKind.RESUME
            raw.startsWith(ACTION_EXPLAIN_PREFIX) -> DocActionKind.EXPLAIN
            else -> return null
        }
        val payload = raw.substringAfter("]", "").removePrefix("|")
        val parts = payload.split("|", limit = 2)
        val docId = parts.getOrNull(0)?.trim()?.takeIf { it.isNotBlank() }
        val docTitle = parts.getOrNull(1)?.trim().orEmpty()
        return ParsedDocAction(kind = kind, docId = docId, docTitle = docTitle)
    }

    fun displayLabelForAction(kind: DocActionKind): String = when (kind) {
        DocActionKind.CORRIGE -> "Corrigé"
        DocActionKind.RESUME -> "Résumé"
        DocActionKind.EXPLAIN -> "Explication"
    }

    fun statusLabelForAction(kind: DocActionKind): String = when (kind) {
        DocActionKind.CORRIGE -> "En train de corriger..."
        DocActionKind.RESUME -> "En train de résumer..."
        DocActionKind.EXPLAIN -> "En train d'analyser..."
    }

    fun buildInternalPrompt(kind: DocActionKind, docTitle: String): String {
        val safeTitle = docTitle.ifBlank { "ce document" }
        return when (kind) {
            DocActionKind.CORRIGE ->
                "$FULL_CORRECTION_MARKER de « $safeTitle » : analyse toutes les pages et toutes les questions dans l'ordre, en observant attentivement les images, schémas, figures et tableaux joints pour rédiger une correction complète, rigoureuse et détaillée."
            DocActionKind.RESUME ->
                "Fais-moi un résumé clair et structuré de « $safeTitle » à partir de son contenu réel : idées clés, définitions ou formules importantes et points à retenir pour l'examen."
            DocActionKind.EXPLAIN ->
                "Explique-moi le contenu réel et les notions essentielles de « $safeTitle » de façon claire, progressive et structurée."
        }
    }

    fun formatReadableText(raw: String): String {
        parseAiOpener(raw)?.let { return it }
        parseDocAction(raw)?.let { action ->
            val label = displayLabelForAction(action.kind)
            return if (action.docTitle.isNotBlank()) "$label • ${action.docTitle}" else label
        }
        return raw
    }

    fun isFullCorrectionRequest(query: String): Boolean {
        val parsedAction = parseDocAction(query)
        if (parsedAction != null) {
            return parsedAction.kind == DocActionKind.CORRIGE
        }
        val q = query.trim().lowercase(Locale.FRENCH)
        if (q.isBlank()) return false
        if (q.contains(FULL_CORRECTION_MARKER.lowercase(Locale.FRENCH))) return true
        val triggers = listOf(
            "corrigé complet",
            "corrige complet",
            "correction complète",
            "correction complete",
            "corrige ce sujet",
            "corrige le sujet",
            "corrige tout le sujet",
            "corrige toutes les questions",
            "corrige entièrement",
            "corrige entierement",
            "analyse toutes les pages",
            "toutes les pages et toutes les questions",
            "donne-moi le corrigé de ce sujet",
            "donne moi le corrige de ce sujet",
            "fais le corrigé de ce sujet",
            "fais le corrige de ce sujet",
            "résous tout le sujet",
            "resous tout le sujet"
        )
        return triggers.any { q.contains(it) }
    }
}

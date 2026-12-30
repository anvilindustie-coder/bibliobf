package com.example.util

import com.example.data.model.DocumentEntity
import java.util.Locale

/**
 * Shared prompts and intent detection for full multi-page visual AI subject correction
 * (capturing all page images so diagrams, circuits, graphs, and geometry figures are inspected).
 */
object AiCorrectionPromptHelper {
    const val FULL_CORRECTION_MARKER = "Corrigé complet de toutes les pages"

    fun buildFullCorrectionPrompt(doc: DocumentEntity): String {
        val title = PdfStorageManager.formatDisplayTitle(doc).ifBlank { doc.title }
        return "$FULL_CORRECTION_MARKER de « $title » : analyse toutes les pages et toutes les questions dans l'ordre, en observant attentivement les images, schémas, figures et tableaux joints pour rédiger une correction complète et détaillée."
    }

    fun isFullCorrectionRequest(query: String): Boolean {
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

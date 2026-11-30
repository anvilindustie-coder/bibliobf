package com.example.util

object ResponseTextSanitizer {

    /**
     * Sanitizes AI response text when it might have been cut off prematurely.
     * Ensures the displayed response never stops abruptly on a cut word or half-sentence.
     * It trims back cleanly to the last complete paragraph (double newline) or sentence ending (. ! ? : ■ ]),
     * returning Pair(cleanDisplayableText, wasCut).
     */
    fun sanitizeEndOfResponse(raw: String): Pair<String, Boolean> {
        var trimmed = raw.trimEnd()
        if (trimmed.isEmpty()) return Pair("", false)

        // Trim any half-written structured tag at the very end (e.g. "[DOC_CARD:doc_12" without closing "]")
        val lastOpenBracket = trimmed.lastIndexOf('[')
        val lastCloseBracket = trimmed.lastIndexOf(']')
        var hadIncompleteTag = false
        if (lastOpenBracket > lastCloseBracket && lastOpenBracket >= trimmed.length - 120) {
            val candidateTag = trimmed.substring(lastOpenBracket)
            if (candidateTag.startsWith("[DOC_CARD") ||
                candidateTag.startsWith("[ASTUCE_CARD") ||
                candidateTag.startsWith("[IMAGE_SEARCH") ||
                candidateTag.startsWith("[DIAGRAM")
            ) {
                trimmed = trimmed.substring(0, lastOpenBracket).trimEnd()
                hadIncompleteTag = true
                if (trimmed.isEmpty()) return Pair("", true)
            }
        }

        val lastChar = trimmed.last()
        // If it terminates on a dangling colon ':', handle gracefully
        if (lastChar == ':') {
            return if (trimmed.contains("[DOC_CARD:") || trimmed.contains("[ASTUCE_CARD:")) {
                Pair(trimmed.dropLast(1).trimEnd() + " :\n\nTouchez un document pour l'ouvrir immédiatement !", false)
            } else {
                Pair(trimmed.dropLast(1).trimEnd() + ".", true)
            }
        }

        // If it already terminates with normal punctuation or bracket, it's clean and complete
        if (lastChar == '.' || lastChar == '!' || lastChar == '?' || lastChar == '■' || lastChar == ']' || lastChar == ')') {
            return Pair(trimmed, hadIncompleteTag)
        }

        // If the text is short (< 150 chars), it could be a formula or title that doesn't need a period
        if (trimmed.length < 150) {
            return Pair(trimmed, hadIncompleteTag)
        }

        // Check if there's a paragraph end (\n\n) near the end (within the last 250 chars)
        val lastDoubleNewline = trimmed.lastIndexOf("\n\n")
        if (lastDoubleNewline > 80 && lastDoubleNewline >= trimmed.length - 250) {
            val clean = trimmed.substring(0, lastDoubleNewline).trimEnd()
            return Pair(clean, true)
        }

        // Check for last complete sentence ending (. or ! or ?) followed by whitespace or newline
        val sentenceRegex = Regex("""[\.!\?]\s+""")
        val matches = sentenceRegex.findAll(trimmed).toList()
        if (matches.isNotEmpty()) {
            val lastMatch = matches.last()
            val cutoff = lastMatch.range.first + 1
            if (cutoff > 80 && cutoff >= trimmed.length - 280) {
                val clean = trimmed.substring(0, cutoff).trimEnd()
                return Pair(clean, true)
            }
        }

        // Check for single newline
        val lastNewline = trimmed.lastIndexOf('\n')
        if (lastNewline > 80 && lastNewline >= trimmed.length - 180) {
            val clean = trimmed.substring(0, lastNewline).trimEnd()
            return Pair(clean, true)
        }

        // If no safe boundary found within trailing window, return text as is
        return Pair(trimmed, hadIncompleteTag)
    }

    /**
     * Strictly verifies whether a message is genuinely truncated (needing the small continue button).
     * Returns true ONLY if the response is genuinely incomplete, preventing the button from appearing everywhere.
     */
    fun isGenuinelyTruncated(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < 500) return false

        val lastChar = trimmed.last()
        // If it ends with clear punctuation or conclusion, it is NOT truncated
        if (lastChar == '.' || lastChar == '!' || lastChar == '?' || lastChar == '■' || lastChar == ']') {
            return false
        }

        // It is truncated if it ends abruptly without punctuation
        return true
    }
}

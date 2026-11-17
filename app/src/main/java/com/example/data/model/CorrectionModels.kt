package com.example.data.model

import android.net.Uri
import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

data class PendingCorrectionUpload(
    val id: String,
    val title: String,
    val isPdf: Boolean,
    val pdfFileName: String? = null,
    val pdfBytes: ByteArray? = null,
    val imageUris: List<Uri> = emptyList()
)

@Immutable
data class DocumentCorrectionItem(
    val id: String,
    val title: String,
    val type: String, // "PDF" or "IMAGES"
    val pdfUrl: String? = null,
    val localPdfId: String? = null,
    val imagePaths: List<String> = emptyList(),
    val pageCount: Int = 1
) {
    val isPdf: Boolean
        get() = type.equals("PDF", ignoreCase = true)

    val effectivePageCount: Int
        get() = if (isPdf) pageCount.coerceAtLeast(1) else imagePaths.size.coerceAtLeast(pageCount).coerceAtLeast(1)
}

object CorrectionJsonHelper {
    private const val CLOUD_MARKER_START = "<!--BIBLIO_CORR:"
    private const val CLOUD_MARKER_END = "-->"

    fun parseCorrections(json: String?): List<DocumentCorrectionItem> {
        val raw = json?.trim() ?: return emptyList()
        if (raw.isBlank() || !raw.startsWith("[")) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val result = mutableListOf<DocumentCorrectionItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "corr_${i + 1}")
                val title = obj.optString("title", "Corrigé ${i + 1}").ifBlank { "Corrigé ${i + 1}" }
                val type = obj.optString("type", "PDF").uppercase()
                val pdfUrl = obj.optString("pdfUrl", "").takeIf { it.isNotBlank() && it != "null" }
                val localPdfId = obj.optString("localPdfId", "").takeIf { it.isNotBlank() && it != "null" }
                val imagesArr = obj.optJSONArray("imagePaths")
                val imagePaths = mutableListOf<String>()
                if (imagesArr != null) {
                    for (j in 0 until imagesArr.length()) {
                        val path = imagesArr.optString(j, "").trim()
                        if (path.isNotBlank() && path != "null") {
                            imagePaths.add(path)
                        }
                    }
                }
                val pageCount = obj.optInt("pageCount", if (type == "IMAGES") imagePaths.size.coerceAtLeast(1) else 1)
                if (type == "PDF" && (!pdfUrl.isNullOrBlank() || !localPdfId.isNullOrBlank())) {
                    result.add(
                        DocumentCorrectionItem(
                            id = id,
                            title = title,
                            type = "PDF",
                            pdfUrl = pdfUrl,
                            localPdfId = localPdfId,
                            imagePaths = emptyList(),
                            pageCount = pageCount.coerceAtLeast(1)
                        )
                    )
                } else if (type == "IMAGES" && imagePaths.isNotEmpty()) {
                    result.add(
                        DocumentCorrectionItem(
                            id = id,
                            title = title,
                            type = "IMAGES",
                            pdfUrl = null,
                            localPdfId = null,
                            imagePaths = imagePaths,
                            pageCount = imagePaths.size.coerceAtLeast(1)
                        )
                    )
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun serializeCorrections(items: List<DocumentCorrectionItem>): String? {
        if (items.isEmpty()) return null
        val arr = JSONArray()
        items.forEachIndexed { idx, item ->
            val obj = JSONObject().apply {
                put("id", item.id.ifBlank { "corr_${idx + 1}" })
                put("title", item.title.ifBlank { "Corrigé ${idx + 1}" })
                put("type", if (item.isPdf) "PDF" else "IMAGES")
                if (!item.pdfUrl.isNullOrBlank()) put("pdfUrl", item.pdfUrl)
                if (!item.localPdfId.isNullOrBlank()) put("localPdfId", item.localPdfId)
                if (item.imagePaths.isNotEmpty()) {
                    put("imagePaths", JSONArray(item.imagePaths))
                }
                put("pageCount", item.effectivePageCount)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    fun encodeIntoKeywords(baseKeywords: String, correctionsJson: String?): String {
        val cleanBase = extractFromKeywords(baseKeywords).first.trim()
        val corr = correctionsJson?.trim()
        if (corr.isNullOrBlank()) return cleanBase
        val encoded = android.util.Base64.encodeToString(
            corr.toByteArray(Charsets.UTF_8),
            android.util.Base64.NO_WRAP
        )
        return if (cleanBase.isBlank()) {
            "$CLOUD_MARKER_START$encoded$CLOUD_MARKER_END"
        } else {
            "$cleanBase $CLOUD_MARKER_START$encoded$CLOUD_MARKER_END"
        }
    }

    fun extractFromKeywords(rawKeywords: String?): Pair<String, String?> {
        val raw = rawKeywords ?: return "" to null
        val startIdx = raw.indexOf(CLOUD_MARKER_START)
        if (startIdx == -1) return raw to null
        val endIdx = raw.indexOf(CLOUD_MARKER_END, startIdx + CLOUD_MARKER_START.length)
        if (endIdx == -1) return raw to null
        val b64 = raw.substring(startIdx + CLOUD_MARKER_START.length, endIdx).trim()
        val cleanBefore = raw.substring(0, startIdx).trim()
        val cleanAfter = raw.substring(endIdx + CLOUD_MARKER_END.length).trim()
        val cleanText = listOf(cleanBefore, cleanAfter).filter { it.isNotBlank() }.joinToString(" ")
        val decoded = try {
            String(android.util.Base64.decode(b64, android.util.Base64.DEFAULT), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
        return cleanText to decoded
    }
}

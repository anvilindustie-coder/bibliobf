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
    private const val IMG_MARKER_START = "<!--BIBLIO_IMGS:"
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

    fun encodeIntoKeywords(
        baseKeywords: String,
        correctionsJson: String?,
        imageUrisJson: String? = null
    ): String {
        val (cleanBase, _, _) = extractAllFromKeywords(baseKeywords)
        val parts = mutableListOf<String>()
        if (cleanBase.isNotBlank()) parts.add(cleanBase)

        val corr = correctionsJson?.trim()?.takeIf { it.isNotBlank() && it != "null" }
        if (corr != null) {
            val encodedCorr = android.util.Base64.encodeToString(
                corr.toByteArray(Charsets.UTF_8),
                android.util.Base64.NO_WRAP
            )
            parts.add("$CLOUD_MARKER_START$encodedCorr$CLOUD_MARKER_END")
        }

        val imgs = imageUrisJson?.trim()?.takeIf { it.isNotBlank() && it != "null" && it.startsWith("[") }
        if (imgs != null) {
            val encodedImgs = android.util.Base64.encodeToString(
                imgs.toByteArray(Charsets.UTF_8),
                android.util.Base64.NO_WRAP
            )
            parts.add("$IMG_MARKER_START$encodedImgs$CLOUD_MARKER_END")
        }

        return parts.joinToString(" ")
    }

    fun extractFromKeywords(rawKeywords: String?): Pair<String, String?> {
        val (cleanText, corr, _) = extractAllFromKeywords(rawKeywords)
        return cleanText to corr
    }

    fun extractAllFromKeywords(rawKeywords: String?): Triple<String, String?, String?> {
        val raw = rawKeywords ?: return Triple("", null, null)
        var working = raw
        var decodedCorr: String? = null
        var decodedImgs: String? = null

        extractMarker(working, CLOUD_MARKER_START)?.let { (stripped, payload) ->
            working = stripped
            decodedCorr = payload
        }
        extractMarker(working, IMG_MARKER_START)?.let { (stripped, payload) ->
            working = stripped
            decodedImgs = payload
        }

        return Triple(working.trim(), decodedCorr, decodedImgs)
    }

    private fun extractMarker(input: String, startMarker: String): Pair<String, String?>? {
        val startIdx = input.indexOf(startMarker)
        if (startIdx == -1) return null
        val endIdx = input.indexOf(CLOUD_MARKER_END, startIdx + startMarker.length)
        if (endIdx == -1) return null
        val b64 = input.substring(startIdx + startMarker.length, endIdx).trim()
        val before = input.substring(0, startIdx).trim()
        val after = input.substring(endIdx + CLOUD_MARKER_END.length).trim()
        val clean = listOf(before, after).filter { it.isNotBlank() }.joinToString(" ")
        val decoded = try {
            String(android.util.Base64.decode(b64, android.util.Base64.DEFAULT), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
        return clean to decoded
    }
}

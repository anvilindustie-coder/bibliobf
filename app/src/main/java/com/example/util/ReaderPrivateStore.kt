package com.example.util

import android.content.Context
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Strictly device-local, per-user private reader state:
 * - Exact reading resume position (page index + vertical scroll offset)
 * - Private page highlight markers and text notes (NEVER synced or shown to other users)
 * - Global warm night mode preference for anti-eye-strain reading
 */
object ReaderPrivateStore {
    private const val PREFS_NAME = "bibliobf_reader_private_v1"
    private const val KEY_WARM_NIGHT = "warm_night_mode_enabled"
    private const val KEY_POS_PREFIX = "pos_"
    private const val KEY_ANN_PREFIX = "ann_"

    enum class HighlightColor(val key: String, val label: String, val color: Color) {
        NONE("none", "Aucun", Color.Transparent),
        YELLOW("yellow", "Jaune", Color(0xFFFACC15)),
        GREEN("green", "Vert", Color(0xFF34D399)),
        BLUE("blue", "Bleu", Color(0xFF38BDF8)),
        ROSE("rose", "Rose", Color(0xFFFB7185));

        companion object {
            fun fromKey(key: String?): HighlightColor =
                entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: NONE
        }
    }

    data class SavedReaderPosition(
        val pageIndex: Int,
        val scrollOffsetPx: Int,
        val updatedAt: Long
    )

    data class PrivateNote(
        val id: String,
        val text: String,
        val createdAt: Long
    )

    data class PrivatePageAnnotation(
        val pageIndex: Int,
        val highlight: HighlightColor = HighlightColor.NONE,
        val notes: List<PrivateNote> = emptyList()
    ) {
        val hasContent: Boolean get() = highlight != HighlightColor.NONE || notes.isNotEmpty()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun scopedKey(prefix: String, userId: String, docId: String): String {
        val safeUser = userId.trim().ifBlank { "local" }
        return "${prefix}${safeUser}__${docId.trim()}"
    }

    // ---------------------------------------------------------------------
    // WARM NIGHT MODE
    // ---------------------------------------------------------------------

    fun isWarmNightMode(context: Context): Boolean =
        prefs(context).getBoolean(KEY_WARM_NIGHT, false)

    fun setWarmNightMode(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_WARM_NIGHT, enabled).apply()
    }

    // ---------------------------------------------------------------------
    // EXACT RESUME POSITION
    // ---------------------------------------------------------------------

    fun savePosition(
        context: Context,
        userId: String,
        docId: String,
        pageIndex: Int,
        scrollOffsetPx: Int
    ) {
        if (docId.isBlank()) return
        val obj = JSONObject().apply {
            put("p", pageIndex.coerceAtLeast(0))
            put("o", scrollOffsetPx.coerceAtLeast(0))
            put("t", System.currentTimeMillis())
        }
        prefs(context).edit().putString(scopedKey(KEY_POS_PREFIX, userId, docId), obj.toString()).apply()
    }

    fun getPosition(
        context: Context,
        userId: String,
        docId: String
    ): SavedReaderPosition? {
        if (docId.isBlank()) return null
        val raw = prefs(context).getString(scopedKey(KEY_POS_PREFIX, userId, docId), null) ?: return null
        return try {
            val obj = JSONObject(raw)
            SavedReaderPosition(
                pageIndex = obj.optInt("p", 0).coerceAtLeast(0),
                scrollOffsetPx = obj.optInt("o", 0).coerceAtLeast(0),
                updatedAt = obj.optLong("t", 0L)
            )
        } catch (_: Throwable) {
            null
        }
    }

    // ---------------------------------------------------------------------
    // PRIVATE HIGHLIGHTS & NOTES (PER USER + PER DOCUMENT)
    // ---------------------------------------------------------------------

    fun getAllAnnotations(
        context: Context,
        userId: String,
        docId: String
    ): Map<Int, PrivatePageAnnotation> {
        if (docId.isBlank()) return emptyMap()
        val raw = prefs(context).getString(scopedKey(KEY_ANN_PREFIX, userId, docId), null) ?: return emptyMap()
        return try {
            val root = JSONObject(raw)
            val result = mutableMapOf<Int, PrivatePageAnnotation>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val pageIdx = k.toIntOrNull() ?: continue
                val obj = root.optJSONObject(k) ?: continue
                val highlight = HighlightColor.fromKey(obj.optString("h", "none"))
                val notesArr = obj.optJSONArray("n") ?: JSONArray()
                val notes = buildList {
                    for (i in 0 until notesArr.length()) {
                        val nObj = notesArr.optJSONObject(i) ?: continue
                        val txt = nObj.optString("tx").trim()
                        if (txt.isNotEmpty()) {
                            add(
                                PrivateNote(
                                    id = nObj.optString("id").ifBlank { UUID.randomUUID().toString() },
                                    text = txt,
                                    createdAt = nObj.optLong("ts", 0L)
                                )
                            )
                        }
                    }
                }
                val ann = PrivatePageAnnotation(pageIdx, highlight, notes)
                if (ann.hasContent) result[pageIdx] = ann
            }
            result
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    private fun saveAllAnnotations(
        context: Context,
        userId: String,
        docId: String,
        map: Map<Int, PrivatePageAnnotation>
    ) {
        val root = JSONObject()
        map.forEach { (pageIdx, ann) ->
            if (ann.hasContent) {
                val notesArr = JSONArray()
                ann.notes.forEach { note ->
                    notesArr.put(
                        JSONObject().apply {
                            put("id", note.id)
                            put("tx", note.text)
                            put("ts", note.createdAt)
                        }
                    )
                }
                root.put(
                    pageIdx.toString(),
                    JSONObject().apply {
                        put("h", ann.highlight.key)
                        put("n", notesArr)
                    }
                )
            }
        }
        prefs(context).edit().putString(scopedKey(KEY_ANN_PREFIX, userId, docId), root.toString()).apply()
    }

    fun setPageHighlight(
        context: Context,
        userId: String,
        docId: String,
        pageIndex: Int,
        highlight: HighlightColor
    ): Map<Int, PrivatePageAnnotation> {
        val current = getAllAnnotations(context, userId, docId).toMutableMap()
        val existing = current[pageIndex] ?: PrivatePageAnnotation(pageIndex)
        val updated = existing.copy(highlight = highlight)
        if (updated.hasContent) current[pageIndex] = updated else current.remove(pageIndex)
        saveAllAnnotations(context, userId, docId, current)
        return current
    }

    fun addPageNote(
        context: Context,
        userId: String,
        docId: String,
        pageIndex: Int,
        noteText: String
    ): Map<Int, PrivatePageAnnotation> {
        val clean = noteText.trim()
        if (clean.isEmpty()) return getAllAnnotations(context, userId, docId)
        val current = getAllAnnotations(context, userId, docId).toMutableMap()
        val existing = current[pageIndex] ?: PrivatePageAnnotation(pageIndex)
        val newNote = PrivateNote(
            id = UUID.randomUUID().toString(),
            text = clean,
            createdAt = System.currentTimeMillis()
        )
        current[pageIndex] = existing.copy(notes = existing.notes + newNote)
        saveAllAnnotations(context, userId, docId, current)
        return current
    }

    fun deletePageNote(
        context: Context,
        userId: String,
        docId: String,
        pageIndex: Int,
        noteId: String
    ): Map<Int, PrivatePageAnnotation> {
        val current = getAllAnnotations(context, userId, docId).toMutableMap()
        val existing = current[pageIndex] ?: return current
        val updated = existing.copy(notes = existing.notes.filterNot { it.id == noteId })
        if (updated.hasContent) current[pageIndex] = updated else current.remove(pageIndex)
        saveAllAnnotations(context, userId, docId, current)
        return current
    }
}

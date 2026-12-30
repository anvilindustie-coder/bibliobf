package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.io.File
import java.util.Locale

/**
 * Helper for data-saving Wi-Fi-only pack downloads and safe cleanup of temporary PDF caches
 * without touching explicitly downloaded offline documents.
 */
object OfflineStorageHelper {
    private const val PREFS_NAME = "bibliobf_offline_prefs"
    private const val KEY_WIFI_ONLY_PACKS = "wifi_only_packs"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isWifiOnlyPacks(context: Context): Boolean =
        prefs(context).getBoolean(KEY_WIFI_ONLY_PACKS, false)

    fun setWifiOnlyPacks(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_WIFI_ONLY_PACKS, enabled).apply()
    }

    fun isOnWifi(context: Context): Boolean {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        } catch (_: Throwable) {
            false
        }
    }

    fun computeTotalOfflineBytes(context: Context): Long {
        val dirs = listOf(
            File(context.cacheDir, "pdf_cache"),
            File(context.cacheDir, "pdf_fallback"),
            File(context.filesDir, "downloads"),
            File(context.filesDir, "pdfs")
        )
        return dirs.sumOf { folderSize(it) }
    }

    private fun buildProtectedIdSet(context: Context, protectedDocIds: Set<String>): Set<String> {
        val safeIds = mutableSetOf<String>()
        protectedDocIds.forEach { raw ->
            val sanitized = sanitizeId(raw)
            if (sanitized.isNotBlank()) {
                safeIds.add(sanitized)
                safeIds.add(sanitized.removePrefix("doc_"))
            }
        }
        // Always protect anything actually saved under filesDir/downloads or filesDir/pdfs on disk
        listOf(File(context.filesDir, "downloads"), File(context.filesDir, "pdfs")).forEach { dir ->
            if (!dir.exists()) return@forEach
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.extension.equals("pdf", ignoreCase = true)) {
                    val stem = f.nameWithoutExtension
                    safeIds.add(stem)
                    safeIds.add(stem.removePrefix("doc_"))
                }
            }
        }
        return safeIds
    }

    fun computeTemporaryCacheBytes(context: Context, protectedDocIds: Set<String>): Long {
        val safeIds = buildProtectedIdSet(context, protectedDocIds)
        val cacheDirs = listOf(
            File(context.cacheDir, "pdf_cache"),
            File(context.cacheDir, "pdf_fallback")
        )
        var total = 0L
        cacheDirs.forEach { dir ->
            if (!dir.exists()) return@forEach
            dir.listFiles()?.forEach { f ->
                if (f.isFile && !isProtectedFile(f, safeIds)) {
                    total += f.length()
                }
            }
        }
        return total
    }

    fun clearTemporaryCache(context: Context, protectedDocIds: Set<String>): Long {
        val safeIds = buildProtectedIdSet(context, protectedDocIds)
        val cacheDirs = listOf(
            File(context.cacheDir, "pdf_cache"),
            File(context.cacheDir, "pdf_fallback")
        )
        var freed = 0L
        cacheDirs.forEach { dir ->
            if (!dir.exists()) return@forEach
            dir.listFiles()?.forEach { f ->
                if (f.isFile && !isProtectedFile(f, safeIds)) {
                    val len = f.length()
                    if (runCatching { f.delete() }.getOrDefault(false)) {
                        freed += len
                    }
                }
            }
        }
        return freed
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L -> String.format(Locale.FRANCE, "%.1f Mo", safe / (1024f * 1024f))
            safe >= 1024L -> "${safe / 1024L} Ko"
            else -> "$safe o"
        }
    }

    private fun sanitizeId(id: String): String =
        id.replace(Regex("[^a-zA-Z0-9_-]"), "_")

    private fun isProtectedFile(file: File, safeIds: Set<String>): Boolean {
        val stem = file.nameWithoutExtension
        val stripped = stem.removePrefix("doc_")
        return stem in safeIds || stripped in safeIds
    }

    private fun folderSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var sum = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) sum += f.length()
        }
        return sum
    }
}

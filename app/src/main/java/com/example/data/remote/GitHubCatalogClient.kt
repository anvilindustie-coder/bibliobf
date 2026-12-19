package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.data.model.CorrectionJsonHelper
import com.example.data.model.DocumentEntity
import com.example.util.DocumentTitleResolver
import com.example.util.NetworkHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Fetches the static document catalog (`catalog.json`) from GitHub raw CDN or the
 * Cloudflare Worker relay with ZERO Firestore reads.
 *
 * Supports HTTP ETag (`If-None-Match` / `304 Not Modified`) so repeat syncs cost
 * almost zero bandwidth on slow 3G/4G connections.
 */
object GitHubCatalogClient {

    private const val TAG = "GitHubCatalogClient"
    private const val PREFS_NAME = "bibliobf_github_catalog_prefs"
    private const val KEY_CUSTOM_CATALOG_URL = "custom_catalog_url"
    private const val KEY_LAST_ETAG = "last_catalog_etag"
    private const val KEY_LAST_ETAG_URL = "last_catalog_etag_url"
    private const val KEY_LAST_GENERATED_AT_MS = "last_catalog_generated_at_ms"
    private const val KEY_LAST_SUCCESS_AT_MS = "last_catalog_success_at_ms"
    private const val KEY_LAST_WORKING_URL = "last_catalog_working_url"

    private val catalogHttp11Client by lazy {
        NetworkHelper.vpnResilientHttp11Client.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private val catalogHttpClient by lazy {
        NetworkHelper.vpnResilientHttpClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    data class CatalogFetchResult(
        val activeDocs: List<DocumentEntity> = emptyList(),
        val hiddenDocIds: List<String> = emptyList(),
        val maxUpdatedAt: Long = 0L,
        val generatedAtMs: Long = 0L,
        val sourceUrl: String? = null,
        val notModified: Boolean = false,
        val succeeded: Boolean = false
    )

    internal fun buildCandidateUrls(
        customUrl: String?,
        githubApiConfigUrl: String?,
        githubRelayUrl: String?
    ): List<String> {
        val candidates = LinkedHashSet<String>()

        fun addIfHttps(raw: String?) {
            val clean = raw?.trim().orEmpty()
            if (clean.startsWith("https://")) {
                candidates.add(clean)
            }
        }

        // 1. Explicit custom catalog URL if configured
        addIfHttps(customUrl)

        // 2. Cloudflare Worker relay first (edge-cached, supports private repos)
        val relayBase = githubRelayUrl?.trim()?.trimEnd('/').orEmpty()
        if (relayBase.startsWith("https://")) {
            candidates.add("$relayBase/catalog.json")
            candidates.add("$relayBase/catalog")
        }

        // 3. GitHub raw URL derived from BuildConfig.GITHUB_API_CONFIG_URL (.../api-keys.json -> .../catalog.json)
        val apiCfg = githubApiConfigUrl?.trim().orEmpty()
        if (apiCfg.startsWith("https://")) {
            val cleanBase = apiCfg.substringBefore("?").substringBefore("#")
            val derived = when {
                cleanBase.endsWith("/api-keys.json", ignoreCase = true) ->
                    cleanBase.substring(0, cleanBase.length - "/api-keys.json".length) + "/catalog.json"
                cleanBase.endsWith("/catalog.json", ignoreCase = true) ->
                    cleanBase
                else ->
                    cleanBase.substringBeforeLast("/", "") + "/catalog.json"
            }
            if (derived.startsWith("https://")) {
                candidates.add(derived)
            }
        }

        return candidates.toList()
    }

    internal fun isJunkDocumentTitle(title: String, description: String): Boolean {
        val t = title.trim().lowercase()
        val d = description.trim().lowercase()
        if (t.isBlank()) return true
        if (t.contains("sentinelle") || d.contains("sentinelle") || t.contains("grand inventeur")) return true
        if (t.contains("test document") || t.contains("bibliobf test") || t == "test" || t == "untitled") return true
        if (
            t.startsWith("doc admin") ||
            title.startsWith("Doc 17") ||
            title.startsWith("Doc 18") ||
            title.startsWith("Doc 19") ||
            (title.startsWith("Doc ") && title.substringAfter("Doc ").firstOrNull()?.isDigit() == true)
        ) {
            return true
        }
        return false
    }

    internal fun parseCatalogJson(rawJson: String, sourceUrl: String? = null): CatalogFetchResult {
        val trimmed = rawJson.trim()
        if (trimmed.isBlank()) {
            return CatalogFetchResult(succeeded = false)
        }
        return try {
            val docsArray: JSONArray
            val hiddenIds = mutableListOf<String>()
            var generatedAtMs = 0L
            var payloadMaxUpdatedAt = 0L

            if (trimmed.startsWith("[")) {
                docsArray = JSONArray(trimmed)
            } else {
                val root = JSONObject(trimmed)
                generatedAtMs = root.optLong("generatedAtMs", 0L)
                payloadMaxUpdatedAt = root.optLong("maxUpdatedAt", 0L)
                docsArray = root.optJSONArray("documents") ?: JSONArray()
                val hiddenArr = root.optJSONArray("hiddenDocIds")
                if (hiddenArr != null) {
                    for (i in 0 until hiddenArr.length()) {
                        val hid = hiddenArr.optString(i, "").trim()
                        if (hid.isNotBlank()) hiddenIds.add(hid)
                    }
                }
            }

            val activeDocs = mutableListOf<DocumentEntity>()
            var maxUpdated = payloadMaxUpdatedAt

            for (i in 0 until docsArray.length()) {
                val obj = docsArray.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                if (id.isBlank()) continue

                val updatedAt = obj.optLong("updatedAt", 0L)
                if (updatedAt > maxUpdated) maxUpdated = updatedAt

                if (obj.optBoolean("isHidden", false)) {
                    hiddenIds.add(id)
                    continue
                }

                val rawTitle = obj.optString("title", "").trim()
                val desc = obj.optString("description", "")
                if (isJunkDocumentTitle(rawTitle, desc)) continue

                val subject = obj.optString("subject", "Mathématiques").trim().ifBlank { "Mathématiques" }
                val grade = obj.optString("gradeLevel", "3e").trim().ifBlank { "3e" }
                val docType = obj.optString("docType", "Sujet").trim().ifBlank { "Sujet" }
                val category = obj.optString("category", "Général").trim().ifBlank { "Général" }
                val year = obj.optInt("year", 2025)
                val sessionTour = obj.optString("sessionTour", "1er Tour").trim().ifBlank { "1er Tour" }
                val author = obj.optString("authorName", "Éducation Nationale BF").trim().ifBlank { "Éducation Nationale BF" }
                val authorId = obj.optString("authorId", "cloud_admin").trim().ifBlank { "cloud_admin" }
                val downloads = obj.optInt("downloadCount", 0)
                val reads = obj.optInt("readCount", 0)
                val rating = obj.optDouble("rating", 0.0).toFloat()
                val pageCount = obj.optInt("pageCount", 4)
                val durationOrCoeff = obj.optString("durationOrCoeff", "Durée: 2h00 • Coeff: 3")
                    .trim().ifBlank { "Durée: 2h00 • Coeff: 3" }
                val fileSize = obj.optString("fileSizeFormatted", "1.5 Mo")
                    .trim().ifBlank { "1.5 Mo" }
                val isVerified = obj.optBoolean("isVerifiedByAdmin", true)
                val pubDate = obj.optLong("publicationDateMillis", if (updatedAt > 0L) updatedAt else System.currentTimeMillis())

                val rawKeywords = obj.optString("contentKeywords", "")
                val (cleanKeywords, embeddedCorr, embeddedImgs) = CorrectionJsonHelper.extractAllFromKeywords(rawKeywords)

                fun optField(key: String): String? {
                    if (obj.isNull(key)) return null
                    val v = obj.optString(key, "").trim()
                    return v.takeIf { it.isNotBlank() && it != "null" }
                }

                val pdfSampleJson = optField("pdfSamplePagesJson").orEmpty()
                val pdfUrl = optField("pdfUrl")
                val coverUrl = optField("coverUrl")
                val imageUrisJson = optField("imageUrisJson") ?: embeddedImgs
                val correctionsJson = optField("correctionsJson") ?: embeddedCorr

                val resolvedTitle = DocumentTitleResolver.resolveDisplayTitle(
                    rawTitle = rawTitle,
                    subject = subject,
                    gradeLevel = grade,
                    docType = docType,
                    description = desc,
                    contentKeywords = cleanKeywords,
                    pdfSamplePagesJson = pdfSampleJson,
                    pdfUrl = pdfUrl,
                    year = year
                )

                activeDocs.add(
                    DocumentEntity(
                        id = id,
                        title = resolvedTitle,
                        description = desc,
                        subject = subject,
                        gradeLevel = grade,
                        docType = docType,
                        category = category,
                        year = year,
                        sessionTour = sessionTour,
                        authorName = author,
                        authorId = authorId,
                        downloadCount = downloads,
                        readCount = reads,
                        rating = rating,
                        pageCount = pageCount,
                        durationOrCoeff = durationOrCoeff,
                        fileSizeFormatted = fileSize,
                        isVerifiedByAdmin = isVerified,
                        isHidden = false,
                        publicationDateMillis = pubDate,
                        contentKeywords = cleanKeywords,
                        pdfSamplePagesJson = pdfSampleJson,
                        pdfUrl = pdfUrl,
                        coverUrl = coverUrl,
                        imageUrisJson = imageUrisJson,
                        correctionsJson = correctionsJson
                    )
                )
            }

            CatalogFetchResult(
                activeDocs = activeDocs,
                hiddenDocIds = hiddenIds.distinct(),
                maxUpdatedAt = maxUpdated,
                generatedAtMs = generatedAtMs,
                sourceUrl = sourceUrl,
                notModified = false,
                succeeded = activeDocs.isNotEmpty() || hiddenIds.isNotEmpty()
            )
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to parse catalog.json from $sourceUrl: ${e.message}")
            CatalogFetchResult(succeeded = false)
        }
    }

    fun getLastGeneratedAtMs(context: Context): Long {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_GENERATED_AT_MS, 0L)
    }

    fun setCustomCatalogUrl(context: Context, url: String) {
        val clean = url.trim()
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CUSTOM_CATALOG_URL, clean)
            .remove(KEY_LAST_ETAG)
            .remove(KEY_LAST_ETAG_URL)
            .apply()
    }

    /**
     * Loads the pre-bundled `assets/catalog.json` snapshot (0 network calls, 0 Firestore reads).
     * Guarantees instant display of real documents on first launch even offline or if a
     * private GitHub repo is temporarily unreachable before the Worker relay is updated.
     */
    suspend fun loadBundledCatalog(context: Context): CatalogFetchResult =
        withContext(Dispatchers.IO) {
            return@withContext try {
                val raw = context.applicationContext.assets.open("catalog.json")
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                val parsed = parseCatalogJson(raw, sourceUrl = "assets://catalog.json")
                if (parsed.succeeded) {
                    Log.d(TAG, "Loaded bundled assets/catalog.json (${parsed.activeDocs.size} docs)")
                }
                parsed
            } catch (e: Throwable) {
                Log.d(TAG, "No bundled assets/catalog.json available: ${e.message}")
                CatalogFetchResult(succeeded = false)
            }
        }

    suspend fun fetchCatalog(context: Context, ignoreEtag: Boolean = false): CatalogFetchResult =
        withContext(Dispatchers.IO) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val customUrl = prefs.getString(KEY_CUSTOM_CATALOG_URL, null)
            val lastWorkingUrl = prefs.getString(KEY_LAST_WORKING_URL, null)
            val lastEtag = prefs.getString(KEY_LAST_ETAG, null)?.takeIf { it.isNotBlank() }
            val lastEtagUrl = prefs.getString(KEY_LAST_ETAG_URL, null)?.takeIf { it.isNotBlank() }

            val baseCandidates = buildCandidateUrls(
                customUrl = customUrl,
                githubApiConfigUrl = BuildConfig.GITHUB_API_CONFIG_URL,
                githubRelayUrl = BuildConfig.GITHUB_UPLOAD_RELAY_URL
            )
            if (baseCandidates.isEmpty()) {
                return@withContext CatalogFetchResult(succeeded = false)
            }

            // Try last known working URL first to minimize latency
            val orderedCandidates = buildList {
                if (!lastWorkingUrl.isNullOrBlank() && lastWorkingUrl in baseCandidates) {
                    add(lastWorkingUrl)
                }
                baseCandidates.forEach { if (it !in this) add(it) }
            }

            for (url in orderedCandidates) {
                val requestBuilder = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .header("User-Agent", "BiblioBF-Android/1.0")
                if (!ignoreEtag && lastEtag != null && url == lastEtagUrl) {
                    requestBuilder.header("If-None-Match", lastEtag)
                }
                val request = requestBuilder.build()

                val clients = listOf(catalogHttp11Client, catalogHttpClient)
                for (client in clients) {
                    try {
                        client.newCall(request).execute().use { resp ->
                            if (resp.code == 304) {
                                prefs.edit()
                                    .putLong(KEY_LAST_SUCCESS_AT_MS, System.currentTimeMillis())
                                    .putString(KEY_LAST_WORKING_URL, url)
                                    .apply()
                                Log.d(TAG, "GitHub catalog 304 Not Modified ($url)")
                                return@withContext CatalogFetchResult(
                                    sourceUrl = url,
                                    notModified = true,
                                    succeeded = true
                                )
                            }
                            if (resp.code in 200..299) {
                                val body = resp.body?.string().orEmpty()
                                val parsed = parseCatalogJson(body, sourceUrl = url)
                                if (parsed.succeeded) {
                                    val newEtag = resp.header("ETag")?.trim().orEmpty()
                                    val editor = prefs.edit()
                                        .putLong(KEY_LAST_SUCCESS_AT_MS, System.currentTimeMillis())
                                        .putString(KEY_LAST_WORKING_URL, url)
                                    if (parsed.generatedAtMs > 0L) {
                                        editor.putLong(KEY_LAST_GENERATED_AT_MS, parsed.generatedAtMs)
                                    }
                                    if (newEtag.isNotBlank()) {
                                        editor.putString(KEY_LAST_ETAG, newEtag)
                                            .putString(KEY_LAST_ETAG_URL, url)
                                    }
                                    editor.apply()
                                    Log.d(
                                        TAG,
                                        "Loaded static catalog (${parsed.activeDocs.size} docs) from $url with 0 Firestore reads"
                                    )
                                    return@withContext parsed
                                }
                            } else {
                                Log.d(TAG, "Catalog candidate $url returned HTTP ${resp.code}")
                                // Non-retryable 404/401/403 on this URL -> skip HTTP/2 retry on same URL
                                if (resp.code in listOf(401, 403, 404, 410)) {
                                    break
                                }
                            }
                        }
                    } catch (e: Throwable) {
                        Log.d(TAG, "Catalog fetch failed for $url: ${e.message}")
                    }
                }
            }

            CatalogFetchResult(succeeded = false)
        }
}

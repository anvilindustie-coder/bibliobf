package com.example.data.model

import android.content.Context
import android.util.Log
import com.example.R
import com.example.util.FIREBASE_FALLBACK_PROJECT_ID
import com.example.util.resolveFirebaseWebApiKey
import com.example.util.NetworkHelper
import com.example.util.ensureFirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Synchronise automatiquement entre l'Administrateur et tous les appareils des élèves
 * les nouveaux établissements scolaires et nouvelles villes ajoutés dans `bibliobf_meta/schools_config`.
 */
object RemoteSchoolsManager {

    private const val TAG = "RemoteSchoolsMgr"
    private const val PREFS_NAME = "bibliobf_remote_schools"
    private const val KEY_CUSTOM_SCHOOLS_JSON = "custom_schools_json"
    private const val KEY_LAST_SYNC_MS = "last_schools_sync_ms"

    private const val COLLECTION_META = "bibliobf_meta"
    private const val DOC_SCHOOLS_CONFIG = "schools_config"
    private const val DEFAULT_FIRESTORE_DB_ID = "ai-studio-android-bibliobf-a83d9e6e-2b19-4d42-b4e8-4f90d8f25d53"
    private const val REFRESH_COOLDOWN_MS = 2 * 60 * 1000L // 2 minutes max between automatic REST checks

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private val cacheLock = Any()

    @Volatile
    private var memoryCustomSchools: Map<String, List<String>>? = null

    @Volatile
    private var realtimeListener: ListenerRegistration? = null

    @Volatile
    private var d1AuthoritativeActive: Boolean = false

    private val _customSchoolsFlow = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val customSchoolsFlow: StateFlow<Map<String, List<String>>> = _customSchoolsFlow.asStateFlow()

    private val httpClient: OkHttpClient by lazy {
        NetworkHelper.vpnResilientHttp11Client.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    internal fun parseCustomSchoolsJson(rawJson: String?): Map<String, List<String>> {
        val raw = rawJson?.trim().orEmpty()
        if (raw.isBlank() || !raw.startsWith("{")) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = linkedMapOf<String, List<String>>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val cityKey = keys.next().trim()
                if (cityKey.isBlank()) continue
                val arr = obj.optJSONArray(cityKey) ?: continue
                val schools = linkedSetOf<String>()
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i, "").trim()
                    if (s.isNotBlank()) schools.add(s)
                }
                if (schools.isNotEmpty()) {
                    result[cityKey] = schools.toList()
                }
            }
            result.toMap()
        }.getOrDefault(emptyMap())
    }

    internal fun serializeCustomSchoolsJson(map: Map<String, List<String>>): String {
        val obj = JSONObject()
        map.forEach { (city, schools) ->
            val cleanCity = city.trim()
            if (cleanCity.isNotBlank() && schools.isNotEmpty()) {
                val arr = JSONArray()
                schools.map { it.trim() }.filter { it.isNotBlank() }.distinct().forEach { arr.put(it) }
                if (arr.length() > 0) {
                    obj.put(cleanCity, arr)
                }
            }
        }
        return obj.toString()
    }

    fun getCustomSchoolsSnapshot(context: Context? = null): Map<String, List<String>> {
        memoryCustomSchools?.let { return it }
        if (context == null) return emptyMap()
        synchronized(cacheLock) {
            memoryCustomSchools?.let { return it }
            val appCtx = context.applicationContext ?: context
            val raw = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_CUSTOM_SCHOOLS_JSON, "")
                .orEmpty()
            val parsed = parseCustomSchoolsJson(raw)
            memoryCustomSchools = parsed
            _customSchoolsFlow.value = parsed
            return parsed
        }
    }

    private fun persistCustomSchoolsLocally(context: Context, map: Map<String, List<String>>) {
        val appCtx = context.applicationContext ?: context
        val json = serializeCustomSchoolsJson(map)
        synchronized(cacheLock) {
            memoryCustomSchools = map
            _customSchoolsFlow.value = map
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_CUSTOM_SCHOOLS_JSON, json)
                .putLong(KEY_LAST_SYNC_MS, System.currentTimeMillis())
                .apply()
        }
    }

    fun formatEstablishmentDisplay(name: String, sigle: String = ""): String {
        val cleanName = name.trim().replace(Regex("\\s+"), " ")
        val cleanSigle = sigle.trim().uppercase().replace(Regex("\\s+"), "")
        if (cleanName.isBlank()) return ""
        return if (cleanSigle.isNotBlank() && !cleanName.contains("($cleanSigle)", ignoreCase = true)) {
            "$cleanName ($cleanSigle)"
        } else {
            cleanName
        }
    }

    /**
     * Starts real-time Firestore listener + immediate non-blocking refresh on launch.
     */
    fun prefetchAndListen(context: Context?) {
        if (context == null) return
        val appCtx = context.applicationContext ?: context
        getCustomSchoolsSnapshot(appCtx)
        startRealtimeListener(appCtx)
        backgroundScope.launch {
            runCatching { refreshFromCloudInternal(appCtx, force = true) }
        }
    }

    fun startRealtimeListener(context: Context) {
        if (d1AuthoritativeActive) return
        if (realtimeListener != null) return
        val appCtx = context.applicationContext ?: context
        runCatching {
            ensureFirebaseApp(appCtx)
            val dbId = try {
                appCtx.getString(R.string.firestore_database_id).trim()
            } catch (_: Throwable) {
                ""
            }.ifBlank { DEFAULT_FIRESTORE_DB_ID }
            val db = FirebaseFirestore.getInstance(dbId)
            realtimeListener = db.collection(COLLECTION_META).document(DOC_SCHOOLS_CONFIG)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        runCatching { realtimeListener?.remove() }
                        realtimeListener = null
                        return@addSnapshotListener
                    }
                    if (snapshot == null || !snapshot.exists()) return@addSnapshotListener
                    val jsonStr = snapshot.getString("customSchoolsJson").orEmpty()
                    val parsed = parseCustomSchoolsJson(jsonStr)
                    persistCustomSchoolsLocally(appCtx, parsed)
                }
        }.onFailure { e ->
            Log.d(TAG, "Realtime schools listener deferred: ${e.message}")
        }
    }

    suspend fun refreshIfNeeded(context: Context?, force: Boolean = false): Map<String, List<String>> = withContext(Dispatchers.IO) {
        if (context == null) return@withContext emptyMap()
        val appCtx = context.applicationContext ?: context
        refreshFromCloudInternal(appCtx, force = force)
    }

    private suspend fun refreshFromCloudInternal(context: Context, force: Boolean): Map<String, List<String>> {
        return syncMutex.withLock {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val lastAt = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
            if (!force && (now - lastAt) < REFRESH_COOLDOWN_MS && memoryCustomSchools != null) {
                return@withLock memoryCustomSchools.orEmpty()
            }
            if (!NetworkHelper.isOnline(context)) {
                return@withLock getCustomSchoolsSnapshot(context)
            }

            // 1. Primary: Cloudflare D1 (/meta/schools_config) — zero Firestore quota
            val d1Meta = runCatching {
                com.example.data.remote.CloudflareD1AuthClient.fetchAppMeta(
                    metaKey = DOC_SCHOOLS_CONFIG,
                    forceIgnoreEtag = force
                )
            }.getOrNull()
            if (d1Meta != null) {
                d1AuthoritativeActive = true
                runCatching { realtimeListener?.remove() }
                realtimeListener = null
                if (d1Meta.notModified) {
                    prefs.edit().putLong(KEY_LAST_SYNC_MS, now).apply()
                    return@withLock getCustomSchoolsSnapshot(context)
                }
                val parsed = parseCustomSchoolsJson(d1Meta.data.optString("customSchoolsJson", ""))
                persistCustomSchoolsLocally(context, parsed)
                return@withLock parsed
            }

            // 2. Fallback: Firestore REST (while D1 Worker isn't deployed yet)
            val restParsed = fetchViaFirestoreRest(context)
            if (restParsed != null) {
                persistCustomSchoolsLocally(context, restParsed)
                return@withLock restParsed
            }

            // 3. Fallback: Firestore SDK
            val sdkParsed = runCatching {
                ensureFirebaseApp(context)
                val dbId = try {
                    context.getString(R.string.firestore_database_id).trim()
                } catch (_: Throwable) {
                    ""
                }.ifBlank { DEFAULT_FIRESTORE_DB_ID }
                val snap = withTimeoutOrNull(5_000L) {
                    FirebaseFirestore.getInstance(dbId)
                        .collection(COLLECTION_META).document(DOC_SCHOOLS_CONFIG)
                        .get().await()
                }
                if (snap != null && snap.exists()) {
                    parseCustomSchoolsJson(snap.getString("customSchoolsJson"))
                } else null
            }.getOrNull()

            if (sdkParsed != null) {
                persistCustomSchoolsLocally(context, sdkParsed)
                return@withLock sdkParsed
            }

            getCustomSchoolsSnapshot(context)
        }
    }

    suspend fun addEstablishmentAndSync(
        context: Context,
        city: String,
        establishmentName: String,
        sigle: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanCity = SchoolDirectory.canonicalizeCityName(city)
        val displaySchool = formatEstablishmentDisplay(establishmentName, sigle)
        if (cleanCity.isBlank() || cleanCity.equals("Autre ville", ignoreCase = true)) {
            return@withContext Result.failure(Exception("Veuillez choisir ou saisir une ville valide."))
        }
        if (displaySchool.isBlank()) {
            return@withContext Result.failure(Exception("Veuillez saisir le nom de l'établissement."))
        }

        val appCtx = context.applicationContext ?: context
        // Pull latest cloud state first so we don't overwrite another admin addition
        val currentMap = refreshFromCloudInternal(appCtx, force = true).toMutableMap()
        val existingBuiltIn = SchoolDirectory.getBuiltInSchoolsForCity(cleanCity)
        val existingCustom = currentMap[cleanCity].orEmpty()
        val combined = existingBuiltIn + existingCustom

        val alreadyExists = combined.any {
            SchoolDirectory.normalizeForComparison(it) == SchoolDirectory.normalizeForComparison(displaySchool)
        }
        if (alreadyExists) {
            return@withContext Result.failure(Exception("Cet établissement existe déjà dans $cleanCity."))
        }

        currentMap[cleanCity] = (existingCustom + displaySchool).distinct()
        val synced = pushCustomSchoolsMap(appCtx, currentMap)
        if (synced) {
            Result.success(displaySchool)
        } else {
            Result.failure(Exception("Ajouté localement, mais échec de synchronisation Cloud (vérifiez la connexion ou les règles Firestore)."))
        }
    }

    suspend fun removeCustomEstablishmentAndSync(
        context: Context,
        city: String,
        establishmentDisplay: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanCity = SchoolDirectory.canonicalizeCityName(city)
        val appCtx = context.applicationContext ?: context
        val currentMap = refreshFromCloudInternal(appCtx, force = true).toMutableMap()
        val list = currentMap[cleanCity].orEmpty().filterNot {
            it.equals(establishmentDisplay, ignoreCase = true)
        }
        if (list.isEmpty()) {
            currentMap.remove(cleanCity)
        } else {
            currentMap[cleanCity] = list
        }
        val synced = pushCustomSchoolsMap(appCtx, currentMap)
        if (synced) Result.success(Unit)
        else Result.failure(Exception("Suppression enregistrée localement, en attente de synchronisation Cloud."))
    }

    private suspend fun pushCustomSchoolsMap(
        appCtx: Context,
        updatedMap: Map<String, List<String>>
    ): Boolean {
        persistCustomSchoolsLocally(appCtx, updatedMap)
        val jsonStr = serializeCustomSchoolsJson(updatedMap)
        val now = System.currentTimeMillis()
        val payload = mapOf(
            "customSchoolsJson" to jsonStr,
            "updatedAt" to now
        )

        // 1. Primary: Cloudflare D1 (/meta/schools_config)
        val d1Payload = JSONObject()
            .put("customSchoolsJson", jsonStr)
            .put("updatedAt", now)
        val d1Ok = runCatching {
            com.example.data.remote.CloudflareD1AuthClient.publishAppMeta(DOC_SCHOOLS_CONFIG, d1Payload).isSuccess
        }.getOrDefault(false)
        if (d1Ok) {
            d1AuthoritativeActive = true
            runCatching { realtimeListener?.remove() }
            realtimeListener = null
            // Best-effort mirror to Firestore (ignore quota/network errors)
            runCatching {
                ensureFirebaseApp(appCtx)
                val dbId = try {
                    appCtx.getString(R.string.firestore_database_id).trim()
                } catch (_: Throwable) { "" }.ifBlank { DEFAULT_FIRESTORE_DB_ID }
                withTimeoutOrNull(4_000L) {
                    FirebaseFirestore.getInstance(dbId)
                        .collection(COLLECTION_META).document(DOC_SCHOOLS_CONFIG)
                        .set(payload, SetOptions.merge())
                        .await()
                }
            }
            return true
        }

        // 2. Fallback: Firestore SDK
        try {
            ensureFirebaseApp(appCtx)
            val dbId = try {
                appCtx.getString(R.string.firestore_database_id).trim()
            } catch (_: Throwable) {
                ""
            }.ifBlank { DEFAULT_FIRESTORE_DB_ID }
            val ok = withTimeoutOrNull(5_000L) {
                FirebaseFirestore.getInstance(dbId)
                    .collection(COLLECTION_META).document(DOC_SCHOOLS_CONFIG)
                    .set(payload, SetOptions.merge())
                    .await()
                true
            } == true
            if (ok) return true
        } catch (e: Throwable) {
            Log.w(TAG, "Firestore SDK schools_config write failed: ${e.message}")
        }

        // 2. REST Fallback
        val (projectId, apiKey, dbId) = resolveFirestoreRestConfig(appCtx) ?: return false
        val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_META/$DOC_SCHOOLS_CONFIG?key=$apiKey"
        val fields = JSONObject()
            .put("customSchoolsJson", JSONObject().put("stringValue", jsonStr))
            .put("updatedAt", JSONObject().put("integerValue", now.toString()))
        val body = JSONObject().put("fields", fields).toString()

        try {
            val req = Request.Builder()
                .url(endpoint)
                .patch(body.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) return true
            }
        } catch (_: Throwable) {}

        try {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("X-HTTP-Method-Override", "PATCH")
                connectTimeout = 8_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) return true
        } catch (_: Throwable) {}

        return false
    }

    private fun resolveFirestoreRestConfig(context: Context): Triple<String, String, String>? {
        return try {
            val app = ensureFirebaseApp(context)
            val projectId = app?.options?.projectId?.trim()?.takeIf { it.isNotBlank() }
                ?: FIREBASE_FALLBACK_PROJECT_ID
            val apiKey = resolveFirebaseWebApiKey(context)
            if (apiKey.isBlank()) return null
            val dbId = try {
                context.applicationContext.getString(R.string.firestore_database_id).trim()
            } catch (_: Throwable) {
                ""
            }.ifBlank { DEFAULT_FIRESTORE_DB_ID }
            Triple(projectId, apiKey, dbId)
        } catch (_: Throwable) {
            null
        }
    }

    private fun fetchViaFirestoreRest(context: Context): Map<String, List<String>>? {
        val (projectId, apiKey, dbId) = resolveFirestoreRestConfig(context) ?: return null
        val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_META/$DOC_SCHOOLS_CONFIG?key=$apiKey"
        return try {
            val req = Request.Builder()
                .url(endpoint)
                .get()
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string().orEmpty()
                val fields = JSONObject(raw).optJSONObject("fields") ?: return null
                val jsonStr = fields.optJSONObject("customSchoolsJson")?.optString("stringValue", "").orEmpty()
                parseCustomSchoolsJson(jsonStr)
            }
        } catch (_: Throwable) {
            null
        }
    }

    internal fun clearCacheForTests() {
        memoryCustomSchools = null
        _customSchoolsFlow.value = emptyMap()
    }
}

package com.example.util

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.example.data.firebase.FirebaseService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

data class AppErrorReport(
    val id: String,
    val category: String, // CRASH, AI, DOCUMENT, THUMBNAIL, NETWORK
    val title: String,
    val details: String = "",
    val docId: String = "",
    val docTitle: String = "",
    val screen: String = "",
    val appVersion: String = "",
    val deviceBrand: String = "",
    val deviceModel: String = "",
    val androidVersion: String = "",
    val userId: String = "",
    val userName: String = "",
    val userGrade: String = "",
    val status: String = "OPEN", // OPEN, RESOLVED
    val occurrences: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Silent app-wide crash and anomaly analyzer for BiblioBF.
 * Captures uncaught crashes, AI failures, unreadable PDFs/images, and broken thumbnails,
 * redacts any credentials/keys, deduplicates rapid repeats, and posts reports silently
 * to Firestore (`bibliobf_app_errors`) for the Admin dashboard.
 */
object AppErrorReporter {

    private const val TAG = "AppErrorReporter"
    private const val PREFS_PENDING_CRASH = "bibliobf_app_errors_pending"
    private const val KEY_PENDING_JSON = "pending_crash_json"
    private const val DEDUP_WINDOW_MS = 10L * 60L * 1000L // 10 minutes

    val ALLOWED_CATEGORIES = setOf("CRASH", "AI", "DOCUMENT", "THUMBNAIL", "NETWORK")

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var handlerInstalled = false

    private val reportScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recentFingerprints = ConcurrentHashMap<String, Long>()

    private val GEMINI_KEY_REGEX = Regex("""AIza[0-9A-Za-z_\-]{10,}""")
    private val VERTEX_KEY_REGEX = Regex("""AQ\.[0-9A-Za-z_.\-]{8,}""")
    private val BEARER_REGEX = Regex("""(?i)Bearer\s+[A-Za-z0-9._\-]{8,}""")

    fun sanitizeSensitiveText(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace(GEMINI_KEY_REGEX, "[KEY_REDACTED]")
            .replace(VERTEX_KEY_REGEX, "[VERTEX_KEY_REDACTED]")
            .replace(BEARER_REGEX, "Bearer [REDACTED]")
            .trim()
    }

    fun buildFingerprintId(category: String, title: String, docId: String): String {
        val normCat = category.trim().uppercase().let { if (it in ALLOWED_CATEGORIES) it else "NETWORK" }
        val keyMaterial = "$normCat|${docId.trim()}|${title.trim().take(120).lowercase()}"
        val hex = try {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.digest(keyMaterial.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
                .take(24)
        } catch (_: Throwable) {
            keyMaterial.hashCode().toUInt().toString(16)
        }
        return "err_${normCat.lowercase()}_$hex"
    }

    fun installUncaughtHandler(context: Context) {
        val appCtx = context.applicationContext ?: context
        appContext = appCtx
        if (handlerInstalled) return
        synchronized(this) {
            if (handlerInstalled) return
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    savePendingCrashSync(appCtx, thread.name, throwable)
                } catch (_: Throwable) {
                } finally {
                    previousHandler?.uncaughtException(thread, throwable)
                }
            }
            handlerInstalled = true
        }
    }

    private fun resolveDeviceBrand(): String {
        val raw = Build.MANUFACTURER.orEmpty().trim().ifBlank { Build.BRAND.orEmpty().trim() }
        if (raw.isBlank()) return ""
        return raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }.take(60)
    }

    private fun resolveDeviceModel(): String {
        val brand = resolveDeviceBrand()
        val model = Build.MODEL.orEmpty().trim()
        val combined = when {
            brand.isBlank() -> model
            model.isBlank() -> brand
            model.startsWith(brand, ignoreCase = true) -> model
            else -> "$brand $model"
        }
        return combined.trim().take(110)
    }

    private fun readCurrentUserIdSync(context: Context): String {
        return runCatching {
            val prefs = context.getSharedPreferences("bibliobf_auth_prefs", Context.MODE_PRIVATE)
            val legacy = context.getSharedPreferences("bibliobf_auth", Context.MODE_PRIVATE)
            (prefs.getString("current_user_id", null) ?: legacy.getString("current_user_id", null)).orEmpty().trim()
        }.getOrDefault("")
    }

    private suspend fun resolveUserInfo(
        context: Context,
        hintUserId: String = "",
        hintUserName: String = "",
        hintGrade: String = ""
    ): Triple<String, String, String> {
        val uid = hintUserId.trim().ifBlank { readCurrentUserIdSync(context) }.take(120)
        var name = hintUserName.trim()
        var grade = hintGrade.trim()
        if (uid.isNotBlank() && (name.isBlank() || grade.isBlank())) {
            runCatching {
                val user = com.example.data.local.BibliobfDatabase.getInstance(context).userDao().getUserDirect(uid)
                if (user != null) {
                    if (name.isBlank()) name = user.fullName.trim()
                    if (grade.isBlank()) grade = user.gradeLevel.trim()
                }
            }
        }
        return Triple(uid, sanitizeSensitiveText(name).take(120), sanitizeSensitiveText(grade).take(75))
    }

    private fun savePendingCrashSync(context: Context, threadName: String, throwable: Throwable) {
        val stack = Log.getStackTraceString(throwable)
        val rawTitle = "${throwable.javaClass.simpleName}: ${throwable.message.orEmpty().lineSequence().firstOrNull().orEmpty()}"
        val safeTitle = sanitizeSensitiveText(rawTitle).ifBlank { "Crash non géré ($threadName)" }.take(240)
        val safeDetails = sanitizeSensitiveText("Thread: $threadName\n$stack").take(7500)
        val now = System.currentTimeMillis()
        val id = buildFingerprintId("CRASH", safeTitle, "")
        val payload = JSONObject().apply {
            put("id", id)
            put("category", "CRASH")
            put("title", safeTitle)
            put("details", safeDetails)
            put("screen", threadName.take(100))
            put("appVersion", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})".take(55))
            put("deviceBrand", resolveDeviceBrand())
            put("deviceModel", resolveDeviceModel())
            put("androidVersion", "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})".take(38))
            put("userId", readCurrentUserIdSync(context).take(120))
            put("createdAt", now)
        }.toString()
        context.getSharedPreferences(PREFS_PENDING_CRASH, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PENDING_JSON, payload)
            .commit()
    }

    fun flushPendingCrash(context: Context) {
        val appCtx = context.applicationContext ?: context
        appContext = appCtx
        reportScope.launch {
            try {
                val prefs = appCtx.getSharedPreferences(PREFS_PENDING_CRASH, Context.MODE_PRIVATE)
                val raw = prefs.getString(KEY_PENDING_JSON, null)?.trim().orEmpty()
                if (raw.isBlank()) return@launch
                if (!NetworkHelper.isOnline(appCtx)) return@launch

                val obj = JSONObject(raw)
                val (uid, uName, uGrade) = resolveUserInfo(
                    appCtx,
                    hintUserId = obj.optString("userId", "")
                )
                val report = AppErrorReport(
                    id = obj.optString("id", "").ifBlank { buildFingerprintId("CRASH", obj.optString("title"), "") },
                    category = "CRASH",
                    title = obj.optString("title", "Crash application").take(240),
                    details = obj.optString("details", "").take(7500),
                    docId = "",
                    docTitle = "",
                    screen = obj.optString("screen", "").take(110),
                    appVersion = obj.optString("appVersion", "").take(55),
                    deviceBrand = obj.optString("deviceBrand", "").ifBlank { resolveDeviceBrand() }.take(60),
                    deviceModel = obj.optString("deviceModel", "").ifBlank { resolveDeviceModel() }.take(110),
                    androidVersion = obj.optString("androidVersion", "").take(38),
                    userId = uid,
                    userName = uName,
                    userGrade = uGrade,
                    status = "OPEN",
                    occurrences = 1,
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = System.currentTimeMillis()
                )
                val uploaded = FirebaseService(appCtx).reportAppError(report)
                if (uploaded) {
                    prefs.edit().remove(KEY_PENDING_JSON).apply()
                }
            } catch (t: Throwable) {
                Log.d(TAG, "flushPendingCrash skipped: ${t.message}")
            }
        }
    }

    internal fun shouldEmit(dedupKey: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val last = recentFingerprints[dedupKey]
        if (last != null && (nowMs - last) < DEDUP_WINDOW_MS) {
            return false
        }
        recentFingerprints[dedupKey] = nowMs
        if (recentFingerprints.size > 200) {
            val cutoff = nowMs - DEDUP_WINDOW_MS
            recentFingerprints.entries.removeIf { it.value < cutoff }
        }
        return true
    }

    internal fun isCancellationOrNoise(throwable: Throwable?, title: String, details: String): Boolean {
        if (throwable != null) {
            var cur: Throwable? = throwable
            var depth = 0
            while (cur != null && depth < 6) {
                if (cur is kotlinx.coroutines.CancellationException &&
                    cur !is kotlinx.coroutines.TimeoutCancellationException
                ) {
                    return true
                }
                cur = cur.cause
                depth++
            }
        }
        val combined = "$title\n$details\n${throwable?.message.orEmpty()}".lowercase()
        return combined.contains("left the composition") ||
            combined.contains("job was cancelled") ||
            combined.contains("standalonecoroutine was cancelled") ||
            combined.contains("coroutine scope left") ||
            combined.contains("cancellationexception") && !combined.contains("timeoutcancellationexception")
    }

    fun reportNonFatal(
        context: Context? = null,
        category: String,
        title: String,
        details: String = "",
        docId: String = "",
        docTitle: String = "",
        screen: String = "",
        userGrade: String = "",
        throwable: Throwable? = null,
        userId: String = "",
        userName: String = ""
    ) {
        if (isCancellationOrNoise(throwable, title, details)) return
        val effectiveCtx = (context ?: appContext)?.let { it.applicationContext ?: it } ?: return
        val normCategory = category.trim().uppercase().let { if (it in ALLOWED_CATEGORIES) it else "NETWORK" }
        val safeTitle = sanitizeSensitiveText(title).ifBlank { "Anomalie $normCategory" }.take(240)
        val cleanDocId = docId.trim().take(150)
        val dedupKey = "$normCategory|$cleanDocId|${safeTitle.lowercase()}"
        if (!shouldEmit(dedupKey)) return

        val combinedDetails = buildString {
            if (details.isNotBlank()) appendLine(details.trim())
            if (throwable != null) {
                append(throwable.javaClass.simpleName)
                if (!throwable.message.isNullOrBlank()) {
                    append(": ").append(throwable.message)
                }
                val topFrame = throwable.stackTrace.firstOrNull()?.toString()
                if (!topFrame.isNullOrBlank()) {
                    append("\n@ ").append(topFrame)
                }
            }
        }
        val safeDetails = sanitizeSensitiveText(combinedDetails).take(7500)
        val safeDocTitle = sanitizeSensitiveText(docTitle).take(280)
        val safeScreen = sanitizeSensitiveText(screen).take(110)
        val now = System.currentTimeMillis()
        val brand = resolveDeviceBrand()
        val model = resolveDeviceModel()
        val androidVer = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})".take(38)
        val appVer = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})".take(55)

        reportScope.launch {
            runCatching {
                if (!NetworkHelper.isOnline(effectiveCtx)) return@runCatching
                val (uid, uName, uGrade) = resolveUserInfo(
                    context = effectiveCtx,
                    hintUserId = userId,
                    hintUserName = userName,
                    hintGrade = userGrade
                )
                val report = AppErrorReport(
                    id = buildFingerprintId(normCategory, safeTitle, cleanDocId),
                    category = normCategory,
                    title = safeTitle,
                    details = safeDetails,
                    docId = cleanDocId,
                    docTitle = safeDocTitle,
                    screen = safeScreen,
                    appVersion = appVer,
                    deviceBrand = brand,
                    deviceModel = model,
                    androidVersion = androidVer,
                    userId = uid,
                    userName = uName,
                    userGrade = uGrade,
                    status = "OPEN",
                    occurrences = 1,
                    createdAt = now,
                    updatedAt = now
                )
                FirebaseService(effectiveCtx).reportAppError(report)
            }
        }
    }

    internal fun clearDedupForTests() {
        recentFingerprints.clear()
    }
}

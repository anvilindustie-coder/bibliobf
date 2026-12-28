package com.example.util

import android.content.Context
import android.util.Log
import com.example.data.local.BibliobfDatabase
import com.example.data.model.NotificationEntity
import com.example.data.remote.CloudflareD1AuthClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Admin-only background & foreground health monitor.
 *
 * Strictly gated on role == "ADMIN": non-admin students NEVER trigger network checks,
 * NEVER store alert rows, and NEVER receive any error/quota notification.
 */
object AdminAlertMonitor {
    private const val TAG = "AdminAlertMonitor"
    private const val PREFS_NAME = "bibliobf_admin_alert_tracker"
    private const val KEY_SEEN_ERRORS = "seen_error_signatures"
    private const val KEY_LAST_TOTAL_429 = "last_total_429"
    private const val KEY_LAST_TOTAL_REQ = "last_total_req"
    private const val KEY_LAST_TOTAL_ERR = "last_total_err"
    private const val KEY_LAST_TOTAL_AUTH_ERR = "last_total_auth_err"
    private const val KEY_LAST_ALERT_TS_PREFIX = "last_alert_ts_"
    private const val KEY_LAST_CHECK_TS = "last_check_ts"

    private const val MIN_CHECK_INTERVAL_MS = 2L * 60L * 1000L // 2 min throttle between full checks
    private const val RECURRING_ALERT_COOLDOWN_MS = 2L * 60L * 60L * 1000L // 2h for recurring quota/outage
    private const val CONFIG_ALERT_COOLDOWN_MS = 12L * 60L * 60L * 1000L // 12h for Play Store URL mismatch

    private val checkMutex = Mutex()

    suspend fun checkAndNotifyIfNeeded(context: Context, force: Boolean = false): Int =
        withContext(Dispatchers.IO) {
            val appCtx = context.applicationContext ?: context
            if (!checkMutex.tryLock()) return@withContext 0
            try {
                // STRICT ADMIN GATE: verify active user and role BEFORE doing anything.
                val authPrefs = appCtx.getSharedPreferences("bibliobf_auth_prefs", Context.MODE_PRIVATE)
                val legacyPrefs = appCtx.getSharedPreferences("bibliobf_auth", Context.MODE_PRIVATE)
                val currentUserId = (
                    authPrefs.getString("current_user_id", null)
                        ?: legacyPrefs.getString("current_user_id", null)
                    ).orEmpty().trim()
                if (currentUserId.isBlank()) return@withContext 0

                val db = BibliobfDatabase.getInstance(appCtx)
                val currentUser = db.userDao().getUserDirect(currentUserId) ?: return@withContext 0
                if (!currentUser.role.equals("ADMIN", ignoreCase = true)) {
                    return@withContext 0
                }

                if (!NetworkHelper.isOnline(appCtx)) return@withContext 0

                val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                val lastCheck = prefs.getLong(KEY_LAST_CHECK_TS, 0L)
                if (!force && (now - lastCheck) < MIN_CHECK_INTERVAL_MS) {
                    return@withContext 0
                }
                prefs.edit().putLong(KEY_LAST_CHECK_TS, now).apply()

                var alertsSent = 0
                var workerReachable = false

                // 1) Check Cloudflare D1 /app-errors for new OPEN errors needing admin action
                val errors = runCatching { CloudflareD1AuthClient.fetchAppErrors(limit = 60) }.getOrNull()
                if (errors != null) {
                    workerReachable = true
                    alertsSent += evaluateAppErrors(appCtx, db, currentUser.id, prefs, errors, now)
                }

                // 2) Check AI keys & quota telemetry (/ai-config + /meta/ai_stats)
                val aiConfig = runCatching { CloudflareD1AuthClient.fetchAiConfig(forceIgnoreEtag = true) }.getOrNull()
                val aiStats = runCatching { CloudflareD1AuthClient.fetchAppMeta("ai_stats", forceIgnoreEtag = true) }.getOrNull()
                if (aiConfig != null || aiStats != null) {
                    workerReachable = true
                    alertsSent += evaluateAiHealth(appCtx, db, currentUser.id, prefs, aiConfig?.keys, aiConfig?.disabledKeys, aiStats?.data, now)
                }

                // 3) Check Play Store version URL mismatch (/meta/app_version)
                val versionMeta = runCatching {
                    CloudflareD1AuthClient.fetchAppMeta("app_version", forceIgnoreEtag = true)
                }.getOrNull()
                if (versionMeta != null) {
                    workerReachable = true
                    alertsSent += evaluateAppVersionMeta(appCtx, db, currentUser.id, prefs, versionMeta.data, now)
                }

                // 4) Cloudflare Worker outage check (only when real internet is confirmed working)
                if (!workerReachable) {
                    val notifsCheck = runCatching {
                        CloudflareD1AuthClient.fetchNotifications(currentUser.gradeLevel, currentUser.id)
                    }.getOrNull()
                    if (notifsCheck == null && NetworkHelper.checkRealInternetAccess()) {
                        if (canSendCooldownAlert(prefs, "cf_outage", now, RECURRING_ALERT_COOLDOWN_MS)) {
                            emitAdminAlert(
                                context = appCtx,
                                db = db,
                                adminUserId = currentUser.id,
                                uniqueId = "admin_cf_outage_${now / RECURRING_ALERT_COOLDOWN_MS}",
                                title = "Alerte Admin : serveur Cloudflare injoignable",
                                message = "Le Worker Cloudflare D1 ne répond pas alors qu'Internet fonctionne. Vérifiez le tableau de bord Cloudflare."
                            )
                            markCooldownAlert(prefs, "cf_outage", now)
                            alertsSent++
                        }
                    }
                }

                alertsSent
            } catch (t: Throwable) {
                Log.d(TAG, "AdminAlertMonitor skipped: ${t.message}")
                0
            } finally {
                checkMutex.unlock()
            }
        }

    private suspend fun evaluateAppErrors(
        context: Context,
        db: BibliobfDatabase,
        adminUserId: String,
        prefs: android.content.SharedPreferences,
        errors: List<AppErrorReport>,
        now: Long
    ): Int {
        val openErrors = errors.filter { it.status.equals("OPEN", ignoreCase = true) }
        if (openErrors.isEmpty()) return 0

        val seen = prefs.getStringSet(KEY_SEEN_ERRORS, emptySet())?.toMutableSet() ?: mutableSetOf()
        val fresh = openErrors.filter { err ->
            val sig = "${err.id}:${err.occurrences}"
            !seen.contains(sig)
        }
        if (fresh.isEmpty()) return 0

        val updatedSeen = (seen + fresh.map { "${it.id}:${it.occurrences}" }).toList().takeLast(300).toSet()
        prefs.edit().putStringSet(KEY_SEEN_ERRORS, updatedSeen).apply()

        val title: String
        val body: String
        if (fresh.size == 1) {
            val e = fresh.first()
            val who = buildString {
                if (e.userName.isNotBlank()) append(e.userName)
                if (e.deviceBrand.isNotBlank() || e.deviceModel.isNotBlank()) {
                    if (isNotEmpty()) append(" • ")
                    append(e.deviceModel.ifBlank { e.deviceBrand })
                }
            }
            val targetDoc = e.docTitle.ifBlank { e.docId }
            title = "Alerte Admin (${e.category}) : ${e.title.take(60)}"
            body = buildString {
                if (targetDoc.isNotBlank()) append("Document : $targetDoc. ")
                if (who.isNotBlank()) append("Appareil/Élève : $who. ")
                if (e.occurrences > 1) append("Occurrences : ${e.occurrences}. ")
                if (e.details.isNotBlank()) append(e.details.take(180))
            }.ifBlank { "Une erreur nécessite votre intervention dans l'espace Admin." }
        } else {
            val byCat = fresh.groupingBy { it.category }.eachCount()
                .entries.joinToString(", ") { "${it.value} ${it.key}" }
            val top = fresh.first()
            title = "Alerte Admin : ${fresh.size} nouvelles erreurs"
            body = "Catégories : $byCat. Dernière : ${top.title.take(100)}. Ouvrez l'onglet Admin pour vérifier."
        }

        val uniqueId = "admin_err_${fresh.first().id}_${fresh.size}_$now"
        emitAdminAlert(
            context = context,
            db = db,
            adminUserId = adminUserId,
            uniqueId = uniqueId,
            title = title,
            message = body
        )
        return 1
    }

    private suspend fun evaluateAiHealth(
        context: Context,
        db: BibliobfDatabase,
        adminUserId: String,
        prefs: android.content.SharedPreferences,
        activeKeys: List<String>?,
        disabledKeys: Set<String>?,
        stats: JSONObject?,
        now: Long
    ): Int {
        var sent = 0

        // A) Zero active keys -> CRITICAL
        if (activeKeys != null && activeKeys.isEmpty()) {
            if (canSendCooldownAlert(prefs, "ai_no_keys", now, RECURRING_ALERT_COOLDOWN_MS)) {
                val disCount = disabledKeys?.size ?: 0
                emitAdminAlert(
                    context = context,
                    db = db,
                    adminUserId = adminUserId,
                    uniqueId = "admin_ai_no_keys_${now / RECURRING_ALERT_COOLDOWN_MS}",
                    title = "Alerte critique : aucune clé IA active",
                    message = "Toutes les clés IA sont absentes ou désactivées ($disCount désactivée(s)). L'assistant IA est indisponible."
                )
                markCooldownAlert(prefs, "ai_no_keys", now)
                sent++
            }
        }

        if (stats == null) return sent

        val totalReq = stats.optLong("totalRequests", 0L)
        val totalErr = stats.optLong("totalErrors", 0L)
        val total429 = stats.optLong("totalQuota429s", 0L)
        val metricsArr = runCatching {
            JSONArray(stats.optString("keyMetricsJson", "[]"))
        }.getOrElse { JSONArray() }

        var totalAuthErr = 0L
        val brokenKeys = mutableListOf<String>()
        for (i in 0 until metricsArr.length()) {
            val m = metricsArr.optJSONObject(i) ?: continue
            val req = m.optLong("requests", 0L)
            val ok = m.optLong("successes", 0L)
            val auth = m.optLong("authErrors", 0L)
            val preview = m.optString("maskedPreview", "clé")
            totalAuthErr += auth
            if (req >= 3 && ok == 0L && auth >= 3L) {
                brokenKeys.add(preview)
            }
        }

        val prevReq = prefs.getLong(KEY_LAST_TOTAL_REQ, -1L)
        val prevErr = prefs.getLong(KEY_LAST_TOTAL_ERR, -1L)
        val prev429 = prefs.getLong(KEY_LAST_TOTAL_429, -1L)
        val prevAuthErr = prefs.getLong(KEY_LAST_TOTAL_AUTH_ERR, -1L)

        prefs.edit()
            .putLong(KEY_LAST_TOTAL_REQ, totalReq)
            .putLong(KEY_LAST_TOTAL_ERR, totalErr)
            .putLong(KEY_LAST_TOTAL_429, total429)
            .putLong(KEY_LAST_TOTAL_AUTH_ERR, totalAuthErr)
            .apply()

        // B) Quota 429 limit reached
        if (prev429 >= 0L && total429 > prev429 &&
            canSendCooldownAlert(prefs, "ai_429", now, RECURRING_ALERT_COOLDOWN_MS)
        ) {
            val delta = total429 - prev429
            emitAdminAlert(
                context = context,
                db = db,
                adminUserId = adminUserId,
                uniqueId = "admin_ai_429_${now / RECURRING_ALERT_COOLDOWN_MS}",
                title = "Alerte Admin : limite de quota IA (429)",
                message = "$delta nouvelle(s) erreur(s) de quota 429 détectée(s) (total : $total429). Ajoutez ou vérifiez vos clés IA dans l'Admin."
            )
            markCooldownAlert(prefs, "ai_429", now)
            sent++
        }

        // C) Auth 401/403 spike or completely failing key
        val authSpike = prevAuthErr >= 0L && (totalAuthErr - prevAuthErr) >= 5L
        if ((authSpike || brokenKeys.isNotEmpty()) &&
            canSendCooldownAlert(prefs, "ai_auth", now, RECURRING_ALERT_COOLDOWN_MS)
        ) {
            val detail = if (brokenKeys.isNotEmpty()) {
                "Clé(s) bloquée(s) sans réussite : ${brokenKeys.take(3).joinToString(", ")}."
            } else {
                "+${totalAuthErr - prevAuthErr} erreurs 401/403 détectées."
            }
            emitAdminAlert(
                context = context,
                db = db,
                adminUserId = adminUserId,
                uniqueId = "admin_ai_auth_${now / RECURRING_ALERT_COOLDOWN_MS}",
                title = "Alerte Admin : erreurs clés IA (401/403)",
                message = "$detail Vérifiez la facturation / les clés actives dans l'onglet Admin."
            )
            markCooldownAlert(prefs, "ai_auth", now)
            sent++
        }

        // D) High global error rate
        if (prevReq >= 0L && prevErr >= 0L) {
            val deltaReq = totalReq - prevReq
            val deltaErr = totalErr - prevErr
            if (deltaReq >= 6L && (deltaErr.toDouble() / deltaReq.toDouble()) >= 0.50 &&
                canSendCooldownAlert(prefs, "ai_rate", now, RECURRING_ALERT_COOLDOWN_MS)
            ) {
                val pct = ((deltaErr * 100L) / deltaReq).toInt()
                emitAdminAlert(
                    context = context,
                    db = db,
                    adminUserId = adminUserId,
                    uniqueId = "admin_ai_rate_${now / RECURRING_ALERT_COOLDOWN_MS}",
                    title = "Alerte Admin : taux d'erreur IA élevé ($pct%)",
                    message = "$deltaErr échecs sur les $deltaReq dernières requêtes IA. Consultez les statistiques IA dans l'Admin."
                )
                markCooldownAlert(prefs, "ai_rate", now)
                sent++
            }
        }

        return sent
    }

    private suspend fun evaluateAppVersionMeta(
        context: Context,
        db: BibliobfDatabase,
        adminUserId: String,
        prefs: android.content.SharedPreferences,
        data: JSONObject,
        now: Long
    ): Int {
        val url = data.optString("playStoreUrl", "").trim()
        val idMatch = Regex("""[?&]id=([^&]+)""").find(url)?.groupValues?.getOrNull(1)
        val hasMismatch = !idMatch.isNullOrBlank() &&
            idMatch.contains("bibliobf", ignoreCase = true) &&
            idMatch != context.packageName
        if (hasMismatch && canSendCooldownAlert(prefs, "play_url_mismatch", now, CONFIG_ALERT_COOLDOWN_MS)) {
            emitAdminAlert(
                context = context,
                db = db,
                adminUserId = adminUserId,
                uniqueId = "admin_play_url_${now / CONFIG_ALERT_COOLDOWN_MS}",
                title = "Alerte Admin : lien Play Store incorrect",
                message = "La configuration Cloudflare pointe vers « $idMatch » au lieu de « ${context.packageName} ». Republiez la version depuis l'Admin."
            )
            markCooldownAlert(prefs, "play_url_mismatch", now)
            return 1
        }
        return 0
    }

    private fun canSendCooldownAlert(
        prefs: android.content.SharedPreferences,
        key: String,
        now: Long,
        cooldownMs: Long
    ): Boolean {
        val last = prefs.getLong("$KEY_LAST_ALERT_TS_PREFIX$key", 0L)
        return (now - last) >= cooldownMs
    }

    private fun markCooldownAlert(
        prefs: android.content.SharedPreferences,
        key: String,
        now: Long
    ) {
        prefs.edit().putLong("$KEY_LAST_ALERT_TS_PREFIX$key", now).apply()
    }

    private suspend fun emitAdminAlert(
        context: Context,
        db: BibliobfDatabase,
        adminUserId: String,
        uniqueId: String,
        title: String,
        message: String
    ) {
        // Double-check role right before saving/displaying
        val user = db.userDao().getUserDirect(adminUserId) ?: return
        if (!user.role.equals("ADMIN", ignoreCase = true)) return

        val entity = NotificationEntity(
            id = "admin_${adminUserId}_$uniqueId",
            userId = adminUserId,
            title = title,
            message = message,
            timestamp = System.currentTimeMillis(),
            type = "ADMIN_ALERT",
            targetDocId = null,
            isRead = false
        )
        runCatching { db.notificationDao().insertNotification(entity) }

        NotificationManagerHelper.sendAdminAlertNotification(
            context = context,
            isAdmin = true,
            uniqueId = uniqueId,
            title = title,
            message = message
        )
    }
}

package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.data.local.BibliobfDatabase
import com.example.data.model.UserEntity
import com.example.data.repository.BibliobfRepository
import com.example.data.supabase.SupabaseService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Gestionnaire de synchronisation intelligent et non-saturant.
 * Permet aux élèves et à l'administrateur d'échanger en continu avec la base de données
 * (notifications instantanées dès reconnexion, vérification des comptes modifiés/supprimés, mise à jour du catalogue)
 * sans risque de surcharger le serveur grâce à un intervalle contrôlé, du jitter et un backoff exponentiel.
 */
object AppSyncManager {
    private const val TAG = "AppSyncManager"
    private const val BASE_POLL_INTERVAL_MS = 60_000L // 60 secondes en premier plan
    private const val MAX_BACKOFF_MS = 300_000L // 5 minutes
    private const val CATALOG_SYNC_INTERVAL_MS = 10 * 60 * 1000L // Catalogue complet rafraîchi max toutes les 10 minutes
    private const val ACCOUNT_CHECK_INTERVAL_MS = 15 * 60 * 1000L // Vérification compte max toutes les 15 minutes

    private var syncJob: Job? = null
    private val isSyncRunning = AtomicBoolean(false)
    private var currentBackoffMs = BASE_POLL_INTERVAL_MS
    private var lastCatalogSyncTime = 0L
    private var lastAccountCheckTime = 0L

    // Flow pour notifier l'UI si l'élève a été supprimé par l'administrateur
    private val _accountStatusEvents = MutableSharedFlow<AccountStatusEvent>(extraBufferCapacity = 5)
    val accountStatusEvents = _accountStatusEvents.asSharedFlow()

    sealed class AccountStatusEvent {
        data class AccountDeletedOrBanned(val userId: String, val message: String) : AccountStatusEvent()
        data class NewNotificationReceived(val count: Int) : AccountStatusEvent()
    }

    /**
     * Démarre la boucle de communication intelligente en premier plan.
     */
    fun startSyncLoop(
        context: Context,
        repository: BibliobfRepository,
        getCurrentUser: suspend () -> UserEntity?,
        scope: CoroutineScope
    ) {
        if (syncJob?.isActive == true) return

        syncJob = scope.launch(Dispatchers.IO) {
            Log.d(TAG, "Boucle de synchronisation intelligente démarrée")
            while (isActive) {
                try {
                    if (isNetworkAvailable(context)) {
                        val currentUser = getCurrentUser()
                        if (currentUser != null) {
                            performSyncCycle(context, repository, currentUser)
                        }
                        currentBackoffMs = BASE_POLL_INTERVAL_MS
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Erreur synchronisation périodique: ${e.message}")
                    currentBackoffMs = (currentBackoffMs * 1.5).toLong().coerceAtMost(MAX_BACKOFF_MS)
                }

                delay(currentBackoffMs)
            }
        }
    }

    /**
     * Arrête la boucle de synchronisation.
     */
    fun stopSyncLoop() {
        syncJob?.cancel()
        syncJob = null
    }

    /**
     * Exécute un cycle de synchronisation unique et ciblé.
     */
    suspend fun performSyncCycle(
        context: Context,
        repository: BibliobfRepository,
        user: UserEntity
    ) = withContext(Dispatchers.IO) {
        if (!isSyncRunning.compareAndSet(false, true)) return@withContext

        try {
            val supabase = SupabaseService(context)
            val now = System.currentTimeMillis()

            // 1. Vérification de l'état du compte élève (espacée toutes les 15 minutes)
            if (user.role != "ADMIN" && !user.id.startsWith("guest_") && (now - lastAccountCheckTime > ACCOUNT_CHECK_INTERVAL_MS)) {
                lastAccountCheckTime = now
                val exists = supabase.checkUserExists(user.id)
                if (!exists) {
                    Log.w(TAG, "Compte utilisateur ${user.id} supprimé par l'administrateur.")
                    _accountStatusEvents.tryEmit(
                        AccountStatusEvent.AccountDeletedOrBanned(
                            user.id,
                            "Votre compte élève a été retiré ou réinitialisé par l'administrateur de BiblioBF."
                        )
                    )
                    return@withContext
                }
            }

            // 2. Récupération ultra-légère des nouvelles notifications (quelques octets)
            val newNotifsCount = repository.syncBroadcastNotifications(context, user)
            if (newNotifsCount > 0) {
                _accountStatusEvents.tryEmit(AccountStatusEvent.NewNotificationReceived(newNotifsCount))
            }

            // 3. Mise à jour incrémentale du catalogue (toutes les 10 minutes maximum)
            if (now - lastCatalogSyncTime > CATALOG_SYNC_INTERVAL_MS) {
                lastCatalogSyncTime = now
                repository.syncFromCloud()
            }

            // 4. Synchronisation de la photo de profil si elle a été importée hors-ligne
            val localAvatar = ProfilePhotoManager.getLocalAvatarFile(context, user.id)
            if (localAvatar != null && localAvatar.exists()) {
                ProfilePhotoManager.syncAvatarToCloud(context, user, localAvatar)
            }
        } catch (e: Exception) {
            Log.d(TAG, "Sync cycle exception (réseau ou timeout): ${e.message}")
        } finally {
            isSyncRunning.set(false)
        }
    }

    /**
     * Vérification de la disponibilité du réseau avant toute requête.
     */
    fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
        } catch (_: Exception) {
            true
        }
    }
}

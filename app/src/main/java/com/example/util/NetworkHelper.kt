package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

object NetworkHelper {
    @Volatile
    private var lastProbeTimestamp: Long = 0L
    @Volatile
    private var lastProbeResult: Boolean = false
    private const val PROBE_CACHE_TTL_MS = 3500L

    /**
     * Determines if the device has a truly working internet connection.
     * Crucially checks both NET_CAPABILITY_INTERNET and NET_CAPABILITY_VALIDATED.
     * When mobile data is enabled without credit or active bundle, Android reports
     * NET_CAPABILITY_INTERNET = true but NET_CAPABILITY_VALIDATED = false.
     */
    fun isOnline(context: Context): Boolean {
        return try {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val activeNetwork = connectivityManager.activeNetwork ?: return false
            val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return false

            val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

            // If the network interface lacks internet capability or is not validated by the OS
            if (!hasInternet || !isValidated) {
                return false
            }

            // If we recently performed an active probe within TTL, honor its result
            val now = System.currentTimeMillis()
            if (now - lastProbeTimestamp < PROBE_CACHE_TTL_MS) {
                return lastProbeResult
            }

            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Actively tests whether data packets can genuinely reach the internet.
     * Handles situations where mobile data is active but without bundle/balance,
     * or connected to a captive network.
     */
    fun checkRealInternetAccess(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastProbeTimestamp < PROBE_CACHE_TTL_MS) {
            return lastProbeResult
        }

        var success = false
        // 1. Fast DNS socket probe (port 53 on 8.8.8.8, 1200ms timeout)
        try {
            Socket().use { socket ->
                val socketAddress = InetSocketAddress("8.8.8.8", 53)
                socket.connect(socketAddress, 1200)
                success = true
            }
        } catch (_: Exception) {
            // 2. Fallback: Google 204 validation endpoint
            try {
                val url = URL("https://clients3.google.com/generate_204")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 1500
                    readTimeout = 1500
                    instanceFollowRedirects = false
                }
                conn.connect()
                val code = conn.responseCode
                conn.disconnect()
                success = (code == 204 || code in 200..299)
            } catch (_: Exception) {
                success = false
            }
        }

        lastProbeTimestamp = System.currentTimeMillis()
        lastProbeResult = success
        return success
    }

    /**
     * Actively tests if outgoing data packets can reach the backend server.
     * Ensures that account creation and login are only authorized when the server
     * is genuinely reachable over the network.
     */
    suspend fun canReachServer(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (!isOnline(context)) return@withContext false

        // 1. Check direct reachability to Supabase backend
        try {
            val url = URL("https://eeurpptvecyyjbtodrwl.supabase.co/rest/v1/")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 4000
                requestMethod = "HEAD"
                setRequestProperty("apikey", com.example.data.supabase.SupabaseService.SUPABASE_ANON_KEY)
                instanceFollowRedirects = false
            }
            connection.connect()
            val code = connection.responseCode
            connection.disconnect()
            if (code in 200..499) {
                return@withContext true
            }
        } catch (_: Exception) {
            // Fallback check below
        }

        // 2. Fallback probe: Android standard network validation endpoint
        checkRealInternetAccess()
    }

    fun observeNetwork(context: Context): Flow<Boolean> = callbackFlow {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (connectivityManager == null) {
            trySend(false)
            close()
            return@callbackFlow
        }

        val scope = CoroutineScope(Dispatchers.IO)

        fun checkAndEmit(capabilities: NetworkCapabilities?) {
            if (capabilities == null) {
                trySend(false)
                return
            }
            val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

            if (!hasInternet || !isValidated) {
                // Definitely offline (or mobile data active with 0 credit)
                trySend(false)
            } else {
                // Fast send true first if validated, then confirm via real probe asynchronously
                trySend(true)
                scope.launch {
                    val isReal = checkRealInternetAccess()
                    trySend(isReal)
                }
            }
        }

        // Send initial value immediately
        val initialNetwork = connectivityManager.activeNetwork
        val initialCapabilities = initialNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        checkAndEmit(initialCapabilities)

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val caps = connectivityManager.getNetworkCapabilities(network)
                checkAndEmit(caps)
            }

            override fun onLost(network: Network) {
                trySend(false)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                checkAndEmit(networkCapabilities)
            }
        }

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        try {
            connectivityManager.registerNetworkCallback(request, callback)
        } catch (e: Exception) {
            trySend(isOnline(context))
        }

        awaitClose {
            try {
                connectivityManager.unregisterNetworkCallback(callback)
            } catch (_: Exception) {}
        }
    }
}

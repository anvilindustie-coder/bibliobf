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
import java.net.InetAddress
import java.net.URL

object NetworkHelper {
    @Volatile
    private var lastProbeTimestamp: Long = 0L
    @Volatile
    private var lastProbeResult: Boolean = false
    private const val PROBE_CACHE_TTL_MS = 6000L

    /**
     * Determines if the device has a working internet connection.
     * Accurately supports standard transports (Wi-Fi, Cellular) and encrypted virtual network tunnels (TRANSPORT_VPN).
     * On Android, virtual network tunnels frequently route internet packets without
     * receiving NET_CAPABILITY_VALIDATED from the system's captive portal detector.
     */
    fun isOnline(context: Context): Boolean {
        return try {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val activeNetwork = connectivityManager.activeNetwork ?: return false
            val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return false

            val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            if (!hasInternet) return false

            val isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val isVpn = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            val hasValidTransport = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                    isVpn

            if (!hasValidTransport) return false

            // On mobile data (CELLULAR) without explicit validation, do not assume internet is present
            // as mobile data might be toggled on without credit/megas or active subscription.
            if (isValidated) {
                return true
            }

            // Check if we already probed recently
            val now = System.currentTimeMillis()
            if (now - lastProbeTimestamp < PROBE_CACHE_TTL_MS) {
                return lastProbeResult
            }

            // For VPN, if not validated, honor cached probe or return false until active check
            if (isVpn) {
                return true
            }

            // If not validated by OS, consider not connected until active check proves otherwise
            false
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Actively tests whether data packets can genuinely reach the internet.
     * Uses standard HTTPS endpoints on port 443 with adequate timeouts
     * that work reliably across mobile carriers and encrypted tunnels.
     */
    fun checkRealInternetAccess(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastProbeTimestamp < PROBE_CACHE_TTL_MS) {
            return lastProbeResult
        }

        var success = false

        // 1. Google 204 validation endpoint over HTTPS
        try {
            val url = URL("https://connectivitycheck.gstatic.com/generate_204")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 3500
                readTimeout = 3500
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("User-Agent", "Android")
            }
            conn.connect()
            val code = conn.responseCode
            conn.disconnect()
            success = (code == 204 || code in 200..299)
        } catch (_: Exception) {
            success = false
        }

        // 2. Secondary fallback endpoint
        if (!success) {
            try {
                val url = URL("https://www.google.com/generate_204")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 3500
                    readTimeout = 3500
                    instanceFollowRedirects = false
                    useCaches = false
                }
                conn.connect()
                val code = conn.responseCode
                conn.disconnect()
                success = (code == 204 || code in 200..299)
            } catch (_: Exception) {
                // 3. DNS resolution probe
                try {
                    val address = InetAddress.getByName("google.com")
                    success = address.hostAddress?.isNotBlank() == true
                } catch (_: Exception) {
                    success = false
                }
            }
        }

        lastProbeTimestamp = System.currentTimeMillis()
        lastProbeResult = success
        return success
    }

    /**
     * Actively tests if outgoing data packets can reach the backend server.
     */
    suspend fun canReachServer(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (!isOnline(context)) return@withContext false

        // 1. Check direct reachability to Supabase backend
        try {
            val url = URL("https://eeurpptvecyyjbtodrwl.supabase.co/rest/v1/")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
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

        // 2. Fallback probe: general internet access check
        checkRealInternetAccess()
    }

    /**
     * Observes real-time network connectivity.
     * Uses registerDefaultNetworkCallback to accurately follow the default network
     * routed by the system (including tunnel and VPN transitions).
     */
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
            val isVpn = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)

            if (!hasInternet) {
                trySend(false)
                return
            }

            if (isValidated) {
                trySend(true)
                scope.launch {
                    val isReal = checkRealInternetAccess()
                    trySend(isReal)
                }
            } else if (isVpn) {
                scope.launch {
                    val isReal = checkRealInternetAccess()
                    trySend(isReal)
                }
            } else {
                // Cellular or Wifi without NET_CAPABILITY_VALIDATED: emit false first to avoid infinite loading, then test
                trySend(false)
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
                val current = connectivityManager.activeNetwork
                val caps = current?.let { connectivityManager.getNetworkCapabilities(it) }
                checkAndEmit(caps)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                checkAndEmit(networkCapabilities)
            }
        }

        var isRegistered = false
        try {
            connectivityManager.registerDefaultNetworkCallback(callback)
            isRegistered = true
        } catch (_: Exception) {
            try {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                connectivityManager.registerNetworkCallback(request, callback)
                isRegistered = true
            } catch (_: Exception) {
                trySend(isOnline(context))
            }
        }

        awaitClose {
            if (isRegistered) {
                try {
                    connectivityManager.unregisterNetworkCallback(callback)
                } catch (_: Exception) {}
            }
        }
    }
}

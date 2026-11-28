package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

object NetworkHelper {
    @Volatile
    private var lastProbeTimestamp: Long = 0L
    @Volatile
    private var lastProbeResult: Boolean = true
    private const val PROBE_CACHE_TTL_MS = 10_000L

    /**
     * Determines if the device has an active network connection suitable for app usage,
     * INCLUDING weak 2G/3G mobile networks and VPN tunnels where Android's OS captive-portal
     * validation (NET_CAPABILITY_VALIDATED) may lag or remain unset.
     */
    fun isOnline(context: Context): Boolean {
        return try {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val activeNetwork = connectivityManager.activeNetwork
            if (activeNetwork != null) {
                val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork)
                if (hasUsableCapabilities(capabilities)) return true
            }
            connectivityManager.allNetworks.any { network ->
                hasUsableCapabilities(connectivityManager.getNetworkCapabilities(network))
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun hasUsableCapabilities(capabilities: NetworkCapabilities?): Boolean {
        if (capabilities == null) return false
        val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!hasInternet) return false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val notSuspended = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
            if (!notSuspended) return false
        }

        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    /**
     * Actively tests whether data packets can genuinely reach the internet,
     * with generous timeouts suited for slow 2G/3G connections.
     */
    fun checkRealInternetAccess(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastProbeTimestamp < PROBE_CACHE_TTL_MS) {
            return lastProbeResult
        }

        var success = false

        try {
            val url = URL("https://connectivitycheck.gstatic.com/generate_204")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 7000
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

        if (!success) {
            try {
                val url = URL("https://www.google.com/generate_204")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 7000
                    readTimeout = 7000
                    instanceFollowRedirects = false
                    useCaches = false
                }
                conn.connect()
                val code = conn.responseCode
                conn.disconnect()
                success = (code == 204 || code in 200..299)
            } catch (_: Exception) {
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
     * On weak links, allows extra time rather than rejecting immediately.
     */
    suspend fun canReachServer(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (!isOnline(context)) return@withContext false

        try {
            val url = URL("https://firestore.googleapis.com/")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                requestMethod = "HEAD"
                instanceFollowRedirects = false
            }
            connection.connect()
            val code = connection.responseCode
            connection.disconnect()
            if (code in 200..499) {
                return@withContext true
            }
        } catch (_: Exception) {
            // Fallback below
        }

        checkRealInternetAccess()
    }

    /**
     * Observes real-time network connectivity without dropping slow 2G/3G connections to offline
     * when OS validation lags or an HTTP probe times out.
     */
    fun observeNetwork(context: Context): Flow<Boolean> = callbackFlow {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (connectivityManager == null) {
            trySend(false)
            close()
            return@callbackFlow
        }

        fun checkAndEmit(capabilities: NetworkCapabilities?) {
            trySend(hasUsableCapabilities(capabilities))
        }

        // Send initial value immediately based on real OS network capabilities
        val initialNetwork = connectivityManager.activeNetwork
        val initialCapabilities = initialNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        checkAndEmit(initialCapabilities)

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val caps = connectivityManager.getNetworkCapabilities(network)
                if (caps != null) {
                    checkAndEmit(caps)
                } else {
                    trySend(true)
                }
            }

            override fun onLost(network: Network) {
                val current = connectivityManager.activeNetwork
                val caps = current?.let { connectivityManager.getNetworkCapabilities(it) }
                checkAndEmit(caps)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                checkAndEmit(networkCapabilities)
            }

            override fun onUnavailable() {
                val current = connectivityManager.activeNetwork
                val caps = current?.let { connectivityManager.getNetworkCapabilities(it) }
                checkAndEmit(caps)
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

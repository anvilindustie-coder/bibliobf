package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object NetworkHelper {
    @Volatile
    private var lastProbeTimestamp: Long = 0L
    @Volatile
    private var lastProbeResult: Boolean = true
    private const val PROBE_CACHE_TTL_MS = 10_000L

    private fun resolveViaDoH(hostname: String): List<InetAddress> {
        val cleanHost = hostname.trim()
        if (cleanHost.isBlank()) return emptyList()
        val dohEndpoints = listOf(
            "https://1.1.1.1/dns-query?name=${URLEncoder.encode(cleanHost, "UTF-8")}&type=A",
            "https://8.8.8.8/resolve?name=${URLEncoder.encode(cleanHost, "UTF-8")}&type=A"
        )
        for (urlStr in dohEndpoints) {
            try {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4_000
                    readTimeout = 4_000
                    useCaches = false
                    setRequestProperty("Accept", "application/dns-json")
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    conn.disconnect()
                    val answers = JSONObject(body).optJSONArray("Answer") ?: continue
                    val out = mutableListOf<InetAddress>()
                    for (i in 0 until answers.length()) {
                        val ans = answers.optJSONObject(i) ?: continue
                        if (ans.optInt("type", 0) == 1) {
                            val ip = ans.optString("data", "").trim()
                            if (ip.isNotBlank()) {
                                runCatching { InetAddress.getByName(ip) }.getOrNull()?.let { out.add(it) }
                            }
                        }
                    }
                    if (out.isNotEmpty()) return out
                } else {
                    conn.disconnect()
                }
            } catch (_: Throwable) {
                // Try next DoH endpoint
            }
        }
        return emptyList()
    }

    val ipv4FirstDns: Dns by lazy {
        object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val systemAddresses = try {
                    Dns.SYSTEM.lookup(hostname)
                } catch (_: Throwable) {
                    emptyList()
                }
                if (systemAddresses.isNotEmpty()) {
                    val ipv4 = systemAddresses.filterIsInstance<Inet4Address>()
                    val ipv6 = systemAddresses.filterIsInstance<Inet6Address>()
                    return if (ipv4.isNotEmpty()) ipv4 + ipv6 else systemAddresses
                }
                val doh = resolveViaDoH(hostname)
                if (doh.isNotEmpty()) return doh
                return Dns.SYSTEM.lookup(hostname)
            }
        }
    }

    val vpnResilientHttp11Client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .dns(ipv4FirstDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(35, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    val vpnResilientHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(ipv4FirstDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(35, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    val slowNetworkHttp11Client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .dns(ipv4FirstDns)
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    val slowNetworkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(ipv4FirstDns)
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun downloadBytesResilient(
        url: String,
        userAgent: String = "BiblioBF-Android-Client",
        maxBytes: Long = 30L * 1024L * 1024L
    ): ByteArray? {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return null
        val req = Request.Builder()
            .url(cleanUrl)
            .header("User-Agent", userAgent)
            .build()
        for (client in listOf(vpnResilientHttp11Client, slowNetworkHttp11Client, vpnResilientHttpClient, slowNetworkHttpClient)) {
            try {
                client.newCall(req).execute().use { resp ->
                    val body = resp.body
                    val contentLen = body?.contentLength() ?: -1L
                    if (resp.isSuccessful && body != null && (contentLen <= 0L || contentLen <= maxBytes)) {
                        val bytes = body.bytes()
                        if (bytes.isNotEmpty() && bytes.size.toLong() <= maxBytes) {
                            return bytes
                        }
                    }
                }
            } catch (_: Throwable) {
                // Fallback to next client
            }
        }
        return null
    }

    fun downloadUrlToFileResilient(
        url: String,
        targetFile: File,
        userAgent: String = "BiblioBF-Android-Client",
        maxBytes: Long = 35L * 1024L * 1024L,
        onProgress: ((Float) -> Unit)? = null,
        onPermanentHttpError: ((Int) -> Unit)? = null
    ): Boolean {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return false
        val req = Request.Builder()
            .url(cleanUrl)
            .header("User-Agent", userAgent)
            .build()
        for (client in listOf(vpnResilientHttp11Client, slowNetworkHttp11Client, slowNetworkHttpClient)) {
            if (Thread.currentThread().isInterrupted) return false
            if (targetFile.exists()) {
                runCatching { targetFile.delete() }
            }
            try {
                client.newCall(req).execute().use { resp ->
                    if (resp.code == 401 || resp.code == 403 || resp.code == 404 || resp.code == 410) {
                        onPermanentHttpError?.invoke(resp.code)
                        return false
                    }
                    val body = resp.body
                    val contentLen = body?.contentLength() ?: -1L
                    if (resp.isSuccessful && body != null && (contentLen <= 0L || contentLen <= maxBytes)) {
                        var totalRead = 0L
                        var exceeded = false
                        body.byteStream().use { input ->
                            FileOutputStream(targetFile).use { output ->
                                val buf = ByteArray(16 * 1024)
                                var read: Int
                                while (input.read(buf).also { read = it } != -1) {
                                    if (Thread.currentThread().isInterrupted) {
                                        exceeded = true
                                        break
                                    }
                                    totalRead += read
                                    if (totalRead > maxBytes) {
                                        exceeded = true
                                        break
                                    }
                                    output.write(buf, 0, read)
                                    if (onProgress != null && contentLen > 0L) {
                                        onProgress((totalRead.toFloat() / contentLen.toFloat()).coerceIn(0.1f, 0.95f))
                                    }
                                }
                                output.flush()
                            }
                        }
                        if (!exceeded && targetFile.exists() && targetFile.length() > 50) {
                            return true
                        }
                        if (targetFile.exists()) targetFile.delete()
                    }
                }
            } catch (_: Throwable) {
                if (targetFile.exists()) targetFile.delete()
            }
        }
        return false
    }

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
     * using our IPv4-first HTTP/1.1 client resilient to VPNs and mobile carriers.
     */
    fun checkRealInternetAccess(): Boolean {
        val now = System.currentTimeMillis()
        val ttl = if (lastProbeResult) PROBE_CACHE_TTL_MS else 2_000L
        if (lastProbeTimestamp > 0L && (now - lastProbeTimestamp) < ttl) {
            return lastProbeResult
        }

        val probeClient = vpnResilientHttp11Client.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()

        var success = false
        val endpoints = listOf(
            "https://connectivitycheck.gstatic.com/generate_204",
            "https://clients3.google.com/generate_204"
        )
        for (url in endpoints) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Cache-Control", "no-cache")
                    .get()
                    .build()
                probeClient.newCall(req).execute().use { resp ->
                    if (resp.code == 204 || resp.isSuccessful) {
                        success = true
                    }
                }
            } catch (_: Exception) {
            }
            if (success) break
        }

        if (!success) {
            try {
                val addresses = ipv4FirstDns.lookup("google.com")
                success = addresses.any { !it.hostAddress.isNullOrBlank() }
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

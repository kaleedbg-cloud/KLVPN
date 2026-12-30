package com.kaleed.klvpn.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object NetCheck {

    private val ENDPOINTS = listOf(
        "https://api.ipify.org",
        "https://www.gstatic.com/generate_204",
        "https://cp.cloudflare.com/generate_204",
    )

    /** Returns the exit IP (or "ok") when traffic goes through the tunnel, null when it does not. */
    suspend fun check(): String? = withContext(Dispatchers.IO) {
        for (url in ENDPOINTS) {
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 4000
                conn.readTimeout = 4000
                conn.setRequestProperty("User-Agent", "KLVPN/1.0")
                try {
                    val code = conn.responseCode
                    if (code in 200..299) {
                        val body = conn.inputStream.bufferedReader().use { it.readText() }.trim()
                        return@withContext if (url.contains("ipify")) body else "ok"
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                // try next endpoint
            }
        }
        null
    }
}

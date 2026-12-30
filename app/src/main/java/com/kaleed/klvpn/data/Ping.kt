package com.kaleed.klvpn.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

object Ping {
    suspend fun ping(host: String, port: Int, timeoutMs: Int = 1500): Int? = withContext(Dispatchers.IO) {
        try {
            val start = System.nanoTime()
            Socket().use { s ->
                s.connect(InetSocketAddress(host, port), timeoutMs)
            }
            ((System.nanoTime() - start) / 1_000_000L).toInt()
        } catch (e: Exception) {
            null
        }
    }
}

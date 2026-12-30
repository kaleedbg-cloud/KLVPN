package com.kaleed.klvpn.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object ServerRepository {

    private val SOURCES = listOf(
        "https://raw.githubusercontent.com/Au1rxx/free-vpn-subscriptions/main/output/singbox.json",
        "https://cdn.jsdelivr.net/gh/Au1rxx/free-vpn-subscriptions@main/output/singbox.json",
        "https://raw.gitmirror.com/Au1rxx/free-vpn-subscriptions/main/output/singbox.json",
    )

    suspend fun loadLocal(context: Context): List<Server> = withContext(Dispatchers.IO) {
        val cached = ServerStore(context).loadCache()
        if (cached.isNotEmpty()) cached else loadSeed(context)
    }

    fun loadSeed(context: Context): List<Server> = try {
        val text = context.assets.open("seed.json").bufferedReader().use { it.readText() }
        parse(text)
    } catch (e: Exception) {
        emptyList()
    }

    suspend fun fetchRemote(): List<Server>? = withContext(Dispatchers.IO) {
        for (url in SOURCES) {
            try {
                val text = httpGet(url)
                val servers = parse(text)
                if (servers.isNotEmpty()) return@withContext servers
            } catch (e: Exception) {
                // try next mirror
            }
        }
        null
    }

    fun parse(text: String): List<Server> {
        val root = JSONObject(text)
        val out = ArrayList<Server>()
        root.optJSONArray("endpoints")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { o -> Server.fromOutbound(o)?.let(out::add) }
            }
        }
        root.optJSONArray("outbounds")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { o -> Server.fromOutbound(o)?.let(out::add) }
            }
        }
        return out.distinctBy { it.id }
    }

    private fun httpGet(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 15000
        conn.setRequestProperty("User-Agent", "KLVPN/1.0")
        try {
            val code = conn.responseCode
            if (code != 200) throw IllegalStateException("HTTP $code")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}

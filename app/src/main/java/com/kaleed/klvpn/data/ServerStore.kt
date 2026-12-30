package com.kaleed.klvpn.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class ServerStore(context: Context) {
    private val prefs = context.getSharedPreferences("klvpn", Context.MODE_PRIVATE)

    val lastConnectedId: String?
        get() = prefs.getString(KEY_LAST, null)

    fun loadCache(): List<Server> = parseList(prefs.getString(KEY_CACHE, null))

    fun saveCache(list: List<Server>) {
        prefs.edit().putString(KEY_CACHE, toArray(list).toString()).apply()
    }

    fun loadSaved(): List<Server> = parseList(prefs.getString(KEY_SAVED, null))

    fun save(list: List<Server>) {
        prefs.edit().putString(KEY_SAVED, toArray(list).toString()).apply()
    }

    fun rememberConnected(server: Server, current: List<Server>): List<Server> {
        val out = ArrayList<Server>()
        out.add(server)
        for (s in current) if (s.id != server.id) out.add(s)
        save(out)
        prefs.edit().putString(KEY_LAST, server.id).apply()
        return out
    }

    fun forget(id: String, current: List<Server>): List<Server> {
        val out = current.filter { it.id != id }
        save(out)
        return out
    }

    fun clearCache() {
        prefs.edit().remove(KEY_CACHE).apply()
    }

    private fun toArray(list: List<Server>): JSONArray {
        val arr = JSONArray()
        for (s in list) arr.put(s.toJson())
        return arr
    }

    private fun parseList(text: String?): List<Server> {
        if (text.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(text)
            val out = ArrayList<Server>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                Server.fromJson(o)?.let { out.add(it) }
            }
            out
        } catch (e: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val KEY_CACHE = "cache"
        private const val KEY_SAVED = "saved"
        private const val KEY_LAST = "last"
    }
}

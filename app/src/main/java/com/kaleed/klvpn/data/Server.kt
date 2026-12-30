package com.kaleed.klvpn.data

import org.json.JSONObject

data class Server(
    val id: String,
    val type: String,
    val host: String,
    val port: Int,
    val raw: String,
) {
    val isEndpoint: Boolean get() = type == "wireguard"

    val label: String get() = if (port > 0) "$type · $host:$port" else "$type · $host"

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("type", type)
        .put("host", host)
        .put("port", port)
        .put("raw", raw)

    companion object {
        private val SKIP = setOf("direct", "selector", "urltest", "block", "dns")

        fun fromJson(o: JSONObject): Server? = try {
            Server(
                id = o.getString("id"),
                type = o.getString("type"),
                host = o.optString("host"),
                port = o.optInt("port"),
                raw = o.getString("raw"),
            )
        } catch (e: Exception) {
            null
        }

        fun fromOutbound(o: JSONObject): Server? {
            val type = o.optString("type")
            if (type.isBlank() || type in SKIP) return null
            val tag = o.optString("tag").ifBlank { type + "-" + System.nanoTime() }
            val host: String
            val port: Int
            if (type == "wireguard") {
                val peer = o.optJSONArray("peers")?.optJSONObject(0) ?: return null
                host = peer.optString("address")
                port = peer.optInt("port")
            } else {
                host = o.optString("server")
                port = o.optInt("server_port")
            }
            if (host.isBlank() || port <= 0) return null
            return Server(tag, type, host, port, o.toString())
        }
    }
}

package com.kaleed.klvpn.vpn

import com.kaleed.klvpn.data.Server
import org.json.JSONArray
import org.json.JSONObject

object ConfigBuilder {

    fun build(server: Server): String {
        val outbound = JSONObject(server.raw)
        outbound.put("tag", "proxy")

        val root = JSONObject()

        root.put("log", JSONObject().put("level", "warn"))

        root.put(
            "dns",
            JSONObject()
                .put(
                    "servers",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("type", "https")
                                .put("tag", "remote")
                                .put("server", "1.1.1.1")
                                .put("detour", "proxy")
                        )
                        .put(JSONObject().put("type", "local").put("tag", "local"))
                )
                .put("final", "remote")
                .put("strategy", "prefer_ipv4")
        )

        root.put(
            "inbounds",
            JSONArray().put(
                JSONObject()
                    .put("type", "tun")
                    .put("tag", "tun-in")
                    .put("address", JSONArray().put("172.19.0.1/30").put("fdfe:dcba:9876::1/126"))
                    .put("mtu", 9000)
                    .put("auto_route", true)
                    .put("strict_route", true)
                    .put("stack", "mixed")
            )
        )

        val direct = JSONObject().put("type", "direct").put("tag", "direct")
        if (server.isEndpoint) {
            root.put("endpoints", JSONArray().put(outbound))
            root.put("outbounds", JSONArray().put(direct))
        } else {
            root.put("outbounds", JSONArray().put(outbound).put(direct))
        }

        root.put(
            "route",
            JSONObject()
                .put("auto_detect_interface", true)
                .put("final", "proxy")
                .put("default_domain_resolver", "local")
                .put(
                    "rules",
                    JSONArray()
                        .put(JSONObject().put("action", "sniff"))
                        .put(JSONObject().put("protocol", "dns").put("action", "hijack-dns"))
                        .put(
                            JSONObject()
                                .put("ip_is_private", true)
                                .put("action", "route")
                                .put("outbound", "direct")
                        )
                )
        )

        return root.toString()
    }
}

package com.kaleed.klvpn.vpn

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.kaleed.klvpn.data.Server
import kotlinx.coroutines.flow.MutableStateFlow

object VpnController {

    enum class State { DISCONNECTED, CONNECTING, CONNECTED }

    val state = MutableStateFlow(State.DISCONNECTED)
    val serverId = MutableStateFlow<String?>(null)
    val serverLabel = MutableStateFlow<String?>(null)
    val error = MutableStateFlow<String?>(null)
    val exitIp = MutableStateFlow<String?>(null)

    fun start(context: Context, server: Server) {
        val config = ConfigBuilder.build(server)
        error.value = null
        exitIp.value = null
        serverId.value = server.id
        serverLabel.value = server.label
        state.value = State.CONNECTING
        val intent = Intent(context, KLVpnService::class.java)
            .setAction(KLVpnService.ACTION_START)
            .putExtra(KLVpnService.EXTRA_CONFIG, config)
            .putExtra(KLVpnService.EXTRA_NAME, server.label)
        ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context) {
        context.startService(
            Intent(context, KLVpnService::class.java).setAction(KLVpnService.ACTION_STOP)
        )
    }

    internal fun onConnected(ip: String?) {
        exitIp.value = ip
        state.value = State.CONNECTED
    }

    internal fun onFailed(message: String) {
        error.value = message
        state.value = State.DISCONNECTED
    }

    internal fun onDisconnected() {
        state.value = State.DISCONNECTED
    }
}

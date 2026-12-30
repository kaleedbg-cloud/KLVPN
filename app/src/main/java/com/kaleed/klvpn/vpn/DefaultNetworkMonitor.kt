package com.kaleed.klvpn.vpn

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.Looper
import io.nekohasekai.libbox.InterfaceUpdateListener
import java.net.NetworkInterface

class DefaultNetworkMonitor(private val connectivity: ConnectivityManager) {

    private var listener: InterfaceUpdateListener? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var defaultNetwork: Network? = null

    var onNetworkChanged: (() -> Unit)? = null

    private fun isVpn(network: Network): Boolean {
        val caps = connectivity.getNetworkCapabilities(network)
        if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true
        val name = connectivity.getLinkProperties(network)?.interfaceName ?: return false
        return name.startsWith("tun")
    }

    fun start(listener: InterfaceUpdateListener) {
        this.listener = listener

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (isVpn(network)) return
                val previous = defaultNetwork
                defaultNetwork = network
                update(network)
                if (previous != null && previous != network) {
                    onNetworkChanged?.invoke()
                }
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (network == defaultNetwork && !isVpn(network)) update(network)
            }

            override fun onLost(network: Network) {
                if (network == defaultNetwork) {
                    defaultNetwork = null
                    listener.updateDefaultInterface("", -1, false, false)
                }
            }
        }
        networkCallback = callback

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
            .build()

        val handler = Handler(Looper.getMainLooper())
        try {
            when {
                Build.VERSION.SDK_INT >= 31 ->
                    connectivity.registerBestMatchingNetworkCallback(request, callback, handler)

                Build.VERSION.SDK_INT >= 28 ->
                    connectivity.requestNetwork(request, callback, handler)

                else ->
                    connectivity.registerDefaultNetworkCallback(callback, handler)
            }
        } catch (e: Exception) {
            // monitor is best-effort
        }

        val active = connectivity.activeNetwork
        if (active != null && !isVpn(active)) {
            defaultNetwork = active
            update(active)
        }
    }

    fun stop() {
        networkCallback?.let {
            try {
                connectivity.unregisterNetworkCallback(it)
            } catch (_: Exception) {
            }
        }
        networkCallback = null
        listener = null
        defaultNetwork = null
    }

    private fun update(network: Network) {
        try {
            val props = connectivity.getLinkProperties(network) ?: return
            val name = props.interfaceName ?: return
            if (name.startsWith("tun")) return
            var index = 0
            for (attempt in 0 until 10) {
                try {
                    index = NetworkInterface.getByName(name)?.index ?: 0
                    if (index > 0) break
                } catch (_: Exception) {
                    Thread.sleep(100)
                }
            }
            listener?.updateDefaultInterface(name, index, false, false)
        } catch (_: Exception) {
        }
    }
}

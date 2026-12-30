package com.kaleed.klvpn.vpn

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import com.kaleed.klvpn.R
import com.kaleed.klvpn.data.NetCheck
import com.kaleed.klvpn.ui.MainActivity
import io.nekohasekai.libbox.CommandServer
import io.nekohasekai.libbox.CommandServerHandler
import io.nekohasekai.libbox.ConnectionOwner
import io.nekohasekai.libbox.InterfaceUpdateListener
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.LocalDNSTransport
import io.nekohasekai.libbox.NetworkInterfaceIterator
import io.nekohasekai.libbox.Notification as LibboxNotification
import io.nekohasekai.libbox.OverrideOptions
import io.nekohasekai.libbox.PlatformInterface
import io.nekohasekai.libbox.StringIterator
import io.nekohasekai.libbox.SystemProxyStatus
import io.nekohasekai.libbox.TunOptions
import io.nekohasekai.libbox.WIFIState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.InetAddress
import java.net.InetSocketAddress

class KLVpnService : VpnService(), PlatformInterface, CommandServerHandler {

    companion object {
        private const val TAG = "KLVpnService"
        private const val CHANNEL_ID = "klvpn_status"
        private const val NOTIF_ID = 1001
        const val ACTION_START = "com.kaleed.klvpn.action.START"
        const val ACTION_STOP = "com.kaleed.klvpn.action.STOP"
        const val EXTRA_CONFIG = "config"
        const val EXTRA_NAME = "name"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var commandServer: CommandServer? = null
    private var tunFd: ParcelFileDescriptor? = null
    private var defaultNetworkMonitor: DefaultNetworkMonitor? = null
    private var connecting = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> shutdown()
            ACTION_START -> {
                val config = intent.getStringExtra(EXTRA_CONFIG)
                val name = intent.getStringExtra(EXTRA_NAME) ?: "KLVPN"
                if (config.isNullOrBlank()) {
                    shutdown()
                    return START_NOT_STICKY
                }
                startForegroundCompat(name)
                if (!connecting) {
                    connecting = true
                    scope.launch { connect(config, name) }
                }
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startForegroundCompat(name: String) {
        val notification = buildNotification("Connecting…", name)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed", e)
        }
    }

    private fun buildNotification(title: String, text: String): Notification {
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat)
            .setOngoing(true)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private suspend fun connect(config: String, name: String) {
        try {
            val server = CommandServer(this, this)
            commandServer = server
            server.start()
            server.startOrReloadService(config, OverrideOptions())

            // The service can start even when the server is dead. Prove the tunnel really
            // carries traffic before telling the user it is connected.
            var ip: String? = null
            for (attempt in 0 until 3) {
                ip = NetCheck.check()
                if (ip != null) break
                delay(1200)
            }
            if (ip == null) {
                Log.w(TAG, "no internet through $name")
                VpnController.onFailed("No internet through this server — trying another…")
                shutdown()
                return
            }
            VpnController.onConnected(ip)
            Log.i(TAG, "connected: $name (ip $ip)")
        } catch (e: Exception) {
            Log.e(TAG, "connect failed", e)
            VpnController.onFailed(e.message ?: e.javaClass.simpleName)
            shutdown()
        }
    }

    private fun shutdown() {
        connecting = false
        try {
            commandServer?.closeService()
        } catch (_: Exception) {
        }
        try {
            commandServer?.close()
        } catch (_: Exception) {
        }
        commandServer = null
        try {
            defaultNetworkMonitor?.stop()
        } catch (_: Exception) {
        }
        defaultNetworkMonitor = null
        try {
            tunFd?.close()
        } catch (_: Exception) {
        }
        tunFd = null
        VpnController.onDisconnected()
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        stopSelf()
    }

    override fun onRevoke() {
        shutdown()
    }

    override fun onDestroy() {
        shutdown()
        scope.cancel()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- PlatformInterface

    override fun openTun(options: TunOptions): Int {
        val builder = Builder()
            .setSession("KLVPN")
            .setMtu(options.mtu)

        val inet4 = options.inet4Address
        while (inet4.hasNext()) {
            val prefix = inet4.next()
            builder.addAddress(InetAddress.getByName(prefix.address()), prefix.prefix())
        }
        val inet6 = options.inet6Address
        while (inet6.hasNext()) {
            val prefix = inet6.next()
            builder.addAddress(InetAddress.getByName(prefix.address()), prefix.prefix())
        }

        if (options.autoRoute) {
            builder.addRoute("0.0.0.0", 0)
            builder.addRoute("::", 0)
        } else {
            val route4 = options.inet4RouteAddress
            while (route4.hasNext()) {
                val prefix = route4.next()
                builder.addRoute(InetAddress.getByName(prefix.address()), prefix.prefix())
            }
            val route6 = options.inet6RouteAddress
            while (route6.hasNext()) {
                val prefix = route6.next()
                builder.addRoute(InetAddress.getByName(prefix.address()), prefix.prefix())
            }
        }

        try {
            val dns = options.dnsServerAddress.value
            if (!dns.isNullOrEmpty()) builder.addDnsServer(dns) else builder.addDnsServer("1.1.1.1")
        } catch (_: Exception) {
            builder.addDnsServer("1.1.1.1")
        }

        val pfd = builder.establish() ?: throw IllegalStateException("VPN permission denied")
        tunFd = pfd
        return pfd.fd
    }

    override fun usePlatformAutoDetectInterfaceControl(): Boolean = true

    override fun autoDetectInterfaceControl(fd: Int) {
        protect(fd)
    }

    override fun findConnectionOwner(
        protocol: Int,
        sourceAddress: String,
        sourcePort: Int,
        destinationAddress: String,
        destinationPort: Int
    ): ConnectionOwner {
        val owner = ConnectionOwner()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val cm = getSystemService(ConnectivityManager::class.java)
                val uid = cm.getConnectionOwnerUid(
                    protocol,
                    InetSocketAddress(sourceAddress, sourcePort),
                    InetSocketAddress(destinationAddress, destinationPort)
                )
                owner.userId = uid
                if (uid > 0) {
                    val packages = packageManager.getPackagesForUid(uid)?.toList().orEmpty()
                    if (packages.isNotEmpty()) {
                        owner.setAndroidPackageNames(object : StringIterator {
                            private val iter = packages.iterator()
                            override fun hasNext(): Boolean = iter.hasNext()
                            override fun next(): String = iter.next()
                            override fun len(): Int = packages.size
                        })
                    }
                }
            } catch (_: Exception) {
            }
        }
        return owner
    }

    override fun clearDNSCache() {
    }

    override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        defaultNetworkMonitor?.stop()
        defaultNetworkMonitor = null
    }

    override fun startDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        val cm = getSystemService(ConnectivityManager::class.java)
        val monitor = DefaultNetworkMonitor(cm)
        monitor.onNetworkChanged = {
            try {
                commandServer?.resetNetwork()
            } catch (_: Exception) {
            }
        }
        defaultNetworkMonitor = monitor
        monitor.start(listener)
    }

    override fun getInterfaces(): NetworkInterfaceIterator {
        val cm = getSystemService(ConnectivityManager::class.java)
        val networks = cm.allNetworks
        val javaInterfaces = java.net.NetworkInterface.getNetworkInterfaces()?.toList() ?: emptyList()
        val result = ArrayList<io.nekohasekai.libbox.NetworkInterface>()

        for (network in networks) {
            val linkProps = cm.getLinkProperties(network) ?: continue
            val caps = cm.getNetworkCapabilities(network) ?: continue
            val ifName = linkProps.interfaceName ?: continue
            val javaIf = javaInterfaces.find { it.name == ifName } ?: continue

            val boxIf = io.nekohasekai.libbox.NetworkInterface()
            boxIf.name = ifName
            boxIf.index = javaIf.index
            try {
                boxIf.mtu = javaIf.mtu
            } catch (_: Exception) {
            }
            boxIf.type = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Libbox.InterfaceTypeWIFI
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Libbox.InterfaceTypeCellular
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Libbox.InterfaceTypeEthernet
                else -> Libbox.InterfaceTypeOther
            }

            val dnsAddrs = linkProps.dnsServers.mapNotNull { it.hostAddress }
            boxIf.dnsServer = object : StringIterator {
                private val iter = dnsAddrs.iterator()
                override fun hasNext(): Boolean = iter.hasNext()
                override fun next(): String = iter.next()
                override fun len(): Int = dnsAddrs.size
            }

            val addrs = linkProps.linkAddresses.mapNotNull { la ->
                val addr = la.address?.hostAddress ?: return@mapNotNull null
                "$addr/${la.prefixLength}"
            }
            boxIf.addresses = object : StringIterator {
                private val iter = addrs.iterator()
                override fun hasNext(): Boolean = iter.hasNext()
                override fun next(): String = iter.next()
                override fun len(): Int = addrs.size
            }

            result.add(boxIf)
        }

        return object : NetworkInterfaceIterator {
            private val iter = result.iterator()
            override fun hasNext(): Boolean = iter.hasNext()
            override fun next(): io.nekohasekai.libbox.NetworkInterface = iter.next()
        }
    }

    override fun includeAllNetworks(): Boolean = false

    override fun localDNSTransport(): LocalDNSTransport? = null

    override fun readWIFIState(): WIFIState = WIFIState("", "")

    override fun sendNotification(notification: LibboxNotification) {
    }

    override fun systemCertificates(): StringIterator? = null

    override fun underNetworkExtension(): Boolean = false

    override fun useProcFS(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q

    // ---------------------------------------------------------------- CommandServerHandler

    override fun getSystemProxyStatus(): SystemProxyStatus? = null

    override fun serviceReload() {
    }

    override fun serviceStop() {
        shutdown()
    }

    override fun setSystemProxyEnabled(enabled: Boolean) {
    }

    override fun writeDebugMessage(message: String) {
        Log.d("sing-box", message)
    }
}

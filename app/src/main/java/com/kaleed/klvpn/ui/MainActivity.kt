package com.kaleed.klvpn.ui

import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kaleed.klvpn.data.Ping
import com.kaleed.klvpn.data.Server
import com.kaleed.klvpn.data.ServerRepository
import com.kaleed.klvpn.data.ServerStore
import com.kaleed.klvpn.vpn.VpnController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private var pending: Server? = null

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val s = pending
        pending = null
        if (result.resultCode == RESULT_OK && s != null) {
            VpnController.start(this, s)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            KLVpnTheme {
                AppRoot(onConnect = { server -> requestConnect(server) })
            }
        }
    }

    private fun requestConnect(server: Server) {
        val intent = VpnService.prepare(this)
        if (intent != null) {
            pending = server
            vpnPermissionLauncher.launch(intent)
        } else {
            VpnController.start(this, server)
        }
    }
}

@Composable
fun AppRoot(onConnect: (Server) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { ServerStore(context) }

    val servers = remember { mutableStateListOf<Server>() }
    val saved = remember { mutableStateListOf<Server>() }
    val pings = remember { mutableStateMapOf<String, Int?>() }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    var info by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }

    val vpnState by VpnController.state.collectAsStateWithLifecycle()
    val activeId by VpnController.serverId.collectAsStateWithLifecycle()
    val error by VpnController.error.collectAsStateWithLifecycle()
    val exitIp by VpnController.exitIp.collectAsStateWithLifecycle()

    val selected: Server? = servers.firstOrNull { it.id == selectedId }
        ?: saved.firstOrNull { it.id == selectedId }
        ?: saved.firstOrNull()
        ?: servers.firstOrNull()

    suspend fun pingAll(list: List<Server>) {
        val sem = Semaphore(16)
        coroutineScope {
            list.take(120).forEach { s ->
                launch {
                    sem.withPermit {
                        val p = Ping.ping(s.host, s.port)
                        withContext(Dispatchers.Main) { pings[s.id] = p }
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        val local = ServerRepository.loadLocal(context)
        servers.clear()
        servers.addAll(local)
        saved.clear()
        saved.addAll(store.loadSaved())
        selectedId = store.lastConnectedId?.takeIf { id -> local.any { it.id == id } }
            ?: saved.firstOrNull()?.id
            ?: local.firstOrNull()?.id
        loading = false
        info = "${local.size} servers"
        pingAll(local)

        val remote = ServerRepository.fetchRemote()
        if (remote != null && remote.isNotEmpty()) {
            servers.clear()
            servers.addAll(remote)
            store.saveCache(remote)
            info = "Updated · ${remote.size} servers"
            if (selectedId == null) selectedId = remote.firstOrNull()?.id
            pingAll(remote)
        }
    }

    var autoTries by remember { mutableIntStateOf(0) }
    var autoIds by remember { mutableStateOf(setOf<String>()) }

    LaunchedEffect(vpnState, error) {
        if (vpnState == VpnController.State.CONNECTED) {
            autoTries = 0
            autoIds = emptySet()
        }
        if (vpnState == VpnController.State.DISCONNECTED && error != null && autoTries < 3) {
            val next = servers
                .filter { it.id !in autoIds && it.id != selectedId }
                .sortedWith(compareBy({ pings[it.id] == null }, { pings[it.id] ?: Int.MAX_VALUE }))
                .firstOrNull()
            if (next != null) {
                autoTries += 1
                autoIds = autoIds + next.id
                selectedId = next.id
                onConnect(next)
            }
        }
    }

    LaunchedEffect(vpnState) {
        if (vpnState == VpnController.State.CONNECTED) {
            val id = activeId ?: return@LaunchedEffect
            val s = servers.firstOrNull { it.id == id } ?: saved.firstOrNull { it.id == id } ?: return@LaunchedEffect
            val updated = store.rememberConnected(s, saved.toList())
            saved.clear()
            saved.addAll(updated)
        }
    }

    Scaffold(
        containerColor = Bg,
        bottomBar = {
            NavigationBar(containerColor = SurfaceColor) {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                    label = { Text("Connect") }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Filled.List, contentDescription = null) },
                    label = { Text("Servers") }
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = { Icon(Icons.Filled.Star, contentDescription = null) },
                    label = { Text("Saved") }
                )
                NavigationBarItem(
                    selected = tab == 3,
                    onClick = { tab = 3 },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text("Settings") }
                )
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> ConnectTab(
                    state = vpnState,
                    selected = selected,
                    ping = selected?.let { pings[it.id] },
                    exitIp = exitIp,
                    error = error,
                    loading = loading,
                    onToggle = {
                        if (vpnState == VpnController.State.CONNECTED || vpnState == VpnController.State.CONNECTING) {
                            VpnController.stop(context)
                        } else {
                            selected?.let(onConnect)
                        }
                    },
                    onPickServer = { tab = 1 }
                )

                1 -> ServersTab(
                    servers = servers,
                    pings = pings,
                    selectedId = selected?.id,
                    query = query,
                    onQuery = { query = it },
                    refreshing = refreshing,
                    onRefresh = {
                        if (!refreshing) {
                            refreshing = true
                            scope.launch {
                                val remote = ServerRepository.fetchRemote()
                                if (remote != null && remote.isNotEmpty()) {
                                    servers.clear()
                                    servers.addAll(remote)
                                    store.saveCache(remote)
                                    info = "Updated · ${remote.size} servers"
                                    pingAll(remote)
                                } else {
                                    info = "Update failed — using cached list"
                                }
                                refreshing = false
                            }
                        }
                    },
                    onPick = { s ->
                        selectedId = s.id
                        if (vpnState == VpnController.State.CONNECTED) VpnController.stop(context)
                        onConnect(s)
                    }
                )

                2 -> SavedTab(
                    saved = saved,
                    activeId = activeId,
                    state = vpnState,
                    onPick = { s ->
                        selectedId = s.id
                        if (vpnState == VpnController.State.CONNECTED) VpnController.stop(context)
                        onConnect(s)
                    },
                    onDelete = { s ->
                        val updated = store.forget(s.id, saved.toList())
                        saved.clear()
                        saved.addAll(updated)
                    }
                )

                3 -> SettingsTab(info = info, error = error, serverCount = servers.size)
            }
        }
    }
}

@Composable
fun ConnectTab(
    state: VpnController.State,
    selected: Server?,
    ping: Int?,
    exitIp: String?,
    error: String?,
    loading: Boolean,
    onToggle: () -> Unit,
    onPickServer: () -> Unit,
) {
    val connected = state == VpnController.State.CONNECTED
    val connecting = state == VpnController.State.CONNECTING

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = when {
                connected -> "CONNECTED"
                connecting -> "CONNECTING…"
                else -> "NOT CONNECTED"
            },
            color = if (connected) Accent else TextDim,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(28.dp))

        Box(
            modifier = Modifier
                .size(200.dp)
                .clip(CircleShape)
                .background(if (connected) Accent else SurfaceVariantColor)
                .clickable { onToggle() },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = if (connected) Icons.Filled.Check else Icons.Filled.Lock,
                    contentDescription = null,
                    tint = if (connected) Color(0xFF00210F) else TextMain,
                    modifier = Modifier.size(64.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = when {
                        connected -> "TAP TO STOP"
                        connecting -> "TAP TO CANCEL"
                        else -> "TAP TO CONNECT"
                    },
                    color = if (connected) Color(0xFF00210F) else TextMain,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(Modifier.height(28.dp))

        if (selected != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceColor)
                    .clickable { onPickServer() }
                    .padding(16.dp)
            ) {
                Text("SERVER", color = TextDim, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                Text(selected.type.uppercase(), color = Accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    "${selected.host}:${selected.port}",
                    color = TextMain,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    ping?.let { "ping $it ms" } ?: "ping —",
                    color = TextDim,
                    fontSize = 12.sp
                )
            }
        } else if (loading) {
            Text("Loading servers…", color = TextDim)
        }

        if (connected && exitIp != null) {
            Spacer(Modifier.height(8.dp))
            Text("exit IP $exitIp", color = TextDim, fontSize = 12.sp)
        }

        if (error != null) {
            Spacer(Modifier.height(16.dp))
            Text(error, color = Color(0xFFFF6B6B), fontSize = 12.sp)
        }
    }
}

@Composable
fun ServersTab(
    servers: List<Server>,
    pings: Map<String, Int?>,
    selectedId: String?,
    query: String,
    onQuery: (String) -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onPick: (Server) -> Unit,
) {
    val filtered = servers.filter {
        query.isBlank() ||
            it.host.contains(query, true) ||
            it.type.contains(query, true) ||
            it.id.contains(query, true)
    }
    val sorted = filtered.sortedWith(
        compareBy({ pings[it.id] == null }, { pings[it.id] ?: Int.MAX_VALUE })
    )

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                modifier = Modifier.weight(1f),
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Search host or type") }
            )
            IconButton(onClick = onRefresh) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Refresh",
                    tint = if (refreshing) TextDim else Accent
                )
            }
        }
        Text(
            text = "${filtered.size} servers",
            color = TextDim,
            fontSize = 12.sp,
            modifier = Modifier.padding(start = 20.dp, top = 4.dp, bottom = 4.dp)
        )

        LazyColumn(Modifier.fillMaxSize()) {
            items(sorted.take(300), key = { it.id }) { s ->
                ServerRow(
                    server = s,
                    ping = pings[s.id],
                    active = s.id == selectedId,
                    onClick = { onPick(s) }
                )
            }
        }
    }
}

@Composable
fun ServerRow(server: Server, ping: Int?, active: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) SurfaceVariantColor else SurfaceColor)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = server.type.uppercase(),
                color = Accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${server.host}:${server.port}",
                color = TextMain,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = ping?.let { "$it ms" } ?: "—",
            color = when {
                ping == null -> TextDim
                ping < 200 -> Accent
                else -> Color(0xFFFFC857)
            },
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun SavedTab(
    saved: List<Server>,
    activeId: String?,
    state: VpnController.State,
    onPick: (Server) -> Unit,
    onDelete: (Server) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Text(
            text = "Saved servers",
            color = TextMain,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 8.dp)
        )
        if (saved.isEmpty()) {
            Text(
                text = "Nothing saved yet. Connect to a server once and it will appear here.",
                color = TextDim,
                fontSize = 13.sp,
                modifier = Modifier.padding(20.dp)
            )
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(saved, key = { it.id }) { s ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (s.id == activeId) SurfaceVariantColor else SurfaceColor)
                            .clickable { onPick(s) }
                            .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = s.type.uppercase(),
                                color = Accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${s.host}:${s.port}",
                                color = TextMain,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (s.id == activeId && state == VpnController.State.CONNECTED) {
                            Text("active", color = Accent, fontSize = 11.sp)
                            Spacer(Modifier.width(8.dp))
                        }
                        IconButton(onClick = { onDelete(s) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = TextDim)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsTab(info: String, error: String?, serverCount: Int) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("KLVPN", color = Accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text("Free VPN client · sing-box core", color = TextDim, fontSize = 13.sp)
        Spacer(Modifier.height(20.dp))

        Text("Status", color = TextDim, fontSize = 12.sp)
        Text(info.ifBlank { "—" }, color = TextMain, fontSize = 14.sp)
        Text("$serverCount servers loaded", color = TextMain, fontSize = 14.sp)

        if (error != null) {
            Spacer(Modifier.height(16.dp))
            Text("Last error", color = TextDim, fontSize = 12.sp)
            Text(error, color = Color(0xFFFF6B6B), fontSize = 13.sp)
        }

        Spacer(Modifier.height(24.dp))
        Text(
            "Servers come from public free lists. They are run by volunteers and unknown operators — do not use them for banking or anything sensitive.",
            color = TextDim,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Source: github.com/Au1rxx/free-vpn-subscriptions (hourly refresh). Seed list is bundled in the APK so the app works on first launch.",
            color = TextDim,
            fontSize = 12.sp
        )
    }
}

package app.wifianalyzer.ui

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.wifianalyzer.core.*
import java.net.Inet4Address
import java.net.Inet6Address
import kotlinx.coroutines.*

private data class Snapshot(val status: NetStatus, val details: String = "")

private fun readState(cm: ConnectivityManager): Snapshot {
    val net = cm.activeNetwork ?: return Snapshot(NetStatus.OFFLINE)
    val caps = cm.getNetworkCapabilities(net) ?: return Snapshot(NetStatus.CHANGING)
    val link = cm.getLinkProperties(net)
    val status = classifyNetwork(
        vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
        wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
        mobile = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
        portal = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL),
        validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
        internet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    )
    if (cm.activeNetwork != net) return Snapshot(NetStatus.CHANGING)
    if (link == null) return Snapshot(status)
    val routes = link.routes.filter { it.isDefaultRoute }
    val protocols = listOfNotNull(
        "IPv4".takeIf { routes.any { r -> r.destination.address is Inet4Address } },
        "IPv6".takeIf { routes.any { r -> r.destination.address is Inet6Address } },
    )
    val dns = if (Build.VERSION.SDK_INT >= 28) {
        if (link.isPrivateDnsActive) " · Privates DNS aktiv" else " · Privates DNS inaktiv"
    } else ""
    return Snapshot(status, "Standardrouten: " + protocols.joinToString(" + ").ifEmpty { "keine gemeldet" } +
        "\nDNS-Server: ${link.dnsServers.size}$dns")
}

@Composable
internal fun NetworkStatusCard() {
    val cm = LocalContext.current.getSystemService(ConnectivityManager::class.java) ?: return
    val owner = LocalLifecycleOwner.current
    var state by remember { mutableStateOf(Snapshot(NetStatus.CHANGING)) }
    LaunchedEffect(cm, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                state = withContext(Dispatchers.IO) {
                    try { readState(cm) } catch (_: SecurityException) { Snapshot(NetStatus.BLOCKED) }
                }
                delay(3000L)
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = colors.secondaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Netzwerkdiagnose · Standardnetz", style = MaterialTheme.typography.labelLarge)
            Text(state.status.title, style = MaterialTheme.typography.titleLarge)
            Text(state.status.hint)
            if (state.details.isNotEmpty()) Text(state.details, style = MaterialTheme.typography.bodyMedium)
            Text("Android-Status alle 3 Sekunden · keine eigenen Testanfragen",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

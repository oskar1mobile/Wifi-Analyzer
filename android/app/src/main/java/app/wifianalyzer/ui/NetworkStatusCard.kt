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
        "\nDNS-Server: ${link.dnsServers.size}$dns" + link.dnsServers.mapNotNull { it.hostAddress }.joinToString("\n", prefix = "\n").trimEnd() + "\nVPN im Standardnetz: " + if (status == NetStatus.VPN) "aktiv" else "inaktiv")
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
    RadioDetails()
}

@Suppress("DEPRECATION")
private fun standard(wifi: android.net.wifi.WifiManager?): String? {
    if (Build.VERSION.SDK_INT < 30) return null
    val info = wifi?.connectionInfo ?: return null
    if (info.networkId < 0 && info.rssi <= -127) return null
    return when (info.wifiStandard) {
        android.net.wifi.ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4 · 802.11n"
        android.net.wifi.ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5 · 802.11ac"
        android.net.wifi.ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6 · 802.11ax"
        android.net.wifi.ScanResult.WIFI_STANDARD_11BE -> "Wi-Fi 7 · 802.11be"
        android.net.wifi.ScanResult.WIFI_STANDARD_LEGACY -> "802.11a/b/g"
        else -> null
    }
}

private fun cellular(tm: android.telephony.TelephonyManager?): Pair<String,Int>? {
    if (Build.VERSION.SDK_INT < 29) return null
    val signals = tm?.signalStrength?.cellSignalStrengths ?: return null
    val nr = signals.filterIsInstance<android.telephony.CellSignalStrengthNr>()
        .firstOrNull { it.ssRsrp in -156..-31 }
    if (nr != null) return "5G NR · SS-RSRP" to nr.ssRsrp
    val lte = signals.filterIsInstance<android.telephony.CellSignalStrengthLte>()
        .firstOrNull { it.rsrp in -140..-43 }
    return lte?.let { "4G LTE · RSRP" to it.rsrp }
}

@Composable
private fun RadioDetails() {
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    var wifi by remember { mutableStateOf<String?>(null) }
    var mobile by remember { mutableStateOf(SignalWindow()) }
    LaunchedEffect(owner, context) {
        val wm = context.getSystemService(android.net.wifi.WifiManager::class.java)
        val tm = context.getSystemService(android.telephony.TelephonyManager::class.java)
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            mobile = SignalWindow()
            while (isActive) {
                val (name, sample) = withContext(Dispatchers.IO) {
                    runCatching { standard(wm) }.getOrNull() to runCatching { cellular(tm) }.getOrNull()
                }
                wifi = name
                mobile = sample?.let { mobile.mobileSample(it.first, it.second, android.os.SystemClock.elapsedRealtime()) }
                    ?: SignalWindow()
                delay(2000)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("WLAN-Standard: " + (wifi ?: "nicht gemeldet"), style = MaterialTheme.typography.bodyMedium)
        if (mobile.points.isEmpty()) Text("Kein LTE- oder 5G-Messwert von Android verfügbar.",
            style = MaterialTheme.typography.bodySmall)
        else {
            SignalCard(mobile, mobile.ap)
            Text("Mobilfunksignal der Standard-SIM. Der Messwert sagt nichts über den aktiven Datenweg aus.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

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
    val wifi = LocalContext.current.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
    val owner = LocalLifecycleOwner.current
    var state by remember { mutableStateOf(Snapshot(NetStatus.CHANGING)) }
    LaunchedEffect(cm, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                state = withContext(Dispatchers.IO) {
                    try { val result = readState(cm)
                        val name = runCatching { standard(wifi) }.getOrNull() ?: "nicht gemeldet"
                        result.copy(details = result.details + "\nWLAN-Standard: " + name) } catch (_: SecurityException) { Snapshot(NetStatus.BLOCKED) }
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

@Suppress("DEPRECATION")
private fun standard(wifi: android.net.wifi.WifiManager?): String? {
    if (Build.VERSION.SDK_INT < 30) return null
    val info = wifi?.connectionInfo ?: return null
    if (info.rssi <= -127) return null
    return when (info.wifiStandard) {
        android.net.wifi.ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4 · 802.11n"
        android.net.wifi.ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5 · 802.11ac"
        android.net.wifi.ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6 · 802.11ax"
        android.net.wifi.ScanResult.WIFI_STANDARD_11BE -> "Wi-Fi 7 · 802.11be"
        android.net.wifi.ScanResult.WIFI_STANDARD_LEGACY -> "802.11a/b/g"
        else -> null
    }
}

private data class Radio(val name: String, val power: Int, val quality: Int, val noise: Int, val nr: Boolean)

private fun cellular(tm: android.telephony.TelephonyManager?): List<Radio> {
    if (Build.VERSION.SDK_INT < 29) return emptyList()
    val signals = tm?.signalStrength?.cellSignalStrengths ?: return emptyList()
    return signals.mapNotNull {
        when (it) {
            is android.telephony.CellSignalStrengthNr -> if (it.ssRsrp in -156..-31)
                Radio("5G NR", it.ssRsrp, it.ssRsrq, it.ssSinr, true) else null
            is android.telephony.CellSignalStrengthLte -> if (it.rsrp in -140..-43)
                Radio("4G LTE", it.rsrp, it.rsrq, it.rssnr, false) else null
            else -> null
        }
    }.distinctBy { it.name }
}

@Composable
internal fun MobileScreen() {
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    var operator by remember { mutableStateOf("") }
    var samples by remember { mutableStateOf<List<Pair<Radio,SignalWindow>>>(emptyList()) }
    LaunchedEffect(owner, context) {
        val tm = context.getSystemService(android.telephony.TelephonyManager::class.java)
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            samples = emptyList()
            while (isActive) {
                val (name, radios) = withContext(Dispatchers.IO) {
                    runCatching { tm?.networkOperatorName }.getOrNull().orEmpty() to
                        runCatching { cellular(tm) }.getOrDefault(emptyList())
                }
                val time = android.os.SystemClock.elapsedRealtime()
                val previous = if (operator == name) samples.associate { it.first.name to it.second } else emptyMap()
                operator = name
                samples = radios.map { r ->
                    r to (previous[r.name] ?: SignalWindow()).mobileSample(r.name, r.power, time)
                }
                delay(2000)
            }
        }
    }
    androidx.compose.foundation.lazy.LazyColumn(contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Mobilfunk", style = MaterialTheme.typography.headlineMedium)
            Text("Netzbetreiber · " + operator.ifBlank { "nicht gemeldet" }, style = MaterialTheme.typography.titleMedium)
            Text("Standard-SIM · Live-Werte von Android, unabhängig vom WLAN-Scan. Der aktive Datenweg kann abweichen.",
                style = MaterialTheme.typography.bodySmall)
        }
        if (samples.isEmpty()) item {
            Text(if (Build.VERSION.SDK_INT < 29) "Diese Anzeige benötigt Android 10 oder neuer."
                else "Android meldet gerade keine LTE- oder 5G-Signalstärke.")
        }
        samples.forEach { (r,w) ->
            item(key = r.name) {
                val prefix = if (r.nr) "SS-" else ""
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SignalCard(w, r.name + " · " + prefix + "RSRP", true)
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(r.name + " · Signalqualität", style = MaterialTheme.typography.titleMedium)
                            Text(prefix + "RSRQ  ·  " + radioDb(r.quality, if (r.nr) -43..20 else -34..3))
                            Text((if (r.nr) "SS-SINR" else "RSSNR") + "  ·  " +
                                radioDb(r.noise, if (r.nr) -23..40 else -20..30))
                            Text("RSRP beschreibt die Signalstärke, RSRQ die Qualität. Ein höherer Rauschabstand ist günstiger.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

package app.wifianalyzer.ui

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.system.ErrnoException
import android.system.OsConstants
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.wifianalyzer.core.latencySummary
import java.io.IOException
import java.net.*
import kotlinx.coroutines.*

private fun probe(network: Network, address: InetAddress): Long? {
    return try {
        network.socketFactory.createSocket().use { socket ->
            val start = System.nanoTime()
            try {
                socket.connect(InetSocketAddress(address, 443), 1500)
            } catch (e: ConnectException) {
                // A TCP reset also gives a round-trip time, even without a web interface.
                if ((e.cause as? ErrnoException)?.errno != OsConstants.ECONNREFUSED) throw e
            }
            (System.nanoTime() - start) / 1_000_000
        }
    } catch (_: IOException) { null }
}

private suspend fun measure(cm: ConnectivityManager, external: Boolean): String {
    val net = cm.activeNetwork
    if (net == null || cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true ||
        cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true)
        return "Für den Test muss WLAN die aktive Verbindung sein. Bei aktivem VPN pausiert der Test."
    val gateway = cm.getLinkProperties(net)?.routes?.firstOrNull {
        it.isDefaultRoute && it.gateway is Inet4Address && it.gateway?.isAnyLocalAddress == false
    }?.gateway
    suspend fun series(ip: InetAddress): String {
        val samples = mutableListOf<Long?>()
        repeat(3) {
            currentCoroutineContext().ensureActive()
            if (cm.activeNetwork != net) return "Netz gewechselt"
            samples.add(probe(net, ip))
            if (it < 2) delay(250)
        }
        return latencySummary(samples)
    }
    val router = gateway?.let { series(it) } ?: "Kein IPv4-Gateway"
    val internet = if (external) series(InetAddress.getByAddress(byteArrayOf(1,1,1,1))) else null
    if (cm.activeNetwork != net) return "Netz gewechselt. Bitte erneut messen."
    return "Router · $router" + (internet?.let { "\nInternet · $it" } ?: "")
}

@Composable
internal fun LatencyCard() {
    val cm = LocalContext.current.getSystemService(ConnectivityManager::class.java) ?: return
    val owner = LocalLifecycleOwner.current
    var external by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    if (running) LaunchedEffect(owner, cm) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                result = withContext(Dispatchers.IO) { measure(cm, external) }
            } catch (_: SecurityException) {
                result = "Android hat den Netzwerkzugriff gesperrt."
            } finally {
                running = false
            }
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Verbindungstest", style = MaterialTheme.typography.titleMedium)
            Text("Je 3 TCP-Versuche auf Port 443. Auch eine direkte Ablehnung zählt als Antwort. Ein Timeout kann durch einen Filter entstehen.",
                style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Switch(checked = external, enabled = !running, onCheckedChange = { external = it; result = "" })
                Spacer(Modifier.width(10.dp))
                Text("Internet mittesten\nCloudflare · 1.1.1.1")
            }
            if (external) Text("Cloudflare sieht dabei deine öffentliche IP-Adresse. Es werden keine WLAN-Scans übertragen.",
                style = MaterialTheme.typography.bodySmall)
            if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (result.isNotEmpty()) Text(result, style = MaterialTheme.typography.bodyLarge)
            Button(enabled = !running, onClick = { result = ""; running = true }) {
                Text(if (running) "Messung läuft …" else if (external) "Beide Ziele testen" else "Router testen")
            }
        }
    }
}

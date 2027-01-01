package app.wifianalyzer.ui

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.wifianalyzer.core.megabits
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*

private fun activeWifi(cm: ConnectivityManager): Network? {
    val net = cm.activeNetwork ?: return null
    val caps = cm.getNetworkCapabilities(net) ?: return null
    return net.takeIf { caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) }
}

private suspend fun measure(cm: ConnectivityManager, net: Network, upload: Boolean): String = withContext(Dispatchers.IO) {
    val bytes = if (upload) 1000000 else 4000000
    val endpoint = if (upload) "__up" else "__down?bytes=$bytes"
    val conn = net.openConnection(URL("https://speed.cloudflare.com/$endpoint")) as HttpsURLConnection
    val buffer = ByteArray(32768)
    try {
        conn.useCaches = false
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 7000
        conn.readTimeout = 10000
        conn.setRequestProperty("Accept-Encoding", "identity")
        val start = SystemClock.elapsedRealtime()
        var left = bytes
        fun checkState() {
            ensureActive()
            check(SystemClock.elapsedRealtime() - start < 30000)
        }
        check(activeWifi(cm) == net)
        if (upload) {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type","application/octet-stream")
            conn.setFixedLengthStreamingMode(bytes)
            conn.outputStream.use { out ->
                while (left > 0) {
                    checkState()
                    val n = minOf(left,buffer.size)
                    out.write(buffer,0,n)
                    left -= n
                }
            }
        }
        check(conn.responseCode in 200..299)
        if (!upload) conn.inputStream.use { input ->
            while (left > 0) {
                checkState()
                val n = input.read(buffer,0,minOf(left,buffer.size))
                check(n > 0)
                left -= n
            }
        }
        val elapsed = SystemClock.elapsedRealtime() - start
        check(activeWifi(cm) == net)
        "%.1f Mbit/s".format(megabits(bytes,elapsed))
    } finally { conn.disconnect() }
}

@Composable
internal fun SpeedCard() {
    val cm = LocalContext.current.getSystemService(ConnectivityManager::class.java) ?: return
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var status by remember { mutableStateOf("") }
    LifecycleResumeEffect(Unit) {
        onPauseOrDispose { job?.cancel() }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("WLAN-Speedtest", style = MaterialTheme.typography.titleLarge)
            Text("Cloudflare erhält deine öffentliche IP-Adresse. 4 MB Download und 1 MB Upload mit Testdaten. Auch ein Hotspot kann Datenvolumen kosten.",
                style = MaterialTheme.typography.bodyMedium)
            Text("Kurztest inklusive Verbindungsaufbau. Schnelle Anschlüsse können höhere Spitzenwerte erreichen.",
                style = MaterialTheme.typography.bodySmall)
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.titleMedium)
            if (job == null) Button(onClick = {
                job = scope.launch(start = CoroutineStart.LAZY) {
                    var result = ""
                    try {
                        val net = activeWifi(cm)
                        if (net == null) status = "WLAN mit bestätigtem Internetzugang ohne VPN erforderlich."
                        else {
                            status = "Download läuft …"
                            result = "Download: " + measure(cm,net,false) + "\n"
                            status = result + "Upload läuft …"
                            status = result + "Upload: " + measure(cm,net,true)
                        }
                    } catch (e: CancellationException) {
                        status = "Test abgebrochen."
                        throw e
                    } catch (_: Exception) {
                        status = result + "Messung fehlgeschlagen. Prüfe WLAN und Erreichbarkeit von Cloudflare."
                    } finally { job = null }
                }
                job?.start()
            }) { Text("Speedtest starten") }
            else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                TextButton(onClick = { job?.cancel() }) { Text("Abbrechen") }
            }
        }
    }
}

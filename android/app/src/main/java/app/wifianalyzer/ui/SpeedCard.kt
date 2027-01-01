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

private suspend fun measure(cm: ConnectivityManager, net: Network, upload: Boolean, size: Int): String = withContext(Dispatchers.IO) {
    val bytes = (if (upload) 1000000 else 4000000) * size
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
    val prefs = LocalContext.current.getSharedPreferences("nexa", 0)
    var size by remember { mutableStateOf(prefs.getInt("size",1)) }
    var job by remember { mutableStateOf<Job?>(null) }
    var status by remember { mutableStateOf("") }
    LifecycleResumeEffect(Unit) {
        onPauseOrDispose { job?.cancel() }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("WLAN-Speedtest", style = MaterialTheme.typography.titleLarge)
            Text("Cloudflare erhält deine öffentliche IP-Adresse. ${size * 4} MB Download und $size MB Upload mit Testdaten. Auch ein Hotspot kann Datenvolumen kosten.",
                style = MaterialTheme.typography.bodyMedium)
            Sizes(size, job == null) { size = it }
            Text("Test inklusive Verbindungsaufbau. Schnelle Anschlüsse können höhere Spitzenwerte erreichen.",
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
                            result = "Download: " + measure(cm,net,false,size) + "\n"
                            status = result + "Upload läuft …"
                            val up = measure(cm,net,true,size)
                            status = result + "Upload: " + up
                            if (prefs.getBoolean("save",false)) {
                                val date = java.text.SimpleDateFormat("dd.MM.yyyy · HH:mm", java.util.Locale.GERMANY).format(java.util.Date())
                                val line = "$date · ${size * 5} MB  |  ↓ " + result.substringAfter(": ").trim() + "  ↑ " + up
                                val history = app.wifianalyzer.core.withResult(prefs.getString("history","").orEmpty(),line)
                                prefs.edit().putString("history",history).apply()
                            }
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

@Composable
private fun Sizes(size: Int, enabled: Boolean, change: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (n in listOf(1,4,10)) FilterChip(selected = size == n, onClick = { change(n) },
            enabled = enabled, label = { Text("${n * 5} MB") })
    }
}

@Composable
internal fun SettingsScreen(auto: Boolean, allowed: Boolean, update: (Boolean) -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("nexa",0)
    var save by remember { mutableStateOf(prefs.getBoolean("save",false)) }
    var size by remember { mutableStateOf(prefs.getInt("size",1)) }
    var history by remember { mutableStateOf(prefs.getString("history","").orEmpty()) }
    var confirm by remember { mutableStateOf(false) }
    androidx.compose.foundation.lazy.LazyColumn(contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Einstellungen", style = MaterialTheme.typography.headlineMedium) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("WLAN alle 30 s scannen", Modifier.weight(1f))
                        Switch(checked = auto, enabled = allowed, onCheckedChange = update)
                    }
                    if (!allowed) Text("Standortzugriff für WLAN-Scans erforderlich.", style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    Text("Speedtest · Standardgröße", style = MaterialTheme.typography.titleMedium)
                    Sizes(size, true) { size = it; prefs.edit().putInt("size",it).apply() }
                    Text("${size*4} MB Download und $size MB Upload plus Protokolldaten.",
                        style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("Verlauf speichern", Modifier.weight(1f))
                        Switch(checked = save, onCheckedChange = {
                            save = it
                            prefs.edit().putBoolean("save",it).apply()
                        })
                    }
                    Text("Bis zu 20 erfolgreiche Tests auf diesem Gerät. Gespeichert werden Zeitpunkt, Testgröße und Geschwindigkeit. Ausschalten behält vorhandene Einträge.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { Text("Speedtest-Verlauf", style = MaterialTheme.typography.titleLarge) }
        if (history.isBlank()) item { Text("Noch keine gespeicherten Tests.") }
        else {
            item { OutlinedButton(onClick = { confirm = true }) { Text("Verlauf löschen") } }
            history.lines().forEach { line ->
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(line.substringBefore("  |  "), style = MaterialTheme.typography.labelLarge)
                            Text(line.substringAfter("  |  "), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
        item { Text("Nexa Analyzer · 0.7.0 Beta", style = MaterialTheme.typography.bodySmall) }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Alle gespeicherten Tests löschen?") },
        confirmButton = { TextButton(onClick = {
            prefs.edit().remove("history").apply()
            history = ""
            confirm = false
        }) { Text("Löschen") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Abbrechen") } })
}

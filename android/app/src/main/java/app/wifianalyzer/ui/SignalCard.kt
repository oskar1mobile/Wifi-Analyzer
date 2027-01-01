package app.wifianalyzer.ui

import android.annotation.SuppressLint
import android.net.wifi.WifiManager
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.wifianalyzer.core.SignalWindow
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
@Composable
internal fun rememberSignalWindow(): SignalWindow {
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    var window by remember { mutableStateOf(SignalWindow()) }
    LaunchedEffect(owner, context) {
        val wifi = context.getSystemService(WifiManager::class.java) ?: return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            window = SignalWindow()
            while (isActive) {
                val info = try { wifi.connectionInfo } catch (_: SecurityException) { null }
                window = if (info == null) SignalWindow() else
                    window.sample(info.bssid, info.frequency, info.rssi, SystemClock.elapsedRealtime())
                delay(2000L)
            }
        }
    }
    return window
}

@Composable
internal fun SignalCard(window: SignalWindow, label: String = "Live-Signal", mobile: Boolean = false) {
    val points = window.points
    val latest = points.lastOrNull()
    val colors = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("$label · letzte 60 Sekunden", style = MaterialTheme.typography.labelLarge, color = colors.primary)
            if (latest == null) {
                Text("Keine Live-Daten. Prüfe die WLAN-Verbindung und den Standortzugriff.")
                return@Column
            }
            Text("${latest.dbm} dBm", style = MaterialTheme.typography.headlineMedium)
            val level = app.wifianalyzer.core.receptionLevel(latest.dbm, mobile)
            val ink = if (androidx.compose.foundation.isSystemInDarkTheme())
                listOf(0xFFFFB4AB, 0xFFFFD180, 0xFF81E6BA) else listOf(0xFFA62421, 0xFF845000, 0xFF006747)
            Text(listOf("Schwaches Signal", "Mittleres Signal", "Starkes Signal")[level],
                color = androidx.compose.ui.graphics.Color(ink[level]), style = MaterialTheme.typography.titleMedium)
            val high = points.maxOf { it.dbm }
            val low = points.minOf { it.dbm }
            val top = maxOf(-30, high + 3)
            val bottom = minOf(-90, low - 3)
            val line = colors.primary
            val guide = colors.onSurface.copy(alpha = 0.16f)
            val description = points.joinToString(", ") { it.dbm.toString() } + " dBm"
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(Modifier.height(110.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    for (level in listOf(top, (top + bottom) / 2, bottom))
                        Text(level.toString(), style = MaterialTheme.typography.labelSmall)
                }
                Canvas(Modifier.weight(1f).height(110.dp).padding(horizontal = 6.dp, vertical = 8.dp)
                    .semantics { contentDescription = description }) {
                    for (i in 0..2) {
                        val y = size.height * i / 2f
                        drawLine(guide, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                    }
                    val coords = points.map {
                        Offset(size.width * (1f - (latest.time - it.time) / 60000f),
                            size.height * (top - it.dbm) / (top - bottom))
                    }
                    coords.zipWithNext { a, b -> drawLine(line, a, b, 2.5.dp.toPx(), StrokeCap.Round) }
                    drawCircle(line.copy(alpha = .24f), 7.dp.toPx(), coords.last())
                    drawCircle(line, 4.dp.toPx(), coords.last())
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("−60 s", style = MaterialTheme.typography.labelSmall)
                Text("−30 s", style = MaterialTheme.typography.labelSmall)
                Text("Jetzt", style = MaterialTheme.typography.labelSmall)
            }
            Text(if (points.size < 3) "Messung läuft · ${points.size} von 3 Werten"
                else "${window.stability} · ${window.spread} dB", style = MaterialTheme.typography.titleMedium)
            Text("Min. $low · Ø ${kotlin.math.round(points.map { it.dbm }.average()).toInt()} · Max. $high dBm",
                style = MaterialTheme.typography.bodyMedium)
            if (window.change.isNotEmpty() && points.size <= 5) Text("${window.change} · Verlauf neu gestartet")
            Text("Android-Signalwert alle 2 s · ${points.size} Werte. Die Schwankung beschreibt den Empfang am Gerät.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

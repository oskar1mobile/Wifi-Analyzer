package app.wifianalyzer.core

data class SignalHistory(
    val bssid: String = "",
    val frequency: Int = 0,
    val values: List<Int> = emptyList(),
) {
    fun next(n: Network?): SignalHistory {
        if (n == null || n.bssid.isBlank() || n.signalDbm !in -126..-1) return SignalHistory()
        val previous = if (n.bssid == bssid && n.frequency == frequency) values else emptyList()
        return SignalHistory(n.bssid, n.frequency, (previous + n.signalDbm).takeLast(6))
    }
}

data class Diagnosis(val title: String, val evidence: String, val action: String)

fun diagnose(r: AnalysisResult, history: SignalHistory, fresh: Boolean, demo: Boolean): Diagnosis {
    if (!fresh && !demo) return Diagnosis("Neuer Scan nötig", "Es liegen keine frischen Messwerte vor.",
        "Prüfe WLAN und Standortzugriff. Warte kurz und scanne erneut.")
    val c = r.connected ?: return Diagnosis("Verbindung nicht erkannt",
        "Kein Scan-Eintrag lässt sich deiner aktuellen Verbindung zuordnen.",
        "Verbinde dich mit deinem WLAN und scanne erneut. Prüfe bei Bedarf den genauen Standortzugriff.")
    if (c.signalDbm !in -126..-1) return Diagnosis("Signal unbekannt", "Kein gültiger Empfangswert.",
        "Starte einen neuen Scan.")
    val signal = "${c.signalDbm} dBm · ${c.band.label} · Kanal ${c.channel}"
    val values = history.values
    if (c.signalDbm < -75) return Diagnosis("Schwacher Empfang", signal,
        "Miss zuerst am Router und dann hier. Ist das Signal dort deutlich stärker, stelle den Router freier auf oder teste einen Mesh-Punkt dazwischen.")
    if (values.size >= 3 && values.max() - values.min() >= 12) return Diagnosis(
        "Signal schwankt", "${values.min()} bis ${values.max()} dBm in ${values.size} Scans.",
        "Wiederhole drei Scans am selben Platz. Bleibt die Schwankung, vergleiche mit einem Platz näher am Router.")
    if (c.signalDbm < -67) return Diagnosis("Mäßiger Empfang", signal,
        "Teste einen freien Platz in Richtung Router. Vergleiche die nächsten Messungen am selben Zugangspunkt.")
    val best = when (c.band) {
        Band.GHZ_2_4 -> r.best24
        Band.GHZ_5 -> r.best5
        else -> emptyList()
    }.firstOrNull()
    if (best != null) {
        val current = Analyzer.channelInterference(r.networks, c.channel, c.band, c.bssid)
        if (current.interference - best.interference >= 0.5) return Diagnosis(
            "Kanalvergleich lohnt sich", "$signal · Auf Kanal ${best.channel} ist die geschätzte Überlappung geringer.",
            "Vergleiche mehrere Scans. Bleibt der Vorteil, teste Kanal ${best.channel} am eigenen Router, sofern verfügbar. Die tatsächliche Auslastung ist unbekannt.")
    }
    return Diagnosis("Guter Empfang", signal,
        "Falls das Internet langsam ist, vergleiche ein zweites Gerät und möglichst eine LAN-Verbindung. Der Scan misst keine Internetgeschwindigkeit.")
}

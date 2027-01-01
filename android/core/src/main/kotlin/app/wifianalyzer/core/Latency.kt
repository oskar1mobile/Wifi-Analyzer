package app.wifianalyzer.core

fun latencySummary(samples: List<Long?>): String {
    val ok = samples.filterNotNull().sorted()
    if (ok.isEmpty()) return "Keine Antwort oder Zugriff gesperrt"
    val median = (ok[(ok.size - 1) / 2] + ok[ok.size / 2]) / 2.0
    val time = if (median < 1) "< 1" else median.toString().removeSuffix(".0").replace('.', ',')
    return "Median $time ms · ${ok.size}/${samples.size} Antworten"
}

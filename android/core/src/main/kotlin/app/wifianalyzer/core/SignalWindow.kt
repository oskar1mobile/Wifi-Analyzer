package app.wifianalyzer.core

data class Reading(val time: Long, val dbm: Int)

data class SignalWindow(
    val ap: String = "",
    val frequency: Int = 0,
    val points: List<Reading> = emptyList(),
    val change: String = "",
) {
    fun sample(id: String?, mhz: Int, dbm: Int, now: Long): SignalWindow {
        if (id.isNullOrBlank() || id == "02:00:00:00:00:00" || id == "00:00:00:00:00:00" ||
            mhz <= 0 || dbm !in -126..-1) return SignalWindow()
        val previous = points.lastOrNull()
        val reason = when {
            previous == null -> ""
            now - previous.time !in 1L..6000L -> "Messpause"
            !id.equals(ap, ignoreCase = true) -> "Zugangspunkt gewechselt"
            frequency != mhz -> "Frequenz gewechselt"
            else -> ""
        }
        val keep = if (reason.isEmpty()) points.filter { now - it.time <= 60000L } else emptyList()
        return SignalWindow(id, mhz, keep + Reading(now, dbm), reason.ifEmpty { change })
    }

    val spread get() = if (points.isEmpty()) 0 else points.maxOf { it.dbm } - points.minOf { it.dbm }
    val stability get() = when {
        points.size < 3 -> "Messung läuft"
        spread < 6 -> "Geringe Schwankung"
        spread < 12 -> "Mäßige Schwankung"
        else -> "Starke Schwankung"
    }
}

fun SignalWindow.mobileSample(label: String, dbm: Int, now: Long): SignalWindow {
    if (dbm !in -156..-31) return SignalWindow()
    val last = points.lastOrNull()
    val keep = if (ap == label && last != null && now - last.time in 1L..6000L)
        points.filter { now - it.time <= 60000L } else emptyList()
    return SignalWindow(ap = label, points = keep + Reading(now, dbm))
}

fun megabits(bytes: Int, millis: Long): Double {
    require(bytes > 0 && millis > 0)
    return bytes * 0.008 / millis
}

fun radioDb(value: Int, valid: IntRange) = if (value in valid) "$value dB" else "nicht gemeldet"

fun receptionLevel(dbm: Int, mobile: Boolean): Int {
    val strong = if (mobile) -90 else -60
    val medium = if (mobile) -110 else -75
    return when {
        dbm >= strong -> 2
        dbm >= medium -> 1
        else -> 0
    }
}

fun withResult(old: String, entry: String) =
    (listOf(entry) + old.lines().filter { it.isNotBlank() }).take(20).joinToString("\n")

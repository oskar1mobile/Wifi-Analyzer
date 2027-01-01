package app.wifianalyzer.core

import kotlin.test.Test
import kotlin.test.assertEquals

class DiagnosisTest {
    private val ap = Network.onChannel("Test", "A", -55, 1, connected = true)
    private fun title(n: Network, h: SignalHistory = SignalHistory()) =
        diagnose(Analyzer.analyze(listOf(n)), h, true, false).title

    @Test fun thresholds() {
        assertEquals("Schwacher Empfang", title(ap.copy(signalDbm = -76)))
        assertEquals("Mäßiger Empfang", title(ap.copy(signalDbm = -75)))
        assertEquals("Guter Empfang", title(ap.copy(signalDbm = -67)))
        assertEquals("Signal unbekannt", title(ap.copy(signalDbm = -127)))
    }

    @Test fun missingData() {
        val r = Analyzer.analyze(listOf(ap))
        assertEquals("Neuer Scan nötig", diagnose(r, SignalHistory(), false, false).title)
        assertEquals("Guter Empfang", diagnose(r, SignalHistory(), false, true).title)
        assertEquals("Verbindung nicht erkannt", title(ap.copy(connected = false)))
    }

    @Test fun history() {
        var h = SignalHistory().next(ap).next(ap.copy(signalDbm = -67))
        assertEquals("Guter Empfang", title(ap, h))
        h = h.next(ap)
        assertEquals("Signal schwankt", title(ap, h))
        assertEquals(1, h.next(ap.copy(bssid = "B")).values.size)
        assertEquals(1, h.next(ap.copy(frequency = 5180)).values.size)
        assertEquals(0, h.next(null).values.size)
        repeat(8) { h = h.next(ap) }
        assertEquals(6, h.values.size)
        assertEquals("Guter Empfang", title(ap, h))
    }

    @Test fun overlap() {
        val other = ap.copy(bssid = "B", connected = false)
        val r = Analyzer.analyze(listOf(ap, other))
        assertEquals("Kanalvergleich lohnt sich", diagnose(r, SignalHistory(), true, false).title)
        assertEquals("Guter Empfang", title(ap.copy(frequency = 5955)))
    }
}

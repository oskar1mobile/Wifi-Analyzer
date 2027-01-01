package app.wifianalyzer.core

import kotlin.test.Test
import kotlin.test.assertEquals

class LatencyTest {
    @Test fun outlier() = assertEquals("Median 7 ms · 3/3 Antworten", latencySummary(listOf(901L, 7L, 2L)))
    @Test fun timeout() = assertEquals("Median 2,5 ms · 2/3 Antworten", latencySummary(listOf(null, 2L, 3L)))
    @Test fun fast() = assertEquals("Median < 1 ms · 1/3 Antworten", latencySummary(listOf(null, 0L, null)))
    @Test fun blocked() = assertEquals("Keine Antwort oder Zugriff gesperrt", latencySummary(listOf(null, null, null)))
}

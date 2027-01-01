package app.wifianalyzer.core

import kotlin.test.Test
import kotlin.test.assertEquals

class SignalWindowTest {
    private val first = SignalWindow().sample("A", 5500, -48, 0)
    private val second = first.sample("A", 5500, -44, 2000)

    @Test fun measuredSequence() {
        assertEquals("Messung läuft", second.stability)
        val window = second.sample("A", 5500, -46, 4000).sample("A", 5500, -48, 6000)
        assertEquals(4, window.spread)
        assertEquals("Geringe Schwankung", window.stability)
        assertEquals("Mäßige Schwankung", window.sample("A", 5500, -50, 8000).stability)
        assertEquals("Starke Schwankung", window.sample("A", 5500, -56, 8000).stability)
    }

    @Test fun discontinuities() {
        assertEquals(1, second.sample("B", 5500, -62, 4000).points.size)
        assertEquals(1, second.sample("A", 5180, -62, 4000).points.size)
        assertEquals(1, second.sample("A", 5500, -62, 10000).points.size)
        assertEquals(0, second.sample(null, 5500, -62, 4000).points.size)
        assertEquals(0, second.sample("A", 5500, -127, 4000).points.size)
        assertEquals(0, second.sample("02:00:00:00:00:00", 5500, -57, 4000).points.size)
    }

    @Test fun movingWindow() {
        var w = first
        for (i in 1..35) w = w.sample("A", 5500, -60, i * 2000L)
        assertEquals(31, w.points.size)
        assertEquals(10000L, w.points.first().time)
        assertEquals(0, w.spread)
    }
}

class RadioTest {
    @Test fun weakSignalAndHandover() {
        val w = SignalWindow().mobileSample("NR", -135, 0).mobileSample("NR", -136, 2000)
        assertEquals(2, w.points.size)
        assertEquals(1, w.mobileSample("LTE", -105, 4000).points.size)
        assertEquals(0, w.mobileSample("NR", Int.MAX_VALUE, 4000).points.size)
    }
    @Test fun speed() {
        assertEquals(32.0, megabits(4000000, 1000))
        assertEquals(4.0, megabits(1000000, 2000))
    }
}

package fuel.core

import org.junit.Assert.assertEquals
import org.junit.Test

class DistanceTest {
    private fun fix(lat: Double, lon: Double, t: Long, acc: Float = 5f) = GeoFix(lat, lon, acc, t * 1000)
    // ~0.0008993 deg latitude per 100 m
    private val deg100m = 0.1 / 111.195

    @Test fun haversineTahrirToPyramids() {
        val d = haversineKm(fix(30.0444, 31.2357, 0), fix(29.9792, 31.1342, 0))
        assertEquals(12.0, d, 0.3)
    }

    @Test fun inaccurateFixesIgnored() {
        val t = TrackAccumulator()
        t.add(fix(30.0, 31.0, 0, acc = 50f)); t.add(fix(30.01, 31.0, 10, acc = 50f))
        assertEquals(0.0, t.distanceKm, 1e-9)
    }

    @Test fun impossibleJumpIgnored() {
        val t = TrackAccumulator()
        t.add(fix(30.0, 31.0, 0))
        t.add(fix(30.0 + 10 * deg100m, 31.0, 9))   // 1 km in 9 s = 400 km/h
        t.add(fix(30.0 + deg100m, 31.0, 10))       // 100 m from A
        assertEquals(0.1, t.distanceKm, 0.005)
    }

    @Test fun coldStartBadFixNotCounted() {
        val t = TrackAccumulator()
        t.add(fix(30.02, 31.0, 0, acc = 80f))
        t.add(fix(30.0, 31.0, 5)); t.add(fix(30.0 + deg100m, 31.0, 15))
        assertEquals(0.1, t.distanceKm, 0.005)
    }

    @Test fun straightLine() {
        val t = TrackAccumulator()
        for (i in 0 until 10) t.add(fix(30.0 + i * deg100m, 31.0, i * 10L))
        assertEquals(0.9, t.distanceKm, 0.01)
    }
}

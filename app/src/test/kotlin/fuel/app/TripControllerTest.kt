package fuel.app

import fuel.app.tracking.TripController
import fuel.core.GeoFix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TripControllerTest {
    private var now = 0L
    private val closed = mutableListOf<Triple<Long, Long, Double>>()
    private val c = TripController({ now }).apply { onTripClosed = { s, e, km -> closed += Triple(s, e, km) } }
    private val deg100m = 0.1 / 111.195

    private fun drive(fixes: Int) {
        repeat(fixes) { i -> now += 10_000; c.onFix(GeoFix(30.0 + i * deg100m, 31.0, 5f, now)) }
    }

    @Test fun reconnectWithinGraceIsOneTrip() {
        c.onConnected(); drive(5)
        c.onDisconnected(); now += 60_000; c.tick()
        c.onConnected(); drive(3)
        c.onDisconnected(); now += 120_000; c.tick()
        assertEquals(1, closed.size)
        assertFalse(c.active)
    }

    @Test fun closesAfterGraceWithEndAtDisconnect() {
        c.onConnected(); drive(10)
        c.onDisconnected(); val at = now
        now += 119_000; c.tick(); assertTrue(c.active)
        now += 1_000; c.tick()
        assertEquals(1, closed.size)
        assertEquals(at, closed[0].second)
        assertEquals(0.9, closed[0].third, 0.01)
    }

    @Test fun noFixesGivesZeroKm() {
        c.onConnected(); c.onDisconnected(); now += 200_000; c.tick()
        assertEquals(0.0, closed.single().third, 1e-9)
    }

    @Test fun manualStopClosesImmediately() {
        c.onConnected(); drive(3); c.manualStop()
        assertEquals(1, closed.size); assertFalse(c.active)
    }

    @Test fun fixesBeforeStartIgnored() {
        drive(5); c.onConnected(); c.manualStop()
        assertEquals(0.0, closed.single().third, 1e-9)
    }
}

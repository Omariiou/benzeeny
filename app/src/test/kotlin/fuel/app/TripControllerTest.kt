package fuel.app

import fuel.app.tracking.TripController
import fuel.app.tracking.TripSource
import fuel.app.tracking.TripSource.AUTO
import fuel.app.tracking.TripSource.BLUETOOTH
import fuel.app.tracking.TripSource.MANUAL
import fuel.app.tracking.TripSource.TAG
import fuel.core.GeoFix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TripControllerTest {
    private data class Closed(val start: Long, val end: Long, val km: Double, val sources: Set<TripSource>, val confirm: Boolean)

    private var now = 0L
    private val closed = mutableListOf<Closed>()
    private val c = TripController({ now }).apply { onTripClosed = { s, e, km, src, nc -> closed += Closed(s, e, km, src, nc) } }
    private val deg100m = 0.1 / 111.195

    private fun drive(fixes: Int) {
        repeat(fixes) { i -> now += 10_000; c.onFix(GeoFix(30.0 + i * deg100m, 31.0, 5f, now)) }
    }

    @Test fun reconnectWithinGraceIsOneTrip() {
        c.onStart(BLUETOOTH); drive(5)
        c.onRelease(BLUETOOTH); now += 60_000; c.tick()
        c.onStart(BLUETOOTH); drive(3)
        c.onRelease(BLUETOOTH); now += 120_000; c.tick()
        assertEquals(1, closed.size)
        assertFalse(c.active)
    }

    @Test fun closesAfterGraceWithEndAtDisconnect() {
        c.onStart(BLUETOOTH); drive(10)
        c.onRelease(BLUETOOTH); val at = now
        now += 119_000; c.tick(); assertTrue(c.active)
        now += 1_000; c.tick()
        assertEquals(1, closed.size)
        assertEquals(at, closed[0].end)
        assertEquals(0.9, closed[0].km, 0.01)
    }

    @Test fun noFixesGivesZeroKm() {
        c.onStart(BLUETOOTH); c.onRelease(BLUETOOTH); now += 200_000; c.tick()
        assertEquals(0.0, closed.single().km, 1e-9)
    }

    @Test fun manualStopClosesImmediately() {
        c.onStart(MANUAL); drive(3); c.manualStop()
        assertEquals(1, closed.size); assertFalse(c.active)
    }

    @Test fun fixesBeforeStartIgnored() {
        drive(5); c.onStart(MANUAL); c.manualStop()
        assertEquals(0.0, closed.single().km, 1e-9)
    }

    @Test fun bluetoothAndAutoTogetherAreOneTrip() {
        c.onStart(BLUETOOTH); drive(2); c.onStart(AUTO); drive(2)
        assertEquals(0, closed.size)
        c.onRelease(BLUETOOTH); c.onRelease(AUTO); now += 120_000; c.tick()
        assertEquals(setOf(BLUETOOTH, AUTO), closed.single().sources)
        assertFalse(closed.single().confirm)
    }

    @Test fun autoReleaseDoesNotEndTripWhileBluetoothHolds() {
        c.onStart(BLUETOOTH); c.onStart(AUTO)
        c.onRelease(AUTO); now += 600_000; c.tick()
        assertTrue(c.active)
        c.onRelease(BLUETOOTH); now += 120_000; c.tick()
        assertEquals(1, closed.size)
    }

    @Test fun autoOnlyTripNeedsConfirmation() {
        c.onStart(AUTO); drive(5); c.onRelease(AUTO); now += 120_000; c.tick()
        assertTrue(closed.single().confirm)
    }

    @Test fun tagTripIsConfirmedAndStopsAtOnce() {
        c.onStart(TAG); c.onStart(AUTO); drive(3); c.manualStop()
        assertFalse(closed.single().confirm)
        assertEquals(setOf(TAG, AUTO), closed.single().sources)
    }

    @Test fun manualTripIgnoresAutoRelease() {
        c.onStart(MANUAL); c.onStart(AUTO); c.onRelease(AUTO); now += 600_000; c.tick()
        assertTrue(c.active)
    }

    @Test fun sourcesResetBetweenTrips() {
        c.onStart(AUTO); c.manualStop()
        c.onStart(BLUETOOTH); c.manualStop()
        assertEquals(setOf(BLUETOOTH), closed[1].sources)
    }

    @Test fun distanceFreezesWhenBluetoothDisconnects() {
        c.onStart(BLUETOOTH); drive(10)
        c.onRelease(BLUETOOTH)
        val kmAtDisconnect = c.currentKm
        // walking away with the phone during the grace period
        repeat(5) { i -> now += 10_000; c.onFix(GeoFix(30.0 + (10 + i) * deg100m, 31.0, 5f, now)) }
        assertEquals(kmAtDisconnect, c.currentKm, 1e-9)
        now += 120_000; c.tick()
        assertEquals(0.9, closed.single().km, 0.01)
    }

    @Test fun bluetoothDisconnectEndsTripEvenIfAutoHolds() {
        c.onStart(BLUETOOTH); c.onStart(AUTO); drive(5)
        c.onRelease(BLUETOOTH); val at = now
        now += 120_000; c.tick()
        assertEquals(at, closed.single().end)
        assertFalse(c.active)
    }

    @Test fun reconnectResumesCounting() {
        c.onStart(BLUETOOTH); drive(5)              // 0.4 km
        c.onRelease(BLUETOOTH); now += 30_000
        c.onStart(BLUETOOTH)
        repeat(5) { i -> now += 10_000; c.onFix(GeoFix(30.0 + (5 + i) * deg100m, 31.0, 5f, now)) }
        c.manualStop()
        assertEquals(0.9, closed.single().km, 0.01)
    }

    @Test fun bluetoothDisconnectEndsManualTrip() {
        c.onStart(MANUAL); c.onStart(BLUETOOTH); drive(3)
        c.onRelease(BLUETOOTH); assertTrue(c.closing)
        now += 120_000; c.tick()
        assertFalse(c.active)
    }

    @Test fun bluetoothDisconnectEndsTagTrip() {
        c.onStart(TAG); c.onStart(BLUETOOTH); c.onRelease(BLUETOOTH); now += 120_000; c.tick()
        assertFalse(c.active)
    }

    @Test fun lateAutoStartAfterBluetoothDropIsIgnored() {
        c.onStart(BLUETOOTH); drive(5)
        c.onRelease(BLUETOOTH); val at = now
        now += 30_000; c.onStart(AUTO)              // activity recognition reports "in vehicle" late
        assertTrue(c.closing)
        repeat(5) { i -> now += 10_000; c.onFix(GeoFix(30.0 + (5 + i) * deg100m, 31.0, 5f, now)) }
        now += 120_000; c.tick()
        assertEquals(at, closed.single().end)
        assertEquals(0.4, closed.single().km, 0.01)
    }

    @Test fun bluetoothReconnectAfterLateAutoResumes() {
        c.onStart(BLUETOOTH); c.onRelease(BLUETOOTH); c.onStart(AUTO)
        c.onStart(BLUETOOTH); assertFalse(c.closing)
        now += 600_000; c.tick()
        assertTrue(c.active)
    }

    @Test fun bluetoothReleaseWithoutBluetoothInTripDoesNotEndManual() {
        c.onStart(MANUAL); c.onRelease(BLUETOOTH); now += 600_000; c.tick()
        assertTrue(c.active)
    }
}

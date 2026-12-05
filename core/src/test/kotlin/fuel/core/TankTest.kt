package fuel.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TankTest {
    private fun r(id: Long, t: Long, l: Double, full: Boolean) = Refuel(id, t, l, l * 22.25, FuelGrade.G92, full)
    private fun trip(t: Long, km: Double) = Trip(t, t, t + 1, km)

    @Test fun unknownWithoutFullFill() {
        assertEquals(TankState.Unknown, TankCalculator.state(55.0, emptyList(), emptyList(), 7.0))
        assertEquals(TankState.Unknown, TankCalculator.state(55.0, listOf(r(1, 0, 10.0, false)), listOf(trip(5, 20.0)), 7.0))
    }

    @Test fun fullThenTrips() {
        val s = TankCalculator.state(45.0, listOf(r(1, 0, 40.0, true)), listOf(trip(10, 100.0)), 7.0) as TankState.Known
        assertEquals(38.0, s.liters, 1e-9); assertEquals(84, s.percent); assertEquals(542.857, s.rangeKm, 0.01)
    }

    @Test fun partialClampsToCapacity() {
        val s = TankCalculator.state(45.0, listOf(r(1, 0, 40.0, true), r(2, 20, 30.0, false)), listOf(trip(10, 100.0)), 7.0) as TankState.Known
        assertEquals(45.0, s.liters, 1e-9)
    }

    @Test fun tripsBeyondEmptyClampToZero() {
        val s = TankCalculator.state(45.0, listOf(r(1, 0, 40.0, true)), listOf(trip(10, 1000.0)), 7.0) as TankState.Known
        assertEquals(0.0, s.liters, 1e-9); assertEquals(0, s.percent)
    }

    @Test fun tripsBeforeLatestFullIgnored() {
        val s = TankCalculator.state(45.0, listOf(r(1, 0, 40.0, true), r(2, 50, 30.0, true)), listOf(trip(10, 300.0)), 7.0) as TankState.Known
        assertEquals(45.0, s.liters, 1e-9)
    }

    private fun k(l: Double, p: Int, r: Double) = TankState.Known(l, p, r)

    @Test fun alertAt25Percent() = assertEquals(FuelLevel.LOW, LowFuelRule.toAlert(k(13.75, 25, 196.0), 5, null, null))

    @Test fun alertWhenRangeUnder50() = assertEquals(FuelLevel.LOW, LowFuelRule.toAlert(k(3.0, 30, 42.9), 5, null, null))

    @Test fun criticalAt10Percent() = assertEquals(FuelLevel.CRITICAL, LowFuelRule.toAlert(k(5.0, 10, 70.0), 5, null, null))

    @Test fun noRepeatForSameRefuel() = assertNull(LowFuelRule.toAlert(k(10.0, 20, 140.0), 5, 5, FuelLevel.LOW))

    @Test fun escalatesFromLowToCritical() = assertEquals(FuelLevel.CRITICAL, LowFuelRule.toAlert(k(5.0, 9, 70.0), 5, 5, FuelLevel.LOW))

    @Test fun noRepeatOfCritical() = assertNull(LowFuelRule.toAlert(k(3.0, 5, 40.0), 5, 5, FuelLevel.CRITICAL))

    @Test fun newRefuelAlertsAgain() = assertEquals(FuelLevel.LOW, LowFuelRule.toAlert(k(10.0, 20, 140.0), 6, 5, FuelLevel.CRITICAL))

    @Test fun noAlertWhenPlenty() = assertNull(LowFuelRule.toAlert(k(30.0, 60, 400.0), 5, null, null))

    @Test fun noAlertWhenUnknown() = assertNull(LowFuelRule.toAlert(TankState.Unknown, 5, null, null))

    @Test fun adviceRoundsUpTo50Egp() {
        // 55 L tank, 11 L left: 16.5 L to half = 367 EGP -> 400 EGP
        val a = RefillAdvisor.advise(k(11.0, 20, 157.0), 55.0, 22.25)!!
        assertEquals(400.0, a.safeEgp, 1e-9)
        assertEquals(400.0 / 22.25, a.safeLiters, 1e-9)
        assertEquals(44.0, a.fullLiters, 1e-9)
        assertEquals(979.0, a.fullEgp, 1e-9)
    }

    @Test fun adviceNeverExceedsFullTank() {
        // 10 L tank nearly empty: rounding up must not pass the tank's room
        val a = RefillAdvisor.advise(k(4.5, 45, 64.0), 10.0, 22.25)!!
        assertTrue(a.safeEgp <= a.fullEgp + 1e-9)
        assertTrue(a.safeLiters >= 0.5)
    }

    @Test fun adviceZeroWhenAboveHalf() = assertEquals(0.0, RefillAdvisor.advise(k(40.0, 72, 571.0), 55.0, 22.25)!!.safeEgp, 1e-9)

    @Test fun noAdviceWhenUnknown() = assertNull(RefillAdvisor.advise(TankState.Unknown, 55.0, 22.25))
}

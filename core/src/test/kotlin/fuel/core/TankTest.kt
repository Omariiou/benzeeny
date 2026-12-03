package fuel.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun alertAt25Percent() = assertTrue(LowFuelRule.shouldAlert(TankState.Known(13.75, 25, 196.0), 5, null))

    @Test fun alertWhenRangeUnder50() = assertTrue(LowFuelRule.shouldAlert(TankState.Known(3.0, 30, 42.9), 5, null))

    @Test fun noRepeatForSameRefuel() = assertFalse(LowFuelRule.shouldAlert(TankState.Known(5.0, 10, 70.0), 5, 5))

    @Test fun noAlertWhenPlenty() = assertFalse(LowFuelRule.shouldAlert(TankState.Known(30.0, 60, 400.0), 5, null))

    @Test fun noAlertWhenUnknown() = assertFalse(LowFuelRule.shouldAlert(TankState.Unknown, 5, null))
}

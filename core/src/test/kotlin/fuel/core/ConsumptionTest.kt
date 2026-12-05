package fuel.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ConsumptionTest {
    private fun full(id: Long, t: Long, l: Double) = Refuel(id, t, l, l * 22.25, FuelGrade.G92, true)
    private fun part(id: Long, t: Long, l: Double) = Refuel(id, t, l, l * 22.25, FuelGrade.G92, false)
    private fun trip(t: Long, km: Double) = Trip(t, t, t + 1, km)

    @Test fun noRefuelsDefault() = assertEquals(7.0, ConsumptionEstimator.currentRate(emptyList(), emptyList()), 1e-9)

    @Test fun singleFullDefault() =
        assertEquals(7.0, ConsumptionEstimator.currentRate(listOf(full(1, 0, 40.0)), listOf(trip(10, 300.0))), 1e-9)

    @Test fun fullToFull() {
        val r = listOf(full(1, 0, 40.0), full(2, 100, 32.0))
        assertEquals(8.0, ConsumptionEstimator.currentRate(r, listOf(trip(10, 200.0), trip(20, 200.0))), 1e-9)
    }

    @Test fun partialsIncluded() {
        val r = listOf(full(1, 0, 40.0), part(2, 50, 10.0), full(3, 100, 30.0))
        assertEquals(8.0, ConsumptionEstimator.currentRate(r, listOf(trip(10, 250.0), trip(60, 250.0))), 1e-9)
    }

    @Test fun weightedAverageOfLastThree() {
        val r = listOf(full(1, 0, 40.0), full(2, 100, 6.0), full(3, 200, 7.0), full(4, 300, 9.0))
        val t = listOf(trip(50, 100.0), trip(150, 100.0), trip(250, 100.0))
        ConsumptionEstimator.measurements(r, t).zip(listOf(6.0, 7.0, 9.0)).forEach { (a, e) -> assertEquals(e, a, 1e-9) }
        assertEquals(47.0 / 6, ConsumptionEstimator.currentRate(r, t), 1e-9)
    }

    @Test fun absurdMeasurementIgnored() {
        val r = listOf(full(1, 0, 40.0), full(2, 100, 30.0))
        assertEquals(emptyList<Double>(), ConsumptionEstimator.measurements(r, listOf(trip(50, 100.0))))
    }

    @Test fun shortDistanceIgnored() {
        val r = listOf(full(1, 0, 40.0), full(2, 100, 3.0))
        assertEquals(emptyList<Double>(), ConsumptionEstimator.measurements(r, listOf(trip(50, 40.0))))
    }

    @Test fun odometerBeatsTripsWhenBothFillsHaveIt() {
        // the phone saw only 300 km, the car ran 400 (someone else drove): 30 L / 400 km = 7.5
        val r = listOf(
            Refuel(1, 0, 40.0, 890.0, FuelGrade.G92, true, odoKm = 5000.0),
            Refuel(2, 1000, 30.0, 667.5, FuelGrade.G92, true, odoKm = 5400.0),
        )
        val t = listOf(Trip(1, 500, 600, 300.0))
        assertEquals(listOf(7.5), ConsumptionEstimator.measurements(r, t))
    }

    @Test fun tripsUsedWhenOdometerMissingOrReset() {
        val r = listOf(
            Refuel(1, 0, 40.0, 890.0, FuelGrade.G92, true, odoKm = 5000.0),
            Refuel(2, 1000, 30.0, 667.5, FuelGrade.G92, true, odoKm = 100.0),
        )
        val t = listOf(Trip(1, 500, 600, 400.0))
        assertEquals(listOf(7.5), ConsumptionEstimator.measurements(r, t))
    }
}

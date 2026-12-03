package fuel.core

import kotlin.math.roundToInt

sealed interface TankState {
    data object Unknown : TankState
    data class Known(val liters: Double, val percent: Int, val rangeKm: Double) : TankState
}

object TankCalculator {
    /** Anchors at the latest full fill, then replays later partial fills and trips in time order. */
    fun state(capacityL: Double, refuels: List<Refuel>, trips: List<Trip>, rateL100: Double): TankState {
        val anchor = refuels.filter { it.full }.maxByOrNull { it.timeMs } ?: return TankState.Unknown
        val events = refuels.filter { it.timeMs > anchor.timeMs }.map { it.timeMs to it.liters } +
            trips.filter { it.startMs > anchor.timeMs }.map { it.startMs to -it.distanceKm * rateL100 / 100 }
        var liters = capacityL
        for ((_, delta) in events.sortedBy { it.first }) liters = (liters + delta).coerceIn(0.0, capacityL)
        val percent = if (capacityL > 0) (liters / capacityL * 100).roundToInt() else 0
        return TankState.Known(liters, percent, liters / rateL100 * 100)
    }
}

object LowFuelRule {
    const val PERCENT = 25
    const val RANGE_KM = 50.0

    fun shouldAlert(state: TankState, lastRefuelId: Long?, alreadyAlertedForRefuelId: Long?): Boolean {
        if (state !is TankState.Known) return false
        if (lastRefuelId != null && lastRefuelId == alreadyAlertedForRefuelId) return false
        return state.percent <= PERCENT || state.rangeKm < RANGE_KM
    }
}

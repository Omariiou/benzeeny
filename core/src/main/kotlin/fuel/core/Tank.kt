package fuel.core

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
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

enum class FuelLevel { OK, LOW, CRITICAL }

object LowFuelRule {
    const val PERCENT = 25
    const val RANGE_KM = 50.0
    const val CRITICAL_PERCENT = 10
    const val CRITICAL_RANGE_KM = 25.0

    fun level(state: TankState): FuelLevel = when {
        state !is TankState.Known -> FuelLevel.OK
        state.percent <= CRITICAL_PERCENT || state.rangeKm < CRITICAL_RANGE_KM -> FuelLevel.CRITICAL
        state.percent <= PERCENT || state.rangeKm < RANGE_KM -> FuelLevel.LOW
        else -> FuelLevel.OK
    }

    /**
     * The level to alert for now, or null. Each level alerts once per refuel, so after a LOW alert
     * the driver is warned again only when the tank turns CRITICAL, and a new refuel starts over.
     */
    fun toAlert(state: TankState, lastRefuelId: Long?, alertedRefuelId: Long?, alertedLevel: FuelLevel?): FuelLevel? {
        val now = level(state)
        if (now == FuelLevel.OK) return null
        val already = if (lastRefuelId != null && lastRefuelId == alertedRefuelId) alertedLevel else null
        return now.takeIf { already == null || it > already }
    }
}

/** How much to put in: [safeEgp] is a pump-friendly amount (multiple of 50 EGP) that brings the tank to [RefillAdvisor.SAFE_PERCENT]. */
data class RefillAdvice(val safeLiters: Double, val safeEgp: Double, val fullLiters: Double, val fullEgp: Double)

object RefillAdvisor {
    const val SAFE_PERCENT = 50
    private const val STEP_EGP = 50.0

    fun advise(state: TankState, capacityL: Double, pricePerL: Double): RefillAdvice? {
        if (state !is TankState.Known || capacityL <= 0 || pricePerL <= 0) return null
        val missingToSafe = max(0.0, capacityL * SAFE_PERCENT / 100 - state.liters)
        val fullL = max(0.0, capacityL - state.liters)
        if (missingToSafe <= 0) return RefillAdvice(0.0, 0.0, fullL, fullL * pricePerL)
        // Round up to the next 50 EGP, but never past a full tank.
        val egp = minOf(ceil(missingToSafe * pricePerL / STEP_EGP) * STEP_EGP, floor(fullL * pricePerL / STEP_EGP) * STEP_EGP)
            .let { if (it <= 0) missingToSafe * pricePerL else it }
        return RefillAdvice(egp / pricePerL, egp, fullL, fullL * pricePerL)
    }
}

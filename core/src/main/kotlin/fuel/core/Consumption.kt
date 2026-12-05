package fuel.core

/**
 * Learns L/100km from full-to-full fills; the fuel gauge is unreliable so partial fills can't be measured alone.
 * The distance between two full fills comes from the car's odometer when both fills recorded it
 * (exact, and includes trips the phone missed), otherwise from the recorded trips.
 */
object ConsumptionEstimator {
    const val DEFAULT_L_PER_100 = 7.0
    private const val MIN_KM = 50.0
    private const val MIN_RATE = 3.0
    private const val MAX_RATE = 25.0

    fun measurements(refuels: List<Refuel>, trips: List<Trip>): List<Double> {
        val sorted = refuels.sortedBy { it.timeMs }
        val result = mutableListOf<Double>()
        var prevFull: Refuel? = null
        for (r in sorted) {
            if (!r.full) continue
            val p = prevFull
            prevFull = r
            if (p == null) continue
            val liters = sorted.filter { it.timeMs > p.timeMs && it.timeMs <= r.timeMs }.sumOf { it.liters }
            val odoKm = if (p.odoKm != null && r.odoKm != null) r.odoKm - p.odoKm else null
            val km = odoKm?.takeIf { it > 0 }
                ?: trips.filter { it.startMs > p.timeMs && it.startMs <= r.timeMs }.sumOf { it.distanceKm }
            if (km < MIN_KM) continue
            val rate = liters / km * 100
            if (rate in MIN_RATE..MAX_RATE) result += rate
        }
        return result
    }

    fun currentRate(refuels: List<Refuel>, trips: List<Trip>): Double {
        val last = measurements(refuels, trips).takeLast(3)
        if (last.isEmpty()) return DEFAULT_L_PER_100
        val weights = (3 - last.size + 1..3).map { it.toDouble() }
        return last.zip(weights).sumOf { (m, w) -> m * w } / weights.sum()
    }
}

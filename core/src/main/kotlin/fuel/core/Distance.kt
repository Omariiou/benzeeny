package fuel.core

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val EARTH_RADIUS_KM = 6371.0

fun haversineKm(a: GeoFix, b: GeoFix): Double {
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val h = sin(dLat / 2).let { it * it } +
        cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).let { it * it }
    return 2 * EARTH_RADIUS_KM * asin(sqrt(h))
}

/**
 * Sums distance over GPS fixes, dropping inaccurate fixes, physically impossible jumps and GPS drift.
 *
 * Drift: a standing phone's fix wanders inside its accuracy circle. A step shorter than the fixes'
 * accuracy is not counted and the last counted fix stays the anchor, so real slow movement still adds
 * up once it leaves that circle, while jitter at a traffic light or in a car park adds nothing.
 */
class TrackAccumulator(
    private val maxAccuracyM: Float = 30f,
    private val maxSpeedKmh: Double = 200.0,
    private val minStepM: Float = 10f,
) {
    private var last: GeoFix? = null

    var distanceKm: Double = 0.0
        private set

    fun add(fix: GeoFix) {
        if (fix.accuracyM > maxAccuracyM) return
        val prev = last
        if (prev == null) { last = fix; return }
        val km = haversineKm(prev, fix)
        if (km * 1000 < maxOf(prev.accuracyM, fix.accuracyM, minStepM)) return
        val hours = (fix.timeMs - prev.timeMs) / 3_600_000.0
        if (hours <= 0 || km / hours > maxSpeedKmh) return
        distanceKm += km
        last = fix
    }
}

package fuel.app.tracking

import fuel.core.GeoFix
import fuel.core.TrackAccumulator

/**
 * Trip lifecycle, free of Android so it can be tested.
 * A Bluetooth drop shorter than [graceMs] (e.g. while cranking the engine) continues the same trip.
 */
class TripController(
    private val clock: () -> Long,
    private val graceMs: Long = 120_000,
) {
    var onTripClosed: (startMs: Long, endMs: Long, km: Double) -> Unit = { _, _, _ -> }

    private var track: TrackAccumulator? = null
    private var startMs = 0L
    private var disconnectedAt: Long? = null

    val active: Boolean get() = track != null
    val currentKm: Double get() = track?.distanceKm ?: 0.0

    /** Bluetooth connected, or the driver pressed "start". */
    fun onConnected() {
        disconnectedAt = null
        if (track == null) {
            track = TrackAccumulator()
            startMs = clock()
        }
    }

    fun onDisconnected() {
        if (track != null && disconnectedAt == null) disconnectedAt = clock()
    }

    fun onFix(fix: GeoFix) {
        track?.add(fix)
    }

    /** Call periodically; closes the trip once the grace period after a disconnect has passed. */
    fun tick() {
        val d = disconnectedAt ?: return
        if (clock() - d >= graceMs) close(d)
    }

    fun manualStop() = close(clock())

    private fun close(endMs: Long) {
        val t = track ?: return
        track = null
        disconnectedAt = null
        onTripClosed(startMs, endMs, t.distanceKm)
    }
}

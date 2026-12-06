package fuel.app.tracking

import fuel.core.GeoFix
import fuel.core.TrackAccumulator

/** Ways a trip can be started. */
enum class TripSource(val label: String) {
    MANUAL("يدوي"),
    BLUETOOTH("بلوتوث"),
    AUTO("تلقائي"),
    TAG("سمارت تاج"),
    /** Not a real trip: km the car's odometer shows that the phone never recorded. */
    ODOMETER("فرق العداد"),
    /** A trip the phone missed, typed in afterwards. */
    ADDED("اتضاف بإيدك"),
}

/**
 * Trip lifecycle, free of Android so it can be tested.
 *
 * Several sources can hold the same trip at once (e.g. Bluetooth connected and the phone also
 * detects driving). The trip only ends when every holding source has let go, after a grace period
 * of [graceMs] (so a short Bluetooth drop while cranking continues the same trip), or at once on a
 * manual / tag stop.
 *
 * A trip seen only by [TripSource.AUTO] may have been a taxi ride, so it closes as needing confirmation.
 *
 * The car's Bluetooth is the strongest signal: once it has been part of the trip, its disconnect
 * lets go for every source (manual and tag included), and a late "entered a vehicle" from
 * [TripSource.AUTO] during the grace period is ignored, since activity recognition often reports
 * it after the car is already parked. Only a Bluetooth reconnect resumes the trip.
 * Once nobody holds the trip the distance freezes, so walking away from the car during the grace
 * period is not counted; a reconnect within the grace period resumes counting in the same trip.
 */
class TripController(
    private val clock: () -> Long,
    private val graceMs: Long = 120_000,
) {
    var onTripClosed: (startMs: Long, endMs: Long, km: Double, sources: Set<TripSource>, needsConfirm: Boolean) -> Unit =
        { _, _, _, _, _ -> }

    private var track: TrackAccumulator? = null
    private var startMs = 0L
    private var releasedAt: Long? = null
    private var btLeft = false
    private val holders = mutableSetOf<TripSource>()
    private val involved = mutableSetOf<TripSource>()

    val active: Boolean get() = track != null
    val currentKm: Double get() = track?.distanceKm ?: 0.0
    val sources: Set<TripSource> get() = involved.toSet()
    /** True during the grace period: nobody holds the trip and it will close unless a source returns. */
    val closing: Boolean get() = track != null && releasedAt != null

    /** A source says the car is being driven. */
    fun onStart(source: TripSource) {
        if (source == TripSource.AUTO && btLeft) return // late "in vehicle" after the car's Bluetooth dropped
        if (source == TripSource.BLUETOOTH) btLeft = false
        releasedAt = null
        holders += source
        involved += source
        if (track == null) {
            track = TrackAccumulator()
            startMs = clock()
        }
    }

    /** A source (Bluetooth disconnected, phone left the car) stops vouching for the trip. */
    fun onRelease(source: TripSource) {
        if (track == null) return
        holders -= source
        if (source == TripSource.BLUETOOTH && TripSource.BLUETOOTH in involved) {
            holders.clear()
            btLeft = true
        }
        if (holders.isEmpty() && releasedAt == null) releasedAt = clock()
    }

    fun onFix(fix: GeoFix) {
        if (releasedAt != null) return // frozen: nobody vouches for the trip right now
        track?.add(fix)
    }

    /** Call periodically; closes the trip once the grace period after the last release has passed. */
    fun tick() {
        val d = releasedAt ?: return
        if (clock() - d >= graceMs) close(d)
    }

    /** The driver ended the trip from the app, the notification or the tag. */
    fun manualStop() = close(clock())

    private fun close(endMs: Long) {
        val t = track ?: return
        val src = involved.toSet()
        track = null
        releasedAt = null
        btLeft = false
        holders.clear()
        involved.clear()
        onTripClosed(startMs, endMs, t.distanceKm, src, src == setOf(TripSource.AUTO))
    }
}

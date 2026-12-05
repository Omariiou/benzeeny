package fuel.core

data class GeoFix(val lat: Double, val lon: Double, val accuracyM: Float, val timeMs: Long)

enum class FuelGrade { G80, G92, G95 }

data class Trip(val id: Long, val startMs: Long, val endMs: Long, val distanceKm: Double)

data class Refuel(
    val id: Long,
    val timeMs: Long,
    val liters: Double,
    val egp: Double,
    val grade: FuelGrade,
    val full: Boolean,
    /** The car's odometer as shown on the dashboard at this fill, if the driver recorded it. */
    val odoKm: Double? = null,
)

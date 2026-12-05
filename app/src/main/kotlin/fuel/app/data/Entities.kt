package fuel.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import fuel.core.FuelGrade
import fuel.core.MaintenanceItem
import fuel.core.Refuel
import fuel.core.Trip

@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startMs: Long,
    val endMs: Long,
    val distanceKm: Double,
    /** Comma-separated [fuel.app.tracking.TripSource] names that saw this trip. */
    val sources: String = "",
    /** Detected automatically only; not counted until the driver confirms it was this car. */
    val needsConfirm: Boolean = false,
) {
    fun toCore() = Trip(id, startMs, endMs, distanceKm)
}

@Entity(tableName = "refuels")
data class RefuelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timeMs: Long,
    val liters: Double,
    val egp: Double,
    val grade: String,
    val full: Boolean,
    /** The car's odometer as shown on the dashboard at this fill, if recorded. */
    val odoKm: Double? = null,
) {
    fun toCore() = Refuel(id, timeMs, liters, egp, runCatching { FuelGrade.valueOf(grade) }.getOrDefault(FuelGrade.G92), full, odoKm)
}

@Entity(tableName = "maintenance")
data class MaintenanceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val intervalKm: Int?,
    val intervalMonths: Int?,
    val lastOdoKm: Double,
    val lastDoneMs: Long,
) {
    fun toCore() = MaintenanceItem(id, name, intervalKm, intervalMonths, lastOdoKm, lastDoneMs)

    companion object {
        fun from(i: MaintenanceItem) = MaintenanceEntity(i.id, i.name, i.intervalKm, i.intervalMonths, i.lastOdoKm, i.lastDoneMs)
    }
}

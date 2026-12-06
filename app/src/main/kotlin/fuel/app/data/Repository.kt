package fuel.app.data

import fuel.core.ConsumptionEstimator
import fuel.core.DefaultMaintenance
import fuel.core.DueStatus
import fuel.core.FuelGrade
import fuel.core.MaintenanceCalculator
import fuel.core.MaintenanceItem
import fuel.app.tracking.TripSource
import fuel.core.Odometer
import fuel.core.Refuel
import fuel.core.RefuelInput
import fuel.core.ResolvedRefuel
import fuel.core.RefillAdvice
import fuel.core.RefillAdvisor
import fuel.core.TankCalculator
import fuel.core.TankState
import fuel.core.Trip
import fuel.core.tripCostEgp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.util.Calendar

data class TripRow(
    val trip: Trip,
    val liters: Double,
    val egp: Double,
    val sources: String = "",
    val needsConfirm: Boolean = false,
)

data class Dashboard(
    val tank: TankState,
    val rateL100: Double,
    val measurements: Int,
    val lastTrip: TripRow?,
    val monthKm: Double,
    val monthEgp: Double,
    val odoKm: Double,
    val capacityL: Double = 0.0,
    val topMaintenance: DueStatus?,
    val lastRefuelId: Long?,
    val grade: FuelGrade,
    /** How much to put in to get back to a safe level; null while the tank is unknown. */
    val refill: RefillAdvice? = null,
)

class Repository(
    db: AppDatabase,
    private val settings: Settings,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.dao()

    companion object { const val MIN_TRIP_KM = 0.3 }

    // ---- trips ----

    /** Returns null (and stores nothing) for trips shorter than 300 m. */
    suspend fun saveTrip(
        startMs: Long,
        endMs: Long,
        distanceKm: Double,
        sources: String = "",
        needsConfirm: Boolean = false,
    ): Long? =
        if (distanceKm < MIN_TRIP_KM) null
        else dao.insertTrip(TripEntity(startMs = startMs, endMs = endMs, distanceKm = distanceKm, sources = sources, needsConfirm = needsConfirm))

    suspend fun deleteTrip(id: Long) = dao.deleteTrip(id)

    /** The driver said an automatically detected trip was in this car; it now counts. */
    suspend fun confirmTrip(id: Long) = dao.confirmTrip(id)

    /** All trips, newest first; unconfirmed ones are listed but use the rate of confirmed ones. */
    fun trips(): Flow<List<TripRow>> = combine(dao.tripsFlow(), dao.refuelsFlow(), settings.flow) { t, r, s ->
        val refuels = r.map { it.toCore() }
        val rate = ConsumptionEstimator.currentRate(refuels, counted(t))
        val price = s.prices.price(currentGrade(refuels, s))
        t.reversed().map { e -> row(e.toCore(), rate, price).copy(sources = e.sources, needsConfirm = e.needsConfirm) }
    }

    /**
     * A trip the phone missed, typed in afterwards at [atMs]. It counts toward the tank, the month and
     * consumption. With [moveOdometer] false the app's odometer stays where it is: use that when the
     * car's odometer was already recorded after this trip, so its km aren't added twice.
     */
    suspend fun addMissedTrip(distanceKm: Double, atMs: Long, moveOdometer: Boolean = true): Long? {
        val before = currentOdometer()
        val id = saveTrip(atMs, atMs, distanceKm, TripSource.ADDED.name) ?: return null
        if (!moveOdometer) setOdometer(before)
        return id
    }

    /** Per-trip fuel uses the consumption rate known now (v1 simplification). */
    suspend fun rowFor(distanceKm: Double): TripRow {
        val trips = counted(dao.trips())
        val refuels = dao.refuels().map { it.toCore() }
        val s = settings.current
        val rate = ConsumptionEstimator.currentRate(refuels, trips)
        return row(Trip(0, 0, 0, distanceKm), rate, s.prices.price(currentGrade(refuels, s)))
    }

    // ---- refuels ----

    /**
     * [odoKm] is the car's odometer at the pump, if the driver recorded it. Any km it shows that the
     * phone missed are counted before the fill, so the tank and consumption see them.
     */
    suspend fun addRefuel(
        egp: Double?,
        liters: Double?,
        grade: FuelGrade,
        full: Boolean,
        odoKm: Double? = null,
        odoConfirmed: Boolean = false,
    ): ResolvedRefuel {
        val r = RefuelInput.resolve(egp, liters, grade, settings.current.prices)
        val now = clock()
        if (odoKm != null) recordOdometer(odoKm, odoConfirmed, at = now - 1)
        dao.insertRefuel(RefuelEntity(timeMs = now, liters = r.liters, egp = r.egp, grade = grade.name, full = full, odoKm = odoKm))
        r.newPrice?.let { p -> settings.update { it.copy(prices = it.prices.with(grade, p)) } }
        return r
    }

    fun refuels(): Flow<List<Refuel>> = combine(dao.refuelsFlow(), settings.flow) { r, _ -> r.map { it.toCore() }.reversed() }

    suspend fun deleteRefuel(id: Long) = dao.deleteRefuel(id)

    // ---- dashboard ----

    fun dashboard(): Flow<Dashboard> =
        combine(dao.tripsFlow(), dao.refuelsFlow(), dao.itemsFlow(), settings.flow) { t, r, m, s -> compute(t, r, m, s) }

    suspend fun snapshot(): Dashboard = compute(dao.trips(), dao.refuels(), dao.items(), settings.current)

    private fun compute(t: List<TripEntity>, r: List<RefuelEntity>, m: List<MaintenanceEntity>, s: CarSettings): Dashboard {
        val trips = counted(t)
        val refuels = r.map { it.toCore() }
        val rate = ConsumptionEstimator.currentRate(refuels, trips)
        val grade = currentGrade(refuels, s)
        val price = s.prices.price(grade)
        val monthStart = startOfMonth()
        val monthTrips = trips.filter { it.startMs >= monthStart }
        val odo = odometer(trips, s)
        val tank = TankCalculator.state(s.tankCapacityL, refuels, trips, rate)
        return Dashboard(
            tank = tank,
            rateL100 = rate,
            measurements = ConsumptionEstimator.measurements(refuels, trips).size,
            lastTrip = trips.lastOrNull()?.let { row(it, rate, price) },
            monthKm = monthTrips.sumOf { it.distanceKm },
            monthEgp = monthTrips.sumOf { tripCostEgp(it.distanceKm, rate, price) },
            odoKm = odo,
            capacityL = s.tankCapacityL,
            topMaintenance = MaintenanceCalculator.sorted(m.map { it.toCore() }, odo, clock()).firstOrNull(),
            lastRefuelId = refuels.maxByOrNull { it.timeMs }?.id,
            grade = grade,
            refill = RefillAdvisor.advise(tank, s.tankCapacityL, price),
        )
    }

    // ---- odometer & maintenance ----

    private fun odometer(trips: List<Trip>, s: CarSettings) = s.initialOdoKm + trips.sumOf { it.distanceKm } + s.odoOffsetKm

    suspend fun currentOdometer(): Double = odometer(counted(dao.trips()), settings.current)

    /**
     * The driver read the car's odometer. If the car ran more than the app recorded, the difference is
     * saved as a [TripSource.ODOMETER] trip so the tank and consumption count it. If the app is ahead
     * (GPS counted a little extra) or the odometer was reset, only the shown odometer is corrected.
     * A gap too big to be a missed trip ([Odometer.Check.FarAhead]) usually means the app's odometer was
     * wrong, so it only corrects the shown odometer unless the driver [confirmed] the car really ran it.
     * For a big drop, [confirmed] means the car's odometer was reset. Returns the km added as a trip.
     */
    suspend fun recordOdometer(readingKm: Double, confirmed: Boolean = false, at: Long = clock()): Double {
        val missing = when (val check = Odometer.check(readingKm, currentOdometer())) {
            is Odometer.Check.Missing -> check.km
            is Odometer.Check.FarAhead -> if (confirmed) check.km else 0.0
            else -> 0.0
        }
        if (missing > 0) dao.insertTrip(
            TripEntity(startMs = at, endMs = at, distanceKm = missing, sources = TripSource.ODOMETER.name)
        )
        setOdometer(readingKm)
        return missing
    }

    /** Corrects the app's odometer to match the car's; future trips add on top. */
    suspend fun setOdometer(km: Double) {
        val sum = counted(dao.trips()).sumOf { it.distanceKm }
        settings.update { it.copy(odoOffsetKm = km - it.initialOdoKm - sum) }
    }

    fun maintenance(): Flow<List<DueStatus>> = combine(dao.itemsFlow(), dao.tripsFlow(), settings.flow) { m, t, s ->
        MaintenanceCalculator.sorted(m.map { it.toCore() }, odometer(counted(t), s), clock())
    }

    suspend fun maintenanceSnapshot(): List<DueStatus> =
        MaintenanceCalculator.sorted(dao.items().map { it.toCore() }, currentOdometer(), clock())

    suspend fun markDone(itemId: Long) {
        val item = dao.item(itemId) ?: return
        dao.upsertItem(item.copy(lastOdoKm = currentOdometer(), lastDoneMs = clock()))
    }

    suspend fun upsertItem(item: MaintenanceItem): Long = dao.upsertItem(MaintenanceEntity.from(item))

    suspend fun deleteItem(id: Long) = dao.deleteItem(id)

    suspend fun seedMaintenanceIfEmpty() {
        if (dao.items().isNotEmpty()) return
        dao.insertItems(DefaultMaintenance.items(currentOdometer(), clock()).map { MaintenanceEntity.from(it).copy(id = 0) })
    }

    // ---- helpers ----

    /** Trips that count toward fuel, tank and odometer: everything except unconfirmed auto-detected ones. */
    private fun counted(t: List<TripEntity>): List<Trip> = t.filter { !it.needsConfirm }.map { it.toCore() }

    private fun currentGrade(refuels: List<Refuel>, s: CarSettings) =
        refuels.maxByOrNull { it.timeMs }?.grade ?: s.defaultGrade

    private fun row(trip: Trip, rate: Double, price: Double) =
        TripRow(trip, trip.distanceKm * rate / 100, tripCostEgp(trip.distanceKm, rate, price))

    private fun startOfMonth(): Long = Calendar.getInstance().apply {
        timeInMillis = clock()
        set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

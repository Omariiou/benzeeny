package fuel.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import fuel.app.data.AppDatabase
import fuel.app.data.Repository
import fuel.app.data.Settings
import fuel.core.FuelGrade
import fuel.core.TankState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var settings: Settings
    private lateinit var repo: Repository
    private var now = 1_000_000L

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        settings = Settings(ctx)
        repo = Repository(db, settings) { now }
    }

    @After fun tearDown() = db.close()

    @Test fun defaultTankIs55() = assertEquals(55.0, settings.current.tankCapacityL, 1e-9)

    @Test fun shortTripNotSaved() = runBlocking {
        assertNull(repo.saveTrip(0, 1, 0.25))
        assertNotNull(repo.saveTrip(0, 1, 5.0))
    }

    @Test fun pumpNumbersUpdatePrice() = runBlocking {
        val r = repo.addRefuel(500.0, 20.0, FuelGrade.G92, full = true)
        assertEquals(25.0, r.newPrice!!, 1e-9)
        assertEquals(25.0, settings.current.prices.price(FuelGrade.G92), 1e-9)
    }

    @Test fun unknownTankBeforeFullFill() = runBlocking {
        repo.addRefuel(200.0, null, FuelGrade.G92, full = false)
        assertEquals(TankState.Unknown, repo.snapshot().tank)
    }

    @Test fun tankAfterFullFillAndTrip() = runBlocking {
        repo.addRefuel(null, 40.0, FuelGrade.G92, full = true)
        now += 1000
        repo.saveTrip(now, now + 1, 100.0)
        val t = repo.snapshot().tank as TankState.Known
        assertEquals(48.0, t.liters, 1e-9) // 55 - 100 km × 7 L/100
    }

    @Test fun odometerCorrection() = runBlocking {
        settings.update { it.copy(initialOdoKm = 10_000.0) }
        repo.saveTrip(now, now + 1, 50.0)
        assertEquals(10_050.0, repo.currentOdometer(), 1e-9)
        repo.setOdometer(10_200.0)
        assertEquals(10_200.0, repo.currentOdometer(), 1e-9)
        repo.saveTrip(now + 2, now + 3, 10.0)
        assertEquals(10_210.0, repo.currentOdometer(), 1e-9)
    }

    @Test fun markDoneUsesCurrentOdometer() = runBlocking {
        settings.update { it.copy(initialOdoKm = 20_000.0) }
        repo.seedMaintenanceIfEmpty()
        repo.saveTrip(now, now + 1, 4_800.0)
        val oil = repo.maintenanceSnapshot().first { it.item.name == "زيت الموتور" }
        assertTrue(oil.dueSoon)
        repo.markDone(oil.item.id)
        val after = repo.maintenanceSnapshot().first { it.item.id == oil.item.id }
        assertEquals(5000.0, after.kmLeft!!, 1e-9)
    }

    @Test fun seedOnlyOnce() = runBlocking {
        repo.seedMaintenanceIfEmpty(); repo.seedMaintenanceIfEmpty()
        assertEquals(9, repo.maintenanceSnapshot().size)
    }

    @Test fun unconfirmedTripDoesNotCountUntilConfirmed() = runBlocking {
        repo.addRefuel(null, 40.0, FuelGrade.G92, full = true)
        now += 1000
        val id = repo.saveTrip(now, now + 1, 100.0, "AUTO", needsConfirm = true)!!
        assertEquals(55.0, (repo.snapshot().tank as TankState.Known).liters, 1e-9)
        assertEquals(0.0, repo.currentOdometer(), 1e-9)
        repo.confirmTrip(id)
        assertEquals(48.0, (repo.snapshot().tank as TankState.Known).liters, 1e-9)
        assertEquals(100.0, repo.currentOdometer(), 1e-9)
    }

    @Test fun odometerGapBecomesCountedTrip() = runBlocking {
        repo.setOdometer(5000.0)
        repo.saveTrip(10, 20, 30.0)                       // app now at 5030
        now = 2_000_000L
        val added = repo.recordOdometer(5100.0)            // someone else drove 70 km
        assertEquals(70.0, added, 1e-6)
        assertEquals(5100.0, repo.currentOdometer(), 1e-6)
    }

    @Test fun odometerBehindOnlyCorrectsDisplay() = runBlocking {
        repo.setOdometer(5000.0)
        repo.saveTrip(10, 20, 30.0)
        assertEquals(0.0, repo.recordOdometer(5028.0), 1e-9)
        assertEquals(5028.0, repo.currentOdometer(), 1e-6)
    }

    @Test fun odometerResetAddsNoTrip() = runBlocking {
        repo.setOdometer(5000.0)
        assertEquals(0.0, repo.recordOdometer(12.0, confirmed = true), 1e-9)
        assertEquals(12.0, repo.currentOdometer(), 1e-6)
    }

    @Test fun refuelWithOdometerCountsGapBeforeTheFill() = runBlocking {
        repo.setOdometer(5000.0)
        repo.addRefuel(null, 55.0, FuelGrade.G92, true, odoKm = 5000.0)
        now += 1_000_000
        repo.saveTrip(now - 10, now - 5, 300.0)            // phone saw 300 km
        now += 1_000
        repo.addRefuel(null, 30.0, FuelGrade.G92, true, odoKm = 5400.0)   // car ran 400
        val d = repo.snapshot()
        assertEquals(7.5, d.rateL100, 1e-6)
        assertEquals(5400.0, d.odoKm, 1e-6)
        assertTrue(d.tank is TankState.Known && (d.tank as TankState.Known).percent == 100)
    }

    @Test fun wrongAppOdometerIsCorrectedWithoutPhantomTrip() = runBlocking {
        repo.addRefuel(null, 55.0, FuelGrade.G92, full = true)
        repo.setOdometer(92.0)                             // the app held a wrong small odometer
        now += 1000
        assertEquals(0.0, repo.recordOdometer(6981.0), 1e-9)
        val d = repo.snapshot()
        assertEquals(6981.0, d.odoKm, 1e-6)
        assertEquals(100, (d.tank as TankState.Known).percent)
    }

    @Test fun bigGapCountsOnlyWhenConfirmed() = runBlocking {
        repo.setOdometer(5000.0)
        now += 1000
        assertEquals(2000.0, repo.recordOdometer(7000.0, confirmed = true), 1e-6)
    }

    @Test fun missedTripDrainsTankAndMovesOdometer() = runBlocking {
        repo.addRefuel(null, 55.0, FuelGrade.G92, full = true)
        repo.setOdometer(5000.0)
        now += 1000
        repo.addMissedTrip(100.0, now)
        val d = repo.snapshot()
        assertEquals(48.0, (d.tank as TankState.Known).liters, 1e-9)
        assertEquals(5100.0, d.odoKm, 1e-6)
    }

    @Test fun missedTripCanKeepOdometer() = runBlocking {
        repo.setOdometer(5000.0)
        repo.addMissedTrip(40.0, now, moveOdometer = false)
        assertEquals(5000.0, repo.currentOdometer(), 1e-6)
        assertEquals(40.0, repo.snapshot().monthKm, 1e-6)
    }
}

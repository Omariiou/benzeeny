package fuel.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import fuel.app.backup.Backup
import fuel.app.data.AppDatabase
import fuel.app.data.Repository
import fuel.app.data.Settings
import fuel.core.FuelGrade
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BackupTest {
    @Test fun roundTrip() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val settings = Settings(ctx)
        val db1 = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo1 = Repository(db1, settings)
        settings.update { it.copy(tankCapacityL = 48.0, initialOdoKm = 1234.0, btName = "Bluetooth music", btAddress = "AA:BB") }
        repo1.saveTrip(1, 2, 12.5)
        repo1.addRefuel(445.0, 20.0, FuelGrade.G92, true)
        repo1.seedMaintenanceIfEmpty()
        val json = Backup(db1, settings).export()

        settings.update { it.copy(tankCapacityL = 55.0, btName = null, btAddress = null) }
        val db2 = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        Backup(db2, settings).import(json)
        val dao = db2.dao()
        assertEquals(1, dao.trips().size)
        assertEquals(12.5, dao.trips()[0].distanceKm, 1e-9)
        assertEquals(1, dao.refuels().size)
        assertEquals(9, dao.items().size)
        assertEquals(48.0, settings.current.tankCapacityL, 1e-9)
        assertEquals("Bluetooth music", settings.current.btName)
        db1.close(); db2.close()
    }
}

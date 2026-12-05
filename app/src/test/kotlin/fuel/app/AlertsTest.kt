package fuel.app

import android.app.NotificationManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import fuel.app.data.AlertState
import fuel.app.data.AppDatabase
import fuel.app.data.Repository
import fuel.app.data.Settings
import fuel.app.notify.AlertChecker
import fuel.app.notify.Alerts
import fuel.core.FuelGrade
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AlertsTest {
    private lateinit var ctx: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: Repository
    private lateinit var checker: AlertChecker
    private lateinit var settings: Settings
    private var now = 1_000_000L
    private val day = 86_400_000L

    @Before fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        Alerts.createChannels(ctx)
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        settings = Settings(ctx)
        repo = Repository(db, settings) { now }
        checker = AlertChecker(ctx, repo, AlertState(ctx)) { now }
    }

    @After fun tearDown() = db.close()

    private fun posted() = shadowOf(ctx.getSystemService(NotificationManager::class.java)).allNotifications.size

    @Test fun lowFuelOncePerRefuel() = runBlocking {
        repo.addRefuel(null, 40.0, FuelGrade.G92, full = true)
        now += 1000
        repo.saveTrip(now, now + 1, 600.0) // 55 - 42 = 13 L ≈ 24 %
        checker.checkFuel(); checker.checkFuel()
        assertEquals(1, posted())
    }

    @Test fun lowFuelEscalatesOnceToCritical() = runBlocking {
        repo.addRefuel(null, 40.0, FuelGrade.G92, full = true)
        now += 1000
        repo.saveTrip(now, now + 1, 600.0) // ≈ 24 % -> LOW
        checker.checkFuel()
        now += 1000
        repo.saveTrip(now, now + 1, 120.0) // 13 - 8.4 = 4.6 L ≈ 8 % -> CRITICAL
        checker.checkFuel(); checker.checkFuel()
        val texts = shadowOf(ctx.getSystemService(NotificationManager::class.java)).allNotifications
        assertEquals(1, texts.size) // same id: the critical alert replaces the low one
        assertTrue(texts.single().extras.getCharSequence("android.title").toString().contains("على الآخر"))
        assertTrue(texts.single().extras.getCharSequence("android.text").toString().contains("ج على الأقل"))
    }

    @Test fun noLowFuelAlertWhenUnknown() = runBlocking {
        repo.addRefuel(100.0, null, FuelGrade.G92, full = false)
        checker.checkFuel()
        assertEquals(0, posted())
    }

    @Test fun maintenanceNotRepeatedWithinWeek() = runBlocking {
        settings.update { it.copy(initialOdoKm = 0.0) }
        repo.seedMaintenanceIfEmpty()
        repo.saveTrip(now, now + 1, 4_700.0) // oil + oil filter due soon
        checker.checkMaintenance()
        val first = posted()
        assertEquals(2, first)
        now += 3 * day
        checker.checkMaintenance()
        assertEquals(first, posted())
    }
}

package fuel.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MaintenanceTest {
    private val day = 86_400_000L
    private val now = 1000 * day
    private fun item(km: Int?, months: Int?, lastOdo: Double = 10_000.0, lastDone: Long = now) =
        MaintenanceItem(1, "زيت", km, months, lastOdo, lastDone)

    @Test fun nineDefaults() {
        val d = DefaultMaintenance.items(12_000.0, now)
        assertEquals(9, d.size)
        assertEquals(listOf(5000, 5000, 10000, 20000, 60000, 40000, 20000, 40000, 40000), d.map { it.intervalKm })
        assertEquals(listOf(6, 6, 12, 24, 48, 36, null, 24, 24), d.map { it.intervalMonths })
        assertTrue(d.all { it.lastOdoKm == 12_000.0 && it.lastDoneMs == now })
    }

    @Test fun dueSoonByKm() {
        val s = MaintenanceCalculator.status(item(5000, 6), 14_600.0, now)
        assertEquals(400.0, s.kmLeft!!, 1e-9); assertTrue(s.dueSoon)
    }

    @Test fun notDueYet() = assertFalse(MaintenanceCalculator.status(item(5000, 6), 12_000.0, now).dueSoon)

    @Test fun dueSoonByTime() {
        val s = MaintenanceCalculator.status(item(5000, 6, lastDone = now - 170 * day), 10_100.0, now)
        assertEquals(10L, s.daysLeft); assertTrue(s.dueSoon)
    }

    @Test fun kmOnlyItemHasNoDays() = assertEquals(null, MaintenanceCalculator.status(item(20000, null), 11_000.0, now).daysLeft)

    @Test fun overdue() {
        val s = MaintenanceCalculator.status(item(5000, null), 15_300.0, now)
        assertEquals(-300.0, s.kmLeft!!, 1e-9); assertTrue(s.dueSoon)
    }

    @Test fun remindWeekly() {
        val s = MaintenanceCalculator.status(item(5000, null), 14_800.0, now)
        assertTrue(MaintenanceCalculator.shouldRemind(s, null, now))
        assertFalse(MaintenanceCalculator.shouldRemind(s, now - 3 * day, now))
        assertTrue(MaintenanceCalculator.shouldRemind(s, now - 7 * day, now))
    }

    @Test fun noRemindWhenNotDue() =
        assertFalse(MaintenanceCalculator.shouldRemind(MaintenanceCalculator.status(item(5000, null), 11_000.0, now), null, now))

    @Test fun sortedMostUrgentFirst() {
        val far = item(40000, null).copy(id = 2)
        val near = item(5000, null).copy(id = 3)
        assertEquals(listOf(3L, 2L), MaintenanceCalculator.sorted(listOf(far, near), 14_000.0, now).map { it.item.id })
    }
}

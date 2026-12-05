package fuel.app.notify

import android.content.Context
import fuel.app.data.AlertState
import fuel.app.data.Repository
import fuel.core.LowFuelRule
import fuel.core.MaintenanceCalculator
import fuel.core.TankState

/** Decides which fuel and maintenance alerts to show, without repeating them. */
class AlertChecker(
    private val ctx: Context,
    private val repo: Repository,
    private val state: AlertState,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun runAll() {
        checkFuel()
        checkMaintenance()
    }

    suspend fun checkFuel() {
        val d = repo.snapshot()
        val tank = d.tank as? TankState.Known ?: return
        val level = LowFuelRule.toAlert(tank, d.lastRefuelId, state.lowFuelAlertedForRefuelId, state.lowFuelAlertedLevel) ?: return
        Alerts.lowFuel(ctx, tank, level, d.refill)
        state.lowFuelAlertedForRefuelId = d.lastRefuelId
        state.lowFuelAlertedLevel = level
    }

    suspend fun checkMaintenance() {
        val now = clock()
        for (s in repo.maintenanceSnapshot()) {
            if (MaintenanceCalculator.shouldRemind(s, state.lastMaintenanceReminder(s.item.id), now)) {
                Alerts.maintenance(ctx, s)
                state.setMaintenanceReminder(s.item.id, now)
            }
        }
    }

    /** Called when an item is marked done, so the next due date starts a fresh reminder cycle. */
    fun resetMaintenance(itemId: Long) = state.setMaintenanceReminder(itemId, null)
}

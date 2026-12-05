package fuel.app.tracking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import fuel.app.Graph
import fuel.app.notify.Alerts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** "عربيتي" / "مش عربيتي" buttons on an auto-detected trip. */
class TripConfirmReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_CONFIRM = "fuel.app.TRIP_CONFIRM"
        const val ACTION_REJECT = "fuel.app.TRIP_REJECT"
        const val EXTRA_ID = "trip_id"
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1L).takeIf { it >= 0 } ?: return
        Graph.init(ctx)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_CONFIRM -> { Graph.repo.confirmTrip(id); Graph.alerts.runAll() }
                    ACTION_REJECT -> Graph.repo.deleteTrip(id)
                }
                Alerts.cancel(ctx, Alerts.ID_CONFIRM_BASE + id.toInt())
            } finally {
                pending.finish()
            }
        }
    }
}

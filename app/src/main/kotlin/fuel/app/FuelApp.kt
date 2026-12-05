package fuel.app

import android.app.Application
import fuel.app.notify.AlertWorker
import fuel.app.notify.Alerts
import fuel.app.tracking.TrackingModes

class FuelApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
        Alerts.createChannels(this)
        AlertWorker.schedule(this)
        TrackingModes.sync(this)
    }
}

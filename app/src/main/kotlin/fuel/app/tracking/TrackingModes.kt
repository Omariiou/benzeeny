package fuel.app.tracking

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import fuel.app.Graph

/** Applies the trip-recording switches in settings to the system. */
object TrackingModes {
    private const val TAG_ALIAS = "fuel.app.ui.TagToggleAlias"

    fun sync(ctx: Context) {
        DrivingDetector.sync(ctx)
        // The "بنزيني ⏯ مشوار" launcher icon exists only while the tag mode is on, so it does not clutter the launcher otherwise.
        val state = if (Graph.settings.current.tagEnabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        ctx.packageManager.setComponentEnabledSetting(
            ComponentName(ctx.packageName, TAG_ALIAS), state, PackageManager.DONT_KILL_APP
        )
    }
}

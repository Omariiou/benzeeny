package fuel.app.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import fuel.app.Graph

/**
 * "The app knows by itself": Google's activity recognition tells us when the phone enters or
 * leaves a vehicle. It cannot tell this car from a taxi, so trips it sees alone need confirming.
 */
object DrivingDetector {
    private const val ACTION = "fuel.app.ACTIVITY_TRANSITION"

    fun hasPermission(ctx: Context) = Build.VERSION.SDK_INT < 29 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    private fun pendingIntent(ctx: Context): PendingIntent {
        // Must be mutable: Play services writes the transition result into it.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        val i = Intent(ctx, DrivingReceiver::class.java).setAction(ACTION).setPackage(ctx.packageName)
        return PendingIntent.getBroadcast(ctx, 7, i, flags)
    }

    /** Registers or removes transition updates to match the setting. Safe to call repeatedly. */
    @SuppressLint("MissingPermission")
    fun sync(ctx: Context) {
        val client = ActivityRecognition.getClient(ctx)
        if (Graph.settings.current.autoEnabled && hasPermission(ctx)) {
            val req = ActivityTransitionRequest(
                listOf(ActivityTransition.ACTIVITY_TRANSITION_ENTER, ActivityTransition.ACTIVITY_TRANSITION_EXIT).map {
                    ActivityTransition.Builder().setActivityType(DetectedActivity.IN_VEHICLE).setActivityTransition(it).build()
                }
            )
            runCatching { client.requestActivityTransitionUpdates(req, pendingIntent(ctx)) }
        } else {
            runCatching { client.removeActivityTransitionUpdates(pendingIntent(ctx)) }
        }
    }
}

class DrivingReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (!ActivityTransitionResult.hasResult(intent)) return
        Graph.init(ctx)
        if (!Graph.settings.current.autoEnabled) return
        val last = ActivityTransitionResult.extractResult(intent)?.transitionEvents
            ?.lastOrNull { it.activityType == DetectedActivity.IN_VEHICLE } ?: return
        when (last.transitionType) {
            ActivityTransition.ACTIVITY_TRANSITION_ENTER -> TripService.start(ctx, TripSource.AUTO)
            ActivityTransition.ACTIVITY_TRANSITION_EXIT -> TripService.release(ctx, TripSource.AUTO)
        }
    }
}

/** Activity-transition registrations are lost on reboot and on app update; restore them. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Graph.init(ctx)
        TrackingModes.sync(ctx)
    }
}

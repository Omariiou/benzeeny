package fuel.app.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import fuel.app.Graph
import fuel.app.notify.Alerts
import fuel.core.GeoFix
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Foreground service that records one trip over GPS. */
class TripService : Service() {

    companion object {
        const val ACTION_START = "fuel.app.START"
        const val ACTION_DISCONNECTED = "fuel.app.DISCONNECTED"
        const val ACTION_STOP = "fuel.app.STOP"
        private const val EXTRA_SOURCE = "source"

        private val _active = MutableStateFlow(false)
        val active: StateFlow<Boolean> = _active
        private val _liveKm = MutableStateFlow(0.0)
        val liveKm: StateFlow<Double> = _liveKm
        private val _closing = MutableStateFlow(false)
        /** The car's signal is gone and the trip will close at the end of the grace period. */
        val closing: StateFlow<Boolean> = _closing

        /** Starts a trip, or adds [source] to the trip already running. */
        fun start(ctx: Context, source: TripSource) {
            val i = Intent(ctx, TripService::class.java).setAction(ACTION_START).putExtra(EXTRA_SOURCE, source.name)
            try {
                ContextCompat.startForegroundService(ctx, i)
            } catch (e: IllegalStateException) {
                // Android 12+ may refuse a background start; ask the driver to tap instead of failing silently.
                Alerts.tapToStart(ctx, source)
            }
        }

        /** [source] no longer vouches for the trip (Bluetooth dropped, phone left the car). */
        fun release(ctx: Context, source: TripSource) {
            if (_active.value) ctx.startService(
                Intent(ctx, TripService::class.java).setAction(ACTION_DISCONNECTED).putExtra(EXTRA_SOURCE, source.name)
            )
        }

        fun stop(ctx: Context) {
            if (_active.value) ctx.startService(Intent(ctx, TripService::class.java).setAction(ACTION_STOP))
        }

        /** Tag press: start a trip if none is running, otherwise end it. */
        fun toggle(ctx: Context, source: TripSource) = if (_active.value) stop(ctx) else start(ctx, source)

        private fun Intent?.source(): TripSource =
            this?.getStringExtra(EXTRA_SOURCE)?.let { runCatching { TripSource.valueOf(it) }.getOrNull() } ?: TripSource.MANUAL
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val controller = TripController(System::currentTimeMillis)
    private val location by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private var locationOn = false

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            for (l in result.locations) controller.onFix(GeoFix(l.latitude, l.longitude, l.accuracy, l.time))
            _liveKm.value = controller.currentKm
        }
    }

    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
        controller.onTripClosed = { start, end, km, src, confirm -> finishTrip(start, end, km, src, confirm) }
        scope.launch {
            while (isActive) {
                delay(10_000)
                controller.tick()
                _closing.value = controller.closing
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (!goForeground(intent.source())) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                Alerts.cancel(this, Alerts.ID_TAP_TO_START)
                controller.onStart(intent.source())
                _active.value = true
                startLocation()
            }
            ACTION_DISCONNECTED -> controller.onRelease(intent.source())
            ACTION_STOP -> controller.manualStop()
            else -> if (!controller.active) stopSelf()
        }
        _closing.value = controller.closing
        return START_NOT_STICKY
    }

    private fun goForeground(source: TripSource): Boolean {
        val stop = PendingIntent.getService(
            this, 1, Intent(this, TripService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return try {
            val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
            ServiceCompat.startForeground(this, Alerts.ID_RECORDING, Alerts.recording(this, stop), type)
            true
        } catch (e: Exception) {
            // Missing location permission or a background-start refusal.
            Alerts.tapToStart(this, source)
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocation() {
        if (locationOn) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3_000)
            .setMinUpdateDistanceMeters(10f)
            .build()
        location.requestLocationUpdates(req, callback, Looper.getMainLooper())
        locationOn = true
    }

    private fun stopLocation() {
        if (locationOn) location.removeLocationUpdates(callback)
        locationOn = false
    }

    private fun finishTrip(startMs: Long, endMs: Long, km: Double, sources: Set<TripSource>, needsConfirm: Boolean) {
        stopLocation()
        scope.launch {
            val id = Graph.repo.saveTrip(startMs, endMs, km, sources.joinToString(",") { it.name }, needsConfirm)
            if (id != null) {
                val row = Graph.repo.rowFor(km)
                if (needsConfirm) Alerts.confirmTrip(this@TripService, id, km, row.liters, row.egp)
                else Alerts.tripSummary(this@TripService, km, row.liters, row.egp)
            }
            Graph.alerts.runAll()
            _active.value = false
            _closing.value = false
            _liveKm.value = 0.0
            ServiceCompat.stopForeground(this@TripService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        stopLocation()
        _active.value = false
        _closing.value = false
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

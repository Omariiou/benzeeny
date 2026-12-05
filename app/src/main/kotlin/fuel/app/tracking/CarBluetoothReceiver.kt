package fuel.app.tracking

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import fuel.app.Graph

/** Starts and ends trips when the phone connects to / disconnects from the car's Bluetooth. */
class CarBluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Graph.init(ctx)
        val settings = Graph.settings.current
        if (!settings.btEnabled) return
        val target = settings.btAddress ?: return
        val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
        if (device?.address != target) return
        when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> TripService.start(ctx, TripSource.BLUETOOTH)
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> TripService.release(ctx, TripSource.BLUETOOTH)
        }
    }
}

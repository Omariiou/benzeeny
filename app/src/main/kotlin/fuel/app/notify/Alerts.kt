package fuel.app.notify

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import fuel.app.R
import fuel.app.ui.MainActivity
import fuel.core.DueStatus
import fuel.core.FuelGrade
import fuel.core.TankState
import java.util.Locale

object Alerts {
    const val CH_RECORDING = "recording"
    const val CH_TRIPS = "trips"
    const val CH_ALERTS = "alerts"

    const val ID_RECORDING = 1
    const val ID_TAP_TO_START = 2
    const val ID_TRIP = 10
    const val ID_LOW_FUEL = 20
    const val ID_PRICE = 30
    private const val ID_MAINTENANCE_BASE = 1000

    fun createChannels(ctx: Context) {
        NotificationManagerCompat.from(ctx).createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(CH_RECORDING, NotificationManagerCompat.IMPORTANCE_LOW).setName("تسجيل المشوار").build(),
                NotificationChannelCompat.Builder(CH_TRIPS, NotificationManagerCompat.IMPORTANCE_DEFAULT).setName("ملخص المشاوير").build(),
                NotificationChannelCompat.Builder(CH_ALERTS, NotificationManagerCompat.IMPORTANCE_HIGH).setName("تنبيهات البنزين والصيانة").build(),
            )
        )
    }

    fun recording(ctx: Context, stopIntent: PendingIntent): Notification =
        base(ctx, CH_RECORDING, "بيسجّل المشوار", "التطبيق بيحسب المسافة بالـ GPS")
            .setOngoing(true)
            .addAction(0, "اقفل المشوار", stopIntent)
            .build()

    fun tripSummary(ctx: Context, km: Double, liters: Double, egp: Double) = post(
        ctx, ID_TRIP,
        base(ctx, CH_TRIPS, "المشوار خلص", "${fmt(km, 1)} كم · ${fmt(liters, 1)} لتر · ${fmt(egp, 0)} ج").build()
    )

    fun lowFuel(ctx: Context, s: TankState.Known) = post(
        ctx, ID_LOW_FUEL,
        base(ctx, CH_ALERTS, "البنزين قرب يخلص", "فاضل حوالي ${s.percent}٪ · تقدر تمشي حوالي ${fmt(s.rangeKm, 0)} كم (تقديري)").build()
    )

    fun maintenance(ctx: Context, s: DueStatus) {
        val km = s.kmLeft
        val days = s.daysLeft
        val text = when {
            km != null && km < 0 -> "متأخر ${fmt(-km, 0)} كم"
            km != null && km <= 500 -> "باقي ${fmt(km, 0)} كم"
            days != null && days < 0 -> "متأخر ${-days} يوم"
            days != null -> "باقي $days يوم"
            else -> "قرب ميعاده"
        }
        post(ctx, ID_MAINTENANCE_BASE + s.item.id.toInt(), base(ctx, CH_ALERTS, "صيانة: ${s.item.name}", text).build())
    }

    fun priceUpdated(ctx: Context, grade: FuelGrade, price: Double) = post(
        ctx, ID_PRICE,
        base(ctx, CH_ALERTS, "سعر البنزين اتغيّر", "سعر ${gradeLabel(grade)} بقى ${fmt(price, 2)} ج، حدّثته").build()
    )

    fun tapToStart(ctx: Context) = post(
        ctx, ID_TAP_TO_START,
        base(ctx, CH_ALERTS, "العربية اتوصلت", "اضغط لبدء تسجيل المشوار", MainActivity.ACTION_START_TRIP).build()
    )

    fun cancel(ctx: Context, id: Int) = NotificationManagerCompat.from(ctx).cancel(id)

    private fun base(ctx: Context, channel: String, title: String, text: String, action: String? = null): NotificationCompat.Builder {
        val open = Intent(ctx, MainActivity::class.java).setAction(action ?: Intent.ACTION_MAIN)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(ctx, action.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_fuel)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
    }

    private fun post(ctx: Context, id: Int, n: Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        try {
            NotificationManagerCompat.from(ctx).notify(id, n)
        } catch (_: SecurityException) {
        }
    }
}

fun gradeLabel(g: FuelGrade) = when (g) {
    FuelGrade.G80 -> "بنزين ٨٠"
    FuelGrade.G92 -> "بنزين ٩٢"
    FuelGrade.G95 -> "بنزين ٩٥"
}

fun fmt(v: Double, digits: Int): String = String.format(Locale.US, "%.${digits}f", v)

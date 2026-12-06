package fuel.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fuel.app.Graph
import fuel.app.notify.fmt
import fuel.app.tracking.TripSource
import fuel.core.parseNumber
import kotlinx.coroutines.launch
import java.util.Calendar

private const val DAY_MS = 24 * 60 * 60 * 1000L

/** The time to file a missed trip under: now for today, midday for an earlier day. */
private fun tripTime(dayStartMs: Long?): Long {
    if (dayStartMs == null) return System.currentTimeMillis()
    return Calendar.getInstance().apply {
        timeInMillis = dayStartMs
        set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

private fun startOfToday(): Long = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

/**
 * Add a trip the phone missed: the distance, or the odometer at its start and end, and the day.
 * Warns when an odometer gap was recorded recently, since it may already hold the same km.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTripDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val trips by remember { Graph.repo.trips() }.collectAsStateWithLifecycle(emptyList())

    var byOdometer by remember { mutableStateOf(false) }
    var km by remember { mutableStateOf("") }
    var from by remember { mutableStateOf("") }
    var to by remember { mutableStateOf("") }
    var day by remember { mutableStateOf(0) }            // 0 today, 1 yesterday, 2 picked
    var picked by remember { mutableStateOf<Long?>(null) }
    var showPicker by remember { mutableStateOf(false) }
    var moveOdometer by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    val distance: Double? = if (byOdometer) {
        val a = parseNumber(from); val b = parseNumber(to)
        if (a != null && b != null && b > a) b - a else null
    } else parseNumber(km)?.takeIf { it > 0 }

    val dayStart: Long? = when (day) {
        1 -> startOfToday() - DAY_MS
        2 -> picked
        else -> null
    }
    val recentGap = trips.firstOrNull {
        it.sources.split(',').contains(TripSource.ODOMETER.name) && it.trip.startMs > System.currentTimeMillis() - 7 * DAY_MS
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ضيف مشوار") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("لمشوار ما اتسجّلش. هيتخصم من التانك ويتحسب في الشهر.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)

                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(!byOdometer, { byOdometer = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("المسافة") }
                    SegmentedButton(byOdometer, { byOdometer = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("من العداد") }
                }
                if (byOdometer) {
                    NumberField("العداد في الأول", from) { from = it; error = null }
                    NumberField("العداد في الآخر", to) { to = it; error = null }
                    distance?.let { Text("المسافة: ${fmt(it, 1)} كم", color = MaterialTheme.colorScheme.primary) }
                } else {
                    NumberField("المسافة (كم)", km) { km = it; error = null }
                }

                Text("كان إمتى؟", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(day == 0, { day = 0 }, { Text("النهارده") })
                    FilterChip(day == 1, { day = 1 }, { Text("امبارح") })
                    FilterChip(day == 2, { showPicker = true }, { Text(picked?.let { formatDay(it) } ?: "يوم تاني") })
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("زوّد عداد البرنامج", style = MaterialTheme.typography.bodyMedium)
                        Text("اقفلها لو سجّلت عداد العربية بعد المشوار ده", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = moveOdometer, onCheckedChange = { moveOdometer = it })
                }

                recentGap?.let {
                    Text(
                        "فيه «فرق عداد» ${fmt(it.trip.distanceKm, 0)} كم يوم ${formatDay(it.trip.startMs)}. " +
                            "لو المشوار ده جواه، امسح فرق العداد من السجل الأول عشان ما يتحسبش مرتين.",
                        style = MaterialTheme.typography.bodySmall, color = Warning,
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !saving, onClick = {
                val d = distance
                if (d == null) {
                    error = if (byOdometer) "رقم الآخر لازم يكون أكبر من الأول" else "اكتب المسافة"
                    return@TextButton
                }
                saving = true
                scope.launch {
                    val id = Graph.repo.addMissedTrip(d, tripTime(dayStart), moveOdometer)
                    if (id == null) {
                        saving = false
                        error = "المسافة صغيرة أوي"
                        return@launch
                    }
                    Graph.alerts.runAll()
                    Toast.makeText(ctx, "اتضاف مشوار ${fmt(d, 1)} كم", Toast.LENGTH_SHORT).show()
                    onDismiss()
                }
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )

    if (showPicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = picked ?: System.currentTimeMillis(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= System.currentTimeMillis()
            },
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { utc ->
                        // The picker returns UTC midnight; read it as that calendar day here.
                        val c = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = utc }
                        picked = Calendar.getInstance().apply {
                            clear(); set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
                        }.timeInMillis
                        day = 2
                    }
                    showPicker = false
                }) { Text("تمام") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("إلغاء") } },
        ) { DatePicker(state) }
    }
}

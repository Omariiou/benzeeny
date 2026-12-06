package fuel.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fuel.app.Graph
import fuel.app.data.TripRow
import fuel.app.notify.fmt
import fuel.app.notify.fmtN
import fuel.app.notify.gradeLabel
import fuel.app.tracking.TripSource
import fuel.core.Refuel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** One line of the log: a trip or a refuel. */
private sealed interface Entry {
    val timeMs: Long
    val key: String
    data class T(val r: TripRow) : Entry { override val timeMs get() = r.trip.startMs; override val key get() = "t${r.trip.id}" }
    data class F(val f: Refuel) : Entry { override val timeMs get() = f.timeMs; override val key get() = "r${f.id}" }
}

/** Trips and refuels on one timeline, newest first, grouped by day. Wrong entries can be deleted. */
@Composable
fun LogScreen() {
    val scope = rememberCoroutineScope()
    val trips by remember { Graph.repo.trips() }.collectAsStateWithLifecycle(emptyList())
    val refuels by remember { Graph.repo.refuels() }.collectAsStateWithLifecycle(emptyList())
    var confirm by remember { mutableStateOf<Pair<String, suspend () -> Unit>?>(null) }
    var adding by remember { mutableStateOf(false) }

    val days = remember(trips, refuels) {
        (trips.map { Entry.T(it) } + refuels.map { Entry.F(it) })
            .sortedByDescending { it.timeMs }
            .groupBy { dayStart(it.timeMs) }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp)) {
            if (days.isEmpty()) item {
                Text("لسه مفيش مشاوير ولا تفويلات", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            days.forEach { (day, entries) ->
                item(key = "d$day") {
                    val km = entries.filterIsInstance<Entry.T>().sumOf { it.r.trip.distanceKm }
                    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 6.dp)) {
                        Text(dayLabel(day), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary)
                        if (km > 0) Text("${fmt(km, 1)} كم", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(entries, key = { it.key }) { e ->
                    when (e) {
                        is Entry.T -> TripLine(e.r,
                            onConfirm = { scope.launch { Graph.repo.confirmTrip(e.r.trip.id); Graph.alerts.runAll() } },
                            onDelete = { confirm = Pair("تمسح المشوار ده؟", suspend { Graph.repo.deleteTrip(e.r.trip.id) }) })
                        is Entry.F -> RefuelLine(e.f) {
                            confirm = Pair("تمسح التفويلة دي؟", suspend { Graph.repo.deleteRefuel(e.f.id) })
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { adding = true },
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text("مشوار") },
            modifier = Modifier.align(Alignment.BottomStart).padding(16.dp),
        )
    }

    if (adding) AddTripDialog { adding = false }

    confirm?.let { (question, action) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(question) },
            confirmButton = { TextButton(onClick = { scope.launch { action(); confirm = null } }) { Text("امسح") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("إلغاء") } },
        )
    }
}

@Composable
private fun TripLine(r: TripRow, onConfirm: () -> Unit, onDelete: () -> Unit) {
    val sources = r.sources.split(',').mapNotNull { n -> TripSource.values().firstOrNull { it.name == n } }
    Line(
        icon = sourceIcon(sources.firstOrNull()),
        title = "${fmt(r.trip.distanceKm, 1)} كم",
        trailing = "${fmtN(r.egp, 0)} ج",
        sub = (listOf(time(r.trip.startMs), "${fmt(r.liters, 1)} لتر") + sources.map { it.label }).joinToString(" · "),
        onDelete = onDelete,
    ) {
        if (r.needsConfirm) Row(verticalAlignment = Alignment.CenterVertically) {
            Text("مستني تأكيد — مش متحسب", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onConfirm) { Text("عربيتي") }
        }
    }
}

@Composable
private fun RefuelLine(f: Refuel, onDelete: () -> Unit) = Line(
    icon = Icons.Filled.Star,
    title = "فوّلت ${fmt(f.liters, 1)} لتر",
    trailing = "${fmtN(f.egp, 0)} ج",
    sub = listOfNotNull(time(f.timeMs), gradeLabel(f.grade), "على الآخر".takeIf { f.full },
        f.odoKm?.let { "العداد ${fmtN(it, 0)}" }).joinToString(" · "),
    accent = true,
    onDelete = onDelete,
)

@Composable
private fun Line(
    icon: ImageVector,
    title: String,
    trailing: String,
    sub: String,
    accent: Boolean = false,
    onDelete: () -> Unit,
    extra: @Composable () -> Unit = {},
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
    ) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, Modifier.size(18.dp),
                tint = if (accent) MaterialTheme.colorScheme.primary else muted)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                        color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    Text(trailing, style = MaterialTheme.typography.bodyMedium)
                }
                Text(sub, style = MaterialTheme.typography.bodySmall, color = muted)
                extra()
            }
            IconButton(onClick = onDelete, Modifier.size(36.dp)) {
                Icon(Icons.Filled.Close, contentDescription = "امسح", Modifier.size(16.dp), tint = muted.copy(alpha = 0.6f))
            }
        }
    }
}

private fun sourceIcon(s: TripSource?): ImageVector = when (s) {
    TripSource.BLUETOOTH -> Icons.Filled.Phone
    TripSource.AUTO -> Icons.Filled.LocationOn
    TripSource.TAG -> Icons.Filled.Star
    TripSource.ODOMETER -> Icons.Filled.Info
    TripSource.ADDED -> Icons.Filled.Edit
    else -> Icons.Filled.PlayArrow
}

private fun dayStart(ms: Long): Long = Calendar.getInstance().apply {
    timeInMillis = ms
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun dayLabel(start: Long): String {
    val today = dayStart(System.currentTimeMillis())
    return when {
        start == today -> "النهارده"
        start == dayStart(today - 1) -> "امبارح"
        else -> formatDay(start)
    }
}

private fun time(ms: Long): String = SimpleDateFormat("h:mm a", Locale("ar")).format(Date(ms))

fun formatDay(ms: Long): String = SimpleDateFormat("EEEE d MMMM", Locale("ar")).format(Date(ms))

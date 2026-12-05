package fuel.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fuel.app.Graph
import fuel.app.notify.fmt
import fuel.app.notify.gradeLabel
import fuel.app.tracking.TripSource
import kotlinx.coroutines.launch

/** Trips and refuels, newest first; wrong entries can be deleted. */
@Composable
fun LogScreen() {
    val scope = rememberCoroutineScope()
    val trips by remember { Graph.repo.trips() }.collectAsStateWithLifecycle(emptyList())
    val refuels by remember { Graph.repo.refuels() }.collectAsStateWithLifecycle(emptyList())
    var confirm by remember { mutableStateOf<Pair<String, suspend () -> Unit>?>(null) }

    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
        item { Header("المشاوير") }
        if (trips.isEmpty()) item { Empty("لسه مفيش مشاوير متسجّلة") }
        items(trips, key = { "t${it.trip.id}" }) { r ->
            ListItem(
                headlineContent = { Text("${fmt(r.trip.distanceKm, 1)} كم · ${fmt(r.egp, 0)} ج") },
                supportingContent = {
                    Column {
                        Text("${formatDate(r.trip.startMs)} · ${fmt(r.liters, 1)} لتر" + sourceLabel(r.sources)?.let { " · $it" }.orEmpty())
                        if (r.needsConfirm) Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("مستني تأكيد — مش متحسب", color = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(8.dp))
                            TextButton(onClick = { scope.launch { Graph.repo.confirmTrip(r.trip.id); Graph.alerts.runAll() } }) { Text("عربيتي") }
                        }
                    }
                },
                trailingContent = {
                    IconButton(onClick = { confirm = Pair("تمسح المشوار ده؟", suspend { Graph.repo.deleteTrip(r.trip.id) }) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "امسح")
                    }
                },
            )
            HorizontalDivider()
        }
        item { Header("التفويلات") }
        if (refuels.isEmpty()) item { Empty("لسه مفيش تفويلات") }
        items(refuels, key = { "r${it.id}" }) { f ->
            ListItem(
                headlineContent = { Text("${fmt(f.liters, 1)} لتر · ${fmt(f.egp, 0)} ج" + if (f.full) " · على الآخر" else "") },
                supportingContent = { Text("${formatDate(f.timeMs)} · ${gradeLabel(f.grade)}") },
                trailingContent = {
                    IconButton(onClick = { confirm = Pair("تمسح التفويلة دي؟", suspend { Graph.repo.deleteRefuel(f.id) }) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "امسح")
                    }
                },
            )
            HorizontalDivider()
        }
    }

    confirm?.let { (question, action) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(question) },
            confirmButton = { TextButton(onClick = { scope.launch { action(); confirm = null } }) { Text("امسح") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("إلغاء") } },
        )
    }
}

private fun sourceLabel(sources: String): String? =
    sources.split(',').mapNotNull { n -> TripSource.values().firstOrNull { it.name == n }?.label }
        .takeIf { it.isNotEmpty() }?.joinToString(" + ")

@Composable
private fun Header(text: String) =
    Text(text, Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary)

@Composable
private fun Empty(text: String) =
    Text(text, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)

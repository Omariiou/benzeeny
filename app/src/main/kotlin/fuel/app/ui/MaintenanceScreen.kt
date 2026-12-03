package fuel.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fuel.app.Graph
import fuel.app.notify.fmt
import fuel.core.DueStatus
import fuel.core.MaintenanceItem
import fuel.core.parseNumber
import kotlinx.coroutines.launch

fun statusText(s: DueStatus): String {
    val parts = mutableListOf<String>()
    s.kmLeft?.let { parts += if (it < 0) "متأخر ${fmt(-it, 0)} كم" else "باقي ${fmt(it, 0)} كم" }
    s.daysLeft?.let { parts += if (it < 0) "متأخر ${-it} يوم" else "باقي $it يوم" }
    return parts.joinToString(" · ")
}

@Composable
fun MaintenanceScreen() {
    val scope = rememberCoroutineScope()
    val list by remember { Graph.repo.maintenance() }.collectAsStateWithLifecycle(emptyList())
    var editing by remember { mutableStateOf<MaintenanceItem?>(null) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.item.id }) { s ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(s.item.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            IconButton(onClick = { editing = s.item }) { Icon(Icons.Filled.Edit, contentDescription = "عدّل") }
                        }
                        Text(statusText(s), color = if (s.dueSoon) Warning else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            listOfNotNull(
                                s.item.intervalKm?.let { "كل $it كم" },
                                s.item.intervalMonths?.let { "أو كل $it شهر" },
                            ).joinToString(" "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = {
                            scope.launch {
                                Graph.repo.markDone(s.item.id)
                                Graph.alerts.resetMaintenance(s.item.id)
                            }
                        }) { Text("اتغيّر النهارده") }
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { editing = MaintenanceItem(0, "", 5000, null, 0.0, 0) },
            modifier = Modifier.align(Alignment.BottomStart).padding(20.dp),
        ) { Icon(Icons.Filled.Add, contentDescription = "ضيف بند") }
    }

    editing?.let { item -> ItemDialog(item) { editing = null } }
}

@Composable
private fun ItemDialog(item: MaintenanceItem, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val isNew = item.id == 0L
    var name by remember { mutableStateOf(item.name) }
    var km by remember { mutableStateOf(item.intervalKm?.toString() ?: "") }
    var months by remember { mutableStateOf(item.intervalMonths?.toString() ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "بند جديد" else "عدّل البند") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("الاسم") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                NumberField("كل كام كيلو", km) { km = it }
                NumberField("أو كل كام شهر (اختياري)", months) { months = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (!isNew) TextButton(onClick = { scope.launch { Graph.repo.deleteItem(item.id); onDismiss() } }) {
                    Text("امسح البند", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val k = parseNumber(km)?.toInt()?.takeIf { it > 0 }
                val m = parseNumber(months)?.toInt()?.takeIf { it > 0 }
                when {
                    name.isBlank() -> error = "اكتب اسم البند"
                    k == null && m == null -> error = "اكتب الكيلومترات أو الشهور"
                    else -> scope.launch {
                        val base = if (isNew) item.copy(lastOdoKm = Graph.repo.currentOdometer(), lastDoneMs = System.currentTimeMillis()) else item
                        Graph.repo.upsertItem(base.copy(name = name.trim(), intervalKm = k, intervalMonths = m))
                        onDismiss()
                    }
                }
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

package fuel.app.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fuel.app.Graph
import fuel.app.notify.fmt
import fuel.app.notify.gradeLabel
import fuel.core.FuelGrade
import fuel.core.parseNumber
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by Graph.settings.flow.collectAsStateWithLifecycle()
    val dash by remember { Graph.repo.dashboard() }.collectAsStateWithLifecycle(initialValue = null)
    var pickBt by remember { mutableStateOf(false) }
    var tank by remember { mutableStateOf(fmt(s.tankCapacityL, 0)) }
    val prices = remember { mutableStateMapOf<FuelGrade, String>().apply { FuelGrade.values().forEach { put(it, fmt(s.prices.price(it), 2)) } } }
    var odo by remember { mutableStateOf("") }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val json = Graph.backup.export()
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
            }.onSuccess { Toast.makeText(ctx, "اتحفظت النسخة الاحتياطية", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(ctx, "ما قدرتش أحفظ الملف", Toast.LENGTH_LONG).show() }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val json = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: error("empty")
                Graph.backup.import(json)
            }.onSuccess { Toast.makeText(ctx, "رجّعت البيانات من النسخة الاحتياطية", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(ctx, "الملف ده مش نسخة احتياطية صالحة", Toast.LENGTH_LONG).show() }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Section("بلوتوث العربية")
        Text(s.btName ?: "مش متحدد — المشاوير هتتسجّل يدوي بس")
        OutlinedButton(onClick = { pickBt = true }) { Text("اختار جهاز") }

        Section("العربية")
        NumberField("سعة التانك (لتر)", tank) {
            tank = it
            parseNumber(it)?.takeIf { v -> v > 0 }?.let { v -> Graph.settings.update { c -> c.copy(tankCapacityL = v) } }
        }
        Text("نوع البنزين المعتاد")
        GradeChips(s.defaultGrade) { g -> Graph.settings.update { it.copy(defaultGrade = g) } }

        Section("أسعار اللتر (جنيه)")
        Text("بتتحدّث لوحدها لما تكتب المبلغ واللترات في التفويلة", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        FuelGrade.values().forEach { g ->
            NumberField(gradeLabel(g), prices[g] ?: "") {
                prices[g] = it
                parseNumber(it)?.takeIf { v -> v > 0 }?.let { v -> Graph.settings.update { c -> c.copy(prices = c.prices.with(g, v)) } }
            }
        }

        Section("العداد")
        Text("عداد التطبيق دلوقتي: ${fmt(dash?.odoKm ?: 0.0, 0)} كم")
        NumberField("صحّحه من عداد العربية", odo) { odo = it }
        OutlinedButton(onClick = {
            parseNumber(odo)?.takeIf { it >= 0 }?.let { v ->
                scope.launch { Graph.repo.setOdometer(v); odo = ""; Toast.makeText(ctx, "اتصحّح العداد", Toast.LENGTH_SHORT).show() }
            }
        }) { Text("صحّح") }

        Section("معدل الاستهلاك")
        dash?.let {
            Text("${fmt(it.rateL100, 1)} لتر/١٠٠ كم" + if (it.measurements == 0) " (افتراضي)" else " (من ${it.measurements} قياس)")
        }

        Section("نسخة احتياطية")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { exporter.launch("benzeeny-backup.json") }) { Text("احفظ نسخة") }
            OutlinedButton(onClick = { importer.launch(arrayOf("application/json", "*/*")) }) { Text("رجّع نسخة") }
        }

        Section("الصلاحيات")
        OutlinedButton(onClick = { Graph.settings.update { it.copy(onboarded = false) } }) { Text("اعمل خطوات الإعداد تاني") }
    }

    if (pickBt) BtPickerDialog(ctx, onPick = { d ->
        Graph.settings.update { it.copy(btAddress = d.address, btName = d.name) }
        pickBt = false
    }, onDismiss = { pickBt = false })
}

@Composable
private fun Section(title: String) =
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)

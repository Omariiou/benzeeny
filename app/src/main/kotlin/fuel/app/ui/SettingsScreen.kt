package fuel.app.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import fuel.app.notify.fmtN
import fuel.app.tracking.DrivingDetector
import fuel.app.tracking.TrackingModes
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
    var odoReset by remember { mutableStateOf(false) }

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
                TrackingModes.sync(ctx)
            }.onSuccess { Toast.makeText(ctx, "رجّعت البيانات من النسخة الاحتياطية", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(ctx, "الملف ده مش نسخة احتياطية صالحة", Toast.LENGTH_LONG).show() }
        }
    }

    fun setMode(change: (fuel.app.data.CarSettings) -> fuel.app.data.CarSettings) {
        Graph.settings.update(change)
        TrackingModes.sync(ctx)
    }
    val arPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) setMode { it.copy(autoEnabled = true) }
        else Toast.makeText(ctx, "محتاج صلاحية \"النشاط البدني\" عشان يعرف إنك راكب عربية", Toast.LENGTH_LONG).show()
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Group("طرق تسجيل المشوار") {
        Hint("تقدر تشغّل أكتر من طريقة مع بعض. لو اتنين لقطوا نفس المشوار، بيتحسب مرة واحدة.")

        ModeRow("يدوي", "زرار «ابدأ مشوار» في الرئيسية، و«+ مشوار» لمشوار اتنسى. شغّال دايمًا.", checked = true, enabled = false) {}

        ModeRow("بلوتوث العربية", s.btName?.let { "بيبدأ لما التليفون يتوصل بـ $it" } ?: "اختار جهاز البلوتوث الأول",
            checked = s.btEnabled) { on -> setMode { it.copy(btEnabled = on) } }
        if (s.btEnabled) OutlinedButton(onClick = { pickBt = true }) { Text(if (s.btName == null) "اختار جهاز" else "غيّر الجهاز") }

        ModeRow("البرنامج يعرف لوحده", "التليفون يحس إنك راكب عربية. مش بيفرّق عربيتك من أوبر، فكل مشوار بيستنى تأكيدك.",
            checked = s.autoEnabled) { on ->
            if (on && !DrivingDetector.hasPermission(ctx) && Build.VERSION.SDK_INT >= 29) {
                arPermission.launch(Manifest.permission.ACTIVITY_RECOGNITION)
            } else setMode { it.copy(autoEnabled = on) }
        }

        ModeRow("سمارت تاج", "بيضيف أيقونة «بنزيني ⏯ مشوار». ضغطة تبدأ المشوار والضغطة اللي بعدها تقفله.",
            checked = s.tagEnabled) { on -> setMode { it.copy(tagEnabled = on) } }
        if (s.tagEnabled) Hint(
            "الربط في SmartThings: افتح التاج ← Automation ← Pressed ← اختار روتين من Modes and Routines. " +
                "الروتين ده اعمله في Modes and Routines وخلّي فعله «فتح تطبيق» واختار «بنزيني ⏯ مشوار»."
        )

        }
        Group("العربية") {
        NumberField("سعة التانك (لتر)", tank) {
            tank = it
            parseNumber(it)?.takeIf { v -> v > 0 }?.let { v -> Graph.settings.update { c -> c.copy(tankCapacityL = v) } }
        }
        Text("نوع البنزين المعتاد")
        GradeChips(s.defaultGrade) { g -> Graph.settings.update { it.copy(defaultGrade = g) } }

        }
        Group("أسعار اللتر (جنيه)") {
        Text("بتتحدّث لوحدها لما تكتب المبلغ واللترات في التفويلة", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        FuelGrade.values().forEach { g ->
            NumberField(gradeLabel(g), prices[g] ?: "") {
                prices[g] = it
                parseNumber(it)?.takeIf { v -> v > 0 }?.let { v -> Graph.settings.update { c -> c.copy(prices = c.prices.with(g, v)) } }
            }
        }

        }
        Group("العداد") {
        Text("عداد البرنامج دلوقتي: ${fmtN(dash?.odoKm ?: 0.0, 0)} كم")
        Text("صوّر عداد العربية أو اكتبه، بعد ما حد تاني يسوقها مثلًا. أي كيلومترات ما اتسجّلتش هتتحسب.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val expected = dash?.odoKm ?: 0.0
        OdometerInput("عداد العربية الإجمالي (الرقم الكبير)", expected, odo, { odo = it }, odoReset) { odoReset = it }
        OutlinedButton(enabled = odo.isNotBlank() && odometerReady(odo, expected, odoReset), onClick = {
            parseNumber(odo)?.takeIf { it >= 0 }?.let { v ->
                scope.launch {
                    val added = Graph.repo.recordOdometer(v, odoReset)
                    odo = ""; odoReset = false
                    Toast.makeText(ctx, if (added > 0) "اتسجّل ${fmt(added, 0)} كم من فرق العداد" else "اتصحّح العداد", Toast.LENGTH_SHORT).show()
                }
            }
        }) { Text("سجّل القراءة") }

        }
        Group("معدل الاستهلاك") {
        dash?.let {
            Text("${fmt(it.rateL100, 1)} لتر/١٠٠ كم" + if (it.measurements == 0) " (افتراضي)" else " (من ${it.measurements} قياس)")
        }

        }
        Group("نسخة احتياطية") {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { exporter.launch("benzeeny-backup.json") }) { Text("احفظ نسخة") }
            OutlinedButton(onClick = { importer.launch(arrayOf("application/json", "*/*")) }) { Text("رجّع نسخة") }
        }

        }
        Group("الصلاحيات") {
        OutlinedButton(onClick = { Graph.settings.update { it.copy(onboarded = false) } }) { Text("اعمل خطوات الإعداد تاني") }
        }
    }

    if (pickBt) BtPickerDialog(ctx, onPick = { d ->
        Graph.settings.update { it.copy(btAddress = d.address, btName = d.name) }
        pickBt = false
    }, onDismiss = { pickBt = false })
}

@Composable
private fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun ModeRow(title: String, desc: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Hint(desc)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/** One settings section: a titled card, so the page reads as a few blocks instead of one long list. */
@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

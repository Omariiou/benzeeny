package fuel.app.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import fuel.app.Graph
import fuel.app.notify.fmt
import fuel.core.FuelGrade
import fuel.core.parseNumber
import kotlinx.coroutines.launch

private const val STEPS = 5

@Composable
fun OnboardingScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val current = Graph.settings.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    var pickBt by remember { mutableStateOf(false) }
    var btName by rememberSaveable { mutableStateOf(current.btName) }
    var btAddress by rememberSaveable { mutableStateOf(current.btAddress) }
    var tank by rememberSaveable { mutableStateOf(fmt(current.tankCapacityL, 0)) }
    var odo by rememberSaveable { mutableStateOf(if (current.initialOdoKm > 0) fmt(current.initialOdoKm, 0) else "") }
    var grade by rememberSaveable { mutableStateOf(current.defaultGrade) }
    var error by remember { mutableStateOf<String?>(null) }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("خطوة ${step + 1} من $STEPS", color = MaterialTheme.colorScheme.onSurfaceVariant)
        when (step) {
            0 -> Step("الموقع", "التطبيق محتاج الموقع عشان يحسب مسافة المشوار بالـ GPS. اختار «أثناء استخدام التطبيق».") {
                Button(onClick = {
                    permissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }) { Text("اسمح بالموقع") }
            }
            1 -> Step("الموقع في الخلفية", "عشان يسجّل المشوار والموبايل في جيبك والشاشة مقفولة. في الصفحة اللي هتفتح اختار «السماح طوال الوقت» (Allow all the time).") {
                if (Build.VERSION.SDK_INT >= 29) {
                    Button(onClick = { permissions.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) }) { Text("اسمح طول الوقت") }
                } else {
                    Text("موبايلك مش محتاج الخطوة دي.")
                }
            }
            2 -> Step("البلوتوث والإشعارات", "البلوتوث عشان يعرف إنك ركبت العربية، والإشعارات عشان ينبّهك لما البنزين يقرب يخلص أو ميعاد الصيانة يقرب.") {
                Button(onClick = {
                    val list = buildList {
                        if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
                        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    if (list.isNotEmpty()) permissions.launch(list.toTypedArray())
                }) { Text("اسمح") }
            }
            3 -> Step(
                "البطارية",
                "سامسونج بتقفل التطبيقات اللي شغالة في الخلفية، وساعتها المشاوير مش هتتسجّل. " +
                    "اضغط الزرار واختار «السماح».\n\nوكمان من الإعدادات: البطارية ← حدود استخدام الخلفية ← تطبيقات لا تنام أبدًا (Never sleeping apps) ← ضيف «بنزيني».",
            ) {
                Button(onClick = {
                    runCatching {
                        ctx.startActivity(
                            Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                        )
                    }
                }) { Text("الغِ توفير البطارية للتطبيق") }
            }
            else -> Step("العربية", "اختار بلوتوث الكاسيت (غالبًا «Bluetooth music»)، واكتب سعة التانك وقراءة العداد.") {
                OutlinedButton(onClick = { pickBt = true }) { Text(btName?.let { "البلوتوث: $it" } ?: "اختار بلوتوث العربية") }
                NumberField("سعة التانك (لتر)", tank) { tank = it }
                OdometerInput("عداد العربية الإجمالي (الرقم الكبير)", 0.0, odo, { odo = it }, false) {}
                Text("نوع البنزين")
                GradeChips(grade) { grade = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }

        Row(Modifier.fillMaxWidth()) {
            if (step > 0) TextButton(onClick = { step-- }) { Text("رجوع") }
            Spacer(Modifier.weight(1f))
            if (step < STEPS - 1) {
                Button(onClick = { step++ }) { Text("التالي") }
            } else {
                Button(onClick = {
                    val t = parseNumber(tank)?.takeIf { it > 0 }
                    val o = parseNumber(odo)?.takeIf { it >= 0 }
                    if (t == null || o == null) {
                        error = "اكتب سعة التانك وقراءة العداد"
                        return@Button
                    }
                    scope.launch {
                        Graph.settings.update {
                            it.copy(btAddress = btAddress, btName = btName, tankCapacityL = t, defaultGrade = grade,
                                initialOdoKm = if (it.onboarded || it.initialOdoKm > 0) it.initialOdoKm else o,
                                odoOffsetKm = it.odoOffsetKm)
                        }
                        if (Graph.settings.current.initialOdoKm != o) Graph.repo.setOdometer(o)
                        Graph.repo.seedMaintenanceIfEmpty()
                        Graph.settings.update { it.copy(onboarded = true) }
                    }
                }) { Text("ابدأ") }
            }
        }
    }

    if (pickBt) BtPickerDialog(ctx, onPick = { d ->
        btName = d.name
        btAddress = d.address
        pickBt = false
    }, onDismiss = { pickBt = false })
}

@Composable
private fun Step(title: String, body: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, style = MaterialTheme.typography.headlineSmall)
    Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

package fuel.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fuel.app.Graph
import fuel.app.data.Dashboard
import fuel.app.notify.fmt
import fuel.app.notify.gradeLabel
import fuel.app.tracking.TripService
import fuel.app.tracking.TripSource
import fuel.core.FuelGrade
import fuel.core.FuelLevel
import fuel.core.LowFuelRule
import fuel.core.TankState
import fuel.core.parseNumber
import kotlinx.coroutines.launch

@Composable
fun HomeScreen() {
    val ctx = LocalContext.current
    val dash by remember { Graph.repo.dashboard() }.collectAsStateWithLifecycle(initialValue = null)
    val active by TripService.active.collectAsStateWithLifecycle()
    val liveKm by TripService.liveKm.collectAsStateWithLifecycle()
    val closing by TripService.closing.collectAsStateWithLifecycle()
    var showRefuel by remember { mutableStateOf(false) }
    val d = dash ?: return

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TankCard(d)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val last = d.lastTrip
                Text(
                    if (last == null) "لسه مفيش مشاوير"
                    else "آخر مشوار: ${fmt(last.trip.distanceKm, 1)} كم · ${fmt(last.liters, 1)} لتر · ${fmt(last.egp, 0)} ج"
                )
                Text("الشهر ده: ${fmt(d.monthKm, 0)} كم · ${fmt(d.monthEgp, 0)} ج")
                Text("العداد: ${fmt(d.odoKm, 0)} كم", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        d.topMaintenance?.takeIf { it.dueSoon }?.let { s ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Text("⚠ ${s.item.name}: ${statusText(s)}", Modifier.padding(16.dp), color = Warning)
            }
        }

        Text(
            if (d.measurements == 0) "معدل الاستهلاك: ${fmt(d.rateL100, 1)} لتر/١٠٠ كم (افتراضي، هيتظبط بعد تفويلتين على الآخر)"
            else "معدل الاستهلاك: ${fmt(d.rateL100, 1)} لتر/١٠٠ كم (من ${d.measurements} قياس)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Button(onClick = { showRefuel = true }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
            Text("فوّلت", style = MaterialTheme.typography.titleLarge)
        }

        OutlinedButton(
            onClick = { if (active) TripService.stop(ctx) else TripService.start(ctx, TripSource.MANUAL) },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text(
                when {
                    active && closing -> "بيتقفل تلقائي (${fmt(liveKm, 1)} كم) · اضغط تقفله دلوقتي"
                    active -> "اقفل المشوار (${fmt(liveKm, 1)} كم)"
                    else -> "ابدأ مشوار يدوي"
                }
            )
        }
    }

    if (showRefuel) RefuelDialog(d.grade, d.odoKm) { showRefuel = false }
}

@Composable
private fun TankCard(d: Dashboard) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("التانك (تقديري)", color = MaterialTheme.colorScheme.onSurfaceVariant)
            when (val t = d.tank) {
                is TankState.Unknown -> Text("محتاج تفويلة كاملة عشان الحساب يبقى دقيق", style = MaterialTheme.typography.titleMedium)
                is TankState.Known -> {
                    val low = LowFuelRule.level(t) != FuelLevel.OK
                    Text("${t.percent}٪", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Light)
                    LinearProgressIndicator(
                        progress = { (t.percent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(10.dp),
                        color = if (low) Warning else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Text("تقدر تمشي حوالي ${fmt(t.rangeKm, 0)} كم · ${fmt(t.liters, 1)} لتر")
                    d.refill?.takeIf { low && it.safeEgp > 0 }?.let { r ->
                        Text(
                            "موّن بـ ${fmt(r.safeEgp, 0)} ج على الأقل (~${fmt(r.safeLiters, 0)} لتر) عشان توصل لنص التانك · الفُل ≈ ${fmt(r.fullEgp, 0)} ج",
                            color = Warning,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RefuelDialog(initialGrade: FuelGrade, expectedOdoKm: Double, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var egp by remember { mutableStateOf("") }
    var liters by remember { mutableStateOf("") }
    var grade by remember { mutableStateOf(initialGrade) }
    var full by remember { mutableStateOf(true) }
    var odo by remember { mutableStateOf("") }
    var odoReset by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("فوّلت") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("اكتب الرقمين اللي على شاشة الطلمبة، أو واحد منهم", style = MaterialTheme.typography.bodySmall)
                NumberField("المبلغ (جنيه)", egp) { egp = it; error = null }
                NumberField("اللترات", liters) { liters = it; error = null }
                GradeChips(grade) { grade = it }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("فوّلت على الآخر", Modifier.weight(1f))
                    Switch(checked = full, onCheckedChange = { full = it })
                }
                OdometerInput("عداد العربية (اختياري)", expectedOdoKm, odo, { odo = it; error = null }, odoReset) { odoReset = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !saving, onClick = {
                val e = parseNumber(egp)?.takeIf { it > 0 }
                val l = parseNumber(liters)?.takeIf { it > 0 }
                if (e == null && l == null) {
                    error = "اكتب المبلغ أو اللترات"
                    return@TextButton
                }
                if (!odometerReady(odo, expectedOdoKm, odoReset)) {
                    error = "رقم العداد مش واضح، أو أكّد إنه اترستر"
                    return@TextButton
                }
                val o = parseNumber(odo)?.takeIf { it >= 0 }
                saving = true
                scope.launch {
                    val r = Graph.repo.addRefuel(e, l, grade, full, o, odoReset)
                    r.newPrice?.let {
                        Toast.makeText(ctx, "سعر ${gradeLabel(grade)} بقى ${fmt(it, 2)} ج، حدّثته", Toast.LENGTH_LONG).show()
                    }
                    onDismiss()
                }
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

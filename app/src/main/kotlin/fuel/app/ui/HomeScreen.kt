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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
    val t = d.tank
    val level = LowFuelRule.level(t)
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FuelGauge(
                fraction = (t as? TankState.Known)?.let { it.percent / 100f },
                level = level,
                label = gradeLabel(d.grade),
            )
            when (t) {
                is TankState.Unknown -> {
                    Text("التانك لسه مش معروف", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "سجّل تفويلة كاملة (لحد ما الطلمبة تفصل) والعداد يشتغل",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                }
                is TankState.Known -> {
                    Text("${t.percent}٪", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Light)
                    Text(
                        "تقدر تمشي حوالي ${fmt(t.rangeKm, 0)} كم · ${fmt(t.liters, 1)} لتر (تقديري)",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    d.refill?.takeIf { level != FuelLevel.OK && it.safeEgp > 0 }?.let { r ->
                        Text(
                            "موّن بـ ${fmt(r.safeEgp, 0)} ج على الأقل (~${fmt(r.safeLiters, 0)} لتر) عشان توصل لنص التانك · الفُل ≈ ${fmt(r.fullEgp, 0)} ج",
                            color = if (level == FuelLevel.CRITICAL) MaterialTheme.colorScheme.error else Warning,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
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

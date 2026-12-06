package fuel.app.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fuel.app.Graph
import fuel.app.data.Dashboard
import fuel.app.notify.fmt
import fuel.app.notify.fmtN
import fuel.app.notify.gradeLabel
import fuel.app.tracking.TripService
import fuel.app.tracking.TripSource
import fuel.core.FuelGrade
import fuel.core.FuelLevel
import fuel.core.LowFuelRule
import fuel.core.TankState
import fuel.core.parseNumber
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun HomeScreen() {
    val ctx = LocalContext.current
    val dash by remember { Graph.repo.dashboard() }.collectAsStateWithLifecycle(initialValue = null)
    val active by TripService.active.collectAsStateWithLifecycle()
    val liveKm by TripService.liveKm.collectAsStateWithLifecycle()
    val closing by TripService.closing.collectAsStateWithLifecycle()
    var showRefuel by remember { mutableStateOf(false) }
    var showOdo by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    val d = dash ?: return
    // While a trip runs, its km are not in the dashboard yet: drain the tank and run the odometer live.
    val tripKm = if (active) liveKm else 0.0

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TankCard(d, tripKm)

        // The two things done most, right under the gauge so they never need a scroll.
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { showRefuel = true }, modifier = Modifier.weight(1f).height(56.dp)) {
                Text("فوّلت", style = MaterialTheme.typography.titleMedium)
            }
            OutlinedButton(
                onClick = { if (active) TripService.stop(ctx) else TripService.start(ctx, TripSource.MANUAL) },
                modifier = Modifier.weight(1f).height(56.dp),
            ) {
                Text(
                    when {
                        active && closing -> "بيتقفل (${fmt(liveKm, 1)} كم)"
                        active -> "اقفل المشوار (${fmt(liveKm, 1)} كم)"
                        else -> "ابدأ مشوار"
                    },
                    textAlign = TextAlign.Center,
                )
            }
        }

        KmCard(d, tripKm, onAddTrip = { showAdd = true }) { showOdo = true }

        d.topMaintenance?.takeIf { it.dueSoon }?.let { s ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Text("⚠ ${s.item.name}: ${statusText(s)}", Modifier.padding(16.dp), color = Warning)
            }
        }

    }

    if (showRefuel) RefuelDialog(d.grade, d.odoKm) { showRefuel = false }
    if (showOdo) OdometerDialog(d.odoKm) { showOdo = false }
    if (showAdd) AddTripDialog { showAdd = false }
}

/** The odometer in big digits like the car's, with the trip and month figures under it. Tap to record a reading. */
@Composable
private fun KmCard(d: Dashboard, tripKm: Double, onAddTrip: () -> Unit, onRecord: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onRecord)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("العداد", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "${fmtN(d.odoKm + tripKm, 0)} كم",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 2.sp,
                    )
                }
                FilledTonalButton(onClick = onRecord) { Text("سجّل العداد") }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            val last = d.lastTrip
            Text(
                if (tripKm > 0) "المشوار الحالي: ${fmt(tripKm, 1)} كم · ${fmt(tripKm * d.rateL100 / 100, 2)} لتر"
                else if (last == null) "لسه مفيش مشاوير"
                else "آخر مشوار: ${fmt(last.trip.distanceKm, 1)} كم · ${fmt(last.liters, 1)} لتر · ${fmtN(last.egp, 0)} ج",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "الشهر ده: ${fmtN(d.monthKm, 0)} كم · ${fmtN(d.monthEgp, 0)} ج",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "الاستهلاك ${fmt(d.rateL100, 1)} لتر/١٠٠ كم" +
                        if (d.measurements == 0) " · افتراضي لحد تفويلتين على الآخر" else " · من ${d.measurements} قياس",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onAddTrip) { Text("+ مشوار") }
            }
        }
    }
}

@Composable
private fun TankCard(d: Dashboard, tripKm: Double) {
    val t = d.tank
    // Live tank: what the dashboard knows, minus what the running trip has burned so far.
    val live = (t as? TankState.Known)?.let { k ->
        val liters = (k.liters - tripKm * d.rateL100 / 100).coerceAtLeast(0.0)
        val pct = if (d.capacityL > 0) (liters / d.capacityL * 100).roundToInt() else k.percent
        TankState.Known(liters, pct, if (d.rateL100 > 0) liters / d.rateL100 * 100 else k.rangeKm)
    } ?: t
    val level = LowFuelRule.level(live)
    val tone = when (level) {
        FuelLevel.CRITICAL -> MaterialTheme.colorScheme.error
        FuelLevel.LOW -> Warning
        FuelLevel.OK -> MaterialTheme.colorScheme.onSurface
    }
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FuelGauge(
                fraction = (live as? TankState.Known)?.let { it.liters.toFloat() / d.capacityL.toFloat().coerceAtLeast(1f) },
                level = level,
                label = gradeLabel(d.grade),
                modifier = Modifier.widthIn(max = 360.dp),
            )
            when (live) {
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
                    // Three plain numbers: what's in the tank, how full, how far it goes.
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Stat(fmt(live.liters, 1), "لتر من ${fmt(d.capacityL, 0)}", tone)
                        Stat("${live.percent}٪", "التانك", tone)
                        Stat(fmt(live.rangeKm, 0), "كم تقريبًا", tone)
                    }
                    if (tripKm > 0) Text(
                        "بيقل مع المشوار: −${fmt(tripKm * d.rateL100 / 100, 2)} لتر",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    d.refill?.takeIf { level != FuelLevel.OK && it.safeEgp > 0 }?.let { r ->
                        Text(
                            "موّن بـ ${fmtN(r.safeEgp, 0)} ج على الأقل (~${fmt(r.safeLiters, 0)} لتر) عشان توصل لنص التانك · الفُل ≈ ${fmtN(r.fullEgp, 0)} ج",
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
private fun Stat(value: String, caption: String, tone: androidx.compose.ui.graphics.Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium, color = tone)
        Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Record the car's odometer from the home screen: photo or typed. */
@Composable
private fun OdometerDialog(expectedOdoKm: Double, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var odo by remember { mutableStateOf("") }
    var confirmed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("سجّل العداد") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("صوّر شاشة العداد أو اكتب الرقم الكبير اللي عليها", style = MaterialTheme.typography.bodySmall)
                OdometerInput("عداد العربية الإجمالي (الرقم الكبير)", expectedOdoKm, odo, { odo = it }, confirmed) { confirmed = it }
            }
        },
        confirmButton = {
            TextButton(enabled = !saving && odo.isNotBlank() && odometerReady(odo, expectedOdoKm, confirmed), onClick = {
                val v = parseNumber(odo)?.takeIf { it >= 0 } ?: return@TextButton
                saving = true
                scope.launch {
                    val added = Graph.repo.recordOdometer(v, confirmed)
                    Toast.makeText(ctx, if (added > 0) "اتسجّل ${fmt(added, 0)} كم من فرق العداد" else "اتصحّح العداد", Toast.LENGTH_SHORT).show()
                    onDismiss()
                }
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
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
                OdometerInput("عداد العربية الإجمالي (اختياري)", expectedOdoKm, odo, { odo = it; error = null }, odoReset) { odoReset = it }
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

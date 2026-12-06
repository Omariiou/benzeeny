package fuel.app.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import fuel.app.notify.fmt
import fuel.core.Odometer
import fuel.core.parseNumber
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File

/** Reads the odometer out of a photo on the phone itself (ML Kit, no internet once its model is on the phone). */
private suspend fun readOdometer(ctx: Context, uri: Uri): List<Int> {
    val image = InputImage.fromFilePath(ctx, uri)
    val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    return try {
        Odometer.candidates(client.process(image).await().text)
    } finally {
        client.close()
    }
}

private fun photoUri(ctx: Context): Uri {
    val dir = File(ctx.cacheDir, "odometer").apply { mkdirs() }
    return FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", File(dir, "odometer.jpg"))
}

/**
 * Odometer field with a "صوّر" button. The photo is read, the number closest to [expectedKm] is filled
 * in for the driver to confirm or edit, and a line under it explains what saving will do.
 * [reset] is a confirmation switch: for a big drop it means "the odometer was reset", for a big jump
 * it means "the car really ran this", otherwise the jump only corrects the app's odometer.
 * With [expectedKm] 0 (first setup) no comparison is shown.
 */
@Composable
fun OdometerInput(
    label: String,
    expectedKm: Double,
    value: String,
    onValue: (String) -> Unit,
    reset: Boolean,
    onReset: (Boolean) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var others by remember { mutableStateOf<List<Int>>(emptyList()) }
    val uri = remember { photoUri(ctx) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (!ok) return@rememberLauncherForActivityResult
        reading = true
        scope.launch {
            val found = runCatching { readOdometer(ctx, uri) }
            reading = false
            val list = found.getOrNull()
            val pick = list?.let { Odometer.pick(it, expectedKm) }
            when {
                found.isFailure -> note = "القراءة من الصورة مش متاحة دلوقتي (أول مرة محتاجة نت لتحميلها). اكتب الرقم بإيدك."
                pick == null -> note = "ما لقيتش رقم في الصورة. قرّب على شاشة العداد وصوّر تاني، أو اكتبه بإيدك."
                else -> {
                    onValue(pick.toString())
                    note = "قريت $pick — اتأكد إنه نفس اللي على العداد"
                    others = list.filter { it != pick && it >= Odometer.MAIN_MIN_KM }.take(3)
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(label, value, Modifier.weight(1f)) { onValue(it); note = null; others = emptyList() }
            OutlinedButton(enabled = !reading, onClick = { camera.launch(uri) }) { Text(if (reading) "بقرا…" else "صوّر") }
        }
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (others.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("ولا:", style = MaterialTheme.typography.bodySmall, modifier = Modifier.align(Alignment.CenterVertically))
            others.forEach { n -> AssistChip(onClick = { onValue(n.toString()) }, label = { Text(n.toString()) }) }
        }
        parseNumber(value)?.let { v ->
            if (v < Odometer.MAIN_MIN_KM) Text("ده الرقم الكبير على شاشة العداد؟ مش عداد الـ trip",
                style = MaterialTheme.typography.bodySmall, color = Warning)
        }
        if (expectedKm > 0) parseNumber(value)?.let { v ->
            when (val c = Odometer.check(v, expectedKm)) {
                is Odometer.Check.Missing -> Text("فيه ${fmt(c.km, 0)} كم ما اتسجّلوش، هيتحسبوا في التانك والاستهلاك",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                is Odometer.Check.FarAhead -> Column {
                    Text("الفرق كبير (${fmt(c.km, 0)} كم) عن عداد البرنامج (${fmt(expectedKm, 0)}). هيتصحّح العداد بس، من غير ما يتحسب بنزين.",
                        style = MaterialTheme.typography.bodySmall, color = Warning)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("العربية مشيت المسافة دي فعلًا (احسبها من التانك)", Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall)
                        Switch(checked = reset, onCheckedChange = onReset)
                    }
                }
                Odometer.Check.MaybeReset -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("الرقم أقل بكتير من ${fmt(expectedKm, 0)}. العداد اترستر؟", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    Switch(checked = reset, onCheckedChange = onReset)
                }
                Odometer.Check.InLine -> Unit
            }
        }
    }
}

/** True when the value can be saved: empty, or a number that isn't an unconfirmed big drop. */
fun odometerReady(value: String, expectedKm: Double, reset: Boolean): Boolean {
    if (value.isBlank()) return true
    val v = parseNumber(value) ?: return false
    return reset || Odometer.check(v, expectedKm) != Odometer.Check.MaybeReset
}

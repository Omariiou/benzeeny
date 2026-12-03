package fuel.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import fuel.app.notify.gradeLabel
import fuel.core.FuelGrade
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NumberField(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}

@Composable
fun GradeChips(selected: FuelGrade, onSelect: (FuelGrade) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FuelGrade.values().forEach { g ->
            FilterChip(selected = g == selected, onClick = { onSelect(g) }, label = { Text(gradeLabel(g)) })
        }
    }
}

data class BtDevice(val name: String, val address: String)

@SuppressLint("MissingPermission")
fun bondedDevices(ctx: Context): List<BtDevice> {
    if (Build.VERSION.SDK_INT >= 31 &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
    ) return emptyList()
    val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
    return runCatching { adapter.bondedDevices.map { BtDevice(it.name ?: it.address, it.address) } }
        .getOrDefault(emptyList()).sortedBy { it.name }
}

@Composable
fun BtPickerDialog(ctx: Context, onPick: (BtDevice) -> Unit, onDismiss: () -> Unit) {
    val devices = bondedDevices(ctx)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("اختار بلوتوث العربية") },
        text = {
            if (devices.isEmpty()) {
                Text("مفيش أجهزة ظاهرة. اسمح بصلاحية البلوتوث، واتأكد إن العربية متوصّلة (paired) من إعدادات الموبايل.")
            } else {
                LazyColumn {
                    items(devices) { d ->
                        ListItem(
                            headlineContent = { Text(d.name) },
                            supportingContent = { Text(d.address) },
                            modifier = Modifier.clickable { onPick(d) },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } },
    )
}

fun formatDate(ms: Long): String = SimpleDateFormat("d MMM · HH:mm", Locale("ar")).format(Date(ms))

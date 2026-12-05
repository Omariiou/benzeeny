package fuel.app.data

import android.content.Context
import fuel.core.FuelGrade
import fuel.core.FuelLevel
import fuel.core.PriceBook
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class CarSettings(
    val btAddress: String? = null,
    val btName: String? = null,
    val btEnabled: Boolean = true,
    val autoEnabled: Boolean = false,
    val tagEnabled: Boolean = false,
    val tankCapacityL: Double = 55.0,
    val initialOdoKm: Double = 0.0,
    val odoOffsetKm: Double = 0.0,
    val defaultGrade: FuelGrade = FuelGrade.G92,
    val prices: PriceBook = PriceBook.DEFAULT,
    val onboarded: Boolean = false,
)

/** SharedPreferences-backed settings exposed as a flow so the UI updates live. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())

    val flow: StateFlow<CarSettings> = state
    val current: CarSettings get() = state.value

    @Synchronized
    fun update(change: (CarSettings) -> CarSettings) {
        val next = change(state.value)
        save(next)
        state.value = next
    }

    private fun load(): CarSettings {
        val d = CarSettings()
        return CarSettings(
            btAddress = prefs.getString("bt_address", null),
            btName = prefs.getString("bt_name", null),
            btEnabled = prefs.getBoolean("mode_bt", d.btEnabled),
            autoEnabled = prefs.getBoolean("mode_auto", d.autoEnabled),
            tagEnabled = prefs.getBoolean("mode_tag", d.tagEnabled),
            tankCapacityL = prefs.getString("tank", null)?.toDoubleOrNull() ?: d.tankCapacityL,
            initialOdoKm = prefs.getString("odo_initial", null)?.toDoubleOrNull() ?: d.initialOdoKm,
            odoOffsetKm = prefs.getString("odo_offset", null)?.toDoubleOrNull() ?: d.odoOffsetKm,
            defaultGrade = prefs.getString("grade", null)?.let { runCatching { FuelGrade.valueOf(it) }.getOrNull() } ?: d.defaultGrade,
            prices = PriceBook(FuelGrade.values().associateWith { g ->
                prefs.getString("price_${g.name}", null)?.toDoubleOrNull() ?: PriceBook.DEFAULT.price(g)
            }),
            onboarded = prefs.getBoolean("onboarded", false),
        )
    }

    private fun save(s: CarSettings) {
        prefs.edit().apply {
            putString("bt_address", s.btAddress)
            putString("bt_name", s.btName)
            putBoolean("mode_bt", s.btEnabled)
            putBoolean("mode_auto", s.autoEnabled)
            putBoolean("mode_tag", s.tagEnabled)
            putString("tank", s.tankCapacityL.toString())
            putString("odo_initial", s.initialOdoKm.toString())
            putString("odo_offset", s.odoOffsetKm.toString())
            putString("grade", s.defaultGrade.name)
            FuelGrade.values().forEach { putString("price_${it.name}", s.prices.price(it).toString()) }
            putBoolean("onboarded", s.onboarded)
        }.apply()
    }
}

/** Remembers which alerts were already shown so they are not repeated. */
class AlertState(context: Context) {
    private val prefs = context.getSharedPreferences("alerts", Context.MODE_PRIVATE)

    var lowFuelAlertedForRefuelId: Long?
        get() = prefs.getLong("low_fuel_refuel", -1L).takeIf { it >= 0 }
        set(v) = prefs.edit().putLong("low_fuel_refuel", v ?: -1L).apply()

    var lowFuelAlertedLevel: FuelLevel?
        get() = prefs.getString("low_fuel_level", null)?.let { n -> FuelLevel.values().firstOrNull { it.name == n } }
            ?: lowFuelAlertedForRefuelId?.let { FuelLevel.LOW } // alerts saved before levels existed
        set(v) = prefs.edit().putString("low_fuel_level", v?.name).apply()

    fun lastMaintenanceReminder(itemId: Long): Long? =
        prefs.getLong("maint_$itemId", -1L).takeIf { it >= 0 }

    fun setMaintenanceReminder(itemId: Long, timeMs: Long?) =
        prefs.edit().putLong("maint_$itemId", timeMs ?: -1L).apply()
}

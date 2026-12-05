package fuel.app.backup

import fuel.app.data.AppDatabase
import fuel.app.data.MaintenanceEntity
import fuel.app.data.RefuelEntity
import fuel.app.data.Settings
import fuel.app.data.TripEntity
import fuel.core.FuelGrade
import fuel.core.PriceBook
import org.json.JSONArray
import org.json.JSONObject

/** Whole-app backup as JSON: trips, refuels, maintenance and settings. */
class Backup(db: AppDatabase, private val settings: Settings) {
    private val dao = db.dao()

    suspend fun export(): String {
        val s = settings.current
        return JSONObject().apply {
            put("version", 2)
            put("trips", JSONArray(dao.trips().map {
                JSONObject().put("startMs", it.startMs).put("endMs", it.endMs).put("km", it.distanceKm)
                    .put("sources", it.sources).put("needsConfirm", it.needsConfirm)
            }))
            put("refuels", JSONArray(dao.refuels().map {
                JSONObject().put("timeMs", it.timeMs).put("liters", it.liters).put("egp", it.egp)
                    .put("grade", it.grade).put("full", it.full).put("odoKm", it.odoKm ?: JSONObject.NULL)
            }))
            put("maintenance", JSONArray(dao.items().map {
                JSONObject().put("name", it.name).put("km", it.intervalKm ?: JSONObject.NULL)
                    .put("months", it.intervalMonths ?: JSONObject.NULL)
                    .put("lastOdo", it.lastOdoKm).put("lastDone", it.lastDoneMs)
            }))
            put("settings", JSONObject().apply {
                put("btAddress", s.btAddress ?: JSONObject.NULL)
                put("btName", s.btName ?: JSONObject.NULL)
                put("modeBt", s.btEnabled)
                put("modeAuto", s.autoEnabled)
                put("modeTag", s.tagEnabled)
                put("tank", s.tankCapacityL)
                put("odoInitial", s.initialOdoKm)
                put("odoOffset", s.odoOffsetKm)
                put("grade", s.defaultGrade.name)
                put("prices", JSONObject(FuelGrade.values().associate { it.name to s.prices.price(it) }))
            })
        }.toString(2)
    }

    /** Replaces all current data with the backup. Throws on malformed input before touching anything. */
    suspend fun import(json: String) {
        val root = JSONObject(json)
        val trips = root.getJSONArray("trips").objects().map {
            TripEntity(startMs = it.getLong("startMs"), endMs = it.getLong("endMs"), distanceKm = it.getDouble("km"),
                sources = it.optString("sources", ""), needsConfirm = it.optBoolean("needsConfirm", false))
        }
        val refuels = root.getJSONArray("refuels").objects().map {
            RefuelEntity(timeMs = it.getLong("timeMs"), liters = it.getDouble("liters"), egp = it.getDouble("egp"),
                grade = it.getString("grade"), full = it.getBoolean("full"),
                odoKm = if (it.isNull("odoKm")) null else it.optDouble("odoKm"))
        }
        val items = root.getJSONArray("maintenance").objects().map {
            MaintenanceEntity(name = it.getString("name"),
                intervalKm = if (it.isNull("km")) null else it.getInt("km"),
                intervalMonths = if (it.isNull("months")) null else it.getInt("months"),
                lastOdoKm = it.getDouble("lastOdo"), lastDoneMs = it.getLong("lastDone"))
        }
        val st = root.getJSONObject("settings")
        val prices = st.getJSONObject("prices")

        dao.clearTrips(); dao.clearRefuels(); dao.clearItems()
        dao.insertTrips(trips); dao.insertRefuels(refuels); dao.insertItems(items)
        settings.update {
            it.copy(
                btAddress = if (st.isNull("btAddress")) null else st.getString("btAddress"),
                btName = if (st.isNull("btName")) null else st.getString("btName"),
                btEnabled = st.optBoolean("modeBt", it.btEnabled),
                autoEnabled = st.optBoolean("modeAuto", it.autoEnabled),
                tagEnabled = st.optBoolean("modeTag", it.tagEnabled),
                tankCapacityL = st.getDouble("tank"),
                initialOdoKm = st.getDouble("odoInitial"),
                odoOffsetKm = st.getDouble("odoOffset"),
                defaultGrade = FuelGrade.valueOf(st.getString("grade")),
                prices = PriceBook(FuelGrade.values().associateWith { g -> prices.optDouble(g.name, PriceBook.DEFAULT.price(g)) }),
                onboarded = true,
            )
        }
    }

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
}

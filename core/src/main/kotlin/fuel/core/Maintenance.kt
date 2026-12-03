package fuel.core

data class MaintenanceItem(
    val id: Long,
    val name: String,
    val intervalKm: Int?,
    val intervalMonths: Int?,
    val lastOdoKm: Double,
    val lastDoneMs: Long,
)

data class DueStatus(val item: MaintenanceItem, val kmLeft: Double?, val daysLeft: Long?, val dueSoon: Boolean)

object MaintenanceCalculator {
    const val SOON_KM = 500.0
    const val SOON_DAYS = 14L
    private const val DAY_MS = 86_400_000L
    private const val REMIND_EVERY_MS = 7 * DAY_MS
    private const val AVG_KM_PER_DAY = 40.0

    fun status(item: MaintenanceItem, odoKm: Double, nowMs: Long): DueStatus {
        val kmLeft = item.intervalKm?.let { it - (odoKm - item.lastOdoKm) }
        val daysLeft = item.intervalMonths?.let { (item.lastDoneMs + it * 30L * DAY_MS - nowMs) / DAY_MS }
        val soon = (kmLeft != null && kmLeft <= SOON_KM) || (daysLeft != null && daysLeft <= SOON_DAYS)
        return DueStatus(item, kmLeft, daysLeft, soon)
    }

    fun sorted(items: List<MaintenanceItem>, odoKm: Double, nowMs: Long): List<DueStatus> =
        items.map { status(it, odoKm, nowMs) }.sortedBy { s ->
            minOf(s.kmLeft?.div(AVG_KM_PER_DAY) ?: Double.MAX_VALUE, s.daysLeft?.toDouble() ?: Double.MAX_VALUE)
        }

    fun shouldRemind(s: DueStatus, lastReminderMs: Long?, nowMs: Long): Boolean =
        s.dueSoon && (lastReminderMs == null || nowMs - lastReminderMs >= REMIND_EVERY_MS)
}

object DefaultMaintenance {
    fun items(odoKm: Double, nowMs: Long): List<MaintenanceItem> = listOf(
        Triple("زيت الموتور", 5000, 6),
        Triple("فلتر الزيت", 5000, 6),
        Triple("فلتر الهوا", 10000, 12),
        Triple("فلتر البنزين", 20000, 24),
        Triple("سير الكاتينة", 60000, 48),
        Triple("سير المروحة/الدينامو", 40000, 36),
        Triple("البوجيهات", 20000, null),
        Triple("زيت الفرامل", 40000, 24),
        Triple("مية الردياتير", 40000, 24),
    ).mapIndexed { i, (name, km, months) -> MaintenanceItem(i + 1L, name, km, months, odoKm, nowMs) }
}

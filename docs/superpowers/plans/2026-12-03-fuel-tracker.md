# Fuel Tracker (Android) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A sideloadable Android app that auto-records car trips over GPS when the car's Bluetooth connects, estimates fuel and cost per trip, tracks estimated tank level and maintenance, and alerts the driver.

**Architecture:** Two Gradle modules. `core` is pure Kotlin/JVM holding every calculation (distance, consumption learning, tank, prices, maintenance) — fully unit-tested without the Android SDK. `app` is the Android shell: Room storage, a Bluetooth broadcast receiver that starts a location foreground service, notifications, and a Compose RTL Arabic UI that only renders what `core` computes.

**Tech Stack:** Kotlin 2.0.21, Gradle 8.14 (wrapper), AGP 8.7.3, compileSdk 35 / minSdk 26, Jetpack Compose (BOM 2024.12.01), Room 2.6.1, play-services-location 21.3.0, JUnit 4, Robolectric 4.14 for app-module JVM tests.

**Spec:** `docs/design.md`

## Global Constraints

- Android only; delivered as an APK for sideloading (debug-signed is acceptable for v1).
- minSdk 26 (Android 8).
- UI language Arabic, layout RTL; Arabic-Indic digits not required (Western digits OK).
- Default consumption: **7.0 L/100 km**.
- Default tank capacity: **55 L** (editable field in onboarding and settings).
- Default fuel prices (EGP/L): **80 = 20.75, 92 = 22.25, 95 = 24.00** — re-verify before final build (Task 13).
- Trips shorter than **300 m** are discarded.
- Trip closes **2 minutes** after Bluetooth disconnect; a reconnect within that window continues the same trip.
- GPS: interval ~3 s / min displacement 10 m; drop fixes with accuracy > **30 m** or implied speed > **200 km/h**.
- Consumption learned only from full-to-full fills; average of last **3** measurements weighted 1,2,3 (newest = 3).
- Low-fuel alert at **≤ 25 %** or range **< 50 km**, once per fill.
- Maintenance alert at **≤ 500 km** or **≤ 14 days** before due; repeats weekly until marked done.
- Price auto-update from pump numbers when it differs by **> 2 %**.
- No network access, no accounts; all data local. Backup = export to a file.
- Tank values are always labelled "تقديري".

## Review Focus

1. **Partial fills before the first full fill** — tank state must read "unknown / needs full fill", not a number, and must not crash. Test in Task 4.
2. **Bluetooth flapping** (disconnect + reconnect within 2 min, e.g. engine crank) — must be one trip, not two. Test in Task 9.
3. **GPS cold-start jump** (first fix 2 km off with poor accuracy) — must not add phantom distance. Test in Task 2.
4. **Refuel with only one of amount/liters entered** — derive the other from stored price; never learn a price from a single number. Test in Task 5.
5. **Absurd learned consumption** (forgot to log a fill → 30 L/100 km, or 1 L/100 km) — measurement outside 3–25 L/100 km is ignored. Test in Task 3.

---

## File Structure

```
fuel-app/
  settings.gradle.kts, build.gradle.kts, gradle.properties, gradle/libs.versions.toml, gradlew
  core/src/main/kotlin/fuel/core/
    Models.kt         // GeoFix, Trip, Refuel, FuelGrade, MaintenanceItem, TankState
    Distance.kt       // haversine + TrackAccumulator (filtering)
    Consumption.kt    // ConsumptionEstimator
    Tank.kt           // TankCalculator, LowFuelRule
    Prices.kt         // PriceBook, RefuelInput resolution
    Maintenance.kt    // MaintenanceCalculator, DefaultMaintenance
  core/src/test/kotlin/fuel/core/*Test.kt
  app/src/main/
    AndroidManifest.xml
    kotlin/fuel/app/
      data/  (Entities.kt, Dao.kt, AppDatabase.kt, Repository.kt, Settings.kt)
      tracking/ (CarBluetoothReceiver.kt, TripController.kt, TripService.kt)
      notify/ (Alerts.kt)
      ui/ (MainActivity.kt, HomeScreen.kt, TripsScreen.kt, MaintenanceScreen.kt, RefuelSheet.kt, SettingsScreen.kt, OnboardingScreen.kt, Theme.kt)
      backup/ (Backup.kt)
    res/values/strings.xml (Arabic)
  app/src/test/kotlin/fuel/app/*Test.kt (Robolectric)
```

---

### Task 1: Project skeleton + `core` module

**Files:** Create root Gradle files, `core/build.gradle.kts`, `core/src/main/kotlin/fuel/core/Models.kt`, `core/src/test/kotlin/fuel/core/SmokeTest.kt`. `git init`.

**Interfaces — Produces (Models.kt):**
```kotlin
data class GeoFix(val lat: Double, val lon: Double, val accuracyM: Float, val timeMs: Long)
enum class FuelGrade { G80, G92, G95 }
data class Trip(val id: Long, val startMs: Long, val endMs: Long, val distanceKm: Double)
data class Refuel(val id: Long, val timeMs: Long, val liters: Double, val egp: Double, val grade: FuelGrade, val full: Boolean)
```

- [ ] Step 1: `gradle wrapper --gradle-version 8.14.3` in `fuel-app/`; root `settings.gradle.kts` includes `:core` only (`:app` added in Task 7).
- [ ] Step 2: `core` uses `kotlin("jvm")`, JUnit 4. SmokeTest asserts `FuelGrade.values().size == 3`.
- [ ] Step 3: Run `./gradlew :core:test` → BUILD SUCCESSFUL.
- [ ] Step 4: Commit `chore: project skeleton with core module`.

### Task 2: Distance and GPS filtering

**Files:** `core/.../Distance.kt`, `core/src/test/.../DistanceTest.kt`

**Interfaces — Produces:**
```kotlin
fun haversineKm(a: GeoFix, b: GeoFix): Double
class TrackAccumulator(maxAccuracyM: Float = 30f, maxSpeedKmh: Double = 200.0) {
    fun add(fix: GeoFix)          // ignores bad fixes
    val distanceKm: Double
}
```

- [ ] Step 1: Tests:
  - `haversine Cairo Tahrir to Giza pyramids ≈ 12.0 km ±0.3` (30.0444,31.2357 → 29.9792,31.1342).
  - `fixes with accuracy 50m are ignored` → distance 0.0.
  - `jump implying 400 km/h is ignored, track continues from last good fix` (fix A, B 1 km away after 9 s, C 100 m from A after 10 s → distance ≈ 0.1).
  - `cold start: first fix accuracy 80m then good fixes` → only good fixes counted.
  - `straight 10 fixes 100 m apart, 10 s apart` → 0.9 ±0.01.
- [ ] Step 2: Run, see FAIL.
- [ ] Step 3: Implement. Speed check = distance from last *accepted* fix / Δt.
- [ ] Step 4: Run, PASS. Commit `feat(core): GPS distance with filtering`.

### Task 3: Consumption learning

**Files:** `core/.../Consumption.kt`, `ConsumptionTest.kt`

**Interfaces — Produces:**
```kotlin
object ConsumptionEstimator {
    const val DEFAULT_L_PER_100 = 7.0
    /** Full-to-full measurements in chronological order (L/100km). */
    fun measurements(refuels: List<Refuel>, trips: List<Trip>): List<Double>
    fun currentRate(refuels: List<Refuel>, trips: List<Trip>): Double
}
```
Rule: for each full fill F_n with a previous full fill F_{n-1}: liters = sum of liters of all refuels with time in (F_{n-1}.time, F_n.time]; km = sum of distanceKm of trips with startMs in (F_{n-1}.time, F_n.time]. Skip if km < 50 or result outside [3, 25]. `currentRate` = weighted avg of last ≤3 (weights 1,2,3 ending at newest; with 2 values weights 2,3; with 1 value that value); no measurements → 7.0.

- [ ] Step 1: Tests:
  - `no refuels → 7.0`.
  - `single full fill → 7.0`.
  - `full, 400 km trips, full 32 L → 8.0`.
  - `full, partial 10 L, 500 km, full 30 L → 8.0` (partials included).
  - `three measurements 6, 7, 9 → (6*1+7*2+9*3)/6 = 7.8333`.
  - `measurement 30 L/100 ignored`; `measurement under 50 km ignored`.
- [ ] Step 2–4: fail → implement → pass. Commit `feat(core): consumption learning from full-to-full fills`.

### Task 4: Tank state and low-fuel rule

**Files:** `core/.../Tank.kt`, `TankTest.kt`

**Interfaces — Produces:**
```kotlin
sealed interface TankState {
    object Unknown : TankState
    data class Known(val liters: Double, val percent: Int, val rangeKm: Double) : TankState
}
object TankCalculator {
    fun state(capacityL: Double, refuels: List<Refuel>, trips: List<Trip>, rateL100: Double): TankState
}
object LowFuelRule {
    /** true when an alert should fire now for the fill identified by lastRefuelId. */
    fun shouldAlert(state: TankState, lastRefuelId: Long?, alreadyAlertedForRefuelId: Long?): Boolean
}
```
Algorithm: anchor at latest full fill (= capacity); then apply, chronologically, later partial fills (+liters, clamp ≤ capacity) and trips (−km×rate/100, clamp ≥ 0). No full fill ever → Unknown. Alert when Known and (percent ≤ 25 or rangeKm < 50) and lastRefuelId != alreadyAlerted.

- [ ] Step 1: Tests: `no full fill → Unknown` (including partials only); `full 45 L, 100 km at 7 → 38 L, 84 %, range 542.9`; `partial overfill clamps to capacity`; `trips beyond empty clamp to 0`; `alert fires at 25 %`; `alert fires at range 49 km with 30 %`; `alert not repeated for same refuel id`; `no alert for Unknown`.
- [ ] Step 2–4. Commit `feat(core): tank estimate and low-fuel rule`.

### Task 5: Prices and refuel input

**Files:** `core/.../Prices.kt`, `PricesTest.kt`

**Interfaces — Produces:**
```kotlin
data class PriceBook(val prices: Map<FuelGrade, Double>) {
    companion object { val DEFAULT = PriceBook(mapOf(FuelGrade.G80 to 20.75, FuelGrade.G92 to 22.25, FuelGrade.G95 to 24.00)) }
    fun price(g: FuelGrade): Double
}
data class ResolvedRefuel(val liters: Double, val egp: Double, val newPrice: Double?) // newPrice non-null ⇒ update + notify
object RefuelInput {
    fun resolve(egp: Double?, liters: Double?, grade: FuelGrade, book: PriceBook): ResolvedRefuel
}
fun tripCostEgp(distanceKm: Double, rateL100: Double, pricePerL: Double): Double
```
Both given → price = egp/liters; newPrice set if |price−old|/old > 0.02. One given → derive other from book, newPrice null. Neither or ≤0 → `IllegalArgumentException`.

- [ ] Step 1: Tests: `445 EGP / 20 L on 92 (= 22.25, unchanged) → newPrice null`; `500 EGP / 20 L → newPrice 25.0`; `only egp 222.5 → 10 L, newPrice null`; `only liters 10 on 95 → 240 EGP`; `neither → throws`; `tripCost 12 km at 7 L, 22.25 → 18.69`.
- [ ] Step 2–4. Commit `feat(core): fuel prices and refuel resolution`.

### Task 6: Maintenance

**Files:** `core/.../Maintenance.kt`, `MaintenanceTest.kt`

**Interfaces — Produces:**
```kotlin
data class MaintenanceItem(val id: Long, val name: String, val intervalKm: Int?, val intervalMonths: Int?, val lastOdoKm: Double, val lastDoneMs: Long)
data class DueStatus(val item: MaintenanceItem, val kmLeft: Double?, val daysLeft: Long?, val dueSoon: Boolean)
object MaintenanceCalculator {
    fun status(item: MaintenanceItem, odoKm: Double, nowMs: Long): DueStatus
    fun sorted(items: List<MaintenanceItem>, odoKm: Double, nowMs: Long): List<DueStatus> // most urgent first
    fun shouldRemind(s: DueStatus, lastReminderMs: Long?, nowMs: Long): Boolean // dueSoon && (null || ≥7 days)
}
object DefaultMaintenance { fun items(odoKm: Double, nowMs: Long): List<MaintenanceItem> }
```
Defaults exactly as spec §7.5 table (names in Arabic). Month = 30 days. dueSoon = kmLeft ≤ 500 or daysLeft ≤ 14. Urgency key = min(kmLeft/ (avg 40 km/day) , daysLeft) — simpler: sort by min(kmLeft/40, daysLeft).

- [ ] Step 1: Tests: `9 defaults with exact intervals`; `oil at 4600 km since change → dueSoon, kmLeft 400`; `5 months 20 days since → dueSoon by time`; `overdue gives negative kmLeft and dueSoon`; `remind again after 7 days, not after 3`; `sorted puts most urgent first`.
- [ ] Step 2–4. Commit `feat(core): maintenance schedule`.

### Task 7: Android toolchain + empty `app` module

**Requires network:** `dl.google.com` must be allowed (propose via `update_environment` / ask Omar). Without it this and later tasks are blocked; Tasks 1–6 are not.

**Files:** `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `ui/MainActivity.kt`, `res/values/strings.xml`, `local.properties` (gitignored).

- [ ] Step 1: Install cmdline-tools to `$HOME/android-sdk`; `sdkmanager "platforms;android-35" "build-tools;35.0.0" "platform-tools"`; accept licenses.
- [ ] Step 2: App module: namespace `fuel.app`, applicationId `fuel.app.tracker`, `android:supportsRtl="true"`, `android:label="بنزيني"`, Compose enabled, depends on `:core`.
- [ ] Step 3: `MainActivity` shows text "بنزيني". `./gradlew :app:assembleDebug` → APK at `app/build/outputs/apk/debug/app-debug.apk`.
- [ ] Step 4: Commit `chore(app): android shell builds`.

### Task 8: Data layer

**Files:** `data/Entities.kt`, `Dao.kt`, `AppDatabase.kt`, `Repository.kt`, `Settings.kt`; test `RepositoryTest.kt` (Robolectric, in-memory Room).

**Interfaces — Produces:**
```kotlin
data class CarSettings(val btAddress: String?, val btName: String?, val tankCapacityL: Double, val initialOdoKm: Double,
                       val defaultGrade: FuelGrade, val prices: PriceBook, val onboarded: Boolean)
class Settings(context: Context) { val flow: Flow<CarSettings>; suspend fun update(f: (CarSettings) -> CarSettings) } // SharedPreferences-backed
class Repository(db: AppDatabase, settings: Settings) {
    suspend fun saveTrip(startMs: Long, endMs: Long, distanceKm: Double): Long?   // returns null if < 0.3 km
    suspend fun deleteTrip(id: Long)
    suspend fun addRefuel(egp: Double?, liters: Double?, grade: FuelGrade, full: Boolean): ResolvedRefuel // persists, updates price
    fun dashboard(): Flow<Dashboard>   // tank state, rate, last trip + cost, month km/egp, odo, top maintenance status
    fun trips(): Flow<List<TripRow>>   // TripRow(trip, liters, egp)
    fun maintenance(): Flow<List<DueStatus>>
    suspend fun markDone(itemId: Long); suspend fun upsertItem(item: MaintenanceItem); suspend fun deleteItem(id: Long)
    suspend fun setOdometer(km: Double)  // stores offset so odo = initialOdo + Σtrips + offset
    fun odometerKm(): Flow<Double>
}
```
Per-trip liters/cost computed with the rate current at display time (v1 simplicity; note in code). Seed `DefaultMaintenance` on first onboarding.

- `CarSettings` default `tankCapacityL = 55.0`.

- [ ] Step 1: Tests: `default tank capacity is 55`; `trip of 0.25 km not saved`; `refuel 500/20 on 92 updates price to 25`; `dashboard Unknown before full fill`; `odometer correction applied`; `markDone sets lastOdo to current odometer`.
- [ ] Step 2–4. Commit `feat(app): room data layer and repository`.

### Task 9: Trip tracking (Bluetooth → foreground service)

**Files:** `tracking/TripController.kt` (pure logic, testable), `CarBluetoothReceiver.kt`, `TripService.kt`, manifest entries; test `TripControllerTest.kt`.

**Interfaces — Produces:**
```kotlin
class TripController(private val clock: () -> Long, private val graceMs: Long = 120_000) {
    fun onConnected(); fun onDisconnected(); fun onFix(fix: GeoFix); fun tick()
    val active: Boolean
    var onTripClosed: (startMs: Long, endMs: Long, km: Double) -> Unit
}
```
- Receiver: manifest-registered for `BluetoothDevice.ACTION_ACL_CONNECTED/DISCONNECTED`; acts only when `device.address == settings.btAddress`; starts `TripService` with action CONNECTED/DISCONNECTED.
- Service: `foregroundServiceType="location"`, ongoing notification "بيسجّل المشوار" with a "اقفل المشوار" action; FusedLocation 3 s / 10 m, high accuracy; feeds `TripController`; on close → `Repository.saveTrip` → trip summary notification "١٢.٤ كم · ١.١ لتر · ٢٠ ج" → low-fuel check → stopSelf.
- Manual start/stop from Home goes through the same service actions.
- Android 12+ blocks starting a foreground service from the background unless the app is exempt from battery optimization and holds background location; onboarding (Task 12) secures both. If the start still throws `ForegroundServiceStartNotAllowedException`, post a notification "اضغط لبدء تسجيل المشوار" instead of failing silently.
- Permissions: FINE + BACKGROUND location, BLUETOOTH_CONNECT (31+), POST_NOTIFICATIONS (33+), FOREGROUND_SERVICE_LOCATION, REQUEST_IGNORE_BATTERY_OPTIMIZATIONS.

- [ ] Step 1: Tests on `TripController`: `disconnect then reconnect within 2 min → one trip`; `disconnect, 2 min pass → trip closed with accumulated km`; `connected with no fixes then closed → km 0 (repo drops it)`; `manual stop closes immediately`.
- [ ] Step 2–4. Then `./gradlew :app:assembleDebug` passes. Commit `feat(app): bluetooth-triggered trip tracking`.

### Task 10: Alerts

**Files:** `notify/Alerts.kt`, `AlertsTest.kt` (Robolectric `ShadowNotificationManager`)

**Interfaces — Produces:** `object Alerts { fun createChannels(ctx); fun tripSummary(ctx, km, liters, egp); fun lowFuel(ctx, state: TankState.Known); fun maintenance(ctx, s: DueStatus); fun priceUpdated(ctx, grade, price) }` and `class AlertChecker(repo, settingsStore)` with `suspend fun runAfterTrip()` / `runDaily()` that apply `LowFuelRule` and `MaintenanceCalculator.shouldRemind`, persisting last-alerted refuel id and per-item last reminder time. Daily run via `WorkManager` periodic 24 h.

- [ ] Step 1: Tests: `low fuel posts once per refuel`; `maintenance reminder not reposted within 7 days`.
- [ ] Step 2–4. Commit `feat(app): notifications for trips, fuel, maintenance, price`.

### Task 11: UI screens

**Files:** `ui/Theme.kt`, `HomeScreen.kt`, `TripsScreen.kt`, `MaintenanceScreen.kt`, `RefuelSheet.kt`, `SettingsScreen.kt`, nav in `MainActivity.kt`.

- Calm palette: dark-neutral background, one accent; large type; bottom nav (الرئيسية | المشاوير | الصيانة) + settings icon.
- Home per spec §7.6 sketch: tank bar + percent + "تقريبًا X كم" + "تقديري" label (or Unknown text "محتاج تفويلة كاملة عشان الحساب يبقى دقيق"); last trip; this month; top maintenance warning; big "فوّلت" button; small manual start/stop.
- Refuel sheet: EGP field, liters field, grade chips (80/92/95), switch "فوّلت على الآخر", save. Shows price-update message when `newPrice != null`.
- Trips: list with swipe/long-press delete + confirm.
- Maintenance: sorted list, each row "اتغيّر النهارده", edit/add/delete dialog.
- Settings: BT device picker (bonded devices), tank capacity, grade, prices (editable), odometer correction, current learned rate (read-only, with count of measurements), backup.

- [ ] Step 1: Compose UI test (Robolectric) `home shows Unknown message before full fill` and `refuel sheet rejects empty input`.
- [ ] Step 2–4; `assembleDebug` passes. Commit `feat(app): arabic RTL screens`.

### Task 12: Onboarding + backup

**Files:** `ui/OnboardingScreen.kt`, `backup/Backup.kt`, `BackupTest.kt`

- Onboarding steps exactly spec §7.7: location (fine → background via settings), BT + notifications, battery optimization (system intent + Samsung text "الإعدادات ← البطارية ← حدود استخدام الخلفية ← تطبيقات لا تنام أبدًا"), pick car BT ("Bluetooth music" will appear in bonded list), tank capacity + odometer + grade. Sets `onboarded = true`, seeds maintenance.
- Backup: export all tables + settings as JSON via `ACTION_CREATE_DOCUMENT`; import via `ACTION_OPEN_DOCUMENT`.
- [ ] Step 1: Test `export then import round-trips trips, refuels, items, settings`.
- [ ] Step 2–4. Commit `feat(app): onboarding and backup`.

### Task 13: Release build and handoff

- [ ] Step 1: Re-verify Egyptian fuel prices (web search); update `PriceBook.DEFAULT` if changed; `./gradlew test` all green.
- [ ] Step 2: `./gradlew :app:assembleDebug`; copy APK to `/home/user/fuel-app/بنزيني.apk`; send to Omar with install steps (allow install from unknown sources) and the one-week field-test checklist: auto-start on BT, trip summary appears, refuel full twice, check rate changes.
- [ ] Step 3: Commit `chore: v1 build`.

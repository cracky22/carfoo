package de.cracky.carfoo

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.concurrent.atomic.AtomicInteger

private inline fun <T> mergeByUpd(
    target: SnapshotStateList<T>,
    incoming: JSONArray,
    decode: (JSONObject) -> T,
    idOf: (T) -> String,
    updOf: (T) -> Long
) {
    for (i in 0 until incoming.length()) {
        val item = decode(incoming.getJSONObject(i))
        val idx = target.indexOfFirst { idOf(it) == idOf(item) }
        if (idx < 0) target.add(item)
        else if (updOf(item) > updOf(target[idx])) target[idx] = item
    }
}

class Store(ctx: Context) {
    private val file = File(ctx.filesDir, "carfoo.json")
    private val sp = ctx.getSharedPreferences("s", 0)
    private val running = AtomicInteger(0)

    val cars = mutableStateListOf<Car>()
    val entries = mutableStateListOf<Entry>()

    var sel by mutableStateOf(sp.getString("sel", "")!!)
    var useBackend by mutableStateOf(sp.getBoolean("be", false))
    var url by mutableStateOf(sp.getString("url", "https://cracky.ddns.net/carfoo")!!)
    var user by mutableStateOf(sp.getString("user", "")!!)
    var token by mutableStateOf(sp.getString("tok", "")!!)
    var status by mutableStateOf("")
    var syncing by mutableStateOf(false)
    var lastSyncAt by mutableLongStateOf(0L)
    var lastSyncMs by mutableLongStateOf(0L)
    var lastHttpCode by mutableIntStateOf(0)
    var debugForceReview by mutableStateOf(false)
    var debugSmartAnalysis by mutableStateOf(sp.getBoolean("dbg_smart", false))
    var debugDailyKmOverride by mutableStateOf(sp.getString("dbg_daily_km", "")!!)
    var calVersion by mutableIntStateOf(0)

    private val api = ApiClient(
        baseUrl = { url },
        token = { token },
        onUnauthorized = { token = ""; pref() },
        onMetrics = { code, ms ->
            lastHttpCode = code
            lastSyncMs = ms
        }
    )

    init {
        if (file.exists()) runCatching {
            val j = JSONObject(file.readText())
            j.getJSONArray("cars").let { a -> for (i in 0 until a.length()) cars.add(a.getJSONObject(i).car()) }
            j.getJSONArray("entries").let { a -> for (i in 0 until a.length()) entries.add(a.getJSONObject(i).entry()) }
        }
    }

    fun pref() {
        sp.edit()
            .putString("sel", sel)
            .putBoolean("be", useBackend)
            .putString("url", url)
            .putString("user", user)
            .putString("tok", token)
            .putBoolean("dbg_smart", debugSmartAnalysis)
            .putString("dbg_daily_km", debugDailyKmOverride)
            .apply()
    }

    fun dailyKmOverrideValue(): Double? =
        debugDailyKmOverride.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }

    fun setSmartAnalysis(enabled: Boolean) {
        debugSmartAnalysis = enabled
        pref()
    }

    fun setDailyKmOverride(raw: String) {
        debugDailyKmOverride = raw.trim()
        pref()
    }

    fun activeReviewYear(car: Car, allEntries: List<Entry>): Int? =
        yearReviewTarget()
            ?: if (debugForceReview) {
                availableReviewYears(car, allEntries).firstOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)
            } else null

    fun calFactor(carId: String): Double =
        sp.getFloat("cal_f_$carId", 1f).toDouble().takeIf { it.isFinite() && it in CAL_FACTOR_RANGE } ?: 1.0

    fun calEntryId(carId: String): String = sp.getString("cal_e_$carId", "") ?: ""
    fun calReportedKm(carId: String): Double = sp.getFloat("cal_r_$carId", 0f).toDouble()
    fun calAt(carId: String): Long = sp.getLong("cal_t_$carId", 0L)

    fun lastVersionCode(): Int = sp.getInt("last_ver_code", -1)

    fun setLastVersionCode(code: Int) {
        sp.edit().putInt("last_ver_code", code).apply()
    }

    fun setCalibration(carId: String, entryId: String, factor: Double, reportedKm: Double) {
        val clamped = factor.coerceIn(CAL_FACTOR_RANGE)
        sp.edit()
            .putFloat("cal_f_$carId", clamped.toFloat())
            .putString("cal_e_$carId", entryId)
            .putFloat("cal_r_$carId", reportedKm.toFloat())
            .putLong("cal_t_$carId", System.currentTimeMillis())
            .apply()
        calVersion++
    }

    fun resetCalibration(carId: String) {
        sp.edit()
            .remove("cal_f_$carId")
            .remove("cal_e_$carId")
            .remove("cal_r_$carId")
            .remove("cal_t_$carId")
            .apply()
        calVersion++
    }

    /** Entfernt alle als gelöscht markierten Einträge und Autos endgültig aus dem lokalen Speicher. */
    fun purgeLocal(): Pair<Int, Int> {
        val removedCars = cars.count { it.del }
        val removedEntries = entries.count { it.del }
        if (removedCars > 0) cars.removeAll { it.del }
        if (removedEntries > 0) entries.removeAll { it.del }
        if (removedCars > 0 || removedEntries > 0) save()
        return removedCars to removedEntries
    }

    /** Entfernt alle als gelöscht markierten Datensätze des angemeldeten Nutzers endgültig auf dem Server. */
    suspend fun purgeServer(): Pair<Int, Int> = withContext(Dispatchers.IO) { api.purge() }

    /** Führt Purge (bei aktivem Sync zuerst Sync + Server-Purge) aus und liefert `(ok, meldung)`. */
    suspend fun purgeDeleted(): Pair<Boolean, String> {
        if (!canSync()) {
            val (lc, le) = purgeLocal()
            return true to "Lokal entfernt: $lc Autos, $le Einträge"
        }
        if (!syncNow()) return false to "Sync vor Purge fehlgeschlagen: $status"
        return try {
            val (sc, se) = purgeServer()
            val (lc, le) = purgeLocal()
            true to "Entfernt · Server: $sc Autos / $se Einträge · Lokal: $lc Autos / $le Einträge"
        } catch (e: Exception) {
            val msg = if (e.message == "HTTP 404") {
                "Server unterstützt /api/purge noch nicht (Backend aktualisieren)"
            } else {
                "Server-Purge fehlgeschlagen: ${e.message}"
            }
            false to msg
        }
    }

    fun stateJson(): JSONObject = encodeState(cars, entries)
    fun rawJson(): String = encodeState(cars, entries).toString(2)
    fun storageSizeBytes(): Long = if (file.exists()) file.length() else 0L

    fun reloadPrefs() {
        sel = sp.getString("sel", "") ?: ""
        useBackend = sp.getBoolean("be", false)
        url = sp.getString("url", "https://cracky.ddns.net/carfoo") ?: "https://cracky.ddns.net/carfoo"
        user = sp.getString("user", "") ?: ""
        token = sp.getString("tok", "") ?: ""
        debugSmartAnalysis = sp.getBoolean("dbg_smart", false)
        debugDailyKmOverride = sp.getString("dbg_daily_km", "") ?: ""
        calVersion++
    }

    fun importState(j: JSONObject) {
        val nextCars = mutableListOf<Car>()
        val nextEntries = mutableListOf<Entry>()
        val carsArr = j.optJSONArray("cars") ?: JSONArray()
        val entriesArr = j.optJSONArray("entries") ?: JSONArray()
        for (i in 0 until carsArr.length()) nextCars.add(carsArr.getJSONObject(i).car())
        for (i in 0 until entriesArr.length()) nextEntries.add(entriesArr.getJSONObject(i).entry())
        cars.clear()
        cars.addAll(nextCars)
        entries.clear()
        entries.addAll(nextEntries)
        save()
    }

    @Synchronized
    fun save() {
        file.writeText(encodeState(cars, entries).toString())
    }

    fun upsert(c: Car) {
        val next = c.copy(upd = System.currentTimeMillis())
        val idx = cars.indexOfFirst { it.id == c.id }
        if (idx >= 0) cars[idx] = next else cars.add(next)
        save()
    }

    fun upsert(e: Entry) {
        val next = e.copy(upd = System.currentTimeMillis())
        val idx = entries.indexOfFirst { it.id == e.id }
        if (idx >= 0) entries[idx] = next else entries.add(next)
        save()
    }

    fun login(pw: String) {
        token = api.login(user, pw)
        pref()
    }

    fun sync() {
        val r = api.sync(cars, entries)
        mergeByUpd(cars, r.getJSONArray("cars"), { it.car() }, { it.id }, { it.upd })
        mergeByUpd(entries, r.getJSONArray("entries"), { it.entry() }, { it.id }, { it.upd })
        save()
        lastSyncAt = System.currentTimeMillis()
    }

    /** Sync im IO-Thread; true bei Erfolg */
    suspend fun syncNow(): Boolean = withContext(Dispatchers.IO) {
        if (running.getAndIncrement() == 0) syncing = true
        try {
            sync()
            status = "Synchronisiert"
            true
        } catch (e: Exception) {
            status = "Sync-Fehler: ${e.message}"
            false
        } finally {
            if (running.decrementAndGet() == 0) syncing = false
        }
    }

    /** Testet Erreichbarkeit des Servers (GET auf Basis-URL) und gibt Status + Latenz zurück. */
    suspend fun pingServer(): String = withContext(Dispatchers.IO) { api.ping() }

    fun canSync() = useBackend && token.isNotEmpty()

    fun trySync(sc: CoroutineScope) {
        if (canSync()) sc.launch { syncNow() }
    }
}

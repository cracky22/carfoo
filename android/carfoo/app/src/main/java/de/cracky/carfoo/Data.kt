package de.cracky.carfoo

import android.content.Context
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import org.json.*
import java.io.File
import java.net.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.roundToInt

val EXPENSE_CATS = listOf("Reifen", "Reparatur", "Ölwechsel", "TÜV", "Sonstiges")

data class Reminder(
    val id: String = UUID.randomUUID().toString(),
    val kind: String = "custom", // "tuv", "oil", "custom"
    val title: String,
    val enabled: Boolean = true,
    val months: Int = 0,
    val kmInterval: Int = 0,
    val lastDate: Long = 0L,
    val lastKm: Int = 0
)

data class Car(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val fuel: String,
    val tank: Double,
    val km: Int,
    val reminders: List<Reminder> = emptyList(),
    val upd: Long = System.currentTimeMillis(),
    val del: Boolean = false
)

data class Entry(
    val id: String = UUID.randomUUID().toString(),
    val carId: String,
    val type: String,
    val date: Long = System.currentTimeMillis(),
    val km: Int,
    val liters: Double = 0.0,
    val total: Double = 0.0,
    val cat: String = "",
    val note: String = "",
    val full: Boolean = true,
    val upd: Long = System.currentTimeMillis(),
    val del: Boolean = false
)

fun Reminder.js(): JSONObject = JSONObject()
    .put("id", id)
    .put("kind", kind)
    .put("title", title)
    .put("enabled", enabled)
    .put("months", months)
    .put("kmInterval", kmInterval)
    .put("lastDate", lastDate)
    .put("lastKm", lastKm)

fun JSONObject.reminder() = Reminder(
    id = optString("id", UUID.randomUUID().toString()),
    kind = optString("kind", "custom"),
    title = optString("title", "Erinnerung"),
    enabled = optBoolean("enabled", true),
    months = optInt("months", 0),
    kmInterval = optInt("kmInterval", 0),
    lastDate = optLong("lastDate", 0L),
    lastKm = optInt("lastKm", 0)
)

fun Car.js(): JSONObject = JSONObject()
    .put("id", id).put("name", name).put("fuel", fuel).put("tank", tank).put("km", km)
    .put("reminders", JSONArray(reminders.map { it.js() }))
    .put("upd", upd).put("del", del)

fun JSONObject.car(): Car {
    val rems = optJSONArray("reminders")?.let { a ->
        List(a.length()) { i -> a.getJSONObject(i).reminder() }
    } ?: emptyList()
    return Car(getString("id"), optString("name"), optString("fuel"), optDouble("tank", 0.0), optInt("km"), rems, optLong("upd"), optBoolean("del"))
}

fun Entry.js(): JSONObject = JSONObject()
    .put("id", id).put("carId", carId).put("type", type).put("date", date).put("km", km)
    .put("liters", liters).put("total", total).put("cat", cat).put("note", note)
    .put("full", full).put("upd", upd).put("del", del)

fun JSONObject.entry() = Entry(
    getString("id"), getString("carId"), getString("type"), optLong("date"), optInt("km"),
    optDouble("liters", 0.0), optDouble("total", 0.0), optString("cat"), optString("note"),
    optBoolean("full", true), optLong("upd"), optBoolean("del")
)

fun f(d: Double, n: Int = 2): String = String.format(Locale.GERMANY, "%.${n}f", d)
fun dt(l: Long): String = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY).format(Date(l))

fun defaultTuvReminder(lastDate: Long = 0L, lastKm: Int = 0) =
    Reminder(kind = "tuv", title = "TÜV", enabled = true, months = 24, kmInterval = 0, lastDate = lastDate, lastKm = lastKm)

fun defaultOilReminder(lastDate: Long = 0L, lastKm: Int = 0) =
    Reminder(kind = "oil", title = "Ölwechsel", enabled = true, months = 12, kmInterval = 15000, lastDate = lastDate, lastKm = lastKm)

class Store(ctx: Context) {
    private val file = File(ctx.filesDir, "carfoo.json")
    private val sp = ctx.getSharedPreferences("s", 0)
    val cars = mutableStateListOf<Car>()
    val entries = mutableStateListOf<Entry>()
    var sel by mutableStateOf(sp.getString("sel", "")!!)
    var useBackend by mutableStateOf(sp.getBoolean("be", false))
    var url by mutableStateOf(sp.getString("url", "https://cracky.ddns.net/carfoo")!!)
    var user by mutableStateOf(sp.getString("user", "")!!)
    var token by mutableStateOf(sp.getString("tok", "")!!)
    var status by mutableStateOf("")
    var syncing by mutableStateOf(false)
    private val running = java.util.concurrent.atomic.AtomicInteger(0)
    var lastSyncAt by mutableLongStateOf(0L)
    var lastSyncMs by mutableLongStateOf(0L)
    var lastHttpCode by mutableIntStateOf(0)
    var debugForceReview by mutableStateOf(false)

    init {
        if (file.exists()) runCatching {
            val j = JSONObject(file.readText())
            j.getJSONArray("cars").let { a -> for (i in 0 until a.length()) cars.add(a.getJSONObject(i).car()) }
            j.getJSONArray("entries").let { a -> for (i in 0 until a.length()) entries.add(a.getJSONObject(i).entry()) }
        }
    }

    fun pref() { sp.edit().putString("sel", sel).putBoolean("be", useBackend).putString("url", url).putString("user", user).putString("tok", token).apply() }
    fun rawJson(): String = JSONObject().put("cars", JSONArray(cars.map { it.js() })).put("entries", JSONArray(entries.map { it.js() })).toString(2)
    fun storageSizeBytes(): Long = if (file.exists()) file.length() else 0L
    @Synchronized fun save() { file.writeText(JSONObject().put("cars", JSONArray(cars.map { it.js() })).put("entries", JSONArray(entries.map { it.js() })).toString()) }
    fun upsert(c: Car) { val n = c.copy(upd = System.currentTimeMillis()); val i = cars.indexOfFirst { it.id == c.id }; if (i >= 0) cars[i] = n else cars.add(n); save() }
    fun upsert(e: Entry) { val n = e.copy(upd = System.currentTimeMillis()); val i = entries.indexOfFirst { it.id == e.id }; if (i >= 0) entries[i] = n else entries.add(n); save() }

    private fun http(path: String, body: JSONObject, auth: Boolean): JSONObject {
        val t0 = System.currentTimeMillis()
        val c = URL(url.trim().trimEnd('/') + path).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 8000; c.readTimeout = 15000
        c.setRequestProperty("Content-Type", "application/json")
        if (auth) c.setRequestProperty("Authorization", "Bearer $token")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        lastHttpCode = c.responseCode
        lastSyncMs = System.currentTimeMillis() - t0
        if (c.responseCode == 401) { if (auth) { token = ""; pref() }; throw Exception("Login nötig / falsche Daten") }
        if (c.responseCode != 200) throw Exception("HTTP ${c.responseCode}")
        return JSONObject(c.inputStream.bufferedReader().readText())
    }

    fun login(pw: String) { token = http("/api/login", JSONObject().put("user", user).put("password", pw), false).getString("token"); pref() }

    fun sync() {
        val r = http("/api/sync", JSONObject().put("cars", JSONArray(cars.map { it.js() })).put("entries", JSONArray(entries.map { it.js() })), true)
        r.getJSONArray("cars").let { a -> for (i in 0 until a.length()) { val c = a.getJSONObject(i).car(); val k = cars.indexOfFirst { it.id == c.id }
            if (k < 0) cars.add(c) else if (c.upd > cars[k].upd) cars[k] = c } }
        r.getJSONArray("entries").let { a -> for (i in 0 until a.length()) { val e = a.getJSONObject(i).entry(); val k = entries.indexOfFirst { it.id == e.id }
            if (k < 0) entries.add(e) else if (e.upd > entries[k].upd) entries[k] = e } }
        save()
        lastSyncAt = System.currentTimeMillis()
    }

    /** Sync im IO-Thread; true bei Erfolg */
    suspend fun syncNow(): Boolean = withContext(Dispatchers.IO) {
        if (running.getAndIncrement() == 0) syncing = true
        try { sync(); status = "Synchronisiert"; true } catch (e: Exception) { status = "Sync-Fehler: ${e.message}"; false }
        finally { if (running.decrementAndGet() == 0) syncing = false }
    }

    /** Testet Erreichbarkeit des Servers (GET auf Basis-URL) und gibt Status + Latenz zurück. */
    suspend fun pingServer(): String = withContext(Dispatchers.IO) {
        val target = url.trim().trimEnd('/') + "/"
        val t0 = System.currentTimeMillis()
        try {
            val c = URL(target).openConnection() as HttpURLConnection
            c.requestMethod = "GET"; c.connectTimeout = 5000; c.readTimeout = 5000
            val code = c.responseCode
            val ms = System.currentTimeMillis() - t0
            lastHttpCode = code
            "Erreichbar (HTTP $code, ${ms} ms)"
        } catch (e: Exception) {
            val ms = System.currentTimeMillis() - t0
            "Fehler nach ${ms} ms: ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    fun canSync() = useBackend && token.isNotEmpty()

    fun trySync(sc: CoroutineScope) {
        if (canSync()) sc.launch { syncNow() }
    }
}

class S(
    val cons: List<Pair<Long, Double>>,
    val ppl: List<Pair<Long, Double>>,
    val monthly: List<Pair<Long, Double>>,
    val kms: List<Pair<Long, Double>>,
    val avg: Double?,
    val total: Double,
    val perKm: Double?,
    val perDay: Double,
    val rem: Double?,
    val refuel: Double?,
    val dist: Int
)

fun dayStart(t: Long): Long = Calendar.getInstance().apply {
    timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

fun addMonths(t: Long, months: Int): Long = Calendar.getInstance().apply {
    timeInMillis = dayStart(t)
    add(Calendar.MONTH, months)
}.timeInMillis

/** Chronologisch: zuerst nach Datum (Tag), am selben Tag nach Kilometerstand. Die Eintragungszeit spielt keine Rolle. */
fun chrono(es: List<Entry>): List<Entry> = es.sortedWith(compareBy<Entry>({ dayStart(it.date) }, { it.km }))

/** Aktueller Kilometerstand = letzter Eintrag nach angegebenem Datum (nicht car.km, das kann veraltet/falsch sein). */
fun curKm(car: Car, all: List<Entry>): Int = chrono(all.filter { it.carId == car.id && !it.del }).lastOrNull()?.km ?: car.km

/** Ein Verbrauchsabschnitt: von einer Volltankung bis zur nächsten. liters = alles, was dazwischen (inkl. Teilbetankungen) getankt wurde. */
class Seg(val e: Entry, val liters: Double, val dist: Int)

/**
 * Verbrauch nur zwischen zwei Volltankungen: Teilbetankungen dazwischen werden aufsummiert.
 * Eine Teilbetankung hat selbst keinen Verbrauchswert, ihre Liter zählen zum nächsten vollen Abschnitt.
 */
fun segments(es: List<Entry>): List<Seg> {
    val fu = chrono(es.filter { it.type == "fuel" && it.liters > 0 })
    val out = ArrayList<Seg>()
    var base: Int? = null; var acc = 0.0
    for (e in fu) {
        if (base != null) acc += e.liters
        if (e.full) {
            if (base != null) { val d = e.km - base; if (d > 0) out.add(Seg(e, acc, d)) }
            base = e.km; acc = 0.0
        }
    }
    return out
}

/** Verbrauch (L/100km) je Volltankung, die einen Abschnitt abschließt. */
fun consMap(es: List<Entry>): Map<String, Double> = segments(es).associate { it.e.id to it.liters / it.dist * 100 }

fun calc(car: Car, all: List<Entry>): S {
    val es = chrono(all.filter { it.carId == car.id && !it.del })
    val fu = es.filter { it.type == "fuel" && it.liters > 0 }
    val sg = segments(es)
    val cons = sg.map { it.e.date to it.liters / it.dist * 100 }
    val sl = sg.sumOf { it.liters }; val sd = sg.sumOf { it.dist }
    val avg = if (sd > 0) sl / sd * 100 else null
    val ym = SimpleDateFormat("yyyyMM", Locale.US)
    val monthly = es.filter { it.total > 0 }.groupBy { ym.format(Date(it.date)) }.values.map { g -> g.minOf { it.date } to g.sumOf { it.total } }.sortedBy { it.first }
    val total = es.sumOf { it.total }
    val span = if (es.isEmpty()) 0 else es.maxOf { it.km } - es.minOf { it.km }
    val days = if (es.isEmpty()) 1.0 else maxOf(1.0, (es.maxOf { it.date } - es.minOf { it.date }) / 86400000.0)
    // Bezugspunkt für die Reichweite ist die letzte Volltankung; Teilbetankungen danach erhöhen die Reichweite
    val li = fu.indexOfLast { it.full }
    var rem: Double? = null; var refuel: Double? = null
    if (avg != null && li >= 0 && car.tank > 0) {
        val range = car.tank / avg * 100
        val cur = es.last().km
        val extra = fu.drop(li + 1).sumOf { it.liters } / avg * 100
        rem = minOf(range, range - maxOf(0, cur - fu[li].km) + extra); refuel = rem - range * 0.15
    }
    return S(cons, fu.map { it.date to it.total / it.liters }, monthly, es.map { it.date to it.km.toDouble() },
        avg, total, if (span > 0) total / span else null, span / days, rem, refuel, span)
}

// ---------- Erinnerungen (TÜV, Ölwechsel, etc.) ----------
enum class Urgency { OVERDUE, DUE_SOON, OK, UNSET }

data class ReminderStatus(
    val reminder: Reminder,
    val dueDate: Long?,
    val daysLeft: Int?,
    val dueKm: Int?,
    val kmLeft: Int?,
    val urgency: Urgency
)

fun evalReminder(r: Reminder, currentKm: Int, now: Long = System.currentTimeMillis()): ReminderStatus {
    val dueDate = if (r.months > 0 && r.lastDate > 0L) addMonths(r.lastDate, r.months) else null
    val daysLeft = dueDate?.let { ((dayStart(it) - dayStart(now)).toDouble() / 86400000.0).roundToInt() }
    val dueKm = if (r.kmInterval > 0 && (r.lastKm > 0 || r.lastDate > 0L)) r.lastKm + r.kmInterval else null
    val kmLeft = dueKm?.let { it - currentKm }
    val urgency = when {
        dueDate == null && dueKm == null -> Urgency.UNSET
        (daysLeft != null && daysLeft < 0) || (kmLeft != null && kmLeft <= 0) -> Urgency.OVERDUE
        (daysLeft != null && daysLeft <= 30) || (kmLeft != null && kmLeft <= 1000) -> Urgency.DUE_SOON
        else -> Urgency.OK
    }
    return ReminderStatus(r, dueDate, daysLeft, dueKm, kmLeft, urgency)
}

fun reminderSummary(st: ReminderStatus): String {
    val parts = mutableListOf<String>()
    st.daysLeft?.let { d ->
        parts += when {
            d < 0 -> "seit ${-d} ${if (d == -1) "Tag" else "Tagen"} überfällig (${dt(st.dueDate!!)})"
            d == 0 -> "heute fällig (${dt(st.dueDate!!)})"
            else -> "in $d ${if (d == 1) "Tag" else "Tagen"} (${dt(st.dueDate!!)})"
        }
    }
    st.kmLeft?.let { k ->
        parts += when {
            k <= 0 -> "${f((-k).toDouble(), 0)} km drüber (bei ${f(st.dueKm!!.toDouble(), 0)} km)"
            else -> "in ${f(k.toDouble(), 0)} km (bei ${f(st.dueKm!!.toDouble(), 0)} km)"
        }
    }
    return if (parts.isEmpty()) "Letzter Termin nicht gesetzt" else parts.joinToString(" · ")
}

/** Aktualisiert passende aktive Erinnerungen automatisch beim Speichern einer Ausgabe (z. B. TÜV oder Ölwechsel). */
fun applyExpenseToReminders(car: Car, entry: Entry): Car? {
    if (entry.type != "expense" || car.reminders.isEmpty()) return null
    val cLow = entry.cat.lowercase(Locale.GERMANY)
    var changed = false
    val updated = car.reminders.map { r ->
        val matches = r.enabled && (
            (cLow == "tüv" && (r.kind == "tuv" || r.title.lowercase(Locale.GERMANY).contains("tüv"))) ||
            (cLow == "ölwechsel" && (r.kind == "oil" || r.title.lowercase(Locale.GERMANY).contains("öl")))
        )
        if (matches && (entry.date >= r.lastDate || entry.km >= r.lastKm)) {
            changed = true
            r.copy(lastDate = maxOf(r.lastDate, entry.date), lastKm = maxOf(r.lastKm, entry.km))
        } else r
    }
    return if (changed) car.copy(reminders = updated) else null
}

// ---------- Jahresrückblick ----------
// läuft über den Jahreswechsel: Start im Dezember, Ende im Januar des Folgejahres.
private const val REVIEW_START_MONTH = Calendar.DECEMBER
private const val REVIEW_START_DAY = 20
private const val REVIEW_END_MONTH = Calendar.JANUARY
private const val REVIEW_END_DAY = 20

/** Lesbarer Zeitraum für die Oberfläche, z. B. "20.12. bis 20.01.". */
fun yearReviewWindowLabel(): String = String.format(
    Locale.GERMANY, "%02d.%02d. bis %02d.%02d.",
    REVIEW_START_DAY, REVIEW_START_MONTH + 1, REVIEW_END_DAY, REVIEW_END_MONTH + 1
)

fun yearReviewTarget(now: Long = System.currentTimeMillis()): Int? {
    val c = Calendar.getInstance().apply { timeInMillis = now }
    val year = c.get(Calendar.YEAR)
    val month = c.get(Calendar.MONTH)
    val day = c.get(Calendar.DAY_OF_MONTH)
    val afterStart = month > REVIEW_START_MONTH || (month == REVIEW_START_MONTH && day >= REVIEW_START_DAY)
    val beforeEnd = month < REVIEW_END_MONTH || (month == REVIEW_END_MONTH && day <= REVIEW_END_DAY)
    return when {
        afterStart -> year
        beforeEnd -> year - 1
        else -> null
    }
}

class YearReview(
    val year: Int,
    val distKm: Int,
    val refuels: Int,
    val liters: Double,
    val fuelCost: Double,
    val expenseCost: Double,
    val totalCost: Double,
    val avgCons: Double?,
    val avgPpl: Double?,
    val costPerKm: Double?,
    val topMonth: String?,
    val entryCount: Int,
    val monthlyCosts: List<Double>,
    val prevDistKm: Int?,
    val prevTotalCost: Double?
)

private fun entryYear(t: Long): Int = Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.YEAR)
private fun entryMonth(t: Long): Int = Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.MONTH)

fun availableReviewYears(car: Car, all: List<Entry>): List<Int> =
    all.filter { it.carId == car.id && !it.del }.map { entryYear(it.date) }.distinct().sortedDescending()

private fun yearDistance(es: List<Entry>, year: Int): Int? {
    val ye = es.filter { entryYear(it.date) == year }
    if (ye.isEmpty()) return null
    val baseKm = es.lastOrNull { entryYear(it.date) < year }?.km ?: ye.first().km
    return maxOf(0, ye.maxOf { it.km } - baseKm)
}

fun calcYearReview(car: Car, all: List<Entry>, year: Int): YearReview? {
    val es = chrono(all.filter { it.carId == car.id && !it.del })
    val yes = es.filter { entryYear(it.date) == year }
    if (yes.isEmpty()) return null

    val distKm = yearDistance(es, year) ?: 0
    val fu = yes.filter { it.type == "fuel" && it.liters > 0 }
    val liters = fu.sumOf { it.liters }
    val fuelCost = fu.sumOf { it.total }
    val expenseCost = yes.filter { it.type == "expense" }.sumOf { it.total }
    val totalCost = yes.sumOf { it.total }

    val yearSegs = segments(es).filter { entryYear(it.e.date) == year }
    val segL = yearSegs.sumOf { it.liters }
    val segD = yearSegs.sumOf { it.dist }
    val avgCons = if (segD > 0) segL / segD * 100 else null
    val avgPpl = if (liters > 0) fuelCost / liters else null
    val costPerKm = if (distKm > 0) totalCost / distKm else null

    val monthly = DoubleArray(12)
    yes.filter { it.total > 0 }.forEach { monthly[entryMonth(it.date)] += it.total }
    val topIdx = monthly.indices.maxByOrNull { monthly[it] }?.takeIf { monthly[it] > 0 }
    val topMonth = topIdx?.let { "${java.text.DateFormatSymbols(Locale.GERMANY).months[it]} (${f(monthly[it])} €)" }

    val prevEntries = es.filter { entryYear(it.date) == year - 1 }
    val prevDist = yearDistance(es, year - 1)
    val prevCost = if (prevEntries.isEmpty()) null else prevEntries.sumOf { it.total }

    return YearReview(
        year, distKm, fu.size, liters, fuelCost, expenseCost, totalCost,
        avgCons, avgPpl, costPerKm, topMonth, yes.size,
        monthly.toList(), prevDist, prevCost
    )
}
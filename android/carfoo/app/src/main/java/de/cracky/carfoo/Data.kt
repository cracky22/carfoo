package de.cracky.carfoo

import android.content.Context
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import org.json.*
import java.io.File
import java.net.*
import java.text.SimpleDateFormat
import java.util.*

data class Car(val id: String = UUID.randomUUID().toString(), val name: String, val fuel: String, val tank: Double, val km: Int,
               val upd: Long = System.currentTimeMillis(), val del: Boolean = false)
data class Entry(val id: String = UUID.randomUUID().toString(), val carId: String, val type: String, val date: Long = System.currentTimeMillis(),
                 val km: Int, val liters: Double = 0.0, val total: Double = 0.0, val cat: String = "", val note: String = "",
                 val upd: Long = System.currentTimeMillis(), val del: Boolean = false)

fun Car.js() = JSONObject().put("id", id).put("name", name).put("fuel", fuel).put("tank", tank).put("km", km).put("upd", upd).put("del", del)
fun JSONObject.car() = Car(getString("id"), optString("name"), optString("fuel"), optDouble("tank", 0.0), optInt("km"), optLong("upd"), optBoolean("del"))
fun Entry.js() = JSONObject().put("id", id).put("carId", carId).put("type", type).put("date", date).put("km", km).put("liters", liters)
    .put("total", total).put("cat", cat).put("note", note).put("upd", upd).put("del", del)
fun JSONObject.entry() = Entry(getString("id"), getString("carId"), getString("type"), optLong("date"), optInt("km"), optDouble("liters", 0.0),
    optDouble("total", 0.0), optString("cat"), optString("note"), optLong("upd"), optBoolean("del"))

fun f(d: Double, n: Int = 2): String = String.format(Locale.GERMANY, "%.${n}f", d)
fun dt(l: Long): String = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY).format(Date(l))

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

    init {
        if (file.exists()) runCatching {
            val j = JSONObject(file.readText())
            j.getJSONArray("cars").let { a -> for (i in 0 until a.length()) cars.add(a.getJSONObject(i).car()) }
            j.getJSONArray("entries").let { a -> for (i in 0 until a.length()) entries.add(a.getJSONObject(i).entry()) }
        }
    }

    fun pref() { sp.edit().putString("sel", sel).putBoolean("be", useBackend).putString("url", url).putString("user", user).putString("tok", token).apply() }
    @Synchronized fun save() { file.writeText(JSONObject().put("cars", JSONArray(cars.map { it.js() })).put("entries", JSONArray(entries.map { it.js() })).toString()) }
    fun upsert(c: Car) { val n = c.copy(upd = System.currentTimeMillis()); val i = cars.indexOfFirst { it.id == c.id }; if (i >= 0) cars[i] = n else cars.add(n); save() }
    fun upsert(e: Entry) { val n = e.copy(upd = System.currentTimeMillis()); val i = entries.indexOfFirst { it.id == e.id }; if (i >= 0) entries[i] = n else entries.add(n); save() }

    private fun http(path: String, body: JSONObject, auth: Boolean): JSONObject {
        val c = URL(url.trim().trimEnd('/') + path).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 8000; c.readTimeout = 15000
        c.setRequestProperty("Content-Type", "application/json")
        if (auth) c.setRequestProperty("Authorization", "Bearer $token")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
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
    }

    /** Sync im IO-Thread; true bei Erfolg */
    suspend fun syncNow(): Boolean = withContext(Dispatchers.IO) {
        try { sync(); status = "Synchronisiert"; true } catch (e: Exception) { status = "Sync-Fehler: ${e.message}"; false }
    }

    fun canSync() = useBackend && token.isNotEmpty()

    fun trySync(sc: CoroutineScope) {
        if (canSync()) sc.launch { syncNow() }
    }
}

class S(val cons: List<Pair<Long, Double>>, val ppl: List<Pair<Long, Double>>, val monthly: List<Pair<Long, Double>>, val kms: List<Pair<Long, Double>>,
        val avg: Double?, val total: Double, val perKm: Double?, val perDay: Double, val rem: Double?, val refuel: Double?, val dist: Int)

private fun dayStart(t: Long): Long = Calendar.getInstance().apply {
    timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

/** Chronologisch: zuerst nach Datum (Tag), am selben Tag nach Kilometerstand. Die Eintragungszeit spielt keine Rolle. */
fun chrono(es: List<Entry>): List<Entry> = es.sortedWith(compareBy<Entry>({ dayStart(it.date) }, { it.km }))

/** Aktueller Kilometerstand = letzter Eintrag nach angegebenem Datum (nicht car.km, das kann veraltet/falsch sein). */
fun curKm(car: Car, all: List<Entry>): Int = chrono(all.filter { it.carId == car.id && !it.del }).lastOrNull()?.km ?: car.km

/** Verbrauch je Tankfüllung (Annahme: jedes Mal voll getankt) */
fun consMap(es: List<Entry>): Map<String, Double> {
    val fu = chrono(es.filter { it.type == "fuel" && it.liters > 0 })
    val m = HashMap<String, Double>()
    for (i in 1 until fu.size) { val d = fu[i].km - fu[i - 1].km; if (d > 0) m[fu[i].id] = fu[i].liters / d * 100 }
    return m
}

fun calc(car: Car, all: List<Entry>): S {
    val es = chrono(all.filter { it.carId == car.id && !it.del })
    val fu = es.filter { it.type == "fuel" && it.liters > 0 }
    val cm = consMap(es)
    val cons = fu.filter { cm.containsKey(it.id) }.map { it.date to cm[it.id]!! }
    var sl = 0.0; var sd = 0
    for (i in 1 until fu.size) { val d = fu[i].km - fu[i - 1].km; if (d > 0) { sl += fu[i].liters; sd += d } }
    val avg = if (sd > 0) sl / sd * 100 else null
    val ym = SimpleDateFormat("yyyyMM", Locale.US)
    val monthly = es.filter { it.total > 0 }.groupBy { ym.format(Date(it.date)) }.values.map { g -> g.minOf { it.date } to g.sumOf { it.total } }.sortedBy { it.first }
    val total = es.sumOf { it.total }
    val span = if (es.isEmpty()) 0 else es.maxOf { it.km } - es.minOf { it.km }
    val days = if (es.isEmpty()) 1.0 else maxOf(1.0, (es.maxOf { it.date } - es.minOf { it.date }) / 86400000.0)
    val last = fu.lastOrNull()package de.cracky.carfoo

import android.content.Context
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import org.json.*
import java.io.File
import java.net.*
import java.text.SimpleDateFormat
import java.util.*

data class Car(val id: String = UUID.randomUUID().toString(), val name: String, val fuel: String, val tank: Double, val km: Int,
               val upd: Long = System.currentTimeMillis(), val del: Boolean = false)
data class Entry(val id: String = UUID.randomUUID().toString(), val carId: String, val type: String, val date: Long = System.currentTimeMillis(),
                 val km: Int, val liters: Double = 0.0, val total: Double = 0.0, val cat: String = "", val note: String = "", val full: Boolean = true,
                 val upd: Long = System.currentTimeMillis(), val del: Boolean = false)

fun Car.js() = JSONObject().put("id", id).put("name", name).put("fuel", fuel).put("tank", tank).put("km", km).put("upd", upd).put("del", del)
fun JSONObject.car() = Car(getString("id"), optString("name"), optString("fuel"), optDouble("tank", 0.0), optInt("km"), optLong("upd"), optBoolean("del"))
fun Entry.js() = JSONObject().put("id", id).put("carId", carId).put("type", type).put("date", date).put("km", km).put("liters", liters)
    .put("total", total).put("cat", cat).put("note", note).put("full", full).put("upd", upd).put("del", del)
fun JSONObject.entry() = Entry(getString("id"), getString("carId"), getString("type"), optLong("date"), optInt("km"), optDouble("liters", 0.0),
    optDouble("total", 0.0), optString("cat"), optString("note"), optBoolean("full", true), optLong("upd"), optBoolean("del"))

fun f(d: Double, n: Int = 2): String = String.format(Locale.GERMANY, "%.${n}f", d)
fun dt(l: Long): String = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY).format(Date(l))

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

    init {
        if (file.exists()) runCatching {
            val j = JSONObject(file.readText())
            j.getJSONArray("cars").let { a -> for (i in 0 until a.length()) cars.add(a.getJSONObject(i).car()) }
            j.getJSONArray("entries").let { a -> for (i in 0 until a.length()) entries.add(a.getJSONObject(i).entry()) }
        }
    }

    fun pref() { sp.edit().putString("sel", sel).putBoolean("be", useBackend).putString("url", url).putString("user", user).putString("tok", token).apply() }
    @Synchronized fun save() { file.writeText(JSONObject().put("cars", JSONArray(cars.map { it.js() })).put("entries", JSONArray(entries.map { it.js() })).toString()) }
    fun upsert(c: Car) { val n = c.copy(upd = System.currentTimeMillis()); val i = cars.indexOfFirst { it.id == c.id }; if (i >= 0) cars[i] = n else cars.add(n); save() }
    fun upsert(e: Entry) { val n = e.copy(upd = System.currentTimeMillis()); val i = entries.indexOfFirst { it.id == e.id }; if (i >= 0) entries[i] = n else entries.add(n); save() }

    private fun http(path: String, body: JSONObject, auth: Boolean): JSONObject {
        val c = URL(url.trim().trimEnd('/') + path).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 8000; c.readTimeout = 15000
        c.setRequestProperty("Content-Type", "application/json")
        if (auth) c.setRequestProperty("Authorization", "Bearer $token")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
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
    }

    /** Sync im IO-Thread; true bei Erfolg */
    suspend fun syncNow(): Boolean = withContext(Dispatchers.IO) {
        try { sync(); status = "Synchronisiert"; true } catch (e: Exception) { status = "Sync-Fehler: ${e.message}"; false }
    }

    fun canSync() = useBackend && token.isNotEmpty()

    fun trySync(sc: CoroutineScope) {
        if (canSync()) sc.launch { syncNow() }
    }
}

class S(val cons: List<Pair<Long, Double>>, val ppl: List<Pair<Long, Double>>, val monthly: List<Pair<Long, Double>>, val kms: List<Pair<Long, Double>>,
        val avg: Double?, val total: Double, val perKm: Double?, val perDay: Double, val rem: Double?, val refuel: Double?, val dist: Int)

private fun dayStart(t: Long): Long = Calendar.getInstance().apply {
    timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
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

/** Verbrauch (L/100km) je Volltankung, die einen Abschnitt abschließt */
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
    // Bezugspunkt für die Reichweite is die letzte Volltankung; teilbetankungen danach erhöhen die Reichweite
    val li = fu.indexOfLast { it.full }
    var rem: Double? = null; var refuel: Double? = null
    if (avg != null && li >= 0 && car.tank > 0) {
        val range = car.tank / avg * 100
        val cur = es.last().km // is chronologisch nach angegebenem Datum
        val extra = fu.drop(li + 1).sumOf { it.liters } / avg * 100
        rem = minOf(range, range - maxOf(0, cur - fu[li].km) + extra); refuel = rem - range * 0.15
    }
    return S(cons, fu.map { it.date to it.total / it.liters }, monthly, es.map { it.date to it.km.toDouble() },
        avg, total, if (span > 0) total / span else null, span / days, rem, refuel, span)
}
    var rem: Double? = null; var refuel: Double? = null
    if (avg != null && last != null && car.tank > 0) {
        val range = car.tank / avg * 100
        val cur = es.last().km // is chronologisch nach angegebenem Datum
        rem = range - maxOf(0, cur - last.km); refuel = rem - range * 0.15
    }
    return S(cons, fu.map { it.date to it.total / it.liters }, monthly, es.map { it.date to it.km.toDouble() },
        avg, total, if (span > 0) total / span else null, span / days, rem, refuel, span)
}
package de.cracky.carfoo

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

val CAL_FACTOR_RANGE = 0.4..2.0

fun sanitizeCalFactor(factor: Double): Double =
    factor.takeIf { it.isFinite() && it in CAL_FACTOR_RANGE } ?: 1.0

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
    var base: Int? = null
    var acc = 0.0
    for (e in fu) {
        if (base != null) acc += e.liters
        if (e.full) {
            if (base != null) {
                val d = e.km - base
                if (d > 0) out.add(Seg(e, acc, d))
            }
            base = e.km
            acc = 0.0
        }
    }
    return out
}

/** Verbrauch (L/100km) je Volltankung, die einen Abschnitt abschließt. */
fun consMap(es: List<Entry>): Map<String, Double> = segments(es).associate { it.e.id to it.liters / it.dist * 100 }

fun filterPriceChanges(pts: List<Pair<Long, Double>>, epsilon: Double = 0.0005): List<Pair<Long, Double>> {
    if (pts.isEmpty()) return emptyList()
    val sorted = pts.sortedBy { it.first }
    val out = ArrayList<Pair<Long, Double>>(sorted.size)
    for (p in sorted) {
        val last = out.lastOrNull()
        if (last == null || abs(p.second - last.second) >= epsilon) {
            out.add(p)
        }
    }
    return out
}

/** Ladezustandsbereich (Start- bis Ziel-Prozent) für EV-Ladevorgänge. */
data class SocRange(val start: Int, val end: Int, val estimated: Boolean)

/**
 * Ermittelt ungefähr den Ladebereich (Start % → Ziel %) für ein E-Auto anhand der geladenen kWh,
 * der Akkugröße und – bei Teilladungen – des vorherigen Ladestands und Durchschnittsverbrauchs.
 */
fun estimateSocRange(
    car: Car,
    allEntries: List<Entry>,
    entryKm: Int,
    chargedKwh: Double,
    full: Boolean,
    excludeEntryId: String? = null
): SocRange? {
    if (!isElectric(car) || car.tank <= 0.0) return null
    val deltaPct = if (chargedKwh > 0.0) (chargedKwh / car.tank * 100.0).coerceIn(0.0, 100.0) else 0.0
    if (full) {
        val start = (100.0 - deltaPct).roundToInt().coerceIn(0, 100)
        return SocRange(start, 100, estimated = true)
    }
    val es = chrono(allEntries.filter { it.carId == car.id && !it.del && it.id != excludeEntryId })
    val prevFuel = es.lastOrNull { it.type == "fuel" && it.liters > 0 && it.km <= entryKm }
    val avg = simpleAvgCons(segments(es))
    val prevEnd = prevFuel?.let { p ->
        p.socEnd?.takeIf { it in 0..100 } ?: if (p.full) 100 else null
    }
    if (prevFuel != null && prevEnd != null && avg != null && avg > 0.0) {
        val driven = maxOf(0, entryKm - prevFuel.km)
        val usedPct = (driven * avg / 100.0) / car.tank * 100.0
        val start = (prevEnd - usedPct).roundToInt().coerceIn(0, 100)
        val end = (start + deltaPct).roundToInt().coerceIn(start, 100)
        return SocRange(start, end, estimated = true)
    }
    val end = maxOf(80, deltaPct.roundToInt()).coerceIn(0, 100)
    val start = (end - deltaPct).roundToInt().coerceIn(0, end)
    return SocRange(start, end, estimated = true)
}

/** Liefert den gespeicherten SoC-Bereich oder – falls nicht angegeben – eine ungefähre Schätzung. */
fun resolveEntrySocRange(car: Car, entry: Entry, allEntries: List<Entry>): SocRange? {
    if (!isElectric(car) || entry.type != "fuel") return null
    val s = entry.socStart
    val e = entry.socEnd
    if (s != null && e != null && s in 0..100 && e in s..100) {
        return SocRange(s, e, estimated = false)
    }
    return estimateSocRange(car, allEntries, entry.km, entry.liters, entry.full, excludeEntryId = entry.id)
}

/** Gemeinsame Basis für Reichweiten- und Kalibrierungsberechnungen ab der letzten Volltankung (oder EV-Ladung mit bekanntem Ziel-%). */
data class FuelRangeMetrics(
    val baseFullRangeKm: Double,
    val calibratedFullRangeKm: Double,
    val drivenSinceFullKm: Int,
    val extraPartialKm: Double,
    val uncalibratedRemKm: Double,
    val calibratedRemKm: Double,
    val anchorSocFraction: Double = 1.0
)

fun computeRangeMetrics(
    car: Car,
    es: List<Entry>,
    fu: List<Entry>,
    avg: Double,
    calFactor: Double = 1.0
): FuelRangeMetrics? {
    val ev = isElectric(car)
    val li = fu.indexOfLast { e ->
        e.full || (ev && e.socEnd != null && e.socEnd in 1..100)
    }
    if (li < 0 || avg <= 0.0 || car.tank <= 0.0 || es.isEmpty()) return null
    val anchor = fu[li]
    val anchorFrac = if (ev && anchor.socEnd != null && anchor.socEnd in 1..100) {
        anchor.socEnd / 100.0
    } else 1.0
    val factor = sanitizeCalFactor(calFactor)
    val baseRange = car.tank / avg * 100.0
    val calRange = baseRange * factor
    val driven = maxOf(0, es.last().km - anchor.km)
    val extraKm = fu.drop(li + 1).sumOf { it.liters } / avg * 100.0
    val uncalRem = minOf(baseRange, (baseRange * anchorFrac - driven + extraKm).coerceAtLeast(0.0))
    val calRem = minOf(calRange, (calRange * anchorFrac - driven + extraKm).coerceAtLeast(0.0))
    return FuelRangeMetrics(baseRange, calRange, driven, extraKm, uncalRem, calRem, anchorFrac)
}

fun calc(
    car: Car,
    all: List<Entry>,
    dailyKmOverride: Double? = null,
    calFactor: Double = 1.0
): S {
    val es = chrono(all.filter { it.carId == car.id && !it.del })
    val fu = es.filter { it.type == "fuel" && it.liters > 0 }
    val sg = segments(es)
    val cons = sg.map { it.e.date to it.liters / it.dist * 100 }
    val avg = simpleAvgCons(sg)
    val ym = SimpleDateFormat("yyyyMM", Locale.US)
    val monthly = es.filter { it.total > 0 }
        .groupBy { ym.format(Date(it.date)) }
        .values
        .map { g -> g.minOf { it.date } to g.sumOf { it.total } }
        .sortedBy { it.first }
    val total = es.sumOf { it.total }
    val span = if (es.isEmpty()) 0 else es.maxOf { it.km } - es.minOf { it.km }
    val days = if (es.isEmpty()) 1.0 else maxOf(1.0, (es.maxOf { it.date } - es.minOf { it.date }) / MS_PER_DAY.toDouble())
    val autoPerDay = span / days
    val perDay = dailyKmOverride?.takeIf { it.isFinite() && it > 0.0 } ?: autoPerDay

    // Bezugspunkt für die Reichweite ist die letzte Volltankung; Teilbetankungen danach erhöhen die Reichweite
    val rangeMetrics = avg?.let { computeRangeMetrics(car, es, fu, it, calFactor) }
    val rem = rangeMetrics?.calibratedRemKm
    val refuel = rangeMetrics?.let { it.calibratedRemKm - it.calibratedFullRangeKm * 0.15 }

    return S(
        cons = cons,
        ppl = fu.map { it.date to it.total / it.liters },
        monthly = monthly,
        kms = es.map { it.date to it.km.toDouble() },
        avg = avg,
        total = total,
        perKm = if (span > 0) total / span else null,
        perDay = perDay,
        rem = rem,
        refuel = refuel,
        dist = span
    )
}

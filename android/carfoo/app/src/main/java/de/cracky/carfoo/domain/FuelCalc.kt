package de.cracky.carfoo

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

/** Gemeinsame Basis für Reichweiten- und Kalibrierungsberechnungen ab der letzten Volltankung. */
data class FuelRangeMetrics(
    val baseFullRangeKm: Double,
    val calibratedFullRangeKm: Double,
    val drivenSinceFullKm: Int,
    val extraPartialKm: Double,
    val uncalibratedRemKm: Double,
    val calibratedRemKm: Double
)

fun computeRangeMetrics(
    car: Car,
    es: List<Entry>,
    fu: List<Entry>,
    avg: Double,
    calFactor: Double = 1.0
): FuelRangeMetrics? {
    val li = fu.indexOfLast { it.full }
    if (li < 0 || avg <= 0.0 || car.tank <= 0.0 || es.isEmpty()) return null
    val factor = sanitizeCalFactor(calFactor)
    val baseRange = car.tank / avg * 100.0
    val calRange = baseRange * factor
    val driven = maxOf(0, es.last().km - fu[li].km)
    val extraKm = fu.drop(li + 1).sumOf { it.liters } / avg * 100.0
    val uncalRem = minOf(baseRange, (baseRange - driven + extraKm).coerceAtLeast(0.0))
    val calRem = minOf(calRange, (calRange - driven + extraKm).coerceAtLeast(0.0))
    return FuelRangeMetrics(baseRange, calRange, driven, extraKm, uncalRem, calRem)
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

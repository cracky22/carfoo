package de.cracky.carfoo

import kotlin.math.pow
import kotlin.math.sqrt

fun simpleAvgCons(sg: List<Seg>): Double? {
    val sd = sg.sumOf { it.dist }
    return if (sd > 0) sg.sumOf { it.liters } / sd * 100.0 else null
}

/** Zeitlich gewichteter Verbrauch (neuere Abschnitte zählen stärker, Faktor 0.72^k). */
fun weightedAvgCons(sg: List<Seg>, decay: Double = 0.72): Double? {
    if (sg.isEmpty()) return null
    val vals = sg.map { it.liters / it.dist * 100.0 }
    var num = 0.0
    var den = 0.0
    for (i in vals.indices) {
        val w = decay.pow(vals.lastIndex - i)
        num += w * vals[i]
        den += w
    }
    return if (den > 0.0) num / den else null
}

private fun weightedStdDevCons(sg: List<Seg>, mean: Double, decay: Double = 0.72): Double? {
    if (sg.size < 2) return null
    val vals = sg.map { it.liters / it.dist * 100.0 }
    var num = 0.0
    var den = 0.0
    for (i in vals.indices) {
        val w = decay.pow(vals.lastIndex - i)
        val diff = vals[i] - mean
        num += w * diff * diff
        den += w
    }
    return if (den > 0.0) sqrt(num / den) else null
}

private fun fuelConfidence(segmentCount: Int): String = when {
    segmentCount == 0 -> "Keine Verbrauchsdaten"
    segmentCount <= 2 -> "Niedrig ($segmentCount Abschnitte)"
    segmentCount <= 5 -> "Mittel ($segmentCount Abschnitte)"
    else -> "Hoch ($segmentCount Abschnitte)"
}

/** Aktuelle tägliche Fahrleistung aus den letzten 90 Tagen (oder letzten 6 Einträgen). */
private fun recentDailyKm(es: List<Entry>, now: Long): Double? {
    val recentCut = (es.lastOrNull()?.date ?: now) - 90L * MS_PER_DAY
    val pool = es.filter { it.date >= recentCut }.let { if (it.size >= 2) it else es.takeLast(minOf(6, es.size)) }
    if (pool.size < 2) return null
    val rSpan = pool.maxOf { it.km } - pool.minOf { it.km }
    val rDays = (pool.maxOf { it.date } - pool.minOf { it.date }) / MS_PER_DAY.toDouble()
    return if (rSpan > 0 && rDays >= 1.0) rSpan / rDays else null
}

/** Typische Tankmenge bei sauberen Volltankungen (ohne Teilbetankung direkt davor). */
private fun typicalCleanFillLiters(fu: List<Entry>): Double? =
    fu.indices
        .filter { i -> fu[i].full && (i == 0 || fu[i - 1].full) && fu[i].liters > 0 }
        .map { fu[it].liters }
        .takeLast(6)
        .takeIf { it.isNotEmpty() }
        ?.average()

/** Kleiner Reservepuffer: min. 8-10% des Tanks oder 5 L + Varianz-Zuschlag, gedeckelt bei 25%. */
private fun computeReserveLiters(
    tank: Double,
    activeAvg: Double,
    stdDev: Double?,
    typicalFillLiters: Double?,
    useSmartAvg: Boolean
): Double {
    if (!useSmartAvg) return tank * 0.15
    val minReserve = minOf(tank * 0.10, 5.0).coerceAtLeast(tank * 0.08)
    val maxReserve = tank * 0.25
    val varBuffer = if (stdDev != null && stdDev > 0.0) {
        minOf(tank * 0.05, (stdDev / activeAvg) * tank * 0.5)
    } else 0.0
    val habitLeft = typicalFillLiters?.let { (tank - it).coerceAtLeast(0.0) }
    val blended = if (habitLeft != null && habitLeft > minReserve) {
        (minReserve + varBuffer) * 0.6 + habitLeft * 0.4
    } else {
        minReserve + varBuffer
    }
    return blended.coerceIn(minReserve, maxReserve)
}

/** Ergebnis der erweiterten Verbrauchs-, Reichweiten- und Tankzeitpunkt-Analyse. */
data class SmartFuelAnalysis(
    val simpleAvg: Double?,
    val smartAvg: Double?,
    val consStdDev: Double?,
    val segmentCount: Int,
    val confidence: String,
    val overallPerDay: Double,
    val recentPerDay: Double?,
    val effectivePerDay: Double,
    val perDaySource: String,
    val typicalFillLiters: Double?,
    val reserveLiters: Double?,
    val reserveKm: Double?,
    val baseFullRangeKm: Double?,
    val calibratedFullRangeKm: Double?,
    val calFactor: Double,
    val uncalibratedRemAtLastEntryKm: Double?,
    val remAtLastEntryKm: Double?,
    val refuelAtLastEntryKm: Double?,
    val daysSinceLastEntry: Double,
    val estDrivenSinceLastKm: Double,
    val remNowKm: Double?,
    val refuelNowKm: Double?,
    val daysUntilRefuel: Double?,
    val daysUntilEmpty: Double?,
    val refuelDate: Long?,
    val emptyDate: Long?,
    val lastEntry: Entry?,
    val lastFuelEntry: Entry?,
    val canCalibrate: Boolean,
    val drivenSinceFullKm: Int,
    val extraPartialKm: Double
)

/** Berechnet den Kalibrierungsfaktor aus einer vom Nutzer abgelesenen Restreichweite direkt nach dem Tanken. */
fun computeCalibrationFactor(
    car: Car,
    all: List<Entry>,
    reportedRemainingKm: Double,
    useSmartAvg: Boolean = false
): Double? {
    if (!reportedRemainingKm.isFinite() || reportedRemainingKm <= 0.0 || car.tank <= 0.0) return null
    val es = chrono(all.filter { it.carId == car.id && !it.del })
    val fu = es.filter { it.type == "fuel" && it.liters > 0 }
    val sg = segments(es)
    val avg = if (useSmartAvg) weightedAvgCons(sg) else simpleAvgCons(sg)
    if (avg == null || avg <= 0.0) return null
    val metrics = computeRangeMetrics(car, es, fu, avg) ?: return null
    val impliedMaxRange = (reportedRemainingKm + metrics.drivenSinceFullKm - metrics.extraPartialKm) / metrics.anchorSocFraction
    if (impliedMaxRange <= 0.0) return null
    return (impliedMaxRange / metrics.baseFullRangeKm).coerceIn(CAL_FACTOR_RANGE)
}

/**
 * Analysiert Nutzerdaten (neuere Verbrauchsabschnitte höher gewichtet, Streuung,
 * aktuelle tägliche Fahrleistung, übliches Tankverhalten + kleiner Reservepuffer)
 * für genauere Tankzeitpunkt- und Restreichweiten-Prognosen.
 */
fun analyzeFuel(
    car: Car,
    all: List<Entry>,
    dailyKmOverride: Double? = null,
    calFactor: Double = 1.0,
    calibratedEntryId: String = "",
    useSmartAvg: Boolean = true,
    now: Long = System.currentTimeMillis()
): SmartFuelAnalysis {
    val es = chrono(all.filter { it.carId == car.id && !it.del })
    val fu = es.filter { it.type == "fuel" && it.liters > 0 }
    val sg = segments(es)
    val simpleAvg = simpleAvgCons(sg)
    val smartAvg = weightedAvgCons(sg)
    val activeAvg = if (useSmartAvg) smartAvg else simpleAvg
    val stdDev = smartAvg?.let { weightedStdDevCons(sg, it) }

    val span = if (es.isEmpty()) 0 else es.maxOf { it.km } - es.minOf { it.km }
    val totalDays = if (es.isEmpty()) 1.0 else maxOf(1.0, (es.maxOf { it.date } - es.minOf { it.date }) / MS_PER_DAY.toDouble())
    val overallPerDay = span / totalDays
    val recentPerDay = recentDailyKm(es, now)

    val manual = dailyKmOverride?.takeIf { it.isFinite() && it > 0.0 }
    val (effectivePerDay, perDaySource) = when {
        manual != null -> manual to "Manuell"
        useSmartAvg && recentPerDay != null && recentPerDay > 0.0 -> recentPerDay to "Letzte Einträge"
        else -> overallPerDay to "Gesamt-Ø"
    }

    val typicalFillLiters = typicalCleanFillLiters(fu)
    val factor = sanitizeCalFactor(calFactor)
    val lastEntry = es.lastOrNull()
    val lastFuelEntry = fu.lastOrNull()
    val canCalibrate = lastEntry != null && lastEntry.type == "fuel" && lastEntry.id != calibratedEntryId
    val daysSinceLast = lastEntry?.let { maxOf(0.0, (now - it.date) / MS_PER_DAY.toDouble()) } ?: 0.0
    val estDrivenSinceLast = if (effectivePerDay > 0.0) daysSinceLast * effectivePerDay else 0.0

    val hasValidRangeInputs = activeAvg != null && activeAvg > 0.0 && car.tank > 0.0
    val reserveLiters = if (hasValidRangeInputs) {
        computeReserveLiters(car.tank, activeAvg!!, stdDev, typicalFillLiters, useSmartAvg)
    } else null
    val reserveKm = if (reserveLiters != null && activeAvg != null) reserveLiters / activeAvg * 100.0 else null
    val metrics = if (hasValidRangeInputs) computeRangeMetrics(car, es, fu, activeAvg!!, factor) else null
    val remLast = metrics?.calibratedRemKm
    val refuelLast = if (remLast != null && reserveKm != null) remLast - reserveKm else null

    val remNow = remLast?.let { (it - estDrivenSinceLast).coerceAtLeast(0.0) }
    val refuelNow = refuelLast?.let { it - estDrivenSinceLast }
    val daysUntilRefuel = if (effectivePerDay > 0.0 && refuelNow != null) refuelNow / effectivePerDay else null
    val daysUntilEmpty = if (effectivePerDay > 0.0 && remNow != null) remNow / effectivePerDay else null
    val refuelDate = daysUntilRefuel?.let { now + (maxOf(0.0, it) * MS_PER_DAY).toLong() }
    val emptyDate = daysUntilEmpty?.let { now + (maxOf(0.0, it) * MS_PER_DAY).toLong() }

    return SmartFuelAnalysis(
        simpleAvg = simpleAvg,
        smartAvg = smartAvg,
        consStdDev = stdDev,
        segmentCount = sg.size,
        confidence = fuelConfidence(sg.size),
        overallPerDay = overallPerDay,
        recentPerDay = recentPerDay,
        effectivePerDay = effectivePerDay,
        perDaySource = perDaySource,
        typicalFillLiters = typicalFillLiters,
        reserveLiters = reserveLiters,
        reserveKm = reserveKm,
        baseFullRangeKm = metrics?.baseFullRangeKm ?: if (hasValidRangeInputs) car.tank / activeAvg!! * 100.0 else null,
        calibratedFullRangeKm = metrics?.calibratedFullRangeKm ?: if (hasValidRangeInputs) (car.tank / activeAvg!! * 100.0) * factor else null,
        calFactor = factor,
        uncalibratedRemAtLastEntryKm = metrics?.uncalibratedRemKm,
        remAtLastEntryKm = remLast,
        refuelAtLastEntryKm = refuelLast,
        daysSinceLastEntry = daysSinceLast,
        estDrivenSinceLastKm = estDrivenSinceLast,
        remNowKm = remNow,
        refuelNowKm = refuelNow,
        daysUntilRefuel = daysUntilRefuel,
        daysUntilEmpty = daysUntilEmpty,
        refuelDate = refuelDate,
        emptyDate = emptyDate,
        lastEntry = lastEntry,
        lastFuelEntry = lastFuelEntry,
        canCalibrate = canCalibrate,
        drivenSinceFullKm = metrics?.drivenSinceFullKm ?: 0,
        extraPartialKm = metrics?.extraPartialKm ?: 0.0
    )
}

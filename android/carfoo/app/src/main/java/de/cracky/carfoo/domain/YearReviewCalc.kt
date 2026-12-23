package de.cracky.carfoo

import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale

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
    val topMonth = topIdx?.let { "${DateFormatSymbols(Locale.GERMANY).months[it]} (${f(monthly[it])} €)" }

    val prevEntries = es.filter { entryYear(it.date) == year - 1 }
    val prevDist = yearDistance(es, year - 1)
    val prevCost = if (prevEntries.isEmpty()) null else prevEntries.sumOf { it.total }

    return YearReview(
        year, distKm, fu.size, liters, fuelCost, expenseCost, totalCost,
        avgCons, avgPpl, costPerKm, topMonth, yes.size,
        monthly.toList(), prevDist, prevCost
    )
}

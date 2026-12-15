package de.cracky.carfoo

import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class CarfooCalcTest {
    private fun ts(year: Int, month1Based: Int, day: Int, hour: Int = 12): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month1Based - 1, day, hour, 0, 0)
        }.timeInMillis

    @Test
    fun partialFuelingSumsLitersUntilNextFullFill() {
        val car = Car(id = "c1", name = "Test", fuel = "Super E5", tank = 50.0, km = 1000)
        val entries = listOf(
            Entry(id = "e1", carId = "c1", type = "fuel", date = ts(2026, 1, 1), km = 1000, liters = 40.0, total = 70.0, full = true),
            Entry(id = "e2", carId = "c1", type = "fuel", date = ts(2026, 1, 10), km = 1250, liters = 15.0, total = 26.25, full = false),
            Entry(id = "e3", carId = "c1", type = "fuel", date = ts(2026, 1, 20), km = 1600, liters = 21.0, total = 36.75, full = true)
        )
        val cm = consMap(entries)
        assertNull(cm["e1"])
        assertNull(cm["e2"])
        // (15 + 21) / (1600 - 1000) * 100 = 36 / 600 * 100 = 6.0 L/100km
        assertEquals(6.0, cm["e3"]!!, 0.001)

        val s = calc(car, entries)
        assertEquals(6.0, s.avg!!, 0.001)
    }

    @Test
    fun partialFuelingAfterLastFullIncreasesRemainingRange() {
        val car = Car(id = "c1", name = "Test", fuel = "Super E5", tank = 60.0, km = 2000)
        val entries = listOf(
            Entry(id = "e1", carId = "c1", type = "fuel", date = ts(2026, 1, 1), km = 1000, liters = 50.0, total = 85.0, full = true),
            Entry(id = "e2", carId = "c1", type = "fuel", date = ts(2026, 1, 15), km = 2000, liters = 60.0, total = 102.0, full = true),
            // avg = 6.0 L/100km => full range = 1000 km; drove 700 km + partial 18 L (= 300 km) => rem = 600 km
            Entry(id = "e3", carId = "c1", type = "fuel", date = ts(2026, 1, 25), km = 2700, liters = 18.0, total = 30.6, full = false)
        )
        val s = calc(car, entries)
        assertEquals(6.0, s.avg!!, 0.001)
        assertEquals(600.0, s.rem!!, 0.1)
    }

    @Test
    fun reminderEvaluatesTuvTwoYearsAndOilChangeKmAndDate() {
        val tuv = defaultTuvReminder(lastDate = ts(2024, 12, 20), lastKm = 50000)
        // On 2026-12-11 -> 9 days left until 2026-12-20 -> DUE_SOON
        val stSoon = evalReminder(tuv, 70000, ts(2026, 12, 11))
        assertEquals(Urgency.DUE_SOON, stSoon.urgency)
        assertEquals(9, stSoon.daysLeft)

        // On 2026-12-25 -> 5 days overdue
        val stOverdue = evalReminder(tuv, 70000, ts(2026, 12, 25))
        assertEquals(Urgency.OVERDUE, stOverdue.urgency)

        // Oil change: 12 months or 15000 km
        val oil = defaultOilReminder(lastDate = ts(2026, 6, 1), lastKm = 60000)
        assertEquals(Urgency.OK, evalReminder(oil, 65000, ts(2026, 9, 1)).urgency)
        assertEquals(Urgency.DUE_SOON, evalReminder(oil, 74200, ts(2026, 9, 1)).urgency)
        assertEquals(Urgency.OVERDUE, evalReminder(oil, 75000, ts(2026, 9, 1)).urgency)
    }

    @Test
    fun expenseEntryUpdatesMatchingReminder() {
        val car = Car(
            id = "c1", name = "Test", fuel = "Diesel", tank = 50.0, km = 80000,
            reminders = listOf(defaultTuvReminder(ts(2024, 1, 1), 40000), defaultOilReminder(ts(2025, 1, 1), 65000))
        )
        val e = Entry(carId = "c1", type = "expense", date = ts(2026, 12, 11), km = 81234, total = 145.0, cat = "TÜV")
        val updated = applyExpenseToReminders(car, e)
        assertNotNull(updated)
        val tuv = updated!!.reminders.first { it.kind == "tuv" }
        assertEquals(e.date, tuv.lastDate)
        assertEquals(81234, tuv.lastKm)
    }

    @Test
    fun yearReviewWindowMatchesDec20ToJan20Only() {
        assertNull(yearReviewTarget(ts(2026, 12, 28)))
        assertEquals(2026, yearReviewTarget(ts(2026, 12, 20)))
        assertEquals(2026, yearReviewTarget(ts(2026, 12, 21)))
        assertEquals(2026, yearReviewTarget(ts(2026, 12, 22)))
        assertEquals(2026, yearReviewTarget(ts(2026, 12, 23)))
        assertEquals(2026, yearReviewTarget(ts(2026, 12, 24)))
        assertEquals(2026, yearReviewTarget(ts(2026, 12, 25)))
        assertEquals(2026, yearReviewTarget(ts(2026, 12, 26)))
        assertEquals(2026, yearReviewTarget(ts(2026, 12, 27)))
        assertEquals(2026, yearReviewTarget(ts(2026, 12, 28)))
        assertEquals(2026, yearReviewTarget(ts(2026, 12, 29)))
        assertEquals(2026, yearReviewTarget(ts(2026, 12, 30)))
        assertEquals(2026, yearReviewTarget(ts(2026, 12, 31)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 1)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 2)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 3)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 4)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 5)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 6)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 7)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 8)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 9)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 10)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 11)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 12)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 13)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 14)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 15)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 16)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 17)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 18)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 19)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 20)))
        assertNull(yearReviewTarget(ts(2027, 1, 4)))
        assertNull(yearReviewTarget(ts(2026, 6, 15)))
    }

    @Test
    fun calcYearReviewAggregatesDistanceFuelAndExpenses() {
        val car = Car(id = "c1", name = "Test", fuel = "Super E5", tank = 50.0, km = 2000)
        val entries = listOf(
            Entry(id = "p0", carId = "c1", type = "reading", date = ts(2025, 12, 20), km = 10000),
            Entry(id = "f1", carId = "c1", type = "fuel", date = ts(2026, 2, 1), km = 10500, liters = 35.0, total = 60.0, full = true),
            Entry(id = "f2", carId = "c1", type = "fuel", date = ts(2026, 5, 1), km = 11500, liters = 60.0, total = 102.0, full = true),
            Entry(id = "x1", carId = "c1", type = "expense", date = ts(2026, 5, 10), km = 11600, total = 120.0, cat = "TÜV")
        )
        val rev = calcYearReview(car, entries, 2026)!!
        assertEquals(1600, rev.distKm)
        assertEquals(2, rev.refuels)
        assertEquals(95.0, rev.liters, 0.001)
        assertEquals(162.0, rev.fuelCost, 0.001)
        assertEquals(120.0, rev.expenseCost, 0.001)
        assertEquals(282.0, rev.totalCost, 0.001)
        assertEquals(6.0, rev.avgCons!!, 0.001)
    }
}

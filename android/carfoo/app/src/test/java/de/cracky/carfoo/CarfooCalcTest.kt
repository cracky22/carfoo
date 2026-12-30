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
        assertNull(yearReviewTarget(ts(2026, 12, 19)))
        assertEquals(2026, yearReviewTarget(ts(2026, 12, 20)))
        assertEquals(2026, yearReviewTarget(ts(2026, 12, 28)))
        assertEquals(2026, yearReviewTarget(ts(2026, 12, 31)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 1)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 4)))
        assertEquals(2026, yearReviewTarget(ts(2027, 1, 20)))
        assertNull(yearReviewTarget(ts(2027, 1, 21)))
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

    @Test
    fun smartFuelAnalysisWeightsRecentSegmentsAndAppliesReserveAndOverride() {
        val car = Car(id = "c1", name = "Test", fuel = "Super E5", tank = 50.0, km = 2500)
        val entries = listOf(
            // Start
            Entry(id = "f0", carId = "c1", type = "fuel", date = ts(2026, 1, 1), km = 1000, liters = 40.0, total = 70.0, full = true),
            // Old segment: 500 km, 45 L -> 9.0 L/100km
            Entry(id = "f1", carId = "c1", type = "fuel", date = ts(2026, 2, 1), km = 1500, liters = 45.0, total = 78.0, full = true),
            // Middle segment: 500 km, 35 L -> 7.0 L/100km
            Entry(id = "f2", carId = "c1", type = "fuel", date = ts(2026, 3, 1), km = 2000, liters = 35.0, total = 61.0, full = true),
            // Newest segment: 500 km, 30 L -> 6.0 L/100km
            Entry(id = "f3", carId = "c1", type = "fuel", date = ts(2026, 3, 11), km = 2500, liters = 30.0, total = 52.0, full = true)
        )
        val sAuto = calc(car, entries)
        val sOverride = calc(car, entries, dailyKmOverride = 80.0)
        assertEquals(80.0, sOverride.perDay, 0.001)
        assertTrue(sOverride.perDay > sAuto.perDay)

        val analysis = analyzeFuel(
            car = car,
            all = entries,
            dailyKmOverride = 50.0,
            calFactor = 1.0,
            calibratedEntryId = "",
            useSmartAvg = true,
            now = ts(2026, 3, 13) // 2 days after last fuel -> 100 km estimated driven
        )
        assertNotNull(analysis.simpleAvg)
        assertNotNull(analysis.smartAvg)
        // Recency-weighted average must be lower than simple average (7.33 vs ~6.95)
        assertTrue(analysis.smartAvg!! < analysis.simpleAvg!!)
        assertEquals(50.0, analysis.effectivePerDay, 0.001)
        assertEquals("Manuell", analysis.perDaySource)
        assertEquals(100.0, analysis.estDrivenSinceLastKm, 0.1)
        assertNotNull(analysis.reserveLiters)
        assertTrue(analysis.reserveLiters!! in 4.0..12.5)
        assertTrue(analysis.refuelAtLastEntryKm!! < analysis.remAtLastEntryKm!!)
        assertEquals(analysis.remAtLastEntryKm!! - 100.0, analysis.remNowKm!!, 0.1)
        assertTrue(analysis.canCalibrate)
    }

    @Test
    fun calibrationFactorMatchesReportedRangeAndDisablesAfterCalibrationOrReading() {
        val car = Car(id = "c1", name = "Test", fuel = "Super E5", tank = 50.0, km = 2000)
        val fuelEntries = listOf(
            Entry(id = "f0", carId = "c1", type = "fuel", date = ts(2026, 1, 1), km = 1000, liters = 40.0, total = 70.0, full = true),
            // avg = 5.0 L/100km => uncalibrated full range = 1000 km
            Entry(id = "f1", carId = "c1", type = "fuel", date = ts(2026, 1, 20), km = 2000, liters = 50.0, total = 85.0, full = true)
        )
        // Uncalibrated full range is 1000 km, car shows 850 km -> factor = 0.85
        val factor = computeCalibrationFactor(car, fuelEntries, reportedRemainingKm = 850.0, useSmartAvg = false)!!
        assertEquals(0.85, factor, 0.001)

        // Immediately after calibration: canCalibrate becomes false for f1
        val afterCal = analyzeFuel(car, fuelEntries, calFactor = factor, calibratedEntryId = "f1", useSmartAvg = false, now = ts(2026, 1, 20))
        assertFalse(afterCal.canCalibrate)
        assertEquals(850.0, afterCal.remAtLastEntryKm!!, 0.1)

        // After driving 200 km (reading entry): remaining range is 650 km (real 200 km subtracted), canCalibrate is false
        val withReading = fuelEntries + Entry(id = "r1", carId = "c1", type = "reading", date = ts(2026, 1, 25), km = 2200)
        val afterDrive = analyzeFuel(car, withReading, calFactor = factor, calibratedEntryId = "f1", useSmartAvg = false, now = ts(2026, 1, 25))
        assertFalse(afterDrive.canCalibrate)
        assertEquals(650.0, afterDrive.remAtLastEntryKm!!, 0.1)

        // After next refuel entry f2: canCalibrate is true again
        val withNextFuel = withReading + Entry(id = "f2", carId = "c1", type = "fuel", date = ts(2026, 2, 1), km = 2500, liters = 25.0, total = 42.5, full = true)
        val afterNextFuel = analyzeFuel(car, withNextFuel, calFactor = factor, calibratedEntryId = "f1", useSmartAvg = false, now = ts(2026, 2, 1))
        assertTrue(afterNextFuel.canCalibrate)
    }

    @Test
    fun fuelCompatibilityHandlesE5AndE10Rules() {
        val e5Only = Car(id = "c1", name = "E5", fuel = "Super E5", tank = 50.0, km = 1000)
        assertEquals(listOf("Super E5"), allowedFuelsForCar(e5Only))
        assertEquals("Super E5", carFuelSummary(e5Only))

        val e5WithE10 = e5Only.copy(canUseE10 = true)
        assertEquals(listOf("Super E5", "Super E10"), allowedFuelsForCar(e5WithE10))
        assertEquals("Super E5 / E10", carFuelSummary(e5WithE10))

        val e10 = Car(id = "c2", name = "E10", fuel = "Super E10", tank = 50.0, km = 1000)
        assertEquals(listOf("Super E10", "Super E5"), allowedFuelsForCar(e10))
        assertEquals("Super E10 / E5", carFuelSummary(e10))

        val diesel = Car(id = "c3", name = "Diesel", fuel = "Diesel", canUseE10 = true, tank = 50.0, km = 1000)
        assertEquals(listOf("Diesel"), allowedFuelsForCar(diesel))
        assertEquals("Diesel", carFuelSummary(diesel))

        val legacyEntry = Entry(id = "e1", carId = "c1", type = "fuel", km = 1000)
        val e10Entry = legacyEntry.copy(fuel = "Super E10")
        assertEquals("Super E5", fuelLabel(e5WithE10, legacyEntry))
        assertEquals("Super E10", fuelLabel(e5WithE10, e10Entry))
    }

    @Test
    fun electricCarUsesKwhUnitsAndCalculatesConsumptionAndRange() {
        val ev = Car(id = "ev1", name = "EV", fuel = ELECTRIC_FUEL, tank = 75.0, km = 1000)
        assertTrue(isElectric(ev))
        assertEquals("kWh", energyUnit(ev))
        assertEquals("kWh/100km", consUnit(ev))
        assertEquals("€/kWh", priceUnit(ev))
        assertEquals(listOf(ELECTRIC_FUEL), allowedFuelsForCar(ev))
        assertEquals(ELECTRIC_FUEL, carFuelSummary(ev))
        assertFalse(expenseCatsForCar(ev).contains("Ölwechsel"))

        val entries = listOf(
            Entry(id = "c1", carId = "ev1", type = "fuel", date = ts(2026, 1, 1), km = 1000, liters = 40.0, total = 16.0, full = true),
            Entry(id = "c2", carId = "ev1", type = "fuel", date = ts(2026, 1, 10), km = 1200, liters = 15.0, total = 6.0, full = false),
            Entry(id = "c3", carId = "ev1", type = "fuel", date = ts(2026, 1, 20), km = 1500, liters = 60.0, total = 24.0, full = true)
        )
        // (15 + 60) / (1500 - 1000) * 100 = 15.0 kWh/100km; full range = 75 / 15 * 100 = 500 km
        val s = calc(ev, entries)
        assertEquals(15.0, s.avg!!, 0.001)
        assertEquals(500.0, s.rem!!, 0.1)

        val rev = calcYearReview(ev, entries, 2026)!!
        assertEquals(115.0, rev.liters, 0.001)
        assertEquals(15.0, rev.avgCons!!, 0.001)
        assertEquals(0.4, rev.avgPpl!!, 0.001)
    }

    @Test
    fun evSocRangeEstimatesWhenUnsetAndDrivesRangeAndCalibration() {
        val ev = Car(id = "ev1", name = "EV", fuel = ELECTRIC_FUEL, tank = 80.0, km = 1500)
        val nonEv = Car(id = "c1", name = "Benziner", fuel = "Super E5", tank = 50.0, km = 1500)

        // Full charge of 60 kWh into 80 kWh battery -> 75% charged -> ~25% to 100%
        val estFull = estimateSocRange(ev, emptyList(), entryKm = 1000, chargedKwh = 60.0, full = true)!!
        assertTrue(estFull.estimated)
        assertEquals(25, estFull.start)
        assertEquals(100, estFull.end)

        // Non-EV returns null
        assertNull(resolveEntrySocRange(nonEv, Entry(id = "x", carId = "c1", type = "fuel", km = 1000, liters = 30.0), emptyList()))

        val entries = listOf(
            // 1000 -> 1500: 100 kWh / 500 km = 20 kWh/100km => full range = 400 km
            Entry(id = "f1", carId = "ev1", type = "fuel", date = ts(2026, 1, 1), km = 1000, liters = 60.0, total = 24.0, full = true),
            Entry(id = "f2", carId = "ev1", type = "fuel", date = ts(2026, 1, 10), km = 1500, liters = 100.0, total = 40.0, full = true),
            // Partial charge to explicit 80% after driving 200 km (50% used -> 50% -> 80% = 24 kWh)
            Entry(id = "f3", carId = "ev1", type = "fuel", date = ts(2026, 1, 15), km = 1700, liters = 24.0, total = 9.6, full = false, socStart = 50, socEnd = 80)
        )

        // Explicit SoC is preserved
        val explicit = resolveEntrySocRange(ev, entries[2], entries)!!
        assertFalse(explicit.estimated)
        assertEquals(50, explicit.start)
        assertEquals(80, explicit.end)

        // Remaining range anchored at 80% of 400 km = 320 km
        val s = calc(ev, entries)
        assertEquals(20.0, s.avg!!, 0.001)
        assertEquals(320.0, s.rem!!, 0.1)

        // Calibration factor at 80% SoC: car reports 256 km -> implied 100% range is 320 km -> factor 0.8
        val cal = computeCalibrationFactor(ev, entries, reportedRemainingKm = 256.0, useSmartAvg = false)!!
        assertEquals(0.8, cal, 0.001)

        // Partial estimate with history: drove 200 km after 80% charge at 20 kWh/100km -> used 40 kWh (50%) -> ~30% start + 30 kWh (37.5%) -> ~68%
        val estPartial = estimateSocRange(ev, entries, entryKm = 1900, chargedKwh = 30.0, full = false)!!
        assertTrue(estPartial.estimated)
        assertEquals(30, estPartial.start)
        assertEquals(68, estPartial.end)

        // Fallback partial estimate without history uses 80% target
        val estFallback = estimateSocRange(ev, emptyList(), entryKm = 1000, chargedKwh = 40.0, full = false)!!
        assertEquals(30, estFallback.start)
        assertEquals(80, estFallback.end)
    }

    @Test
    fun filterPriceChangesDropsUnchangedAndFormatsSameDayAsTime() {
        val raw = listOf(
            ts(2026, 12, 29, 10) to 1.759,
            ts(2026, 12, 29, 11) to 1.759,
            ts(2026, 12, 29, 12) to 1.789,
            ts(2026, 12, 30, 8) to 1.789,
            ts(2026, 12, 30, 9) to 1.769,
            ts(2026, 12, 30, 10) to 1.7694
        )
        val filtered = filterPriceChanges(raw)
        assertEquals(3, filtered.size)
        assertEquals(ts(2026, 12, 29, 10), filtered[0].first)
        assertEquals(1.759, filtered[0].second, 0.0001)
        assertEquals(ts(2026, 12, 29, 12), filtered[1].first)
        assertEquals(1.789, filtered[1].second, 0.0001)
        assertEquals(ts(2026, 12, 30, 9), filtered[2].first)
        assertEquals(1.769, filtered[2].second, 0.0001)

        val now = ts(2026, 12, 30, 13)
        assertEquals("09:00", formatTimeOrDate(ts(2026, 12, 30, 9), now))
        assertEquals("29.12.2026", formatTimeOrDate(ts(2026, 12, 29, 12), now))
    }
}

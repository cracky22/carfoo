import Foundation

func simpleAvgCons(_ sg: [Seg]) -> Double? {
    let sd = sg.reduce(0) { $0 + $1.dist }
    return sd > 0 ? sg.reduce(0.0) { $0 + $1.liters } / Double(sd) * 100.0 : nil
}

func weightedAvgCons(_ sg: [Seg], decay: Double = 0.72) -> Double? {
    guard !sg.isEmpty else { return nil }
    let vals = sg.map { $0.liters / Double($0.dist) * 100.0 }
    var num = 0.0
    var den = 0.0
    for i in vals.indices {
        let w = pow(decay, Double(vals.count - 1 - i))
        num += w * vals[i]
        den += w
    }
    return den > 0.0 ? num / den : nil
}

private func weightedStdDevCons(_ sg: [Seg], mean: Double, decay: Double = 0.72) -> Double? {
    guard sg.count >= 2 else { return nil }
    let vals = sg.map { $0.liters / Double($0.dist) * 100.0 }
    var num = 0.0
    var den = 0.0
    for i in vals.indices {
        let w = pow(decay, Double(vals.count - 1 - i))
        let diff = vals[i] - mean
        num += w * diff * diff
        den += w
    }
    return den > 0.0 ? sqrt(num / den) : nil
}

private func fuelConfidence(_ segmentCount: Int) -> String {
    if segmentCount == 0 { return "Keine Verbrauchsdaten" }
    if segmentCount <= 2 { return "Niedrig (\(segmentCount) Abschnitte)" }
    if segmentCount <= 5 { return "Mittel (\(segmentCount) Abschnitte)" }
    return "Hoch (\(segmentCount) Abschnitte)"
}

private func recentDailyKm(_ es: [Entry], now: Int64) -> Double? {
    let recentCut = (es.last?.date ?? now) - 90 * MS_PER_DAY
    let recent = es.filter { $0.date >= recentCut }
    let pool = recent.count >= 2 ? recent : Array(es.suffix(min(6, es.count)))
    guard pool.count >= 2,
          let minKm = pool.map(\.km).min(),
          let maxKm = pool.map(\.km).max(),
          let minDate = pool.map(\.date).min(),
          let maxDate = pool.map(\.date).max() else { return nil }
    let rSpan = maxKm - minKm
    let rDays = Double(maxDate - minDate) / Double(MS_PER_DAY)
    return (rSpan > 0 && rDays >= 1.0) ? Double(rSpan) / rDays : nil
}

private func typicalCleanFillLiters(_ fu: [Entry]) -> Double? {
    let clean = fu.indices
        .filter { i in fu[i].full && (i == 0 || fu[i - 1].full) && fu[i].liters > 0 }
        .map { fu[$0].liters }
        .suffix(6)
    guard !clean.isEmpty else { return nil }
    return clean.reduce(0.0, +) / Double(clean.count)
}

private func computeReserveLiters(
    tank: Double,
    activeAvg: Double,
    stdDev: Double?,
    typicalFillLiters: Double?,
    useSmartAvg: BooleanAlias
) -> Double {
    if !useSmartAvg { return tank * 0.15 }
    let minReserve = max(tank * 0.08, min(tank * 0.10, 5.0))
    let maxReserve = tank * 0.25
    let varBuffer: Double
    if let stdDev, stdDev > 0.0 {
        varBuffer = min(tank * 0.05, (stdDev / activeAvg) * tank * 0.5)
    } else {
        varBuffer = 0.0
    }
    let habitLeft = typicalFillLiters.map { max(0.0, tank - $0) }
    let blended: Double
    if let habitLeft, habitLeft > minReserve {
        blended = (minReserve + varBuffer) * 0.6 + habitLeft * 0.4
    } else {
        blended = minReserve + varBuffer
    }
    return min(max(blended, minReserve), maxReserve)
}

private typealias BooleanAlias = Bool

struct SmartFuelAnalysis {
    let simpleAvg: Double?
    let smartAvg: Double?
    let consStdDev: Double?
    let segmentCount: Int
    let confidence: String
    let overallPerDay: Double
    let recentPerDay: Double?
    let effectivePerDay: Double
    let perDaySource: String
    let typicalFillLiters: Double?
    let reserveLiters: Double?
    let reserveKm: Double?
    let baseFullRangeKm: Double?
    let calibratedFullRangeKm: Double?
    let calFactor: Double
    let uncalibratedRemAtLastEntryKm: Double?
    let remAtLastEntryKm: Double?
    let refuelAtLastEntryKm: Double?
    let daysSinceLastEntry: Double
    let estDrivenSinceLastKm: Double
    let remNowKm: Double?
    let refuelNowKm: Double?
    let daysUntilRefuel: Double?
    let daysUntilEmpty: Double?
    let refuelDate: Int64?
    let emptyDate: Int64?
    let lastEntry: Entry?
    let lastFuelEntry: Entry?
    let canCalibrate: Bool
    let drivenSinceFullKm: Int
    let extraPartialKm: Double
}

func computeCalibrationFactor(
    car: Car,
    all: [Entry],
    reportedRemainingKm: Double,
    useSmartAvg: Bool = false
) -> Double? {
    guard reportedRemainingKm.isFinite, reportedRemainingKm > 0.0, car.tank > 0.0 else { return nil }
    let es = chrono(all.filter { $0.carId == car.id && !$0.del })
    let fu = es.filter { $0.type == "fuel" && $0.liters > 0 }
    let sg = segments(es)
    let avg = useSmartAvg ? weightedAvgCons(sg) : simpleAvgCons(sg)
    guard let avg, avg > 0.0 else { return nil }
    guard let metrics = computeRangeMetrics(car: car, es: es, fu: fu, avg: avg) else { return nil }
    let impliedMaxRange = (reportedRemainingKm + Double(metrics.drivenSinceFullKm) - metrics.extraPartialKm) / metrics.anchorSocFraction
    guard impliedMaxRange > 0.0 else { return nil }
    let raw = impliedMaxRange / metrics.baseFullRangeKm
    return min(max(raw, CAL_FACTOR_RANGE.lowerBound), CAL_FACTOR_RANGE.upperBound)
}

func analyzeFuel(
    car: Car,
    all: [Entry],
    dailyKmOverride: Double? = nil,
    calFactor: Double = 1.0,
    calibratedEntryId: String = "",
    useSmartAvg: Bool = true,
    now: Int64 = nowMillis()
) -> SmartFuelAnalysis {
    let es = chrono(all.filter { $0.carId == car.id && !$0.del })
    let fu = es.filter { $0.type == "fuel" && $0.liters > 0 }
    let sg = segments(es)
    let simpleAvg = simpleAvgCons(sg)
    let smartAvg = weightedAvgCons(sg)
    let activeAvg = useSmartAvg ? smartAvg : simpleAvg
    let stdDev = smartAvg.flatMap { weightedStdDevCons(sg, mean: $0) }

    let span: Int
    if let minKm = es.map(\.km).min(), let maxKm = es.map(\.km).max() {
        span = maxKm - minKm
    } else {
        span = 0
    }
    let totalDays: Double
    if let minDate = es.map(\.date).min(), let maxDate = es.map(\.date).max() {
        totalDays = max(1.0, Double(maxDate - minDate) / Double(MS_PER_DAY))
    } else {
        totalDays = 1.0
    }
    let overallPerDay = Double(span) / totalDays
    let recentPerDay = recentDailyKm(es, now: now)

    let effectivePerDay: Double
    let perDaySource: String
    if let manual = dailyKmOverride, manual.isFinite, manual > 0.0 {
        effectivePerDay = manual
        perDaySource = "Manuell"
    } else if useSmartAvg, let recentPerDay, recentPerDay > 0.0 {
        effectivePerDay = recentPerDay
        perDaySource = "Letzte Einträge"
    } else {
        effectivePerDay = overallPerDay
        perDaySource = "Gesamt-Ø"
    }

    let typicalFillLiters = typicalCleanFillLiters(fu)
    let factor = sanitizeCalFactor(calFactor)
    let lastEntry = es.last
    let lastFuelEntry = fu.last
    let canCalibrate = lastEntry != nil && lastEntry?.type == "fuel" && lastEntry?.id != calibratedEntryId
    let daysSinceLast = lastEntry.map { max(0.0, Double(now - $0.date) / Double(MS_PER_DAY)) } ?? 0.0
    let estDrivenSinceLast = effectivePerDay > 0.0 ? daysSinceLast * effectivePerDay : 0.0

    let hasValidRangeInputs = (activeAvg ?? 0.0) > 0.0 && car.tank > 0.0
    let reserveLiters: Double? = hasValidRangeInputs ? computeReserveLiters(
        tank: car.tank,
        activeAvg: activeAvg!,
        stdDev: stdDev,
        typicalFillLiters: typicalFillLiters,
        useSmartAvg: useSmartAvg
    ) : nil
    let reserveKm: Double? = (reserveLiters != nil && activeAvg != nil) ? reserveLiters! / activeAvg! * 100.0 : nil
    let metrics: FuelRangeMetrics? = hasValidRangeInputs ? computeRangeMetrics(car: car, es: es, fu: fu, avg: activeAvg!, calFactor: factor) : nil
    let remLast = metrics?.calibratedRemKm
    let refuelLast: Double? = (remLast != nil && reserveKm != nil) ? remLast! - reserveKm! : nil

    let remNow = remLast.map { max(0.0, $0 - estDrivenSinceLast) }
    let refuelNow = refuelLast.map { $0 - estDrivenSinceLast }
    let daysUntilRefuel = (effectivePerDay > 0.0 && refuelNow != nil) ? refuelNow! / effectivePerDay : nil
    let daysUntilEmpty = (effectivePerDay > 0.0 && remNow != nil) ? remNow! / effectivePerDay : nil
    let refuelDate = daysUntilRefuel.map { now + Int64(max(0.0, $0) * Double(MS_PER_DAY)) }
    let emptyDate = daysUntilEmpty.map { now + Int64(max(0.0, $0) * Double(MS_PER_DAY)) }

    return SmartFuelAnalysis(
        simpleAvg: simpleAvg,
        smartAvg: smartAvg,
        consStdDev: stdDev,
        segmentCount: sg.count,
        confidence: fuelConfidence(sg.count),
        overallPerDay: overallPerDay,
        recentPerDay: recentPerDay,
        effectivePerDay: effectivePerDay,
        perDaySource: perDaySource,
        typicalFillLiters: typicalFillLiters,
        reserveLiters: reserveLiters,
        reserveKm: reserveKm,
        baseFullRangeKm: metrics?.baseFullRangeKm ?? (hasValidRangeInputs ? car.tank / activeAvg! * 100.0 : nil),
        calibratedFullRangeKm: metrics?.calibratedFullRangeKm ?? (hasValidRangeInputs ? (car.tank / activeAvg! * 100.0) * factor : nil),
        calFactor: factor,
        uncalibratedRemAtLastEntryKm: metrics?.uncalibratedRemKm,
        remAtLastEntryKm: remLast,
        refuelAtLastEntryKm: refuelLast,
        daysSinceLastEntry: daysSinceLast,
        estDrivenSinceLastKm: estDrivenSinceLast,
        remNowKm: remNow,
        refuelNowKm: refuelNow,
        daysUntilRefuel: daysUntilRefuel,
        daysUntilEmpty: daysUntilEmpty,
        refuelDate: refuelDate,
        emptyDate: emptyDate,
        lastEntry: lastEntry,
        lastFuelEntry: lastFuelEntry,
        canCalibrate: canCalibrate,
        drivenSinceFullKm: metrics?.drivenSinceFullKm ?? 0,
        extraPartialKm: metrics?.extraPartialKm ?? 0.0
    )
}

import Foundation

let CAL_FACTOR_RANGE: ClosedRange<Double> = 0.4...2.0

func sanitizeCalFactor(_ factor: Double) -> Double {
    (factor.isFinite && CAL_FACTOR_RANGE.contains(factor)) ? factor : 1.0
}

struct CalcSummary {
    let cons: [(Int64, Double)]
    let ppl: [(Int64, Double)]
    let monthly: [(Int64, Double)]
    let kms: [(Int64, Double)]
    let avg: Double?
    let total: Double
    let perKm: Double?
    let perDay: Double
    let rem: Double?
    let refuel: Double?
    let dist: Int
}

/// Chronologisch: zuerst nach Datum (Tag), am selben Tag nach Kilometerstand.
func chrono(_ es: [Entry]) -> [Entry] {
    es.sorted { a, b in
        let da = dayStart(a.date)
        let db = dayStart(b.date)
        if da != db { return da < db }
        return a.km < b.km
    }
}

/// Aktueller Kilometerstand = letzter Eintrag nach angegebenem Datum.
func curKm(_ car: Car, _ all: [Entry]) -> Int {
    chrono(all.filter { $0.carId == car.id && !$0.del }).last?.km ?? car.km
}

struct Seg {
    let e: Entry
    let liters: Double
    let dist: Int
}

/// Verbrauch nur zwischen zwei Volltankungen: Teilbetankungen dazwischen werden aufsummiert.
func segments(_ es: [Entry]) -> [Seg] {
    let fu = chrono(es.filter { $0.type == "fuel" && $0.liters > 0 })
    var out: [Seg] = []
    var base: Int? = nil
    var acc = 0.0
    for e in fu {
        if base != nil { acc += e.liters }
        if e.full {
            if let b = base {
                let d = e.km - b
                if d > 0 { out.append(Seg(e: e, liters: acc, dist: d)) }
            }
            base = e.km
            acc = 0.0
        }
    }
    return out
}

func consMap(_ es: [Entry]) -> [String: Double] {
    var map: [String: Double] = [:]
    for s in segments(es) {
        map[s.e.id] = s.liters / Double(s.dist) * 100.0
    }
    return map
}

func filterPriceChanges(_ pts: [(Int64, Double)], epsilon: Double = 0.0005) -> [(Int64, Double)] {
    guard !pts.isEmpty else { return [] }
    let sorted = pts.sorted { $0.0 < $1.0 }
    var out: [(Int64, Double)] = []
    for p in sorted {
        if let last = out.last {
            if abs(p.1 - last.1) >= epsilon {
                out.append(p)
            }
        } else {
            out.append(p)
        }
    }
    return out
}

struct SocRange: Equatable {
    let start: Int
    let end: Int
    let estimated: Bool
}

func estimateSocRange(
    car: Car,
    allEntries: [Entry],
    entryKm: Int,
    chargedKwh: Double,
    full: Bool,
    excludeEntryId: String? = nil
) -> SocRange? {
    guard isElectric(car), car.tank > 0.0 else { return nil }
    let deltaPct = chargedKwh > 0.0 ? min(max(chargedKwh / car.tank * 100.0, 0.0), 100.0) : 0.0
    if full {
        let start = min(max(Int((100.0 - deltaPct).rounded()), 0), 100)
        return SocRange(start: start, end: 100, estimated: true)
    }
    let es = chrono(allEntries.filter { $0.carId == car.id && !$0.del && $0.id != excludeEntryId })
    let prevFuel = es.last { $0.type == "fuel" && $0.liters > 0 && $0.km <= entryKm }
    let avg = simpleAvgCons(segments(es))
    let prevEnd: Int? = prevFuel.flatMap { p in
        if let se = p.socEnd, (0...100).contains(se) { return se }
        return p.full ? 100 : nil
    }
    if let prevFuel, let prevEnd, let avg, avg > 0.0 {
        let driven = Double(max(0, entryKm - prevFuel.km))
        let usedPct = (driven * avg / 100.0) / car.tank * 100.0
        let start = min(max(Int((Double(prevEnd) - usedPct).rounded()), 0), 100)
        let end = min(max(Int((Double(start) + deltaPct).rounded()), start), 100)
        return SocRange(start: start, end: end, estimated: true)
    }
    let end = min(max(max(80, Int(deltaPct.rounded())), 0), 100)
    let start = min(max(Int((Double(end) - deltaPct).rounded()), 0), end)
    return SocRange(start: start, end: end, estimated: true)
}

func resolveEntrySocRange(car: Car, entry: Entry, allEntries: [Entry]) -> SocRange? {
    guard isElectric(car), entry.type == "fuel" else { return nil }
    if let s = entry.socStart, let e = entry.socEnd, (0...100).contains(s), (s...100).contains(e) {
        return SocRange(start: s, end: e, estimated: false)
    }
    return estimateSocRange(car: car, allEntries: allEntries, entryKm: entry.km, chargedKwh: entry.liters, full: entry.full, excludeEntryId: entry.id)
}

struct FuelRangeMetrics {
    let baseFullRangeKm: Double
    let calibratedFullRangeKm: Double
    let drivenSinceFullKm: Int
    let extraPartialKm: Double
    let uncalibratedRemKm: Double
    let calibratedRemKm: Double
    let anchorSocFraction: Double
}

func computeRangeMetrics(
    car: Car,
    es: [Entry],
    fu: [Entry],
    avg: Double,
    calFactor: Double = 1.0
) -> FuelRangeMetrics? {
    let ev = isElectric(car)
    guard let li = fu.lastIndex(where: { e in
        e.full || (ev && (e.socEnd.map { (1...100).contains($0) } ?? false))
    }) else { return nil }
    guard avg > 0.0, car.tank > 0.0, let lastEntry = es.last else { return nil }

    let anchor = fu[li]
    let anchorFrac: Double
    if ev, let se = anchor.socEnd, (1...100).contains(se) {
        anchorFrac = Double(se) / 100.0
    } else {
        anchorFrac = 1.0
    }
    let factor = sanitizeCalFactor(calFactor)
    let baseRange = car.tank / avg * 100.0
    let calRange = baseRange * factor
    let driven = max(0, lastEntry.km - anchor.km)
    let extraKm = fu.dropFirst(li + 1).reduce(0.0) { $0 + $1.liters } / avg * 100.0
    let uncalRem = min(baseRange, max(0.0, baseRange * anchorFrac - Double(driven) + extraKm))
    let calRem = min(calRange, max(0.0, calRange * anchorFrac - Double(driven) + extraKm))
    return FuelRangeMetrics(
        baseFullRangeKm: baseRange,
        calibratedFullRangeKm: calRange,
        drivenSinceFullKm: driven,
        extraPartialKm: extraKm,
        uncalibratedRemKm: uncalRem,
        calibratedRemKm: calRem,
        anchorSocFraction: anchorFrac
    )
}

func calc(
    car: Car,
    all: [Entry],
    dailyKmOverride: Double? = nil,
    calFactor: Double = 1.0
) -> CalcSummary {
    let es = chrono(all.filter { $0.carId == car.id && !$0.del })
    let fu = es.filter { $0.type == "fuel" && $0.liters > 0 }
    let sg = segments(es)
    let cons = sg.map { ($0.e.date, $0.liters / Double($0.dist) * 100.0) }
    let avg = simpleAvgCons(sg)

    let ym = DateFormatter()
    ym.locale = Locale(identifier: "en_US_POSIX")
    ym.dateFormat = "yyyyMM"
    var grouped: [String: [Entry]] = [:]
    for e in es where e.total > 0 {
        let key = ym.string(from: dateFromMillis(e.date))
        grouped[key, default: []].append(e)
    }
    let monthly = grouped.values.compactMap { g -> (Int64, Double)? in
        guard let minDate = g.map(\.date).min() else { return nil }
        return (minDate, g.reduce(0.0) { $0 + $1.total })
    }.sorted { $0.0 < $1.0 }

    let total = es.reduce(0.0) { $0 + $1.total }
    let span: Int
    if let minKm = es.map(\.km).min(), let maxKm = es.map(\.km).max() {
        span = maxKm - minKm
    } else {
        span = 0
    }
    let days: Double
    if let minDate = es.map(\.date).min(), let maxDate = es.map(\.date).max() {
        days = max(1.0, Double(maxDate - minDate) / Double(MS_PER_DAY))
    } else {
        days = 1.0
    }
    let autoPerDay = Double(span) / days
    let perDay: Double
    if let ov = dailyKmOverride, ov.isFinite, ov > 0.0 {
        perDay = ov
    } else {
        perDay = autoPerDay
    }

    let rangeMetrics = avg.flatMap { computeRangeMetrics(car: car, es: es, fu: fu, avg: $0, calFactor: calFactor) }
    let rem = rangeMetrics?.calibratedRemKm
    let refuel = rangeMetrics.map { $0.calibratedRemKm - $0.calibratedFullRangeKm * 0.15 }

    return CalcSummary(
        cons: cons,
        ppl: fu.map { ($0.date, $0.total / $0.liters) },
        monthly: monthly,
        kms: es.map { ($0.date, Double($0.km)) },
        avg: avg,
        total: total,
        perKm: span > 0 ? total / Double(span) : nil,
        perDay: perDay,
        rem: rem,
        refuel: refuel,
        dist: span
    )
}

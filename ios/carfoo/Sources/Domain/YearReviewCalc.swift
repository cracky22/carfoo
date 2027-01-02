import Foundation

// Läuft über den Jahreswechsel: 20.12. bis 20.01.
private let REVIEW_START_MONTH = 12
private let REVIEW_START_DAY = 20
private let REVIEW_END_MONTH = 1
private let REVIEW_END_DAY = 20

func yearReviewWindowLabel() -> String {
    String(format: "%02d.%02d. bis %02d.%02d.", REVIEW_START_DAY, REVIEW_START_MONTH, REVIEW_END_DAY, REVIEW_END_MONTH)
}

func yearReviewTarget(now: Int64 = nowMillis()) -> Int? {
    let cal = Calendar.current
    let date = dateFromMillis(now)
    let year = cal.component(.year, from: date)
    let month = cal.component(.month, from: date)
    let day = cal.component(.day, from: date)
    let afterStart = month > REVIEW_START_MONTH || (month == REVIEW_START_MONTH && day >= REVIEW_START_DAY)
    let beforeEnd = month < REVIEW_END_MONTH || (month == REVIEW_END_MONTH && day <= REVIEW_END_DAY)
    if afterStart { return year }
    if beforeEnd { return year - 1 }
    return nil
}

struct YearReview: Identifiable {
    var id: Int { year }
    let year: Int
    let distKm: Int
    let refuels: Int
    let liters: Double
    let fuelCost: Double
    let expenseCost: Double
    let totalCost: Double
    let avgCons: Double?
    let avgPpl: Double?
    let costPerKm: Double?
    let topMonth: String?
    let entryCount: Int
    let monthlyCosts: [Double]
    let prevDistKm: Int?
    let prevTotalCost: Double?
}

func availableReviewYears(_ car: Car, _ all: [Entry]) -> [Int] {
    let years = Set(all.filter { $0.carId == car.id && !$0.del }.map { entryYear($0.date) })
    return years.sorted(by: >)
}

private func yearDistance(_ es: [Entry], year: Int) -> Int? {
    let ye = es.filter { entryYear($0.date) == year }
    guard let first = ye.first, let maxKm = ye.map(\.km).max() else { return nil }
    let baseKm = es.last { entryYear($0.date) < year }?.km ?? first.km
    return max(0, maxKm - baseKm)
}

func calcYearReview(_ car: Car, _ all: [Entry], year: Int) -> YearReview? {
    let es = chrono(all.filter { $0.carId == car.id && !$0.del })
    let yes = es.filter { entryYear($0.date) == year }
    guard !yes.isEmpty else { return nil }

    let distKm = yearDistance(es, year: year) ?? 0
    let fu = yes.filter { $0.type == "fuel" && $0.liters > 0 }
    let liters = fu.reduce(0.0) { $0 + $1.liters }
    let fuelCost = fu.reduce(0.0) { $0 + $1.total }
    let expenseCost = yes.filter { $0.type == "expense" }.reduce(0.0) { $0 + $1.total }
    let totalCost = yes.reduce(0.0) { $0 + $1.total }

    let yearSegs = segments(es).filter { entryYear($0.e.date) == year }
    let segL = yearSegs.reduce(0.0) { $0 + $1.liters }
    let segD = yearSegs.reduce(0) { $0 + $1.dist }
    let avgCons: Double? = segD > 0 ? segL / Double(segD) * 100.0 : nil
    let avgPpl: Double? = liters > 0 ? fuelCost / liters : nil
    let costPerKm: Double? = distKm > 0 ? totalCost / Double(distKm) : nil

    var monthly = Array(repeating: 0.0, count: 12)
    for e in yes where e.total > 0 {
        let m = entryMonth(e.date)
        if (0..<12).contains(m) {
            monthly[m] += e.total
        }
    }
    let df = DateFormatter()
    df.locale = Locale(identifier: "de_DE")
    let months = df.monthSymbols ?? ["Jan", "Feb", "Mär", "Apr", "Mai", "Jun", "Jul", "Aug", "Sep", "Okt", "Nov", "Dez"]
    var topIdx: Int? = nil
    var topVal = 0.0
    for i in 0..<12 {
        if monthly[i] > topVal {
            topVal = monthly[i]
            topIdx = i
        }
    }
    let topMonth = topIdx.map { "\(months[$0]) (\(f(monthly[$0])) €)" }

    let prevEntries = es.filter { entryYear($0.date) == year - 1 }
    let prevDist = yearDistance(es, year: year - 1)
    let prevCost: Double? = prevEntries.isEmpty ? nil : prevEntries.reduce(0.0) { $0 + $1.total }

    return YearReview(
        year: year,
        distKm: distKm,
        refuels: fu.count,
        liters: liters,
        fuelCost: fuelCost,
        expenseCost: expenseCost,
        totalCost: totalCost,
        avgCons: avgCons,
        avgPpl: avgPpl,
        costPerKm: costPerKm,
        topMonth: topMonth,
        entryCount: yes.count,
        monthlyCosts: monthly,
        prevDistKm: prevDist,
        prevTotalCost: prevCost
    )
}

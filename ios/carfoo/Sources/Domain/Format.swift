import Foundation

let MS_PER_DAY: Int64 = 86_400_000

private let germanLocale = Locale(identifier: "de_DE")

func f(_ d: Double, _ n: Int = 2) -> String {
    let fmt = NumberFormatter()
    fmt.locale = germanLocale
    fmt.numberStyle = .decimal
    fmt.usesGroupingSeparator = false
    fmt.minimumFractionDigits = n
    fmt.maximumFractionDigits = n
    return fmt.string(from: NSNumber(value: d)) ?? String(format: "%.\(n)f", d)
}

func dateFromMillis(_ ms: Int64) -> Date {
    Date(timeIntervalSince1970: TimeInterval(ms) / 1000.0)
}

func millisFromDate(_ date: Date) -> Int64 {
    Int64(date.timeIntervalSince1970 * 1000.0)
}

func dt(_ l: Int64) -> String {
    let df = DateFormatter()
    df.locale = germanLocale
    df.dateFormat = "dd.MM.yyyy"
    return df.string(from: dateFromMillis(l))
}

func formatTimeOrDate(_ t: Int64, now: Int64 = nowMillis()) -> String {
    if dayStart(t) == dayStart(now) {
        let df = DateFormatter()
        df.locale = germanLocale
        df.dateFormat = "HH:mm"
        return df.string(from: dateFromMillis(t))
    }
    return dt(t)
}

func formatDateTimeShort(_ ts: Int64) -> String {
    let df = DateFormatter()
    df.locale = germanLocale
    df.dateFormat = "dd.MM. HH:mm"
    return df.string(from: dateFromMillis(ts))
}

func formatMonthYear(_ ts: Int64) -> String {
    let df = DateFormatter()
    df.locale = germanLocale
    df.dateFormat = "MMMM yyyy"
    return df.string(from: dateFromMillis(ts))
}

func dayStart(_ t: Int64) -> Int64 {
    let cal = Calendar.current
    let start = cal.startOfDay(for: dateFromMillis(t))
    return millisFromDate(start)
}

func addMonths(_ t: Int64, _ months: Int) -> Int64 {
    let cal = Calendar.current
    let start = dateFromMillis(dayStart(t))
    let next = cal.date(byAdding: .month, value: months, to: start) ?? start
    return millisFromDate(next)
}

func entryYear(_ t: Int64) -> Int {
    Calendar.current.component(.year, from: dateFromMillis(t))
}

/// 0-based month index (0 = January ... 11 = December) to match Android Calendar.MONTH
func entryMonth(_ t: Int64) -> Int {
    Calendar.current.component(.month, from: dateFromMillis(t)) - 1
}

func parseDoubleInput(_ raw: String) -> Double? {
    let cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: ",", with: ".")
    return Double(cleaned)
}

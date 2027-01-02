import Foundation

enum Urgency: String {
    case overdue = "OVERDUE"
    case dueSoon = "DUE_SOON"
    case ok = "OK"
    case unset = "UNSET"
}

struct ReminderStatus: Identifiable {
    var id: String { reminder.id }
    let reminder: Reminder
    let dueDate: Int64?
    let daysLeft: Int?
    let dueKm: Int?
    let kmLeft: Int?
    let urgency: Urgency
}

func evalReminder(_ r: Reminder, currentKm: Int, now: Int64 = nowMillis()) -> ReminderStatus {
    let dueDate: Int64? = (r.months > 0 && r.lastDate > 0) ? addMonths(r.lastDate, r.months) : nil
    let daysLeft: Int? = dueDate.map { Int((Double(dayStart($0) - dayStart(now)) / Double(MS_PER_DAY)).rounded()) }
    let dueKm: Int? = (r.kmInterval > 0 && (r.lastKm > 0 || r.lastDate > 0)) ? r.lastKm + r.kmInterval : nil
    let kmLeft: Int? = dueKm.map { $0 - currentKm }
    let urgency: Urgency
    if dueDate == nil && dueKm == nil {
        urgency = .unset
    } else if (daysLeft != nil && daysLeft! < 0) || (kmLeft != nil && kmLeft! <= 0) {
        urgency = .overdue
    } else if (daysLeft != nil && daysLeft! <= 30) || (kmLeft != nil && kmLeft! <= 1000) {
        urgency = .dueSoon
    } else {
        urgency = .ok
    }
    return ReminderStatus(reminder: r, dueDate: dueDate, daysLeft: daysLeft, dueKm: dueKm, kmLeft: kmLeft, urgency: urgency)
}

func reminderSummary(_ st: ReminderStatus) -> String {
    var parts: [String] = []
    if let d = st.daysLeft, let dd = st.dueDate {
        if d < 0 {
            parts.append("seit \(-d) \(d == -1 ? "Tag" : "Tagen") überfällig (\(dt(dd)))")
        } else if d == 0 {
            parts.append("heute fällig (\(dt(dd)))")
        } else {
            parts.append("in \(d) \(d == 1 ? "Tag" : "Tagen") (\(dt(dd)))")
        }
    }
    if let k = st.kmLeft, let dk = st.dueKm {
        if k <= 0 {
            parts.append("\(f(Double(-k), 0)) km drüber (bei \(f(Double(dk), 0)) km)")
        } else {
            parts.append("in \(f(Double(k), 0)) km (bei \(f(Double(dk), 0)) km)")
        }
    }
    return parts.isEmpty ? "Letzter Termin nicht gesetzt" : parts.joined(separator: " · ")
}

func applyExpenseToReminders(_ car: Car, _ entry: Entry) -> Car? {
    guard entry.type == "expense", !car.reminders.isEmpty else { return nil }
    let cLow = entry.cat.lowercased()
    var changed = false
    let updated = car.reminders.map { r -> Reminder in
        let tLow = r.title.lowercased()
        let matches = r.enabled && (
            (cLow == "tüv" && (r.kind == "tuv" || tLow.contains("tüv"))) ||
            (cLow == "ölwechsel" && (r.kind == "oil" || tLow.contains("öl")))
        )
        if matches && (entry.date >= r.lastDate || entry.km >= r.lastKm) {
            changed = true
            var copy = r
            copy.lastDate = max(r.lastDate, entry.date)
            copy.lastKm = max(r.lastKm, entry.km)
            return copy
        }
        return r
    }
    if changed {
        var nextCar = car
        nextCar.reminders = updated
        return nextCar
    }
    return nil
}

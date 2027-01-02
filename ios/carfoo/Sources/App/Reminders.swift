import Foundation
import UserNotifications

enum ReminderNotifier {
    private static let dedupDefaults = UserDefaults.standard
    private static let dedupPrefix = "carfoo_notif_"

    static func requestPermission() async -> Bool {
        do {
            return try await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])
        } catch {
            return false
        }
    }

    static func clearDedup() {
        for key in dedupDefaults.dictionaryRepresentation().keys where key.hasPrefix(dedupPrefix) {
            dedupDefaults.removeObject(forKey: key)
        }
    }

    static func sendTestNotification(car: Car?, entries: [Entry]) {
        let center = UNUserNotificationCenter.current()
        let content = UNMutableNotificationContent()
        if let car, let rem = car.reminders.first(where: \.enabled) {
            let status = evalReminder(rem, currentKm: curKm(car, entries))
            content.title = "Test: \(car.name) · \(rem.title)"
            content.body = reminderSummary(status)
        } else {
            content.title = "carfoo Test-Benachrichtigung"
            content.body = "Live-Test aus dem Debug-Menü"
        }
        content.sound = .default
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: 1, repeats: false)
        let req = UNNotificationRequest(identifier: "carfoo_test_\(UUID().uuidString)", content: content, trigger: trigger)
        center.add(req)
    }

    static func checkAndNotify(cars: [Car], entries: [Entry], now: Int64 = nowMillis()) {
        let center = UNUserNotificationCenter.current()
        center.getNotificationSettings { settings in
            guard settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional else { return }
            let today = dayStart(now)
            for car in cars where !car.del {
                let km = curKm(car, entries)
                for reminder in car.reminders where reminder.enabled {
                    let status = evalReminder(reminder, currentKm: km, now: now)
                    guard status.urgency == .overdue || status.urgency == .dueSoon else { continue }
                    let key = "\(dedupPrefix)\(reminder.id)_\(status.urgency.rawValue)"
                    if Int64(dedupDefaults.double(forKey: key)) == today { continue }

                    let content = UNMutableNotificationContent()
                    let label = status.urgency == .overdue ? "Überfällig" : "Bald fällig"
                    content.title = "\(car.name): \(reminder.title) (\(label))"
                    content.body = reminderSummary(status)
                    content.sound = .default

                    let req = UNNotificationRequest(
                        identifier: "rem_\(reminder.id)",
                        content: content,
                        trigger: nil
                    )
                    center.add(req)
                    dedupDefaults.set(Double(today), forKey: key)
                }
            }
        }
    }
}

import Foundation

let EXPENSE_CATS = ["Reifen", "Reparatur", "Ölwechsel", "TÜV", "Sonstiges"]
let FUELS = ["Super E5", "Super E10", "Super Plus", "Diesel", "LPG", ELECTRIC_FUEL]
let ELECTRIC_FUEL = "Elektro"

func nowMillis() -> Int64 {
    Int64(Date().timeIntervalSince1970 * 1000.0)
}

func isElectric(_ car: Car) -> Bool {
    car.fuel == ELECTRIC_FUEL
}

func energyUnit(_ car: Car) -> String { isElectric(car) ? "kWh" : "L" }
func energyUnitLong(_ car: Car) -> String { isElectric(car) ? "kWh" : "Liter" }
func consUnit(_ car: Car) -> String { isElectric(car) ? "kWh/100km" : "L/100km" }
func priceUnit(_ car: Car) -> String { isElectric(car) ? "€/kWh" : "€/L" }
func capacityShort(_ car: Car) -> String { isElectric(car) ? "Akku" : "Tank" }
func actionLabel(_ car: Car) -> String { isElectric(car) ? "Laden" : "Tanken" }
func priceLabel(_ car: Car) -> String { isElectric(car) ? "kWh-Preis" : "Literpreis" }
func partialLabel(_ car: Car) -> String { isElectric(car) ? "Teilladung" : "Teilbetankung" }

func expenseCatsForCar(_ car: Car) -> [String] {
    isElectric(car) ? EXPENSE_CATS.filter { $0 != "Ölwechsel" } : EXPENSE_CATS
}

struct Reminder: Identifiable, Codable, Equatable, Hashable {
    var id: String = UUID().uuidString
    var kind: String = "custom" // "tuv", "oil", "custom"
    var title: String
    var enabled: Bool = true
    var months: Int = 0
    var kmInterval: Int = 0
    var lastDate: Int64 = 0
    var lastKm: Int = 0

    init(
        id: String = UUID().uuidString,
        kind: String = "custom",
        title: String,
        enabled: Bool = true,
        months: Int = 0,
        kmInterval: Int = 0,
        lastDate: Int64 = 0,
        lastKm: Int = 0
    ) {
        self.id = id
        self.kind = kind
        self.title = title
        self.enabled = enabled
        self.months = months
        self.kmInterval = kmInterval
        self.lastDate = lastDate
        self.lastKm = lastKm
    }

    enum CodingKeys: String, CodingKey {
        case id, kind, title, enabled, months, kmInterval, lastDate, lastKm
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decodeIfPresent(String.self, forKey: .id) ?? UUID().uuidString
        kind = try c.decodeIfPresent(String.self, forKey: .kind) ?? "custom"
        title = try c.decodeIfPresent(String.self, forKey: .title) ?? "Erinnerung"
        enabled = try c.decodeIfPresent(Bool.self, forKey: .enabled) ?? true
        months = try c.decodeIfPresent(Int.self, forKey: .months) ?? 0
        kmInterval = try c.decodeIfPresent(Int.self, forKey: .kmInterval) ?? 0
        lastDate = try c.decodeIfPresent(Int64.self, forKey: .lastDate) ?? 0
        lastKm = try c.decodeIfPresent(Int.self, forKey: .lastKm) ?? 0
    }
}

struct Car: Identifiable, Codable, Equatable, Hashable {
    var id: String = UUID().uuidString
    var name: String
    var fuel: String
    var canUseE10: Bool = false
    var tank: Double
    var km: Int
    var reminders: [Reminder] = []
    var upd: Int64 = nowMillis()
    var del: Bool = false

    init(
        id: String = UUID().uuidString,
        name: String,
        fuel: String,
        canUseE10: Bool = false,
        tank: Double,
        km: Int,
        reminders: [Reminder] = [],
        upd: Int64 = nowMillis(),
        del: Bool = false
    ) {
        self.id = id
        self.name = name
        self.fuel = fuel
        self.canUseE10 = canUseE10
        self.tank = tank
        self.km = km
        self.reminders = reminders
        self.upd = upd
        self.del = del
    }

    enum CodingKeys: String, CodingKey {
        case id, name, fuel, canUseE10, tank, km, reminders, upd, del
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        name = try c.decodeIfPresent(String.self, forKey: .name) ?? ""
        fuel = try c.decodeIfPresent(String.self, forKey: .fuel) ?? ""
        canUseE10 = try c.decodeIfPresent(Bool.self, forKey: .canUseE10) ?? false
        tank = try c.decodeIfPresent(Double.self, forKey: .tank) ?? 0.0
        km = try c.decodeIfPresent(Int.self, forKey: .km) ?? 0
        reminders = try c.decodeIfPresent([Reminder].self, forKey: .reminders) ?? []
        upd = try c.decodeIfPresent(Int64.self, forKey: .upd) ?? 0
        del = try c.decodeIfPresent(Bool.self, forKey: .del) ?? false
    }
}

struct Entry: Identifiable, Codable, Equatable, Hashable {
    var id: String = UUID().uuidString
    var carId: String
    var type: String // "fuel", "reading", "expense"
    var date: Int64 = nowMillis()
    var km: Int
    var liters: Double = 0.0
    var total: Double = 0.0
    var fuel: String = ""
    var cat: String = ""
    var note: String = ""
    var full: Bool = true
    var socStart: Int? = nil
    var socEnd: Int? = nil
    var upd: Int64 = nowMillis()
    var del: Bool = false

    init(
        id: String = UUID().uuidString,
        carId: String,
        type: String,
        date: Int64 = nowMillis(),
        km: Int,
        liters: Double = 0.0,
        total: Double = 0.0,
        fuel: String = "",
        cat: String = "",
        note: String = "",
        full: Bool = true,
        socStart: Int? = nil,
        socEnd: Int? = nil,
        upd: Int64 = nowMillis(),
        del: Bool = false
    ) {
        self.id = id
        self.carId = carId
        self.type = type
        self.date = date
        self.km = km
        self.liters = liters
        self.total = total
        self.fuel = fuel
        self.cat = cat
        self.note = note
        self.full = full
        self.socStart = socStart
        self.socEnd = socEnd
        self.upd = upd
        self.del = del
    }

    enum CodingKeys: String, CodingKey {
        case id, carId, type, date, km, liters, total, fuel, cat, note, full, socStart, socEnd, upd, del
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        carId = try c.decode(String.self, forKey: .carId)
        type = try c.decode(String.self, forKey: .type)
        date = try c.decodeIfPresent(Int64.self, forKey: .date) ?? 0
        km = try c.decodeIfPresent(Int.self, forKey: .km) ?? 0
        liters = try c.decodeIfPresent(Double.self, forKey: .liters) ?? 0.0
        total = try c.decodeIfPresent(Double.self, forKey: .total) ?? 0.0
        fuel = try c.decodeIfPresent(String.self, forKey: .fuel) ?? ""
        cat = try c.decodeIfPresent(String.self, forKey: .cat) ?? ""
        note = try c.decodeIfPresent(String.self, forKey: .note) ?? ""
        full = try c.decodeIfPresent(Bool.self, forKey: .full) ?? true
        if let s = try c.decodeIfPresent(Int.self, forKey: .socStart) {
            socStart = min(max(s, 0), 100)
        } else {
            socStart = nil
        }
        if let e = try c.decodeIfPresent(Int.self, forKey: .socEnd) {
            socEnd = min(max(e, 0), 100)
        } else {
            socEnd = nil
        }
        upd = try c.decodeIfPresent(Int64.self, forKey: .upd) ?? 0
        del = try c.decodeIfPresent(Bool.self, forKey: .del) ?? false
    }
}

struct SyncStatePayload: Codable {
    var cars: [Car]
    var entries: [Entry]
}

func allowedFuelsForCar(_ car: Car) -> [String] {
    switch car.fuel {
    case "Super E10": return ["Super E10", "Super E5"]
    case "Super E5": return car.canUseE10 ? ["Super E5", "Super E10"] : ["Super E5"]
    default: return [car.fuel]
    }
}

func carFuelSummary(_ car: Car) -> String {
    if car.fuel == "Super E5" && car.canUseE10 { return "Super E5 / E10" }
    if car.fuel == "Super E10" { return "Super E10 / E5" }
    return car.fuel
}

func fuelLabel(_ car: Car, _ entry: Entry) -> String {
    entry.fuel.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? car.fuel : entry.fuel
}

func defaultTuvReminder(lastDate: Int64 = 0, lastKm: Int = 0) -> Reminder {
    Reminder(kind: "tuv", title: "TÜV", enabled: true, months: 24, kmInterval: 0, lastDate: lastDate, lastKm: lastKm)
}

func defaultOilReminder(lastDate: Int64 = 0, lastKm: Int = 0) -> Reminder {
    Reminder(kind: "oil", title: "Ölwechsel", enabled: true, months: 12, kmInterval: 15000, lastDate: lastDate, lastKm: lastKm)
}

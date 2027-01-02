import Foundation

let FUEL_CACHE_MS: Int64 = 5 * 60 * 1000
let PROVIDER_TANKERKOENIG = "tankerkoenig"
let PROVIDER_OPENCHARGEMAP = "openchargemap"

struct FuelFetchResult<T> {
    let data: T
    let fromCache: Bool
    let updatedAt: Int64
}

struct FuelProvider: Identifiable, Equatable {
    let id: String
    let label: String
    let keyHint: String
    let registerUrl: String
    var supportsList: Bool = true
    var isElectric: Bool = false
}

let FUEL_PROVIDERS: [FuelProvider] = [
    FuelProvider(
        id: PROVIDER_TANKERKOENIG,
        label: "Tankerkönig (DE)",
        keyHint: "API-Key von tankerkoenig.de",
        registerUrl: "https://onboarding.tankerkoenig.de",
        isElectric: false
    ),
    FuelProvider(
        id: PROVIDER_OPENCHARGEMAP,
        label: "OpenChargeMap (Elektro)",
        keyHint: "API-Key von openchargemap.org",
        registerUrl: "https://openchargemap.org/site/profile/applications",
        isElectric: true
    )
]

func defaultFuelProviderFor(_ car: Car?) -> String {
    if let car, isElectric(car) { return PROVIDER_OPENCHARGEMAP }
    return PROVIDER_TANKERKOENIG
}

func fuelProviderById(_ id: String) -> FuelProvider {
    FUEL_PROVIDERS.first { $0.id == id } ?? FUEL_PROVIDERS[0]
}

struct FuelStation: Identifiable, Codable, Equatable {
    var id: String
    var name: String
    var brand: String
    var street: String
    var houseNumber: String
    var postCode: String
    var place: String
    var lat: Double
    var lng: Double
    var distKm: Double? = nil
    var isOpen: Bool = false
    var e5: Double? = nil
    var e10: Double? = nil
    var diesel: Double? = nil
    var wholeDay: Bool? = nil
    var openingTimes: [String] = []
    var updatedAt: Int64 = nowMillis()
    var provider: String = PROVIDER_TANKERKOENIG
    var usageCost: String = ""
    var maxPowerKw: Double? = nil
    var numPoints: Int? = nil
    var connectionsSummary: String = ""
    var operatorName: String = ""
    var statusText: String = ""
    var accessComments: String = ""

    var isChargingStation: Bool { provider == PROVIDER_OPENCHARGEMAP }

    func displayName() -> String {
        if isChargingStation {
            if !name.isEmpty { return name }
            if !operatorName.isEmpty { return operatorName }
            return "Ladestation"
        } else {
            if !brand.isEmpty { return brand }
            if !name.isEmpty { return name }
            return "Tankstelle"
        }
    }

    func address() -> String {
        let line1 = [street, houseNumber].filter { !$0.isEmpty }.joined(separator: " ")
        let line2 = [postCode, place].filter { !$0.isEmpty }.joined(separator: " ")
        return [line1, line2].filter { !$0.isEmpty }.joined(separator: ", ")
    }

    func priceFor(_ key: String) -> Double? {
        switch key {
        case "e5": return e5
        case "e10": return e10
        case "diesel": return diesel
        default: return nil
        }
    }
}

struct PriceSnapshot: Identifiable, Codable, Equatable {
    var id: Int64 { ts }
    var ts: Int64
    var e5: Double?
    var e10: Double?
    var diesel: Double?
    var isOpen: Bool

    func priceFor(_ key: String) -> Double? {
        switch key {
        case "e5": return e5
        case "e10": return e10
        case "diesel": return diesel
        default: return nil
        }
    }
}

func carFuelKey(_ car: Car) -> String? {
    switch car.fuel {
    case "Super E5": return "e5"
    case "Super E10": return "e10"
    case "Diesel": return "diesel"
    default: return nil
    }
}

func fuelKeyLabel(_ key: String) -> String {
    switch key {
    case "e5": return "Super E5"
    case "e10": return "Super E10"
    case "diesel": return "Diesel"
    default: return key
    }
}

func fuelKeyShort(_ key: String) -> String {
    switch key {
    case "e5": return "E5"
    case "e10": return "E10"
    case "diesel": return "Diesel"
    default: return key
    }
}

func formatFuelPrice(_ price: Double?) -> String {
    guard let price, price.isFinite, price > 0 else { return "–" }
    return "\(f(price, 3)) €"
}

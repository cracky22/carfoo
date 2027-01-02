import Foundation
import SwiftUI

private struct NearbyCacheEntry: Codable {
    var key: String
    var updatedAt: Int64
    var list: [FuelStation]
}

private struct StationsPersistence: Codable {
    var favorites: [FuelStation] = []
    var favoritesLastFetchAt: Int64 = 0
    var ocmFavoritesLastFetchAt: Int64 = 0
    var nearbyCacheByProvider: [String: NearbyCacheEntry] = [:]
    var history: [String: [PriceSnapshot]] = [:]
}

@MainActor
final class Store: ObservableObject {
    private let defaults = UserDefaults.standard
    private let stateURL: URL
    private let stationsURL: URL

    @Published var cars: [Car] = []
    @Published var entries: [Entry] = []
    @Published var favoriteStations: [FuelStation] = []
    @Published var stationHistory: [String: [PriceSnapshot]] = [:]

    @Published var sel: String
    @Published var useBackend: Bool
    @Published var url: String
    @Published var user: String
    @Published var token: String
    @Published var useFuelApi: Bool
    @Published var fuelApiProvider: String
    @Published var fuelApiKey: String
    @Published var ocmApiKey: String
    @Published var fuelSearchRadius: Int
    @Published var fuelCacheIntervalMin: Int
    @Published var fuelHistoryMaxMb: Int
    @Published var status: String = ""
    @Published var syncing: Bool = false
    @Published var lastSyncAt: Int64 = 0
    @Published var lastSyncMs: Int64 = 0
    @Published var lastHttpCode: Int = 0
    @Published var debugForceReview: Bool = false
    @Published var debugSmartAnalysis: Bool
    @Published var debugDailyKmOverride: String
    @Published var calVersion: Int = 0
    @Published var prefsVersion: Int = 0

    private var nearbyCacheByProvider: [String: NearbyCacheEntry] = [:]
    private var favoritesLastFetchAt: Int64 = 0
    private var ocmFavoritesLastFetchAt: Int64 = 0
    private var detailCache: [String: FuelStation] = [:]
    private var detailCacheAt: [String: Int64] = [:]
    private var syncRunningCount = 0

    private lazy var fuelClient = TankerkoenigClient(apiKey: { [weak self] in self?.fuelApiKey ?? "" })
    private lazy var ocmClient = OpenChargeMapClient(apiKey: { [weak self] in self?.ocmApiKey ?? "" })
    private(set) lazy var api = ApiClient(
        baseUrl: { [weak self] in self?.url ?? "https://cracky.ddns.net/carfoo" },
        token: { [weak self] in self?.token ?? "" },
        onUnauthorized: { [weak self] in
            self?.token = ""
            self?.pref()
        },
        onMetrics: { [weak self] code, ms in
            self?.lastHttpCode = code
            self?.lastSyncMs = ms
        }
    )

    init() {
        let dir = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first!
        self.stateURL = dir.appendingPathComponent("carfoo.json")
        self.stationsURL = dir.appendingPathComponent("stations.json")

        self.sel = defaults.string(forKey: "sel") ?? ""
        self.useBackend = defaults.bool(forKey: "be")
        self.url = defaults.string(forKey: "url") ?? "https://cracky.ddns.net/carfoo"
        self.user = defaults.string(forKey: "user") ?? ""
        self.token = defaults.string(forKey: "tok") ?? ""
        self.useFuelApi = defaults.bool(forKey: "fuel_api_on")
        self.fuelApiProvider = defaults.string(forKey: "fuel_api_provider") ?? PROVIDER_TANKERKOENIG
        self.fuelApiKey = defaults.string(forKey: "fuel_api_key") ?? ""
        self.ocmApiKey = defaults.string(forKey: "ocm_api_key") ?? ""
        let rad = defaults.integer(forKey: "fuel_api_rad")
        self.fuelSearchRadius = rad > 0 ? rad : 10
        let cacheMin = defaults.integer(forKey: "fuel_cache_min")
        self.fuelCacheIntervalMin = max(1, cacheMin > 0 ? cacheMin : 5)
        let histMb = defaults.integer(forKey: "fuel_history_max_mb")
        self.fuelHistoryMaxMb = max(1, histMb > 0 ? histMb : 5)
        self.debugSmartAnalysis = defaults.bool(forKey: "dbg_smart")
        self.debugDailyKmOverride = defaults.string(forKey: "dbg_daily_km") ?? ""

        loadState()
        loadStationsData()
    }

    var activeCars: [Car] { cars.filter { !$0.del } }
    var selectedCar: Car? {
        activeCars.first { $0.id == sel } ?? activeCars.first
    }

    func pref() {
        defaults.set(sel, forKey: "sel")
        defaults.set(useBackend, forKey: "be")
        defaults.set(url, forKey: "url")
        defaults.set(user, forKey: "user")
        defaults.set(token, forKey: "tok")
        defaults.set(useFuelApi, forKey: "fuel_api_on")
        defaults.set(fuelApiProvider, forKey: "fuel_api_provider")
        defaults.set(fuelApiKey, forKey: "fuel_api_key")
        defaults.set(ocmApiKey, forKey: "ocm_api_key")
        defaults.set(fuelSearchRadius, forKey: "fuel_api_rad")
        defaults.set(max(1, fuelCacheIntervalMin), forKey: "fuel_cache_min")
        defaults.set(max(1, fuelHistoryMaxMb), forKey: "fuel_history_max_mb")
        defaults.set(debugSmartAnalysis, forKey: "dbg_smart")
        defaults.set(debugDailyKmOverride, forKey: "dbg_daily_km")
        prefsVersion += 1
    }

    func dailyKmOverrideValue() -> Double? {
        guard let v = parseDoubleInput(debugDailyKmOverride), v.isFinite, v > 0 else { return nil }
        return v
    }

    func setSmartAnalysis(_ enabled: Bool) {
        debugSmartAnalysis = enabled
        pref()
    }

    func setDailyKmOverride(_ raw: String) {
        debugDailyKmOverride = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        pref()
    }

    func activeReviewYear(car: Car, allEntries: [Entry]) -> Int? {
        if let y = yearReviewTarget() { return y }
        if debugForceReview {
            return availableReviewYears(car, allEntries).first ?? Calendar.current.component(.year, from: Date())
        }
        return nil
    }

    func calFactor(carId: String) -> Double {
        let f = defaults.double(forKey: "cal_f_\(carId)")
        return (f.isFinite && CAL_FACTOR_RANGE.contains(f)) ? f : 1.0
    }

    func calEntryId(carId: String) -> String { defaults.string(forKey: "cal_e_\(carId)") ?? "" }
    func calReportedKm(carId: String) -> Double { defaults.double(forKey: "cal_r_\(carId)") }
    func calAt(carId: String) -> Int64 { Int64(defaults.double(forKey: "cal_t_\(carId)")) }

    func setCalibration(carId: String, entryId: String, factor: Double, reportedKm: Double) {
        let clamped = min(max(factor, CAL_FACTOR_RANGE.lowerBound), CAL_FACTOR_RANGE.upperBound)
        defaults.set(clamped, forKey: "cal_f_\(carId)")
        defaults.set(entryId, forKey: "cal_e_\(carId)")
        defaults.set(reportedKm, forKey: "cal_r_\(carId)")
        defaults.set(Double(nowMillis()), forKey: "cal_t_\(carId)")
        calVersion += 1
    }

    func resetCalibration(carId: String) {
        defaults.removeObject(forKey: "cal_f_\(carId)")
        defaults.removeObject(forKey: "cal_e_\(carId)")
        defaults.removeObject(forKey: "cal_r_\(carId)")
        defaults.removeObject(forKey: "cal_t_\(carId)")
        calVersion += 1
    }

    func needsOnboarding() -> Bool {
        !defaults.bool(forKey: "onboarding_done") && activeCars.isEmpty
    }

    func completeOnboarding() {
        defaults.set(true, forKey: "onboarding_done")
        prefsVersion += 1
    }

    func loadState() {
        guard let data = try? Data(contentsOf: stateURL),
              let payload = try? JSONDecoder().decode(SyncStatePayload.self, from: data) else { return }
        cars = payload.cars
        entries = payload.entries
    }

    func save() {
        let payload = SyncStatePayload(cars: cars, entries: entries)
        if let data = try? JSONEncoder().encode(payload) {
            try? data.write(to: stateURL, options: .atomic)
        }
    }

    func rawJson() -> String {
        let enc = JSONEncoder()
        enc.outputFormatting = [.prettyPrinted, .sortedKeys]
        guard let data = try? enc.encode(SyncStatePayload(cars: cars, entries: entries)) else { return "{}" }
        return String(data: data, encoding: .utf8) ?? "{}"
    }

    func storageSizeBytes() -> Int64 {
        let attrs = try? FileManager.default.attributesOfItem(atPath: stateURL.path)
        return (attrs?[.size] as? Int64) ?? 0
    }

    func importState(from json: String) throws {
        guard let data = json.data(using: .utf8) else {
            throw CarfooError.message("Ungültige Kodierung")
        }
        let payload = try JSONDecoder().decode(SyncStatePayload.self, from: data)
        cars = payload.cars
        entries = payload.entries
        save()
    }

    func upsert(_ c: Car) {
        var next = c
        next.upd = nowMillis()
        if let idx = cars.firstIndex(where: { $0.id == c.id }) {
            cars[idx] = next
        } else {
            cars.append(next)
        }
        save()
    }

    func upsert(_ e: Entry) {
        var next = e
        next.upd = nowMillis()
        if let idx = entries.firstIndex(where: { $0.id == e.id }) {
            entries[idx] = next
        } else {
            entries.append(next)
        }
        save()
    }

    func purgeLocal() -> (Int, Int) {
        let rc = cars.filter(\.del).count
        let re = entries.filter(\.del).count
        if rc > 0 { cars.removeAll(where: \.del) }
        if re > 0 { entries.removeAll(where: \.del) }
        if rc > 0 || re > 0 { save() }
        return (rc, re)
    }

    func purgeDeleted() async -> (Bool, String) {
        if !canSync() {
            let (lc, le) = purgeLocal()
            return (true, "Lokal entfernt: \(lc) Autos, \(le) Einträge")
        }
        let synced = await syncNow()
        if !synced { return (false, "Sync vor Purge fehlgeschlagen: \(status)") }
        do {
            let (sc, se) = try await api.purge()
            let (lc, le) = purgeLocal()
            return (true, "Entfernt · Server: \(sc) Autos / \(se) Einträge · Lokal: \(lc) Autos / \(le) Einträge")
        } catch {
            return (false, "Server-Purge fehlgeschlagen: \(error.localizedDescription)")
        }
    }

    func canSync() -> Bool { useBackend && !token.isEmpty }

    func login(pw: String) async throws {
        let tok = try await api.login(user: user, password: pw)
        token = tok
        pref()
    }

    func sync() async throws {
        let r = try await api.sync(cars: cars, entries: entries)
        for item in r.cars {
            if let idx = cars.firstIndex(where: { $0.id == item.id }) {
                if item.upd > cars[idx].upd { cars[idx] = item }
            } else {
                cars.append(item)
            }
        }
        for item in r.entries {
            if let idx = entries.firstIndex(where: { $0.id == item.id }) {
                if item.upd > entries[idx].upd { entries[idx] = item }
            } else {
                entries.append(item)
            }
        }
        save()
        lastSyncAt = nowMillis()
    }

    @discardableResult
    func syncNow() async -> Bool {
        syncRunningCount += 1
        syncing = true
        defer {
            syncRunningCount = max(0, syncRunningCount - 1)
            if syncRunningCount == 0 { syncing = false }
        }
        do {
            try await sync()
            status = "Synchronisiert"
            return true
        } catch {
            status = "Sync-Fehler: \(error.localizedDescription)"
            return false
        }
    }

    func trySync() {
        guard canSync() else { return }
        Task { _ = await syncNow() }
    }

    func pingServer() async -> String {
        await api.ping()
    }

    // MARK: - Fuel / EV API

    func fuelApiKeyFor(_ provider: String? = nil) -> String {
        let p = provider ?? fuelApiProvider
        return p == PROVIDER_OPENCHARGEMAP ? ocmApiKey : fuelApiKey
    }

    func setFuelApiKeyFor(_ provider: String, key: String) {
        let trimmed = key.trimmingCharacters(in: .whitespacesAndNewlines)
        if provider == PROVIDER_OPENCHARGEMAP {
            ocmApiKey = trimmed
        } else {
            fuelApiKey = trimmed
        }
        pref()
    }

    func syncProviderForCar(_ car: Car?) {
        let target = defaultFuelProviderFor(car)
        if fuelApiProvider != target {
            fuelApiProvider = target
            pref()
        }
    }

    func canUseFuelApi() -> Bool {
        useFuelApi && !fuelApiKeyFor(fuelApiProvider).trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    func favoriteStationsFor(_ provider: String) -> [FuelStation] {
        favoriteStations.filter { $0.provider == provider }
    }

    func isFavorite(_ stationId: String) -> Bool {
        favoriteStations.contains { $0.id == stationId }
    }

    func toggleFavorite(_ station: FuelStation) {
        if let idx = favoriteStations.firstIndex(where: { $0.id == station.id }) {
            favoriteStations.remove(at: idx)
        } else {
            favoriteStations.append(station)
            recordSnapshot(
                station.id,
                PriceSnapshot(ts: station.updatedAt, e5: station.e5, e10: station.e10, diesel: station.diesel, isOpen: station.isOpen),
                persist: false
            )
        }
        saveStationsData()
    }

    func historyFor(_ stationId: String) -> [PriceSnapshot] {
        stationHistory[stationId] ?? []
    }

    func fuelCacheMs() -> Int64 {
        Int64(max(1, fuelCacheIntervalMin)) * 60_000
    }

    func fuelCacheRemainingSec(_ updatedAt: Int64) -> Int {
        let left = fuelCacheMs() - (nowMillis() - updatedAt)
        return left > 0 ? Int((left + 999) / 1000) : 0
    }

    private func recordSnapshot(_ stationId: String, _ snap: PriceSnapshot, persist: Bool = true) {
        if snap.e5 == nil && snap.e10 == nil && snap.diesel == nil { return }
        let current = stationHistory[stationId] ?? []
        let last = current.last
        let changed = last == nil || last?.e5 != snap.e5 || last?.e10 != snap.e10 || last?.diesel != snap.diesel || last?.isOpen != snap.isOpen
        let enoughTime = last == nil || (snap.ts - (last?.ts ?? 0)) >= fuelCacheMs()
        if !changed && !enoughTime { return }
        var next = current + [snap]
        if next.count > 200 { next = Array(next.suffix(200)) }
        stationHistory[stationId] = next
        if persist { saveStationsData() }
    }

    private func applyStationUpdate(_ station: FuelStation) {
        if let idx = favoriteStations.firstIndex(where: { $0.id == station.id }) {
            favoriteStations[idx] = station
        }
        recordSnapshot(
            station.id,
            PriceSnapshot(ts: station.updatedAt, e5: station.e5, e10: station.e10, diesel: station.diesel, isOpen: station.isOpen),
            persist: false
        )
    }

    func testFuelApi(provider: String? = nil) async throws -> String {
        let p = provider ?? fuelApiProvider
        if p == PROVIDER_OPENCHARGEMAP {
            return try await ocmClient.testConnection()
        }
        return try await fuelClient.testConnection()
    }

    private func nearbyKey(provider: String, lat: Double, lng: Double, radiusKm: Int) -> String {
        String(format: "%@:%.2f,%.2f,%d", provider, lat, lng, radiusKm)
    }

    func fetchNearbyStations(
        lat: Double,
        lng: Double,
        radiusKm: Int,
        bypassCache: Bool = false,
        provider: String? = nil
    ) async throws -> FuelFetchResult<[FuelStation]> {
        let p = provider ?? fuelApiProvider
        let key = nearbyKey(provider: p, lat: lat, lng: lng, radiusKm: radiusKm)
        let now = nowMillis()
        if !bypassCache, let cached = nearbyCacheByProvider[p], !cached.list.isEmpty, cached.key == key, (now - cached.updatedAt) < fuelCacheMs() {
            return FuelFetchResult(data: cached.list, fromCache: true, updatedAt: cached.updatedAt)
        }
        let list: [FuelStation]
        if p == PROVIDER_OPENCHARGEMAP {
            list = try await ocmClient.fetchNearby(lat: lat, lng: lng, radiusKm: radiusKm)
        } else {
            list = try await fuelClient.fetchNearby(lat: lat, lng: lng, radiusKm: radiusKm)
        }
        let ts = nowMillis()
        nearbyCacheByProvider[p] = NearbyCacheEntry(key: key, updatedAt: ts, list: list)
        for stn in list { applyStationUpdate(stn) }
        saveStationsData()
        return FuelFetchResult(data: list, fromCache: false, updatedAt: ts)
    }

    func refreshFavoritesPrices(provider: String? = nil) async throws -> FuelFetchResult<[FuelStation]> {
        let p = provider ?? fuelApiProvider
        let matching = favoriteStations.filter { $0.provider == p }
        let ids = matching.map(\.id)
        let lastAt = (p == PROVIDER_OPENCHARGEMAP) ? ocmFavoritesLastFetchAt : favoritesLastFetchAt
        if ids.isEmpty { return FuelFetchResult(data: [], fromCache: true, updatedAt: lastAt) }
        if lastAt > 0 && (nowMillis() - lastAt) < fuelCacheMs() {
            return FuelFetchResult(data: matching, fromCache: true, updatedAt: lastAt)
        }
        if p == PROVIDER_OPENCHARGEMAP {
            var existingMap: [String: FuelStation] = [:]
            for s in matching { existingMap[s.id] = s }
            let updated = try await ocmClient.fetchByIds(ids: ids, existingMap: existingMap)
            let ts = nowMillis()
            ocmFavoritesLastFetchAt = ts
            for s in updated { applyStationUpdate(s) }
            saveStationsData()
            return FuelFetchResult(data: favoriteStationsFor(p), fromCache: false, updatedAt: ts)
        } else {
            let snaps = try await fuelClient.fetchPrices(ids: ids)
            let ts = nowMillis()
            favoritesLastFetchAt = ts
            for i in favoriteStations.indices {
                guard favoriteStations[i].provider == PROVIDER_TANKERKOENIG else { continue }
                guard let snap = snaps[favoriteStations[i].id] else { continue }
                favoriteStations[i].e5 = snap.e5
                favoriteStations[i].e10 = snap.e10
                favoriteStations[i].diesel = snap.diesel
                favoriteStations[i].isOpen = snap.isOpen
                favoriteStations[i].updatedAt = snap.ts
                recordSnapshot(favoriteStations[i].id, snap, persist: false)
            }
            saveStationsData()
            return FuelFetchResult(data: favoriteStationsFor(p), fromCache: false, updatedAt: ts)
        }
    }

    func fetchStationDetail(_ station: FuelStation) async throws -> FuelFetchResult<FuelStation> {
        let now = nowMillis()
        if let cached = detailCache[station.id], let at = detailCacheAt[station.id], (now - at) < fuelCacheMs() {
            return FuelFetchResult(data: cached, fromCache: true, updatedAt: at)
        }
        let detailed: FuelStation
        if station.isChargingStation {
            detailed = try await ocmClient.fetchDetail(stationId: station.id, existing: station)
        } else {
            detailed = try await fuelClient.fetchDetail(stationId: station.id, existing: station)
        }
        let ts = nowMillis()
        detailCache[station.id] = detailed
        detailCacheAt[station.id] = ts
        applyStationUpdate(detailed)
        saveStationsData()
        return FuelFetchResult(data: detailed, fromCache: false, updatedAt: ts)
    }

    private func loadStationsData() {
        guard let data = try? Data(contentsOf: stationsURL),
              let persisted = try? JSONDecoder().decode(StationsPersistence.self, from: data) else { return }
        favoriteStations = persisted.favorites
        favoritesLastFetchAt = persisted.favoritesLastFetchAt
        ocmFavoritesLastFetchAt = persisted.ocmFavoritesLastFetchAt
        nearbyCacheByProvider = persisted.nearbyCacheByProvider
        stationHistory = persisted.history
    }

    private func saveStationsData() {
        let persisted = StationsPersistence(
            favorites: favoriteStations,
            favoritesLastFetchAt: favoritesLastFetchAt,
            ocmFavoritesLastFetchAt: ocmFavoritesLastFetchAt,
            nearbyCacheByProvider: nearbyCacheByProvider,
            history: stationHistory
        )
        if let data = try? JSONEncoder().encode(persisted) {
            try? data.write(to: stationsURL, options: .atomic)
        }
    }

    func fuelHistoryStats() -> (Int, Int64) {
        let count = stationHistory.values.reduce(0) { $0 + $1.count }
        let bytes = Int64((try? JSONEncoder().encode(stationHistory).count) ?? 0)
        return (count, bytes)
    }

    func clearFuelHistory() -> Int {
        let removed = stationHistory.values.reduce(0) { $0 + $1.count }
        stationHistory.removeAll()
        saveStationsData()
        return removed
    }
}

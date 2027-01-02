import Foundation

final class TankerkoenigClient {
    private let apiKey: () -> String

    init(apiKey: @escaping () -> String) {
        self.apiKey = apiKey
    }

    private func getJson(_ urlStr: String) async throws -> [String: Any] {
        guard let url = URL(string: urlStr) else {
            throw CarfooError.message("Ungültige URL")
        }
        var req = URLRequest(url: url, timeoutInterval: 15)
        req.httpMethod = "GET"
        req.setValue("carfoo-ios", forHTTPHeaderField: "User-Agent")

        let (data, response) = try await URLSession.shared.data(for: req)
        let code = (response as? HTTPURLResponse)?.statusCode ?? 0
        if !(200...299).contains(code) {
            throw CarfooError.message("HTTP \(code)")
        }
        guard let json = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw CarfooError.message("Ungültige Antwort")
        }
        if !(json["ok"] as? Bool ?? false) {
            let msg = (json["message"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? "API-Fehler"
            throw CarfooError.message(msg)
        }
        return json
    }

    private func optPrice(_ o: [String: Any], _ key: String) -> Double? {
        guard let raw = o[key], !(raw is NSNull) else { return nil }
        let val: Double?
        if let d = raw as? Double { val = d }
        else if let n = raw as? NSNumber { val = n.doubleValue }
        else if let s = raw as? String { val = Double(s) }
        else { val = nil }
        guard let v = val, v.isFinite, v > 0 else { return nil }
        return v
    }

    private func parseStation(_ o: [String: Any], existing: FuelStation? = nil) -> FuelStation {
        let postCodeRaw = o["postCode"]
        let postCode: String
        if let pc = postCodeRaw as? String, !pc.isEmpty, pc != "0" {
            postCode = pc
        } else if let pn = postCodeRaw as? NSNumber, pn.intValue != 0 {
            postCode = "\(pn.intValue)"
        } else {
            postCode = existing?.postCode ?? ""
        }

        let dist: Double? = (o["dist"] as? NSNumber)?.doubleValue ?? existing?.distKm
        var opening: [String] = existing?.openingTimes ?? []
        if let arr = o["openingTimes"] as? [[String: Any]] {
            opening = arr.compactMap { it in
                let t = (it["text"] as? String) ?? ""
                let s = String(((it["start"] as? String) ?? "").prefix(5))
                let e = String(((it["end"] as? String) ?? "").prefix(5))
                let range = (!s.isEmpty && !e.isEmpty) ? "\(s)–\(e)" : ""
                let joined = [t, range].filter { !$0.isEmpty }.joined(separator: ": ")
                return joined.isEmpty ? nil : joined
            }
        }

        return FuelStation(
            id: (o["id"] as? String) ?? existing?.id ?? "",
            name: (o["name"] as? String) ?? existing?.name ?? "",
            brand: (o["brand"] as? String) ?? existing?.brand ?? "",
            street: (o["street"] as? String) ?? existing?.street ?? "",
            houseNumber: (o["houseNumber"] as? String) ?? existing?.houseNumber ?? "",
            postCode: postCode,
            place: (o["place"] as? String) ?? existing?.place ?? "",
            lat: (o["lat"] as? NSNumber)?.doubleValue ?? existing?.lat ?? 0.0,
            lng: (o["lng"] as? NSNumber)?.doubleValue ?? existing?.lng ?? 0.0,
            distKm: (dist?.isFinite == true) ? dist : nil,
            isOpen: (o["isOpen"] as? Bool) ?? existing?.isOpen ?? false,
            e5: optPrice(o, "e5"),
            e10: optPrice(o, "e10"),
            diesel: optPrice(o, "diesel"),
            wholeDay: (o["wholeDay"] as? Bool) ?? existing?.wholeDay,
            openingTimes: opening,
            updatedAt: nowMillis(),
            provider: PROVIDER_TANKERKOENIG
        )
    }

    func fetchNearby(lat: Double, lng: Double, radiusKm: Int) async throws -> [FuelStation] {
        let key = apiKey().trimmingCharacters(in: .whitespacesAndNewlines)
        guard !key.isEmpty else { throw CarfooError.message("Kein API-Key hinterlegt") }
        let encKey = key.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? key
        let url = "https://creativecommons.tankerkoenig.de/json/list.php?lat=\(lat)&lng=\(lng)&rad=\(radiusKm)&sort=dist&type=all&apikey=\(encKey)"
        let json = try await getJson(url)
        let arr = (json["stations"] as? [[String: Any]]) ?? []
        return arr.map { parseStation($0) }
    }

    func fetchDetail(stationId: String, existing: FuelStation? = nil) async throws -> FuelStation {
        let key = apiKey().trimmingCharacters(in: .whitespacesAndNewlines)
        guard !key.isEmpty else { throw CarfooError.message("Kein API-Key hinterlegt") }
        let encKey = key.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? key
        let encId = stationId.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? stationId
        let url = "https://creativecommons.tankerkoenig.de/json/detail.php?id=\(encId)&apikey=\(encKey)"
        let json = try await getJson(url)
        guard let stationObj = json["station"] as? [String: Any] else {
            throw CarfooError.message("Station nicht gefunden")
        }
        return parseStation(stationObj, existing: existing)
    }

    func fetchPrices(ids: [String]) async throws -> [String: PriceSnapshot] {
        let key = apiKey().trimmingCharacters(in: .whitespacesAndNewlines)
        guard !key.isEmpty else { throw CarfooError.message("Kein API-Key hinterlegt") }
        let unique = Array(Set(ids))
        if unique.isEmpty { return [:] }
        let encKey = key.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? key
        let now = nowMillis()
        var out: [String: PriceSnapshot] = [:]

        for start in stride(from: 0, to: unique.count, by: 10) {
            let chunk = Array(unique[start..<min(start + 10, unique.count)])
            let joined = chunk.joined(separator: ",")
            let encIds = joined.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? joined
            let url = "https://creativecommons.tankerkoenig.de/json/prices.php?ids=\(encIds)&apikey=\(encKey)"
            let json = try await getJson(url)
            guard let prices = json["prices"] as? [String: Any] else { continue }
            for id in chunk {
                guard let p = prices[id] as? [String: Any] else { continue }
                let open = (p["status"] as? String) == "open"
                out[id] = PriceSnapshot(
                    ts: now,
                    e5: optPrice(p, "e5"),
                    e10: optPrice(p, "e10"),
                    diesel: optPrice(p, "diesel"),
                    isOpen: open
                )
            }
        }
        return out
    }

    func testConnection() async throws -> String {
        _ = try await fetchNearby(lat: 52.5200, lng: 13.4050, radiusKm: 2)
        return "Verbindung erfolgreich"
    }
}

func geocodePlace(_ query: String) async -> (Double, Double)? {
    let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !q.isEmpty,
          let enc = q.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed),
          let url = URL(string: "https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=de&q=\(enc)") else {
        return nil
    }
    var req = URLRequest(url: url, timeoutInterval: 10)
    req.httpMethod = "GET"
    req.setValue("carfoo-ios/1.3", forHTTPHeaderField: "User-Agent")
    guard let (data, response) = try? await URLSession.shared.data(for: req),
          let code = (response as? HTTPURLResponse)?.statusCode,
          (200...299).contains(code),
          let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]],
          let first = arr.first,
          let latStr = first["lat"] as? String,
          let lonStr = first["lon"] as? String,
          let lat = Double(latStr),
          let lon = Double(lonStr) else {
        return nil
    }
    return (lat, lon)
}

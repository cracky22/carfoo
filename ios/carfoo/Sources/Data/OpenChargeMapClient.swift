import Foundation

final class OpenChargeMapClient {
    private let apiKey: () -> String

    init(apiKey: @escaping () -> String) {
        self.apiKey = apiKey
    }

    private func getJsonArray(_ urlStr: String, key: String) async throws -> [[String: Any]] {
        guard let url = URL(string: urlStr) else {
            throw CarfooError.message("Ungültige URL")
        }
        var req = URLRequest(url: url, timeoutInterval: 15)
        req.httpMethod = "GET"
        req.setValue("carfoo-ios", forHTTPHeaderField: "User-Agent")
        req.setValue(key, forHTTPHeaderField: "X-API-Key")

        let (data, response) = try await URLSession.shared.data(for: req)
        let code = (response as? HTTPURLResponse)?.statusCode ?? 0
        if code == 401 || code == 403 {
            throw CarfooError.message("Ungültiger API-Key (HTTP \(code))")
        }
        if !(200...299).contains(code) {
            throw CarfooError.message("HTTP \(code)")
        }
        return (try JSONSerialization.jsonObject(with: data) as? [[String: Any]]) ?? []
    }

    private func rawId(_ stationId: String) -> String {
        stationId.hasPrefix("ocm_") ? String(stationId.dropFirst(4)) : stationId
    }

    private func nonEmpty(_ s: Any?) -> String? {
        guard let str = s as? String else { return nil }
        let trimmed = str.trimmingCharacters(in: .whitespacesAndNewlines)
        return (!trimmed.isEmpty && trimmed != "null") ? trimmed : nil
    }

    private func parsePoi(_ o: [String: Any], existing: FuelStation? = nil) -> FuelStation {
        let numericId = (o["ID"] as? Int) ?? 0
        let id = numericId > 0 ? "ocm_\(numericId)" : (existing?.id ?? "")

        let addr = o["AddressInfo"] as? [String: Any]
        let title = nonEmpty(addr?["Title"]) ?? existing?.name ?? ""
        let line1 = nonEmpty(addr?["AddressLine1"]) ?? existing?.street ?? ""
        let town = nonEmpty(addr?["Town"]) ?? existing?.place ?? ""
        let postCode = nonEmpty(addr?["Postcode"]) ?? existing?.postCode ?? ""
        let lat = (addr?["Latitude"] as? NSNumber)?.doubleValue ?? existing?.lat ?? 0.0
        let lng = (addr?["Longitude"] as? NSNumber)?.doubleValue ?? existing?.lng ?? 0.0
        let dist = (addr?["Distance"] as? NSNumber)?.doubleValue ?? existing?.distKm
        let accessComments = nonEmpty(addr?["AccessComments"]) ?? existing?.accessComments ?? ""

        let opInfo = o["OperatorInfo"] as? [String: Any]
        let operatorName = nonEmpty(opInfo?["Title"]) ?? existing?.operatorName ?? ""

        let statusObj = o["StatusType"] as? [String: Any]
        let isOperational = (statusObj?["IsOperational"] as? Bool) ?? existing?.isOpen ?? true
        let statusText = nonEmpty(statusObj?["Title"]) ?? existing?.statusText ?? ""

        let usageCost = nonEmpty(o["UsageCost"]) ?? existing?.usageCost ?? ""
        let numPoints = (o["NumberOfPoints"] as? Int).flatMap { $0 > 0 ? $0 : nil } ?? existing?.numPoints

        var maxPower: Double? = nil
        var connParts: [String] = []
        if let conns = o["Connections"] as? [[String: Any]] {
            for c in conns {
                let typeTitle = nonEmpty((c["ConnectionType"] as? [String: Any])?["Title"]) ?? "Stecker"
                let kw: Double?
                if let num = c["PowerKW"] as? NSNumber, num.doubleValue.isFinite, num.doubleValue > 0 {
                    kw = num.doubleValue
                } else {
                    kw = nil
                }
                if let kw, (maxPower == nil || kw > maxPower!) {
                    maxPower = kw
                }
                let qty = (c["Quantity"] as? Int).flatMap { $0 > 0 ? $0 : nil }
                var part = ""
                if let qty { part += "\(qty)x " }
                part += typeTitle
                if let kw {
                    let dec = kw.truncatingRemainder(dividingBy: 1.0) == 0.0 ? 0 : 1
                    part += " (\(f(kw, dec)) kW)"
                }
                if !connParts.contains(part) {
                    connParts.append(part)
                }
            }
        }
        let connectionsSummary = connParts.isEmpty ? (existing?.connectionsSummary ?? "") : connParts.joined(separator: " · ")

        return FuelStation(
            id: id,
            name: title,
            brand: operatorName,
            street: line1,
            houseNumber: "",
            postCode: postCode,
            place: town,
            lat: lat,
            lng: lng,
            distKm: (dist?.isFinite == true) ? dist : nil,
            isOpen: isOperational,
            e5: nil,
            e10: nil,
            diesel: nil,
            wholeDay: nil,
            openingTimes: [],
            updatedAt: nowMillis(),
            provider: PROVIDER_OPENCHARGEMAP,
            usageCost: usageCost,
            maxPowerKw: maxPower ?? existing?.maxPowerKw,
            numPoints: numPoints,
            connectionsSummary: connectionsSummary,
            operatorName: operatorName,
            statusText: statusText,
            accessComments: accessComments
        )
    }

    func fetchNearby(lat: Double, lng: Double, radiusKm: Int) async throws -> [FuelStation] {
        let key = apiKey().trimmingCharacters(in: .whitespacesAndNewlines)
        guard !key.isEmpty else { throw CarfooError.message("Kein API-Key hinterlegt") }
        let url = "https://api.openchargemap.io/v3/poi/?output=json&latitude=\(lat)&longitude=\(lng)&distance=\(radiusKm)&distanceunit=KM&maxresults=40&compact=false&verbose=false"
        let arr = try await getJsonArray(url, key: key)
        return arr.map { parsePoi($0) }
    }

    func fetchDetail(stationId: String, existing: FuelStation? = nil) async throws -> FuelStation {
        let key = apiKey().trimmingCharacters(in: .whitespacesAndNewlines)
        guard !key.isEmpty else { throw CarfooError.message("Kein API-Key hinterlegt") }
        let rid = rawId(stationId)
        let enc = rid.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? rid
        let url = "https://api.openchargemap.io/v3/poi/?output=json&chargepointid=\(enc)&compact=false&verbose=false"
        let arr = try await getJsonArray(url, key: key)
        guard let first = arr.first else { throw CarfooError.message("Ladestation nicht gefunden") }
        return parsePoi(first, existing: existing)
    }

    func fetchByIds(ids: [String], existingMap: [String: FuelStation]) async throws -> [FuelStation] {
        let key = apiKey().trimmingCharacters(in: .whitespacesAndNewlines)
        guard !key.isEmpty else { throw CarfooError.message("Kein API-Key hinterlegt") }
        let clean = Array(Set(ids.map(rawId).filter { !$0.isEmpty }))
        if clean.isEmpty { return [] }
        var out: [FuelStation] = []
        for start in stride(from: 0, to: clean.count, by: 20) {
            let chunk = Array(clean[start..<min(start + 20, clean.count)])
            let joined = chunk.joined(separator: ",")
            let enc = joined.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? joined
            let url = "https://api.openchargemap.io/v3/poi/?output=json&chargepointid=\(enc)&compact=false&verbose=false"
            let arr = try await getJsonArray(url, key: key)
            for obj in arr {
                let ocmId = "ocm_\((obj["ID"] as? Int) ?? 0)"
                out.append(parsePoi(obj, existing: existingMap[ocmId]))
            }
        }
        return out
    }

    func testConnection() async throws -> String {
        _ = try await fetchNearby(lat: 52.5200, lng: 13.4050, radiusKm: 2)
        return "Verbindung erfolgreich"
    }
}

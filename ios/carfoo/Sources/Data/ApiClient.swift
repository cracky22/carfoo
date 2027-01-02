import Foundation

enum CarfooError: LocalizedError {
    case message(String)

    var errorDescription: String? {
        switch self {
        case .message(let s): return s
        }
    }
}

final class ApiClient {
    private let baseUrl: () -> String
    private let token: () -> String
    private let onUnauthorized: () -> Void
    private let onMetrics: (Int, Int64) -> Void

    init(
        baseUrl: @escaping () -> String,
        token: @escaping () -> String,
        onUnauthorized: @escaping () -> Void,
        onMetrics: @escaping (Int, Int64) -> Void
    ) {
        self.baseUrl = baseUrl
        self.token = token
        self.onUnauthorized = onUnauthorized
        self.onMetrics = onMetrics
    }

    private func makeURL(_ path: String) throws -> URL {
        let trimmed = baseUrl().trimmingCharacters(in: .whitespacesAndNewlines)
        let cleaned = trimmed.hasSuffix("/") ? String(trimmed.dropLast()) : trimmed
        guard let url = URL(string: cleaned + path) else {
            throw CarfooError.message("Ungültige Server-URL")
        }
        return url
    }

    private func post(_ path: String, body: [String: Any], auth: Bool) async throws -> [String: Any] {
        let url = try makeURL(path)
        var req = URLRequest(url: url, timeoutInterval: 15)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if auth {
            req.setValue("Bearer \(token())", forHTTPHeaderField: "Authorization")
        }
        req.httpBody = try JSONSerialization.data(withJSONObject: body)

        let t0 = nowMillis()
        let (data, response) = try await URLSession.shared.data(for: req)
        let code = (response as? HTTPURLResponse)?.statusCode ?? 0
        let ms = nowMillis() - t0
        await MainActor.run {
            self.onMetrics(code, ms)
        }

        if code == 401 {
            if auth {
                await MainActor.run { self.onUnauthorized() }
            }
            throw CarfooError.message("Login nötig / falsche Daten")
        }
        if !(200...299).contains(code) {
            let errObj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
            if let msg = errObj?["error"] as? String, !msg.isEmpty {
                throw CarfooError.message("HTTP \(code) (\(msg))")
            }
            throw CarfooError.message("HTTP \(code)")
        }
        let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any]
        return obj ?? [:]
    }

    func login(user: String, password: String) async throws -> String {
        let res = try await post("/api/login", body: ["user": user, "password": password], auth: false)
        guard let tok = res["token"] as? String, !tok.isEmpty else {
            throw CarfooError.message("Kein Token erhalten")
        }
        return tok
    }

    func sync(cars: [Car], entries: [Entry]) async throws -> SyncStatePayload {
        let payload = SyncStatePayload(cars: cars, entries: entries)
        let encoded = try JSONEncoder().encode(payload)
        let url = try makeURL("/api/sync")
        var req = URLRequest(url: url, timeoutInterval: 15)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("Bearer \(token())", forHTTPHeaderField: "Authorization")
        req.httpBody = encoded

        let t0 = nowMillis()
        let (data, response) = try await URLSession.shared.data(for: req)
        let code = (response as? HTTPURLResponse)?.statusCode ?? 0
        let ms = nowMillis() - t0
        await MainActor.run { self.onMetrics(code, ms) }

        if code == 401 {
            await MainActor.run { self.onUnauthorized() }
            throw CarfooError.message("Login nötig / falsche Daten")
        }
        if !(200...299).contains(code) {
            throw CarfooError.message("HTTP \(code)")
        }
        return try JSONDecoder().decode(SyncStatePayload.self, from: data)
    }

    func purge() async throws -> (Int, Int) {
        let res = try await post("/api/purge", body: [:], auth: true)
        return (res["cars"] as? Int ?? 0, res["entries"] as? Int ?? 0)
    }

    func submitFeedback(isBug: Bool, title: String, body: String) async throws -> (number: Int?, url: String?) {
        let res = try await post(
            "/api/feedback",
            body: ["isBug": isBug, "title": title, "body": body],
            auth: true
        )
        return (res["number"] as? Int, res["url"] as? String)
    }

    func ping() async -> String {
        let t0 = nowMillis()
        do {
            let url = try makeURL("/")
            var req = URLRequest(url: url, timeoutInterval: 5)
            req.httpMethod = "GET"
            let (_, response) = try await URLSession.shared.data(for: req)
            let code = (response as? HTTPURLResponse)?.statusCode ?? 0
            let ms = nowMillis() - t0
            await MainActor.run { self.onMetrics(code, ms) }
            return "Erreichbar (HTTP \(code), \(ms) ms)"
        } catch {
            let ms = nowMillis() - t0
            return "Fehler nach \(ms) ms: \(error.localizedDescription)"
        }
    }
}

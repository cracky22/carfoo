package de.cracky.carfoo

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class ApiClient(
    private val baseUrl: () -> String,
    private val token: () -> String,
    private val onUnauthorized: () -> Unit,
    private val onMetrics: (httpCode: Int, durationMs: Long) -> Unit
) {
    private fun post(path: String, body: JSONObject, auth: Boolean): JSONObject {
        val t0 = System.currentTimeMillis()
        val conn = URL(baseUrl().trim().trimEnd('/') + path).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 8000
        conn.readTimeout = 15000
        conn.setRequestProperty("Content-Type", "application/json")
        if (auth) conn.setRequestProperty("Authorization", "Bearer ${token()}")
        conn.outputStream.use { it.write(body.toString().toByteArray()) }

        val code = conn.responseCode
        onMetrics(code, System.currentTimeMillis() - t0)
        if (code == 401) {
            if (auth) onUnauthorized()
            throw Exception("Login nötig / falsche Daten")
        }
        if (code !in 200..299) {
            val errMsg = runCatching { conn.errorStream?.bufferedReader()?.readText() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { runCatching { JSONObject(it).optString("error") }.getOrNull() }
                ?.takeIf { it.isNotBlank() }
            throw Exception(if (errMsg != null) "HTTP $code ($errMsg)" else "HTTP $code")
        }
        return JSONObject(conn.inputStream.bufferedReader().readText())
    }

    fun login(user: String, password: String): String =
        post("/api/login", JSONObject().put("user", user).put("password", password), auth = false)
            .getString("token")

    fun sync(cars: List<Car>, entries: List<Entry>): JSONObject =
        post("/api/sync", encodeState(cars, entries), auth = true)

    fun purge(): Pair<Int, Int> {
        val r = post("/api/purge", JSONObject(), auth = true)
        return r.optInt("cars", 0) to r.optInt("entries", 0)
    }

    fun submitFeedback(isBug: Boolean, title: String, body: String): JSONObject =
        post(
            "/api/feedback",
            JSONObject()
                .put("isBug", isBug)
                .put("title", title)
                .put("body", body),
            auth = true
        )

    fun ping(): String {
        val target = baseUrl().trim().trimEnd('/') + "/"
        val t0 = System.currentTimeMillis()
        return try {
            val conn = URL(target).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            val code = conn.responseCode
            val ms = System.currentTimeMillis() - t0
            onMetrics(code, ms)
            "Erreichbar (HTTP $code, ${ms} ms)"
        } catch (e: Exception) {
            val ms = System.currentTimeMillis() - t0
            "Fehler nach ${ms} ms: ${e.javaClass.simpleName}: ${e.message}"
        }
    }
}

package de.cracky.carfoo

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class TankerkoenigClient(
    private val apiKey: () -> String
) {
    private fun getJson(urlStr: String): JSONObject {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 8000
        conn.readTimeout = 15000
        conn.setRequestProperty("User-Agent", "carfoo-android")
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.readText().orEmpty()
        if (code !in 200..299) {
            throw Exception("HTTP $code")
        }
        val json = JSONObject(text)
        if (!json.optBoolean("ok", false)) {
            val msg = json.optString("message").ifBlank { "API-Fehler" }
            throw Exception(msg)
        }
        return json
    }

    private fun optPrice(o: JSONObject, key: String): Double? {
        if (!o.has(key) || o.isNull(key)) return null
        val raw = o.opt(key)
        return when (raw) {
            is Number -> raw.toDouble().takeIf { it.isFinite() && it > 0.0 }
            is String -> raw.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
            else -> null
        }
    }

    private fun parseStation(o: JSONObject, existing: FuelStation? = null): FuelStation {
        val postCode = when {
            !o.has("postCode") || o.isNull("postCode") -> existing?.postCode.orEmpty()
            else -> o.optString("postCode", existing?.postCode.orEmpty()).takeIf { it != "0" } ?: existing?.postCode.orEmpty()
        }
        val dist = if (o.has("dist") && !o.isNull("dist")) o.optDouble("dist").takeIf { it.isFinite() } else existing?.distKm
        val opening = o.optJSONArray("openingTimes")?.let { arr ->
            List(arr.length()) { i ->
                val it = arr.getJSONObject(i)
                val t = it.optString("text")
                val s = it.optString("start").take(5)
                val e = it.optString("end").take(5)
                listOf(t, if (s.isNotBlank() && e.isNotBlank()) "$s–$e" else "").filter { p -> p.isNotBlank() }.joinToString(": ")
            }.filter { it.isNotBlank() }
        } ?: existing?.openingTimes.orEmpty()
        return FuelStation(
            id = o.optString("id", existing?.id.orEmpty()),
            name = o.optString("name", existing?.name.orEmpty()),
            brand = o.optString("brand", existing?.brand.orEmpty()),
            street = o.optString("street", existing?.street.orEmpty()),
            houseNumber = o.optString("houseNumber", existing?.houseNumber.orEmpty()),
            postCode = postCode,
            place = o.optString("place", existing?.place.orEmpty()),
            lat = o.optDouble("lat", existing?.lat ?: 0.0),
            lng = o.optDouble("lng", existing?.lng ?: 0.0),
            distKm = dist,
            isOpen = o.optBoolean("isOpen", existing?.isOpen ?: false),
            e5 = optPrice(o, "e5"),
            e10 = optPrice(o, "e10"),
            diesel = optPrice(o, "diesel"),
            wholeDay = if (o.has("wholeDay") && !o.isNull("wholeDay")) o.optBoolean("wholeDay") else existing?.wholeDay,
            openingTimes = opening,
            updatedAt = System.currentTimeMillis()
        )
    }

    fun fetchNearby(lat: Double, lng: Double, radiusKm: Int, sortByDist: Boolean = true): List<FuelStation> {
        val key = apiKey().trim()
        if (key.isEmpty()) throw Exception("Kein API-Key hinterlegt")
        val sort = if (sortByDist) "dist" else "dist"
        val encKey = URLEncoder.encode(key, "UTF-8")
        val url = "https://creativecommons.tankerkoenig.de/json/list.php?lat=$lat&lng=$lng&rad=$radiusKm&sort=$sort&type=all&apikey=$encKey"
        val json = getJson(url)
        val arr = json.optJSONArray("stations") ?: return emptyList()
        return List(arr.length()) { i -> parseStation(arr.getJSONObject(i)) }
    }

    fun fetchDetail(stationId: String, existing: FuelStation? = null): FuelStation {
        val key = apiKey().trim()
        if (key.isEmpty()) throw Exception("Kein API-Key hinterlegt")
        val encKey = URLEncoder.encode(key, "UTF-8")
        val encId = URLEncoder.encode(stationId, "UTF-8")
        val url = "https://creativecommons.tankerkoenig.de/json/detail.php?id=$encId&apikey=$encKey"
        val json = getJson(url)
        val stationObj = json.optJSONObject("station") ?: throw Exception("Station nicht gefunden")
        return parseStation(stationObj, existing)
    }

    fun fetchPrices(ids: List<String>): Map<String, PriceSnapshot> {
        val key = apiKey().trim()
        if (key.isEmpty()) throw Exception("Kein API-Key hinterlegt")
        if (ids.isEmpty()) return emptyMap()
        val encKey = URLEncoder.encode(key, "UTF-8")
        val now = System.currentTimeMillis()
        val out = mutableMapOf<String, PriceSnapshot>()
        ids.distinct().chunked(10).forEach { chunk ->
            val encIds = URLEncoder.encode(chunk.joinToString(","), "UTF-8")
            val url = "https://creativecommons.tankerkoenig.de/json/prices.php?ids=$encIds&apikey=$encKey"
            val json = getJson(url)
            val prices = json.optJSONObject("prices") ?: return@forEach
            chunk.forEach { id ->
                val p = prices.optJSONObject(id) ?: return@forEach
                val open = p.optString("status") == "open"
                out[id] = PriceSnapshot(
                    ts = now,
                    e5 = optPrice(p, "e5"),
                    e10 = optPrice(p, "e10"),
                    diesel = optPrice(p, "diesel"),
                    isOpen = open
                )
            }
        }
        return out
    }

    fun testConnection(): String {
        fetchNearby(52.5200, 13.4050, 2, sortByDist = true)
        return "Verbindung erfolgreich"
    }
}

fun geocodePlace(query: String): Pair<Double, Double>? {
    val q = query.trim()
    if (q.isEmpty()) return null
    val enc = URLEncoder.encode(q, "UTF-8")
    val url = "https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=de&q=$enc"
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.requestMethod = "GET"
    conn.connectTimeout = 8000
    conn.readTimeout = 10000
    conn.setRequestProperty("User-Agent", "carfoo-android/1.2")
    if (conn.responseCode !in 200..299) return null
    val text = conn.inputStream.bufferedReader().readText()
    val arr = org.json.JSONArray(text)
    if (arr.length() == 0) return null
    val first = arr.getJSONObject(0)
    val lat = first.optString("lat").toDoubleOrNull() ?: return null
    val lon = first.optString("lon").toDoubleOrNull() ?: return null
    return lat to lon
}

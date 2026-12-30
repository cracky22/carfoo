package de.cracky.carfoo

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class OpenChargeMapClient(
    private val apiKey: () -> String
) {
    private fun getJsonArray(urlStr: String, key: String): JSONArray {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 8000
        conn.readTimeout = 15000
        conn.setRequestProperty("User-Agent", "carfoo-android")
        conn.setRequestProperty("X-API-Key", key)
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.readText().orEmpty()
        if (code == 401 || code == 403) {
            throw Exception("Ungültiger API-Key (HTTP $code)")
        }
        if (code !in 200..299) {
            throw Exception("HTTP $code")
        }
        return JSONArray(text)
    }

    private fun rawId(stationId: String): String = stationId.removePrefix("ocm_")

    private fun parsePoi(o: JSONObject, existing: FuelStation? = null): FuelStation {
        val numericId = o.optInt("ID", 0)
        val id = if (numericId > 0) "ocm_$numericId" else existing?.id.orEmpty()

        val addr = o.optJSONObject("AddressInfo")
        val title = addr?.optString("Title")?.takeIf { it.isNotBlank() && it != "null" } ?: existing?.name.orEmpty()
        val line1 = addr?.optString("AddressLine1")?.takeIf { it.isNotBlank() && it != "null" } ?: existing?.street.orEmpty()
        val town = addr?.optString("Town")?.takeIf { it.isNotBlank() && it != "null" } ?: existing?.place.orEmpty()
        val postCode = addr?.optString("Postcode")?.takeIf { it.isNotBlank() && it != "null" } ?: existing?.postCode.orEmpty()
        val lat = if (addr != null && addr.has("Latitude") && !addr.isNull("Latitude")) addr.optDouble("Latitude") else (existing?.lat ?: 0.0)
        val lng = if (addr != null && addr.has("Longitude") && !addr.isNull("Longitude")) addr.optDouble("Longitude") else (existing?.lng ?: 0.0)
        val dist = if (addr != null && addr.has("Distance") && !addr.isNull("Distance")) {
            addr.optDouble("Distance").takeIf { it.isFinite() }
        } else existing?.distKm
        val accessComments = addr?.optString("AccessComments")?.takeIf { it.isNotBlank() && it != "null" }
            ?: existing?.accessComments.orEmpty()

        val opInfo = o.optJSONObject("OperatorInfo")
        val operatorName = opInfo?.optString("Title")?.takeIf { it.isNotBlank() && it != "null" }
            ?: existing?.operatorName.orEmpty()

        val statusObj = o.optJSONObject("StatusType")
        val isOperational = if (statusObj != null && statusObj.has("IsOperational") && !statusObj.isNull("IsOperational")) {
            statusObj.optBoolean("IsOperational")
        } else {
            existing?.isOpen ?: true
        }
        val statusText = statusObj?.optString("Title")?.takeIf { it.isNotBlank() && it != "null" }
            ?: existing?.statusText.orEmpty()

        val usageCost = o.optString("UsageCost").takeIf { it.isNotBlank() && it != "null" }
            ?: existing?.usageCost.orEmpty()

        val numPoints = if (o.has("NumberOfPoints") && !o.isNull("NumberOfPoints")) {
            o.optInt("NumberOfPoints").takeIf { it > 0 }
        } else existing?.numPoints

        val conns = o.optJSONArray("Connections")
        var maxPower: Double? = null
        val connParts = mutableListOf<String>()
        if (conns != null) {
            for (i in 0 until conns.length()) {
                val c = conns.optJSONObject(i) ?: continue
                val typeTitle = c.optJSONObject("ConnectionType")?.optString("Title")
                    ?.takeIf { it.isNotBlank() && it != "null" } ?: "Stecker"
                val kw = if (c.has("PowerKW") && !c.isNull("PowerKW")) {
                    c.optDouble("PowerKW").takeIf { it.isFinite() && it > 0.0 }
                } else null
                if (kw != null && (maxPower == null || kw > maxPower)) {
                    maxPower = kw
                }
                val qty = if (c.has("Quantity") && !c.isNull("Quantity")) c.optInt("Quantity").takeIf { it > 0 } else null
                val part = buildString {
                    if (qty != null) append("${qty}x ")
                    append(typeTitle)
                    if (kw != null) append(" (${f(kw, if (kw % 1.0 == 0.0) 0 else 1)} kW)")
                }
                connParts.add(part)
            }
        }
        val connectionsSummary = if (connParts.isNotEmpty()) {
            connParts.distinct().joinToString(" · ")
        } else {
            existing?.connectionsSummary.orEmpty()
        }

        return FuelStation(
            id = id,
            name = title,
            brand = operatorName,
            street = line1,
            houseNumber = "",
            postCode = postCode,
            place = town,
            lat = lat,
            lng = lng,
            distKm = dist,
            isOpen = isOperational,
            e5 = null,
            e10 = null,
            diesel = null,
            wholeDay = null,
            openingTimes = emptyList(),
            updatedAt = System.currentTimeMillis(),
            provider = PROVIDER_OPENCHARGEMAP,
            usageCost = usageCost,
            maxPowerKw = maxPower ?: existing?.maxPowerKw,
            numPoints = numPoints,
            connectionsSummary = connectionsSummary,
            operatorName = operatorName,
            statusText = statusText,
            accessComments = accessComments
        )
    }

    fun fetchNearby(lat: Double, lng: Double, radiusKm: Int): List<FuelStation> {
        val key = apiKey().trim()
        if (key.isEmpty()) throw Exception("Kein API-Key hinterlegt")
        val url = "https://api.openchargemap.io/v3/poi/?output=json&latitude=$lat&longitude=$lng&distance=$radiusKm&distanceunit=KM&maxresults=40&compact=false&verbose=false"
        val arr = getJsonArray(url, key)
        return List(arr.length()) { i -> parsePoi(arr.getJSONObject(i)) }
    }

    fun fetchDetail(stationId: String, existing: FuelStation? = null): FuelStation {
        val key = apiKey().trim()
        if (key.isEmpty()) throw Exception("Kein API-Key hinterlegt")
        val idParam = URLEncoder.encode(rawId(stationId), "UTF-8")
        val url = "https://api.openchargemap.io/v3/poi/?output=json&chargepointid=$idParam&compact=false&verbose=false"
        val arr = getJsonArray(url, key)
        if (arr.length() == 0) throw Exception("Ladestation nicht gefunden")
        return parsePoi(arr.getJSONObject(0), existing)
    }

    fun fetchByIds(ids: List<String>, existingMap: Map<String, FuelStation>): List<FuelStation> {
        val key = apiKey().trim()
        if (key.isEmpty()) throw Exception("Kein API-Key hinterlegt")
        if (ids.isEmpty()) return emptyList()
        val out = mutableListOf<FuelStation>()
        ids.map(::rawId).filter { it.isNotBlank() }.distinct().chunked(20).forEach { chunk ->
            val encIds = URLEncoder.encode(chunk.joinToString(","), "UTF-8")
            val url = "https://api.openchargemap.io/v3/poi/?output=json&chargepointid=$encIds&compact=false&verbose=false"
            val arr = getJsonArray(url, key)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val ocmId = "ocm_${obj.optInt("ID", 0)}"
                out.add(parsePoi(obj, existingMap[ocmId]))
            }
        }
        return out
    }

    fun testConnection(): String {
        fetchNearby(52.5200, 13.4050, 2)
        return "Verbindung erfolgreich"
    }
}

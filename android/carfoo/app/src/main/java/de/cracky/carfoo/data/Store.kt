package de.cracky.carfoo

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.concurrent.atomic.AtomicInteger

private inline fun <T> mergeByUpd(
    target: SnapshotStateList<T>,
    incoming: JSONArray,
    decode: (JSONObject) -> T,
    idOf: (T) -> String,
    updOf: (T) -> Long
) {
    for (i in 0 until incoming.length()) {
        val item = decode(incoming.getJSONObject(i))
        val idx = target.indexOfFirst { idOf(it) == idOf(item) }
        if (idx < 0) target.add(item)
        else if (updOf(item) > updOf(target[idx])) target[idx] = item
    }
}

class Store(ctx: Context) {
    private val file = File(ctx.filesDir, "carfoo.json")
    private val stationsFile = File(ctx.filesDir, "stations.json")
    private val sp = ctx.getSharedPreferences("s", 0)
    private val running = AtomicInteger(0)

    val cars = mutableStateListOf<Car>()
    val entries = mutableStateListOf<Entry>()
    val favoriteStations = mutableStateListOf<FuelStation>()
    val stationHistory = mutableStateMapOf<String, List<PriceSnapshot>>()

    var sel by mutableStateOf(sp.getString("sel", "")!!)
    var useBackend by mutableStateOf(sp.getBoolean("be", false))
    var url by mutableStateOf(sp.getString("url", "https://cracky.ddns.net/carfoo")!!)
    var user by mutableStateOf(sp.getString("user", "")!!)
    var token by mutableStateOf(sp.getString("tok", "")!!)
    var useFuelApi by mutableStateOf(sp.getBoolean("fuel_api_on", false))
    var fuelApiProvider by mutableStateOf(sp.getString("fuel_api_provider", PROVIDER_TANKERKOENIG)!!)
    var fuelApiKey by mutableStateOf(sp.getString("fuel_api_key", "")!!)
    var ocmApiKey by mutableStateOf(sp.getString("ocm_api_key", "")!!)
    var fuelSearchRadius by mutableIntStateOf(sp.getInt("fuel_api_rad", 10))
    var fuelCacheIntervalMin by mutableIntStateOf(sp.getInt("fuel_cache_min", 5).coerceAtLeast(1))
    var fuelHistoryMaxMb by mutableIntStateOf(sp.getInt("fuel_history_max_mb", 5).coerceAtLeast(1))
    var status by mutableStateOf("")
    var syncing by mutableStateOf(false)
    var lastSyncAt by mutableLongStateOf(0L)
    var lastSyncMs by mutableLongStateOf(0L)
    var lastHttpCode by mutableIntStateOf(0)
    var debugForceReview by mutableStateOf(false)
    var debugSmartAnalysis by mutableStateOf(sp.getBoolean("dbg_smart", false))
    var debugDailyKmOverride by mutableStateOf(sp.getString("dbg_daily_km", "")!!)
    var calVersion by mutableIntStateOf(0)
    var prefsVersion by mutableIntStateOf(0)

    private data class NearbyCacheEntry(
        val key: String,
        val updatedAt: Long,
        val list: List<FuelStation>
    )

    private val fuelClient = TankerkoenigClient(apiKey = { fuelApiKey })
    private val ocmClient = OpenChargeMapClient(apiKey = { ocmApiKey })
    private val nearbyCacheByProvider = mutableMapOf<String, NearbyCacheEntry>()
    private var favoritesLastFetchAt: Long = 0L
    private var ocmFavoritesLastFetchAt: Long = 0L
    private val detailCache = mutableMapOf<String, FuelStation>()
    private val detailCacheAt = mutableMapOf<String, Long>()

    private val api = ApiClient(
        baseUrl = { url },
        token = { token },
        onUnauthorized = { token = ""; pref() },
        onMetrics = { code, ms ->
            lastHttpCode = code
            lastSyncMs = ms
        }
    )

    init {
        if (file.exists()) runCatching {
            val j = JSONObject(file.readText())
            j.getJSONArray("cars").let { a -> for (i in 0 until a.length()) cars.add(a.getJSONObject(i).car()) }
            j.getJSONArray("entries").let { a -> for (i in 0 until a.length()) entries.add(a.getJSONObject(i).entry()) }
        }
        loadStationsData()
    }

    fun pref() {
        sp.edit()
            .putString("sel", sel)
            .putBoolean("be", useBackend)
            .putString("url", url)
            .putString("user", user)
            .putString("tok", token)
            .putBoolean("fuel_api_on", useFuelApi)
            .putString("fuel_api_provider", fuelApiProvider)
            .putString("fuel_api_key", fuelApiKey)
            .putString("ocm_api_key", ocmApiKey)
            .putInt("fuel_api_rad", fuelSearchRadius)
            .putInt("fuel_cache_min", fuelCacheIntervalMin.coerceAtLeast(1))
            .putInt("fuel_history_max_mb", fuelHistoryMaxMb.coerceAtLeast(1))
            .putBoolean("dbg_smart", debugSmartAnalysis)
            .putString("dbg_daily_km", debugDailyKmOverride)
            .apply()
        prefsVersion++
    }

    fun dailyKmOverrideValue(): Double? =
        debugDailyKmOverride.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }

    fun setSmartAnalysis(enabled: Boolean) {
        debugSmartAnalysis = enabled
        pref()
    }

    fun setDailyKmOverride(raw: String) {
        debugDailyKmOverride = raw.trim()
        pref()
    }

    fun activeReviewYear(car: Car, allEntries: List<Entry>): Int? =
        yearReviewTarget()
            ?: if (debugForceReview) {
                availableReviewYears(car, allEntries).firstOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)
            } else null

    fun calFactor(carId: String): Double =
        sp.getFloat("cal_f_$carId", 1f).toDouble().takeIf { it.isFinite() && it in CAL_FACTOR_RANGE } ?: 1.0

    fun calEntryId(carId: String): String = sp.getString("cal_e_$carId", "") ?: ""
    fun calReportedKm(carId: String): Double = sp.getFloat("cal_r_$carId", 0f).toDouble()
    fun calAt(carId: String): Long = sp.getLong("cal_t_$carId", 0L)

    fun lastVersionCode(): Int = sp.getInt("last_ver_code", -1)

    fun setLastVersionCode(code: Int) {
        sp.edit().putInt("last_ver_code", code).apply()
        prefsVersion++
    }

    fun needsOnboarding(): Boolean =
        !sp.getBoolean("onboarding_done", false) && cars.none { !it.del }

    fun completeOnboarding() {
        sp.edit().putBoolean("onboarding_done", true).apply()
        prefsVersion++
    }

    fun setCalibration(carId: String, entryId: String, factor: Double, reportedKm: Double) {
        val clamped = factor.coerceIn(CAL_FACTOR_RANGE)
        sp.edit()
            .putFloat("cal_f_$carId", clamped.toFloat())
            .putString("cal_e_$carId", entryId)
            .putFloat("cal_r_$carId", reportedKm.toFloat())
            .putLong("cal_t_$carId", System.currentTimeMillis())
            .apply()
        calVersion++
    }

    fun resetCalibration(carId: String) {
        sp.edit()
            .remove("cal_f_$carId")
            .remove("cal_e_$carId")
            .remove("cal_r_$carId")
            .remove("cal_t_$carId")
            .apply()
        calVersion++
    }

    /** Entfernt alle als gelöscht markierten Einträge und Autos endgültig aus dem lokalen Speicher. */
    fun purgeLocal(): Pair<Int, Int> {
        val removedCars = cars.count { it.del }
        val removedEntries = entries.count { it.del }
        if (removedCars > 0) cars.removeAll { it.del }
        if (removedEntries > 0) entries.removeAll { it.del }
        if (removedCars > 0 || removedEntries > 0) save()
        return removedCars to removedEntries
    }

    /** Entfernt alle als gelöscht markierten Datensätze des angemeldeten Nutzers endgültig auf dem Server. */
    suspend fun purgeServer(): Pair<Int, Int> = withContext(Dispatchers.IO) { api.purge() }

    /** Führt Purge (bei aktivem Sync zuerst Sync + Server-Purge) aus und liefert `(ok, meldung)`. */
    suspend fun purgeDeleted(): Pair<Boolean, String> {
        if (!canSync()) {
            val (lc, le) = purgeLocal()
            return true to "Lokal entfernt: $lc Autos, $le Einträge"
        }
        if (!syncNow()) return false to "Sync vor Purge fehlgeschlagen: $status"
        return try {
            val (sc, se) = purgeServer()
            val (lc, le) = purgeLocal()
            true to "Entfernt · Server: $sc Autos / $se Einträge · Lokal: $lc Autos / $le Einträge"
        } catch (e: Exception) {
            val msg = if (e.message == "HTTP 404") {
                "Server unterstützt /api/purge noch nicht (Backend aktualisieren)"
            } else {
                "Server-Purge fehlgeschlagen: ${e.message}"
            }
            false to msg
        }
    }

    fun stateJson(): JSONObject = encodeState(cars, entries)
    fun rawJson(): String = encodeState(cars, entries).toString(2)
    fun storageSizeBytes(): Long = if (file.exists()) file.length() else 0L

    fun reloadPrefs() {
        sel = sp.getString("sel", "") ?: ""
        useBackend = sp.getBoolean("be", false)
        url = sp.getString("url", "https://cracky.ddns.net/carfoo") ?: "https://cracky.ddns.net/carfoo"
        user = sp.getString("user", "") ?: ""
        token = sp.getString("tok", "") ?: ""
        useFuelApi = sp.getBoolean("fuel_api_on", false)
        fuelApiProvider = sp.getString("fuel_api_provider", PROVIDER_TANKERKOENIG) ?: PROVIDER_TANKERKOENIG
        fuelApiKey = sp.getString("fuel_api_key", "") ?: ""
        ocmApiKey = sp.getString("ocm_api_key", "") ?: ""
        fuelSearchRadius = sp.getInt("fuel_api_rad", 10)
        fuelCacheIntervalMin = sp.getInt("fuel_cache_min", 5).coerceAtLeast(1)
        fuelHistoryMaxMb = sp.getInt("fuel_history_max_mb", 5).coerceAtLeast(1)
        debugSmartAnalysis = sp.getBoolean("dbg_smart", false)
        debugDailyKmOverride = sp.getString("dbg_daily_km", "") ?: ""
        calVersion++
    }

    fun importState(j: JSONObject) {
        val nextCars = mutableListOf<Car>()
        val nextEntries = mutableListOf<Entry>()
        val carsArr = j.optJSONArray("cars") ?: JSONArray()
        val entriesArr = j.optJSONArray("entries") ?: JSONArray()
        for (i in 0 until carsArr.length()) nextCars.add(carsArr.getJSONObject(i).car())
        for (i in 0 until entriesArr.length()) nextEntries.add(entriesArr.getJSONObject(i).entry())
        cars.clear()
        cars.addAll(nextCars)
        entries.clear()
        entries.addAll(nextEntries)
        save()
    }

    @Synchronized
    fun save() {
        file.writeText(encodeState(cars, entries).toString())
    }

    fun upsert(c: Car) {
        val next = c.copy(upd = System.currentTimeMillis())
        val idx = cars.indexOfFirst { it.id == c.id }
        if (idx >= 0) cars[idx] = next else cars.add(next)
        save()
    }

    fun upsert(e: Entry) {
        val next = e.copy(upd = System.currentTimeMillis())
        val idx = entries.indexOfFirst { it.id == e.id }
        if (idx >= 0) entries[idx] = next else entries.add(next)
        save()
    }

    fun login(pw: String) {
        token = api.login(user, pw)
        pref()
    }

    fun sync() {
        val r = api.sync(cars, entries)
        mergeByUpd(cars, r.getJSONArray("cars"), { it.car() }, { it.id }, { it.upd })
        mergeByUpd(entries, r.getJSONArray("entries"), { it.entry() }, { it.id }, { it.upd })
        save()
        lastSyncAt = System.currentTimeMillis()
    }

    /** Sync im IO-Thread; true bei Erfolg */
    suspend fun syncNow(): Boolean = withContext(Dispatchers.IO) {
        if (running.getAndIncrement() == 0) syncing = true
        try {
            sync()
            status = "Synchronisiert"
            true
        } catch (e: Exception) {
            status = "Sync-Fehler: ${e.message}"
            false
        } finally {
            if (running.decrementAndGet() == 0) syncing = false
        }
    }

    /** Testet Erreichbarkeit des Servers (GET auf Basis-URL) und gibt Status + Latenz zurück. */
    suspend fun pingServer(): String = withContext(Dispatchers.IO) { api.ping() }

    fun canSync() = useBackend && token.isNotEmpty()

    fun fuelApiKeyFor(provider: String = fuelApiProvider): String =
        if (provider == PROVIDER_OPENCHARGEMAP) ocmApiKey else fuelApiKey

    fun setFuelApiKeyFor(provider: String, key: String) {
        val trimmed = key.trim()
        if (provider == PROVIDER_OPENCHARGEMAP) {
            ocmApiKey = trimmed
        } else {
            fuelApiKey = trimmed
        }
        pref()
    }

    fun syncProviderForCar(car: Car?) {
        val target = defaultFuelProviderFor(car)
        if (fuelApiProvider != target) {
            fuelApiProvider = target
            pref()
        }
    }

    fun canUseFuelApi() = useFuelApi && fuelApiKeyFor(fuelApiProvider).isNotBlank()

    fun canUseFuelApiFor(car: Car?): Boolean {
        val provider = car?.let(::defaultFuelProviderFor) ?: fuelApiProvider
        return useFuelApi && fuelApiKeyFor(provider).isNotBlank()
    }

    fun favoriteStationsFor(provider: String): List<FuelStation> =
        favoriteStations.filter { it.provider == provider }

    fun isFavorite(stationId: String): Boolean = favoriteStations.any { it.id == stationId }

    fun toggleFavorite(station: FuelStation) {
        val idx = favoriteStations.indexOfFirst { it.id == station.id }
        if (idx >= 0) {
            favoriteStations.removeAt(idx)
        } else {
            favoriteStations.add(station)
            recordSnapshot(
                station.id,
                PriceSnapshot(station.updatedAt, station.e5, station.e10, station.diesel, station.isOpen),
                persist = false
            )
        }
        saveStationsData()
    }

    fun historyFor(stationId: String): List<PriceSnapshot> = stationHistory[stationId].orEmpty()

    private fun recordSnapshot(stationId: String, snap: PriceSnapshot, persist: Boolean = true) {
        if (snap.e5 == null && snap.e10 == null && snap.diesel == null) return
        val current = stationHistory[stationId].orEmpty()
        val last = current.lastOrNull()
        val changed = last == null || last.e5 != snap.e5 || last.e10 != snap.e10 || last.diesel != snap.diesel || last.isOpen != snap.isOpen
        val enoughTime = last == null || (snap.ts - last.ts) >= fuelCacheMs()
        if (!changed && !enoughTime) return
        val next = (current + snap).takeLast(200)
        stationHistory[stationId] = next
        if (persist) saveStationsData()
    }

    private fun applyStationUpdate(station: FuelStation) {
        val favIdx = favoriteStations.indexOfFirst { it.id == station.id }
        if (favIdx >= 0) favoriteStations[favIdx] = station
        recordSnapshot(
            station.id,
            PriceSnapshot(station.updatedAt, station.e5, station.e10, station.diesel, station.isOpen),
            persist = false
        )
    }

    suspend fun testFuelApi(provider: String = fuelApiProvider): String = withContext(Dispatchers.IO) {
        if (provider == PROVIDER_OPENCHARGEMAP) ocmClient.testConnection()
        else fuelClient.testConnection()
    }

    private fun nearbyKey(provider: String, lat: Double, lng: Double, radiusKm: Int): String =
        "$provider:${String.format(java.util.Locale.US, "%.2f", lat)},${String.format(java.util.Locale.US, "%.2f", lng)},$radiusKm"

    fun fuelCacheMs(): Long = fuelCacheIntervalMin.coerceAtLeast(1) * 60_000L

    fun setFuelCacheInterval(minutes: Int) {
        fuelCacheIntervalMin = minutes.coerceAtLeast(1)
        pref()
    }

    fun setFuelHistoryLimitMb(mb: Int) {
        fuelHistoryMaxMb = mb.coerceAtLeast(1)
        pref()
        saveStationsData()
    }

    private fun buildHistoryJson(): JSONObject {
        val hist = JSONObject()
        stationHistory.forEach { (id, snaps) ->
            val arr = JSONArray()
            snaps.forEach { p ->
                arr.put(
                    JSONObject()
                        .put("ts", p.ts)
                        .put("isOpen", p.isOpen)
                        .apply {
                            p.e5?.let { put("e5", it) }
                            p.e10?.let { put("e10", it) }
                            p.diesel?.let { put("diesel", it) }
                        }
                )
            }
            hist.put(id, arr)
        }
        return hist
    }

    private fun trimHistoryToLimit(): JSONObject {
        val maxBytes = fuelHistoryMaxMb.coerceAtLeast(1).toLong() * 1024L * 1024L
        var hist = buildHistoryJson()
        var size = hist.toString().toByteArray(Charsets.UTF_8).size.toLong()
        while (size > maxBytes && stationHistory.isNotEmpty()) {
            val oldestEntry = stationHistory.entries
                .filter { it.value.isNotEmpty() }
                .minByOrNull { it.value.first().ts } ?: break
            val list = oldestEntry.value
            val dropCount = (list.size / 10).coerceAtLeast(1)
            val remaining = list.drop(dropCount)
            if (remaining.isEmpty()) stationHistory.remove(oldestEntry.key)
            else stationHistory[oldestEntry.key] = remaining
            hist = buildHistoryJson()
            size = hist.toString().toByteArray(Charsets.UTF_8).size.toLong()
        }
        return hist
    }

    fun fuelHistoryStats(): Pair<Int, Long> {
        val count = stationHistory.values.sumOf { it.size }
        val bytes = buildHistoryJson().toString().toByteArray(Charsets.UTF_8).size.toLong()
        return count to bytes
    }

    fun exportFuelHistoryJson(): String {
        val favs = JSONArray()
        favoriteStations.forEach { favs.put(encodeStation(it)) }
        return JSONObject()
            .put("exportedAt", System.currentTimeMillis())
            .put("favorites", favs)
            .put("history", buildHistoryJson())
            .toString(2)
    }

    fun clearFuelHistory(): Int {
        val removed = stationHistory.values.sumOf { it.size }
        stationHistory.clear()
        saveStationsData()
        return removed
    }

    fun fuelCacheRemainingSec(updatedAt: Long): Int {
        val left = fuelCacheMs() - (System.currentTimeMillis() - updatedAt)
        return if (left > 0L) ((left + 999L) / 1000L).toInt() else 0
    }

    suspend fun fetchNearbyStations(
        lat: Double,
        lng: Double,
        radiusKm: Int,
        bypassCache: Boolean = false,
        provider: String = fuelApiProvider
    ): FuelFetchResult<List<FuelStation>> = withContext(Dispatchers.IO) {
        val key = nearbyKey(provider, lat, lng, radiusKm)
        val now = System.currentTimeMillis()
        val cached = nearbyCacheByProvider[provider]
        if (!bypassCache && cached != null && cached.list.isNotEmpty() && cached.key == key && (now - cached.updatedAt) < fuelCacheMs()) {
            return@withContext FuelFetchResult(cached.list, true, cached.updatedAt)
        }
        val list = if (provider == PROVIDER_OPENCHARGEMAP) {
            ocmClient.fetchNearby(lat, lng, radiusKm)
        } else {
            fuelClient.fetchNearby(lat, lng, radiusKm, sortByDist = true)
        }
        val ts = System.currentTimeMillis()
        nearbyCacheByProvider[provider] = NearbyCacheEntry(key, ts, list)
        withContext(Dispatchers.Main) {
            list.forEach { applyStationUpdate(it) }
            saveStationsData()
        }
        FuelFetchResult(list, false, ts)
    }

    suspend fun refreshFavoritesPrices(provider: String = fuelApiProvider): FuelFetchResult<List<FuelStation>> = withContext(Dispatchers.IO) {
        val matchingFavs = favoriteStations.filter { it.provider == provider }
        val ids = matchingFavs.map { it.id }
        val lastAt = if (provider == PROVIDER_OPENCHARGEMAP) ocmFavoritesLastFetchAt else favoritesLastFetchAt
        if (ids.isEmpty()) return@withContext FuelFetchResult(emptyList(), true, lastAt)
        val now = System.currentTimeMillis()
        if (lastAt > 0L && (now - lastAt) < fuelCacheMs()) {
            return@withContext FuelFetchResult(matchingFavs, true, lastAt)
        }
        if (provider == PROVIDER_OPENCHARGEMAP) {
            val existingMap = matchingFavs.associateBy { it.id }
            val updated = ocmClient.fetchByIds(ids, existingMap)
            val ts = System.currentTimeMillis()
            ocmFavoritesLastFetchAt = ts
            withContext(Dispatchers.Main) {
                updated.forEach { applyStationUpdate(it) }
                saveStationsData()
                FuelFetchResult(favoriteStationsFor(provider), false, ts)
            }
        } else {
            val snaps = fuelClient.fetchPrices(ids)
            val ts = System.currentTimeMillis()
            favoritesLastFetchAt = ts
            withContext(Dispatchers.Main) {
                for (i in favoriteStations.indices) {
                    val stn = favoriteStations[i]
                    if (stn.provider != PROVIDER_TANKERKOENIG) continue
                    val snap = snaps[stn.id] ?: continue
                    favoriteStations[i] = stn.copy(
                        e5 = snap.e5,
                        e10 = snap.e10,
                        diesel = snap.diesel,
                        isOpen = snap.isOpen,
                        updatedAt = snap.ts
                    )
                    recordSnapshot(stn.id, snap, persist = false)
                }
                saveStationsData()
                FuelFetchResult(favoriteStationsFor(provider), false, ts)
            }
        }
    }

    suspend fun fetchStationDetail(station: FuelStation): FuelFetchResult<FuelStation> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cachedAt = detailCacheAt[station.id] ?: 0L
        val cached = detailCache[station.id]
        if (cached != null && (now - cachedAt) < fuelCacheMs()) {
            return@withContext FuelFetchResult(cached, true, cachedAt)
        }
        val detailed = if (station.isChargingStation()) {
            ocmClient.fetchDetail(station.id, station)
        } else {
            fuelClient.fetchDetail(station.id, station)
        }
        val ts = System.currentTimeMillis()
        detailCache[station.id] = detailed
        detailCacheAt[station.id] = ts
        withContext(Dispatchers.Main) {
            applyStationUpdate(detailed)
            saveStationsData()
        }
        FuelFetchResult(detailed, false, ts)
    }

    private fun decodeStation(o: JSONObject): FuelStation {
        val openTimes = o.optJSONArray("openingTimes")?.let { arr ->
            List(arr.length()) { idx -> arr.optString(idx) }
        } ?: emptyList()
        return FuelStation(
            id = o.optString("id"),
            name = o.optString("name"),
            brand = o.optString("brand"),
            street = o.optString("street"),
            houseNumber = o.optString("houseNumber"),
            postCode = o.optString("postCode"),
            place = o.optString("place"),
            lat = o.optDouble("lat", 0.0),
            lng = o.optDouble("lng", 0.0),
            distKm = if (o.has("distKm") && !o.isNull("distKm")) o.optDouble("distKm") else null,
            isOpen = o.optBoolean("isOpen", false),
            e5 = if (o.has("e5") && !o.isNull("e5")) o.optDouble("e5") else null,
            e10 = if (o.has("e10") && !o.isNull("e10")) o.optDouble("e10") else null,
            diesel = if (o.has("diesel") && !o.isNull("diesel")) o.optDouble("diesel") else null,
            wholeDay = if (o.has("wholeDay") && !o.isNull("wholeDay")) o.optBoolean("wholeDay") else null,
            openingTimes = openTimes,
            updatedAt = o.optLong("updatedAt", 0L),
            provider = o.optString("provider", PROVIDER_TANKERKOENIG).ifBlank { PROVIDER_TANKERKOENIG },
            usageCost = o.optString("usageCost"),
            maxPowerKw = if (o.has("maxPowerKw") && !o.isNull("maxPowerKw")) o.optDouble("maxPowerKw") else null,
            numPoints = if (o.has("numPoints") && !o.isNull("numPoints")) o.optInt("numPoints") else null,
            connectionsSummary = o.optString("connectionsSummary"),
            operatorName = o.optString("operatorName"),
            statusText = o.optString("statusText"),
            accessComments = o.optString("accessComments")
        )
    }

    private fun encodeStation(s: FuelStation): JSONObject = JSONObject()
        .put("id", s.id)
        .put("name", s.name)
        .put("brand", s.brand)
        .put("street", s.street)
        .put("houseNumber", s.houseNumber)
        .put("postCode", s.postCode)
        .put("place", s.place)
        .put("lat", s.lat)
        .put("lng", s.lng)
        .apply {
            s.distKm?.let { put("distKm", it) }
            s.e5?.let { put("e5", it) }
            s.e10?.let { put("e10", it) }
            s.diesel?.let { put("diesel", it) }
            s.wholeDay?.let { put("wholeDay", it) }
            s.maxPowerKw?.let { put("maxPowerKw", it) }
            s.numPoints?.let { put("numPoints", it) }
        }
        .put("isOpen", s.isOpen)
        .put("openingTimes", JSONArray(s.openingTimes))
        .put("updatedAt", s.updatedAt)
        .put("provider", s.provider)
        .put("usageCost", s.usageCost)
        .put("connectionsSummary", s.connectionsSummary)
        .put("operatorName", s.operatorName)
        .put("statusText", s.statusText)
        .put("accessComments", s.accessComments)

    private fun loadStationsData() {
        if (!stationsFile.exists()) return
        runCatching {
            val root = JSONObject(stationsFile.readText())
            val favs = root.optJSONArray("favorites") ?: JSONArray()
            for (i in 0 until favs.length()) {
                favoriteStations.add(decodeStation(favs.getJSONObject(i)))
            }
            favoritesLastFetchAt = root.optLong("favoritesLastFetchAt", 0L)
            ocmFavoritesLastFetchAt = root.optLong("ocmFavoritesLastFetchAt", 0L)
            val nearbyByProvider = root.optJSONObject("nearbyCacheByProvider")
            if (nearbyByProvider != null) {
                val pKeys = nearbyByProvider.keys()
                while (pKeys.hasNext()) {
                    val p = pKeys.next()
                    val o = nearbyByProvider.optJSONObject(p) ?: continue
                    val arr = o.optJSONArray("list") ?: continue
                    val list = List(arr.length()) { i -> decodeStation(arr.getJSONObject(i)) }
                    if (list.isNotEmpty()) {
                        nearbyCacheByProvider[p] = NearbyCacheEntry(
                            key = o.optString("key", ""),
                            updatedAt = o.optLong("updatedAt", 0L),
                            list = list
                        )
                    }
                }
            } else {
                val legacyKey = root.optString("nearbyCacheKey", "")
                val legacyAt = root.optLong("nearbyCacheAt", 0L)
                val cachedNearby = root.optJSONArray("nearbyCache") ?: JSONArray()
                if (legacyKey.isNotEmpty() && cachedNearby.length() > 0) {
                    val legacyProvider = legacyKey.substringBefore("|", PROVIDER_TANKERKOENIG)
                    nearbyCacheByProvider[legacyProvider] = NearbyCacheEntry(
                        key = legacyKey,
                        updatedAt = legacyAt,
                        list = List(cachedNearby.length()) { i -> decodeStation(cachedNearby.getJSONObject(i)) }
                    )
                }
            }
            val hist = root.optJSONObject("history") ?: JSONObject()
            val keys = hist.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val arr = hist.optJSONArray(id) ?: continue
                val list = MutableList(arr.length()) { idx ->
                    val o = arr.getJSONObject(idx)
                    PriceSnapshot(
                        ts = o.optLong("ts", 0L),
                        e5 = if (o.has("e5") && !o.isNull("e5")) o.optDouble("e5") else null,
                        e10 = if (o.has("e10") && !o.isNull("e10")) o.optDouble("e10") else null,
                        diesel = if (o.has("diesel") && !o.isNull("diesel")) o.optDouble("diesel") else null,
                        isOpen = o.optBoolean("isOpen", false)
                    )
                }
                if (list.isNotEmpty()) stationHistory[id] = list
            }
        }
    }

    @Synchronized
    private fun saveStationsData() {
        runCatching {
            val favs = JSONArray()
            favoriteStations.forEach { favs.put(encodeStation(it)) }
            val nearbyByProvider = JSONObject()
            nearbyCacheByProvider.forEach { (p, entry) ->
                val arr = JSONArray()
                entry.list.forEach { arr.put(encodeStation(it)) }
                nearbyByProvider.put(
                    p,
                    JSONObject()
                        .put("key", entry.key)
                        .put("updatedAt", entry.updatedAt)
                        .put("list", arr)
                )
            }
            val hist = trimHistoryToLimit()
            stationsFile.writeText(
                JSONObject()
                    .put("favorites", favs)
                    .put("favoritesLastFetchAt", favoritesLastFetchAt)
                    .put("ocmFavoritesLastFetchAt", ocmFavoritesLastFetchAt)
                    .put("nearbyCacheByProvider", nearbyByProvider)
                    .put("history", hist)
                    .toString()
            )
        }
    }

    fun trySync(sc: CoroutineScope) {
        if (canSync()) sc.launch { syncNow() }
    }
}

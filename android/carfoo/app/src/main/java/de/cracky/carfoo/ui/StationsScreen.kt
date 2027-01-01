@file:OptIn(ExperimentalMaterial3Api::class)
package de.cracky.carfoo

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private fun hasLocationPermission(ctx: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    return fine || coarse
}

@SuppressLint("MissingPermission")
private fun readLastKnownLocation(ctx: Context): Location? {
    if (!hasLocationPermission(ctx)) return null
    val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
    return providers.mapNotNull { p ->
        runCatching { lm.getLastKnownLocation(p) }.getOrNull()
    }.maxByOrNull { it.time }
}

private fun formatDateTimeShort(ts: Long): String =
    SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY).format(Date(ts))

@Composable
fun StationsScreen(
    st: Store,
    car: Car?,
    refreshTrigger: Int = 0,
    onLoadingChange: (Boolean) -> Unit = {},
    onRefreshDone: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val activeProvider = st.fuelApiProvider
    val isChargingMode = activeProvider == PROVIDER_OPENCHARGEMAP
    val preferredKey = if (isChargingMode) null else car?.let(::carFuelKey)
    val providerFavorites = st.favoriteStationsFor(activeProvider)
    var showFavorites by remember { mutableStateOf(false) }
    var sortByPrice by remember(isChargingMode) { mutableStateOf(isChargingMode || preferredKey != null) }
    var radiusKm by remember(st.fuelSearchRadius) { mutableIntStateOf(st.fuelSearchRadius) }
    var coords by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var placeLabel by remember { mutableStateOf("") }
    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    var nearby by remember { mutableStateOf<List<FuelStation>>(emptyList()) }
    var nearbyUpdatedAt by remember { mutableStateOf(0L) }
    var favUpdatedAt by remember { mutableStateOf(0L) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }
    var permissionDenied by remember { mutableStateOf(false) }
    var selectedStation by remember { mutableStateOf<FuelStation?>(null) }
    var nearbyJob by remember { mutableStateOf<Job?>(null) }
    var nearbyRequestSeq by remember { mutableIntStateOf(0) }

    LaunchedEffect(loading) {
        onLoadingChange(loading)
    }
    DisposableEffect(Unit) {
        onDispose {
            onLoadingChange(false)
            onRefreshDone()
        }
    }

    fun cacheWaitText(updatedAt: Long): String {
        val sec = st.fuelCacheRemainingSec(updatedAt)
        val m = sec / 60
        val s = sec % 60
        return if (m > 0) "${m}m ${s}s" else "${s}s"
    }

    fun loadNearby(lat: Double, lng: Double, rad: Int, bypassCache: Boolean = false, notifyCache: Boolean = false) {
        val requestProvider = activeProvider
        val seq = ++nearbyRequestSeq
        nearbyJob?.cancel()
        loading = true
        errorMsg = ""
        nearbyJob = scope.launch {
            try {
                val res = st.fetchNearbyStations(lat, lng, rad, bypassCache = bypassCache, provider = requestProvider)
                if (seq != nearbyRequestSeq || requestProvider != activeProvider) return@launch
                nearby = res.data
                nearbyUpdatedAt = res.updatedAt
                if (res.fromCache && notifyCache) {
                    Toast.makeText(ctx, "Nächster Abruf in ${cacheWaitText(res.updatedAt)}", Toast.LENGTH_SHORT).show()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (seq == nearbyRequestSeq) {
                    errorMsg = e.message ?: "Fehler beim Laden"
                }
            } finally {
                if (seq == nearbyRequestSeq) {
                    loading = false
                    onRefreshDone()
                }
            }
        }
    }

    fun loadFavorites(notifyCache: Boolean = false) {
        if (st.favoriteStationsFor(activeProvider).isEmpty()) {
            onRefreshDone()
            return
        }
        loading = true
        errorMsg = ""
        scope.launch {
            try {
                val res = st.refreshFavoritesPrices(provider = activeProvider)
                favUpdatedAt = res.updatedAt
                if (res.fromCache && notifyCache) {
                    Toast.makeText(ctx, "Nächster Abruf in ${cacheWaitText(res.updatedAt)}", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                errorMsg = e.message ?: "Fehler beim Aktualisieren"
            } finally {
                loading = false
                onRefreshDone()
            }
        }
    }

    fun useCurrentGps() {
        val loc = readLastKnownLocation(ctx)
        if (loc != null) {
            placeLabel = ""
            coords = loc.latitude to loc.longitude
            loadNearby(loc.latitude, loc.longitude, radiusKm)
        } else {
            errorMsg = "Kein GPS-Standort gefunden. Ort oder PLZ eingeben."
            searchExpanded = true
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        val granted = res[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            res[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        permissionDenied = !granted
        if (granted) {
            useCurrentGps()
        } else {
            searchExpanded = true
        }
    }

    fun triggerRefresh(notifyCache: Boolean = true) {
        if (showFavorites) {
            if (st.favoriteStationsFor(activeProvider).isEmpty()) {
                onRefreshDone()
            } else {
                loadFavorites(notifyCache = notifyCache)
            }
        } else {
            val c = coords
            if (c != null) {
                loadNearby(c.first, c.second, radiusKm, bypassCache = false, notifyCache = notifyCache)
            } else if (hasLocationPermission(ctx)) {
                val loc = readLastKnownLocation(ctx)
                if (loc != null) {
                    placeLabel = ""
                    coords = loc.latitude to loc.longitude
                    loadNearby(loc.latitude, loc.longitude, radiusKm, bypassCache = false, notifyCache = notifyCache)
                } else {
                    errorMsg = "Kein GPS-Standort gefunden. Ort oder PLZ eingeben."
                    searchExpanded = true
                    onRefreshDone()
                }
            } else {
                permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                onRefreshDone()
            }
        }
    }

    var lastRefreshTrigger by remember { mutableIntStateOf(refreshTrigger) }
    LaunchedEffect(refreshTrigger) {
        if (refreshTrigger != lastRefreshTrigger) {
            lastRefreshTrigger = refreshTrigger
            triggerRefresh(notifyCache = true)
        }
    }

    LaunchedEffect(activeProvider) {
        nearbyRequestSeq++
        nearbyJob?.cancel()
        nearbyJob = null
        loading = false
        nearby = emptyList()
        nearbyUpdatedAt = 0L
        val currentCoords = coords
        if (currentCoords != null) {
            loadNearby(currentCoords.first, currentCoords.second, radiusKm)
        } else if (hasLocationPermission(ctx)) {
            val loc = readLastKnownLocation(ctx)
            if (loc != null) {
                coords = loc.latitude to loc.longitude
                loadNearby(loc.latitude, loc.longitude, radiusKm)
            }
        } else {
            permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        if (st.favoriteStationsFor(activeProvider).isNotEmpty()) {
            runCatching { st.refreshFavoritesPrices(provider = activeProvider) }
        }
    }

    val displayedNearby = remember(nearby, activeProvider, sortByPrice, preferredKey, isChargingMode) {
        val matching = nearby.filter { it.provider == activeProvider }
        if (isChargingMode && sortByPrice) {
            matching.sortedWith(
                compareBy<FuelStation>(
                    { !it.isOpen },
                    { -(it.maxPowerKw ?: -1.0) },
                    { it.distKm ?: Double.MAX_VALUE }
                )
            )
        } else if (sortByPrice && preferredKey != null) {
            matching.sortedWith(
                compareBy<FuelStation>(
                    { !it.isOpen },
                    { it.priceFor(preferredKey) ?: Double.MAX_VALUE },
                    { it.distKm ?: Double.MAX_VALUE }
                )
            )
        } else {
            matching.sortedBy { it.distKm ?: Double.MAX_VALUE }
        }
    }

    val list = if (showFavorites) providerFavorites else displayedNearby

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !showFavorites,
                        onClick = { view.hap(); showFavorites = false },
                        label = { Text("Umgebung") },
                        leadingIcon = { Icon(Icons.Default.LocationOn, null, Modifier.size(18.dp)) }
                    )
                    FilterChip(
                        selected = showFavorites,
                        onClick = {
                            view.hap()
                            showFavorites = true
                            loadFavorites()
                        },
                        label = { Text("Favoriten (${providerFavorites.size})") },
                        leadingIcon = { Icon(Icons.Default.Star, null, Modifier.size(18.dp)) }
                    )
                    Spacer(Modifier.weight(1f))
                    if (!showFavorites) {
                        IconButton({ view.hap(); searchExpanded = !searchExpanded }) {
                            Icon(Icons.Default.Search, "Ort suchen")
                        }
                    }
                }

                AnimatedVisibility(!showFavorites && searchExpanded) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier.weight(1f),
                            label = { Text("PLZ oder Ort") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp)
                        )
                        Button(
                            onClick = {
                                view.hap()
                                if (searchQuery.isBlank()) return@Button
                                loading = true
                                errorMsg = ""
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) { runCatching { geocodePlace(searchQuery) }.getOrNull() }
                                    if (res != null) {
                                        placeLabel = searchQuery.trim()
                                        coords = res
                                        searchExpanded = false
                                        loadNearby(res.first, res.second, radiusKm, bypassCache = true)
                                    } else {
                                        loading = false
                                        errorMsg = "Ort nicht gefunden"
                                    }
                                }
                            },
                            modifier = Modifier.height(56.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Search, "Suchen")
                        }
                    }
                }

                if (!showFavorites) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item {
                            FilterChip(
                                selected = sortByPrice,
                                onClick = { view.hap(); sortByPrice = true },
                                label = { Text(if (isChargingMode) "Leistung" else "Preis") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = !sortByPrice,
                                onClick = { view.hap(); sortByPrice = false },
                                label = { Text("Entfernung") }
                            )
                        }
                        items(listOf(2, 5, 10, 15, 25)) { r ->
                            FilterChip(
                                selected = radiusKm == r,
                                onClick = {
                                    view.hap()
                                    radiusKm = r
                                    coords?.let { loadNearby(it.first, it.second, r) }
                                },
                                label = { Text("$r km") }
                            )
                        }
                    }
                    if (placeLabel.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Suche bei: $placeLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            if (hasLocationPermission(ctx)) {
                                IconButton({ view.hap(); useCurrentGps() }, Modifier.size(32.dp)) {
                                    Icon(Icons.Default.MyLocation, "GPS nutzen", Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
                val activeUpdatedAt = if (showFavorites) favUpdatedAt else nearbyUpdatedAt
                if (activeUpdatedAt > 0L) {
                    Text(
                        "Stand: ${formatDateTimeShort(activeUpdatedAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (errorMsg.isNotBlank()) {
            item(key = "error") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        errorMsg,
                        modifier = Modifier.padding(14.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        if (!showFavorites && permissionDenied && coords == null && !loading) {
            item(key = "perm") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (isChargingMode) "Standort wird für umliegende Ladestationen benötigt"
                            else "Standort wird für umliegende Tankstellen benötigt",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            "Du kannst den Standort freigeben oder oben per PLZ/Ort suchen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton({
                            permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        }) {
                            Icon(Icons.Default.MyLocation, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Standort freigeben")
                        }
                    }
                }
            }
        }

        if (!loading && list.isEmpty() && errorMsg.isBlank()) {
            item(key = "empty") {
                Text(
                    if (showFavorites) {
                        if (isChargingMode) "Noch keine Favoriten gespeichert. Tippe auf den Stern bei einer Ladestation."
                        else "Noch keine Favoriten gespeichert. Tippe auf den Stern bei einer Tankstelle."
                    } else if (coords == null) "Warte auf Standort oder suche oben nach einer PLZ."
                    else {
                        if (isChargingMode) "Keine Ladestationen im Umkreis gefunden."
                        else "Keine Tankstellen im Umkreis gefunden."
                    },
                    modifier = Modifier.padding(vertical = 24.dp, horizontal = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(list, key = { it.id }) { station ->
            StationCard(
                station = station,
                car = car,
                isFavorite = st.isFavorite(station.id),
                historyCount = st.historyFor(station.id).size,
                onToggleFavorite = {
                    view.hap(1)
                    st.toggleFavorite(station)
                },
                onClick = {
                    view.hap()
                    selectedStation = station
                }
            )
        }

        item(key = "footer") {
            Text(
                if (isChargingMode) "Daten: OpenChargeMap (openchargemap.org)"
                else "Daten: Tankerkönig / MTS-K",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp)
            )
        }
    }

    selectedStation?.let { initial ->
        val fresh = st.favoriteStations.find { it.id == initial.id }
            ?: nearby.find { it.id == initial.id }
            ?: initial
        StationDetailSheet(
            st = st,
            station = fresh,
            car = car,
            onDismiss = { selectedStation = null },
            onOpenMaps = {
                val uri = Uri.parse("geo:${fresh.lat},${fresh.lng}?q=${Uri.encode("${fresh.displayName()}, ${fresh.address()}")}")
                val intent = Intent(Intent.ACTION_VIEW, uri)
                runCatching { ctx.startActivity(intent) }.onFailure {
                    Toast.makeText(ctx, "Keine Karten-App gefunden", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
}

@Composable
private fun StationCard(
    station: FuelStation,
    car: Car?,
    isFavorite: Boolean,
    historyCount: Int,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val preferredKey = car?.let(::carFuelKey)
    val otherKeys = listOf("e5", "e10", "diesel").filter { it != preferredKey }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (station.isOpen) Color(0xFF2E7D32) else cs.error)
                        )
                        Text(
                            station.displayName(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val meta = buildList {
                        station.distKm?.let { add("${f(it, 1)} km") }
                        if (station.isChargingStation()) {
                            add(station.statusText.ifBlank { if (station.isOpen) "Betriebsbereit" else "Status unbekannt" })
                            if (station.operatorName.isNotBlank() && station.operatorName != station.displayName()) {
                                add(station.operatorName)
                            }
                        } else {
                            add(if (station.isOpen) "Geöffnet" else "Geschlossen")
                            if (historyCount > 1) add("$historyCount Verlaufswerte")
                        }
                    }.joinToString(" · ")
                    Text(
                        meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                    val addr = station.address()
                    if (addr.isNotBlank()) {
                        Text(
                            addr,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onToggleFavorite) {
                    Icon(
                        if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                        if (isFavorite) "Aus Favoriten entfernen" else "Als Favorit speichern",
                        tint = if (isFavorite) OR else cs.onSurfaceVariant
                    )
                }
            }

            if (station.isChargingStation()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = cs.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                station.usageCost.ifBlank { "Preis nicht angegeben" },
                                style = MaterialTheme.typography.titleSmall,
                                color = cs.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            station.numPoints?.let { pts ->
                                Text(
                                    if (pts == 1) "1 Ladepunkt" else "$pts Ladepunkte",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onPrimaryContainer.copy(alpha = 0.85f)
                                )
                            }
                        }
                        station.maxPowerKw?.let { kw ->
                            Text(
                                "${f(kw, if (kw % 1.0 == 0.0) 0 else 1)} kW",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.onPrimaryContainer
                            )
                        }
                    }
                }
                if (station.connectionsSummary.isNotBlank()) {
                    Text(
                        station.connectionsSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                if (preferredKey != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                car.fuel,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.titleSmall,
                                color = cs.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                formatFuelPrice(station.priceFor(preferredKey)),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.onPrimaryContainer
                            )
                        }
                    }
                } else if (car != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "${car.fuel} nicht über Tankerkönig verfügbar",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    otherKeys.forEach { key ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cs.surfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    fuelKeyShort(key),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                                Text(
                                    formatFuelPrice(station.priceFor(key)),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StationDetailSheet(
    st: Store,
    station: FuelStation,
    car: Car?,
    onDismiss: () -> Unit,
    onOpenMaps: () -> Unit
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var current by remember(station.id) { mutableStateOf(station) }
    var refreshing by remember { mutableStateOf(false) }

    val preferredKey = car?.let(::carFuelKey)
    var chartFuelKey by remember(station.id) { mutableStateOf(preferredKey ?: "e5") }

    LaunchedEffect(station.id) {
        refreshing = true
        runCatching { current = st.fetchStationDetail(station).data }
        refreshing = false
    }

    val ctx = LocalContext.current
    val isFav = st.isFavorite(current.id)
    val history = st.historyFor(current.id)
    val points = history.mapNotNull { snap -> snap.priceFor(chartFuelKey)?.let { snap.ts to it } }
    val cs = MaterialTheme.colorScheme

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (current.isChargingStation()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Ladepunkt-Infos",
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                            Text(
                                current.usageCost.ifBlank { "Preis nicht angegeben" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = cs.onPrimaryContainer
                            )
                            current.numPoints?.let { pts ->
                                Text(
                                    if (pts == 1) "1 Ladepunkt" else "$pts Ladepunkte",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onPrimaryContainer.copy(alpha = 0.85f)
                                )
                            }
                        }
                        current.maxPowerKw?.let { kw ->
                            Text(
                                "${f(kw, if (kw % 1.0 == 0.0) 0 else 1)} kW",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = cs.onPrimaryContainer
                            )
                        }
                    }
                }
            } else if (preferredKey != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Ausgewählter Kraftstoff · ${car.name}",
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                            Text(
                                car.fuel,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = cs.onPrimaryContainer
                            )
                        }
                        Text(
                            formatFuelPrice(current.priceFor(preferredKey)),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = cs.onPrimaryContainer
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(current.displayName(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (current.name.isNotBlank() && current.name != current.brand) {
                        Text(current.name, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    if (current.address().isNotBlank()) {
                        Text(current.address(), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    }
                    val statusText = buildList {
                        if (current.isChargingStation()) {
                            add(current.statusText.ifBlank { if (current.isOpen) "Betriebsbereit" else "Status unbekannt" })
                        } else {
                            add(if (current.isOpen) "Geöffnet" else "Geschlossen")
                        }
                        current.distKm?.let { add("${f(it, 1)} km") }
                        if (current.updatedAt > 0) add("Stand ${formatDateTimeShort(current.updatedAt)}")
                    }.joinToString(" · ")
                    Text(statusText, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                IconButton({
                    view.hap(1)
                    st.toggleFavorite(current)
                }) {
                    Icon(
                        if (isFav) Icons.Default.Star else Icons.Default.StarBorder,
                        if (isFav) "Aus Favoriten entfernen" else "Als Favorit speichern",
                        tint = if (isFav) OR else cs.onSurfaceVariant
                    )
                }
            }

            if (current.isChargingStation()) {
                if (current.operatorName.isNotBlank()) {
                    Text("Betreiber", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(current.operatorName, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
                if (current.connectionsSummary.isNotBlank()) {
                    Text("Anschlüsse", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(current.connectionsSummary, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
                if (current.accessComments.isNotBlank()) {
                    Text("Zugang & Hinweise", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(current.accessComments, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            } else {
                Text("Alle Kraftstoffe", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("e5", "e10", "diesel").forEach { key ->
                        val isCarFuel = key == preferredKey
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isCarFuel) cs.primaryContainer else cs.surfaceVariant,
                            modifier = Modifier.weight(1f).clickable { view.hap(); chartFuelKey = key }
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    fuelKeyLabel(key),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isCarFuel) cs.onPrimaryContainer else cs.onSurfaceVariant
                                )
                                Text(
                                    formatFuelPrice(current.priceFor(key)),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isCarFuel) cs.onPrimaryContainer else cs.onSurface
                                )
                            }
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { view.hap(); onOpenMaps() },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Map, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Navigation")
                }
                OutlinedButton(
                    onClick = {
                        view.hap()
                        scope.launch {
                            refreshing = true
                            runCatching {
                                val res = st.fetchStationDetail(current)
                                current = res.data
                                if (res.fromCache) {
                                    val sec = st.fuelCacheRemainingSec(res.updatedAt)
                                    val m = sec / 60
                                    val s = sec % 60
                                    val wait = if (m > 0) "${m}m ${s}s" else "${s}s"
                                    Toast.makeText(ctx, "Nächster Abruf in $wait", Toast.LENGTH_SHORT).show()
                                }
                            }
                            refreshing = false
                        }
                    },
                    enabled = !refreshing,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (refreshing) "Lädt…" else "Aktualisieren")
                }
            }

            if (current.openingTimes.isNotEmpty() || current.wholeDay == true) {
                HorizontalDivider()
                Text("Öffnungszeiten", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (current.wholeDay == true) {
                    Text("Durchgehend geöffnet (24h)", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                } else {
                    current.openingTimes.forEach { t ->
                        Text(t, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
            }

            if (!current.isChargingStation()) {
                HorizontalDivider()
                Text("Preisverlauf", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("e5", "e10", "diesel").forEach { key ->
                        FilterChip(
                            selected = chartFuelKey == key,
                            onClick = { view.hap(); chartFuelKey = key },
                            label = { Text(fuelKeyShort(key)) }
                        )
                    }
                }

                if (points.isNotEmpty()) {
                    val minP = points.minOf { it.second }
                    val maxP = points.maxOf { it.second }
                    val avgP = points.map { it.second }.average()
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryChip("Min", formatFuelPrice(minP), Modifier.weight(1f))
                        SummaryChip("Ø", formatFuelPrice(avgP), Modifier.weight(1f))
                        SummaryChip("Max", formatFuelPrice(maxP), Modifier.weight(1f))
                    }
                    val changePoints = filterPriceChanges(points)
                    PriceLineChart(changePoints)
                    val recent = changePoints.reversed()
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        recent.take(20).forEachIndexed { idx, (ts, price) ->
                            val prev = recent.getOrNull(idx + 1)?.second
                            val diff = prev?.let { price - it }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    formatTimeOrDate(ts),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                if (diff != null && kotlin.math.abs(diff) >= 0.0005) {
                                    Text(
                                        (if (diff > 0) "+" else "") + f(diff, 3),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (diff > 0) RED else Color(0xFF2E7D32),
                                        modifier = Modifier.padding(end = 10.dp)
                                    )
                                }
                                Text(formatFuelPrice(price), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else {
                    Text(
                        "Noch keine Verlaufswerte für ${fuelKeyLabel(chartFuelKey)}. Mit jedem Abruf wird der Preis gespeichert.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryChip(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        modifier = modifier
    ) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun PriceLineChart(pts: List<Pair<Long, Double>>) {
    val view = LocalView.current
    if (pts.size < 2) {
        Text(
            "Ab dem 2. Datenpunkt erscheint das Diagramm.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp)
        )
        return
    }
    var sel by remember(pts) { mutableIntStateOf(pts.lastIndex) }
    val mn = pts.minOf { it.second }
    val mx = pts.maxOf { it.second }
    val rg = if (mx > mn) mx - mn else 0.01
    val col = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)
    fun xs(i: Int, w: Float) = 20f + i * (w - 40f) / (pts.size - 1)
    fun pick(x: Float, w: Int) = ((x - 20f) / (w - 40f) * (pts.size - 1)).roundToInt().coerceIn(0, pts.lastIndex)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "${formatFuelPrice(pts[sel].second)} · ${formatTimeOrDate(pts[sel].first)}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = col
        )
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(160.dp)
                .pointerInput(pts) {
                    detectTapGestures { o ->
                        val q = pick(o.x, size.width)
                        if (q != sel) { view.hap(); sel = q }
                    }
                }
                .pointerInput(pts) {
                    detectHorizontalDragGestures { c, _ ->
                        val q = pick(c.position.x, size.width)
                        if (q != sel) { view.hap(); sel = q }
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            fun yy(v: Double) = h - 20f - ((v - mn) / rg).toFloat() * (h - 40f)
            for (g in 0..3) {
                drawLine(grid, Offset(0f, 20f + g * (h - 40f) / 3), Offset(w, 20f + g * (h - 40f) / 3))
            }
            val path = Path().apply {
                pts.forEachIndexed { i, p ->
                    if (i == 0) moveTo(xs(i, w), yy(p.second)) else lineTo(xs(i, w), yy(p.second))
                }
            }
            val fill = Path().apply {
                addPath(path)
                lineTo(xs(pts.lastIndex, w), h)
                lineTo(xs(0, w), h)
                close()
            }
            drawPath(fill, col.copy(alpha = .12f))
            drawPath(path, col, style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            pts.forEachIndexed { i, p -> drawCircle(col, 5f, Offset(xs(i, w), yy(p.second))) }
            val sx = xs(sel, w)
            drawLine(col.copy(alpha = .4f), Offset(sx, 0f), Offset(sx, h), 2f)
            drawCircle(col, 12f, Offset(sx, yy(pts[sel].second)))
            drawCircle(Color.White, 6f, Offset(sx, yy(pts[sel].second)))
        }
    }
}

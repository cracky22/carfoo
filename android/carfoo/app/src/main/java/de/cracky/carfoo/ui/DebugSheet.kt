@file:OptIn(ExperimentalMaterial3Api::class)
package de.cracky.carfoo

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

// ---------- Verstecktes Debug-Menü (10x auf Autoauswahl tippen) ----------
@Composable
fun DebugSheet(st: Store, car: Car?, scope: CoroutineScope, close: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    var showCalDialog by remember { mutableStateOf(false) }
    var calInput by remember { mutableStateOf("") }
    var confirmPurge by remember { mutableStateOf(false) }
    var purgeBusy by remember { mutableStateOf(false) }
    var showChangelog by remember { mutableStateOf(false) }
    val allReleases = remember(ctx) { parseChangelog(ctx) }

    val allEntries = st.entries.toList()
    val purgedCars = st.cars.count { it.del }
    val purgedEntries = allEntries.count { it.del }
    val calVer = st.calVersion
    val calFactor = remember(car?.id, calVer) { car?.let { st.calFactor(it.id) } ?: 1.0 }
    val calEntryId = remember(car?.id, calVer) { car?.let { st.calEntryId(it.id) } ?: "" }
    val calReported = remember(car?.id, calVer) { car?.let { st.calReportedKm(it.id) } ?: 0.0 }
    val calAt = remember(car?.id, calVer) { car?.let { st.calAt(it.id) } ?: 0L }
    val manualDailyKm = st.dailyKmOverrideValue()
    val analysis = car?.let {
        analyzeFuel(
            car = it,
            all = allEntries,
            dailyKmOverride = manualDailyKm,
            calFactor = calFactor,
            calibratedEntryId = calEntryId,
            useSmartAvg = st.debugSmartAnalysis
        )
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val consumeVerticalScroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset = if (available.y > 0f) Offset(0f, available.y) else Offset.Zero

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity
            ): Velocity = if (available.y > 0f) Velocity(0f, available.y) else Velocity.Zero
        }
    }
    ModalBottomSheet(close, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.BugReport, null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    "Debug-Menü",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                IconButton({ view.hap(); close() }) {
                    Icon(Icons.Default.Close, "Schließen")
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .nestedScroll(consumeVerticalScroll)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {

            SmartAnalysisSection(st, car, analysis)

            if (car != null && analysis != null) {
                CalibrationSection(
                    car = car,
                    analysis = analysis,
                    calFactor = calFactor,
                    calReported = calReported,
                    calAt = calAt,
                    onCalibrate = {
                        view.hap()
                        calInput = analysis.remAtLastEntryKm?.let { f(it, 0) } ?: ""
                        showCalDialog = true
                    },
                    onReset = {
                        view.hap()
                        st.resetCalibration(car.id)
                        Toast.makeText(ctx, "Kalibrierung zurückgesetzt", Toast.LENGTH_SHORT).show()
                    }
                )
            }

            NotificationsDebugSection(st, car, allEntries)
            if (st.useFuelApi) {
                FuelApiDebugSection(st)
            }
            SyncDebugSection(st, scope)
            LocalStorageDebugSection(st)
            DevOptionsSection(
                st = st,
                car = car,
                allEntries = allEntries,
                analysis = analysis,
                manualDailyKm = manualDailyKm,
                calFactor = calFactor,
                purgedCars = purgedCars,
                purgedEntries = purgedEntries,
                purgeBusy = purgeBusy,
                onConfirmPurge = {
                    view.hap(3)
                    confirmPurge = true
                },
                onShowChangelog = {
                    view.hap()
                    showChangelog = true
                }
            )
            }
        }
    }

    if (showCalDialog && car != null && analysis != null && analysis.lastEntry != null) {
        CalibrationDialog(
            car = car,
            allEntries = allEntries,
            targetEntry = analysis.lastEntry,
            useSmartAvg = st.debugSmartAnalysis,
            input = calInput,
            onInputChange = { calInput = it },
            onDismiss = { showCalDialog = false },
            onSave = { nf, kmVal ->
                st.setCalibration(car.id, analysis.lastEntry.id, nf, kmVal)
                view.hap(1)
                showCalDialog = false
                Toast.makeText(ctx, "Kalibriert (Faktor ${f(nf, 2)}×)", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showChangelog) {
        ChangelogDialog(
            releases = allReleases,
            title = "Changelog",
            onDismiss = { showChangelog = false }
        )
    }

    if (confirmPurge) {
        PurgeConfirmDialog(
            canSync = st.canSync(),
            purgedCars = purgedCars,
            purgedEntries = purgedEntries,
            onDismiss = { confirmPurge = false },
            onConfirm = {
                confirmPurge = false
                purgeBusy = true
                scope.launch {
                    val (ok, msg) = st.purgeDeleted()
                    view.hap(if (ok) 1 else 2)
                    purgeBusy = false
                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                }
            }
        )
    }
}

@Composable
private fun SmartAnalysisSection(st: Store, car: Car?, analysis: SmartFuelAnalysis?) {
    val view = LocalView.current
    val ev = car != null && isElectric(car)
    val cUnit = if (ev) "kWh/100km" else "L/100km"
    val eUnit = if (ev) "kWh" else "L"
    DebugSection(if (ev) "Lade-Analyse" else "Tank-Analyse") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text("Nutzerdaten-Analyse", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    "Gewichtet neuere Verbräuche stärker",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(st.debugSmartAnalysis, { view.hap(); st.setSmartAnalysis(it) })
        }
        if (st.debugSmartAnalysis && analysis != null) {
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
            DebugRow("Datenbasis", analysis.confidence)
            DebugRow(
                "Ø Verbrauch (gesamt / gew.)",
                "${analysis.simpleAvg?.let { f(it) } ?: "-"} / ${analysis.smartAvg?.let { f(it) } ?: "-"} $cUnit"
            )
            analysis.consStdDev?.let { DebugRow("Schwankung (Streuung)", "±${f(it)} $cUnit") }
            DebugRow("Fahrleistung (${analysis.perDaySource})", "${f(analysis.effectivePerDay, 1)} km/Tag")
            DebugRow("Gesamt-Ø / Aktuell", "${f(analysis.overallPerDay, 1)} / ${analysis.recentPerDay?.let { f(it, 1) } ?: "-"} km/Tag")
            analysis.typicalFillLiters?.let { DebugRow(if (ev) "Typische Lademenge" else "Typische Tankmenge", "${f(it, 1)} $eUnit") }
            if (analysis.reserveLiters != null && analysis.reserveKm != null) {
                DebugRow("Reservepuffer", "${f(analysis.reserveLiters, 1)} $eUnit (~${f(analysis.reserveKm, 0)} km)")
            }
            val nextRefuelStr = when (val rf = analysis.refuelNowKm) {
                null -> "-"
                else -> if (rf <= 0.0) (if (ev) "Jetzt laden!" else "Jetzt tanken!") else "in ~${f(rf, 0)} km" + (analysis.refuelDate?.let { " (ca. ${dt(it)})" } ?: "")
            }
            val emptyStr = analysis.remNowKm?.let {
                "in ~${f(it, 0)} km" + (analysis.emptyDate?.let { d -> " (ca. ${dt(d)})" } ?: "")
            } ?: "-"
            DebugRow(if (ev) "Nächstes Laden (heute)" else "Nächstes Tanken (heute)", nextRefuelStr)
            DebugRow(if (ev) "Akku leer (heute ca.)" else "Tank leer (heute ca.)", emptyStr)
        }
    }
}

@Composable
private fun CalibrationSection(
    car: Car,
    analysis: SmartFuelAnalysis,
    calFactor: Double,
    calReported: Double,
    calAt: Long,
    onCalibrate: () -> Unit,
    onReset: () -> Unit
) {
    DebugSection("Restreichweite") {
        Surface(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .5f)
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Ungefähre Restreichweite (heute)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    analysis.remNowKm?.let { "~${f(it, 0)} km" } ?: "Keine Daten",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (analysis.remAtLastEntryKm != null && analysis.lastEntry != null) {
                    Text(
                        "Letzter Eintrag (${dt(analysis.lastEntry.date)}): ~${f(analysis.remAtLastEntryKm, 0)} km" +
                            if (analysis.estDrivenSinceLastKm >= 1.0) " · seitdem ~${f(analysis.estDrivenSinceLastKm, 0)} km geschätzt" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        DebugRow(
            "Volle Reichweite (unkal. / kal.)",
            "${analysis.baseFullRangeKm?.let { f(it, 0) } ?: "-"} / ${analysis.calibratedFullRangeKm?.let { f(it, 0) } ?: "-"} km"
        )
        DebugRow(
            "Kalibrierungsfaktor",
            "${f(calFactor, 2)}×" + if (calAt > 0L) " (${dt(calAt)}, ${f(calReported, 0)} km)" else " (Standard)"
        )
        Button(onCalibrate, Modifier.fillMaxWidth(), enabled = analysis.canCalibrate && analysis.baseFullRangeKm != null) {
            Icon(Icons.Default.Tune, null)
            Spacer(Modifier.width(8.dp))
            Text("Kalibrieren")
        }
        val calHint = when {
            analysis.baseFullRangeKm == null -> "Mindestens zwei Volltankungen nötig."
            analysis.canCalibrate && analysis.lastEntry != null ->
                "Bereit für Tankvorgang vom ${dt(analysis.lastEntry.date)} (${f(analysis.lastEntry.km.toDouble(), 0)} km)."
            analysis.lastEntry?.type == "fuel" -> "Für den letzten Tankvorgang bereits kalibriert."
            else -> "Nur direkt nach einem Tankvorgang aktivierbar."
        }
        Text(calHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (calFactor != 1.0 || calAt > 0L) {
            TextButton(onReset, Modifier.fillMaxWidth()) {
                Text("Kalibrierung zurücksetzen")
            }
        }
    }
}

@Composable
private fun NotificationsDebugSection(st: Store, car: Car?, allEntries: List<Entry>) {
    val ctx = LocalContext.current
    val view = LocalView.current
    var permGranted by remember { mutableStateOf(ReminderNotifier.hasPermission(ctx)) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permGranted = granted
        if (granted) {
            ReminderNotifier.sendTestNotification(ctx, car, allEntries)
            Toast.makeText(ctx, "Test-Benachrichtigung gesendet", Toast.LENGTH_SHORT).show()
        }
    }

    DebugSection("Benachrichtigungen") {
        DebugRow("Berechtigung", if (permGranted) "Erteilt" else "Fehlt")
        DebugRow("Kanal aktiv", if (ReminderNotifier.isChannelEnabled(ctx)) "Ja" else "Deaktiviert")
        Button({
            view.hap(1)
            if (Build.VERSION.SDK_INT >= 33 && !ReminderNotifier.hasPermission(ctx)) {
                permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                val sent = ReminderNotifier.sendTestNotification(ctx, car, allEntries)
                Toast.makeText(ctx, if (sent) "Test-Benachrichtigung gesendet" else "Keine Berechtigung", Toast.LENGTH_SHORT).show()
            }
        }, Modifier.fillMaxWidth()) {
            Icon(Icons.Default.NotificationsActive, null)
            Spacer(Modifier.width(8.dp))
            Text("Test-Benachrichtigung senden")
        }
        OutlinedButton({
            view.hap()
            ReminderNotifier.clearDedup(ctx)
            ReminderNotifier.checkAndNotify(ctx, st.cars, allEntries)
            Toast.makeText(ctx, "checked", Toast.LENGTH_SHORT).show()
        }, Modifier.fillMaxWidth()) {
            Text("Fällige Erinnerungen prüfen")
        }
    }
}

@Composable
private fun FuelApiDebugSection(st: Store) {
    val ctx = LocalContext.current
    val view = LocalView.current
    var intervalInput by remember(st.fuelCacheIntervalMin) { mutableStateOf(st.fuelCacheIntervalMin.toString()) }
    var limitSlider by remember(st.fuelHistoryMaxMb) { mutableFloatStateOf(st.fuelHistoryMaxMb.toFloat().coerceIn(1f, 25f)) }
    var confirmClear by remember { mutableStateOf(false) }
    var statsVersion by remember { mutableIntStateOf(0) }
    val (snapCount, sizeBytes) = remember(statsVersion, st.stationHistory.size, st.fuelHistoryMaxMb) {
        st.fuelHistoryStats()
    }
    val sizeText = when {
        sizeBytes >= 1024L * 1024L -> "${f(sizeBytes / (1024.0 * 1024.0), 2)} MB"
        sizeBytes >= 1024L -> "${f(sizeBytes / 1024.0, 1)} KB"
        else -> "$sizeBytes B"
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            ctx.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(st.exportFuelHistoryJson().toByteArray(Charsets.UTF_8))
            } ?: error("Konnte Datei nicht öffnen")
        }.onSuccess {
            view.hap(1)
            Toast.makeText(ctx, "Tankstellen-Verlauf exportiert", Toast.LENGTH_SHORT).show()
        }.onFailure {
            view.hap(2)
            Toast.makeText(ctx, "Export fehlgeschlagen: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }

    val activeProvider = fuelProviderById(st.fuelApiProvider)
    DebugSection("Tankerkönig / OpenChargeMap") {
        DebugRow("Aktiver Anbieter", activeProvider.label)
        DebugRow("API-Intervall", "${st.fuelCacheIntervalMin} Min.")
        DebugRow("Verlaufsdaten", "$snapCount Einträge · $sizeText / ${st.fuelHistoryMaxMb} MB")
        DebugRow("Favoriten", "${st.favoriteStations.size}")
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = intervalInput,
                onValueChange = { intervalInput = it.filter { ch -> ch.isDigit() } },
                label = { Text("Cache-Intervall (Min.)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            )
            Button({
                val mins = intervalInput.toIntOrNull()
                if (mins != null && mins in 1..1440) {
                    st.setFuelCacheInterval(mins)
                    view.hap(1)
                    Toast.makeText(ctx, "Intervall: $mins Min.", Toast.LENGTH_SHORT).show()
                } else {
                    view.hap(2)
                    Toast.makeText(ctx, "Bitte 1–1440 Min. eingeben", Toast.LENGTH_SHORT).show()
                }
            }) { Text("Setzen") }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Max. Größe Verlaufsdaten",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "${limitSlider.roundToInt()} MB",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = limitSlider,
            onValueChange = { next ->
                val rounded = next.roundToInt().toFloat()
                if (rounded != limitSlider) {
                    view.hap()
                    limitSlider = rounded
                }
            },
            onValueChangeFinished = {
                st.setFuelHistoryLimitMb(limitSlider.roundToInt())
                statsVersion++
            },
            valueRange = 1f..25f,
            steps = 23,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    view.hap()
                    exportLauncher.launch("carfoo_tankstellen_verlauf.json")
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Download, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Export")
            }
            OutlinedButton(
                onClick = {
                    view.hap(3)
                    confirmClear = true
                },
                enabled = snapCount > 0,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Delete, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Löschen")
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Verlaufsdaten löschen?") },
            text = { Text("Alle $snapCount gespeicherten Preisverlaufsdaten werden lokal gelöscht. Favoriten bleiben erhalten.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        val removed = st.clearFuelHistory()
                        statsVersion++
                        view.hap(1)
                        Toast.makeText(ctx, "$removed Verlaufseinträge gelöscht", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Löschen") }
            },
            dismissButton = {
                TextButton({ confirmClear = false }) { Text("Abbrechen") }
            }
        )
    }
}

@Composable
private fun SyncDebugSection(st: Store, scope: CoroutineScope) {
    val view = LocalView.current
    var pingResult by remember { mutableStateOf("Noch nicht getestet") }
    var pingBusy by remember { mutableStateOf(false) }
    var syncBusy by remember { mutableStateOf(false) }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.GERMANY) }

    DebugSection("backend") {
        DebugRow("Backend aktiv", if (st.useBackend) "Ja" else "Nein")
        DebugRow("Server-URL", st.url.ifBlank { "-" })
        DebugRow("Benutzer", st.user.ifBlank { "-" })
        DebugRow("Token", if (st.token.isNotEmpty()) "Vorhanden (${st.token.take(6)}…)" else "Leer")
        DebugRow("Letzter Status", st.status.ifBlank { "-" })
        DebugRow("Letzter HTTP-Code", if (st.lastHttpCode > 0) "${st.lastHttpCode}" else "-")
        DebugRow("Letzte Latenz", if (st.lastSyncMs > 0) "${st.lastSyncMs} ms" else "-")
        DebugRow(
            "Letzter Sync",
            if (st.lastSyncAt > 0) "${dt(st.lastSyncAt)} ${timeFmt.format(Date(st.lastSyncAt))}" else "Noch nie"
        )
        DebugRow("Ping-Test", pingResult)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({
                view.hap()
                pingBusy = true
                pingResult = "Teste…"
                scope.launch { pingResult = st.pingServer(); pingBusy = false }
            }, Modifier.weight(1f), enabled = !pingBusy) { Text("Ping") }
            Button({
                view.hap()
                syncBusy = true
                scope.launch {
                    val ok = st.syncNow()
                    syncBusy = false
                    view.hap(if (ok) 1 else 2)
                }
            }, Modifier.weight(1f), enabled = !syncBusy && st.canSync()) { Text("Sync") }
        }
        if (st.token.isNotEmpty()) {
            TextButton(
                { view.hap(); st.token = ""; st.pref(); st.status = "Token lokal gelöscht" },
                Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text("Auth-Token löschen")
            }
        }
    }
}

@Composable
private fun DevOptionsSection(
    st: Store,
    car: Car?,
    allEntries: List<Entry>,
    analysis: SmartFuelAnalysis?,
    manualDailyKm: Double?,
    calFactor: Double,
    purgedCars: Int,
    purgedEntries: Int,
    purgeBusy: Boolean,
    onConfirmPurge: () -> Unit,
    onShowChangelog: () -> Unit
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    var dailyKmInput by remember { mutableStateOf(st.debugDailyKmOverride) }
    val pi = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull() }
    val verCode = pi?.let {
        if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong()
    } ?: 0L
    val activeCars = st.cars.count { !it.del }
    val activeEntries = allEntries.count { !it.del }
    val partialCount = allEntries.count { !it.del && it.type == "fuel" && !it.full }

    DebugSection("dev options") {
        DebugRow("App-Version", "${pi?.versionName ?: "?"} ($verCode)", onClick = onShowChangelog)
        DebugRow("Android", "API ${Build.VERSION.SDK_INT} (${Build.VERSION.RELEASE}) · ${Build.MODEL}")
        DebugRow("Kernel", "${Regex("""^(.+?-android\d+-\d+).*""").find(System.getProperty("os.version"))?.groupValues?.get(1)} (${Build.VERSION.SECURITY_PATCH})")
        DebugRow("Datenbank-Datei", "${st.storageSizeBytes()} Bytes (carfoo.json)")
        DebugRow("Autos (aktiv / gesamt)", "$activeCars / ${st.cars.size}")
        DebugRow("Einträge (aktiv / gesamt)", "$activeEntries / ${allEntries.size}")
        DebugRow(
            "Gelöschte Daten (Purge)",
            if (purgedCars + purgedEntries > 0) "$purgedCars Autos · $purgedEntries Einträge" else "Keine (lokal)"
        )
        DebugRow("Teilbetankungen", "$partialCount")
        if (car != null && analysis != null) {
            val s = calc(car, allEntries, dailyKmOverride = manualDailyKm, calFactor = calFactor)
            val km = curKm(car, allEntries)
            DebugRow("Auto-ID", car.id.take(8) + "…")
            DebugRow("curKm / Segmente", "$km km / ${s.cons.size}")
            DebugRow(
                "Ø / Rest / ${actionLabel(car)}",
                "${s.avg?.let { f(it) } ?: "-"} ${energyUnit(car)} · ${s.rem?.let { f(it, 0) } ?: "-"} km · ${s.refuel?.let { f(it, 0) } ?: "-"} km"
            )
            DebugRow("Aktive Erinnerungen", "${car.reminders.count { it.enabled }} / ${car.reminders.size}")
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
        Text("Täglicher Verbrauch (km/Tag überschreiben)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        DebugRow(
            "Aktive Quelle",
            manualDailyKm?.let { "Manuell: ${f(it, 1)} km/Tag" }
                ?: analysis?.let { "Auto (${it.perDaySource}): ${f(it.effectivePerDay, 1)} km/Tag" }
                ?: "Automatisch"
        )
        Field(dailyKmInput, "Tagesfahrleistung (km/Tag)", dec = true, last = true) { dailyKmInput = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({
                val parsed = dailyKmInput.trim().replace(',', '.').toDoubleOrNull()
                if (parsed != null && parsed.isFinite() && parsed > 0.0) {
                    st.setDailyKmOverride(dailyKmInput)
                    view.hap(1)
                    Toast.makeText(ctx, "Tagesverbrauch auf ${f(parsed, 1)} km/Tag gesetzt", Toast.LENGTH_SHORT).show()
                } else {
                    view.hap(2)
                    Toast.makeText(ctx, "Bitte eine Zahl > 0 eingeben", Toast.LENGTH_SHORT).show()
                }
            }, Modifier.weight(1f)) { Text("Übernehmen") }
            OutlinedButton({
                dailyKmInput = ""
                st.setDailyKmOverride("")
                view.hap()
                Toast.makeText(ctx, "Automatische Berechnung aktiv", Toast.LENGTH_SHORT).show()
            }, Modifier.weight(1f), enabled = manualDailyKm != null || dailyKmInput.isNotBlank()) { Text("Auto") }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
        DebugRow("Rückblick-Fenster (${yearReviewWindowLabel()})", yearReviewTarget()?.toString() ?: "Inaktiv")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Jahresrückblick-Banner simulieren", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    "Zeigt das Rückblick-Banner sofort",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(st.debugForceReview, { view.hap(); st.debugForceReview = it })
        }
        OutlinedButton({
            view.hap(1)
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("carfoo.json", st.rawJson()))
            Toast.makeText(ctx, "JSON in Zwischenablage kopiert", Toast.LENGTH_SHORT).show()
        }, Modifier.fillMaxWidth()) {
            Icon(Icons.Default.ContentCopy, null)
            Spacer(Modifier.width(8.dp))
            Text("JSON-Daten kopieren")
        }
        OutlinedButton(
            onConfirmPurge,
            Modifier.fillMaxWidth(),
            enabled = !purgeBusy && (purgedCars + purgedEntries > 0 || st.canSync()),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
        ) {
            Icon(Icons.Default.DeleteForever, null)
            Spacer(Modifier.width(8.dp))
            Text(if (purgeBusy) "Entferne…" else "Gepurgete Daten entfernen")
        }
    }
}

@Composable
private fun CalibrationDialog(
    car: Car,
    allEntries: List<Entry>,
    targetEntry: Entry,
    useSmartAvg: Boolean,
    input: String,
    onInputChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (factor: Double, reportedKm: Double) -> Unit
) {
    val parsedKm = input.trim().replace(',', '.').toDoubleOrNull()
    val factorPreview = parsedKm?.let { computeCalibrationFactor(car, allEntries, it, useSmartAvg) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Restreichweite kalibrieren") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Gib die Restreichweite laut Bordcomputer direkt nach dem Tankvorgang vom ${dt(targetEntry.date)} (${f(targetEntry.km.toDouble(), 0)} km) ein.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Field(input, "Restreichweite", dec = true, last = true, set = onInputChange)
                if (factorPreview != null) {
                    Text(
                        "Neuer Kalibrierungsfaktor: ${f(factorPreview, 2)}×",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else if (input.isNotBlank()) {
                    Text(
                        "Ungültiger Wert (bitte positive km-Angabe).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton({
                val kmVal = parsedKm ?: return@TextButton
                val nf = computeCalibrationFactor(car, allEntries, kmVal, useSmartAvg) ?: return@TextButton
                onSave(nf, kmVal)
            }, enabled = factorPreview != null) { Text("Speichern") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Abbrechen") } }
    )
}

@Composable
private fun PurgeConfirmDialog(
    canSync: Boolean,
    purgedCars: Int,
    purgedEntries: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gepurgete Daten endgültig entfernen?") },
        text = {
            Text(
                if (canSync) {
                    "Alle als gelöscht markierten Autos und Einträge (lokal: $purgedCars Autos, $purgedEntries Einträge) werden dauerhaft lokal und auf dem Server aus der Datenbank entfernt. Andere Geräte sollten anschließend neu synchronisiert werden."
                } else {
                    "Alle als gelöscht markierten Autos und Einträge ($purgedCars Autos, $purgedEntries Einträge) werden dauerhaft aus der lokalen Datenbank (carfoo.json) entfernt."
                }
            )
        },
        confirmButton = {
            TextButton(
                onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text("Endgültig löschen")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("Abbrechen") } }
    )
}

@Composable
private fun DebugSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun DebugRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    val rowMod = if (onClick != null) {
        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick).padding(vertical = 2.dp)
    } else {
        Modifier.fillMaxWidth()
    }
    Row(rowMod, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 8.dp)
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = if (onClick != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

private val PREF_STORES = listOf("s", "carfoo_notif")
private val PREF_TYPES = listOf("string", "boolean", "int", "long", "float", "string_set")

private data class PrefItem(
    val store: String,
    val key: String,
    val type: String,
    val rawValue: Any?
) {
    fun displayValue(): String = when (rawValue) {
        is Set<*> -> rawValue.joinToString(", ")
        null -> "null"
        else -> rawValue.toString()
    }
}

private fun prefTypeOf(value: Any?): String = when (value) {
    is Boolean -> "boolean"
    is Int -> "int"
    is Long -> "long"
    is Float -> "float"
    is Set<*> -> "string_set"
    else -> "string"
}

private fun readAllPrefItems(ctx: Context): List<PrefItem> {
    val result = mutableListOf<PrefItem>()
    for (name in PREF_STORES) {
        val sp = ctx.getSharedPreferences(name, Context.MODE_PRIVATE)
        sp.all.toSortedMap().forEach { (k, v) ->
            result.add(PrefItem(name, k, prefTypeOf(v), v))
        }
    }
    return result
}

private fun writePrefValue(
    ctx: Context,
    st: Store,
    store: String,
    key: String,
    type: String,
    valueText: String
): String? {
    val sp = ctx.getSharedPreferences(store, Context.MODE_PRIVATE)
    val ed = sp.edit()
    when (type) {
        "boolean" -> {
            val b = when (valueText.trim().lowercase(Locale.ROOT)) {
                "true", "1", "ja", "yes" -> true
                "false", "0", "nein", "no" -> false
                else -> return "Ungültiger Boolean-Wert"
            }
            ed.putBoolean(key, b)
        }
        "int" -> {
            val n = valueText.trim().toIntOrNull() ?: return "Ungültiger Int-Wert"
            ed.putInt(key, n)
        }
        "long" -> {
            val n = valueText.trim().toLongOrNull() ?: return "Ungültiger Long-Wert"
            ed.putLong(key, n)
        }
        "float" -> {
            val n = valueText.trim().replace(',', '.').toFloatOrNull() ?: return "Ungültiger Float-Wert"
            ed.putFloat(key, n)
        }
        "string_set" -> {
            val set = valueText.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            ed.putStringSet(key, set)
        }
        else -> ed.putString(key, valueText)
    }
    ed.commit()
    if (store == "s") st.reloadPrefs()
    return null
}

private fun removePrefKey(ctx: Context, st: Store, store: String, key: String) {
    ctx.getSharedPreferences(store, Context.MODE_PRIVATE).edit().remove(key).commit()
    if (store == "s") st.reloadPrefs()
}

private fun clearPrefStore(ctx: Context, st: Store, store: String) {
    ctx.getSharedPreferences(store, Context.MODE_PRIVATE).edit().clear().commit()
    if (store == "s") st.reloadPrefs()
}

private fun putTypedPref(ed: SharedPreferences.Editor, key: String, type: String, raw: Any?) {
    when (type) {
        "boolean" -> ed.putBoolean(key, raw as? Boolean ?: raw.toString().toBoolean())
        "int" -> ed.putInt(key, (raw as? Number)?.toInt() ?: raw.toString().toInt())
        "long" -> ed.putLong(key, (raw as? Number)?.toLong() ?: raw.toString().toLong())
        "float" -> ed.putFloat(key, (raw as? Number)?.toFloat() ?: raw.toString().toFloat())
        "string_set" -> {
            val arr = raw as? JSONArray
            val set = if (arr != null) {
                buildSet { for (i in 0 until arr.length()) add(arr.getString(i)) }
            } else {
                raw.toString().split("\n").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            }
            ed.putStringSet(key, set)
        }
        else -> ed.putString(key, raw?.toString() ?: "")
    }
}

private fun exportLocalDataJson(ctx: Context, st: Store): String {
    val prefsObj = JSONObject()
    for (name in PREF_STORES) {
        val sp = ctx.getSharedPreferences(name, Context.MODE_PRIVATE)
        val storeObj = JSONObject()
        sp.all.toSortedMap().forEach { (k, v) ->
            val type = prefTypeOf(v)
            val entry = JSONObject().put("type", type)
            if (v is Set<*>) {
                entry.put("value", JSONArray(v.map { it?.toString() ?: "" }))
            } else {
                entry.put("value", v)
            }
            storeObj.put(k, entry)
        }
        prefsObj.put(name, storeObj)
    }
    return JSONObject()
        .put("prefs", prefsObj)
        .put("carfoo", st.stateJson())
        .toString(2)
}

private fun importLocalDataJson(
    ctx: Context,
    st: Store,
    raw: String,
    targetStore: String,
    replacePrefs: Boolean
): String {
    val root = JSONObject(raw)
    var importedPrefs = 0
    var importedState = false

    val prefsObj = root.optJSONObject("prefs")
    if (prefsObj != null) {
        val keys = prefsObj.keys()
        while (keys.hasNext()) {
            val storeName = keys.next()
            if (storeName !in PREF_STORES) continue
            val entriesObj = prefsObj.optJSONObject(storeName) ?: continue
            val ed = ctx.getSharedPreferences(storeName, Context.MODE_PRIVATE).edit()
            if (replacePrefs) ed.clear()
            val entryKeys = entriesObj.keys()
            while (entryKeys.hasNext()) {
                val k = entryKeys.next()
                val v = entriesObj.opt(k)
                if (v is JSONObject && v.has("type") && v.has("value")) {
                    putTypedPref(ed, k, v.getString("type"), v.opt("value"))
                } else {
                    when (v) {
                        is Boolean -> ed.putBoolean(k, v)
                        is Int -> ed.putInt(k, v)
                        is Long -> ed.putLong(k, v)
                        is Double -> ed.putFloat(k, v.toFloat())
                        is JSONArray -> putTypedPref(ed, k, "string_set", v)
                        else -> ed.putString(k, v?.toString() ?: "")
                    }
                }
                importedPrefs++
            }
            ed.commit()
        }
        st.reloadPrefs()
    }

    val carfooObj = root.optJSONObject("carfoo")
    if (carfooObj != null) {
        st.importState(carfooObj)
        importedState = true
    } else if (root.has("cars") && root.has("entries")) {
        st.importState(root)
        importedState = true
    } else if (prefsObj == null) {
        val ed = ctx.getSharedPreferences(targetStore, Context.MODE_PRIVATE).edit()
        if (replacePrefs) ed.clear()
        val entryKeys = root.keys()
        while (entryKeys.hasNext()) {
            val k = entryKeys.next()
            val v = root.opt(k)
            if (v is JSONObject && v.has("type") && v.has("value")) {
                putTypedPref(ed, k, v.getString("type"), v.opt("value"))
            } else {
                when (v) {
                    is Boolean -> ed.putBoolean(k, v)
                    is Int -> ed.putInt(k, v)
                    is Long -> ed.putLong(k, v)
                    is Double -> ed.putFloat(k, v.toFloat())
                    is JSONArray -> putTypedPref(ed, k, "string_set", v)
                    else -> ed.putString(k, v?.toString() ?: "")
                }
            }
            importedPrefs++
        }
        ed.commit()
        if (targetStore == "s") st.reloadPrefs()
    }

    return buildString {
        append("Importiert: $importedPrefs Keys")
        if (importedState) append(" · carfoo.json")
    }
}

@Composable
private fun LocalStorageDebugSection(st: Store) {
    val ctx = LocalContext.current
    val view = LocalView.current
    var refreshTick by remember { mutableIntStateOf(0) }
    var expanded by remember { mutableStateOf(false) }
    var selectedStore by remember { mutableStateOf("Alle") }
    var search by remember { mutableStateOf("") }
    var editingItem by remember { mutableStateOf<PrefItem?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var pendingExportJson by remember { mutableStateOf("") }
    var importText by remember { mutableStateOf("") }
    var replaceOnImport by remember { mutableStateOf(false) }

    val allItems = remember(refreshTick, st.calVersion, st.prefsVersion) { readAllPrefItems(ctx) }
    val filteredItems = remember(allItems, selectedStore, search) {
        val q = search.trim().lowercase(Locale.ROOT)
        allItems.filter { item ->
            (selectedStore == "Alle" || item.store == selectedStore) &&
                (q.isEmpty() ||
                    item.key.lowercase(Locale.ROOT).contains(q) ||
                    item.displayValue().lowercase(Locale.ROOT).contains(q))
        }
    }

    val saveFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(pendingExportJson.toByteArray(Charsets.UTF_8))
                } ?: error("Stream null")
            }.onSuccess {
                Toast.makeText(ctx, "Export gespeichert", Toast.LENGTH_SHORT).show()
            }.onFailure { e ->
                Toast.makeText(ctx, "Export-Fehler: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val openFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.openInputStream(uri)?.use { inp ->
                    inp.bufferedReader(Charsets.UTF_8).readText()
                } ?: error("Stream null")
            }.onSuccess { content ->
                importText = content
                showImportDialog = true
            }.onFailure { e ->
                Toast.makeText(ctx, "Lesefehler: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    DebugSection("Lokale Daten") {
        DebugRow("Keys (s / notif)", "${allItems.count { it.store == "s" }} / ${allItems.count { it.store == "carfoo_notif" }}")
        DebugRow("carfoo.json", "${st.storageSizeBytes()} Bytes")

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({
                view.hap()
                pendingExportJson = exportLocalDataJson(ctx, st)
                showExportDialog = true
            }, Modifier.weight(1f)) {
                Icon(Icons.Default.Upload, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Export")
            }
            OutlinedButton({
                view.hap()
                importText = ""
                showImportDialog = true
            }, Modifier.weight(1f)) {
                Icon(Icons.Default.Download, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Import")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({
                view.hap()
                expanded = !expanded
            }, Modifier.weight(1f)) {
                Text(if (expanded) "Key-Value ausblenden" else "Key-Value anzeigen (${allItems.size})")
            }
            OutlinedButton({
                view.hap()
                showAddDialog = true
            }) {
                Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Neu")
            }
        }

        if (expanded) {
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Alle", "s", "carfoo_notif").forEach { name ->
                    FilterChip(
                        selected = selectedStore == name,
                        onClick = { view.hap(); selectedStore = name },
                        label = { Text(name, maxLines = 1) }
                    )
                }
            }
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Suchen (Key / Value)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp)
            )

            if (filteredItems.isEmpty()) {
                Text(
                    "Keine Einträge vorhanden.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    filteredItems.forEach { item ->
                        Surface(
                            Modifier
                                .fillMaxWidth()
                                .clickable { view.hap(); editingItem = item },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = .75f)
                        ) {
                            Row(
                                Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        item.key,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        item.displayValue(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${item.store} · ${item.type}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(
                                    onClick = { view.hap(); editingItem = item },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.Edit, null, Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = {
                                        view.hap(3)
                                        removePrefKey(ctx, st, item.store, item.key)
                                        refreshTick++
                                        Toast.makeText(ctx, "${item.key} gelöscht", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        null,
                                        Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (filteredItems.isNotEmpty()) {
                TextButton(
                    { view.hap(3); confirmClear = true },
                    Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(if (selectedStore == "Alle") "Alle Keys löschen" else "Keys in \"$selectedStore\" löschen")
                }
            }
        }
    }

    editingItem?.let { item ->
        PrefEditDialog(
            title = "Key bearbeiten",
            initialStore = item.store,
            initialKey = item.key,
            initialType = item.type,
            initialValue = when (item.rawValue) {
                is Set<*> -> item.rawValue.joinToString("\n")
                null -> ""
                else -> item.rawValue.toString()
            },
            keyEditable = false,
            onDismiss = { editingItem = null },
            onSave = { store, key, type, value ->
                val err = writePrefValue(ctx, st, store, key, type, value)
                if (err != null) {
                    view.hap(2)
                    Toast.makeText(ctx, err, Toast.LENGTH_SHORT).show()
                } else {
                    view.hap(1)
                    editingItem = null
                    refreshTick++
                    Toast.makeText(ctx, "$key gespeichert", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (showAddDialog) {
        PrefEditDialog(
            title = "Neuen Key anlegen",
            initialStore = if (selectedStore in PREF_STORES) selectedStore else "s",
            initialKey = "",
            initialType = "string",
            initialValue = "",
            keyEditable = true,
            onDismiss = { showAddDialog = false },
            onSave = { store, key, type, value ->
                val cleanKey = key.trim()
                if (cleanKey.isEmpty()) {
                    view.hap(2)
                    Toast.makeText(ctx, "Key darf nicht leer sein", Toast.LENGTH_SHORT).show()
                } else {
                    val err = writePrefValue(ctx, st, store, cleanKey, type, value)
                    if (err != null) {
                        view.hap(2)
                        Toast.makeText(ctx, err, Toast.LENGTH_SHORT).show()
                    } else {
                        view.hap(1)
                        showAddDialog = false
                        expanded = true
                        refreshTick++
                        Toast.makeText(ctx, "$cleanKey gespeichert", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text("Lokale Daten exportieren") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enthält alle SharedPreferences (s, carfoo_notif) sowie carfoo.json.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        {
                            view.hap()
                            showExportDialog = false
                            saveFileLauncher.launch("carfoo-local-data.json")
                        },
                        Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Upload, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Als JSON-Datei speichern")
                    }
                    OutlinedButton(
                        {
                            view.hap(1)
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("carfoo-local-data.json", pendingExportJson))
                            showExportDialog = false
                            Toast.makeText(ctx, "Export in Zwischenablage kopiert", Toast.LENGTH_SHORT).show()
                        },
                        Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("In Zwischenablage kopieren")
                    }
                }
            },
            confirmButton = {
                TextButton({ showExportDialog = false }) { Text("Schließen") }
            }
        )
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Lokale Daten importieren") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        {
                            view.hap()
                            openFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("JSON-Datei auswählen")
                    }
                    OutlinedTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 220.dp),
                        label = { Text("JSON einfügen") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { replaceOnImport = !replaceOnImport },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = replaceOnImport, onCheckedChange = { replaceOnImport = it })
                        Text("Vorhandene Keys vorher leeren", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = if (selectedStore in PREF_STORES) selectedStore else "s"
                        runCatching {
                            importLocalDataJson(ctx, st, importText, target, replaceOnImport)
                        }.onSuccess { msg ->
                            view.hap(1)
                            showImportDialog = false
                            refreshTick++
                            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                        }.onFailure { e ->
                            view.hap(2)
                            Toast.makeText(ctx, "Import-Fehler: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    },
                    enabled = importText.isNotBlank()
                ) { Text("Importieren") }
            },
            dismissButton = {
                TextButton({ showImportDialog = false }) { Text("Abbrechen") }
            }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Keys löschen?") },
            text = {
                Text(
                    if (selectedStore == "Alle") {
                        "Alle SharedPreferences-Einträge in \"s\" und \"carfoo_notif\" werden gelöscht. carfoo.json bleibt erhalten."
                    } else {
                        "Alle Einträge in \"$selectedStore\" werden gelöscht."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (selectedStore == "Alle") {
                            PREF_STORES.forEach { clearPrefStore(ctx, st, it) }
                        } else {
                            clearPrefStore(ctx, st, selectedStore)
                        }
                        confirmClear = false
                        refreshTick++
                        view.hap(1)
                        Toast.makeText(ctx, "Keys gelöscht", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Löschen") }
            },
            dismissButton = {
                TextButton({ confirmClear = false }) { Text("Abbrechen") }
            }
        )
    }
}

@Composable
private fun PrefEditDialog(
    title: String,
    initialStore: String,
    initialKey: String,
    initialType: String,
    initialValue: String,
    keyEditable: Boolean,
    onDismiss: () -> Unit,
    onSave: (store: String, key: String, type: String, value: String) -> Unit
) {
    var store by remember { mutableStateOf(initialStore) }
    var key by remember { mutableStateOf(initialKey) }
    var type by remember { mutableStateOf(initialType) }
    var value by remember { mutableStateOf(initialValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (keyEditable) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PREF_STORES.forEach { s ->
                            FilterChip(
                                selected = store == s,
                                onClick = { store = s },
                                label = { Text(s) }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = key,
                    onValueChange = { if (keyEditable) key = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Key") },
                    enabled = keyEditable,
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PREF_TYPES.take(3).forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            label = { Text(t, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PREF_TYPES.drop(3).forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            label = { Text(if (t == "string_set") "set" else t, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (type == "boolean") {
                    val boolVal = value.trim().lowercase(Locale.ROOT) in setOf("true", "1", "ja", "yes")
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (boolVal) "true" else "false",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace
                        )
                        Switch(checked = boolVal, onCheckedChange = { value = it.toString() })
                    }
                } else {
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = if (type == "string_set") 96.dp else 56.dp),
                        label = { Text(if (type == "string_set") "Werte (eine Zeile pro Eintrag)" else "Value") },
                        singleLine = type != "string" && type != "string_set",
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton({ onSave(store, key, type, value) }) { Text("Speichern") }
        },
        dismissButton = {
            TextButton(onDismiss) { Text("Abbrechen") }
        }
    )
}

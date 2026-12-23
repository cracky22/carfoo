@file:OptIn(ExperimentalMaterial3Api::class)
package de.cracky.carfoo

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------- Verstecktes Debug-Menü (10x auf Autoauswahl tippen) ----------
@Composable
fun DebugSheet(st: Store, car: Car?, scope: CoroutineScope, close: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    var showCalDialog by remember { mutableStateOf(false) }
    var calInput by remember { mutableStateOf("") }
    var confirmPurge by remember { mutableStateOf(false) }
    var purgeBusy by remember { mutableStateOf(false) }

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
    ModalBottomSheet(close, sheetState = sheetState) {
        Column(
            Modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.BugReport, null, tint = MaterialTheme.colorScheme.primary)
                Text("Debug-Menü", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }

            SmartAnalysisSection(st, analysis)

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
            SyncDebugSection(st, scope)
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
                }
            )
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
private fun SmartAnalysisSection(st: Store, analysis: SmartFuelAnalysis?) {
    val view = LocalView.current
    DebugSection("Tank-Analyse") {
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
                "${analysis.simpleAvg?.let { f(it) } ?: "-"} / ${analysis.smartAvg?.let { f(it) } ?: "-"} L/100km"
            )
            analysis.consStdDev?.let { DebugRow("Schwankung (Streuung)", "±${f(it)} L/100km") }
            DebugRow("Fahrleistung (${analysis.perDaySource})", "${f(analysis.effectivePerDay, 1)} km/Tag")
            DebugRow("Gesamt-Ø / Aktuell", "${f(analysis.overallPerDay, 1)} / ${analysis.recentPerDay?.let { f(it, 1) } ?: "-"} km/Tag")
            analysis.typicalFillLiters?.let { DebugRow("Typische Tankmenge", "${f(it, 1)} L") }
            if (analysis.reserveLiters != null && analysis.reserveKm != null) {
                DebugRow("Reservepuffer", "${f(analysis.reserveLiters, 1)} L (~${f(analysis.reserveKm, 0)} km)")
            }
            val nextRefuelStr = when (val rf = analysis.refuelNowKm) {
                null -> "-"
                else -> if (rf <= 0.0) "Jetzt tanken!" else "in ~${f(rf, 0)} km" + (analysis.refuelDate?.let { " (ca. ${dt(it)})" } ?: "")
            }
            val emptyStr = analysis.remNowKm?.let {
                "in ~${f(it, 0)} km" + (analysis.emptyDate?.let { d -> " (ca. ${dt(d)})" } ?: "")
            } ?: "-"
            DebugRow("Nächstes Tanken (heute)", nextRefuelStr)
            DebugRow("Tank leer (heute ca.)", emptyStr)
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
    onConfirmPurge: () -> Unit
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
        DebugRow("App-Version", "${pi?.versionName ?: "?"} ($verCode)")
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
                "Ø / Rest / Tanken",
                "${s.avg?.let { f(it) } ?: "-"} L · ${s.rem?.let { f(it, 0) } ?: "-"} km · ${s.refuel?.let { f(it, 0) } ?: "-"} km"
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
private fun DebugRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 8.dp)
        )
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
    }
}

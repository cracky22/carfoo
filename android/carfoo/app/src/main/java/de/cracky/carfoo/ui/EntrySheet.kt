@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
package de.cracky.carfoo

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CoroutineScope
import java.io.File
import kotlin.math.roundToInt

private val ENTRY_TYPE_IDS = listOf("fuel", "reading", "expense")

fun ocr(ctx: Context, u: Uri, cb: (String) -> Unit) {
    TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        .process(InputImage.fromFilePath(ctx, u))
        .addOnSuccessListener { t ->
            Regex("\\d[\\d .,]{2,}\\d")
                .findAll(t.text)
                .map { it.value.filter(Char::isDigit) }
                .filter { it.length in 3..7 }
                .maxByOrNull { it.length }
                ?.let(cb)
        }
}

private fun resolveFuelInput(liters: Double?, total: Double?, pricePerLiter: Double?): Pair<Double, Double>? = when {
    liters != null && total != null -> liters to total
    liters != null && pricePerLiter != null -> liters to liters * pricePerLiter
    total != null && pricePerLiter != null && pricePerLiter > 0 -> total / pricePerLiter to total
    else -> null
}

private fun persistEntry(
    ctx: Context,
    st: Store,
    car: Car,
    scope: CoroutineScope,
    edit: Entry?,
    typeIndex: Int,
    date: Long,
    km: Int,
    fuel: Pair<Double, Double>?,
    selectedFuel: String,
    expenseTotal: Double?,
    cat: String,
    note: String,
    full: Boolean,
    socStart: Int? = null,
    socEnd: Int? = null
) {
    val base = edit ?: Entry(carId = car.id, type = "fuel", km = 0)
    val saved = base.copy(
        type = ENTRY_TYPE_IDS[typeIndex],
        date = date,
        km = km,
        liters = if (typeIndex == 0) fuel!!.first else 0.0,
        total = when (typeIndex) {
            0 -> fuel!!.second
            2 -> expenseTotal!!
            else -> 0.0
        },
        fuel = if (typeIndex == 0) selectedFuel else "",
        cat = if (typeIndex == 2) cat else "",
        note = if (typeIndex == 2) note else "",
        full = if (typeIndex == 0) full else true,
        socStart = if (typeIndex == 0) socStart else null,
        socEnd = if (typeIndex == 0) socEnd else null
    )
    st.upsert(saved)
    var nextCar = if (km > car.km) car.copy(km = km) else car
    val remUpdated = applyExpenseToReminders(nextCar, saved)
    if (remUpdated != null) nextCar = remUpdated
    if (nextCar != car) st.upsert(nextCar)
    ReminderNotifier.checkAndNotify(ctx, st.cars, st.entries)
    st.trySync(scope)
}

@Composable
fun EntrySheet(st: Store, car: Car, scope: CoroutineScope, edit: Entry?, close: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val ev = isElectric(car)
    val entryTypes = remember(ev) { listOf(actionLabel(car), "Ablesung", "Ausgabe") }
    val expenseCats = remember(ev, edit?.cat) {
        buildList {
            addAll(expenseCatsForCar(car))
            val existing = edit?.cat
            if (!existing.isNullOrBlank() && existing !in this) add(existing)
        }
    }
    var type by remember { mutableIntStateOf(when (edit?.type) { "reading" -> 1; "expense" -> 2; else -> 0 }) }
    var km by remember { mutableStateOf((edit?.km ?: curKm(car, st.entries)).toString()) }
    var lit by remember { mutableStateOf(if (edit != null && edit.liters > 0) f(edit.liters) else "") }
    var tot by remember { mutableStateOf(if (edit != null && edit.total > 0) f(edit.total) else "") }
    var ppl by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf(edit?.cat?.takeIf { it.isNotBlank() } ?: expenseCats[0]) }
    var note by remember { mutableStateOf(edit?.note ?: "") }
    var full by remember { mutableStateOf(edit?.full ?: true) }
    var useSoc by remember { mutableStateOf(ev && edit?.socStart != null && edit.socEnd != null) }
    var socRange by remember {
        mutableStateOf(
            if (edit?.socStart != null && edit.socEnd != null) {
                edit.socStart.toFloat()..edit.socEnd.toFloat()
            } else {
                20f..80f
            }
        )
    }
    val fuelOptions = remember(car.fuel, car.canUseE10, edit?.fuel) {
        buildList {
            addAll(allowedFuelsForCar(car))
            val existing = edit?.fuel
            if (!existing.isNullOrBlank() && existing !in this) add(existing)
        }
    }
    var selectedFuel by remember { mutableStateOf(edit?.fuel?.takeIf { it.isNotBlank() } ?: car.fuel) }
    var uri by remember { mutableStateOf<Uri?>(null) }
    var date by remember { mutableLongStateOf(edit?.date ?: System.currentTimeMillis()) }
    var pickDate by remember { mutableStateOf(false) }
    var confirmDel by remember { mutableStateOf(false) }

    val cam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) uri?.let { ocr(ctx, it) { v -> km = v; view.hap(1) } }
    }
    fun num(s: String) = s.replace(',', '.').toDoubleOrNull()
    val k = km.toIntOrNull()
    val t = num(tot)
    val fuel = resolveFuelInput(num(lit), t, num(ppl))
    val estimatedSoc = remember(ev, k, fuel?.first, full, st.entries, edit?.id, car.tank) {
        if (!ev) null
        else estimateSocRange(
            car = car,
            allEntries = st.entries,
            entryKm = k ?: curKm(car, st.entries),
            chargedKwh = fuel?.first ?: 0.0,
            full = full,
            excludeEntryId = edit?.id
        )
    }
    val ok = k != null && when (type) {
        0 -> fuel != null && fuel.first > 0
        1 -> true
        else -> t != null
    }

    if (pickDate) {
        AppDatePickerDialog(
            initialMillis = date,
            onDismiss = { pickDate = false },
            onConfirm = { selected ->
                date = selected
                view.hap(1)
                pickDate = false
            }
        )
    }

    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(close, sheetState = state) {
        // imePadding vor dem Scrollen: die Fläche schrumpft über der Tastatur, das fokussierte Feld scrollt hinein
        Column(
            Modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(if (edit == null) "Neuer Eintrag" else "Eintrag bearbeiten", style = MaterialTheme.typography.titleLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                entryTypes.forEachIndexed { i, s ->
                    SegmentedButton(type == i, { view.hap(); type = i }, SegmentedButtonDefaults.itemShape(i, entryTypes.size)) {
                        Text(s)
                    }
                }
            }
            Field(km, "Kilometerstand", false, {
                IconButton({
                    val u = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fp", File(ctx.cacheDir, "ocr.jpg"))
                    uri = u
                    cam.launch(u)
                }) { Icon(Icons.Default.CameraAlt, "Scannen") }
            }, last = type == 1) { km = it }
            OutlinedButton({ view.hap(); pickDate = true }, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.CalendarMonth, null)
                Spacer(Modifier.width(8.dp))
                Text("Datum: ${dt(date)}")
            }
            AnimatedContent(type, label = "form") { ty ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (ty == 0) {
                        if (fuelOptions.size > 1) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                fuelOptions.forEach { option ->
                                    FilterChip(
                                        selectedFuel == option,
                                        { view.hap(); selectedFuel = option },
                                        { Text(option) },
                                        Modifier.height(48.dp)
                                    )
                                }
                            }
                        }
                        Field(lit, if (ev) "Geladen (kWh)" else "Getankt (Liter)") { lit = it }
                        Field(tot, "Gesamtpreis (€)") { tot = it }
                        Field(ppl, "${priceLabel(car)} (€)", last = true) { ppl = it }
                        if (ev) {
                            val startPct = socRange.start.roundToInt().coerceIn(0, 100)
                            val endPct = socRange.endInclusive.roundToInt().coerceIn(startPct, 100)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        view.hap()
                                        val next = !useSoc
                                        if (next && estimatedSoc != null && edit?.socStart == null) {
                                            socRange = estimatedSoc.start.toFloat()..estimatedSoc.end.toFloat()
                                            full = estimatedSoc.end >= 100
                                        }
                                        useSoc = next
                                    }
                                    .heightIn(min = 56.dp)
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Ladestand angeben (%)", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        when {
                                            useSoc -> "$startPct % → $endPct % (+${endPct - startPct} %" +
                                                (if (car.tank > 0) " · ~${f((endPct - startPct) / 100.0 * car.tank)} kWh" else "") + ")"
                                            estimatedSoc != null -> "Wird ungefähr ermittelt: ca. ${estimatedSoc.start} % → ${estimatedSoc.end} %"
                                            else -> "Wird ungefähr ermittelt (Akkugröße fehlt)"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(useSoc, { next ->
                                    view.hap()
                                    if (next && estimatedSoc != null && edit?.socStart == null) {
                                        socRange = estimatedSoc.start.toFloat()..estimatedSoc.end.toFloat()
                                        full = estimatedSoc.end >= 100
                                    }
                                    useSoc = next
                                })
                            }
                            if (useSoc) {
                                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Start: $startPct %", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "+${endPct - startPct} %",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text("Ziel: $endPct %", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                    }
                                    RangeSlider(
                                        value = socRange,
                                        onValueChange = { r ->
                                            val s = r.start.roundToInt().coerceIn(0, 100).toFloat()
                                            val e = r.endInclusive.roundToInt().coerceIn(s.toInt(), 100).toFloat()
                                            if (s != socRange.start || e != socRange.endInclusive) {
                                                socRange = s..e
                                                full = e.roundToInt() >= 100
                                            }
                                        },
                                        valueRange = 0f..100f
                                    )
                                }
                            }
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    view.hap()
                                    val next = !full
                                    full = next
                                    if (ev && useSoc && next) {
                                        socRange = socRange.start.coerceAtMost(100f)..100f
                                    }
                                }
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(if (ev) "Voll geladen" else "Voll getankt", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    when {
                                        full && ev -> "Akku wurde auf 100 % geladen."
                                        full -> "Tank wurde bis Stopp der Zapfpistole gefüllt."
                                        ev -> "Verbrauchsberechnung ab nächster Vollladung"
                                        else -> "Verbrauchsberechnung ab nächster Volltankung"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(full, { next ->
                                view.hap()
                                full = next
                                if (ev && useSoc && next) {
                                    socRange = socRange.start.coerceAtMost(100f)..100f
                                }
                            })
                        }
                        Text(
                            fuel?.takeIf { it.first > 0 }?.let {
                                "= ${f(it.second / it.first, 3)} ${priceUnit(car)} · ${f(it.first)} ${energyUnit(car)} · ${f(it.second)} €"
                            } ?: "Zwei der drei Werte genügen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (ty == 2) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            expenseCats.forEach { c ->
                                FilterChip(cat == c, { view.hap(); cat = c }, { Text(c) }, Modifier.height(48.dp))
                            }
                        }
                        Field(tot, "Kosten (€)") { tot = it }
                        Field(note, "Notiz", text = true, last = true) { note = it }
                    }
                }
            }
            Button({
                val sPct = if (ev && useSoc) socRange.start.roundToInt().coerceIn(0, 100) else null
                val ePct = if (ev && useSoc && sPct != null) socRange.endInclusive.roundToInt().coerceIn(sPct, 100) else null
                persistEntry(ctx, st, car, scope, edit, type, date, k!!, fuel, selectedFuel, t, cat, note, full, sPct, ePct)
                view.hap(1)
                close()
            }, Modifier.fillMaxWidth().height(56.dp), enabled = ok) { Text("Speichern") }
            if (edit != null) {
                TextButton(
                    { view.hap(3); confirmDel = true },
                    Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Default.Delete, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Eintrag löschen")
                }
            }
        }
    }

    if (confirmDel && edit != null) {
        AlertDialog(
            { confirmDel = false },
            title = { Text("Eintrag löschen?") },
            confirmButton = {
                TextButton({
                    view.hap(2)
                    st.upsert(edit.copy(del = true))
                    st.trySync(scope)
                    confirmDel = false
                    close()
                }) { Text("Löschen") }
            },
            dismissButton = { TextButton({ confirmDel = false }) { Text("Abbrechen") } }
        )
    }
}

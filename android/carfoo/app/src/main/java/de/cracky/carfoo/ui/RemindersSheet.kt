@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
package de.cracky.carfoo

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.mutableLongStateOf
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

@Composable
fun ReminderAlertBanner(items: List<ReminderStatus>, modifier: Modifier, onClick: () -> Unit) {
    val hasOverdue = items.any { it.urgency == Urgency.OVERDUE }
    val bg = if (hasOverdue) MaterialTheme.colorScheme.errorContainer else OR.copy(alpha = .18f)
    val fg = if (hasOverdue) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
    Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = bg) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Default.NotificationsActive, null, tint = if (hasOverdue) MaterialTheme.colorScheme.error else OR)
            Column(Modifier.weight(1f)) {
                Text(
                    if (hasOverdue) "Fällige Erinnerungen" else "Bald fällig",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = fg
                )
                items.forEach { st ->
                    Text("${st.reminder.title}: ${reminderSummary(st)}", style = MaterialTheme.typography.bodySmall, color = fg)
                }
            }
        }
    }
}

@Composable
fun RemindersSheet(st: Store, car: Car, scope: CoroutineScope, close: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val km = curKm(car, st.entries)
    var editing by remember { mutableStateOf<Reminder?>(null) }
    var isNew by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) ReminderNotifier.checkAndNotify(ctx, st.cars, st.entries)
    }
    fun saveReminders(newList: List<Reminder>) {
        st.upsert(car.copy(reminders = newList))
        if (Build.VERSION.SDK_INT >= 33 && !ReminderNotifier.hasPermission(ctx) && newList.any { it.enabled }) {
            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            ReminderNotifier.checkAndNotify(ctx, st.cars, st.entries)
        }
        st.trySync(scope)
    }

    val hasTuv = car.reminders.any { it.kind == "tuv" }
    val hasOil = car.reminders.any { it.kind == "oil" }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(close, sheetState = sheetState) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Erinnerungen · ${car.name}", style = MaterialTheme.typography.titleLarge)
            Text(
                "Aktueller Stand: ${f(km.toDouble(), 0)} km",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!hasTuv) {
                    FilledTonalButton({
                        view.hap()
                        val lastTuv = st.entries
                            .filter { it.carId == car.id && !it.del && it.type == "expense" && it.cat.equals("TÜV", true) }
                            .maxByOrNull { it.date }
                        editing = defaultTuvReminder(lastTuv?.date ?: System.currentTimeMillis(), lastTuv?.km ?: km)
                        isNew = true
                    }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("TÜV") }
                }
                if (!hasOil && !isElectric(car)) {
                    FilledTonalButton({
                        view.hap()
                        val lastOil = st.entries
                            .filter { it.carId == car.id && !it.del && it.type == "expense" && it.cat.equals("Ölwechsel", true) }
                            .maxByOrNull { it.date }
                        editing = defaultOilReminder(lastOil?.date ?: System.currentTimeMillis(), lastOil?.km ?: km)
                        isNew = true
                    }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Ölwechsel") }
                }
                OutlinedButton({
                    view.hap()
                    editing = Reminder(
                        kind = "custom",
                        title = "",
                        months = 12,
                        kmInterval = 0,
                        lastDate = System.currentTimeMillis(),
                        lastKm = km
                    )
                    isNew = true
                }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Eigene") }
            }
            if (car.reminders.isEmpty()) {
                Text(
                    "Noch keine Erinnerungen eingerichtet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            car.reminders.forEach { r ->
                ReminderCard(
                    reminder = r,
                    status = evalReminder(r, km),
                    onToggle = { enabled ->
                        view.hap()
                        saveReminders(car.reminders.map { if (it.id == r.id) it.copy(enabled = enabled) else it })
                    },
                    onDone = {
                        view.hap(1)
                        saveReminders(car.reminders.map {
                            if (it.id == r.id) it.copy(lastDate = System.currentTimeMillis(), lastKm = km) else it
                        })
                    },
                    onEdit = {
                        view.hap()
                        editing = r
                        isNew = false
                    }
                )
            }
        }
    }

    editing?.let { rem ->
        ReminderEditDialog(
            rem = rem,
            isNew = isNew,
            dismiss = { editing = null },
            delete = if (isNew) null else { { saveReminders(car.reminders.filterNot { it.id == rem.id }); editing = null } },
            save = { updated ->
                val next = if (isNew) car.reminders + updated else car.reminders.map { if (it.id == updated.id) updated else it }
                saveReminders(next)
                editing = null
            }
        )
    }
}

@Composable
private fun ReminderCard(
    reminder: Reminder,
    status: ReminderStatus,
    onToggle: (Boolean) -> Unit,
    onDone: () -> Unit,
    onEdit: () -> Unit
) {
    val cardCol = when (status.urgency) {
        Urgency.OVERDUE -> MaterialTheme.colorScheme.errorContainer
        Urgency.DUE_SOON -> OR.copy(alpha = .18f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f)
    }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = cardCol) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(reminder.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    val interval = listOfNotNull(
                        reminder.months.takeIf { it > 0 }?.let { "alle $it Mon." },
                        reminder.kmInterval.takeIf { it > 0 }?.let { "alle ${f(it.toDouble(), 0)} km" }
                    ).joinToString(" / ")
                    if (interval.isNotEmpty()) {
                        Text(interval, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Switch(reminder.enabled, onToggle)
            }
            if (reminder.enabled) Text(reminderSummary(status), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onDone) {
                    Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Erledigt")
                }
                TextButton(onEdit) {
                    Icon(Icons.Default.Edit, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Bearbeiten")
                }
            }
        }
    }
}

@Composable
fun ReminderEditDialog(
    rem: Reminder,
    isNew: Boolean,
    dismiss: () -> Unit,
    delete: (() -> Unit)?,
    save: (Reminder) -> Unit
) {
    var title by remember { mutableStateOf(rem.title) }
    var months by remember { mutableStateOf(if (rem.months > 0) rem.months.toString() else "") }
    var kmInt by remember { mutableStateOf(if (rem.kmInterval > 0) rem.kmInterval.toString() else "") }
    var lastDate by remember { mutableLongStateOf(rem.lastDate) }
    var lastKm by remember { mutableStateOf(if (rem.lastKm > 0 || rem.lastDate > 0L) rem.lastKm.toString() else "") }
    var pickDate by remember { mutableStateOf(false) }

    if (pickDate) {
        AppDatePickerDialog(
            initialMillis = if (lastDate > 0L) lastDate else System.currentTimeMillis(),
            onDismiss = { pickDate = false },
            onConfirm = { selected ->
                lastDate = selected
                pickDate = false
            }
        )
    }

    val mVal = months.toIntOrNull() ?: 0
    val kVal = kmInt.toIntOrNull() ?: 0
    val valid = title.isNotBlank() && (mVal > 0 || kVal > 0)

    AlertDialog(
        dismiss,
        title = { Text(if (isNew) "Erinnerung anlegen" else "Erinnerung bearbeiten") },
        confirmButton = {
            TextButton({
                save(rem.copy(title = title.trim(), months = mVal, kmInterval = kVal, lastDate = lastDate, lastKm = lastKm.toIntOrNull() ?: 0))
            }, enabled = valid) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                delete?.let { TextButton(it) { Text("Löschen") } }
                TextButton(dismiss) { Text("Abbrechen") }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(title, "Bezeichnung", text = true) { title = it }
                Field(months, "Intervall (Monate)", false) { months = it }
                Field(kmInt, "Intervall (km)", false) { kmInt = it }
                OutlinedButton({ pickDate = true }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Default.CalendarMonth, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (lastDate > 0L) "Letzter Termin: ${dt(lastDate)}" else "Letztes Datum wählen")
                }
                Field(lastKm, "km-Stand beim letzten Mal", false, last = true) { lastKm = it }
            }
        }
    )
}

@file:OptIn(ExperimentalLayoutApi::class)
package de.cracky.carfoo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ElectricCar
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

@Composable
fun CarDialog(car: Car?, dismiss: () -> Unit, onDelete: (() -> Unit)?, save: (Car) -> Unit) {
    var name by remember { mutableStateOf(car?.name ?: "") }
    var fuel by remember { mutableStateOf(car?.fuel ?: FUELS[0]) }
    var canUseE10 by remember { mutableStateOf(car?.canUseE10 ?: false) }
    var tank by remember { mutableStateOf(car?.tank?.let { f(it, 0) } ?: "") }
    var km by remember { mutableStateOf(car?.km?.toString() ?: "") }

    AlertDialog(
        dismiss,
        title = { Text(if (car == null) "Neues Auto" else "Auto bearbeiten") },
        confirmButton = {
            TextButton({
                save(
                    (car ?: Car(name = "", fuel = "", tank = 0.0, km = 0)).copy(
                        name = name,
                        fuel = fuel,
                        canUseE10 = if (fuel == "Super E5") canUseE10 else false,
                        tank = tank.replace(',', '.').toDoubleOrNull() ?: 0.0,
                        km = km.toIntOrNull() ?: 0
                    )
                )
            }, enabled = name.isNotBlank()) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                onDelete?.let {
                    TextButton(it, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Text("Löschen")
                    }
                }
                TextButton(dismiss) { Text("Abbrechen") }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(name, "Name (z. B. Audi A1)", text = true) { name = it }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FUELS.forEach { x ->
                        FilterChip(
                            fuel == x,
                            {
                                fuel = x
                                if (x != "Super E5") canUseE10 = false
                            },
                            { Text(x) },
                            Modifier.height(48.dp)
                        )
                    }
                }
                if (fuel == "Super E5") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { canUseE10 = !canUseE10 }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Kann auch Super E10 tanken", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Beim Tanken zwischen E5 und E10 wählbar",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(canUseE10, { canUseE10 = it })
                    }
                } else if (fuel == "Super E10") {
                    Text(
                        "Kann automatisch auch Super E5 tanken.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Field(tank, if (fuel == ELECTRIC_FUEL) "Akkugröße (kWh)" else "Tankgröße (Liter)") { tank = it }
                Field(km, "Aktueller Kilometerstand", false, last = true) { km = it }
            }
        }
    )
}

@Composable
fun CarsScreen(st: Store, onReminders: (Car) -> Unit) {
    var edit by remember { mutableStateOf<Car?>(null) }
    var new by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(st.cars.filter { !it.del }, key = { it.id }) { c ->
            Surface(
                { edit = c },
                Modifier.fillMaxWidth().animateItem(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f)
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        if (isElectric(c)) Icons.Default.ElectricCar else Icons.Default.DirectionsCar,
                        null,
                        Modifier.size(28.dp),
                        MaterialTheme.colorScheme.primary
                    )
                    Column(Modifier.weight(1f)) {
                        Text(c.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${carFuelSummary(c)} · ${capacityShort(c)} ${f(c.tank, 0)} ${energyUnit(c)} · ${f(curKm(c, st.entries).toDouble(), 0)} km",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val rc = c.reminders.count { it.enabled }
                        if (rc > 0) {
                            Text(
                                "$rc aktive Erinnerung${if (rc == 1) "" else "en"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton({ onReminders(c) }) { Icon(Icons.Default.Notifications, "Erinnerungen") }
                }
            }
        }
        item {
            OutlinedButton({ new = true }, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(8.dp))
                Text("Auto hinzufügen")
            }
        }
    }

    if (new) {
        CarDialog(null, { new = false }, null) {
            st.upsert(it)
            if (st.sel.isEmpty()) { st.sel = it.id; st.pref() }
            st.trySync(scope)
            new = false
        }
    }
    edit?.let { c ->
        CarDialog(
            c,
            { edit = null },
            { st.upsert(c.copy(del = true)); st.trySync(scope); edit = null }
        ) {
            st.upsert(it)
            st.trySync(scope)
            edit = null
        }
    }
}

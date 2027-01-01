package de.cracky.carfoo

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(st: Store, car: Car?, onOpenReview: (Int) -> Unit) {
    val scope = rememberCoroutineScope()
    var pw by remember { mutableStateOf("") }
    var fuelKeyVisible by remember { mutableStateOf(false) }
    var providerExpanded by remember { mutableStateOf(false) }
    var fuelStatus by remember { mutableStateOf("") }
    var testingFuel by remember { mutableStateOf(false) }
    var showFuelSetupDialog by remember { mutableStateOf(false) }
    var fuelKeyDraft by remember { mutableStateOf("") }
    var fuelDialogKeyVisible by remember { mutableStateOf(false) }
    var backendExpanded by remember { mutableStateOf(false) }
    var fuelApiExpanded by remember { mutableStateOf(false) }
    val selectedProvider = fuelProviderById(st.fuelApiProvider)
    val selectedApiKey = st.fuelApiKeyFor(selectedProvider.id)
    val view = LocalView.current
    val ctx = LocalContext.current

    Column(
        Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(enabled = st.useBackend) {
                        view.hap()
                        backendExpanded = !backendExpanded
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Backend nutzen (Sync)", style = MaterialTheme.typography.titleMedium)
                    val backendSubtitle = if (st.useBackend && !backendExpanded) {
                        when {
                            st.status.isNotEmpty() -> st.status
                            st.user.isNotBlank() && st.token.isNotEmpty() -> "Angemeldet als ${st.user}"
                            st.user.isNotBlank() -> st.user
                            else -> "Zum Konfigurieren tippen"
                        }
                    } else {
                        "Server, Anmeldung & Sync"
                    }
                    Text(
                        backendSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (st.useBackend) {
                    Icon(
                        if (backendExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        if (backendExpanded) "Einklappen" else "Ausklappen",
                        Modifier.padding(end = 8.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(st.useBackend, {
                    view.hap()
                    st.useBackend = it
                    backendExpanded = it
                    st.pref()
                })
            }
            AnimatedVisibility(
                visible = st.useBackend && backendExpanded,
                enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(200)) + fadeOut(tween(150))
            ) {
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    st.url,
                    { st.url = it; st.pref() },
                    Modifier.fillMaxWidth(),
                    label = { Text("Server-Adresse") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
                OutlinedTextField(
                    st.user,
                    { st.user = it; st.pref() },
                    Modifier.fillMaxWidth(),
                    label = { Text("Benutzer") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
                OutlinedTextField(
                    pw,
                    { pw = it },
                    Modifier.fillMaxWidth(),
                    label = { Text("Passwort") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(14.dp)
                )
                Button({
                    st.status = "Verbinde…"
                    scope.launch(Dispatchers.IO) {
                        st.status = try {
                            if (pw.isNotEmpty() || st.token.isEmpty()) st.login(pw)
                            st.sync()
                            "Synchronisiert"
                        } catch (e: Exception) {
                            "Fehler: ${e.message}"
                        }
                    }
                }, Modifier.fillMaxWidth().height(56.dp)) {
                    Text(if (st.token.isEmpty()) "Anmelden" else "Synchronisieren")
                }
                if (st.status.isNotEmpty()) Text(st.status, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(enabled = st.useFuelApi) {
                        view.hap()
                        fuelApiExpanded = !fuelApiExpanded
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Tank- & Lade-API nutzen", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (st.useFuelApi && !fuelApiExpanded) "${selectedProvider.label} · ${st.fuelSearchRadius} km" else "Tankstellen, Ladesäulen & Favoriten",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (st.useFuelApi) {
                    Icon(
                        if (fuelApiExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        if (fuelApiExpanded) "Einklappen" else "Ausklappen",
                        Modifier.padding(end = 8.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(st.useFuelApi, { enabled ->
                    view.hap()
                    st.useFuelApi = enabled
                    fuelApiExpanded = enabled
                    st.pref()
                    if (enabled && st.fuelApiKeyFor(selectedProvider.id).isBlank()) {
                        fuelKeyDraft = ""
                        showFuelSetupDialog = true
                    }
                })
            }
            AnimatedVisibility(
                visible = st.useFuelApi && fuelApiExpanded,
                enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(200)) + fadeOut(tween(150))
            ) {
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ExposedDropdownMenuBox(
                    expanded = providerExpanded,
                    onExpandedChange = { providerExpanded = it }
                ) {
                    OutlinedTextField(
                        value = selectedProvider.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Anbieter") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = providerExpanded) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = providerExpanded,
                        onDismissRequest = { providerExpanded = false }
                    ) {
                        FUEL_PROVIDERS.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(p.label) },
                                onClick = {
                                    view.hap()
                                    st.fuelApiProvider = p.id
                                    st.pref()
                                    fuelStatus = ""
                                    providerExpanded = false
                                    if (st.fuelApiKeyFor(p.id).isBlank()) {
                                        fuelKeyDraft = ""
                                        showFuelSetupDialog = true
                                    }
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = selectedApiKey,
                    onValueChange = { st.setFuelApiKeyFor(selectedProvider.id, it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(selectedProvider.keyHint) },
                    singleLine = true,
                    visualTransformation = if (fuelKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton({ fuelKeyVisible = !fuelKeyVisible }) {
                            Icon(
                                if (fuelKeyVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                if (fuelKeyVisible) "Verbergen" else "Anzeigen"
                            )
                        }
                    },
                    shape = RoundedCornerShape(14.dp)
                )
                Text(
                    "Standard-Suchradius: ${st.fuelSearchRadius} km",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 5, 10, 15, 25).forEach { r ->
                        FilterChip(
                            selected = st.fuelSearchRadius == r,
                            onClick = { view.hap(); st.fuelSearchRadius = r; st.pref() },
                            label = { Text("$r") }
                        )
                    }
                }
                Button(
                    onClick = {
                        view.hap()
                        st.pref()
                        if (selectedApiKey.isBlank()) {
                            fuelStatus = "Bitte zuerst einen API-Key eingeben"
                            return@Button
                        }
                        testingFuel = true
                        fuelStatus = "Teste Verbindung…"
                        scope.launch {
                            fuelStatus = try {
                                st.testFuelApi(selectedProvider.id)
                            } catch (e: Exception) {
                                "Fehler: ${e.message}"
                            } finally {
                                testingFuel = false
                            }
                        }
                    },
                    enabled = !testingFuel,
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) {
                    Text(if (testingFuel) "Teste…" else "Verbindung testen")
                }
                if (fuelStatus.isNotEmpty()) {
                    Text(fuelStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        }
        if (car != null) {
            val years = availableReviewYears(car, st.entries.toList())
            val defaultYear = yearReviewTarget() ?: years.firstOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            OutlinedButton({ view.hap(); onOpenReview(defaultYear) }, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.Celebration, null)
                Spacer(Modifier.width(8.dp))
                Text("Jahresrückblick $defaultYear anzeigen")
            }
            Text(
                "Vom ${yearReviewWindowLabel()} erscheint der Jahresrückblick.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        OutlinedButton(
            {
                view.hap()
                ctx.startActivity(Intent(ctx, FeedbackActivity::class.java))
            },
            Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Default.Feedback, null)
            Spacer(Modifier.width(8.dp))
            Text("Feedback geben")
        }
    }

    if (showFuelSetupDialog) {
        val setupTitle = if (selectedProvider.isElectric) "OpenChargeMap einrichten" else "Tankstellen-API einrichten"
        AlertDialog(
            onDismissRequest = { showFuelSetupDialog = false },
            title = { Text(setupTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Möchtest du dich bei ${selectedProvider.label} registrieren, um einen API-Key zu erhalten, oder bereits einen Key eingeben?",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedButton(
                        onClick = {
                            view.hap()
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(selectedProvider.registerUrl)))
                            }.onFailure {
                                Toast.makeText(ctx, "Browser konnte nicht geöffnet werden", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.OpenInBrowser, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Bei ${selectedProvider.label} registrieren")
                    }
                    OutlinedTextField(
                        value = fuelKeyDraft,
                        onValueChange = { fuelKeyDraft = it.trim() },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(selectedProvider.keyHint) },
                        singleLine = true,
                        visualTransformation = if (fuelDialogKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton({ fuelDialogKeyVisible = !fuelDialogKeyVisible }) {
                                Icon(
                                    if (fuelDialogKeyVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    if (fuelDialogKeyVisible) "Verbergen" else "Anzeigen"
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        view.hap(1)
                        st.setFuelApiKeyFor(selectedProvider.id, fuelKeyDraft)
                        showFuelSetupDialog = false
                    },
                    enabled = fuelKeyDraft.isNotBlank()
                ) {
                    Text("Speichern")
                }
            },
            dismissButton = {
                TextButton({ showFuelSetupDialog = false }) {
                    Text("Später")
                }
            }
        )
    }
}

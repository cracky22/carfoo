@file:OptIn(ExperimentalLayoutApi::class)
package de.cracky.carfoo

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ElectricCar
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val STEP_WELCOME = 0
private const val STEP_CAR = 1
private const val STEP_EXTRAS = 2
private const val TOTAL_STEPS = 3

@Composable
fun OnboardingScreen(st: Store, onFinished: () -> Unit) {
    val view = LocalView.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var step by remember { mutableIntStateOf(STEP_WELCOME) }

    // Draft state for step 2 (First car)
    var createdCarId by remember { mutableStateOf<String?>(null) }
    var carName by remember { mutableStateOf("") }
    var carFuel by remember { mutableStateOf(FUELS[0]) }
    var canUseE10 by remember { mutableStateOf(false) }
    var carTank by remember { mutableStateOf("") }
    var carKm by remember { mutableStateOf("") }

    // Draft state for step 3 (Optional Sync & API)
    var pw by remember { mutableStateOf("") }
    var syncBusy by remember { mutableStateOf(false) }
    var syncMsg by remember { mutableStateOf("") }
    var syncOk by remember { mutableStateOf(false) }
    var keyVisible by remember { mutableStateOf(false) }

    val draftIsElectric = carFuel == ELECTRIC_FUEL
    val suggestedProvider = fuelProviderById(
        if (draftIsElectric) PROVIDER_OPENCHARGEMAP else PROVIDER_TANKERKOENIG
    )
    val apiKey = st.fuelApiKeyFor(suggestedProvider.id)

    fun saveCarIfPresent() {
        val trimmed = carName.trim()
        if (trimmed.isEmpty()) return
        val existing = createdCarId?.let { id -> st.cars.find { it.id == id } }
        val next = (existing ?: Car(name = "", fuel = "", tank = 0.0, km = 0)).copy(
            name = trimmed,
            fuel = carFuel,
            canUseE10 = if (carFuel == "Super E5") canUseE10 else false,
            tank = carTank.replace(',', '.').toDoubleOrNull() ?: 0.0,
            km = carKm.toIntOrNull() ?: 0,
            del = false
        )
        createdCarId = next.id
        st.upsert(next)
        st.sel = next.id
        st.fuelApiProvider = defaultFuelProviderFor(next)
        st.pref()
    }

    fun finish() {
        view.hap(1)
        st.pref()
        st.completeOnboarding()
        onFinished()
    }

    BackHandler(enabled = step > STEP_WELCOME) {
        view.hap()
        step -= 1
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            // Top bar: Back button + minimalist step dots + Skip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.width(48.dp), contentAlignment = Alignment.CenterStart) {
                    if (step > STEP_WELCOME) {
                        IconButton({ view.hap(); step -= 1 }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück")
                        }
                    }
                }
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(TOTAL_STEPS) { idx ->
                        val active = idx == step
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(if (active) 24.dp else 6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                )
                        )
                    }
                }
                Box(Modifier.width(88.dp), contentAlignment = Alignment.CenterEnd) {
                    if (step < STEP_EXTRAS) {
                        TextButton({ view.hap(); finish() }) {
                            Text("Überspringen", maxLines = 1)
                        }
                    }
                }
            }

            // Step content
            AnimatedContent(
                targetState = step,
                modifier = Modifier.weight(1f),
                transitionSpec = {
                    val forward = targetState > initialState
                    (slideInHorizontally(tween(260)) { if (forward) it / 4 else -it / 4 } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(200)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(150)))
                },
                label = "onboarding_step"
            ) { currentStep ->
                when (currentStep) {
                    STEP_WELCOME -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(96.dp)
                                    .clip(CircleShape)
                                    .background(colorResource(R.color.ic_launcher_background)),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.ic_launcher_fg),
                                    contentDescription = "carfoo",
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Spacer(Modifier.height(28.dp))
                            Text(
                                text = "Willkommen bei carfoo",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Verbrauch, Laden, Kosten und Reichweite einfach im Blick – lokal auf dem Gerät oder mit eigenem Sync.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    STEP_CAR -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    if (draftIsElectric) Icons.Default.ElectricCar else Icons.Default.DirectionsCar,
                                    null,
                                    Modifier.size(28.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column {
                                    Text(
                                        "Erstes Auto anlegen",
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "Kannst du später jederzeit ändern oder ergänzen.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Field(carName, "Name (z. B. Audi A1)", text = true) { carName = it }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FUELS.forEach { f ->
                                    FilterChip(
                                        selected = carFuel == f,
                                        onClick = {
                                            view.hap()
                                            carFuel = f
                                            if (f != "Super E5") canUseE10 = false
                                        },
                                        label = { Text(f) },
                                        modifier = Modifier.height(48.dp)
                                    )
                                }
                            }
                            if (carFuel == "Super E5") {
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
                            } else if (carFuel == "Super E10") {
                                Text(
                                    "Kann automatisch auch Super E5 tanken.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Field(
                                carTank,
                                if (draftIsElectric) "Akkugröße (kWh)" else "Tankgröße (Liter)"
                            ) { carTank = it }
                            Field(carKm, "Aktueller Kilometerstand", dec = false, last = true) { carKm = it }
                        }
                    }

                    STEP_EXTRAS -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                "Optionales",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Beides lässt sich auch später in den Einstellungen aktivieren.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))

                            // Optional Backend Sync card
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.CloudSync,
                                            null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text("Backend-Sync", style = MaterialTheme.typography.titleMedium)
                                            Text(
                                                "Daten sichern & geräteübergreifend nutzen",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(st.useBackend, {
                                            view.hap()
                                            st.useBackend = it
                                            st.pref()
                                        })
                                    }
                                    AnimatedVisibility(st.useBackend) {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                            OutlinedButton(
                                                onClick = {
                                                    view.hap()
                                                    syncBusy = true
                                                    syncOk = false
                                                    syncMsg = "Verbinde…"
                                                    scope.launch {
                                                        val result = withContext(Dispatchers.IO) {
                                                            try {
                                                                if (pw.isNotEmpty() || st.token.isEmpty()) st.login(pw)
                                                                st.sync()
                                                                true to "Synchronisiert"
                                                            } catch (e: Exception) {
                                                                false to "Fehler: ${e.message}"
                                                            }
                                                        }
                                                        syncBusy = false
                                                        syncOk = result.first
                                                        syncMsg = result.second
                                                        view.hap(if (result.first) 1 else 2)
                                                        if (result.first && st.sel.isEmpty()) {
                                                            st.cars.firstOrNull { !it.del }?.let {
                                                                st.sel = it.id
                                                                st.pref()
                                                            }
                                                        }
                                                    }
                                                },
                                                enabled = !syncBusy && st.user.isNotBlank(),
                                                modifier = Modifier.fillMaxWidth().height(48.dp),
                                                shape = RoundedCornerShape(14.dp)
                                            ) {
                                                if (syncOk) {
                                                    Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                                                    Spacer(Modifier.width(8.dp))
                                                }
                                                Text(if (syncBusy) "Verbinde…" else if (syncOk) "Verbunden" else "Anmelden & Sync")
                                            }
                                            if (syncMsg.isNotEmpty()) {
                                                Text(
                                                    syncMsg,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (syncOk) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Optional Fuel / EV Station API card
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            if (suggestedProvider.isElectric) Icons.Default.EvStation else Icons.Default.LocalGasStation,
                                            null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                if (suggestedProvider.isElectric) "Ladestationen-API" else "Tankstellen-API",
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                            Text(
                                                suggestedProvider.label,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(st.useFuelApi, { enabled ->
                                            view.hap()
                                            st.useFuelApi = enabled
                                            st.fuelApiProvider = suggestedProvider.id
                                            st.pref()
                                        })
                                    }
                                    AnimatedVisibility(st.useFuelApi) {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            OutlinedButton(
                                                onClick = {
                                                    view.hap()
                                                    runCatching {
                                                        ctx.startActivity(
                                                            Intent(Intent.ACTION_VIEW, Uri.parse(suggestedProvider.registerUrl))
                                                        )
                                                    }.onFailure {
                                                        Toast.makeText(ctx, "Browser konnte nicht geöffnet werden", Toast.LENGTH_SHORT).show()
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = RoundedCornerShape(14.dp)
                                            ) {
                                                Icon(Icons.Default.OpenInBrowser, null, Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text("API-Key registrieren")
                                            }
                                            OutlinedTextField(
                                                value = apiKey,
                                                onValueChange = { st.setFuelApiKeyFor(suggestedProvider.id, it) },
                                                modifier = Modifier.fillMaxWidth(),
                                                label = { Text(suggestedProvider.keyHint) },
                                                singleLine = true,
                                                visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                                trailingIcon = {
                                                    IconButton({ keyVisible = !keyVisible }) {
                                                        Icon(
                                                            if (keyVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                            if (keyVisible) "Verbergen" else "Anzeigen"
                                                        )
                                                    }
                                                },
                                                shape = RoundedCornerShape(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom action area
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (step) {
                    STEP_WELCOME -> {
                        Button(
                            onClick = { view.hap(); step = STEP_CAR },
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text("Los geht's")
                        }
                        TextButton(onClick = {
                            view.hap()
                            st.useBackend = true
                            st.pref()
                            step = STEP_EXTRAS
                        }) {
                            Text("Bereits Daten? Sync einrichten")
                        }
                    }

                    STEP_CAR -> {
                        Button(
                            onClick = {
                                view.hap()
                                saveCarIfPresent()
                                step = STEP_EXTRAS
                            },
                            enabled = carName.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text("Weiter")
                        }
                        TextButton(onClick = { view.hap(); step = STEP_EXTRAS }) {
                            Text("Später anlegen")
                        }
                    }

                    STEP_EXTRAS -> {
                        Button(
                            onClick = { finish() },
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text("Fertig")
                        }
                    }
                }
            }
        }
    }
}

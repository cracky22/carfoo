package de.cracky.carfoo

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

@Composable
fun SettingsScreen(st: Store, car: Car?, onOpenReview: (Int) -> Unit) {
    val scope = rememberCoroutineScope()
    var pw by remember { mutableStateOf("") }
    val view = LocalView.current
    val ctx = LocalContext.current

    Column(
        Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Backend nutzen (Sync)", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(st.useBackend, { view.hap(); st.useBackend = it; st.pref() })
        }
        AnimatedVisibility(st.useBackend) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
}

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package de.cracky.carfoo

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val GITHUB_REPO_URL = "https://github.com/cracky22/carfoo"

class FeedbackActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store(applicationContext)
        setContent {
            Theme {
                FeedbackScreen(
                    store = store,
                    onBack = { finish() }
                )
            }
        }
    }
}

@Composable
private fun FeedbackScreen(
    store: Store,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val ctx = LocalContext.current

    // false = Feature-Wunsch ("enhancement"), true = Bugreport ("bug")
    var isBug by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var submittedIssueUrl by remember { mutableStateOf<String?>(null) }
    var submittedIssueNumber by remember { mutableStateOf<Int?>(null) }

    val api = remember {
        ApiClient(
            baseUrl = { store.url },
            token = { store.token },
            onUnauthorized = { store.token = ""; store.pref() },
            onMetrics = { _, _ -> }
        )
    }

    val hasBackendLogin = store.useBackend && store.token.isNotBlank()
    val canSubmit = title.isNotBlank() && body.isNotBlank() && !sending

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Feedback geben") },
                navigationIcon = {
                    IconButton(onClick = { view.hap(); onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (submittedIssueUrl != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (submittedIssueNumber != null) {
                                "Issue #$submittedIssueNumber erstellt!"
                            } else {
                                "Feedback erfolgreich gesendet!"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "Vielen Dank für dein Feedback. Das GitHub-Issue wurde mit dem Tag „${if (isBug) "bug" else "enhancement"}“ angelegt.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        OutlinedButton(
                            onClick = {
                                view.hap()
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(submittedIssueUrl)))
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.OpenInBrowser, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Auf GitHub ansehen")
                        }
                        Button(
                            onClick = { view.hap(); onBack() },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Schließen")
                        }
                    }
                }
            } else {
                Text(
                    "Art des Feedbacks",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !isBug,
                        onClick = { view.hap(); isBug = false },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        icon = {
                            SegmentedButtonDefaults.Icon(active = !isBug) {
                                Icon(Icons.Default.Lightbulb, null, Modifier.size(18.dp))
                            }
                        }
                    ) {
                        Text("Feature-Wunsch")
                    }
                    SegmentedButton(
                        selected = isBug,
                        onClick = { view.hap(); isBug = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        icon = {
                            SegmentedButtonDefaults.Icon(active = isBug) {
                                Icon(Icons.Default.BugReport, null, Modifier.size(18.dp))
                            }
                        }
                    ) {
                        Text("Bugreport")
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; errorMsg = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Titel") },
                    placeholder = {
                        Text(if (isBug) "Kurze Beschreibung des Fehlers" else "Kurzer Name für deine Idee")
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )

                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it; errorMsg = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Beschreibung") },
                    placeholder = {
                        Text(
                            if (isBug) "Was ist passiert? Wie lässt sich der Fehler reproduzieren?"
                            else "Beschreibe deinen Feature-Wunsch so genau wie möglich."
                        )
                    },
                    minLines = 6,
                    shape = RoundedCornerShape(14.dp)
                )

                if (!hasBackendLogin) {
                    Text(
                        "Hinweis: Für den direkten Versand wird ein aktives Backend-Login benötigt (Einstellungen → Backend nutzen).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (errorMsg != null) {
                    Text(
                        errorMsg!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Button(
                    onClick = {
                        view.hap()
                        sending = true
                        errorMsg = null
                        val trimmedTitle = title.trim()
                        val trimmedBody = body.trim()
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching { api.submitFeedback(isBug, trimmedTitle, trimmedBody) }
                            }
                            sending = false
                            result.onSuccess { json ->
                                view.hap(1)
                                submittedIssueNumber = json.optInt("number").takeIf { it > 0 }
                                submittedIssueUrl = json.optString("url").ifBlank { "$GITHUB_REPO_URL/issues" }
                            }.onFailure { e ->
                                view.hap(2)
                                errorMsg = "Fehler beim Senden: ${e.message}"
                            }
                        }
                    },
                    enabled = canSubmit && hasBackendLogin,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (sending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Wird gesendet…")
                    } else {
                        Text("Absenden")
                    }
                }

                OutlinedButton(
                    onClick = {
                        view.hap()
                        val label = if (isBug) "bug" else "enhancement"
                        val url = Uri.parse("$GITHUB_REPO_URL/issues/new")
                            .buildUpon()
                            .appendQueryParameter("labels", label)
                            .appendQueryParameter("title", title.trim())
                            .appendQueryParameter("body", body.trim())
                            .build()
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, url))
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.OpenInBrowser, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Stattdessen in GitHub öffnen")
                    }
                }
            }
        }
    }
}

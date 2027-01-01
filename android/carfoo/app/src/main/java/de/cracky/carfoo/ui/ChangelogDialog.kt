package de.cracky.carfoo

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.xmlpull.v1.XmlPullParser

data class ChangelogRelease(
    val version: String,
    val code: Int?,
    val changes: List<String>
)

@Suppress("DEPRECATION")
fun currentAppVersion(ctx: Context): Pair<Int, String> {
    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.PackageInfoFlags.of(0))
    } else {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0)
    }
    val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        info.longVersionCode.toInt()
    } else {
        info.versionCode
    }
    val name = info.versionName ?: code.toString()
    return code to name
}

fun parseChangelog(ctx: Context): List<ChangelogRelease> {
    val parser = ctx.resources.getXml(R.xml.changelog)
    val releases = mutableListOf<ChangelogRelease>()
    var version = ""
    var code: Int? = null
    var changes = mutableListOf<String>()
    var inRelease = false
    var inChange = false
    val textBuf = StringBuilder()

    try {
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "release" -> {
                        inRelease = true
                        version = parser.getAttributeValue(null, "version").orEmpty().trim()
                        code = parser.getAttributeValue(null, "code")?.trim()?.toIntOrNull()
                        changes = mutableListOf()
                    }
                    "change" -> if (inRelease) {
                        inChange = true
                        textBuf.setLength(0)
                    }
                }
                XmlPullParser.TEXT -> if (inChange) {
                    textBuf.append(parser.text)
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "change" -> if (inChange) {
                        val line = textBuf.toString().trim()
                        if (line.isNotEmpty()) changes.add(line)
                        inChange = false
                    }
                    "release" -> if (inRelease) {
                        if (version.isNotEmpty() && changes.isNotEmpty()) {
                            releases.add(ChangelogRelease(version, code, changes))
                        }
                        inRelease = false
                    }
                }
            }
            event = parser.next()
        }
    } finally {
        parser.close()
    }
    return releases
}

fun pendingChangelogReleases(
    releases: List<ChangelogRelease>,
    lastCode: Int,
    currentCode: Int,
    currentName: String
): List<ChangelogRelease> {
    if (lastCode < 0 || currentCode <= lastCode) return emptyList()
    return releases.filter { release ->
        if (release.code != null) {
            release.code in (lastCode + 1)..currentCode
        } else {
            release.version == currentName
        }
    }
}

@Composable
fun ChangelogDialog(
    releases: List<ChangelogRelease>,
    title: String = "Was ist neu?",
    onDismiss: () -> Unit
) {
    val view = LocalView.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text(title) },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (releases.isEmpty()) {
                    Text(
                        "Keine Release Notes verfügbar.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    releases.forEachIndexed { index, release ->
                        if (index > 0) HorizontalDivider()
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Version ${release.version}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            release.changes.forEach { item ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        item,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ view.hap(1); onDismiss() }, Modifier.padding(end = 4.dp)) {
                Text("OK")
            }
        }
    )
}

package de.cracky.carfoo

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val ROAD = 64.dp
private val ROAD_HALF = 13.dp // halbe Fahrbahnbreite

fun Modifier.road(): Modifier = drawBehind {
    val rw = ROAD_HALF.toPx() * 2
    drawRect(Color(0xFF3A3A3A), Offset((size.width - rw) / 2, 0f), Size(rw, size.height))
    drawLine(
        Color.White,
        Offset(size.width / 2, 0f),
        Offset(size.width / 2, size.height),
        3.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 14f))
    )
}

@Composable
fun RoadRow(
    modifier: Modifier,
    color: Color,
    icon: ImageVector,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit
) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).clickable(onClick = onClick)) {
        Box(Modifier.width(ROAD).fillMaxHeight().road(), Alignment.Center) {
            Box(Modifier.size(36.dp).background(color, CircleShape), Alignment.Center) {
                Icon(icon, null, Modifier.size(20.dp), Color.White)
            }
        }
        content()
    }
}

@Composable
fun Timeline(
    st: Store,
    car: Car,
    onEdit: (Entry) -> Unit,
    onOpenReminders: () -> Unit,
    onOpenReview: (Int) -> Unit,
    reviewModifier: Modifier = Modifier
) {
    val allEntries = st.entries.toList()
    val list = chrono(allEntries.filter { it.carId == car.id && !it.del }).reversed()
    val cm = consMap(list)
    val mf = remember { SimpleDateFormat("MMMM yyyy", Locale.GERMANY) }
    val groups = list.groupBy { mf.format(Date(it.date)) }
    val km = curKm(car, allEntries)
    val dueRems = car.reminders.filter { it.enabled }.map { evalReminder(it, km) }
        .filter { it.urgency == Urgency.OVERDUE || it.urgency == Urgency.DUE_SOON }
    val autoReview = st.activeReviewYear(car, allEntries)?.let { calcYearReview(car, allEntries, it) }

    LazyColumn(contentPadding = PaddingValues(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 100.dp)) {
        if (autoReview != null) {
            item(key = "year_review") {
                YearReviewBanner(car, autoReview, Modifier.padding(start = 12.dp, bottom = 8.dp).then(reviewModifier)) { onOpenReview(autoReview.year) }
            }
        }
        if (dueRems.isNotEmpty()) {
            item(key = "rem_banner") {
                ReminderAlertBanner(dueRems, Modifier.padding(start = 12.dp, bottom = 8.dp), onOpenReminders)
            }
        }
        if (list.isEmpty()) item { Text("noch keine Einträge ┗( T﹏T )┛", Modifier.padding(32.dp)) }
        groups.forEach { (m, es) ->
            item(key = "m$m") {
                MonthHeaderRow(
                    car = car,
                    month = m,
                    entries = es,
                    avgCons = es.mapNotNull { cm[it.id] }.average().takeIf { !it.isNaN() },
                    modifier = Modifier.animateItem()
                )
            }
            items(es, key = { it.id }) { e ->
                TimelineEntryRow(
                    car = car,
                    entry = e,
                    cons = cm[e.id],
                    socRange = resolveEntrySocRange(car, e, allEntries),
                    modifier = Modifier.animateItem(),
                    onClick = { onEdit(e) }
                )
                HorizontalDivider(
                    Modifier.padding(start = ROAD / 2 + ROAD_HALF),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f)
                )
            }
        }
    }
}

@Composable
private fun MonthHeaderRow(
    car: Car,
    month: String,
    entries: List<Entry>,
    avgCons: Double?,
    modifier: Modifier = Modifier
) {
    val subCol = MaterialTheme.colorScheme.onSurfaceVariant
    // Monatskarte: beginnt direkt am rechten Fahrbahnrand
    Box(modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(Modifier.width(ROAD).fillMaxHeight().road())
        Surface(
            Modifier.fillMaxWidth().padding(start = ROAD / 2 + ROAD_HALF, top = 10.dp, bottom = 10.dp),
            shape = RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(month, style = MaterialTheme.typography.titleSmall)
                    avgCons?.let { Text("Ø ${f(it)} ${consUnit(car)}", style = MaterialTheme.typography.bodySmall, color = subCol) }
                }
                Text("${f(entries.sumOf { it.total })} €", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun TimelineEntryRow(
    car: Car,
    entry: Entry,
    cons: Double?,
    socRange: SocRange? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val sub = MaterialTheme.typography.bodyMedium
    val subCol = MaterialTheme.colorScheme.onSurfaceVariant
    val (col, ic) = when (entry.type) {
        "fuel" -> OR to if (isElectric(car)) Icons.Default.EvStation else Icons.Default.LocalGasStation
        "reading" -> PINK to Icons.Default.Speed
        else -> RED to Icons.Default.Build
    }
    val kmT = "${f(entry.km.toDouble(), 0)} km"
    RoadRow(modifier, col, ic, onClick) {
        Row(Modifier.weight(1f).padding(vertical = 12.dp, horizontal = 12.dp)) {
            // links: Art, Kilometer, Menge, Einheitspreis
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                Text(
                    when (entry.type) {
                        "fuel" -> fuelLabel(car, entry)
                        "reading" -> "Ablesung"
                        else -> entry.cat
                    },
                    style = MaterialTheme.typography.titleMedium
                )
                when (entry.type) {
                    "fuel" -> {
                        Text(
                            kmT + (cons?.let { " · ${f(it)} ${consUnit(car)}" } ?: if (!entry.full) " · ${partialLabel(car)}" else ""),
                            style = sub,
                            color = subCol
                        )
                        val socText = socRange?.let { r ->
                            " · " + (if (r.estimated) "~" else "") + "${r.start}–${r.end} %"
                        } ?: ""
                        Text("${f(entry.liters)} ${energyUnit(car)} · ${f(entry.total / entry.liters, 3)} ${priceUnit(car)}$socText", style = sub, color = subCol)
                    }
                    "expense" -> Text(kmT + if (entry.note.isNotBlank()) " · ${entry.note}" else "", style = sub, color = subCol)
                    else -> Text(kmT, style = sub, color = subCol)
                }
            }
            // rechts: Preis, darunter Datum
            Column(horizontalAlignment = Alignment.End) {
                if (entry.total > 0) {
                    Text("${f(entry.total)} €", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                Text(dt(entry.date), style = MaterialTheme.typography.bodySmall, color = subCol)
            }
        }
    }
}

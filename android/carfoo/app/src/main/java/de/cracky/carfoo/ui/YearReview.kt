@file:OptIn(ExperimentalLayoutApi::class)
package de.cracky.carfoo

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val REVIEW_MONTH_INITIALS = listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")

private fun pctDelta(cur: Double, prev: Double?): Double? =
    if (prev != null && prev > 0) (cur - prev) / prev * 100 else null

private fun deltaLabel(pct: Double): String =
    (if (pct > 0) "▲ +" else if (pct < 0) "▼ " else "• ") + f(pct, 0) + " %"

@Composable
fun YearReviewBanner(car: Car, r: YearReview, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ev = isElectric(car)
    // Farben stehen in res/values/colors.xml (hell) bzw. res/values-night/colors.xml (dunkel)
    val gStart = colorResource(R.color.year_review_gradient_start)
    val gEnd = colorResource(R.color.year_review_gradient_end)
    val onC = colorResource(R.color.year_review_on_gradient)
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(gStart, gEnd)))
            .clickable {
                view.hap(3)
                scope.launch {
                    delay(90)
                    view.hap(0)
                    delay(65)
                    view.hap(0)
                    delay(80)
                    view.hap(0)
                }
                onClick()
            }
            .padding(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(onC.copy(alpha = .12f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Celebration, null, tint = onC)
                }
                Column(Modifier.weight(1f)) {
                    Text("Dein Jahresrückblick", style = MaterialTheme.typography.labelMedium, color = onC.copy(alpha = .75f))
                    Text("${r.year}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = onC)
                }
                Icon(Icons.Default.KeyboardArrowRight, null, tint = onC.copy(alpha = .75f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BannerStat("${f(r.distKm.toDouble(), 0)} km", "gefahren", Modifier.weight(1f))
                BannerStat("${f(r.totalCost, 0)} €", "Gesamtkosten", Modifier.weight(1f))
                BannerStat(
                    r.avgCons?.let { "${f(it, 1)} ${energyUnit(car)}" } ?: "${r.refuels}×",
                    if (r.avgCons != null) "Ø pro 100 km" else if (ev) "geladen" else "getankt",
                    Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun BannerStat(value: String, label: String, modifier: Modifier = Modifier) {
    val onC = colorResource(R.color.year_review_on_gradient)
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(onC.copy(alpha = .08f)).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = onC, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = onC.copy(alpha = .75f), maxLines = 1)
    }
}

@Composable
fun YearReviewDialog(car: Car, all: List<Entry>, year: Int, dismiss: () -> Unit) {
    var shown by remember { mutableStateOf(year) }
    val choices = (availableReviewYears(car, all) + year).distinct().sortedDescending()
    val r = calcYearReview(car, all, shown)
    AlertDialog(
        dismiss,
        icon = { Icon(Icons.Default.Celebration, null) },
        title = { Text("Jahresrückblick $shown") },
        confirmButton = { TextButton(dismiss) { Text("Schließen") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(car.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (choices.size > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        choices.forEach { y -> FilterChip(shown == y, { shown = y }, { Text("$y") }) }
                    }
                }
                if (r == null) {
                    Text("Für $shown liegen noch keine Einträge für ${car.name} vor.")
                } else {
                    val ev = isElectric(car)
                    ReviewHero(car, r)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReviewTile("Strecke", "${f(r.distKm.toDouble(), 0)} km", pctDelta(r.distKm.toDouble(), r.prevDistKm?.toDouble()), Modifier.weight(1f))
                        ReviewTile(if (ev) "Ladevorgänge" else "Tankvorgänge", "${r.refuels}×", null, Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReviewTile("Ø Verbrauch", r.avgCons?.let { "${f(it)} ${consUnit(car)}" } ?: "-", null, Modifier.weight(1f))
                        ReviewTile("Ø ${priceLabel(car)}", r.avgPpl?.let { "${f(it, 3)} ${priceUnit(car)}" } ?: "-", null, Modifier.weight(1f))
                    }
                    ReviewMonthChart(r.monthlyCosts)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReviewRow(if (ev) "Geladen gesamt" else "Getankt gesamt", "${f(r.liters)} ${energyUnit(car)}")
                        ReviewRow("Kosten pro km", r.costPerKm?.let { "${f(it)} €/km" } ?: "-")
                        r.topMonth?.let { ReviewRow("Teuerster Monat", it) }
                        ReviewRow("Einträge gesamt", "${r.entryCount}")
                    }
                }
            }
        }
    )
}

@Composable
private fun ReviewHero(car: Car, r: YearReview) {
    val cs = MaterialTheme.colorScheme
    val onC = cs.onPrimaryContainer
    val fuelShare = if (r.totalCost > 0) (r.fuelCost / r.totalCost).toFloat().coerceIn(0f, 1f) else 0f
    Surface(shape = RoundedCornerShape(20.dp), color = cs.primaryContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Gesamtkosten", style = MaterialTheme.typography.labelMedium, color = onC.copy(alpha = .75f))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${f(r.totalCost)} €", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = onC)
                pctDelta(r.totalCost, r.prevTotalCost)?.let {
                    Text(
                        "${deltaLabel(it)} vs. ${r.year - 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = onC.copy(alpha = .85f),
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))) {
                Box(Modifier.weight(fuelShare.coerceAtLeast(.001f)).fillMaxHeight().background(cs.primary))
                Box(Modifier.weight((1f - fuelShare).coerceAtLeast(.001f)).fillMaxHeight().background(onC.copy(alpha = .25f)))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${if (isElectric(car)) "Strom" else "Sprit"} ${f(r.fuelCost)} €", style = MaterialTheme.typography.labelSmall, color = onC)
                Text("Sonstiges ${f(r.expenseCost)} €", style = MaterialTheme.typography.labelSmall, color = onC)
            }
        }
    }
}

@Composable
private fun ReviewTile(label: String, value: String, deltaPct: Double?, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            deltaPct?.let {
                Text("${deltaLabel(it)} vs. Vorjahr", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun ReviewMonthChart(values: List<Double>) {
    val max = values.maxOrNull()?.takeIf { it > 0 } ?: return
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Kosten pro Monat", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().height(72.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
            values.forEach { v ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight((v / max).toFloat().coerceIn(.03f, 1f))
                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        .background(if (v == max) cs.primary else cs.primary.copy(alpha = .35f))
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            REVIEW_MONTH_INITIALS.forEach {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ReviewRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

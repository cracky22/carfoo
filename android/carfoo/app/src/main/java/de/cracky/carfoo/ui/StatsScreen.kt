package de.cracky.carfoo

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun LineChart(
    pts: List<Pair<Long, Double>>,
    unit: String,
    formatX: (Long) -> String = ::dt
) {
    val view = LocalView.current
    if (pts.size < 2) {
        Text("zu wenig Daten", Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val prog = remember(pts) { Animatable(0f) }
    LaunchedEffect(pts) { prog.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    var sel by remember(pts) { mutableIntStateOf(pts.lastIndex) }
    val mn = pts.minOf { it.second }
    val mx = pts.maxOf { it.second }
    val rg = if (mx > mn) mx - mn else 1.0
    val col = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)
    fun xs(i: Int, w: Float) = 24f + i * (w - 48f) / (pts.size - 1)
    fun pick(x: Float, w: Int) = ((x - 24f) / (w - 48f) * (pts.size - 1)).roundToInt().coerceIn(0, pts.lastIndex)

    Text("${f(pts[sel].second)} $unit · ${formatX(pts[sel].first)}", style = MaterialTheme.typography.titleMedium, color = col)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(220.dp)
            .pointerInput(pts) {
                detectTapGestures { o ->
                    val q = pick(o.x, size.width)
                    if (q != sel) { view.hap(); sel = q }
                }
            }
            .pointerInput(pts) {
                detectHorizontalDragGestures { c, _ ->
                    val q = pick(c.position.x, size.width)
                    if (q != sel) { view.hap(); sel = q }
                }
            }
    ) {
        val w = size.width
        val h = size.height
        fun yy(v: Double) = h - 24f - ((v - mn) / rg).toFloat() * (h - 48f)
        for (g in 0..3) {
            drawLine(grid, Offset(0f, 24f + g * (h - 48f) / 3), Offset(w, 24f + g * (h - 48f) / 3))
        }
        val path = Path().apply {
            pts.forEachIndexed { i, p ->
                if (i == 0) moveTo(xs(i, w), yy(p.second)) else lineTo(xs(i, w), yy(p.second))
            }
        }
        clipRect(0f, 0f, w * prog.value, h) {
            val fill = Path().apply {
                addPath(path)
                lineTo(xs(pts.lastIndex, w), h)
                lineTo(xs(0, w), h)
                close()
            }
            drawPath(fill, col.copy(alpha = .12f))
            drawPath(path, col, style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            pts.forEachIndexed { i, p -> drawCircle(col, 6f, Offset(xs(i, w), yy(p.second))) }
        }
        val sx = xs(sel, w)
        drawLine(col.copy(alpha = .4f), Offset(sx, 0f), Offset(sx, h), 2f)
        drawCircle(col, 15f, Offset(sx, yy(pts[sel].second)))
        drawCircle(Color.White, 7f, Offset(sx, yy(pts[sel].second)))
    }
}

@Composable
fun StatCard(t: String, v: String, on: Boolean, mod: Modifier, click: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val bg by animateColorAsState(
        if (on) cs.primaryContainer else cs.surfaceVariant.copy(alpha = .6f),
        tween(300),
        label = "c"
    )
    val border by animateColorAsState(
        if (on) cs.primary else cs.primary.copy(alpha = 0f),
        tween(300),
        label = "b"
    )
    val labelColor by animateColorAsState(
        if (on) cs.onPrimaryContainer else cs.onSurfaceVariant,
        tween(300),
        label = "l"
    )
    val valueColor by animateColorAsState(
        if (on) cs.onPrimaryContainer else cs.onSurface,
        tween(300),
        label = "v"
    )
    val view = LocalView.current
    Surface(
        onClick = { view.hap(); click() },
        modifier = mod,
        shape = RoundedCornerShape(16.dp),
        color = bg,
        contentColor = valueColor,
        border = BorderStroke(1.5.dp, border)
    ) {
        Column(Modifier.padding(14.dp).heightIn(min = 56.dp)) {
            Text(t, style = MaterialTheme.typography.labelMedium, color = labelColor)
            Spacer(Modifier.height(4.dp))
            Text(v, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = valueColor)
        }
    }
}

@Composable
fun StatsScreen(st: Store, car: Car, reviewModifier: Modifier = Modifier, onOpenReview: (Int) -> Unit) {
    val allEntries = st.entries.toList()
    // Recompose when calibration or debug options change
    val calVer = st.calVersion
    val calFactor = remember(car.id, calVer) { st.calFactor(car.id) }
    val manualDailyKm = st.dailyKmOverrideValue()
    val smartOn = st.debugSmartAnalysis
    val s = calc(car, allEntries, dailyKmOverride = manualDailyKm, calFactor = calFactor)
    val analysis = if (smartOn) {
        analyzeFuel(
            car = car,
            all = allEntries,
            dailyKmOverride = manualDailyKm,
            calFactor = calFactor,
            calibratedEntryId = st.calEntryId(car.id),
            useSmartAvg = true
        )
    } else null

    var metric by remember { mutableStateOf("cons") }
    val data = when (metric) {
        "cons" -> s.cons
        "ppl" -> filterPriceChanges(s.ppl)
        "cost" -> s.monthly
        else -> s.kms
    }
    val formatX: (Long) -> String = if (metric == "ppl") { { formatTimeOrDate(it) } } else ::dt
    val (unit, title) = when (metric) {
        "cons" -> consUnit(car) to "Verbrauch"
        "ppl" -> priceUnit(car) to priceLabel(car)
        "cost" -> "€" to "Kosten pro Monat"
        else -> "km" to "Kilometerstand"
    }
    fun fmt(v: Double?, u: String, d: Int = 2) = v?.let { "${f(it, d)} $u" } ?: "-"

    val ev = isElectric(car)
    val nextRefuelText = if (analysis != null) {
        val rf = analysis.refuelNowKm
        when {
            rf == null -> "-"
            rf <= 0.0 -> if (ev) "Jetzt laden!" else "Jetzt tanken!"
            else -> "in ~${f(rf, 0)} km" + (analysis.refuelDate?.let { "\nca. ${dt(it)}" } ?: "")
        }
    } else {
        s.refuel?.let { "in ~${f(maxOf(0.0, it), 0)} km" } ?: "-"
    }
    val emptyText = if (analysis != null) {
        (analysis.remNowKm?.let { "in ~${f(maxOf(0.0, it), 0)} km" } ?: "-") +
            (analysis.emptyDate?.let { "\nca. ${dt(it)}" } ?: "")
    } else {
        val days = if (s.rem != null && s.perDay > 0) {
            "\nca. " + dt(System.currentTimeMillis() + (s.rem / s.perDay * MS_PER_DAY).toLong())
        } else ""
        (s.rem?.let { "in ~${f(maxOf(0.0, it), 0)} km" } ?: "-") + days
    }
    val autoReview = st.activeReviewYear(car, allEntries)?.let { calcYearReview(car, allEntries, it) }
    val calSuffix = if (calFactor != 1.0) " (Kal.)" else ""
    val nextLabel = if (ev) "Nächstes Laden" else "Nächstes Tanken"
    val emptyLabel = if (ev) "Akku leer ca." else "Tank leer ca."
    val cards = listOf(
        Triple(if (smartOn) "Ø Verbrauch (gew.)" else "Ø Verbrauch", fmt(analysis?.smartAvg ?: s.avg, consUnit(car)), "cons"),
        Triple("Letzter Verbrauch", fmt(s.cons.lastOrNull()?.second, consUnit(car)), "cons"),
        Triple("Ø ${priceLabel(car)}", fmt(s.ppl.map { it.second }.average().takeIf { !it.isNaN() }, priceUnit(car), 3), "ppl"),
        Triple("Kosten gesamt", fmt(s.total, "€"), "cost"),
        Triple("Kosten pro km", fmt(s.perKm, "€"), "cost"),
        Triple("Kilometerstand", "${f(curKm(car, allEntries).toDouble(), 0)} km", "km"),
        Triple("Gesamtstrecke", "${f(s.dist.toDouble(), 0)} km", "km"),
        Triple((if (smartOn) "$nextLabel*" else nextLabel) + calSuffix, nextRefuelText, "km"),
        Triple((if (smartOn) "$emptyLabel*" else emptyLabel) + calSuffix, emptyText, "km")
    )

    LazyColumn(
        contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (autoReview != null) {
            item(key = "year_review") { YearReviewBanner(car, autoReview, reviewModifier) { onOpenReview(autoReview.year) } }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                LineChart(data, unit, formatX)
            }
        }
        items(cards.chunked(2)) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                row.forEach { (t, v, k) -> StatCard(t, v, metric == k, Modifier.weight(1f).fillMaxHeight()) { metric = k } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

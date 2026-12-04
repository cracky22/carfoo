@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
package de.cracky.carfoo

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/** Haptik: 0 = Tick, 1 = Bestätigung, 2 = Ablehnung, 3 = langer Klick */
fun View.hap(kind: Int = 0) {
    val api30 = Build.VERSION.SDK_INT >= 30
    performHapticFeedback(when (kind) {
        1 -> if (api30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
        2 -> if (api30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        3 -> HapticFeedbackConstants.LONG_PRESS
        else -> HapticFeedbackConstants.CLOCK_TICK
    })
}
val FUELS = listOf("Super E5", "Super E10", "Super Plus", "Diesel", "LPG")
val OR = Color(0xFFFF9800); val PINK = Color(0xFFC2185B); val RED = Color(0xFFE64A19)

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val st = Store(applicationContext)
        setContent { Theme { App(st) } }
    }
}

@Composable fun Theme(c: @Composable () -> Unit) {
    val cs = if (isSystemInDarkTheme()) darkColorScheme(primary = Color(0xFF4DD0E1), onPrimary = Color(0xFF00363D))
    else lightColorScheme(primary = Color(0xFF00838F))
    MaterialTheme(cs, content = c)
}

@Composable fun App(st: Store) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val ctx = LocalContext.current
    var refreshing by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(if (st.cars.none { !it.del }) 2 else 0) }
    var sheet by remember { mutableStateOf(false) }
    val cars = st.cars.filter { !it.del }
    val car = cars.find { it.id == st.sel } ?: cars.firstOrNull()
    LaunchedEffect(Unit) { st.trySync(scope) }
    Scaffold(
        topBar = { if (tab < 2) TopBar(st, cars, car) },
        bottomBar = {
            NavigationBar {
                listOf("Verlauf" to Icons.Default.Timeline, "Statistik" to Icons.Default.BarChart, "Autos" to Icons.Default.DirectionsCar, "Einstellungen" to Icons.Default.Settings)
                    .forEachIndexed { i, (n, ic) -> NavigationBarItem(tab == i, { if (tab != i) view.hap(); tab = i }, { Icon(ic, n) }, label = { Text(n, maxLines = 1) }) }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(tab < 2 && car != null, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                FloatingActionButton({ view.hap(); sheet = true }, Modifier.size(64.dp)) { Icon(Icons.Default.Add, "Neu") }
            }
        }
    ) { pad ->
        PullToRefreshBox(refreshing, {
            view.hap()
            if (st.canSync()) {
                refreshing = true
                scope.launch {
                    val ok = st.syncNow()
                    refreshing = false
                    view.hap(if (ok) 1 else 2)
                    if (!ok) Toast.makeText(ctx, st.status, Toast.LENGTH_LONG).show()
                }
            } else Toast.makeText(ctx, "Sync nicht eingerichtet (Einstellungen)", Toast.LENGTH_SHORT).show()
        }, Modifier.padding(pad)) {
            AnimatedContent(tab, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) }, label = "tab") { t ->
                when {
                    t == 2 -> CarsScreen(st)
                    t == 3 -> SettingsScreen(st)
                    car == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { Text("noch kein Auto da ¬_¬") }
                    t == 0 -> Timeline(st, car)
                    else -> StatsScreen(st, car)
                }
            }
        }
    }
    if (sheet && car != null) EntrySheet(st, car, scope) { sheet = false }
}

@Composable fun TopBar(st: Store, cars: List<Car>, car: Car?) {
    var open by remember { mutableStateOf(false) }
    TopAppBar(
        title = {
            Box {
                Row(Modifier.clip(RoundedCornerShape(16.dp)).clickable { open = true }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(car?.name ?: "Kein Auto", fontWeight = FontWeight.Bold)
                        Text("${car?.fuel ?: ""} - ${car?.km ?: 0} km", style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Default.ArrowDropDown, null)
                }
                DropdownMenu(open, { open = false }) {
                    cars.forEach { c -> DropdownMenuItem({ Text(c.name) }, { st.sel = c.id; st.pref(); open = false }) }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primary, titleContentColor = MaterialTheme.colorScheme.onPrimary)
    )
}

// ---------- Verlauf als Straße ----------
@Composable fun RoadRow(modifier: Modifier, color: Color, icon: ImageVector, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).clickable(onClick = onClick)) {
        Box(Modifier.width(64.dp).fillMaxHeight().drawBehind {
            val rw = 26.dp.toPx()
            drawRect(Color(0xFF3A3A3A), Offset((size.width - rw) / 2, 0f), Size(rw, size.height))
            drawLine(Color.White, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 14f)))
        }, Alignment.Center) {
            Box(Modifier.size(44.dp).background(color, CircleShape), Alignment.Center) { Icon(icon, null, tint = Color.White) }
        }
        content()
    }
}

@Composable fun Timeline(st: Store, car: Car) {
    val list = st.entries.filter { it.carId == car.id && !it.del }.sortedWith(compareByDescending<Entry> { it.km }.thenByDescending { it.date })
    val cm = consMap(list)
    val mf = SimpleDateFormat("MMMM yyyy", Locale.GERMANY)
    val groups = list.groupBy { mf.format(java.util.Date(it.date)) }
    var del by remember { mutableStateOf<Entry?>(null) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 100.dp)) {
        if (list.isEmpty()) item { Text("noch keine Einträge ┗( T﹏T )┛", Modifier.padding(32.dp)) }
        groups.forEach { (m, es) ->
            item(key = "m$m") {
                val avg = es.mapNotNull { cm[it.id] }.average().takeIf { !it.isNaN() }
                RoadRow(Modifier.animateItem(), Color.Transparent, Icons.Default.Timeline, {}) {
                    Card(Modifier.weight(1f).padding(vertical = 8.dp, horizontal = 8.dp), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.padding(16.dp)) {
                            Text(m.uppercase(), style = MaterialTheme.typography.labelLarge)
                            Text("${f(es.sumOf { it.total })} €" + (avg?.let { " - ${f(it)} L/100km" } ?: ""), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
            items(es, key = { it.id }) { e ->
                val (col, ic) = when (e.type) { "fuel" -> OR to Icons.Default.LocalGasStation; "reading" -> PINK to Icons.Default.Speed; else -> RED to Icons.Default.Build }
                RoadRow(Modifier.animateItem(), col, ic, { view.hap(3); del = e }) {
                    Row(Modifier.weight(1f).padding(vertical = 14.dp, horizontal = 8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(when (e.type) { "fuel" -> car.fuel; "reading" -> "${e.km} km"; else -> e.cat }, style = MaterialTheme.typography.titleLarge)
                            val sub = when (e.type) {
                                "fuel" -> "${e.km} km - ${f(e.liters)} L - ${f(e.total / e.liters, 3)} €/L" + (cm[e.id]?.let { " - ${f(it)} L/100km" } ?: "")
                                "expense" -> "${e.km} km" + if (e.note.isNotBlank()) " - ${e.note}" else ""
                                else -> ""
                            }
                            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            if (e.total > 0) Text("${f(e.total)} €", style = MaterialTheme.typography.titleLarge)
                            Text(dt(e.date), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(start = 72.dp))
            }
        }
    }
    del?.let { e ->
        AlertDialog({ del = null }, confirmButton = { TextButton({ view.hap(2); st.upsert(e.copy(del = true)); st.trySync(scope); del = null }) { Text("Löschen") } },
            dismissButton = { TextButton({ del = null }) { Text("Abbrechen") } }, title = { Text("Eintrag löschen?") })
    }
}

// ---------- Statistik ----------
@Composable fun LineChart(pts: List<Pair<Long, Double>>, unit: String) {
    val view = LocalView.current
    if (pts.size < 2) { Text("zu wenig Daten", Modifier.padding(vertical = 24.dp)); return }
    val prog = remember(pts) { Animatable(0f) }
    LaunchedEffect(pts) { prog.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    var sel by remember(pts) { mutableIntStateOf(pts.lastIndex) }
    val mn = pts.minOf { it.second }; val mx = pts.maxOf { it.second }; val rg = if (mx > mn) mx - mn else 1.0
    val col = MaterialTheme.colorScheme.primary; val grid = MaterialTheme.colorScheme.outlineVariant
    fun xs(i: Int, w: Float) = 24f + i * (w - 48f) / (pts.size - 1)
    fun pick(x: Float, w: Int) = ((x - 24f) / (w - 48f) * (pts.size - 1)).roundToInt().coerceIn(0, pts.lastIndex)
    Text("${f(pts[sel].second)} $unit - ${dt(pts[sel].first)}", style = MaterialTheme.typography.titleMedium, color = col)
    Canvas(Modifier.fillMaxWidth().height(240.dp)
        .pointerInput(pts) { detectTapGestures { o -> val q = pick(o.x, size.width); if (q != sel) { view.hap(); sel = q } } }
        .pointerInput(pts) { detectHorizontalDragGestures { c, _ -> val q = pick(c.position.x, size.width); if (q != sel) { view.hap(); sel = q } } }) {
        val w = size.width; val h = size.height
        fun yy(v: Double) = h - 24f - ((v - mn) / rg).toFloat() * (h - 48f)
        for (g in 0..3) drawLine(grid, Offset(0f, 24f + g * (h - 48f) / 3), Offset(w, 24f + g * (h - 48f) / 3))
        val path = Path().apply { pts.forEachIndexed { i, p -> if (i == 0) moveTo(xs(i, w), yy(p.second)) else lineTo(xs(i, w), yy(p.second)) } }
        clipRect(0f, 0f, w * prog.value, h) {
            val fill = Path().apply { addPath(path); lineTo(xs(pts.lastIndex, w), h); lineTo(xs(0, w), h); close() }
            drawPath(fill, col.copy(alpha = .15f))
            drawPath(path, col, style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            pts.forEachIndexed { i, p -> drawCircle(col, 7f, Offset(xs(i, w), yy(p.second))) }
        }
        val sx = xs(sel, w)
        drawLine(col.copy(alpha = .4f), Offset(sx, 0f), Offset(sx, h), 2f)
        drawCircle(col, 15f, Offset(sx, yy(pts[sel].second))); drawCircle(Color.White, 7f, Offset(sx, yy(pts[sel].second)))
    }
}

@Composable fun StatCard(t: String, v: String, on: Boolean, mod: Modifier, click: () -> Unit) {
    val c by animateColorAsState(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant, tween(300), label = "c")
    val view = LocalView.current
    Card({ view.hap(); click() }, mod, colors = CardDefaults.cardColors(c)) {
        Column(Modifier.padding(16.dp).heightIn(min = 64.dp)) {
            Text(t, style = MaterialTheme.typography.labelLarge)
            Text(v, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable fun StatsScreen(st: Store, car: Car) {
    val s = calc(car, st.entries.toList())
    var m by remember { mutableStateOf("cons") }
    val data = when (m) { "cons" -> s.cons; "ppl" -> s.ppl; "cost" -> s.monthly; else -> s.kms }
    val (unit, title) = when (m) { "cons" -> "L/100km" to "Verbrauch"; "ppl" -> "€/L" to "Literpreis"; "cost" -> "€" to "Kosten pro Monat"; else -> "km" to "Kilometerstand" }
    fun n(v: Double?, u: String, d: Int = 2) = v?.let { "${f(it, d)} $u" } ?: "-"
    val days = if (s.rem != null && s.perDay > 0) "\nca. " + dt(System.currentTimeMillis() + (s.rem / s.perDay * 86400000).toLong()) else ""
    val cards = listOf(
        Triple("Ø Verbrauch", n(s.avg, "L/100km"), "cons"),
        Triple("Letzter Verbrauch", n(s.cons.lastOrNull()?.second, "L/100km"), "cons"),
        Triple("Ø Literpreis", n(s.ppl.map { it.second }.average().takeIf { !it.isNaN() }, "€/L", 3), "ppl"),
        Triple("Kosten gesamt", n(s.total, "€"), "cost"),
        Triple("Kosten pro km", n(s.perKm, "€"), "cost"),
        Triple("Kilometerstand", "${car.km} km", "km"),
        Triple("Gesamtstrecke", "${s.dist} km", "km"),
        Triple("Nächstes Tanken", s.refuel?.let { "in ~${f(maxOf(0.0, it), 0)} km" } ?: "-", "km"),
        Triple("Tank leer ca.", (s.rem?.let { "in ~${f(maxOf(0.0, it), 0)} km" } ?: "-") + days, "km"))
    LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 100.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) { Text(title, style = MaterialTheme.typography.titleLarge); LineChart(data, unit) } }
        }
        items(cards.chunked(2)) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                row.forEach { (t, v, k) -> StatCard(t, v, m == k, Modifier.weight(1f).fillMaxHeight()) { m = k } }
            }
        }
    }
}

// ---------- Eintrag erfassen ----------
fun ocr(ctx: Context, u: Uri, cb: (String) -> Unit) {
    TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromFilePath(ctx, u)).addOnSuccessListener { t ->
        Regex("\\d[\\d .,]{2,}\\d").findAll(t.text).map { it.value.filter(Char::isDigit) }.filter { it.length in 3..7 }.maxByOrNull { it.length }?.let(cb)
    }
}

@Composable fun Field(v: String, label: String, dec: Boolean = true, trailing: @Composable (() -> Unit)? = null, set: (String) -> Unit) {
    OutlinedTextField(v, set, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, trailingIcon = trailing,
        keyboardOptions = KeyboardOptions(keyboardType = if (dec) KeyboardType.Decimal else KeyboardType.Number))
}

@Composable fun EntrySheet(st: Store, car: Car, scope: CoroutineScope, close: () -> Unit) {
    val ctx = LocalContext.current
    var type by remember { mutableIntStateOf(0) }
    var km by remember { mutableStateOf(car.km.toString()) }
    var lit by remember { mutableStateOf("") }; var tot by remember { mutableStateOf("") }; var ppl by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("Reifen") }; var note by remember { mutableStateOf("") }
    var uri by remember { mutableStateOf<Uri?>(null) }
    var date by remember { mutableLongStateOf(System.currentTimeMillis()) }; var pickDate by remember { mutableStateOf(false) }
    val view = LocalView.current
    val cam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) uri?.let { ocr(ctx, it) { v -> km = v; view.hap(1) } } }
    fun n(s: String) = s.replace(',', '.').toDoubleOrNull()
    val k = km.toIntOrNull(); val l = n(lit); val t = n(tot); val p = n(ppl)
    val fuel: Pair<Double, Double>? = when {
        l != null && t != null -> l to t
        l != null && p != null -> l to l * p
        t != null && p != null && p > 0 -> t / p to t
        else -> null
    }
    val ok = k != null && when (type) { 0 -> fuel != null && fuel.first > 0; 1 -> true; else -> t != null }
    if (pickDate) {
        val lc = Calendar.getInstance().apply { timeInMillis = date }
        val init = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(lc.get(Calendar.YEAR), lc.get(Calendar.MONTH), lc.get(Calendar.DAY_OF_MONTH)) }.timeInMillis
        val ds = rememberDatePickerState(initialSelectedDateMillis = init)
        DatePickerDialog({ pickDate = false },
            confirmButton = { TextButton({
                ds.selectedDateMillis?.let { u ->
                    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = u }
                    date = Calendar.getInstance().apply { set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH)) }.timeInMillis
                }
                view.hap(1); pickDate = false
            }) { Text("OK") } },
            dismissButton = { TextButton({ pickDate = false }) { Text("Abbrechen") } }) { DatePicker(ds) }
    }
    ModalBottomSheet(close) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Tanken", "Ablesung", "Ausgabe").forEachIndexed { i, s -> FilterChip(type == i, { view.hap(); type = i }, { Text(s) }, Modifier.height(48.dp)) }
            }
            Field(km, "Kilometerstand", false, {
                IconButton({ val u = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fp", File(ctx.cacheDir, "ocr.jpg")); uri = u; cam.launch(u) }) { Icon(Icons.Default.CameraAlt, "Scannen") }
            }) { km = it }
            OutlinedButton({ view.hap(); pickDate = true }, Modifier.fillMaxWidth().height(56.dp)) {
                Icon(Icons.Default.CalendarMonth, null); Spacer(Modifier.width(8.dp)); Text("Datum: ${dt(date)}")
            }
            AnimatedContent(type, label = "form") { ty ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (ty == 0) {
                        Field(lit, "Getankt (Liter)") { lit = it }
                        Field(tot, "Gesamtpreis (€)") { tot = it }
                        Field(ppl, "Literpreis (€)") { ppl = it }
                        Text("Zwei der drei Werte genügen.", style = MaterialTheme.typography.bodySmall)
                    }
                    if (ty == 2) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Reifen", "Reparatur", "Ölwechsel", "Sonstiges").forEach { c -> FilterChip(cat == c, { view.hap(); cat = c }, { Text(c) }, Modifier.height(48.dp)) }
                        }
                        Field(tot, "Kosten (€)") { tot = it }
                        OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Notiz") })
                    }
                }
            }
            Button({
                st.upsert(Entry(carId = car.id, date = date, type = listOf("fuel", "reading", "expense")[type], km = k!!,
                    liters = if (type == 0) fuel!!.first else 0.0, total = when (type) { 0 -> fuel!!.second; 2 -> t!!; else -> 0.0 },
                    cat = if (type == 2) cat else "", note = if (type == 2) note else ""))
                if (k > car.km) st.upsert(car.copy(km = k))
                view.hap(1); st.trySync(scope); close()
            }, Modifier.fillMaxWidth().height(56.dp), enabled = ok) { Text("Speichern") }
        }
    }
}

// ---------- Autos & Einstellungen ----------
@Composable fun CarDialog(car: Car?, dismiss: () -> Unit, onDelete: (() -> Unit)?, save: (Car) -> Unit) {
    var name by remember { mutableStateOf(car?.name ?: "") }; var fuel by remember { mutableStateOf(car?.fuel ?: FUELS[0]) }
    var tank by remember { mutableStateOf(car?.tank?.let { f(it, 0) } ?: "") }; var km by remember { mutableStateOf(car?.km?.toString() ?: "") }
    AlertDialog(dismiss, title = { Text(if (car == null) "Neues Auto" else "Auto bearbeiten") },
        confirmButton = { TextButton({ save((car ?: Car(name = "", fuel = "", tank = 0.0, km = 0)).copy(name = name, fuel = fuel, tank = tank.replace(',', '.').toDoubleOrNull() ?: 0.0, km = km.toIntOrNull() ?: 0)) }, enabled = name.isNotBlank()) { Text("Speichern") } },
        dismissButton = { Row { onDelete?.let { TextButton(it) { Text("Löschen") } }; TextButton(dismiss) { Text("Abbrechen") } } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name (z. B. Audi A1)") }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FUELS.forEach { x -> FilterChip(fuel == x, { fuel = x }, { Text(x) }, Modifier.height(48.dp)) } }
                Field(tank, "Tankgröße (Liter)") { tank = it }
                Field(km, "Aktueller Kilometerstand", false) { km = it }
            }
        })
}

@Composable fun CarsScreen(st: Store) {
    var edit by remember { mutableStateOf<Car?>(null) }; var new by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(st.cars.filter { !it.del }, key = { it.id }) { c ->
            Card({ edit = c }, Modifier.fillMaxWidth().animateItem()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(Icons.Default.DirectionsCar, null, Modifier.size(32.dp))
                    Column { Text(c.name, style = MaterialTheme.typography.titleLarge); Text("${c.fuel} - Tank ${f(c.tank, 0)} L - ${c.km} km") }
                }
            }
        }
        item { Button({ new = true }, Modifier.fillMaxWidth().height(56.dp)) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Auto hinzufügen") } }
    }
    if (new) CarDialog(null, { new = false }, null) { st.upsert(it); if (st.sel.isEmpty()) { st.sel = it.id; st.pref() }; st.trySync(scope); new = false }
    edit?.let { c -> CarDialog(c, { edit = null }, { st.upsert(c.copy(del = true)); st.trySync(scope); edit = null }) { st.upsert(it); st.trySync(scope); edit = null } }
}

@Composable fun SettingsScreen(st: Store) {
    val scope = rememberCoroutineScope(); var pw by remember { mutableStateOf("") }; val view = LocalView.current
    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Backend nutzen (Sync)", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(st.useBackend, { view.hap(); st.useBackend = it; st.pref() })
        }
        AnimatedVisibility(st.useBackend) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(st.url, { st.url = it; st.pref() }, Modifier.fillMaxWidth(), label = { Text("Server-Adresse") }, singleLine = true)
                OutlinedTextField(st.user, { st.user = it; st.pref() }, Modifier.fillMaxWidth(), label = { Text("Benutzer") }, singleLine = true)
                OutlinedTextField(pw, { pw = it }, Modifier.fillMaxWidth(), label = { Text("Passwort") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                Button({
                    st.status = "Verbinde…"
                    scope.launch(Dispatchers.IO) { st.status = try { if (pw.isNotEmpty() || st.token.isEmpty()) st.login(pw); st.sync(); "Verbunden & synchronisiert" } catch (e: Exception) { "Fehler: ${e.message}" } }
                }, Modifier.fillMaxWidth().height(56.dp)) { Text(if (st.token.isEmpty()) "Anmelden & synchronisieren" else "Jetzt synchronisieren") }
                if (st.status.isNotEmpty()) Text(st.status)
            }
        }
    }
}
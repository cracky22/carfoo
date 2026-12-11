@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.ui.focus.onFocusEvent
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    val cs = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(0xFF4DD0E1), onPrimary = Color(0xFF00363D),
        background = Color(0xFF101417), surface = Color(0xFF101417), surfaceVariant = Color(0xFF1D2428))
    else lightColorScheme(
        primary = Color(0xFF00838F),
        background = Color(0xFFFAFBFB), surface = Color(0xFFFAFBFB), surfaceVariant = Color(0xFFEEF2F3))
    MaterialTheme(cs, content = c)
}

@Composable fun App(st: Store) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val ctx = LocalContext.current
    var refreshing by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(if (st.cars.none { !it.del }) 2 else 0) }
    var sheet by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<Entry?>(null) }
    val cars = st.cars.filter { !it.del }
    val car = cars.find { it.id == st.sel } ?: cars.firstOrNull()
    LaunchedEffect(Unit) { st.trySync(scope) }
    Scaffold(
        topBar = { if (tab < 2) TopBar(st, cars, car) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
                listOf("Verlauf" to Icons.Default.Timeline, "Statistik" to Icons.Default.BarChart, "Autos" to Icons.Default.DirectionsCar, "Einstellungen" to Icons.Default.Settings)
                    .forEachIndexed { i, (n, ic) ->
                        NavigationBarItem(tab == i, { if (tab != i) view.hap(); tab = i }, { Icon(ic, n) },
                            label = { Text(n, maxLines = 1) }, alwaysShowLabel = false)
                    }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(tab < 2 && car != null, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                FloatingActionButton({ view.hap(); sheet = true }, shape = CircleShape) { Icon(Icons.Default.Add, "Neu") }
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
                    t == 0 -> Timeline(st, car) { view.hap(); edit = it }
                    else -> StatsScreen(st, car)
                }
            }
        }
    }
    if (car != null && (sheet || edit != null)) EntrySheet(st, car, scope, edit) { sheet = false; edit = null }
}

@Composable fun TopBar(st: Store, cars: List<Car>, car: Car?) {
    var open by remember { mutableStateOf(false) }
    TopAppBar(
        title = {
            Box {
                Row(Modifier.clip(RoundedCornerShape(16.dp)).clickable { open = true }.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(car?.name ?: "Kein Auto", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${car?.fuel ?: ""} · ${f((car?.let { curKm(it, st.entries) } ?: 0).toDouble(), 0)} km", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Default.ArrowDropDown, null)
                }
                DropdownMenu(open, { open = false }) {
                    cars.forEach { c -> DropdownMenuItem({ Text(c.name) }, { st.sel = c.id; st.pref(); open = false }) }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent)
    )
}

// ---------- Verlauf als Straße ----------
val ROAD = 64.dp
private val ROAD_HALF = 13.dp // halbe Fahrbahnbreite

fun Modifier.road(): Modifier = drawBehind {
    val rw = ROAD_HALF.toPx() * 2
    drawRect(Color(0xFF3A3A3A), Offset((size.width - rw) / 2, 0f), Size(rw, size.height))
    drawLine(Color.White, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 14f)))
}

@Composable fun RoadRow(modifier: Modifier, color: Color, icon: ImageVector, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).clickable(onClick = onClick)) {
        Box(Modifier.width(ROAD).fillMaxHeight().road(), Alignment.Center) {
            Box(Modifier.size(36.dp).background(color, CircleShape), Alignment.Center) { Icon(icon, null, Modifier.size(20.dp), Color.White) }
        }
        content()
    }
}

@Composable fun Timeline(st: Store, car: Car, onEdit: (Entry) -> Unit) {
    val list = chrono(st.entries.filter { it.carId == car.id && !it.del }).reversed()
    val cm = consMap(list)
    val mf = remember { SimpleDateFormat("MMMM yyyy", Locale.GERMANY) }
    val groups = list.groupBy { mf.format(java.util.Date(it.date)) }
    val sub = MaterialTheme.typography.bodyMedium
    val subCol = MaterialTheme.colorScheme.onSurfaceVariant
    LazyColumn(contentPadding = PaddingValues(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 100.dp)) {
        if (list.isEmpty()) item { Text("noch keine Einträge ┗( T﹏T )┛", Modifier.padding(32.dp)) }
        groups.forEach { (m, es) ->
            item(key = "m$m") {
                val avg = es.mapNotNull { cm[it.id] }.average().takeIf { !it.isNaN() }
                // Monatskarte: beginnt direkt am rechten Fahrbahnrand
                Box(Modifier.animateItem().fillMaxWidth().height(IntrinsicSize.Min)) {
                    Box(Modifier.width(ROAD).fillMaxHeight().road())
                    Surface(
                        Modifier.fillMaxWidth().padding(start = ROAD / 2 + ROAD_HALF, top = 10.dp, bottom = 10.dp),
                        shape = RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(m, style = MaterialTheme.typography.titleSmall)
                                avg?.let { Text("Ø ${f(it)} L/100km", style = MaterialTheme.typography.bodySmall, color = subCol) }
                            }
                            Text("${f(es.sumOf { it.total })} €", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            items(es, key = { it.id }) { e ->
                val (col, ic) = when (e.type) { "fuel" -> OR to Icons.Default.LocalGasStation; "reading" -> PINK to Icons.Default.Speed; else -> RED to Icons.Default.Build }
                val kmT = "${f(e.km.toDouble(), 0)} km"
                RoadRow(Modifier.animateItem(), col, ic, { onEdit(e) }) {
                    Row(Modifier.weight(1f).padding(vertical = 12.dp, horizontal = 12.dp)) {
                        // links: Art, Kilometer, Liter, Literpreis
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                            Text(when (e.type) { "fuel" -> car.fuel; "reading" -> "Ablesung"; else -> e.cat }, style = MaterialTheme.typography.titleMedium)
                            when (e.type) {
                                "fuel" -> {
                                    Text(kmT + (cm[e.id]?.let { " · ${f(it)} L/100km" } ?: if (!e.full) " · Teilbetankung" else ""), style = sub, color = subCol)
                                    Text("${f(e.liters)} L · ${f(e.total / e.liters, 3)} €/L", style = sub, color = subCol)
                                }
                                "expense" -> Text(kmT + if (e.note.isNotBlank()) " · ${e.note}" else "", style = sub, color = subCol)
                                else -> Text(kmT, style = sub, color = subCol)
                            }
                        }
                        // rechts: Preis, darunter Datum
                        Column(horizontalAlignment = Alignment.End) {
                            if (e.total > 0) Text("${f(e.total)} €", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(dt(e.date), style = MaterialTheme.typography.bodySmall, color = subCol)
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(start = ROAD / 2 + ROAD_HALF), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
            }
        }
    }
}

// ---------- Statistik ----------
@Composable fun LineChart(pts: List<Pair<Long, Double>>, unit: String) {
    val view = LocalView.current
    if (pts.size < 2) { Text("zu wenig Daten", Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    val prog = remember(pts) { Animatable(0f) }
    LaunchedEffect(pts) { prog.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    var sel by remember(pts) { mutableIntStateOf(pts.lastIndex) }
    val mn = pts.minOf { it.second }; val mx = pts.maxOf { it.second }; val rg = if (mx > mn) mx - mn else 1.0
    val col = MaterialTheme.colorScheme.primary; val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)
    fun xs(i: Int, w: Float) = 24f + i * (w - 48f) / (pts.size - 1)
    fun pick(x: Float, w: Int) = ((x - 24f) / (w - 48f) * (pts.size - 1)).roundToInt().coerceIn(0, pts.lastIndex)
    Text("${f(pts[sel].second)} $unit · ${dt(pts[sel].first)}", style = MaterialTheme.typography.titleMedium, color = col)
    Canvas(Modifier.fillMaxWidth().height(220.dp)
        .pointerInput(pts) { detectTapGestures { o -> val q = pick(o.x, size.width); if (q != sel) { view.hap(); sel = q } } }
        .pointerInput(pts) { detectHorizontalDragGestures { c, _ -> val q = pick(c.position.x, size.width); if (q != sel) { view.hap(); sel = q } } }) {
        val w = size.width; val h = size.height
        fun yy(v: Double) = h - 24f - ((v - mn) / rg).toFloat() * (h - 48f)
        for (g in 0..3) drawLine(grid, Offset(0f, 24f + g * (h - 48f) / 3), Offset(w, 24f + g * (h - 48f) / 3))
        val path = Path().apply { pts.forEachIndexed { i, p -> if (i == 0) moveTo(xs(i, w), yy(p.second)) else lineTo(xs(i, w), yy(p.second)) } }
        clipRect(0f, 0f, w * prog.value, h) {
            val fill = Path().apply { addPath(path); lineTo(xs(pts.lastIndex, w), h); lineTo(xs(0, w), h); close() }
            drawPath(fill, col.copy(alpha = .12f))
            drawPath(path, col, style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            pts.forEachIndexed { i, p -> drawCircle(col, 6f, Offset(xs(i, w), yy(p.second))) }
        }
        val sx = xs(sel, w)
        drawLine(col.copy(alpha = .4f), Offset(sx, 0f), Offset(sx, h), 2f)
        drawCircle(col, 15f, Offset(sx, yy(pts[sel].second))); drawCircle(Color.White, 7f, Offset(sx, yy(pts[sel].second)))
    }
}

@Composable fun StatCard(t: String, v: String, on: Boolean, mod: Modifier, click: () -> Unit) {
    val p = MaterialTheme.colorScheme.primary
    val bg by animateColorAsState(if (on) p.copy(alpha = .12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f), tween(300), label = "c")
    val view = LocalView.current
    Surface(onClick = { view.hap(); click() }, modifier = mod, shape = RoundedCornerShape(16.dp), color = bg) {
        Column(Modifier.padding(14.dp).heightIn(min = 56.dp)) {
            Text(t, style = MaterialTheme.typography.labelMedium, color = if (on) p else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(v, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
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
        Triple("Kilometerstand", "${f(curKm(car, st.entries.toList()).toDouble(), 0)} km", "km"),
        Triple("Gesamtstrecke", "${f(s.dist.toDouble(), 0)} km", "km"),
        Triple("Nächstes Tanken", s.refuel?.let { "in ~${f(maxOf(0.0, it), 0)} km" } ?: "-", "km"),
        Triple("Tank leer ca.", (s.rem?.let { "in ~${f(maxOf(0.0, it), 0)} km" } ?: "-") + days, "km"))
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 100.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                LineChart(data, unit)
            }
        }
        items(cards.chunked(2)) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                row.forEach { (t, v, k) -> StatCard(t, v, m == k, Modifier.weight(1f).fillMaxHeight()) { m = k } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

// ---------- Eintrag erfassen / bearbeiten ----------
fun ocr(ctx: Context, u: Uri, cb: (String) -> Unit) {
    TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromFilePath(ctx, u)).addOnSuccessListener { t ->
        Regex("\\d[\\d .,]{2,}\\d").findAll(t.text).map { it.value.filter(Char::isDigit) }.filter { it.length in 3..7 }.maxByOrNull { it.length }?.let(cb)
    }
}

/** Textfeld, das beim Fokussieren in den sichtbaren Bereich scrollt (auch über der Tastatur). */
@Composable fun Field(v: String, label: String, dec: Boolean = true, trailing: @Composable (() -> Unit)? = null,
                      text: Boolean = false, last: Boolean = false, set: (String) -> Unit) {
    val bring = remember { BringIntoViewRequester() }
    val sc = rememberCoroutineScope()
    OutlinedTextField(v, set,
        Modifier.fillMaxWidth().bringIntoViewRequester(bring).onFocusEvent { if (it.isFocused) sc.launch { delay(350); bring.bringIntoView() } },
        label = { Text(label) }, singleLine = true, trailingIcon = trailing, shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (text) KeyboardType.Text else if (dec) KeyboardType.Decimal else KeyboardType.Number,
            capitalization = if (text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
            imeAction = if (last) ImeAction.Done else ImeAction.Next))
}

@Composable fun EntrySheet(st: Store, car: Car, scope: CoroutineScope, edit: Entry?, close: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    var type by remember { mutableIntStateOf(when (edit?.type) { "reading" -> 1; "expense" -> 2; else -> 0 }) }
    var km by remember { mutableStateOf((edit?.km ?: curKm(car, st.entries)).toString()) }
    var lit by remember { mutableStateOf(if (edit != null && edit.liters > 0) f(edit.liters) else "") }
    var tot by remember { mutableStateOf(if (edit != null && edit.total > 0) f(edit.total) else "") }
    var ppl by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf(edit?.cat?.takeIf { it.isNotBlank() } ?: "Reifen") }
    var note by remember { mutableStateOf(edit?.note ?: "") }
    var full by remember { mutableStateOf(edit?.full ?: true) }
    var uri by remember { mutableStateOf<Uri?>(null) }
    var date by remember { mutableLongStateOf(edit?.date ?: System.currentTimeMillis()) }
    var pickDate by remember { mutableStateOf(false) }
    var confirmDel by remember { mutableStateOf(false) }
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
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val types = listOf("Tanken", "Ablesung", "Ausgabe")
    ModalBottomSheet(close, sheetState = state) {
        // imePadding vor dem Scrollen: die Fläche schrumpft über der Tastatur, das fokussierte Feld scrollt hinein
        Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (edit == null) "Neuer Eintrag" else "Eintrag bearbeiten", style = MaterialTheme.typography.titleLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                types.forEachIndexed { i, s ->
                    SegmentedButton(type == i, { view.hap(); type = i }, SegmentedButtonDefaults.itemShape(i, types.size)) { Text(s) }
                }
            }
            Field(km, "Kilometerstand", false, { 
                IconButton({ val u = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fp", File(ctx.cacheDir, "ocr.jpg")); uri = u; cam.launch(u) }) { Icon(Icons.Default.CameraAlt, "Scannen") }
            }, last = type == 1) { km = it }
            OutlinedButton({ view.hap(); pickDate = true }, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.CalendarMonth, null); Spacer(Modifier.width(8.dp)); Text("Datum: ${dt(date)}")
            }
            AnimatedContent(type, label = "form") { ty ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (ty == 0) {
                        Field(lit, "Getankt (Liter)") { lit = it }
                        Field(tot, "Gesamtpreis (€)") { tot = it }
                        Field(ppl, "Literpreis (€)", last = true) { ppl = it }
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { view.hap(); full = !full }.heightIn(min = 56.dp).padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Voll getankt", style = MaterialTheme.typography.titleMedium)
                                Text(if (full) "Tank wurde bis Stopp der Zapfpistole gefüllt." else "Teilbetankung: Verbrauch wird erst ab nächster Volltankung berechnet.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(full, { view.hap(); full = it })
                        }
                        Text(
                            fuel?.takeIf { it.first > 0 }?.let { "= ${f(it.second / it.first, 3)} €/L · ${f(it.first)} L · ${f(it.second)} €" } ?: "Zwei der drei Werte genügen.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (ty == 2) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Reifen", "Reparatur", "Ölwechsel", "Sonstiges").forEach { c -> FilterChip(cat == c, { view.hap(); cat = c }, { Text(c) }, Modifier.height(48.dp)) }
                        }
                        Field(tot, "Kosten (€)") { tot = it }
                        Field(note, "Notiz", text = true, last = true) { note = it }
                    }
                }
            }
            Button({
                val base = edit ?: Entry(carId = car.id, type = "fuel", km = 0)
                st.upsert(base.copy(
                    type = listOf("fuel", "reading", "expense")[type], date = date, km = k!!,
                    liters = if (type == 0) fuel!!.first else 0.0,
                    total = when (type) { 0 -> fuel!!.second; 2 -> t!!; else -> 0.0 },
                    cat = if (type == 2) cat else "", note = if (type == 2) note else "",
                    full = if (type == 0) full else true))
                if (k > car.km) st.upsert(car.copy(km = k))
                view.hap(1); st.trySync(scope); close()
            }, Modifier.fillMaxWidth().height(56.dp), enabled = ok) { Text("Speichern") }
            if (edit != null) {
                TextButton({ view.hap(3); confirmDel = true }, Modifier.fillMaxWidth(), colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Icon(Icons.Default.Delete, null); Spacer(Modifier.width(8.dp)); Text("Eintrag löschen")
                }
            }
        }
    }
    if (confirmDel && edit != null) {
        AlertDialog({ confirmDel = false }, title = { Text("Eintrag löschen?") },
            confirmButton = { TextButton({ view.hap(2); st.upsert(edit.copy(del = true)); st.trySync(scope); confirmDel = false; close() }) { Text("Löschen") } },
            dismissButton = { TextButton({ confirmDel = false }) { Text("Abbrechen") } })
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
                Field(name, "Name (z. B. Audi A1)", text = true) { name = it }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FUELS.forEach { x -> FilterChip(fuel == x, { fuel = x }, { Text(x) }, Modifier.height(48.dp)) } }
                Field(tank, "Tankgröße (Liter)") { tank = it }
                Field(km, "Aktueller Kilometerstand", false, last = true) { km = it }
            }
        })
}

@Composable fun CarsScreen(st: Store) {
    var edit by remember { mutableStateOf<Car?>(null) }; var new by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(st.cars.filter { !it.del }, key = { it.id }) { c ->
            Surface({ edit = c }, Modifier.fillMaxWidth().animateItem(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(Icons.Default.DirectionsCar, null, Modifier.size(28.dp), MaterialTheme.colorScheme.primary)
                    Column {
                        Text(c.name, style = MaterialTheme.typography.titleMedium)
                        Text("${c.fuel} · Tank ${f(c.tank, 0)} L · ${f(c.km.toDouble(), 0)} km", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item { OutlinedButton({ new = true }, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(16.dp)) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Auto hinzufügen") } }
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
                OutlinedTextField(st.url, { st.url = it; st.pref() }, Modifier.fillMaxWidth(), label = { Text("Server-Adresse") }, singleLine = true, shape = RoundedCornerShape(14.dp))
                OutlinedTextField(st.user, { st.user = it; st.pref() }, Modifier.fillMaxWidth(), label = { Text("Benutzer") }, singleLine = true, shape = RoundedCornerShape(14.dp))
                OutlinedTextField(pw, { pw = it }, Modifier.fillMaxWidth(), label = { Text("Passwort") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(14.dp))
                Button({
                    st.status = "Verbinde…"
                    scope.launch(Dispatchers.IO) { st.status = try { if (pw.isNotEmpty() || st.token.isEmpty()) st.login(pw); st.sync(); "Verbunden & synchronisiert" } catch (e: Exception) { "Fehler: ${e.message}" } }
                }, Modifier.fillMaxWidth().height(56.dp)) { Text(if (st.token.isEmpty()) "Anmelden & synchronisieren" else "Jetzt synchronisieren") }
                if (st.status.isNotEmpty()) Text(st.status, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
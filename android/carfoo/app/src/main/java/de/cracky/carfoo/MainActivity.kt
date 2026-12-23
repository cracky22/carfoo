@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
package de.cracky.carfoo

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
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
import java.util.Date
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

// Fallback-Paletten (Android 8–11 ohne Dynamic Color): komplett definiert, damit nirgends das Standard-Lila durchschlägt
private val LightFallback = lightColorScheme(
    primary = Color(0xFF00838F), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB2EBF2), onPrimaryContainer = Color(0xFF001F23),
    secondary = Color(0xFF4A6367), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCE8EC), onSecondaryContainer = Color(0xFF051F23),
    tertiary = Color(0xFF525E7D), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDAE2FF), onTertiaryContainer = Color(0xFF0E1B37),
    background = Color(0xFFFAFBFB), onBackground = Color(0xFF191C1D),
    surface = Color(0xFFFAFBFB), onSurface = Color(0xFF191C1D),
    surfaceVariant = Color(0xFFEEF2F3), onSurfaceVariant = Color(0xFF3F484A),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF4F7F8),
    surfaceContainer = Color(0xFFEEF2F3), surfaceContainerHigh = Color(0xFFE8ECED), surfaceContainerHighest = Color(0xFFE2E6E7),
    outline = Color(0xFF6F797A), outlineVariant = Color(0xFFBFC8CA),
    inverseSurface = Color(0xFF2E3132), inverseOnSurface = Color(0xFFEFF1F2), inversePrimary = Color(0xFF4DD0E1),
    surfaceTint = Color(0xFF00838F))
private val DarkFallback = darkColorScheme(
    primary = Color(0xFF4DD0E1), onPrimary = Color(0xFF00363D),
    primaryContainer = Color(0xFF004F58), onPrimaryContainer = Color(0xFF97F0FF),
    secondary = Color(0xFFB1CBCF), onSecondary = Color(0xFF1C3438),
    secondaryContainer = Color(0xFF334B4F), onSecondaryContainer = Color(0xFFCCE8EC),
    tertiary = Color(0xFFB9C6EA), onTertiary = Color(0xFF233148),
    tertiaryContainer = Color(0xFF3A4664), onTertiaryContainer = Color(0xFFDAE2FF),
    background = Color(0xFF101417), onBackground = Color(0xFFDEE3E5),
    surface = Color(0xFF101417), onSurface = Color(0xFFDEE3E5),
    surfaceVariant = Color(0xFF1D2428), onSurfaceVariant = Color(0xFFBFC8CA),
    surfaceContainerLowest = Color(0xFF0B0F11), surfaceContainerLow = Color(0xFF161C1F),
    surfaceContainer = Color(0xFF1A2023), surfaceContainerHigh = Color(0xFF242B2E), surfaceContainerHighest = Color(0xFF2F3639),
    outline = Color(0xFF899295), outlineVariant = Color(0xFF3F484A),
    inverseSurface = Color(0xFFDEE3E5), inverseOnSurface = Color(0xFF2B3133), inversePrimary = Color(0xFF00838F),
    surfaceTint = Color(0xFF4DD0E1))

@Composable fun Theme(c: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    // Android 12+: Farben vom Gerät (Material You / Hintergrundbild), darunter die Fallback-Paletten
    val cs = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> DarkFallback
        else -> LightFallback
    }
    // Status- und Navigationsleiste an den App-Hintergrund anpassen (hell: weiß, dunkel: dunkel)
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val w = (view.context as Activity).window
        w.statusBarColor = cs.background.toArgb()
        w.navigationBarColor = cs.background.toArgb()
        WindowCompat.getInsetsController(w, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(cs, content = c)
}

@Composable fun App(st: Store) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val ctx = LocalContext.current
    var refreshing by remember { mutableStateOf(false) }
    var showSyncBar by remember { mutableStateOf(false) }
    var syncBarSince by remember { mutableLongStateOf(0L) }
    LaunchedEffect(st.syncing) {
        if (st.syncing) { syncBarSince = System.currentTimeMillis(); showSyncBar = true }
        else { val left = 600 - (System.currentTimeMillis() - syncBarSince); if (left > 0) delay(left); showSyncBar = false }
    }
    var tab by remember { mutableIntStateOf(if (st.cars.none { !it.del }) 2 else 0) }
    var sheet by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<Entry?>(null) }
    var reminderCar by remember { mutableStateOf<Car?>(null) }
    var reviewYear by remember { mutableStateOf<Int?>(null) }
    var showDebug by remember { mutableStateOf(false) }
    val cars = st.cars.filter { !it.del }
    val car = cars.find { it.id == st.sel } ?: cars.firstOrNull()
    LaunchedEffect(Unit) {
        ReminderNotifier.ensureChannel(ctx)
        ReminderNotifier.scheduleDaily(ctx)
        ReminderNotifier.checkAndNotify(ctx, st.cars, st.entries)
        st.trySync(scope)
    }
    Scaffold(
        topBar = { if (tab < 2) TopBar(st, cars, car, { car?.let { reminderCar = it } }, { showDebug = true }) },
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
        Box(Modifier.padding(pad)) {
        PullToRefreshBox(refreshing, {
            view.hap()
            if (st.canSync()) {
                refreshing = true
                scope.launch {
                    val ok = st.syncNow()
                    refreshing = false
                    if (ok) ReminderNotifier.checkAndNotify(ctx, st.cars, st.entries)
                    view.hap(if (ok) 1 else 2)
                    if (!ok) Toast.makeText(ctx, st.status, Toast.LENGTH_LONG).show()
                }
            } else Toast.makeText(ctx, "Sync nicht eingerichtet (Einstellungen)", Toast.LENGTH_SHORT).show()
        }, Modifier.fillMaxSize()) {
            AnimatedContent(tab, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) }, label = "tab") { t ->
                when {
                    t == 2 -> CarsScreen(st) { reminderCar = it }
                    t == 3 -> SettingsScreen(st, car) { y -> reviewYear = y }
                    car == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { Text("noch kein Auto da ¬_¬") }
                    t == 0 -> Timeline(st, car, { view.hap(); edit = it }, { reminderCar = car }, { y -> reviewYear = y })
                    else -> StatsScreen(st, car) { y -> reviewYear = y }
                }
            }
        }
        AnimatedVisibility(showSyncBar, Modifier.align(Alignment.TopCenter), enter = fadeIn(tween(150)), exit = fadeOut(tween(250))) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        }
    }
    if (car != null && (sheet || edit != null)) EntrySheet(st, car, scope, edit) { sheet = false; edit = null }
    reminderCar?.let { rc ->
        val fresh = st.cars.find { it.id == rc.id } ?: rc
        RemindersSheet(st, fresh, scope) { reminderCar = null }
    }
    if (car != null && reviewYear != null) {
        YearReviewDialog(car, st.entries.toList(), reviewYear!!) { reviewYear = null }
    }
    if (showDebug) {
        DebugSheet(st, car, scope) { showDebug = false }
    }
}

@Composable fun TopBar(st: Store, cars: List<Car>, car: Car?, onReminders: () -> Unit, onDebug: () -> Unit) {
    val view = LocalView.current
    var open by remember { mutableStateOf(false) }
    var tapCount by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(0L) }
    val km = car?.let { curKm(it, st.entries) } ?: 0
    val alertCount = car?.reminders?.filter { it.enabled }?.count {
        val u = evalReminder(it, km).urgency
        u == Urgency.OVERDUE || u == Urgency.DUE_SOON
    } ?: 0
    TopAppBar(
        title = {
            Box {
                Row(Modifier.clip(RoundedCornerShape(16.dp)).clickable {
                    val now = System.currentTimeMillis()
                    val next = if (now - lastTap <= 1500L) tapCount + 1 else 1
                    lastTap = now
                    if (next >= 10) {
                        tapCount = 0; open = false; view.hap(1); onDebug()
                    } else {
                        tapCount = next; view.hap(); if (next < 4) open = true
                    }
                }.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(car?.name ?: "Kein Auto", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${car?.fuel ?: ""} · ${f(km.toDouble(), 0)} km", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Default.ArrowDropDown, null)
                }
                DropdownMenu(open, {
                    open = false
                    val now = System.currentTimeMillis()
                    if (now - lastTap <= 1500L) {
                        tapCount += 1; lastTap = now; view.hap()
                    } else {
                        tapCount = 0
                    }
                }) {
                    cars.forEach { c -> DropdownMenuItem({ Text(c.name) }, { tapCount = 0; st.sel = c.id; st.pref(); open = false }) }
                }
            }
        },
        actions = {
            if (car != null) {
                IconButton(onReminders) {
                    BadgedBox(badge = { if (alertCount > 0) Badge { Text("$alertCount") } }) {
                        Icon(if (alertCount > 0) Icons.Default.NotificationsActive else Icons.Default.Notifications, "Erinnerungen")
                    }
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

@Composable fun Timeline(st: Store, car: Car, onEdit: (Entry) -> Unit, onOpenReminders: () -> Unit, onOpenReview: (Int) -> Unit) {
    val allEntries = st.entries.toList()
    val list = chrono(allEntries.filter { it.carId == car.id && !it.del }).reversed()
    val cm = consMap(list)
    val mf = remember { SimpleDateFormat("MMMM yyyy", Locale.GERMANY) }
    val groups = list.groupBy { mf.format(Date(it.date)) }
    val sub = MaterialTheme.typography.bodyMedium
    val subCol = MaterialTheme.colorScheme.onSurfaceVariant
    val km = curKm(car, allEntries)
    val dueRems = car.reminders.filter { it.enabled }.map { evalReminder(it, km) }
        .filter { it.urgency == Urgency.OVERDUE || it.urgency == Urgency.DUE_SOON }
    val autoReviewYear = yearReviewTarget()
        ?: if (st.debugForceReview) (availableReviewYears(car, allEntries).firstOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)) else null
    val autoReview = autoReviewYear?.let { calcYearReview(car, allEntries, it) }
    LazyColumn(contentPadding = PaddingValues(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 100.dp)) {
        if (autoReview != null) {
            item(key = "year_review") {
                YearReviewBanner(autoReview, Modifier.padding(start = 12.dp, bottom = 8.dp)) { onOpenReview(autoReview.year) }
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

@Composable fun StatsScreen(st: Store, car: Car, onOpenReview: (Int) -> Unit) {
    val allEntries = st.entries.toList()
    // Recompose when calibration or debug options change
    val calVer = st.calVersion
    val calFactor = remember(car.id, calVer) { st.calFactor(car.id) }
    val manualDailyKm = st.dailyKmOverrideValue()
    val smartOn = st.debugSmartAnalysis
    val s = calc(car, allEntries, dailyKmOverride = manualDailyKm, calFactor = calFactor)
    val analysis = if (smartOn) analyzeFuel(
        car = car,
        all = allEntries,
        dailyKmOverride = manualDailyKm,
        calFactor = calFactor,
        calibratedEntryId = st.calEntryId(car.id),
        useSmartAvg = true
    ) else null
    var m by remember { mutableStateOf("cons") }
    val data = when (m) { "cons" -> s.cons; "ppl" -> s.ppl; "cost" -> s.monthly; else -> s.kms }
    val (unit, title) = when (m) { "cons" -> "L/100km" to "Verbrauch"; "ppl" -> "€/L" to "Literpreis"; "cost" -> "€" to "Kosten pro Monat"; else -> "km" to "Kilometerstand" }
    fun n(v: Double?, u: String, d: Int = 2) = v?.let { "${f(it, d)} $u" } ?: "-"
    val nextRefuelText = if (analysis != null) {
        val rf = analysis.refuelNowKm
        when {
            rf == null -> "-"
            rf <= 0.0 -> "Jetzt tanken!"
            else -> "in ~${f(rf, 0)} km" + (analysis.refuelDate?.let { "\nca. ${dt(it)}" } ?: "")
        }
    } else {
        s.refuel?.let { "in ~${f(maxOf(0.0, it), 0)} km" } ?: "-"
    }
    val emptyText = if (analysis != null) {
        (analysis.remNowKm?.let { "in ~${f(maxOf(0.0, it), 0)} km" } ?: "-") +
            (analysis.emptyDate?.let { "\nca. ${dt(it)}" } ?: "")
    } else {
        val days = if (s.rem != null && s.perDay > 0) "\nca. " + dt(System.currentTimeMillis() + (s.rem / s.perDay * 86400000).toLong()) else ""
        (s.rem?.let { "in ~${f(maxOf(0.0, it), 0)} km" } ?: "-") + days
    }
    val autoReview = (yearReviewTarget()
        ?: if (st.debugForceReview) (availableReviewYears(car, allEntries).firstOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)) else null)
        ?.let { calcYearReview(car, allEntries, it) }
    val calSuffix = if (calFactor != 1.0) " (Kal.)" else ""
    val cards = listOf(
        Triple(if (smartOn) "Ø Verbrauch (gew.)" else "Ø Verbrauch", n(analysis?.smartAvg ?: s.avg, "L/100km"), "cons"),
        Triple("Letzter Verbrauch", n(s.cons.lastOrNull()?.second, "L/100km"), "cons"),
        Triple("Ø Literpreis", n(s.ppl.map { it.second }.average().takeIf { !it.isNaN() }, "€/L", 3), "ppl"),
        Triple("Kosten gesamt", n(s.total, "€"), "cost"),
        Triple("Kosten pro km", n(s.perKm, "€"), "cost"),
        Triple("Kilometerstand", "${f(curKm(car, allEntries).toDouble(), 0)} km", "km"),
        Triple("Gesamtstrecke", "${f(s.dist.toDouble(), 0)} km", "km"),
        Triple((if (smartOn) "Nächstes Tanken*" else "Nächstes Tanken") + calSuffix, nextRefuelText, "km"),
        Triple((if (smartOn) "Tank leer ca.*" else "Tank leer ca.") + calSuffix, emptyText, "km"))
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 100.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (autoReview != null) {
            item { YearReviewBanner(autoReview, Modifier) { onOpenReview(autoReview.year) } }
        }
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
    var cat by remember { mutableStateOf(edit?.cat?.takeIf { it.isNotBlank() } ?: EXPENSE_CATS[0]) }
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
                                Text(if (full) "Tank wurde bis Stopp der Zapfpistole gefüllt." else "Verbrauchsberechnung ab nächster Volltankung",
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
                            EXPENSE_CATS.forEach { c -> FilterChip(cat == c, { view.hap(); cat = c }, { Text(c) }, Modifier.height(48.dp)) }
                        }
                        Field(tot, "Kosten (€)") { tot = it }
                        Field(note, "Notiz", text = true, last = true) { note = it }
                    }
                }
            }
            Button({
                val base = edit ?: Entry(carId = car.id, type = "fuel", km = 0)
                val saved = base.copy(
                    type = listOf("fuel", "reading", "expense")[type], date = date, km = k!!,
                    liters = if (type == 0) fuel!!.first else 0.0,
                    total = when (type) { 0 -> fuel!!.second; 2 -> t!!; else -> 0.0 },
                    cat = if (type == 2) cat else "", note = if (type == 2) note else "",
                    full = if (type == 0) full else true)
                st.upsert(saved)
                var nextCar = if (k > car.km) car.copy(km = k) else car
                val remUpdated = applyExpenseToReminders(nextCar, saved)
                if (remUpdated != null) nextCar = remUpdated
                if (nextCar != car) st.upsert(nextCar)
                ReminderNotifier.checkAndNotify(ctx, st.cars, st.entries)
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

// ---------- Erinnerungen (TÜV, Ölwechsel & Eigene) ----------
@Composable fun ReminderAlertBanner(items: List<ReminderStatus>, modifier: Modifier, onClick: () -> Unit) {
    val hasOverdue = items.any { it.urgency == Urgency.OVERDUE }
    val bg = if (hasOverdue) MaterialTheme.colorScheme.errorContainer else Color(0xFFFF9800).copy(alpha = .18f)
    val fg = if (hasOverdue) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
    Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = bg) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.NotificationsActive, null, tint = if (hasOverdue) MaterialTheme.colorScheme.error else OR)
            Column(Modifier.weight(1f)) {
                Text(if (hasOverdue) "Fällige Erinnerungen" else "Bald fällig", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = fg)
                items.forEach { st ->
                    Text("${st.reminder.title}: ${reminderSummary(st)}", style = MaterialTheme.typography.bodySmall, color = fg)
                }
            }
        }
    }
}

@Composable fun RemindersSheet(st: Store, car: Car, scope: CoroutineScope, close: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val km = curKm(car, st.entries)
    var editing by remember { mutableStateOf<Reminder?>(null) }
    var isNew by remember { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) ReminderNotifier.checkAndNotify(ctx, st.cars, st.entries)
    }
    fun saveReminders(newList: List<Reminder>) {
        st.upsert(car.copy(reminders = newList))
        if (Build.VERSION.SDK_INT >= 33 && !ReminderNotifier.hasPermission(ctx) && newList.any { it.enabled }) {
            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            ReminderNotifier.checkAndNotify(ctx, st.cars, st.entries)
        }
        st.trySync(scope)
    }
    val hasTuv = car.reminders.any { it.kind == "tuv" }
    val hasOil = car.reminders.any { it.kind == "oil" }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(close, sheetState = sheetState) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Erinnerungen · ${car.name}", style = MaterialTheme.typography.titleLarge)
            Text("Aktueller Stand: ${f(km.toDouble(), 0)} km", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!hasTuv) {
                    FilledTonalButton({
                        view.hap()
                        val lastTuv = st.entries.filter { it.carId == car.id && !it.del && it.type == "expense" && it.cat.equals("TÜV", true) }
                            .maxByOrNull { it.date }
                        editing = defaultTuvReminder(lastTuv?.date ?: System.currentTimeMillis(), lastTuv?.km ?: km)
                        isNew = true
                    }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("TÜV") }
                }
                if (!hasOil) {
                    FilledTonalButton({
                        view.hap()
                        val lastOil = st.entries.filter { it.carId == car.id && !it.del && it.type == "expense" && it.cat.equals("Ölwechsel", true) }
                            .maxByOrNull { it.date }
                        editing = defaultOilReminder(lastOil?.date ?: System.currentTimeMillis(), lastOil?.km ?: km)
                        isNew = true
                    }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Ölwechsel") }
                }
                OutlinedButton({
                    view.hap()
                    editing = Reminder(kind = "custom", title = "", months = 12, kmInterval = 0, lastDate = System.currentTimeMillis(), lastKm = km)
                    isNew = true
                }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Eigene") }
            }
            if (car.reminders.isEmpty()) {
                Text("Noch keine Erinnerungen eingerichtet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            car.reminders.forEach { r ->
                val rs = evalReminder(r, km)
                val cardCol = when (rs.urgency) {
                    Urgency.OVERDUE -> MaterialTheme.colorScheme.errorContainer
                    Urgency.DUE_SOON -> Color(0xFFFF9800).copy(alpha = .18f)
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f)
                }
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = cardCol) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                val iv = listOfNotNull(
                                    r.months.takeIf { it > 0 }?.let { "alle $it Mon." },
                                    r.kmInterval.takeIf { it > 0 }?.let { "alle ${f(it.toDouble(), 0)} km" }
                                ).joinToString(" / ")
                                if (iv.isNotEmpty()) Text(iv, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(r.enabled, { en -> view.hap(); saveReminders(car.reminders.map { if (it.id == r.id) it.copy(enabled = en) else it }) })
                        }
                        if (r.enabled) Text(reminderSummary(rs), style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton({
                                view.hap(1)
                                saveReminders(car.reminders.map {
                                    if (it.id == r.id) it.copy(lastDate = System.currentTimeMillis(), lastKm = km) else it
                                })
                            }) { Icon(Icons.Default.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Erledigt") }
                            TextButton({ view.hap(); editing = r; isNew = false }) {
                                Icon(Icons.Default.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Bearbeiten")
                            }
                        }
                    }
                }
            }
        }
    }
    editing?.let { rem ->
        ReminderEditDialog(rem, isNew,
            dismiss = { editing = null },
            delete = if (isNew) null else { { saveReminders(car.reminders.filterNot { it.id == rem.id }); editing = null } },
            save = { updated ->
                val next = if (isNew) car.reminders + updated else car.reminders.map { if (it.id == updated.id) updated else it }
                saveReminders(next)
                editing = null
            })
    }
}

@Composable fun ReminderEditDialog(rem: Reminder, isNew: Boolean, dismiss: () -> Unit, delete: (() -> Unit)?, save: (Reminder) -> Unit) {
    var title by remember { mutableStateOf(rem.title) }
    var months by remember { mutableStateOf(if (rem.months > 0) rem.months.toString() else "") }
    var kmInt by remember { mutableStateOf(if (rem.kmInterval > 0) rem.kmInterval.toString() else "") }
    var lastDate by remember { mutableLongStateOf(rem.lastDate) }
    var lastKm by remember { mutableStateOf(if (rem.lastKm > 0 || rem.lastDate > 0L) rem.lastKm.toString() else "") }
    var pickDate by remember { mutableStateOf(false) }
    if (pickDate) {
        val base = if (lastDate > 0L) lastDate else System.currentTimeMillis()
        val lc = Calendar.getInstance().apply { timeInMillis = base }
        val init = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(lc.get(Calendar.YEAR), lc.get(Calendar.MONTH), lc.get(Calendar.DAY_OF_MONTH)) }.timeInMillis
        val ds = rememberDatePickerState(initialSelectedDateMillis = init)
        DatePickerDialog({ pickDate = false },
            confirmButton = { TextButton({
                ds.selectedDateMillis?.let { u ->
                    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = u }
                    lastDate = Calendar.getInstance().apply { set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH)) }.timeInMillis
                }
                pickDate = false
            }) { Text("OK") } },
            dismissButton = { TextButton({ pickDate = false }) { Text("Abbrechen") } }) { DatePicker(ds) }
    }
    val mVal = months.toIntOrNull() ?: 0
    val kVal = kmInt.toIntOrNull() ?: 0
    val valid = title.isNotBlank() && (mVal > 0 || kVal > 0)
    AlertDialog(dismiss, title = { Text(if (isNew) "Erinnerung anlegen" else "Erinnerung bearbeiten") },
        confirmButton = {
            TextButton({
                save(rem.copy(title = title.trim(), months = mVal, kmInterval = kVal, lastDate = lastDate, lastKm = lastKm.toIntOrNull() ?: 0))
            }, enabled = valid) { Text("Speichern") }
        },
        dismissButton = { Row { delete?.let { TextButton(it) { Text("Löschen") } }; TextButton(dismiss) { Text("Abbrechen") } } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(title, "Bezeichnung", text = true) { title = it }
                Field(months, "Intervall (Monate)", false) { months = it }
                Field(kmInt, "Intervall (km)", false) { kmInt = it }
                OutlinedButton({ pickDate = true }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Default.CalendarMonth, null); Spacer(Modifier.width(8.dp))
                    Text(if (lastDate > 0L) "Letzter Termin: ${dt(lastDate)}" else "Letztes Datum wählen")
                }
                Field(lastKm, "km-Stand beim letzten Mal", false, last = true) { lastKm = it }
            }
        })
}

// ---------- Jahresrückblick  ----------
private val REVIEW_MONTH_INITIALS = listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")

private fun pctDelta(cur: Double, prev: Double?): Double? =
    if (prev != null && prev > 0) (cur - prev) / prev * 100 else null

private fun deltaLabel(pct: Double): String =
    (if (pct > 0) "▲ +" else if (pct < 0) "▼ " else "• ") + f(pct, 0) + " %"

@Composable fun YearReviewBanner(r: YearReview, modifier: Modifier = Modifier, onClick: () -> Unit) {
    // Farben stehen in res/values/colors.xml (hell) bzw. res/values-night/colors.xml (dunkel)
    val gStart = colorResource(R.color.year_review_gradient_start)
    val gEnd = colorResource(R.color.year_review_gradient_end)
    val onC = colorResource(R.color.year_review_on_gradient)
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(gStart, gEnd)))
            .clickable(onClick = onClick)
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
                BannerStat(r.avgCons?.let { "${f(it, 1)} L" } ?: "${r.refuels}×", if (r.avgCons != null) "Ø pro 100 km" else "getankt", Modifier.weight(1f))
            }
        }
    }
}

@Composable private fun BannerStat(value: String, label: String, modifier: Modifier = Modifier) {
    val onC = colorResource(R.color.year_review_on_gradient)
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(onC.copy(alpha = .08f)).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = onC, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = onC.copy(alpha = .75f), maxLines = 1)
    }
}

@Composable fun YearReviewDialog(car: Car, all: List<Entry>, year: Int, dismiss: () -> Unit) {
    var shown by remember { mutableStateOf(year) }
    val choices = (availableReviewYears(car, all) + year).distinct().sortedDescending()
    val r = calcYearReview(car, all, shown)
    AlertDialog(dismiss,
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
                    ReviewHero(r)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReviewTile("Strecke", "${f(r.distKm.toDouble(), 0)} km", pctDelta(r.distKm.toDouble(), r.prevDistKm?.toDouble()), Modifier.weight(1f))
                        ReviewTile("Tankvorgänge", "${r.refuels}×", null, Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReviewTile("Ø Verbrauch", r.avgCons?.let { "${f(it)} L/100km" } ?: "-", null, Modifier.weight(1f))
                        ReviewTile("Ø Literpreis", r.avgPpl?.let { "${f(it, 3)} €/L" } ?: "-", null, Modifier.weight(1f))
                    }
                    ReviewMonthChart(r.monthlyCosts)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReviewRow("Getankt gesamt", "${f(r.liters)} L")
                        ReviewRow("Kosten pro km", r.costPerKm?.let { "${f(it)} €/km" } ?: "-")
                        r.topMonth?.let { ReviewRow("Teuerster Monat", it) }
                        ReviewRow("Einträge gesamt", "${r.entryCount}")
                    }
                }
            }
        })
}

@Composable private fun ReviewHero(r: YearReview) {
    val cs = MaterialTheme.colorScheme
    val onC = cs.onPrimaryContainer
    val fuelShare = if (r.totalCost > 0) (r.fuelCost / r.totalCost).toFloat().coerceIn(0f, 1f) else 0f
    Surface(shape = RoundedCornerShape(20.dp), color = cs.primaryContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Gesamtkosten", style = MaterialTheme.typography.labelMedium, color = onC.copy(alpha = .75f))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${f(r.totalCost)} €", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = onC)
                pctDelta(r.totalCost, r.prevTotalCost)?.let {
                    Text("${deltaLabel(it)} vs. ${r.year - 1}", style = MaterialTheme.typography.labelMedium, color = onC.copy(alpha = .85f), modifier = Modifier.padding(bottom = 5.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))) {
                Box(Modifier.weight(fuelShare.coerceAtLeast(.001f)).fillMaxHeight().background(cs.primary))
                Box(Modifier.weight((1f - fuelShare).coerceAtLeast(.001f)).fillMaxHeight().background(onC.copy(alpha = .25f)))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Sprit ${f(r.fuelCost)} €", style = MaterialTheme.typography.labelSmall, color = onC)
                Text("Sonstiges ${f(r.expenseCost)} €", style = MaterialTheme.typography.labelSmall, color = onC)
            }
        }
    }
}

@Composable private fun ReviewTile(label: String, value: String, deltaPct: Double?, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            deltaPct?.let { Text("${deltaLabel(it)} vs. Vorjahr", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
        }
    }
}

@Composable private fun ReviewMonthChart(values: List<Double>) {
    val max = values.maxOrNull()?.takeIf { it > 0 } ?: return
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Kosten pro Monat", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().height(72.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
            values.forEach { v ->
                Box(
                    Modifier.weight(1f).fillMaxHeight((v / max).toFloat().coerceIn(.03f, 1f))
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

@Composable private fun ReviewRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

// ---------- Autos & Einstellungen ----------
@Composable fun CarDialog(car: Car?, dismiss: () -> Unit, onDelete: (() -> Unit)?, save: (Car) -> Unit) {
    var name by remember { mutableStateOf(car?.name ?: "") }; var fuel by remember { mutableStateOf(car?.fuel ?: FUELS[0]) }
    var tank by remember { mutableStateOf(car?.tank?.let { f(it, 0) } ?: "") }; var km by remember { mutableStateOf(car?.km?.toString() ?: "") }
    AlertDialog(dismiss, title = { Text(if (car == null) "Neues Auto" else "Auto bearbeiten") },
        confirmButton = { TextButton({ save((car ?: Car(name = "", fuel = "", tank = 0.0, km = 0)).copy(name = name, fuel = fuel, tank = tank.replace(',', '.').toDoubleOrNull() ?: 0.0, km = km.toIntOrNull() ?: 0)) }, enabled = name.isNotBlank()) { Text("Speichern") } },
        dismissButton = { Row { onDelete?.let { TextButton(it, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Löschen") } }; TextButton(dismiss) { Text("Abbrechen") } } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(name, "Name (z. B. Audi A1)", text = true) { name = it }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FUELS.forEach { x -> FilterChip(fuel == x, { fuel = x }, { Text(x) }, Modifier.height(48.dp)) } }
                Field(tank, "Tankgröße (Liter)") { tank = it }
                Field(km, "Aktueller Kilometerstand", false, last = true) { km = it }
            }
        })
}

@Composable fun CarsScreen(st: Store, onReminders: (Car) -> Unit) {
    var edit by remember { mutableStateOf<Car?>(null) }; var new by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(st.cars.filter { !it.del }, key = { it.id }) { c ->
            Surface({ edit = c }, Modifier.fillMaxWidth().animateItem(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Default.DirectionsCar, null, Modifier.size(28.dp), MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(c.name, style = MaterialTheme.typography.titleMedium)
                        Text("${c.fuel} · Tank ${f(c.tank, 0)} L · ${f(curKm(c, st.entries).toDouble(), 0)} km", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val rc = c.reminders.count { it.enabled }
                        if (rc > 0) Text("$rc aktive Erinnerung${if (rc == 1) "" else "en"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    IconButton({ onReminders(c) }) { Icon(Icons.Default.Notifications, "Erinnerungen") }
                }
            }
        }
        item { OutlinedButton({ new = true }, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(16.dp)) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Auto hinzufügen") } }
    }
    if (new) CarDialog(null, { new = false }, null) { st.upsert(it); if (st.sel.isEmpty()) { st.sel = it.id; st.pref() }; st.trySync(scope); new = false }
    edit?.let { c -> CarDialog(c, { edit = null }, { st.upsert(c.copy(del = true)); st.trySync(scope); edit = null }) { st.upsert(it); st.trySync(scope); edit = null } }
}

@Composable fun SettingsScreen(st: Store, car: Car?, onOpenReview: (Int) -> Unit) {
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
                    scope.launch(Dispatchers.IO) { st.status = try { if (pw.isNotEmpty() || st.token.isEmpty()) st.login(pw); st.sync(); "Synchronisiert" } catch (e: Exception) { "Fehler: ${e.message}" } }
                }, Modifier.fillMaxWidth().height(56.dp)) { Text(if (st.token.isEmpty()) "Anmelden" else "Synchronisieren") }
                if (st.status.isNotEmpty()) Text(st.status, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (car != null) {
            val years = availableReviewYears(car, st.entries.toList())
            val defaultYear = yearReviewTarget() ?: years.firstOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            OutlinedButton({ view.hap(); onOpenReview(defaultYear) }, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.Celebration, null); Spacer(Modifier.width(8.dp)); Text("Jahresrückblick $defaultYear anzeigen")
            }
            Text("Vom ${yearReviewWindowLabel()} erscheint der Jahresrückblick.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------- Verstecktes Debug-Menü (10x auf Autoauswahl tippen) ----------
@Composable fun DebugSheet(st: Store, car: Car?, scope: CoroutineScope, close: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    var pingResult by remember { mutableStateOf("Noch nicht getestet") }
    var pingBusy by remember { mutableStateOf(false) }
    var syncBusy by remember { mutableStateOf(false) }
    var purgeBusy by remember { mutableStateOf(false) }
    var confirmPurge by remember { mutableStateOf(false) }
    var showCalDialog by remember { mutableStateOf(false) }
    var calInput by remember { mutableStateOf("") }
    var dailyKmInput by remember { mutableStateOf(st.debugDailyKmOverride) }
    var permGranted by remember { mutableStateOf(ReminderNotifier.hasPermission(ctx)) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permGranted = granted
        if (granted) {
            ReminderNotifier.sendTestNotification(ctx, car, st.entries)
            Toast.makeText(ctx, "Test-Benachrichtigung gesendet", Toast.LENGTH_SHORT).show()
        }
    }
    val pi = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull() }
    val verCode = pi?.let { if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong() } ?: 0L
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.GERMANY) }
    val allEntries = st.entries.toList()
    val activeCars = st.cars.count { !it.del }
    val activeEntries = allEntries.count { !it.del }
    val purgedCars = st.cars.count { it.del }
    val purgedEntries = allEntries.count { it.del }
    val partialCount = allEntries.count { !it.del && it.type == "fuel" && !it.full }
    val calVer = st.calVersion
    val calFactor = remember(car?.id, calVer) { car?.let { st.calFactor(it.id) } ?: 1.0 }
    val calEntryId = remember(car?.id, calVer) { car?.let { st.calEntryId(it.id) } ?: "" }
    val calReported = remember(car?.id, calVer) { car?.let { st.calReportedKm(it.id) } ?: 0.0 }
    val calAt = remember(car?.id, calVer) { car?.let { st.calAt(it.id) } ?: 0L }
    val manualDailyKm = st.dailyKmOverrideValue()
    val analysis = car?.let {
        analyzeFuel(
            car = it,
            all = allEntries,
            dailyKmOverride = manualDailyKm,
            calFactor = calFactor,
            calibratedEntryId = calEntryId,
            useSmartAvg = st.debugSmartAnalysis
        )
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(close, sheetState = sheetState) {
        Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.BugReport, null, tint = MaterialTheme.colorScheme.primary)
                Text("Debug-Menü", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }

            // 1. Intelligente Tank-Analyse
            DebugSection("Intelligente Tank-Analyse") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Nutzerdaten-Analyse aktivieren", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text("Gewichtet neuere Verbräuche stärker, nutzt aktuelle km/Tag & kalkuliert eine kleine Reserve ein.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(st.debugSmartAnalysis, { view.hap(); st.setSmartAnalysis(it) })
                }
                if (st.debugSmartAnalysis && analysis != null) {
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
                    DebugRow("Datenbasis", analysis.confidence)
                    DebugRow("Ø Verbrauch (gesamt / gew.)", "${analysis.simpleAvg?.let { f(it) } ?: "-"} / ${analysis.smartAvg?.let { f(it) } ?: "-"} L/100km")
                    analysis.consStdDev?.let { DebugRow("Schwankung (Streuung)", "±${f(it)} L/100km") }
                    DebugRow("Fahrleistung (${analysis.perDaySource})", "${f(analysis.effectivePerDay, 1)} km/Tag")
                    DebugRow("Gesamt-Ø / Aktuell", "${f(analysis.overallPerDay, 1)} / ${analysis.recentPerDay?.let { f(it, 1) } ?: "-"} km/Tag")
                    analysis.typicalFillLiters?.let { DebugRow("Typische Tankmenge", "${f(it, 1)} L") }
                    if (analysis.reserveLiters != null && analysis.reserveKm != null) {
                        DebugRow("Reservepuffer", "${f(analysis.reserveLiters, 1)} L (~${f(analysis.reserveKm, 0)} km)")
                    }
                    val nextRefuelStr = when (val rf = analysis.refuelNowKm) {
                        null -> "-"
                        else -> if (rf <= 0.0) "Jetzt tanken!" else "in ~${f(rf, 0)} km" + (analysis.refuelDate?.let { " (ca. ${dt(it)})" } ?: "")
                    }
                    val emptyStr = analysis.remNowKm?.let {
                        "in ~${f(it, 0)} km" + (analysis.emptyDate?.let { d -> " (ca. ${dt(d)})" } ?: "")
                    } ?: "-"
                    DebugRow("Nächstes Tanken (heute)", nextRefuelStr)
                    DebugRow("Tank leer (heute ca.)", emptyStr)
                }
            }

            // 2. Restreichweite & Kalibrierung
            if (car != null && analysis != null) {
                DebugSection("Restreichweite & Kalibrierung") {
                    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .5f)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Ungefähre Restreichweite (heute)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                analysis.remNowKm?.let { "~${f(it, 0)} km" } ?: "Keine Daten",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (analysis.remAtLastEntryKm != null && analysis.lastEntry != null) {
                                Text(
                                    "Letzter Eintrag (${dt(analysis.lastEntry.date)}): ~${f(analysis.remAtLastEntryKm, 0)} km" +
                                        if (analysis.estDrivenSinceLastKm >= 1.0) " · seitdem ~${f(analysis.estDrivenSinceLastKm, 0)} km geschätzt" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    DebugRow(
                        "Volle Reichweite (unkal. / kal.)",
                        "${analysis.baseFullRangeKm?.let { f(it, 0) } ?: "-"} / ${analysis.calibratedFullRangeKm?.let { f(it, 0) } ?: "-"} km"
                    )
                    DebugRow(
                        "Kalibrierungsfaktor",
                        "${f(calFactor, 2)}×" + if (calAt > 0L) " (${dt(calAt)}, ${f(calReported, 0)} km)" else " (Standard)"
                    )
                    Button({
                        view.hap()
                        calInput = analysis.remAtLastEntryKm?.let { f(it, 0) } ?: ""
                        showCalDialog = true
                    }, Modifier.fillMaxWidth(), enabled = analysis.canCalibrate && analysis.baseFullRangeKm != null) {
                        Icon(Icons.Default.Tune, null); Spacer(Modifier.width(8.dp))
                        Text("Kalibrieren")
                    }
                    val calHint = when {
                        analysis.baseFullRangeKm == null -> "Mindestens zwei Volltankungen nötig."
                        analysis.canCalibrate && analysis.lastEntry != null ->
                            "Bereit für Tankvorgang vom ${dt(analysis.lastEntry.date)} (${f(analysis.lastEntry.km.toDouble(), 0)} km)."
                        analysis.lastEntry?.type == "fuel" ->
                            "Für den letzten Tankvorgang bereits kalibriert."
                        else ->
                            "Nur direkt nach einem Tankvorgang aktivierbar."
                    }
                    Text(calHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (calFactor != 1.0 || calAt > 0L) {
                        TextButton({
                            view.hap()
                            st.resetCalibration(car.id)
                            Toast.makeText(ctx, "Kalibrierung zurückgesetzt", Toast.LENGTH_SHORT).show()
                        }, Modifier.fillMaxWidth()) {
                            Text("Kalibrierung zurücksetzen")
                        }
                    }
                }
            }

            // 3. Live-Benachrichtigungen
            DebugSection("Benachrichtigungen") {
                DebugRow("Berechtigung", if (permGranted) "Erteilt" else "Fehlt (Android 13+)")
                DebugRow("Kanal aktiv", if (ReminderNotifier.isChannelEnabled(ctx)) "Ja" else "Deaktiviert")
                Button({
                    view.hap(1)
                    if (Build.VERSION.SDK_INT >= 33 && !ReminderNotifier.hasPermission(ctx)) {
                        permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        val sent = ReminderNotifier.sendTestNotification(ctx, car, allEntries)
                        Toast.makeText(ctx, if (sent) "Test-Benachrichtigung gesendet" else "Keine Berechtigung", Toast.LENGTH_SHORT).show()
                    }
                }, Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.NotificationsActive, null); Spacer(Modifier.width(8.dp))
                    Text("Test-Benachrichtigung senden")
                }
                OutlinedButton({
                    view.hap()
                    ReminderNotifier.clearDedup(ctx)
                    ReminderNotifier.checkAndNotify(ctx, st.cars, allEntries)
                    Toast.makeText(ctx, "checked", Toast.LENGTH_SHORT).show()
                }, Modifier.fillMaxWidth()) {
                    Text("Fällige Erinnerungen prüfen")
                }
            }

            // 2. Server & Sync
            DebugSection("Server & Sync-Status") {
                DebugRow("Backend aktiv", if (st.useBackend) "Ja" else "Nein")
                DebugRow("Server-URL", st.url.ifBlank { "-" })
                DebugRow("Benutzer", st.user.ifBlank { "-" })
                DebugRow("Token", if (st.token.isNotEmpty()) "Vorhanden (${st.token.take(6)}…)" else "Leer")
                DebugRow("Letzter Status", st.status.ifBlank { "-" })
                DebugRow("Letzter HTTP-Code", if (st.lastHttpCode > 0) "${st.lastHttpCode}" else "-")
                DebugRow("Letzte Latenz", if (st.lastSyncMs > 0) "${st.lastSyncMs} ms" else "-")
                DebugRow("Letzter Sync", if (st.lastSyncAt > 0) "${dt(st.lastSyncAt)} ${timeFmt.format(Date(st.lastSyncAt))}" else "Noch nie")
                DebugRow("Ping-Test", pingResult)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({
                        view.hap(); pingBusy = true; pingResult = "Teste…"
                        scope.launch { pingResult = st.pingServer(); pingBusy = false }
                    }, Modifier.weight(1f), enabled = !pingBusy) { Text("Ping") }
                    Button({
                        view.hap(); syncBusy = true
                        scope.launch {
                            val ok = st.syncNow()
                            syncBusy = false
                            view.hap(if (ok) 1 else 2)
                        }
                    }, Modifier.weight(1f), enabled = !syncBusy && st.canSync()) { Text("Sync") }
                }
                if (st.token.isNotEmpty()) {
                    TextButton({
                        view.hap(); st.token = ""; st.pref(); st.status = "Token lokal gelöscht"
                    }, Modifier.fillMaxWidth(), colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Text("Auth-Token löschen")
                    }
                }
            }

            // 5. Entwicklungsdaten & Optionen
            DebugSection("dev options") {
                DebugRow("App-Version", "${pi?.versionName ?: "?"} ($verCode)")
                DebugRow("Android", "API ${Build.VERSION.SDK_INT} (${Build.VERSION.RELEASE}) · ${Build.MODEL}")
                DebugRow("Datenbank-Datei", "${st.storageSizeBytes()} Bytes (carfoo.json)")
                DebugRow("Autos (aktiv / gesamt)", "$activeCars / ${st.cars.size}")
                DebugRow("Einträge (aktiv / gesamt)", "$activeEntries / ${allEntries.size}")
                DebugRow("Gelöschte Daten (Purge)", if (purgedCars + purgedEntries > 0) "$purgedCars Autos · $purgedEntries Einträge" else "Keine (lokal)")
                DebugRow("Teilbetankungen", "$partialCount")
                if (car != null && analysis != null) {
                    val s = calc(car, allEntries, dailyKmOverride = manualDailyKm, calFactor = calFactor)
                    val km = curKm(car, allEntries)
                    DebugRow("Auto-ID", car.id.take(8) + "…")
                    DebugRow("curKm / Segmente", "$km km / ${s.cons.size}")
                    DebugRow("Ø / Rest / Tanken", "${s.avg?.let { f(it) } ?: "-"} L · ${s.rem?.let { f(it, 0) } ?: "-"} km · ${s.refuel?.let { f(it, 0) } ?: "-"} km")
                    DebugRow("Aktive Erinnerungen", "${car.reminders.count { it.enabled }} / ${car.reminders.size}")
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
                Text("Täglicher Verbrauch (km/Tag überschreiben)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                DebugRow(
                    "Aktive Quelle",
                    manualDailyKm?.let { "Manuell: ${f(it, 1)} km/Tag" }
                        ?: analysis?.let { "Auto (${it.perDaySource}): ${f(it.effectivePerDay, 1)} km/Tag" }
                        ?: "Automatisch"
                )
                Field(dailyKmInput, "Tagesfahrleistung (km/Tag)", dec = true, last = true) { dailyKmInput = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({
                        val parsed = dailyKmInput.trim().replace(',', '.').toDoubleOrNull()
                        if (parsed != null && parsed.isFinite() && parsed > 0.0) {
                            st.setDailyKmOverride(dailyKmInput)
                            view.hap(1)
                            Toast.makeText(ctx, "Tagesverbrauch auf ${f(parsed, 1)} km/Tag gesetzt", Toast.LENGTH_SHORT).show()
                        } else {
                            view.hap(2)
                            Toast.makeText(ctx, "Bitte eine Zahl > 0 eingeben", Toast.LENGTH_SHORT).show()
                        }
                    }, Modifier.weight(1f)) { Text("Übernehmen") }
                    OutlinedButton({
                        dailyKmInput = ""
                        st.setDailyKmOverride("")
                        view.hap()
                        Toast.makeText(ctx, "Automatische Berechnung aktiv", Toast.LENGTH_SHORT).show()
                    }, Modifier.weight(1f), enabled = manualDailyKm != null || dailyKmInput.isNotBlank()) { Text("Auto") }
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
                DebugRow("Rückblick-Fenster (${yearReviewWindowLabel()})", yearReviewTarget()?.toString() ?: "Inaktiv")
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Jahresrückblick-Banner simulieren", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text("Zeigt das Rückblick-Banner sofort", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(st.debugForceReview, { view.hap(); st.debugForceReview = it })
                }
                OutlinedButton({
                    view.hap(1)
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("carfoo.json", st.rawJson()))
                    Toast.makeText(ctx, "JSON in Zwischenablage kopiert", Toast.LENGTH_SHORT).show()
                }, Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.ContentCopy, null); Spacer(Modifier.width(8.dp))
                    Text("JSON-Daten kopieren")
                }
                OutlinedButton({
                    view.hap(3)
                    confirmPurge = true
                }, Modifier.fillMaxWidth(),
                    enabled = !purgeBusy && (purgedCars + purgedEntries > 0 || st.canSync()),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Icon(Icons.Default.DeleteForever, null); Spacer(Modifier.width(8.dp))
                    Text(if (purgeBusy) "Entferne…" else "Gepurgete Daten entfernen")
                }
            }
        }
    }

    if (showCalDialog && car != null && analysis != null && analysis.lastEntry != null) {
        val targetEntry = analysis.lastEntry
        val parsedKm = calInput.trim().replace(',', '.').toDoubleOrNull()
        val factorPreview = parsedKm?.let { computeCalibrationFactor(car, allEntries, it, st.debugSmartAnalysis) }
        AlertDialog(
            onDismissRequest = { showCalDialog = false },
            title = { Text("Restreichweite kalibrieren") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Gib die Restreichweite laut Bordcomputer direkt nach dem Tankvorgang vom ${dt(targetEntry.date)} (${f(targetEntry.km.toDouble(), 0)} km) ein.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Field(calInput, "Restreichweite laut Auto (km)", dec = true, last = true) { calInput = it }
                    if (factorPreview != null) {
                        Text(
                            "Neuer Kalibrierungsfaktor: ${f(factorPreview, 2)}×",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else if (calInput.isNotBlank()) {
                        Text(
                            "Ungültiger Wert (bitte positive km-Angabe).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton({
                    val kmVal = parsedKm ?: return@TextButton
                    val nf = computeCalibrationFactor(car, allEntries, kmVal, st.debugSmartAnalysis) ?: return@TextButton
                    st.setCalibration(car.id, targetEntry.id, nf, kmVal)
                    view.hap(1)
                    showCalDialog = false
                    Toast.makeText(ctx, "Kalibriert (Faktor ${f(nf, 2)}×)", Toast.LENGTH_SHORT).show()
                }, enabled = factorPreview != null) { Text("Speichern") }
            },
            dismissButton = {
                TextButton({ showCalDialog = false }) { Text("Abbrechen") }
            }
        )
    }

    if (confirmPurge) {
        AlertDialog(
            onDismissRequest = { confirmPurge = false },
            title = { Text("Gepurgete Daten endgültig entfernen?") },
            text = {
                Text(
                    if (st.canSync())
                        "Alle als gelöscht markierten Autos und Einträge (lokal: $purgedCars Autos, $purgedEntries Einträge) werden dauerhaft lokal und auf dem Server aus der Datenbank entfernt. Andere Geräte sollten anschließend neu synchronisiert werden."
                    else
                        "Alle als gelöscht markierten Autos und Einträge ($purgedCars Autos, $purgedEntries Einträge) werden dauerhaft aus der lokalen Datenbank (carfoo.json) entfernt."
                )
            },
            confirmButton = {
                TextButton({
                    confirmPurge = false
                    purgeBusy = true
                    scope.launch {
                        val msg = if (st.canSync()) {
                            val synced = st.syncNow()
                            if (!synced) {
                                view.hap(2)
                                "Sync vor Purge fehlgeschlagen: ${st.status}"
                            } else {
                                try {
                                    val (sc, se) = st.purgeServer()
                                    val (lc, le) = st.purgeLocal()
                                    view.hap(1)
                                    "Entfernt · Server: $sc Autos / $se Einträge · Lokal: $lc Autos / $le Einträge"
                                } catch (e: Exception) {
                                    view.hap(2)
                                    if (e.message == "HTTP 404") {
                                        "Server unterstützt /api/purge noch nicht (Backend aktualisieren)"
                                    } else {
                                        "Server-Purge fehlgeschlagen: ${e.message}"
                                    }
                                }
                            }
                        } else {
                            val (lc, le) = st.purgeLocal()
                            view.hap(1)
                            "Lokal entfernt: $lc Autos, $le Einträge"
                        }
                        purgeBusy = false
                        Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                    }
                }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Text("Endgültig löschen")
                }
            },
            dismissButton = {
                TextButton({ confirmPurge = false }) { Text("Abbrechen") }
            }
        )
    }
}

@Composable private fun DebugSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable private fun DebugRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
    }
}
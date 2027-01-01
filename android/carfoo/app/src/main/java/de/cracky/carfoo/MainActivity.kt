@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
package de.cracky.carfoo

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val st = Store(applicationContext)
        setContent {
            Theme {
                var showSplash by remember { mutableStateOf(b == null) }
                Box(Modifier.fillMaxSize()) {
                    App(st, showSplash)
                    if (showSplash) {
                        SplashOverlay { showSplash = false }
                    }
                }
            }
        }
    }
}

private val SplashDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val SplashAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

@Composable
private fun SplashOverlay(onFinished: () -> Unit) {
    val scale = remember { Animatable(0.84f) }
    val iconAlpha = remember { Animatable(1f) }
    val bgAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        scale.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 160, easing = SplashDecelerate)
        )
        delay(100)
        kotlinx.coroutines.coroutineScope {
            launch {
                scale.animateTo(
                    targetValue = 2.4f,
                    animationSpec = tween(durationMillis = 280, easing = SplashAccelerate)
                )
            }
            launch {
                iconAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 240, easing = SplashAccelerate)
                )
            }
            launch {
                bgAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 160, easing = SplashAccelerate)
                )
            }
        }
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = bgAlpha.value)),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(108.dp)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    alpha = iconAlpha.value
                }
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
    }
}

private enum class AppTab { TIMELINE, STATIONS, STATS, CARS, SETTINGS }

@Composable
fun App(st: Store, splashActive: Boolean = false) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val ctx = LocalContext.current
    var refreshing by remember { mutableStateOf(false) }
    var stationsLoading by remember { mutableStateOf(false) }
    var stationsPullRefreshing by remember { mutableStateOf(false) }
    var stationsRefreshTrigger by remember { mutableIntStateOf(0) }
    var showSyncBar by remember { mutableStateOf(false) }
    var syncBarSince by remember { mutableLongStateOf(0L) }
    LaunchedEffect(st.syncing, stationsLoading) {
        if (st.syncing || stationsLoading) {
            syncBarSince = System.currentTimeMillis()
            showSyncBar = true
        } else {
            stationsPullRefreshing = false
            val left = 600 - (System.currentTimeMillis() - syncBarSince)
            if (left > 0) delay(left)
            showSyncBar = false
        }
    }
    val cars = st.cars.filter { !it.del }
    val car = cars.find { it.id == st.sel } ?: cars.firstOrNull()
    val fuelApiActive = st.canUseFuelApi()
    var showOnboarding by remember { mutableStateOf(st.needsOnboarding()) }
    var tab by remember { mutableStateOf(if (st.cars.none { !it.del }) AppTab.CARS else AppTab.TIMELINE) }
    LaunchedEffect(car?.id, car?.fuel) {
        if (car != null) st.syncProviderForCar(car)
    }
    LaunchedEffect(fuelApiActive) {
        if (!fuelApiActive && tab == AppTab.STATIONS) tab = AppTab.TIMELINE
    }
    var sheet by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<Entry?>(null) }
    var reminderCar by remember { mutableStateOf<Car?>(null) }
    var reviewYear by remember { mutableStateOf<Int?>(null) }
    var showDebug by remember { mutableStateOf(false) }
    var changelogReleases by remember { mutableStateOf<List<ChangelogRelease>>(emptyList()) }
    var pendingVersionCode by remember { mutableIntStateOf(-1) }

    LaunchedEffect(Unit) {
        ReminderNotifier.ensureChannel(ctx)
        ReminderNotifier.scheduleDaily(ctx)
        ReminderNotifier.checkAndNotify(ctx, st.cars, st.entries)
        st.trySync(scope)
        val (currentCode, currentName) = currentAppVersion(ctx)
        val lastCode = st.lastVersionCode()
        if (lastCode in 0 until currentCode) {
            val pending = pendingChangelogReleases(
                parseChangelog(ctx),
                lastCode,
                currentCode,
                currentName
            )
            if (pending.isNotEmpty()) {
                pendingVersionCode = currentCode
                changelogReleases = pending
            } else {
                st.setLastVersionCode(currentCode)
            }
        } else if (currentCode > lastCode) {
            st.setLastVersionCode(currentCode)
        }
    }

    if (showOnboarding) {
        OnboardingScreen(st) {
            showOnboarding = false
            tab = if (st.cars.any { !it.del }) AppTab.TIMELINE else AppTab.CARS
        }
        return
    }

    Scaffold(
        topBar = {
            AnimatedVisibility(
                tab == AppTab.TIMELINE || tab == AppTab.STATIONS || tab == AppTab.STATS,
                enter = expandVertically(tween(220), expandFrom = Alignment.Top) + fadeIn(tween(220)),
                exit = shrinkVertically(tween(200), shrinkTowards = Alignment.Top) + fadeOut(tween(150))
            ) {
                TopBar(st, cars, car, { car?.let { reminderCar = it } }, { showDebug = true })
            }
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
                val navItems = buildList {
                    add(Triple(AppTab.TIMELINE, "Verlauf", Icons.Default.Timeline))
                    if (fuelApiActive) {
                        val isEvProvider = st.fuelApiProvider == PROVIDER_OPENCHARGEMAP
                        add(
                            Triple(
                                AppTab.STATIONS,
                                if (isEvProvider) "Laden" else "Tanken",
                                if (isEvProvider) Icons.Default.EvStation else Icons.Default.LocalGasStation
                            )
                        )
                    }
                    add(Triple(AppTab.STATS, "Statistik", Icons.Default.BarChart))
                    add(Triple(AppTab.CARS, "Autos", Icons.Default.DirectionsCar))
                    add(Triple(AppTab.SETTINGS, "Einstellungen", Icons.Default.Settings))
                }
                navItems.forEach { (id, n, ic) ->
                    NavigationBarItem(
                        tab == id,
                        { if (tab != id) view.hap(); tab = id },
                        { Icon(ic, n) },
                        label = { Text(n, maxLines = 1) },
                        alwaysShowLabel = false
                    )
                }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(
                (tab == AppTab.TIMELINE || tab == AppTab.STATS) && car != null,
                enter = scaleIn() + fadeIn(),
                exit = scaleOut() + fadeOut()
            ) {
                FloatingActionButton({ view.hap(); sheet = true }, shape = CircleShape) {
                    Icon(Icons.Default.Add, "Neu")
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad)) {
            PullToRefreshBox(if (tab == AppTab.STATIONS) stationsPullRefreshing else refreshing, {
                view.hap()
                if (tab == AppTab.STATIONS) {
                    stationsPullRefreshing = true
                    stationsRefreshTrigger++
                } else if (st.canSync()) {
                    refreshing = true
                    scope.launch {
                        val ok = st.syncNow()
                        refreshing = false
                        if (ok) ReminderNotifier.checkAndNotify(ctx, st.cars, st.entries)
                        view.hap(if (ok) 1 else 2)
                        if (!ok) Toast.makeText(ctx, st.status, Toast.LENGTH_LONG).show()
                    }
                } else {
                    Toast.makeText(ctx, "Sync nicht eingerichtet (Einstellungen)", Toast.LENGTH_SHORT).show()
                }
            }, Modifier.fillMaxSize()) {
                SharedTransitionLayout {
                    AnimatedContent(
                        tab,
                        transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) },
                        label = "tab"
                    ) { t ->
                        val reviewMod = Modifier.sharedElement(
                            rememberSharedContentState("year_review"),
                            animatedVisibilityScope = this
                        )
                        when (t) {
                            AppTab.CARS -> CarsScreen(st) { reminderCar = it }
                            AppTab.SETTINGS -> SettingsScreen(st, car) { y -> reviewYear = y }
                            AppTab.STATIONS -> StationsScreen(
                                st = st,
                                car = car,
                                refreshTrigger = stationsRefreshTrigger,
                                onLoadingChange = { stationsLoading = it },
                                onRefreshDone = { stationsPullRefreshing = false }
                            )
                            AppTab.TIMELINE -> if (car == null) {
                                Box(Modifier.fillMaxSize(), Alignment.Center) { Text("noch kein Auto da ¬_¬") }
                            } else {
                                Timeline(st, car, { view.hap(); edit = it }, { reminderCar = car }, { y -> reviewYear = y }, reviewMod)
                            }
                            AppTab.STATS -> if (car == null) {
                                Box(Modifier.fillMaxSize(), Alignment.Center) { Text("noch kein Auto da ¬_¬") }
                            } else {
                                StatsScreen(st, car, reviewMod) { y -> reviewYear = y }
                            }
                        }
                    }
                }
            }
            AnimatedVisibility(
                showSyncBar,
                Modifier.align(Alignment.TopCenter),
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(250))
            ) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }

    if (car != null && (sheet || edit != null)) {
        EntrySheet(st, car, scope, edit) { sheet = false; edit = null }
    }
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
    if (!splashActive && !showOnboarding && changelogReleases.isNotEmpty()) {
        ChangelogDialog(changelogReleases) {
            if (pendingVersionCode >= 0) st.setLastVersionCode(pendingVersionCode)
            changelogReleases = emptyList()
        }
    }
}

@Composable
fun TopBar(st: Store, cars: List<Car>, car: Car?, onReminders: () -> Unit, onDebug: () -> Unit) {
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
                Row(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            val now = System.currentTimeMillis()
                            val next = if (now - lastTap <= 1500L) tapCount + 1 else 1
                            lastTap = now
                            if (next >= 10) {
                                tapCount = 0; open = false; view.hap(1); onDebug()
                            } else {
                                tapCount = next; view.hap(); if (next < 4) open = true
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(car?.name ?: "Kein Auto", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "${car?.let(::carFuelSummary) ?: ""} · ${f(km.toDouble(), 0)} km",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
                    cars.forEach { c ->
                        DropdownMenuItem({ Text(c.name) }, {
                            view.hap(); tapCount = 0; st.sel = c.id; st.pref(); open = false
                        })
                    }
                }
            }
        },
        actions = {
            if (car != null) {
                IconButton(onReminders) {
                    BadgedBox(badge = { if (alertCount > 0) Badge { Text("$alertCount") } }) {
                        Icon(
                            if (alertCount > 0) Icons.Default.NotificationsActive else Icons.Default.Notifications,
                            "Erinnerungen"
                        )
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent
        )
    )
}

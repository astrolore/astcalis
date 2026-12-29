package com.astcalis

import android.os.Bundle
import android.widget.Toast
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

private val week = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
private val colors = darkColorScheme(
    primary = Color(0xFF7CF2B0), onPrimary = Color(0xFF00391F),
    secondaryContainer = Color(0xFF244B38), onSecondaryContainer = Color(0xFFC4F7D9),
    tertiary = Color(0xFFFFC46B), background = Color(0xFF0E1412), onBackground = Color(0xFFE3EEE8),
    surface = Color(0xFF0E1412), onSurface = Color(0xFFE3EEE8),
    surfaceContainer = Color(0xFF18201D), surfaceContainerHigh = Color(0xFF202A26),
    surfaceContainerHighest = Color(0xFF2A3531)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        app.rive.runtime.kotlin.core.Rive.init(this)
        appTheme = prefs(this).getString("theme", appTheme)!!
        appMode = prefs(this).getString("mode", appMode)!!
        appChoice = appTheme
        appTheme = effectiveTheme(this, appChoice)
        settle(this, load(this))
        schedule(this)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        setContent { MaterialTheme(colorScheme = scheme()) { App() } }
    }
}

@Composable
fun App() {
    val dark = isDarkTheme()
    val act = LocalContext.current as ComponentActivity
    val bars = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
    SideEffect { act.enableEdgeToEdge(bars, bars) }
    Box(Modifier.fillMaxSize()) { Backdrop(); AppInner() }
}

@Composable
fun AppInner() {
    val c = LocalContext.current
    var plan by remember { mutableStateOf(load(c)) }
    val view = androidx.compose.ui.platform.LocalView.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val update: (Plan) -> Unit = { plan = it; save(c, it) }
    var active by rememberSaveable { mutableStateOf<String?>(null) }
    val running = active
    if (running != null) {
        Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) { pad -> Box(Modifier.padding(pad)) { Workout(running, plan, update) { active = null } } }
        return
    }
    val tabs = listOf("Today" to Icons.Rounded.Today, "Eat" to Icons.Rounded.Restaurant,
        "Stats" to Icons.Rounded.ShowChart, "Setup" to Icons.Rounded.Person)
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, bottomBar = {
        val cs = MaterialTheme.colorScheme
        Surface(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), RoundedCornerShape(32.dp),
            cs.surfaceContainer.copy(alpha = .72f), border = BorderStroke(1.dp, cs.outline.copy(alpha = .25f))) {
            Row(Modifier.padding(6.dp), Arrangement.spacedBy(4.dp)) {
                tabs.forEachIndexed { i, t ->
                    val on = tab == i
                    val bg by animateColorAsState(if (on) cs.primaryContainer else Color.Transparent, label = "tabBg")
                    Box(Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(24.dp)).background(bg)
                        .clickable { Fx.tick(view); if (tab == i && i == 3) setupReset++; tab = i }, Alignment.Center) {
                        Icon(t.second, t.first, tint = if (on) cs.onPrimaryContainer else cs.onSurfaceVariant)
                    }
                }
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            Crossfade(tab, animationSpec = tween(240), label = "tab") { t ->
                when (t) {
                    0 -> Today(plan, update) { active = it }
                    1 -> Eat(plan)
                    2 -> Stats(plan)
                    else -> Setup(plan, update)
                }
            }
        }
    }
}

@Composable
fun Page(title: String, action: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    key(title) {
        val state = rememberScrollState()
        val info = remember { PageInfo(state) }
        CompositionLocalProvider(LocalPage provides info) {
        Column(Modifier.fillMaxSize().onGloballyPositioned { info.top = it.positionInWindow().y; info.bottom = info.top + it.size.height }
            .verticalScroll(state).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                if (title == "ASTCALIS") Wordmark() else Text(title, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black)
                action?.invoke()
            }
            content()
        }
    }
        }
}

@Composable
fun Today(p: Plan, update: (Plan) -> Unit, open: (String) -> Unit) {
    val c = LocalContext.current
    val now = LocalDate.now()
    val day = p.days[now.dayOfWeek.value - 1]
    var rev by remember { mutableIntStateOf(0) }
    var quitting by remember { mutableStateOf(false) }
    val logs = remember(rev, now) { settle(c, p) }
    val date = now.toString()
    val entry = logs.optJSONObject(date)
    val status = entry?.optString("status")
    Page("ASTCALIS") {
        Text("${now.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH))}, ${nice(now)}")
        Card(Modifier.fillMaxWidth(), blob, CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer)) {
            Column(Modifier.padding(22.dp), Arrangement.spacedBy(16.dp)) {
                Text(entry?.optString("split")?.ifEmpty { null } ?: day.name,
                    style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black)
                if (entry != null && (status == "full" || status == "partial")) {
                    Text(if (status == "full") "Workout complete ✓" else "Logged as partial")
                    if (status == "partial" && left(entry).isNotEmpty()) Button({ leftover(c, date); open(date) },
                        Modifier.fillMaxWidth().height(60.dp)) { Text("Finish leftover workout") }
                    val colors = MaterialTheme.colorScheme
                    Button({ share(c, entry, streak(logs, false), colors) }, Modifier.fillMaxWidth().height(60.dp)) {
                        Icon(Icons.Filled.Share, null); Text("  Share workout")
                    }
                } else if (status == "paused" || day.ex.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                    Button({ if (entry == null || status != "paused") begin(c, date, day, p); open(date) },
                        Modifier.weight(1f).height(60.dp)) {
                        Icon(Icons.Filled.PlayArrow, null)
                        Text(if (status == "paused") "Resume workout" else "Start workout", style = MaterialTheme.typography.titleMedium)
                    }
                    if (status == "paused") IconButton({ quitting = true }) { Icon(Icons.Filled.Close, "Quit") }
                }
            }
        }
        val cs = MaterialTheme.colorScheme
        val easyOnes = remember(rev, now) { day.ex.filter { x -> easy(c, x)?.let { !snoozed(c, x, it) } == true } }
        var swap by remember { mutableStateOf<Ex?>(null) }
        easyOnes.forEach { x ->
            Card(Modifier.fillMaxWidth(), RoundedCornerShape(28.dp), CardDefaults.cardColors(cs.tertiaryContainer, cs.onTertiaryContainer)) {
                Column(Modifier.padding(18.dp), Arrangement.spacedBy(8.dp)) {
                    Text("${x.name} ${if (x.name.endsWith("s")) "are" else "is"} too easy for you", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                    Button({ swap = x }, Modifier.fillMaxWidth()) { Text("Swap exercise with harder variation") }
                    OutlinedButton({ easy(c, x)?.let { snooze(c, x, it) }; rev++ }, Modifier.fillMaxWidth()) { Text("Remind me to use more weights") }
                }
            }
        }
        swap?.let { old ->
            ExDialog(null, old.sets, { swap = null }, null) { new ->
                val index = now.dayOfWeek.value - 1
                update(p.copy(days = p.days.mapIndexed { k, dd ->
                    if (k == index || dd.name == day.name) dd.copy(ex = dd.ex.map { if (it.name == old.name) new else it }) else dd
                }))
                link(c, old.name, new.name)
                swap = null; rev++
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("${readList(c, "meals_$date").size}", "meals today")
            StatTile("🔥 ${streak(logs, day.ex.isEmpty())}", "streak")
        }
        ProteinCard(eaten(c, date).roundToInt(), p.goal)
        if (quitting) AlertDialog({ quitting = false },
            confirmButton = { TextButton({ quit(c, date); quitting = false; rev++ }) { Text("Quit") } },
            dismissButton = { TextButton({ quitting = false }) { Text("Cancel") } },
            title = { Text("Quit workout?") })
        if (day.ex.isNotEmpty()) Card(Modifier.fillMaxWidth(), RoundedCornerShape(28.dp)) {
            day.ex.forEach { ListItem({ Text(it.name, fontWeight = FontWeight.Bold) },
                trailingContent = { Text("${it.sets} × ${if (it.hold) "hold" else "reps"}") }) }
        }
    }
}

class PageInfo(val state: ScrollState) { var top = 0f; var bottom = 0f }
val LocalPage = compositionLocalOf<PageInfo?> { null }

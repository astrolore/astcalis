package com.astcalis

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import org.json.*

fun clock(s: Int) = "%d:%02d".format(s / 60, s % 60)
private data class Step(val kind: Char, val ex: Ex, val set: Int)
private fun now() = System.currentTimeMillis()

private fun key(s: JSONObject) = "${s.getString("n")}#${s.getInt("set")}"
private fun doneKeys(e: JSONObject) = e.sets().filter { it.getInt("v") > 0 }.map { key(it) }.toSet()
private fun pairs(e: JSONObject) = e.getJSONArray("ex").ex().flatMap { x -> (x.from..x.sets).map { x to it } }
fun left(e: JSONObject) = doneKeys(e).let { d -> pairs(e).filter { "${it.first.name}#${it.second}" !in d } }

fun leftover(c: Context, date: String) {
    val e = logs(c).getJSONObject(date)
    e.put("have", JSONArray(doneKeys(e))).put("warm", JSONArray()).put("i", 0).put("status", "paused")
    listOf("t", "el", "h").forEach { e.remove(it) }
    put(c, date, e)
}

private fun have(e: JSONObject) = e.optJSONArray("have")?.let { a -> List(a.length()) { a.getString(it) }.toSet() } ?: emptySet()

private fun steps(e: JSONObject): List<Step> {
    val h = have(e)
    val sets = pairs(e).filter { "${it.first.name}#${it.second}" !in h }
    return e.getJSONArray("warm").ex().map { Step('w', it, 1) } + sets.flatMapIndexed { k, (x, s) ->
        listOfNotNull(Step('s', x, s), sets.getOrNull(k + 1)?.let { Step('r', it.first, it.second) })
    }
}

@Composable
private fun Wide(label: String, enabled: Boolean = true, fx: (View) -> Unit = Fx::tap, click: () -> Unit) {
    val v = LocalView.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) .95f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "press")
    Button({ fx(v); click() }, Modifier.fillMaxWidth().height(68.dp).scale(s), enabled, RoundedCornerShape(34.dp), interactionSource = src) {
        Text(label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Big(text: String) = Text(text, fontSize = 76.sp, fontWeight = FontWeight.Black)

private fun Modifier.vertical() = layout { m, _ ->
    val p = m.measure(Constraints(maxWidth = 210.dp.roundToPx()))
    layout(p.height, p.width) { p.placeWithLayer(-(p.width / 2 - p.height / 2), -(p.height / 2 - p.width / 2)) { rotationZ = -90f } }
}

@Composable
private fun Side(notes: List<String>, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (notes.isNotEmpty()) Column(Modifier.vertical(), Arrangement.spacedBy(2.dp)) {
            notes.forEachIndexed { k, s ->
                Text(s, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = if (k > 0) FontWeight.Bold else FontWeight.Normal,
                    color = if (k > 0) cs.tertiary else cs.onSurfaceVariant)
            }
        }
        Box(Modifier.weight(1f), Alignment.Center) { content() }
    }
}

@Composable
private fun Count(n: Int) = AnimatedContent(n, label = "count", transitionSpec = {
    if (targetState > initialState) (slideInVertically { it / 2 } + fadeIn(tween(180))) togetherWith (slideOutVertically { -it / 2 } + fadeOut(tween(120)))
    else (slideInVertically { -it / 2 } + fadeIn(tween(180))) togetherWith (slideOutVertically { it / 2 } + fadeOut(tween(120)))
}) { Big("$it") }

@Composable
private fun Dial(p: Float, scale: Float = 1f, content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    val a by animateFloatAsState(p.coerceIn(0f, 1f), spring(Spring.DampingRatioNoBouncy, Spring.StiffnessLow), label = "dial")
    Box(Modifier.size(220.dp).scale(scale), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            drawCircle(cs.surfaceContainer)
            drawArc(cs.primary, -90f, 360 * a, false, style = Stroke(14.dp.toPx(), cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

@Composable
fun Workout(date: String, plan: Plan, update: (Plan) -> Unit, close: () -> Unit) {
    val c = LocalContext.current
    val view = LocalView.current
    val e = remember {
        logs(c).getJSONObject(date).also {
            if (it.has("el")) { it.put("t", now() - it.getLong("el")); it.remove("el") }
        }
    }
    var rev by remember { mutableIntStateOf(0) }
    val steps = remember(rev) { steps(e) }
    var i by remember { mutableIntStateOf(e.getInt("i")) }
    var menu by remember { mutableStateOf(false) }
    var warn by remember { mutableStateOf(false) }
    var swapping by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var held by remember { mutableLongStateOf(0L) }
    fun go(n: Int) {
        i = n; held = 0
        e.put("i", n).put("t", now()); e.remove("h")
        put(c, date, e)
    }
    fun log(x: Ex, set: Int, v: Int, kg: Double) {
        val old = e.sets().filter { key(it) != "${x.name}#$set" }
        e.put("sets", JSONArray(old + JSONObject().put("n", x.name).put("set", set).put("hold", x.hold)
            .put("v", v).put("kg", kg).put("rest", 0).put("was", x.was)))
    }
    fun finalStatus() = if (left(e).isEmpty()) "full" else "partial"
    val notify = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            notify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(owner, rev) {
        val watch = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) RestAlert.cancel(c)
            val cur = steps.getOrNull(i)
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP && !done && cur?.kind == 'r') {
                val min = if (steps.getOrNull(i - 1)?.ex?.name == cur.ex.name) plan.restSame else plan.restNext
                val at = e.optLong("t", now()) + min * 1000L
                if (at > now()) RestAlert.set(c, at, "Next: ${cur.ex.name}, set ${cur.set}")
            }
        }
        owner.lifecycle.addObserver(watch)
        onDispose { owner.lifecycle.removeObserver(watch) }
    }
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    BackHandler { if (done) close() else menu = true }

    if (done) {
        val grow = remember { Animatable(0.2f) }
        LaunchedEffect(Unit) {
            Fx.finish(view)
            grow.animateTo(1f, spring(Spring.DampingRatioHighBouncy, Spring.StiffnessLow))
        }
        Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            StreakFire(remember { streak(logs(c), false) })
            val total = remember { streak(logs(c), false) }
            var target by remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) { delay(700); target = total }
            val shown by animateIntAsState(target, tween(900, easing = FastOutSlowInEasing), label = "count")
            Box(Modifier.scale(grow.value)) { Big("$shown") }
            Text("day streak")
            Spacer(Modifier.height(32.dp))
            Wide("Done", fx = Fx::buzz, click = close)
        }
        val index = java.time.LocalDate.parse(date).dayOfWeek.value - 1
        var tooEasy by remember {
            mutableStateOf(plan.days[index].ex.firstOrNull { x ->
                e.sets().any { it.getString("n") == x.name } && easy(c, x)?.let { !snoozed(c, x, it) } == true
            })
        }
        var swapNow by remember { mutableStateOf(false) }
        tooEasy?.let { old ->
            fun later() { easy(c, old)?.let { snooze(c, old, it) }; tooEasy = null }
            if (swapNow) ExDialog(null, old.sets, { swapNow = false }, null) { new ->
                val split = plan.days[index].name
                update(plan.copy(days = plan.days.mapIndexed { d, day ->
                    if (d == index || day.name == split) day.copy(ex = day.ex.map { if (it.name == old.name) new else it }) else day
                }))
                link(c, old.name, new.name)
                tooEasy = null
            } else AlertDialog({ later() },
                title = { Text("${old.name} is looking too easy for you") },
                text = { Text("Swap it with something harder?") },
                confirmButton = { Button({ swapNow = true }) { Text("Swap exercise") } },
                dismissButton = { TextButton({ later() }) { Text("Not yet, remind me later") } })
        }
        return
    }

    val cur = steps.getOrNull(i)
    Column(Modifier.fillMaxSize().padding(20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            FilledTonalIconButton({ menu = true }) { Icon(Icons.Filled.Close, "Pause, restart or quit") }
            if (cur != null) FilledTonalButton({ Fx.soft(view); if (cur.kind == 's') warn = true else go(i + 1) }, colors = if (cur.kind == 's')
                ButtonDefaults.buttonColors(androidx.compose.ui.graphics.Color(0xFFFF1F3D), androidx.compose.ui.graphics.Color.White) else ButtonDefaults.filledTonalButtonColors()) {
                Text(when (cur.kind) { 's' -> "Skip exercise"; 'r' -> "Skip rest"; else -> "Skip" })
            }
        }
        val bar by animateFloatAsState(i.toFloat() / maxOf(1, steps.size), label = "bar")
        LinearProgressIndicator({ bar }, Modifier.fillMaxWidth().height(10.dp), drawStopIndicator = {})

        AnimatedContent(i to rev, Modifier.weight(1f), label = "slide", transitionSpec = {
            (slideInHorizontally(tween(420, easing = FastOutSlowInEasing)) { it / 3 } + fadeIn(tween(320)) + scaleIn(tween(420), .92f)) togetherWith
                (slideOutHorizontally(tween(300)) { -it / 3 } + fadeOut(tween(200)) + scaleOut(tween(300), .95f))
        }) { (n, _) ->
            val x = steps.getOrNull(n)
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (x == null) {
                    val line = remember { listOf("You did it, well done!", "Strong work today!", "That’s another one in the books!", "You showed up and delivered!").random() }
                    Column(Modifier.weight(1f), Arrangement.Center) {
                        Text(line, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                    }
                    val best = remember { records(logs(c), e, date) }
                    best.forEach { Text("🏆 ${it.name}: ${it.label}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary) }
                    Spacer(Modifier.height(12.dp))
                    Wide("Finish workout") {
                        e.put("status", finalStatus()); put(c, date, e); done = true
                    }
                    val colors = MaterialTheme.colorScheme
                    TextButton({
                        val end = JSONObject(e.toString()).put("status", finalStatus())
                        share(c, end, streak(logs(c).put(date, end), false), colors)
                    }) { Text("Share workout") }
                } else {
                var time by remember { mutableLongStateOf(now()) }
                var running by remember { mutableStateOf(false) }
                var since by remember { mutableLongStateOf(0L) }
                var acc by remember { mutableLongStateOf(e.optLong("h")) }
                var reps by remember { mutableIntStateOf(0) }
                val last = remember {
                    val all = logs(c)
                    all.keys().asSequence().filter { it < date }.sortedDescending().mapNotNull { k ->
                        all.getJSONObject(k).sets().firstOrNull {
                            it.getString("n") == x.ex.name && it.getInt("set") == x.set && it.getInt("v") > 0
                        }
                    }.firstOrNull()
                }
                var kg by remember { mutableDoubleStateOf(weightOf(c, x.ex.name) ?: last?.getDouble("kg") ?: 0.0) }
                LaunchedEffect(Unit) { while (true) { time = now(); delay(200) } }
                val secs = ((acc + if (running) maxOf(0, time - since) else 0) / 1000).toInt()
                if (n == i) held = acc + if (running) maxOf(0, time - since) else 0

                Card(Modifier.fillMaxWidth(), blob, CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.onPrimaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (x.kind == 'r') "Rest" else x.ex.name, style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                        Text(when (x.kind) {
                            'r' -> "Next: ${x.ex.name}, set ${x.set}"
                            'w' -> "Warm-up"
                            else -> "Set ${x.set} of ${x.ex.sets}"
                        })
                    }
                }
                val timedWarm = x.kind == 'w' && x.ex.hold && x.ex.amount > 0
                val warmDone = timedWarm && secs >= x.ex.amount
                val started = running || acc > 0
                val extra = remember { if (x.kind == 's' && x.set == x.ex.from) easy(c, x.ex) else null }
                val notes = if (x.kind == 's') listOfNotNull(
                    last?.let { "Last time: " + if (x.ex.hold) clock(it.getInt("v")) else "${it.getInt("v")} reps" },
                    extra?.let { "This exercise is too easy for you, adding weight is recommended" }) else emptyList()
                Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                    if (x.kind == 'r') {
                        val passed = (maxOf(0, time - e.optLong("t", time)) / 1000).toInt()
                        val min = if (steps.getOrNull(n - 1)?.ex?.name == x.ex.name) plan.restSame else plan.restNext
                        var buzzed by remember { mutableStateOf(passed >= min) }
                        if (passed >= min && !buzzed) SideEffect {
                            Fx.rest(view)
                            buzzed = true
                        }
                        val pulse = remember { Animatable(1f) }
                        LaunchedEffect(passed >= min) {
                            if (passed >= min) { pulse.animateTo(1.07f, tween(130)); pulse.animateTo(1f, spring(Spring.DampingRatioMediumBouncy)) }
                        }
                        Dial(if (min == 0) 1f else passed.toFloat() / min, pulse.value) { Big(clock(passed)); Text("Minimum ${clock(min)}") }
                    } else if (timedWarm) {
                        val left = maxOf(0, x.ex.amount - secs)
                        LaunchedEffect(warmDone) { if (warmDone && running) { acc += now() - since; running = false; Fx.done(view) } }
                        Dial(minOf(secs, x.ex.amount).toFloat() / x.ex.amount) {
                            Big(clock(left)); Text(if (warmDone) "done" else "seconds")
                        }
                    } else if (x.ex.hold) {
                        Side(notes) { Dial((if (x.kind == 'w') x.ex.amount else x.ex.hi).let { g -> if (g > 0) secs.toFloat() / g else (secs % 60) / 60f }) { Big(clock(secs)) } }
                        FilledTonalButton({
                            Fx.tap(view)
                            if (running) acc += now() - since else { since = now(); time = since }
                            running = !running
                        }, Modifier.height(56.dp)) { Text(if (running) "Stop" else "Start") }
                    } else if (x.kind == 's') {
                        Side(notes) { Dial(if (x.ex.hi > 0) reps.toFloat() / x.ex.hi else last?.let { reps.toFloat() / it.getInt("v") } ?: 0f) { Count(reps); Text("reps") } }
                        Stepper("Reps", { reps = maxOf(0, reps - 1) }) { reps++ }
                    } else Dial(0f) {
                        if (x.ex.amount > 0) { Big("${x.ex.amount}"); Text(if (x.ex.hold) "seconds" else "reps") }
                        else Text("Warm-up", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                    }
                    if (x.kind == 's') Stepper("+$kg kg", { kg = maxOf(0.0, kg - 0.5) }) { kg += 0.5 }
                }
                if (x.kind == 'r') {
                    val passed = (maxOf(0, time - e.optLong("t", time)) / 1000).toInt()
                    val min = if (steps.getOrNull(n - 1)?.ex?.name == x.ex.name) plan.restSame else plan.restNext
                    Wide("Next", passed >= min) {
                        val a = e.getJSONArray("sets")
                        if (a.length() > 0) a.getJSONObject(a.length() - 1).put("rest", passed)
                        go(n + 1)
                    }
                } else {
                    val v = if (x.ex.hold) secs else reps
                    if (timedWarm && !started) Wide("Start timer") { since = now(); time = since; running = true }
                    else Wide("Next", if (timedWarm) warmDone else (x.kind == 'w' || v > 0), if (x.kind == 's') Fx::done else Fx::tap) {
                        if (n == i) {
                            if (x.kind == 's') { log(x.ex, x.set, v, kg); if (x.set == x.ex.from) rememberWeight(c, x.ex.name, kg) }
                            go(n + 1)
                        }
                    }
                }
                }
            }
        }
    }

    if (warn && cur != null) AlertDialog({ warn = false },
        title = { Text("Skip ${cur.ex.name}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Skipping marks the workout as partial. Your streak stays alive but won’t go up. Swap exercise instead?")
                Button({ warn = false; swapping = true }, Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(androidx.compose.ui.graphics.Color(0xFF2FBF71), androidx.compose.ui.graphics.Color.Black)) { Text("Swap exercise") }
                Button({
                    (cur.set..cur.ex.sets).forEach { log(cur.ex, it, 0, 0.0) }
                    val j = (i + 1 until steps.size).firstOrNull { steps[it].kind == 's' && steps[it].ex.name != cur.ex.name }
                    warn = false; go(j ?: steps.size)
                }, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(androidx.compose.ui.graphics.Color(0xFFFF1F3D), androidx.compose.ui.graphics.Color.White)) { Text("Skip exercise") }
            }
        },
        confirmButton = { TextButton({ warn = false }) { Text("Cancel") } })

    if (swapping && cur != null) {
        var name by remember { mutableStateOf("") }
        var hold by remember { mutableStateOf(cur.ex.hold) }
        var hi by remember { mutableStateOf("") }
        AlertDialog({ swapping = false },
            title = { Text("Swap ${cur.ex.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Exercise name") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!hold, { hold = false }, { Text("Reps") })
                        FilterChip(hold, { hold = true }, { Text("Hold") })
                    }
                    RepGoalField(hold, hi) { hi = it }
                    Text(if (cur.set == cur.ex.sets) "Replaces set ${cur.set}" else "Replaces sets ${cur.set} to ${cur.ex.sets}")
                }
            },
            confirmButton = {
                TextButton({
                    val list = e.getJSONArray("ex").ex()
                    val k = list.indexOfFirst { it.name == cur.ex.name && cur.set in it.from..it.sets }
                    val old = list[k]
                    val parts = listOfNotNull(old.copy(sets = cur.set - 1).takeIf { it.sets >= it.from },
                        Ex(name.trim(), old.sets, hold, cur.set, old.name, hi.toIntOrNull() ?: 0))
                    if (easy(c, cur.ex) != null) link(c, cur.ex.name, name.trim())
                    e.put("ex", (list.take(k) + parts + list.drop(k + 1)).json())
                    put(c, date, e); rev++; swapping = false
                }, enabled = name.isNotBlank() && name.trim() != cur.ex.name) { Text("Swap") }
            },
            dismissButton = { TextButton({ swapping = false }) { Text("Cancel") } })
    }

    if (menu) AlertDialog({ menu = false },
        title = { Text("Workout") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Wide("Pause") {
                    e.put("el", now() - e.optLong("t", now())).put("h", held)
                    put(c, date, e); close()
                }
                Wide("Restart") {
                    val h = have(e)
                    e.put("sets", JSONArray(e.sets().filter { key(it) in h })); menu = false; go(0)
                }
                Wide("Quit") { put(c, date, e); quit(c, date); close() }
            }
        },
        confirmButton = { TextButton({ menu = false }) { Text("Keep going") } })
}

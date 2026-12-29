package com.astcalis

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp

private val names = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

@Composable
fun Setup(p: Plan, update: (Plan) -> Unit) {
    val c = androidx.compose.ui.platform.LocalContext.current
    var page by rememberSaveable { mutableStateOf("") }
    var locked by remember { mutableStateOf(prefs(c).getString("planlock", "") == "1") }
    val start = remember { setupReset }
    LaunchedEffect(setupReset) { if (setupReset != start) page = "" }
    val lockButton: @Composable () -> Unit = {
        IconButton({ locked = !locked; prefs(c).edit().putString("planlock", if (locked) "1" else "").apply() }) {
            Icon(if (locked) Icons.Filled.Lock else Icons.Filled.LockOpen, if (locked) "Unlock weekly plan" else "Lock weekly plan")
        }
    }
    val lockNote: @Composable () -> Unit = {
        if (locked) Card(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp),
            CardDefaults.cardColors(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)) {
            Text("Weekly plan locked. Unlock to edit.", Modifier.padding(16.dp))
        }
    }
    BackHandler(page != "") { page = if (page.startsWith("day")) "week" else "" }
    when {
        page == "week" -> Page("Weekly plan", lockButton) {
            lockNote()
            p.days.forEachIndexed { i, d ->
                Tile(names[i], "${d.name} · ${d.ex.size} exercises", Icons.Filled.Edit) { page = "day$i" }
            }
            WeekPresets(p, update, locked)
        }
        page == "look" -> Appearance()
        page == "misc" -> Page("Misc") {
            Tile("Reminder", "Daily workout alert", Icons.Filled.Notifications) { page = "remind" }
            Text("Protein goal", style = MaterialTheme.typography.titleLarge)
            Stepper("${p.goal} g", { update(p.copy(goal = maxOf(5, p.goal - 5))) }) { update(p.copy(goal = p.goal + 5)) }
            Text("Rest between sets", style = MaterialTheme.typography.titleLarge)
            Stepper(clock(p.restSame), { update(p.copy(restSame = maxOf(0, p.restSame - 15))) }) { update(p.copy(restSame = p.restSame + 15)) }
            Text("Rest between exercises", style = MaterialTheme.typography.titleLarge)
            Stepper(clock(p.restNext), { update(p.copy(restNext = maxOf(0, p.restNext - 15))) }) { update(p.copy(restNext = p.restNext + 15)) }
        }
        page == "remind" -> RemindSetup()
        page == "backup" -> Backups()
        page == "food" -> FoodSetup()
        page == "times" -> TimeSetup()
        page == "warm" -> Page("Warm-up") {
            Text("Used for every workout")
            ExList(p.warm, warm = true) { update(p.copy(warm = it)) }
        }
        page.startsWith("day") -> {
            val i = page.removePrefix("day").toInt()
            val d = p.days[i]
            fun set(n: Day) = update(p.copy(days = p.days.toMutableList().also { it[i] = n }))
            Page(names[i], lockButton) {
                lockNote()
                OutlinedTextField(d.name, { set(d.copy(name = it)) }, Modifier.fillMaxWidth(), enabled = !locked,
                    label = { Text("Split name") }, singleLine = true)
                Text("Exercises", style = MaterialTheme.typography.titleLarge)
                ExList(d.ex, locked) { set(d.copy(ex = it)) }
            }
        }
        else -> Page("Setup") {
            Text("Training", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Tile("Weekly plan", "Splits and exercises", Icons.Filled.DateRange) { page = "week" }
            Tile("Warm-up", "${p.warm.size} exercises", Icons.Filled.PlayArrow) { page = "warm" }
            Text("Food", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Tile("Food presets", "Foods and combos", Icons.Filled.Favorite) { page = "food" }
            Tile("Meal times", "Names and times", Icons.Filled.Edit) { page = "times" }
            Text("App", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Tile("Backups", "Export and import", Icons.Filled.Share) { page = "backup" }
            Tile("Appearance", "Themes, mode, shuffle", Icons.Filled.Star) { page = "look" }
            Tile("Misc", "Protein goal, rest, reminder", Icons.Filled.Settings) { page = "misc" }
        }
    }
}

@Composable
fun Tile(title: String, sub: String, icon: androidx.compose.ui.graphics.vector.ImageVector, click: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Card(click, Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
        Row(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(18.dp)).background(cs.primaryContainer), Alignment.Center) {
                Icon(icon, null, tint = cs.onPrimaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                Text(sub, color = cs.onSurfaceVariant)
            }
            Icon(Icons.Filled.KeyboardArrowRight, null)
        }
    }
}

@Composable
fun Stepper(label: String, minus: () -> Unit, plus: () -> Unit) {
    val v = androidx.compose.ui.platform.LocalView.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(6.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically) {
        FilledTonalIconButton({ Fx.tick(v); minus() }, Modifier.size(52.dp)) { Text("−", style = MaterialTheme.typography.headlineMedium) }
        Text(label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        FilledTonalIconButton({ Fx.tick(v); plus() }, Modifier.size(52.dp)) { Text("+", style = MaterialTheme.typography.headlineMedium) }
    }
}

@Composable
fun ExList(list: List<Ex>, locked: Boolean = false, warm: Boolean = false, change: (List<Ex>) -> Unit) {
    var edit by remember { mutableStateOf<Int?>(null) }
    var swapIdx by remember { mutableStateOf<Int?>(null) }
    var order by remember(list) { mutableStateOf(list) }
    var drag by remember { mutableIntStateOf(-1) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableMapOf<String, Int>() }
    val view = androidx.compose.ui.platform.LocalView.current
    val c = androidx.compose.ui.platform.LocalContext.current
    val page = LocalPage.current
    var fingerY by remember { mutableFloatStateOf(0f) }
    val zone = with(androidx.compose.ui.platform.LocalDensity.current) { 90.dp.toPx() }
    fun idsOf(l: List<Ex>): List<String> {
        val seen = HashMap<String, Int>()
        return l.map { x -> "${x.name}#${seen.merge(x.name, 1, Int::plus)}" }
    }
    fun moveTo(from: Int, to: Int) { order = order.toMutableList().also { it.add(to, it.removeAt(from)) } }
    fun dragBy(dy: Float) {
        dragY += dy
        while (true) {
            val ids = idsOf(order)
            val cur = drag
            val hc = heights[ids[cur]] ?: return
            if (cur + 1 < order.size) {
                val h = heights[ids[cur + 1]] ?: return
                if (dragY > (hc + h) / 2f) { moveTo(cur, cur + 1); drag = cur + 1; dragY -= h; continue }
            }
            if (cur > 0) {
                val h = heights[ids[cur - 1]] ?: return
                if (dragY < -(hc + h) / 2f) { moveTo(cur, cur - 1); drag = cur - 1; dragY += h; continue }
            }
            return
        }
    }
    LaunchedEffect(drag >= 0) {
        while (drag >= 0 && page != null) {
            withFrameNanos { }
            val top = page.top + zone
            val bottom = page.bottom - zone
            val d = when {
                fingerY < top -> -(top - fingerY) / zone * 28f
                fingerY > bottom -> (fingerY - bottom) / zone * 28f
                else -> 0f
            }.coerceIn(-28f, 28f)
            if (d != 0f && drag >= 0) {
                val used = page.state.scrollBy(d)
                if (used != 0f) dragBy(used)
            }
        }
    }
    val ids = idsOf(order)
    order.forEachIndexed { i, e ->
        key(ids[i]) {
            val idx by rememberUpdatedState(i)
            val lifted = drag == i
            val canEdit = !locked
            val handleTop = remember { floatArrayOf(0f) }
            ListItem({ Text(e.name) },
                Modifier.zIndex(if (lifted) 1f else 0f)
                    .graphicsLayer { translationY = if (lifted) dragY else 0f; scaleX = if (lifted) 1.03f else 1f; scaleY = scaleX }
                    .onGloballyPositioned { heights[ids[idx]] = it.size.height }
                    .clip(RoundedCornerShape(20.dp)).clickable(enabled = canEdit) { edit = i },
                colors = ListItemDefaults.colors(containerColor = if (lifted) MaterialTheme.colorScheme.surfaceContainerHighest
                    else MaterialTheme.colorScheme.surfaceContainer),
                supportingContent = {
                    Column {
                        Text((if (warm) "" else "${e.sets} ${if (e.sets == 1) "set" else "sets"}, ") + if (warm && e.amount > 0) (if (e.hold) "${e.amount}s hold" else "${e.amount} reps")
                            else (if (e.hold) "hold" else "reps") + if (!warm && e.hi > 0) " · add weight at ${e.hi}${if (e.hold) "s" else ""}" else "")
                        if (easy(c, e) != null) Text("⬆ Looks easy: add weight or swap", color = MaterialTheme.colorScheme.tertiary)
                    }
                },
                trailingContent = {
                    if (locked) { if (easy(c, e) != null) TextButton({ swapIdx = i }) { Text("Swap") } else Text("🔒") } else Box(Modifier.size(48.dp).onGloballyPositioned { handleTop[0] = it.positionInWindow().y }.pointerInput(Unit) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { o -> fingerY = handleTop[0] + o.y; drag = idx; dragY = 0f; view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) },
                            onDragEnd = { drag = -1; dragY = 0f; change(order) },
                            onDragCancel = { drag = -1; dragY = 0f; order = list },
                            onDrag = { change, amount -> change.consume(); fingerY += amount.y; dragBy(amount.y) })
                    }, Alignment.Center) { Text("⠿", fontSize = 26.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                })
        }
    }
    FilledTonalButton({ edit = list.size }, enabled = !locked) { Icon(Icons.Filled.Add, null); Text("Add exercise") }
    swapIdx?.let { i ->
        val old = list[i]
        ExDialog(null, old.sets, { swapIdx = null }, null, title = "Swap ${old.name}") { new ->
            change(list.toMutableList().also { it[i] = new }); swapIdx = null
        }
    }
    edit?.let { i ->
        val old = list.getOrNull(i)
        ExDialog(old, 3, { edit = null }, if (old != null) ({ change(list.filterIndexed { x, _ -> x != i }); edit = null }) else null, warm) { e ->
            change(if (old == null) list + e else list.toMutableList().also { it[i] = e })
            edit = null
        }
    }
}

@Composable
fun ExDialog(old: Ex?, startSets: Int, close: () -> Unit, delete: (() -> Unit)?, warm: Boolean = false, title: String? = null, save: (Ex) -> Unit) {
    var amount by remember { mutableStateOf(old?.amount?.takeIf { it > 0 }?.toString() ?: "") }
    var name by remember { mutableStateOf(old?.name ?: "") }
    var sets by remember { mutableIntStateOf(old?.sets ?: startSets) }
    var hold by remember { mutableStateOf(old?.hold ?: false) }
    var hi by remember { mutableStateOf(old?.hi?.takeIf { it > 0 }?.toString() ?: "") }
    androidx.compose.ui.window.Dialog(close, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(20.dp).fillMaxWidth(), RoundedCornerShape(28.dp), MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                Text(title ?: if (old == null) "Add exercise" else "Edit exercise", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Exercise name") }, singleLine = true)
                if (!warm) Stepper("$sets ${if (sets == 1) "set" else "sets"}", { sets = maxOf(1, sets - 1) }) { sets++ }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!hold, { hold = false }, { Text("Reps") })
                    FilterChip(hold, { hold = true }, { Text("Hold") })
                }
                if (warm) OutlinedTextField(amount, { amount = it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth(),
                    label = { Text(if (hold) "Seconds per set" else "Reps per set") }, singleLine = true, shape = RoundedCornerShape(20.dp),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
                else RepGoalField(hold, hi) { hi = it }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (delete != null) TextButton(delete, colors = ButtonDefaults.textButtonColors(contentColor = androidx.compose.ui.graphics.Color(0xFFFF3B4D))) { Text("Delete") }
                    Spacer(Modifier.weight(1f))
                    TextButton(close) { Text("Cancel") }
                    TextButton({ save(Ex(name.trim(), if (warm) 1 else sets, hold, hi = if (warm) 0 else hi.toIntOrNull() ?: 0, amount = if (warm) amount.toIntOrNull() ?: 0 else 0)) }, enabled = name.isNotBlank()) { Text("Save") }
                }
            }
        }
    }
}

@Composable
fun RepGoalField(hold: Boolean, hi: String, set: (String) -> Unit) {
    Text("Add weight at (optional)", fontWeight = FontWeight.Bold)
    OutlinedTextField(hi, { set(it.filter(Char::isDigit).take(4)) }, Modifier.fillMaxWidth(), label = { Text(if (hold) "Seconds" else "Reps") },
        singleLine = true, shape = RoundedCornerShape(20.dp),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
    Text("When you reach this on every set, astcalis suggests adding weight or a harder variation.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

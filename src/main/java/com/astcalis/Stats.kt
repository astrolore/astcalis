package com.astcalis

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import org.json.*
import java.time.LocalDate

fun JSONObject.sets() = optJSONArray("sets")?.let { a -> List(a.length()) { a.getJSONObject(it) } } ?: emptyList()
fun line(s: JSONObject) = "${s.getString("n")} ${s.getInt("set")}: " +
    (if (s.getBoolean("hold")) clock(s.getInt("v")) else "${s.getInt("v")} reps") +
    ", ${s.getDouble("kg")} kg" + if (s.getInt("rest") > 0) ", rest ${clock(s.getInt("rest"))}" else ""

@Composable
fun Stats(plan: Plan) {
    val c = LocalContext.current
    val today = LocalDate.now()
    val o = remember { settle(c, plan) }
    var rev by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    var day by remember { mutableStateOf(today) }
    val start = today.minusDays(today.dayOfWeek.value - 1L).minusWeeks(25)
    Page("Stats") {
        Row {
            Column(Modifier.padding(top = 20.dp, end = 6.dp)) {
                listOf("Mon", "", "Wed", "", "Fri", "", "Sun").forEach {
                    Box(Modifier.height(22.dp)) { Text(it, fontSize = 12.sp) }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState(Int.MAX_VALUE))) {
                for (w in 0L..25L) Column(Modifier.width(22.dp)) {
                    val monday = start.plusWeeks(w)
                    Box(Modifier.height(20.dp)) {
                        if (monday.dayOfMonth <= 7) Text(monday.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }, fontSize = 10.sp, softWrap = false)
                    }
                    for (d in 0L..6L) {
                        val date = monday.plusDays(d)
                        val e = o.optJSONObject(date.toString())
                        val color = when (e?.optString("status")) {
                            "full" -> Color(0xFF2FBF71)
                            "rest" -> Color(0xFF1F5C40)
                            "partial" -> Color(0xFFE8C14A)
                            "paused" -> if (e!!.sets().any { it.getInt("v") > 0 }) Color(0xFFE8C14A) else Color(0xFF3A403D)
                            else -> Color(0xFF3A403D)
                        }
                        if (date <= today) Box(Modifier.padding(2.dp).size(18.dp).clip(RoundedCornerShape(5.dp))
                            .background(color)
                            .border(if (date == day) 2.dp else 0.dp, if (date == day) Color.White else color, RoundedCornerShape(5.dp))
                            .clickable { day = date })
                        else Spacer(Modifier.size(22.dp))
                    }
                }
            }
        }

        Text("Protein, last 14 days", style = MaterialTheme.typography.titleLarge)
        ProteinChart(plan.goal)
        val cs = MaterialTheme.colorScheme

        Text(nice(day), style = MaterialTheme.typography.titleLarge)
        key(rev, day) { DayLog(o.optJSONObject(day.toString()), readList(c, "meals_$day"), plan.goal) { editing = it } }
        key(rev) { Progress(o) }
        editing?.let { s ->
            EditSet(s, { editing = null }) {
                val entry = o.getJSONObject(day.toString())
                if (entry.has("ex") && entry.getString("status") in listOf("full", "partial"))
                    entry.put("status", if (left(entry).isEmpty()) "full" else "partial")
                saveLogs(c, o); editing = null; rev++
            }
        }
        val best = remember(rev) {
            o.keys().asSequence().flatMap { o.getJSONObject(it).sets() }.filter { it.getInt("v") > 0 }
                .groupBy { it.getString("n") }.toSortedMap()
        }
        if (best.isNotEmpty()) Text("Personal records", style = MaterialTheme.typography.titleLarge)
        best.forEach { (n, s) ->
            val v = s.maxOf { it.getInt("v") }
            ListItem({ Text(n) }, supportingContent = { val kg = s.maxOf { it.getDouble("kg") }; if (kg > 0) Text("+$kg kg") },
                trailingContent = { Text(if (s.last().getBoolean("hold")) clock(v) else "$v reps") })
        }

    }
}

@Composable
fun DayLog(e: JSONObject?, meals: List<JSONObject>, goal: Int, edit: (JSONObject) -> Unit = {}) {
    val cs = MaterialTheme.colorScheme
    val total = meals.sumOf { m -> m.getJSONArray("items").let { a -> (0 until a.length()).sumOf { a.getJSONObject(it).getDouble("p") } } }
    val green = Color(0xFF2FBF71)
    val round = RoundedCornerShape(24.dp)
    if (e == null) Text("No workout logged") else {
        val status = when (e.getString("status")) { "full" -> "Complete"; "rest" -> "Rest day"; "missed" -> "Missed"; else -> "Partial" }
        Text(listOf(e.optString("split"), status).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.titleMedium)
        e.sets().groupBy { it.getString("n") }.forEach { (n, sets) ->
            Card(Modifier.fillMaxWidth(), round) {
                Column(Modifier.padding(16.dp), Arrangement.spacedBy(6.dp)) {
                    Text(n, fontWeight = FontWeight.Black)
                    val was = sets.first().optString("was")
                    if (was.isNotEmpty()) Text("Swapped in for $was", color = cs.tertiary)
                    sets.sortedBy { it.getInt("set") }.forEach { x ->
                        val v = x.getInt("v")
                        Row(Modifier.fillMaxWidth().clickable { edit(x) }.padding(vertical = 6.dp)) {
                            Text("Set ${x.getInt("set")}", Modifier.weight(1f), color = cs.onSurfaceVariant)
                            if (v == 0) Text("Skipped", Modifier.weight(3f), color = cs.error)
                            else {
                                Text(if (x.getBoolean("hold")) clock(v) else "$v reps", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                                Text(if (x.getDouble("kg") > 0) "+${x.getDouble("kg")} kg" else "", Modifier.weight(1f))
                                Text(if (x.getInt("rest") > 0) "⏱ " + clock(x.getInt("rest")) else "", Modifier.weight(1f))
                            }
                            Text("✎", color = cs.primary)
                        }
                    }
                }
            }
        }
    }
    if (meals.isNotEmpty()) Text("Protein: ${"%.0f".format(total)} g of $goal g", color = if (total >= goal) green else cs.onSurfaceVariant, fontWeight = FontWeight.Bold)
    meals.forEach { m ->
        val a = m.getJSONArray("items")
        val items = List(a.length()) { a.getJSONObject(it) }
        Card(Modifier.fillMaxWidth(), round) {
            Column(Modifier.padding(16.dp), Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Text("${m.getString("n")} · ${t12(m.getString("t"))}", Modifier.weight(1f), fontWeight = FontWeight.Black)
                    Text("${items.sumOf { it.getDouble("p") }} g", color = if (total >= goal) green else cs.primary, fontWeight = FontWeight.Black)
                }
                items.forEach { Text("${it.getString("n")}: ${it.getDouble("p")} g", color = cs.onSurfaceVariant) }
            }
        }
    }
}

@Composable
fun ProteinChart(goal: Int) {
    val c = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val today = LocalDate.now()
    val data = remember { (13L downTo 0L).map { eaten(c, today.minusDays(it).toString()).toFloat() } }
    var sel by remember { mutableStateOf<Int?>(null) }
    Canvas(Modifier.fillMaxWidth().height(180.dp).pointerInput(Unit) {
        val left = 36.dp.toPx()
        fun pick(x: Float) { sel = ((x - left) / ((size.width - left) / 14)).toInt().coerceIn(0, 13) }
        awaitEachGesture {
            val down = awaitFirstDown()
            pick(down.position.x)
            horizontalDrag(down.id) { pick(it.position.x); it.consume() }
        }
    }) {
        val left = 36.dp.toPx()
        val head = 32.dp.toPx()
        val top = maxOf(goal.toFloat(), data.max()) * 1.1f
        val w = (size.width - left) / 14
        fun y(v: Float) = head + (size.height - head) * (1 - v / top)
        val paint = android.graphics.Paint().apply { isAntiAlias = true; textSize = 11.dp.toPx(); color = cs.onSurfaceVariant.toArgb() }
        listOf(0f, top / 2, top).forEach {
            drawContext.canvas.nativeCanvas.drawText("${it.toInt()}", 0f, y(it) + 4.dp.toPx(), paint)
            drawLine(cs.surfaceContainerHighest, Offset(left, y(it)), Offset(size.width, y(it)), 2f)
        }
        data.forEachIndexed { i, v ->
            val bar = Path().apply { addRoundRect(RoundRect(left + i * w + 4, y(v), left + (i + 1) * w - 4, size.height,
                topLeftCornerRadius = CornerRadius(16f), topRightCornerRadius = CornerRadius(16f))) }
            if (v > 0) drawPath(bar, if (v >= goal) (if (sel == i) Color(0xFF6BF0A8) else Color(0xFF2FBF71)) else if (sel == i) cs.tertiary else cs.secondaryContainer)
        }
        drawLine(cs.tertiary, Offset(left, y(goal.toFloat())), Offset(size.width, y(goal.toFloat())), 3f)
        sel?.let {
            val label = "${data[it].toInt()} g · ${nice(today.minusDays(13L - it))}"
            paint.color = cs.onSurface.toArgb(); paint.textSize = 13.dp.toPx()
            val width = paint.measureText(label)
            val tx = (left + it * w + w / 2 - width / 2).coerceIn(0f, size.width - width - 8)
            drawRoundRect(cs.surfaceContainerHighest, Offset(tx - 8, 0f), Size(width + 16, 24.dp.toPx()), CornerRadius(20f))
            drawContext.canvas.nativeCanvas.drawText(label, tx, 17.dp.toPx(), paint)
        }
    }
}

package com.astcalis

import android.app.TimePickerDialog
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.json.*
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.*

private fun JSONArray.objs() = List(length()) { getJSONObject(it) }
private fun JSONObject.items() = getJSONArray("items").objs()
fun readList(c: Context, k: String) = JSONArray(prefs(c).getString(k, "[]")).objs()
private fun writeList(c: Context, k: String, l: List<JSONObject>) = prefs(c).edit().putString(k, JSONArray(l).toString()).apply()
private fun <T> List<T>.put(i: Int, v: T) = if (i in indices) toMutableList().also { it[i] = v } else this + v
private fun <T> List<T>.drop1(i: Int) = filterIndexed { x, _ -> x != i }
fun eaten(c: Context, date: String) = readList(c, "meals_$date").sumOf { m -> m.items().sumOf { it.getDouble("p") } }

private fun num(d: Double) = if (d % 1 == 0.0) "${d.toInt()}" else "%.1f".format(d)
private fun parse(s: String) = s.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }
private fun meal(n: String, t: String, items: List<JSONObject>) = JSONObject().put("n", n).put("t", t).put("items", JSONArray(items))

private fun times(c: Context) = if (prefs(c).contains("times")) readList(c, "times") else
    listOf("Breakfast" to "07:30", "School meal" to "10:30", "Lunch" to "14:45",
        "Evening snack" to "17:30", "Dinner" to "19:30", "Bedtime" to "21:00")
        .map { JSONObject().put("n", it.first).put("t", it.second) }

private fun pickTime(c: Context, now: String, set: (String) -> Unit) {
    val t = LocalTime.parse(now)
    TimePickerDialog(c, { _, h, m -> set(LocalTime.of(h, m).toString()) }, t.hour, t.minute, false).show()
}

@Composable
private fun Chips(labels: List<String>, click: (Int) -> Unit) =
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, s -> SuggestionChip({ click(i) }, { Text(s) }) }
    }

@Composable
private fun Field(label: String, value: String, number: Boolean = false, change: (String) -> Unit) =
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text))

@Composable
private fun FoodDialog(old: JSONObject?, presets: List<JSONObject>, qty: Boolean, close: () -> Unit,
                       delete: (() -> Unit)?, save: (JSONObject, Boolean) -> Unit) {
    var name by remember { mutableStateOf(old?.getString("n") ?: "") }
    var grams by remember { mutableStateOf(old?.getString("unit") == "g") }
    var rate by remember { mutableStateOf(old?.let { num(it.getDouble("rate")) } ?: "") }
    var q by remember { mutableStateOf(old?.let { num(it.optDouble("q", 1.0)) } ?: "1") }
    var keep by remember { mutableStateOf(false) }
    val r = parse(rate)
    val n = if (qty) parse(q) else 1.0
    val total = if (r != null && n != null) r * n / (if (grams && qty) 100 else 1) else null
    AlertDialog(close,
        confirmButton = {
            TextButton({
                save(JSONObject().put("n", name.trim()).put("unit", if (grams) "g" else "units")
                    .put("rate", r!!).put("q", n!!).put("p", total!!), keep)
            }, enabled = name.isNotBlank() && total != null) { Text("Save") }
        },
        dismissButton = { TextButton(delete ?: close) { Text(if (delete == null) "Cancel" else "Delete") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                if (presets.isNotEmpty()) Chips(presets.map { it.getString("n") }) {
                    val p = presets[it]
                    name = p.getString("n"); grams = p.getString("unit") == "g"; rate = num(p.getDouble("rate"))
                    q = if (grams) "100" else "1"
                }
                Field("Food", name) { name = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!grams, { grams = false }, { Text("Units") })
                    FilterChip(grams, { grams = true }, { Text("Grams") })
                }
                Field(if (grams) "Protein per 100 g" else "Protein per unit", rate, true) { rate = it }
                if (qty) {
                    Field(if (grams) "Grams eaten" else "Quantity", q, true) { q = it }
                    Text("${num(total ?: 0.0)} g protein", style = MaterialTheme.typography.titleLarge)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(keep, { keep = it }); Text("Save as preset")
                    }
                }
            }
        })
}

private fun item(n: String, unit: String, rate: Double, q: Double) =
    JSONObject().put("n", n).put("unit", unit).put("rate", rate).put("q", q).put("p", rate * q / if (unit == "g") 100 else 1)

@Composable
private fun MealEditor(old: JSONObject?, close: () -> Unit, save: (JSONObject?) -> Unit) {
    val c = LocalContext.current
    val presets = remember { times(c) }
    val near = remember {
        val now = LocalTime.now().toSecondOfDay()
        presets.minByOrNull { abs(LocalTime.parse(it.getString("t")).toSecondOfDay() - now) }
    }
    var name by remember { mutableStateOf((old ?: near)?.getString("n") ?: "Meal") }
    var time by remember { mutableStateOf((old ?: near)?.getString("t") ?: "12:00") }
    var items by remember { mutableStateOf(old?.items() ?: emptyList()) }
    var edit by remember { mutableStateOf<Int?>(null) }
    var foods by remember { mutableStateOf(readList(c, "foods")) }
    val combos = remember { readList(c, "combos") }
    fun bump(i: Int, dir: Int) {
        val f = items[i]
        val unit = f.getString("unit")
        val q = f.getDouble("q") + dir * if (unit == "g") 10 else 1
        items = if (q <= 0) items.drop1(i) else items.put(i, item(f.getString("n"), unit, f.getDouble("rate"), q))
    }
    val view = androidx.compose.ui.platform.LocalView.current
    BackHandler(onBack = close)
    Page(if (old == null) "Add meal" else "Edit meal") {
        Card(Modifier.fillMaxWidth(), blob, CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer)) {
            Column(Modifier.padding(20.dp)) {
                Text("${num(items.sumOf { it.getDouble("p") })} g", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Black)
                Text("protein in this meal")
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            presets.forEach { p ->
                FilterChip(name == p.getString("n"), { name = p.getString("n"); time = p.getString("t") }, { Text(p.getString("n")) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { Field("Meal name", name) { name = it } }
            FilledTonalButton({ pickTime(c, time) { time = it } }, Modifier.height(56.dp)) { Text(t12(time)) }
        }
        Text("Tap to add", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Chips(listOf("✏️ New food") + foods.map { "+ " + it.getString("n") } + combos.map { "★ " + it.getString("n") }) { k ->
            if (k == 0) edit = items.size
            else if (k <= foods.size) {
                val p = foods[k - 1]
                val j = items.indexOfFirst { it.getString("n") == p.getString("n") && it.getString("unit") == p.getString("unit") }
                if (j >= 0) bump(j, 1) else items = items + item(p.getString("n"), p.getString("unit"), p.getDouble("rate"),
                    if (p.getString("unit") == "g") 100.0 else 1.0)
            } else items = items + combos[k - 1 - foods.size].items()
            Unit
        }
        items.forEachIndexed { i, f ->
            Card(Modifier.fillMaxWidth(), RoundedCornerShape(24.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { edit = i }) {
                        Text(f.getString("n"), fontWeight = FontWeight.Bold)
                        Text("${num(f.getDouble("p"))} g protein", color = MaterialTheme.colorScheme.primary)
                    }
                    FilledTonalIconButton({ Fx.tick(view); bump(i, -1) }) { Text("−") }
                    Text(num(f.getDouble("q")) + if (f.getString("unit") == "g") " g" else "", Modifier.padding(horizontal = 10.dp))
                    FilledTonalIconButton({ Fx.tick(view); bump(i, 1) }) { Text("+") }
                }
            }
        }
        Button({ save(meal(name.trim(), time, items)) }, Modifier.fillMaxWidth().height(64.dp),
            enabled = name.isNotBlank() && items.isNotEmpty()) { Text("Save meal", style = MaterialTheme.typography.titleLarge) }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            TextButton(close) { Text("Cancel") }
            if (items.isNotEmpty()) TextButton({
                writeList(c, "combos", readList(c, "combos").filter { it.getString("n") != name } + meal(name, time, items))
            }) { Text("Save as combo") }
            if (old != null) TextButton({ save(null) }) { Text("Delete") }
        }
    }
    edit?.let { i ->
        FoodDialog(items.getOrNull(i), foods, true, { edit = null },
            if (i < items.size) ({ items = items.drop1(i); edit = null }) else null) { f, keep ->
            items = items.put(i, f)
            if (keep) {
                foods = foods.filter { it.getString("n") != f.getString("n") } + f
                writeList(c, "foods", foods)
            }
            edit = null
        }
    }
}

@Composable
fun Eat(plan: Plan) {
    val c = LocalContext.current
    val today = LocalDate.now()
    var meals by remember { mutableStateOf(readList(c, "meals_$today").sortedBy { it.getString("t") }) }
    var edit by remember { mutableStateOf<Int?>(null) }
    fun update(l: List<JSONObject>) {
        meals = l.sortedBy { it.getString("t") }
        writeList(c, "meals_$today", meals)
    }
    val i = edit
    if (i != null) {
        MealEditor(meals.getOrNull(i), { edit = null }) { m ->
            update(if (m == null) meals.drop1(i) else meals.put(i, m)); edit = null
        }
        return
    }
    Page("Eat") {
        Ring(meals.sumOf { m -> m.items().sumOf { it.getDouble("p") } }.roundToInt(), plan.goal, Modifier.align(Alignment.CenterHorizontally))
        Button({ edit = meals.size }, Modifier.fillMaxWidth().height(64.dp)) { Icon(Icons.Filled.Add, null); Text("Add meal") }
        val combos = readList(c, "combos")
        if (combos.isNotEmpty()) Chips(combos.map { "+ " + it.getString("n") }) {
            val m = combos[it]
            update(meals + meal(m.getString("n"), LocalTime.now().withSecond(0).withNano(0).toString(), m.items()))
        }
        val before = readList(c, "meals_${today.minusDays(1)}")
        if (meals.isEmpty() && before.isNotEmpty()) OutlinedButton({ update(before) }) { Text("Same as yesterday") }
        meals.forEachIndexed { x, m ->
            Card(Modifier.fillMaxWidth(), androidx.compose.foundation.shape.RoundedCornerShape(24.dp)) {
            ListItem({ Text(m.getString("n"), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) },
                colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                supportingContent = { Text(t12(m.getString("t")) + "\n" + m.items().joinToString { it.getString("n") }) },
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${num(m.items().sumOf { it.getDouble("p") })} g")
                        IconButton({ edit = x }) { Icon(Icons.Filled.Edit, "Edit") }
                    }
                })
            }
        }
    }
}

@Composable
fun FoodSetup() {
    val c = LocalContext.current
    var foods by remember { mutableStateOf(readList(c, "foods")) }
    var combos by remember { mutableStateOf(readList(c, "combos")) }
    var edit by remember { mutableStateOf<Int?>(null) }
    fun update(l: List<JSONObject>) { foods = l; writeList(c, "foods", l); edit = null }
    Page("Food presets") {
        foods.forEachIndexed { i, f ->
            ListItem({ Text(f.getString("n")) }, Modifier.clickable { edit = i },
                supportingContent = { Text("${num(f.getDouble("rate"))} g protein per " + if (f.getString("unit") == "g") "100 g" else "unit") })
        }
        FilledTonalButton({ edit = foods.size }) { Text("Add food") }
        if (combos.isNotEmpty()) Text("Saved combos", style = MaterialTheme.typography.titleLarge)
        combos.forEachIndexed { i, m ->
            ListItem({ Text(m.getString("n")) }, trailingContent = {
                IconButton({ combos = combos.drop1(i); writeList(c, "combos", combos) }) { Icon(Icons.Filled.Delete, "Delete") }
            })
        }
    }
    edit?.let { i ->
        FoodDialog(foods.getOrNull(i), emptyList(), false, { edit = null },
            if (i < foods.size) ({ update(foods.drop1(i)) }) else null) { f, _ -> update(foods.put(i, f)) }
    }
}

@Composable
fun TimeSetup() {
    val c = LocalContext.current
    var list by remember { mutableStateOf(times(c)) }
    var edit by remember { mutableStateOf<Int?>(null) }
    fun update(l: List<JSONObject>) { list = l.sortedBy { it.getString("t") }; writeList(c, "times", list); edit = null }
    Page("Meal times") {
        list.forEachIndexed { i, t ->
            ListItem({ Text(t.getString("n")) }, Modifier.clickable { edit = i }, trailingContent = { Text(t12(t.getString("t"))) })
        }
        FilledTonalButton({ edit = list.size }) { Text("Add meal time") }
    }
    edit?.let { i ->
        val old = list.getOrNull(i)
        var name by remember { mutableStateOf(old?.getString("n") ?: "") }
        var time by remember { mutableStateOf(old?.getString("t") ?: "12:00") }
        AlertDialog({ edit = null },
            confirmButton = {
                TextButton({ update(list.put(i, JSONObject().put("n", name.trim()).put("t", time))) },
                    enabled = name.isNotBlank()) { Text("Save") }
            },
            dismissButton = {
                TextButton({ if (old == null) edit = null else update(list.drop1(i)) }) { Text(if (old == null) "Cancel" else "Delete") }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("Name", name) { name = it }
                    OutlinedButton({ pickTime(c, time) { time = it } }) { Text(t12(time)) }
                }
            })
    }
}

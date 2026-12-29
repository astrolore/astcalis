package com.astcalis

import android.app.*
import android.content.*
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/* Lineage: a harder variation swapped in for a too-easy exercise continues the same progression. */
private fun lineage(c: Context) = JSONObject(prefs(c).getString("lineage", "{}")!!)

private fun chain(m: JSONObject, name: String): List<String> {
    val seen = mutableListOf(name)
    while (m.has(seen.last()) && m.getString(seen.last()) !in seen) seen.add(m.getString(seen.last()))
    return seen
}

fun link(c: Context, old: String, new: String) {
    val m = lineage(c)
    if (old == new || new in chain(m, old)) return
    prefs(c).edit().putString("lineage", m.put(new, old).toString()).apply()
}

/* Personal records: beats every earlier day of the same exercise in reps or hold time, or in added weight. */
class Record(val name: String, val set: Int, val label: String)

fun records(all: JSONObject, e: JSONObject, date: String): List<Record> {
    val before = all.keys().asSequence().filter { it < date }.flatMap { all.getJSONObject(it).sets() }
        .filter { it.getInt("v") > 0 }.groupBy { it.getString("n") }
    return e.sets().filter { it.getInt("v") > 0 }.groupBy { it.getString("n") }.flatMap { (name, now) ->
        val old = before[name] ?: return@flatMap emptyList<Record>()
        val v = now.maxByOrNull { it.getInt("v") }!!
        val kg = now.maxByOrNull { it.getDouble("kg") }!!
        listOfNotNull(
            if (v.getInt("v") > old.maxOf { it.getInt("v") }) Record(name, v.getInt("set"),
                if (v.getBoolean("hold")) clock(v.getInt("v")) else "${v.getInt("v")} reps") else null,
            if (kg.getDouble("kg") > old.maxOf { it.getDouble("kg") }) Record(name, kg.getInt("set"), "+${kg.getDouble("kg")} kg") else null)
    }
}

/** One bar per training day: best reps or hold, with added weight. Each variation gets its own color. */
@Composable
fun Progress(o: JSONObject) {
    val c = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val m = lineage(c)
    val rows = o.keys().asSequence().sorted().flatMap { d -> o.getJSONObject(d).sets().map { d to it } }
        .filter { it.second.getInt("v") > 0 }.toList()
    if (rows.isEmpty()) return
    val families = rows.groupBy { chain(m, it.second.getString("n")).last() }
    var pick by remember { mutableStateOf<String?>(null) }
    val root = pick?.takeIf { it in families } ?: families.maxByOrNull { it.value.last().first }!!.key
    val mine = families.getValue(root)
    val names = mine.map { it.second.getString("n") }.distinct()
    Text("Exercise progress", style = MaterialTheme.typography.titleLarge)
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        families.forEach { (k, v) -> FilterChip(k == root, { pick = k }, { Text(v.last().second.getString("n")) }) }
    }
    Card(Modifier.fillMaxWidth(), RoundedCornerShape(28.dp)) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
            Text(names.joinToString(" → "), fontWeight = FontWeight.Black)
            val colors = listOf(cs.primary, cs.tertiary, cs.secondary)
            val days = mine.groupBy { it.first to it.second.getString("n") }.toList()
            val tops = mine.groupBy { it.second.getBoolean("hold") }.mapValues { g -> g.value.maxOf { it.second.getInt("v") } }
            key(root) {
                Row(Modifier.horizontalScroll(rememberScrollState(Int.MAX_VALUE)), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
                    days.forEach { (day, sets) ->
                        val hold = sets.first().second.getBoolean("hold")
                        val v = sets.maxOf { it.second.getInt("v") }
                        val kg = sets.maxOf { it.second.getDouble("kg") }
                        Column(Modifier.width(56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (hold) clock(v) else "$v", fontWeight = FontWeight.Bold)
                            Box(Modifier.width(32.dp).height((16 + 100f * v / tops.getValue(hold)).dp)
                                .background(colors[names.indexOf(day.second) % colors.size], RoundedCornerShape(12.dp)))
                            Text(if (kg > 0) "+$kg" else "–", style = MaterialTheme.typography.labelMedium, color = cs.tertiary)
                            Text(LocalDate.parse(day.first).format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)),
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            Text("Bars: best reps or hold · below: added kg", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        }
    }
}

@Composable
fun EditSet(s: JSONObject, close: () -> Unit, saved: () -> Unit) {
    var v by remember { mutableStateOf("${s.getInt("v")}") }
    var kg by remember { mutableStateOf("${s.getDouble("kg")}") }
    val number = v.toIntOrNull()
    val weight = kg.replace(',', '.').toDoubleOrNull()
    AlertDialog(close,
        title = { Text("${s.getString("n")} · set ${s.getInt("set")}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(v, { v = it }, label = { Text(if (s.getBoolean("hold")) "Seconds (0 = skipped)" else "Reps (0 = skipped)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(kg, { kg = it }, label = { Text("Added kg") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
        },
        confirmButton = {
            TextButton({ s.put("v", number!!).put("kg", weight!!); saved() },
                enabled = number != null && number >= 0 && weight != null && weight >= 0 && weight < 1000) { Text("Save") }
        },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}

/** Rings when the minimum rest ends while the workout is not on screen. */
class RestAlert : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("rest", "Rest over", NotificationManager.IMPORTANCE_HIGH)
            .apply { enableVibration(true); vibrationPattern = longArrayOf(0, 200, 120, 300) })
        val open = PendingIntent.getActivity(c, 2, c.packageManager.getLaunchIntentForPackage(c.packageName), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(2, Notification.Builder(c, "rest").setSmallIcon(R.drawable.ic_flame).setContentTitle("Rest over")
            .setContentText(i.getStringExtra("next")).setContentIntent(open).setAutoCancel(true).build())
    }

    companion object {
        private fun intent(c: Context, next: String) = PendingIntent.getBroadcast(c, 2,
            Intent(c, RestAlert::class.java).putExtra("next", next), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        fun set(c: Context, at: Long, next: String) {
            val am = c.getSystemService(AlarmManager::class.java)
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(c, next))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(c, next))
        }

        fun cancel(c: Context) {
            c.getSystemService(AlarmManager::class.java).cancel(intent(c, ""))
            c.getSystemService(NotificationManager::class.java).cancel(2)
        }
    }
}

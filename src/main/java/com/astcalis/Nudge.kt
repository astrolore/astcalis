package com.astcalis

import android.content.Context
import org.json.JSONObject

/** Extra weight (kg) if the last two workouts with this exercise hit the top of its range on every set, else null. */
fun easy(c: Context, x: Ex): Double? {
    if (x.hi == 0) return null
    val all = logs(c)
    val last = all.keys().asSequence().sortedDescending().mapNotNull { k ->
        val e = all.getJSONObject(k)
        if (e.optString("status") == "paused") null
        else e.sets().filter { it.getString("n") == x.name }.ifEmpty { null }
    }.take(1).toList()
    if (last.isEmpty() || last.any { s -> s.size < x.sets || s.any { it.getInt("v") < x.hi } }) return null
    val kg = last.map { s -> s.minOf { it.getDouble("kg") } }
    return if (weightOf(c, x.name)?.let { it > kg[0] } == true) null else kg[0]
}

fun snoozed(c: Context, x: Ex, kg: Double) = JSONObject(prefs(c).getString("nudge", "{}")!!).optDouble(x.name, -1.0) == kg
fun snooze(c: Context, x: Ex, kg: Double) = prefs(c).edit()
    .putString("nudge", JSONObject(prefs(c).getString("nudge", "{}")!!).put(x.name, kg).toString()).apply()

fun weightOf(c: Context, name: String): Double? = JSONObject(prefs(c).getString("weights", "{}")!!).let { if (it.has(name)) it.getDouble(name) else null }
fun rememberWeight(c: Context, name: String, kg: Double) = prefs(c).edit()
    .putString("weights", JSONObject(prefs(c).getString("weights", "{}")!!).put(name, kg).toString()).apply()

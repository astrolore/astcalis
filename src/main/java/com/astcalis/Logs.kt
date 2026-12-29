package com.astcalis

import android.content.Context
import org.json.*
import java.time.LocalDate

fun logs(c: Context) = JSONObject(prefs(c).getString("logs", "{}")!!)
fun saveLogs(c: Context, o: JSONObject) = prefs(c).edit().putString("logs", o.toString()).apply()
fun put(c: Context, date: String, e: JSONObject) = saveLogs(c, logs(c).put(date, e))

fun begin(c: Context, date: String, day: Day, p: Plan) = put(c, date, JSONObject()
    .put("split", day.name).put("status", "paused").put("i", 0)
    .put("ex", day.ex.json()).put("warm", p.warm.json()).put("sets", JSONArray()))

private fun worked(e: JSONObject): Boolean {
    val s = e.optJSONArray("sets") ?: return false
    return (0 until s.length()).any { s.getJSONObject(it).getInt("v") > 0 }
}

fun quit(c: Context, date: String) {
    val o = logs(c)
    val e = o.optJSONObject(date) ?: return
    // Quitting before one exercise's worth of sets discards the session.
    val first = e.getJSONArray("ex").ex().firstOrNull()?.let { it.sets - it.from + 1 } ?: 1
    if (e.has("have") || e.sets().count { it.getInt("v") > 0 } >= first) e.put("status", "partial") else o.remove(date)
    saveLogs(c, o)
}

/** Freezes past days as rest or missed, so later plan edits never change history. */
fun settle(c: Context, p: Plan): JSONObject {
    val o = logs(c)
    var d = LocalDate.parse(o.keys().asSequence().minOrNull() ?: return o)
    while (d < LocalDate.now()) {
        if (!o.has(d.toString())) o.put(d.toString(), JSONObject().put("status",
            if (p.days[d.dayOfWeek.value - 1].ex.isEmpty()) "rest" else "missed"))
        d = d.plusDays(1)
    }
    saveLogs(c, o)
    return o
}

fun streak(o: JSONObject, restToday: Boolean): Int {
    val today = LocalDate.now().toString()
    var on = false
    var n = 0
    o.keys().asSequence().sorted().forEach { k ->
        val e = o.getJSONObject(k)
        when (e.getString("status")) {
            "full" -> { on = true; n++ }
            "rest" -> if (on) n++
            "missed" -> n = 0
            else -> if (!worked(e) && k < today) n = 0
        }
    }
    if (restToday && on && !o.has(today)) n++
    return n
}

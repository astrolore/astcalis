package com.astcalis

import android.content.Context
import org.json.*

data class Ex(val name: String, val sets: Int, val hold: Boolean, val from: Int = 1, val was: String = "", val hi: Int = 0, val amount: Int = 0)
data class Day(val name: String = "Rest", val ex: List<Ex> = emptyList(), val warm: List<Ex> = emptyList())
data class Plan(val goal: Int = 100, val warm: List<Ex> = emptyList(), val days: List<Day> = List(7) { Day() }, val restSame: Int = 60, val restNext: Int = 120)

fun List<Ex>.json() = JSONArray(map { JSONObject().put("n", it.name).put("s", it.sets).put("h", it.hold).put("f", it.from).put("w", it.was).put("hi", it.hi).put("a", it.amount) })
fun JSONArray.ex() = List(length()) { getJSONObject(it).run { Ex(getString("n"), getInt("s"), getBoolean("h"), optInt("f", 1), optString("w"), optInt("hi"), optInt("a")) } }

fun prefs(c: Context) = c.getSharedPreferences("astcalis", Context.MODE_PRIVATE)

fun load(c: Context): Plan {
    val o = JSONObject(prefs(c).getString("plan", null) ?: return Plan())
    return Plan(o.getInt("goal"), o.getJSONArray("warm").ex(), o.getJSONArray("days").days(), o.optInt("restSame", 60), o.optInt("restNext", 120))
}

fun save(c: Context, p: Plan) {
    val o = JSONObject().put("goal", p.goal).put("warm", p.warm.json()).put("days", p.days.json()).put("restSame", p.restSame).put("restNext", p.restNext)
    prefs(c).edit().putString("plan", o.toString()).apply()
}

@JvmName("daysJson")
fun List<Day>.json() = JSONArray(map { JSONObject().put("name", it.name).put("ex", it.ex.json()).put("warm", it.warm.json()) })
fun JSONArray.days() = List(7) {
    getJSONObject(it).run { Day(getString("name"), getJSONArray("ex").ex(), getJSONArray("warm").ex()) }
}

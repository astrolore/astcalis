package com.astcalis

import android.Manifest
import android.app.*
import android.content.*
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import org.json.*
import java.io.File
import java.time.*

private val setupKeys = listOf("plan", "foods", "combos", "times", "weeks", "remind", "theme", "nudge", "weights", "planlock", "mode", "corner", "shuffle")
private fun isLog(k: String) = k == "logs" || k == "lineage" || k.startsWith("meals_")

private fun backup(c: Context, kind: String) = JSONObject().put("app", "astcalis").put("kind", kind).put("data",
    JSONObject(prefs(c).all.filterKeys { (kind != "logs" && it in setupKeys) || (kind != "setup" && isLog(it)) })).toString()

/** Reads every value the way the app will, so a damaged file is rejected before anything is overwritten. */
private fun check(data: JSONObject) = data.keys().forEach { k ->
    val s = data.getString(k)
    when (k) {
        "plan" -> JSONObject(s).let { it.getInt("goal"); it.getJSONArray("warm").ex(); it.getJSONArray("days").days() }
        "logs" -> JSONObject(s).let { o -> o.keys().forEach { LocalDate.parse(it); o.getJSONObject(it).getString("status") } }
        "nudge", "weights", "lineage" -> JSONObject(s)
        "planlock" -> Unit
        "remind" -> LocalTime.parse(s)
        "theme", "mode", "corner", "shuffle" -> Unit
        else -> JSONArray(s)
    }
}

private fun restore(c: Context, o: JSONObject) {
    val kind = o.getString("kind")
    val data = o.getJSONObject("data")
    val mine = { k: String -> (kind != "logs" && k in setupKeys) || (kind != "setup" && isLog(k)) }
    val edit = prefs(c).edit()
    prefs(c).all.keys.filter(mine).forEach { edit.remove(it) }
    data.keys().forEach { if (mine(it)) edit.putString(it, data.getString(it)) }
    edit.commit()
}

@Composable
fun Backups() {
    val c = LocalContext.current
    var kind by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("full") }
    var pending by remember { mutableStateOf<JSONObject?>(null) }
    fun toast(s: String) = Toast.makeText(c, s, Toast.LENGTH_SHORT).show()
    val out = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            try {
                c.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(backup(c, kind).toByteArray()) }
                toast("Backup saved")
            } catch (e: Exception) { toast("Backup failed, nothing was saved") }
        }
    }
    val input = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            val o = JSONObject(c.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() })
            require(o.getString("app") == "astcalis" && o.has("data") && o.getString("kind") in listOf("full", "setup", "logs"))
            check(o.getJSONObject("data"))
            pending = o
        } catch (e: Exception) { toast("Not an astcalis backup") }
    }
    fun export(k: String) { kind = k; out.launch("astcalis-$k-${LocalDate.now()}.json") }
    Page("Backups") {
        listOf("full", "setup", "logs").forEach {
            FilledTonalButton({ export(it) }, Modifier.fillMaxWidth()) { Text("Export $it") }
        }
        Button({ input.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) { Text("Import backup") }
    }
    pending?.let { o ->
        val what = when (o.getString("kind")) { "full" -> "setup and logs"; "setup" -> "setup"; else -> "logs" }
        AlertDialog({ pending = null },
            title = { Text("Overwrite your $what?") },
            text = { Text("Export a full backup first so nothing is lost.") },
            confirmButton = {
                TextButton({ restore(c, o); schedule(c); appTheme = prefs(c).getString("theme", appTheme)!!; (c as Activity).recreate() }) { Text("Overwrite") }
            },
            dismissButton = {
                Row {
                    TextButton({ export("full") }) { Text("Back up first") }
                    TextButton({ pending = null }) { Text("Cancel") }
                }
            })
    }
}

fun schedule(c: Context) {
    val am = c.getSystemService(AlarmManager::class.java)
    val pi = PendingIntent.getBroadcast(c, 0, Intent(c, Reminder::class.java), PendingIntent.FLAG_IMMUTABLE)
    am.cancel(pi)
    val t = prefs(c).getString("remind", null) ?: return
    var at = LocalDate.now().atTime(LocalTime.parse(t)).atZone(ZoneId.systemDefault())
    if (!at.isAfter(ZonedDateTime.now())) at = at.plusDays(1)
    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), pi)
}

class Reminder : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == null) {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("w", "Workout reminder", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val p = load(c)
            val day = p.days[LocalDate.now().dayOfWeek.value - 1]
            val rest = day.ex.isEmpty()
            val n = streak(settle(c, p), rest)
            val title = if (rest) "😌 ${day.name}: recharge" else when {
                n == 0 -> listOf("🌱 Day one starts today", "💪 ${day.name} is waiting")
                n < 7 -> listOf("🔥 $n days and building", "⚡ Keep the $n-day run going")
                n < 30 -> listOf("🔥 $n-day streak. Strong!", "🚀 $n days in. Don’t stop now")
                else -> listOf("🏆 $n days. Unreal.", "👑 $n-day legend status")
            }.random()
            val line = if (rest) listOf("Recovery is part of the plan.", "Stretch, eat well, sleep well.", "Rest today, rise tomorrow.").random() else when {
                n == 0 -> listOf("A fresh start counts. Begin with set one.", "Today is a great day to light the flame.", "Start easy, just start.")
                n < 7 -> listOf("Habits are built on days like this.", "Your flame is catching. Feed it.", "Momentum is on your side.")
                n < 30 -> listOf("You’ve proved you can. Show it again.", "Consistency looks good on you.", "Your future self is cheering.")
                else -> listOf("This is who you are now.", "Protect that streak like a champion.", "Few get this far. Keep leading.")
            }.random()
            val body = if (rest) line else "${day.name} · ${day.ex.size} exercises\n$line"
            val accent = seedColor(c.getSharedPreferences("astcalis", 0).getString("theme", "") ?: "")
            val note = Notification.Builder(c, "w").setSmallIcon(R.drawable.ic_flame).setColor(accent)
                .setContentTitle(title).setContentText(line).setStyle(Notification.BigTextStyle().bigText(body))
                .setContentIntent(open).setAutoCancel(true)
            if (!rest) note.addAction(Notification.Action.Builder(null, "Let’s go", open).build())
            nm.notify(1, note.build())
        }
        schedule(c)
    }
}

@Composable
fun RemindSetup() {
    val c = LocalContext.current
    var time by remember { mutableStateOf(prefs(c).getString("remind", null)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun set(t: String?) {
        time = t
        prefs(c).edit().putString("remind", t).apply()
        schedule(c)
    }
    Page("Reminder") {
        Button({
            if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            val now = LocalTime.parse(time ?: "17:00")
            TimePickerDialog(c, { _, h, m -> set(LocalTime.of(h, m).toString()) }, now.hour, now.minute, false).show()
        }) { Text(time?.let { t12(it) } ?: "Set time") }
        if (time != null) TextButton({ set(null) }) { Text("Turn off") }
        TextButton({
            if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            Reminder().onReceive(c, Intent())
        }) { Text("Send test notification") }
    }
}

@Composable
fun WeekPresets(p: Plan, update: (Plan) -> Unit, locked: Boolean = false) {
    var pick by remember { mutableStateOf<JSONObject?>(null) }
    val c = LocalContext.current
    var list by remember { mutableStateOf(readList(c, "weeks")) }
    var name by remember { mutableStateOf("") }
    fun store(l: List<JSONObject>) { list = l; prefs(c).edit().putString("weeks", JSONArray(l).toString()).apply() }
    Text("Week presets", style = MaterialTheme.typography.titleLarge)
    list.forEach { w ->
        ListItem({ Text(w.getString("n")) }, trailingContent = {
            Row {
                TextButton({ pick = w }, enabled = !locked) { Text("Use") }
                TextButton({ store(list - w) }, enabled = !locked) { Text("Delete") }
            }
        })
    }
    OutlinedTextField(name, { name = it }, label = { Text("Preset name") }, singleLine = true)
    FilledTonalButton({
        store(list.filter { it.getString("n") != name } + JSONObject().put("n", name).put("days", p.days.json()))
        name = ""
    }, enabled = name.isNotBlank() && !locked) { Text("Save this week") }
    pick?.let { w ->
        AlertDialog({ pick = null },
            title = { Text("Use ${w.getString("n")}?") },
            text = { Text("This replaces your current weekly plan. Past logs stay unchanged.") },
            confirmButton = { TextButton({ settle(c, p); update(p.copy(days = w.getJSONArray("days").days())); pick = null }) { Text("Replace plan") } },
            dismissButton = { TextButton({ pick = null }) { Text("Cancel") } })
    }
}

/** Share image built from the live color scheme, laid out like the Today screen. */
fun share(c: Context, e: JSONObject, streak: Int, cs: ColorScheme) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val black = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.NORMAL)
    val bold = android.graphics.Typeface.DEFAULT_BOLD
    val done = e.sets().filter { it.getInt("v") > 0 }
    val (holds, reps) = done.partition { it.getBoolean("hold") }
    fun width(s: String, size: Float, face: android.graphics.Typeface): Float {
        paint.textSize = size; paint.typeface = face
        return paint.measureText(s)
    }
    val best = records(logs(c), e, LocalDate.now().toString()).map { "${it.name}#${it.set}" }.toSet()
    // Each exercise tile holds wrapping rows of pills, one per set with that set's added weight.
    val tiles = done.groupBy { it.getString("n") }.map { (name, s) ->
        val pills = s.map {
            val cup = if ("$name#${it.getInt("set")}" in best) "🏆 " else ""
            val v = cup + if (it.getBoolean("hold")) clock(it.getInt("v")) else "${it.getInt("v")}"
            val kg = it.getDouble("kg")
            if (kg > 0) "$v · +${kg.toString().removeSuffix(".0")} kg" to true else v to false
        }
        val lines = mutableListOf(mutableListOf<Triple<String, Boolean, Float>>())
        var used = 0f
        pills.forEach { (label, weight) ->
            val w = maxOf(120f, width(label, 40f, bold) + 60)
            if (used + w > 888 && lines.last().isNotEmpty()) { lines.add(mutableListOf()); used = 0f }
            lines.last().add(Triple(label, weight, w)); used += w + 16
        }
        Triple(name, s.size, lines)
    }
    val stats = listOfNotNull("🔥 $streak" to "streak", "${done.size}" to if (done.size == 1) "set" else "sets",
        if (reps.isEmpty()) null else "${reps.sumOf { it.getInt("v") }}" to "reps",
        if (holds.isEmpty()) null else clock(holds.sumOf { it.getInt("v") }) to "hold")
    val perRow = if (stats.size == 4) 2 else stats.size
    val statRows = stats.chunked(perRow)
    val tileHeights = tiles.map { 156 + it.third.size * 92 }
    val height = 570 + statRows.size * 204 + tileHeights.sumOf { it + 24 } + 30
    val bmp = Bitmap.createBitmap(1080, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    canvas.drawColor(cs.background.toArgb())
    sceneOf()?.let { scene ->
        paint.shader = android.graphics.LinearGradient(0f, 0f, 0f, height.toFloat(),
            scene.bg[0].toInt(), scene.bg[1].toInt(), android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, 1080f, height.toFloat(), paint)
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(seedColor(appTheme), hsv)
        val alpha = when { scene.name == "Midnight" -> 26; scene.mode == "light" -> 66; else -> 87 }
        listOf(Triple(960f, 120f, 0f), Triple(80f, height * .55f, 55f), Triple(900f, height * .95f, 0f)).forEach { (x, y, shift) ->
            val rgb = android.graphics.Color.HSVToColor(floatArrayOf((hsv[0] + shift) % 360f, .8f, 1f)) and 0xFFFFFF
            paint.shader = android.graphics.RadialGradient(x, y, 850f, rgb or (alpha shl 24), rgb, android.graphics.Shader.TileMode.CLAMP)
            canvas.drawCircle(x, y, 850f, paint)
        }
        paint.shader = null
    }

    fun box(x: Float, y: Float, w: Float, h: Float, color: Color, r: Float) {
        paint.color = color.toArgb()
        canvas.drawRoundRect(x, y, x + w, y + h, r, r, paint)
    }
    fun text(s: String, x: Float, y: Float, size: Float, color: Color, max: Float = 960f,
             face: android.graphics.Typeface = bold, align: Paint.Align = Paint.Align.LEFT) {
        val w = width(s, size, face)
        if (w > max) paint.textSize = size * max / w
        paint.color = color.toArgb(); paint.textAlign = align
        canvas.drawText(s, x, y, paint)
        paint.textAlign = Paint.Align.LEFT
    }

    paint.textScaleX = .7f
    text("AST", 60f, 140f, 100f, cs.onBackground, face = c.resources.getFont(R.font.geo))
    val astWidth = paint.measureText("AST")
    paint.textScaleX = 1f
    text("CALIS", 66f + astWidth, 140f, 100f, cs.primary, face = c.resources.getFont(R.font.serif))
    val today = LocalDate.now()
    val weekday = today.format(java.time.format.DateTimeFormatter.ofPattern("EEEE", java.util.Locale.ENGLISH))
    text("$weekday, ${nice(today)}", 60f, 208f, 38f, cs.onSurfaceVariant, face = android.graphics.Typeface.DEFAULT)

    // Split name in the same asymmetric blob as the Today card.
    val shape = android.graphics.Path().apply {
        addRoundRect(48f, 250f, 1032f, 540f,
            floatArrayOf(132f, 132f, 48f, 48f, 132f, 132f, 48f, 48f), android.graphics.Path.Direction.CW)
    }
    paint.color = cs.primaryContainer.toArgb()
    canvas.drawPath(shape, paint)
    text(e.getString("split"), 114f, 400f, 108f, cs.onPrimaryContainer, 852f, black)
    text(if (e.optString("status") == "full") "Workout complete ✓" else "Partial workout",
        114f, 478f, 42f, cs.onPrimaryContainer, 852f)

    var y = 570f
    statRows.forEach { row ->
        val w = (984f - 24 * (row.size - 1)) / row.size
        row.forEachIndexed { i, (value, label) ->
            val x = 48f + i * (w + 24)
            box(x, y, w, 180f, cs.secondaryContainer, 72f)
            text(value, x + w / 2, y + 96, 72f, cs.onSecondaryContainer, w - 48, black, Paint.Align.CENTER)
            text(label, x + w / 2, y + 148, 36f, cs.onSecondaryContainer, w - 48, align = Paint.Align.CENTER)
        }
        y += 204
    }

    tiles.forEachIndexed { k, (name, count, lines) ->
        box(48f, y, 984f, tileHeights[k].toFloat(), cs.surfaceContainerHighest, 84f)
        text(name, 96f, y + 92, 50f, cs.onSurface, 660f, black)
        text(if (count == 1) "1 set" else "$count sets", 984f, y + 90, 36f, cs.onSurfaceVariant, 200f, align = Paint.Align.RIGHT)
        lines.forEachIndexed { row, pills ->
            var x = 96f
            val top = y + 130 + row * 92
            pills.forEach { (label, weight, w) ->
                box(x, top, w, 76f, if (weight) cs.tertiaryContainer else cs.primaryContainer, 38f)
                text(label, x + w / 2, top + 52, 40f, if (weight) cs.onTertiaryContainer else cs.onPrimaryContainer,
                    w - 24, align = Paint.Align.CENTER)
                x += w + 16
            }
        }
        y += tileHeights[k] + 24
    }

    val file = File(c.cacheDir, "workout.png")
    file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(c, "com.astcalis.files", file)
    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri("", uri)
    c.startActivity(Intent.createChooser(send, "Share workout"))
}

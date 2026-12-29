package com.astcalis

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.animation.core.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.ui.geometry.Offset
import kotlin.math.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

fun t12(s: String) = LocalTime.parse(s).format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)).lowercase()
fun nice(d: LocalDate) = d.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH))

var setupReset by mutableIntStateOf(0)
var appTheme by mutableStateOf("#2979FF")
var appMode by mutableStateOf("dark")
var appChoice by mutableStateOf("#2979FF")

val blob: Shape = RoundedCornerShape(topStart = 44.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 44.dp)

class Scene(val name: String, val seed: String, val bg: List<Long>, val mode: String)
val scenes = listOf(
    Scene("Aurora", "#7C4DFF", listOf(0xFF1C0A45, 0xFF083B3B), "dark"),
    Scene("Ember", "#FF5722", listOf(0xFF33100A, 0xFF120606), "dark"),
    Scene("Ocean", "#00B0FF", listOf(0xFF05264A, 0xFF020F1F), "dark"),
    Scene("Forest", "#2FBF71", listOf(0xFF0C2E1C, 0xFF050F09), "dark"),
    Scene("Sunset", "#FF6FA5", listOf(0xFF45123A, 0xFF2E1406), "dark"),
    Scene("Nebula", "#C158FF", listOf(0xFF200838, 0xFF0A0A2E), "dark"),
    Scene("Lava", "#FF3D2E", listOf(0xFF2B0505, 0xFF0A0202), "dark"),
    Scene("Glacier", "#4DD0E1", listOf(0xFF0A2A33, 0xFF04141A), "dark"),
    Scene("Neon", "#00F0FF", listOf(0xFF0A0A14, 0xFF140A1F), "dark"),
    Scene("Dusk", "#FF9E57", listOf(0xFF2A1240, 0xFF40160F), "dark"),
    Scene("Jungle", "#B2FF59", listOf(0xFF0B2A12, 0xFF1A2A08), "dark"),
    Scene("Midnight", "#B0BEC5", listOf(0xFF000000, 0xFF000000), "dark"),
    Scene("Paper", "#2979FF", listOf(0xFFFAF7F0, 0xFFEFE9DC), "light"),
    Scene("Mint", "#00A67E", listOf(0xFFEFFAF5, 0xFFD9F2E8), "light"),
    Scene("Blush", "#E91E63", listOf(0xFFFFF0F4, 0xFFFBDCE6), "light"),
    Scene("Sky", "#0091EA", listOf(0xFFEFF7FF, 0xFFD6EAFB), "light"))
private val seeds = listOf("#2FBF71", "#8E6CE8", "#00BCD4", "#FF6FA5", "#FF6B6B",
    "#FF7A00", "#2979FF", "#D500F9", "#AEEA00", "#FF1744", "#00E5B0")
fun sceneOf(theme: String = appTheme) = scenes.firstOrNull { theme == "scene:${it.name}" }
private fun parseHex(s: String) = runCatching { android.graphics.Color.parseColor(s) }.getOrNull()
fun seedColor(theme: String): Int = parseHex(sceneOf(theme)?.seed ?: theme) ?: 0xFF2979FF.toInt()

/** Colors and scenes the daily shuffle can pick from. Light scenes are skipped while the app is dark. */
fun poolFor(c: Context, kind: String): List<String> {
    if (kind == "colors") return seeds
    val night = appMode == "dark" || (appMode == "system" &&
        (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)
    return scenes.filter { !night || it.mode == "dark" }.map { "scene:${it.name}" }
}

/** Turns the saved choice into the theme to show; a shuffle choice moves to the next entry once per day. */
fun effectiveTheme(c: Context, choice: String): String {
    if (!choice.startsWith("shuffle:")) return choice
    val pool = poolFor(c, choice.removePrefix("shuffle:"))
    val p = prefs(c)
    val today = LocalDate.now().toString()
    var i = p.getString("shufflei", "0")?.toIntOrNull() ?: 0
    if (p.getString("shuffled", "") != today) {
        i = (i + 1) % pool.size
        p.edit().putString("shufflei", "$i").putString("shuffled", today).apply()
    }
    return pool[i % pool.size]
}

@Composable
fun isDarkTheme(): Boolean {
    val system = isSystemInDarkTheme()
    return sceneOf()?.let { it.mode == "dark" } ?: when (appMode) { "light" -> false; "system" -> system; else -> true }
}

@Composable
fun Backdrop() {
    val s = sceneOf()
    if (s == null) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)); return }
    val t by rememberInfiniteTransition(label = "backdrop").animateFloat(0f, 1f, infiniteRepeatable(tween(45000, easing = LinearEasing)), label = "t")
    val hsv = remember(s) { FloatArray(3).also { android.graphics.Color.colorToHSV(seedColor("scene:${s.name}"), it) } }
    val strength = when { s.name == "Midnight" -> .10f; s.mode == "light" -> .26f; else -> .34f }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(s.bg.map { Color(it) }))
        val a = Color.hsv(hsv[0], .85f, 1f)
        val b = Color.hsv((hsv[0] + 55f) % 360f, .75f, 1f)
        listOf(Triple(a, 0f, 1f), Triple(b, .33f, 2f), Triple(a, .66f, 3f)).forEachIndexed { k, (col, phase, speed) ->
            val ang = (2f * PI.toFloat()) * (t * speed + phase)
            val center = Offset(size.width * (.5f + .4f * cos(ang + k)), size.height * (.5f + .42f * sin(ang * .7f + k * 2f)))
            val r = size.minDimension * (.8f + .15f * sin(ang + k))
            drawCircle(Brush.radialGradient(listOf(col.copy(alpha = strength), Color.Transparent), center, r), r, center)
        }
    }
}

@Composable
fun scheme(): ColorScheme {
    val c = LocalContext.current
    val dark = isDarkTheme()
    if (appTheme == "wall" && Build.VERSION.SDK_INT >= 31) return if (dark) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c)
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(seedColor(appTheme), hsv)
    val h = hsv[0]
    val k = minOf(1f, hsv[1] * 1.5f)
    fun col(s: Float, v: Float, shift: Float = 0f) = Color.hsv((h + shift + 360) % 360, s * k, v)
    val bg = sceneOf()?.let { Color(it.bg[0]) }
    return if (dark) darkColorScheme(
        primary = col(.5f, 1f), onPrimary = col(.9f, .2f),
        primaryContainer = col(.7f, .34f), onPrimaryContainer = col(.15f, 1f),
        secondary = col(.7f, 1f, -35f), secondaryContainer = col(.75f, .4f, -20f), onSecondaryContainer = col(.15f, .97f),
        tertiary = col(.8f, 1f, 60f), tertiaryContainer = col(.85f, .42f, 60f), onTertiaryContainer = col(.12f, 1f, 60f),
        background = bg ?: col(.35f, .07f), onBackground = col(.06f, .95f),
        surface = bg ?: col(.35f, .07f), onSurface = col(.06f, .95f), onSurfaceVariant = col(.15f, .75f),
        surfaceContainer = col(.3f, .11f), surfaceContainerHigh = col(.3f, .15f),
        surfaceContainerHighest = col(.3f, .2f), outline = col(.2f, .5f)
    ) else lightColorScheme(
        primary = col(.85f, .62f), onPrimary = Color.White,
        primaryContainer = col(.25f, 1f), onPrimaryContainer = col(.9f, .28f),
        secondary = col(.7f, .6f, -35f), secondaryContainer = col(.2f, .98f, -20f), onSecondaryContainer = col(.9f, .25f),
        tertiary = col(.85f, .6f, 60f), tertiaryContainer = col(.3f, 1f, 60f), onTertiaryContainer = col(.9f, .25f, 60f),
        background = bg ?: col(.04f, .99f), onBackground = col(.3f, .12f),
        surface = bg ?: col(.04f, .99f), onSurface = col(.3f, .12f), onSurfaceVariant = col(.2f, .35f),
        surfaceContainer = col(.07f, .96f), surfaceContainerHigh = col(.1f, .93f),
        surfaceContainerHighest = col(.12f, .9f), outline = col(.15f, .55f)
    )
}

@Composable
fun ThemeChip(on: Boolean, label: String, click: () -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    FilterChip(on, { Fx.tick(view); click() }, { Text(label) })
}

@Composable
fun Appearance() {
    val c = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    val cs = MaterialTheme.colorScheme
    var hex by remember { mutableStateOf(if (appChoice.startsWith("#")) appChoice.drop(1) else "") }
    fun save(k: String, v: String) = prefs(c).edit().putString(k, v).apply()
    fun pick(t: String) {
        if (t.startsWith("shuffle:")) save("shuffled", "")
        appChoice = t; save("theme", t); appTheme = effectiveTheme(c, t); Fx.tick(view)
    }
    val head = MaterialTheme.typography.titleMedium
    Page("Appearance") {
        Text("Mode", style = head, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("dark" to "Dark", "light" to "Light", "system" to "System").forEach { (k, l) ->
                ThemeChip(appMode == k, l) { appMode = k; save("mode", k) }
            }
        }
        Text("Scenes", style = head, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
            val shuffleOn = appChoice == "shuffle:scenes"
            Box(Modifier.size(104.dp, 132.dp).clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainerHigh)
                .border(if (shuffleOn) 3.dp else 1.dp, if (shuffleOn) cs.primary else cs.outline.copy(alpha = .3f), RoundedCornerShape(24.dp))
                .clickable { pick("shuffle:scenes") }) {
                Icon(Icons.Filled.Shuffle, null, Modifier.align(Alignment.TopStart).padding(12.dp).size(28.dp), tint = cs.primary)
                Text("Shuffle", Modifier.align(Alignment.BottomStart).padding(12.dp), fontWeight = FontWeight.Bold)
            }
            scenes.forEach { s ->
                val on = appChoice == "scene:${s.name}"
                val accent = Color(parseHex(s.seed)!!)
                Box(Modifier.size(104.dp, 132.dp).clip(RoundedCornerShape(24.dp)).background(Brush.verticalGradient(s.bg.map { Color(it) }))
                    .border(if (on) 3.dp else 1.dp, if (on) accent else Color.White.copy(alpha = .15f), RoundedCornerShape(24.dp))
                    .clickable { pick("scene:${s.name}") }) {
                    Box(Modifier.align(Alignment.TopStart).padding(12.dp).size(28.dp).clip(CircleShape).background(accent))
                    Text(s.name, Modifier.align(Alignment.BottomStart).padding(12.dp), fontWeight = FontWeight.Bold,
                        color = if (s.mode == "light") Color(0xFF222222) else Color.White)
                }
            }
        }
        Text("Classic colors", style = head, fontWeight = FontWeight.Bold)
        if (Build.VERSION.SDK_INT >= 31) ListItem({ Text("Wallpaper colors") },
            trailingContent = { Switch(appChoice == "wall", { pick(if (it) "wall" else "#2979FF") }) })
        (seeds + "shuffle:colors").chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                row.forEach {
                    val on = appChoice == it
                    if (it.startsWith("shuffle")) Box(Modifier.size(64.dp).clip(CircleShape).background(cs.surfaceContainerHigh)
                        .border(if (on) 5.dp else 1.dp, if (on) cs.primary else cs.outline.copy(alpha = .3f), CircleShape)
                        .clickable { pick(it) }, Alignment.Center) { Icon(Icons.Filled.Shuffle, "Shuffle colors", tint = cs.primary) }
                    else {
                        val col = Color(parseHex(it)!!)
                        Box(Modifier.size(64.dp).clip(CircleShape).background(col)
                            .border(if (on) 5.dp else 0.dp, if (on) Color.White else col, CircleShape)
                            .clickable { pick(it); hex = it.drop(1) })
                    }
                }
            }
        }
        OutlinedTextField(hex, { hex = it.take(6); if (hex.length == 6 && parseHex("#$hex") != null) pick("#$hex") },
            Modifier.fillMaxWidth(), label = { Text("Hex color") }, prefix = { Text("#") }, singleLine = true)
    }
}

@Composable
fun ProteinCard(eaten: Int, goal: Int) {
    val cs = MaterialTheme.colorScheme
    var tgt by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(eaten, goal) { tgt = (eaten.toFloat() / goal).coerceIn(0f, 1f) }
    val p by androidx.compose.animation.core.animateFloatAsState(tgt,
        androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "protein")
    Card(Modifier.fillMaxWidth(), blob, CardDefaults.cardColors(cs.tertiaryContainer, cs.onTertiaryContainer)) {
        Column(Modifier.padding(22.dp), Arrangement.spacedBy(10.dp)) {
            Text("Protein today", fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$eaten", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Black)
                Text(" g", Modifier.weight(1f).padding(bottom = 8.dp))
                Text(if (eaten >= goal) "Goal reached 🎉" else "${goal - eaten} g to go", Modifier.padding(bottom = 8.dp))
            }
            Box(Modifier.fillMaxWidth().height(20.dp).clip(CircleShape).background(cs.surface)) {
                Box(Modifier.fillMaxWidth(p).fillMaxHeight().clip(CircleShape).background(cs.tertiary))
            }
            Text("Goal $goal g", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun RowScope.StatTile(value: String, label: String) =
    Card(Modifier.weight(1f), RoundedCornerShape(24.dp),
        CardDefaults.cardColors(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }

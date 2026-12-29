package com.astcalis

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.*

@Composable
fun Ring(eaten: Int, goal: Int, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    var target by remember { mutableIntStateOf(0) }
    LaunchedEffect(eaten) { target = eaten }
    val shown by androidx.compose.animation.core.animateIntAsState(target,
        androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "ring")
    Box(modifier.size(260.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(16.dp)) {
            val w = 18.dp.toPx()
            drawCircle(cs.surfaceContainerHighest, style = Stroke(w))
            val sweep = (360f * shown / goal).coerceAtMost(360f).toInt()
            if (sweep > 0) {
                val path = Path()
                for (a in 0..sweep) {
                    val t = Math.toRadians(a - 90.0)
                    val r = size.minDimension / 2 + 4.dp.toPx() * sin(Math.toRadians(a * 12.0)).toFloat()
                    val x = center.x + r * cos(t).toFloat()
                    val y = center.y + r * sin(t).toFloat()
                    if (a == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, cs.primary, style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${shown}g", style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Black)
            Text(if (shown >= goal) "Goal reached 🎉" else "${goal - shown}g protein to go", color = cs.primary)
        }
    }
}

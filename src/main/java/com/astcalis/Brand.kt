package com.astcalis

import android.content.Context
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import app.rive.runtime.kotlin.RiveAnimationView
import app.rive.runtime.kotlin.core.Loop
import kotlin.math.*

@Composable
fun Wordmark() {
    val primary = MaterialTheme.colorScheme.primary
    Text(buildAnnotatedString {
        withStyle(SpanStyle(fontFamily = FontFamily(Font(R.font.geo)), textGeometricTransform = TextGeometricTransform(scaleX = .7f))) { append("AST") }
        withStyle(SpanStyle(fontFamily = FontFamily(Font(R.font.serif)), color = primary)) { append("CALIS") }
    }, fontSize = 52.sp)
}

/** The animation stores its number as plain text, so write the real streak into the file before loading it. */
private fun flameBytes(c: Context, streak: Int): ByteArray {
    val d = c.resources.openRawResource(R.raw.streak).use { it.readBytes() }
    val mark = byteArrayOf(0x8c.toByte(), 2, 1, '3'.code.toByte())
    val i = (0..d.size - 4).firstOrNull { k -> (0..3).all { d[k + it] == mark[it] } } ?: return d
    val n = "$streak".toByteArray()
    return d.copyOfRange(0, i + 2) + byteArrayOf(n.size.toByte()) + n + d.copyOfRange(i + 4, d.size)
}

@Composable
fun StreakFire(streak: Int) {
    val loop = rememberInfiniteTransition(label = "fire")
    val flicker by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "flicker")
    val rise by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "rise")
    Box(Modifier.size(300.dp)) {
        AndroidView({ ctx ->
            RiveAnimationView(ctx).apply {
                setRiveBytes(flameBytes(ctx, streak), animationName = "Pop", autoplay = true, loop = Loop.ONESHOT)
                play("Layout_${"$streak".length.coerceAtMost(3)}digit", Loop.ONESHOT)
                play(listOf("Star 1", "Timeline 1"), Loop.LOOP)
            }
        }, Modifier.fillMaxSize().graphicsLayer {
            transformOrigin = TransformOrigin(.5f, 1f)
            scaleY = 1f + .045f * flicker
            scaleX = 1f - .02f * flicker
        })
        Canvas(Modifier.fillMaxSize()) {
            repeat(14) { k ->
                val t = (rise + k * .618f) % 1f
                val x = size.width * (.22f + .56f * ((k * .381f) % 1f)) + sin(t * 9 + k) * 10.dp.toPx()
                drawCircle(Color(if (k % 2 == 0) 0xFFFFC233 else 0xFFFF7A1A), (2 + k % 3).dp.toPx() * (1 - t),
                    androidx.compose.ui.geometry.Offset(x, size.height * (.85f - .8f * t)), alpha = sin(t * PI.toFloat()))
            }
        }
    }
}

package com.astcalis

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View
import kotlin.math.*

/** Warm, mellow sounds synthesized in code: soft attack, gentle decay, nothing above ~660 Hz. */
object Fx {
    private const val SR = 44100
    private class Note(val hz: Double, val at: Int, val ms: Int, val amp: Double, val decay: Double)

    private fun render(vararg notes: Note): ShortArray {
        val total = notes.maxOf { it.at + it.ms } * SR / 1000
        val mix = DoubleArray(total)
        notes.forEach { n ->
            val start = n.at * SR / 1000
            val len = n.ms * SR / 1000
            for (i in 0 until len) {
                val t = i.toDouble() / SR
                val tone = sin(2 * PI * n.hz * t) + .30 * sin(4 * PI * n.hz * t) * exp(-t * 14) + .10 * sin(6 * PI * n.hz * t) * exp(-t * 24)
                val fade = min(1.0, (len - i) / (SR * .012))
                mix[start + i] += tone * min(1.0, t / .006) * exp(-t * n.decay) * fade * n.amp
            }
        }
        return ShortArray(total) { (mix[it].coerceIn(-1.0, 1.0) * 30000).toInt().toShort() }
    }

    private val tapS by lazy { render(Note(392.0, 0, 130, .50, 24.0), Note(588.0, 0, 130, .20, 28.0)) }
    private val doneS by lazy { render(Note(392.0, 0, 140, .45, 20.0), Note(523.0, 95, 260, .55, 14.0), Note(659.0, 95, 260, .22, 16.0)) }
    private val restS by lazy { render(Note(440.0, 0, 200, .50, 15.0), Note(587.0, 140, 320, .55, 11.0)) }
    private val softS by lazy { render(Note(330.0, 0, 120, .38, 26.0)) }
    private val finishS by lazy {
        render(Note(262.0, 0, 300, .45, 9.0), Note(330.0, 120, 300, .45, 9.0), Note(392.0, 240, 320, .45, 9.0),
            Note(523.0, 360, 900, .55, 4.5), Note(392.0, 360, 900, .30, 4.5), Note(262.0, 360, 900, .30, 4.5))
    }

    private fun sound(d: ShortArray) {
        Thread {
            runCatching {
                val t = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SR).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(d.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
                t.write(d, 0, d.size)
                t.play()
                Thread.sleep(d.size * 1000L / SR + 100)
                t.release()
            }
        }.start()
    }

    private fun wave(v: View, timings: LongArray, amps: IntArray) = runCatching {
        val vib = v.context.getSystemService(Vibrator::class.java)
        vib.vibrate(if (vib.hasAmplitudeControl()) VibrationEffect.createWaveform(timings, amps, -1)
        else VibrationEffect.createWaveform(timings, -1))
    }

    fun tick(v: View) { v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    fun buzz(v: View) { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
    fun tap(v: View) { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); sound(tapS) }
    fun soft(v: View) { v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); sound(softS) }
    fun done(v: View) {
        v.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK)
        sound(doneS)
    }
    fun rest(v: View) { wave(v, longArrayOf(0, 40, 80, 60), intArrayOf(0, 120, 0, 210)); sound(restS) }
    fun finish(v: View) {
        wave(v, longArrayOf(0, 30, 70, 30, 70, 50, 70, 180), intArrayOf(0, 90, 0, 150, 0, 210, 0, 255)); sound(finishS)
    }
}

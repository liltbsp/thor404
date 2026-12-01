package com.merchdept.thor404

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tanh

/** Synthesizes a starter kit for bank A so the app makes sound out of the box. */
object SampleFactory {
    private val rnd = Random(404)
    private fun noise(): Float = rnd.nextFloat() * 2f - 1f
    private const val TAU = 2.0 * PI

    fun click(sr: Int, f: Float): FloatArray {
        val n = sr / 40
        return FloatArray(n) { i ->
            val t = i / sr.toFloat()
            sin(TAU * f * t).toFloat() * exp(-t * 90f)
        }
    }

    private var kit: List<Pair<String, FloatArray>> = emptyList()
    private var kitSr = 0

    /** Restores one built-in sound onto a pad (used when loading projects). */
    fun applyBuiltin(pad: Pad, index: Int) {
        val k = kit.getOrNull(index) ?: return
        pad.assign(Sample(k.second, kitSr), k.first, if (index < 8) 1 else 2, index)
    }

    /** Put the built-in kit back on bank A (new project). */
    fun applyDefaultBank() {
        for (i in kit.indices) applyBuiltin(Thor.pads[0][i], i)
    }

    fun loadDefaultBank(sr: Int) {
        kitSr = sr
        kit = listOf(
            "KICK 1" to kick(sr, 150f, 45f, 0.5f, 0f),
            "KICK 2" to kick(sr, 120f, 52f, 0.28f, 0.6f),
            "SNARE" to snare(sr),
            "RIM" to rim(sr),
            "HAT CL" to hat(sr, 0.06f),
            "HAT OP" to hat(sr, 0.38f),
            "CLAP" to clap(sr),
            "TOM" to kick(sr, 230f, 130f, 0.32f, 0.1f),
            "CM7" to chord(sr, floatArrayOf(261.63f, 311.13f, 392.0f, 466.16f)),
            "ABMAJ7" to chord(sr, floatArrayOf(207.65f, 261.63f, 311.13f, 392.0f)),
            "FM9" to chord(sr, floatArrayOf(174.61f, 207.65f, 261.63f, 311.13f, 392.0f)),
            "G7SUS" to chord(sr, floatArrayOf(196.0f, 261.63f, 293.66f, 349.23f)),
            "ZAP" to zap(sr),
            "BLIP" to blip(sr),
            "SUB BASS" to bass(sr),
            "RISER" to riser(sr)
        )
        kit = kit.map { (name, data) -> name to normalize(data, 0.85f) }
        for (i in kit.indices) applyBuiltin(Thor.pads[0][i], i)
    }

    private fun normalize(d: FloatArray, target: Float): FloatArray {
        var pk = 0f
        for (x in d) if (abs(x) > pk) pk = abs(x)
        if (pk > 0f) {
            val g = target / pk
            for (i in d.indices) d[i] *= g
        }
        return d
    }

    private fun kick(sr: Int, f0: Float, f1: Float, dur: Float, drive: Float): FloatArray {
        val n = (sr * dur).toInt()
        val out = FloatArray(n)
        var ph = 0.0
        val clickLen = sr / 500
        for (i in 0 until n) {
            val t = i / sr.toFloat()
            val f = f1 + (f0 - f1) * exp(-t * 28f)
            ph += TAU * f / sr
            var s = sin(ph).toFloat() * exp(-t * (4.5f / dur))
            if (i < clickLen) s += noise() * 0.5f * (1f - i / clickLen.toFloat())
            if (drive > 0f) {
                val k = 1f + drive * 4f
                s = tanh(s * k) / tanh(k)
            }
            out[i] = s
        }
        return out
    }

    private fun snare(sr: Int): FloatArray {
        val n = (sr * 0.25f).toInt()
        val out = FloatArray(n)
        var ph = 0.0
        var prev = 0f
        var hp = 0f
        for (i in 0 until n) {
            val t = i / sr.toFloat()
            ph += TAU * 185.0 / sr
            val tone = sin(ph).toFloat() * exp(-t * 32f) * 0.6f
            val x = noise()
            hp = 0.75f * (hp + x - prev)
            prev = x
            out[i] = tone + hp * exp(-t * 17f)
        }
        return out
    }

    private fun rim(sr: Int): FloatArray {
        val n = (sr * 0.05f).toInt()
        return FloatArray(n) { i ->
            val t = i / sr.toFloat()
            val a = sin(TAU * 1700 * t).toFloat()
            val b = sin(TAU * 420 * t).toFloat()
            (0.6f * a + 0.5f * b) * exp(-t * 110f)
        }
    }

    private fun hat(sr: Int, dur: Float): FloatArray {
        val n = (sr * dur).toInt()
        val out = FloatArray(n)
        var prev = 0f
        var hp = 0f
        for (i in 0 until n) {
            val t = i / sr.toFloat()
            val x = noise()
            hp = 0.55f * (hp + x - prev)
            prev = x
            out[i] = hp * exp(-t * (5f / dur))
        }
        return out
    }

    private fun clap(sr: Int): FloatArray {
        val n = (sr * 0.3f).toInt()
        val out = FloatArray(n)
        var prev = 0f
        var hp = 0f
        var lp = 0f
        val bursts = floatArrayOf(0f, 0.011f, 0.022f)
        for (i in 0 until n) {
            val t = i / sr.toFloat()
            val x = noise()
            hp = 0.8f * (hp + x - prev)
            prev = x
            lp += 0.35f * (hp - lp)
            var env = exp(-(t - 0.03f).coerceAtLeast(0f) * 14f) * if (t > 0.03f) 0.7f else 0f
            for (b in bursts) if (t >= b && t < b + 0.01f) env = maxOf(env, exp(-(t - b) * 300f))
            out[i] = lp * env
        }
        return out
    }

    private fun chord(sr: Int, freqs: FloatArray): FloatArray {
        val n = (sr * 1.1f).toInt()
        val out = FloatArray(n)
        val phases = DoubleArray(freqs.size * 2)
        var lp = 0f
        for (i in 0 until n) {
            val t = i / sr.toFloat()
            var s = 0f
            for (k in freqs.indices) {
                for (d in 0..1) {
                    val idx = k * 2 + d
                    val det = if (d == 0) 0.997 else 1.003
                    phases[idx] += freqs[k] * det / sr
                    val ph = phases[idx]
                    s += (2.0 * (ph - floor(ph + 0.5))).toFloat()
                }
            }
            s /= freqs.size * 2f
            val cut = 0.05f + 0.25f * exp(-t * 6f)
            lp += cut * (s - lp)
            val env = (t / 0.004f).coerceAtMost(1f) * exp(-t * 2.6f)
            out[i] = lp * env
        }
        return out
    }

    private fun zap(sr: Int): FloatArray {
        val n = (sr * 0.28f).toInt()
        val out = FloatArray(n)
        var ph = 0.0
        for (i in 0 until n) {
            val t = i / sr.toFloat()
            val f = 80f + 1500f * exp(-t * 18f)
            ph += TAU * f / sr
            out[i] = sin(ph).toFloat() * exp(-t * 9f)
        }
        return out
    }

    private fun blip(sr: Int): FloatArray {
        val n = (sr * 0.12f).toInt()
        return FloatArray(n) { i ->
            val t = i / sr.toFloat()
            val sq = if (sin(TAU * 880 * t) >= 0) 1f else -1f
            sq * 0.5f * exp(-t * 30f)
        }
    }

    private fun bass(sr: Int): FloatArray {
        val n = (sr * 0.8f).toInt()
        val out = FloatArray(n)
        var ph = 0.0
        for (i in 0 until n) {
            val t = i / sr.toFloat()
            ph += TAU * 55.0 / sr
            val s = sin(ph).toFloat() + 0.3f * sin(ph * 2).toFloat()
            val env = (t / 0.003f).coerceAtMost(1f) * exp(-t * 3.2f)
            out[i] = tanh(s * 1.6f) * env
        }
        return out
    }

    private fun riser(sr: Int): FloatArray {
        val n = (sr * 2.0f).toInt()
        val out = FloatArray(n)
        var prev = 0f
        var hp = 0f
        for (i in 0 until n) {
            val t = i / sr.toFloat()
            val x = noise()
            val a = 0.95f - 0.6f * (t / 2f)
            hp = a * (hp + x - prev)
            prev = x
            val env = (t / 2f) * (t / 2f) * if (t > 1.95f) (2f - t) / 0.05f else 1f
            out[i] = hp * env
        }
        return out
    }
}

package com.merchdept.thor404

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Channel-strip processors for the mixer, in the spirit of the pro plug-ins people mix with
 * (a FabFilter-style parametric EQ, compressor and limiter). Original code; the names are ours.
 */

// ---------------------------------------------------------------- state (UI writes, audio reads)

class EqBand(var on: Boolean, var type: Int, var freq: Float, var gain: Float, var q: Float) {
    fun copyFrom(o: EqBand) { on = o.on; type = o.type; freq = o.freq; gain = o.gain; q = o.q }
}

/** Six bands: 0 low cut, 1-4 bells/shelves/notch, 5 high cut. */
class EqState {
    @Volatile var on = true
    @Volatile var version = 0
    val bands = defaults()

    fun touch() { version++ }

    fun reset() {
        val d = defaults()
        for (i in bands.indices) bands[i].copyFrom(d[i])
        on = true
        touch()
    }

    companion object {
        const val LOW_CUT = 0
        const val BELL = 1
        const val LOW_SHELF = 2
        const val HIGH_SHELF = 3
        const val NOTCH = 4
        const val HIGH_CUT = 5
        val TYPE_NAMES = arrayOf("LOW CUT", "BELL", "LOW SHELF", "HIGH SHELF", "NOTCH", "HIGH CUT")
        /** Types bands 1-4 can cycle through. */
        val MID_TYPES = intArrayOf(BELL, LOW_SHELF, HIGH_SHELF, NOTCH)

        fun defaults() = arrayOf(
            EqBand(false, LOW_CUT, 30f, 0f, 0.71f),
            EqBand(false, LOW_SHELF, 100f, 0f, 0.71f),
            EqBand(false, BELL, 400f, 0f, 1f),
            EqBand(false, BELL, 2000f, 0f, 1f),
            EqBand(false, HIGH_SHELF, 8000f, 0f, 0.71f),
            EqBand(false, HIGH_CUT, 18000f, 0f, 0.71f)
        )

        /** Magnitude in dB of one band at [f] (for drawing the curve). */
        fun bandDb(b: EqBand, f: Float, sr: Int): Float {
            if (!b.on) return 0f
            val bq = Biquad()
            design(bq, b, sr)
            val m = magDb(bq, f, sr)
            return if (b.type == LOW_CUT || b.type == HIGH_CUT) 2f * m else m
        }

        fun design(bq: Biquad, b: EqBand, sr: Int) {
            when (b.type) {
                LOW_CUT -> bq.hp(sr, b.freq, b.q)
                HIGH_CUT -> bq.lp(sr, b.freq, b.q)
                LOW_SHELF -> bq.lowShelf(sr, b.freq, b.gain)
                HIGH_SHELF -> bq.highShelf(sr, b.freq, b.gain)
                NOTCH -> notch(bq, sr, b.freq, b.q * 2f)
                else -> bq.peak(sr, b.freq, b.q, b.gain)
            }
        }

        private fun notch(bq: Biquad, sr: Int, f: Float, q: Float) {
            val w = 2.0 * PI * f.coerceIn(10f, sr * 0.45f) / sr
            val al = sin(w) / (2 * q)
            val cw = cos(w)
            val a0 = 1 + al
            bq.b0 = (1 / a0).toFloat(); bq.b1 = (-2 * cw / a0).toFloat(); bq.b2 = (1 / a0).toFloat()
            bq.a1 = (-2 * cw / a0).toFloat(); bq.a2 = ((1 - al) / a0).toFloat()
        }

        fun magDb(bq: Biquad, f: Float, sr: Int): Float {
            val w = 2.0 * PI * f / sr
            val c1 = cos(w); val s1 = sin(w); val c2 = cos(2 * w); val s2 = sin(2 * w)
            val nr = bq.b0 + bq.b1 * c1 + bq.b2 * c2
            val ni = -(bq.b1 * s1 + bq.b2 * s2)
            val dr = 1 + bq.a1 * c1 + bq.a2 * c2
            val di = -(bq.a1 * s1 + bq.a2 * s2)
            val m = (nr * nr + ni * ni) / (dr * dr + di * di).coerceAtLeast(1e-12)
            return (10.0 * log10(m.coerceAtLeast(1e-12))).toFloat()
        }
    }
}

class DynState {
    @Volatile var on = false
    @Volatile var threshold = -18f   // dB
    @Volatile var ratio = 3f         // 20 = limit
    @Volatile var attack = 10f       // ms
    @Volatile var release = 120f     // ms
    @Volatile var knee = 6f          // dB
    @Volatile var makeup = 0f        // dB
    @Volatile var auto = true        // auto makeup
    @Volatile var mix = 1f           // parallel blend
    @Volatile var style = 0

    fun applyStyle(s: Int) {
        style = s
        when (s) {
            0 -> { attack = 10f; release = 120f; knee = 6f }   // CLEAN
            1 -> { attack = 25f; release = 80f; knee = 3f }    // PUNCH: lets transients through
            2 -> { attack = 3f; release = 300f; knee = 12f }   // GLUE: slow, soft bus glue
            else -> { attack = 0.3f; release = 40f; knee = 0f } // SMASH
        }
    }

    fun reset() {
        on = false; threshold = -18f; ratio = 3f; makeup = 0f; auto = true; mix = 1f
        applyStyle(0)
    }

    companion object {
        val STYLES = arrayOf("CLEAN", "PUNCH", "GLUE", "SMASH")

        /** Static curve: output level (dB) for an input level (dB). */
        fun curve(d: DynState, x: Float): Float {
            val t = d.threshold
            val r = d.ratio
            val k = d.knee
            return when {
                2 * (x - t) < -k -> x
                k > 0f && 2 * abs(x - t) <= k -> x + (1f / r - 1f) * (x - t + k / 2f).pow(2) / (2f * k)
                else -> t + (x - t) / r
            }
        }

        fun autoGain(d: DynState): Float = (-(curve(d, 0f)) * 0.5f).coerceIn(0f, 24f)
    }
}

class LimState {
    @Volatile var on = true
    @Volatile var gain = 0f        // input drive, dB
    @Volatile var ceiling = -0.3f  // dBFS
    @Volatile var release = 60f    // ms
    @Volatile var lookahead = 1.5f // ms
    @Volatile var style = 0

    fun applyStyle(s: Int) {
        style = s
        release = when (s) { 0 -> 120f; 1 -> 50f; else -> 15f }
    }

    fun reset() { on = true; gain = 0f; ceiling = -0.3f; lookahead = 1.5f; applyStyle(0) }

    companion object { val STYLES = arrayOf("TRANSPARENT", "PUNCHY", "AGGRESSIVE") }
}

// ---------------------------------------------------------------- processors (audio thread)

class EqProc(private val sr: Int) {
    private val l = Array(6) { Biquad() }
    private val r = Array(6) { Biquad() }
    private val l2 = Array(6) { Biquad() } // second stage: cuts are 24 dB/oct
    private val r2 = Array(6) { Biquad() }
    private var seen = -1

    fun process(st: EqState, bl: FloatArray, br: FloatArray, n: Int) {
        if (!st.on) return
        if (st.version != seen) {
            seen = st.version
            for (i in 0 until 6) {
                val b = st.bands[i]
                EqState.design(l[i], b, sr)
                copy(l[i], r[i]); copy(l[i], l2[i]); copy(l[i], r2[i])
            }
        }
        for (i in 0 until 6) {
            val b = st.bands[i]
            if (!b.on) continue
            val cut = b.type == EqState.LOW_CUT || b.type == EqState.HIGH_CUT
            val fl = l[i]; val fr = r[i]
            if (cut) {
                val gl = l2[i]; val gr = r2[i]
                for (k in 0 until n) { bl[k] = gl.p(fl.p(bl[k])); br[k] = gr.p(fr.p(br[k])) }
            } else {
                for (k in 0 until n) { bl[k] = fl.p(bl[k]); br[k] = fr.p(br[k]) }
            }
        }
    }

    private fun copy(a: Biquad, b: Biquad) { b.b0 = a.b0; b.b1 = a.b1; b.b2 = a.b2; b.a1 = a.a1; b.a2 = a.a2 }
}

class DynProc(private val sr: Int) {
    private var envDb = -120f
    /** Gain reduction in dB (positive), for meters. */
    @Volatile var gr = 0f
    @Volatile var inDb = -120f

    fun process(st: DynState, bl: FloatArray, br: FloatArray, n: Int) {
        if (!st.on) {
            gr = 0f
            return
        }
        val atk = exp(-1f / (st.attack.coerceAtLeast(0.05f) * 0.001f * sr))
        val rel = exp(-1f / (st.release.coerceAtLeast(5f) * 0.001f * sr))
        val makeup = 10f.pow((if (st.auto) DynState.autoGain(st) else st.makeup) / 20f)
        val wet = st.mix
        var maxGr = 0f
        var pk = 0f
        for (k in 0 until n) {
            val a = max(abs(bl[k]), abs(br[k]))
            if (a > pk) pk = a
            val x = if (a > 1e-6f) 20f * log10(a) else -120f
            envDb = if (x > envDb) atk * envDb + (1 - atk) * x else rel * envDb + (1 - rel) * x
            val red = envDb - DynState.curve(st, envDb)
            if (red > maxGr) maxGr = red
            val g = 10f.pow(-red / 20f) * makeup
            val gg = 1f - wet + wet * g
            bl[k] *= gg
            br[k] *= gg
        }
        gr = maxGr
        inDb = if (pk > 1e-6f) 20f * log10(pk) else -120f
    }
}

/** Look-ahead brickwall limiter. */
class LimProc(private val sr: Int) {
    private val maxLa = (sr * 0.006f).toInt() + 2
    private val dl = FloatArray(maxLa)
    private val dr = FloatArray(maxLa)
    private var w = 0
    private val need = FloatArray(maxLa) // required gain history for the look-ahead window
    private var env = 1f
    @Volatile var gr = 0f
    @Volatile var outPeak = 0f

    fun process(st: LimState, bl: FloatArray, br: FloatArray, n: Int) {
        val drive = 10f.pow(st.gain / 20f)
        val ceil = 10f.pow(st.ceiling.coerceIn(-24f, 0f) / 20f)
        val la = (st.lookahead.coerceIn(0f, 5f) * 0.001f * sr).toInt().coerceIn(1, maxLa - 1)
        val rel = exp(-1f / (st.release.coerceAtLeast(1f) * 0.001f * sr))
        val atk = exp(-1f / (la / 2.5f).coerceAtLeast(1f))
        var worst = 1f
        var opk = 0f
        for (k in 0 until n) {
            val xl = bl[k] * drive
            val xr = br[k] * drive
            val a = max(abs(xl), abs(xr))
            need[w] = if (a > ceil) ceil / a else 1f
            dl[w] = xl
            dr[w] = xr
            // smallest gain needed anywhere in the look-ahead window
            var target = 1f
            var j = w
            for (c in 0..la) {
                if (need[j] < target) target = need[j]
                j = if (j == 0) maxLa - 1 else j - 1
            }
            env = if (target < env) atk * env + (1 - atk) * target else rel * env + (1 - rel) * target
            if (env < worst) worst = env
            val ri = (w - la + maxLa) % maxLa
            var yl = dl[ri] * env
            var yr = dr[ri] * env
            // safety: never over the ceiling
            if (yl > ceil) yl = ceil else if (yl < -ceil) yl = -ceil
            if (yr > ceil) yr = ceil else if (yr < -ceil) yr = -ceil
            bl[k] = yl
            br[k] = yr
            val o = max(abs(yl), abs(yr))
            if (o > opk) opk = o
            w = (w + 1) % maxLa
        }
        gr = if (worst < 1f) -20f * log10(worst) else 0f
        outPeak = opk
    }
}

/** Little helpers for the mixer screens. */
object MixMath {
    fun db(v: Float): Float = if (v > 1e-6f) 20f * log10(v) else -120f
    fun fromDb(d: Float): Float = 10f.pow(d / 20f)

    /** Fader taper: position 0..1 <-> level 0..1.2 (more travel near the top). */
    fun posOf(level: Float): Float = sqrt((level / 1.2f).coerceIn(0f, 1f))
    fun levelOf(pos: Float): Float = 1.2f * pos.coerceIn(0f, 1f).let { it * it }

    /** Log frequency axis 20 Hz .. 20 kHz <-> 0..1. */
    fun fx(f: Float): Float = (ln(f / 20f) / ln(1000f))
    fun xf(x: Float): Float = 20f * 1000f.pow(x.coerceIn(0f, 1f))

    fun hz(f: Float): String = if (f >= 1000f) String.format("%.1fk", f / 1000f) else "${f.toInt()}"

    fun ms(v: Float): String = if (v < 1f) String.format("%.2f ms", v) else if (v < 10f) String.format("%.1f ms", v) else "${v.toInt()} ms"

    fun minmax(v: Float, a: Float, b: Float) = min(b, max(a, v))
}

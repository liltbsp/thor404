package com.merchdept.thor404

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Shared info the effects need: tempo, beat position, the music bus (vocoder carrier), key. */
class FxCtx(block: Int) {
    var spb = 24000.0
    var beatPos = 0.0
    val carrier = FloatArray(block)
    var root = 0
    var scale = 0
}

/**
 * One effect. x and y are -1..1 (stick or touch pad; stick up is negative y).
 * kind INSERT: processes l/r in place and is crossfaded in and out.
 * kind SEND: writes only the wet signal into l/r; input is gated by [on] so tails ring out.
 * kind PERF: always runs (records a buffer) and handles [on] itself.
 */
abstract class Fx(val sr: Int) {
    @Volatile var readout = ""
    open val kind = INSERT
    abstract fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx)

    protected fun up(y: Float) = ((-y + 1f) / 2f).coerceIn(0f, 1f)
    protected fun xr(x: Float) = ((x + 1f) / 2f).coerceIn(0f, 1f)
    protected fun hz(f: Float) = if (f >= 1000f) String.format("%.1fk", f / 1000f) else "${f.toInt()}"
    protected fun bucket(v: Float, n: Int) = (v * n).toInt().coerceIn(0, n - 1)

    companion object {
        const val INSERT = 0
        const val SEND = 1
        const val PERF = 2
    }
}

/** RBJ biquad, transposed direct form II. */
class Biquad {
    var b0 = 1f
    var b1 = 0f
    var b2 = 0f
    var a1 = 0f
    var a2 = 0f
    private var z1 = 0f
    private var z2 = 0f

    fun p(x: Float): Float {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    private fun set(nb0: Double, nb1: Double, nb2: Double, a0: Double, na1: Double, na2: Double) {
        b0 = (nb0 / a0).toFloat()
        b1 = (nb1 / a0).toFloat()
        b2 = (nb2 / a0).toFloat()
        a1 = (na1 / a0).toFloat()
        a2 = (na2 / a0).toFloat()
    }

    private fun w(sr: Int, f: Float) = 2.0 * PI * f.coerceIn(10f, sr * 0.45f) / sr

    fun lp(sr: Int, f: Float, q: Float) {
        val w = w(sr, f); val al = sin(w) / (2 * q); val cw = cos(w)
        set((1 - cw) / 2, 1 - cw, (1 - cw) / 2, 1 + al, -2 * cw, 1 - al)
    }

    fun hp(sr: Int, f: Float, q: Float) {
        val w = w(sr, f); val al = sin(w) / (2 * q); val cw = cos(w)
        set((1 + cw) / 2, -(1 + cw), (1 + cw) / 2, 1 + al, -2 * cw, 1 - al)
    }

    fun bp(sr: Int, f: Float, q: Float) {
        val w = w(sr, f); val al = sin(w) / (2 * q); val cw = cos(w)
        set(al, 0.0, -al, 1 + al, -2 * cw, 1 - al)
    }

    fun peak(sr: Int, f: Float, q: Float, db: Float) {
        val a = 10.0.pow(db / 40.0); val w = w(sr, f); val al = sin(w) / (2 * q); val cw = cos(w)
        set(1 + al * a, -2 * cw, 1 - al * a, 1 + al / a, -2 * cw, 1 - al / a)
    }

    fun lowShelf(sr: Int, f: Float, db: Float) {
        val a = 10.0.pow(db / 40.0); val w = w(sr, f); val cw = cos(w); val al = sin(w) / 2 * sqrt(2.0); val sa = 2 * sqrt(a) * al
        set(a * ((a + 1) - (a - 1) * cw + sa), 2 * a * ((a - 1) - (a + 1) * cw), a * ((a + 1) - (a - 1) * cw - sa),
            (a + 1) + (a - 1) * cw + sa, -2 * ((a - 1) + (a + 1) * cw), (a + 1) + (a - 1) * cw - sa)
    }

    fun highShelf(sr: Int, f: Float, db: Float) {
        val a = 10.0.pow(db / 40.0); val w = w(sr, f); val cw = cos(w); val al = sin(w) / 2 * sqrt(2.0); val sa = 2 * sqrt(a) * al
        set(a * ((a + 1) + (a - 1) * cw + sa), -2 * a * ((a - 1) + (a + 1) * cw), a * ((a + 1) + (a - 1) * cw - sa),
            (a + 1) - (a - 1) * cw + sa, 2 * ((a - 1) - (a + 1) * cw), (a + 1) - (a - 1) * cw - sa)
    }
}

/** State-variable filter with smoothed coefficients. */
class Svf {
    private var low = 0f
    private var band = 0f
    private var f = 0.5f
    private var q = 1f
    private var fT = 0.5f
    private var qT = 1f
    var lp = 0f
    var hp = 0f
    var bp = 0f

    fun set(sr: Int, fc: Float, res: Float) {
        fT = 2f * sin(PI.toFloat() * min(fc, sr / 6f) / sr)
        qT = (2f * (1f - res)).coerceIn(0.08f, 1.9f)
    }

    fun p(x: Float) {
        f += (fT - f) * 0.004f
        q += (qT - q) * 0.004f
        low += f * band
        val h = x - low - q * band
        band += f * h
        if (abs(low) > 50f || low.isNaN()) { low = 0f; band = 0f }
        lp = low
        hp = h
        bp = band
    }
}

class DelayLine(size: Int) {
    val buf = FloatArray(size)
    var w = 0

    fun write(x: Float) {
        buf[w] = x
        w++
        if (w >= buf.size) w = 0
    }

    /** d samples back from the last written sample (d >= 1). */
    fun read(d: Float): Float {
        val dd = d.coerceIn(1f, (buf.size - 2).toFloat())
        var p = w - dd
        if (p < 0) p += buf.size
        val k = p.toInt()
        val fr = p - k
        val a = buf[k]
        val b = buf[if (k + 1 >= buf.size) 0 else k + 1]
        return a + (b - a) * fr
    }
}

/** Two-head delay-line pitch shifter (classic "harmonizer"). */
class PitchShift(sr: Int, ms: Float = 45f) {
    private val win = sr * ms / 1000f
    private val dl = DelayLine((win * 2 + 8).toInt())
    private var ph = 0f
    var ratio = 1f

    fun p(x: Float): Float {
        dl.write(x)
        ph += (1f - ratio) / win
        if (ph >= 1f) ph -= 1f
        if (ph < 0f) ph += 1f
        val p2 = (ph + 0.5f) % 1f
        val g1 = 1f - abs(2f * ph - 1f)
        val g2 = 1f - abs(2f * p2 - 1f)
        return dl.read(1f + ph * win) * g1 + dl.read(1f + p2 * win) * g2
    }
}

/** Stereo capture buffer for the glitch effects. */
class Ring(val size: Int) {
    val l = FloatArray(size)
    val r = FloatArray(size)
    var w = 0

    fun write(a: Float, b: Float) {
        l[w] = a
        r[w] = b
        w++
        if (w >= size) w = 0
    }

    fun at(buf: FloatArray, pos: Double): Float {
        var p = pos % size
        if (p < 0) p += size
        val k = p.toInt()
        val fr = (p - k).toFloat()
        val a = buf[k]
        return a + (buf[if (k + 1 >= size) 0 else k + 1] - a) * fr
    }
}

/** Wraps an effect for a slot: crossfades inserts, adds sends, passes perf effects through. */
class FxSlot(block: Int) {
    @Volatile var fx: Fx? = null
    private val dl = FloatArray(block)
    private val dr = FloatArray(block)
    private var w = 0f

    fun process(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val f = fx ?: return
        when (f.kind) {
            Fx.PERF -> f.run(l, r, n, x, y, on, c)
            Fx.SEND -> {
                System.arraycopy(l, 0, dl, 0, n)
                System.arraycopy(r, 0, dr, 0, n)
                f.run(dl, dr, n, x, y, on, c)
                for (i in 0 until n) {
                    l[i] += dl[i]
                    r[i] += dr[i]
                }
            }
            else -> {
                val target = if (on) 1f else 0f
                if (!on && w < 0.0005f) {
                    w = 0f
                    f.readout = "OFF"
                    return
                }
                System.arraycopy(l, 0, dl, 0, n)
                System.arraycopy(r, 0, dr, 0, n)
                f.run(dl, dr, n, x, y, true, c)
                for (i in 0 until n) {
                    w += (target - w) * 0.004f
                    var a = l[i] * (1f - w) + dl[i] * w
                    var b = r[i] * (1f - w) + dr[i] * w
                    if (a.isNaN() || b.isNaN()) { a = 0f; b = 0f }
                    l[i] = a
                    r[i] = b
                }
            }
        }
    }
}

object Key {
    @Volatile var root = 0
    @Volatile var scale = 0
}

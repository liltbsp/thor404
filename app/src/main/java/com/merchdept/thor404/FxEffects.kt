package com.merchdept.thor404

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

private const val TAU = (2.0 * PI).toFloat()

/** Small Freeverb-style stereo reverb. */
class Reverb(sr: Int) {
    var room = 0.84f
    var damp = 0.25f
    var outL = 0f
    var outR = 0f
    private val scale = sr / 44100f
    private val combL = intArrayOf(1116, 1277, 1422, 1557).map { FloatArray((it * scale).toInt()) }
    private val combR = intArrayOf(1139, 1300, 1445, 1580).map { FloatArray((it * scale).toInt()) }
    private val ciL = IntArray(4)
    private val ciR = IntArray(4)
    private val stL = FloatArray(4)
    private val stR = FloatArray(4)
    private val apL = intArrayOf(556, 441).map { FloatArray((it * scale).toInt()) }
    private val apR = intArrayOf(579, 464).map { FloatArray((it * scale).toInt()) }
    private val aiL = IntArray(2)
    private val aiR = IntArray(2)

    fun process(x: Float) {
        val inp = x * 0.15f
        var l = 0f
        var r = 0f
        for (k in 0 until 4) {
            val bl = combL[k]
            val ol = bl[ciL[k]]
            stL[k] = ol * (1f - damp) + stL[k] * damp
            bl[ciL[k]] = inp + stL[k] * room
            ciL[k] = (ciL[k] + 1) % bl.size
            l += ol
            val br = combR[k]
            val orr = br[ciR[k]]
            stR[k] = orr * (1f - damp) + stR[k] * damp
            br[ciR[k]] = inp + stR[k] * room
            ciR[k] = (ciR[k] + 1) % br.size
            r += orr
        }
        for (k in 0 until 2) {
            val bl = apL[k]
            val b1 = bl[aiL[k]]
            bl[aiL[k]] = l + b1 * 0.5f
            l = b1 - l
            aiL[k] = (aiL[k] + 1) % bl.size
            val br = apR[k]
            val b2 = br[aiR[k]]
            br[aiR[k]] = r + b2 * 0.5f
            r = b2 - r
            aiR[k] = (aiR[k] + 1) % br.size
        }
        outL = l
        outR = r
    }
}

// =================== FILTER & MODULATION ===================

class FilterDrive(sr: Int) : Fx(sr) {
    private val a = Svf()
    private val b = Svf()
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val hp = x > 0.03f
        val fc = if (x < 0f) 20000f * (120f / 20000f).pow(-x) else if (hp) 20f * (8000f / 20f).pow(x) else 20000f
        a.set(sr, fc, 0.6f); b.set(sr, fc, 0.6f)
        val d = 1f + max(0f, -y) * 7f
        val norm = 0.9f / tanh(d)
        readout = (if (hp) "HP " else "LP ") + hz(fc) + if (d > 1.1f) " DRV ${((d - 1) / 7 * 100).toInt()}" else ""
        for (i in 0 until n) {
            a.p(l[i]); b.p(r[i])
            var u = if (hp) a.hp else a.lp
            var v = if (hp) b.hp else b.lp
            if (d > 1.01f) { u = tanh(u * d) * norm; v = tanh(v * d) * norm }
            l[i] = u; r[i] = v
        }
    }
}

class SuperFilter(sr: Int) : Fx(sr) {
    private val a = Svf()
    private val b = Svf()
    private var ph = 0.0
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val base = 80f * 2f.pow(xr(x) * 8f)
        val beats = doubleArrayOf(0.0, 4.0, 2.0, 1.0, 0.5, 0.25)[bucket(up(y), 6)]
        readout = "LP ${hz(base)} " + if (beats == 0.0) "STILL" else "LFO ${if (beats >= 1) "${beats.toInt()}B" else "1/${(4 / beats).toInt()}"}"
        for (i in 0 until n) {
            if ((i and 15) == 0) {
                val m = if (beats == 0.0) 0.0 else sin(ph) * 1.6
                val fc = (base * 2.0.pow(m)).toFloat()
                a.set(sr, fc, 0.82f); b.set(sr, fc, 0.82f)
            }
            if (beats > 0) ph += 2 * PI / (c.spb * beats)
            a.p(l[i]); b.p(r[i])
            l[i] = a.lp; r[i] = b.lp
        }
    }
}

class Isolator(sr: Int) : Fx(sr) {
    private val loL = Biquad(); private val loR = Biquad(); private val hiL = Biquad(); private val hiR = Biquad()
    init { loL.lp(sr, 250f, 0.707f); loR.lp(sr, 250f, 0.707f); hiL.hp(sr, 3000f, 0.707f); hiR.hp(sr, 3000f, 0.707f) }
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val gl = if (x < 0f) 1f + x else 1f
        val gh = if (x > 0f) 1f - x else 1f
        val gm = if (y > 0f) 1f - y else 1f + (-y) * 0.6f
        readout = "LO ${(gl * 100).toInt()} MID ${(gm * 100).toInt()} HI ${(gh * 100).toInt()}"
        for (i in 0 until n) {
            val a = l[i]; val lo = loL.p(a); val hi = hiL.p(a)
            l[i] = lo * gl + (a - lo - hi) * gm + hi * gh
            val b = r[i]; val lo2 = loR.p(b); val hi2 = hiR.p(b)
            r[i] = lo2 * gl + (b - lo2 - hi2) * gm + hi2 * gh
        }
    }
}

class StepFilter(sr: Int) : Fx(sr) {
    private val a = Svf(); private val b = Svf()
    private val steps = FloatArray(16).also { val rnd = Random(404); for (i in it.indices) it[i] = rnd.nextFloat() }
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val div = doubleArrayOf(0.5, 0.25, 0.125)[bucket(up(y), 3)]
        val depth = 0.25f + xr(x) * 0.75f
        readout = "STEP 1/${(4 / div).toInt()} DEPTH ${(depth * 100).toInt()}"
        for (i in 0 until n) {
            if ((i and 31) == 0) {
                val pos = c.beatPos + i / c.spb
                val s = steps[(floor(pos / div).toInt() and 15)]
                val fc = 150f * 2f.pow(s * depth * 7f)
                a.set(sr, fc, 0.78f); b.set(sr, fc, 0.78f)
            }
            a.p(l[i]); b.p(r[i])
            l[i] = a.lp; r[i] = b.lp
        }
    }
}

class Stopper(sr: Int) : Fx(sr) {
    private var g = 1f
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val div = doubleArrayOf(1.0, 0.5, 0.25, 0.125)[bucket(xr(x), 4)]
        val depth = up(y)
        readout = "STOP 1/${(4 / div).toInt()} ${(depth * 100).toInt()}%"
        val k = 1f - exp(-1f / (0.003f * sr))
        for (i in 0 until n) {
            val pos = c.beatPos + i / c.spb
            val frac = (pos / div) % 1.0
            val target = if (frac >= 0.5) 1f - depth else 1f
            g += (target - g) * k
            l[i] *= g; r[i] *= g
        }
    }
}

class Chorus(sr: Int) : Fx(sr) {
    private val dl = DelayLine((sr * 0.05).toInt()); private val dr = DelayLine((sr * 0.05).toInt())
    private var ph = 0.0
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val rate = 0.1 + xr(x) * 3.9
        val depth = (1f + up(y) * 6f) * sr / 1000f
        val base = 12f * sr / 1000f
        readout = String.format("RATE %.1fHz DEPTH %d", rate, (up(y) * 100).toInt())
        for (i in 0 until n) {
            ph += 2 * PI * rate / sr
            val m = sin(ph).toFloat()
            val m2 = cos(ph).toFloat()
            val a = l[i]; val b = r[i]
            val wa = dl.read(base + m * depth); dl.write(a)
            val wb = dr.read(base + m2 * depth); dr.write(b)
            l[i] = (a + wa) * 0.62f; r[i] = (b + wb) * 0.62f
        }
    }
}

class Ensemble(sr: Int) : Fx(sr) {
    private val dl = DelayLine((sr * 0.03).toInt()); private val dr = DelayLine((sr * 0.03).toInt())
    private var ph = 0.0
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val mode = bucket(xr(x), 3)
        val rate = doubleArrayOf(0.5, 9.75, 0.83)[mode]
        val depthMs = floatArrayOf(1.8f, 0.3f, 2.3f)[mode]
        val baseMs = floatArrayOf(3.2f, 3.6f, 5.8f)[mode]
        val mix = 0.3f + up(y) * 0.6f
        readout = "MODE ${arrayOf("I", "I+II", "II")[mode]} MIX ${(mix * 100).toInt()}"
        for (i in 0 until n) {
            ph += rate / sr
            val tri = (2f * abs(2f * ((ph % 1.0).toFloat()) - 1f) - 1f)
            val d = depthMs * tri * sr / 1000f
            val base = baseMs * sr / 1000f
            val a = l[i]; val b = r[i]
            val mono = (a + b) * 0.5f
            val wa = dl.read(base + d); dl.write(mono)
            val wb = dr.read(base - d); dr.write(mono)
            l[i] = a * (1f - mix * 0.5f) + wa * mix
            r[i] = b * (1f - mix * 0.5f) + wb * mix
        }
    }
}

class Flanger(sr: Int) : Fx(sr) {
    private val dl = DelayLine((sr * 0.02).toInt()); private val dr = DelayLine((sr * 0.02).toInt())
    private var ph = 0.0
    private var fl = 0f; private var fr = 0f
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val rate = 0.05 + xr(x) * 2.0
        val fb = (up(y) * 1.8f - 0.9f)
        readout = String.format("RATE %.2fHz FB %+d", rate, (fb * 100).toInt())
        for (i in 0 until n) {
            ph += 2 * PI * rate / sr
            val d = (0.4f + (1f + sin(ph).toFloat()) * 2.3f) * sr / 1000f
            val d2 = (0.4f + (1f + cos(ph).toFloat()) * 2.3f) * sr / 1000f
            val a = l[i]; val b = r[i]
            fl = dl.read(d); dl.write(a + fl * fb)
            fr = dr.read(d2); dr.write(b + fr * fb)
            l[i] = (a + fl) * 0.6f; r[i] = (b + fr) * 0.6f
        }
    }
}

class Phaser(sr: Int) : Fx(sr) {
    private val xl = FloatArray(6); private val yl = FloatArray(6); private val xr2 = FloatArray(6); private val yr = FloatArray(6)
    private var ph = 0.0
    private var fbL = 0f; private var fbR = 0f
    private var coef = 0f
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val rate = 0.05 + xr(x) * 3.0
        val depth = up(y)
        readout = String.format("RATE %.2fHz DEPTH %d", rate, (depth * 100).toInt())
        for (i in 0 until n) {
            ph += 2 * PI * rate / sr
            if ((i and 7) == 0) {
                val f = 200f * 2f.pow((0.5f + 0.5f * sin(ph).toFloat()) * 3.3f)
                val t = tan(PI.toFloat() * f / sr)
                coef = (1f - t) / (1f + t)
            }
            var a = l[i] + fbL * depth * 0.7f
            var b = r[i] + fbR * depth * 0.7f
            for (k in 0 until 6) {
                val ya = -coef * a + xl[k] + coef * yl[k]; xl[k] = a; yl[k] = ya; a = ya
                val yb = -coef * b + xr2[k] + coef * yr[k]; xr2[k] = b; yr[k] = yb; b = yb
            }
            fbL = a; fbR = b
            l[i] = (l[i] + a) * 0.6f; r[i] = (r[i] + b) * 0.6f
        }
    }
}

class Wah(sr: Int) : Fx(sr) {
    private val bl = Biquad(); private val br = Biquad()
    private var env = 0f
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val auto = max(0f, -y)
        readout = "PEDAL ${(xr(x) * 100).toInt()} AUTO ${(auto * 100).toInt()}"
        for (i in 0 until n) {
            val a = abs(l[i]) + abs(r[i])
            env += (a - env) * (if (a > env) 0.01f else 0.0008f)
            if ((i and 31) == 0) {
                val pos = (xr(x) + env * auto * 3f).coerceIn(0f, 1f)
                val f = 350f * 2f.pow(pos * 2.6f)
                bl.bp(sr, f, 4f); br.bp(sr, f, 4f)
            }
            l[i] = bl.p(l[i]) * 2.2f; r[i] = br.p(r[i]) * 2.2f
        }
    }
}

class Slicer(sr: Int) : Fx(sr) {
    private val pats = intArrayOf(0xAAAA, 0xDDDD, 0xB6B6, 0xF0F0, 0x8888, 0xEEEE, 0x9249, 0xCCCC)
    private var g = 1f
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val p = bucket(xr(x), pats.size)
        val depth = 0.5f + up(y) * 0.5f
        readout = "PATTERN ${p + 1} DEPTH ${(depth * 100).toInt()}"
        val k = 1f - exp(-1f / (0.002f * sr))
        for (i in 0 until n) {
            val pos = c.beatPos + i / c.spb
            val step = (floor(pos * 4).toInt()) and 15
            val bit = (pats[p] shr (15 - step)) and 1
            g += ((if (bit == 1) 1f else 1f - depth) - g) * k
            l[i] *= g; r[i] *= g
        }
    }
}

class TremPan(sr: Int) : Fx(sr) {
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val pan = x > 0.05f
        val beats = doubleArrayOf(1.0, 0.5, 0.25, 0.125)[bucket(abs(x), 4)]
        val depth = 0.3f + up(y) * 0.7f
        readout = (if (pan) "PAN 1/" else "TREM 1/") + "${(4 / beats).toInt()} ${(depth * 100).toInt()}%"
        for (i in 0 until n) {
            val ph = ((c.beatPos + i / c.spb) / beats) * 2 * PI
            val s = sin(ph).toFloat()
            if (pan) {
                l[i] *= 1f - depth * (0.5f + 0.5f * s)
                r[i] *= 1f - depth * (0.5f - 0.5f * s)
            } else {
                val g = 1f - depth * (0.5f + 0.5f * s)
                l[i] *= g; r[i] *= g
            }
        }
    }
}

class ChromaticPS(sr: Int) : Fx(sr) {
    private val a = PitchShift(sr); private val b = PitchShift(sr)
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val semis = (x * 12f).roundToInt()
        val ratio = 2f.pow(semis / 12f)
        a.ratio = ratio; b.ratio = ratio
        val dry = max(0f, y)
        readout = "PITCH ${if (semis > 0) "+" else ""}$semis ST"
        for (i in 0 until n) {
            l[i] = a.p(l[i]) * (1f - dry) + l[i] * dry
            r[i] = b.p(r[i]) * (1f - dry) + r[i] * dry
        }
    }
}

class RingMod(sr: Int) : Fx(sr) {
    private var ph = 0.0
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val f = 30f * 2f.pow(xr(x) * 6f)
        val mix = 0.5f + up(y) * 0.5f
        readout = "FREQ ${hz(f)} MIX ${(mix * 100).toInt()}"
        for (i in 0 until n) {
            ph += 2 * PI * f / sr
            val m = sin(ph).toFloat()
            l[i] = l[i] * (1f - mix) + l[i] * m * mix
            r[i] = r[i] * (1f - mix) + r[i] * m * mix
        }
    }
}

// =================== DELAY & SPACE (sends: wet only) ===================

abstract class SendFx(sr: Int) : Fx(sr) {
    override val kind = SEND
    protected var gate = 0f
    protected fun gateStep(on: Boolean): Float {
        gate += ((if (on) 1f else 0f) - gate) * 0.002f
        return gate
    }
}

class SyncDelay(sr: Int) : SendFx(sr) {
    private val dl = DelayLine(sr * 3); private val dr = DelayLine(sr * 3)
    private var lp = 0f
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val divs = doubleArrayOf(0.25, 0.5, 0.75, 1.0, 2.0)
        val names = arrayOf("1/16", "1/8", "3/16", "1/4", "1/2")
        val k = bucket(xr(x), 5)
        val t = (c.spb * divs[k]).toFloat()
        val fb = 0.25f + up(y) * 0.6f
        readout = "${names[k]} FB ${(fb * 100).toInt()}"
        for (i in 0 until n) {
            val g = gateStep(on)
            val inp = (l[i] + r[i]) * 0.5f * g
            val yl = dl.read(t); val yr = dr.read(t)
            lp += 0.4f * (yr - lp)
            dl.write(inp + lp * fb); dr.write(yl * fb)
            l[i] = yl; r[i] = yr
        }
    }
}

class TapeEcho(sr: Int) : SendFx(sr) {
    private val d = DelayLine(sr * 2)
    private val hp = Biquad(); private val lp = Biquad()
    private var ph1 = 0.0; private var ph2 = 0.0
    init { hp.hp(sr, 120f, 0.7f); lp.lp(sr, 3200f, 0.7f) }
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val ms = 600f - xr(x) * 500f
        val fb = 0.3f + up(y) * 0.55f
        readout = "REPEAT ${ms.toInt()}ms INT ${(fb * 100).toInt()}"
        for (i in 0 until n) {
            ph1 += 2 * PI * 0.6 / sr; ph2 += 2 * PI * 6.5 / sr
            val t = ms * sr / 1000f + (sin(ph1) * 0.0008 * sr + sin(ph2) * 0.0002 * sr).toFloat()
            val g = gateStep(on)
            val e = d.read(t)
            val back = tanh(lp.p(hp.p(e)) * fb * 1.3f)
            d.write((l[i] + r[i]) * 0.5f * g + back)
            l[i] = e; r[i] = d.read(t + 0.007f * sr)
        }
    }
}

class TimeCtrlDelay(sr: Int) : SendFx(sr) {
    private val dl = DelayLine(sr * 2); private val dr = DelayLine(sr * 2)
    private var tSm = sr * 0.25f
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val target = 0.02f * sr * 50f.pow(xr(x))
        val fb = 0.2f + up(y) * 0.7f
        readout = "TIME ${(tSm * 1000 / sr).toInt()}ms FB ${(fb * 100).toInt()}"
        for (i in 0 until n) {
            tSm += (target - tSm) * 0.00008f
            val g = gateStep(on)
            val yl = dl.read(tSm); val yr = dr.read(tSm * 1.01f)
            dl.write(l[i] * g + yl * fb); dr.write(r[i] * g + yr * fb)
            l[i] = yl; r[i] = yr
        }
    }
}

class EchoSpace(sr: Int) : SendFx(sr) {
    private val d = DelayLine(sr * 4)
    private val pats = arrayOf(doubleArrayOf(0.75, 1.5), doubleArrayOf(0.5, 1.0, 1.5), doubleArrayOf(0.375, 0.75, 1.125), doubleArrayOf(0.25, 0.75, 1.25))
    private val ap1 = DelayLine((sr * 0.013).toInt()); private val ap2 = DelayLine((sr * 0.021).toInt())
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val p = pats[bucket(xr(x), 4)]
        val fb = up(y) * 0.72f
        readout = "TAPS ${p.size} FB ${(fb * 100).toInt()}"
        val last = (p.last() * c.spb).toFloat()
        for (i in 0 until n) {
            val g = gateStep(on)
            var sl = 0f; var srr = 0f
            for ((k, t) in p.withIndex()) {
                val v = d.read((t * c.spb).toFloat()) * (1f - k * 0.18f)
                if (k % 2 == 0) sl += v else srr += v
            }
            d.write((l[i] + r[i]) * 0.5f * g + d.read(last) * fb)
            val a1 = ap1.read(ap1.buf.size - 2f); ap1.write(sl + a1 * 0.5f)
            val a2 = ap2.read(ap2.buf.size - 2f); ap2.write(srr + a2 * 0.5f)
            l[i] = a1 - sl * 0.5f; r[i] = a2 - srr * 0.5f
        }
    }
}

class Afterimage(sr: Int) : SendFx(sr) {
    private val dl = DelayLine(sr * 3); private val dr = DelayLine(sr * 3)
    private var ph = 0.0
    private var dmp = 0f
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val beats = doubleArrayOf(0.25, 0.5, 0.75, 1.0)[bucket(xr(x), 4)]
        val freeze = y < -0.7f && on
        val fb = if (freeze) 1f else 0.35f + up(y) * 0.45f
        readout = (if (freeze) "HOLD " else "") + "1/${(4 / beats).toInt()} FB ${(fb * 100).toInt()}"
        val t = (c.spb * beats).toFloat()
        for (i in 0 until n) {
            ph += 2 * PI * 0.3 / sr
            val m = (sin(ph) * 0.0003 * sr).toFloat()
            val g = if (freeze) 0f else gateStep(on)
            val yl = dl.read(t + m); val yr = dr.read(t - m)
            dmp += 0.3f * (yl - dmp)
            dl.write(l[i] * g + (if (freeze) yl else dmp) * fb); dr.write(r[i] * g + yr * fb)
            l[i] = yl; r[i] = yr
        }
    }
}

class ReverbFx(sr: Int) : SendFx(sr) {
    private val rv = Reverb(sr)
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        rv.room = 0.7f + 0.27f * xr(x)
        val lvl = 0.4f + up(y) * 0.8f
        readout = "SIZE ${(xr(x) * 100).toInt()} LEVEL ${(lvl * 100).toInt()}"
        for (i in 0 until n) {
            val g = gateStep(on)
            rv.process((l[i] + r[i]) * 0.5f * g)
            l[i] = rv.outL * lvl * 1.5f; r[i] = rv.outR * lvl * 1.5f
        }
    }
}

class BigReverb(sr: Int) : SendFx(sr) {
    private val rv = Reverb(sr)
    private val pre = DelayLine((sr * 0.05).toInt())
    private val shimmer = PitchShift(sr, 60f)
    private var sh = 0f
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        rv.room = 0.85f + 0.135f * xr(x)
        rv.damp = 0.18f
        shimmer.ratio = 2f
        val shim = max(0f, x - 0.4f) * 0.5f
        val lvl = 0.4f + up(y) * 0.8f
        readout = "DECAY ${(xr(x) * 100).toInt()}" + if (shim > 0) " SHIMMER" else ""
        for (i in 0 until n) {
            val g = gateStep(on)
            val inp = pre.read(pre.buf.size - 2f)
            pre.write((l[i] + r[i]) * 0.5f * g)
            rv.process(inp + sh * shim)
            sh = shimmer.p((rv.outL + rv.outR) * 0.5f)
            l[i] = rv.outL * lvl * 1.6f; r[i] = rv.outR * lvl * 1.6f
        }
    }
}

class BigDelay(sr: Int) : SendFx(sr) {
    private val dl = DelayLine((sr * 2.6).toInt()); private val dr = DelayLine((sr * 2.6).toInt())
    private val a1 = DelayLine((sr * 0.017).toInt()); private val a2 = DelayLine((sr * 0.023).toInt())
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val t = (0.2f + xr(x) * 2.2f) * sr
        val fb = 0.3f + up(y) * 0.6f
        readout = "TIME ${(t * 1000 / sr).toInt()}ms FB ${(fb * 100).toInt()}"
        for (i in 0 until n) {
            val g = gateStep(on)
            val yl = dl.read(t); val yr = dr.read(t * 0.94f)
            val d1 = a1.read(a1.buf.size - 2f); a1.write(yl * fb + d1 * 0.4f)
            val d2 = a2.read(a2.buf.size - 2f); a2.write(yr * fb + d2 * 0.4f)
            dl.write(l[i] * g + d2); dr.write(r[i] * g + d1)
            l[i] = yl; r[i] = yr
        }
    }
}

class CloudDelay(sr: Int) : SendFx(sr) {
    private val ring = Ring(sr * 2)
    private val rnd = Random(7)
    private val gPos = DoubleArray(10); private val gLen = IntArray(10); private val gAge = IntArray(10)
    private val gRate = DoubleArray(10); private val gPan = FloatArray(10); private val gOn = BooleanArray(10)
    private var next = 0
    private val rv = Reverb(sr)
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val interval = ((0.03f + (1f - xr(x)) * 0.2f) * sr).toInt()
        val lvl = 0.4f + up(y) * 0.8f
        readout = "DENSITY ${(xr(x) * 100).toInt()} LEVEL ${(lvl * 100).toInt()}"
        rv.room = 0.9f
        for (i in 0 until n) {
            val g = gateStep(on)
            ring.write(l[i] * g, r[i] * g)
            next--
            if (next <= 0) {
                next = interval
                for (k in 0 until 10) if (!gOn[k]) {
                    gOn[k] = true
                    gLen[k] = ((0.06f + rnd.nextFloat() * 0.1f) * sr).toInt()
                    gPos[k] = ring.w - (0.05 + rnd.nextDouble() * 0.95) * sr
                    gRate[k] = if (rnd.nextInt(6) == 0) 2.0 else 0.98 + rnd.nextDouble() * 0.04
                    gAge[k] = 0
                    gPan[k] = rnd.nextFloat()
                    break
                }
            }
            var ol = 0f; var orr = 0f
            for (k in 0 until 10) {
                if (!gOn[k]) continue
                val w = sin(PI * gAge[k] / gLen[k]).toFloat()
                val v = ring.at(ring.l, gPos[k]) * w
                ol += v * (1f - gPan[k]); orr += v * gPan[k]
                gPos[k] += gRate[k]
                gAge[k]++
                if (gAge[k] >= gLen[k]) gOn[k] = false
            }
            rv.process((ol + orr) * 0.5f)
            l[i] = (ol * 0.7f + rv.outL) * lvl; r[i] = (orr * 0.7f + rv.outR) * lvl
        }
    }
}

// =================== LO-FI, SATURATION & VINYL ===================

class VinylSim1(sr: Int) : Fx(sr) {
    private val rnd = Random(303)
    private val hpL = Biquad(); private val hpR = Biquad(); private val lpL = Biquad(); private val lpR = Biquad(); private val cr = Biquad()
    private var env = 0f
    init { hpL.hp(sr, 45f, 0.7f); hpR.hp(sr, 45f, 0.7f); lpL.lp(sr, 9500f, 0.7f); lpR.lp(sr, 9500f, 0.7f); cr.bp(sr, 2200f, 1.5f) }
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val dens = xr(x) * 40f / sr
        val warm = up(y)
        readout = "CRACKLE ${(xr(x) * 100).toInt()} WARM ${(warm * 100).toInt()}"
        for (i in 0 until n) {
            var crack = if (rnd.nextFloat() < dens) (rnd.nextFloat() - 0.5f) * 0.6f else 0f
            crack = cr.p(crack) + (rnd.nextFloat() - 0.5f) * 0.004f
            var a = lpL.p(hpL.p(l[i])); var b = lpR.p(hpR.p(r[i]))
            val m = max(abs(a), abs(b))
            env += (m - env) * 0.001f
            val comp = 1f / (1f + env * warm * 2f)
            val d = 1f + warm * 1.5f
            a = tanh(a * d * comp) / d * 1.2f + crack
            b = tanh(b * d * comp) / d * 1.2f + crack
            l[i] = a; r[i] = b
        }
    }
}

class VinylSim2(sr: Int) : Fx(sr) {
    private val rnd = Random(404)
    private val lpL = Biquad(); private val lpR = Biquad(); private val hpL = Biquad(); private val hpR = Biquad()
    private val dl = DelayLine((sr * 0.01).toInt()); private val dr = DelayLine((sr * 0.01).toInt())
    private var ph = 0.0
    private var lastX = 9f
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        if (abs(x - lastX) > 0.02f) {
            val f = 12000f * (2000f / 12000f).pow(xr(x))
            lpL.lp(sr, f, 0.8f); lpR.lp(sr, f, 0.8f); hpL.hp(sr, 150f, 0.7f); hpR.hp(sr, 150f, 0.7f)
            lastX = x
        }
        val noise = up(y) * 0.02f
        readout = "LO-FI ${(xr(x) * 100).toInt()} NOISE ${(up(y) * 100).toInt()}"
        for (i in 0 until n) {
            ph += 2 * PI * 0.55 / sr
            val t = (0.004f + 0.0006f * sin(ph).toFloat()) * sr
            val a = dl.read(t); dl.write(l[i])
            val b = dr.read(t); dr.write(r[i])
            val nz = (rnd.nextFloat() - 0.5f) * noise
            l[i] = lpL.p(hpL.p(a)) + nz; r[i] = lpR.p(hpR.p(b)) + nz
        }
    }
}

class CassetteSim(sr: Int) : Fx(sr) {
    private val rnd = Random(90)
    private val dl = DelayLine((sr * 0.02).toInt()); private val dr = DelayLine((sr * 0.02).toInt())
    private val lpL = Biquad(); private val lpR = Biquad()
    private var ph1 = 0.0; private var ph2 = 0.0
    private var lastY = 9f
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val wow = xr(x)
        val age = up(y)
        if (abs(y - lastY) > 0.02f) {
            val f = 14000f * (3500f / 14000f).pow(age)
            lpL.lp(sr, f, 0.7f); lpR.lp(sr, f, 0.7f); lastY = y
        }
        readout = "WOW ${(wow * 100).toInt()} AGE ${(age * 100).toInt()}"
        val d = 1f + age * 2f
        for (i in 0 until n) {
            ph1 += 2 * PI * 0.5 / sr; ph2 += 2 * PI * 7.0 / sr
            val t = (0.008f + wow * (0.0015f * sin(ph1).toFloat() + 0.0003f * sin(ph2).toFloat())) * sr
            val a = dl.read(t); dl.write(l[i])
            val b = dr.read(t); dr.write(r[i])
            val hiss = (rnd.nextFloat() - 0.5f) * age * 0.012f
            l[i] = tanh(lpL.p(a) * d) / d * 1.1f + hiss
            r[i] = tanh(lpR.p(b) * d) / d * 1.1f + hiss
        }
    }
}

class LoFi(sr: Int) : Fx(sr) {
    private val lpL = Biquad(); private val lpR = Biquad()
    private var hl = 0f; private var hr = 0f; private var cnt = 0
    init { lpL.lp(sr, 7000f, 0.7f); lpR.lp(sr, 7000f, 0.7f) }
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val decim = 1 + (xr(x) * 15f).toInt()
        val bits = 12f - up(y) * 8f
        val lv = 2f.pow(bits)
        readout = "RATE /$decim ${bits.toInt()} BIT"
        for (i in 0 until n) {
            val a = lpL.p(l[i]); val b = lpR.p(r[i])
            if (cnt <= 0) { hl = (a * lv).roundToInt() / lv; hr = (b * lv).roundToInt() / lv; cnt = decim }
            cnt--
            l[i] = hl; r[i] = hr
        }
    }
}

class WarmSaturator(sr: Int) : Fx(sr) {
    private val loL = Biquad(); private val loR = Biquad(); private val hiL = Biquad(); private val hiR = Biquad()
    private var lastY = 9f
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val d = 1f + xr(x) * 9f
        if (abs(y - lastY) > 0.02f) {
            val t = -y * 6f
            loL.lowShelf(sr, 200f, -t); loR.lowShelf(sr, 200f, -t); hiL.highShelf(sr, 3000f, t); hiR.highShelf(sr, 3000f, t)
            lastY = y
        }
        readout = "DRIVE ${(xr(x) * 100).toInt()} TONE ${(-y * 100).toInt()}"
        val norm = 1f / tanh(d)
        for (i in 0 until n) {
            val a = hiL.p(loL.p(l[i])); val b = hiR.p(loR.p(r[i]))
            l[i] = (tanh(a * d + 0.1f) - tanh(0.1f)) * norm * 0.8f
            r[i] = (tanh(b * d + 0.1f) - tanh(0.1f)) * norm * 0.8f
        }
    }
}

class Crusher(sr: Int) : Fx(sr) {
    private var hl = 0f; private var hr = 0f; private var cnt = 0
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val bits = 2f + xr(x) * 8f
        val lv = 2f.pow(bits)
        val decim = 1 + (up(y) * 29f).toInt()
        readout = "${bits.toInt()} BIT /$decim"
        for (i in 0 until n) {
            if (cnt <= 0) { hl = (l[i] * lv).roundToInt() / lv; hr = (r[i] * lv).roundToInt() / lv; cnt = decim }
            cnt--
            l[i] = hl; r[i] = hr
        }
    }
}

class Resonator(sr: Int) : Fx(sr) {
    private val dl = DelayLine(sr / 40); private val dr = DelayLine(sr / 40)
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val f = 55f * 2f.pow(xr(x) * 4f)
        val fb = 0.6f + up(y) * 0.37f
        val t = sr / f
        readout = "PITCH ${hz(f)} RES ${(fb * 100).toInt()}"
        for (i in 0 until n) {
            val a = dl.read(t); dl.write(l[i] + a * fb)
            val b = dr.read(t); dr.write(r[i] + b * fb)
            l[i] = l[i] * 0.4f + a * (1f - fb) * 2.5f
            r[i] = r[i] * 0.4f + b * (1f - fb) * 2.5f
        }
    }
}

class HyperReso(sr: Int) : Fx(sr) {
    private val lines = Array(3) { DelayLine(sr / 30) }
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val semi = (xr(x) * 24f).roundToInt() - 12 + c.root
        val minor = Scales.STEPS[c.scale.coerceIn(0, Scales.STEPS.size - 1)].contains(3)
        val ints = intArrayOf(0, if (minor) 3 else 4, 7)
        val fb = 0.85f + up(y) * 0.13f
        readout = "ROOT ${Scales.NOTE[((semi % 12) + 12) % 12]} RES ${(fb * 100).toInt()}"
        val ts = FloatArray(3) { sr / (110f * 2f.pow((semi + ints[it]) / 12f)) }
        for (i in 0 until n) {
            val inp = (l[i] + r[i]) * 0.5f
            var s = 0f
            for (k in 0 until 3) {
                val v = lines[k].read(ts[k]); lines[k].write(inp + v * fb); s += v
            }
            val w = s * (1f - fb) * 1.6f
            l[i] = l[i] * 0.4f + w; r[i] = r[i] * 0.4f + w
        }
    }
}

class Downer(sr: Int) : Fx(sr) {
    private val a = PitchShift(sr); private val b = PitchShift(sr)
    private val fl = Svf(); private val fr = Svf()
    private var drop = 0f
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val speed = (2f + xr(x) * 22f) * n / sr
        val maxDrop = 3f + up(y) * 21f
        drop = if (on) min(maxDrop, drop + speed) else max(0f, drop - speed * 4)
        val ratio = 2f.pow(-drop / 12f)
        a.ratio = ratio; b.ratio = ratio
        val fc = 18000f * ratio * ratio
        fl.set(sr, fc, 0.3f); fr.set(sr, fc, 0.3f)
        readout = "DOWN -${drop.toInt()} ST"
        for (i in 0 until n) {
            fl.p(a.p(l[i])); fr.p(b.p(r[i]))
            l[i] = fl.lp; r[i] = fr.lp
        }
    }
}

class Wave(sr: Int) : Fx(sr) {
    private val dl = DelayLine((sr * 0.03).toInt()); private val dr = DelayLine((sr * 0.03).toInt())
    private var ph = 0.0
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val rate = 0.2 + xr(x) * 5.8
        val depth = up(y)
        readout = String.format("RATE %.1fHz DEPTH %d", rate, (depth * 100).toInt())
        for (i in 0 until n) {
            ph += 2 * PI * rate / sr
            val s = sin(ph).toFloat()
            val t = (8f + s * 6f * depth) * sr / 1000f
            val t2 = (8f - s * 6f * depth) * sr / 1000f
            val a = dl.read(t); dl.write(l[i])
            val b = dr.read(t2); dr.write(r[i])
            val am = 1f - depth * 0.3f * (0.5f + 0.5f * s)
            l[i] = a * am; r[i] = b * (1f - depth * 0.3f * (0.5f - 0.5f * s))
        }
    }
}

class Whirl(sr: Int) : Fx(sr) {
    private val dl = DelayLine((sr * 0.01).toInt()); private val dr = DelayLine((sr * 0.01).toInt())
    private val xs = FloatArray(4); private val ys = FloatArray(4)
    private var ph = 0.0
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val rate = 0.1 + xr(x) * 7.9
        val depth = up(y)
        readout = String.format("SPEED %.1fHz DEPTH %d", rate, (depth * 100).toInt())
        for (i in 0 until n) {
            ph += 2 * PI * rate / sr
            val s = sin(ph).toFloat(); val co = cos(ph).toFloat()
            val mono = (l[i] + r[i]) * 0.5f
            val t = (2f + s * 1.5f * depth) * sr / 1000f
            val v = dl.read(t); dl.write(mono)
            val f = 300f * 2f.pow((0.5f + 0.5f * co) * 2.5f)
            val tn = tan(PI.toFloat() * f / sr)
            val coef = (1f - tn) / (1f + tn)
            var a = v
            for (k in 0 until 4) { val yy = -coef * a + xs[k] + coef * ys[k]; xs[k] = a; ys[k] = yy; a = yy }
            val w = v * (1f - depth * 0.5f) + a * depth * 0.5f
            l[i] = l[i] * (1f - depth) + w * depth * (0.5f + 0.5f * co) * 1.4f
            r[i] = r[i] * (1f - depth) + w * depth * (0.5f - 0.5f * co) * 1.4f
        }
    }
}

// =================== DYNAMICS & EQ ===================

class Equalizer(sr: Int) : Fx(sr) {
    private val loL = Biquad(); private val loR = Biquad(); private val mL = Biquad(); private val mR = Biquad(); private val hL = Biquad(); private val hR = Biquad()
    private var lx = 9f; private var ly = 9f
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        if (abs(x - lx) > 0.01f || abs(y - ly) > 0.01f) {
            loL.lowShelf(sr, 150f, -x * 10f); loR.lowShelf(sr, 150f, -x * 10f)
            hL.highShelf(sr, 4000f, x * 10f); hR.highShelf(sr, 4000f, x * 10f)
            mL.peak(sr, 1000f, 0.8f, -y * 12f); mR.peak(sr, 1000f, 0.8f, -y * 12f)
            lx = x; ly = y
        }
        readout = String.format("TILT %+d MID %+d dB", (x * 10).toInt(), (-y * 12).toInt())
        for (i in 0 until n) {
            l[i] = hL.p(mL.p(loL.p(l[i]))); r[i] = hR.p(mR.p(loR.p(r[i])))
        }
    }
}

class Compressor(sr: Int) : Fx(sr) {
    private var env = 0f
    private var g = 1f
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val thrDb = -6f - xr(x) * 30f
        val thr = 10f.pow(thrDb / 20f)
        val atk = 1f - exp(-1f / ((0.02f - up(y) * 0.019f) * sr))
        val rel = 1f - exp(-1f / (0.15f * sr))
        val makeup = 1f + xr(x) * 1.5f
        readout = "THR ${thrDb.toInt()}dB ATK ${((0.02f - up(y) * 0.019f) * 1000).toInt()}ms"
        for (i in 0 until n) {
            val a = max(abs(l[i]), abs(r[i]))
            env += (a - env) * (if (a > env) atk else rel)
            if ((i and 7) == 0) g = if (env > thr) (thr * (env / thr).pow(0.25f)) / env else 1f
            l[i] *= g * makeup; r[i] *= g * makeup
        }
    }
}

// =================== PERFORMANCE & GLITCH ===================

class Looper(sr: Int) : Fx(sr) {
    override val kind = PERF
    private val ring = Ring(sr * 8)
    private var engaged = false
    private var start = 0
    private var len = 0
    private var pos = 0.0
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val beats = doubleArrayOf(0.25, 0.5, 1.0, 2.0, 4.0)[bucket(xr(x), 5)]
        val speed = if (y < 0f) 1.0 + (-y) else 1.0 - 2.0 * y
        val nl = (c.spb * beats).toInt().coerceIn(64, ring.size - 1)
        if (on) {
            if (!engaged || nl != len) {
                start = (ring.w - nl + ring.size) % ring.size
                len = nl
                pos = 0.0
                engaged = true
            }
            readout = "LOOP ${if (beats >= 1) "${beats.toInt()}B" else "1/${(4 / beats).toInt()}"} x" + String.format("%.2f", speed)
        } else {
            engaged = false
            readout = "OFF"
        }
        for (i in 0 until n) {
            if (engaged) {
                l[i] = ring.at(ring.l, start + pos); r[i] = ring.at(ring.r, start + pos)
                pos += speed
                if (pos >= len) pos -= len
                if (pos < 0) pos += len
            } else ring.write(l[i], r[i])
        }
    }
}

class Scatter(sr: Int) : Fx(sr) {
    override val kind = PERF
    private val ring = Ring(sr * 6)
    private val rnd = Random(11)
    private var engaged = false
    private var barStart = 0
    private var barLen = 0
    private var rp = 0.0
    private var dir = 1.0
    private var count = 0
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val div = if (x < 0f) 0.25 else 0.125
        val depth = 0.3f + up(y) * 0.7f
        val dlen = (c.spb * div * 4).toInt()
        if (on && !engaged) {
            barLen = (c.spb * 4).toInt().coerceAtMost(ring.size - 1)
            barStart = (ring.w - barLen + ring.size) % ring.size
            rp = 0.0; dir = 1.0; count = 0; engaged = true
        }
        if (!on) engaged = false
        readout = if (engaged) "SCATTER 1/${(1 / div).toInt()} ${(depth * 100).toInt()}%" else "OFF"
        for (i in 0 until n) {
            if (engaged) {
                count--
                if (count <= 0) {
                    count = max(64, dlen / 4)
                    if (rnd.nextFloat() < depth) {
                        rp = (rnd.nextInt(16) * barLen / 16).toDouble()
                        dir = if (rnd.nextInt(4) == 0) -1.0 else 1.0
                    }
                }
                l[i] = ring.at(ring.l, barStart + rp); r[i] = ring.at(ring.r, barStart + rp)
                rp += dir
                if (rp >= barLen) rp -= barLen
                if (rp < 0) rp += barLen
            } else ring.write(l[i], r[i])
        }
    }
}

class BackSpin(sr: Int) : Fx(sr) {
    override val kind = PERF
    private val ring = Ring(sr * 6)
    private var engaged = false
    private var rp = 0.0
    private var vel = 0.0
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val lengthS = (c.spb * (0.5 + xr(x) * 1.5)) / sr
        if (on && !engaged) {
            engaged = true
            rp = (ring.w - 1).toDouble()
            vel = -(2.0 + up(y) * 4.0)
        }
        if (!on) engaged = false
        readout = if (engaged) "SPIN ${String.format("%.1f", vel)}" else "OFF"
        val decay = exp(-1.0 / (lengthS * sr / 3.0))
        for (i in 0 until n) {
            if (engaged) {
                l[i] = ring.at(ring.l, rp) * min(1.0, abs(vel)).toFloat()
                r[i] = ring.at(ring.r, rp) * min(1.0, abs(vel)).toFloat()
                rp += vel
                vel *= decay
            } else ring.write(l[i], r[i])
        }
    }
}

class DjDelay(sr: Int) : SendFx(sr) {
    private val dl = DelayLine(sr * 3); private val dr = DelayLine(sr * 3)
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val divs = doubleArrayOf(0.125, 0.25, 0.5, 0.75, 1.0, 2.0)
        val names = arrayOf("1/32", "1/16", "1/8", "3/16", "1/4", "1/2")
        val k = bucket(xr(x), 6)
        val t = (c.spb * divs[k]).toFloat()
        val fb = up(y) * 0.95f
        readout = "${names[k]} FB ${(fb * 100).toInt()}"
        for (i in 0 until n) {
            val g = if (on) 1f else 0f
            val yl = dl.read(t); val yr = dr.read(t)
            dl.write(l[i] * g + yl * fb); dr.write(r[i] * g + yr * fb)
            l[i] = yl; r[i] = yr
        }
    }
}

class Stutter(sr: Int) : Fx(sr) {
    override val kind = PERF
    private val ring = Ring(sr * 4)
    private var stOn = false; private var stStart = 0; private var stLen = 0; private var stPos = 0
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val mag = sqrt(x * x + y * y)
        val m = if (on && mag < 0.3f) 0.5f else mag
        val frac = when { m < 0.6f -> 0.5; m < 0.85f -> 0.25; else -> 0.125 }
        if (on) {
            val len = (c.spb * frac).toInt().coerceIn(64, ring.size - 1)
            if (!stOn || len != stLen) { stStart = (ring.w - len + ring.size) % ring.size; stLen = len; stPos = 0; stOn = true }
            readout = when (frac) { 0.5 -> "1/8"; 0.25 -> "1/16"; else -> "1/32" }
        } else { stOn = false; readout = "OFF" }
        for (i in 0 until n) {
            if (stOn) {
                val k = (stStart + stPos) % ring.size
                l[i] = ring.l[k]; r[i] = ring.r[k]
                stPos++; if (stPos >= stLen) stPos = 0
            } else ring.write(l[i], r[i])
        }
    }
}

class TapeStop(sr: Int) : Fx(sr) {
    override val kind = PERF
    private val ring = Ring(sr * 4)
    private var engaged = false; private var rp = 0.0; private var rate = 1.0
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val pull = if (on) max(0.5f, max(0f, y)) else 0f
        val target = 1.0 - pull
        if (pull > 0.02f && !engaged) { engaged = true; rp = (ring.w - 1).toDouble(); rate = 1.0 }
        readout = if (engaged) "${(rate * 100).toInt()}%" else "OFF"
        for (i in 0 until n) {
            ring.write(l[i], r[i])
            if (engaged) {
                rate += (target - rate) * 0.0004
                rp += rate
                l[i] = ring.at(ring.l, rp); r[i] = ring.at(ring.r, rp)
            }
        }
        if (engaged && pull <= 0.02f && rate > 0.985) engaged = false
    }
}

class Scratch(sr: Int) : Fx(sr) {
    override val kind = PERF
    private val ring = Ring(sr * 4)
    private var frozen = false; private var rp = 0.0; private var lastAngle = 0.0; private var vel = 0.0
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val active = on && sqrt(x * x + y * y) > 0.5f
        val angle = atan2(y.toDouble(), x.toDouble())
        if (active && !frozen) { frozen = true; rp = (ring.w - 1).toDouble(); lastAngle = angle; vel = 0.0 }
        if (!active) frozen = false
        if (frozen) {
            var dA = angle - lastAngle
            if (dA > PI) dA -= 2 * PI
            if (dA < -PI) dA += 2 * PI
            lastAngle = angle
            val target = (dA / (2 * PI)) * (1.8 * sr) / n
            vel += (target - vel) * 0.5
            readout = "SCRATCH ${String.format("%+.1f", vel)}"
            for (i in 0 until n) { rp += vel; l[i] = ring.at(ring.l, rp); r[i] = ring.at(ring.r, rp) }
        } else {
            readout = "OFF"
            for (i in 0 until n) ring.write(l[i], r[i])
        }
    }
}

class DelayThrow(sr: Int) : SendFx(sr) {
    private val dl = DelayLine(sr * 2); private val dr = DelayLine(sr * 2)
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val divs = doubleArrayOf(0.25, 0.5, 0.75, 1.0, 2.0)
        val names = arrayOf("1/16", "1/8", "3/16", "1/4", "1/2")
        val k = bucket(xr(x), 5)
        val t = (c.spb * divs[k]).toFloat()
        val fb = (0.45f - 0.4f * y).coerceIn(0.1f, 0.88f)
        readout = if (on) "${names[k]} FB ${(fb * 100).toInt()}" else "TAILS"
        val send = if (on) 1f else 0f
        for (i in 0 until n) {
            val yl = dl.read(t); val yr = dr.read(t)
            dl.write(l[i] * send + yr * fb); dr.write(r[i] * send + yl * fb)
            l[i] = yl * 0.8f; r[i] = yr * 0.8f
        }
    }
}

// =================== VOCAL & INPUT ===================

class AutoPitch(sr: Int) : Fx(sr) {
    private val ps = PitchShift(sr, 30f)
    private val dec = FloatArray(1024)
    private var dw = 0
    private var acc = 0f
    private var accN = 0
    private var hop = 0
    private var ratio = 1f
    private var target = 1f
    private var note = -1
    private val dsr = sr / 4f
    private val diff = FloatArray(320)

    private fun detect(): Float {
        val wlen = 512
        val maxTau = 300
        for (tau in 1 until maxTau) {
            var s = 0f
            for (j in 0 until wlen - maxTau) {
                val a = dec[(dw - wlen + j + 2048) and 1023]
                val b = dec[(dw - wlen + j + tau + 2048) and 1023]
                val d = a - b
                s += d * d
            }
            diff[tau] = s
        }
        var run = 0f
        diff[0] = 1f
        for (tau in 1 until maxTau) {
            run += diff[tau]
            diff[tau] = if (run > 0f) diff[tau] * tau / run else 1f
        }
        for (tau in 20 until maxTau - 1) {
            if (diff[tau] < 0.15f && diff[tau] <= diff[tau + 1]) {
                val a = diff[tau - 1]; val b = diff[tau]; val cc = diff[tau + 1]
                val den = a - 2 * b + cc
                val shift = if (abs(den) > 1e-6f) 0.5f * (a - cc) / den else 0f
                return dsr / (tau + shift)
            }
        }
        return -1f
    }

    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val speed = 0.02f + xr(x) * 0.98f
        val dry = max(0f, y)
        for (i in 0 until n) {
            val m = (l[i] + r[i]) * 0.5f
            acc += m; accN++
            if (accN == 4) {
                dec[dw] = acc / 4f; dw = (dw + 1) and 1023; acc = 0f; accN = 0
                hop++
                if (hop >= 128) {
                    hop = 0
                    val f0 = detect()
                    if (f0 in 60f..1000f) {
                        val midi = 69f + 12f * (ln(f0 / 440f) / ln(2f))
                        var best = midi.roundToInt()
                        var bestD = 99f
                        for (cand in best - 2..best + 2) {
                            if (Scales.inScale(cand - 60, c.root, c.scale) && abs(cand - midi) < bestD) { bestD = abs(cand - midi); best = cand }
                        }
                        note = best
                        target = 2f.pow((best - midi) / 12f)
                    } else target = 1f
                }
            }
            ratio += (target - ratio) * speed * 0.01f
            ps.ratio = ratio
            val v = ps.p(m)
            l[i] = v * (1f - dry) + l[i] * dry
            r[i] = v * (1f - dry) + r[i] * dry
        }
        readout = (if (note >= 0) Scales.name(note - 60) else "--") + " SPEED ${(xr(x) * 100).toInt()}"
    }
}

class Vocoder(sr: Int) : Fx(sr) {
    private val bands = 16
    private val modF = Array(bands) { Biquad() }
    private val carF = Array(bands) { Biquad() }
    private val env = FloatArray(bands)
    private var lastShift = 9f
    private val atk = 1f - exp(-1f / (0.002f * sr))
    private val rel = 1f - exp(-1f / (0.03f * sr))
    private var ph = DoubleArray(3)
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val shift = 0.75f + xr(x) * 0.58f
        if (abs(shift - lastShift) > 0.02f) {
            for (k in 0 until bands) {
                val f = 120f * (7000f / 120f).pow(k / (bands - 1f))
                modF[k].bp(sr, f, 6f)
                carF[k].bp(sr, f * shift, 6f)
            }
            lastShift = shift
        }
        val dry = max(0f, y)
        var crms = 0f
        for (i in 0 until n) crms += c.carrier[i] * c.carrier[i]
        val internal = crms / n < 0.00003f
        val st = Scales.STEPS[c.scale.coerceIn(0, Scales.STEPS.size - 1)]
        val freqs = doubleArrayOf(0.0, (if (st.contains(3)) 3.0 else 4.0), 7.0).map { 130.81 * 2.0.pow((c.root + it) / 12.0) }
        readout = (if (internal) "CHORD " else "PADS ") + "FORMANT ${(shift * 100).toInt()}"
        for (i in 0 until n) {
            val m = (l[i] + r[i]) * 0.5f
            var car = if (internal) {
                var s = 0.0
                for (k in 0 until 3) { ph[k] += freqs[k] / sr; s += 2 * (ph[k] - floor(ph[k] + 0.5)) }
                (s / 3).toFloat() * 0.6f
            } else c.carrier[i] * 2f
            var out = 0f
            for (k in 0 until bands) {
                val e = abs(modF[k].p(m))
                env[k] += (e - env[k]) * (if (e > env[k]) atk else rel)
                out += carF[k].p(car) * env[k]
            }
            out *= 9f
            l[i] = out * (1f - dry) + l[i] * dry
            r[i] = out * (1f - dry) + r[i] * dry
        }
    }
}

class Harmony(sr: Int) : Fx(sr) {
    private val a = PitchShift(sr); private val b = PitchShift(sr)
    private val sets = arrayOf(intArrayOf(3, 7), intArrayOf(4, 7), intArrayOf(7), intArrayOf(12), intArrayOf(-12), intArrayOf(3), intArrayOf(4), intArrayOf(5))
    private val names = arrayOf("m3+5", "M3+5", "5TH", "OCT UP", "OCT DN", "m3", "M3", "4TH")
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val k = bucket(xr(x), sets.size)
        val s = sets[k]
        a.ratio = 2f.pow(s[0] / 12f)
        b.ratio = if (s.size > 1) 2f.pow(s[1] / 12f) else 1f
        val lvl = 0.3f + up(y) * 0.7f
        readout = "${names[k]} LEVEL ${(lvl * 100).toInt()}"
        for (i in 0 until n) {
            val m = (l[i] + r[i]) * 0.5f
            val v1 = a.p(m)
            val v2 = if (s.size > 1) b.p(m) else 0f
            l[i] += (v1 * 0.8f + v2 * 0.4f) * lvl
            r[i] += (v1 * 0.4f + v2 * 0.8f) * lvl
        }
    }
}

class GuitarAmp(sr: Int) : Fx(sr) {
    private val hp = Biquad(); private val lo = Biquad(); private val hi = Biquad(); private val cab1 = Biquad(); private val cab2 = Biquad(); private val pk = Biquad(); private val hp2 = Biquad()
    private var lastY = 9f
    init { hp.hp(sr, 90f, 0.7f); cab1.lp(sr, 4500f, 0.7f); cab2.lp(sr, 4500f, 0.7f); pk.peak(sr, 1400f, 1f, 3f); hp2.hp(sr, 100f, 0.7f) }
    override fun run(l: FloatArray, r: FloatArray, n: Int, x: Float, y: Float, on: Boolean, c: FxCtx) {
        val g = 2f + xr(x) * 58f
        if (abs(y - lastY) > 0.02f) { lo.lowShelf(sr, 200f, y * 6f); hi.highShelf(sr, 2500f, -y * 8f); lastY = y }
        readout = "DRIVE ${(xr(x) * 100).toInt()} TONE ${(-y * 100).toInt()}"
        val b0 = tanh(0.1f)
        for (i in 0 until n) {
            val m = hp.p((l[i] + r[i]) * 0.5f)
            var v = tanh(m * g + 0.1f) - b0
            v = hp2.p(pk.p(cab2.p(cab1.p(hi.p(lo.p(v))))))
            l[i] = v * 0.4f; r[i] = v * 0.4f
        }
    }
}

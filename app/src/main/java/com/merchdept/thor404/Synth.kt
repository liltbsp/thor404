package com.merchdept.thor404

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

/*
 * NOVA: a wavetable synthesizer in the spirit of modern soft-synths (two morphing wavetable
 * oscillators with unison, sub and noise, a resonant multimode filter, two envelopes, two LFOs,
 * arpeggiator, chord memory and an FX rack). Any pad can become a NOVA instrument.
 */

// ---------------------------------------------------------------- parameters

/** Parameter table: every synth setting is one float, with a range, default and display. */
object P {
    class Def(val name: String, val min: Float, val max: Float, val def: Float, val kind: Int = 0)
    const val CONT = 0
    const val INT = 1
    const val BOOL = 2
    const val TIME = 3   // 0..1 knob = 1 ms .. 8 s
    const val FREQ = 4   // 0..1 knob = 20 Hz .. 20 kHz

    val defs = ArrayList<Def>()
    private fun d(name: String, min: Float, max: Float, def: Float, kind: Int = CONT): Int {
        defs.add(Def(name, min, max, def, kind)); return defs.size - 1
    }

    val A_TABLE = d("TABLE", 0f, 11f, 0f, INT)
    val A_POS = d("POS", 0f, 1f, 0f)
    val A_OCT = d("OCT", -3f, 3f, 0f, INT)
    val A_SEMI = d("SEMI", -12f, 12f, 0f, INT)
    val A_FINE = d("FINE", -100f, 100f, 0f)
    val A_UNI = d("UNISON", 1f, 7f, 1f, INT)
    val A_DET = d("DETUNE", 0f, 1f, 0.2f)
    val A_LVL = d("LEVEL", 0f, 1f, 0.8f)
    val B_ON = d("OSC B", 0f, 1f, 0f, BOOL)
    val B_TABLE = d("TABLE", 0f, 11f, 0f, INT)
    val B_POS = d("POS", 0f, 1f, 0f)
    val B_OCT = d("OCT", -3f, 3f, 0f, INT)
    val B_SEMI = d("SEMI", -12f, 12f, 0f, INT)
    val B_FINE = d("FINE", -100f, 100f, 0f)
    val B_UNI = d("UNISON", 1f, 7f, 1f, INT)
    val B_DET = d("DETUNE", 0f, 1f, 0.2f)
    val B_LVL = d("LEVEL", 0f, 1f, 0.6f)
    val SUB = d("SUB", 0f, 1f, 0f)
    val SUB_OCT = d("SUB OCT", -2f, -1f, -1f, INT)
    val NOISE = d("NOISE", 0f, 1f, 0f)
    val F_TYPE = d("TYPE", 0f, 3f, 1f, INT)
    val CUT = d("CUTOFF", 0f, 1f, 1f, FREQ)
    val RES = d("RES", 0f, 1f, 0.1f)
    val DRIVE = d("DRIVE", 0f, 1f, 0f)
    val F_ENV = d("ENV AMT", -1f, 1f, 0f)
    val F_KEY = d("KEY TRK", 0f, 1f, 0.3f)
    val AA = d("ATTACK", 0f, 1f, 0.02f, TIME)
    val AD = d("DECAY", 0f, 1f, 0.45f, TIME)
    val AS = d("SUSTAIN", 0f, 1f, 0.8f)
    val AR = d("RELEASE", 0f, 1f, 0.35f, TIME)
    val MA = d("ATTACK", 0f, 1f, 0.02f, TIME)
    val MD = d("DECAY", 0f, 1f, 0.45f, TIME)
    val MS = d("SUSTAIN", 0f, 1f, 0f)
    val MR = d("RELEASE", 0f, 1f, 0.35f, TIME)
    val M_POS = d("> POS", -1f, 1f, 0f)
    val M_PITCH = d("> PITCH", -24f, 24f, 0f)
    val L1_RATE = d("RATE", 0f, 1f, 0.45f)
    val L1_SYNC = d("SYNC", 0f, 1f, 0f, BOOL)
    val L1_SHAPE = d("SHAPE", 0f, 4f, 0f, INT)
    val L1_DEST = d("DEST", 0f, 5f, 0f, INT)
    val L1_AMT = d("AMOUNT", 0f, 1f, 0f)
    val L2_RATE = d("RATE", 0f, 1f, 0.3f)
    val L2_SYNC = d("SYNC", 0f, 1f, 0f, BOOL)
    val L2_SHAPE = d("SHAPE", 0f, 4f, 0f, INT)
    val L2_DEST = d("DEST", 0f, 5f, 0f, INT)
    val L2_AMT = d("AMOUNT", 0f, 1f, 0f)
    val GLIDE = d("GLIDE", 0f, 1f, 0f)
    val MONO = d("MONO", 0f, 1f, 0f, BOOL)
    val ARP = d("ARP", 0f, 1f, 0f, BOOL)
    val ARP_MODE = d("MODE", 0f, 3f, 0f, INT)
    val ARP_RATE = d("RATE", 0f, 3f, 1f, INT)
    val ARP_OCT = d("OCTAVES", 1f, 3f, 1f, INT)
    val ARP_GATE = d("GATE", 0.1f, 1f, 0.6f)
    val CHORD = d("CHORD", 0f, 9f, 0f, INT)
    val FX_DRIVE = d("DISTORT", 0f, 1f, 0f)
    val FX_CHORUS = d("CHORUS", 0f, 1f, 0f)
    val FX_DELAY = d("DELAY", 0f, 1f, 0f)
    val FX_FB = d("FEEDBACK", 0f, 0.9f, 0.35f)
    val FX_REVERB = d("REVERB", 0f, 1f, 0f)
    val FX_SIZE = d("SIZE", 0f, 1f, 0.6f)
    val VOL = d("VOLUME", 0f, 1f, 0.7f)
    val PAN = d("PAN", -1f, 1f, 0f)

    val COUNT = defs.size

    val F_TYPES = arrayOf("LP 12", "LP 24", "BAND", "HIGH")
    val LFO_SHAPES = arrayOf("SINE", "TRI", "SAW", "SQUARE", "S&H")
    val LFO_DESTS = arrayOf("OFF", "WT POS", "CUTOFF", "PITCH", "AMP", "PAN")
    val ARP_MODES = arrayOf("UP", "DOWN", "UP/DN", "RANDOM")
    val ARP_RATES = arrayOf("1/8", "1/16", "1/16T", "1/32")
    val ARP_STEPS = doubleArrayOf(0.5, 0.25, 1.0 / 6.0, 0.125)
    val CHORDS = arrayOf("OFF", "MAJ", "MIN", "MAJ7", "MIN7", "SUS2", "SUS4", "POWER", "MIN9", "STACK")
    val CHORD_NOTES = arrayOf(
        intArrayOf(0), intArrayOf(0, 4, 7), intArrayOf(0, 3, 7), intArrayOf(0, 4, 7, 11), intArrayOf(0, 3, 7, 10),
        intArrayOf(0, 2, 7), intArrayOf(0, 5, 7), intArrayOf(0, 7, 12), intArrayOf(0, 3, 7, 10, 14), intArrayOf(-12, 0, 7, 12, 19)
    )
    val SYNC_DIVS = arrayOf("4 BAR", "2 BAR", "1 BAR", "1/2", "1/4", "1/8", "1/16", "1/32")
    val SYNC_BEATS = doubleArrayOf(16.0, 8.0, 4.0, 2.0, 1.0, 0.5, 0.25, 0.125)

    fun seconds(v: Float): Float = 0.001f * 8000f.pow(v.coerceIn(0f, 1f))
    fun hz(v: Float): Float = 20f * 1000f.pow(v.coerceIn(0f, 1f))
    fun lfoHz(v: Float): Float = 0.05f * 400f.pow(v.coerceIn(0f, 1f))

    fun norm(i: Int, v: Float): Float { val d = defs[i]; return ((v - d.min) / (d.max - d.min)).coerceIn(0f, 1f) }
    fun denorm(i: Int, n: Float): Float {
        val d = defs[i]
        val v = d.min + (d.max - d.min) * n.coerceIn(0f, 1f)
        return if (d.kind == INT || d.kind == BOOL) Math.round(v).toFloat() else v
    }

    fun text(i: Int, v: Float): String {
        val d = defs[i]
        return when {
            i == A_TABLE || i == B_TABLE -> Wavetables.NAMES[v.toInt().coerceIn(0, Wavetables.NAMES.size - 1)]
            i == F_TYPE -> F_TYPES[v.toInt().coerceIn(0, 3)]
            i == L1_SHAPE || i == L2_SHAPE -> LFO_SHAPES[v.toInt().coerceIn(0, 4)]
            i == L1_DEST || i == L2_DEST -> LFO_DESTS[v.toInt().coerceIn(0, 5)]
            i == ARP_MODE -> ARP_MODES[v.toInt().coerceIn(0, 3)]
            i == ARP_RATE -> ARP_RATES[v.toInt().coerceIn(0, 3)]
            i == CHORD -> CHORDS[v.toInt().coerceIn(0, CHORDS.size - 1)]
            d.kind == BOOL -> if (v > 0.5f) "ON" else "OFF"
            d.kind == TIME -> { val s = seconds(v); if (s < 1f) "${(s * 1000).toInt()} ms" else String.format("%.2f s", s) }
            d.kind == FREQ -> { val h = hz(v); if (h >= 1000f) String.format("%.1fk", h / 1000f) else "${h.toInt()} Hz" }
            i == L1_RATE || i == L2_RATE -> String.format("%.2f Hz", lfoHz(v))
            d.kind == INT -> (if (d.min < 0 && v > 0) "+" else "") + v.toInt()
            i == A_FINE || i == B_FINE -> "${v.toInt()} ct"
            i == M_PITCH -> String.format("%+.0f st", v)
            d.min < 0f -> String.format("%+.0f%%", v * 100)
            else -> "${(v * 100).toInt()}%"
        }
    }
}

class Patch(var name: String = "INIT", var cat: Int = 0) {
    val v = FloatArray(P.COUNT) { P.defs[it].def }
    operator fun get(i: Int) = v[i]
    operator fun set(i: Int, x: Float) { v[i] = x }
    fun copyFrom(o: Patch) { System.arraycopy(o.v, 0, v, 0, v.size); name = o.name; cat = o.cat }
    fun copy(): Patch = Patch(name, cat).also { it.copyFrom(this) }
}

// ---------------------------------------------------------------- wavetables

/** Band-limited (mip-mapped) wavetables, 8 morph frames each, built once in the background. */
object Wavetables {
    const val N = 2048
    const val FRAMES = 8
    const val MIPS = 11
    val NAMES = arrayOf("BASIC", "PWM", "SAW STACK", "VOWEL", "DIGITAL", "ORGAN", "FM", "GROWL", "BELL", "SYNC", "SOFT", "METAL")

    /** [table][frame][mip] -> N + 1 samples (last repeats the first, for interpolation). */
    @Volatile var tables: Array<Array<Array<FloatArray>>?> = arrayOfNulls(NAMES.size)
    @Volatile var ready = false

    @Synchronized
    fun buildAll() {
        if (ready) return
        val fft = FFT(N)
        for (t in NAMES.indices) if (tables[t] == null) tables[t] = build(t, fft)
        ready = true
    }

    fun table(t: Int): Array<Array<FloatArray>>? = tables[t.coerceIn(0, NAMES.size - 1)]

    private fun saw(x: Double) = 2.0 * (x - Math.floor(x)) - 1.0

    /** One cycle of table [t] at morph position [p] (0..1), phase x in 0..1. */
    private fun cycle(t: Int, p: Double, out: DoubleArray) {
        val tw = 2 * PI
        when (t) {
            0 -> for (i in 0 until N) { // sine > triangle > saw > square
                val x = i / N.toDouble()
                val sine = sin(tw * x)
                val triS = if (x < 0.25) 4 * x else if (x < 0.75) 2 - 4 * x else 4 * x - 4
                val sw = saw(x + 0.5)
                val sq = if (x < 0.5) 1.0 else -1.0
                out[i] = when {
                    p < 1.0 / 3 -> lerp(sine, triS, p * 3)
                    p < 2.0 / 3 -> lerp(triS, sw, (p - 1.0 / 3) * 3)
                    else -> lerp(sw, sq, (p - 2.0 / 3) * 3)
                }
            }
            1 -> { val w = 0.5 - 0.45 * p; for (i in 0 until N) { val x = i / N.toDouble(); out[i] = if (x < w) 1.0 else -1.0 } }
            2 -> for (i in 0 until N) { val x = i / N.toDouble(); out[i] = saw(x) + p * 0.6 * saw(2 * x + 0.13) + p * 0.4 * saw(3 * x + 0.31) }
            3 -> additive(out, 64) { k ->
                // vowel formants (as harmonic numbers of a ~110 Hz voice) sliding A > E > I > O > U
                val f1 = arrayOf(7.3, 3.6, 2.7, 4.5, 2.7); val f2 = arrayOf(10.5, 18.2, 20.0, 7.3, 6.4)
                val q = p * 4; val a = q.toInt().coerceIn(0, 3); val fr = q - a
                val F1 = lerp(f1[a], f1[a + 1], fr); val F2 = lerp(f2[a], f2[a + 1], fr)
                (exp(-((k - F1) / 1.6).pow(2)) + 0.7 * exp(-((k - F2) / 2.2).pow(2)) + 0.15 / k) / k.toDouble().pow(0.3)
            }
            4 -> { val rnd = java.util.Random(77); val amps = DoubleArray(129) { rnd.nextDouble().pow(2.0) }
                val count = (8 + 120 * p).toInt(); additive(out, 128) { k -> if (k <= count) amps[k] / k.toDouble().pow(0.7) else 0.0 } }
            5 -> { val bars = arrayOf(intArrayOf(1, 2, 3, 4, 6, 8), intArrayOf(8, 6, 4, 2, 1, 0), intArrayOf(8, 8, 8, 4, 4, 2), intArrayOf(4, 8, 2, 8, 2, 8))
                val q = p * 3; val a = q.toInt().coerceIn(0, 2); val fr = q - a; val harm = intArrayOf(1, 2, 3, 4, 6, 8)
                additive(out, 8) { k -> val j = harm.indexOf(k); if (j < 0) 0.0 else lerp(bars[a][j].toDouble(), bars[a + 1][j].toDouble(), fr) / 8.0 } }
            6 -> { val idx = p * 6.0; for (i in 0 until N) { val x = i / N.toDouble(); out[i] = sin(tw * x + idx * sin(tw * 2 * x)) } }
            7 -> additive(out, 128) { k -> (1.0 / k) * (0.55 + 0.45 * cos(tw * k * (0.04 + 0.3 * p))) }
            8 -> { val c = 1 + 15 * p; additive(out, 64) { k -> exp(-((k - c) / 1.8).pow(2)) + 0.25 / k } }
            9 -> { val r = 1 + 7 * p; for (i in 0 until N) { val x = i / N.toDouble(); out[i] = saw(x * r + 0.5) } }
            10 -> { val roll = 1 + 7 * p; additive(out, 48) { k -> exp(-(k - 1) / roll) } }
            else -> { val m = Math.round(2 + 9 * p).toDouble(); for (i in 0 until N) { val x = i / N.toDouble(); out[i] = sin(tw * x) * 0.6 + sin(tw * x) * sin(tw * x * m) * 0.8 } }
        }
    }

    private inline fun additive(out: DoubleArray, maxK: Int, amp: (Int) -> Double) {
        java.util.Arrays.fill(out, 0.0)
        val tw = 2 * PI
        for (k in 1..maxK) {
            val a = amp(k)
            if (abs(a) < 1e-5) continue
            for (i in 0 until N) out[i] += a * sin(tw * k * i / N)
        }
    }

    private fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t

    private fun build(t: Int, fft: FFT): Array<Array<FloatArray>> {
        val wave = DoubleArray(N)
        val re = FloatArray(N)
        val im = FloatArray(N)
        val sr = FloatArray(N)
        val si = FloatArray(N)
        return Array(FRAMES) { f ->
            cycle(t, f / (FRAMES - 1.0), wave)
            for (i in 0 until N) { re[i] = wave[i].toFloat(); im[i] = 0f }
            fft.run(re, im, false)
            re[0] = 0f; im[0] = 0f // no DC
            var peak = 0f
            val mips = Array(MIPS) { m ->
                val maxH = (N / 2) shr m
                for (i in 0 until N) {
                    val k = if (i <= N / 2) i else N - i
                    if (k <= maxH && k != 0) { sr[i] = re[i]; si[i] = im[i] } else { sr[i] = 0f; si[i] = 0f }
                }
                fft.run(sr, si, true)
                val out = FloatArray(N + 1)
                for (i in 0 until N) out[i] = sr[i] / N
                out[N] = out[0]
                if (m == 0) for (i in 0 until N) peak = max(peak, abs(out[i]))
                out
            }
            val g = if (peak > 1e-6f) 0.9f / peak else 1f
            for (m in mips) for (i in m.indices) m[i] *= g
            mips
        }
    }
}

// ---------------------------------------------------------------- engine

/** Zero-delay-feedback state-variable filter (stable at any cutoff). */
class Zdf {
    private var ic1 = 0f
    private var ic2 = 0f
    private var a1 = 1f
    private var a2 = 0f
    private var a3 = 0f
    private var k = 2f
    var low = 0f
    var band = 0f
    var high = 0f

    fun set(sr: Int, fc: Float, res: Float) {
        val g = tan(PI * fc.coerceIn(20f, sr * 0.45f) / sr).toFloat()
        k = 2f - 1.96f * res.coerceIn(0f, 1f)
        a1 = 1f / (1f + g * (g + k))
        a2 = g * a1
        a3 = g * a2
    }

    fun p(x: Float): Float {
        val v3 = x - ic2
        val v1 = a1 * ic1 + a2 * v3
        val v2 = ic2 + a2 * ic1 + a3 * v3
        ic1 = 2f * v1 - ic1
        ic2 = 2f * v2 - ic2
        if (abs(ic1) > 40f || ic1.isNaN() || abs(ic2) > 40f || ic2.isNaN()) { ic1 = 0f; ic2 = 0f }
        low = v2
        band = v1
        high = x - k * v1 - v2
        return v2
    }

    fun reset() { ic1 = 0f; ic2 = 0f }
}

private class Env {
    var stage = 0 // 0 off, 1 attack, 2 decay, 3 sustain, 4 release
    var level = 0f
    private var relFrom = 0f

    fun gate(on: Boolean) {
        if (on) stage = 1 else if (stage in 1..3) { stage = 4; relFrom = level }
    }

    /** Advance one sample. Times in seconds. */
    fun next(a: Float, d: Float, s: Float, r: Float, sr: Int): Float {
        when (stage) {
            1 -> { level += 1f / max(1f, a * sr); if (level >= 1f) { level = 1f; stage = 2 } }
            2 -> { level += (s - level) * (1f - exp(-4.6f / max(1f, d * sr))); if (abs(level - s) < 0.0005f) { level = s; stage = 3 } }
            3 -> level = s
            4 -> { level -= max(relFrom, 0.001f) / max(1f, r * sr); if (level <= 0f) { level = 0f; stage = 0 } }
        }
        return level
    }
}

private class SVoice(uni: Int) {
    var note = -1
    var vel = 0f
    var active = false
    var age = 0L
    var startDelay = 0
    var offIn = -1 // samples until auto note-off (sequencer lengths, arp gates)
    var freq = 261.63f
    var target = 261.63f
    val ph = Array(2) { DoubleArray(uni) }
    var subPh = 0.0
    val amp = Env()
    val mod = Env()
    val fl = Zdf()
    val fr = Zdf()
    val fl2 = Zdf()
    val fr2 = Zdf()
}

/** One playing NOVA instrument (one per synth pad). Only touched on the audio thread. */
class SynthInst(private val sr: Int) {
    private val MAXV = 12
    private val voices = Array(MAXV) { SVoice(7) }
    private var ageCounter = 0L
    private val rnd = java.util.Random(4)
    private var lfo1 = 0.0
    private var lfo2 = 0.0
    private var sh1 = 0f
    private var sh2 = 0f
    private var lastMono = -1
    // arpeggiator
    private val held = ArrayList<Int>()
    private var arpPos = 0.0
    private var arpIdx = 0
    private var arpDir = 1
    private var arpVel = 0.8f
    /** Arp latch: held notes keep going after release. Turning it off drops them (on the audio thread). */
    @Volatile var latch = false
        set(v) { if (field && !v) dropHeld = true; field = v }
    @Volatile private var dropHeld = false
    // fx
    private val chL = FloatArray(2048); private val chR = FloatArray(2048); private var chW = 0; private var chPh = 0.0
    private val dlL = FloatArray(sr * 2); private val dlR = FloatArray(sr * 2); private var dlW = 0
    private val verb = Reverb(sr)
    private val bufL = FloatArray(1024)
    private val bufR = FloatArray(1024)
    /** Output level for meters. */
    @Volatile var level = 0f
    var activeVoices = 0
        private set
    /** Nothing sounding and no tails: safe to skip rendering. */
    val idle: Boolean get() = held.isEmpty() && level < 1e-6f && voices.none { it.active }
    // arp notes from the sequencer release on their own: samples left per held note (-1 = until noteOff)
    private val heldLeft = IntArray(128) { -1 }

    private fun chordOf(p: Patch, note: Int): IntArray {
        val c = P.CHORD_NOTES[p[P.CHORD].toInt().coerceIn(0, P.CHORD_NOTES.size - 1)]
        return IntArray(c.size) { note + c[it] }
    }

    fun noteOn(p: Patch, note: Int, vel: Float, delay: Int, lenSamples: Int) {
        if (p[P.ARP] > 0.5f) {
            for (n in chordOf(p, note)) {
                if (n !in held) held.add(n)
                if (n in 0..127) heldLeft[n] = if (lenSamples > 0) lenSamples + delay else -1
            }
            held.sort()
            arpVel = vel
            if (held.size == chordOf(p, note).size) { arpPos = 1.0; arpIdx = -1 } // start right away
            return
        }
        for (n in chordOf(p, note)) start(p, n, vel, delay, lenSamples)
    }

    fun noteOff(p: Patch, note: Int) {
        if (p[P.ARP] > 0.5f) {
            if (!latch) for (n in chordOf(p, note)) held.remove(n)
            return
        }
        val ns = chordOf(p, note)
        for (v in voices) if (v.active && v.note in ns && v.amp.stage in 1..3) { v.amp.gate(false); v.mod.gate(false) }
    }

    fun allOff() {
        held.clear()
        for (v in voices) if (v.active) { v.amp.gate(false); v.mod.gate(false) }
    }

    fun panic() {
        held.clear()
        for (v in voices) { v.active = false; v.amp.stage = 0; v.amp.level = 0f }
    }

    private fun noteHz(n: Int) = (261.6256 * 2.0.pow((n - 60) / 12.0)).toFloat()

    private fun start(p: Patch, note: Int, vel: Float, delay: Int, lenSamples: Int) {
        val mono = p[P.MONO] > 0.5f
        var v: SVoice? = null
        if (mono) {
            v = voices[0]
            for (i in 1 until MAXV) voices[i].active = false
        } else {
            for (x in voices) if (!x.active) { v = x; break }
            if (v == null) v = voices.minByOrNull { if (it.amp.stage == 4) it.age - 1_000_000 else it.age }
        }
        val voice = v ?: return
        val legato = mono && voice.active && voice.amp.stage in 1..3
        voice.note = note
        voice.vel = vel
        voice.target = noteHz(note)
        if (!legato || p[P.GLIDE] < 0.01f) voice.freq = if (mono && lastMono >= 0 && p[P.GLIDE] > 0.01f) noteHz(lastMono) else voice.target
        lastMono = note
        voice.startDelay = delay
        voice.offIn = if (lenSamples > 0) lenSamples + delay else -1
        voice.age = ++ageCounter
        if (!voice.active || !legato) {
            for (o in 0..1) for (u in voice.ph[o].indices) voice.ph[o][u] = rnd.nextDouble()
            voice.fl.reset(); voice.fr.reset(); voice.fl2.reset(); voice.fr2.reset()
            voice.amp.level = 0f
            voice.mod.level = 0f
        }
        voice.amp.gate(true)
        voice.mod.gate(true)
        voice.active = true
    }

    private fun lfo(shape: Int, ph: Double, sh: Float): Float = when (shape) {
        0 -> sin(2 * PI * ph).toFloat()
        1 -> (1.0 - 4.0 * abs(ph - 0.5)).toFloat()
        2 -> (2.0 * ph - 1.0).toFloat()
        3 -> if (ph < 0.5) 1f else -1f
        else -> sh
    }

    /**
     * Render [n] samples of this instrument and add them (times [gain]) into l / r.
     * spb = samples per beat, beat = transport position in beats (for synced LFOs / arp).
     */
    fun render(p: Patch, l: FloatArray, r: FloatArray, n: Int, gain: Float, spb: Double) {
        if (!Wavetables.ready) return
        java.util.Arrays.fill(bufL, 0, n, 0f)
        java.util.Arrays.fill(bufR, 0, n, 0f)
        arp(p, n, spb)
        // LFOs (control rate, once per block)
        val r1 = if (p[P.L1_SYNC] > 0.5f) 1.0 / (P.SYNC_BEATS[(p[P.L1_RATE] * 7.99f).toInt()] * spb) * n else P.lfoHz(p[P.L1_RATE]).toDouble() * n / sr
        val r2 = if (p[P.L2_SYNC] > 0.5f) 1.0 / (P.SYNC_BEATS[(p[P.L2_RATE] * 7.99f).toInt()] * spb) * n else P.lfoHz(p[P.L2_RATE]).toDouble() * n / sr
        lfo1 += r1; if (lfo1 >= 1.0) { lfo1 -= Math.floor(lfo1); sh1 = rnd.nextFloat() * 2f - 1f }
        lfo2 += r2; if (lfo2 >= 1.0) { lfo2 -= Math.floor(lfo2); sh2 = rnd.nextFloat() * 2f - 1f }
        val m1 = lfo(p[P.L1_SHAPE].toInt(), lfo1, sh1) * p[P.L1_AMT]
        val m2 = lfo(p[P.L2_SHAPE].toInt(), lfo2, sh2) * p[P.L2_AMT]
        fun dest(d: Int) = (if (p[P.L1_DEST].toInt() == d) m1 else 0f) + (if (p[P.L2_DEST].toInt() == d) m2 else 0f)
        val lPos = dest(1)
        val lCut = dest(2)
        val lPitch = dest(3)
        val lAmp = dest(4)
        val lPan = dest(5)

        val aA = P.seconds(p[P.AA]); val aD = P.seconds(p[P.AD]); val aS = p[P.AS]; val aR = P.seconds(p[P.AR])
        val mA = P.seconds(p[P.MA]); val mD = P.seconds(p[P.MD]); val mS = p[P.MS]; val mR = P.seconds(p[P.MR])
        val glideCoef = if (p[P.GLIDE] < 0.01f) 1f else 1f - exp(-1f / (P.seconds(p[P.GLIDE] * 0.7f) * sr))
        val bOn = p[P.B_ON] > 0.5f
        val ftype = p[P.F_TYPE].toInt()
        val cutBase = p[P.CUT]
        val res = p[P.RES]
        val drive = 1f + p[P.DRIVE] * 6f
        var count = 0

        for (v in voices) {
            if (!v.active) continue
            count++
            // control values for this block
            val semisA = p[P.A_OCT] * 12 + p[P.A_SEMI] + p[P.A_FINE] / 100f + lPitch * 12f
            val semisB = p[P.B_OCT] * 12 + p[P.B_SEMI] + p[P.B_FINE] / 100f + lPitch * 12f
            val modLvl = v.mod.level
            val pitchMod = modLvl * p[P.M_PITCH]
            v.freq += (v.target - v.freq) * (1f - (1f - glideCoef).pow(n))
            val fA = v.freq * 2f.pow((semisA + pitchMod) / 12f)
            val fB = v.freq * 2f.pow((semisB + pitchMod) / 12f)
            val posA = (p[P.A_POS] + lPos + modLvl * p[P.M_POS]).coerceIn(0f, 1f)
            val posB = (p[P.B_POS] + lPos + modLvl * p[P.M_POS]).coerceIn(0f, 1f)
            val keyOct = (v.note - 60) / 12f
            val cutNorm = (cutBase + p[P.F_ENV] * modLvl * 0.6f + lCut * 0.4f + keyOct * p[P.F_KEY] * 0.1f).coerceIn(0f, 1f)
            val fc = P.hz(cutNorm)
            v.fl.set(sr, fc, res); v.fr.set(sr, fc, res)
            if (ftype == 1) { v.fl2.set(sr, fc, res * 0.5f); v.fr2.set(sr, fc, res * 0.5f) }

            val tA = Wavetables.table(p[P.A_TABLE].toInt())
            val tB = if (bOn) Wavetables.table(p[P.B_TABLE].toInt()) else null
            val uA = p[P.A_UNI].toInt().coerceIn(1, 7)
            val uB = p[P.B_UNI].toInt().coerceIn(1, 7)
            prep(0, fA, uA, p[P.A_DET], posA)
            if (tB != null) prep(1, fB, uB, p[P.B_DET], posB)
            val ampMod = (1f - abs(lAmp) * 0.5f + lAmp * 0.5f).coerceIn(0f, 1.5f)
            val velGain = 0.35f + 0.65f * v.vel
            val subLvl = p[P.SUB]
            val subMul = if (p[P.SUB_OCT] < -1.5f) 0.25 else 0.5
            val noise = p[P.NOISE]
            val panBase = (p[P.PAN] + lPan).coerceIn(-1f, 1f)

            var start = 0
            if (v.startDelay > 0) { start = min(v.startDelay, n); v.startDelay -= start }
            for (i in start until n) {
                if (v.offIn >= 0) { if (v.offIn == 0) { v.amp.gate(false); v.mod.gate(false) }; v.offIn-- }
                val env = v.amp.next(aA, aD, aS, aR, sr)
                v.mod.next(mA, mD, mS, mR, sr)
                if (v.amp.stage == 0) { v.active = false; break }
                var sl = 0f
                var sr2 = 0f
                if (tA != null) {
                    osc(0, tA, uA, v.ph[0])
                    sl += oL * p[P.A_LVL]; sr2 += oR * p[P.A_LVL]
                }
                if (tB != null) {
                    osc(1, tB, uB, v.ph[1])
                    sl += oL * p[P.B_LVL]; sr2 += oR * p[P.B_LVL]
                }
                if (subLvl > 0.001f) {
                    v.subPh += v.freq * subMul / sr
                    if (v.subPh >= 1.0) v.subPh -= 1.0
                    val s = sin(2 * PI * v.subPh).toFloat() * subLvl
                    sl += s; sr2 += s
                }
                if (noise > 0.001f) { sl += (rnd.nextFloat() * 2f - 1f) * noise * 0.5f; sr2 += (rnd.nextFloat() * 2f - 1f) * noise * 0.5f }
                // filter (with drive into it)
                var xl = if (drive > 1.01f) tanh(sl * drive) / sqrt(drive) * 1.6f else sl
                var xr = if (drive > 1.01f) tanh(sr2 * drive) / sqrt(drive) * 1.6f else sr2
                v.fl.p(xl); v.fr.p(xr)
                when (ftype) {
                    0 -> { xl = v.fl.low; xr = v.fr.low }
                    1 -> { xl = v.fl2.p(v.fl.low); xr = v.fr2.p(v.fr.low) }
                    2 -> { xl = v.fl.band; xr = v.fr.band }
                    else -> { xl = v.fl.high; xr = v.fr.high }
                }
                val g = env * velGain * ampMod
                bufL[i] += xl * g * (1f - max(0f, panBase))
                bufR[i] += xr * g * (1f + min(0f, panBase))
            }
        }
        activeVoices = count
        fx(p, n, spb)
        var pk = 0f
        val vol = p[P.VOL] * gain
        for (i in 0 until n) {
            val a = bufL[i] * vol
            val b = bufR[i] * vol
            l[i] += a
            r[i] += b
            val m = max(abs(a), abs(b)); if (m > pk) pk = m
        }
        level = max(pk, level * 0.9f)
    }

    // oscillator output for the current sample (stereo, unison spread)
    private var oL = 0f
    private var oR = 0f
    private val detuneShape = floatArrayOf(0f, -1f, 1f, -0.55f, 0.55f, -0.25f, 0.25f)

    // per-block oscillator setup: unison increments, mip level, morph frames
    private val inc = Array(2) { DoubleArray(7) }
    private val oMip = IntArray(2)
    private val oF0 = IntArray(2)
    private val oFf = FloatArray(2)
    private val uniPanL = FloatArray(7) { u -> 1f - max(0f, detuneShape[u] * 0.8f) }
    private val uniPanR = FloatArray(7) { u -> 1f + min(0f, detuneShape[u] * 0.8f) }

    private fun prep(o: Int, f: Float, uni: Int, det: Float, pos: Float) {
        for (u in 0 until uni) {
            val cents = if (uni == 1) 0f else detuneShape[u] * det * 45f
            inc[o][u] = f * 2.0.pow(cents / 1200.0) / sr
        }
        val maxH = sr * 0.5f / max(f, 1f)
        var mip = 0
        var lim = Wavetables.N / 2f
        while (mip < Wavetables.MIPS - 1 && lim > maxH) { lim /= 2f; mip++ }
        oMip[o] = mip
        val fp = pos * (Wavetables.FRAMES - 1)
        oF0[o] = fp.toInt().coerceIn(0, Wavetables.FRAMES - 2)
        oFf[o] = fp - oF0[o]
    }

    private fun osc(o: Int, t: Array<Array<FloatArray>>, uni: Int, ph: DoubleArray) {
        val a = t[oF0[o]][oMip[o]]
        val b = t[oF0[o] + 1][oMip[o]]
        val ff = oFf[o]
        val incs = inc[o]
        var l = 0f
        var r = 0f
        val norm = if (uni == 1) 1f else 1f / sqrt(uni.toFloat())
        for (u in 0 until uni) {
            var x = ph[u] + incs[u]
            if (x >= 1.0) x -= 1.0
            ph[u] = x
            val idx = x * Wavetables.N
            val i = idx.toInt()
            val fr = (idx - i).toFloat()
            val sa = a[i] + (a[i + 1] - a[i]) * fr
            val sb = b[i] + (b[i + 1] - b[i]) * fr
            val s = (sa + (sb - sa) * ff) * norm
            if (uni == 1) { l += s; r += s } else { l += s * uniPanL[u]; r += s * uniPanR[u] }
        }
        oL = l
        oR = r
    }

    private fun arp(p: Patch, n: Int, spb: Double) {
        if (dropHeld) { dropHeld = false; held.clear() }
        if (held.isNotEmpty() && !latch) {
            var k = held.size - 1
            while (k >= 0) {
                val h = held[k]
                if (h in 0..127 && heldLeft[h] >= 0) { heldLeft[h] -= n; if (heldLeft[h] <= 0) { heldLeft[h] = -1; held.removeAt(k) } }
                k--
            }
        }
        if (p[P.ARP] < 0.5f) { if (held.isNotEmpty()) held.clear(); return }
        if (held.isEmpty()) return
        val stepBeats = P.ARP_STEPS[p[P.ARP_RATE].toInt().coerceIn(0, 3)]
        val stepLen = stepBeats * spb
        arpPos += n / stepLen
        if (arpPos < 1.0) return
        arpPos -= Math.floor(arpPos)
        val octs = p[P.ARP_OCT].toInt().coerceIn(1, 3)
        val seq = ArrayList<Int>()
        for (o in 0 until octs) for (h in held) seq.add(h + 12 * o)
        if (seq.isEmpty()) return
        val mode = p[P.ARP_MODE].toInt()
        arpIdx = when (mode) {
            0 -> (arpIdx + 1) % seq.size
            1 -> if (arpIdx <= 0) seq.size - 1 else arpIdx - 1
            2 -> {
                var nx = arpIdx + arpDir
                if (nx >= seq.size) { arpDir = -1; nx = max(0, seq.size - 2) }
                if (nx < 0) { arpDir = 1; nx = min(1, seq.size - 1) }
                nx
            }
            else -> rnd.nextInt(seq.size)
        }
        val note = seq[arpIdx.coerceIn(0, seq.size - 1)]
        start(p, note, arpVel, 0, (stepLen * p[P.ARP_GATE]).toInt().coerceAtLeast(64))
    }

    private fun fx(p: Patch, n: Int, spb: Double) {
        val dist = p[P.FX_DRIVE]
        val cho = p[P.FX_CHORUS]
        val del = p[P.FX_DELAY]
        val rev = p[P.FX_REVERB]
        val fb = p[P.FX_FB]
        val dTime = (spb * 0.75).toInt().coerceIn(1, dlL.size - 1) // dotted 1/8
        verb.room = 0.7f + 0.28f * p[P.FX_SIZE]
        for (i in 0 until n) {
            var l = bufL[i]
            var r = bufR[i]
            if (dist > 0.01f) {
                val g = 1f + dist * 12f
                l = tanh(l * g) / (1f + dist * 2f)
                r = tanh(r * g) / (1f + dist * 2f)
            }
            if (cho > 0.01f) {
                chL[chW] = l; chR[chW] = r
                chPh += 0.6 / sr
                if (chPh >= 1.0) chPh -= 1.0
                val m = sin(2 * PI * chPh).toFloat()
                val d1 = 380f + 160f * m
                val d2 = 380f - 160f * m
                val rl = chL[((chW - d1.toInt()) + 2048) and 2047]
                val rr = chR[((chW - d2.toInt()) + 2048) and 2047]
                chW = (chW + 1) and 2047
                l += (rl - l * 0.2f) * cho
                r += (rr - r * 0.2f) * cho
            }
            if (del > 0.01f) {
                val ri = (dlW - dTime + dlL.size) % dlL.size
                val yl = dlL[ri]
                val yr = dlR[ri]
                dlL[dlW] = l + yr * fb  // ping-pong
                dlR[dlW] = r * 0.3f + yl * fb
                dlW = (dlW + 1) % dlL.size
                l += yl * del
                r += yr * del
            }
            if (rev > 0.01f) {
                verb.process((l + r) * 0.5f)
                l += verb.outL * rev
                r += verb.outR * rev
            }
            bufL[i] = l
            bufR[i] = r
        }
    }
}

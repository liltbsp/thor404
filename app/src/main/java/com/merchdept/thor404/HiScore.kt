package com.merchdept.thor404

import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * HI-SCORE: the video-game lead synth + sampler. It runs inside the NOVA instrument (P.ENGINE = 1),
 * so a HI-SCORE pad plays from pads, the piano roll and the sequencer and saves with the project.
 * This object holds what the engine needs besides the parameters: the 4-bit chip wavetables,
 * CHORD LOCK, the 50-sound starter pack (made on the Thor, no downloads) and the presets.
 */
object HiScore {
    // ---------------------------------------------------------------- chip wavetables

    /** Four 32-step, 4-bit tables (0..15) that SHAPE morphs through: sine-ish, bell, "voice", square-saw. */
    private val TABLES = arrayOf(
        intArrayOf(8, 9, 11, 12, 13, 14, 15, 15, 15, 15, 15, 14, 13, 12, 11, 9, 8, 6, 4, 3, 2, 1, 0, 0, 0, 0, 0, 1, 2, 3, 4, 6),
        intArrayOf(8, 13, 15, 13, 8, 4, 5, 9, 12, 10, 6, 4, 6, 10, 11, 8, 8, 5, 4, 6, 10, 11, 9, 5, 3, 6, 10, 11, 7, 2, 0, 3),
        intArrayOf(8, 11, 14, 15, 14, 12, 9, 7, 8, 10, 12, 12, 10, 7, 4, 3, 4, 6, 7, 6, 4, 2, 1, 1, 2, 4, 5, 4, 3, 2, 3, 5),
        intArrayOf(15, 15, 15, 15, 14, 14, 13, 13, 12, 12, 11, 11, 10, 10, 9, 9, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7)
    )

    /** One sample of the morphing 4-bit table at phase x (0..1). */
    fun table(shape: Float, x: Double): Float {
        val q = shape.coerceIn(0f, 1f) * 3f
        val a = q.toInt().coerceIn(0, 2)
        val fr = q - a
        val i = (x * 32).toInt().coerceIn(0, 31)
        val v = TABLES[a][i] + (TABLES[a + 1][i] - TABLES[a][i]) * fr
        return (Math.round(v) / 7.5f - 1f) * 0.85f
    }

    // ---------------------------------------------------------------- chord lock

    private val WHITE = intArrayOf(0, 0, 1, 1, 2, 3, 3, 4, 4, 5, 5, 6)

    /** Which of the 8 slots a key plays (white keys from C4 = slot 1; black keys play the white key below). */
    fun slotOf(note: Int): Int = Math.floorMod(whiteRel(note), 8)

    private fun whiteRel(note: Int): Int = (Math.floorDiv(note, 12) * 7 + WHITE[Math.floorMod(note, 12)]) - 35

    fun slotNotes(p: Patch, s: Int): IntArray {
        val out = ArrayList<Int>()
        for (k in 0 until P.CL_N) { val n = p[P.slot(s, k)].toInt(); if (n in 0..127) out.add(n) }
        return out.toIntArray()
    }

    fun lockChord(p: Patch, note: Int): IntArray {
        val rel = whiteRel(note)
        val s = Math.floorMod(rel, 8)
        val shift = Math.floorDiv(rel, 8) * 12
        val notes = slotNotes(p, s)
        if (notes.isEmpty()) return intArrayOf(note)
        return IntArray(notes.size) { (notes[it] + shift).coerceIn(0, 127) }
    }

    private val NOTE = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    fun noteName(n: Int) = NOTE[Math.floorMod(n, 12)]

    /** A readable chord name for a set of notes (lowest note as root). */
    fun chordName(notes: IntArray): String {
        if (notes.isEmpty()) return "—"
        val s = notes.sorted()
        val root = s[0]
        val iv = s.map { Math.floorMod(it - root, 12) }.toSet()
        val q = when {
            iv.containsAll(listOf(4, 7, 11, 2)) -> "maj9"
            iv.containsAll(listOf(3, 7, 10, 5)) -> "m11"
            iv.containsAll(listOf(3, 7, 10, 2)) -> "m9"
            iv.containsAll(listOf(4, 7, 11)) -> "maj7"
            iv.containsAll(listOf(3, 7, 10)) -> "m7"
            iv.containsAll(listOf(4, 7, 10)) -> "7"
            iv.containsAll(listOf(4, 7, 9)) -> "6"
            iv.containsAll(listOf(3, 7)) -> "m"
            iv.containsAll(listOf(4, 7)) -> ""
            iv.containsAll(listOf(5, 7)) -> "sus"
            iv.containsAll(listOf(2, 7)) -> "sus2"
            iv.contains(7) -> "5"
            else -> ""
        }
        return noteName(root) + q
    }

    /** Quick progressions: name, roman numerals, 8 chords (as MIDI notes). */
    class Prog(val name: String, val roman: String, val chords: Array<IntArray>)

    private fun ch(vararg n: Int) = n
    val PROGS = arrayOf(
        Prog("SAD BOY", "i VI III VII", arrayOf(ch(57, 60, 64, 67, 71), ch(53, 57, 60, 64), ch(48, 55, 60, 64), ch(55, 59, 62, 64),
            ch(50, 53, 57, 60, 67), ch(52, 55, 59, 62), ch(53, 57, 60, 64, 67), ch(55, 60, 62, 67))),
        Prog("PLUGG", "i iv VI v", arrayOf(ch(56, 59, 63, 66, 70), ch(49, 52, 56, 59, 63), ch(52, 56, 59, 63), ch(51, 54, 58, 61),
            ch(56, 59, 63, 68), ch(49, 52, 56, 61), ch(52, 56, 59, 64, 66), ch(51, 55, 58, 61))),
        Prog("JRPG TOWN", "I V vi IV", arrayOf(ch(60, 64, 67, 71), ch(55, 59, 62, 67), ch(57, 60, 64, 69), ch(53, 57, 60, 65),
            ch(62, 65, 69, 72), ch(64, 67, 71, 74), ch(53, 57, 60, 64), ch(55, 59, 62, 65))),
        Prog("BOSS", "i bII i V", arrayOf(ch(52, 55, 59, 64), ch(53, 57, 60, 65), ch(52, 55, 59, 64), ch(59, 63, 66, 71),
            ch(52, 55, 59, 62), ch(48, 52, 55, 59), ch(57, 60, 64, 67), ch(59, 62, 66, 69))),
        Prog("DREAM", "IVmaj7 iii7 ii7 I", arrayOf(ch(53, 57, 60, 64), ch(52, 55, 59, 62), ch(50, 53, 57, 60), ch(48, 52, 55, 59, 62),
            ch(57, 60, 64, 67), ch(55, 59, 62, 66), ch(53, 57, 60, 64, 67), ch(55, 59, 62, 64, 69))),
        Prog("VICTORY", "IV V iii vi", arrayOf(ch(53, 57, 60, 65), ch(55, 59, 62, 67), ch(52, 55, 59, 64), ch(57, 60, 64, 69),
            ch(50, 53, 57, 62), ch(55, 59, 62, 65), ch(48, 52, 55, 60), ch(55, 60, 62, 67)))
    )

    fun applyProg(p: Patch, pr: Prog) {
        for (s in 0 until 8) for (k in 0 until P.CL_N) p[P.slot(s, k)] = (pr.chords[s].getOrNull(k) ?: -1).toFloat()
    }

    // ---------------------------------------------------------------- the starter pack (50 sounds)

    val PACK_CATS = arrayOf("BELL", "CHIP", "VOX", "PLUCK", "STAB", "FX")
    class Snd(val name: String, val cat: Int)
    val PACK = arrayOf(
        // BELL (10)
        Snd("GLASS BELL", 0), Snd("MUSIC BOX", 0), Snd("CRYSTAL", 0), Snd("TOY PIANO", 0), Snd("KALIMBA", 0),
        Snd("VIBES", 0), Snd("MARIMBA", 0), Snd("CELESTA", 0), Snd("STEEL DRUM", 0), Snd("TEMPLE BELL", 0),
        // CHIP (10)
        Snd("COIN", 1), Snd("JUMP", 1), Snd("POWER UP", 1), Snd("1-UP", 1), Snd("LASER", 1),
        Snd("MENU BLIP", 1), Snd("HIT", 1), Snd("WARP", 1), Snd("GAME OVER", 1), Snd("PIPE", 1),
        // VOX (8)
        Snd("VOX AH", 2), Snd("VOX OH", 2), Snd("VOX EE", 2), Snd("VOX OO", 2), Snd("CHOIR AH", 2),
        Snd("BREATH", 2), Snd("VOX HEY", 2), Snd("ROBO VOX", 2),
        // PLUCK (8)
        Snd("NYLON", 3), Snd("HARP", 3), Snd("KOTO", 3), Snd("E-PIANO", 3), Snd("CLAV", 3),
        Snd("PIZZ", 3), Snd("SITAR-ISH", 3), Snd("PLUCK SAW", 3),
        // STAB (8)
        Snd("SUPERSAW", 4), Snd("ORGAN", 4), Snd("BRASS", 4), Snd("STRINGS", 4), Snd("PWM STAB", 4),
        Snd("SINE PAD", 4), Snd("PLUGG BELL", 4), Snd("DREAM PAD", 4),
        // FX (6)
        Snd("SPARKLE", 5), Snd("WHOOSH", 5), Snd("RISER", 5), Snd("SUB DROP", 5), Snd("TAPE STOP", 5), Snd("REV CYMBAL", 5)
    )
    const val PACK_DIR = "HI-SCORE STARTER PACK"

    private val cache = arrayOfNulls<Sample>(PACK.size)

    /** Sample-layer reference: 0 none, 1..50 pack, 51+ a pad's sample. Safe to call from the audio thread. */
    fun sample(ref: Int): Sample? = when {
        ref <= 0 -> null
        ref <= PACK.size -> cache[ref - 1] ?: run { ensure(ref - 1); cache[ref - 1] }
        else -> {
            val k = ref - PACK.size - 1
            Thor.pads.getOrNull(k / Thor.PADS)?.getOrNull(k % Thor.PADS)?.sample
        }
    }

    fun sampleName(ref: Int): String = when {
        ref <= 0 -> "EMPTY"
        ref <= PACK.size -> PACK[ref - 1].name
        else -> {
            val k = ref - PACK.size - 1
            val pad = Thor.pads.getOrNull(k / Thor.PADS)?.getOrNull(k % Thor.PADS)
            if (pad == null) "PAD" else "PAD ${pad.label} · ${pad.name}"
        }
    }

    fun padRef(bank: Int, pad: Int): Int = PACK.size + 1 + bank * Thor.PADS + pad

    /** Build every pack sound in the background (the audio thread never has to wait long). */
    @Volatile var built = false
    fun buildAll() {
        if (built) return
        for (i in PACK.indices) ensure(i)
        built = true
    }

    @Synchronized private fun ensure(i: Int) {
        if (cache[i] == null) cache[i] = Sample(make(i, 48000), 48000)
    }

    /** Write the pack into Packs as WAV files (once) so it shows up in the browser for any pad. */
    fun exportPack(root: File) {
        val dir = File(root, PACK_DIR)
        if (File(dir, "50 REV CYMBAL.wav").isFile) return
        dir.mkdirs()
        for ((i, s) in PACK.withIndex()) {
            ensure(i)
            val f = File(dir, "${(i + 1).toString().padStart(2, '0')} ${s.name}.wav")
            Storage.writeWav(f, cache[i]!!.data, 48000)
        }
    }

    // ---- synthesis helpers (all deterministic)
    private const val C4 = 261.6256
    private fun env(t: Double, a: Double, d: Double) = if (t < a) t / a else exp(-(t - a) / d)
    private fun norm(x: FloatArray, peak: Float = 0.89f): FloatArray {
        var m = 1e-6f
        for (v in x) m = max(m, abs(v))
        val g = peak / m
        for (i in x.indices) x[i] *= g
        // 3 ms fade out so nothing clicks
        val fade = min(x.size, 144)
        for (k in 0 until fade) x[x.size - 1 - k] *= k / fade.toFloat()
        return x
    }

    private fun buf(sec: Double, sr: Int) = FloatArray((sec * sr).toInt())

    /** Additive partials (ratio, amp, decay seconds). */
    private fun partials(sec: Double, sr: Int, f0: Double, a: Double, vararg p: Triple<Double, Double, Double>): FloatArray {
        val o = buf(sec, sr)
        for (i in o.indices) {
            val t = i / sr.toDouble()
            var s = 0.0
            for ((r, amp, d) in p) s += amp * sin(2 * PI * f0 * r * t) * env(t, a, d)
            o[i] = s.toFloat()
        }
        return o
    }

    private fun fm(sec: Double, sr: Int, f0: Double, ratio: Double, index: Double, a: Double, d: Double, idxDecay: Double): FloatArray {
        val o = buf(sec, sr)
        for (i in o.indices) {
            val t = i / sr.toDouble()
            val ix = index * exp(-t / idxDecay)
            o[i] = (sin(2 * PI * f0 * t + ix * sin(2 * PI * f0 * ratio * t)) * env(t, a, d)).toFloat()
        }
        return o
    }

    /** Karplus-Strong string. */
    private fun string(sec: Double, sr: Int, f0: Double, bright: Double, damp: Double, seed: Long): FloatArray {
        val o = buf(sec, sr)
        val n = (sr / f0).toInt().coerceAtLeast(2)
        val rnd = java.util.Random(seed)
        val line = FloatArray(n) { (rnd.nextFloat() * 2f - 1f) }
        // brightness: pre-filter the burst
        var lp = 0f
        for (i in line.indices) { lp += (line[i] - lp) * bright.toFloat(); line[i] = lp }
        var idx = 0
        for (i in o.indices) {
            val a = line[idx]
            val b = line[(idx + 1) % n]
            val y = ((a + b) * 0.5f * damp).toFloat()
            line[idx] = y
            o[i] = a
            idx = (idx + 1) % n
        }
        return o
    }

    private fun saw(x: Double) = 2.0 * (x - floor(x)) - 1.0
    private fun sq(x: Double, d: Double = 0.5) = if (x - floor(x) < d) 1.0 else -1.0

    /** Vowel-ish formant voice on a saw source. */
    private fun vowel(sec: Double, sr: Int, f0: Double, f1: Double, f2: Double, f3: Double, a: Double, rel: Double, vib: Double = 0.0): FloatArray {
        val o = buf(sec, sr)
        val b1 = Zdf(); val b2 = Zdf(); val b3 = Zdf()
        b1.set(sr, f1.toFloat(), 0.86f); b2.set(sr, f2.toFloat(), 0.88f); b3.set(sr, f3.toFloat(), 0.9f)
        var ph = 0.0
        for (i in o.indices) {
            val t = i / sr.toDouble()
            val f = f0 * (1 + vib * sin(2 * PI * 5.2 * t) * min(1.0, t / 0.3))
            ph += f / sr
            val src = saw(ph).toFloat()
            b1.p(src); b2.p(src); b3.p(src)
            val e = min(1.0, t / a) * (if (t > sec - rel) max(0.0, (sec - t) / rel) else 1.0)
            o[i] = ((b1.band * 1.0f + b2.band * 0.7f + b3.band * 0.35f) * e).toFloat()
        }
        return o
    }

    private fun noise(sec: Double, sr: Int, seed: Long, shape: (Double) -> Double, cutFrom: Double, cutTo: Double, res: Float = 0.3f, band: Boolean = false): FloatArray {
        val o = buf(sec, sr)
        val rnd = java.util.Random(seed)
        val f = Zdf()
        for (i in o.indices) {
            val t = i / sr.toDouble()
            val k = t / sec
            f.set(sr, (cutFrom * (cutTo / cutFrom).pow(k)).toFloat(), res)
            f.p(rnd.nextFloat() * 2f - 1f)
            o[i] = ((if (band) f.band else f.low) * shape(k)).toFloat()
        }
        return o
    }

    private fun chipTone(sec: Double, sr: Int, freqAt: (Double) -> Double, duty: Double, decay: Double): FloatArray {
        val o = buf(sec, sr)
        var ph = 0.0
        for (i in o.indices) {
            val t = i / sr.toDouble()
            ph += freqAt(t) / sr
            o[i] = (sq(ph, duty) * 0.6 * (if (decay > 0) exp(-t / decay) else 1.0) * min(1.0, (sec - t) / 0.02)).toFloat()
        }
        return o
    }

    private fun stack(sec: Double, sr: Int, f0: Double, ratios: DoubleArray, a: Double, d: Double, wave: (Double) -> Double, detune: Double = 0.0, lpHz: Double = 0.0): FloatArray {
        val o = buf(sec, sr)
        val ph = DoubleArray(ratios.size * 3)
        val f = Zdf()
        if (lpHz > 0) f.set(sr, lpHz.toFloat(), 0.15f)
        for (i in o.indices) {
            val t = i / sr.toDouble()
            var s = 0.0
            var k = 0
            for (r in ratios) for (u in -1..1) {
                ph[k] += f0 * r * (1 + u * detune) / sr
                s += wave(ph[k]) / (ratios.size * 2.0)
                k++
            }
            val e = env(t, a, d) * min(1.0, (sec - t) / 0.05)
            val y = (s * e).toFloat()
            o[i] = if (lpHz > 0) f.p(y) else y
        }
        return o
    }

    private fun make(i: Int, sr: Int): FloatArray {
        val f = C4
        val x: FloatArray = when (i) {
            // ---- BELL
            0 -> fm(2.2, sr, f, 3.5, 3.0, 0.002, 0.9, 0.35)
            1 -> partials(1.8, sr, f * 2, 0.001, Triple(1.0, 1.0, 0.7), Triple(2.0, 0.4, 0.35), Triple(5.4, 0.25, 0.12), Triple(8.9, 0.1, 0.05))
            2 -> fm(2.4, sr, f * 2, 7.0, 2.2, 0.003, 1.2, 0.5).also { b -> val s2 = fm(2.4, sr, f * 2.005, 3.0, 1.0, 0.003, 1.0, 0.6); for (k in b.indices) b[k] += s2[k] * 0.6f }
            3 -> partials(1.2, sr, f, 0.001, Triple(1.0, 1.0, 0.45), Triple(3.9, 0.5, 0.12), Triple(9.2, 0.2, 0.04))
            4 -> partials(1.4, sr, f, 0.002, Triple(1.0, 1.0, 0.55), Triple(5.8, 0.35, 0.09), Triple(15.4, 0.12, 0.03))
            5 -> partials(2.0, sr, f, 0.004, Triple(1.0, 1.0, 1.1), Triple(4.0, 0.3, 0.5), Triple(10.0, 0.08, 0.15)).also { b -> for (k in b.indices) b[k] *= (1f + 0.25f * sin(2 * PI * 5.5 * k / sr).toFloat()) }
            6 -> partials(1.0, sr, f, 0.001, Triple(1.0, 1.0, 0.32), Triple(4.0, 0.5, 0.08), Triple(9.9, 0.2, 0.02))
            7 -> partials(1.6, sr, f * 2, 0.001, Triple(1.0, 1.0, 0.6), Triple(2.76, 0.4, 0.3), Triple(5.4, 0.2, 0.12))
            8 -> partials(1.4, sr, f, 0.003, Triple(1.0, 1.0, 0.6), Triple(2.0, 0.6, 0.4), Triple(3.0, 0.3, 0.25), Triple(4.15, 0.25, 0.15))
            9 -> fm(3.0, sr, f / 2, 1.41, 4.0, 0.002, 1.8, 0.9)
            // ---- CHIP
            10 -> chipTone(0.45, sr, { t -> if (t < 0.07) 988.0 else 1319.0 }, 0.5, 0.25)
            11 -> chipTone(0.35, sr, { t -> 300.0 * 2.0.pow(t * 6) }, 0.25, 0.0)
            12 -> chipTone(0.9, sr, { t -> 260.0 * 2.0.pow(floor(t * 24) / 8.0) }, 0.25, 0.0)
            13 -> chipTone(0.8, sr, { t -> doubleArrayOf(659.0, 784.0, 1319.0, 1047.0, 1175.0, 1568.0)[min(5, (t / 0.12).toInt())] }, 0.5, 0.0)
            14 -> chipTone(0.4, sr, { t -> 1800.0 * exp(-t * 9) + 120 }, 0.125, 0.15)
            15 -> chipTone(0.12, sr, { _ -> 1568.0 }, 0.25, 0.04)
            16 -> noise(0.25, sr, 16, { k -> exp(-k * 6) }, 3000.0, 400.0).also { b -> val c = chipTone(0.25, sr, { t -> 220 * exp(-t * 6) + 50 }, 0.5, 0.08); for (k in b.indices) b[k] = b[k] * 2f + c[k] }
            17 -> chipTone(1.0, sr, { t -> 200.0 + 900 * abs(sin(2 * PI * 3 * t)) * (1 - t) }, 0.5, 0.0)
            18 -> chipTone(1.8, sr, { t -> doubleArrayOf(523.0, 494.0, 466.0, 440.0, 392.0, 262.0)[min(5, (t / 0.25).toInt())] }, 0.5, 0.0)
            19 -> chipTone(0.7, sr, { t -> 600.0 * 2.0.pow(-t * 5) + 80 }, 0.5, 0.0)
            // ---- VOX (formants, C4)
            20 -> vowel(1.4, sr, f, 730.0, 1090.0, 2440.0, 0.05, 0.25, 0.012)
            21 -> vowel(1.4, sr, f, 570.0, 840.0, 2410.0, 0.05, 0.25, 0.012)
            22 -> vowel(1.4, sr, f, 300.0, 2300.0, 3000.0, 0.05, 0.25, 0.012)
            23 -> vowel(1.4, sr, f, 320.0, 870.0, 2250.0, 0.05, 0.25, 0.012)
            24 -> vowel(2.2, sr, f, 730.0, 1090.0, 2440.0, 0.35, 0.6, 0.02).also { b ->
                val b2 = vowel(2.2, sr, f * 1.006, 730.0, 1090.0, 2440.0, 0.4, 0.6, 0.02)
                val b3 = vowel(2.2, sr, f * 0.994, 730.0, 1090.0, 2440.0, 0.45, 0.6, 0.02)
                for (k in b.indices) b[k] += b2[k] + b3[k] }
            25 -> noise(0.9, sr, 25, { k -> sin(PI * k).pow(1.5) }, 900.0, 1600.0, 0.6f, band = true)
            26 -> vowel(0.35, sr, f * 1.2, 700.0, 1800.0, 2600.0, 0.01, 0.12, 0.0).also { b ->
                val n = noise(0.35, sr, 26, { k -> exp(-k * 18) }, 2500.0, 2500.0, 0.5f, true); for (k in b.indices) b[k] += n[k] * 1.5f }
            27 -> vowel(1.2, sr, f, 600.0, 1400.0, 2500.0, 0.02, 0.2, 0.0).also { b -> for (k in b.indices) if ((k / (sr / 40)) % 2 == 0) b[k] *= 0.35f }
            // ---- PLUCK
            28 -> string(2.0, sr, f, 0.5, 0.996, 28)
            29 -> string(2.4, sr, f, 0.8, 0.998, 29)
            30 -> string(1.6, sr, f, 0.9, 0.994, 30).also { b -> for (k in b.indices) b[k] = tanh(b[k] * 1.5f) }
            31 -> fm(1.8, sr, f, 14.0, 1.4, 0.002, 0.8, 0.06).also { b -> val s2 = partials(1.8, sr, f, 0.002, Triple(1.0, 0.8, 0.9)); for (k in b.indices) b[k] = b[k] * 0.5f + s2[k] }
            32 -> string(0.8, sr, f, 1.0, 0.99, 32).also { b -> val fl = Zdf(); fl.set(sr, 2500f, 0.6f); for (k in b.indices) { fl.p(b[k]); b[k] = fl.band * 2f } }
            33 -> string(0.6, sr, f, 0.6, 0.985, 33)
            34 -> string(2.2, sr, f, 1.0, 0.997, 34).also { b -> for (k in b.indices) b[k] = (b[k] + 0.3f * b[k] * b[k] * b[k] * 8f) * 0.6f }
            35 -> stack(0.6, sr, f, doubleArrayOf(1.0), 0.002, 0.18, ::saw, 0.004, 3500.0)
            // ---- STAB
            36 -> stack(1.0, sr, f, doubleArrayOf(1.0, 2.0), 0.005, 0.45, ::saw, 0.012)
            37 -> partials(1.0, sr, f, 0.01, Triple(1.0, 1.0, 5.0), Triple(2.0, 0.7, 5.0), Triple(3.0, 0.5, 5.0), Triple(4.0, 0.4, 5.0), Triple(6.0, 0.25, 5.0), Triple(8.0, 0.2, 5.0))
            38 -> stack(0.8, sr, f, doubleArrayOf(1.0), 0.03, 0.4, ::saw, 0.003, 2200.0)
            39 -> stack(1.6, sr, f, doubleArrayOf(1.0, 2.0), 0.15, 0.9, ::saw, 0.008, 3000.0)
            40 -> stack(0.9, sr, f, doubleArrayOf(1.0), 0.005, 0.4, { x -> sq(x, 0.3 + 0.15 * sin(x * 0.05)) }, 0.006, 4000.0)
            41 -> partials(2.4, sr, f, 0.25, Triple(1.0, 1.0, 3.0), Triple(2.0, 0.3, 2.0), Triple(3.0, 0.12, 1.5))
            42 -> fm(1.6, sr, f, 2.0, 1.6, 0.004, 0.7, 0.4).also { b -> val s2 = stack(1.6, sr, f, doubleArrayOf(1.0), 0.01, 0.6, { x -> sin(2 * PI * x) }); for (k in b.indices) b[k] += s2[k] }
            43 -> stack(2.6, sr, f, doubleArrayOf(1.0, 1.5, 2.0), 0.5, 1.6, { x -> sin(2 * PI * x) + 0.3 * saw(x) }, 0.006, 2500.0)
            // ---- FX
            44 -> { val b = buf(1.6, sr); val rnd = java.util.Random(44)
                var t0 = 0; while (t0 < b.size - sr / 4) { val fq = 1500.0 + rnd.nextInt(5) * 600; val len = sr / 5
                    for (k in 0 until len) b[t0 + k] += (sin(2 * PI * fq * k / sr) * exp(-k / (sr * 0.05))).toFloat() * 0.5f
                    t0 += sr / 12 + rnd.nextInt(sr / 10) }
                b }
            45 -> noise(1.2, sr, 45, { k -> sin(PI * k).pow(2) }, 300.0, 6000.0, 0.5f, true)
            46 -> noise(2.0, sr, 46, { k -> k * k }, 200.0, 8000.0, 0.6f, true).also { b -> val c = chipTone(2.0, sr, { t -> 200.0 * 2.0.pow(t * 1.5) }, 0.5, 0.0); for (k in b.indices) b[k] += c[k] * 0.3f * (k / b.size.toFloat()) }
            47 -> { val b = buf(1.4, sr); var ph = 0.0; for (k in b.indices) { val t = k / sr.toDouble(); ph += (110.0 * exp(-t * 2.2) + 30) / sr; b[k] = (sin(2 * PI * ph) * min(1.0, (1.4 - t) / 0.2)).toFloat() }; b }
            48 -> { val src = stack(1.2, sr, f, doubleArrayOf(1.0, 2.0), 0.005, 5.0, ::saw, 0.01, 3000.0); val b = buf(1.2, sr); var pos = 0.0
                for (k in b.indices) { val t = k / sr.toDouble(); val i0 = pos.toInt(); if (i0 >= src.size - 1) break; b[k] = src[i0]; pos += max(0.0, 1.0 - (t / 1.0)) }; b }
            else -> noise(1.6, sr, 49, { k -> k.pow(3) * (if (k > 0.97) (1 - k) / 0.03 else 1.0) }, 6000.0, 9000.0, 0.2f).also { b -> val hp = Zdf(); hp.set(sr, 5000f, 0.2f); for (k in b.indices) { hp.p(b[k]); b[k] = hp.high } }
        }
        return norm(x)
    }

    // ---------------------------------------------------------------- presets

    val CATS = arrayOf("LEAD", "PLUGG", "ARP", "BELL", "PAD", "BASS", "CHIP", "FX")

    private fun hs(name: String, cat: Int, vararg kv: Pair<Int, Float>): Patch {
        val x = Patch(name, 20 + cat)
        x[P.ENGINE] = 1f
        x[P.CUT] = 0.92f
        x[P.RES] = 0.1f
        x[P.F_KEY] = 0f
        for ((k, v) in kv) x[k] = v
        return x
    }

    /** Patch category for HI-SCORE presets is 20 + index into CATS (NOVA uses 0..8). */
    fun catOf(p: Patch): Int = (p.cat - 20).coerceIn(0, CATS.size - 1)

    val PRESETS: List<Patch> by lazy {
        with(P) {
            listOf(
                // LEAD
                hs("CRYSTAL ARP", 2, CHIP_A to 0f, SHAPE_A to 0.35f, B_ON to 1f, CHIP_B to 4f, SHAPE_B to 0.4f, B_OCT to 1f, B_LVL to 0.4f, S_A to 3f, S_A_LVL to 0.35f, S_A_PITCH to 12f,
                    ARP to 1f, WF to 1f, WF_RING to 3f, ARP_MODE to 2f, ARP_RATE to 1f, ARP_OCT to 2f, CL to 1f, AD to 0.6f, AS to 0.5f, AR to 0.55f, FX_CHORUS to 0.3f, FX_DELAY to 0.25f, FX_REVERB to 0.35f, VOL to 0.55f),
                hs("DOLPHIN LEAD", 0, CHIP_A to 1f, SHAPE_A to 0.2f, B_ON to 1f, CHIP_B to 0f, SHAPE_B to 0.6f, B_OCT to 1f, B_LVL to 0.25f, VIB to 0.55f, VIB_RATE to 0.5f, GLIDE to 0.3f, MONO to 1f,
                    AA to 0.15f, AR to 0.5f, FX_CHORUS to 0.35f, FX_DELAY to 0.3f, FX_REVERB to 0.35f, VOL to 0.6f),
                hs("8-BIT HERO", 0, CHIP_A to 0f, SHAPE_A to 0.35f, B_ON to 1f, CHIP_B to 0f, SHAPE_B to 0f, B_FINE to 9f, B_LVL to 0.5f, VIB to 0.35f, MONO to 1f, GLIDE to 0.15f, AR to 0.3f, FX_DELAY to 0.25f, VOL to 0.5f),
                hs("CHRONO", 0, CHIP_A to 4f, SHAPE_A to 0.65f, A_UNI to 3f, A_DET to 0.25f, VIB to 0.3f, S_A to 8f, S_A_LVL to 0.25f, AA to 0.1f, AR to 0.6f, FX_CHORUS to 0.4f, FX_REVERB to 0.45f, VOL to 0.6f),
                hs("PULSE SCREAM", 0, CHIP_A to 0f, SHAPE_A to 0.05f, A_UNI to 5f, A_DET to 0.35f, CRUSH to 0.3f, MONO to 1f, GLIDE to 0.25f, FX_DRIVE to 0.3f, FX_DELAY to 0.3f, VOL to 0.45f),
                hs("RAGE LEAD", 0, CHIP_A to 2f, SHAPE_A to 0.3f, A_UNI to 7f, A_DET to 0.45f, B_ON to 1f, CHIP_B to 0f, SHAPE_B to 0.3f, B_OCT to 1f, B_LVL to 0.35f, FX_DRIVE to 0.35f, FX_REVERB to 0.3f, AR to 0.45f, VOL to 0.4f),
                // PLUGG
                hs("PLUGG BELLS", 1, CHIP_A to 4f, SHAPE_A to 0.35f, S_A to 43f, S_A_LVL to 0.6f, AD to 0.7f, AS to 0.2f, AR to 0.6f, CL to 1f, FX_CHORUS to 0.3f, FX_REVERB to 0.5f, FX_SIZE to 0.8f, VOL to 0.55f),
                hs("PLUGG CHORDS", 1, CHIP_A to 1f, SHAPE_A to 0.6f, B_ON to 1f, CHIP_B to 4f, SHAPE_B to 0f, B_LVL to 0.5f, S_A to 42f, S_A_LVL to 0.3f, CL to 1f, AA to 0.05f, AD to 0.75f, AS to 0.4f, AR to 0.65f, FX_CHORUS to 0.45f, FX_REVERB to 0.45f, VOL to 0.5f),
                hs("SAD MARIMBA", 1, CHIP_A to 1f, SHAPE_A to 0.8f, A_LVL to 0.3f, S_A to 7f, S_A_LVL to 0.8f, CL to 1f, AD to 0.6f, AS to 0f, AR to 0.6f, FX_REVERB to 0.4f, VOL to 0.6f),
                hs("VOX CLOUD", 1, A_LVL to 0.2f, CHIP_A to 4f, S_A to 25f, S_A_LVL to 0.8f, S_B to 21f, S_B_LVL to 0.4f, S_B_PITCH to 12f, CL to 1f, AA to 0.4f, AR to 0.7f, FX_CHORUS to 0.5f, FX_REVERB to 0.6f, FX_SIZE to 0.9f, VOL to 0.5f),
                hs("KALIMBA DREAM", 1, CHIP_A to 1f, A_LVL to 0.25f, S_A to 5f, S_A_LVL to 0.8f, ARP to 1f, WF to 1f, WF_RING to 4f, ARP_RATE to 1f, ARP_MODE to 0f, CL to 1f, AR to 0.6f, FX_DELAY to 0.3f, FX_REVERB to 0.45f, VOL to 0.55f),
                // ARP
                hs("WATERFALL", 2, CHIP_A to 4f, SHAPE_A to 0.2f, S_A to 1f, S_A_LVL to 0.4f, S_A_PITCH to 12f, ARP to 1f, WF to 1f, WF_RING to 4f, ARP_MODE to 2f, ARP_OCT to 2f, CL to 1f, AD to 0.65f, AS to 0.3f, AR to 0.6f, FX_REVERB to 0.5f, VOL to 0.5f),
                hs("COIN CASCADE", 2, CHIP_A to 0f, SHAPE_A to 1f, ARP to 1f, WF to 1f, WF_RING to 2f, ARP_RATE to 3f, ARP_OCT to 3f, ARP_MODE to 0f, AD to 0.5f, AS to 0f, AR to 0.4f, FX_DELAY to 0.3f, VOL to 0.45f),
                hs("SWING ARP", 2, CHIP_A to 0f, SHAPE_A to 0.3f, B_ON to 1f, CHIP_B to 1f, B_OCT to -1f, B_LVL to 0.4f, ARP to 1f, ARP_SWING to 0.2f, ARP_RATE to 1f, ARP_GATE to 0.4f, ARP_OCT to 2f, CL to 1f, FX_DELAY to 0.25f, VOL to 0.5f),
                hs("CRYSTAL RAIN", 2, CHIP_A to 4f, SHAPE_A to 0.35f, S_A to 3f, S_A_LVL to 0.5f, S_A_PITCH to 12f, ARP to 1f, WF to 1f, WF_RING to 4f, ARP_MODE to 3f, ARP_RATE to 1f, ARP_OCT to 3f, CL to 1f, AR to 0.65f, FX_REVERB to 0.6f, FX_SIZE to 0.85f, VOL to 0.45f),
                hs("TOWN THEME", 2, CHIP_A to 0f, SHAPE_A to 1f, B_ON to 1f, CHIP_B to 1f, B_OCT to -1f, B_LVL to 0.6f, ARP to 1f, ARP_MODE to 0f, ARP_RATE to 1f, ARP_GATE to 0.5f, CL to 1f, VOL to 0.5f),
                // BELL
                hs("GLASS KEYS", 3, CHIP_A to 4f, SHAPE_A to 0.35f, A_LVL to 0.4f, S_A to 1f, S_A_LVL to 0.7f, AD to 0.7f, AS to 0.1f, AR to 0.65f, FX_CHORUS to 0.25f, FX_REVERB to 0.4f, VOL to 0.55f),
                hs("MUSIC BOX", 3, CHIP_A to 1f, A_LVL to 0.2f, S_A to 2f, S_A_LVL to 0.9f, S_A_PITCH to 12f, AD to 0.7f, AS to 0f, AR to 0.6f, FX_REVERB to 0.4f, VOL to 0.6f),
                hs("CELESTA", 3, A_LVL to 0.1f, S_A to 8f, S_A_LVL to 0.9f, AR to 0.6f, FX_CHORUS to 0.2f, FX_REVERB to 0.45f, VOL to 0.6f),
                hs("TEMPLE", 3, A_LVL to 0.15f, CHIP_A to 4f, S_A to 10f, S_A_LVL to 0.9f, S_A_PITCH to -12f, AR to 0.8f, FX_REVERB to 0.6f, FX_SIZE to 0.95f, VOL to 0.55f),
                hs("STEEL PAN", 3, CHIP_A to 4f, SHAPE_A to 0.4f, A_LVL to 0.3f, S_A to 9f, S_A_LVL to 0.8f, AR to 0.5f, FX_REVERB to 0.3f, VOL to 0.6f),
                // PAD
                hs("SAVE ROOM", 4, CHIP_A to 1f, SHAPE_A to 1f, A_UNI to 5f, A_DET to 0.3f, B_ON to 1f, CHIP_B to 4f, SHAPE_B to 0f, B_LVL to 0.4f, S_A to 44f, S_A_LVL to 0.4f, CL to 1f, AA to 0.6f, AR to 0.75f, FX_CHORUS to 0.5f, FX_REVERB to 0.6f, FX_SIZE to 0.9f, VOL to 0.45f),
                hs("CHOIR SAVE", 4, A_LVL to 0.15f, S_A to 25f, S_A_LVL to 0.9f, CL to 1f, AA to 0.5f, AR to 0.75f, FX_CHORUS to 0.4f, FX_REVERB to 0.6f, VOL to 0.5f),
                hs("DREAM PAD", 4, A_LVL to 0.2f, CHIP_A to 4f, A_UNI to 3f, S_A to 44f, S_A_LVL to 0.8f, CL to 1f, AA to 0.55f, AR to 0.8f, FX_REVERB to 0.65f, FX_SIZE to 0.95f, VOL to 0.5f),
                hs("PWM WORLD", 4, CHIP_A to 0f, SHAPE_A to 0.6f, A_UNI to 7f, A_DET to 0.4f, L1_DEST to 0f, CL to 1f, AA to 0.5f, AR to 0.7f, CUT to 0.7f, FX_CHORUS to 0.5f, FX_REVERB to 0.5f, VOL to 0.4f),
                // BASS
                hs("CHIP BASS", 5, CHIP_A to 1f, SHAPE_A to 0f, B_ON to 1f, CHIP_B to 0f, SHAPE_B to 1f, B_LVL to 0.4f, MONO to 1f, AR to 0.2f, VOL to 0.75f),
                hs("PULSE BASS", 5, CHIP_A to 0f, SHAPE_A to 0.4f, SUB to 0.5f, CUT to 0.6f, RES to 0.25f, F_ENV to 0.4f, MD to 0.5f, MONO to 1f, AR to 0.2f, VOL to 0.6f),
                hs("BOSS BASS", 5, CHIP_A to 2f, SHAPE_A to 0.5f, A_UNI to 3f, A_DET to 0.2f, SUB to 0.6f, CRUSH to 0.25f, FX_DRIVE to 0.3f, MONO to 1f, GLIDE to 0.2f, VOL to 0.55f),
                hs("WOBBLE TRI", 5, CHIP_A to 1f, SUB to 0.4f, L1_DEST to 2f, L1_AMT to 0.6f, L1_SYNC to 1f, L1_RATE to 0.7f, CUT to 0.55f, RES to 0.4f, MONO to 1f, VOL to 0.7f),
                // CHIP
                hs("NES SQUARE", 6, CHIP_A to 0f, SHAPE_A to 1f, AR to 0.25f, VOL to 0.5f),
                hs("NES 25%", 6, CHIP_A to 0f, SHAPE_A to 0.35f, AR to 0.25f, VOL to 0.5f),
                hs("NES TRI", 6, CHIP_A to 1f, SHAPE_A to 0f, AR to 0.2f, VOL to 0.75f),
                hs("GB WAVE", 6, CHIP_A to 4f, SHAPE_A to 0.3f, CRUSH to 0.15f, AR to 0.25f, VOL to 0.6f),
                hs("NOISE HAT", 6, CHIP_A to 3f, SHAPE_A to 0f, AD to 0.35f, AS to 0f, AR to 0.3f, VOL to 0.45f),
                hs("METAL NOISE", 6, CHIP_A to 3f, SHAPE_A to 1f, AD to 0.45f, AS to 0f, AR to 0.35f, VOL to 0.4f),
                hs("8-BIT SAW", 6, CHIP_A to 2f, SHAPE_A to 1f, CRUSH to 0.4f, AR to 0.3f, VOL to 0.45f),
                // FX
                hs("COIN", 7, A_LVL to 0f, S_A to 11f, S_A_LVL to 1f, AR to 0.4f, VOL to 0.6f),
                hs("POWER UP", 7, A_LVL to 0f, S_A to 13f, S_A_LVL to 1f, AR to 0.5f, VOL to 0.6f),
                hs("LASER", 7, CHIP_A to 0f, SHAPE_A to 0.1f, M_PITCH to 24f, MD to 0.45f, AD to 0.5f, AS to 0f, FX_DELAY to 0.35f, VOL to 0.5f),
                hs("SPARKLE", 7, A_LVL to 0f, S_A to 45f, S_A_LVL to 1f, AR to 0.6f, FX_REVERB to 0.5f, VOL to 0.6f),
                hs("WARP ZONE", 7, A_LVL to 0.2f, CHIP_A to 3f, S_A to 18f, S_A_LVL to 0.9f, FX_DELAY to 0.4f, FX_FB to 0.6f, VOL to 0.55f)
            )
        }
    }

    fun inCat(c: Int): List<Patch> = PRESETS.filter { catOf(it) == c }

    /** Pad pitch for a sound: bass sits an octave down. */
    fun padPitch(p: Patch): Float = if (catOf(p) == 5) -12f else 0f

    /** CRAFT macros: one knob drives one or more parameters. */
    class Macro(val name: String, val get: (Patch) -> Float, val set: (Patch, Float) -> Unit, val text: (Patch) -> String)

    val MACROS = arrayOf(
        Macro("GLIDE", { it[P.GLIDE] }, { p, v -> p[P.GLIDE] = v }, { p -> if (p[P.GLIDE] < 0.01f) "OFF" else "${(P.seconds(p[P.GLIDE] * 0.7f) * 1000).toInt()} MS" }),
        Macro("VIBRATO", { it[P.VIB] }, { p, v -> p[P.VIB] = v }, { p -> if (p[P.VIB] < 0.01f) "OFF" else String.format("%.1f HZ", 3f + 5f * p[P.VIB_RATE]) }),
        Macro("SPARKLE", { (it[P.FX_CHORUS] + it[P.FX_DELAY]) / 1.4f }, { p, v -> p[P.FX_CHORUS] = (v * 0.8f).coerceIn(0f, 1f); p[P.FX_DELAY] = (v * 0.6f).coerceIn(0f, 1f) },
            { p -> "${(((p[P.FX_CHORUS] + p[P.FX_DELAY]) / 1.4f) * 100).toInt().coerceIn(0, 100)}%" }),
        Macro("CRUSH", { it[P.CRUSH] }, { p, v -> p[P.CRUSH] = v }, { p -> P.text(P.CRUSH, p[P.CRUSH]) }),
        Macro("SPACE", { it[P.FX_REVERB] }, { p, v -> p[P.FX_REVERB] = v; p[P.FX_SIZE] = 0.5f + v * 0.45f }, { p -> if (p[P.FX_REVERB] < 0.01f) "DRY" else if (p[P.FX_SIZE] > 0.8f) "HALL" else "ROOM" }),
        Macro("DRIVE", { it[P.FX_DRIVE] }, { p, v -> p[P.FX_DRIVE] = v }, { p -> "${(p[P.FX_DRIVE] * 100).toInt()}%" })
    )
}

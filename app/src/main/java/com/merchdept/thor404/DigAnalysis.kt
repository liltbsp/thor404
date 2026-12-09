package com.merchdept.thor404

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Tempo, beat grid, key and the 7 chops DIG puts on its pads. */
object DigAnalysis {
    const val ENV_HOP = 512

    class Grid(val bpm: Double, val firstBeat: Int, val sr: Int) {
        val beat: Double get() = sr * 60.0 / bpm
        val bar: Double get() = beat * 4
    }

    /** One chop: [start] sample, length in bars, what kind of pad it is. */
    class Chop(val start: Int, val bars: Double, val kind: Int, var reverse: Boolean = false) {
        companion object {
            const val LOOP = 0
            const val BREAK = 1
            const val WILD = 2
        }
        val label: String get() = when (kind) { BREAK -> "BREAK"; WILD -> "WILD"; else -> "LOOP" }
        fun barsText(): String = when {
            bars >= 4 -> "4 BARS"
            bars >= 2 -> "2 BARS"
            bars >= 1 -> "1 BAR"
            else -> "1/2 BAR"
        }
    }

    /** Spectral-flux onset envelope at sr / ENV_HOP. */
    fun onsetEnvelope(x: FloatArray): FloatArray {
        val n = 1024
        val fft = FFT(n)
        val win = FloatArray(n) { (0.5 - 0.5 * cos(2 * PI * it / n)).toFloat() }
        val frames = max(0, (x.size - n) / ENV_HOP)
        val env = FloatArray(frames)
        var prev = FloatArray(n / 2)
        var cur = FloatArray(n / 2)
        val re = FloatArray(n)
        val im = FloatArray(n)
        for (f in 0 until frames) {
            val p = f * ENV_HOP
            for (i in 0 until n) { re[i] = x[p + i] * win[i]; im[i] = 0f }
            fft.run(re, im, false)
            var flux = 0f
            for (k in 1 until n / 2) {
                val m = ln(1f + 100f * sqrt(re[k] * re[k] + im[k] * im[k]))
                cur[k] = m
                val d = m - prev[k]
                if (d > 0) flux += d
            }
            env[f] = flux
            val t = prev; prev = cur; cur = t
        }
        // remove the slow trend so loud passages don't dominate
        val w = 16
        val out = FloatArray(frames)
        var acc = 0f
        for (i in 0 until frames) {
            acc += env[i]
            if (i >= 2 * w) acc -= env[i - 2 * w]
            val mean = acc / min(i + 1, 2 * w)
            out[i] = max(0f, env[i] - mean)
        }
        return out
    }

    /** Tempo (70-180 BPM, folded to 80-160 when doubled/halved) and the first beat. */
    fun grid(x: FloatArray, sr: Int, env: FloatArray = onsetEnvelope(x)): Grid {
        val rate = sr.toDouble() / ENV_HOP
        val minLag = (rate * 60 / 180).toInt()
        val maxLag = (rate * 60 / 70).toInt() + 1
        val n = env.size
        if (n < maxLag * 4) return Grid(120.0, 0, sr)
        val ac = DoubleArray(maxLag + 2)
        for (lag in minLag..maxLag + 1) {
            var s = 0.0
            var i = 0
            while (i + lag < n) { s += env[i] * env[i + lag]; i++ }
            ac[lag] = s / (n - lag)
        }
        var best = minLag
        var bestScore = -1.0
        for (lag in minLag..maxLag) {
            val bpm = 60 * rate / lag
            // gentle preference for the 90-140 range, plus support from the double period
            val w = exp(-0.5 * (ln(bpm / 115.0) / 0.45).pow(2))
            val dbl = if (2 * lag <= maxLag + 1) ac[2 * lag] * 0.5 else 0.0
            val score = (ac[lag] + dbl) * w
            if (score > bestScore) { bestScore = score; best = lag }
        }
        // parabolic refinement
        var lag = best.toDouble()
        if (best in (minLag + 1) until maxLag) {
            val a = ac[best - 1]; val b = ac[best]; val c = ac[best + 1]
            val d = a - 2 * b + c
            if (d < 0) lag = best + 0.5 * (a - c) / d
        }
        var bpm = 60 * rate / lag
        while (bpm < 80) bpm *= 2
        while (bpm > 160) bpm /= 2
        // beat phase: the offset whose beat train collects the most onset energy
        val period = 60 * rate / bpm
        var bestOff = 0
        var bestSum = -1.0
        val pi = period.toInt().coerceAtLeast(1)
        for (off in 0 until pi) {
            var s = 0.0
            var t = off.toDouble()
            while (t < n) { s += env[t.toInt()]; t += period }
            if (s > bestSum) { bestSum = s; bestOff = off }
        }
        // downbeat: of the four beat phases, the one with the strongest low end
        var first = bestOff * ENV_HOP
        val beatSamples = sr * 60.0 / bpm
        var bestBar = 0
        var bestBarE = -1.0
        for (ph in 0..3) {
            var e = 0.0
            var b = first + ph * beatSamples
            var count = 0
            while (b + 2048 < x.size && count < 64) {
                val i = b.toInt()
                for (k in 0 until 2048 step 4) e += abs(x[i + k])
                b += beatSamples * 4
                count++
            }
            if (e > bestBarE) { bestBarE = e; bestBar = ph }
        }
        first += (bestBar * beatSamples).toInt()
        while (first - beatSamples * 4 >= 0) first -= (beatSamples * 4).toInt()
        return Grid(bpm, first.coerceAtLeast(0), sr)
    }

    private val MAJOR = doubleArrayOf(6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88)
    private val MINOR = doubleArrayOf(6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17)
    val NOTE = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    /** Key from a chroma profile (Krumhansl): returns root 0-11 and minor flag. */
    fun key(x: FloatArray, sr: Int): Pair<Int, Boolean> {
        val n = 8192
        val fft = FFT(n)
        val win = FloatArray(n) { (0.5 - 0.5 * cos(2 * PI * it / n)).toFloat() }
        val chroma = DoubleArray(12)
        val re = FloatArray(n)
        val im = FloatArray(n)
        val pcOf = IntArray(n / 2) { k ->
            val f = k * sr.toDouble() / n
            if (f < 55 || f > 2000) -1 else ((12 * ln(f / 440.0) / ln(2.0)).roundToInt() + 9 + 120) % 12
        }
        var p = 0
        val limit = min(x.size - n, sr * 180)
        while (p < limit) {
            for (i in 0 until n) { re[i] = x[p + i] * win[i]; im[i] = 0f }
            fft.run(re, im, false)
            for (k in 1 until n / 2) {
                val pc = pcOf[k]
                if (pc >= 0) chroma[pc] += sqrt((re[k] * re[k] + im[k] * im[k]).toDouble())
            }
            p += n
        }
        var bestRoot = 0
        var bestMinor = false
        var best = -2.0
        for (root in 0 until 12) for (minor in listOf(false, true)) {
            val prof = if (minor) MINOR else MAJOR
            val c = corr(DoubleArray(12) { chroma[(it + root) % 12] }, prof)
            if (c > best) { best = c; bestRoot = root; bestMinor = minor }
        }
        return Pair(bestRoot, bestMinor)
    }

    private fun corr(a: DoubleArray, b: DoubleArray): Double {
        val ma = a.average(); val mb = b.average()
        var s = 0.0; var sa = 0.0; var sb = 0.0
        for (i in a.indices) { s += (a[i] - ma) * (b[i] - mb); sa += (a[i] - ma).pow(2); sb += (b[i] - mb).pow(2) }
        return s / sqrt(sa * sb + 1e-12)
    }

    fun keyName(root: Int, minor: Boolean) = NOTE[root.coerceIn(0, 11)] + if (minor) " MIN" else " MAJ"

    /**
     * Five loops (2, 1, 2, 4, 2 bars) spread through the record, the strongest drum break (1 bar) and a
     * wild card (half a bar, sometimes reversed). [drums] is the drum stem, used to find the break.
     */
    fun chops(mix: FloatArray, drums: FloatArray, env: FloatArray, g: Grid, seed: Long): List<Chop> {
        val rnd = java.util.Random(seed)
        val bar = g.bar
        val bars = ((mix.size - g.firstBeat) / bar).toInt()
        if (bars < 4) {
            // very short: just slice it evenly
            val len = mix.size / 7
            return List(7) { Chop(it * len, len / bar, if (it == 5) Chop.BREAK else if (it == 6) Chop.WILD else Chop.LOOP) }
        }
        val barE = DoubleArray(bars)
        val barD = DoubleArray(bars)
        val barOn = Array(bars) { DoubleArray(16) }
        for (b in 0 until bars) {
            val s = (g.firstBeat + b * bar).toInt()
            val e = min(mix.size, (s + bar).toInt())
            var em = 0.0; var ed = 0.0
            for (i in s until e step 3) { em += mix[i] * mix[i]; ed += drums[i] * drums[i] }
            barE[b] = sqrt(em / ((e - s) / 3 + 1))
            barD[b] = sqrt(ed / ((e - s) / 3 + 1))
            for (k in 0 until 16) {
                val i0 = ((s + k * bar / 16) / ENV_HOP).toInt()
                val i1 = ((s + (k + 1) * bar / 16) / ENV_HOP).toInt()
                var m = 0.0
                for (i in i0 until min(i1, env.size)) m = max(m, env[i].toDouble())
                barOn[b][k] = m
            }
        }
        val maxE = barE.maxOrNull() ?: 1.0
        // how well a bar repeats the next one (rhythm pattern similarity)
        fun sim(a: Int, b: Int): Double {
            if (b >= bars) return 0.0
            return corrSafe(barOn[a], barOn[b])
        }
        fun loopScore(start: Int, len: Int): Double {
            if (start + len > bars) return -1.0
            var e = 0.0
            var minE = Double.MAX_VALUE
            for (b in start until start + len) { e += barE[b]; minE = min(minE, barE[b]) }
            e /= len
            if (minE < maxE * 0.25) return -1.0 // no silence or fade-outs inside a loop
            val rep = if (len >= 2) sim(start, start + len / 2) else sim(start, start + 1)
            return (e / maxE) * 0.6 + rep * 0.4 + rnd.nextDouble() * 0.08
        }
        val lens = intArrayOf(2, 1, 2, 4, 2)
        val used = BooleanArray(bars)
        val out = ArrayList<Chop>()
        // spread: one loop per fifth of the record
        for ((z, len) in lens.withIndex()) {
            val z0 = bars * z / 5
            val z1 = max(z0 + 1, bars * (z + 1) / 5)
            var best = -1
            var bestS = -1.0
            for (b in z0 until z1) {
                if ((b until min(bars, b + len)).any { used[it] }) continue
                val s = loopScore(b, len)
                if (s > bestS) { bestS = s; best = b }
            }
            if (best < 0) { // fall back anywhere free
                for (b in 0..bars - len) {
                    if ((b until b + len).any { used[it] }) continue
                    val s = loopScore(b, len)
                    if (s > bestS) { bestS = s; best = b }
                }
            }
            if (best < 0) best = (z0 + rnd.nextInt(max(1, z1 - z0))).coerceAtMost(max(0, bars - len))
            for (b in best until min(bars, best + len)) used[b] = true
            out.add(Chop((g.firstBeat + best * bar).toInt(), len.toDouble(), Chop.LOOP))
        }
        // the break: most drums, least everything else
        var bb = 0
        var bbS = -1.0
        for (b in 0 until bars) {
            val s = (barD[b] / (barE[b] + 1e-9)) * sqrt(barE[b] / maxE)
            if (s > bbS) { bbS = s; bb = b }
        }
        out.add(Chop((g.firstBeat + bb * bar).toInt(), 1.0, Chop.BREAK))
        // wild card: half a bar from somewhere unused, sometimes backwards
        val free = (0 until bars).filter { !used[it] && it != bb && barE[it] > maxE * 0.3 }
        val wb = if (free.isNotEmpty()) free[rnd.nextInt(free.size)] else rnd.nextInt(bars)
        val half = rnd.nextBoolean()
        out.add(Chop((g.firstBeat + wb * bar + (if (half) bar / 2 else 0.0)).toInt(), 0.5, Chop.WILD, rnd.nextInt(10) < 3))
        return out
    }

    private fun corrSafe(a: DoubleArray, b: DoubleArray): Double {
        val c = corr(a, b)
        return if (c.isNaN()) 0.0 else max(0.0, c)
    }

    /**
     * The audio for one chop: the enabled stems summed over the chop, stretched from the record's tempo
     * to [bpm] (tempo lock), shifted by [semis] with the length kept (key lock), cut to the exact length.
     */
    fun render(stems: Array<FloatArray?>, on: BooleanArray, c: Chop, g: Grid, bpm: Double, semis: Int): FloatArray {
        val srcLen = (c.bars * g.bar).toInt()
        val pad = 1024
        val s0 = max(0, c.start)
        val s1 = min(stems.firstOrNull { it != null }?.size ?: 0, s0 + srcLen + pad)
        if (s1 - s0 < 64) return FloatArray(64)
        val seg = FloatArray(s1 - s0)
        for ((k, st) in stems.withIndex()) {
            if (st == null || !on[k]) continue
            for (i in seg.indices) seg[i] += st[s0 + i]
        }
        if (c.reverse) seg.reverse()
        val ratio = 2.0.pow(semis / 12.0)
        val factor = g.bpm / bpm * ratio
        var y = if (abs(factor - 1.0) < 0.002) seg else Dsp.stretch(seg, factor)
        if (semis != 0) y = Storage.resample(y, (g.sr * ratio).roundToInt(), g.sr)
        val target = (c.bars * 4 * 60.0 / bpm * g.sr).roundToInt()
        val out = FloatArray(target)
        System.arraycopy(y, 0, out, 0, min(target, y.size))
        var pk = 0f
        for (v in out) pk = max(pk, abs(v))
        if (pk > 0.95f) { val k = 0.95f / pk; for (i in out.indices) out[i] *= k }
        val f = min(96, target / 8)
        for (i in 0 until f) { val k = i / f.toFloat(); out[i] *= k; out[target - 1 - i] *= k }
        return out
    }
}

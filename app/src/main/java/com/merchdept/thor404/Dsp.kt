package com.merchdept.thor404

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** In-place radix-2 FFT. */
class FFT(val n: Int) {
    private val cosT = FloatArray(n / 2) { cos(2 * PI * it / n).toFloat() }
    private val sinT = FloatArray(n / 2) { sin(2 * PI * it / n).toFloat() }
    private val rev = IntArray(n)

    init {
        var bits = 0
        while ((1 shl bits) < n) bits++
        for (i in 0 until n) {
            var r = 0
            var x = i
            for (b in 0 until bits) {
                r = (r shl 1) or (x and 1)
                x = x shr 1
            }
            rev[i] = r
        }
    }

    /** inverse = true computes the unscaled inverse transform. */
    fun run(re: FloatArray, im: FloatArray, inverse: Boolean) {
        for (i in 0 until n) {
            val j = rev[i]
            if (j > i) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var size = 2
        while (size <= n) {
            val half = size / 2
            val step = n / size
            var start = 0
            while (start < n) {
                var k = 0
                for (j in start until start + half) {
                    val c = cosT[k]
                    val s = if (inverse) sinT[k] else -sinT[k]
                    val l = j + half
                    val tr = re[l] * c - im[l] * s
                    val ti = re[l] * s + im[l] * c
                    re[l] = re[j] - tr
                    im[l] = im[j] - ti
                    re[j] += tr
                    im[j] += ti
                    k += step
                }
                start += size
            }
            size *= 2
        }
    }
}

object Dsp {
    /** Trim silence, normalize to -1 dBFS and add short fades. Returns null if nothing usable was captured. */
    fun cleanUp(raw: FloatArray, sr: Int, trimStart: Boolean): FloatArray? {
        if (raw.size < sr / 20) return null
        var peak = 0f
        for (x in raw) {
            val a = abs(x)
            if (a > peak) peak = a
        }
        if (peak < 0.01f) return null
        val th = peak * 0.06f
        var s = 0
        if (trimStart) {
            while (s < raw.size && abs(raw[s]) < th) s++
            s = max(0, s - sr / 400)
        }
        var e = raw.size - 1
        while (e > s && abs(raw[e]) < th * 0.5f) e--
        e = min(raw.size - 1, e + sr / 10)
        if (e - s < sr / 50) return null
        val out = raw.copyOfRange(s, e + 1)
        val g = 0.89f / peak
        val fi = max(1, min(out.size / 4, sr / 500))
        val fo = max(1, min(out.size / 4, sr / 100))
        for (i in out.indices) {
            var m = g
            if (i < fi) m *= i / fi.toFloat()
            val k = out.size - 1 - i
            if (k < fo) m *= k / fo.toFloat()
            out[i] *= m
        }
        return out
    }

    /** Positions of the [n] strongest hits spread across [from, to), always including [from]. */
    fun transientPoints(d: FloatArray, sr: Int, from: Int, to: Int, n: Int): IntArray {
        val a = from.coerceIn(0, d.size)
        val b = to.coerceIn(a, d.size)
        val hop = max(1, sr / 100)
        val frames = (b - a) / hop
        if (frames < 4) return intArrayOf(a)
        val energy = FloatArray(frames)
        for (i in 0 until frames) {
            var e = 0f
            val s = a + i * hop
            for (j in s until s + hop) e += abs(d[j])
            energy[i] = ln(1e-4f + e / hop)
        }
        val flux = FloatArray(frames)
        for (i in 1 until frames) flux[i] = max(0f, energy[i] - energy[i - 1])
        val minGap = max(sr / 10, (b - a) / (n * 4))
        val points = ArrayList<Int>()
        points.add(a)
        for (i in flux.indices.sortedByDescending { flux[it] }) {
            if (points.size >= n || flux[i] <= 0f) break
            val pos = max(a, a + i * hop - sr * 3 / 1000)
            if (points.all { abs(it - pos) >= minGap }) points.add(pos)
        }
        var k = 1
        while (points.size < n && k < n * 4) {
            val pos = a + ((b - a).toLong() * k / (n * 4)).toInt()
            if (points.all { abs(it - pos) >= minGap / 2 }) points.add(pos)
            k++
        }
        points.sort()
        return points.toIntArray()
    }

    fun gridPoints(from: Int, to: Int, n: Int): IntArray = IntArray(n) { from + ((to - from).toLong() * it / n).toInt() }

    /** Cuts [d] at [points] (the last slice runs to [end]) with short fades. */
    fun slice(d: FloatArray, sr: Int, points: IntArray, end: Int): List<FloatArray> {
        val fade = max(1, sr / 500)
        val out = ArrayList<FloatArray>()
        for (i in points.indices) {
            val s = points[i].coerceIn(0, d.size)
            val e = (if (i + 1 < points.size) points[i + 1] else end).coerceIn(s, d.size)
            if (e - s < sr / 100) continue
            val sl = d.copyOfRange(s, e)
            for (j in 0 until min(fade, sl.size / 2)) {
                sl[j] *= j / fade.toFloat()
                sl[sl.size - 1 - j] *= j / fade.toFloat()
            }
            out.add(sl)
        }
        return out
    }

    /** Auto-chop the whole sample into [n] slices at its strongest hits. */
    fun chop(d: FloatArray, sr: Int, n: Int): List<FloatArray> {
        if (d.size < sr / 5) return emptyList()
        return slice(d, sr, transientPoints(d, sr, 0, d.size, n), d.size).take(n)
    }

    fun normalize(d: FloatArray, from: Int, to: Int): FloatArray {
        val out = d.copyOf()
        var pk = 0f
        for (i in from until to) pk = max(pk, abs(d[i]))
        if (pk < 1e-5f) return out
        val g = 0.89f / pk
        for (i in out.indices) out[i] = (out[i] * g).coerceIn(-1f, 1f)
        return out
    }

    fun reverse(d: FloatArray, from: Int, to: Int): FloatArray {
        val out = d.copyOf()
        var a = from
        var b = to - 1
        while (a < b) {
            val t = out[a]; out[a] = out[b]; out[b] = t
            a++; b--
        }
        return out
    }

    /** Fades the first and last 10% of the [from, to) region. */
    fun fades(d: FloatArray, from: Int, to: Int): FloatArray {
        val out = d.copyOf()
        val len = to - from
        val f = max(1, len / 10)
        for (i in 0 until f) {
            val g = i / f.toFloat()
            if (from + i < out.size) out[from + i] *= g
            if (to - 1 - i >= 0) out[to - 1 - i] *= g
        }
        return out
    }

    /**
     * WSOLA time-stretch: changes length without changing pitch.
     * factor > 1 makes it longer (slower).
     */
    fun stretch(x: FloatArray, factor: Double, progress: (Float) -> Unit = {}): FloatArray {
        val n = 2048
        val hs = n / 2
        val ha = hs / factor
        val tol = 384
        val outLen = (x.size * factor).toInt()
        val out = FloatArray(outLen + n)
        val norm = FloatArray(outLen + n)
        val win = FloatArray(n) { (0.5 - 0.5 * cos(2 * PI * it / n)).toFloat() }
        var prevPos = 0
        var m = 0
        val frames = outLen / hs + 1
        while (m * hs < outLen) {
            val ideal = (m * ha).toInt()
            var best = ideal
            if (m > 0) {
                val natural = prevPos + hs
                var bestScore = -Float.MAX_VALUE
                var dlt = -tol
                while (dlt <= tol) {
                    val cand = ideal + dlt
                    if (cand >= 0 && cand + n / 2 < x.size && natural + n / 2 < x.size) {
                        var sc = 0f
                        var j = 0
                        while (j < n / 2) {
                            sc += x[cand + j] * x[natural + j]
                            j += 8
                        }
                        if (sc > bestScore) {
                            bestScore = sc
                            best = cand
                        }
                    }
                    dlt += 16
                }
            }
            best = best.coerceIn(0, max(0, x.size - 1))
            val o = m * hs
            for (j in 0 until n) {
                val src = best + j
                if (src >= x.size || o + j >= out.size) break
                out[o + j] += x[src] * win[j]
                norm[o + j] += win[j]
            }
            prevPos = best
            m++
            if (m % 64 == 0) progress(m / frames.toFloat())
        }
        val res = FloatArray(outLen)
        for (i in 0 until outLen) res[i] = if (norm[i] > 1e-3f) out[i] / norm[i] else 0f
        return res
    }

    private fun median(buf: FloatArray, n: Int): Float {
        // insertion sort is fast for the short windows used here
        for (i in 1 until n) {
            val v = buf[i]
            var j = i - 1
            while (j >= 0 && buf[j] > v) {
                buf[j + 1] = buf[j]
                j--
            }
            buf[j + 1] = v
        }
        return buf[n / 2]
    }

    /**
     * Stem split by harmonic/percussive separation (median filtering on the
     * spectrogram). Returns drums, bass (harmonic below ~150 Hz) and melodic
     * (everything else harmonic, including vocals). Not an AI model.
     */
    fun splitStems(x: FloatArray, sr: Int, progress: (Float) -> Unit): Array<FloatArray> {
        val n = 2048
        val hop = 512
        val k = n / 2 + 1
        val lh = 17
        val lp = 17
        val fft = FFT(n)
        val win = FloatArray(n) { (0.5 - 0.5 * cos(2 * PI * it / n)).toFloat() }
        val total = x.size
        val frames = (total + n) / hop + 1
        val drums = FloatArray(total)
        val bass = FloatArray(total)
        val mel = FloatArray(total)
        val wsum = FloatArray(total)

        val ringRe = Array(lh) { FloatArray(k) }
        val ringIm = Array(lh) { FloatArray(k) }
        val ringMag = Array(lh) { FloatArray(k) }
        val re = FloatArray(n)
        val im = FloatArray(n)
        val tmp = FloatArray(max(lh, lp))
        val hMed = FloatArray(k)
        val oRe = Array(3) { FloatArray(n) }
        val oIm = Array(3) { FloatArray(n) }
        val bassBin = 150f * n / sr
        val outs = arrayOf(drums, bass, mel)

        for (f in 0 until frames + lh / 2) {
            val slot = f % lh
            if (f < frames) {
                val start = f * hop - n / 2
                for (j in 0 until n) {
                    val idx = start + j
                    re[j] = if (idx in 0 until total) x[idx] * win[j] else 0f
                    im[j] = 0f
                }
                fft.run(re, im, false)
                for (b in 0 until k) {
                    ringRe[slot][b] = re[b]
                    ringIm[slot][b] = im[b]
                    ringMag[slot][b] = sqrt(re[b] * re[b] + im[b] * im[b])
                }
            } else {
                java.util.Arrays.fill(ringMag[slot], 0f)
                java.util.Arrays.fill(ringRe[slot], 0f)
                java.util.Arrays.fill(ringIm[slot], 0f)
            }
            val c = f - lh / 2
            if (c < 0) continue
            val cs = c % lh
            val cm = ringMag[cs]
            for (b in 0 until k) {
                for (t in 0 until lh) tmp[t] = ringMag[t][b]
                hMed[b] = median(tmp, lh)
            }
            for (b in 0 until k) {
                var cnt = 0
                for (q in b - lp / 2..b + lp / 2) {
                    tmp[cnt] = if (q in 0 until k) cm[q] else 0f
                    cnt++
                }
                val p = median(tmp, lp)
                val h = hMed[b]
                val h2 = h * h
                val p2 = p * p
                val mh = if (h2 + p2 > 1e-12f) h2 / (h2 + p2) else 0.5f
                val mp = 1f - mh
                val bassW = when {
                    b < bassBin * 0.8f -> 1f
                    b > bassBin * 1.25f -> 0f
                    else -> (bassBin * 1.25f - b) / (bassBin * 0.45f)
                }
                val r0 = ringRe[cs][b]
                val i0 = ringIm[cs][b]
                oRe[0][b] = r0 * mp; oIm[0][b] = i0 * mp
                oRe[1][b] = r0 * mh * bassW; oIm[1][b] = i0 * mh * bassW
                oRe[2][b] = r0 * mh * (1f - bassW); oIm[2][b] = i0 * mh * (1f - bassW)
            }
            val start = c * hop - n / 2
            for (s in 0 until 3) {
                val rr = oRe[s]
                val ii = oIm[s]
                for (b in 1 until k - 1) {
                    rr[n - b] = rr[b]
                    ii[n - b] = -ii[b]
                }
                fft.run(rr, ii, true)
                val o = outs[s]
                for (j in 0 until n) {
                    val idx = start + j
                    if (idx in 0 until total) o[idx] += rr[j] / n * win[j]
                }
            }
            for (j in 0 until n) {
                val idx = start + j
                if (idx in 0 until total) wsum[idx] += win[j] * win[j]
            }
            if (c % 200 == 0) progress(c / frames.toFloat())
        }
        for (s in 0 until 3) {
            val o = outs[s]
            for (i in 0 until total) o[i] = if (wsum[i] > 1e-4f) o[i] / wsum[i] else 0f
        }
        return arrayOf(drums, bass, mel)
    }
}

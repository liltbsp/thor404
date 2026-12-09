package com.merchdept.thor404

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Vocal separation for DIG.
 *  QUICK: a few seconds. Keeps what sits in the centre of a stereo record in the voice band.
 *         Can't do anything on mono records.
 *  HQ:    the UVR "Kim Vocal 2" MDX-Net model through ONNX Runtime (a 67 MB download, once).
 *         Takes a minute or two per record on the Thor, much cleaner, works on mono too.
 */
object VocalSep {
    const val OFF = 0
    const val QUICK = 1
    const val HQ = 2
    val MODES = arrayOf("OFF", "QUICK", "HQ")

    const val MODEL_URL = "https://github.com/TRvlvr/model_repo/releases/download/all_public_uvr_models/Kim_Vocal_2.onnx"
    const val MODEL_BYTES = 66_759_214L

    fun modelFile(): File = File(Storage.appContext.filesDir, "models/Kim_Vocal_2.onnx")
    fun hasModel(): Boolean = try { modelFile().length() == MODEL_BYTES } catch (e: Exception) { false }

    fun downloadModel(progress: (Float) -> Unit) {
        val f = modelFile()
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".part")
        val c = URL(MODEL_URL).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.instanceFollowRedirects = true
        try {
            if (c.responseCode !in 200..299) throw Net.HttpError(c.responseCode, "model HTTP ${c.responseCode}")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: MODEL_BYTES
            c.inputStream.use { inp ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(1 shl 16)
                    var got = 0L
                    while (true) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        got += n
                        progress((got.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        if (tmp.length() != MODEL_BYTES) { tmp.delete(); throw java.io.IOException("model download incomplete") }
        f.delete()
        tmp.renameTo(f)
    }

    // ---------------------------------------------------------------- QUICK

    /**
     * Voice out of the melodic stem, using where things sit in the stereo field: bins that are equally
     * loud and in phase in both channels (the centre), weighted to the voice band.
     * Returns null for mono records (nothing to tell apart).
     */
    fun quick(mid: FloatArray, side: FloatArray, melodic: FloatArray, sr: Int, progress: (Float) -> Unit): FloatArray? {
        var em = 0.0
        var es = 0.0
        for (i in mid.indices step 7) { em += mid[i] * mid[i]; es += side[i] * side[i] }
        if (es < em * 0.004) return null // mono (or nearly): no stereo picture to use
        val n = 2048
        val hop = 512
        val fft = FFT(n)
        val win = FloatArray(n) { (0.5 - 0.5 * cos(2 * PI * it / n)).toFloat() }
        val lr = FloatArray(n); val li = FloatArray(n); val rr = FloatArray(n); val ri = FloatArray(n)
        val mr = FloatArray(n); val mi = FloatArray(n)
        val out = FloatArray(melodic.size + n)
        val norm = FloatArray(melodic.size + n)
        val binHz = sr.toFloat() / n
        val band = FloatArray(n / 2 + 1) { k ->
            val f = k * binHz
            when {
                f < 120f -> 0f
                f < 250f -> (f - 120f) / 130f
                f < 6500f -> 1f
                f < 11000f -> 1f - (f - 6500f) / 4500f
                else -> 0f
            }
        }
        val frames = mid.size / hop
        var p = 0
        while (p + n <= mid.size) {
            for (i in 0 until n) {
                val l = mid[p + i] + side[p + i]
                val r = mid[p + i] - side[p + i]
                lr[i] = l * win[i]; li[i] = 0f
                rr[i] = r * win[i]; ri[i] = 0f
                mr[i] = melodic[p + i] * win[i]; mi[i] = 0f
            }
            fft.run(lr, li, false); fft.run(rr, ri, false); fft.run(mr, mi, false)
            for (k in 0..n / 2) {
                val pl = lr[k] * lr[k] + li[k] * li[k]
                val pr = rr[k] * rr[k] + ri[k] * ri[k]
                val cross = sqrt((lr[k] * rr[k] + li[k] * ri[k]).let { it * it } + (li[k] * rr[k] - lr[k] * ri[k]).let { it * it })
                val coh = if (pl + pr > 1e-9f) (2f * cross / (pl + pr)).coerceIn(0f, 1f) else 0f
                val c4 = coh * coh * coh * coh
                val g = (c4 * c4 * band[k]).coerceIn(0f, 1f)
                mr[k] *= g; mi[k] *= g
                if (k in 1 until n / 2) { mr[n - k] = mr[k]; mi[n - k] = -mi[k] }
            }
            fft.run(mr, mi, true)
            for (i in 0 until n) { out[p + i] += mr[i] / n * win[i]; norm[p + i] += win[i] * win[i] }
            p += hop
            if ((p / hop) % 64 == 0) progress(p.toFloat() / mid.size)
        }
        val v = FloatArray(melodic.size)
        for (i in v.indices) v[i] = if (norm[i] > 1e-4f) out[i] / norm[i] else 0f
        progress(1f)
        return v
    }

    // ---------------------------------------------------------------- HQ (MDX-Net)

    private const val N_FFT = 7680
    private const val HOP = 1024
    private const val DIM_F = 3072
    private const val DIM_T = 256
    private const val N_BINS = N_FFT / 2 + 1
    private const val CHUNK = HOP * (DIM_T - 1)
    private const val TRIM = N_FFT / 2
    private const val GEN = CHUNK - 2 * TRIM
    private const val COMPENSATE = 1.009f
    const val MODEL_SR = 44100

    /**
     * Separate vocals from a stereo signal at 44.1 kHz. [model] maps the 4 x DIM_F x DIM_T spectrogram
     * (L re, L im, R re, R im) to the vocal spectrogram of the same shape. Returns vocal L and R.
     */
    fun mdx(l: FloatArray, r: FloatArray, model: (FloatArray) -> FloatArray, progress: (Float) -> Unit, stop: () -> Boolean = { false }): Array<FloatArray> {
        val n = l.size
        val pad = GEN - n % GEN
        val len = TRIM + n + pad + TRIM
        val lp = FloatArray(len); val rp = FloatArray(len)
        System.arraycopy(l, 0, lp, TRIM, n); System.arraycopy(r, 0, rp, TRIM, n)
        val outL = FloatArray(n + pad); val outR = FloatArray(n + pad)
        val dft = Dft(N_FFT)
        val win = DoubleArray(N_FFT) { 0.5 - 0.5 * cos(2 * PI * it / N_FFT) }
        val input = FloatArray(4 * DIM_F * DIM_T)
        val specRe = Array(2) { Array(DIM_T) { DoubleArray(N_BINS) } }
        val specIm = Array(2) { Array(DIM_T) { DoubleArray(N_BINS) } }
        val frame = DoubleArray(N_FFT)
        val fre = DoubleArray(N_FFT); val fim = DoubleArray(N_FFT)
        val ola = DoubleArray(CHUNK + N_FFT); val wsum = DoubleArray(CHUNK + N_FFT)
        var i = 0
        val chunks = (n + pad) / GEN
        var done = 0
        while (i < n + pad) {
            if (stop()) break
            // STFT of both channels (centre = true, reflect padding)
            for (ch in 0..1) {
                val x = if (ch == 0) lp else rp
                for (t in 0 until DIM_T) {
                    for (k in 0 until N_FFT) frame[k] = reflect(x, i, k + t * HOP - N_FFT / 2) * win[k]
                    dft.forwardReal(frame, fre, fim)
                    System.arraycopy(fre, 0, specRe[ch][t], 0, N_BINS)
                    System.arraycopy(fim, 0, specIm[ch][t], 0, N_BINS)
                }
            }
            // pack [4][DIM_F][DIM_T]
            for (c4 in 0..3) {
                val ch = c4 / 2
                val im = c4 % 2 == 1
                val base = c4 * DIM_F * DIM_T
                for (f in 0 until DIM_F) for (t in 0 until DIM_T)
                    input[base + f * DIM_T + t] = (if (im) specIm[ch][t][f] else specRe[ch][t][f]).toFloat()
            }
            val o = model(input)
            // inverse STFT of the vocal spectrogram, keep the middle (trimmed) part
            for (ch in 0..1) {
                java.util.Arrays.fill(ola, 0.0); java.util.Arrays.fill(wsum, 0.0)
                for (t in 0 until DIM_T) {
                    java.util.Arrays.fill(fre, 0.0); java.util.Arrays.fill(fim, 0.0)
                    for (f in 0 until DIM_F) {
                        fre[f] = o[(ch * 2) * DIM_F * DIM_T + f * DIM_T + t].toDouble()
                        fim[f] = o[(ch * 2 + 1) * DIM_F * DIM_T + f * DIM_T + t].toDouble()
                    }
                    dft.inverseReal(fre, fim, frame)
                    val at = t * HOP
                    for (k in 0 until N_FFT) { ola[at + k] += frame[k] * win[k]; wsum[at + k] += win[k] * win[k] }
                }
                val dst = if (ch == 0) outL else outR
                for (k in 0 until GEN) {
                    val idx = N_FFT / 2 + TRIM + k
                    val v = if (wsum[idx] > 1e-8) ola[idx] / wsum[idx] else 0.0
                    dst[i + k] = (v * COMPENSATE).toFloat()
                }
            }
            i += GEN
            done++
            progress(done.toFloat() / chunks)
        }
        return arrayOf(outL.copyOf(n), outR.copyOf(n))
    }

    private fun reflect(x: FloatArray, base: Int, k: Int): Double {
        // samples of the chunk x[base .. base + CHUNK), reflected at both edges (torch.stft center=True)
        var j = k
        if (j < 0) j = -j
        if (j >= CHUNK) j = 2 * (CHUNK - 1) - j
        return x[base + j].toDouble()
    }

    /** Run the MDX model with ONNX Runtime on stereo audio at [sr]; returns vocal (mono, at sr). */
    fun hq(mid: FloatArray, side: FloatArray, sr: Int, progress: (Float) -> Unit, stop: () -> Boolean): FloatArray {
        val l = Storage.resample(FloatArray(mid.size) { mid[it] + side[it] }, sr, MODEL_SR)
        val r = Storage.resample(FloatArray(mid.size) { mid[it] - side[it] }, sr, MODEL_SR)
        val env = OrtEnvironment.getEnvironment()
        val opts = OrtSession.SessionOptions()
        opts.setIntraOpNumThreads(max(1, min(6, Runtime.getRuntime().availableProcessors() - 1)))
        val session = env.createSession(modelFile().absolutePath, opts)
        try {
            val name = session.inputNames.first()
            val shape = longArrayOf(1, 4, DIM_F.toLong(), DIM_T.toLong())
            val bb = ByteBuffer.allocateDirect(4 * 4 * DIM_F * DIM_T).order(ByteOrder.nativeOrder())
            val fb = bb.asFloatBuffer()
            val result = FloatArray(4 * DIM_F * DIM_T)
            val v = mdx(l, r, { input ->
                fb.clear(); fb.put(input); fb.flip()
                val t = OnnxTensor.createTensor(env, fb, shape)
                try {
                    val res = session.run(mapOf(name to t))
                    try {
                        val out = (res.get(0) as OnnxTensor).floatBuffer
                        out.get(result)
                    } finally { res.close() }
                } finally { t.close() }
                result
            }, progress, stop)
            val mono = FloatArray(v[0].size) { (v[0][it] + v[1][it]) * 0.5f }
            return Storage.resample(mono, MODEL_SR, sr).let { if (it.size >= mid.size) it.copyOf(mid.size) else it.copyOf(mid.size) }
        } finally {
            session.close()
        }
    }
}

/** DFT of any length (Bluestein, through a power-of-two FFT), in doubles for the model's long frames. */
class Dft(private val n: Int) {
    private val m: Int
    private val wr: DoubleArray
    private val wi: DoubleArray
    private val br: DoubleArray
    private val bi: DoubleArray
    private val ar: DoubleArray
    private val ai: DoubleArray

    init {
        var mm = 1
        while (mm < 2 * n - 1) mm = mm shl 1
        m = mm
        wr = DoubleArray(n) { cos(PI * (it.toLong() * it % (2L * n)) / n) }
        wi = DoubleArray(n) { -sin(PI * (it.toLong() * it % (2L * n)) / n) }
        br = DoubleArray(m); bi = DoubleArray(m)
        br[0] = wr[0]; bi[0] = -wi[0]
        for (k in 1 until n) { br[k] = wr[k]; bi[k] = -wi[k]; br[m - k] = wr[k]; bi[m - k] = -wi[k] }
        fft(br, bi, false)
        ar = DoubleArray(m); ai = DoubleArray(m)
    }

    /** X[k] for a real frame x (outputs full-length re/im arrays of size n). */
    fun forwardReal(x: DoubleArray, re: DoubleArray, im: DoubleArray) {
        java.util.Arrays.fill(ar, 0.0); java.util.Arrays.fill(ai, 0.0)
        for (k in 0 until n) { ar[k] = x[k] * wr[k]; ai[k] = x[k] * wi[k] }
        conv(re, im)
    }

    /** Real inverse from the half spectrum re/im[0..n/2] (Hermitian), scaled 1/n. */
    fun inverseReal(re: DoubleArray, im: DoubleArray, out: DoubleArray) {
        // ifft(X) = conj(fft(conj(X))) / n, with X filled to full length by symmetry
        java.util.Arrays.fill(ar, 0.0); java.util.Arrays.fill(ai, 0.0)
        for (k in 0 until n) {
            val xr: Double
            val xi: Double
            if (k <= n / 2) { xr = re[k]; xi = -im[k] } else { xr = re[n - k]; xi = im[n - k] }
            ar[k] = xr * wr[k] - xi * wi[k]
            ai[k] = xr * wi[k] + xi * wr[k]
        }
        val tr = DoubleArray(n); val ti = DoubleArray(n)
        conv(tr, ti)
        for (k in 0 until n) out[k] = tr[k] / n
    }

    private fun conv(re: DoubleArray, im: DoubleArray) {
        fft(ar, ai, false)
        for (k in 0 until m) {
            val r = ar[k] * br[k] - ai[k] * bi[k]
            val i = ar[k] * bi[k] + ai[k] * br[k]
            ar[k] = r; ai[k] = i
        }
        fft(ar, ai, true)
        for (k in 0 until n) {
            val r = ar[k] / m
            val i = ai[k] / m
            re[k] = r * wr[k] - i * wi[k]
            im[k] = r * wi[k] + i * wr[k]
        }
    }

    private var cosT: DoubleArray? = null
    private var sinT: DoubleArray? = null

    private fun fft(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
        val nn = re.size
        if (cosT == null) {
            cosT = DoubleArray(nn / 2) { cos(2 * PI * it / nn) }
            sinT = DoubleArray(nn / 2) { sin(2 * PI * it / nn) }
        }
        val c = cosT!!
        val s = sinT!!
        var j = 0
        for (i in 1 until nn) {
            var bit = nn shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var len = 2
        while (len <= nn) {
            val half = len / 2
            val step = nn / len
            var i = 0
            while (i < nn) {
                for (k in 0 until half) {
                    val wre = c[k * step]
                    val wim = if (inverse) s[k * step] else -s[k * step]
                    val xr = re[i + k + half] * wre - im[i + k + half] * wim
                    val xi = re[i + k + half] * wim + im[i + k + half] * wre
                    re[i + k + half] = re[i + k] - xr
                    im[i + k + half] = im[i + k] - xi
                    re[i + k] += xr
                    im[i + k] += xi
                }
                i += len
            }
            len = len shl 1
        }
    }
}

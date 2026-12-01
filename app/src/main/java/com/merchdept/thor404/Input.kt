package com.merchdept.thor404

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.math.abs

/**
 * Live mic monitoring: feeds the engine's input channel so the vocal effects
 * (auto pitch, vocoder, harmony, amp) work in real time. Sampling with X while
 * monitoring records the input with its effect.
 */
object InputMon {
    @Volatile var on = false
    @Volatile var level = 0f
    private var ring = FloatArray(0)
    @Volatile private var w = 0
    private var rp = 0
    private var thread: Thread? = null
    @Volatile private var running = false

    @SuppressLint("MissingPermission")
    fun start(ctx: Context, sr: Int): Boolean {
        if (on) return true
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false
        val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        if (minBuf <= 0) return false
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT, minBuf * 2)
        } catch (e: Exception) {
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return false
        }
        ring = FloatArray(sr)
        w = 0
        rp = 0
        running = true
        on = true
        thread = Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
            val buf = FloatArray(256)
            rec.startRecording()
            while (running) {
                val n = rec.read(buf, 0, buf.size, AudioRecord.READ_BLOCKING)
                if (n < 0) break
                var pk = 0f
                val rr = ring
                var ww = w
                for (i in 0 until n) {
                    rr[ww] = buf[i]
                    ww++
                    if (ww >= rr.size) ww = 0
                    val a = abs(buf[i])
                    if (a > pk) pk = a
                }
                w = ww
                level = pk
            }
            try { rec.stop() } catch (_: Exception) { }
            rec.release()
            on = false
            level = 0f
        }, "thor404-input").apply { start() }
        return true
    }

    fun stop() {
        running = false
        thread?.join(300)
        thread = null
        on = false
    }

    /** Audio thread: n input samples, or silence if none have arrived. Keeps latency to about two blocks. */
    fun pull(out: FloatArray, n: Int) {
        val rr = ring
        val size = rr.size
        if (!on || size == 0) {
            java.util.Arrays.fill(out, 0, n, 0f)
            return
        }
        val ww = w
        var avail = (ww - rp + size) % size
        if (avail > n * 3) {
            rp = (ww - n * 2 + size) % size
            avail = n * 2
        }
        for (i in 0 until n) {
            if (avail > 0) {
                out[i] = rr[rp]
                rp++
                if (rp >= size) rp = 0
                avail--
            } else out[i] = 0f
        }
    }
}

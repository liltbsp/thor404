package com.merchdept.thor404

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Records the mic (or a USB interface, if Android routes it) into memory, up to 10 minutes. */
class Recorder(private val ctx: Context, private val sr: Int) {
    @Volatile var level = 0f
    @Volatile private var active = false

    @SuppressLint("MissingPermission")
    fun start(onDone: (FloatArray) -> Unit): Boolean {
        if (active) return false
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false
        val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        if (minBuf <= 0) return false
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT, minBuf * 4)
        } catch (e: Exception) {
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return false
        }
        active = true
        Thread({
            val buf = FloatArray(1024)
            val maxLen = sr * Storage.MAX_SECONDS
            var store = FloatArray(sr * 4)
            var n = 0
            rec.startRecording()
            while (active && n < maxLen) {
                val r = rec.read(buf, 0, buf.size, AudioRecord.READ_BLOCKING)
                if (r < 0) break
                if (n + r > store.size) store = store.copyOf(min(maxLen, max(store.size * 2, n + r)))
                var pk = 0f
                for (i in 0 until r) {
                    if (n < store.size) {
                        store[n] = buf[i]
                        n++
                    }
                    val a = abs(buf[i])
                    if (a > pk) pk = a
                }
                level = pk
            }
            try { rec.stop() } catch (_: Exception) { }
            rec.release()
            active = false
            level = 0f
            onDone(store.copyOf(n))
        }, "thor404-rec").start()
        return true
    }

    fun stop() {
        active = false
    }
}

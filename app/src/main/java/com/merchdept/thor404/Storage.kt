package com.merchdept.thor404

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Environment
import android.os.storage.StorageManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.min
import kotlin.math.roundToInt

/** Growable float buffer used while decoding. */
class FloatBuf(cap: Int = 1 shl 16) {
    var a = FloatArray(cap)
    var n = 0
    fun add(x: Float) {
        if (n == a.size) a = a.copyOf(a.size * 2)
        a[n] = x
        n++
    }
    fun toArray(): FloatArray = if (n == a.size) a else a.copyOf(n)
}

/** Linear resampler fed one source sample at a time, writing at the target rate. */
class StreamResampler(from: Int, to: Int, private val out: FloatBuf) {
    private val step = from.toDouble() / to
    private var pos = 0.0
    private var prev = 0f
    private var started = false

    fun push(x: Float) {
        if (!started) {
            prev = x
            started = true
            return
        }
        while (pos < 1.0) {
            out.add(prev + (x - prev) * pos.toFloat())
            pos += step
        }
        pos -= 1.0
        prev = x
    }
}

/**
 * Everything on disk lives in the app's own folder, which needs no permission:
 *   Android/data/com.merchdept.thor404/files/{Packs,Recordings,Projects}
 * Copy pack folders there over USB, or browse shared storage from the Device tab.
 */
object Storage {
    lateinit var root: File
    lateinit var appContext: Context
    val io: ExecutorService = Executors.newSingleThreadExecutor()

    val packs: File get() = File(root, "Packs")
    val recordings: File get() = File(root, "Recordings")
    val projects: File get() = File(root, "Projects")
    const val AUTOSAVE = "_AUTOSAVE"
    val autosaveDir: File get() = File(projects, AUTOSAVE)

    private val audioExt = setOf("wav", "wave", "mp3", "flac", "ogg", "m4a", "aac", "opus", "aif", "aiff")
    /** Longest sample we load: 10 minutes, enough for a full song. */
    const val MAX_SECONDS = 600

    fun init(ctx: Context) {
        appContext = ctx.applicationContext
        root = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        packs.mkdirs()
        recordings.mkdirs()
        projects.mkdirs()
    }

    fun isAudio(f: File): Boolean = f.isFile && f.extension.lowercase(Locale.US) in audioExt

    fun listAudio(dir: File): List<File> =
        (dir.listFiles()?.filter { isAudio(it) } ?: emptyList()).sortedBy { it.name.lowercase(Locale.US) }

    /** Shared-storage folders shown in the Device tab (needs audio read permission). */
    @Suppress("DEPRECATION")
    fun deviceRoots(): List<Pair<String, File>> {
        val out = ArrayList<Pair<String, File>>()
        out.add("MUSIC" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC))
        out.add("DOWNLOAD" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
        out.add("DOCUMENTS" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS))
        out.add("INTERNAL STORAGE" to Environment.getExternalStorageDirectory())
        try {
            val sm = appContext.getSystemService(StorageManager::class.java)
            for (v in sm.storageVolumes) {
                val d = v.directory
                if (v.isRemovable && d != null) out.add("SD CARD" to d)
            }
        } catch (_: Exception) { }
        return out
    }

    fun prettyName(f: File): String {
        val base = f.nameWithoutExtension
            .replace(Regex("^[0-9]+[ _.\\-]+"), "")
            .replace('_', ' ')
            .trim()
            .uppercase(Locale.US)
        return if (base.isBlank()) "SAMPLE" else base.take(12)
    }

    fun safe(s: String): String = s.replace(Regex("[^A-Za-z0-9 _\\-]"), "").trim().ifBlank { "SAMPLE" }

    fun uniqueDir(parent: File, prefix: String): File {
        for (i in 1..9999) {
            val d = File(parent, String.format(Locale.US, "%s %03d", prefix, i))
            if (!d.exists()) {
                d.mkdirs()
                return d
            }
        }
        val d = File(parent, "$prefix ${System.currentTimeMillis()}")
        d.mkdirs()
        return d
    }

    fun stamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    // ---- WAV ---------------------------------------------------------------

    /** 16-bit mono PCM: plays anywhere. */
    fun writeWav(f: File, data: FloatArray, sr: Int) {
        f.parentFile?.mkdirs()
        val n = data.size
        val bb = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray(Charsets.US_ASCII))
        bb.putInt(36 + n * 2)
        bb.put("WAVE".toByteArray(Charsets.US_ASCII))
        bb.put("fmt ".toByteArray(Charsets.US_ASCII))
        bb.putInt(16)
        bb.putShort(1)
        bb.putShort(1)
        bb.putInt(sr)
        bb.putInt(sr * 2)
        bb.putShort(2)
        bb.putShort(16)
        bb.put("data".toByteArray(Charsets.US_ASCII))
        bb.putInt(n * 2)
        for (x in data) bb.putShort((x.coerceIn(-1f, 1f) * 32767f).roundToInt().toShort())
        val tmp = File(f.parentFile, f.name + ".tmp")
        FileOutputStream(tmp).use { it.write(bb.array()) }
        if (!tmp.renameTo(f)) {
            tmp.copyTo(f, overwrite = true)
            tmp.delete()
        }
    }

    private fun tag(bb: ByteBuffer, at: Int): String {
        val b = ByteArray(4)
        for (i in 0 until 4) b[i] = bb.get(at + i)
        return String(b, Charsets.US_ASCII)
    }

    /**
     * Reads PCM 8/16/24/32-bit and float WAVs, mixed to mono and resampled to
     * [targetSr] while reading. The file is memory-mapped, so a long song
     * never sits in memory twice.
     */
    fun readWav(f: File, targetSr: Int): FloatArray? {
        val size = f.length()
        if (size < 44 || size > Int.MAX_VALUE) return null
        val bb: ByteBuffer = java.io.RandomAccessFile(f, "r").use { raf ->
            raf.channel.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, size)
        }
        bb.order(ByteOrder.LITTLE_ENDIAN)
        val total = size.toInt()
        if (tag(bb, 0) != "RIFF" || tag(bb, 8) != "WAVE") return null
        var pos = 12
        var fmt = 0
        var ch = 0
        var sr = 0
        var bits = 0
        var dataOff = -1
        var dataLen = 0
        while (pos + 8 <= total) {
            val id = tag(bb, pos)
            val len = bb.getInt(pos + 4)
            val body = pos + 8
            if (id == "fmt " && body + 16 <= total) {
                fmt = bb.getShort(body).toInt() and 0xFFFF
                ch = bb.getShort(body + 2).toInt()
                sr = bb.getInt(body + 4)
                bits = bb.getShort(body + 14).toInt()
                if (fmt == 0xFFFE && len >= 26 && body + 26 <= total) fmt = bb.getShort(body + 24).toInt() and 0xFFFF
            } else if (id == "data") {
                dataOff = body
                dataLen = if (len < 0 || body + len > total) total - body else len
                break
            }
            if (len < 0) break
            pos = body + len + (len and 1)
        }
        if (dataOff < 0 || ch <= 0 || sr <= 0) return null
        val bps = bits / 8
        if (bps <= 0) return null
        val frames = min(dataLen / (bps * ch), MAX_SECONDS * sr)
        if (frames <= 0) return null
        fun frame(i: Int): Float {
            var s = 0f
            for (c in 0 until ch) {
                val o = dataOff + (i * ch + c) * bps
                s += when {
                    fmt == 3 && bits == 32 -> bb.getFloat(o)
                    fmt == 3 && bits == 64 -> bb.getDouble(o).toFloat()
                    bits == 8 -> ((bb.get(o).toInt() and 0xFF) - 128) / 128f
                    bits == 16 -> bb.getShort(o) / 32768f
                    bits == 24 -> ((bb.get(o).toInt() and 0xFF) or ((bb.get(o + 1).toInt() and 0xFF) shl 8) or (bb.get(o + 2).toInt() shl 16)) / 8388608f
                    bits == 32 -> bb.getInt(o) / 2147483648f
                    else -> 0f
                }
            }
            return s / ch
        }
        if (sr == targetSr) return FloatArray(frames) { frame(it) }
        val ratio = sr.toDouble() / targetSr
        val n = (frames / ratio).toInt()
        val last = frames - 1
        return FloatArray(n) { i ->
            val p = i * ratio
            val k = p.toInt()
            val a = frame(min(k, last))
            val b = frame(min(k + 1, last))
            a + (b - a) * (p - k).toFloat()
        }
    }

    /** MP3, FLAC, OGG, M4A and anything else Android can decode, straight to [targetSr]. */
    /** Mid (L+R)/2 and side (L-R)/2 at the engine rate; side is all zero for mono files. Up to [maxSeconds]. */
    fun decodeStereo(f: File, targetSr: Int, maxSeconds: Int = MAX_SECONDS): Pair<FloatArray, FloatArray>? {
        val side = FloatBuf()
        val mid = try { decodeCodec(f, targetSr, side, maxSeconds) } catch (e: OutOfMemoryError) { null } ?: return null
        val sd = side.toArray()
        return Pair(mid, if (sd.size >= mid.size) sd.copyOf(mid.size) else sd.copyOf(mid.size))
    }

    private fun decodeCodec(f: File, targetSr: Int, sideOut: FloatBuf? = null, maxSeconds: Int = MAX_SECONDS): FloatArray? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(f.absolutePath)
            var track = -1
            var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val tf = ex.getTrackFormat(i)
                val mime = tf.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    track = i
                    fmt = tf
                    break
                }
            }
            if (track < 0 || fmt == null) return null
            ex.selectTrack(track)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return null
            var sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var isFloat = false
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(fmt, null, null, 0)
            c.start()
            val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
            val estimate = ((durUs / 1_000_000.0 + 1.0) * targetSr).toLong().coerceIn(1L shl 16, MAX_SECONDS.toLong() * targetSr + targetSr)
            val out = FloatBuf(estimate.toInt())
            var rs: StreamResampler? = null
            var rsSide: StreamResampler? = null
            val maxOut = maxSeconds * targetSr
            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            var idle = 0
            while (!outDone && out.n < maxOut && idle < 400) {
                if (!inDone) {
                    val ii = c.dequeueInputBuffer(5000)
                    if (ii >= 0) {
                        val buf = c.getInputBuffer(ii)
                        val n = if (buf != null) ex.readSampleData(buf, 0) else -1
                        if (n < 0) {
                            c.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            c.queueInputBuffer(ii, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val oi = c.dequeueOutputBuffer(info, 5000)
                if (oi >= 0) {
                    idle = 0
                    val buf = c.getOutputBuffer(oi)
                    if (buf != null && info.size > 0 && ch > 0) {
                        val r = rs ?: StreamResampler(sr, targetSr, out).also { rs = it }
                        val rside = if (sideOut != null) (rsSide ?: StreamResampler(sr, targetSr, sideOut).also { rsSide = it }) else null
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val b = buf.slice().order(ByteOrder.nativeOrder())
                        if (isFloat) {
                            val fb = b.asFloatBuffer()
                            val frames = fb.remaining() / ch
                            for (i in 0 until frames) {
                                var s = 0f
                                var d = 0f
                                for (k in 0 until ch) { val v = fb.get(); s += v; if (k == 0) d += v else if (k == 1) d -= v }
                                r.push(s / ch)
                                rside?.push(if (ch >= 2) d * 0.5f else 0f)
                            }
                        } else {
                            val sb = b.asShortBuffer()
                            val frames = sb.remaining() / ch
                            for (i in 0 until frames) {
                                var s = 0f
                                var d = 0f
                                for (k in 0 until ch) { val v = sb.get() / 32768f; s += v; if (k == 0) d += v else if (k == 1) d -= v }
                                r.push(s / ch)
                                rside?.push(if (ch >= 2) d * 0.5f else 0f)
                            }
                        }
                    }
                    c.releaseOutputBuffer(oi, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = c.outputFormat
                    sr = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    isFloat = of.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                } else {
                    idle++
                }
            }
            return if (out.n > 0) out.toArray() else null
        } catch (e: Exception) {
            return null
        } finally {
            try { codec?.stop() } catch (_: Exception) { }
            try { codec?.release() } catch (_: Exception) { }
            ex.release()
        }
    }

    fun resample(d: FloatArray, from: Int, to: Int): FloatArray {
        if (from == to || d.isEmpty() || from <= 0) return d
        val ratio = from.toDouble() / to
        val n = (d.size / ratio).toInt()
        val last = d.size - 1
        return FloatArray(n) { i ->
            val p = i * ratio
            val k = p.toInt()
            val fr = (p - k).toFloat()
            val a = d[min(k, last)]
            val b = d[min(k + 1, last)]
            a + (b - a) * fr
        }
    }

    /** Decodes any supported file to mono at the engine rate (up to 10 minutes). */
    fun decodeFile(f: File, targetSr: Int): FloatArray? {
        if (!f.isFile || f.length() > 1024L * 1024 * 1024) return null
        val ext = f.extension.lowercase(Locale.US)
        return try {
            if (ext == "wav" || ext == "wave") readWav(f, targetSr) ?: decodeCodec(f, targetSr) else decodeCodec(f, targetSr)
        } catch (e: OutOfMemoryError) {
            Thor.toast("FILE TOO BIG FOR MEMORY")
            null
        } catch (e: Exception) {
            null
        }
    }

    // ---- Packs, recordings, projects -------------------------------------

    fun saveRecording(name: String, s: Sample): File {
        val f = File(recordings, "${safe(name).replace(' ', '_')}_${stamp()}.wav")
        writeWav(f, s.data, s.sr)
        return f
    }

    /** Writes every loaded pad of a bank as "01 NAME.wav" into a new pack folder. */
    fun savePackFromBank(bank: Int): File {
        val dir = uniqueDir(packs, "PACK")
        for (p in 0 until Thor.PADS) {
            val pad = Thor.pads[bank][p]
            val s = pad.sample ?: continue
            val a = pad.start.coerceIn(0, s.data.size)
            val b = pad.end.coerceIn(a, s.data.size)
            val region = if (a == 0 && b == s.data.size) s.data else s.data.copyOfRange(a, b)
            writeWav(File(dir, String.format(Locale.US, "%02d %s.wav", p + 1, safe(pad.name))), region, s.sr)
        }
        return dir
    }

    /** Loads up to 16 audio files from a folder onto a bank, in name order. */
    fun loadPackIntoBank(dir: File, bank: Int): Int {
        val files = listAudio(dir).take(Thor.PADS)
        var n = 0
        for ((i, f) in files.withIndex()) {
            val d = decodeFile(f, Thor.sr) ?: continue
            Thor.pads[bank][i].assign(Sample(d, Thor.sr), prettyName(f), 0)
            n++
        }
        return n
    }

    fun copyFolderToPacks(src: File): File {
        val dest = File(packs, safe(src.name).uppercase(Locale.US)).let { if (it.exists()) uniqueDir(packs, it.name) else it }
        dest.mkdirs()
        for (f in listAudio(src)) f.copyTo(File(dest, f.name), overwrite = true)
        return dest
    }

    fun isProject(dir: File): Boolean = File(dir, "project.json").isFile

    /** Which sample each project WAV holds, so unchanged pads (like a 4-minute song) aren't rewritten on every autosave. */
    private val written = HashMap<String, java.lang.ref.WeakReference<Sample>>()

    fun saveProject(dir: File) {
        dir.mkdirs()
        val keep = HashSet<String>()
        val js = JSONObject()
        js.put("app", "THOR-404")
        js.put("version", 2)
        js.put("bpm", Thor.engine.bpm.toDouble())
        js.put("saved", System.currentTimeMillis())
        js.put("metronome", Thor.engine.metronome)
        js.put("origin", Project.current?.absolutePath ?: "")
        js.put("seq", seqJson())
        js.put("mix", mixJson())
        js.put("playlist", playlistJson())
        js.put("fx", JSONObject()
            .put("slot1n", FxLib.name(FxCfg.slot1)).put("slot2n", FxLib.name(FxCfg.slot2))
            .put("inputn", FxLib.name(FxCfg.inputFx)).put("inputX", FxCfg.inputX.toDouble()).put("inputY", FxCfg.inputY.toDouble())
            .put("inputLevel", FxCfg.inputLevel.toDouble()))
        js.put("key", JSONObject().put("root", Key.root).put("scale", Key.scale))
        val arr = JSONArray()
        for (b in 0 until Thor.BANKS) {
            for (p in 0 until Thor.PADS) {
                val pad = Thor.pads[b][p]
                val syn = pad.synth
                val s = pad.sample
                if (s == null && syn == null) continue
                val o = JSONObject()
                o.put("b", b)
                o.put("p", p)
                o.put("name", pad.name)
                o.put("kind", pad.kind)
                o.put("start", pad.start)
                o.put("end", pad.end)
                o.put("loop", pad.loopStart)
                o.put("mode", pad.mode)
                o.put("pitch", pad.pitch.toDouble())
                o.put("gain", pad.gain.toDouble())
                o.put("keys", pad.chromatic)
                o.put("mute", pad.mute)
                if (pad.slices.isNotEmpty()) o.put("slices", JSONArray(pad.slices.toList()))
                if (syn != null) {
                    o.put("synth", patchJson(syn))
                } else if (s == null) {
                    continue
                } else if (pad.builtin >= 0) {
                    o.put("builtin", pad.builtin)
                } else {
                    val fn = Thor.bankName(b) + String.format(Locale.US, "%02d", p + 1) + ".wav"
                    val wf = File(dir, fn)
                    val key = wf.absolutePath
                    if (!wf.isFile || written[key]?.get() !== s) {
                        writeWav(wf, s.data, s.sr)
                        written[key] = java.lang.ref.WeakReference(s)
                    }
                    keep.add(fn)
                    o.put("file", fn)
                }
                arr.put(o)
            }
        }
        js.put("pads", arr)
        File(dir, "project.json").writeText(js.toString(2))
        dir.listFiles()?.filter { it.extension.equals("wav", ignoreCase = true) && it.name !in keep }?.forEach {
            it.delete()
            written.remove(it.absolutePath)
        }
    }

    /** A NOVA patch: name, category and every parameter by index. */
    fun patchJson(p: Patch): JSONObject {
        val v = JSONArray()
        for (x in p.v) v.put(x.toDouble())
        return JSONObject().put("name", p.name).put("cat", p.cat).put("v", v)
    }

    fun patchFrom(o: JSONObject): Patch {
        val p = Patch(o.optString("name", "NOVA"), o.optInt("cat", 0))
        val v = o.optJSONArray("v")
        if (v != null) for (i in 0 until minOf(v.length(), P.COUNT)) {
            val d = P.defs[i]
            p[i] = v.optDouble(i, d.def.toDouble()).toFloat().coerceIn(d.min, d.max)
        }
        return p
    }

    /** The mixer settings as text (undo history compares and restores these). */
    fun mixState(): String = mixJson().toString()

    fun restoreMix(state: String) {
        try { loadMix(JSONObject(state)) } catch (e: Exception) { }
        FxCfg.syncAll()
    }

    fun loadProject(dir: File): Boolean {
        History.beginLoad()
        try {
            return loadProjectInner(dir)
        } finally {
            History.endLoad()
        }
    }

    private fun loadProjectInner(dir: File): Boolean {
        val jf = File(dir, "project.json")
        if (!jf.isFile) return false
        val js = try { JSONObject(jf.readText()) } catch (e: Exception) { return false }
        val arr = js.optJSONArray("pads") ?: JSONArray()
        Thor.engine.stopAll()
        for (b in 0 until Thor.BANKS) {
            for (p in 0 until Thor.PADS) {
                Thor.pads[b][p].clear()
            }
        }
        Thor.engine.bpm = js.optDouble("bpm", 92.0).toFloat().coerceIn(40f, 240f)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val b = o.optInt("b", -1)
            val p = o.optInt("p", -1)
            if (b !in 0 until Thor.BANKS || p !in 0 until Thor.PADS) continue
            val pad = Thor.pads[b][p]
            val so = o.optJSONObject("synth")
            if (so != null) {
                pad.makeSynth(patchFrom(so))
            } else if (o.has("builtin")) {
                SampleFactory.applyBuiltin(pad, o.optInt("builtin"))
            } else {
                val wf = File(dir, o.optString("file"))
                val d = decodeFile(wf, Thor.sr) ?: continue
                val s = Sample(d, Thor.sr)
                pad.assign(s, "", 0)
                written[wf.absolutePath] = java.lang.ref.WeakReference(s)
            }
            val len = pad.length
            pad.name = o.optString("name", pad.name)
            pad.kind = o.optInt("kind", pad.kind)
            pad.start = o.optInt("start", 0).coerceIn(0, len)
            pad.end = o.optInt("end", len).coerceIn(pad.start, len)
            if (pad.end <= pad.start) pad.end = len
            pad.loopStart = o.optInt("loop", pad.start).coerceIn(pad.start, pad.end)
            pad.mode = o.optInt("mode", 0).coerceIn(0, 2)
            pad.pitch = o.optDouble("pitch", 0.0).toFloat()
            pad.gain = o.optDouble("gain", 1.0).toFloat()
            pad.chromatic = o.optBoolean("keys", false)
            pad.mute = o.optBoolean("mute", false)
            val sl = o.optJSONArray("slices")
            if (sl != null) pad.slices = IntArray(sl.length()) { sl.optInt(it) }.filter { it in 0 until len }.toIntArray()
        }
        Thor.engine.metronome = js.optBoolean("metronome", false)
        loadSeq(js.optJSONObject("seq"))
        loadMix(js.optJSONObject("mix"))
        loadPlaylist(js.optJSONObject("playlist"))
        js.optJSONObject("fx")?.let {
            // v1.0/1.1 projects stored the six original stick effects by number
            val old = intArrayOf(FxLib.indexOf("FILTER+DRIVE"), FxLib.indexOf("STUTTER"), FxLib.indexOf("TAPE STOP"),
                FxLib.indexOf("DELAY THROW"), FxLib.indexOf("CRUSHER"), FxLib.indexOf("SCRATCH"))
            FxCfg.slot1 = if (it.has("slot1n")) FxLib.indexOf(it.optString("slot1n")) else old.getOrElse(it.optInt("slot1", 0)) { 0 }
            FxCfg.slot2 = if (it.has("slot2n")) FxLib.indexOf(it.optString("slot2n")) else old.getOrElse(it.optInt("slot2", 1)) { 1 }
            FxCfg.inputFx = FxLib.indexOf(it.optString("inputn", "OFF"))
            FxCfg.inputX = it.optDouble("inputX", 0.0).toFloat()
            FxCfg.inputY = it.optDouble("inputY", 0.0).toFloat()
            FxCfg.inputLevel = it.optDouble("inputLevel", 0.9).toFloat()
        }
        js.optJSONObject("key")?.let {
            Key.root = it.optInt("root", 0).coerceIn(0, 11)
            Key.scale = it.optInt("scale", 0).coerceIn(0, Scales.NAMES.size - 1)
        }
        FxCfg.syncAll()
        // which saved project this session belongs to (the autosave remembers it across restarts)
        Project.current = if (dir.name == AUTOSAVE) js.optString("origin", "").takeIf { it.isNotEmpty() }?.let { File(it) } else dir
        return true
    }

    private fun seqJson(): JSONObject {
        val o = JSONObject()
        o.put("current", Seq.current)
        o.put("swing", Seq.swing)
        o.put("cutoff", Thor.cutoffMode)
        o.put("songMode", Seq.songMode)
        o.put("halfTime", Seq.halfTime)
        o.put("song", JSONArray(Seq.song.toList()))
        val pats = JSONArray()
        for ((i, p) in Seq.patterns.withIndex()) {
            if (p.events.isEmpty() && p.length == 16) continue
            val po = JSONObject()
            po.put("i", i)
            po.put("len", p.length)
            val ev = JSONArray()
            for (e in p.events) {
                ev.put(JSONArray(listOf(e.step, e.bank, e.pad, (e.vel * 1000).toInt(), e.pitch, e.len, e.prob, e.micro)))
            }
            po.put("ev", ev)
            pats.put(po)
        }
        o.put("patterns", pats)
        return o
    }

    private fun loadSeq(o: JSONObject?) {
        Seq.playing = false
        Seq.recording = false
        Seq.queued = -1
        for (p in Seq.patterns) {
            p.length = 16
            p.events = emptyArray()
        }
        Thor.cutoffMode = 0
        if (o == null) return
        // v0.8.9 saved CUTOFF as true/false; v0.8.10+ saves 0 OFF / 1 ALL / 2 BANK
        val cm = o.optInt("cutoff", -1)
        Thor.cutoffMode = if (cm >= 0) cm.coerceIn(0, 2) else if (o.optBoolean("cutoff", false)) 1 else 0
        Seq.current = o.optInt("current", 0).coerceIn(0, Seq.PATTERNS - 1)
        Seq.swing = o.optInt("swing", 50).coerceIn(50, Seq.SWING_MAX)
        Seq.songMode = o.optBoolean("songMode", false)
        Seq.halfTime = o.optBoolean("halfTime", false)
        Seq.songCursor = 0
        val song = o.optJSONArray("song")
        Seq.song = if (song != null) IntArray(song.length()) { song.optInt(it).coerceIn(0, Seq.PATTERNS - 1) } else IntArray(0)
        val pats = o.optJSONArray("patterns") ?: return
        for (k in 0 until pats.length()) {
            val po = pats.optJSONObject(k) ?: continue
            val i = po.optInt("i", -1)
            if (i !in 0 until Seq.PATTERNS) continue
            val p = Seq.patterns[i]
            p.length = po.optInt("len", 16).coerceIn(1, Seq.MAX_STEPS)
            val ev = po.optJSONArray("ev") ?: continue
            val list = ArrayList<Ev>()
            for (j in 0 until ev.length()) {
                val a = ev.optJSONArray(j) ?: continue
                if (a.length() < 8) continue
                val b = a.optInt(1)
                val pd = a.optInt(2)
                if (b !in 0 until Thor.BANKS || pd !in 0 until Thor.PADS) continue
                list.add(Ev(a.optInt(0), b, pd, a.optInt(3) / 1000f, a.optInt(4), a.optInt(5), a.optInt(6), a.optInt(7)))
            }
            p.events = list.toTypedArray()
        }
    }

    private fun mixJson(): JSONObject {
        val o = JSONObject()
        o.put("level", JSONArray(Mix.level.map { it.toDouble() }))
        o.put("pan", JSONArray(Mix.pan.map { it.toDouble() }))
        o.put("sendA", JSONArray(Mix.sendA.map { it.toDouble() }))
        o.put("sendB", JSONArray(Mix.sendB.map { it.toDouble() }))
        o.put("mute", JSONArray(Mix.mute.toList()))
        o.put("solo", JSONArray(Mix.solo.toList()))
        o.put("insertN", JSONArray(Mix.insert.map { FxLib.name(it) }))
        o.put("insertX", JSONArray(Mix.insertX.map { it.toDouble() }))
        o.put("insertY", JSONArray(Mix.insertY.map { it.toDouble() }))
        o.put("delayDiv", Mix.delayDiv)
        o.put("delayFb", Mix.delayFb.toDouble())
        o.put("reverb", Mix.reverbSize.toDouble())
        o.put("comp", Mix.comp.toDouble())
        val eqs = JSONArray()
        for (e in Mix.eq) {
            val bands = JSONArray()
            for (b in e.bands) bands.put(JSONArray(listOf(if (b.on) 1 else 0, b.type, b.freq.toDouble(), b.gain.toDouble(), b.q.toDouble())))
            eqs.put(JSONObject().put("on", e.on).put("b", bands))
        }
        o.put("eq", eqs)
        val dyns = JSONArray()
        for (d in Mix.dyn) dyns.put(JSONObject().put("on", d.on).put("thr", d.threshold.toDouble()).put("ratio", d.ratio.toDouble())
            .put("atk", d.attack.toDouble()).put("rel", d.release.toDouble()).put("knee", d.knee.toDouble())
            .put("mk", d.makeup.toDouble()).put("auto", d.auto).put("mix", d.mix.toDouble()).put("style", d.style))
        o.put("dyn", dyns)
        val l = Mix.lim
        o.put("lim", JSONObject().put("on", l.on).put("gain", l.gain.toDouble()).put("ceil", l.ceiling.toDouble())
            .put("rel", l.release.toDouble()).put("la", l.lookahead.toDouble()).put("style", l.style))
        return o
    }

    // ---- Playlist: pattern and pad clips are references; file clips keep the file's path.
    private fun playlistJson(): JSONObject {
        val o = JSONObject()
        o.put("active", Playlist.active)
        o.put("loop", Playlist.loop)
        o.put("start", Playlist.startStep)
        o.put("snap", Playlist.snap)
        o.put("mute", JSONArray(Playlist.trackMute.toList()))
        o.put("route", JSONArray(Playlist.route.toList()))
        val a = JSONArray()
        for (c in Playlist.clips) {
            val j = JSONObject().put("k", c.kind).put("t", c.track).put("s", c.start).put("l", c.len)
                .put("o", c.offset).put("m", c.mute).put("n", c.name)
            when (c.kind) {
                Clip.PATTERN -> j.put("p", c.pattern)
                Clip.PAD -> j.put("b", c.bank).put("pd", c.pad)
                else -> j.put("f", c.file ?: "")
            }
            a.put(j)
        }
        o.put("clips", a)
        return o
    }

    private fun loadPlaylist(o: JSONObject?) {
        Playlist.reset()
        if (o == null) return
        Playlist.loop = o.optBoolean("loop", true)
        Playlist.startStep = o.optInt("start", 0).coerceAtLeast(0)
        Playlist.snap = o.optInt("snap", 0).coerceIn(0, 2)
        o.optJSONArray("mute")?.let { a -> for (i in 0 until minOf(a.length(), Playlist.TRACKS)) Playlist.trackMute[i] = a.optBoolean(i) }
        o.optJSONArray("route")?.let { a -> for (i in 0 until minOf(a.length(), Playlist.TRACKS)) Playlist.route[i] = a.optInt(i, i % 10).coerceIn(0, 9) }
        val list = ArrayList<Clip>()
        val toDecode = ArrayList<Clip>()
        val a = o.optJSONArray("clips")
        if (a != null) for (i in 0 until a.length()) {
            val j = a.optJSONObject(i) ?: continue
            val k = j.optInt("k", 0)
            val t = j.optInt("t", 0).coerceIn(0, Playlist.TRACKS - 1)
            val st = j.optInt("s", 0).coerceAtLeast(0)
            val l = j.optInt("l", 16).coerceAtLeast(1)
            val c = when (k) {
                Clip.PATTERN -> Clip(k, t, st, l, pattern = j.optInt("p", 0).coerceIn(0, Seq.PATTERNS - 1))
                Clip.PAD -> Clip(k, t, st, l, bank = j.optInt("b", 0).coerceIn(0, Thor.BANKS - 1), pad = j.optInt("pd", 0).coerceIn(0, Thor.PADS - 1))
                else -> Clip(Clip.FILE, t, st, l, file = j.optString("f", ""))
            }
            c.offset = j.optInt("o", 0).coerceAtLeast(0)
            c.mute = j.optBoolean("m", false)
            c.name = j.optString("n", "")
            list.add(c)
            if (c.kind == Clip.FILE) toDecode.add(c)
        }
        Playlist.clips = list.toTypedArray()
        Playlist.active = o.optBoolean("active", false) && list.isNotEmpty()
        // audio files decode in the background; the clips fill in when ready
        if (toDecode.isNotEmpty()) io.execute {
            val cache = HashMap<String, Sample?>()
            for (c in toDecode) {
                val path = c.file ?: continue
                val s = cache.getOrPut(path) { decodeFile(File(path), Thor.sr)?.let { Sample(it, Thor.sr) } }
                c.sample = s
            }
        }
    }

    private fun loadMix(o: JSONObject?) {
        Mix.reset()
        if (o == null) return
        fun floats(key: String, into: FloatArray) {
            val a = o.optJSONArray(key) ?: return
            for (i in 0 until minOf(a.length(), into.size)) into[i] = a.optDouble(i, into[i].toDouble()).toFloat()
        }
        floats("level", Mix.level)
        floats("pan", Mix.pan)
        floats("sendA", Mix.sendA)
        floats("sendB", Mix.sendB)
        o.optJSONArray("mute")?.let { a -> for (i in 0 until minOf(a.length(), Mix.mute.size)) Mix.mute[i] = a.optBoolean(i) }
        o.optJSONArray("solo")?.let { a -> for (i in 0 until minOf(a.length(), Mix.solo.size)) Mix.solo[i] = a.optBoolean(i) }
        val names = o.optJSONArray("insertN")
        if (names != null) {
            for (i in 0 until minOf(names.length(), Mix.insert.size)) Mix.insert[i] = FxLib.indexOf(names.optString(i, "OFF"))
        } else o.optJSONArray("insert")?.let { a ->
            // v1.0/1.1: OFF, LO-FI, DRIVE, LPF, HPF, VINYL
            for (i in 0 until minOf(a.length(), Mix.insert.size)) {
                when (a.optInt(i)) {
                    1 -> Mix.insert[i] = FxLib.indexOf("LO-FI")
                    2 -> Mix.insert[i] = FxLib.indexOf("WARM SATURATOR")
                    3 -> { Mix.insert[i] = FxLib.indexOf("FILTER+DRIVE"); Mix.insertX[i] = -0.5f }
                    4 -> { Mix.insert[i] = FxLib.indexOf("FILTER+DRIVE"); Mix.insertX[i] = 0.5f }
                    5 -> Mix.insert[i] = FxLib.indexOf("VINYL SIM 2")
                    else -> Mix.insert[i] = -1
                }
            }
        }
        floats("insertX", Mix.insertX)
        floats("insertY", Mix.insertY)
        Mix.delayDiv = o.optInt("delayDiv", 1).coerceIn(0, Mix.DELAY_DIVS.size - 1)
        Mix.delayFb = o.optDouble("delayFb", 0.45).toFloat()
        Mix.reverbSize = o.optDouble("reverb", 0.6).toFloat()
        Mix.comp = o.optDouble("comp", 0.3).toFloat()
        o.optJSONArray("eq")?.let { a ->
            for (i in 0 until minOf(a.length(), Mix.STRIPS)) {
                val e = a.optJSONObject(i) ?: continue
                val st = Mix.eq[i]
                st.on = e.optBoolean("on", true)
                val bands = e.optJSONArray("b") ?: continue
                for (k in 0 until minOf(bands.length(), st.bands.size)) {
                    val b = bands.optJSONArray(k) ?: continue
                    val band = st.bands[k]
                    band.on = b.optInt(0) == 1
                    band.type = b.optInt(1, band.type).coerceIn(0, 5)
                    band.freq = b.optDouble(2, band.freq.toDouble()).toFloat().coerceIn(20f, 20000f)
                    band.gain = b.optDouble(3, band.gain.toDouble()).toFloat().coerceIn(-24f, 24f)
                    band.q = b.optDouble(4, band.q.toDouble()).toFloat().coerceIn(0.1f, 18f)
                }
                st.touch()
            }
        }
        val dyns = o.optJSONArray("dyn")
        if (dyns != null) {
            for (i in 0 until minOf(dyns.length(), Mix.STRIPS)) {
                val d = dyns.optJSONObject(i) ?: continue
                val st = Mix.dyn[i]
                st.on = d.optBoolean("on", false)
                st.threshold = d.optDouble("thr", -18.0).toFloat()
                st.ratio = d.optDouble("ratio", 3.0).toFloat()
                st.attack = d.optDouble("atk", 10.0).toFloat()
                st.release = d.optDouble("rel", 120.0).toFloat()
                st.knee = d.optDouble("knee", 6.0).toFloat()
                st.makeup = d.optDouble("mk", 0.0).toFloat()
                st.auto = d.optBoolean("auto", true)
                st.mix = d.optDouble("mix", 1.0).toFloat()
                st.style = d.optInt("style", 0)
            }
        } else {
            // v1.0-1.3 projects: the old one-knob master compressor
            val m = Mix.dyn[Mix.MASTER]
            m.on = Mix.comp > 0.01f
            m.threshold = -4f - Mix.comp * 20f
            m.ratio = 4f
        }
        o.optJSONObject("lim")?.let { l ->
            val st = Mix.lim
            st.on = l.optBoolean("on", true)
            st.gain = l.optDouble("gain", 0.0).toFloat()
            st.ceiling = l.optDouble("ceil", -0.3).toFloat()
            st.release = l.optDouble("rel", 60.0).toFloat()
            st.lookahead = l.optDouble("la", 1.5).toFloat()
            st.style = l.optInt("style", 0)
        }
    }
}

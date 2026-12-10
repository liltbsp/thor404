package com.merchdept.thor404

import android.content.Context
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * DIG: crate digging inside THOR-404. NEXT RECORD finds a random record on Discogs that matches the
 * filters, pulls its audio (YouTube, else archive.org, else a 30 s preview: see [AudioSources]), splits it into stems,
 * finds the tempo, key and 7 chops, and locks them to the project tempo.
 */
object Dig {
    val COUNTRIES = arrayOf("ANY", "US", "UK", "Brazil", "Japan", "Nigeria", "France", "Jamaica", "Germany", "Italy",
        "Ghana", "Ethiopia", "Turkey", "India", "Mexico", "Colombia", "Cuba", "Peru", "Thailand", "Indonesia", "South Africa", "Greece")
    val STYLES = arrayOf("ANY", "Soul", "Funk", "Jazz-Funk", "Disco", "Boogie", "Latin Jazz", "Bossa Nova", "MPB", "Afrobeat",
        "Highlife", "Psychedelic Rock", "Library", "Soundtrack", "Reggae", "Dub", "Gospel", "Rhythm & Blues", "Jazz", "Blues",
        "Hip Hop", "Electro", "Synth-pop", "Ambient", "Salsa", "Cumbia", "Kayōkyoku")
    val STEMS = arrayOf("VOX", "DRUMS", "BASS", "MUSIC")
    const val YEAR_MIN = 1900
    val YEAR_MAX: Int get() = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
    const val MAX_SECONDS = 240
    val STEPS = arrayOf("FIND", "FETCH", "SPLIT", "CHOP", "LOCK")

    // ---- filters and settings (saved)
    @Volatile var country = 0
    @Volatile var style = 2
    @Volatile var yearFrom = 1965
    @Volatile var yearTo = 1979
    @Volatile var obscurity = 0.7f
    @Volatile var sepMode = VocalSep.QUICK
    /** 0: Discogs (+ YouTube / archive.org / previews), 1: audio files on the Thor (Music, Download, Packs, Recordings). */
    @Volatile var source = 0
    val SOURCES = arrayOf("DISCOGS", "MY FILES")

    // ---- what's loaded
    class Meta(val title: String, val artist: String, val year: Int, val country: String, val styles: List<String>,
               val format: String, val id: Long, val videoId: String, val track: String,
               /** Where the audio came from: YOUTUBE, ARCHIVE.ORG, ITUNES PREVIEW · 30 S ... */
               val via: String = "")

    class Loaded(
        val meta: Meta, val file: File, val grid: DigAnalysis.Grid, val keyRoot: Int, val minor: Boolean,
        val stems: Array<FloatArray?>, val peaks: FloatArray, val seconds: Float, @Volatile var chops: List<DigAnalysis.Chop>,
        val hasVox: Boolean
    ) {
        @Volatile var pads: Array<FloatArray?> = arrayOfNulls(7)
        @Volatile var tempoMul = 1.0
        val srcBpm: Double get() = grid.bpm * tempoMul
    }

    class CrateItem(val meta: Meta, val file: File) { @Volatile var kept = "" }

    @Volatile var current: Loaded? = null
    val crate = ArrayList<CrateItem>()
    private val seen = HashSet<Long>()
    val stemOn = booleanArrayOf(true, true, true, true)
    @Volatile var semis = 0
    @Volatile var keyLock = true
    @Volatile var lockedBpm = 0.0

    // ---- progress
    @Volatile var busy = false
    @Volatile var step = -1
    @Volatile var stepProgress = 0f
    @Volatile var status = ""
    @Volatile var error = ""
    @Volatile var pending: Meta? = null
    @Volatile var cancel = false
    @Volatile var modelProgress = -1f
    @Volatile var account = ""

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "thor404-dig").apply { priority = Thread.NORM_PRIORITY - 1 } }

    // ---------------------------------------------------------------- settings

    private fun prefs() = Storage.appContext.getSharedPreferences("dig", Context.MODE_PRIVATE)

    fun load() {
        try {
            val p = prefs()
            Discogs.token = p.getString("token", "") ?: ""
            country = p.getInt("country", 0).coerceIn(0, COUNTRIES.size - 1)
            style = p.getInt("style", 2).coerceIn(0, STYLES.size - 1)
            yearFrom = p.getInt("yearFrom", 1965)
            yearTo = p.getInt("yearTo", 1979)
            obscurity = p.getFloat("obscurity", 0.7f)
            sepMode = p.getInt("sep", VocalSep.QUICK).coerceIn(0, 2)
            source = p.getInt("source", 0).coerceIn(0, 1)
            account = p.getString("account", "") ?: ""
        } catch (e: Exception) { }
    }

    fun save() {
        try {
            prefs().edit().putString("token", Discogs.token).putInt("country", country).putInt("style", style)
                .putInt("yearFrom", yearFrom).putInt("yearTo", yearTo).putFloat("obscurity", obscurity)
                .putInt("sep", sepMode).putInt("source", source).putString("account", account).apply()
        } catch (e: Exception) { }
    }

    /** Use a pasted Discogs token: checks it and remembers the account name. */
    fun setToken(t: String) {
        val tok = t.trim()
        if (tok.length < 20 || tok.contains(' ')) { Thor.toast("THAT DOESN'T LOOK LIKE A DISCOGS TOKEN"); return }
        Discogs.token = tok
        account = ""
        save()
        worker.execute {
            try {
                account = Discogs.whoAmI()
                save()
                Thor.toast("DISCOGS: SIGNED IN AS ${account.uppercase(Locale.US)}")
            } catch (e: Exception) {
                Thor.toast("DISCOGS TOKEN DIDN'T WORK")
            }
        }
    }

    fun downloadModel() {
        if (modelProgress >= 0f) return
        modelProgress = 0f
        worker.execute {
            try {
                VocalSep.downloadModel { modelProgress = it }
                Thor.toast("HQ VOCAL MODEL READY")
                sepMode = VocalSep.HQ
                save()
            } catch (e: Exception) {
                Thor.toast("MODEL DOWNLOAD FAILED")
            }
            modelProgress = -1f
        }
    }

    // ---------------------------------------------------------------- digging

    fun next() {
        if (busy) return
        if (source == 1) return nextLocal()
        if (Discogs.token.isEmpty()) { error = "ADD YOUR DISCOGS TOKEN IN SETUP"; Thor.toast(error); return }
        start()
        worker.execute {
            try {
                var tries = 0
                while (tries < 4 && !cancel) {
                    tries++
                    step = 0; stepProgress = 0f
                    val rec = Discogs.dig(COUNTRIES[country], STYLES[style], min(yearFrom, yearTo), max(yearFrom, yearTo), obscurity, seen) {
                        status = it
                    } ?: throw IllegalStateException("NOTHING FOUND · WIDEN THE FILTERS")
                    seen.add(rec.id)
                    pending = Meta(rec.title, rec.artist, rec.year, rec.country, rec.styles, rec.format, rec.id, rec.videoId, rec.track)
                    step = 1; stepProgress = 0f; status = "PULLING THE AUDIO"
                    val got = AudioSources.fetch(rec, cacheDir(), { status = it }) { stepProgress = it * 0.8f }
                    if (got == null) { status = "NO AUDIO FOR THIS ONE · NEXT"; continue }
                    val meta = Meta(rec.title, rec.artist, rec.year, rec.country, rec.styles, rec.format, rec.id, rec.videoId, rec.track, got.via)
                    pending = meta
                    process(meta, got.file)
                    return@execute
                }
                if (!cancel) throw IllegalStateException("NO AUDIO FOUND · " + AudioSources.lastWhy.ifEmpty { "TRY MY FILES" })
            } catch (e: Exception) {
                fail(e.message ?: "DIG FAILED")
            } catch (e: OutOfMemoryError) {
                fail("RECORD TOO BIG FOR MEMORY")
            } finally {
                busy = false
            }
        }
    }

    /** Dig through audio files already on the Thor. */
    private fun nextLocal() {
        start()
        worker.execute {
            try {
                step = 0; status = "LOOKING THROUGH YOUR FILES"
                val roots = Storage.deviceRoots().map { it.second }.filter { it.name != "0" } + listOf(Storage.packs, Storage.recordings)
                val found = ArrayList<File>()
                fun walk(d: File, depth: Int) {
                    if (depth > 4 || found.size > 5000) return
                    val list = try { d.listFiles() } catch (e: Exception) { null } ?: return
                    for (f in list) {
                        if (f.isDirectory) { if (!f.name.startsWith(".") && f.name != "Android") walk(f, depth + 1) }
                        else if (Storage.isAudio(f) && f.length() > 200_000) found.add(f)
                    }
                }
                for (r in roots) if (r.isDirectory) walk(r, 0)
                val fresh = found.filter { (it.absolutePath.hashCode().toLong()) !in seen }
                val f = (fresh.ifEmpty { found }).randomOrNull() ?: throw IllegalStateException("NO AUDIO FILES FOUND (MUSIC / DOWNLOAD)")
                val id = f.absolutePath.hashCode().toLong()
                seen.add(id)
                val meta = Meta(f.nameWithoutExtension, f.parentFile?.name ?: "", 0, "", emptyList(), f.extension.uppercase(Locale.US), id, "", "")
                pending = meta
                process(meta, f)
            } catch (e: Exception) {
                fail(e.message ?: "DIG FAILED")
            } catch (e: OutOfMemoryError) {
                fail("FILE TOO BIG FOR MEMORY")
            } finally {
                busy = false
            }
        }
    }

    /** Go back to a record in the crate (audio is cached, so no network). */
    fun reopen(item: CrateItem) {
        if (busy) return
        if (!item.file.isFile) { Thor.toast("THAT RECORD'S AUDIO IS GONE"); return }
        start()
        worker.execute {
            try {
                pending = item.meta
                process(item.meta, item.file)
            } catch (e: Exception) {
                fail(e.message ?: "COULDN'T OPEN IT")
            } catch (e: OutOfMemoryError) {
                fail("RECORD TOO BIG FOR MEMORY")
            } finally {
                busy = false
            }
        }
    }

    private fun start() {
        busy = true
        cancel = false
        error = ""
        status = ""
        step = 0
        stepProgress = 0f
        pending = null
        Thor.engine.digStopAll()
    }

    private fun fail(msg: String) {
        error = msg.uppercase(Locale.US).take(60)
        step = -1
        Thor.toast(error)
    }

    fun stop() { cancel = true }

    private fun cacheDir(): File = File(Storage.appContext.cacheDir, "dig").also { it.mkdirs() }

    private fun process(meta: Meta, f: File) {
        val sr = Thor.sr
        step = 1; status = "DECODING"; stepProgress = 0.85f
        val dec = Storage.decodeStereo(f, sr, MAX_SECONDS) ?: throw IllegalStateException("COULDN'T DECODE THE AUDIO")
        val mid = dec.first
        var side: FloatArray? = dec.second
        if (mid.size < sr * 5) throw IllegalStateException("TOO SHORT")
        val peaks = FloatArray(400)
        val per = max(1, mid.size / peaks.size)
        for (i in peaks.indices) {
            var m = 0f
            val s0 = i * per
            for (k in s0 until min(mid.size, s0 + per) step 4) m = max(m, abs(mid[k]))
            peaks[i] = m
        }
        if (cancel) return
        // stems
        step = 2; stepProgress = 0f; status = "DRUMS · BASS · MUSIC"
        val split = Dsp.splitStems(mid, sr) { stepProgress = it * (if (sepMode == VocalSep.OFF) 1f else 0.5f) }
        val drums = split[0]
        val bass = split[1]
        var music = split[2]
        var vox: FloatArray? = null
        if (sepMode != VocalSep.OFF && !cancel) {
            val sd = side ?: FloatArray(mid.size)
            if (sepMode == VocalSep.HQ && VocalSep.hasModel()) {
                status = "VOCALS · HQ (TAKES A WHILE)"
                vox = try {
                    VocalSep.hq(mid, sd, sr, { stepProgress = 0.5f + it * 0.5f }, { cancel })
                } catch (e: Throwable) {
                    Thor.toast("HQ VOCALS FAILED · USING QUICK"); null
                }
                vox?.let { v -> // vocals from the model; everything that isn't drums, bass or voice is music
                    for (i in music.indices) music[i] = mid[i] - drums[i] - bass[i] - v[i]
                }
            }
            if (vox == null) {
                status = "VOCALS · QUICK"
                vox = VocalSep.quick(mid, sd, music, sr) { stepProgress = 0.5f + it * 0.5f }
                if (vox == null) Thor.toast("MONO RECORD · QUICK CAN'T FIND VOCALS (TRY HQ)")
                vox?.let { v -> for (i in music.indices) music[i] -= v[i] }
            }
        }
        side = null
        if (cancel) return
        // tempo, key, chops
        step = 3; stepProgress = 0.2f; status = "TEMPO · KEY · CHOPS"
        val env = DigAnalysis.onsetEnvelope(mid)
        val grid = DigAnalysis.grid(mid, sr, env)
        stepProgress = 0.5f
        val (root, minor) = DigAnalysis.key(mid, sr)
        stepProgress = 0.7f
        val chops = DigAnalysis.chops(mid, drums, env, grid, meta.id xor System.nanoTime())
        val stems = arrayOf(vox, drums, bass, music)
        val loaded = Loaded(meta, f, grid, root, minor, stems, peaks, mid.size / sr.toFloat(), chops, vox != null)
        if (vox == null) stemOn[0] = true
        // lock to the project tempo
        step = 4; stepProgress = 0f; status = "LOCKING TO ${String.format(Locale.US, "%.1f", Thor.engine.bpm)} BPM"
        renderPads(loaded)
        current = loaded
        if (crate.none { it.file == f }) {
            crate.add(0, CrateItem(meta, f))
            trimCache()
        }
        step = -1
        status = ""
    }

    private fun renderPads(l: Loaded) {
        val bpm = Thor.engine.bpm.toDouble()
        val g = DigAnalysis.Grid(l.srcBpm, l.grid.firstBeat, l.grid.sr)
        val out = arrayOfNulls<FloatArray>(7)
        for ((i, c) in l.chops.withIndex()) {
            if (i >= 7) break
            out[i] = if (keyLock) DigAnalysis.render(l.stems, stemOn, c, g, bpm, semis)
                     else renderVinyl(l, c, g, bpm)
            stepProgress = (i + 1) / 7f
        }
        l.pads = out
        lockedBpm = bpm
    }

    /** KEY LOCK off: speed the record up or down like a turntable (pitch follows tempo). */
    private fun renderVinyl(l: Loaded, c: DigAnalysis.Chop, g: DigAnalysis.Grid, bpm: Double): FloatArray {
        val raw = DigAnalysis.render(l.stems, stemOn, c, g, g.bpm, 0)
        val rate = bpm / g.bpm * Math.pow(2.0, semis / 12.0)
        val y = Storage.resample(raw, (g.sr * rate).toInt(), g.sr)
        val target = (c.bars * 4 * 60.0 / bpm * g.sr).toInt()
        return if (y.size >= target) y.copyOf(target) else y.copyOf(target)
    }

    /** Stems, pitch, key lock or the project tempo changed: rebuild the 7 pads. */
    /**
     * REROLL: a new chop for pad [i] from the same record: same length and kind, on the beat grid,
     * somewhere loud enough and not overlapping the other pads' chops.
     */
    fun reroll(i: Int): Boolean {
        val l = current ?: return false
        if (busy || i !in l.chops.indices) return false
        val old = l.chops[i]
        val sr = l.grid.sr
        val total = (l.seconds * sr).toLong()
        val unit = if (old.bars < 1.0) l.grid.beat else l.grid.bar
        val len = old.bars * l.grid.bar
        val first = l.grid.firstBeat.toDouble()
        val maxPk = (l.peaks.maxOrNull() ?: 1f).coerceAtLeast(1e-4f)
        fun energy(s: Double, e: Double): Float {
            val a = ((s / total) * l.peaks.size).toInt().coerceIn(0, l.peaks.size - 1)
            val b = ((e / total) * l.peaks.size).toInt().coerceIn(a + 1, l.peaks.size)
            var m = 0f
            for (k in a until b) m += l.peaks[k]
            return m / (b - a) / maxPk
        }
        val cands = ArrayList<Int>()
        var s = first
        while (s + len < total) {
            val e = s + len
            val overlaps = l.chops.withIndex().any { (k, c) -> k != i && s < c.start + c.bars * l.grid.bar && e > c.start }
            if (!overlaps && abs(s - old.start) > unit * 0.5 && energy(s, e) > 0.35f) cands.add(s.toInt())
            s += unit
        }
        if (cands.isEmpty()) { Thor.toast("NO OTHER SPOT ON THIS RECORD"); return false }
        val pick = cands[java.util.Random(System.nanoTime()).nextInt(cands.size)]
        val rev = old.kind == DigAnalysis.Chop.WILD && java.util.Random(System.nanoTime() xor 77).nextInt(3) == 0
        l.chops = l.chops.toMutableList().also { it[i] = DigAnalysis.Chop(pick, old.bars, old.kind, rev) }
        rerender()
        Thor.toast("PAD ${i + 1}: NEW ${old.label} AT ${pick / sr / 60}:${((pick / sr) % 60).toString().padStart(2, '0')}")
        return true
    }

    fun rerender() {
        val l = current ?: return
        if (busy) return
        busy = true
        worker.execute {
            try { renderPads(l) } catch (e: Throwable) { } finally { busy = false }
        }
    }

    private fun trimCache() {
        while (crate.size > 24) {
            val old = crate.removeAt(crate.size - 1)
            if (current?.file != old.file) old.file.delete()
        }
    }

    // ---------------------------------------------------------------- keeping

    /** Pads 1-7 get the chops, pads 9-12 the four stems (16 bars from the first loop). */
    fun keep(bank: Int) {
        val l = current ?: return
        val sr = Thor.sr
        val name = "DIG"
        for (i in 0 until 7) {
            val d = l.pads[i] ?: continue
            val pad = Thor.pads[bank][i]
            Thor.markUndo(pad)
            pad.assign(Sample(d, sr), "${l.chops[i].label} ${i + 1}", if (l.chops[i].kind == DigAnalysis.Chop.BREAK) 1 else 2)
        }
        val from = l.chops.minOf { it.start }.coerceAtLeast(0)
        val len = (16 * l.grid.bar).toInt()
        for (k in 0 until 4) {
            val st = l.stems[k] ?: continue
            val a = from.coerceAtMost(max(0, st.size - 1))
            val b = min(st.size, a + len)
            val pad = Thor.pads[bank][8 + k]
            Thor.markUndo(pad)
            pad.assign(Sample(st.copyOfRange(a, b), sr), "${STEMS[k]} ${l.srcBpm.toInt()}", if (k == 1) 1 else 2)
        }
        crate.firstOrNull { it.file == l.file }?.kept = "KEPT > BANK ${Thor.bankName(bank)}"
        Thor.toast("$name > BANK ${Thor.bankName(bank)} (PADS 1-7 + STEMS 9-12)")
    }

    /** Chops and full stems as WAV files in a new pack folder. */
    fun exportWav() {
        val l = current ?: return
        if (busy) return
        busy = true
        Thor.busy = "SAVING WAVS"
        Storage.io.execute {
            try {
                val dir = Storage.uniqueDir(Storage.packs, "DIG ${Storage.safe(l.meta.artist)} - ${Storage.safe(l.meta.title)}".take(48))
                for (i in 0 until 7) l.pads[i]?.let { Storage.writeWav(File(dir, String.format(Locale.US, "%02d %s.wav", i + 1, l.chops[i].label)), it, Thor.sr) }
                for (k in 0 until 4) l.stems[k]?.let { Storage.writeWav(File(dir, "${STEMS[k]}.wav"), it, Thor.sr) }
                Thor.toast("SAVED TO PACKS/${dir.name}")
            } catch (e: Exception) {
                Thor.toast("SAVE FAILED")
            }
            Thor.busy = ""
            busy = false
        }
    }

    fun keyText(l: Loaded): String {
        val r = ((l.keyRoot + semis) % 12 + 12) % 12
        return DigAnalysis.keyName(r, l.minor)
    }
}

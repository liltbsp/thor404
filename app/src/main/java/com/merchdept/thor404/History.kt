package com.merchdept.thor404

import android.os.SystemClock

/**
 * Project-wide undo / redo.
 *
 * Rather than every editor recording its own steps, the history takes a snapshot of the project
 * (patterns, pattern sequencer, playlist, mixer, pads and synth patches, tempo and key) a moment
 * after each gesture ends. If anything changed, that snapshot becomes a new step, labelled with
 * what changed. Undo and redo restore whole snapshots; unchanged parts are shared between steps.
 */
object History {
    private const val MAX_STEPS = 100
    /** Memory that replaced samples kept alive only by the history may use (floats). */
    private const val SAMPLE_BUDGET = 48L * 1024 * 1024
    private const val SETTLE_MS = 350L
    private const val FORCE_MS = 2000L

    private class PadSnap(
        val st: PadState, val mute: Boolean, val cut: Boolean, val synthV: FloatArray?, val synthName: String?
    )

    private class Snap(
        val lens: IntArray,
        val events: Array<Array<Ev>>,
        val song: IntArray,
        val swing: Int,
        val songMode: Boolean,
        val halfTime: Boolean,
        val clips: Array<Clip>,
        val trackMute: BooleanArray,
        val route: IntArray,
        val plLoop: Boolean,
        val mix: String,
        val pads: Array<PadSnap>,
        val bpm: Float,
        val root: Int,
        val scale: Int
    ) {
        var label = ""
    }

    private val steps = ArrayList<Snap>()
    /** Index of the step the project is at now. */
    private var at = -1

    @Volatile private var loading = 0
    @Volatile private var dirty = false
    @Volatile private var lastPoke = 0L
    @Volatile private var firstPoke = 0L
    @Volatile private var pointers = 0
    @Volatile private var resetPending = true

    val canUndo: Boolean get() = at > 0
    val canRedo: Boolean get() = at in 0 until steps.size - 1

    // ---------------------------------------------------------------- input hooks

    /** Any input happened: check for changes once things settle. */
    fun poke() {
        val now = SystemClock.uptimeMillis()
        if (!dirty) firstPoke = now
        dirty = true
        lastPoke = now
    }

    /** Touch bookkeeping (both screens): never snapshot in the middle of a drag. */
    fun touch(down: Boolean, cancelAll: Boolean = false) {
        pointers = when {
            cancelAll -> 0
            down -> pointers + 1
            else -> (pointers - 1).coerceAtLeast(0)
        }
        poke()
    }

    /** Called every frame on the UI thread. */
    fun tick(now: Long) {
        if (loading > 0) return
        if (resetPending) {
            resetPending = false
            steps.clear()
            at = -1
            steps.add(capture(null))
            at = 0
            dirty = false
            return
        }
        if (!dirty || pointers > 0) return
        if (now - lastPoke < SETTLE_MS && now - firstPoke < FORCE_MS) return
        dirty = false
        settle()
    }

    /** A project load starts / ends (any thread): the history starts again afterwards. */
    fun beginLoad() { loading++ }
    fun endLoad() { loading = (loading - 1).coerceAtLeast(0); resetPending = true }
    fun reset() { resetPending = true }

    // ---------------------------------------------------------------- steps

    /** Record the current state as a new step if it differs from the step we are at. */
    fun settle(label: String? = null): Boolean {
        if (loading > 0 || at < 0) return false
        val cur = steps[at]
        val now = capture(cur)
        val what = diff(cur, now) ?: return false
        now.label = label ?: what
        while (steps.size > at + 1) steps.removeAt(steps.size - 1)
        steps.add(now)
        at = steps.size - 1
        trim()
        return true
    }

    fun undo() {
        settle()
        if (!canUndo) { Thor.toast("NOTHING TO UNDO"); return }
        val label = steps[at].label
        at--
        apply(steps[at])
        Thor.toast("UNDO · $label")
    }

    fun redo() {
        settle()
        if (!canRedo) { Thor.toast("NOTHING TO REDO"); return }
        at++
        apply(steps[at])
        Thor.toast("REDO · ${steps[at].label}")
    }

    /** What undo / redo would change, for the status bar. */
    fun undoLabel(): String = if (canUndo) steps[at].label else ""
    fun redoLabel(): String = if (canRedo) steps[at + 1].label else ""

    // ---------------------------------------------------------------- capture / compare

    private fun capture(prev: Snap?): Snap {
        val n = Seq.PATTERNS
        val lens = IntArray(n) { Seq.patterns[it].length }
        val events = Array(n) { i ->
            val e = Seq.patterns[i].events
            val p = prev?.events?.get(i)
            if (p != null && p.contentEquals(e)) p else e.copyOf()
        }
        val clipsNow = Playlist.clips
        val clips = if (prev != null && sameClips(prev.clips, clipsNow)) prev.clips else Array(clipsNow.size) { clipsNow[it].copy() }
        val pads = Array(Thor.BANKS * Thor.PADS) { k ->
            val pad = Thor.pads[k / Thor.PADS][k % Thor.PADS]
            val p = prev?.pads?.get(k)
            if (p != null && samePad(p, pad)) p else PadSnap(pad.snapshot(), pad.mute, pad.cut, pad.synth?.v?.copyOf(), pad.synth?.name)
        }
        val mix = Storage.mixState()
        return Snap(
            lens, events, Seq.song.copyOf(), Seq.swing, Seq.songMode, Seq.halfTime,
            clips, Playlist.trackMute.copyOf(), Playlist.route.copyOf(), Playlist.loop,
            if (prev != null && prev.mix == mix) prev.mix else mix,
            pads, Thor.engine.bpm, Key.root, Key.scale
        )
    }

    private fun sameClip(a: Clip, b: Clip) = a.kind == b.kind && a.track == b.track && a.start == b.start && a.len == b.len &&
        a.pattern == b.pattern && a.bank == b.bank && a.pad == b.pad && a.file == b.file && a.offset == b.offset &&
        a.name == b.name && a.mute == b.mute

    private fun sameClips(a: Array<Clip>, b: Array<Clip>): Boolean {
        if (a.size != b.size) return false
        for (i in a.indices) if (!sameClip(a[i], b[i])) return false
        return true
    }

    private fun samePad(s: PadSnap, p: Pad): Boolean {
        val st = s.st
        if (st.sample !== p.sample || st.name != p.name || st.kind != p.kind || st.builtin != p.builtin) return false
        if (st.start != p.start || st.end != p.end || st.loopStart != p.loopStart || st.mode != p.mode) return false
        if (st.pitch != p.pitch || st.gain != p.gain || st.chromatic != p.chromatic || s.mute != p.mute || s.cut != p.cut) return false
        if (!st.slices.contentEquals(p.slices)) return false
        val syn = p.synth
        if ((syn == null) != (s.synthV == null)) return false
        if (syn != null && (!syn.v.contentEquals(s.synthV) || syn.name != s.synthName)) return false
        return true
    }

    /** What changed between two snapshots, or null if nothing did. */
    private fun diff(a: Snap, b: Snap): String? {
        val parts = ArrayList<String>()
        val pats = (0 until Seq.PATTERNS).filter { a.lens[it] != b.lens[it] || a.events[it] !== b.events[it] }
        if (pats.size == 1) parts.add("PATTERN ${pats[0] + 1}") else if (pats.isNotEmpty()) parts.add("PATTERNS")
        if (!a.song.contentEquals(b.song) || a.songMode != b.songMode) parts.add("PATTERN SEQ")
        if (a.swing != b.swing) parts.add("SWING")
        if (a.halfTime != b.halfTime) parts.add("HALF TIME")
        if (a.clips !== b.clips || !a.trackMute.contentEquals(b.trackMute) || !a.route.contentEquals(b.route) || a.plLoop != b.plLoop) parts.add("PLAYLIST")
        if (a.mix !== b.mix) parts.add("MIXER")
        val pads = a.pads.indices.filter { a.pads[it] !== b.pads[it] }
        if (pads.size == 1) {
            val k = pads[0]
            val x = a.pads[k]
            val y = b.pads[k]
            val label = Thor.bankName(k / Thor.PADS) + (k % Thor.PADS + 1).toString().padStart(2, '0')
            val synthOnly = x.synthV != null && y.synthV != null && x.st.name == y.st.name && x.st.sample === y.st.sample
            parts.add(if (synthOnly) "SYNTH $label" else "PAD $label")
        } else if (pads.isNotEmpty()) parts.add("PADS")
        if (a.bpm != b.bpm) parts.add("TEMPO")
        if (a.root != b.root || a.scale != b.scale) parts.add("KEY")
        if (parts.isEmpty()) return null
        return if (parts.size <= 2) parts.joinToString(" + ") else "${parts[0]} + ${parts.size - 1} MORE"
    }

    // ---------------------------------------------------------------- restore

    private fun apply(s: Snap) {
        for (i in 0 until Seq.PATTERNS) {
            val p = Seq.patterns[i]
            p.events = s.events[i].copyOf()
            p.length = s.lens[i]
        }
        Seq.song = s.song.copyOf()
        Seq.songIndex = Seq.songIndex.coerceIn(0, maxOf(0, Seq.song.size - 1))
        Seq.songCursor = Seq.songCursor.coerceIn(0, maxOf(0, Seq.song.size - 1))
        Seq.swing = s.swing
        Seq.songMode = s.songMode
        Seq.halfTime = s.halfTime
        // playlist: keep samples that finished loading since the snapshot
        val live = Playlist.clips
        Playlist.clips = Array(s.clips.size) { i ->
            val c = s.clips[i].copy()
            if (c.kind == Clip.FILE && c.sample == null) c.sample = live.firstOrNull { it.file == c.file && it.sample != null }?.sample
            c
        }
        System.arraycopy(s.trackMute, 0, Playlist.trackMute, 0, Playlist.TRACKS)
        System.arraycopy(s.route, 0, Playlist.route, 0, Playlist.TRACKS)
        Playlist.loop = s.plLoop
        Modes.playlist.sel = null
        Storage.restoreMix(s.mix)
        for (k in s.pads.indices) {
            val pad = Thor.pads[k / Thor.PADS][k % Thor.PADS]
            val ps = s.pads[k]
            if (samePad(ps, pad)) continue
            pad.restore(ps.st)
            pad.mute = ps.mute
            pad.cut = ps.cut
        }
        Thor.engine.bpm = s.bpm
        Key.root = s.root
        Key.scale = s.scale
        // the restored state is now the current step: re-capture so later compares see the live objects
        val again = capture(s)
        again.label = s.label
        steps[at] = again
        dirty = false
    }

    /** Keep the history within its step count and the memory of samples only it remembers. */
    private fun trim() {
        while (steps.size > MAX_STEPS) { steps.removeAt(0); at-- }
        while (steps.size > 2 && heldOnly() > SAMPLE_BUDGET) { steps.removeAt(0); at-- }
        if (steps.isNotEmpty()) steps[0].label = ""
    }

    private fun heldOnly(): Long {
        val onPads = HashSet<Sample>()
        for (b in Thor.pads) for (p in b) p.sample?.let { onPads.add(it) }
        val held = java.util.IdentityHashMap<Sample, Boolean>()
        for (s in steps) for (p in s.pads) p.st.sample?.let { if (it !in onPads) held[it] = true }
        var total = 0L
        for (s in held.keys) total += s.data.size.toLong()
        return total
    }
}

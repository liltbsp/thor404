package com.merchdept.thor404

import java.io.File
import kotlin.math.ceil
import kotlin.math.max

/**
 * One block on the playlist. Times are in sequencer steps (1/16 notes).
 * kind PATTERN plays a pattern (looping if the clip is longer than it);
 * kind PAD plays a pad's sample (its start..end region); kind FILE plays an audio file.
 */
class Clip(
    val kind: Int,
    @Volatile var track: Int,
    @Volatile var start: Int,
    @Volatile var len: Int,
    val pattern: Int = 0,
    val bank: Int = -1,
    val pad: Int = -1,
    val file: String? = null,
    @Volatile var sample: Sample? = null,
    @Volatile var offset: Int = 0,
    var name: String = "",
    @Volatile var mute: Boolean = false
) {
    val end: Int get() = start + len
    val isAudio: Boolean get() = kind != PATTERN

    fun copy(track: Int = this.track, start: Int = this.start): Clip =
        Clip(kind, track, start, len, pattern, bank, pad, file, sample, offset, name, mute)

    companion object {
        const val PATTERN = 0
        const val PAD = 1
        const val FILE = 2
    }
}

/**
 * The playlist: an FL Studio style arrangement of pattern and audio clips on 12 tracks.
 * When [active], START plays the playlist instead of the current pattern.
 */
object Playlist {
    const val TRACKS = 12
    val SNAPS = arrayOf("BAR", "BEAT", "STEP")
    val SNAP_STEPS = intArrayOf(16, 4, 1)

    @Volatile var active = false
    @Volatile var loop = true
    /** Copy-on-write: the audio thread reads this array while the UI swaps in new ones. */
    @Volatile var clips: Array<Clip> = emptyArray()
    val trackMute = BooleanArray(TRACKS)
    /** Mixer channel (bank A-J) each track's audio clips play through. */
    val route = IntArray(TRACKS) { it % 10 }
    /** Written by the engine: playhead in steps. */
    @Volatile var pos = 0.0
    /** Where the next play starts (set by tapping the ruler or PLAY HERE). */
    @Volatile var startStep = 0
    @Volatile var snap = 0

    val snapSteps: Int get() = SNAP_STEPS[snap.coerceIn(0, 2)]

    fun enable(on: Boolean) {
        active = on
        if (on) Seq.songMode = false
    }

    /** End of the arrangement, rounded up to a whole bar (at least one bar). */
    fun end(): Int {
        var e = 0
        for (c in clips) if (c.end > e) e = c.end
        return max(16, ((e + 15) / 16) * 16)
    }

    fun add(c: Clip) { clips = clips + c }

    fun remove(c: Clip) { clips = clips.filter { it !== c }.toTypedArray() }

    fun clear() { clips = emptyArray() }

    fun at(track: Int, step: Int): Clip? = clips.lastOrNull { it.track == track && step >= it.start && step < it.end }

    fun snapDown(step: Int): Int = Math.floorDiv(step, snapSteps) * snapSteps

    fun samplesPerStep(): Double {
        val bpm = Thor.engine.bpm * if (Seq.halfTime) 0.5f else 1f
        return Thor.sr * 60.0 / bpm / 4.0
    }

    /** The audio a clip plays: data, first and last sample index. */
    fun source(c: Clip): Triple<FloatArray, Int, Int>? = when (c.kind) {
        Clip.PAD -> {
            val p = Thor.pads.getOrNull(c.bank)?.getOrNull(c.pad)
            val s = p?.sample
            if (p == null || s == null) null
            else {
                val st = p.start.coerceIn(0, s.data.size - 1)
                val en = (if (p.end <= st + 1 || p.end > s.data.size) s.data.size else p.end)
                Triple(s.data, st, en)
            }
        }
        Clip.FILE -> c.sample?.let { Triple(it.data, 0, it.data.size) }
        else -> null
    }

    /** How many steps of audio a source has at the current tempo. */
    fun sourceSteps(c: Clip): Int {
        val src = source(c) ?: return 16
        return max(1, ceil((src.third - src.second) / samplesPerStep()).toInt())
    }

    fun newPatternClip(pattern: Int, track: Int, start: Int): Clip {
        val len = Seq.patterns[pattern.coerceIn(0, Seq.PATTERNS - 1)].length
        return Clip(Clip.PATTERN, track, start, len, pattern = pattern, name = "P${pattern + 1}")
    }

    fun newPadClip(bank: Int, pad: Int, track: Int, start: Int): Clip {
        val c = Clip(Clip.PAD, track, start, 16, bank = bank, pad = pad, name = Thor.pads[bank][pad].name)
        c.len = sourceSteps(c)
        return c
    }

    fun newFileClip(f: File, s: Sample, track: Int, start: Int): Clip {
        val c = Clip(Clip.FILE, track, start, 16, file = f.absolutePath, sample = s, name = Storage.prettyName(f))
        c.len = sourceSteps(c)
        return c
    }

    fun reset() {
        clips = emptyArray()
        active = false
        loop = true
        startStep = 0
        for (t in 0 until TRACKS) {
            trackMute[t] = false
            route[t] = t % 10
        }
    }
}

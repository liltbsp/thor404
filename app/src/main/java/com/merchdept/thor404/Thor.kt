package com.merchdept.thor404

import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** One mono sample held in memory at the engine sample rate. */
class Sample(val data: FloatArray, val sr: Int) {
    val peaks: FloatArray = computePeaks(data, 48)
    val seconds: Float get() = data.size / sr.toFloat()

    /** Peak per 256-sample block, for fast zoomed-out waveform drawing. */
    val coarse: FloatArray by lazy {
        val n = (data.size + COARSE - 1) / COARSE
        val out = FloatArray(n)
        for (i in 0 until n) {
            var m = 0f
            val s = i * COARSE
            val e = min(data.size, s + COARSE)
            for (j in s until e) {
                val a = abs(data[j])
                if (a > m) m = a
            }
            out[i] = m
        }
        out
    }

    /** 0 = bass-heavy, 1 = bright; one value per 256-sample block (for Serato-style colour). */
    val tone: FloatArray by lazy {
        val n = coarse.size
        val out = FloatArray(n)
        var lp = 0f
        val a = 0.026f
        for (i in 0 until n) {
            var lo = 0f
            var tot = 0f
            val s = i * COARSE
            val e = min(data.size, s + COARSE)
            for (j in s until e) {
                lp += a * (data[j] - lp)
                lo += abs(lp)
                tot += abs(data[j])
            }
            out[i] = if (tot > 1e-6f) (1f - (lo / tot) * 1.4f).coerceIn(0f, 1f) else 0.5f
        }
        for (i in 1 until n) out[i] = out[i - 1] * 0.5f + out[i] * 0.5f
        out
    }

    fun toneAt(from: Int, to: Int): Float {
        val cs = (max(0, from) / COARSE).coerceIn(0, max(0, tone.size - 1))
        val ce = (max(from + 1, to) / COARSE).coerceIn(cs, max(0, tone.size - 1))
        if (tone.isEmpty()) return 0.5f
        var t = 0f
        for (i in cs..ce) t += tone[i]
        return t / (ce - cs + 1)
    }

    /** Peak level between two sample positions. */
    fun peak(from: Int, to: Int): Float {
        val a = max(0, from)
        val b = min(data.size, to)
        if (b <= a) return 0f
        var m = 0f
        if (b - a >= COARSE * 2) {
            val cs = a / COARSE
            val ce = min(coarse.size, (b + COARSE - 1) / COARSE)
            for (i in cs until ce) if (coarse[i] > m) m = coarse[i]
        } else {
            for (j in a until b) {
                val v = abs(data[j])
                if (v > m) m = v
            }
        }
        return m
    }

    companion object {
        const val COARSE = 256

        fun computePeaks(d: FloatArray, n: Int): FloatArray {
            val out = FloatArray(n)
            if (d.isEmpty()) return out
            val chunk = maxOf(1, d.size / n)
            val stride = maxOf(1, chunk / 512)
            for (i in 0 until n) {
                var m = 0f
                val s = i * chunk
                val e = minOf(d.size, s + chunk)
                var j = s
                while (j < e) {
                    val a = abs(d[j])
                    if (a > m) m = a
                    j += stride
                }
                out[i] = m
            }
            return out
        }
    }
}

class PadState(
    val sample: Sample?, val name: String, val kind: Int, val builtin: Int,
    val start: Int, val end: Int, val loopStart: Int, val mode: Int,
    val pitch: Float, val gain: Float, val chromatic: Boolean, val slices: IntArray,
    val synth: Patch? = null
)

/** A pad slot. kind: 0 neutral, 1 drum, 2 melodic / resampled. mode: 0 one-shot, 1 gate, 2 loop. */
class Pad(val bank: Int, val index: Int) {
    @Volatile var sample: Sample? = null
    @Volatile var name: String = "EMPTY"
    @Volatile var kind: Int = 0
    /** Index into the built-in kit, or -1 for user audio. */
    @Volatile var builtin: Int = -1
    @Volatile var start = 0
    @Volatile var end = 0
    @Volatile var loopStart = 0
    @Volatile var mode = 0
    @Volatile var pitch = 0f
    @Volatile var gain = 1f
    @Volatile var chromatic = false
    @Volatile var mute = false
    @Volatile var slices: IntArray = IntArray(0)
    /** When set, this pad is a NOVA synth instrument instead of a sample. */
    @Volatile var synth: Patch? = null

    /** Nothing to play: no sample and no synth. */
    val empty: Boolean get() = sample == null && synth == null
    val isSynth: Boolean get() = synth != null

    // One level of undo for browser loads and edits.
    var undo: PadState? = null

    val length: Int get() = sample?.data?.size ?: 0
    val label: String get() = Thor.bankName(bank) + (index + 1).toString().padStart(2, '0')

    fun assign(s: Sample?, name: String, kind: Int, builtin: Int = -1) {
        sample = s
        synth = null
        this.name = name
        this.kind = kind
        this.builtin = builtin
        start = 0
        end = s?.data?.size ?: 0
        loopStart = 0
        slices = IntArray(0)
        pitch = 0f
        gain = 1f
        mode = 0
        chromatic = false
        mute = false
    }

    fun snapshot() = PadState(sample, name, kind, builtin, start, end, loopStart, mode, pitch, gain, chromatic, slices, synth?.copy())

    /** Turn this pad into a NOVA synth playing [patch] (a copy is kept). Plays chromatically, notes held while pressed. */
    fun makeSynth(patch: Patch) {
        assign(null, patch.name, 2)
        synth = patch.copy()
        chromatic = true
        mode = 1
        pitch = SynthPresets.padPitch(patch)
    }

    fun restore(s: PadState) {
        sample = s.sample
        name = s.name
        kind = s.kind
        builtin = s.builtin
        start = s.start
        end = s.end
        loopStart = s.loopStart
        mode = s.mode
        pitch = s.pitch
        gain = s.gain
        chromatic = s.chromatic
        slices = s.slices
        synth = s.synth?.copy()
    }

    fun clear() = assign(null, "EMPTY", 0)
}

object ModeId {
    const val PERFORM = 0
    const val EDIT = 1
    const val SEQ = 2
    const val PIANO = 3
    const val MIXER = 4
    const val FX = 5
    const val STEMS = 6
    const val SETTINGS = 7
    const val SONG = 8
    const val PLAYLIST = 9
    const val SYNTH = 10
    const val DIG = 11
    const val HISCORE = 12
    const val FORECAST = 13
    const val BREAKER = 14
    val NAMES = arrayOf("PERFORM", "SAMPLE EDIT", "SEQUENCER", "PIANO ROLL", "MIXER", "FX", "STEMS", "SETTINGS", "PATTERN SEQ", "PLAYLIST", "NOVA SYNTH", "DIG", "HI-SCORE", "FORECAST", "BRAKR")
}

/**
 * Shared app state. Both screens draw from it, the input router and touch
 * code write to it, and the audio engine reads it.
 */
object Thor {
    const val BANKS = 10
    const val PADS = 16

    var ready = false
    var sr = 48000
    lateinit var engine: AudioEngine
    lateinit var recorder: Recorder

    val pads: Array<Array<Pad>> = Array(BANKS) { b -> Array(PADS) { p -> Pad(b, p) } }

    @Volatile var mode = ModeId.PERFORM
    @Volatile var menuOpen = false
    /** 0 off, 1 spectrum, 2 tape, 3 scope */
    @Volatile var visMode = 0

    @Volatile var bank = 0
    @Volatile var cursor = 0
    @Volatile var shift = false
    @Volatile var shiftLock = false
    @Volatile var hold = false
    /**
     * CUTOFF: each pad hit cuts off whatever pad is still sounding; the same pad again restarts from its start.
     * 0 OFF · 1 ALL (any pad cuts any pad) · 2 BANK (pads only cut pads in their own bank).
     */
    @Volatile var cutoffMode = 0
    val cutoff: Boolean get() = cutoffMode > 0
    val cutoffLabel: String get() = when (cutoffMode) { 1 -> "CUT ALL"; 2 -> "CUT BANK"; else -> "CUTOFF" }
    val cutoffName: String get() = when (cutoffMode) { 1 -> "ALL"; 2 -> "BANK"; else -> "OFF" }

    fun toggleCutoff() {
        cutoffMode = (cutoffMode + 1) % 3
        toast(when (cutoffMode) {
            1 -> "CUTOFF ALL · EACH PAD CUTS THE LAST ONE"
            2 -> "CUTOFF BANK · PADS ONLY CUT THEIR OWN BANK"
            else -> "CUTOFF OFF"
        })
    }
    @Volatile var rollButton = false
    @Volatile var rollLatch = false

    // Raw controls: triggers 0..1, sticks -1..1 (up is negative Y).
    @Volatile var l2 = 0f
    @Volatile var r2 = 0f
    @Volatile var lx = 0f
    @Volatile var ly = 0f
    @Volatile var rx = 0f
    @Volatile var ry = 0f
    // What the stick FX actually receive (frozen when latched).
    @Volatile var fx1x = 0f
    @Volatile var fx1y = 0f
    @Volatile var fx2x = 0f
    @Volatile var fx2y = 0f
    @Volatile var fx1Latch = false
    @Volatile var fx2Latch = false

    @Volatile var lastInput = "-"
    @Volatile var recPad = -1
    @Volatile var recBank = 0
    @Volatile var rsmpPad = -1
    @Volatile var rsmpBank = 0
    @Volatile var message = ""
    @Volatile var messageTime = 0L
    @Volatile var deleteArmed = -1
    @Volatile var busy = ""
    @Volatile var shiftDownAt = 0L
    @Volatile var comboUsed = false
    @Volatile var lastUndoPad: Pad? = null
    private val taps = ArrayList<Long>()

    /** How many fingers / buttons hold each pad of the current bank (Roll and gate). */
    val held = IntArray(PADS)
    private val flashTime = LongArray(PADS)
    /** Newest pad hit (any pad) and its velocity, for visualizers. */
    @Volatile var lastHitAt = 0L
    @Volatile var lastHitVel = 0.85f
    private val flashBank = IntArray(PADS)
    private var recCount = 0
    private var rsmpCount = 0

    var onSwapScreens: (() -> Unit)? = null

    val shiftOn: Boolean get() = shift || shiftLock
    val roll: Boolean get() = rollButton || rollLatch
    val cursorPad: Pad get() = pads[bank][cursor]

    fun bankName(b: Int): String = ('A' + b).toString()

    /** Velocity: L2 scales it when pressed, otherwise a fixed 0.85. While rolling, L2 sets the roll rate. */
    fun velocity(): Float = if (l2 > 0.05f && !roll && !ButtonMode.lower) 0.25f + 0.75f * l2 else 0.85f

    fun press(pad: Int) {
        cursor = pad
        val p = pads[bank][pad]
        if (shiftOn && l2 > 0.5f) {
            p.mute = !p.mute
            toast(if (p.mute) "${p.label} MUTED" else "${p.label} UNMUTED")
            return
        }
        if (shiftOn && r2 > 0.5f) {
            deleteArmed = pad
            toast("A TO DELETE ${p.label}  B CANCEL")
            return
        }
        held[pad]++
        val vel = velocity()
        lastHitVel = vel
        flash(pad)
        if (shiftOn && Seq.playing) {
            engine.trigger(bank, pad, vel, false, 0, quantize = true)
        } else {
            engine.trigger(bank, pad, vel, hold, 0)
        }
        if (Seq.recording && Seq.playing) Seq.recordHit(bank, pad, vel, 0)
    }

    fun release(pad: Int) {
        if (held[pad] > 0) held[pad]--
        if (held[pad] == 0 && (pads[bank][pad].mode == 1 || pads[bank][pad].isSynth)) engine.release(bank, pad)
    }

    /** Chromatic play for the piano roll. */
    fun playNote(pad: Int, semis: Int) {
        val p = pads[bank][pad]
        if (p.empty) return
        flash(pad)
        engine.trigger(bank, pad, velocity(), false, semis)
        if (Seq.recording && Seq.playing) Seq.recordHit(bank, pad, velocity(), semis)
    }

    fun releaseNote(pad: Int, semis: Int) {
        // One-shot pads ring out like a sampler; gate and loop pads stop when you let go.
        if (pads[bank][pad].mode != 0 || pads[bank][pad].isSynth) engine.release(bank, pad, semis)
    }

    /** Remember a pad's state so UNDO (or EXTRA 2) can bring it back. */
    fun markUndo(p: Pad) {
        p.undo = p.snapshot()
        lastUndoPad = p
    }

    fun undoPad(p: Pad) {
        val u = p.undo
        if (u == null) {
            toast("NOTHING TO UNDO")
            return
        }
        val now = p.snapshot()
        p.restore(u)
        p.undo = now
        toast("UNDO ${p.label}")
    }

    fun undoLast() = undoPad(lastUndoPad ?: cursorPad)

    fun tapTempo() {
        val now = SystemClock.uptimeMillis()
        if (taps.isNotEmpty() && now - taps.last() > 2000) taps.clear()
        taps.add(now)
        if (taps.size > 5) taps.removeAt(0)
        if (taps.size >= 2) {
            val avg = (taps.last() - taps.first()) / (taps.size - 1).toFloat()
            engine.bpm = (60000f / avg).coerceIn(40f, 240f)
            toast(String.format("TAP %.1f BPM", engine.bpm))
        } else {
            toast("TAP AGAIN")
        }
    }

    fun confirmDelete(): Boolean {
        val d = deleteArmed
        if (d < 0) return false
        val p = pads[bank][d]
        markUndo(p)
        p.clear()
        deleteArmed = -1
        toast("${p.label} DELETED")
        return true
    }

    fun flash(pad: Int) {
        flashTime[pad] = SystemClock.uptimeMillis()
        flashBank[pad] = bank
        lastHitAt = flashTime[pad]
    }

    fun flashLevel(pad: Int, now: Long): Float {
        if (flashBank[pad] != bank) return 0f
        val dt = now - flashTime[pad]
        return if (dt < 0 || dt > 700) 0f else exp(-dt / 140f)
    }

    fun selectBank(b: Int) {
        bank = ((b % BANKS) + BANKS) % BANKS
        for (i in 0 until PADS) held[i] = 0
    }

    fun moveCursor(d: Int) {
        cursor = ((cursor + d) % PADS + PADS) % PADS
    }

    fun toast(msg: String) {
        message = msg
        messageTime = SystemClock.uptimeMillis()
    }

    fun toggleHoldTo(on: Boolean) {
        hold = on
        if (!on) engine.stopLoops()
        toast(if (on) "HOLD ON" else "HOLD OFF")
    }

    /** Writes slices onto a bank, named NAME 01..16. */
    fun placeSlices(slices: List<FloatArray>, bank: Int, baseName: String) {
        val base = baseName.take(8).trim()
        for (i in 0 until PADS) {
            val pad = pads[bank][i]
            val s = slices.getOrNull(i)
            if (s != null) pad.assign(Sample(s, sr), "$base ${(i + 1).toString().padStart(2, '0')}", 0)
            else pad.clear()
        }
    }

    // ---- Sampling -------------------------------------------------------

    fun toggleMonitor() {
        if (InputMon.on) {
            InputMon.stop()
            toast("MIC MONITOR OFF")
        } else if (InputMon.start(Storage.appContext, sr)) {
            toast("MIC MONITOR ON - USE HEADPHONES")
        } else {
            toast("MIC NOT AVAILABLE")
        }
    }

    private var recFromEngine = false

    fun startRecord() {
        if (recPad >= 0 || rsmpPad >= 0) return
        val b = bank
        val p = cursor
        if (InputMon.on) {
            // record the monitored input, effect included
            recFromEngine = true
            engine.startCapture(inputOnly = true)
            recBank = b
            recPad = p
            return
        }
        recFromEngine = false
        val ok = recorder.start { data -> finishCapture(b, p, data, false) }
        if (!ok) {
            toast("MIC NOT AVAILABLE")
            return
        }
        recBank = b
        recPad = p
    }

    fun stopRecord() {
        if (recPad < 0) return
        if (recFromEngine) {
            val b = recBank
            val p = recPad
            recPad = -1
            recFromEngine = false
            finishCapture(b, p, engine.stopCapture(), false)
            return
        }
        recorder.stop()
        recPad = -1
    }

    fun startResample() {
        if (recPad >= 0 || rsmpPad >= 0) return
        rsmpBank = bank
        rsmpPad = cursor
        engine.startCapture()
    }

    fun stopResample() {
        if (rsmpPad < 0) return
        val b = rsmpBank
        val p = rsmpPad
        rsmpPad = -1
        finishCapture(b, p, engine.stopCapture(), true)
    }

    private fun finishCapture(b: Int, p: Int, raw: FloatArray, resample: Boolean) {
        val data = Dsp.cleanUp(raw, sr, trimStart = !resample)
        if (data == null) {
            toast("TOO QUIET OR TOO SHORT")
            return
        }
        val pad = pads[b][p]
        val name = if (resample) "RSMP ${++rsmpCount}" else "REC ${++recCount}"
        val s = Sample(data, sr)
        markUndo(pad)
        pad.assign(s, name, if (resample) 2 else 0)
        toast("$name > ${pad.label}  SAVED")
        Storage.io.execute {
            try { Storage.saveRecording(name, s) } catch (_: Exception) { }
        }
    }
}

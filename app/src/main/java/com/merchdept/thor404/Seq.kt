package com.merchdept.thor404

/**
 * A sequenced hit. step is a 1/16 step; pitch is semitones (chromatic pads);
 * len is in steps (gate and chromatic pads); prob 0..100; micro is in 1/24 of a step.
 */
data class Ev(
    val step: Int, val bank: Int, val pad: Int,
    val vel: Float = 0.85f, val pitch: Int = 0, val len: Int = 1,
    val prob: Int = 100, val micro: Int = 0
) {
    val locked: Boolean get() = vel != 0.85f || pitch != 0 || prob != 100 || micro != 0 || len != 1
}

/** Copy-on-write: the audio thread reads [events] while the UI swaps in new arrays. */
class Pattern {
    @Volatile var length = 16
    @Volatile var events: Array<Ev> = emptyArray()
}

object Seq {
    const val PATTERNS = 32
    val LOCKS = arrayOf("VELOCITY", "PITCH", "CHANCE", "NUDGE", "LENGTH")

    val patterns = Array(PATTERNS) { Pattern() }
    @Volatile var current = 0
    @Volatile var queued = -1
    @Volatile var playing = false
    @Volatile var recording = false
    /** Written by the engine: the current step plus fraction. */
    @Volatile var stepPos = 0.0
    @Volatile var swing = 50
    const val SWING_MAX = 80
    @Volatile var songMode = false
    @Volatile var song: IntArray = IntArray(0)
    @Volatile var songIndex = 0
    /** Pattern-sequencer part to start from on the next play (reset to 0 once used). */
    @Volatile var songFrom = 0
    /** Selected part in the pattern sequencer. */
    @Volatile var songCursor = 0
    /** Half time: the sequencer and tempo-synced FX run at half the BPM. */
    @Volatile var halfTime = false

    // Editor state
    @Volatile var page = 0
    @Volatile var cursorStep = 0
    @Volatile var lockParam = 0

    val pattern: Pattern get() = patterns[current]

    fun togglePlay() {
        playing = !playing
        if (!playing) recording = false
        if (playing && songMode && song.isNotEmpty()) {
            songIndex = songFrom.coerceIn(0, song.size - 1)
            current = song[songIndex]
        }
        Thor.toast(if (playing) "PLAY PTN ${current + 1}" else "STOP")
    }

    fun toggleRecord() {
        if (Playlist.active && !recording) {
            Thor.toast("TURN THE PLAYLIST OFF TO RECORD")
            return
        }
        recording = !recording
        if (recording && !playing) {
            playing = true
        }
        Thor.toast(if (recording) "REC ARMED  PLAY PADS" else "REC OFF")
    }

    fun selectPattern(i: Int) {
        val n = ((i % PATTERNS) + PATTERNS) % PATTERNS
        if (playing) {
            queued = n
            Thor.toast("NEXT: PTN ${n + 1}")
        } else {
            current = n
            Thor.toast("PTN ${n + 1}")
        }
    }

    fun find(bank: Int, pad: Int, step: Int): Ev? =
        pattern.events.firstOrNull { it.bank == bank && it.pad == pad && it.step == step }

    fun notesFor(bank: Int, pad: Int): List<Ev> = pattern.events.filter { it.bank == bank && it.pad == pad }

    fun add(e: Ev) {
        val p = pattern
        p.events = p.events + e
    }

    fun remove(e: Ev) {
        val p = pattern
        p.events = p.events.filter { it !== e }.toTypedArray()
    }

    fun replace(old: Ev, new: Ev) {
        val p = pattern
        p.events = p.events.map { if (it === old) new else it }.toTypedArray()
    }

    /** Step-sequencer toggle; returns true if a step was added. */
    fun toggle(bank: Int, pad: Int, step: Int): Boolean {
        val e = find(bank, pad, step)
        return if (e != null) {
            remove(e)
            false
        } else {
            add(Ev(step, bank, pad))
            true
        }
    }

    fun recordHit(bank: Int, pad: Int, vel: Float, pitch: Int) {
        val p = pattern
        val s = (Math.round(stepPos).toInt() % p.length + p.length) % p.length
        if (p.events.any { it.bank == bank && it.pad == pad && it.step == s && it.pitch == pitch }) return
        add(Ev(s, bank, pad, vel, pitch, if (pitch != 0 || Thor.pads[bank][pad].chromatic) 2 else 1))
    }

    // ---- Pattern sequencer (song) editing

    /** Length in bars of a part. */
    fun barsOf(p: Int): Int = (patterns[p.coerceIn(0, PATTERNS - 1)].length + 15) / 16

    /** Bar where each part starts, plus the total at the end. */
    fun songStarts(): IntArray {
        val s = song
        val out = IntArray(s.size + 1)
        for (i in s.indices) out[i + 1] = out[i] + barsOf(s[i])
        return out
    }

    fun songInsert(at: Int, ptn: Int) {
        val s = song.toMutableList()
        val i = at.coerceIn(0, s.size)
        s.add(i, ptn.coerceIn(0, PATTERNS - 1))
        song = s.toIntArray()
        songCursor = i
    }

    fun songRemove(at: Int) {
        val s = song.toMutableList()
        if (at !in s.indices) return
        s.removeAt(at)
        song = s.toIntArray()
        if (songIndex >= song.size) songIndex = 0
        songCursor = songCursor.coerceIn(0, (song.size - 1).coerceAtLeast(0))
    }

    fun songMove(at: Int, dir: Int) {
        val s = song.copyOf()
        val j = at + dir
        if (at !in s.indices || j !in s.indices) return
        val t = s[at]; s[at] = s[j]; s[j] = t
        song = s
        songCursor = j
    }

    fun songSet(at: Int, ptn: Int) {
        val s = song.copyOf()
        if (at !in s.indices) return
        s[at] = ptn.coerceIn(0, PATTERNS - 1)
        song = s
    }

    fun clear() {
        pattern.events = emptyArray()
        Thor.toast("PTN ${current + 1} CLEARED")
    }

    const val MAX_STEPS = 256

    val bars: Int get() = (pattern.length + 15) / 16
    val pages: Int get() = bars

    fun setBars(b: Int) {
        val p = pattern
        p.length = b.coerceIn(1, MAX_STEPS / 16) * 16
        if (page * 16 >= p.length) page = p.length / 16 - 1
        if (cursorStep >= p.length) cursorStep = p.length - 1
        Thor.toast("LENGTH ${p.length / 16} BAR" + if (p.length > 16) "S" else "")
    }

    fun copyPageForward() {
        val p = pattern
        val src = page * 16
        val dst = src + 16
        if (dst >= MAX_STEPS) {
            Thor.toast("LAST PAGE")
            return
        }
        if (p.length < dst + 16) p.length = dst + 16
        val keep = p.events.filter { it.step !in dst until dst + 16 }
        val copies = p.events.filter { it.step in src until src + 16 }.map { it.copy(step = it.step + 16) }
        p.events = (keep + copies).toTypedArray()
        page++
        Thor.toast("PAGE ${page} > ${page + 1}")
    }

    /** 1 -> 2 -> 4 -> 8 -> 16 bars -> 1. */
    fun cycleLength() {
        val b = bars
        setBars(when { b < 2 -> 2; b < 4 -> 4; b < 8 -> 8; b < 16 -> 16; else -> 1 })
    }

    fun cycleSwing() {
        swing = when {
            swing < 54 -> 54
            swing < 58 -> 58
            swing < 62 -> 62
            swing < 66 -> 66
            swing < 70 -> 70
            swing < 75 -> 75
            else -> 50
        }
        Thor.toast("SWING $swing%")
    }

    fun lockValue(e: Ev, param: Int): String = when (param) {
        0 -> "${(e.vel * 127).toInt()}"
        1 -> (if (e.pitch > 0) "+" else "") + "${e.pitch} ST"
        2 -> "${e.prob}%"
        3 -> (if (e.micro > 0) "+" else "") + "${e.micro}/24"
        else -> "${e.len} STEP"
    }

    fun adjust(e: Ev, param: Int, dir: Int): Ev = when (param) {
        0 -> e.copy(vel = (e.vel + dir * 0.05f).coerceIn(0.05f, 1f))
        1 -> e.copy(pitch = (e.pitch + dir).coerceIn(-24, 24))
        2 -> e.copy(prob = (e.prob + dir * 5).coerceIn(0, 100))
        3 -> e.copy(micro = (e.micro + dir).coerceIn(-12, 12))
        else -> e.copy(len = (e.len + dir).coerceIn(1, 64))
    }
}

object Scales {
    val NAMES = arrayOf("MINOR", "MAJOR", "DORIAN", "PHRYGIAN", "MIN PENTA", "MAJ PENTA", "BLUES", "CHROMATIC")
    val STEPS = arrayOf(
        intArrayOf(0, 2, 3, 5, 7, 8, 10),
        intArrayOf(0, 2, 4, 5, 7, 9, 11),
        intArrayOf(0, 2, 3, 5, 7, 9, 10),
        intArrayOf(0, 1, 3, 5, 7, 8, 10),
        intArrayOf(0, 3, 5, 7, 10),
        intArrayOf(0, 2, 4, 7, 9),
        intArrayOf(0, 3, 5, 6, 7, 10),
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)
    )
    val NOTE = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    /** Pitch 0 is the sample's own pitch, shown as C4. */
    fun name(semis: Int): String {
        val n = semis + 48
        return NOTE[((n % 12) + 12) % 12] + (Math.floorDiv(n, 12))
    }

    fun inScale(semis: Int, root: Int, scale: Int): Boolean {
        val pc = (((semis - root) % 12) + 12) % 12
        return STEPS[scale].contains(pc)
    }

    /** count notes of the scale ascending from the root in the given octave offset. */
    fun notes(root: Int, scale: Int, octave: Int, count: Int): IntArray {
        val st = STEPS[scale]
        return IntArray(count) { i -> root + octave * 12 + (i / st.size) * 12 + st[i % st.size] }
    }
}

/** Mixer state. Strips 0-9 are banks, 10 send A (delay), 11 send B (reverb), 12 master. */
object Mix {
    const val STRIPS = 13
    const val SEND_A = 10
    const val SEND_B = 11
    const val MASTER = 12
    val DELAY_DIVS = arrayOf("1/8", "3/16", "1/4", "1/2")
    val DELAY_BEATS = doubleArrayOf(0.5, 0.75, 1.0, 2.0)

    val level = FloatArray(STRIPS) { if (it == MASTER) 0.9f else 0.8f }
    val pan = FloatArray(STRIPS)
    val sendA = FloatArray(10)
    val sendB = FloatArray(10)
    val mute = BooleanArray(STRIPS)
    val solo = BooleanArray(10)
    /**
     * Insert effects (index into FxLib, -1 = off) and their two settings.
     * 0..9 = bank channel slot 1, 10..19 = bank channel slot 2, 20..22 = master FX 1..3.
     */
    const val SLOT2 = 10
    const val MFX = 20
    const val INSERTS = 23
    val insert = IntArray(INSERTS) { -1 }
    val insertX = FloatArray(INSERTS)
    val insertY = FloatArray(INSERTS)
    /** Which insert the Mixer is editing on the selected strip (0, 1 or, on MASTER, 0..2). */
    @Volatile var insSlot = 0

    /** Insert index for a strip and slot, or -1 if that strip has no such slot. */
    fun insIndex(strip: Int, slot: Int): Int = when {
        strip < 10 && slot in 0..1 -> strip + slot * SLOT2
        strip == MASTER && slot in 0..2 -> MFX + slot
        else -> -1
    }

    fun slotsOf(strip: Int): Int = when {
        strip < 10 -> 2
        strip == MASTER -> 3
        else -> 0
    }
    val meter = FloatArray(STRIPS)

    // Channel strip processing: parametric EQ and compressor on every strip, limiter on the master.
    val eq = Array(STRIPS) { EqState() }
    val dyn = Array(STRIPS) { DynState() }
    val lim = LimState()
    /** Written by the engine for the meters and the mixer's graphs. */
    val gr = FloatArray(STRIPS)
    @Volatile var limGr = 0f
    @Volatile var limOut = 0f
    const val HIST = 240
    val histIn = FloatArray(HIST)
    val histGr = FloatArray(HIST)
    @Volatile var histW = 0
    val limPk = FloatArray(HIST)
    val limHGr = FloatArray(HIST)
    @Volatile var limW = 0
    /** The selected strip's signal after its EQ, for the analyzer. */
    val selScope = FloatArray(2048)
    @Volatile var selScopeW = 0
    @Volatile var rms = 0f

    fun masterDynDefaults() {
        val d = dyn[MASTER]
        d.reset()
        d.on = true
        d.threshold = -10f
        d.ratio = 2.5f
        d.attack = 4f
        d.release = 150f
        d.knee = 6f
    }

    init {
        masterDynDefaults()
    }

    @Volatile var delayDiv = 1
    @Volatile var delayFb = 0.45f
    @Volatile var reverbSize = 0.6f
    @Volatile var comp = 0.3f
    @Volatile var sel = 0

    fun stripName(i: Int): String = when (i) {
        SEND_A -> "DELAY"
        SEND_B -> "REVERB"
        MASTER -> "MASTER"
        else -> Thor.bankName(i)
    }

    fun reset() {
        for (i in 0 until STRIPS) {
            level[i] = if (i == MASTER) 0.9f else 0.8f
            pan[i] = 0f
            mute[i] = false
        }
        for (i in 0 until 10) {
            sendA[i] = 0f
            sendB[i] = 0f
            solo[i] = false
        }
        for (i in 0 until INSERTS) {
            insert[i] = -1
            insertX[i] = 0f
            insertY[i] = 0f
        }
        insSlot = 0
        delayDiv = 1
        delayFb = 0.45f
        reverbSize = 0.6f
        comp = 0.3f
        for (e in eq) e.reset()
        for (d in dyn) d.reset()
        masterDynDefaults()
        lim.reset()
    }
}

/**
 * Which effect each stick plays, the mic input effect, and the FX page focus.
 * Targets: 0 = FX1 (left stick), 1 = FX2 (right stick), 2 = INPUT, 10+n = Mix insert n
 * (see Mix.insert: channel slot 1, channel slot 2, master FX).
 */
object FxCfg {
    @Volatile var slot1 = 0
    @Volatile var slot2 = FxLib.indexOf("STUTTER")
    @Volatile var inputFx = -1
    @Volatile var inputX = 0f
    @Volatile var inputY = 0f
    @Volatile var inputLevel = 0.9f
    @Volatile var focus = 0
    @Volatile var touching = false

    fun typeOf(target: Int): Int = when (target) {
        0 -> slot1
        1 -> slot2
        2 -> inputFx
        else -> Mix.insert.getOrElse(target - 10) { -1 }
    }

    fun targetName(target: Int): String = when (target) {
        0 -> "FX1 · L-STICK"
        1 -> "FX2 · R-STICK"
        2 -> "MIC INPUT"
        else -> {
            val n = target - 10
            when {
                n >= Mix.MFX -> "MASTER FX ${n - Mix.MFX + 1}"
                n >= Mix.SLOT2 -> "CH ${Thor.bankName(n - Mix.SLOT2)} FX 2"
                else -> "CH ${Thor.bankName(n)} FX 1"
            }
        }
    }

    /** Assigns an effect and builds its instance for the engine. */
    fun set(target: Int, type: Int) {
        when (target) {
            0 -> slot1 = type
            1 -> slot2 = type
            2 -> inputFx = type
            else -> if (target - 10 in 0 until Mix.INSERTS) Mix.insert[target - 10] = type
        }
        Thor.engine.setFx(target, type)
        Thor.toast("${targetName(target).substringBefore(" ·")}: ${FxLib.name(type)}")
    }

    fun syncAll() {
        Thor.engine.setFx(0, slot1)
        Thor.engine.setFx(1, slot2)
        Thor.engine.setFx(2, inputFx)
        for (n in 0 until Mix.INSERTS) Thor.engine.setFx(10 + n, Mix.insert[n])
    }
}

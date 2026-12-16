package com.merchdept.thor404

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/** One sequencer step of a BRAKR chop. */
class BStep(var tok: Char = '.', var pitch: Int = 0, var gate: Float = 1f, var rev: Boolean = false, var stut: Int = 1, var fx: Int = 0,
            /** For tok '#': which slice of the break plays here. */
            var pos: Int = -1) {
    fun copy() = BStep(tok, pitch, gate, rev, stut, fx, pos)
    fun set(o: BStep) { tok = o.tok; pitch = o.pitch; gate = o.gate; rev = o.rev; stut = o.stut; fx = o.fx; pos = o.pos }
}

/**
 * BRAKR: load a drum break, slice it on the 16th grid (snapped to the real hits), sort the slices into
 * kicks / snares / hats, then re-sequence them with jungle, intelligent, drum n bass and breakcore chops.
 */
object Breaker {
    const val N = 32
    /** What a slice is. 4 = not a hit (a tail), 5 = open hat. */
    val CLASS_NAMES = arrayOf("KICK", "SNARE", "HAT", "GHOST", "NOT A HIT", "OPEN HAT")
    const val CLASS_LETTERS = "KSHG·O"
    /** KIT mode slots (same order as the roles): your own one-shots instead of a break. */
    val KIT_NAMES = arrayOf("KICK", "SNARE", "HAT", "GHOST", "KICK 2", "SNARE 2", "HAT 2", "OPEN HAT")
    /** The groove '=' and slice numbers follow in KIT mode (there's no break to read them from). */
    private const val KIT_GROOVE = "KHHHSHHGHHKHSHHOKHHHSHHGHKHHSHGO"
    val FX_NAMES = arrayOf("", "STUT", "REV", "STRETCH", "STOP")

    @Volatile var src: FloatArray? = null
    var srcSr = 44100
    var srcName = "NO BREAK"
    var bars = 2
    var origBpm = 0f
    var starts = IntArray(0)
    var cls = IntArray(0)
    var strength = FloatArray(0)
    var lowR = FloatArray(0)
    var highR = FloatArray(0)
    /** Slice used for each role: K S H G k s h O. */
    val role = IntArray(8)
    // ---- KIT mode
    @Volatile var kitMode = false
    val kit = arrayOfNulls<FloatArray>(8)
    val kitSr = IntArray(8) { 44100 }
    val kitName = Array(8) { "EMPTY" }
    val seq = Array(N) { BStep() }
    var genre = 0
    var patIdx = 0
    var amount = 0.4f
    var repitch = true
    var pitch = 0
    // whole-break sound (read live by the player)
    @Volatile var rateK = 44.1f
    @Volatile var filter = 0.5f
    @Volatile var drive = 0f
    @Volatile var crush = 0f
    @Volatile var verb = 0f
    /** Bumped on every change that needs the loop rendered again. */
    @Volatile var version = 0
    /** Slice playing at each output step (for the display). */
    val stepSlice = IntArray(N) { -1 }

    val loaded: Boolean get() = if (kitMode) kit.any { it != null } else src != null && starts.isNotEmpty()
    val breakLoaded: Boolean get() = src != null && starts.isNotEmpty()

    fun setKit(slot: Int, d: FloatArray?, sr: Int, name: String) {
        kit[slot] = d; kitSr[slot] = sr; kitName[slot] = if (d == null) "EMPTY" else name
        version++
    }

    /** KIT from the break: each role's slice becomes that slot's sound. */
    fun kitFromBreak() {
        if (!breakLoaded) return
        // 2nd sounds, ghost and open hat only get their own slot when the break really has one
        val base = intArrayOf(0, 1, 2, 1, 0, 1, 2, 2)
        for (k in 0 until 8) {
            if (k >= 3 && role[k] == role[base[k]]) setKit(k, null, srcSr, "")
            else setKit(k, sliceAudioOf(role[k]), srcSr, "SLICE ${role[k] + 1}")
        }
    }

    /** Slot that actually sounds for [k] (2nd sounds and the open hat fall back to the main ones). */
    fun kitSlot(k: Int): Int = when {
        kit[k] != null -> k
        k == 4 || k == 5 || k == 6 -> if (kit[k - 4] != null) k - 4 else -1
        k == 3 -> if (kit[1] != null) 1 else -1
        k == 7 -> if (kit[2] != null) 2 else -1
        else -> -1
    }
    val slices: Int get() = starts.size

    fun pattern(): BreakPatterns.Pat = BreakPatterns.of(genre).let { it[patIdx.coerceIn(0, it.size - 1)] }

    // ---------------------------------------------------------------- loading + analysis

    /** Load a break. Silence before the first hit is trimmed; [targetBpm] picks how it's counted. */
    fun load(d0: FloatArray, sr: Int, name: String, targetBpm: Float = 170f) {
        val d = trimLead(d0)
        src = d
        srcSr = sr
        srcName = name
        kitMode = false
        bars = chooseBars(d.size / sr.toFloat(), targetBpm)
        analyze()
        if (seq.all { it.tok == '.' }) applyPattern(pattern())
        version++
    }

    /** Drop silence before the first hit (loops cut from records often start a little early). */
    fun trimLead(d: FloatArray): FloatArray {
        var pk = 0f
        for (x in d) pk = max(pk, abs(x))
        if (pk <= 0f) return d
        val th = pk * 0.03f
        var i = 0
        while (i < d.size && abs(d[i]) < th) i++
        val start = (i - 32).coerceAtLeast(0)
        return if (start > 64 && d.size - start > 1000) d.copyOfRange(start, d.size) else d
    }

    /**
     * How many bars the break is: the count that needs the least speed-up / slow-down to reach
     * [targetBpm] (a 92 BPM funk break counts as 4 bars at 184, so at 170 it only drops 1.4 semitones).
     */
    fun guessBars(seconds: Float, targetBpm: Float = 170f): Int {
        var best = 2
        var bestCost = Float.MAX_VALUE
        for (b in intArrayOf(1, 2, 4, 8)) {
            val bpm = 60f * b * 4 / seconds
            if (bpm !in 60f..230f) continue
            val cost = abs(ln(targetBpm / bpm)) + (if (b == 2) 0f else 0.02f)
            if (cost < bestCost) { bestCost = cost; best = b }
        }
        return best
    }

    /**
     * Count the bars so the break's snares land on the backbeat (steps 5 and 13 of each bar), the way jungle
     * edits expect; among counts that do, the one that needs the least pitch change wins.
     */
    fun chooseBars(seconds: Float, targetBpm: Float): Int {
        var best = guessBars(seconds, targetBpm)
        var bestScore = -1e9f
        for (b in intArrayOf(1, 2, 4, 8)) {
            val bpm = 60f * b * 4 / seconds
            if (bpm !in 60f..230f) continue
            bars = b
            analyze()
            var back = 0f
            var off = 0f
            for (k in cls.indices) {
                if (cls[k] != 1) continue
                when (k % 16) { 3, 4, 5, 11, 12, 13 -> back += strength[k]; 7, 8, 9, 15, 0, 1 -> off += strength[k] }
            }
            val score = (back - off) / max(1e-3f, back + off) - abs(ln(targetBpm / bpm)) * 0.15f
            if (score > bestScore) { bestScore = score; best = b }
        }
        return best
    }

    fun changeBars(b: Int) {
        bars = b
        analyze()
        version++
    }

    fun analyze() {
        val d = src ?: return
        val sr = srcSr
        val n = bars * 16
        val len = d.size
        origBpm = 60f * bars * 4 / (len / sr.toFloat())
        val stepLen = len.toDouble() / n
        // band signals: low (< ~150 Hz) and high (> ~3.5 kHz)
        val low = FloatArray(len)
        val high = FloatArray(len)
        val aL = (1.0 - exp(-2 * PI * 150.0 / sr)).toFloat()
        val aH = (1.0 - exp(-2 * PI * 3500.0 / sr)).toFloat()
        var l1 = 0f; var l2 = 0f; var h1 = 0f; var h2 = 0f
        for (i in 0 until len) {
            val x = d[i]
            l1 += (x - l1) * aL; l2 += (l1 - l2) * aL
            low[i] = l2
            h1 += (x - h1) * aH; h2 += ((x - h1) - h2) * aH
            high[i] = (x - h1) - h2
        }
        // short-time energy (hop 64) and onset novelty
        val hop = 64
        val frames = len / hop + 1
        val e = FloatArray(frames)
        for (f in 0 until frames) {
            var s = 0f
            val a = f * hop
            for (i in a until min(len, a + hop)) s += d[i] * d[i]
            e[f] = ln(1e-6f + s)
        }
        val nov = FloatArray(frames)
        for (f in 1 until frames) nov[f] = max(0f, e[f] - e[f - 1])
        nov[0] = e[0] - ln(1e-6f) // a hit right at the start counts as an onset
        val st = IntArray(n)
        val win = (stepLen * 0.3).toInt()
        var prev = -1
        for (k in 0 until n) {
            val g = (k * stepLen).roundToInt()
            var best = -1
            var bv = 1.2f // needs a clear jump in energy to move the slice
            val f0 = max(0, (g - win) / hop)
            val f1 = min(frames - 1, (g + win) / hop)
            for (f in f0..f1) if (nov[f] > bv) { bv = nov[f]; best = f }
            var s = if (best >= 0) max(0, best * hop - hop) else g
            if (s <= prev) s = g.coerceAtLeast(prev + 1)
            st[k] = s.coerceIn(0, len - 2)
            prev = st[k]
        }
        // features: energy each slice ADDS in each band over its first 30 ms (vs the 15 ms before it)
        val w = (0.03f * sr).toInt()
        val pre = (0.015f * sr).toInt()
        val bl = FloatArray(n); val bm = FloatArray(n); val bh = FloatArray(n); val tot = FloatArray(n)
        fun ms(a: FloatArray?, b: FloatArray?, from: Int, to: Int): Float {
            // mean square of a (or of d - a - b when [b] is given: the mid band)
            var s = 0.0
            val f = from.coerceIn(0, len); val t = to.coerceIn(0, len)
            if (t <= f) return 0f
            for (i in f until t) {
                val x = when {
                    a == null -> d[i]
                    b != null -> d[i] - a[i] - b[i]
                    else -> a[i]
                }
                s += x * x
            }
            return (s / (t - f)).toFloat()
        }
        for (k in 0 until n) {
            val s = st[k]
            bl[k] = max(0f, ms(low, null, s, s + w) - ms(low, null, s - pre, s))
            bh[k] = max(0f, ms(high, null, s, s + w) - ms(high, null, s - pre, s))
            bm[k] = max(0f, ms(low, high, s, s + w) - ms(low, high, s - pre, s))
            tot[k] = bl[k] + bm[k] + bh[k]
        }
        // each band on its own scale, so quiet hats count as much as loud kicks
        val mL = max(1e-12f, bl.max()); val mM = max(1e-12f, bm.max()); val mH = max(1e-12f, bh.max())
        val c = IntArray(n)
        val str = FloatArray(n)
        lowR = FloatArray(n); highR = FloatArray(n)
        val midN = FloatArray(n)
        for (k in 0 until n) {
            val ln_ = sqrt(bl[k] / mL); val mn = sqrt(bm[k] / mM); val hn = sqrt(bh[k] / mH)
            lowR[k] = ln_; highR[k] = hn; midN[k] = mn
            str[k] = max(ln_, max(mn, hn))
            c[k] = when {
                ln_ >= 0.35f && ln_ >= mn * 0.75f -> 0
                mn >= 0.4f -> 1
                hn >= 0.15f && hn >= mn -> 2
                mn >= 0.12f -> 3
                hn >= 0.15f -> 2
                else -> 4
            }
        }
        // every break gets at least one kick and one snare
        if (c.none { it == 0 }) c[(0 until n).maxByOrNull { lowR[it] * str[it] } ?: 0] = 0
        if (c.none { it == 1 }) c[(0 until n).filter { c[it] != 0 }.maxByOrNull { midN[it] } ?: (4 % n)] = 1
        starts = st
        cls = c
        strength = str
        pickRoles()
    }

    private fun pickRoles() {
        val n = starts.size
        fun ranked(k: Int, prefer: IntArray): List<Int> {
            val list = (0 until n).filter { cls[it] == k }
            return list.sortedByDescending { strength[it] + (if (it % 16 in prefer) 0.25f else 0f) }
        }
        val ks = ranked(0, intArrayOf(0))
        val ss = ranked(1, intArrayOf(4, 12))
        val hs = ranked(2, intArrayOf(2, 6, 10, 14))
        val gs = ranked(3, intArrayOf())
        val os = ranked(5, intArrayOf(14, 6))
        role[0] = ks.firstOrNull() ?: 0
        role[1] = ss.firstOrNull() ?: (4 % n)
        role[2] = hs.firstOrNull() ?: (2 % n)
        role[3] = gs.firstOrNull() ?: role[1]
        role[4] = ks.getOrNull(1) ?: role[0]
        role[5] = ss.getOrNull(1) ?: role[1]
        role[6] = hs.getOrNull(1) ?: role[2]
        role[7] = os.firstOrNull() ?: role[2]
    }

    /** Tap a slice to say what it really is. */
    fun cycleClass(slice: Int) = setClass(slice, (cls.getOrElse(slice) { 0 } + 1) % CLASS_NAMES.size)

    /** Say what a slice really is: KICK, SNARE, HAT, GHOST, NOT A HIT or OPEN HAT. */
    fun setClass(slice: Int, c: Int) {
        if (slice !in cls.indices) return
        cls[slice] = c.coerceIn(0, CLASS_NAMES.size - 1)
        pickRoles()
        version++
    }

    // ---------------------------------------------------------------- patterns

    fun applyPattern(p: BreakPatterns.Pat) {
        for (i in 0 until N) {
            seq[i].set(p.steps[i])
            if (p.pitch != 0 && seq[i].tok != '.' && seq[i].tok != '-') seq[i].pitch += p.pitch
        }
        version++
    }

    fun selectPattern(g: Int, i: Int) {
        genre = g.coerceIn(0, 3)
        val list = BreakPatterns.of(genre)
        patIdx = ((i % list.size) + list.size) % list.size
        applyPattern(list[patIdx])
    }

    /** PATTERN: a new pattern from the genre, mutated by AMOUNT. */
    fun reroll(rnd: java.util.Random = java.util.Random()) {
        val list = BreakPatterns.of(genre)
        var i = rnd.nextInt(list.size)
        if (list.size > 1 && i == patIdx) i = (i + 1 + rnd.nextInt(list.size - 1)) % list.size
        patIdx = i
        applyPattern(list[i])
        mutate(rnd, amount)
    }

    /** AMOUNT edits on top of a pattern: beat swaps, eighth repeats, stutters, ghosts, reverses, pitch, fills. */
    fun mutate(rnd: java.util.Random, a: Float) {
        if (a <= 0.01f) return
        val wild = genre == 3
        for (b in 0 until 8) {
            if (rnd.nextFloat() >= a * 0.35f) continue
            val base = b * 4
            when (rnd.nextInt(if (wild) 7 else 5)) {
                0 -> { // borrow the same beat from the other bar (or two beats away)
                    val from = ((b + if (rnd.nextBoolean()) 4 else 2) % 8) * 4
                    for (k in 0 until 4) seq[base + k].set(BStep('#', pos = from + k))
                }
                1 -> { seq[base + 2].set(seq[base].copy()); seq[base + 3].set(seq[base + 1].copy()) } // eighth repeat
                2 -> seq[base + 3].stut = 2 // 16th stutter into the next beat
                3 -> seq[base + 2].set(BStep('G')) // ghost on the "and"
                4 -> seq[base + 3].set(BStep(if (b % 2 == 1) 'S' else 'K')) // push
                5 -> { val c = (0 until 4).map { seq[base + it].copy() }; for (k in 0 until 4) { seq[base + k].set(c[3 - k]); seq[base + k].rev = !seq[base + k].rev } }
                else -> { val up = intArrayOf(5, 7, 12)[rnd.nextInt(3)]; for (k in 0 until 4) seq[base + k].pitch += up }
            }
        }
        if (rnd.nextFloat() < a) {
            val fills = if (wild) arrayOf("S*4 S^5*4 S^7*4 S^12*4", "28< 29< 30< 31<", "S*3 S*3 S*4 S*4", "28*4 28v5*4 28v7*4 28v12*4")
                else arrayOf("S S S*2 S*2", "S*2 S*2 S*4 S*4", "28 28*2 28*4 28*4", "S . S^3*2 S^5*4", "G S G S*2", "28 29 S*2 S*4")
            val f = BreakPatterns.parse(fills[rnd.nextInt(fills.size)])
            for (k in 0 until 4) seq[N - 4 + k].set(f[k])
        }
        version++
    }

    /** FX: scatter stutters, reverses, stretches and tape stops over the loop. */
    fun scatterFx(rnd: java.util.Random = java.util.Random()) {
        for (s in seq) s.fx = 0
        val a = max(0.15f, amount)
        for (i in 0 until N) {
            if (rnd.nextFloat() < a * 0.28f) {
                seq[i].fx = when {
                    i % 16 >= 12 && rnd.nextFloat() < 0.35f -> 4
                    else -> 1 + rnd.nextInt(3)
                }
            }
        }
        version++
    }

    fun clearFx() { for (s in seq) s.fx = 0; version++ }

    // ---------------------------------------------------------------- rendering

    private class Hit(val slice: Int, val gain: Float, val rev: Boolean, val pitch: Int, val hits: Int)

    private fun resolve(i: Int, tok: Char, last: Hit?): Hit? {
        if (kitMode) return resolveKit(i, tok, last)
        val n = starts.size
        if (n == 0) return null
        val st = seq.getOrNull(i)
        fun near(classes: IntArray, rank: Int = 0): Int? = nearest(classes, i, rank)
        val kick = intArrayOf(0); val snare = intArrayOf(1); val hat = intArrayOf(2); val open = intArrayOf(5)
        fun sn() = near(snare) ?: role[1]
        return when (tok) {
            '#' -> Hit(((st?.pos ?: i) % n + n) % n, 1f, false, 0, 1)
            'K' -> Hit(near(kick) ?: role[0], 1f, false, 0, 1)
            'k' -> Hit(near(kick, 1) ?: near(kick) ?: role[0], 0.9f, false, 0, 1)
            'S' -> Hit(sn(), 1f, false, 0, 1)
            's' -> Hit(near(snare, 1) ?: sn(), 0.95f, false, 0, 1)
            'G' -> near(intArrayOf(3))?.let { Hit(it, 0.85f, false, 0, 1) } ?: Hit(sn(), 0.42f, false, 0, 1)
            'H' -> Hit(near(hat) ?: near(open) ?: role[2], 0.9f, false, 0, 1)
            'h' -> Hit(near(hat, 1) ?: near(hat) ?: role[6], 0.85f, false, 0, 1)
            'O' -> Hit(near(open) ?: near(hat) ?: role[7], 0.9f, false, 0, 1)
            '=' -> Hit(i % n, 1f, false, 0, 1)
            in '0'..'9' -> Hit((tok - '0') % n, 1f, false, 0, 1)
            in 'A'..'F' -> Hit((tok - 'A' + 10) % n, 1f, false, 0, 1)
            'R' -> Hit(sn(), 0.95f, false, 0, 2)
            'T' -> Hit(sn(), 0.9f, false, 0, 3)
            'Z' -> Hit(sn(), 0.88f, false, 0, 4)
            'r' -> Hit(sn(), 1f, true, 0, 1)
            'u' -> Hit(sn(), 0.95f, false, 5, 1)
            'd' -> Hit(sn(), 0.95f, false, -5, 1)
            '~' -> last
            else -> null
        }
    }

    /** The break's slice of one of [classes] nearest step [i] (same spot in the bar first), [rank] 0 = nearest. */
    private fun nearest(classes: IntArray, i: Int, rank: Int): Int? {
        val n = starts.size
        val pi = i % 16
        val c = (0 until n).filter { cls[it] in classes }
        if (c.isEmpty()) return null
        val sorted = c.sortedWith(compareBy<Int>({ val d = abs(it % 16 - pi); min(d, 16 - d) }, { abs(it - i % n) }, { -strength[it] }))
        return sorted.getOrNull(rank)
    }

    private fun roleOf(c: Char) = when (c) { 'K' -> 0; 'S' -> 1; 'H' -> 2; 'G' -> 3; 'O' -> 7; else -> 2 }

    /** KIT mode: tokens pick your sounds (slot index stands in for the slice). */
    private fun resolveKit(i: Int, tok: Char, last: Hit?): Hit? {
        fun h(role: Int, gain: Float, rev: Boolean = false, pitch: Int = 0, hits: Int = 1): Hit? {
            val k = kitSlot(role)
            if (k < 0) return null
            val g = if (role == 3 && k == 1) 0.42f else gain
            return Hit(k, g, rev, pitch, hits)
        }
        return when (tok) {
            'K' -> h(0, 1f); 'k' -> h(4, 0.9f); 'S' -> h(1, 1f); 's' -> h(5, 0.95f); 'G' -> h(3, 0.8f)
            'H' -> h(2, 0.9f); 'h' -> h(6, 0.85f); 'O' -> h(7, 0.9f)
            '=' -> h(roleOf(KIT_GROOVE[i % N]), 1f)
            '#' -> h(roleOf(KIT_GROOVE[((seq.getOrNull(i)?.pos ?: i) % N + N) % N]), 1f)
            in '0'..'9' -> h(roleOf(KIT_GROOVE[tok - '0']), 1f)
            in 'A'..'F' -> h(roleOf(KIT_GROOVE[tok - 'A' + 10]), 1f)
            'R' -> h(1, 0.95f, hits = 2); 'T' -> h(1, 0.9f, hits = 3); 'Z' -> h(1, 0.88f, hits = 4)
            'r' -> h(1, 1f, rev = true); 'u' -> h(1, 0.95f, pitch = 5); 'd' -> h(1, 0.95f, pitch = -5)
            '~' -> last
            else -> null
        }
    }

    /** Pitch (semitones) the break is played at for [bpm]. */
    fun repitchSemis(bpm: Float): Float =
        (if (!kitMode && repitch && origBpm > 1f) 12f * (ln(bpm / origBpm) / ln(2f)) else 0f) + pitch

    /** The chopped loop at [bpm], [sr] (dry: the whole-break FX run live in the player or on bounce). */
    fun render(sr: Int, bpm: Float): FloatArray {
        val brk = src
        if (!kitMode && brk == null) return FloatArray(0)
        val sps = sr * 60.0 / bpm / 4.0
        val total = (N * sps).toInt()
        val out = FloatArray(total)
        if (!kitMode && starts.isEmpty()) return out
        val base = if (kitMode) 2.0.pow(pitch / 12.0)
            else srcSr.toDouble() / sr * (if (repitch && origBpm > 1f) bpm / origBpm.toDouble() else 1.0) * 2.0.pow(pitch / 12.0)
        var last: Hit? = null
        java.util.Arrays.fill(stepSlice, -1)
        var ringing = -1
        val events = ArrayList<Ev>()
        for (i in 0 until N) {
            val st = seq[i]
            if (st.tok == '.') { stepSlice[i] = ringing; continue }
            if (st.tok == '-') { ringing = -1; continue }
            val h = resolve(i, st.tok, last) ?: continue
            last = h
            ringing = h.slice
            stepSlice[i] = h.slice
            var j = i + 1
            while (j < N && seq[j].tok == '.') j++
            val t0 = i * sps
            val tEnd = j * sps
            val dur = (tEnd - t0) * st.gate.coerceIn(0.1f, 1f)
            var rate = base * 2.0.pow((h.pitch + st.pitch) / 12.0)
            var rateEnd = 1.0
            var rev = h.rev != st.rev
            var hits = (h.hits * st.stut).coerceIn(1, 12)
            var hitLen = sps / hits
            when (st.fx) {
                1 -> { hitLen = sps / 2; hits = max(hits, (dur / hitLen).roundToInt().coerceAtLeast(1)) }
                2 -> rev = !rev
                3 -> rate *= 0.5
                4 -> rateEnd = 0.0
            }
            // KIT: each slot is its own one-shot, played from its start
            val d = if (kitMode) kit[h.slice] ?: continue else brk!!
            if (kitMode) rate *= kitSr[h.slice].toDouble() / sr
            // a slice plays from its grid spot, or from its hit if that comes a little early (pushed notes stay pushed)
            val hit = if (kitMode) 0 else starts[h.slice]
            val grid = if (kitMode) 0 else (h.slice.toLong() * d.size / max(1, starts.size)).toInt()
            val from0 = if (kitMode || rev) hit else min(hit, grid)
            val early = if (kitMode || rev) 0.0 else (grid - from0) / rate
            for (k in 0 until hits) {
                val s0 = t0 + k * hitLen
                if (s0 >= t0 + dur) break
                val maxLen = if (k == hits - 1) t0 + dur - s0 else min(hitLen, t0 + dur - s0)
                // rolls retrigger the hit itself; a single hit keeps the break's timing
                if (k == 0 && hits == 1) events.add(Ev(s0 - early, from0, maxLen + early, rate, rateEnd, h.gain, rev, d))
                else events.add(Ev(s0, hit, maxLen, rate, rateEnd, h.gain, rev, d))
            }
        }
        // each hit runs until the next one starts (or its gate ends), with a short crossfade between them
        events.sortBy { it.at }
        for ((i, e) in events.withIndex()) {
            val next = events.getOrNull(i + 1)?.at ?: total.toDouble()
            val len = min(e.maxLen, next - e.at)
            if (len >= 1.0) mix(out, e.d, e.at.toInt(), len.toInt(), e.from, e.rate, e.rateEnd, e.gain, e.rev)
        }
        return out
    }

    private class Ev(val at: Double, val from: Int, val maxLen: Double, val rate: Double, val rateEnd: Double, val gain: Float, val rev: Boolean, val d: FloatArray)
    private const val XF = 48

    /**
     * Add one hit: [len] samples plus an [XF]-sample tail that crossfades into the next hit, so slices that
     * follow each other in the break join seamlessly (no click or dip at every 16th).
     */
    private fun mix(out: FloatArray, d: FloatArray, at: Int, len: Int, from: Int, rate: Double, rateEnd: Double, gain: Float, rev: Boolean) {
        if (len <= 0) return
        val total = len + XF
        // reverse plays the same stretch of audio backwards
        val span = total * rate * (if (rateEnd < 1.0) (1.0 + rateEnd) / 2.0 else 1.0)
        var pos = if (rev) from + span else from.toDouble()
        for (k in 0 until total) {
            val o = at + k
            if (o >= out.size) break
            if (o < 0) { pos += if (rev) -rate else rate; continue }
            val idx = pos.toInt()
            if (idx < 0 || idx >= d.size - 1) break
            val f = (pos - idx).toFloat()
            var s = d[idx] + (d[idx + 1] - d[idx]) * f
            if (k < XF && at > 0) s *= k / XF.toFloat()
            if (k >= len) s *= 1f - (k - len) / XF.toFloat()
            out[o] += s * gain
            val r = if (rateEnd < 1.0) rate * (1.0 - (1.0 - rateEnd) * min(k, len) / len) else rate
            pos += if (rev) -r else r
        }
    }

    /** Bounce: the loop with the whole-break FX printed in. */
    fun bounce(sr: Int, bpm: Float): FloatArray {
        val dry = render(sr, bpm)
        val fx = BreakFx(sr)
        val l = FloatArray(dry.size)
        val r = FloatArray(dry.size)
        val blk = 256
        var i = 0
        val bl = FloatArray(blk); val br = FloatArray(blk)
        while (i < dry.size) {
            val n = min(blk, dry.size - i)
            System.arraycopy(dry, i, bl, 0, n)
            java.util.Arrays.fill(br, 0, blk, 0f)
            fx.process(bl, br, n)
            System.arraycopy(bl, 0, l, i, n)
            i += n
        }
        return l
    }

    /** A break slice as a one-shot, whatever mode BRAKR is in (for filling KIT slots). */
    fun sliceAudioOf(k: Int): FloatArray {
        val was = kitMode
        kitMode = false
        try { return sliceAudio(k) } finally { kitMode = was }
    }

    /** One slice as its own sample (for TO KIT): from its hit to the next slice. */
    fun sliceAudio(k: Int): FloatArray {
        if (kitMode) return kit.getOrNull(k)?.copyOf() ?: FloatArray(0)
        val d = src ?: return FloatArray(0)
        val a = starts[k]
        val b = if (k + 1 < starts.size) starts[k + 1] else d.size
        val tail = min(d.size, b + (b - a) / 2)
        val out = d.copyOfRange(a, tail)
        val fo = min(256, out.size / 3)
        for (i in 0 until fo) out[out.size - 1 - i] *= i / fo.toFloat()
        return out
    }

    /** Slices the current chop uses, in order of first use (up to 16). */
    fun usedSlices(): List<Int> {
        val used = ArrayList<Int>()
        var last: Hit? = null
        for (i in 0 until N) {
            val h = resolve(i, seq[i].tok, last) ?: continue
            last = h
            if (h.slice !in used && used.size < 16) used.add(h.slice)
        }
        return used
    }

    /** Hit info for TO KIT: slice, gain, pitch per step (null = no new hit). */
    fun stepHit(i: Int, lastSlice: Int): Triple<Int, Float, Int>? {
        val prev = if (lastSlice >= 0) Hit(lastSlice, 1f, false, 0, 1) else null
        val h = resolve(i, seq[i].tok, prev) ?: return null
        return Triple(h.slice, h.gain, h.pitch + seq[i].pitch)
    }
}

/** Whole-break sound: classic sampler rate (44.1 → 4 kHz), filter, drive, bit crush and reverb. */
class BreakFx(private val sr: Int) {
    private var acc = 0.0
    private var held = 0f
    private val f1 = Zdf()
    private val post = Zdf()
    private val verb = Reverb(sr)
    private var lastCut = -1f
    private var lastPost = -1f

    /** [l] in (mono) -> [l], [r] out (stereo). */
    fun process(l: FloatArray, r: FloatArray, n: Int) {
        val rk = Breaker.rateK.coerceIn(4f, 44.1f)
        val step = rk * 1000.0 / sr
        val fil = Breaker.filter
        val drive = Breaker.drive
        val crush = Breaker.crush
        val vmix = Breaker.verb
        val lp = fil < 0.48f
        val hp = fil > 0.52f
        val cut = when {
            lp -> 180f * (20000f / 180f).pow(fil / 0.48f)
            hp -> 20f * (2500f / 20f).pow((fil - 0.52f) / 0.48f)
            else -> 0f
        }
        if (cut != lastCut && cut > 0f) { f1.set(sr, cut, 0.25f); lastCut = cut }
        val pc = min(rk * 500f * 0.9f, sr * 0.45f)
        if (pc != lastPost) { post.set(sr, pc, 0.05f); lastPost = pc }
        val lv = 2f.pow(16f - crush * 12f)
        val dk = 1f + drive * 8f
        verb.room = 0.82f
        for (i in 0 until n) {
            var x = l[i]
            if (rk < 44f) {
                acc += step
                if (acc >= 1.0) { acc -= Math.floor(acc); held = x }
                post.p(held)
                x = post.low
            }
            if (lp || hp) { f1.p(x); x = if (lp) f1.low else f1.high }
            if (drive > 0.01f) x = tanh(x * dk) / (1f + drive * 1.5f)
            if (crush > 0.01f) x = Math.round(x * lv) / lv
            var a = x
            var b = x
            if (vmix > 0.01f) {
                verb.process(x)
                a += verb.outL * vmix * 0.7f
                b += verb.outR * vmix * 0.7f
            }
            l[i] = a
            r[i] = b
        }
    }
}

/** Plays the rendered BRAKR loop in the engine, in time with the sequencer, with the 4 performance pads. */
class BreakPlayer(private val sr: Int) {
    @Volatile var loop: FloatArray? = null
    @Volatile var playing = false
    /** Held performance pads: 1 STUTTER · 2 REVERSE · 4 STRETCH · 8 TAPE STOP. */
    @Volatile var perf = 0
    @Volatile var position = 0.0
        private set
    private var ghost = 0.0
    private var pos = 0.0
    private var lastPerf = 0
    private var stutStart = 0.0
    private var stutPh = 0.0
    private var stopRate = 1.0
    private val fx = BreakFx(sr)
    private val tl = FloatArray(1024)
    private val tr = FloatArray(1024)
    @Volatile var level = 0f

    fun restart() { ghost = 0.0; pos = 0.0 }

    fun render(outL: FloatArray, outR: FloatArray, n: Int, spb: Double, synced: Boolean, blockStartBeats: Double) {
        val lp = loop
        if (!playing || lp == null || lp.size < 2) { level *= 0.9f; return }
        val len = lp.size.toDouble()
        if (synced) ghost = (blockStartBeats * spb) % len
        val p = perf
        if (p and 1 != 0 && lastPerf and 1 == 0) { val q = spb / 8.0; stutStart = Math.floor(ghost / q) * q; stutPh = 0.0 }
        if (p and 8 != 0 && lastPerf and 8 == 0) stopRate = 1.0
        if (p and 14 != 0 && lastPerf and 15 == 0) pos = ghost
        lastPerf = p
        var pk = 0f
        for (i in 0 until n) {
            when {
                p and 1 != 0 -> { pos = stutStart + stutPh; stutPh += 1.0; if (stutPh >= spb / 8.0) stutPh = 0.0 }
                p and 2 != 0 -> { pos -= 1.0 }
                p and 4 != 0 -> { pos += 0.5 }
                p and 8 != 0 -> { stopRate = max(0.0, stopRate - 1.0 / spb); pos += stopRate }
                else -> pos = ghost
            }
            pos = ((pos % len) + len) % len
            val idx = pos.toInt()
            val f = (pos - idx).toFloat()
            val a = lp[idx]
            val b = lp[if (idx + 1 < lp.size) idx + 1 else 0]
            // a stopping tape fades out with its speed (no stuck DC when it halts)
            val g = if (p and 15 == 8) Math.sqrt(stopRate).toFloat() else 1f
            tl[i] = (a + (b - a) * f) * g
            ghost += 1.0
            if (ghost >= len) ghost -= len
        }
        position = pos / len
        fx.process(tl, tr, n)
        for (i in 0 until n) {
            outL[i] += tl[i] * 0.9f
            outR[i] += tr[i] * 0.9f
            val m = max(abs(tl[i]), abs(tr[i])); if (m > pk) pk = m
        }
        level = max(pk, level * 0.9f)
    }
}

/** Eight breaks made on the Thor, so BRAKR has something to chop straight away. */
object BreakKit {
    class Def(val name: String, val bpm: Float, val swing: Float, val k: String, val s: String, val h: String, val o: String, val r: String)

    private fun b(name: String, bpm: Float, swing: Float, k: String, s: String, h: String, o: String = "", r: String = "") =
        Def(name, bpm, swing, k, s, h, o, r)

    // x = full hit, g = ghost (soft) · two bars of 16ths per lane
    val DEFS = listOf(
        b("DUSTY 92", 92f, 0.12f,
            "x.x.......x.....x.x....x..x.....",
            "....x..g.g..x..g....x..g.g..x.g.",
            "x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.", o = "..............x...............x."),
        b("SOUL FOUR 100", 100f, 0.08f,
            "x.........x.x...x.....x...x.....",
            "....x.......x.......x..g....x...",
            "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"),
        b("RIDE OUT 110", 110f, 0.05f,
            "x.x.......xx....x.x.......x.....",
            "....x..g.g..x.......x..g.g..x..g",
            "", r = "x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.x."),
        b("STEPPER 120", 120f, 0.0f,
            "x.........x.....x.........x.x...",
            "....x.......x.......x.......x...",
            "..x...x...x...x...x...x...x...x.", o = "......x.......x.......x.......x."),
        b("GHOSTLY 95", 95f, 0.15f,
            "x..x......x.....x..x....x.x.....",
            "....x.gg.g..x.g.....x.g..g..xgg.",
            "x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.x."),
        b("RUSH 136", 136f, 0.0f,
            "x.x.......xx....x.x.......x.....",
            "....x..g.g..x..g....x..g.g..x.x.",
            "x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.x."),
        b("SNAP 104", 104f, 0.1f,
            "x......x..x.....x.....x...x..x..",
            "....x.......x...g...x.......x...",
            "x.x.x.xxx.x.x.x.x.x.x.xxx.x.x.x."),
        b("BASEMENT 88", 88f, 0.16f,
            "x.......x.x.....x.x.....x.......",
            "....x..g....x.g.....x..g....x...",
            "x.xxx.xxx.xxx.xxx.xxx.xxx.xxx.xx", o = "......................x.........")
    )

    private const val TAU = 2.0 * PI

    fun make(i: Int, sr: Int): FloatArray {
        val d = DEFS[i]
        val rnd = java.util.Random(1000L + i)
        val sps = sr * 60.0 / d.bpm / 4.0
        val len = (32 * sps).toInt()
        val out = FloatArray(len + sr)
        fun at(step: Int): Int {
            val sw = if (step % 2 == 1) d.swing * sps else 0.0
            return (step * sps + sw + (rnd.nextGaussian() * sr * 0.002)).toInt().coerceAtLeast(0)
        }
        fun add(x: FloatArray, pos: Int, g: Float) { for (k in x.indices) { val o = pos + k; if (o < out.size) out[o] += x[k] * g } }
        val kick = kick(sr, rnd)
        val snare = snare(sr, rnd, 0.22f)
        val ghost = snare(sr, rnd, 0.1f)
        val hat = hat(sr, rnd, 0.05f)
        val open = hat(sr, rnd, 0.3f)
        val ride = ride(sr, rnd)
        for (step in 0 until 32) {
            val p = at(step)
            val v = 0.85f + rnd.nextFloat() * 0.15f
            when (d.k.getOrNull(step)) { 'x' -> add(kick, p, v); 'g' -> add(kick, p, v * 0.5f) }
            when (d.s.getOrNull(step)) { 'x' -> add(snare, p, v * 0.9f); 'g' -> add(ghost, p, v * 0.3f) }
            when (d.h.getOrNull(step)) { 'x' -> add(hat, p, v * (if (step % 2 == 0) 0.32f else 0.22f)) }
            when (d.o.getOrNull(step)) { 'x' -> add(open, p, v * 0.3f) }
            when (d.r.getOrNull(step)) { 'x' -> add(ride, p, v * (if (step % 4 == 0) 0.3f else 0.22f)) }
        }
        // a little room, glue and dust so it sounds like a record, not a drum machine
        val verb = Reverb(sr)
        verb.room = 0.55f
        var lp = 0f
        val a = (1.0 - exp(-2 * PI * 9000.0 / sr)).toFloat()
        val res = FloatArray(len)
        for (k in 0 until len) {
            verb.process(out[k])
            var x = out[k] + (verb.outL + verb.outR) * 0.08f
            x = tanh(x * 1.4f) / 1.2f
            lp += (x - lp) * a
            res[k] = lp + (rnd.nextFloat() - 0.5f) * 0.002f
        }
        var pk = 0f
        for (x in res) pk = max(pk, abs(x))
        if (pk > 0f) for (k in res.indices) res[k] *= 0.9f / pk
        return res
    }

    /** Single drum sounds for KIT slots. */
    val SOUNDS = arrayOf("THOR KICK", "THOR SNARE", "THOR HAT", "THOR GHOST", "THOR OPEN HAT", "THOR RIDE")

    fun sound(i: Int, sr: Int): FloatArray {
        val rnd = java.util.Random(77L + i)
        val raw = when (i) {
            0 -> kick(sr, rnd)
            1 -> snare(sr, rnd, 0.22f)
            2 -> hat(sr, rnd, 0.06f)
            3 -> snare(sr, rnd, 0.1f)
            4 -> hat(sr, rnd, 0.35f)
            else -> ride(sr, rnd)
        }
        var pk = 0f
        for (x in raw) pk = max(pk, abs(x))
        if (pk > 0f) for (k in raw.indices) raw[k] *= (if (i == 3) 0.45f else 0.9f) / pk
        return raw
    }

    private fun kick(sr: Int, rnd: java.util.Random): FloatArray {
        val n = (sr * 0.32f).toInt()
        var ph = 0.0
        return FloatArray(n) { i ->
            val t = i / sr.toFloat()
            val f = 46f + 74f * exp(-t * 30f)
            ph += TAU * f / sr
            var s = sin(ph).toFloat() * exp(-t * 11f)
            if (i < sr / 400) s += (rnd.nextFloat() * 2f - 1f) * 0.4f * (1f - i * 400f / sr)
            tanh(s * 1.6f)
        }
    }

    private fun snare(sr: Int, rnd: java.util.Random, dur: Float): FloatArray {
        val n = (sr * (dur + 0.12f)).toInt()
        var ph = 0.0
        var prev = 0f
        var hp = 0f
        var bp = 0f
        return FloatArray(n) { i ->
            val t = i / sr.toFloat()
            ph += TAU * (195.0 - 25.0 * min(1f, t * 20f)) / sr
            val tone = sin(ph).toFloat() * exp(-t * 28f) * 0.55f
            val x = rnd.nextFloat() * 2f - 1f
            hp = 0.8f * (hp + x - prev)
            prev = x
            bp += (hp - bp) * 0.45f
            tone + bp * exp(-t * (4.2f / dur)) * 0.9f
        }
    }

    private fun hat(sr: Int, rnd: java.util.Random, dur: Float): FloatArray {
        val n = (sr * dur * 1.5f).toInt()
        var prev = 0f
        var hp = 0f
        var hp2 = 0f
        var prev2 = 0f
        return FloatArray(n) { i ->
            val t = i / sr.toFloat()
            val x = rnd.nextFloat() * 2f - 1f
            hp = 0.6f * (hp + x - prev); prev = x
            hp2 = 0.6f * (hp2 + hp - prev2); prev2 = hp
            hp2 * exp(-t * (5f / dur))
        }
    }

    private fun ride(sr: Int, rnd: java.util.Random): FloatArray {
        val n = (sr * 0.9f).toInt()
        val fr = doubleArrayOf(3210.0, 4310.0, 5170.0, 6480.0, 7390.0, 8820.0)
        val ph = DoubleArray(fr.size) { rnd.nextDouble() }
        var prev = 0f
        var hp = 0f
        return FloatArray(n) { i ->
            val t = i / sr.toFloat()
            var s = 0f
            for (k in fr.indices) { ph[k] += fr[k] / sr; if (ph[k] >= 1.0) ph[k] -= 1.0; s += if (ph[k] < 0.5) 0.16f else -0.16f }
            s += (rnd.nextFloat() * 2f - 1f) * 0.25f
            hp = 0.7f * (hp + s - prev); prev = s
            hp * (exp(-t * 4.5f) * 0.7f + exp(-t * 40f) * 0.5f)
        }
    }
}

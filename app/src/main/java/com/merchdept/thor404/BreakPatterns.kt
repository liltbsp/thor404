package com.merchdept.thor404

/**
 * BRAKR pattern library: 2-bar edits (32 sixteenths) of the loaded break. Most steps play the break's
 * own slices (so its ghost notes, hats and swing stay), re-ordered the way jungle edits are cut.
 *
 * Written as space-separated tokens:
 *   N      slice N of the break (16ths, 0-31 = its first two bars)
 *   bN     beat N (slices 4N..4N+3)          eN   eighth N (slices 2N, 2N+1)
 *   K S H O G   the break's kick / snare / hat / open hat / ghost nearest this spot
 *   k s h  2nd-nearest kick / snare / hat
 *   R T Z  snare roll x2 / x3 / x4 · r reversed snare · u / d snare up / down 5 · ~ last hit again
 *   .      let the last hit ring on · -  silence
 * Suffixes on N, bN, eN or a hit: <  reverse · ^n  up n semitones · vn  down n · *n  n hits in the step
 */
object BreakPatterns {
    class Pat(val name: String, val genre: Int, val src: String, val pitch: Int = 0) {
        val steps: List<BStep> = parse(src).also { require(it.size == 32) { "pattern $name has ${it.size} steps" } }
    }

    val GENRES = arrayOf("JUNGLE", "INTELLIGENT", "DRUM N BASS", "BREAKCORE")
    val SHORT = arrayOf("JUNGLE", "INTEL", "DNB", "BRKCORE")
    val SUGG_BPM = intArrayOf(165, 164, 174, 190)

    private const val ROLES = "KkSsGHhORTZrud~"

    /** Expand one pattern string into steps. */
    fun parse(src: String): List<BStep> {
        val out = ArrayList<BStep>()
        for (raw in src.trim().split(Regex("\\s+"))) {
            if (raw.isEmpty() || raw == "|") continue
            if (raw == ".") { out.add(BStep('.')); continue }
            if (raw == "-") { out.add(BStep('-')); continue }
            // split head from suffixes
            var i = 0
            val head = StringBuilder()
            if (raw[0] == 'b' || raw[0] == 'e') { head.append(raw[0]); i = 1 }
            while (i < raw.length && raw[i].isDigit()) { head.append(raw[i]); i++ }
            if (head.isEmpty() && i < raw.length && raw[i] in ROLES) { head.append(raw[i]); i++ }
            var rev = false
            var pitch = 0
            var hits = 1
            while (i < raw.length) {
                val c = raw[i++]
                val num = StringBuilder()
                while (i < raw.length && raw[i].isDigit()) num.append(raw[i++])
                val n = num.toString().toIntOrNull() ?: 0
                when (c) {
                    '<' -> rev = true
                    '^' -> pitch += n
                    'v' -> pitch -= n
                    '*' -> hits = n.coerceIn(1, 4)
                    else -> throw IllegalArgumentException("bad token $raw")
                }
            }
            val h = head.toString()
            fun slice(p: Int) = BStep('#', pitch, 1f, rev, hits, 0, p)
            when {
                h.startsWith("b") -> {
                    val b = h.substring(1).toInt()
                    val idx = (0 until 4).map { 4 * b + it }
                    for (p in if (rev) idx.reversed() else idx) out.add(slice(p))
                }
                h.startsWith("e") -> {
                    val e = h.substring(1).toInt()
                    val idx = listOf(2 * e, 2 * e + 1)
                    for (p in if (rev) idx.reversed() else idx) out.add(slice(p))
                }
                h[0].isDigit() -> out.add(slice(h.toInt()))
                else -> out.add(BStep(h[0], pitch, 1f, rev, hits, 0))
            }
        }
        return out
    }

    private fun p(genre: Int, name: String, src: String, pitch: Int = 0) = Pat(name, genre, src, pitch)

    // two-step bar helpers (the break's nearest kicks and snares on the DnB spots, its own slices between)
    private const val TWO_A = "K 1 2 3 S 5 6 7 8 9 K 11 S 13 14 15"
    private const val TWO_B = "K 17 18 19 S 21 22 23 24 25 K 27 S 29 30 31"

    val ALL: List<Pat> = listOf(
        // ---------------------------------------------------------------- JUNGLE
        p(0, "STRAIGHT ROLLER", "b0 b1 b2 b3 b4 b5 b6 b7"),
        p(0, "BEAT FLIP", "b0 b1 b2 b3 b0 b1 b6 b7"),
        p(0, "SNARE PUSH", "b0 b1 b2 b1 b4 b5 b6 b5"),
        p(0, "THREE EIGHTS", "e0 e1 e2 e0 e1 e2 e6 e7 e8 e9 e10 e8 e9 e10 e14 e15"),
        p(0, "AMEN STYLE", "b0 b1 e4 4 5 b3 b4 b5 e12 4 4 12 12*2 12*4 12*4"),
        p(0, "STUTTER KICK", "0 0 2 3 b1 8 8 10 11 b3 16 16 18 19 b5 24 24 26 27 b7"),
        p(0, "RAGGA", "b0 e2 4 4 e4 e5 b3 b4 e10 20 20 e12 e13 b7"),
        p(0, "HALF ROLL", "0 . 1 . 2 . 3 . b2 b3 b4 b5 b6 12*2 12*2 12*4 12*4"),
        p(0, "BACKSPIN", "b0 b1 b2 b3 b4 b5 b6< b7<"),
        p(0, "SNARE STORM", "b0 b1 b2 b3 b4 b5 12 12 12 12 12*2 12*2 12*4 12*4"),
        p(0, "JUNGLE TWO STEP", "K . 2 3 S 5 6 7 8 9 K 11 S 13 14 15 K . 18 19 S 21 22 23 24 25 K 27 S 29 S*2 S*4"),
        p(0, "DOUBLE TIME", "e0 e2 e0 e2 e4 e6 e4 e6 e8 e10 e8 e10 e12 e14 e12 e6"),
        p(0, "GHOST TOWN", "b0 b1 e4 G G b3 b4 b5 e12 G G b7"),
        p(0, "RUSH HOUR", "b0 b1 b0 b1 b4 b5 b4 b5"),
        p(0, "REVERSE SNARES", "b0 4< 5 6 7 b2 12< 13 14 15 b4 20< 21 22 23 b6 28< 28*2 28*4 28*4"),
        p(0, "OLDSKOOL", "b0 b1 b2 b3 b0 b1 e4 e5 e14 e15"),
        p(0, "DARKSIDE", "b0v2 b1 b2 b3 b4v3 b5 b6 12v5 12v5*2 12v7*4 12v9*4"),
        p(0, "LAZY", "b0 b1 8 . . . b3 b4 b5 24 . . . b7"),
        p(0, "CHOP SUEY", "0 1 4 5 8 9 12 13 0 1 4 5 12 13 12 13 16 17 20 21 24 25 28 29 16 17 20 21 28 29 28*2 28*4"),
        p(0, "TIME TRAVEL", "b0 b1 b2 b3 b4 b5 e12 e12 e13 e13"),
        p(0, "DUB SIREN", "b0 b1 b2 b3 b4 b5 b6 4^5 4^7 4^9 4^12"),
        p(0, "TWO BAR TALK", "b0 b1 b2 b3 b4 b1 e12 e13 e6 12*2 12*4"),
        // ---------------------------------------------------------------- INTELLIGENT
        p(1, "PURE ROLL", "b0 b1 b2 b3 b4 b5 b6 b7"),
        p(1, "LIQUID LIFT", "b0 b1 b2 b3 b4 b5 b2 b3"),
        p(1, "SOFT SWAP", "b0 b1 b2 b3 b0 b1 b2 b7"),
        p(1, "FLOAT", "0 . 1 . 2 . 3 . b2 b3 0 . 1 . 2 . 3 . b6 b7"),
        p(1, "GLIDE", "b0 b1 b2 b3 b4 b5 e12 e13 e6 e7"),
        p(1, "GHOST NOTES", "b0 b1 e4 G 11 b3 b4 b5 e12 G 27 b7"),
        p(1, "DEEP SPACE", "b0 b1 b2 b3 b4 b5 b6 b7", pitch = -2),
        p(1, "SKY GROOVE", "b0 b1 b0 b3 b4 b5 b6 b7"),
        p(1, "RAIN DANCE", "e0 e1 e2 e3 e4 e5 e2 e3 e8 e9 e10 e11 e12 e13 e14 e15"),
        p(1, "RIDE OUT", "H 1 H 3 b1 H 9 H 11 b3 H 17 H 19 b5 H 25 H 27 b7"),
        p(1, "SUNRISE", "b0 b1 b2 b3 b4 b5 b6 28 29 S S*2"),
        p(1, "VELVET", "b0 b1 b2 b1 b4 b5 b6 b7", pitch = -1),
        p(1, "MOONLIGHT", "b0 b1 b2 b3 b4 b5 b6 b3"),
        p(1, "DRIFT", "b0 b1 e4 e4 b3 b4 b5 e12 e12 b7"),
        p(1, "HALF STEP", "b0 b0 S 5 6 7 b3 b4 b4 S 21 22 23 b7"),
        p(1, "BLUE NOTE", "b0 b1 b2 b3 b4 b5 b6 28 29 30v2 31v4"),
        p(1, "SKYLINE", "e0 e1 e2 e3 e4 e5 e6 e5 e8 e9 e10 e11 e12 e13 e14 e13"),
        p(1, "TIDE POOL", "b0 b1 b2 b3 b0 b1 b2 b3"),
        p(1, "STARGAZER", "b0 b1 b2 b3 b4 b5 28 29 30 31 12 13 14 15"),
        p(1, "LOGICAL", "b0 b1 b2 b3 b4 b5 b6 e14 G G"),
        p(1, "ATMOSPHERE", "b0 b1 b2 b3 b4 b5 b6 b7", pitch = -3),
        // ---------------------------------------------------------------- DRUM N BASS
        p(2, "TWO STEP", "$TWO_A $TWO_B"),
        p(2, "TWO STEP GHOST", "K 1 2 3 S 5 6 G 8 9 K 11 S 13 G 15 K 17 18 19 S 21 22 G 24 25 K 27 S 29 G 31"),
        p(2, "HALF TIME", "K 1 2 3 4 5 6 7 S 9 10 11 12 13 14 15 K 17 18 19 20 21 K 23 S 25 26 27 28 29 30 31"),
        p(2, "STEPPER", "K 1 2 3 S 5 6 7 K 9 10 11 S 13 14 15 K 17 18 19 S 21 22 23 K 25 K 27 S 29 30 31"),
        p(2, "ROLLER", "$TWO_A K 17 18 19 S 21 22 23 8 9 K 11 S 13 S*2 S*4"),
        p(2, "NEUROFUNK", "K . . . S . . K . . K . S . . . K . . . S . . K . K K . S . S*2 S*4"),
        p(2, "JUMP UP", "K . K . S . . . K . K . S . . . K . K . S . . . K . K K S . S*2 S*4"),
        p(2, "TECHSTEP", "K 1 2 3 S 5 6 7 K 9 10 K S 13 14 15 K 17 18 19 S 21 22 23 K 25 26 K S 29 30 G"),
        p(2, "DANCEFLOOR", "K 1 2 3 S 5 K 7 8 9 K 11 S 13 14 15 K 17 18 19 S 21 K 23 24 25 K 27 S 29 S S*2"),
        p(2, "MINIMAL", "K . . . S . . . . . K . S . . . K . . . S . . . . . K . S . . ."),
        p(2, "BREAK TWO STEP", "b0 S 5 6 7 8 9 K 11 S 13 14 15 b4 S 21 22 23 24 25 K 27 S 29 30 31"),
        p(2, "SHUFFLE KICK", "K 1 2 K 4 5 K 7 S 9 10 K 12 13 K 15 K 17 18 K 20 21 K 23 S 25 K 27 S 29 S*2 S*4"),
        p(2, "HALFTIME SWING", "K 1 2 3 4 5 K 7 S 9 10 11 12 13 14 15 K 17 18 19 20 21 K 23 S 25 26 27 G 29 G 31"),
        p(2, "BOOMBAP DNB", "K 1 2 3 S 5 6 K 8 K K 11 S 13 14 15 K 17 18 19 S 21 22 K 24 K K 27 S 29 G G"),
        p(2, "RUFF TWO STEP", "K 1 G 3 S 5 G 7 8 9 K 11 S 13 G 15 K 17 G 19 S 21 G 23 24 G K 27 S 29 S*2 S*2"),
        p(2, "FILL END", "$TWO_A K 17 18 19 S 21 22 23 S S S S S*2 S*2 S*4 S*4"),
        p(2, "SNARE ROLL UP", "$TWO_A K 17 18 19 S 21 22 23 24 25 K 27 S^2*2 S^4*2 S^7*4 S^9*4"),
        p(2, "OFFBEAT", "K H 2 H S H 6 H 8 H K H S H 14 H K H 18 H S H 22 H 24 H K H S H 30 H"),
        p(2, "STOMP", "K 1 2 3 S 5 6 7 K 9 10 11 S 13 14 15 K K K 19 S 21 22 23 K 25 26 27 S S S*2 S*4"),
        p(2, "LIQUID TWO STEP", "$TWO_A $TWO_B", pitch = -2),
        p(2, "HALFSTEP DROP", "K . . . . . . . S . . . . . . . K . . K . . . . S . . . . . S*2 S*4"),
        p(2, "BREAK RIDE", "K H 2 H S H 6 H 8 H K H S H G H K H 18 H S H 22 H 24 H K H S H S*2 S*4"),
        // ---------------------------------------------------------------- BREAKCORE
        p(3, "BREAK ABUSE", "b0 4*4 4*4 b2 12*4 12*4 b4 b5 20*4 20*4 28*4 28*4 0< 1< 2< 3< b7"),
        p(3, "GABBA CHOP", "0 0 0 0 4 0 0 0 0 0 0 0 4 0 4*2 4*4 16 16 16 16 20 16 16 16 16 16 16 16 20 20*2 20*4 20*4"),
        p(3, "GLITCH SPRAY", "b0 0*3 1*3 2*4 3*4 b2 12^5*2 12^7*2 12^12*4 12*4 b4 4< 5< 6< 7< b6 28*4 28^5*4 28^7*4 28^12*4"),
        p(3, "MACHINE GUN", "b0 4*4 4*4 4*4 4*4 b2 4^2*4 4^4*4 4^5*4 4^7*4 b4 12*4 12*4 12^5*4 12^7*4 b6 12^12*4 12^12*4 12^12*4 12^12*4"),
        p(3, "PITCH RAVE", "b0^5 b1^5 b2^7 b3^7 b4^12 b5^12 b6^12 4^12*4 4^12*4 4^12*4 4^12*4"),
        p(3, "BACKWARDS", "b0< b1 b2< b3 b4< b5 b6< b7<"),
        p(3, "SLICE SALAD", "0 15 1 14 2 13 3 12 4 11 5 10 6 9 7 8 16 31 17 30 18 29 19 28 20 27 21 26 22 25 23 24"),
        p(3, "STUTTERFLY", "0 0*2 0*3 0*4 4 4*2 4*3 4*4 8 8*2 8*3 8*4 12 12*2 12*3 12*4 16 16*2 16*3 16*4 20 20*2 20*3 20*4 24 24*2 24*3 24*4 28 28*2 28*3 28*4"),
        p(3, "RAGE ROLL", "b0 4*3 4*3 4*4 4*4 b2 12*3 12*3 12*4 12*4 b4 20*3 20*3 20*4 20*4 b6 28*3 28^5*3 28^7*4 28^12*4"),
        p(3, "HALF SPEED HELL", "0 . 1 . 2 . 3 . 4 . 5 . 6 . 7 . 4*4 4*4 4*4 4*4 4v5*4 4v7*4 4v12*4 4v12*4 b6 b7"),
        p(3, "DRILL N BASS", "0 4*2 0 4*3 0 0 4*4 4 8 12*2 8 12*3 8 8 12*4 12 16 20*2 16 20*3 16 16 20*4 20 24 28*2 24 28*3 24 24 28*4 28*4"),
        p(3, "TIME BOMB", "b0 b1 b2 b3 4 4 4 4 4*2 4*2 4*2 4*2 4*3 4*3 4*3 4*3 4*4 4*4 4*4 4*4"),
        p(3, "TWISTED", "0 0 0 0 4 4 4 4 8 8 8 8 12 12 4*4 4*4 12 12 12 12 8 8 8 8 4 4 4 4 0 0 12*4 12*4"),
        p(3, "SCATTER BRAIN", "0 - 4 - 8 - 12 - 2< - 6 - 4*4 - 12*4 - 16 - 20 - 24 20 - 28*2 - 28*4 28< 30< 31< 28*4 - 4*4"),
        p(3, "FINAL BOSS", "b0 4*4 4^5*4 4^7*4 4^12*4 b2 12*4 12^5*4 12^7*4 12^12*4 b4^12 b5^12 b6< 28^12*4 28^12*4 28^12*4 28^12*4")
    )

    fun of(genre: Int): List<Pat> = ALL.filter { it.genre == genre }

    /** Lane a hit token is drawn in: 0 kick, 1 snare, 2 hat, 3 break slice, -1 none. */
    fun lane(c: Char): Int = when (c) {
        'K', 'k' -> 0
        'S', 's', 'G', 'R', 'T', 'Z', 'r', 'u', 'd' -> 1
        'H', 'h', 'O' -> 2
        '=', '~', '#' -> 3
        in '0'..'9', in 'A'..'F' -> 3
        else -> -1
    }
}

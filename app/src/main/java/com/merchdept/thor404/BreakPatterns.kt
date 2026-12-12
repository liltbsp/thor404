package com.merchdept.thor404

/**
 * BRAKR pattern library: 2-bar (32 sixteenth) chop patterns, one character per step.
 *
 *   K kick · k 2nd kick · S snare · s 2nd snare · G ghost snare · H hat · h 2nd hat / ride · O open hat
 *   = the break's own slice at this step (plays it straight) · 0-9 A-F slice n of bar one
 *   R snare roll (2 hits) · T triplet roll (3) · Z machine-gun roll (4)
 *   r reversed snare · u snare up 5 · d snare down 5 · ~ restart the last hit
 *   . let the last hit ring on · - silence
 */
object BreakPatterns {
    class Pat(val name: String, val genre: Int, val steps: String)

    val GENRES = arrayOf("JUNGLE", "INTELLIGENT", "DRUM N BASS", "BREAKCORE")
    val SHORT = arrayOf("JUNGLE", "INTEL", "DNB", "BRKCORE")
    val SUGG_BPM = intArrayOf(165, 164, 174, 190)

    private fun p(genre: Int, name: String, a: String, b: String) = Pat(name, genre, a + b)

    val ALL: List<Pat> = listOf(
        // ---------------------------------------------------------------- JUNGLE
        p(0, "CLASSIC CHOP", "K.K.S..KG.K.S..G", "K.K.S..KG.KKS.RR"),
        p(0, "STRAIGHT THRU", "================", "========S.GSRRTT"),
        p(0, "RUFFNECK", "K..KS.GK.KK.S.G.", "K..KS.GK.K.GS.TT"),
        p(0, "HEAD NOD", "K.=.S.=.=.K.S.=.", "K.=.S.=.=.KKS.RR"),
        p(0, "TIME STRETCH", "K...S..G..K.S...", "K...S..G..K.SuSd"),
        p(0, "BACKSPIN", "K.=KS.==.=K.S.==", "K.=KS.==rrrrRRRR"),
        p(0, "DREAD BASS", "K.......S.......", "K.....K.S...G.RR"),
        p(0, "RAGGA STEP", "K.GKS.GK.GK.S.GK", "K.GKS.GK.GKKS.RT"),
        p(0, "HEX CHOP", "0123456789ABCDEF", "01234567CDCD89RR"),
        p(0, "BREAK SHUFFLE", "0123456701234567", "89AB89ABCDEFRRTT"),
        p(0, "SKIP KICK", "K..K..K.S.K..KS.", "K..K..K.S.K.S.RR"),
        p(0, "SNARE RUSH", "K.=.S.=.K.=.S.=.", "K.S.S.SSRRRRTTTT"),
        p(0, "GHOST TOWN", "K.GGS.GGK.GGS.GG", "K.GGS.GGK.G.SuSu"),
        p(0, "SPLIT BEAT", "=.=.S.=.=.=.S.=.", "K.=.S.=.K.K.S.=."),
        p(0, "OLDSKOOL", "K.H.S.H.K.K.S.H.", "K.H.S.H.KK.KS.RR"),
        p(0, "STOMPER", "K..KS..KK..KS..K", "K..KS..KK.KKSRRR"),
        p(0, "TEARDOWN", "K.K.SSK.K.SSK.SS", "KKSSKKSSRRRRTTTT"),
        p(0, "LAZY ROLL", "K.....S.==K...S.", "K.....S.==K.S.R."),
        p(0, "BUSY BODY", "KHKHSHKHHKKHSHKH", "KHKHSHKHHKKHSRTT"),
        p(0, "DUBPLATE", "K.==S.==K.==S.==", "K.==S.==K.==SdSd"),
        p(0, "REWIND", "================", "rrrr====K.=.SRTT"),
        p(0, "TWO BAR TALK", "K.G.S.GKG.K.S.GK", "G.K.S.KGK.GKSGRR"),
        // ---------------------------------------------------------------- INTELLIGENT
        p(1, "PURE ROLL", "================", "================"),
        p(1, "SOFT TWO STEP", "K.=.S.==.=K.S.==", "K.=.S.==.=K.S.=="),
        p(1, "ATMOSPHERE", "K...S.=.==K.S.=.", "K...S.=.==K.S.GG"),
        p(1, "RIDE OUT", "K.h.S.h.h.K.S.h.", "K.h.S.h.h.K.S.hh"),
        p(1, "LIQUID", "K.==S.==.=K.S.==", "K.==S.==.=KGS.G="),
        p(1, "FLOAT", "K.......S...=...", "K.....=.S...=.G."),
        p(1, "DEEP SPACE", "K.=.S.=.=.K.S.=G", "=.=.S.=.=.K.S.GG"),
        p(1, "GHOST NOTES", "K.G.S.G.G.K.S.G.", "K.G.S.G.G.KGS.GG"),
        p(1, "SHUFFLED ROLLER", "0123456789ABCDEF", "0123456789AB45EF"),
        p(1, "LOGICAL", "K.=.S..=.=K.S..=", "K.=.S..=.=K.S.G="),
        p(1, "GENTLE CHOP", "=.=.S.==.=K.S.==", "=.=.S.==.=K.SGSG"),
        p(1, "PIANO DAYS", "K..=S.=..=K.S.=.", "K..=S.=..=K.S.GS"),
        p(1, "HALF STEP", "K.......S.......", "K.......S...G..."),
        p(1, "DRIFTWOOD", "K.=.S.=.=.K.S.=.", "K.=.S.=K=.K.S.=="),
        p(1, "BLUE NOTE", "K.h.S.hGh.K.S.hG", "K.h.S.hGh.KhS.GG"),
        p(1, "SUNRISE", "0.2.4.6.8.A.C.E.", "0.2.4.6.8.A.CDEF"),
        p(1, "SKYLINE", "K..=S..=..K.S..=", "K..=S..=..K.SG.G"),
        p(1, "MOONLIGHT", "K.==S.=.==K.S.=.", "K.==S.=.==K.S.Su"),
        p(1, "VELVET", "K.G.S..GK.G.S..G", "K.G.S..GK.G.SGGG"),
        p(1, "TIDE POOL", "================", "========K.=.S.GG"),
        p(1, "STARGAZER", "K...S.=.=.K.S.=.", "K...S.=.=.K.SdSu"),
        // ---------------------------------------------------------------- DRUM N BASS
        p(2, "TWO STEP", "K...S.....K.S...", "K...S.....K.S..."),
        p(2, "TWO STEP GHOST", "K...S..G..K.S...", "K...S..G..K.S.G."),
        p(2, "HALF TIME", "K.......S.......", "K.....K.S......."),
        p(2, "STEPPER", "K...S...K...S...", "K...S...K.K.S..."),
        p(2, "ROLLER", "K.==S.=.==K.S.=.", "K.==S.=.==KKS.=."),
        p(2, "NEUROFUNK", "K...S..K..K.S...", "K...S..K.KK.S.RR"),
        p(2, "JUMP UP", "K.K.S...K.K.S...", "K.K.S...K.KKS.RR"),
        p(2, "TECHSTEP", "K...S...K..KS...", "K..KS...K..KS..G"),
        p(2, "DANCEFLOOR", "K...S.K...K.S...", "K...S.K...K.S.SS"),
        p(2, "MINIMAL", "K...S.......S...", "K...S.....K.S..."),
        p(2, "BREAK TWO STEP", "K.==S.....K.S.==", "K.==S.....K.S.RR"),
        p(2, "SHUFFLE KICK", "K..K..K.S..K..K.", "K..K..K.S.KK.SRR"),
        p(2, "HALFTIME SWING", "K.....K.S.......", "K.....K.S...K.GG"),
        p(2, "BOOMBAP DNB", "K...S..K.KK.S...", "K...S..K.KK.S.GG"),
        p(2, "RUFF TWO STEP", "K.G.S.G...K.S.G.", "K.G.S.G..GK.S.RR"),
        p(2, "FILL END", "K...S.....K.S...", "K...S...SSSSRRRR"),
        p(2, "SNARE ROLL UP", "K...S.....K.S...", "K...S.....SSRRTT"),
        p(2, "OFFBEAT", "K.H.S.H.H.K.S.H.", "K.H.S.H.H.KHS.HH"),
        p(2, "STOMP", "K...S...K...S...", "KKK.S...K...SSSS"),
        p(2, "LIQUID TWO STEP", "K.=.S.=...K.S.=.", "K.=.S.=...K.S.GG"),
        p(2, "HALFSTEP DROP", "K.......S.......", "K..K....S...K..."),
        p(2, "BREAK RIDE", "K.h.S.h.h.K.S.h.", "K.h.S.h.h.K.S.RR"),
        // ---------------------------------------------------------------- BREAKCORE
        p(3, "BREAK ABUSE", "KSKSRRZZK.S.TTZZ", "ZZZZrrrrKKSSRRRR"),
        p(3, "GABBA CHOP", "KKKKSKKKKKKKSKRR", "KKKKSKKKZZZZTTTT"),
        p(3, "GLITCH SPRAY", "K~S~K~S~R~Z~T~u~", "d~u~d~ZZ~~~~RRRR"),
        p(3, "MACHINE GUN", "ZZZZZZZZZZZZZZZZ", "SSSSRRRRTTTTZZZZ"),
        p(3, "PITCH RAVE", "SuSuSdSdSuSuZZZZ", "KdKdSuSuTTZZuudd"),
        p(3, "BACKWARDS", "rrrrK.S.rrrrK.S.", "rrrrrrrrZZZZrrrr"),
        p(3, "SLICE SALAD", "0F1E2D3C4B5A6978", "F0E1D2C3B4A59687"),
        p(3, "STUTTERFLY", "K~~~S~~~K~~~S~~~", "Z~~~T~~~R~~~u~~~"),
        p(3, "RAGE ROLL", "KTKTKTKTSZSZSZSZ", "TZTZTZTZRRRRZZZZ"),
        p(3, "HALF SPEED HELL", "K.......Z.......", "K...T...ZZZZZZZZ"),
        p(3, "DRILL N BASS", "K.SRK.SRKKSZK.SZ", "KSRZKSRZTTTTZZZZ"),
        p(3, "TIME BOMB", "S.S.S.SSSSRRRRZZ", "ZZZZZZZZ--------"),
        p(3, "TWISTED HEX", "0000444488CCRRZZ", "CCCC8888444400ZZ"),
        p(3, "SCATTER BRAIN", "K-S-K-S-Z-R-T-u-", "-K-S-KS-ZZ-RR-TT"),
        p(3, "FINAL BOSS", "KZSZKZSZuZdZuZdZ", "ZZZZZZZZZZZZZZZZ")
    )

    init {
        for (p in ALL) require(p.steps.length == 32) { "pattern ${p.name} has ${p.steps.length} steps" }
    }

    fun of(genre: Int): List<Pat> = ALL.filter { it.genre == genre }

    /** Lane a step token is drawn in: 0 kick, 1 snare, 2 hat, 3 break slice, -1 none. */
    fun lane(c: Char): Int = when (c) {
        'K', 'k' -> 0
        'S', 's', 'G', 'R', 'T', 'Z', 'r', 'u', 'd' -> 1
        'H', 'h', 'O' -> 2
        '=', '~' -> 3
        in '0'..'9', in 'A'..'F' -> 3
        else -> -1
    }
}

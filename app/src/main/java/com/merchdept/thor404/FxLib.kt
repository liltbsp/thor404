package com.merchdept.thor404

/** The effect library: 48 effects in 6 categories. X and Y say what each stick axis does. */
object FxLib {
    class Info(val name: String, val cat: Int, val x: String, val y: String, val help: String, val make: (Int) -> Fx)

    val CATS = arrayOf("FILTER/MOD", "DELAY/SPACE", "LO-FI/VINYL", "DYN/EQ", "GLITCH", "VOCAL/INPUT")

    val ALL: Array<Info> = arrayOf(
        Info("FILTER+DRIVE", 0, "LP < > HP", "UP = DRIVE", "DJ filter with drive") { FilterDrive(it) },
        Info("SUPER FILTER", 0, "CUTOFF", "LFO RATE", "Resonant filter swept in time") { SuperFilter(it) },
        Info("ISOLATOR", 0, "KILL LO < > HI", "KILL MID", "3-band kill EQ") { Isolator(it) },
        Info("STEP FILTER", 0, "DEPTH", "STEP RATE", "Filter that jumps every step") { StepFilter(it) },
        Info("STOPPER", 0, "DIVISION", "DEPTH", "Rhythmic stop-start gating") { Stopper(it) },
        Info("CHORUS", 0, "RATE", "DEPTH", "Classic stereo chorus") { Chorus(it) },
        Info("ENSEMBLE CHORUS", 0, "MODE I / I+II / II", "MIX", "80s poly-synth style chorus") { Ensemble(it) },
        Info("FLANGER", 0, "RATE", "FEEDBACK", "Jet-sweep flanger") { Flanger(it) },
        Info("PHASER", 0, "RATE", "DEPTH", "6-stage phaser") { Phaser(it) },
        Info("WAH", 0, "PEDAL", "UP = AUTO", "Pedal or auto wah") { Wah(it) },
        Info("SLICER", 0, "PATTERN", "DEPTH", "Tempo-synced gate patterns") { Slicer(it) },
        Info("TREMOLO/PAN", 0, "< TREM  PAN >", "DEPTH", "Tempo tremolo or auto-pan") { TremPan(it) },
        Info("CHROMATIC PS", 0, "SEMITONES", "DOWN = DRY", "Pitch shift in semitones") { ChromaticPS(it) },
        Info("RING MOD", 0, "FREQUENCY", "MIX", "Metallic ring modulation") { RingMod(it) },
        Info("SYNC DELAY", 1, "DIVISION", "FEEDBACK", "Tempo-synced ping-pong delay") { SyncDelay(it) },
        Info("TAPE ECHO", 1, "REPEAT RATE", "INTENSITY", "Warbly saturated tape echo") { TapeEcho(it) },
        Info("TIME CTRL DELAY", 1, "TIME (BENDS)", "FEEDBACK", "Delay you can bend in time") { TimeCtrlDelay(it) },
        Info("ECHO SPACE", 1, "TAP PATTERN", "FEEDBACK", "Multi-tap echo chamber") { EchoSpace(it) },
        Info("AFTERIMAGE", 1, "TIME", "UP HARD = HOLD", "Smearing echo with freeze") { Afterimage(it) },
        Info("REVERB", 1, "SIZE", "LEVEL", "Room to hall reverb") { ReverbFx(it) },
        Info("BIG REVERB", 1, "DECAY (> SHIMMER)", "LEVEL", "Huge lush reverb with shimmer") { BigReverb(it) },
        Info("BIG DELAY", 1, "TIME", "FEEDBACK", "Long diffused delay") { BigDelay(it) },
        Info("CLOUD DELAY", 1, "DENSITY", "LEVEL", "Granular cloud of echoes") { CloudDelay(it) },
        Info("VINYL SIM 1", 2, "CRACKLE", "WARMTH", "Dusty record: crackle and squash") { VinylSim1(it) },
        Info("VINYL SIM 2", 2, "LO-FI", "NOISE", "Narrow band, wow and noise") { VinylSim2(it) },
        Info("CASSETTE SIM", 2, "WOW", "AGE", "Worn tape: wow, hiss, dull top") { CassetteSim(it) },
        Info("LO-FI", 2, "SAMPLE RATE", "BITS", "Old sampler grit") { LoFi(it) },
        Info("WARM SATURATOR", 2, "DRIVE", "TONE", "Smooth analog-style saturation") { WarmSaturator(it) },
        Info("CRUSHER", 2, "BITS", "RATE", "Harsh bit crusher") { Crusher(it) },
        Info("RESONATOR", 2, "PITCH", "RESONANCE", "Tuned metallic resonance") { Resonator(it) },
        Info("HYPER-RESO", 2, "ROOT NOTE", "RESONANCE", "Resonates a chord in your key") { HyperReso(it) },
        Info("DOWNER", 2, "SPEED", "DEPTH", "Pitch and tone sink while held") { Downer(it) },
        Info("WAVE", 2, "RATE", "DEPTH", "Seasick pitch and level wobble") { Wave(it) },
        Info("WHIRL", 2, "SPEED", "DEPTH", "Spinning pan, phase and doppler") { Whirl(it) },
        Info("EQUALIZER", 3, "BASS < > TREBLE", "MID", "Tilt and mid EQ") { Equalizer(it) },
        Info("COMPRESSOR", 3, "AMOUNT", "UP = PUNCH", "Glue compressor") { Compressor(it) },
        Info("LOOPER", 4, "LOOP LENGTH", "SPEED / REVERSE", "Loop a slice, change speed or reverse") { Looper(it) },
        Info("SCATTER", 4, "< 1/16  1/32 >", "DEPTH", "Shuffles the last bar") { Scatter(it) },
        Info("BACK SPIN", 4, "LENGTH", "SPEED", "Record back-spin stop") { BackSpin(it) },
        Info("DJ DELAY", 4, "DIVISION", "FEEDBACK", "Beat-repeat style delay") { DjDelay(it) },
        Info("STUTTER", 4, "PUSH FURTHER", "= SHORTER", "Repeats the last slice") { Stutter(it) },
        Info("TAPE STOP", 4, "-", "DOWN = STOP", "Tape slows to a stop") { TapeStop(it) },
        Info("SCRATCH", 4, "SPIN THE STICK", "", "Scratch like a platter") { Scratch(it) },
        Info("DELAY THROW", 4, "DIVISION", "FEEDBACK", "Throw echoes, tails ring out") { DelayThrow(it) },
        Info("AUTO PITCH", 5, "SPEED (> ROBOT)", "DOWN = DRY", "Snaps a voice to the key") { AutoPitch(it) },
        Info("VOCODER", 5, "FORMANT", "DOWN = DRY", "Pads (or a chord) talk with your voice") { Vocoder(it) },
        Info("HARMONY", 5, "INTERVAL", "LEVEL", "Adds harmony voices") { Harmony(it) },
        Info("GUITAR AMP", 5, "DRIVE", "TONE", "Amp and cabinet simulator") { GuitarAmp(it) }
    )

    fun create(i: Int, sr: Int): Fx? = ALL.getOrNull(i)?.make?.invoke(sr)
    fun name(i: Int): String = ALL.getOrNull(i)?.name ?: "OFF"
    fun inCat(c: Int): List<Int> = ALL.indices.filter { ALL[it].cat == c }
    fun indexOf(name: String): Int = ALL.indexOfFirst { it.name == name }
}

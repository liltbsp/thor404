package com.merchdept.thor404

/**
 * 80 factory sounds for NOVA, in nine categories. Times are knob positions (0.5 ~ 90 ms,
 * 0.7 ~ 0.5 s, 0.8 ~ 1.3 s); cutoff 0.5 ~ 630 Hz, 0.7 ~ 2.5 kHz, 0.9 ~ 10 kHz.
 */
object SynthPresets {
    val CATS = arrayOf("LEAD", "BASS", "SUB", "ARP", "CHORD", "PAD", "PLUCK", "KEYS", "FX")
    // C_ prefix: P (the parameter table) also has SUB / ARP / CHORD
    const val C_LEAD = 0; const val C_BASS = 1; const val C_SUB = 2; const val C_ARP = 3; const val C_CHORD = 4
    const val C_PAD = 5; const val C_PLUCK = 6; const val C_KEYS = 7; const val C_FX = 8

    private fun p(name: String, cat: Int, vararg kv: Pair<Int, Float>): Patch {
        val x = Patch(name, cat)
        for ((k, v) in kv) x[k] = v
        return x
    }

    // tables: 0 BASIC 1 PWM 2 SAW STACK 3 VOWEL 4 DIGITAL 5 ORGAN 6 FM 7 GROWL 8 BELL 9 SYNC 10 SOFT 11 METAL
    val ALL: List<Patch> by lazy {
        with(P) {
            listOf(
                // ---- LEAD (14)
                p("SUPERSAW", C_LEAD, A_TABLE to 0f, A_POS to 0.66f, A_UNI to 7f, A_DET to 0.45f, B_ON to 1f, B_TABLE to 2f, B_POS to 0.4f, B_UNI to 5f, B_DET to 0.3f, B_OCT to 1f, B_LVL to 0.35f, CUT to 0.86f, RES to 0.15f, AA to 0.2f, AR to 0.6f, FX_CHORUS to 0.3f, FX_DELAY to 0.2f, FX_REVERB to 0.25f, VOL to 0.47f),
                p("HYPER LEAD", C_LEAD, A_TABLE to 2f, A_POS to 0.8f, A_UNI to 7f, A_DET to 0.6f, CUT to 0.8f, F_ENV to 0.25f, MD to 0.6f, FX_DRIVE to 0.25f, FX_DELAY to 0.25f, FX_REVERB to 0.2f, GLIDE to 0.25f, VOL to 0.65f),
                p("SQUARE SOLO", C_LEAD, A_TABLE to 1f, A_POS to 0.2f, L1_DEST to 1f, L1_AMT to 0.35f, L1_RATE to 0.5f, MONO to 1f, GLIDE to 0.35f, CUT to 0.75f, RES to 0.25f, FX_DELAY to 0.3f, VOL to 0.84f),
                p("VOWEL LEAD", C_LEAD, A_TABLE to 3f, A_POS to 0.1f, L1_DEST to 1f, L1_AMT to 0.8f, L1_RATE to 0.35f, A_UNI to 3f, A_DET to 0.2f, MONO to 1f, GLIDE to 0.3f, FX_REVERB to 0.25f, VOL to 0.96f),
                p("SYNC SCREAM", C_LEAD, A_TABLE to 9f, A_POS to 0.2f, M_POS to 0.7f, MD to 0.68f, MS to 0.2f, CUT to 0.9f, FX_DRIVE to 0.35f, MONO to 1f, GLIDE to 0.2f, FX_DELAY to 0.2f, VOL to 0.73f),
                p("FM WHISTLE", C_LEAD, A_TABLE to 6f, A_POS to 0.3f, L1_DEST to 3f, L1_AMT to 0.012f, L1_RATE to 0.55f, AA to 0.35f, CUT to 1f, FX_REVERB to 0.35f, MONO to 1f, GLIDE to 0.25f, VOL to 0.76f),
                p("CHIP LEAD", C_LEAD, A_TABLE to 1f, A_POS to 0.55f, CUT to 1f, AR to 0.25f, L2_DEST to 1f, L2_AMT to 0.3f, L2_SYNC to 1f, L2_RATE to 0.8f, FX_DELAY to 0.2f, VOL to 0.86f),
                p("TALKBOX", C_LEAD, A_TABLE to 3f, A_POS to 0.5f, M_POS to -0.5f, MD to 0.6f, B_ON to 1f, B_TABLE to 0f, B_POS to 0.66f, B_LVL to 0.4f, F_TYPE to 2f, CUT to 0.65f, RES to 0.45f, MONO to 1f, GLIDE to 0.3f, VOL to 1.00f),
                p("DIRTY SAW", C_LEAD, A_TABLE to 0f, A_POS to 0.66f, A_UNI to 3f, A_DET to 0.25f, FX_DRIVE to 0.6f, CUT to 0.7f, RES to 0.35f, F_ENV to 0.3f, MD to 0.55f, VOL to 1.00f),
                p("PORTA LEAD", C_LEAD, A_TABLE to 0f, A_POS to 0.7f, B_ON to 1f, B_TABLE to 0f, B_POS to 0.66f, B_SEMI to 7f, B_LVL to 0.4f, MONO to 1f, GLIDE to 0.5f, CUT to 0.78f, FX_DELAY to 0.3f, FX_REVERB to 0.3f, VOL to 0.59f),
                p("GLASS LEAD", C_LEAD, A_TABLE to 8f, A_POS to 0.4f, B_ON to 1f, B_TABLE to 10f, B_OCT to 1f, B_LVL to 0.5f, AR to 0.65f, FX_CHORUS to 0.4f, FX_REVERB to 0.4f, VOL to 0.60f),
                p("ACID LEAD", C_LEAD, A_TABLE to 0f, A_POS to 0.66f, F_TYPE to 1f, CUT to 0.45f, RES to 0.75f, F_ENV to 0.7f, MD to 0.5f, MONO to 1f, GLIDE to 0.25f, FX_DRIVE to 0.3f, FX_DELAY to 0.25f, VOL to 0.60f),
                p("ORGAN LEAD", C_LEAD, A_TABLE to 5f, A_POS to 0.66f, L1_DEST to 3f, L1_AMT to 0.01f, L1_RATE to 0.6f, FX_CHORUS to 0.5f, FX_DRIVE to 0.2f, VOL to 0.52f),
                p("METAL LEAD", C_LEAD, A_TABLE to 11f, A_POS to 0.3f, M_POS to 0.5f, MD to 0.6f, FX_DRIVE to 0.3f, CUT to 0.8f, FX_REVERB to 0.2f, VOL to 0.78f),

                // ---- BASS (12)
                p("REESE", C_BASS, A_TABLE to 0f, A_POS to 0.66f, A_UNI to 3f, A_DET to 0.35f, A_OCT to -1f, CUT to 0.5f, RES to 0.2f, SUB to 0.5f, FX_DRIVE to 0.2f, L1_DEST to 2f, L1_AMT to 0.15f, L1_RATE to 0.2f, VOL to 0.69f),
                p("GROWL BASS", C_BASS, A_TABLE to 7f, A_POS to 0.2f, A_OCT to -1f, L1_DEST to 1f, L1_AMT to 0.7f, L1_SYNC to 1f, L1_RATE to 0.6f, CUT to 0.75f, FX_DRIVE to 0.4f, SUB to 0.4f, VOL to 0.86f),
                p("WOBBLE", C_BASS, A_TABLE to 0f, A_POS to 0.66f, A_OCT to -1f, F_TYPE to 1f, CUT to 0.35f, RES to 0.4f, L1_DEST to 2f, L1_AMT to 0.9f, L1_SYNC to 1f, L1_RATE to 0.6f, SUB to 0.5f, FX_DRIVE to 0.3f, VOL to 0.76f),
                p("ACID 303", C_BASS, A_TABLE to 0f, A_POS to 0.66f, A_OCT to -1f, F_TYPE to 1f, CUT to 0.3f, RES to 0.8f, F_ENV to 0.75f, MD to 0.48f, MS to 0f, MONO to 1f, GLIDE to 0.25f, FX_DRIVE to 0.35f, AD to 0.5f, AS to 0.6f, VOL to 0.82f),
                p("FM BASS", C_BASS, A_TABLE to 6f, A_POS to 0.5f, A_OCT to -1f, M_POS to -0.4f, MD to 0.5f, CUT to 0.7f, SUB to 0.4f, AD to 0.6f, AS to 0.5f, VOL to 0.70f),
                p("PLUCK BASS", C_BASS, A_TABLE to 0f, A_POS to 0.66f, A_OCT to -1f, CUT to 0.42f, F_ENV to 0.6f, MD to 0.45f, AD to 0.55f, AS to 0f, AR to 0.4f, SUB to 0.3f, VOL to 1.00f),
                p("SQUARE BASS", C_BASS, A_TABLE to 1f, A_POS to 0.1f, A_OCT to -1f, CUT to 0.55f, RES to 0.2f, SUB to 0.3f, MONO to 1f, GLIDE to 0.15f, VOL to 0.71f),
                p("NEURO", C_BASS, A_TABLE to 4f, A_POS to 0.3f, A_OCT to -1f, M_POS to 0.6f, MD to 0.55f, L1_DEST to 1f, L1_AMT to 0.4f, L1_SYNC to 1f, L1_RATE to 0.7f, FX_DRIVE to 0.6f, F_TYPE to 2f, CUT to 0.6f, RES to 0.4f, VOL to 1.00f),
                p("DEEP HOUSE", C_BASS, A_TABLE to 10f, A_POS to 0.4f, A_OCT to -1f, CUT to 0.45f, F_ENV to 0.3f, MD to 0.45f, AD to 0.55f, AS to 0.5f, SUB to 0.2f, VOL to 0.86f),
                p("SYNTHWAVE BASS", C_BASS, A_TABLE to 0f, A_POS to 0.66f, A_OCT to -1f, A_UNI to 2f, A_DET to 0.15f, F_TYPE to 1f, CUT to 0.4f, F_ENV to 0.45f, MD to 0.45f, AS to 0.5f, FX_CHORUS to 0.3f, VOL to 1.00f),
                p("RUBBER", C_BASS, A_TABLE to 3f, A_POS to 0.9f, M_POS to -0.8f, MD to 0.45f, A_OCT to -1f, CUT to 0.75f, SUB to 0.3f, MONO to 1f, GLIDE to 0.2f, VOL to 0.82f),
                p("DISTORTED 8", C_BASS, A_TABLE to 10f, A_POS to 0f, A_OCT to -2f, M_PITCH to 12f, MD to 0.4f, AD to 0.75f, AS to 0.3f, FX_DRIVE to 0.7f, CUT to 0.6f, VOL to 1.00f),

                // ---- SUB (6)
                p("PURE SUB", C_SUB, A_TABLE to 0f, A_POS to 0f, A_OCT to -1f, CUT to 0.4f, AR to 0.3f, MONO to 1f, VOL to 1.00f),
                p("808 SUB", C_SUB, A_TABLE to 0f, A_POS to 0f, A_OCT to -1f, M_PITCH to 12f, MA to 0f, MD to 0.42f, AD to 0.85f, AS to 0f, AR to 0.55f, FX_DRIVE to 0.15f, MONO to 1f, GLIDE to 0.2f, VOL to 0.70f),
                p("808 DIST", C_SUB, A_TABLE to 0f, A_POS to 0.1f, A_OCT to -1f, M_PITCH to 7f, MD to 0.4f, AD to 0.8f, AS to 0f, AR to 0.5f, FX_DRIVE to 0.55f, MONO to 1f, GLIDE to 0.25f, VOL to 1.00f),
                p("TRI SUB", C_SUB, A_TABLE to 0f, A_POS to 0.33f, A_OCT to -1f, CUT to 0.38f, MONO to 1f, AR to 0.3f, VOL to 1.00f),
                p("SUB + GRIT", C_SUB, A_TABLE to 0f, A_POS to 0f, A_OCT to -1f, B_ON to 1f, B_TABLE to 0f, B_POS to 0.66f, B_LVL to 0.18f, CUT to 0.5f, FX_DRIVE to 0.25f, MONO to 1f, VOL to 0.75f),
                p("SLIDE SUB", C_SUB, A_TABLE to 0f, A_POS to 0.05f, A_OCT to -1f, MONO to 1f, GLIDE to 0.55f, CUT to 0.42f, AR to 0.35f, VOL to 1.00f),

                // ---- ARP (10)
                p("TRANCE ARP", C_ARP, A_TABLE to 0f, A_POS to 0.66f, A_UNI to 5f, A_DET to 0.3f, ARP to 1f, ARP_RATE to 1f, ARP_OCT to 2f, ARP_GATE to 0.5f, CUT to 0.6f, F_ENV to 0.4f, MD to 0.45f, FX_DELAY to 0.35f, FX_REVERB to 0.3f, VOL to 0.69f),
                p("BELL ARP", C_ARP, A_TABLE to 8f, A_POS to 0.5f, ARP to 1f, ARP_RATE to 1f, ARP_MODE to 2f, ARP_OCT to 2f, AD to 0.6f, AS to 0f, AR to 0.6f, FX_DELAY to 0.3f, FX_REVERB to 0.4f, VOL to 0.69f),
                p("CHIP ARP", C_ARP, A_TABLE to 1f, A_POS to 0.5f, ARP to 1f, ARP_RATE to 3f, ARP_OCT to 2f, ARP_GATE to 0.4f, CUT to 1f, AR to 0.2f, VOL to 0.80f),
                p("RANDOM DUST", C_ARP, A_TABLE to 4f, A_POS to 0.4f, ARP to 1f, ARP_RATE to 1f, ARP_MODE to 3f, ARP_OCT to 3f, ARP_GATE to 0.3f, AD to 0.5f, AS to 0f, FX_DELAY to 0.4f, FX_REVERB to 0.4f, VOL to 0.93f),
                p("SYNTHWAVE ARP", C_ARP, A_TABLE to 0f, A_POS to 0.66f, ARP to 1f, ARP_RATE to 1f, ARP_OCT to 2f, F_TYPE to 1f, CUT to 0.5f, F_ENV to 0.4f, MD to 0.45f, FX_CHORUS to 0.4f, FX_DELAY to 0.3f, VOL to 0.88f),
                p("PLUCK ARP", C_ARP, A_TABLE to 2f, A_POS to 0.3f, ARP to 1f, ARP_RATE to 1f, ARP_OCT to 1f, CUT to 0.4f, F_ENV to 0.6f, MD to 0.42f, AD to 0.5f, AS to 0f, FX_DELAY to 0.35f, VOL to 1.00f),
                p("TRIPLET ARP", C_ARP, A_TABLE to 10f, A_POS to 0.5f, ARP to 1f, ARP_RATE to 2f, ARP_OCT to 2f, ARP_MODE to 2f, FX_REVERB to 0.35f, VOL to 0.69f),
                p("FM ARP", C_ARP, A_TABLE to 6f, A_POS to 0.4f, M_POS to 0.5f, MD to 0.45f, ARP to 1f, ARP_RATE to 1f, ARP_OCT to 2f, AD to 0.55f, AS to 0f, FX_DELAY to 0.3f, VOL to 0.76f),
                p("DOWN ARP", C_ARP, A_TABLE to 0f, A_POS to 0.5f, ARP to 1f, ARP_MODE to 1f, ARP_RATE to 1f, ARP_OCT to 3f, CUT to 0.7f, FX_DELAY to 0.25f, VOL to 0.86f),
                p("32ND RUSH", C_ARP, A_TABLE to 9f, A_POS to 0.3f, ARP to 1f, ARP_RATE to 3f, ARP_OCT to 2f, ARP_GATE to 0.5f, CUT to 0.75f, FX_DRIVE to 0.2f, VOL to 0.78f),

                // ---- CHORD (8)
                p("HOUSE STAB", C_CHORD, CHORD to 4f, A_TABLE to 0f, A_POS to 0.66f, A_UNI to 3f, A_DET to 0.2f, F_TYPE to 1f, CUT to 0.5f, F_ENV to 0.45f, MD to 0.48f, AD to 0.55f, AS to 0f, FX_REVERB to 0.3f, VOL to 0.56f),
                p("SUPER CHORD", C_CHORD, CHORD to 1f, A_TABLE to 0f, A_POS to 0.66f, A_UNI to 7f, A_DET to 0.4f, CUT to 0.8f, AA to 0.25f, AR to 0.65f, FX_CHORUS to 0.3f, FX_REVERB to 0.35f, VOL to 0.35f),
                p("LOFI CHORD", C_CHORD, CHORD to 8f, A_TABLE to 10f, A_POS to 0.5f, CUT to 0.55f, L1_DEST to 3f, L1_AMT to 0.008f, L1_RATE to 0.3f, AR to 0.6f, FX_CHORUS to 0.4f, FX_REVERB to 0.3f, VOL to 0.52f),
                p("POWER STAB", C_CHORD, CHORD to 7f, A_TABLE to 0f, A_POS to 0.66f, FX_DRIVE to 0.4f, AD to 0.55f, AS to 0.3f, CUT to 0.75f, VOL to 0.86f),
                p("ORGAN CHORD", C_CHORD, CHORD to 3f, A_TABLE to 5f, A_POS to 0.5f, FX_CHORUS to 0.5f, FX_REVERB to 0.2f, VOL to 0.27f),
                p("SUS PLUCK", C_CHORD, CHORD to 5f, A_TABLE to 2f, A_POS to 0.2f, CUT to 0.45f, F_ENV to 0.5f, MD to 0.45f, AD to 0.55f, AS to 0f, FX_DELAY to 0.3f, FX_REVERB to 0.3f, VOL to 0.76f),
                p("TRANCE STACK", C_CHORD, CHORD to 9f, A_TABLE to 0f, A_POS to 0.66f, A_UNI to 5f, A_DET to 0.35f, CUT to 0.7f, AR to 0.55f, FX_DELAY to 0.25f, FX_REVERB to 0.4f, VOL to 0.29f),
                p("MINOR KEYS", C_CHORD, CHORD to 2f, A_TABLE to 6f, A_POS to 0.2f, AD to 0.7f, AS to 0.3f, AR to 0.6f, FX_REVERB to 0.3f, VOL to 0.32f),

                // ---- PAD (10)
                p("WARM PAD", C_PAD, A_TABLE to 10f, A_POS to 0.5f, A_UNI to 5f, A_DET to 0.3f, AA to 0.72f, AR to 0.82f, CUT to 0.6f, FX_CHORUS to 0.4f, FX_REVERB to 0.45f, VOL to 0.69f),
                p("VOWEL PAD", C_PAD, A_TABLE to 3f, A_UNI to 5f, A_DET to 0.25f, L1_DEST to 1f, L1_AMT to 0.9f, L1_RATE to 0.15f, AA to 0.75f, AR to 0.85f, FX_REVERB to 0.5f, VOL to 0.51f),
                p("SAW STRINGS", C_PAD, A_TABLE to 0f, A_POS to 0.66f, A_UNI to 7f, A_DET to 0.35f, AA to 0.7f, AR to 0.8f, CUT to 0.65f, FX_CHORUS to 0.3f, FX_REVERB to 0.4f, VOL to 0.31f),
                p("GLASS PAD", C_PAD, A_TABLE to 8f, A_POS to 0.3f, L1_DEST to 1f, L1_AMT to 0.4f, L1_RATE to 0.2f, B_ON to 1f, B_TABLE to 10f, B_OCT to 1f, B_LVL to 0.4f, AA to 0.7f, AR to 0.85f, FX_REVERB to 0.6f, VOL to 0.35f),
                p("DARK DRONE", C_PAD, A_TABLE to 7f, A_POS to 0.3f, A_OCT to -1f, A_UNI to 3f, A_DET to 0.4f, CUT to 0.4f, L1_DEST to 2f, L1_AMT to 0.3f, L1_RATE to 0.1f, AA to 0.8f, AR to 0.9f, FX_REVERB to 0.6f, VOL to 0.51f),
                p("CHOIR", C_PAD, A_TABLE to 3f, A_POS to 0.25f, A_UNI to 5f, A_DET to 0.2f, AA to 0.7f, AR to 0.75f, CUT to 0.7f, FX_CHORUS to 0.3f, FX_REVERB to 0.5f, VOL to 0.88f),
                p("PWM PAD", C_PAD, A_TABLE to 1f, A_POS to 0.3f, L1_DEST to 1f, L1_AMT to 0.5f, L1_RATE to 0.25f, A_UNI to 3f, A_DET to 0.2f, AA to 0.7f, AR to 0.8f, CUT to 0.6f, FX_REVERB to 0.4f, VOL to 0.52f),
                p("SHIMMER", C_PAD, A_TABLE to 10f, A_POS to 0.8f, B_ON to 1f, B_TABLE to 8f, B_OCT to 2f, B_LVL to 0.3f, AA to 0.78f, AR to 0.9f, FX_DELAY to 0.3f, FX_FB to 0.6f, FX_REVERB to 0.7f, FX_SIZE to 0.9f, VOL to 0.26f),
                p("DIGITAL SWEEP", C_PAD, A_TABLE to 4f, A_POS to 0f, M_POS to 1f, MA to 0.85f, MS to 1f, AA to 0.6f, AR to 0.8f, FX_REVERB to 0.4f, VOL to 0.44f),
                p("TAPE PAD", C_PAD, A_TABLE to 0f, A_POS to 0.4f, A_UNI to 3f, A_DET to 0.15f, L1_DEST to 3f, L1_AMT to 0.01f, L1_RATE to 0.25f, AA to 0.7f, AR to 0.8f, CUT to 0.5f, FX_DRIVE to 0.15f, FX_REVERB to 0.4f, VOL to 0.56f),

                // ---- PLUCK (8)
                p("POP PLUCK", C_PLUCK, A_TABLE to 0f, A_POS to 0.66f, A_UNI to 3f, A_DET to 0.2f, CUT to 0.4f, F_ENV to 0.6f, MD to 0.42f, AD to 0.52f, AS to 0f, AR to 0.45f, FX_DELAY to 0.25f, FX_REVERB to 0.3f, VOL to 1.00f),
                p("KALIMBA", C_PLUCK, A_TABLE to 8f, A_POS to 0.2f, AD to 0.6f, AS to 0f, AR to 0.55f, FX_REVERB to 0.3f, VOL to 0.96f),
                p("FM PLUCK", C_PLUCK, A_TABLE to 6f, A_POS to 0.6f, M_POS to -0.6f, MD to 0.4f, AD to 0.55f, AS to 0f, FX_DELAY to 0.2f, VOL to 0.96f),
                p("MARIMBA", C_PLUCK, A_TABLE to 5f, A_POS to 0.33f, AD to 0.55f, AS to 0f, AR to 0.45f, FX_REVERB to 0.2f, VOL to 0.93f),
                p("SYNC PLUCK", C_PLUCK, A_TABLE to 9f, A_POS to 0.6f, M_POS to -0.6f, MD to 0.42f, AD to 0.52f, AS to 0f, CUT to 0.85f, FX_DELAY to 0.3f, VOL to 1.00f),
                p("HARP", C_PLUCK, A_TABLE to 10f, A_POS to 0.3f, AD to 0.68f, AS to 0f, AR to 0.6f, FX_REVERB to 0.4f, FX_CHORUS to 0.2f, VOL to 0.91f),
                p("DIGI PLUCK", C_PLUCK, A_TABLE to 4f, A_POS to 0.6f, CUT to 0.62f, F_ENV to 0.5f, MD to 0.4f, AD to 0.5f, AS to 0f, FX_DELAY to 0.3f, VOL to 1.00f),
                p("FUTURE PLUCK", C_PLUCK, A_TABLE to 0f, A_POS to 0.66f, A_UNI to 5f, A_DET to 0.35f, CUT to 0.38f, F_ENV to 0.7f, MD to 0.45f, AD to 0.5f, AS to 0f, FX_CHORUS to 0.3f, FX_REVERB to 0.35f, VOL to 1.00f),

                // ---- KEYS (6)
                p("E-PIANO", C_KEYS, A_TABLE to 6f, A_POS to 0.15f, M_POS to 0.25f, MD to 0.55f, AD to 0.78f, AS to 0.2f, AR to 0.55f, L1_DEST to 4f, L1_AMT to 0.25f, L1_RATE to 0.45f, FX_CHORUS to 0.3f, VOL to 0.32f),
                p("ORGAN", C_KEYS, A_TABLE to 5f, A_POS to 0.66f, AA to 0.1f, AR to 0.3f, FX_CHORUS to 0.5f, FX_DRIVE to 0.15f, VOL to 0.45f),
                p("CLAV", C_KEYS, A_TABLE to 1f, A_POS to 0.75f, F_TYPE to 2f, CUT to 0.65f, RES to 0.3f, AD to 0.55f, AS to 0.2f, AR to 0.3f, VOL to 1.00f),
                p("VIBES", C_KEYS, A_TABLE to 8f, A_POS to 0.1f, AD to 0.72f, AS to 0f, AR to 0.65f, L1_DEST to 4f, L1_AMT to 0.4f, L1_RATE to 0.5f, FX_REVERB to 0.3f, VOL to 0.57f),
                p("TOY PIANO", C_KEYS, A_TABLE to 11f, A_POS to 0.2f, AD to 0.6f, AS to 0f, AR to 0.5f, FX_REVERB to 0.25f, VOL to 0.71f),
                p("SOFT KEYS", C_KEYS, A_TABLE to 10f, A_POS to 0.3f, AD to 0.75f, AS to 0.3f, AR to 0.6f, CUT to 0.6f, FX_CHORUS to 0.2f, FX_REVERB to 0.3f, VOL to 0.58f),

                // ---- FX (6)
                p("RISER", C_FX, A_TABLE to 0f, A_POS to 0.66f, A_UNI to 7f, A_DET to 0.6f, NOISE to 0.4f, M_PITCH to 12f, MA to 0.9f, MS to 1f, F_ENV to 0.6f, CUT to 0.3f, AA to 0.85f, FX_REVERB to 0.5f, VOL to 1.00f),
                p("DOWNLIFTER", C_FX, A_TABLE to 0f, A_POS to 0.66f, A_UNI to 5f, A_DET to 0.5f, NOISE to 0.3f, M_PITCH to -24f, MA to 0.85f, MS to 1f, AR to 0.85f, FX_REVERB to 0.6f, VOL to 0.43f),
                p("LASER ZAP", C_FX, A_TABLE to 6f, A_POS to 0.8f, M_PITCH to 24f, MD to 0.45f, AD to 0.55f, AS to 0f, FX_DELAY to 0.4f, VOL to 0.96f),
                p("NOISE SWEEP", C_FX, A_LVL to 0f, NOISE to 1f, F_TYPE to 2f, CUT to 0.2f, RES to 0.6f, F_ENV to 0.9f, MA to 0.8f, MD to 0.8f, AA to 0.6f, AR to 0.8f, FX_REVERB to 0.5f, VOL to 1.00f),
                p("SIREN", C_FX, A_TABLE to 0f, A_POS to 0.33f, L1_DEST to 3f, L1_AMT to 0.5f, L1_RATE to 0.4f, FX_DELAY to 0.3f, FX_REVERB to 0.3f, VOL to 0.61f),
                p("ROBOT TALK", C_FX, A_TABLE to 3f, L1_DEST to 1f, L1_AMT to 1f, L1_SHAPE to 4f, L1_SYNC to 1f, L1_RATE to 0.8f, FX_DRIVE to 0.3f, VOL to 0.78f)
            )
        }
    }

    /** Pad pitch for a sound: bass and sub sit an octave down so pads and sequencer notes land in the low end. */
    fun padPitch(p: Patch): Float = if (p.cat == C_BASS || p.cat == C_SUB) -12f else 0f

    fun inCat(c: Int): List<Patch> = ALL.filter { it.cat == c }
}

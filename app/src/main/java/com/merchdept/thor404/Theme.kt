package com.merchdept.thor404

import android.content.Context

/** Colour themes, chosen on the SETTINGS page and remembered between launches. */
object Theme {
    val NAMES = arrayOf("AMBER", "LAVENDER", "WHITE", "PINK", "AQUA", "COBALT", "RED")
    val SUBS = arrayOf("amber on warm black", "lavender on black", "white on black", "pink on magenta", "aqua on deep teal", "ice blue on cobalt", "tail-light red on black")
    @Volatile var current = 0

    /** Visual style (shapes, materials, type). Colour themes work inside every style. */
    val STYLES = arrayOf("MINIMAL", "CHROME Y2K", "FLAT Y2K", "LIQUID GLASS", "ORBIT")
    const val MINIMAL = 0
    const val CHROME_Y2K = 1
    const val FLAT_Y2K = 2
    const val LIQUID_GLASS = 3
    /** Flat Y2K, circle-based: pills, rings, round stickers. */
    const val ORBIT = 4
    /** Which styles are built so far (the rest show as coming soon). */
    val STYLE_READY = booleanArrayOf(true, true, true, true, true)
    @Volatile var style = 0
    /** Bottom screen fills its display (stretch) or keeps its shape. */
    @Volatile var stretchBottom = true

    // BG, BAR, PANEL, LINE, BORDER, DIM, TEXT2, TEXT, OR, OR2, BLUE, GREEN, RED, RUB, RUB_D, RUB_D_B, RUB_M, RUB_M_B, DEEP, PALE
    private val PRESETS = arrayOf(
        longArrayOf(0xFF0B0804, 0xFF140E06, 0xFF17110A, 0xFF2E2210, 0xFF4A3614, 0xFF8A6424, 0xFFC99A4E, 0xFFFFD9A0, 0xFFFFA41B, 0xFFFFC15A,
            0xFFF7F1E6, 0xFFFFF4D6, 0xFFFF4530, 0xFF1E160B, 0xFF2C1C08, 0xFF6B4410, 0xFF221C14, 0xFF5C5040, 0xFFE8650E, 0xFFFFE0A3),
        longArrayOf(0xFF07060A, 0xFF0F0D15, 0xFF14111C, 0xFF29233A, 0xFF41375A, 0xFF7A6A9E, 0xFFA99ACF, 0xFFE4DBFF, 0xFFB79CFF, 0xFFD4C2FF,
            0xFFF6F2FF, 0xFFFFFFFF, 0xFFFF5C7A, 0xFF16121F, 0xFF221933, 0xFF5A4688, 0xFF1C1A24, 0xFF4E4A60, 0xFF7B5CE0, 0xFFE6DCFF),
        longArrayOf(0xFF000000, 0xFF0A0A0A, 0xFF111111, 0xFF262626, 0xFF3D3D3D, 0xFF737373, 0xFFADADAD, 0xFFF2F2F2, 0xFFFFFFFF, 0xFFD6D6D6,
            0xFF9E9E9E, 0xFFFFFFFF, 0xFFFF3B30, 0xFF141414, 0xFF1F1F1F, 0xFF4D4D4D, 0xFF181818, 0xFF3A3A3A, 0xFF8C8C8C, 0xFFFFFFFF),
        longArrayOf(0xFF2A0322, 0xFF370530, 0xFF43083A, 0xFF5E1252, 0xFF7C1E6C, 0xFFC4579F, 0xFFF08ACB, 0xFFFFD8EE, 0xFFFF6EC7, 0xFFFFA8DC,
            0xFFFFFFFF, 0xFFFFF2FA, 0xFFFFE14D, 0xFF4A0A40, 0xFF5C0E4E, 0xFFA0347F, 0xFF520C46, 0xFF8C3A78, 0xFFFF4FB8, 0xFFFFE3F4),
        // AQUA: cyan glass on deep teal
        longArrayOf(0xFF031417, 0xFF061D22, 0xFF08252B, 0xFF0F3C45, 0xFF185A66, 0xFF3F8C97, 0xFF7CC6CF, 0xFFD8FBFF, 0xFF3FE3EE, 0xFF8DF1F6,
            0xFFE9FEFF, 0xFFB8FFF2, 0xFFFF5A6E, 0xFF0A2A31, 0xFF0D3640, 0xFF1F7380, 0xFF0C2B30, 0xFF2D6A73, 0xFF15A9C2, 0xFFC8FBFF),
        // COBALT: ice blue on deep blue-violet
        longArrayOf(0xFF05071A, 0xFF0A0E26, 0xFF0E1330, 0xFF1C2452, 0xFF2D3A78, 0xFF5868AE, 0xFF95A6E0, 0xFFE2E9FF, 0xFF7C9BFF, 0xFFB6C8FF,
            0xFFF0F4FF, 0xFFCFE0FF, 0xFFFF5C7A, 0xFF121A3D, 0xFF17204A, 0xFF3A4C9A, 0xFF141A38, 0xFF3C4777, 0xFF5A6CF0, 0xFFDDE6FF),
        // RED: tail-light red on black (recording shows in amber so it stays distinct)
        longArrayOf(0xFF0A0303, 0xFF140606, 0xFF1A0808, 0xFF3A1010, 0xFF5C1A1A, 0xFF9A4040, 0xFFD88080, 0xFFFFE0E0, 0xFFFF2E2E, 0xFFFF6B5C,
            0xFFFFF0EE, 0xFFFFE3E0, 0xFFFFB020, 0xFF1E0A0A, 0xFF2C0A0A, 0xFF7A1414, 0xFF221414, 0xFF5C4040, 0xFFC81E1E, 0xFFFFB8B0)
    )

    // FLAT Y2K palettes: light flat fields, white panels, dark outlines, one strong accent.
    private val FLAT = arrayOf(
        // AMBER: grey + safety orange
        longArrayOf(0xFFDADADA, 0xFFF2F2F2, 0xFFF5F5F3, 0xFFE2E2E0, 0xFF2E2E33, 0xFF8C8C8C, 0xFF4A4A4E, 0xFF1C1C20, 0xFFF26A33, 0xFFFF9A5C,
            0xFF1C1C20, 0xFFFF9A5C, 0xFFE8402A, 0xFFFFFFFF, 0xFFFFE3D6, 0xFFF26A33, 0xFFE9E9EC, 0xFF6E6E75, 0xFFC04A18, 0xFFFFB48C),
        // LAVENDER
        longArrayOf(0xFFD9D3F5, 0xFFEEEAFD, 0xFFFAF8FF, 0xFFE6E0FA, 0xFF2D2552, 0xFF8C84B0, 0xFF4A4270, 0xFF1E1838, 0xFF7B5CE0, 0xFFA88CFF,
            0xFF2D2552, 0xFFA88CFF, 0xFFE8406A, 0xFFFFFFFF, 0xFFE9E1FF, 0xFF7B5CE0, 0xFFEDEAF7, 0xFF6C6590, 0xFF5A3EC0, 0xFFC2B0FF),
        // WHITE: monochrome print
        longArrayOf(0xFFD4D4D4, 0xFFECECEC, 0xFFF7F7F7, 0xFFE3E3E3, 0xFF222222, 0xFF8A8A8A, 0xFF444444, 0xFF141414, 0xFF262626, 0xFF6A6A6A,
            0xFF555555, 0xFF262626, 0xFFD93A2B, 0xFFFFFFFF, 0xFFE4E4E4, 0xFF262626, 0xFFEDEDED, 0xFF6A6A6A, 0xFF262626, 0xFF9A9A9A),
        // PINK
        longArrayOf(0xFFF4A6C4, 0xFFF8C3D7, 0xFFFFE9F1, 0xFFFBD0E0, 0xFF3A1A2A, 0xFFB0607F, 0xFF6E2A47, 0xFF2E0E1C, 0xFFD6337A, 0xFFFF7FB0,
            0xFF3A1A2A, 0xFFD6337A, 0xFF8E1040, 0xFFFFF4F8, 0xFFFFD3E4, 0xFFD6337A, 0xFFF9DCE7, 0xFF8E3F60, 0xFFC2186B, 0xFFFFA8CB),
        // AQUA: cyan field, white parts, grey outlines
        longArrayOf(0xFF36CBF0, 0xFF8EE3F8, 0xFFFFFFFF, 0xFFE8F8FD, 0xFF4D4D4D, 0xFF7C8A90, 0xFF3E4A50, 0xFF1E2326, 0xFF4D4D4D, 0xFF0E8FB5,
            0xFF0E8FB5, 0xFF0E8FB5, 0xFFE8402A, 0xFFFFFFFF, 0xFFD8F4FC, 0xFF0E8FB5, 0xFFEEF2F3, 0xFF6A7478, 0xFF0E6F8F, 0xFF6FD8F4),
        // COBALT: pale blue with blue line work
        longArrayOf(0xFFD3EAFA, 0xFFE8F5FD, 0xFFF7FCFF, 0xFFE0F1FC, 0xFF3F8CCB, 0xFF7FAAD0, 0xFF2F6EA6, 0xFF13426E, 0xFF3E8FD0, 0xFF7CC0F2,
            0xFF13426E, 0xFF3E8FD0, 0xFFE04A6A, 0xFFFFFFFF, 0xFFDCEFFC, 0xFF3E8FD0, 0xFFEAF4FB, 0xFF5C8AB3, 0xFF1E5F9E, 0xFFA9D6F7),
        // RED: coral, maroon, black and white
        longArrayOf(0xFFEE5A5A, 0xFFF7A5A0, 0xFFFFFFFF, 0xFFFBD3D0, 0xFF1E0E0E, 0xFF8A3A3A, 0xFF4A1A1A, 0xFF1E0E0E, 0xFF7A2A2A, 0xFFF08A85,
            0xFF1E0E0E, 0xFF7A2A2A, 0xFFFFD23F, 0xFFFFFFFF, 0xFFFFE0DE, 0xFF7A2A2A, 0xFFF5E6E5, 0xFF8A4A4A, 0xFF7A2A2A, 0xFFF7A5A0)
    )

    /** Colours for theme [i] in the current style (Flat Y2K uses its light palettes). */
    fun palette(i: Int): IntArray = if (style == FLAT_Y2K || style == ORBIT) FLAT[i.coerceIn(0, FLAT.size - 1)].map { it.toInt() }.toIntArray() else colors(i)

    fun colors(i: Int): IntArray = PRESETS[i.coerceIn(0, PRESETS.size - 1)].map { it.toInt() }.toIntArray()

    fun apply(i: Int) {
        val c = palette(i)
        current = i.coerceIn(0, PRESETS.size - 1)
        Pal.BG = c[0]; Pal.BAR = c[1]; Pal.PANEL = c[2]; Pal.LINE = c[3]; Pal.BORDER = c[4]
        Pal.DIM = c[5]; Pal.TEXT2 = c[6]; Pal.TEXT = c[7]; Pal.OR = c[8]; Pal.OR2 = c[9]
        Pal.BLUE = c[10]; Pal.GREEN = c[11]; Pal.RED = c[12]; Pal.RUB = c[13]; Pal.RUB_D = c[14]
        Pal.RUB_D_B = c[15]; Pal.RUB_M = c[16]; Pal.RUB_M_B = c[17]; Pal.DEEP = c[18]; Pal.PALE = c[19]
    }

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
        stretchBottom = p.getBoolean("stretch", true)
        val st = p.getInt("style", 0)
        style = if (st in STYLES.indices && STYLE_READY[st]) st else MINIMAL
        apply(p.getInt("theme", 0))
    }

    fun toggleStretch(ctx: Context?) {
        stretchBottom = !stretchBottom
        ctx?.getSharedPreferences("settings", Context.MODE_PRIVATE)?.edit()?.putBoolean("stretch", stretchBottom)?.apply()
        Thor.toast(if (stretchBottom) "BOTTOM SCREEN: STRETCH TO FIT" else "BOTTOM SCREEN: KEEP SHAPE")
    }

    fun chooseStyle(ctx: Context?, i: Int) {
        if (i !in STYLES.indices || !STYLE_READY[i]) {
            Thor.toast("${STYLES.getOrElse(i) { "" }} IS ON THE WAY")
            return
        }
        style = i
        apply(current)
        ctx?.getSharedPreferences("settings", Context.MODE_PRIVATE)?.edit()?.putInt("style", style)?.apply()
        Thor.toast("STYLE ${STYLES[i]}")
    }

    fun choose(ctx: Context?, i: Int) {
        apply(i)
        ctx?.getSharedPreferences("settings", Context.MODE_PRIVATE)?.edit()?.putInt("theme", current)?.apply()
        Thor.toast("THEME ${NAMES[current]}")
    }
}

package com.merchdept.thor404

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * Amber LCD palette (Teenage Engineering meets Serato Sample): warm black,
 * amber for everything live, warm white as the second voice (FX2, melodic),
 * red only for recording.
 */
object Pal {
    @Volatile var BG = 0xFF0B0804.toInt()
    @Volatile var BAR = 0xFF140E06.toInt()
    @Volatile var PANEL = 0xFF17110A.toInt()
    @Volatile var LINE = 0xFF2E2210.toInt()
    @Volatile var BORDER = 0xFF4A3614.toInt()
    @Volatile var DIM = 0xFF8A6424.toInt()
    @Volatile var TEXT2 = 0xFFC99A4E.toInt()
    @Volatile var TEXT = 0xFFFFD9A0.toInt()
    @Volatile var OR = 0xFFFFA41B.toInt()
    @Volatile var OR2 = 0xFFFFC15A.toInt()
    @Volatile var BLUE = 0xFFF7F1E6.toInt()
    @Volatile var RED = 0xFFFF4530.toInt()
    @Volatile var GREEN = 0xFFFFF4D6.toInt()
    @Volatile var RUB = 0xFF1E160B.toInt()
    @Volatile var RUB_D = 0xFF2C1C08.toInt()
    @Volatile var RUB_D_B = 0xFF6B4410.toInt()
    @Volatile var RUB_M = 0xFF221C14.toInt()
    @Volatile var RUB_M_B = 0xFF5C5040.toInt()
    val BLACK = 0xFF000000.toInt()
    /** Waveform tone colours: bass-heavy to bright. */
    @Volatile var DEEP = 0xFFE8650E.toInt()
    @Volatile var PALE = 0xFFFFE0A3.toInt()

    fun alpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

    fun mix(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        fun ch(s: Int) = (((a shr s) and 0xFF) * (1 - k) + ((b shr s) and 0xFF) * k).toInt() and 0xFF
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}

/** Space Mono for text, VT323 for pixel numerals (both OFL, bundled in assets/fonts). */
object Fonts {
    var regular: Typeface = Typeface.MONOSPACE
    var bold: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    var pixel: Typeface = Typeface.MONOSPACE
    // Liquid Glass type: the system sans in light weights
    val glassRegular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val glassBold: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val glassLight: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    val glassThin: Typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
    // Chrome Y2K type (OFL, bundled): Michroma for chrome headings, Rajdhani for labels
    var chromeWide: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    var chromeLabel: Typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    var chromeBold: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    // Flat Y2K type (OFL, bundled): Audiowide for display, Space Grotesk for labels
    var flatHead: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    var flatLabel: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    var flatBold: Typeface = Typeface.create("sans-serif", Typeface.BOLD)

    fun load(ctx: Context) {
        try {
            regular = Typeface.createFromAsset(ctx.assets, "fonts/space_mono.ttf")
            bold = Typeface.createFromAsset(ctx.assets, "fonts/space_mono_bold.ttf")
            pixel = Typeface.createFromAsset(ctx.assets, "fonts/vt323.ttf")
            chromeWide = Typeface.createFromAsset(ctx.assets, "fonts/michroma.ttf")
            chromeLabel = Typeface.createFromAsset(ctx.assets, "fonts/rajdhani_semibold.ttf")
            chromeBold = Typeface.createFromAsset(ctx.assets, "fonts/rajdhani_bold.ttf")
            flatHead = Typeface.createFromAsset(ctx.assets, "fonts/audiowide.ttf")
            flatLabel = Typeface.createFromAsset(ctx.assets, "fonts/space_grotesk_medium.ttf")
            flatBold = Typeface.createFromAsset(ctx.assets, "fonts/space_grotesk_bold.ttf")
        } catch (e: Exception) {
        }
    }
}

/** Drawing helpers shared by every screen. */
class Gfx {
    lateinit var c: Canvas
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    val text = Paint(Paint.ANTI_ALIAS_FLAG)
    val path = Path()
    private val rf = RectF()
    private val WHITE = 0xFFFFFFFF.toInt()

    // Chrome Y2K: remember which areas this frame are dark screens, so text on bare chrome
    // can be engraved in dark ink instead of drawn in light LCD colours.
    private val MK = 4096
    private val mk = FloatArray(4 * MK)
    private val mkDark = BooleanArray(MK)
    private var mkN = 0

    fun resetMarks() { mkN = 0 }

    fun mark(l: Float, t: Float, r: Float, b: Float, dark: Boolean) {
        if (mkN >= MK) return
        val i = mkN * 4
        mk[i] = l; mk[i + 1] = t; mk[i + 2] = r; mk[i + 3] = b
        mkDark[mkN] = dark
        mkN++
    }

    // Occupancy of the screen in 8 px cells (summed-area table), for finding empty space fast.
    private val CELL = 8f
    private var ow = 0
    private var oh = 0
    private var sat = IntArray(0)

    /** Rasterise this frame's marks so [free] answers in constant time. */
    fun buildOccupancy(w: Float, h: Float) {
        ow = (w / CELL).toInt() + 1
        oh = (h / CELL).toInt() + 1
        val occ = IntArray(ow * oh)
        for (n in 0 until mkN) {
            val i = n * 4
            val x0 = (mk[i] / CELL).toInt().coerceIn(0, ow - 1)
            val x1 = (mk[i + 2] / CELL).toInt().coerceIn(0, ow - 1)
            val y0 = (mk[i + 1] / CELL).toInt().coerceIn(0, oh - 1)
            val y1 = (mk[i + 3] / CELL).toInt().coerceIn(0, oh - 1)
            for (y in y0..y1) for (x in x0..x1) occ[y * ow + x] = 1
        }
        if (sat.size != (ow + 1) * (oh + 1)) sat = IntArray((ow + 1) * (oh + 1))
        for (y in 0 until oh) {
            var row = 0
            for (x in 0 until ow) {
                row += occ[y * ow + x]
                sat[(y + 1) * (ow + 1) + x + 1] = sat[y * (ow + 1) + x + 1] + row
            }
        }
    }

    /** True if no remembered panel, button or text touches this rectangle (call buildOccupancy first). */
    fun free(l: Float, t: Float, r: Float, b: Float): Boolean {
        if (ow == 0) return false
        val x0 = (l / CELL).toInt().coerceIn(0, ow - 1)
        val x1 = (r / CELL).toInt().coerceIn(0, ow - 1) + 1
        val y0 = (t / CELL).toInt().coerceIn(0, oh - 1)
        val y1 = (b / CELL).toInt().coerceIn(0, oh - 1) + 1
        val w1 = ow + 1
        return sat[y1 * w1 + x1] - sat[y0 * w1 + x1] - sat[y1 * w1 + x0] + sat[y0 * w1 + x0] == 0
    }

    val marks: Int get() = mkN

    fun onDark(x: Float, y: Float): Boolean {
        for (n in mkN - 1 downTo 0) {
            val i = n * 4
            if (x >= mk[i] && x <= mk[i + 2] && y >= mk[i + 1] && y <= mk[i + 3]) return mkDark[n]
        }
        return false
    }

    private fun markText(s: String, x: Float, y: Float, align: Paint.Align) {
        val w = text.measureText(s)
        val l = when (align) { Paint.Align.LEFT -> x; Paint.Align.RIGHT -> x - w; else -> x - w / 2f }
        mark(l - 2f, y - text.textSize, l + w + 2f, y + text.textSize * 0.3f, false)
    }

    private fun probeX(x: Float, align: Paint.Align) = when (align) {
        Paint.Align.LEFT -> x + 3f
        Paint.Align.RIGHT -> x - 3f
        else -> x
    }

    fun box(l: Float, t: Float, r: Float, b: Float, color: Int, radius: Float = 6f) {
        if (Glass.on && (color ushr 24) == 0xFF) return glassBox(l, t, r, b, color, radius)
        if (Chrome.on && (color ushr 24) == 0xFF) return Chrome.box(this, l, t, r, b, color, radius)
        if (Flat.on && (color ushr 24) == 0xFF) return Flat.box(this, l, t, r, b, color, radius)
        fill.color = Backdrop.seeSurface(color)
        rf.set(l, t, r, b)
        c.drawRoundRect(rf, radius, radius, fill)
    }

    fun rect(l: Float, t: Float, r: Float, b: Float, color: Int) {
        fill.color = when {
            Glass.on && (color == Pal.BAR || color == Pal.PANEL) && r - l > 40f && b - t > 8f -> Pal.alpha(color, 150)
            Chrome.on && (color == Pal.BAR || color == Pal.PANEL) && r - l > 40f && b - t > 8f -> {
                mark(l, t, r, b, true)
                Backdrop.see(Pal.mix(color, 0xFF0A0F16.toInt(), 0.6f))
            }
            else -> Backdrop.seeSurface(color)
        }
        c.drawRect(l, t, r, b, fill)
    }

    fun outline(l: Float, t: Float, r: Float, b: Float, color: Int, width: Float = 1f, radius: Float = 6f) {
        val h = width / 2f
        rf.set(l + h, t + h, r - h, b - h)
        if (Flat.on && (color ushr 24) == 0xFF) return Flat.outline(this, l, t, r, b, color, width, radius)
        if (Chrome.on && (color == Pal.LINE || color == Pal.BORDER)) {
            stroke.color = if (color == Pal.LINE) 0x88717C88.toInt() else 0xCC9AA5B1.toInt()
            stroke.strokeWidth = width
            c.drawRoundRect(rf, radius, radius, stroke)
            return
        }
        if (Glass.on && (color ushr 24) == 0xFF) {
            if (color == Pal.LINE || color == Pal.BORDER) {
                stroke.color = Pal.alpha(WHITE, if (color == Pal.LINE) 34 else 60)
                stroke.strokeWidth = width
                c.drawRoundRect(rf, radius, radius, stroke)
                return
            }
            // accent outline: soft glow under a crisp line
            stroke.color = Pal.alpha(color, 55)
            stroke.strokeWidth = width + 5f
            c.drawRoundRect(rf, radius, radius, stroke)
        }
        stroke.color = color
        stroke.strokeWidth = width
        c.drawRoundRect(rf, radius, radius, stroke)
    }

    private fun lum(c: Int): Float = (0.3f * ((c shr 16) and 255) + 0.59f * ((c shr 8) and 255) + 0.11f * (c and 255)) / 255f

    /** Smoky frosted glass: lets the glow behind show through, a soft graded sheen and a lit rim. */
    private fun frosted(l: Float, t: Float, r: Float, b: Float, color: Int, radius: Float, small: Boolean) {
        val h = b - t
        val tint = Glass.tint()
        val hi = color == Pal.LINE
        fill.color = Pal.alpha(Pal.mix(Pal.mix(color, Pal.BLACK, 0.35f), tint, if (hi) 0.22f else 0.07f), if (hi) 170 else 118)
        rf.set(l, t, r, b)
        c.drawRoundRect(rf, radius, radius, fill)
        if (small) return
        // graded sheen (three soft steps instead of a hard band)
        for ((k, f) in floatArrayOf(0.46f, 0.28f, 0.13f).withIndex()) {
            fill.color = Pal.alpha(WHITE, 7 + k * 2)
            rf.set(l + 1f, t + 1f, r - 1f, t + 1f + h * f)
            c.drawRoundRect(rf, radius, radius, fill)
        }
        rf.set(l + 0.5f, t + 0.5f, r - 0.5f, b - 0.5f)
        stroke.strokeWidth = 1f
        stroke.color = Pal.alpha(WHITE, 34)
        c.drawRoundRect(rf, radius, radius, stroke)
        stroke.color = Pal.alpha(WHITE, 115)
        c.drawLine(l + radius, t + 1f, r - radius, t + 1f, stroke)
        stroke.color = Pal.alpha(tint, 80)
        c.drawLine(l + radius, b - 1f, r - radius, b - 1f, stroke)
    }

    private fun isSurface(c: Int) = c == Pal.PANEL || c == Pal.BAR || c == Pal.LINE || c == Pal.RUB || c == Pal.RUB_D || c == Pal.RUB_M

    /**
     * Liquid Glass surfaces: frosted panels with a top sheen and a bright rim,
     * dark inset wells, and glossy gel for accent colours.
     */
    private fun glassBox(l: Float, t: Float, r: Float, b: Float, color: Int, radius: Float) {
        val w = r - l
        val h = b - t
        val small = w < 12f || h < 10f
        rf.set(l, t, r, b)
        when {
            color == Pal.BG -> { // inset well
                fill.color = Pal.alpha(Pal.BLACK, 120)
                c.drawRoundRect(rf, radius, radius, fill)
                if (!small) {
                    stroke.strokeWidth = 1f
                    stroke.color = Pal.alpha(Pal.BLACK, 140)
                    c.drawLine(l + radius, t + 1f, r - radius, t + 1f, stroke)
                    stroke.color = Pal.alpha(WHITE, 30)
                    c.drawLine(l + radius, b - 0.5f, r - radius, b - 0.5f, stroke)
                }
            }
            isSurface(color) || lum(color) < 0.16f -> frosted(l, t, r, b, color, radius, small)
            else -> { // glossy gel
                if (!small) {
                    fill.color = Pal.alpha(color, 50)
                    rf.set(l - 3f, t - 3f, r + 3f, b + 3f)
                    c.drawRoundRect(rf, radius + 3f, radius + 3f, fill)
                    rf.set(l, t, r, b)
                }
                fill.color = color
                c.drawRoundRect(rf, radius, radius, fill)
                if (small) return
                fill.color = Pal.alpha(Pal.mix(color, WHITE, 0.45f), 120)
                rf.set(l + 1.5f, t + 1.5f, r - 1.5f, t + h * 0.5f)
                c.drawRoundRect(rf, radius * 0.8f, radius * 0.8f, fill)
                stroke.strokeWidth = 1.2f
                stroke.color = Pal.alpha(WHITE, 170)
                c.drawLine(l + radius, t + 1.5f, r - radius, t + 1.5f, stroke)
                stroke.color = Pal.alpha(Pal.BLACK, 60)
                c.drawLine(l + radius, b - 1f, r - radius, b - 1f, stroke)
            }
        }
    }

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float = 1f) {
        stroke.color = color
        stroke.strokeWidth = width
        c.drawLine(x1, y1, x2, y2, stroke)
    }

    fun circle(x: Float, y: Float, r: Float, color: Int) {
        if (Chrome.on && r >= 5f && (color ushr 24) == 0xFF) return Chrome.circle(this, x, y, r, color)
        if (Flat.on && r >= 5f && (color ushr 24) == 0xFF) return Flat.circle(this, x, y, r, color)
        fill.color = color
        c.drawCircle(x, y, r, fill)
    }

    fun ring(x: Float, y: Float, r: Float, color: Int, width: Float) {
        stroke.color = color
        stroke.strokeWidth = width
        c.drawCircle(x, y, r, stroke)
    }

    fun label(s: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.LEFT, bold: Boolean = false) {
        if (Glass.on) {
            text.typeface = if (bold) Fonts.glassBold else Fonts.glassRegular
            text.textSize = size * 0.98f
        } else if (Flat.on) {
            text.typeface = if (bold) Fonts.flatBold else Fonts.flatLabel
            text.textSize = size * 0.98f
            markText(s, x, y, align)
        } else if (Chrome.on) {
            text.typeface = if (bold) Fonts.chromeBold else Fonts.chromeLabel
            text.textSize = size * 1.12f
            if ((color ushr 24) == 0xFF && color != Chrome.INK && !onDark(probeX(x, align), y - size * 0.35f)) {
                // sitting on bare chrome: engrave it
                text.textAlign = align
                markText(s, x, y, align)
                text.color = Pal.alpha(WHITE, 140)
                c.drawText(s, x, y + 1f, text)
                text.color = if (color == Pal.RED) 0xFF9A1414.toInt() else Chrome.INK
                c.drawText(s, x, y, text)
                return
            }
        } else {
            text.typeface = if (bold) Fonts.bold else Fonts.regular
            text.textSize = size * 0.92f
        }
        text.color = color
        text.textAlign = align
        c.drawText(s, x, y, text)
    }

    /** Pixel numerals and big readouts. */
    fun pixel(s: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.LEFT) {
        text.typeface = Fonts.pixel
        text.textSize = size
        text.color = color
        text.textAlign = align
        if (Flat.on) {
            // techno display type, sized to the space the pixel font would take
            val want = text.measureText(s)
            text.typeface = Fonts.flatHead
            text.textSize = size * 0.66f
            val got = text.measureText(s)
            if (got > want * 1.04f && got > 0f) text.textSize *= want * 1.04f / got
            markText(s, x, y, align)
            c.drawText(s, x, y, text)
            return
        }
        if (Chrome.on) {
            val want = text.measureText(s)
            if (!onDark(probeX(x, align), y - size * 0.3f)) {
                // on bare chrome: engraved ink
                if (s.any { it.isLetter() } && size >= 26f) {
                    text.typeface = Fonts.chromeWide
                    text.textSize = size * 0.62f
                    val w = text.measureText(s)
                    if (w > want * 1.05f && w > 0f) text.textSize *= want * 1.05f / w
                }
                text.textAlign = align
                markText(s, x, y, align)
                text.color = Pal.alpha(WHITE, 150)
                c.drawText(s, x, y + 1.5f, text)
                text.color = Chrome.INK
                c.drawText(s, x, y, text)
                return
            }
            if (size >= 26f && s.any { it.isLetter() }) {
                // headings: chrome-plated wide type
                Chrome.chromeText(this, s, x, y, size * 0.62f, align, want * 1.05f)
            } else {
                // numbers stay on the LCD, with a backlight glow
                if ((color ushr 24) == 0xFF && color != Pal.BG) text.setShadowLayer(size * 0.10f, 0f, 0f, Pal.alpha(color, 150))
                c.drawText(s, x, y, text)
                text.clearShadowLayer()
            }
            return
        }
        if (!Glass.on) {
            c.drawText(s, x, y, text)
            return
        }
        // Liquid Glass: light sans numerals with a soft glow, squeezed to the pixel font's width
        val want = text.measureText(s)
        text.typeface = if (size >= 30f) Fonts.glassThin else Fonts.glassLight
        text.textSize = size * 0.8f
        val got = text.measureText(s)
        text.textScaleX = if (got > want && got > 0f) want / got else 1f
        if ((color ushr 24) == 0xFF && color != Pal.BG) text.setShadowLayer(size * 0.14f, 0f, 0f, Pal.alpha(color, 170))
        c.drawText(s, x, y, text)
        text.clearShadowLayer()
        text.textScaleX = 1f
    }

    fun fit(s: String, n: Int): String = if (s.length <= n) s else s.take(maxOf(1, n - 1)) + "~"

    /** A labelled button. */
    fun button(l: Float, t: Float, r: Float, b: Float, label: String, on: Boolean, onColor: Int = Pal.OR, size: Float = 14f) {
        if (Chrome.on) return Chrome.button(this, l, t, r, b, label, on, onColor, size)
        if (Flat.on) return Flat.button(this, l, t, r, b, label, on, onColor, size)
        box(l, t, r, b, if (on) onColor else Pal.PANEL, 8f)
        if (!on) outline(l, t, r, b, Pal.BORDER, 1f, 8f)
        label(label, (l + r) / 2f, (t + b) / 2f + size / 3f, size, if (on) Pal.BG else Pal.TEXT, Paint.Align.CENTER, true)
    }
}

/** Draws in a fixed virtual canvas, scaled uniformly to whatever screen it lands on. */
abstract class VirtualView(ctx: Context, private val vw: Float, private val vh: Float, private val isTop: Boolean) : View(ctx) {
    protected val g = Gfx()
    private var scx = 1f
    private var scy = 1f
    private var ox = 0f
    private var oy = 0f
    private var lastW = 0
    private var lastH = 0
    private var lastStretch = false

    /** Whether this view fills its display by stretching (else it keeps its shape and centres). */
    open val stretch: Boolean get() = false

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = fit(w, h)

    private fun fit(w: Int, h: Int) {
        lastW = w
        lastH = h
        lastStretch = stretch
        if (stretch) {
            scx = w / vw
            scy = h / vh
            ox = 0f
            oy = 0f
        } else {
            val sc = min(w / vw, h / vh)
            scx = sc
            scy = sc
            ox = (w - vw * sc) / 2f
            oy = (h - vh * sc) / 2f
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (stretch != lastStretch && lastW > 0) fit(lastW, lastH)
        canvas.drawColor(Pal.BG)
        canvas.save()
        canvas.translate(ox, oy)
        canvas.scale(scx, scy)
        g.c = canvas
        try {
            g.resetMarks()
            val now = SystemClock.uptimeMillis()
            if (Glass.on) Glass.background(g, vw, vh, now, isTop)
            if (Chrome.on) Chrome.background(g, vw, vh, now, isTop)
            if (Flat.on) Flat.background(g, vw, vh, now, isTop)
            val pic = Backdrop.draw(g, vw, vh, isTop, scx, scy)
            drawV(now)
            if (Chrome.on) Chrome.frame(g, vw, vh)
            if (Flat.on) {
                if (!pic) Flat.stickers(g, vw, vh, now, isTop)
                Flat.frame(g, vw, vh)
            }
        } catch (e: Exception) {
            // A drawing bug must never take the instrument down.
        }
        Backdrop.reset()
        canvas.restore()
        postInvalidateOnAnimation()
    }

    abstract fun drawV(now: Long)
    abstract fun touch(x: Float, y: Float, action: Int, id: Int)

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        try {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    History.touch(true)
                    val i = ev.actionIndex
                    touch((ev.getX(i) - ox) / scx, (ev.getY(i) - oy) / scy, DOWN, ev.getPointerId(i))
                }
                MotionEvent.ACTION_MOVE -> for (i in 0 until ev.pointerCount) {
                    touch((ev.getX(i) - ox) / scx, (ev.getY(i) - oy) / scy, MOVE, ev.getPointerId(i))
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                    History.touch(false)
                    val i = ev.actionIndex
                    touch((ev.getX(i) - ox) / scx, (ev.getY(i) - oy) / scy, UP, ev.getPointerId(i))
                }
                MotionEvent.ACTION_CANCEL -> for (i in 0 until ev.pointerCount) {
                    if (i == 0) History.touch(false, cancelAll = true)
                    touch((ev.getX(i) - ox) / scx, (ev.getY(i) - oy) / scy, UP, ev.getPointerId(i))
                }
            }
        } catch (e: Exception) {
        }
        return true
    }

    companion object {
        const val DOWN = 0
        const val MOVE = 1
        const val UP = 2
    }
}

/** Top screen (6", 1920x1080). Virtual size 960x540. */
class TopView(ctx: Context) : VirtualView(ctx, 960f, 540f, true) {
    override fun drawV(now: Long) = Modes.drawTop(g, now)
    override fun touch(x: Float, y: Float, action: Int, id: Int) = Modes.touchTop(x, y, action, id)
}

/** Bottom screen (3.92", 1080x1240). Virtual size 540x620. */
class PadView(ctx: Context) : VirtualView(ctx, 540f, 620f, false) {
    override val stretch: Boolean get() = Theme.stretchBottom
    override fun drawV(now: Long) = Modes.current().drawBottom(g, now)
    override fun touch(x: Float, y: Float, action: Int, id: Int) = Modes.current().touchBottom(x, y, action, id)
}

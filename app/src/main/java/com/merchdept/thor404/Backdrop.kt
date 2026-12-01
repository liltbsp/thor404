package com.merchdept.thor404

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import kotlin.math.min

/**
 * Custom background pictures (Settings > BACKGROUND): one for the top screen, one for the bottom,
 * or one picture on both. Pictures are copied into the app, so the original can be moved or deleted.
 */
object Backdrop {
    const val TOP = 0
    const val BOTTOM = 1

    @Volatile var top: Bitmap? = null
    @Volatile var bottom: Bitmap? = null
    /** 0: each screen its own picture · 1: top picture on both · 2: bottom picture on both. */
    @Volatile var both = 0
    /** 0 FILL (crop) · 1 FIT (whole picture) · 2 STRETCH. */
    @Volatile var fit = 0
    /** How much the picture is darkened (or lightened, on light themes) behind the interface. */
    @Volatile var dim = 0.45f
    /** Panel opacity over a picture: index into PANELS. */
    @Volatile var panels = 2

    val BOTH_NAMES = arrayOf("OFF", "TOP PICTURE", "BOTTOM PICTURE")
    val FIT_NAMES = arrayOf("FILL", "FIT", "STRETCH")
    val PANEL_NAMES = arrayOf("SOLID", "80%", "60%", "40%")
    private val PANEL_ALPHA = intArrayOf(255, 204, 153, 102)

    /** Hook to open the system picture picker (set by MainActivity). */
    var pick: ((slot: Int) -> Unit)? = null
    @Volatile var busy = false

    /** Alpha for panel surfaces on the view being drawn right now (255 = no picture behind). */
    var veil = 255
        private set

    fun imageFor(isTop: Boolean): Bitmap? = when (both) {
        1 -> top
        2 -> bottom
        else -> if (isTop) top else bottom
    }

    val anyImage: Boolean get() = top != null || bottom != null

    fun summary(): String = when {
        both == 1 && top != null -> "TOP ON BOTH"
        both == 2 && bottom != null -> "BOTTOM ON BOTH"
        top != null && bottom != null -> "TOP + BOTTOM"
        top != null -> "TOP"
        bottom != null -> "BOTTOM"
        else -> "OFF"
    }

    // ---------------------------------------------------------------- drawing

    private val bmpPaint by lazy { Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG) }
    private val fillP by lazy { Paint() }
    private val src = Rect()
    private val dst = RectF()

    /**
     * Draws this screen's picture over the style background (vw x vh virtual units shown at
     * scx / scy device pixels per unit). Sets [veil] for the rest of the frame.
     */
    fun draw(g: Gfx, vw: Float, vh: Float, isTop: Boolean, scx: Float, scy: Float): Boolean {
        val b = imageFor(isTop)
        if (b == null) {
            veil = 255
            return false
        }
        placeAndDraw(g, b, 0f, 0f, vw, vh, scx, scy, fit)
        if (dim > 0.01f) {
            fillP.color = Pal.alpha(Pal.BG, (dim * 255).toInt())
            g.c.drawRect(0f, 0f, vw, vh, fillP)
        }
        veil = PANEL_ALPHA[panels.coerceIn(0, PANEL_ALPHA.size - 1)]
        return true
    }

    /** End of a frame: back to solid surfaces. */
    fun reset() { veil = 255 }

    /** Draw [b] into a box with the given fit mode (also used for the settings thumbnails). */
    fun placeAndDraw(g: Gfx, b: Bitmap, l: Float, t: Float, r: Float, bt: Float, scx: Float, scy: Float, mode: Int) {
        val bw = b.width.toFloat()
        val bh = b.height.toFloat()
        if (bw < 1f || bh < 1f) return
        val pw = (r - l) * scx   // box size in device pixels
        val ph = (bt - t) * scy
        when (mode) {
            1 -> { // FIT: the whole picture, centred
                val s = min(pw / bw, ph / bh)
                val dw = bw * s / scx
                val dh = bh * s / scy
                src.set(0, 0, b.width, b.height)
                dst.set(l + (r - l - dw) / 2f, t + (bt - t - dh) / 2f, l + (r - l + dw) / 2f, t + (bt - t + dh) / 2f)
            }
            2 -> { src.set(0, 0, b.width, b.height); dst.set(l, t, r, bt) }
            else -> { // FILL: crop the picture to the box's real shape
                val boxA = pw / ph
                val imgA = bw / bh
                if (imgA > boxA) {
                    val cw = bh * boxA
                    val x0 = ((bw - cw) / 2f).toInt()
                    src.set(x0, 0, x0 + cw.toInt(), b.height)
                } else {
                    val ch = bw / boxA
                    val y0 = ((bh - ch) / 2f).toInt()
                    src.set(0, y0, b.width, y0 + ch.toInt())
                }
                dst.set(l, t, r, bt)
            }
        }
        g.c.drawBitmap(b, src, dst, bmpPaint)
    }

    /** Panel-type colours (not wells, lines or accents). */
    fun isSurface(c: Int) = c == Pal.PANEL || c == Pal.BAR || c == Pal.RUB || c == Pal.RUB_D || c == Pal.RUB_M

    /** [color], see-through if it is a panel surface and a picture is behind this screen. */
    fun seeSurface(color: Int): Int = if (veil < 255 && isSurface(color)) see(color) else color

    /** Panel colour as it should be painted right now (see-through over a picture). */
    fun see(color: Int): Int = if (veil >= 255) color else Pal.alpha(color, ((color ushr 24) * veil) / 255)

    // ---------------------------------------------------------------- settings

    private fun prefs(ctx: Context?) = ctx?.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun file(ctx: Context, slot: Int) = File(ctx.filesDir, if (slot == TOP) "bg_top.img" else "bg_bottom.img")

    fun save(ctx: Context?) {
        prefs(ctx)?.edit()?.putInt("bg_both", both)?.putInt("bg_fit", fit)?.putFloat("bg_dim", dim)?.putInt("bg_panels", panels)?.apply()
    }

    fun load(ctx: Context) {
        val p = prefs(ctx) ?: return
        both = p.getInt("bg_both", 0).coerceIn(0, 2)
        fit = p.getInt("bg_fit", 0).coerceIn(0, 2)
        dim = p.getFloat("bg_dim", 0.45f).coerceIn(0f, 0.85f)
        panels = p.getInt("bg_panels", 2).coerceIn(0, PANEL_ALPHA.size - 1)
        Storage.io.execute {
            for (slot in 0..1) {
                val f = file(ctx, slot)
                if (f.isFile) set(slot, decode(f, slot))
            }
        }
    }

    private fun set(slot: Int, b: Bitmap?) {
        if (slot == TOP) top = b else bottom = b
    }

    fun choose(slot: Int) {
        val p = pick
        if (p == null) { Thor.toast("PICTURE PICKER UNAVAILABLE"); return }
        p(slot)
    }

    fun clear(ctx: Context?, slot: Int) {
        set(slot, null)
        if (ctx != null) file(ctx, slot).delete()
        if ((both == 1 && slot == TOP) || (both == 2 && slot == BOTTOM)) { both = 0; save(ctx) }
        Thor.toast(if (slot == TOP) "TOP PICTURE REMOVED" else "BOTTOM PICTURE REMOVED")
    }

    /** Copy a picked picture into the app and show it (runs on the io thread). */
    fun import(ctx: Context, uri: Uri, slot: Int) {
        busy = true
        Storage.io.execute {
            try {
                val f = file(ctx, slot)
                val tmp = File(f.path + ".tmp")
                ctx.contentResolver.openInputStream(uri)?.use { inp -> tmp.outputStream().use { inp.copyTo(it) } }
                val b = decode(tmp, slot)
                if (b == null) {
                    tmp.delete()
                    Thor.toast("COULDN'T READ THAT PICTURE")
                } else {
                    f.delete()
                    tmp.renameTo(f)
                    set(slot, b)
                    Thor.toast(if (slot == TOP) "TOP SCREEN PICTURE SET" else "BOTTOM SCREEN PICTURE SET")
                }
            } catch (e: Exception) {
                Thor.toast("COULDN'T READ THAT PICTURE")
            } catch (e: OutOfMemoryError) {
                Thor.toast("PICTURE TOO LARGE")
            }
            busy = false
        }
    }

    /** Decode at about screen resolution, upright (camera photos carry a rotation tag). */
    private fun decode(f: File, slot: Int): Bitmap? {
        val maxW = if (slot == TOP) 1920 else 1240
        val maxH = if (slot == TOP) 1240 else 1240
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var sample = 1
        while (o.outWidth / (sample * 2) >= maxW || o.outHeight / (sample * 2) >= maxH) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var b = BitmapFactory.decodeFile(f.path, opts) ?: return null
        val rot = try {
            when (ExifInterface(f.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (e: Exception) { 0f }
        val sideways = rot == 90f || rot == 270f
        val rw = (if (sideways) b.height else b.width).toFloat()
        val rh = (if (sideways) b.width else b.height).toFloat()
        val s = min(1f, min(maxW / rw, maxH / rh))
        if (rot != 0f || s < 0.999f) {
            val m = Matrix()
            if (s < 0.999f) m.postScale(s, s)
            if (rot != 0f) m.postRotate(rot)
            val r = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
            if (r !== b) b.recycle()
            b = r
        }
        return b
    }
}

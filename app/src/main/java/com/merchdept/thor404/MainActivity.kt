package com.merchdept.thor404

import android.Manifest
import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.LinearLayout

/**
 * Puts the editor view on the wide screen and the pads on the near-square
 * screen. On a single-screen device both views share one window.
 */
class MainActivity : Activity() {
    private var presentation: Presentation? = null
    private var swapped = false

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!Thor.ready) {
            val native = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC)
            Thor.sr = if (native in 22050..96000) native else 48000
            Thor.engine = AudioEngine(Thor.sr)
            Thor.recorder = Recorder(applicationContext, Thor.sr)
            Storage.init(this)
            Fonts.load(this)
            Buttons.load(this)
            Theme.load(this)
            Backdrop.load(applicationContext)
            Dig.load()
            // HI-SCORE starter pack: built once in the background so HI-SCORE pads never wait for it
            Thread { try { HiScore.buildAll() } catch (e: Throwable) { } }.start()
            FxCfg.syncAll()
            SampleFactory.loadDefaultBank(Thor.sr)
            Thor.ready = true
            // Bring back the last session.
            Storage.io.execute {
                if (Storage.isProject(Storage.autosaveDir) && Storage.loadProject(Storage.autosaveDir)) {
                    Thor.toast("LAST SESSION RESTORED")
                }
            }
        }
        Browser.hasDevicePermission = { checkSelfPermission(audioReadPermission()) == PackageManager.PERMISSION_GRANTED }
        Browser.requestDevicePermission = { requestPermissions(arrayOf(audioReadPermission()), 2) }
        Backdrop.pick = { slot ->
            try {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                }, PICK_BG + slot)
            } catch (e: Exception) {
                Thor.toast("NO PICTURE PICKER ON THIS DEVICE")
            }
        }
        Thor.onSwapScreens = {
            swapped = !swapped
            layoutScreens()
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        hideBars(window)
        Thor.engine.start()
        layoutScreens()
    }

    override fun onPause() {
        super.onPause()
        presentation?.dismiss()
        presentation = null
        Thor.stopRecord()
        Thor.stopResample()
        Thor.engine.stop()
        // Autosave every time you leave the app.
        Storage.io.execute {
            try { Storage.saveProject(Storage.autosaveDir) } catch (_: Exception) { }
        }
    }

    @Deprecated("Activity result API needs AndroidX; this app has no dependencies")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == PICK_BG || requestCode == PICK_BG + 1) {
            val uri = data?.data
            if (resultCode == RESULT_OK && uri != null) Backdrop.import(applicationContext, uri, requestCode - PICK_BG)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (Browser.open) Browser.refresh()
    }

    private fun audioReadPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) "android.permission.READ_MEDIA_AUDIO" else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun layoutScreens() {
        presentation?.dismiss()
        presentation = null

        val dm = getSystemService(DisplayManager::class.java)
        val mine: Display? = display
        val mineId = mine?.displayId ?: Display.DEFAULT_DISPLAY
        var others = dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).filter { it.displayId != mineId }
        if (others.isEmpty()) others = dm.displays.filter { it.displayId != mineId }
        val other = others.firstOrNull()

        if (other == null) {
            setContentView(singleScreen())
            return
        }

        // The wide screen gets the editor; the near-square one gets the pads. SWAP flips it.
        val padsHere = !isWide(mine) xor swapped
        setContentView(if (padsHere) PadView(this) else TopView(this))
        try {
            val p = ScreenPresentation(this, other, padsOnThisScreen = !padsHere)
            p.show()
            presentation = p
        } catch (e: Exception) {
            setContentView(singleScreen())
            Thor.toast("2ND SCREEN UNAVAILABLE")
        }
    }

    @Suppress("DEPRECATION")
    private fun isWide(d: Display?): Boolean {
        if (d == null) return true
        val m = DisplayMetrics()
        d.getRealMetrics(m)
        val w = maxOf(m.widthPixels, 1)
        val h = maxOf(m.heightPixels, 1)
        return w.toFloat() / h > 1.35f
    }

    private fun singleScreen(): View {
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        return LinearLayout(this).apply {
            orientation = if (land) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            setBackgroundColor(Pal.BG)
            val mp = LinearLayout.LayoutParams.MATCH_PARENT
            addView(TopView(context), LinearLayout.LayoutParams(if (land) 0 else mp, if (land) mp else 0, 1.6f))
            addView(PadView(context), LinearLayout.LayoutParams(if (land) 0 else mp, if (land) mp else 0, 1f))
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        InputRouter.onKey(event) || super.dispatchKeyEvent(event)

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean =
        InputRouter.onMotion(ev) || super.dispatchGenericMotionEvent(ev)

    companion object {
        private const val PICK_BG = 40

        fun hideBars(w: Window?) {
            val c: WindowInsetsController = w?.insetsController ?: return
            c.hide(WindowInsets.Type.systemBars())
            c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}

/** The second screen. Forwards controller input to the same router so focus never matters. */
class ScreenPresentation(ctx: Context, display: Display, private val padsOnThisScreen: Boolean) :
    Presentation(ctx, display) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(if (padsOnThisScreen) PadView(context) else TopView(context))
        MainActivity.hideBars(window)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        InputRouter.onKey(event) || super.dispatchKeyEvent(event)

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean =
        InputRouter.onMotion(ev) || super.dispatchGenericMotionEvent(ev)
}

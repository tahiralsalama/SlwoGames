package com.slwogames.tv.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.slwogames.protocol.OverlayStyleConfig
import com.slwogames.protocol.SubtitleSlot
import kotlin.math.roundToInt

/**
 * Sard-style Dual Floating Subtitle Overlay over HDMI:
 * 1. Main Dialogue Box (bottom center, Arabic RTL)
 * 2. Secondary Quest / Menu / Hint Box (top-right RTL, for missions & HUD tips)
 */
class DualSubtitleOverlayController(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private var wm: WindowManager? = null

    private var mainBox: LinearLayout? = null
    private var mainAr: TextView? = null
    private var mainEn: TextView? = null
    private var mainParams: WindowManager.LayoutParams? = null

    private var secBox: LinearLayout? = null
    private var secAr: TextView? = null
    private var secParams: WindowManager.LayoutParams? = null

    private var config = OverlayStyleConfig()
    private var currentMainAr = ""
    private var currentMainEn = ""
    private var currentSecAr = ""
    private var attached = false
    private var mainHideTask: Runnable? = null
    private var secHideTask: Runnable? = null

    fun attach(useAccessibility: Boolean = false): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { attach(useAccessibility) }
            return true
        }
        if (attached) return true

        val manager = (if (useAccessibility) {
            SlwoAccessibilityService.instance?.getSystemService(Context.WINDOW_SERVICE)
        } else {
            context.getSystemService(Context.WINDOW_SERVICE)
        }) as? WindowManager ?: return false

        val winType = if (useAccessibility) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        }

        val metrics = context.resources.displayMetrics
        val maxW = (metrics.widthPixels * 0.80f).roundToInt()

        // Main dialogue box
        val mBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(34, 18, 34, 18)
            visibility = View.GONE
        }
        val mAr = TextView(context).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_RTL
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setShadowLayer(4f, 1.5f, 1.5f, Color.BLACK)
            maxWidth = maxW
        }
        val mEn = TextView(context).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, 4, 0, 0)
            visibility = View.GONE
            maxWidth = maxW
        }
        mBox.addView(mAr)
        mBox.addView(mEn)

        val mParams = baseParams(winType).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (metrics.heightPixels * config.positionYPercent * 0.85f).roundToInt()
        }

        // Secondary quest/menu box (top-right)
        val sBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(24, 12, 24, 12)
            visibility = View.GONE
        }
        val sAr = TextView(context).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_RTL
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxWidth = (metrics.widthPixels * 0.42f).roundToInt()
        }
        sBox.addView(sAr)
        val sParams = baseParams(winType).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 36
            y = 40
        }

        return runCatching {
            manager.addView(mBox, mParams)
            manager.addView(sBox, sParams)
            wm = manager
            mainBox = mBox; mainAr = mAr; mainEn = mEn; mainParams = mParams
            secBox = sBox; secAr = sAr; secParams = sParams
            attached = true
            applyStyle(config)
            true
        }.getOrDefault(false)
    }

    private fun baseParams(winType: Int) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        winType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
        PixelFormat.TRANSLUCENT
    )

    fun updateStyle(newConfig: OverlayStyleConfig) {
        config = newConfig
        handler.post { applyStyle(newConfig) }
    }

    fun showSubtitle(arabic: String, english: String, slot: SubtitleSlot, durationMs: Long) {
        handler.post {
            if (!attached) {
                attach(useAccessibility = !Settings.canDrawOverlays(context) && SlwoAccessibilityService.isRunning)
            }
            if (slot == SubtitleSlot.MAIN_DIALOGUE) {
                currentMainAr = arabic.trim()
                currentMainEn = english.trim()
                mainAr?.text = currentMainAr
                mainEn?.text = currentMainEn
                mainEn?.visibility = if (config.showOriginalEnglish && currentMainEn.isNotBlank()) View.VISIBLE else View.GONE
                mainBox?.visibility = if (config.visible && currentMainAr.isNotBlank()) View.VISIBLE else View.GONE
                mainHideTask?.let { handler.removeCallbacks(it) }
                val task = Runnable { mainBox?.visibility = View.GONE }
                mainHideTask = task
                handler.postDelayed(task, durationMs.coerceAtLeast(2500L))
            } else if (config.enableSecondaryBox) {
                currentSecAr = arabic.trim()
                secAr?.text = currentSecAr
                secBox?.visibility = if (config.visible && currentSecAr.isNotBlank()) View.VISIBLE else View.GONE
                secHideTask?.let { handler.removeCallbacks(it) }
                val task = Runnable { secBox?.visibility = View.GONE }
                secHideTask = task
                handler.postDelayed(task, durationMs.coerceAtLeast(3000L))
            }
        }
    }

    fun clear(slot: SubtitleSlot) {
        handler.post {
            if (slot == SubtitleSlot.MAIN_DIALOGUE) {
                currentMainAr = ""
                mainBox?.visibility = View.GONE
            } else {
                currentSecAr = ""
                secBox?.visibility = View.GONE
            }
        }
    }

    private fun applyStyle(c: OverlayStyleConfig) {
        val mBox = mainBox ?: return
        val mAr = mainAr ?: return
        val mP = mainParams ?: return
        val sBox = secBox ?: return

        mAr.setTextSize(TypedValue.COMPLEX_UNIT_SP, c.fontSizeSp)
        mAr.maxLines = c.maxLines
        mAr.setTextColor(runCatching { Color.parseColor(c.textColorHex) }.getOrDefault(Color.WHITE))

        val base = runCatching { Color.parseColor(c.backgroundColorHex) }.getOrDefault(Color.parseColor("#0A0E17"))
        val alpha = (c.backgroundAlpha.coerceIn(0f, 1f) * 255).roundToInt()
        val bg = Color.argb(alpha, Color.red(base), Color.green(base), Color.blue(base))

        mBox.background = GradientDrawable().apply { cornerRadius = 22f; setColor(bg) }
        sBox.background = GradientDrawable().apply { cornerRadius = 16f; setColor(bg) }

        val metrics = context.resources.displayMetrics
        mP.x = ((c.positionXPercent - 0.5f) * metrics.widthPixels * 0.85f).roundToInt()
        mP.y = (c.positionYPercent * metrics.heightPixels * 0.85f).roundToInt()

        mBox.visibility = if (c.visible && currentMainAr.isNotBlank()) View.VISIBLE else View.GONE
        sBox.visibility = if (c.visible && c.enableSecondaryBox && currentSecAr.isNotBlank()) View.VISIBLE else View.GONE
        if (attached) runCatching { wm?.updateViewLayout(mBox, mP) }
    }

    fun detach() {
        handler.post {
            if (attached) {
                runCatching { wm?.removeView(mainBox) }
                runCatching { wm?.removeView(secBox) }
            }
            attached = false
        }
    }
}

package com.zy.gamespace.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import com.zy.gamespace.monitor.Stats

/** Small draggable in-game monitor drawn over the game (SYSTEM_ALERT_WINDOW). */
class HudOverlay(private val ctx: Context, private val compact: Boolean) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private var view: TextView? = null
    private var start = System.currentTimeMillis()

    @SuppressLint("ClickableViewAccessibility")
    fun show(): Boolean {
        if (view != null) return true
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(ctx)) return false
        val dp = ctx.resources.displayMetrics.density
        val tv = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 10f else 10.5f)
            typeface = Typeface.MONOSPACE
            setTextColor(Color.WHITE)
            setPadding((10 * dp).toInt(), (5 * dp).toInt(), (10 * dp).toInt(), (5 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 14 * dp
                colors = intArrayOf(0xCC1A0509.toInt(), 0xB3120307.toInt())
                orientation = GradientDrawable.Orientation.LEFT_RIGHT
                setStroke((1 * dp).toInt(), 0xAAFF1E3C.toInt())
            }
            text = "GAME SPACE"
        }
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (16 * dp).toInt(); y = (8 * dp).toInt()
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        var dx = 0f
        var dy = 0f
        tv.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    dx = lp.x - e.rawX; dy = lp.y - e.rawY; true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = (e.rawX + dx).toInt(); lp.y = (e.rawY + dy).toInt()
                    try {
                        wm.updateViewLayout(v, lp)
                    } catch (_: Throwable) {
                    }
                    true
                }
                else -> false
            }
        }
        return try {
            wm.addView(tv, lp); view = tv; start = System.currentTimeMillis(); true
        } catch (_: Throwable) {
            false
        }
    }

    fun update(s: Stats) {
        val tv = view ?: return
        val b = SpannableStringBuilder()
        fun item(label: String, value: String, color: Int = Color.WHITE) {
            if (b.isNotEmpty()) b.append("  ")
            val st = b.length
            b.append(label)
            b.setSpan(ForegroundColorSpan(0xFFFF4D66.toInt()), st, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            b.append(' ')
            val vs = b.length
            b.append(value)
            b.setSpan(ForegroundColorSpan(color), vs, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            b.setSpan(StyleSpan(Typeface.BOLD), vs, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val fpsColor = when {
            s.fps == null -> Color.WHITE
            s.fps >= 55 -> 0xFF3DFF9A.toInt()
            s.fps >= 30 -> 0xFFFFB648.toInt()
            else -> 0xFFFF4D66.toInt()
        }
        item("FPS", s.fps?.toString() ?: "--", fpsColor)
        item("CPU", s.cpu?.let { "$it%" } ?: s.cpuMhz?.let { "${it}M" } ?: "--")
        if (!compact) item("GPU", s.gpu?.let { "$it%" } ?: s.gpuMhz?.let { "${it}M" } ?: "--")
        val t = s.cpuTemp ?: s.batTemp
        item("TMP", "%.0f°".format(t), if (t >= 45) 0xFFFF4D66.toInt() else Color.WHITE)
        if (!compact) {
            item("RAM", "${s.ramPct}%")
            item("BAT", "${s.battery}%" + (s.currentMa?.let { " ${kotlin.math.abs(it)}mA" } ?: ""))
            item("PING", s.ping?.let { "${it}ms" } ?: "--")
            val m = (System.currentTimeMillis() - start) / 60000
            item("⏱", "%d:%02d".format(m / 60, m % 60))
        }
        tv.text = b
    }

    fun hide() {
        view?.let {
            try {
                wm.removeView(it)
            } catch (_: Throwable) {
            }
        }
        view = null
    }
}

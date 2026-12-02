package com.rohit.jarvis

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/**
 * The floating "Dynamic Island" pill. It is a system overlay, so it stays on top of every app
 * (and the home screen) even when the JARVIS app itself is closed.
 */
class Island(
    private val ctx: Context,
    private val prefs: Prefs,
    private val onTap: () -> Unit,
    private val onLong: () -> Unit,
) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val main = Handler(Looper.getMainLooper())
    private var root: LinearLayout? = null
    private var orb: OrbView? = null
    private var bars: BarsView? = null
    private var label: TextView? = null
    private var last = JState.OFF

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun show() = main.post {
        if (root != null || !Settings.canDrawOverlays(ctx)) return@post

        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumWidth = dp(104)
            setPadding(dp(11), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.BLACK)
                cornerRadius = dp(40).toFloat()
                setStroke(dp(1), 0x3300E5FF)
            }
            elevation = dp(6).toFloat()
            setOnClickListener { onTap() }
            setOnLongClickListener { onLong(); true }
        }
        val o = OrbView(ctx)
        box.addView(o, LinearLayout.LayoutParams(dp(18), dp(18)))
        val t = TextView(ctx).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(230)
            setPadding(dp(9), 0, dp(6), 0)
            visibility = View.GONE
        }
        box.addView(t)
        val spacer = View(ctx)
        box.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))
        val b = BarsView(ctx)
        box.addView(b, LinearLayout.LayoutParams(dp(22), dp(16)))

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(prefs.islandY)
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        try {
            wm.addView(box, lp)
            root = box; orb = o; bars = b; label = t
        } catch (_: Exception) { /* overlay permission revoked */ }
    }

    fun hide() = main.post {
        root?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        root = null
    }

    /** Change look + text for a new state with a small "pop" animation. */
    fun update(state: JState, text: String = "") = main.post {
        val box = root ?: return@post
        val changed = state != last
        last = state
        if (changed) {
            TransitionManager.beginDelayedTransition(box, AutoTransition().setDuration(200))
            box.pivotY = 0f
            box.scaleX = 0.88f
            box.animate().scaleX(1f).setDuration(280).setInterpolator(OvershootInterpolator(1.4f)).start()
        }
        orb?.mode = state
        bars?.mode = state
        setLabel(text, state)
    }

    fun setText(text: String) = main.post { setLabel(text, last) }

    private fun setLabel(text: String, state: JState) {
        val t = label ?: return
        val show = text.isNotBlank() && state != JState.IDLE && state != JState.OFF
        t.visibility = if (show) View.VISIBLE else View.GONE
        if (show) t.text = text
    }
}

class OrbView(c: Context) : View(c) {
    var mode = JState.IDLE
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1200; repeatCount = ValueAnimator.INFINITE
        addUpdateListener { invalidate() }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val t = (System.currentTimeMillis() % 1200) / 1200f
        val speed = if (mode == JState.IDLE || mode == JState.OFF) 0.4f else 1f
        val pulse = 0.82f + 0.18f * sin(t * 2 * PI).toFloat() * speed
        val col = when (mode) {
            JState.LISTENING -> 0xFF3DFF9A.toInt()
            JState.THINKING -> 0xFFB57CFF.toInt()
            JState.SPEAKING -> 0xFF00E5FF.toInt()
            else -> 0xFF1AA6C4.toInt()
        }
        val r = min(width, height) / 2f
        p.color = col; p.alpha = 70
        canvas.drawCircle(width / 2f, height / 2f, r * pulse, p)
        p.alpha = 255
        canvas.drawCircle(width / 2f, height / 2f, r * 0.5f, p)
    }
}

class BarsView(c: Context) : View(c) {
    var mode = JState.IDLE
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF00E5FF.toInt() }
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 700; repeatCount = ValueAnimator.INFINITE
        addUpdateListener { invalidate() }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val active = mode == JState.LISTENING || mode == JState.SPEAKING || mode == JState.THINKING
        p.color = when (mode) {
            JState.LISTENING -> 0xFF3DFF9A.toInt()
            JState.THINKING -> 0xFFB57CFF.toInt()
            else -> 0xFF00E5FF.toInt()
        }
        val n = 4
        val bw = width / (n * 2f - 1)
        val now = System.currentTimeMillis() / 140.0
        for (i in 0 until n) {
            val h = if (active) 0.3f + 0.7f * abs(sin(now + i * 1.3)).toFloat() else 0.22f
            val bh = height * h
            val left = i * bw * 2
            canvas.drawRoundRect(RectF(left, (height - bh) / 2, left + bw, (height + bh) / 2), bw / 2, bw / 2, p)
        }
    }
}

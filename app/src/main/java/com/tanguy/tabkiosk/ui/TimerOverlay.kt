package com.tanguy.tabkiosk.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.tanguy.tabkiosk.R
import com.tanguy.tabkiosk.core.TimerBook
import com.tanguy.tabkiosk.core.TimerGrammar
import com.tanguy.tabkiosk.core.Timers

/**
 * FEAT-037: one card per timer, in the top-right corner over the WebView (below the voice
 * dot): label, remaining time, pause/resume and stop buttons. A ringing card turns red and
 * blinks; touching it stops the alarm. Hidden (GONE) without timers. Main thread only.
 *
 * Buttons go through [onAction] (`pause`, `resume`, `stop` + id), i.e. [com.tanguy.tabkiosk.core.CommandRouter].
 */
class TimerOverlay(
    context: Context,
    private val onAction: (action: String, id: Int) -> Unit,
) : LinearLayout(context) {

    private class Card(val timer: TimerBook.Timer, val view: View, val time: TextView)

    private val cards = ArrayList<Card>()
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            tick()
            if (cards.any { it.timer.state != TimerBook.State.PAUSED }) handler.postDelayed(this, TICK_MS)
        }
    }

    init {
        orientation = VERTICAL
        gravity = Gravity.END
        visibility = GONE
    }

    /** Rebuilds the cards from [Timers]; cheap enough to call on every change. */
    fun refresh() {
        val timers = Timers.list()
        removeAllViews()
        cards.clear()
        for (t in timers) addCard(t)
        visibility = if (timers.isEmpty()) GONE else VISIBLE
        handler.removeCallbacks(ticker)
        if (timers.isNotEmpty()) ticker.run()
        if (timers.isNotEmpty()) bringToFront()
    }

    /** Stops the ticker (activity destroyed). */
    fun release() = handler.removeCallbacks(ticker)

    private fun addCard(t: TimerBook.Timer) {
        val ringing = t.state == TimerBook.State.RINGING
        val card = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(10), dp(10))
            minimumWidth = dp(CARD_MIN_WIDTH_DP)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(if (ringing) RINGING_COLOR else CARD_COLOR)
            }
        }
        val texts = LinearLayout(context).apply { orientation = VERTICAL }
        val label = TextView(context).apply {
            text = if (ringing) context.getString(R.string.timer_done, t.label) else t.label
            setTextColor(if (ringing) 0xFFFFFFFF.toInt() else LABEL_COLOR)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            maxLines = 1
        }
        val time = TextView(context).apply {
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            includeFontPadding = false
        }
        texts.addView(label)
        texts.addView(time)
        card.addView(texts, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        if (!ringing) {
            val paused = t.state == TimerBook.State.PAUSED
            card.addView(
                button(if (paused) Icon.PLAY else Icon.PAUSE, if (paused) R.string.timer_resume else R.string.timer_pause) {
                    onAction(if (paused) "resume" else "pause", t.id)
                },
            )
        }
        card.addView(button(Icon.STOP, R.string.timer_stop) { onAction("stop", t.id) })
        if (ringing) card.setOnClickListener { onAction("stop", t.id) }
        if (t.state == TimerBook.State.PAUSED) time.alpha = 0.6f
        val params = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(8)
        addView(card, params)
        cards += Card(t, card, time)
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        val blink = (now / 500) % 2 == 0L
        for (c in cards) {
            c.time.text = TimerGrammar.clock(c.timer.remaining(now))
            if (c.timer.state == TimerBook.State.RINGING) c.view.alpha = if (blink) 1f else 0.55f
        }
    }

    private fun button(icon: Icon, description: Int, action: () -> Unit): View =
        IconView(context, icon).apply {
            contentDescription = context.getString(description)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(BUTTON_COLOR)
            }
            setOnClickListener { action() }
            layoutParams = LayoutParams(dp(BUTTON_DP), dp(BUTTON_DP)).apply { leftMargin = dp(10) }
        }

    private enum class Icon { PAUSE, PLAY, STOP }

    /** Pause bars, play triangle or cross, drawn: no emoji font needed on Android 8.1. */
    private class IconView(context: Context, private val icon: Icon) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            strokeCap = Paint.Cap.ROUND
        }
        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            val s = minOf(width, height).toFloat()
            val cx = width / 2f
            val cy = height / 2f
            val r = s * 0.2f
            when (icon) {
                Icon.PAUSE -> {
                    paint.style = Paint.Style.FILL
                    canvas.drawRect(cx - r, cy - r, cx - r * 0.3f, cy + r, paint)
                    canvas.drawRect(cx + r * 0.3f, cy - r, cx + r, cy + r, paint)
                }
                Icon.PLAY -> {
                    paint.style = Paint.Style.FILL
                    path.reset()
                    path.moveTo(cx - r * 0.7f, cy - r)
                    path.lineTo(cx + r, cy)
                    path.lineTo(cx - r * 0.7f, cy + r)
                    path.close()
                    canvas.drawPath(path, paint)
                }
                Icon.STOP -> {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = s * 0.08f
                    canvas.drawLine(cx - r, cy - r, cx + r, cy + r, paint)
                    canvas.drawLine(cx - r, cy + r, cx + r, cy - r, paint)
                }
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val TICK_MS = 250L
        private const val CARD_MIN_WIDTH_DP = 240
        private const val BUTTON_DP = 48
        private const val CARD_COLOR = 0xE6111827.toInt()
        private const val RINGING_COLOR = 0xF2DC2626.toInt()
        private const val BUTTON_COLOR = 0x33FFFFFF
        private const val LABEL_COLOR = 0xFFD1D5DB.toInt()
    }
}

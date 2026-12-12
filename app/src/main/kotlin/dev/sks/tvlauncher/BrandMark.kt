package dev.sks.tvlauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.SweepGradient
import android.os.SystemClock
import android.util.AttributeSet
import android.widget.ImageView
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * The header brand mark: the logo bitmap plus the picker's sparkle comet, re-cut
 * for a circle. The comet rides the logo's rim at constant speed with a tapering
 * tail and one flash per lap.
 *
 * Drawing both in one view keeps it a single layer; the separate overlay view it
 * replaced cost ~5ms a frame on this box. Phase comes from
 * SystemClock.uptimeMillis() with the picker's 2800ms lap, so the two screens'
 * sparkles move in step.
 *
 * Idle behaviour (the lid on the launcher's frame budget): the orbit is always
 * synced to the picker's 2800ms lap, but it is throttled to ~10fps (100ms) rather
 * than 30fps, and it shuts off completely after [IDLE_MS] with no user input, so
 * the launcher's idle frame time returns to ~13ms whenever the TV is left idle.
 * The next key, dpad or system wake resets the timer. The view is hardware
 * layered, so the static logo bitmap is cached as a texture between ticks.
 */
class BrandMark(context: Context, attrs: AttributeSet?) : ImageView(context, attrs) {

    /** Padding is the logo's transparent margin, used as the glow's headroom. */
    private val stroke = 1.3f * resources.displayMetrics.density

    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFFFFFF.toInt()
    }

    /** On a circle a sweep gradient is uniform in distance as well as angle, so one
     *  gradient stroke draws the whole tapering tail that costs the picker 22 dots. */
    private val tail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke * 1.1f
        strokeCap = Paint.Cap.ROUND
    }
    private val tailMatrix = Matrix()
    private var shader: SweepGradient? = null

    init {
        // Cache the static logo bitmap as a texture; only this small view redraws
        // when the orbit ticks, keeping the launcher's frame budget under 16ms.
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    private fun rimRadius(): Float = min(
        width - paddingLeft - paddingRight,
        height - paddingTop - paddingBottom
    ) / 2f

    private var idleUntil = 0L

    override fun onDraw(c: Canvas) {
        super.onDraw(c)

        val w = width.toFloat()
        val h = height.toFloat()
        val r = rimRadius()
        if (w <= 0f || h <= 0f || r <= stroke) return
        val cx = w / 2f
        val cy = h / 2f

        // One lap of the rim, same period as the picker.
        val lap = (SystemClock.uptimeMillis() % CYCLE_MS) / CYCLE_MS.toFloat()
        val circumference = (2.0 * Math.PI * r).toFloat()
        val spacingDeg = max(stroke * 0.75f, circumference * 0.0045f) / circumference * 360f
        val headDeg = lap * 360f

        // One short flash per lap, exactly as in the picker.
        val flash = exp(-((lap - 0.5f) / 0.055f).toDouble().pow(2.0)).toFloat()
        val boost = 1f + 0.45f * flash

        // Tail: a single gradient stroke fading back from the head.
        val tailDeg = TAIL_DOTS * spacingDeg
        shader?.let {
            tailMatrix.setRotate(headDeg - 90f - tailDeg, cx, cy)
            it.setLocalMatrix(tailMatrix)
            tail.shader = it
            tail.alpha = (200f + 55f * flash).toInt()
            c.drawCircle(cx, cy, r, tail)
        }

        // Head: soft glow, inner glow, bright core, all enlarged on the flash.
        dot.alpha = 70
        plot(c, cx, cy, r, headDeg, stroke * 4.2f * boost)
        dot.alpha = 150
        plot(c, cx, cy, r, headDeg, stroke * 2.4f * boost)
        dot.alpha = 255
        plot(c, cx, cy, r, headDeg, stroke * 1.35f * boost)
    }

    /** Places a dot on the rim; 0 degrees is the top, angles increase clockwise. */
    private fun plot(c: Canvas, cx: Float, cy: Float, r: Float, deg: Float, radius: Float) {
        val a = Math.toRadians((deg - 90f).toDouble())
        c.drawCircle(cx + (r * cos(a)).toFloat(), cy + (r * sin(a)).toFloat(), radius, dot)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val cx = w / 2f
        val cy = h / 2f
        val frac = TAIL_DEG / 360f
        shader = SweepGradient(
            cx, cy,
            intArrayOf(0x00FFFFFF, 0x22FFFFFF, 0x99FFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0x00FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, frac * 0.45f, frac * 0.8f, frac, frac + 0.001f, 1f)
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        idleUntil = SystemClock.uptimeMillis() + IDLE_MS
        start()
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: android.view.View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) start() else stop()
    }

    /** Feed user activity; resets the inactivity shutdown. Called from HomeActivity. */
    fun poke() {
        idleUntil = SystemClock.uptimeMillis() + IDLE_MS
        start()
    }

    private var running = false

    private val tick = object : Runnable {
        override fun run() {
            if (idleUntil > SystemClock.uptimeMillis() && isAttachedToWindow && visibility == VISIBLE) {
                postInvalidateOnAnimation()
                postDelayed(this, TICK_MS)
            } else {
                running = false
            }
        }
    }

    private fun start() {
        if (!running) {
            running = true
            post(tick)
        }
    }

    private fun stop() {
        running = false
        removeCallbacks(tick)
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) start() else stop()
    }

    private companion object {
        /** One full trip around the logo, matching the picker. */
        const val CYCLE_MS = 2800L
        /** Dots that make up the tapering tail (mirrors the picker's 22). */
        const val TAIL_DOTS = 22
        /** Angular length of the tail, matching the picker's dot spacing. */
        const val TAIL_DEG = 41f
        /** ~10fps: smooth for a 2.8s lap (28 steps) and keeps draw cost off most frames. */
        const val TICK_MS = 100L
        /** After this long with no input, the orbit stops (launcher idle budget returns). */
        const val IDLE_MS = 60_000L
    }
}

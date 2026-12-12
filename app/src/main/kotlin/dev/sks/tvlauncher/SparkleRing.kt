package dev.sks.tvlauncher

import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * The moving ring around the header logo: the picker's sparkle comet (tapering
 * gradient tail + glowing head) drawn ONCE at the top of the rim, then moved by
 * rotating the whole view.
 *
 * Rotation is a property animation on a hardware layer, so the compositor moves
 * it every vsync without the app redrawing — smooth at 60fps. It rotates
 * continuously whenever the window is visible (no idle pause: the ring must
 * never freeze while the home screen is on screen).
 *
 * Phase is synced to the picker's 2800ms lap via uptimeMillis, so the two
 * screens' comets stay in step even after pauses. The right-corner logo sets
 * [reverseMotion] so the two header rings turn in opposite directions; the
 * drawing is mirrored to match, keeping the tail behind the head.
 */
class SparkleRing(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    /** True turns the comet counter-clockwise (right-corner logo). Default clockwise. */
    var reverseMotion: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val stroke = 1.3f * resources.displayMetrics.density

    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFFFFFF.toInt()
    }

    private val tail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFFFFFFFF.toInt()
        strokeWidth = stroke * 1.35f
        strokeCap = Paint.Cap.ROUND
    }
    // Tail length as a fraction of the full circle, set in onSizeChanged.
    private var tailFrac: Float = 0.18f

    private var animator: ObjectAnimator? = null

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        // Rotation pivot defaults to the view centre, which is the logo centre.
        attrs?.let {
            val a = context.obtainStyledAttributes(it, R.styleable.SparkleRing)
            reverseMotion = a.getBoolean(R.styleable.SparkleRing_reverseMotion, false)
            a.recycle()
        }
    }

    /** Rim the comet rides: the logo is inset 7dp inside this view's bounds. */
    private fun rimRadius(): Float =
        min(width, height) / 2f - 7f * resources.displayMetrics.density

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val r = rimRadius()
        if (width <= 0 || height <= 0 || r <= stroke) return
        val cx = width / 2f
        val cy = height / 2f

        // Static comet with its head at the top (0 degrees); the view's rotation
        // carries it around. The tail arc starts exactly at the head dot and
        // sweeps backwards along the same rim radius: counter-clockwise for
        // the forward (clockwise-travelling) ring, clockwise for the reversed
        // (counter-clockwise-travelling) ring, so it always trails the head.
        drawTail(c, cx, cy, r)

        dot.alpha = 70
        plot(c, cx, cy, r, stroke * 4.2f)
        dot.alpha = 150
        plot(c, cx, cy, r, stroke * 2.4f)
        dot.alpha = 255
        plot(c, cx, cy, r, stroke * 1.35f)
    }

    /**
     * The tapering tail: short rim arc segments starting at the head (top of
     * the rim) and sweeping backwards, alpha fading with distance, so the
     * bright end lands exactly on the head dot and the fade trails behind
     * the direction of travel on both rings.
     */
    private fun drawTail(c: Canvas, cx: Float, cy: Float, r: Float) {
        val segments = 28
        val step = tailFrac * 360f / segments
        val rect = RectF(cx - r, cy - r, cx + r, cy + r)
        // Canvas angles run clockwise from 3 o'clock; the head sits at -90
        // (top). Forward travel is clockwise, so behind is decreasing angle;
        // reversed travel is counter-clockwise, so behind is increasing.
        for (i in 0 until segments) {
            val t = (i + 0.5f) / segments
            // Gentle falloff so the tail reads as one continuous comet
            // attached to the head, fading out over its full length.
            tail.alpha = ((1f - t).pow(1.3f) * 255f).toInt()
            if (tail.alpha <= 0) continue
            val start = if (reverseMotion) -90f + i * step else -90f - (i + 1) * step
            c.drawArc(rect, start, step, false, tail)
        }
    }

    /** Head dot at the top of the rim. */
    private fun plot(c: Canvas, cx: Float, cy: Float, r: Float, radius: Float) {
        c.drawCircle(cx, cy - r, radius, dot)
    }

    /** Mirror helper for the reversed drawing: flips x around the centre. */
    private fun mirrorX(x: Float, cx: Float): Float = 2f * cx - x

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val circumference = (2.0 * Math.PI * rimRadius()).toFloat()
        tailFrac = (TAIL_DOTS * max(stroke * 0.75f, circumference * 0.0045f) / circumference)
        // Segment joins must be flush (no round caps doubling the alpha).
        tail.strokeCap = Paint.Cap.BUTT
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        start()
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) start() else stop()
    }

    /** Feed user activity; the ring already runs continuously, so this only
     *  (re)starts it if it was somehow paused. */
    fun poke() {
        if (animator == null) start()
    }

    private fun start() {
        if (animator != null || !isAttachedToWindow || visibility != VISIBLE) return
        val (from, to) = if (reverseMotion) 360f to 0f else 0f to 360f
        val a = ObjectAnimator.ofFloat(this, ROTATION, from, to).apply {
            duration = CYCLE_MS
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.RESTART
            interpolator = LinearInterpolator()
        }
        // Join the picker's lap where the wall clock says it is. A reversed ring
        // uses the SAME play time: its 360->0 values then make its angle the
        // exact mirror (-theta) of a forward ring's, so both heads stay in sync
        // (symmetric about the vertical) while travelling in opposite ways.
        a.currentPlayTime = SystemClock.uptimeMillis() % CYCLE_MS
        a.start()
        animator = a
    }

    private fun stop() {
        animator?.cancel()
        animator = null
    }

    private companion object {
        /** One full trip around the logo, matching the picker. */
        const val CYCLE_MS = 2800L
        /** Tail dots in the picker (drives the tail's angular length). */
        const val TAIL_DOTS = 22
    }
}

package dev.sks.tvlauncher

import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.SweepGradient
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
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
        strokeWidth = stroke * 1.1f
        strokeCap = Paint.Cap.ROUND
    }
    private var shader: SweepGradient? = null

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
        // carries it around. Tail trails behind the head: counter-clockwise
        // normally, mirrored clockwise when reverseMotion turns it the other way.
        shader?.let {
            tail.shader = it
            tail.alpha = 255
            c.drawCircle(cx, cy, r, tail)
        }

        dot.alpha = 70
        plot(c, cx, cy, r, stroke * 4.2f)
        dot.alpha = 150
        plot(c, cx, cy, r, stroke * 2.4f)
        dot.alpha = 255
        plot(c, cx, cy, r, stroke * 1.35f)
    }

    /** Head dot at the top of the rim (mirrored to the top when reversed is still the top; direction comes from rotation). */
    private fun plot(c: Canvas, cx: Float, cy: Float, r: Float, radius: Float) {
        c.drawCircle(cx, cy - r, radius, dot)
    }

    /** Mirror helper for the reversed drawing: flips x around the centre. */
    private fun mirrorX(x: Float, cx: Float): Float = 2f * cx - x

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val circumference = (2.0 * Math.PI * rimRadius()).toFloat()
        val frac = (TAIL_DOTS * max(stroke * 0.75f, circumference * 0.0045f) / circumference)
        // Gradient starts at 3 o'clock and runs clockwise; rotate it so the opaque
        // end lands at the top (the head) with the fade trailing behind it.
        shader = SweepGradient(
            w / 2f, h / 2f,
            intArrayOf(0x00FFFFFF, 0xFFFFFFFF.toInt(), 0x99FFFFFF.toInt(), 0x22FFFFFF, 0x00FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.001f, frac * 0.2f, frac * 0.55f, frac, 1f)
        )
        // SweepGradient has no rotation in its constructor; apply it lazily in onDraw
        // is not possible on a cached layer, so bake the offset into the matrix once.
        // Reversed rings mirror the gradient so the tail trails clockwise.
        val rot = if (reverseMotion) 90f else -90f
        val m = android.graphics.Matrix()
        if (reverseMotion) m.postScale(-1f, 1f, w / 2f, h / 2f)
        m.postRotate(rot, w / 2f, h / 2f)
        shader?.setLocalMatrix(m)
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
        // Join the picker's lap where the wall clock says it is. For a reversed
        // ring start at the mirrored phase so both heads begin at the top and
        // then travel in opposite directions (ends are equivalent mod 360).
        a.currentPlayTime = if (reverseMotion) {
            (CYCLE_MS - (SystemClock.uptimeMillis() % CYCLE_MS)) % CYCLE_MS
        } else {
            SystemClock.uptimeMillis() % CYCLE_MS
        }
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

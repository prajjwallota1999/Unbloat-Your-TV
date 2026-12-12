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
 * it every vsync without the app redrawing — smooth at 60fps. While it rotates,
 * the window still recomposites per frame, so after [IDLE_MS] with no input the
 * rotation pauses (static comet stays visible) and the idle frame budget
 * recovers; the next key press ([poke]) resumes it in phase.
 *
 * Phase is synced to the picker's 2800ms lap via uptimeMillis, so the two
 * screens' comets stay in step even after pauses.
 */
class SparkleRing(context: Context, attrs: AttributeSet?) : View(context, attrs) {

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
    private var idleUntil = 0L
    private var idleRunnable: Runnable? = null

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        // Rotation pivot defaults to the view centre, which is the logo centre.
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
        // carries it around. Tail trails counter-clockwise behind the head.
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

    /** Head dot at the top of the rim. */
    private fun plot(c: Canvas, cx: Float, cy: Float, r: Float, radius: Float) {
        c.drawCircle(cx, cy - r, radius, dot)
    }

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
        shader?.setLocalMatrix(android.graphics.Matrix().apply {
            setRotate(-90f, w / 2f, h / 2f)
        })
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        idleUntil = SystemClock.uptimeMillis() + IDLE_MS
        start()
        scheduleIdleStop()
    }

    override fun onDetachedFromWindow() {
        stop()
        cancelIdleStop()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) start() else stop()
    }

    /** Feed user activity: extends the idle window and resumes rotation if it had paused. */
    fun poke() {
        idleUntil = SystemClock.uptimeMillis() + IDLE_MS
        start()
        scheduleIdleStop()
    }

    private fun scheduleIdleStop() {
        cancelIdleStop()
        val r = Runnable {
            if (SystemClock.uptimeMillis() >= idleUntil) {
                stop()
            } else {
                scheduleIdleStop()
            }
        }
        idleRunnable = r
        postDelayed(r, IDLE_MS)
    }

    private fun cancelIdleStop() {
        idleRunnable?.let { removeCallbacks(it) }
        idleRunnable = null
    }

    private fun start() {
        if (animator != null || !isAttachedToWindow || visibility != VISIBLE) return
        val a = ObjectAnimator.ofFloat(this, ROTATION, 0f, 360f).apply {
            duration = CYCLE_MS
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.RESTART
            interpolator = LinearInterpolator()
        }
        // Join the picker's lap where the wall clock says it is.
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
        /** Matches Starfield's idle sleep: after this with no input, rotation pauses. */
        const val IDLE_MS = 12_000L
    }
}

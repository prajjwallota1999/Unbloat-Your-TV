package dev.sks.tvlauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.widget.TextView

/**
 * TextView whose contents are clipped to the white disc of about_blank.png
 * (1024px image, centre 511.5, white radius 452, ring outer 468) and scrolled
 * vertically inside that fixed clip.
 *
 * The clip is rebuilt from the view's untranslated bounds, so the circle
 * stays fixed on screen while [scrollOffset] moves the text block inside it:
 * positive offset = block sits lower (lines entering from inside the bottom
 * of the disc), 0 = block centred in the middle of the circle.
 */
class CircleText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : TextView(context, attrs, defStyleAttr) {

    init {
        // The overlay fade-in puts this subtree on a hardware layer; without
        // this the recorded layer is replayed unchanged while scrollOffset
        // animates, freezing the roll. Software rendering forces a repaint
        // on every offset change.
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    /** Vertical shift of the text block inside the fixed disc, in px. */
    var scrollOffset: Float = 0f
        set(value) {
            field = value
            invalidate()
        }

    private val clipPath = Path()
    private val clipBounds = RectF()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // fitCenter mapping of the 1024x1024 disc image into this view.
        val scale = minOf(w, h).toFloat() / 1024f
        val cx = w / 2f
        val cy = h / 2f
        val r = 452f * scale
        clipBounds.set(cx - r, cy - r, cx + r, cy + r)
        clipPath.reset()
        clipPath.addOval(clipBounds, Path.Direction.CW)
    }

    /** Y of the disc's bottom edge in view coordinates. */
    fun discBottom(): Float = clipBounds.bottom

    /** White-disc radius in view px (0 until laid out). */
    fun discRadius(): Float = clipBounds.width() / 2f

    override fun onDraw(canvas: Canvas) {
        // Draw the layout ourselves inside the fixed disc clip: TextView's
        // own draw repositions glyphs by gravity and ignores a canvas
        // translate applied in dispatchDraw (verified on TV: dispatchDraw
        // ran with changing offsets yet the text stayed settled).
        val save = canvas.save()
        canvas.clipPath(clipPath)
        canvas.translate(0f, scrollOffset)
        super.onDraw(canvas)
        canvas.restoreToCount(save)
    }
}

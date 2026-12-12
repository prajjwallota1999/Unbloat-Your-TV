package dev.sks.tvlauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.widget.TextView

/**
 * TextView clipped to the white disc of about_blank.png (same geometry:
 * 1024px image, disc centre 511.5, white radius 452, ring to 468).
 * Used for the ABOUT end-credits roll so lines only appear inside the
 * circle while the view itself slides up to its resting position.
 */
class CircleText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : TextView(context, attrs, defStyleAttr) {

    private val clipPath = Path()
    private var clipBounds = RectF()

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

    override fun dispatchDraw(canvas: Canvas) {
        val save = canvas.save()
        canvas.clipPath(clipPath)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(save)
    }
}

package id.danzku.motionstudio

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/**
 * Subtle dark-mode transparency checkerboard drawn behind the WebView preview
 * when Background mode is set to Transparent. Pure UI.
 */
class CheckerboardDrawable(private val cellSizePx: Int) : Drawable() {
    private val darkPaint = Paint().apply { color = Color.rgb(24, 28, 36) }
    private val lightPaint = Paint().apply { color = Color.rgb(34, 40, 52) }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val size = cellSizePx.coerceAtLeast(8).toFloat()
        canvas.drawRect(b, darkPaint)
        var row = 0
        var y = b.top.toFloat()
        while (y < b.bottom) {
            var col = row % 2
            var x = b.left.toFloat()
            while (x < b.right) {
                if (col % 2 == 0) {
                    canvas.drawRect(
                        x,
                        y,
                        (x + size).coerceAtMost(b.right.toFloat()),
                        (y + size).coerceAtMost(b.bottom.toFloat()),
                        lightPaint
                    )
                }
                x += size
                col++
            }
            y += size
            row++
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

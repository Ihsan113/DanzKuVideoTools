package id.danzku.motionstudio

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View

/**
 * Modern 2D Saturation-Value + Hue rainbow color picker (pure UI).
 */
class HsvColorPickerView(context: Context) : View(context) {
    private val hsv = floatArrayOf(210f, 0.8f, 0.9f)
    var onColorChanged: ((String) -> Unit)? = null

    private val svPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val huePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
    }
    private val thumbFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val svRect = RectF()
    private val hueRect = RectF()
    private var draggingMode = 0 // 1 = SV, 2 = Hue

    private val hueColors = intArrayOf(
        Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED
    )

    fun setHexColor(hex: String) {
        try {
            val c = Color.parseColor(hex)
            Color.colorToHSV(c, hsv)
            updateSvShader()
            invalidate()
        } catch (_: Throwable) { }
    }

    private fun currentHex(): String {
        val c = Color.HSVToColor(hsv)
        return String.format("#%06X", 0xFFFFFF and c)
    }

    private fun updateSvShader() {
        if (svRect.width() <= 0f || svRect.height() <= 0f) return
        val hueColor = Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f))
        val satGrad = LinearGradient(
            svRect.left, svRect.top, svRect.right, svRect.top,
            Color.WHITE, hueColor, Shader.TileMode.CLAMP
        )
        val valGrad = LinearGradient(
            svRect.left, svRect.top, svRect.left, svRect.bottom,
            Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP
        )
        svPaint.shader = ComposeShader(satGrad, valGrad, PorterDuff.Mode.SRC_OVER)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val d = resources.displayMetrics.density
        val hueH = 22f * d
        val gap = 12f * d
        svRect.set(0f, 0f, w.toFloat(), (h - hueH - gap).coerceAtLeast(20f))
        hueRect.set(0f, svRect.bottom + gap, w.toFloat(), h.toFloat())
        huePaint.shader = LinearGradient(
            hueRect.left, hueRect.top, hueRect.right, hueRect.top,
            hueColors, null, Shader.TileMode.CLAMP
        )
        updateSvShader()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val rSv = 12f * d
        val rHue = hueRect.height() * 0.5f

        canvas.drawRoundRect(svRect, rSv, rSv, svPaint)
        canvas.drawRoundRect(hueRect, rHue, rHue, huePaint)

        // SV thumb
        val sx = svRect.left + hsv[1] * svRect.width()
        val sy = svRect.top + (1f - hsv[2]) * svRect.height()
        thumbFill.color = Color.HSVToColor(hsv)
        thumbStroke.strokeWidth = 2.5f * d
        canvas.drawCircle(sx, sy, 9f * d, thumbFill)
        canvas.drawCircle(sx, sy, 9f * d, thumbStroke)

        // Hue thumb
        val hx = hueRect.left + (hsv[0] / 360f) * hueRect.width()
        val hy = hueRect.centerY()
        thumbFill.color = Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f))
        canvas.drawCircle(hx, hy, 10f * d, thumbFill)
        canvas.drawCircle(hx, hy, 10f * d, thumbStroke)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                draggingMode = if (event.y >= hueRect.top - 10f) 2 else 1
                applyTouch(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                applyTouch(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                applyTouch(event.x, event.y)
                draggingMode = 0
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun applyTouch(x: Float, y: Float) {
        if (draggingMode == 2) {
            val f = ((x - hueRect.left) / hueRect.width().coerceAtLeast(1f)).coerceIn(0f, 1f)
            hsv[0] = f * 360f
            updateSvShader()
        } else {
            val sx = ((x - svRect.left) / svRect.width().coerceAtLeast(1f)).coerceIn(0f, 1f)
            val sy = ((y - svRect.top) / svRect.height().coerceAtLeast(1f)).coerceIn(0f, 1f)
            hsv[1] = sx
            hsv[2] = 1f - sy
        }
        invalidate()
        onColorChanged?.invoke(currentHex())
    }
}

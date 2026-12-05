package id.danzku.motionstudio

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.min

/**
 * Circular progress used by the render overlay. Pure UI: it only draws the
 * percentage / state it is given and never talks to the renderer.
 */
class RingProgressView(context: Context) : View(context) {
    enum class Mode { PROGRESS, SUCCESS, ERROR }

    var mode: Mode = Mode.PROGRESS
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var percent: Int = 0
        set(value) {
            val clamped = value.coerceIn(0, 100)
            if (field != clamped) {
                field = clamped
                invalidate()
            }
        }

    private val accent = Color.rgb(59, 130, 246)
    private val success = Color.rgb(34, 197, 94)
    private val danger = Color.rgb(239, 68, 68)
    private val textColor = Color.rgb(241, 245, 249)

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.rgb(29, 34, 46)
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = textColor
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val oval = RectF()
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val size = min(w, h)
        if (size <= 0f) return
        val stroke = size * 0.07f
        val cx = w / 2f
        val cy = h / 2f
        val radius = (size - stroke) / 2f
        trackPaint.strokeWidth = stroke
        arcPaint.strokeWidth = stroke
        oval.set(cx - radius, cy - radius, cx + radius, cy + radius)

        when (mode) {
            Mode.PROGRESS -> {
                arcPaint.color = accent
                canvas.drawArc(oval, 0f, 360f, false, trackPaint)
                if (percent > 0) {
                    canvas.drawArc(oval, -90f, 360f * percent / 100f, false, arcPaint)
                }
                textPaint.textSize = size * 0.24f
                val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
                canvas.drawText("$percent%", cx, textY, textPaint)
            }
            Mode.SUCCESS -> {
                arcPaint.color = success
                canvas.drawArc(oval, 0f, 360f, false, arcPaint)
                fillPaint.color = Color.argb(40, 34, 197, 94)
                canvas.drawCircle(cx, cy, radius - stroke * 0.9f, fillPaint)
                markPaint.color = success
                markPaint.strokeWidth = size * 0.065f
                path.reset()
                path.moveTo(cx - size * 0.20f, cy + size * 0.01f)
                path.lineTo(cx - size * 0.06f, cy + size * 0.15f)
                path.lineTo(cx + size * 0.22f, cy - size * 0.13f)
                canvas.drawPath(path, markPaint)
            }
            Mode.ERROR -> {
                arcPaint.color = danger
                canvas.drawArc(oval, 0f, 360f, false, arcPaint)
                fillPaint.color = Color.argb(40, 239, 68, 68)
                canvas.drawCircle(cx, cy, radius - stroke * 0.9f, fillPaint)
                markPaint.color = danger
                markPaint.strokeWidth = size * 0.065f
                val d = size * 0.15f
                canvas.drawLine(cx - d, cy - d, cx + d, cy + d, markPaint)
                canvas.drawLine(cx + d, cy - d, cx - d, cy + d, markPaint)
            }
        }
    }
}

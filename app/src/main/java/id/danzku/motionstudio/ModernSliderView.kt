package id.danzku.motionstudio

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View

/**
 * Modern custom slider with sleek gradient track and glowing circular thumb.
 */
class ModernSliderView(context: Context) : View(context) {
    var max: Int = 100
        set(value) {
            field = value.coerceAtLeast(1)
            progress = progress.coerceIn(0, field)
            invalidate()
        }

    var progress: Int = 0
        set(value) {
            val clamped = value.coerceIn(0, max)
            if (field != clamped) {
                field = clamped
                invalidate()
            }
        }

    var isUserDragging: Boolean = false
        private set

    var onProgressChanged: ((progress: Int, fromUser: Boolean) -> Unit)? = null

    private val density = context.resources.displayMetrics.density
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(30, 36, 52)
    }
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(65, 59, 130, 246)
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
    }
    private val thumbRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 2.2f
        color = Color.rgb(59, 130, 246)
    }
    private val rect = RectF()
    private var lastGradientW = -1f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredH = (density * 38f).toInt()
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), resolveSize(desiredH, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padX = density * 12f
        val trackW = (w - padX * 2f).coerceAtLeast(1f)
        val trackH = density * 6f
        val cy = h * 0.5f

        if (lastGradientW != trackW) {
            lastGradientW = trackW
            activePaint.shader = LinearGradient(
                padX, cy, padX + trackW, cy,
                Color.rgb(59, 130, 246), Color.rgb(96, 165, 250),
                Shader.TileMode.CLAMP
            )
        }

        rect.set(padX, cy - trackH / 2f, padX + trackW, cy + trackH / 2f)
        canvas.drawRoundRect(rect, trackH / 2f, trackH / 2f, trackPaint)

        val frac = if (max > 0) progress.toFloat() / max.toFloat() else 0f
        val thumbX = padX + trackW * frac.coerceIn(0f, 1f)
        if (thumbX > padX) {
            rect.set(padX, cy - trackH / 2f, thumbX, cy + trackH / 2f)
            canvas.drawRoundRect(rect, trackH / 2f, trackH / 2f, activePaint)
        }

        val thumbR = density * 8.5f
        canvas.drawCircle(thumbX, cy, thumbR + density * 5f, haloPaint)
        canvas.drawCircle(thumbX, cy, thumbR, thumbPaint)
        canvas.drawCircle(thumbX, cy, thumbR, thumbRingPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val padX = density * 12f
        val trackW = (width.toFloat() - padX * 2f).coerceAtLeast(1f)
        val frac = ((event.x - padX) / trackW).coerceIn(0f, 1f)
        val next = kotlin.math.round(frac * max).toInt().coerceIn(0, max)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                isUserDragging = true
                if (progress != next) {
                    progress = next
                    onProgressChanged?.invoke(next, true)
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (progress != next) {
                    progress = next
                    onProgressChanged?.invoke(next, true)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (progress != next) {
                    progress = next
                    onProgressChanged?.invoke(next, true)
                }
                isUserDragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}

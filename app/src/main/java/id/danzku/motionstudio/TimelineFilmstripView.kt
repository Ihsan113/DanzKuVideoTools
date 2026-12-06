package id.danzku.motionstudio

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * CapCut-style filmstrip timeline scrubber with trim range highlight.
 */
class TimelineFilmstripView(context: Context) : View(context) {
    var max: Int = 10_000
    var progress: Int = 0
        set(value) {
            val clamped = value.coerceIn(0, max)
            if (field != clamped) {
                field = clamped
                invalidate()
            }
        }

    var trimStartFraction: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    var trimEndFraction: Float = 1f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    var onScrubStart: (() -> Unit)? = null
    var onScrubChange: ((Int) -> Unit)? = null
    var onScrubStop: (() -> Unit)? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(20, 25, 35)
    }
    private val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(30, 38, 54)
    }
    private val playedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(65, 59, 130, 246)
    }
    private val dimOutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(165, 6, 8, 12)
    }
    private val trimBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(45, 212, 191)
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(42, 51, 70)
    }
    private val playheadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()
    private val cellRect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padX = resources.displayMetrics.density * 6f
        val padY = resources.displayMetrics.density * 6f
        val radius = resources.displayMetrics.density * 8f
        val trackW = (w - padX * 2f).coerceAtLeast(1f)
        rect.set(padX, padY, w - padX, h - padY)

        canvas.drawRoundRect(rect, radius, radius, trackPaint)

        // Draw subtle filmstrip frame cells inside track
        val cellCount = 12
        val gap = resources.displayMetrics.density * 2.5f
        val innerPad = resources.displayMetrics.density * 3f
        val cellW = ((trackW - innerPad * 2f - gap * (cellCount - 1)) / cellCount).coerceAtLeast(4f)
        for (i in 0 until cellCount) {
            val cx = padX + innerPad + i * (cellW + gap)
            cellRect.set(cx, padY + innerPad, cx + cellW, h - padY - innerPad)
            canvas.drawRoundRect(cellRect, radius * 0.45f, radius * 0.45f, cellPaint)
        }

        val frac = if (max > 0) progress.toFloat() / max.toFloat() else 0f
        val headX = padX + trackW * frac.coerceIn(0f, 1f)

        // Played highlight tint
        if (headX > padX) {
            cellRect.set(padX, padY, headX, h - padY)
            canvas.drawRoundRect(cellRect, radius, radius, playedPaint)
        }

        borderPaint.strokeWidth = resources.displayMetrics.density * 1f
        canvas.drawRoundRect(rect, radius, radius, borderPaint)

        // Show active trim window when trimmed
        val isTrimmed = trimStartFraction > 0.001f || trimEndFraction < 0.999f
        if (isTrimmed && trimEndFraction > trimStartFraction) {
            val tStartX = padX + trackW * trimStartFraction
            val tEndX = padX + trackW * trimEndFraction
            if (tStartX > padX) {
                cellRect.set(padX, padY, tStartX, h - padY)
                canvas.drawRoundRect(cellRect, radius, radius, dimOutPaint)
            }
            if (tEndX < w - padX) {
                cellRect.set(tEndX, padY, w - padX, h - padY)
                canvas.drawRoundRect(cellRect, radius, radius, dimOutPaint)
            }
            trimBorderPaint.strokeWidth = resources.displayMetrics.density * 1.8f
            cellRect.set(tStartX, padY, tEndX, h - padY)
            canvas.drawRoundRect(cellRect, radius * 0.6f, radius * 0.6f, trimBorderPaint)
        }

        // Crisp vertical playhead line
        playheadPaint.strokeWidth = resources.displayMetrics.density * 2.5f
        canvas.drawLine(headX, padY * 0.35f, headX, h - padY * 0.35f, playheadPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val padX = resources.displayMetrics.density * 6f
        val trackW = (width.toFloat() - padX * 2f).coerceAtLeast(1f)
        val frac = ((event.x - padX) / trackW).coerceIn(0f, 1f)
        val newProg = (frac * max).toInt()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                onScrubStart?.invoke()
                progress = newProg
                onScrubChange?.invoke(newProg)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                progress = newProg
                onScrubChange?.invoke(newProg)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                progress = newProg
                onScrubChange?.invoke(newProg)
                onScrubStop?.invoke()
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}

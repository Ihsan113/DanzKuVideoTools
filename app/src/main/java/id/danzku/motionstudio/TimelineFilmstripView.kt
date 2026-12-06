package id.danzku.motionstudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * CapCut-style filmstrip timeline scrubber with live frame thumbnails and trim range highlight.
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

    var thumbnails: List<Bitmap> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    var isTransparentMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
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
    private val checkerLight = Paint().apply { color = Color.rgb(42, 46, 56) }
    private val checkerDark = Paint().apply { color = Color.rgb(26, 30, 38) }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dividerPaint = Paint().apply {
        color = Color.argb(140, 8, 10, 16)
    }
    private val playedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(56, 59, 130, 246)
    }
    private val dimOutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(175, 6, 8, 12)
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
    private val srcRect = Rect()
    private val clipPath = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val density = resources.displayMetrics.density
        val padX = density * 6f
        val padY = density * 6f
        val radius = density * 8f
        val trackW = (w - padX * 2f).coerceAtLeast(1f)
        rect.set(padX, padY, w - padX, h - padY)

        canvas.drawRoundRect(rect, radius, radius, trackPaint)

        val validThumbs = thumbnails.filter { !it.isRecycled }
        if (validThumbs.isNotEmpty()) {
            clipPath.reset()
            clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(clipPath)

            if (isTransparentMode) {
                val sq = (density * 6f).coerceAtLeast(4f)
                var row = 0
                var y = padY
                while (y < h - padY) {
                    var col = 0
                    var x = padX
                    while (x < w - padX) {
                        val p = if ((row + col) % 2 == 0) checkerLight else checkerDark
                        canvas.drawRect(x, y, (x + sq).coerceAtMost(w - padX), (y + sq).coerceAtMost(h - padY), p)
                        x += sq
                        col++
                    }
                    y += sq
                    row++
                }
            }

            val count = validThumbs.size
            val slotW = trackW / count.toFloat()
            for (i in 0 until count) {
                val bmp = validThumbs[i]
                val left = padX + i * slotW
                val right = if (i == count - 1) w - padX else left + slotW
                cellRect.set(left, padY, right, h - padY)
                drawBitmapCenterCrop(canvas, bmp, cellRect)
                if (i > 0) {
                    dividerPaint.strokeWidth = density * 1f
                    canvas.drawLine(left, padY, left, h - padY, dividerPaint)
                }
            }
            canvas.restore()
        } else {
            val cellCount = 12
            val gap = density * 2.5f
            val innerPad = density * 3f
            val cellW = ((trackW - innerPad * 2f - gap * (cellCount - 1)) / cellCount).coerceAtLeast(4f)
            for (i in 0 until cellCount) {
                val cx = padX + innerPad + i * (cellW + gap)
                cellRect.set(cx, padY + innerPad, cx + cellW, h - padY - innerPad)
                canvas.drawRoundRect(cellRect, radius * 0.45f, radius * 0.45f, cellPaint)
            }
        }

        val frac = if (max > 0) progress.toFloat() / max.toFloat() else 0f
        val headX = padX + trackW * frac.coerceIn(0f, 1f)

        if (headX > padX) {
            cellRect.set(padX, padY, headX, h - padY)
            canvas.drawRoundRect(cellRect, radius, radius, playedPaint)
        }

        borderPaint.strokeWidth = density * 1f
        canvas.drawRoundRect(rect, radius, radius, borderPaint)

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
            trimBorderPaint.strokeWidth = density * 1.8f
            cellRect.set(tStartX, padY, tEndX, h - padY)
            canvas.drawRoundRect(cellRect, radius * 0.6f, radius * 0.6f, trimBorderPaint)
        }

        playheadPaint.strokeWidth = density * 2.5f
        canvas.drawLine(headX, padY * 0.35f, headX, h - padY * 0.35f, playheadPaint)
    }

    private fun drawBitmapCenterCrop(canvas: Canvas, bmp: Bitmap, dst: RectF) {
        val bw = bmp.width.toFloat()
        val bh = bmp.height.toFloat()
        val dw = dst.width()
        val dh = dst.height()
        if (bw <= 0f || bh <= 0f || dw <= 0f || dh <= 0f) return
        val srcAspect = bw / bh
        val dstAspect = dw / dh
        if (srcAspect > dstAspect) {
            val cropW = (bh * dstAspect).toInt().coerceIn(1, bmp.width)
            val left = ((bmp.width - cropW) / 2).coerceAtLeast(0)
            srcRect.set(left, 0, left + cropW, bmp.height)
        } else {
            val cropH = (bw / dstAspect).toInt().coerceIn(1, bmp.height)
            val top = ((bmp.height - cropH) / 2).coerceAtLeast(0)
            srcRect.set(0, top, bmp.width, top + cropH)
        }
        canvas.drawBitmap(bmp, srcRect, dst, bitmapPaint)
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

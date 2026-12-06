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
import kotlin.math.roundToInt

/**
 * CapCut-style draggable filmstrip trim range bar with 0.1s precision, live frame thumbnails, left/right handles, and playhead.
 */
class TrimTimelineView(context: Context) : View(context) {
    var totalSeconds: Int = 10
        set(value) {
            field = value.coerceIn(1, 30)
            val dur = field.toFloat()
            val minSpan = minOf(0.5f, dur)
            startSecond = startSecond.coerceIn(0f, (dur - minSpan).coerceAtLeast(0f))
            endSecond = endSecond.coerceIn((startSecond + minSpan).coerceAtMost(dur), dur)
            invalidate()
        }

    var startSecond: Float = 0f
        set(value) {
            val dur = totalSeconds.toFloat()
            val minSpan = minOf(0.5f, dur)
            field = snapTenth(value).coerceIn(0f, (dur - minSpan).coerceAtLeast(0f))
            if (endSecond < field + minSpan) endSecond = (field + minSpan).coerceAtMost(dur)
            invalidate()
        }

    var endSecond: Float = 10f
        set(value) {
            val dur = totalSeconds.toFloat()
            val minSpan = minOf(0.5f, dur)
            field = snapTenth(value).coerceIn((startSecond + minSpan).coerceAtMost(dur), dur)
            invalidate()
        }

    var playheadSeconds: Float = 0f
        set(value) {
            field = value.coerceIn(0f, totalSeconds.toFloat())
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

    var onTrimChanged: ((startSec: Float, endSec: Float, activeEdge: Int) -> Unit)? = null
    var onPlayheadScrub: ((timeSec: Float) -> Unit)? = null

    private enum class DragTarget { NONE, START_HANDLE, END_HANDLE, PLAYHEAD }
    private var dragTarget = DragTarget.NONE
    private val density = context.resources.displayMetrics.density

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(18, 22, 32) }
    private val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(34, 42, 60) }
    private val checkerLight = Paint().apply { color = Color.rgb(42, 46, 56) }
    private val checkerDark = Paint().apply { color = Color.rgb(26, 30, 38) }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dividerPaint = Paint().apply { color = Color.argb(140, 8, 10, 16) }
    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(178, 6, 8, 12) }
    private val selectedFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(28, 45, 212, 191) }
    private val selectionBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 2.5f
        color = Color.rgb(45, 212, 191)
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(45, 212, 191) }
    private val handleGripPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(10, 14, 22)
        strokeWidth = density * 1.6f
        strokeCap = Paint.Cap.ROUND
    }
    private val playheadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeWidth = density * 2.2f
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()
    private val cellRect = RectF()
    private val srcRect = Rect()
    private val clipPath = Path()

    private fun snapTenth(v: Float): Float = (v * 10f).roundToInt() / 10f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredH = (density * 62f).toInt()
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), resolveSize(desiredH, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padX = density * 14f
        val padY = density * 8f
        val trackW = (w - padX * 2f).coerceAtLeast(1f)
        val radius = density * 8f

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
            val cellCount = 14
            val gap = density * 2.5f
            val innerPad = density * 3f
            val cellW = ((trackW - innerPad * 2f - gap * (cellCount - 1)) / cellCount).coerceAtLeast(4f)
            for (i in 0 until cellCount) {
                val cx = padX + innerPad + i * (cellW + gap)
                cellRect.set(cx, padY + innerPad, cx + cellW, h - padY - innerPad)
                canvas.drawRoundRect(cellRect, density * 3.5f, density * 3.5f, cellPaint)
            }
        }

        val dur = totalSeconds.coerceAtLeast(1).toFloat()
        val startX = padX + trackW * (startSecond / dur).coerceIn(0f, 1f)
        val endX = padX + trackW * (endSecond / dur).coerceIn(0f, 1f)

        if (startX > padX) {
            cellRect.set(padX, padY, startX, h - padY)
            canvas.drawRoundRect(cellRect, radius, radius, dimPaint)
        }
        if (endX < w - padX) {
            cellRect.set(endX, padY, w - padX, h - padY)
            canvas.drawRoundRect(cellRect, radius, radius, dimPaint)
        }

        rect.set(startX, padY, endX, h - padY)
        canvas.drawRect(rect, selectedFillPaint)
        canvas.drawRoundRect(rect, density * 4f, density * 4f, selectionBorderPaint)

        val handleW = density * 12f
        val handleH = (h - padY * 2f) + density * 4f
        val handleTop = padY - density * 2f

        rect.set(startX - handleW * 0.5f, handleTop, startX + handleW * 0.5f, handleTop + handleH)
        canvas.drawRoundRect(rect, handleW * 0.5f, handleW * 0.5f, handlePaint)
        canvas.drawLine(startX, h * 0.36f, startX, h * 0.64f, handleGripPaint)

        rect.set(endX - handleW * 0.5f, handleTop, endX + handleW * 0.5f, handleTop + handleH)
        canvas.drawRoundRect(rect, handleW * 0.5f, handleW * 0.5f, handlePaint)
        canvas.drawLine(endX, h * 0.36f, endX, h * 0.64f, handleGripPaint)

        val headX = padX + trackW * (playheadSeconds / dur).coerceIn(0f, 1f)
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
        val padX = density * 14f
        val trackW = (width.toFloat() - padX * 2f).coerceAtLeast(1f)
        val dur = totalSeconds.coerceAtLeast(1).toFloat()
        val startX = padX + trackW * (startSecond / dur)
        val endX = padX + trackW * (endSecond / dur)
        val hitSlop = density * 24f

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val dStart = kotlin.math.abs(event.x - startX)
                val dEnd = kotlin.math.abs(event.x - endX)
                dragTarget = when {
                    dStart <= hitSlop && dStart <= dEnd -> DragTarget.START_HANDLE
                    dEnd <= hitSlop -> DragTarget.END_HANDLE
                    else -> DragTarget.PLAYHEAD
                }
                handleMove(event.x, padX, trackW)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                handleMove(event.x, padX, trackW)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handleMove(event.x, padX, trackW)
                dragTarget = DragTarget.NONE
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun handleMove(rawX: Float, padX: Float, trackW: Float) {
        val dur = totalSeconds.toFloat()
        val minSpan = minOf(0.5f, dur)
        val frac = ((rawX - padX) / trackW).coerceIn(0f, 1f)
        val secFloat = snapTenth(frac * dur)
        when (dragTarget) {
            DragTarget.START_HANDLE -> {
                val nextStart = secFloat.coerceIn(0f, (endSecond - minSpan).coerceAtLeast(0f))
                if (kotlin.math.abs(nextStart - startSecond) >= 0.05f) {
                    startSecond = nextStart
                    playheadSeconds = nextStart
                    onTrimChanged?.invoke(startSecond, endSecond, -1)
                }
            }
            DragTarget.END_HANDLE -> {
                val nextEnd = secFloat.coerceIn((startSecond + minSpan).coerceAtMost(dur), dur)
                if (kotlin.math.abs(nextEnd - endSecond) >= 0.05f) {
                    endSecond = nextEnd
                    playheadSeconds = nextEnd
                    onTrimChanged?.invoke(startSecond, endSecond, 1)
                }
            }
            DragTarget.PLAYHEAD -> {
                playheadSeconds = secFloat.coerceIn(startSecond, endSecond)
                onPlayheadScrub?.invoke(playheadSeconds)
            }
            DragTarget.NONE -> Unit
        }
    }
}

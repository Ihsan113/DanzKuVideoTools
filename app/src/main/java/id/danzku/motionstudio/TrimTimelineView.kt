package id.danzku.motionstudio

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * CapCut-style draggable filmstrip trim range bar with left/right handles and playhead.
 */
class TrimTimelineView(context: Context) : View(context) {
    var totalSeconds: Int = 10
        set(value) {
            field = value.coerceIn(1, 30)
            startSecond = startSecond.coerceIn(0, (field - 1).coerceAtLeast(0))
            endSecond = endSecond.coerceIn((startSecond + 1).coerceAtMost(field), field)
            invalidate()
        }

    var startSecond: Int = 0
        set(value) {
            field = value.coerceIn(0, (totalSeconds - 1).coerceAtLeast(0))
            if (endSecond <= field) endSecond = (field + 1).coerceAtMost(totalSeconds)
            invalidate()
        }

    var endSecond: Int = 10
        set(value) {
            field = value.coerceIn((startSecond + 1).coerceAtMost(totalSeconds), totalSeconds)
            invalidate()
        }

    var playheadSeconds: Float = 0f
        set(value) {
            field = value.coerceIn(0f, totalSeconds.toFloat())
            invalidate()
        }

    var onTrimChanged: ((startSec: Int, endSec: Int, activeEdge: Int) -> Unit)? = null
    var onPlayheadScrub: ((timeSec: Float) -> Unit)? = null

    private enum class DragTarget { NONE, START_HANDLE, END_HANDLE, PLAYHEAD }
    private var dragTarget = DragTarget.NONE
    private val density = context.resources.displayMetrics.density

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(18, 22, 32) }
    private val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(34, 42, 60) }
    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(175, 6, 8, 12) }
    private val selectedFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(36, 45, 212, 191) }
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

        // Filmstrip cells across full track
        val cellCount = 14
        val gap = density * 2.5f
        val innerPad = density * 3f
        val cellW = ((trackW - innerPad * 2f - gap * (cellCount - 1)) / cellCount).coerceAtLeast(4f)
        for (i in 0 until cellCount) {
            val cx = padX + innerPad + i * (cellW + gap)
            cellRect.set(cx, padY + innerPad, cx + cellW, h - padY - innerPad)
            canvas.drawRoundRect(cellRect, density * 3.5f, density * 3.5f, cellPaint)
        }

        val dur = totalSeconds.coerceAtLeast(1).toFloat()
        val startX = padX + trackW * (startSecond / dur).coerceIn(0f, 1f)
        val endX = padX + trackW * (endSecond / dur).coerceIn(0f, 1f)

        // Dim regions outside [startX, endX]
        if (startX > padX) {
            cellRect.set(padX, padY, startX, h - padY)
            canvas.drawRoundRect(cellRect, radius, radius, dimPaint)
        }
        if (endX < w - padX) {
            cellRect.set(endX, padY, w - padX, h - padY)
            canvas.drawRoundRect(cellRect, radius, radius, dimPaint)
        }

        // Selected region tint + border
        rect.set(startX, padY, endX, h - padY)
        canvas.drawRect(rect, selectedFillPaint)
        canvas.drawRoundRect(rect, density * 4f, density * 4f, selectionBorderPaint)

        // Left & Right draggable handles (pill bars + dot/grip)
        val handleW = density * 12f
        val handleH = (h - padY * 2f) + density * 4f
        val handleTop = padY - density * 2f

        rect.set(startX - handleW * 0.5f, handleTop, startX + handleW * 0.5f, handleTop + handleH)
        canvas.drawRoundRect(rect, handleW * 0.5f, handleW * 0.5f, handlePaint)
        canvas.drawLine(startX, h * 0.36f, startX, h * 0.64f, handleGripPaint)

        rect.set(endX - handleW * 0.5f, handleTop, endX + handleW * 0.5f, handleTop + handleH)
        canvas.drawRoundRect(rect, handleW * 0.5f, handleW * 0.5f, handlePaint)
        canvas.drawLine(endX, h * 0.36f, endX, h * 0.64f, handleGripPaint)

        // White playhead
        val headX = padX + trackW * (playheadSeconds / dur).coerceIn(0f, 1f)
        canvas.drawLine(headX, padY * 0.35f, headX, h - padY * 0.35f, playheadPaint)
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
        val frac = ((rawX - padX) / trackW).coerceIn(0f, 1f)
        val secFloat = frac * totalSeconds
        val secInt = kotlin.math.round(secFloat).toInt()
        when (dragTarget) {
            DragTarget.START_HANDLE -> {
                val nextStart = secInt.coerceIn(0, (endSecond - 1).coerceAtLeast(0))
                if (nextStart != startSecond) {
                    startSecond = nextStart
                    playheadSeconds = nextStart.toFloat()
                    onTrimChanged?.invoke(startSecond, endSecond, -1)
                }
            }
            DragTarget.END_HANDLE -> {
                val nextEnd = secInt.coerceIn((startSecond + 1).coerceAtMost(totalSeconds), totalSeconds)
                if (nextEnd != endSecond) {
                    endSecond = nextEnd
                    playheadSeconds = nextEnd.toFloat()
                    onTrimChanged?.invoke(startSecond, endSecond, 1)
                }
            }
            DragTarget.PLAYHEAD -> {
                playheadSeconds = secFloat.coerceIn(startSecond.toFloat(), endSecond.toFloat())
                onPlayheadScrub?.invoke(playheadSeconds)
            }
            DragTarget.NONE -> Unit
        }
    }
}

package id.danzku.motionstudio

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

class SafeZoneOverlayView(context: Context) : View(context) {
    enum class Mode(val label: String) {
        OFF("Off"),
        GRID("Grid + Center"),
        REELS("Safe 9:16"),
        TITLE("Safe 16:9")
    }

    var mode: Mode = Mode.OFF
        set(value) {
            field = value
            visibility = if (value == Mode.OFF) GONE else VISIBLE
            invalidate()
        }

    private val density = context.resources.displayMetrics.density

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(76, 255, 255, 255)
        strokeWidth = density * 1f
        style = Paint.Style.STROKE
    }

    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(120, 96, 165, 250)
        strokeWidth = density * 1.1f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(density * 5f, density * 4f), 0f)
    }

    private val safePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(165, 59, 130, 246)
        strokeWidth = density * 1.4f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(density * 7f, density * 5f), 0f)
    }

    private val dangerZonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(46, 239, 68, 68)
        style = Paint.Style.FILL
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(210, 147, 197, 253)
        textSize = density * 9.5f
        isFakeBoldText = true
    }

    private val rect = RectF()

    init {
        isClickable = false
        isFocusable = false
        visibility = GONE
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (mode == Mode.OFF || width <= 0 || height <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()

        when (mode) {
            Mode.OFF -> return
            Mode.GRID -> {
                // Rule of thirds
                canvas.drawLine(w / 3f, 0f, w / 3f, h, gridPaint)
                canvas.drawLine(w * 2f / 3f, 0f, w * 2f / 3f, h, gridPaint)
                canvas.drawLine(0f, h / 3f, w, h / 3f, gridPaint)
                canvas.drawLine(0f, h * 2f / 3f, w, h * 2f / 3f, gridPaint)
                // Center crosshair
                canvas.drawLine(w / 2f, 0f, w / 2f, h, centerPaint)
                canvas.drawLine(0f, h / 2f, w, h / 2f, centerPaint)
            }
            Mode.REELS -> {
                // TikTok / Reels safe margins: top 14%, bottom 22%, right 14%, left 6%
                val topM = h * 0.14f
                val bottomM = h * 0.22f
                val leftM = w * 0.06f
                val rightM = w * 0.14f
                canvas.drawRect(0f, 0f, w, topM, dangerZonePaint)
                canvas.drawRect(0f, h - bottomM, w, h, dangerZonePaint)
                canvas.drawRect(w - rightM, topM, w, h - bottomM, dangerZonePaint)
                rect.set(leftM, topM, w - rightM, h - bottomM)
                canvas.drawRoundRect(rect, density * 6f, density * 6f, safePaint)
                canvas.drawText("SAFE AREA (REELS / TIKTOK)", leftM + density * 6f, topM + density * 14f, labelPaint)
            }
            Mode.TITLE -> {
                // Broadcast 16:9 Title Safe (10% margin) & Action Safe (5% margin)
                rect.set(w * 0.05f, h * 0.05f, w * 0.95f, h * 0.95f)
                canvas.drawRect(rect, gridPaint)
                rect.set(w * 0.10f, h * 0.10f, w * 0.90f, h * 0.90f)
                canvas.drawRect(rect, safePaint)
                canvas.drawLine(w / 2f, 0f, w / 2f, h, centerPaint)
                canvas.drawLine(0f, h / 2f, w, h / 2f, centerPaint)
                canvas.drawText("TITLE SAFE 90%", rect.left + density * 6f, rect.top + density * 14f, labelPaint)
            }
        }
    }
}

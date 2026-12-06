package id.danzku.motionstudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import java.util.concurrent.atomic.AtomicInteger

/**
 * Generates lightweight offscreen WebView thumbnails (CapCut-style filmstrip)
 * matched to the current project aspect ratio, duration, and background mode.
 */
class FilmstripThumbnailGenerator(
    private val context: Context,
    private val hostContainer: ViewGroup
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val generationCounter = AtomicInteger(0)
    private var pendingRunnable: Runnable? = null
    private var activeWebView: WebView? = null
    private var activeStepRunnable: Runnable? = null

    fun cancel() {
        generationCounter.incrementAndGet()
        pendingRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingRunnable = null
        activeStepRunnable?.let { mainHandler.removeCallbacks(it) }
        activeStepRunnable = null
        cleanupWebView()
    }

    fun schedule(
        html: String,
        aspectRatio: Double,
        durationSeconds: Int,
        transparent: Boolean,
        frameCount: Int = 8,
        delayMs: Long = 320L,
        onComplete: (List<Bitmap>) -> Unit
    ) {
        pendingRunnable?.let { mainHandler.removeCallbacks(it) }
        if (html.isBlank()) {
            cancel()
            onComplete(emptyList())
            return
        }
        val token = generationCounter.incrementAndGet()
        val task = Runnable {
            if (token != generationCounter.get()) return@Runnable
            startCapture(token, html, aspectRatio, durationSeconds, transparent, frameCount, onComplete)
        }
        pendingRunnable = task
        mainHandler.postDelayed(task, delayMs)
    }

    private fun cleanupWebView() {
        val wv = activeWebView ?: return
        activeWebView = null
        try {
            wv.stopLoading()
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.destroy()
        } catch (_: Throwable) { }
    }

    private fun startCapture(
        token: Int,
        html: String,
        aspectRatio: Double,
        durationSeconds: Int,
        transparent: Boolean,
        frameCount: Int,
        onComplete: (List<Bitmap>) -> Unit
    ) {
        activeStepRunnable?.let { mainHandler.removeCallbacks(it) }
        activeStepRunnable = null
        cleanupWebView()

        val safeAspect = aspectRatio.coerceIn(0.35, 3.0)
        val thumbW: Int
        val thumbH: Int
        if (safeAspect >= 1.0) {
            thumbW = 160
            thumbH = (160.0 / safeAspect).toInt().coerceIn(54, 160)
        } else {
            thumbH = 160
            thumbW = (160.0 * safeAspect).toInt().coerceIn(54, 160)
        }

        val wv = try {
            WebView(context).apply {
                alpha = 0.01f
                isClickable = false
                isFocusable = false
                setBackgroundColor(if (transparent) Color.TRANSPARENT else Color.rgb(10, 12, 18))
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.loadsImagesAutomatically = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = false
            }
        } catch (_: Throwable) {
            return
        }

        activeWebView = wv
        val lp = FrameLayout.LayoutParams(thumbW, thumbH)
        hostContainer.addView(wv, 0, lp)
        wv.visibility = View.INVISIBLE

        val results = ArrayList<Bitmap>(frameCount)
        val totalDur = durationSeconds.coerceIn(1, 30).toDouble()

        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                if (token != generationCounter.get()) {
                    cleanupWebView()
                    return
                }
                fun captureAt(index: Int) {
                    if (token != generationCounter.get() || activeWebView !== wv) {
                        cleanupWebView()
                        return
                    }
                    if (index >= frameCount) {
                        cleanupWebView()
                        onComplete(results)
                        return
                    }
                    val t = if (frameCount <= 1) 0.0 else (index.toDouble() / frameCount.toDouble()) * totalDur
                    val js = "(function(){try{window.__DANZKU_RENDER_TIME__=$t;window.__DANZKU_PREVIEW_PLAYING__=false;if(typeof window.renderAt==='function'){window.renderAt($t);}window.dispatchEvent(new CustomEvent('danzku:frame',{detail:{time:$t}}));}catch(e){}})();"
                    wv.evaluateJavascript(js) {
                        val drawStep = Runnable {
                            if (token != generationCounter.get() || activeWebView !== wv) {
                                cleanupWebView()
                                return@Runnable
                            }
                            try {
                                val bmp = Bitmap.createBitmap(thumbW, thumbH, Bitmap.Config.ARGB_8888)
                                val c = Canvas(bmp)
                                if (!transparent) {
                                    c.drawColor(Color.rgb(10, 12, 18))
                                }
                                wv.draw(c)
                                results.add(bmp)
                            } catch (_: Throwable) { }
                            captureAt(index + 1)
                        }
                        activeStepRunnable = drawStep
                        mainHandler.postDelayed(drawStep, 65L)
                    }
                }
                val startStep = Runnable { captureAt(0) }
                activeStepRunnable = startStep
                mainHandler.postDelayed(startStep, 80L)
            }
        }

        wv.loadDataWithBaseURL("https://appassets.androidplatform.net/", html, "text/html", "UTF-8", null)
    }

    fun release() {
        cancel()
    }
}

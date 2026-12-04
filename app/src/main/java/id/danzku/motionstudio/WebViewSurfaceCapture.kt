package id.danzku.motionstudio

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

internal data class SurfaceCaptureMetrics(
    val jsApplyMs: Double,
    val visualCommitMs: Double,
    val surfaceWaitMs: Double,
    val totalMs: Double,
    val surfaceBufferUpdated: Boolean,
    val surfaceSerialAfterCapture: Long
)

/**
 * Captures WebView output through a hardware-accelerated Presentation on a
 * private VirtualDisplay backed by the encoder's EGL SurfaceTexture.
 *
 * This avoids WebView.draw(Canvas(Bitmap)) and keeps Chromium's compositor
 * output as a GPU texture for the MediaCodec Surface pipeline.
 */
internal class WebViewSurfaceCapture(
    private val context: Context,
    private val outputSurface: android.view.Surface,
    private val width: Int,
    private val height: Int,
    private val currentFrameSerial: () -> Long,
    private val awaitFrameAfter: (Long, Long) -> Boolean
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val requestIds = AtomicLong(0L)
    private val pending = AtomicReference<PendingFrame?>(null)
    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var webView: WebView? = null

    private data class PendingFrame(
        val id: Long,
        val startedAtNs: Long = System.nanoTime(),
        val visualReadyLatch: CountDownLatch = CountDownLatch(1),
        val error: AtomicReference<Throwable?> = AtomicReference(null),
        var jsReadyAtNs: Long = 0L,
        var visualReadyAtNs: Long = 0L,
        var surfaceSerialBeforeRequest: Long = -1L,
        var surfaceReadyAtNs: Long = 0L,
        var surfaceBufferUpdated: Boolean = false,
        var surfaceSerialAfterCapture: Long = -1L
    ) {
        fun metrics(): SurfaceCaptureMetrics {
            val js = jsReadyAtNs.takeIf { it > 0L } ?: startedAtNs
            val visual = visualReadyAtNs.takeIf { it > 0L } ?: js
            val surface = surfaceReadyAtNs.takeIf { it > 0L } ?: visual
            return SurfaceCaptureMetrics(
                ((js - startedAtNs).coerceAtLeast(0L)) / 1_000_000.0,
                ((visual - js).coerceAtLeast(0L)) / 1_000_000.0,
                ((surface - visual).coerceAtLeast(0L)) / 1_000_000.0,
                ((surface - startedAtNs).coerceAtLeast(0L)) / 1_000_000.0,
                surfaceBufferUpdated,
                surfaceSerialAfterCapture
            )
        }
    }

    private val bridge = RenderBridge { requestId, error ->
        mainHandler.post { onFrameReady(requestId, error) }
    }

    init {
        require(width > 0 && height > 0) { "Ukuran GPU WebView tidak valid" }
        require(outputSurface.isValid) { "Surface GPU untuk WebView tidak valid" }
        var exportPresentation: Presentation? = null
        var exportWebView: WebView? = null
        var exportDisplayName: String? = null
        try {
            // Only create/configure Android Window and View objects on the main thread.
            // Do not wait for attachment inside this block: attachment/layout callbacks
            // also need the main thread to run.
            runOnMainBlocking("Membuat GPU WebView VirtualDisplay") {
                val manager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
                val densityDpi = context.resources.displayMetrics.densityDpi.coerceAtLeast(1)
                val display = manager.createVirtualDisplay(
                    "DanzKu-WebView-Export",
                    width,
                    height,
                    densityDpi,
                    outputSurface,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
                ) ?: throw IllegalStateException("Android tidak dapat membuat VirtualDisplay untuk ekspor GPU")
                virtualDisplay = display
                exportDisplayName = display.display.name

                val activePresentation = Presentation(context, display.display)
                exportPresentation = activePresentation
                presentation = activePresentation
                activePresentation.requestWindowFeature(Window.FEATURE_NO_TITLE)
                val exportWindow = activePresentation.window
                    ?: throw IllegalStateException("Window GPU WebView tidak tersedia")
                // Request GPU acceleration on this secondary-display Window before
                // attaching the WebView content.
                exportWindow.setFlags(
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                )
                exportWindow.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                exportWindow.setDimAmount(0f)
                exportWindow.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)

                val activeWebView = WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    setBackgroundColor(Color.TRANSPARENT)
                    addJavascriptInterface(bridge, BRIDGE_NAME)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                exportWebView = activeWebView
                webView = activeWebView
                activePresentation.setContentView(
                    activeWebView,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }

            // This method must run on the render worker, not inside runOnMainBlocking().
            // It posts show() to the main thread, then waits off-main for real attach/layout callbacks.
            PresentationWebViewLifecycle.showAndAwaitHardwareAcceleration(
                presentation = requireNotNull(exportPresentation) {
                    "Presentation GPU WebView tidak berhasil dibuat"
                },
                webView = requireNotNull(exportWebView) {
                    "WebView GPU tidak berhasil dibuat"
                },
                width = width,
                height = height,
                operation = "GPU WebView export",
                displayName = requireNotNull(exportDisplayName)
            )
        } catch (error: Throwable) {
            release()
            throw error
        }
    }

    fun loadHtml(html: String, timeoutSeconds: Long = 30L) {
        val pageLoaded = CountDownLatch(1)
        runOnMainBlocking("Memuat HTML pada GPU WebView") {
            val view = webView ?: throw IllegalStateException("GPU WebView belum dibuat")
            view.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    pageLoaded.countDown()
                }
            }
            view.loadDataWithBaseURL(
                "https://appassets.androidplatform.net/",
                html,
                "text/html",
                "UTF-8",
                null
            )
        }
        if (!pageLoaded.await(timeoutSeconds, TimeUnit.SECONDS)) {
            throw IllegalStateException("HTML GPU WebView tidak selesai dimuat dalam $timeoutSeconds detik")
        }

        val visualStateReady = CountDownLatch(1)
        runOnMainBlocking("Menunggu komposisi awal GPU WebView") {
            val view = webView ?: throw IllegalStateException("GPU WebView sudah dilepas")
            view.postVisualStateCallback(
                requestIds.incrementAndGet(),
                object : WebView.VisualStateCallback() {
                    override fun onComplete(requestId: Long) {
                        try {
                            // The visual-state barrier marks DOM readiness for the next draw.
                            // Invalidate both levels so the first HTML buffer reaches the
                            // VirtualDisplay Surface before the hardware render loop starts.
                            view.invalidate()
                            presentation?.window?.decorView?.invalidate()
                            view.postInvalidateOnAnimation()
                        } finally {
                            visualStateReady.countDown()
                        }
                    }
                }
            )
        }
        if (!visualStateReady.await(10L, TimeUnit.SECONDS)) {
            throw IllegalStateException("Komposisi awal GPU WebView tidak selesai")
        }
    }

    /**
     * Applies one absolute animation timestamp and waits for Chromium's visual
     * state commit. A newer VirtualDisplay buffer is awaited only briefly:
     * unchanged frames reuse the last acquired SurfaceTexture image.
     */
    fun captureFrame(
        timeSeconds: Double,
        timeoutSeconds: Long = 20L,
        frameWaitTimeoutMs: Long = 120L
    ): SurfaceCaptureMetrics {
        require(timeSeconds.isFinite() && timeSeconds >= 0.0) { "Waktu frame tidak valid" }
        val frame = PendingFrame(requestIds.incrementAndGet())
        check(pending.compareAndSet(null, frame)) { "GPU WebView masih menyiapkan frame sebelumnya" }

        val timeLiteral = java.lang.Double.toString(timeSeconds)
        val script = """
            (function(t, id) {
              try {
                window.__DANZKU_EXPORT_CAPTURE__ = true;
                if (typeof window.pauseDanzkuPreview === 'function') {
                  window.pauseDanzkuPreview();
                }
                window.__DANZKU_RENDER_TIME__ = t;
                if (document.getAnimations) {
                  document.getAnimations({subtree:true}).forEach(function(animation) {
                    animation.pause();
                    animation.currentTime = t * 1000;
                  });
                }
                var originalRenderAt = typeof window.renderAt === 'function' ? window.renderAt : null;
                var renderAtCalled = false;
                var renderAtError = null;
                if (originalRenderAt) {
                  window.renderAt = function(frameTime) {
                    renderAtCalled = true;
                    try {
                      return originalRenderAt.call(window, frameTime);
                    } catch (renderError) {
                      renderAtError = renderError;
                      throw renderError;
                    }
                  };
                }
                try {
                  window.dispatchEvent(new CustomEvent('danzku:frame', {
                    detail: {time: t}
                  }));
                  if (originalRenderAt && !renderAtCalled) {
                    originalRenderAt.call(window, t);
                  }
                  if (renderAtError) throw renderAtError;
                } finally {
                  if (originalRenderAt) window.renderAt = originalRenderAt;
                }
                window.__DANZKU_NATIVE_RENDER__.onFrameReady(id, null);
              } catch (error) {
                var message = error && (error.stack || error.message) ? (error.stack || error.message) : String(error);
                window.__DANZKU_NATIVE_RENDER__.onFrameReady(id, message);
              }
            })($timeLiteral, ${frame.id});
        """.trimIndent()

        mainHandler.post {
            if (pending.get() === frame) {
                try {
                    val view = webView ?: throw IllegalStateException("GPU WebView sudah dilepas")
                    // Snapshot before mutating the page. A VirtualDisplay buffer may arrive
                    // before VisualStateCallback.onComplete(); sampling in that callback can
                    // skip the valid frame and wait forever for an unnecessary second buffer.
                    frame.surfaceSerialBeforeRequest = currentFrameSerial()
                    view.evaluateJavascript(script, null)
                } catch (error: Throwable) {
                    finish(frame, IllegalStateException("Gagal mengatur waktu animasi GPU WebView", error))
                }
            }
        }

        try {
            if (!frame.visualReadyLatch.await(timeoutSeconds, TimeUnit.SECONDS)) {
                throw IllegalStateException("Timeout menunggu visual state GPU WebView pada " + timeSeconds + "s")
            }
            frame.error.get()?.let { throw it }
            if (frame.surfaceSerialBeforeRequest < 0L) {
                throw IllegalStateException("Nomor frame SurfaceTexture sebelum render tidak tersedia")
            }
            // A VirtualDisplay may emit no new buffer when the requested visual is
            // identical to the previous one. Wait briefly for changed content, then
            // let EGL reuse its last acquired texture instead of stalling the export.
            val frameArrived = awaitFrameAfter(
                frame.surfaceSerialBeforeRequest,
                frameWaitTimeoutMs
            )
            frame.surfaceSerialAfterCapture = currentFrameSerial()
            frame.surfaceBufferUpdated =
                frameArrived || frame.surfaceSerialAfterCapture > frame.surfaceSerialBeforeRequest
            frame.surfaceReadyAtNs = System.nanoTime()
            return frame.metrics()
        } finally {
            pending.compareAndSet(frame, null)
        }
    }

    fun release() {
        try {
            runOnMainBlocking("Melepas GPU WebView VirtualDisplay") {
                val view = webView
                if (view != null) {
                    try {
                        view.evaluateJavascript(
                            "(function(){window.__DANZKU_EXPORT_CAPTURE__=false;if(typeof window.resumeDanzkuPreview==='function'){window.resumeDanzkuPreview();}})();",
                            null
                        )
                    } catch (_: Throwable) { }
                    try { view.stopLoading() } catch (_: Throwable) { }
                    try { view.removeJavascriptInterface(BRIDGE_NAME) } catch (_: Throwable) { }
                    try { (view.parent as? ViewGroup)?.removeView(view) } catch (_: Throwable) { }
                    try { view.destroy() } catch (_: Throwable) { }
                    webView = null
                }
                try { presentation?.dismiss() } catch (_: Throwable) { }
                presentation = null
                try { virtualDisplay?.release() } catch (_: Throwable) { }
                virtualDisplay = null
            }
        } catch (_: Throwable) {
            // Cleanup must not mask the original render failure.
        }
    }

    private fun onFrameReady(requestId: Long, message: String?) {
        val frame = pending.get() ?: return
        if (frame.id != requestId) return

        frame.jsReadyAtNs = System.nanoTime()
        if (!message.isNullOrBlank()) {
            finish(frame, IllegalStateException("JavaScript GPU render gagal: " + message.take(500)))
            return
        }

        try {
            val view = webView ?: throw IllegalStateException("GPU WebView sudah dilepas")
            view.postVisualStateCallback(requestId, object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) {
                    if (pending.get() !== frame) return
                    frame.visualReadyAtNs = System.nanoTime()

                    // The buffer may already have arrived while Chromium committed the
                    // requested visual state. Only request another draw when no buffer
                    // newer than the pre-JavaScript baseline has reached SurfaceTexture.
                    if (currentFrameSerial() <= frame.surfaceSerialBeforeRequest) {
                        try {
                            // Invalidate the child and Presentation root to schedule a real
                            // ViewRoot traversal; align the next draw to the display vsync.
                            view.invalidate()
                            presentation?.window?.decorView?.invalidate()
                            view.postInvalidateOnAnimation()
                        } catch (invalidateError: Throwable) {
                            finish(
                                frame,
                                IllegalStateException("Gagal menjadwalkan redraw GPU WebView", invalidateError)
                            )
                            return
                        }
                    }
                    frame.visualReadyLatch.countDown()
                }
            })
        } catch (error: Throwable) {
            finish(frame, IllegalStateException("GPU WebView gagal menyelesaikan visual state", error))
        }
    }

    private fun finish(frame: PendingFrame, error: Throwable?) {
        if (pending.compareAndSet(frame, null)) {
            frame.error.set(error)
            frame.visualReadyLatch.countDown()
        }
    }

    private fun runOnMainBlocking(operation: String, action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
            return
        }
        val latch = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>(null)
        mainHandler.post {
            try {
                action()
            } catch (error: Throwable) {
                failure.set(error)
            } finally {
                latch.countDown()
            }
        }
        if (!latch.await(15L, TimeUnit.SECONDS)) {
            throw IllegalStateException("Timeout: " + operation)
        }
        failure.get()?.let { throw IllegalStateException(operation + " gagal", it) }
    }

    private class RenderBridge(
        private val onReady: (Long, String?) -> Unit
    ) {
        @JavascriptInterface
        fun onFrameReady(requestId: Long, error: String?) {
            onReady(requestId, error)
        }
    }

    private companion object {
        const val BRIDGE_NAME = "__DANZKU_NATIVE_RENDER__"
    }
}

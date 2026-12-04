package id.danzku.motionstudio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Deterministic HTML-to-frame capture.
 *
 * Each requested timestamp is applied on the WebView thread. The page then
 * acknowledges the frame, and Android waits for the WebView visual state to
 * be committed before drawing it into the reusable output bitmap.
 */
internal data class FrameCaptureMetrics(
    val jsApplyMs: Double,
    val visualCommitMs: Double,
    val bitmapDrawMs: Double,
    val totalMs: Double
)

internal object HtmlFrameSyncScript {
    fun buildApplyTimeScript(timeSeconds: Double, requestId: Long): String {
        val timeLiteral = java.lang.Double.toString(timeSeconds)
        return """
            (function(t, id) {
              try {
                window.__DANZKU_EXPORT_CAPTURE__ = true;
                if (typeof window.pauseDanzkuPreview === 'function') {
                  window.pauseDanzkuPreview();
                }
                window.__DANZKU_RENDER_TIME__ = t;
                var cssAnimations = document.getAnimations
                  ? document.getAnimations({subtree:true}) : [];
                var hasRenderAt = typeof window.renderAt === 'function';
                var hasFrameListeners = (window.__DANZKU_FRAME_LISTENER_COUNT__ || 0) > 0;
                if (!window.__DANZKU_CLOCK_PATCHED__) {
                  window.__DANZKU_CLOCK_PATCHED__ = true;
                  var nativePerfNow = (window.performance && window.performance.now)
                    ? window.performance.now.bind(window.performance) : function() { return 0; };
                  var nativeDateNow = Date.now.bind(Date);
                  var nativeRaf = typeof window.requestAnimationFrame === 'function'
                    ? window.requestAnimationFrame.bind(window) : null;
                  var nativeCancelRaf = typeof window.cancelAnimationFrame === 'function'
                    ? window.cancelAnimationFrame.bind(window) : function() {};
                  var baseEpoch = nativeDateNow();
                  var nextRafId = 1;
                  window.__DANZKU_RAF_QUEUE__ = [];
                  if (window.performance) {
                    try {
                      Object.defineProperty(window.performance, 'now', {
                        configurable: true,
                        value: function() {
                          return window.__DANZKU_EXPORT_CAPTURE__
                            ? ((window.__DANZKU_RENDER_TIME__ || 0) * 1000.0)
                            : nativePerfNow();
                        }
                      });
                    } catch (e) {}
                  }
                  Date.now = function() {
                    return window.__DANZKU_EXPORT_CAPTURE__
                      ? (baseEpoch + Math.round((window.__DANZKU_RENDER_TIME__ || 0) * 1000.0))
                      : nativeDateNow();
                  };
                  if (nativeRaf) {
                    window.requestAnimationFrame = function(cb) {
                      if (!window.__DANZKU_EXPORT_CAPTURE__) return nativeRaf(cb);
                      var id = nextRafId++;
                      window.__DANZKU_RAF_QUEUE__.push({ id: id, cb: cb, cancelled: false });
                      return id;
                    };
                    window.cancelAnimationFrame = function(id) {
                      if (!window.__DANZKU_EXPORT_CAPTURE__) return nativeCancelRaf(id);
                      var q = window.__DANZKU_RAF_QUEUE__ || [];
                      for (var i = 0; i < q.length; i++) {
                        if (q[i].id === id) { q[i].cancelled = true; break; }
                      }
                    };
                  }
                }
                cssAnimations.forEach(function(animation) {
                  animation.pause();
                  animation.currentTime = t * 1000;
                });
                var originalRenderAt = hasRenderAt ? window.renderAt : null;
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
                    renderAtCalled = true;
                    originalRenderAt.call(window, t);
                  }
                  if (renderAtError) throw renderAtError;
                  var rafQueue = window.__DANZKU_RAF_QUEUE__;
                  if (rafQueue && rafQueue.length > 0) {
                    window.__DANZKU_RAF_QUEUE__ = [];
                    var tsMs = t * 1000.0;
                    for (var qi = 0; qi < rafQueue.length; qi++) {
                      var entry = rafQueue[qi];
                      if (!entry.cancelled) {
                        try { entry.cb(tsMs); } catch (rafErr) {}
                      }
                    }
                  }
                  if (document.documentElement) {
                    void document.documentElement.offsetHeight;
                  }
                } finally {
                  if (originalRenderAt) window.renderAt = originalRenderAt;
                }
                window.__DANZKU_NATIVE_RENDER__.onFrameReady(
                  id, null, hasRenderAt, renderAtCalled, cssAnimations.length, hasFrameListeners
                );
              } catch (error) {
                var message = error && (error.stack || error.message)
                  ? (error.stack || error.message) : String(error);
                window.__DANZKU_NATIVE_RENDER__.onFrameReady(id, message, false, false, 0, false);
              }
            })($timeLiteral, $requestId);
        """.trimIndent()
    }

    fun buildResumePreviewScript(): String =
        "(function(){window.__DANZKU_EXPORT_CAPTURE__=false;if(typeof window.resumeDanzkuPreview==='function'){window.resumeDanzkuPreview();}})();"
}

internal class WebViewFrameCapture(private val webView: WebView) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val requestIds = AtomicLong(0L)
    private val pending = AtomicReference<PendingFrame?>(null)
    @Volatile
    private var targetWidth = 0
    @Volatile
    private var targetHeight = 0

    private data class PendingFrame(
        val id: Long,
        val bitmap: Bitmap,
        val latch: CountDownLatch = CountDownLatch(1),
        val error: AtomicReference<Throwable?> = AtomicReference(null),
        val startedAtNs: Long = System.nanoTime(),
        var jsReadyAtNs: Long = 0L,
        var visualReadyAtNs: Long = 0L,
        var drawCompletedAtNs: Long = 0L
    ) {
        fun metrics(): FrameCaptureMetrics {
            val js = jsReadyAtNs.takeIf { it > 0L } ?: startedAtNs
            val visual = visualReadyAtNs.takeIf { it > 0L } ?: js
            val drawn = drawCompletedAtNs.takeIf { it > 0L } ?: visual
            return FrameCaptureMetrics(
                ((js - startedAtNs).coerceAtLeast(0L)) / 1_000_000.0,
                ((visual - js).coerceAtLeast(0L)) / 1_000_000.0,
                ((drawn - visual).coerceAtLeast(0L)) / 1_000_000.0,
                ((drawn - startedAtNs).coerceAtLeast(0L)) / 1_000_000.0
            )
        }
    }

    private val bridge = RenderBridge { requestId, error, _, _, _, _ ->
        mainHandler.post { onFrameReady(requestId, error) }
    }

    init {
        runOnMainBlocking("Memasang jembatan render HTML") {
            webView.addJavascriptInterface(bridge, BRIDGE_NAME)
        }
    }

    fun loadHtml(html: String, timeoutSeconds: Long = 30L) {
        val pageLoaded = CountDownLatch(1)
        runOnMainBlocking("Memuat HTML") {
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    pageLoaded.countDown()
                }
            }
            webView.loadDataWithBaseURL(
                "https://appassets.androidplatform.net/",
                html,
                "text/html",
                "UTF-8",
                null
            )
        }
        if (!pageLoaded.await(timeoutSeconds, TimeUnit.SECONDS)) {
            throw IllegalStateException("HTML tidak selesai dimuat dalam $timeoutSeconds detik")
        }

        val visualStateReady = CountDownLatch(1)
        runOnMainBlocking("Menunggu komposisi awal HTML") {
            webView.postVisualStateCallback(requestIds.incrementAndGet(),
                object : WebView.VisualStateCallback() {
                    override fun onComplete(requestId: Long) {
                        visualStateReady.countDown()
                    }
                })
        }
        if (!visualStateReady.await(10L, TimeUnit.SECONDS)) {
            throw IllegalStateException("Komposisi awal WebView tidak selesai")
        }
    }

    fun resize(width: Int, height: Int): Pair<Int, Int> {
        require(width > 0 && height > 0) { "Ukuran WebView tidak valid" }
        targetWidth = width
        targetHeight = height
        val oldSize = AtomicReference<Pair<Int, Int>?>(null)
        runOnMainBlocking("Mengatur ukuran kanvas HTML") {
            oldSize.set(webView.width.coerceAtLeast(1) to webView.height.coerceAtLeast(1))
            applyWebViewSize(width, height)
        }
        return oldSize.get() ?: throw IllegalStateException("Ukuran WebView sebelumnya tidak tersedia")
    }

    fun restoreSize(width: Int, height: Int) {
        targetWidth = 0
        targetHeight = 0
        if (width <= 0 || height <= 0) return
        runOnMainBlocking("Memulihkan ukuran pratinjau") {
            applyWebViewSize(width, height)
        }
    }

    /**
     * Applies an absolute animation time and captures only after the
     * corresponding WebView visual state has been committed.
     */
    fun captureFrame(timeSeconds: Double, bitmap: Bitmap, timeoutSeconds: Long = 20L): FrameCaptureMetrics {
        require(timeSeconds.isFinite() && timeSeconds >= 0.0) { "Waktu frame tidak valid" }
        val frame = PendingFrame(requestIds.incrementAndGet(), bitmap)
        check(pending.compareAndSet(null, frame)) { "Pengambilan frame WebView masih berlangsung" }

        val script = HtmlFrameSyncScript.buildApplyTimeScript(timeSeconds, frame.id)

        mainHandler.post {
            if (pending.get() === frame) {
                try {
                    val expectedW = targetWidth
                    val expectedH = targetHeight
                    if (expectedW > 0 && expectedH > 0 &&
                        (webView.width != expectedW || webView.height != expectedH)
                    ) {
                        applyWebViewSize(expectedW, expectedH)
                    }
                    webView.evaluateJavascript(script, null)
                } catch (error: Throwable) {
                    finish(frame, IllegalStateException("Gagal mengatur waktu animasi HTML", error))
                }
            }
        }

        if (!frame.latch.await(timeoutSeconds, TimeUnit.SECONDS)) {
            pending.compareAndSet(frame, null)
            throw IllegalStateException("Timeout menunggu frame HTML pada ${timeSeconds}s")
        }
        frame.error.get()?.let { throw it }
        return frame.metrics()
    }

    fun release() {
        try {
            runOnMainBlocking("Melepas jembatan render HTML") {
                webView.evaluateJavascript(HtmlFrameSyncScript.buildResumePreviewScript(), null)
                webView.removeJavascriptInterface(BRIDGE_NAME)
            }
        } catch (_: Throwable) {
            // Cleanup must not mask the original render failure.
        }
    }

    private fun applyWebViewSize(width: Int, height: Int) {
        webView.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        webView.layout(0, 0, width, height)
    }

    private fun onFrameReady(requestId: Long, message: String?) {
        val frame = pending.get() ?: return
        if (frame.id != requestId) return

        frame.jsReadyAtNs = System.nanoTime()
        if (!message.isNullOrBlank()) {
            finish(frame, IllegalStateException("JavaScript gagal merender frame: " + message.take(500)))
            return
        }

        try {
            webView.postVisualStateCallback(requestId, object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) {
                    if (pending.get() !== frame) return
                    frame.visualReadyAtNs = System.nanoTime()
                    try {
                        val expectedW = targetWidth
                        val expectedH = targetHeight
                        if (expectedW > 0 && expectedH > 0 &&
                            (webView.width != expectedW || webView.height != expectedH)
                        ) {
                            applyWebViewSize(expectedW, expectedH)
                        }
                        val canvas = Canvas(frame.bitmap)
                        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                        webView.draw(canvas)
                        frame.drawCompletedAtNs = System.nanoTime()
                        finish(frame, null)
                    } catch (error: Throwable) {
                        finish(frame, IllegalStateException("Gagal mengambil frame WebView", error))
                    }
                }
            })
        } catch (error: Throwable) {
            finish(frame, IllegalStateException("WebView gagal menyelesaikan visual state", error))
        }
    }

    private fun finish(frame: PendingFrame, error: Throwable?) {
        if (pending.compareAndSet(frame, null)) {
            frame.error.set(error)
            frame.latch.countDown()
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
        if (!latch.await(10L, TimeUnit.SECONDS)) {
            throw IllegalStateException("Timeout: $operation")
        }
        failure.get()?.let { throw IllegalStateException("$operation gagal", it) }
    }

    internal class RenderBridge(
        private val onReady: (Long, String?, Boolean, Boolean, Int, Boolean) -> Unit
    ) {
        @JavascriptInterface
        fun onFrameReady(
            requestId: Long,
            error: String?,
            hasRenderAt: Boolean,
            renderAtCalled: Boolean,
            cssAnimationCount: Int,
            hasFrameListeners: Boolean
        ) {
            onReady(requestId, error, hasRenderAt, renderAtCalled, cssAnimationCount, hasFrameListeners)
        }
    }

    private companion object {
        const val BRIDGE_NAME = "__DANZKU_NATIVE_RENDER__"
    }
}

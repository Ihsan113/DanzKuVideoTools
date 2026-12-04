package id.danzku.motionstudio

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

internal data class ImageReaderCaptureMetrics(
    val jsApplyMs: Double,
    val visualCommitMs: Double,
    val imageWaitMs: Double,
    val bitmapCopyMs: Double,
    val totalMs: Double,
    val imageBufferUpdated: Boolean? = null,
    val hasRenderAt: Boolean? = null,
    val renderAtCalled: Boolean? = null,
    val cssAnimationCount: Int = -1,
    val hasFrameListeners: Boolean? = null
)

/**
 * GPU-composited WebView capture for the FFmpeg software-encode path.
 * ImageReader performs the required GPU-to-CPU pixel handoff; WebView.draw()
 * to a Bitmap is retained as a compatibility fallback by SoftwareFallbackRenderer.
 */
internal class WebViewImageReaderCapture(
    private val context: Context,
    private val width: Int,
    private val height: Int
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val imageThread = HandlerThread("DanzKu-Software-ImageReader")
    private lateinit var imageHandler: Handler
    private val requestIds = AtomicLong(0L)
    private val pending = AtomicReference<PendingFrame?>(null)
    private val released = AtomicBoolean(false)
    private val imageLock = ReentrantLock()
    private val imageAvailable = imageLock.newCondition()
    private var reader: ImageReader? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var webView: WebView? = null
    private var imageSerial = 0L
    private var latestImage: Image? = null
    private var readerError: Throwable? = null
    private var paddedBuffer: ByteBuffer? = null
    private var consecutiveTimeouts = 0

    private data class PendingFrame(
        val id: Long,
        val startNs: Long = System.nanoTime(),
        val visualLatch: CountDownLatch = CountDownLatch(1),
        val error: AtomicReference<Throwable?> = AtomicReference(null),
        var jsReadyNs: Long = 0L,
        var visualReadyNs: Long = 0L,
        var serialBeforeRequest: Long = -1L,
        var hasRenderAt: Boolean = false,
        var renderAtCalled: Boolean = false,
        var cssAnimationCount: Int = 0,
        var hasFrameListeners: Boolean = false
    )

    private val bridge = RenderBridge { id, error, hasRenderAt, renderAtCalled, cssAnimationCount, hasFrameListeners ->
        mainHandler.post {
            onFrameReady(id, error, hasRenderAt, renderAtCalled, cssAnimationCount, hasFrameListeners)
        }
    }

    init {
        require(width > 0 && height > 0) { "Ukuran ImageReader tidak valid" }
        try {
            imageThread.start()
            imageHandler = Handler(imageThread.looper)
            // Triple-buffer ImageReader so VirtualDisplay/SurfaceFlinger never starves on 4K frames.
            val activeReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
            reader = activeReader
            activeReader.setOnImageAvailableListener({ source -> onImageAvailable(source) }, imageHandler)
            var activePresentation: Presentation? = null
            var activeWebView: WebView? = null
            var displayName: String? = null

            // Create and configure the Presentation on the main thread only.
            // Waiting for attachment here would deadlock the callbacks needed to attach it.
            runOnMainBlocking("Membuat GPU WebView ImageReader") {
                val manager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
                val density = context.resources.displayMetrics.densityDpi.coerceAtLeast(1)
                val display = manager.createVirtualDisplay(
                    "DanzKu-Software-GPU-Capture", width, height, density, activeReader.surface,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
                ) ?: throw IllegalStateException("Android tidak dapat membuat VirtualDisplay untuk frame software")
                virtualDisplay = display
                displayName = display.display.name

                val dialog = Presentation(context, display.display)
                activePresentation = dialog
                presentation = dialog
                dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
                val exportWindow = dialog.window
                    ?: throw IllegalStateException("Window GPU ImageReader tidak tersedia")
                // Request GPU acceleration on the Presentation Window before setContentView.
                exportWindow.setFlags(
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                )
                exportWindow.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                exportWindow.setDimAmount(0f)
                exportWindow.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)

                val view = WebView(context).apply {
                    setBackgroundColor(Color.TRANSPARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadsImagesAutomatically = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = false
                    webChromeClient = WebChromeClient()
                    addJavascriptInterface(bridge, BRIDGE_NAME)
                }
                activeWebView = view
                webView = view
                dialog.setContentView(
                    view,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }

            // This wait runs on the render worker while Android executes show/layout on main.
            PresentationWebViewLifecycle.showAndAwaitHardwareAcceleration(
                presentation = requireNotNull(activePresentation) {
                    "Presentation GPU ImageReader tidak berhasil dibuat"
                },
                webView = requireNotNull(activeWebView) {
                    "WebView GPU ImageReader tidak berhasil dibuat"
                },
                width = width,
                height = height,
                operation = "GPU WebView ImageReader",
                displayName = requireNotNull(displayName)
            )
        } catch (error: Throwable) {
            release()
            throw error
        }
    }

    fun loadHtml(html: String, timeoutSeconds: Long = 30L) {
        val imageSerialBeforeHtml = imageLock.withLock { imageSerial }
        val loaded = CountDownLatch(1)
        runOnMainBlocking("Memuat HTML GPU software") {
            val view = webView ?: throw IllegalStateException("GPU WebView belum dibuat")
            view.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) { loaded.countDown() }
            }
            view.loadDataWithBaseURL(
                "https://appassets.androidplatform.net/", html, "text/html", "UTF-8", null
            )
        }
        if (!loaded.await(timeoutSeconds, TimeUnit.SECONDS)) {
            throw IllegalStateException("HTML GPU software tidak selesai dimuat")
        }
        val visual = CountDownLatch(1)
        runOnMainBlocking("Menunggu komposisi awal GPU software") {
            val view = webView ?: throw IllegalStateException("GPU WebView sudah dilepas")
            view.postVisualStateCallback(requestIds.incrementAndGet(),
                object : WebView.VisualStateCallback() {
                    override fun onComplete(requestId: Long) {
                        try {
                            view.invalidate()
                            presentation?.window?.decorView?.invalidate()
                            view.postInvalidateOnAnimation()
                        } finally {
                            visual.countDown()
                        }
                    }
                })
        }
        if (!visual.await(10L, TimeUnit.SECONDS)) {
            throw IllegalStateException("Komposisi awal GPU software tidak selesai")
        }
        if (!awaitImageSerialAfter(imageSerialBeforeHtml, 10_000L)) {
            throw IllegalStateException(
                "ImageReader tidak menerima buffer HTML awal · expectedAfter=" +
                    imageSerialBeforeHtml + " · latest=" + imageSerial
            )
        }
        drainLatestImage()
    }

    fun captureFrame(
        timeSeconds: Double,
        bitmap: Bitmap,
        timeoutSeconds: Long = 20L,
        frameIndex: Int = 0
    ): ImageReaderCaptureMetrics {
        require(timeSeconds.isFinite() && timeSeconds >= 0.0) { "Waktu frame tidak valid" }
        require(bitmap.width == width && bitmap.height == height) { "Ukuran Bitmap tujuan tidak cocok" }
        check(!released.get()) { "GPU ImageReader sudah dilepas" }
        val frame = PendingFrame(requestIds.incrementAndGet())
        check(pending.compareAndSet(null, frame)) { "GPU ImageReader masih menyiapkan frame sebelumnya" }

        val script = HtmlFrameSyncScript.buildApplyTimeScript(timeSeconds, frame.id)

        try {
            mainHandler.post {
                if (pending.get() === frame) {
                    try {
                        val view = webView ?: throw IllegalStateException("GPU WebView sudah dilepas")
                        // Drain any pre-request buffer and snapshot serial atomically before mutating the page.
                        imageLock.withLock {
                            readerError = null
                            try { latestImage?.close() } catch (_: Throwable) { }
                            latestImage = null
                            frame.serialBeforeRequest = imageSerial
                        }
                        view.evaluateJavascript(script, null)
                    } catch (error: Throwable) {
                        finish(frame, IllegalStateException("Gagal mengatur waktu animasi GPU software", error))
                    }
                }
            }
            if (!frame.visualLatch.await(timeoutSeconds, TimeUnit.SECONDS)) {
                throw IllegalStateException("Timeout menunggu visual state GPU software pada " + timeSeconds + "s")
            }
            frame.error.get()?.let { throw it }
            if (frame.serialBeforeRequest < 0L) throw IllegalStateException("Serial ImageReader sebelum render tidak tersedia")

            val waitStart = System.nanoTime()
            val hasAnimationDriver = frame.hasRenderAt || frame.hasFrameListeners || frame.cssAnimationCount > 0
            val pixelCount = width.toLong() * height.toLong()
            val activeTimeoutMs = when {
                pixelCount >= 8_294_400L -> 3_500L
                pixelCount >= 2_073_600L -> 1_800L
                else -> 1_000L
            }
            // Give frame 0 and active animated scenes generous time to finish 4K/2K GPU
            // rasterization; only fall back to the short static wait after consecutive unchanged frames.
            val periodicProbe = hasAnimationDriver && (frameIndex % 15 == 0)
            val fallbackWaitMs = if (pixelCount >= 8_294_400L) 650L else 350L
            val imageWaitTimeoutMs = when {
                frameIndex == 0 || periodicProbe -> activeTimeoutMs
                hasAnimationDriver && consecutiveTimeouts < 3 -> activeTimeoutMs
                else -> fallbackWaitMs
            }.coerceAtMost(TimeUnit.SECONDS.toMillis(timeoutSeconds))
            val image = awaitImageAfter(frame.serialBeforeRequest, imageWaitTimeoutMs)
            if (image != null) {
                consecutiveTimeouts = 0
            } else {
                consecutiveTimeouts++
            }
            val imageWaitMs = (System.nanoTime() - waitStart) / 1_000_000.0
            val copyStart = System.nanoTime()
            val copyMs = if (image != null) {
                try { copyImageToBitmap(image, bitmap) } finally { image.close() }
                (System.nanoTime() - copyStart) / 1_000_000.0
            } else {
                0.0
            }
            val js = frame.jsReadyNs.takeIf { it > 0L } ?: frame.startNs
            val visual = frame.visualReadyNs.takeIf { it > 0L } ?: js
            val end = System.nanoTime()
            return ImageReaderCaptureMetrics(
                ((js - frame.startNs).coerceAtLeast(0L)) / 1_000_000.0,
                ((visual - js).coerceAtLeast(0L)) / 1_000_000.0,
                imageWaitMs,
                copyMs,
                ((end - frame.startNs).coerceAtLeast(0L)) / 1_000_000.0,
                imageBufferUpdated = image != null,
                hasRenderAt = frame.hasRenderAt,
                renderAtCalled = frame.renderAtCalled,
                cssAnimationCount = frame.cssAnimationCount,
                hasFrameListeners = frame.hasFrameListeners
            )
        } finally {
            pending.compareAndSet(frame, null)
        }
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        imageLock.withLock {
            try { latestImage?.close() } catch (_: Throwable) { }
            latestImage = null
            imageAvailable.signalAll()
        }
        try { reader?.setOnImageAvailableListener(null, null) } catch (_: Throwable) { }
        try {
            runOnMainBlocking("Melepas GPU WebView ImageReader") {
                val view = webView
                if (view != null) {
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
            // Cleanup must not replace the original export error.
        } finally {
            try { reader?.close() } catch (_: Throwable) { }
            try { if (imageThread.isAlive) imageThread.quitSafely() } catch (_: Throwable) { }
        }
    }

    private fun drainLatestImage() {
        imageLock.withLock {
            readerError = null
            try { latestImage?.close() } catch (_: Throwable) { }
            latestImage = null
        }
    }

    private fun onImageAvailable(source: ImageReader) {
        val image = try { source.acquireLatestImage() } catch (error: Throwable) {
            imageLock.withLock {
                readerError = error
                imageAvailable.signalAll()
            }
            return
        } ?: return
        imageLock.withLock {
            if (released.get()) image.close() else {
                try { latestImage?.close() } catch (_: Throwable) { }
                latestImage = image
                imageSerial++
                imageAvailable.signalAll()
            }
        }
    }

    private fun awaitImageSerialAfter(serial: Long, timeoutMillis: Long): Boolean {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis.coerceAtLeast(0L))
        return imageLock.withLock {
            while (imageSerial <= serial) {
                readerError?.let { throw IllegalStateException("ImageReader gagal menerima frame GPU", it) }
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0L) return@withLock false
                imageAvailable.awaitNanos(remaining)
            }
            true
        }
    }

    private fun awaitImageAfter(serial: Long, timeoutMillis: Long): Image? {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis.coerceAtLeast(0L))
        return imageLock.withLock {
            while (imageSerial <= serial) {
                readerError?.let { throw IllegalStateException("ImageReader gagal menerima frame GPU", it) }
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0L) return@withLock null
                imageAvailable.awaitNanos(remaining)
            }
            readerError?.let { throw IllegalStateException("ImageReader gagal menerima frame GPU", it) }
            val image = latestImage
            latestImage = null
            image
        }
    }

    private fun copyImageToBitmap(image: Image, bitmap: Bitmap) {
        if (image.format != PixelFormat.RGBA_8888) {
            throw IllegalStateException("Format ImageReader tidak didukung: " + image.format)
        }
        val plane = image.planes.firstOrNull() ?: throw IllegalStateException("Plane piksel ImageReader kosong")
        val crop = image.cropRect
        if (crop.width() != width || crop.height() != height) {
            throw IllegalStateException("Ukuran crop ImageReader berubah")
        }
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        if (pixelStride < 4 || rowStride < crop.left * pixelStride + width * pixelStride) {
            throw IllegalStateException("Stride ImageReader tidak valid")
        }

        // ImageReader RGBA bytes match Android's Bitmap.copyPixelsFromBuffer packing for ARGB_8888.
        val source = plane.buffer.duplicate().order(java.nio.ByteOrder.nativeOrder())
        val base = source.position() + crop.top * rowStride + crop.left * pixelStride
        val bytesLong = width.toLong() * height.toLong() * 4L
        if (bytesLong > Int.MAX_VALUE) throw IllegalStateException("Frame terlalu besar untuk buffer CPU")
        val lastPixelEnd = base.toLong() +
            (height - 1L) * rowStride.toLong() +
            (width - 1L) * pixelStride.toLong() + 4L
        if (base < 0 || lastPixelEnd > source.limit().toLong()) {
            throw IllegalStateException("Buffer ImageReader lebih kecil dari ukuran frame")
        }

        val rowBytes = width * 4
        if (pixelStride == 4 && rowStride == rowBytes) {
            source.position(base)
            source.limit(base + bytesLong.toInt())
            bitmap.copyPixelsFromBuffer(source)
            return
        }

        var compact = paddedBuffer
        if (compact == null || compact.capacity() < bytesLong.toInt()) {
            compact = ByteBuffer.allocateDirect(bytesLong.toInt()).order(java.nio.ByteOrder.nativeOrder())
            paddedBuffer = compact
        }
        compact.clear()
        compact.order(java.nio.ByteOrder.nativeOrder())
        if (pixelStride == 4) {
            val rowView = source.duplicate()
            for (y in 0 until height) {
                val rowOffset = base + y * rowStride
                rowView.limit(rowOffset + rowBytes)
                rowView.position(rowOffset)
                compact.put(rowView)
            }
        } else {
            val outputPixels = compact.asIntBuffer()
            for (y in 0 until height) {
                val rowOffset = base + y * rowStride
                for (x in 0 until width) {
                    val nativeArgb8888 = source.getInt(rowOffset + x * pixelStride)
                    outputPixels.put(nativeArgb8888)
                }
            }
        }
        compact.position(0)
        compact.limit(bytesLong.toInt())
        bitmap.copyPixelsFromBuffer(compact)
    }

    private fun onFrameReady(
        id: Long,
        message: String?,
        hasRenderAt: Boolean,
        renderAtCalled: Boolean,
        cssAnimationCount: Int,
        hasFrameListeners: Boolean
    ) {
        val frame = pending.get() ?: return
        if (frame.id != id) return
        frame.jsReadyNs = System.nanoTime()
        frame.hasRenderAt = hasRenderAt
        frame.renderAtCalled = renderAtCalled
        frame.cssAnimationCount = cssAnimationCount
        frame.hasFrameListeners = hasFrameListeners
        if (!message.isNullOrBlank()) {
            finish(frame, IllegalStateException("JavaScript gagal merender frame GPU: " + message.take(500)))
            return
        }
        try {
            val view = webView ?: throw IllegalStateException("GPU WebView sudah dilepas")
            view.postVisualStateCallback(id, object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) {
                    if (pending.get() !== frame) return
                    frame.visualReadyNs = System.nanoTime()

                    // The requested image may already be queued when Chromium reports
                    // visual-state completion. Invalidate only if the ImageReader serial
                    // has not advanced since JavaScript was applied.
                    val imageAdvanced = imageLock.withLock {
                        imageSerial > frame.serialBeforeRequest
                    }
                    if (!imageAdvanced) {
                        try {
                            view.invalidate()
                            presentation?.window?.decorView?.invalidate()
                            view.postInvalidateOnAnimation()
                        } catch (invalidateError: Throwable) {
                            finish(
                                frame,
                                IllegalStateException("Gagal menjadwalkan redraw GPU ImageReader", invalidateError)
                            )
                            return
                        }
                    }
                    frame.visualLatch.countDown()
                }
            })
        } catch (error: Throwable) {
            finish(frame, IllegalStateException("GPU WebView gagal menyelesaikan visual state", error))
        }
    }

    private fun finish(frame: PendingFrame, error: Throwable?) {
        if (pending.compareAndSet(frame, null)) {
            frame.error.set(error)
            frame.visualLatch.countDown()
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
            try { action() } catch (error: Throwable) { failure.set(error) }
            finally { latch.countDown() }
        }
        if (!latch.await(15L, TimeUnit.SECONDS)) throw IllegalStateException("Timeout: " + operation)
        failure.get()?.let { throw IllegalStateException(operation + " gagal", it) }
    }

    private class RenderBridge(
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

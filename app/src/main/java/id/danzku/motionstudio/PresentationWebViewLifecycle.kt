package id.danzku.motionstudio

import android.app.Presentation
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.webkit.WebView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Waits for a Presentation's WebView to be attached and laid out before
 * checking its hardware-acceleration state.
 *
 * Presentation.show() can return before the decor hierarchy has completed
 * attachment on some Android/OEM builds. The caller must therefore be a
 * worker thread: waiting on the main thread would prevent the callbacks that
 * make the WebView ready from running.
 */
internal object PresentationWebViewLifecycle {
    private const val READY_TIMEOUT_MS = 15_000L
    private const val MAIN_THREAD_TIMEOUT_MS = 15_000L
    private val mainHandler = Handler(Looper.getMainLooper())

    fun showAndAwaitHardwareAcceleration(
        presentation: Presentation,
        webView: WebView,
        width: Int,
        height: Int,
        operation: String,
        displayName: String
    ) {
        require(width > 0 && height > 0) { "$operation memiliki ukuran window yang tidak valid" }
        check(Looper.myLooper() != Looper.getMainLooper()) {
            "$operation harus menunggu attachment dari thread render, bukan Main Thread"
        }

        val attachedLatch = CountDownLatch(1)
        val layoutLatch = CountDownLatch(1)
        val showFinishedLatch = CountDownLatch(1)
        val showFailure = AtomicReference<Throwable?>(null)

        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                attachedLatch.countDown()
            }

            override fun onViewDetachedFromWindow(view: View) = Unit
        }
        val layoutListener = View.OnLayoutChangeListener { view, left, top, right, bottom, _, _, _, _ ->
            if (right > left && bottom > top) {
                layoutLatch.countDown()
            }
        }

        try {
            mainHandler.post {
                try {
                    webView.addOnAttachStateChangeListener(attachListener)
                    webView.addOnLayoutChangeListener(layoutListener)

                    if (webView.isAttachedToWindow) attachedLatch.countDown()
                    if (webView.width > 0 && webView.height > 0) layoutLatch.countDown()

                    presentation.show()
                    val window = presentation.window
                        ?: throw IllegalStateException("$operation tidak memiliki Window setelah show()")
                    window.decorView.setBackgroundColor(Color.TRANSPARENT)
                    window.setLayout(width, height)

                    // A callback may have fired synchronously during show().
                    if (webView.isAttachedToWindow) attachedLatch.countDown()
                    if (webView.width > 0 && webView.height > 0) layoutLatch.countDown()
                } catch (error: Throwable) {
                    showFailure.compareAndSet(null, error)
                } finally {
                    showFinishedLatch.countDown()
                }
            }

            if (!showFinishedLatch.await(MAIN_THREAD_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                throw IllegalStateException("$operation timeout saat menampilkan Presentation")
            }
            showFailure.get()?.let {
                throw IllegalStateException("$operation gagal menampilkan Presentation", it)
            }

            if (!attachedLatch.await(READY_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                throw IllegalStateException(
                    "$operation timeout menunggu WebView attached · " +
                        diagnostics(presentation, webView, displayName)
                )
            }
            if (!layoutLatch.await(READY_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                throw IllegalStateException(
                    "$operation timeout menunggu WebView selesai layout · " +
                        diagnostics(presentation, webView, displayName)
                )
            }

            runOnMainBlocking("$operation validasi akselerasi GPU") {
                val window = presentation.window
                    ?: throw IllegalStateException("$operation Window hilang setelah attachment")
                val flags = window.attributes?.flags ?: 0
                val hardwareFlagEnabled =
                    (flags and WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED) != 0
                val state = diagnostics(presentation, webView, displayName)

                if (!webView.isAttachedToWindow) {
                    throw IllegalStateException("$operation WebView terlepas setelah layout · $state")
                }
                if (webView.width <= 0 || webView.height <= 0) {
                    throw IllegalStateException("$operation WebView belum memiliki ukuran layout · $state")
                }
                if (!hardwareFlagEnabled || !webView.isHardwareAccelerated) {
                    throw IllegalStateException(
                        "$operation WebView tidak memperoleh hardware acceleration setelah attachment · $state"
                    )
                }
            }
        } finally {
            // Listener removal is best-effort and must never hide the render error.
            try {
                runOnMainBlocking("$operation melepas listener") {
                    webView.removeOnAttachStateChangeListener(attachListener)
                    webView.removeOnLayoutChangeListener(layoutListener)
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun diagnostics(
        presentation: Presentation,
        webView: WebView,
        displayName: String
    ): String {
        val result = AtomicReference<String?>(null)
        runOnMainBlocking("Membaca status $displayName") {
            val flags = presentation.window?.attributes?.flags ?: 0
            val hardwareFlagEnabled =
                (flags and WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED) != 0
            result.set(
                "windowFlag=$hardwareFlagEnabled" +
                    " · attached=${webView.isAttachedToWindow}" +
                    " · accelerated=${webView.isHardwareAccelerated}" +
                    " · layout=${webView.width}x${webView.height}" +
                    " · showing=${presentation.isShowing}" +
                    " · display=$displayName"
            )
        }
        return result.get() ?: "status WebView tidak tersedia · display=$displayName"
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
        if (!latch.await(MAIN_THREAD_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
            throw IllegalStateException("Timeout: $operation")
        }
        failure.get()?.let { throw IllegalStateException("$operation gagal", it) }
    }
}

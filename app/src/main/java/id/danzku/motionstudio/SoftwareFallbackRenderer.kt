package id.danzku.motionstudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegSession
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * CPU software encode path used when MediaCodec cannot accept the requested
 * output size/format. HTML frames are captured locally, then encoded by x264.
 */
class SoftwareFallbackRenderer(
    private val context: Context,
    private val webView: WebView
) {
    private val main = Handler(Looper.getMainLooper())

    fun render(
        html: String,
        width: Int,
        height: Int,
        seconds: Int,
        fps: Int,
        codec: String,
        bitrate: Int,
        outputFormat: String,
        playbackSpeed: Double,
        encodePreset: String,
        cpuThreads: Int,
        fallbackReason: String?,
        onProgress: (Int, String) -> Unit
    ): RenderResult {
        require(seconds in 1..30) { "Durasi harus 1–30 detik" }
        val selectedCodec = if (outputFormat == "WebM") "VP9" else codec
        val totalFrames = seconds * fps
        waitForHtml(html)
        val oldSize = resizeWebView(width, height)
        val bitmap = try {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        } catch (oom: OutOfMemoryError) {
            restoreWebView(oldSize.first, oldSize.second)
            throw IllegalStateException(
                "RAM tidak cukup untuk frame software " + width + "×" + height +
                    ". Turunkan resolusi atau tutup aplikasi lain.",
                oom
            )
        }

        val frameFolder = File(
            context.cacheDir,
            "danzku-frames-" + System.currentTimeMillis()
        )
        val extension = when (outputFormat) {
            "WebM" -> "webm"
            "MOV" -> "mov"
            else -> "mp4"
        }
        val output = File(
            context.cacheDir,
            "danzku-software-" + System.currentTimeMillis() + "." + extension
        )

        try {
            if (!frameFolder.mkdirs()) throw IllegalStateException("Tidak bisa membuat folder frame sementara")
            val estimatedBytes = width.toLong() * height.toLong() * totalFrames.toLong() / 5L
            val availableBytes = StatFs(context.cacheDir.absolutePath).availableBytes
            if (availableBytes < estimatedBytes + 64L * 1024L * 1024L) {
                throw IllegalStateException(
                    "Storage sementara tidak cukup. Perkiraan perlu " +
                        (estimatedBytes / (1024L * 1024L)) + " MB."
                )
            }

            onProgress(0, "Software fallback · menyiapkan frame " + width + "×" + height)
            for (index in 0 until totalFrames) {
                val animationTime = index.toDouble() / fps * playbackSpeed
                seekAnimation(animationTime)
                captureFrame(bitmap)
                val name = "frame_" + String.format(Locale.US, "%06d", index + 1) + ".jpg"
                val frameFile = File(frameFolder, name)
                FileOutputStream(frameFile).use { stream ->
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 94, stream)) {
                        throw IllegalStateException("Gagal menyimpan frame " + (index + 1))
                    }
                }
                if (index % maxOf(1, fps / 2) == 0 || index == totalFrames - 1) {
                    val percent = ((index + 1) * 60f / totalFrames).toInt()
                    onProgress(percent, "Menyiapkan frame CPU " + (index + 1) + "/" + totalFrames)
                }
            }

            val args = buildArguments(
                frameFolder, output, fps, totalFrames, selectedCodec,
                bitrate, outputFormat, encodePreset, cpuThreads
            )
            onProgress(61, "Encoding " + encoderName(selectedCodec, encodePreset, cpuThreads) + " di CPU")
            executeEncode(args, totalFrames, onProgress)

            if (!output.exists() || output.length() < 1024L) {
                throw IllegalStateException("FFmpeg tidak menghasilkan video yang valid")
            }
            onProgress(100, "Render software selesai · file video terverifikasi")

            return RenderResult(
                output,
                encoderName(selectedCodec, encodePreset, cpuThreads),
                false,
                width,
                height,
                fps,
                bitrate,
                outputFormat,
                playbackSpeed,
                fallbackReason
            )
        } catch (t: Throwable) {
            output.delete()
            throw t
        } finally {
            frameFolder.deleteRecursively()
            bitmap.recycle()
            restoreWebView(oldSize.first, oldSize.second)
        }
    }

    private fun buildArguments(
        frameFolder: File,
        output: File,
        fps: Int,
        totalFrames: Int,
        codec: String,
        bitrate: Int,
        outputFormat: String,
        preset: String,
        cpuThreads: Int
    ): Array<String> {
        val mbps = bitrate / 1_000_000
        val args = mutableListOf(
            "-hide_banner",
            "-y",
            "-loglevel", "warning",
            "-framerate", fps.toString(),
            "-start_number", "1",
            "-i", File(frameFolder, "frame_%06d.jpg").absolutePath,
            "-frames:v", totalFrames.toString(),
            "-an",
            "-threads", cpuThreads.coerceAtLeast(0).toString()
        )

        when (codec) {
            "H.265" -> {
                args.addAll(listOf("-c:v", "libx265", "-preset", preset, "-b:v", mbps.toString() + "M"))
            }
            "VP9" -> {
                val cpuUsed = when (preset) {
                    "ultrafast" -> "8"
                    "veryfast" -> "5"
                    else -> "2"
                }
                args.addAll(
                    listOf(
                        "-c:v", "libvpx-vp9",
                        "-deadline", "realtime",
                        "-cpu-used", cpuUsed,
                        "-row-mt", "1",
                        "-b:v", mbps.toString() + "M"
                    )
                )
            }
            else -> {
                args.addAll(
                    listOf(
                        "-c:v", "libx264",
                        "-preset", preset,
                        "-b:v", mbps.toString() + "M",
                        "-maxrate", ((mbps * 12) / 10).coerceAtLeast(mbps).toString() + "M",
                        "-bufsize", (mbps * 2).toString() + "M"
                    )
                )
            }
        }

        args.addAll(listOf("-pix_fmt", "yuv420p"))
        when (outputFormat) {
            "WebM" -> args.addAll(listOf("-f", "webm"))
            "MOV" -> args.addAll(listOf("-f", "mov", "-movflags", "+faststart"))
            else -> args.addAll(listOf("-f", "mp4", "-movflags", "+faststart"))
        }
        args.add(output.absolutePath)
        return args.toTypedArray()
    }

    private fun executeEncode(
        arguments: Array<String>,
        totalFrames: Int,
        onProgress: (Int, String) -> Unit
    ) {
        val done = CountDownLatch(1)
        val result = AtomicReference<FFmpegSession?>(null)
        val lastLog = AtomicReference("")

        val session = FFmpegKit.executeWithArgumentsAsync(
            arguments,
            { completed ->
                result.set(completed)
                done.countDown()
            },
            { log ->
                val message = log.message
                if (!message.isNullOrBlank()) lastLog.set(message)
            },
            { statistics ->
                val frames = statistics.videoFrameNumber.toInt()
                val pct = (61 + frames * 38L / totalFrames.coerceAtLeast(1)).toInt().coerceIn(61, 99)
                onProgress(pct, "Software encode · " + frames.coerceAtMost(totalFrames) + "/" + totalFrames + " frame")
            }
        )

        if (!done.await(45, TimeUnit.MINUTES)) {
            FFmpegKit.cancel(session.sessionId)
            throw IllegalStateException("Software encode melebihi 45 menit dan dihentikan")
        }

        val finished = result.get() ?: throw IllegalStateException("FFmpeg tidak mengembalikan hasil sesi")
        if (!ReturnCode.isSuccess(finished.returnCode)) {
            val detail = finished.failStackTrace ?: lastLog.get()
            throw IllegalStateException(
                "Software encoder gagal (return code " + finished.returnCode + "). " + detail.take(420)
            )
        }
        onProgress(99, "Encoding selesai · memverifikasi file output")
    }

    private fun encoderName(codec: String, preset: String, cpuThreads: Int): String {
        val threadLabel = if (cpuThreads <= 0) "auto threads" else cpuThreads.toString() + " threads"
        val encoder = when (codec) {
            "H.265" -> "libx265 CPU · " + preset
            "VP9" -> "libvpx-vp9 CPU"
            else -> "libx264 CPU · " + preset
        }
        return encoder + " · " + threadLabel
    }

    private fun waitForHtml(html: String) {
        val latch = CountDownLatch(1)
        main.post {
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    latch.countDown()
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
        if (!latch.await(30, TimeUnit.SECONDS)) {
            throw IllegalStateException("HTML tidak selesai dimuat dalam 30 detik")
        }
        Thread.sleep(300)
    }

    private fun resizeWebView(width: Int, height: Int): Pair<Int, Int> {
        val old = AtomicReference<Pair<Int, Int>?>(null)
        val latch = CountDownLatch(1)
        main.post {
            old.set(webView.width.coerceAtLeast(1) to webView.height.coerceAtLeast(1))
            webView.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            )
            webView.layout(0, 0, width, height)
            latch.countDown()
        }
        if (!latch.await(10, TimeUnit.SECONDS)) throw IllegalStateException("WebView gagal diukur")
        return old.get() ?: throw IllegalStateException("Ukuran WebView tidak tersedia")
    }

    private fun restoreWebView(width: Int, height: Int) {
        val latch = CountDownLatch(1)
        main.post {
            webView.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            )
            webView.layout(0, 0, width, height)
            latch.countDown()
        }
        latch.await(5, TimeUnit.SECONDS)
    }

    private fun seekAnimation(time: Double) {
        val latch = CountDownLatch(1)
        main.post {
            try {
                val script =
                    "(function(t){try{document.getAnimations({subtree:true}).forEach(function(a){try{a.pause();a.currentTime=t*1000;}catch(e){}});" +
                    "window.__DANZKU_RENDER_TIME__=t;window.dispatchEvent(new CustomEvent('danzku:frame',{detail:{time:t}}));" +
                    "}catch(e){}return true;})(" + time + ");"
                webView.evaluateJavascript(script) { latch.countDown() }
            } catch (_: Throwable) {
                latch.countDown()
            }
        }
        if (!latch.await(5, TimeUnit.SECONDS)) throw IllegalStateException("Timeout mengatur animasi HTML")
    }

    private fun captureFrame(bitmap: Bitmap) {
        val latch = CountDownLatch(1)
        val error = AtomicReference<Throwable?>(null)
        val canvas = Canvas(bitmap)
        main.post {
            try {
                canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
                webView.draw(canvas)
            } catch (t: Throwable) {
                error.set(t)
            } finally {
                latch.countDown()
            }
        }
        if (!latch.await(20, TimeUnit.SECONDS)) throw IllegalStateException("Timeout mengambil frame HTML")
        error.get()?.let { throw IllegalStateException("Gagal menggambar frame HTML", it) }
    }
}

package id.danzku.motionstudio

import android.content.Context
import android.graphics.Bitmap
import android.os.StatFs
import android.webkit.WebView
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegSession
import com.arthenica.ffmpegkit.ReturnCode
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.Future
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
        onLog: (String) -> Unit = {},
        onProgress: (Int, String) -> Unit,
        transparent: Boolean = false,
        startOffsetSeconds: Double = 0.0,
        durationSecondsOverride: Double? = null,
        shouldCancel: () -> Boolean = { false }
    ): RenderResult {
        val effectiveSeconds = (durationSecondsOverride ?: seconds.toDouble()).coerceIn(0.5, 30.0)
        require(effectiveSeconds in 0.5..30.0) { "Durasi harus 0,5–30 detik" }
        val selectedCodec = when {
            transparent && outputFormat == "MOV" -> "ProRes 4444"
            outputFormat == "WebM" -> "VP9"
            else -> codec
        }
        val totalFrames = kotlin.math.round(effectiveSeconds * fps).toInt().coerceAtLeast(1)
        var gpuFrameCapture: WebViewImageReaderCapture? = null
        var cpuFrameCapture: WebViewFrameCapture? = null
        var oldSize: Pair<Int, Int>? = null
        try {
            try {
                val candidate = WebViewImageReaderCapture(context, width, height)
                try {
                    candidate.loadHtml(html)
                    gpuFrameCapture = candidate
                    onLog("Software frame renderer=GPU WebView + VirtualDisplay + ImageReader · CPU readback for FFmpeg")
                } catch (gpuLoadError: Throwable) {
                    candidate.release()
                    throw gpuLoadError
                }
            } catch (gpuSetupError: Throwable) {
                onLog("GPU ImageReader setup unavailable · using CPU WebView bitmap fallback: " + gpuSetupError.stackTraceToString())
                val fallback = WebViewFrameCapture(webView)
                try {
                    fallback.loadHtml(html)
                    oldSize = fallback.resize(width, height)
                    cpuFrameCapture = fallback
                } catch (cpuSetupError: Throwable) {
                    fallback.release()
                    throw cpuSetupError
                }
            }
        } catch (setupError: Throwable) {
            try { gpuFrameCapture?.release() } catch (_: Throwable) { }
            try {
                cpuFrameCapture?.let { capture ->
                    oldSize?.let { capture.restoreSize(it.first, it.second) }
                    capture.release()
                }
            } catch (_: Throwable) { }
            throw setupError
        }

        val primaryBitmap = try {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        } catch (oom: OutOfMemoryError) {
            try { gpuFrameCapture?.release() } catch (_: Throwable) { }
            try {
                cpuFrameCapture?.let { capture ->
                    oldSize?.let { capture.restoreSize(it.first, it.second) }
                    capture.release()
                }
            } catch (_: Throwable) { }
            throw IllegalStateException(
                "RAM tidak cukup untuk frame software " + width + "×" + height +
                    ". Turunkan resolusi atau tutup aplikasi lain.",
                oom
            )
        }
        // Multi-slot bitmap pool + 2-thread executor so frame compression runs in parallel with GPU capture.
        val bitmapPool = mutableListOf(primaryBitmap)
        val extraSlots = if (transparent && width <= 2560 && height <= 2560) 2 else 1
        for (slotIdx in 0 until extraSlots) {
            try {
                bitmapPool.add(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888))
            } catch (_: OutOfMemoryError) {
                break
            }
        }
        val bitmaps = bitmapPool.toTypedArray()
        val jpegExecutor = if (bitmaps.size > 1) {
            Executors.newFixedThreadPool(minOf(2, bitmaps.size))
        } else null
        val slotFutures = arrayOfNulls<Future<Double>>(bitmaps.size)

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
            onLog("Software render start · $width×$height · $fps FPS · $totalFrames frames")
            onLog("Fallback reason: " + (fallbackReason ?: "software selected"))
            if (!frameFolder.mkdirs()) throw IllegalStateException("Tidak bisa membuat folder frame sementara")
            val estimatedBytes = width.toLong() * height.toLong() * totalFrames.toLong() / (if (transparent) 3L else 7L)
            val availableBytes = StatFs(context.cacheDir.absolutePath).availableBytes
            if (availableBytes < estimatedBytes + 64L * 1024L * 1024L) {
                throw IllegalStateException(
                    "Storage sementara tidak cukup. Perkiraan perlu " +
                        (estimatedBytes / (1024L * 1024L)) + " MB."
                )
            }

            onLog("Frame capture started · temp=" + frameFolder.absolutePath + " · asyncJpeg=" + (jpegExecutor != null))
            onProgress(0, "Software fallback · menyiapkan frame " + width + "×" + height)
            var gpuCaptureActive = gpuFrameCapture != null
            var captureModeLabel = if (gpuCaptureActive) "GPU WebView + ImageReader readback" else "CPU WebView bitmap fallback"
            var captureTotalMs = 0.0
            var captureMaxMs = 0.0
            var jsApplyTotalMs = 0.0
            var visualCommitTotalMs = 0.0
            var imageWaitTotalMs = 0.0
            var imageBufferNewCount = 0
            var imageBufferReuseCount = 0
            var bitmapCopyTotalMs = 0.0
            var jpegWriteTotalMs = 0.0
            var jpegWriteMaxMs = 0.0
            var jpegWriteCount = 0
            onLog("Frame preparation path: " + captureModeLabel)
            for (index in 0 until totalFrames) {
                if (shouldCancel()) throw RenderCancelledException()
                val slot = index % bitmaps.size
                val prevSlotFuture = slotFutures[slot]
                if (prevSlotFuture != null) {
                    val prevJpegMs = try {
                        prevSlotFuture.get()
                    } finally {
                        slotFutures[slot] = null
                    }
                    jpegWriteTotalMs += prevJpegMs
                    jpegWriteMaxMs = maxOf(jpegWriteMaxMs, prevJpegMs)
                    jpegWriteCount++
                }
                val writeBitmap = bitmaps[slot]

                // Preserve last frame content on static reuse when using ping-pong bitmaps.
                val previousBitmap = if (index > 0 && bitmaps.size > 1) bitmaps[(index - 1) % bitmaps.size] else null
                val animationTime = startOffsetSeconds + index.toDouble() / fps * playbackSpeed
                val capture: ImageReaderCaptureMetrics = if (gpuFrameCapture != null) {
                    try {
                        val metrics = gpuFrameCapture!!.captureFrame(animationTime, writeBitmap, frameIndex = index)
                        if (metrics.imageBufferUpdated == false && previousBitmap != null) {
                            // Copy previous frame pixels into this ping-pong slot so unchanged frames stay accurate.
                            val slotCanvas = android.graphics.Canvas(writeBitmap)
                            slotCanvas.drawBitmap(previousBitmap, 0f, 0f, null)
                        }
                        metrics
                    } catch (gpuCaptureError: Exception) {
                        onLog(
                            "GPU ImageReader capture failed at frame " + (index + 1) +
                                " · switching to CPU WebView bitmap capture: " +
                                gpuCaptureError.stackTraceToString()
                        )
                        for (s in slotFutures.indices) {
                            val f = slotFutures[s] ?: continue
                            val prevMs = try {
                                f.get()
                            } finally {
                                slotFutures[s] = null
                            }
                            jpegWriteTotalMs += prevMs
                            jpegWriteMaxMs = maxOf(jpegWriteMaxMs, prevMs)
                            jpegWriteCount++
                        }
                        val failedCapture = gpuFrameCapture
                        gpuFrameCapture = null
                        try { failedCapture?.release() } catch (_: Throwable) { }
                        val fallback = WebViewFrameCapture(webView)
                        try {
                            fallback.loadHtml(html)
                            oldSize = fallback.resize(width, height)
                            cpuFrameCapture = fallback
                        } catch (fallbackError: Throwable) {
                            fallback.release()
                            throw IllegalStateException(
                                "GPU capture gagal dan CPU fallback juga tidak dapat disiapkan",
                                fallbackError
                            )
                        }
                        gpuCaptureActive = false
                        captureModeLabel = "CPU WebView bitmap fallback (GPU capture failed)"
                        val metrics = fallback.captureFrame(animationTime, writeBitmap)
                        ImageReaderCaptureMetrics(
                            metrics.jsApplyMs, metrics.visualCommitMs, 0.0,
                            metrics.bitmapDrawMs, metrics.totalMs
                        )
                    }
                } else {
                    val metrics = cpuFrameCapture!!.captureFrame(animationTime, writeBitmap)
                    ImageReaderCaptureMetrics(
                        metrics.jsApplyMs, metrics.visualCommitMs, 0.0,
                        metrics.bitmapDrawMs, metrics.totalMs
                    )
                }
                captureTotalMs += capture.totalMs
                captureMaxMs = maxOf(captureMaxMs, capture.totalMs)
                jsApplyTotalMs += capture.jsApplyMs
                visualCommitTotalMs += capture.visualCommitMs
                imageWaitTotalMs += capture.imageWaitMs
                bitmapCopyTotalMs += capture.bitmapCopyMs
                when (capture.imageBufferUpdated) {
                    true -> imageBufferNewCount++
                    false -> imageBufferReuseCount++
                    null -> Unit
                }
                if (index == 0) {
                    val animationDriver = if (capture.hasRenderAt != null) {
                        "renderAt=" + capture.hasRenderAt +
                            " · renderAtCalled=" + capture.renderAtCalled +
                            " · danzkuFrameListeners=" + (capture.hasFrameListeners ?: false) +
                            " · CSS animations=" + capture.cssAnimationCount
                    } else {
                        "animation driver diagnostics unavailable on CPU Bitmap path"
                    }
                    val imageState = when (capture.imageBufferUpdated) {
                        true -> "new ImageReader buffer"
                        false -> "reused previous ImageReader bitmap"
                        null -> "CPU WebView Bitmap draw"
                    }
                    onLog(
                        "First HTML frame captured · path=" + captureModeLabel +
                            " · " + animationDriver +
                            " · image=" + imageState +
                            " · t=" + animationTime + "s · " +
                            String.format(Locale.US, "%.2f", capture.totalMs) + " ms"
                    )
                }

                val ext = if (transparent) ".png" else ".jpg"
                val name = "frame_" + String.format(Locale.US, "%06d", index + 1) + ext
                val frameFile = File(frameFolder, name)
                if (jpegExecutor != null) {
                    slotFutures[slot] = jpegExecutor.submit<Double> {
                        writeFrameImage(writeBitmap, frameFile, index + 1, transparent)
                    }
                } else {
                    val jpegWriteMs = writeFrameImage(writeBitmap, frameFile, index + 1, transparent)
                    jpegWriteTotalMs += jpegWriteMs
                    jpegWriteMaxMs = maxOf(jpegWriteMaxMs, jpegWriteMs)
                    jpegWriteCount++
                }

                val completedFrames = index + 1
                if (index % maxOf(1, fps) == 0 || index == totalFrames - 1) {
                    val count = completedFrames.toDouble()
                    onLog(
                        "Software frame prep [" + completedFrames + "/" + totalFrames + "] path=" + captureModeLabel + " avg " +
                            "capture=" + String.format(Locale.US, "%.2f", captureTotalMs / count) + " ms " +
                            "(JS=" + String.format(Locale.US, "%.2f", jsApplyTotalMs / count) + ", " +
                            "visual=" + String.format(Locale.US, "%.2f", visualCommitTotalMs / count) + ", " +
                            (if (gpuCaptureActive) {
                                "ImageReader wait=" + String.format(Locale.US, "%.2f", imageWaitTotalMs / count) +
                                    " ms + Bitmap copy=" + String.format(Locale.US, "%.2f", bitmapCopyTotalMs / count)
                            } else {
                                "Bitmap draw/copy=" + String.format(Locale.US, "%.2f", bitmapCopyTotalMs / count)
                            }) + ") · " +
                            (if (gpuCaptureActive) {
                                "ImageReader buffers=new " + imageBufferNewCount +
                                    " / reused " + imageBufferReuseCount + " · "
                            } else "") +
                            "JPEG+disk=" + String.format(Locale.US, "%.2f", jpegWriteTotalMs / maxOf(1, jpegWriteCount)) + " ms · " +
                            "capture max=" + String.format(Locale.US, "%.2f", captureMaxMs) + " ms · " +
                            "JPEG max=" + String.format(Locale.US, "%.2f", jpegWriteMaxMs) + " ms"
                    )
                    val percent = (completedFrames * 60f / totalFrames).toInt()
                    onProgress(
                        percent,
                        (if (gpuCaptureActive) "GPU menyiapkan frame " else "Menyiapkan frame CPU ") +
                            completedFrames + "/" + totalFrames +
                            " · capture " + String.format(Locale.US, "%.0f", capture.totalMs) + " ms"
                    )
                }
            }

            for (s in slotFutures.indices) {
                val f = slotFutures[s] ?: continue
                val lastJpegMs = try {
                    f.get()
                } finally {
                    slotFutures[s] = null
                }
                jpegWriteTotalMs += lastJpegMs
                jpegWriteMaxMs = maxOf(jpegWriteMaxMs, lastJpegMs)
                jpegWriteCount++
            }

            val args = buildArguments(
                frameFolder, output, fps, totalFrames, selectedCodec,
                bitrate, outputFormat, encodePreset, cpuThreads, transparent
            )
            onLog("FFmpeg command: " + args.joinToString(" "))
            onProgress(61, "Encoding " + encoderName(selectedCodec, encodePreset, cpuThreads) + " di CPU")
            if (shouldCancel()) throw RenderCancelledException()
            executeEncode(args, totalFrames, shouldCancel, onLog, onProgress)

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
            try {
                jpegExecutor?.shutdownNow()
                jpegExecutor?.awaitTermination(5, TimeUnit.SECONDS)
            } catch (_: Throwable) { }
            if (frameFolder.exists()) {
                val trashFolder = File(context.cacheDir, "danzku-trash-" + System.nanoTime())
                if (frameFolder.renameTo(trashFolder)) {
                    kotlin.concurrent.thread(isDaemon = true, name = "danzku-frame-cleanup") {
                        trashFolder.deleteRecursively()
                    }
                } else {
                    frameFolder.deleteRecursively()
                }
            }
            bitmaps.forEach { bmp ->
                try { bmp.recycle() } catch (_: Throwable) { }
            }
            try {
                gpuFrameCapture?.release()
            } finally {
                cpuFrameCapture?.let { capture ->
                    try {
                        oldSize?.let { capture.restoreSize(it.first, it.second) }
                    } finally {
                        capture.release()
                    }
                }
            }
        }
    }

    private fun writeFrameImage(bitmap: Bitmap, frameFile: File, frameNumber: Int, transparent: Boolean): Double {
        val startedNs = System.nanoTime()
        val format = if (transparent) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        val quality = if (transparent) 100 else 92
        BufferedOutputStream(FileOutputStream(frameFile), 1024 * 1024).use { stream ->
            if (!bitmap.compress(format, quality, stream)) {
                throw IllegalStateException("Gagal menyimpan frame $frameNumber")
            }
        }
        return (System.nanoTime() - startedNs) / 1_000_000.0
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
        cpuThreads: Int,
        transparent: Boolean
    ): Array<String> {
        val kbps = (bitrate / 1000).coerceAtLeast(100)
        val gop = (fps * 2).coerceAtLeast(2)
        val pattern = if (transparent) "frame_%06d.png" else "frame_%06d.jpg"
        val args = mutableListOf(
            "-hide_banner",
            "-y",
            "-loglevel", "warning",
            "-framerate", fps.toString(),
            "-start_number", "1",
            "-i", File(frameFolder, pattern).absolutePath,
            "-frames:v", totalFrames.toString(),
            "-fps_mode", "cfr",
            "-an",
            "-threads", cpuThreads.coerceAtLeast(0).toString()
        )
        if (transparent) {
            if (outputFormat == "MOV") {
                args.addAll(
                    listOf(
                        "-c:v", "prores_ks",
                        "-profile:v", "4",
                        "-pix_fmt", "yuva444p10le",
                        "-f", "mov",
                        "-movflags", "+faststart"
                    )
                )
            } else {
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
                        "-auto-alt-ref", "0",
                        "-g", gop.toString(),
                        "-b:v", kbps.toString() + "k",
                        "-pix_fmt", "yuva420p",
                        "-f", "webm"
                    )
                )
            }
            args.add(output.absolutePath)
            return args.toTypedArray()
        }

        when (codec) {
            "H.265" -> {
                args.addAll(
                    listOf(
                        "-c:v", "libx265",
                        "-preset", preset,
                        "-g", gop.toString(),
                        "-b:v", kbps.toString() + "k",
                        "-x265-params", "log-level=warning"
                    )
                )
                if (outputFormat == "MP4" || outputFormat == "MOV") {
                    args.addAll(listOf("-tag:v", "hvc1"))
                }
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
                        "-g", gop.toString(),
                        "-b:v", kbps.toString() + "k"
                    )
                )
            }
            else -> {
                args.addAll(
                    listOf(
                        "-c:v", "libx264",
                        "-preset", preset,
                        "-g", gop.toString(),
                        "-b:v", kbps.toString() + "k",
                        "-maxrate", ((kbps * 12) / 10).coerceAtLeast(kbps).toString() + "k",
                        "-bufsize", (kbps * 2).toString() + "k"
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
        shouldCancel: () -> Boolean,
        onLog: (String) -> Unit,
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
                if (!message.isNullOrBlank()) {
                    lastLog.set(message)
                    onLog(message.trimEnd())
                }
            },
            { statistics ->
                val frames = statistics.videoFrameNumber.toInt()
                val pct = (61 + frames * 38L / totalFrames.coerceAtLeast(1)).toInt().coerceIn(61, 99)
                onProgress(pct, "Software encode · " + frames.coerceAtMost(totalFrames) + "/" + totalFrames + " frame")
            }
        )

        val deadlineMs = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(45)
        while (!done.await(250, TimeUnit.MILLISECONDS)) {
            if (shouldCancel()) {
                FFmpegKit.cancel(session.sessionId)
                throw RenderCancelledException()
            }
            if (System.currentTimeMillis() >= deadlineMs) {
                FFmpegKit.cancel(session.sessionId)
                throw IllegalStateException("Software encode melebihi 45 menit dan dihentikan")
            }
        }
        if (shouldCancel()) throw RenderCancelledException()

        val finished = result.get() ?: throw IllegalStateException("FFmpeg tidak mengembalikan hasil sesi")
        onLog("FFmpeg return code: " + finished.returnCode)
        onLog("FFmpeg session id: " + finished.sessionId)
        if (!ReturnCode.isSuccess(finished.returnCode)) {
            val detail = finished.failStackTrace ?: lastLog.get()
            throw IllegalStateException(
                "Software encoder gagal (return code " + finished.returnCode + "). " + detail.take(420)
            )
        }
        onLog("FFmpeg encoding finished; validating output file")
        onProgress(99, "Encoding selesai · memverifikasi file output")
    }

    private fun encoderName(codec: String, preset: String, cpuThreads: Int): String {
        val threadLabel = if (cpuThreads <= 0) "auto threads" else cpuThreads.toString() + " threads"
        val encoder = when (codec) {
            "H.265" -> "libx265 CPU · " + preset
            "ProRes 4444" -> "prores_ks 4444 Alpha"
            "VP9" -> "libvpx-vp9 CPU"
            else -> "libx264 CPU · " + preset
        }
        return encoder + " · " + threadLabel
    }
}

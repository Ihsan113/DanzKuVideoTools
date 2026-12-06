package id.danzku.motionstudio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLExt
import android.opengl.GLES20
import android.opengl.GLES11Ext
import android.opengl.Matrix
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.StatFs
import android.view.Surface
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegSession
import com.arthenica.ffmpegkit.ReturnCode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import android.webkit.WebView
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

data class RenderResult(
    val file: File,
    val encoderName: String,
    val hardwareAccelerated: Boolean,
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrate: Int,
    val outputFormat: String = "MP4",
    val playbackSpeed: Double = 1.0,
    val fallbackReason: String? = null
)

private class HardwareEncoderSetupException(cause: Throwable) :
    IllegalStateException("Hardware encoder gagal saat inisialisasi", cause)

private data class EglFrameMetrics(val textureAcquireMs: Double, val drawMs: Double, val swapMs: Double)

private class HardwareRenderFailureException(cause: Throwable) :
    IllegalStateException(
        "Hardware render gagal. Mode Hardware tidak beralih diam-diam ke Software; mode Auto dapat mengulang ekspor dengan fallback Software.",
        cause
    )

class RenderCancelledException : RuntimeException("Render dibatalkan oleh pengguna")

class VideoRenderer(private val context: Context, private val webView: WebView) {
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
        cpuThreads: Int = 0,
        forceSoftware: Boolean = false,
        forceHardware: Boolean = false,
        transparent: Boolean = false,
        startOffsetSeconds: Double = 0.0,
        durationSecondsOverride: Double? = null,
        skipHardwarePreflight: Boolean = false,
        shouldCancel: () -> Boolean = { false },
        onLog: (String) -> Unit = {},
        onProgress: (Int, String) -> Unit
    ): RenderResult {
        val mime = when (codec) {
            "H.265" -> MediaFormat.MIMETYPE_VIDEO_HEVC
            "VP9" -> MediaFormat.MIMETYPE_VIDEO_VP9
            else -> MediaFormat.MIMETYPE_VIDEO_AVC
        }
        require(!(forceSoftware && forceHardware)) { "Pilih satu render engine saja" }
        require(outputFormat in listOf("MP4", "MOV", "WebM")) { "Format output tidak didukung" }
        require(codec in listOf("H.264", "H.265", "VP9", "ProRes 4444")) { "Codec tidak didukung" }
        require(playbackSpeed in 0.25..4.0) { "Kecepatan video harus 0,25×–4×" }
        require(encodePreset in listOf("ultrafast", "veryfast", "medium")) { "Preset render tidak valid" }

        onLog("Render request · " + width + "×" + height + " · " + seconds + " s · " + fps + " FPS · speed=" + playbackSpeed + "×")
        onLog("Format=" + outputFormat + " · codec=" + codec + " · bitrate=" + bitrate + " · preset=" + encodePreset)
        if (forceSoftware || transparent) {
            onLog(if (transparent) "Engine=Software (Transparent Alpha mode)" else "Engine=Software (forced)")
            onProgress(0, if (transparent) "Mode Transparan · menyiapkan frame PNG Alpha…" else "Software encoder dipilih · tidak mencoba hardware")
            return SoftwareFallbackRenderer(context, webView).render(
                html, width, height, seconds, fps, codec, bitrate, outputFormat,
                playbackSpeed, encodePreset, cpuThreads,
                if (transparent) "Background transparan (Alpha)" else "Software dipilih manual",
                onLog, onProgress, transparent = transparent, startOffsetSeconds = startOffsetSeconds, durationSecondsOverride = durationSecondsOverride, shouldCancel = shouldCancel
            )
        }

        val supportsHardwareContainer = (outputFormat == "MP4" || outputFormat == "MOV") &&
            codec != "VP9" && codec != "ProRes 4444"

        if (forceHardware) {
            require(supportsHardwareContainer) {
                "Mode Hardware mendukung MP4 atau MOV (latar Solid) dengan H.264 atau H.265. Untuk WebM/VP9/Transparan gunakan Auto atau Software."
            }
            onLog("Engine=Hardware (forced) · software codec fallback disabled")
            onProgress(0, "Menyiapkan WebView GPU dan MediaCodec hardware…")
            return try {
                val hwResult = renderHardware(
                    html, width, height, seconds, fps, mime, bitrate, playbackSpeed,
                    onLog = onLog,
                    onProgress = onProgress,
                    frameLimit = null,
                    requireHardwareEncoder = true,
                    startOffsetSeconds = startOffsetSeconds,
                    durationSecondsOverride = durationSecondsOverride,
                    shouldCancel = shouldCancel
                )
                finalizeHardwareContainer(hwResult, outputFormat, codec, shouldCancel, onLog, onProgress)
            } catch (cancelled: RenderCancelledException) {
                throw cancelled
            } catch (hardwareError: Exception) {
                onLog("Forced hardware render failed: " + hardwareError.stackTraceToString())
                if (hardwareError is HardwareRenderFailureException) throw hardwareError
                throw HardwareRenderFailureException(hardwareError)
            }
        }

        if (supportsHardwareContainer) {
            if (skipHardwarePreflight) {
                onLog("Engine=Auto · cached hardware profile, skipping probe")
                onProgress(0, "Hardware siap · mulai render utama")
            } else {
            onLog("Engine=Auto · starting MediaCodec Surface preflight")
            onProgress(0, "Preflight hardware · menguji pipeline Surface dan finalisasi MP4")
            val probeFrames = minOf(2, (seconds * fps).coerceAtLeast(1))
            val probe = try {
                renderHardware(
                    html, width, height, seconds, fps, mime, bitrate, playbackSpeed,
                    onLog = onLog,
                    onProgress = { _, _ -> },
                    frameLimit = probeFrames,
                    requireHardwareEncoder = true,
                    startOffsetSeconds = startOffsetSeconds,
                    durationSecondsOverride = durationSecondsOverride,
                    shouldCancel = shouldCancel
                )
            } catch (cancelled: RenderCancelledException) {
                throw cancelled
            } catch (preflightError: Exception) {
                val reason = preflightError.cause?.message ?: preflightError.message
                    ?: "Preflight hardware tidak berhasil"
                onLog("Hardware preflight failed: " + preflightError.stackTraceToString())
                onProgress(
                    0,
                    "Preflight hardware gagal · mulai CPU dari frame pertama"
                )
                return SoftwareFallbackRenderer(context, webView).render(
                    html, width, height, seconds, fps, codec, bitrate, outputFormat,
                    playbackSpeed, encodePreset, cpuThreads, reason, onLog, onProgress, startOffsetSeconds = startOffsetSeconds, durationSecondsOverride = durationSecondsOverride, shouldCancel = shouldCancel
                )
            }

            onLog("Hardware preflight passed · temporary probe deleted")
            probe.file.delete()
            if (shouldCancel()) throw RenderCancelledException()
            onProgress(0, "Preflight berhasil · render utama dikunci ke hardware")
            }
            return try {
                val hwResult = renderHardware(
                    html, width, height, seconds, fps, mime, bitrate, playbackSpeed,
                    onLog = onLog,
                    onProgress = onProgress,
                    frameLimit = null,
                    requireHardwareEncoder = true,
                    startOffsetSeconds = startOffsetSeconds,
                    durationSecondsOverride = durationSecondsOverride,
                    shouldCancel = shouldCancel
                )
                finalizeHardwareContainer(hwResult, outputFormat, codec, shouldCancel, onLog, onProgress)
            } catch (cancelled: RenderCancelledException) {
                throw cancelled
            } catch (mainRenderError: Exception) {
                onLog("Auto hardware render failed after successful preflight: " + mainRenderError.stackTraceToString())
                val reason = mainRenderError.cause?.message ?: mainRenderError.message
                    ?: "Hardware gagal saat render utama"
                onLog("Auto fallback · restarting the full export with FFmpeg software from frame 1")
                onProgress(0, "Hardware gagal · mengulang ekspor dari awal dengan Software")
                SoftwareFallbackRenderer(context, webView).render(
                    html, width, height, seconds, fps, codec, bitrate, outputFormat,
                    playbackSpeed, encodePreset, cpuThreads, reason, onLog, onProgress, startOffsetSeconds = startOffsetSeconds, durationSecondsOverride = durationSecondsOverride, shouldCancel = shouldCancel
                )
            }
        }

        onLog("Selected pipeline requires software encoder for " + outputFormat + " / " + codec)
        return SoftwareFallbackRenderer(context, webView).render(
            html, width, height, seconds, fps, codec, bitrate, outputFormat,
            playbackSpeed, encodePreset, cpuThreads, null, onLog, onProgress, startOffsetSeconds = startOffsetSeconds, durationSecondsOverride = durationSecondsOverride, shouldCancel = shouldCancel
        )
    }

    private fun finalizeHardwareContainer(
        hwResult: RenderResult,
        outputFormat: String,
        codec: String,
        shouldCancel: () -> Boolean,
        onLog: (String) -> Unit,
        onProgress: (Int, String) -> Unit
    ): RenderResult {
        if (outputFormat != "MOV") return hwResult
        val mp4File = hwResult.file
        if (shouldCancel()) {
            mp4File.delete()
            throw RenderCancelledException()
        }
        val availableBytes = StatFs(context.cacheDir.absolutePath).availableBytes
        val neededBytes = mp4File.length() + 16L * 1024L * 1024L
        if (availableBytes < neededBytes) {
            mp4File.delete()
            throw IllegalStateException("Storage sementara tidak cukup untuk membungkus MOV.")
        }
        val movFile = File(context.cacheDir, "danzku-hw-" + System.currentTimeMillis() + ".mov")
        val args = mutableListOf(
            "-hide_banner", "-y", "-loglevel", "warning",
            "-i", mp4File.absolutePath,
            "-c:v", "copy",
            "-an"
        )
        if (codec == "H.265") {
            args.addAll(listOf("-tag:v", "hvc1"))
        }
        args.addAll(listOf("-f", "mov", "-movflags", "+faststart", movFile.absolutePath))
        onLog("Hybrid MOV remux: " + args.joinToString(" "))
        onProgress(98, "Membungkus container MOV (-c:v copy)…")

        val done = CountDownLatch(1)
        val resultRef = AtomicReference<FFmpegSession?>(null)
        val lastLog = AtomicReference("")
        val session = FFmpegKit.executeWithArgumentsAsync(
            args.toTypedArray(),
            { completed ->
                resultRef.set(completed)
                done.countDown()
            },
            { log ->
                val msg = log.message
                if (!msg.isNullOrBlank()) {
                    lastLog.set(msg)
                    onLog(msg.trimEnd())
                }
            },
            { }
        )

        val deadlineMs = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(5)
        try {
            while (!done.await(200, TimeUnit.MILLISECONDS)) {
                if (shouldCancel()) {
                    FFmpegKit.cancel(session.sessionId)
                    throw RenderCancelledException()
                }
                if (System.currentTimeMillis() >= deadlineMs) {
                    FFmpegKit.cancel(session.sessionId)
                    throw IllegalStateException("Remux MOV melebihi 5 menit dan dihentikan")
                }
            }
            if (shouldCancel()) throw RenderCancelledException()
            val finished = resultRef.get() ?: throw IllegalStateException("FFmpeg remux MOV tidak mengembalikan sesi")
            if (!ReturnCode.isSuccess(finished.returnCode) || !movFile.exists() || movFile.length() < 1024L) {
                val detail = finished.failStackTrace ?: lastLog.get()
                throw IllegalStateException("Remux MOV gagal (code " + finished.returnCode + "): " + detail.take(300))
            }
            mp4File.delete()
            onProgress(100, "Render MOV hardware selesai")
            return hwResult.copy(
                file = movFile,
                outputFormat = "MOV",
                encoderName = hwResult.encoderName + " → MOV remux"
            )
        } catch (t: Throwable) {
            mp4File.delete()
            movFile.delete()
            throw t
        }
    }

    private fun renderHardware(
        html: String, width: Int, height: Int, seconds: Int, fps: Int,
        mime: String, bitrate: Int, playbackSpeed: Double,
        onLog: (String) -> Unit,
        onProgress: (Int, String) -> Unit,
        frameLimit: Int? = null,
        requireHardwareEncoder: Boolean = false,
        startOffsetSeconds: Double = 0.0,
        durationSecondsOverride: Double? = null,
        shouldCancel: () -> Boolean = { false }
    ): RenderResult {
        require(width >= 320 && height >= 320 && width % 2 == 0 && height % 2 == 0) { "Dimensi harus minimal 320 px dan genap" }
        val effectiveSeconds = (durationSecondsOverride ?: seconds.toDouble()).coerceIn(0.5, 30.0)
        require(effectiveSeconds in 0.5..30.0) { "Durasi lokal harus 0,5–30 detik" }
        require(fps in 1..60) { "FPS harus antara 1 dan 60" }
        require(bitrate in 500_000..100_000_000) { "Bitrate harus antara 0,5–100 Mbps" }
        require(mime == MediaFormat.MIMETYPE_VIDEO_AVC || mime == MediaFormat.MIMETYPE_VIDEO_HEVC) { "Codec belum didukung" }

        var frameCapture: WebViewSurfaceCapture? = null
        var codec: MediaCodec? = null
        var inputSurface: Surface? = null
        var egl: EglSurfaceRenderer? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var trackIndex = -1
        var codecStarted = false
        val output = File(context.cacheDir, "danzku-" + System.currentTimeMillis() + ".mp4")

        try {
            onLog("Preparing hardware-accelerated WebView SurfaceTexture and encoder Surface")
            val encoder = try {
                createSurfaceEncoder(width, height, fps, bitrate, mime, requireHardwareEncoder, onLog)
            } catch (setupError: Throwable) {
                throw HardwareEncoderSetupException(setupError)
            }
            onLog("Selected encoder: " + encoder.info.name + " · hardware=" + encoder.hardware)
            codec = encoder.codec
            inputSurface = encoder.surface
            codecStarted = true
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val activeEgl = EglSurfaceRenderer(inputSurface, width, height)
            egl = activeEgl
            val activeFrameCapture = WebViewSurfaceCapture(
                context = context,
                outputSurface = activeEgl.captureSurface,
                width = width,
                height = height,
                currentFrameSerial = { activeEgl.currentFrameSerial() },
                awaitFrameAfter = { serial, timeout -> activeEgl.awaitFrameAfter(serial, timeout) }
            )
            frameCapture = activeFrameCapture
            // Ignore any blank/attach-time buffer emitted before the project HTML is loaded.
            val surfaceSerialBeforeHtml = activeEgl.currentFrameSerial()
            activeFrameCapture.loadHtml(html)
            check(activeEgl.awaitFrameAfter(surfaceSerialBeforeHtml, 10_000L)) {
                "Timeout menunggu buffer HTML awal GPU WebView · expectedAfter=" +
                    surfaceSerialBeforeHtml + " · latestSerial=" + activeEgl.currentFrameSerial()
            }
            activeEgl.consumePendingFrames()
            onLog(
                "Initial GPU SurfaceTexture buffer ready · serial=" +
                    activeEgl.currentFrameSerial()
            )
            onLog("WebView export capture=GPU SurfaceTexture · no 4K Bitmap readback/upload · texture reuse enabled")

            val requestedFrames = kotlin.math.round(effectiveSeconds * fps).toInt().coerceAtLeast(1)
            val totalFrames = frameLimit?.coerceIn(1, requestedFrames) ?: requestedFrames
            val info = MediaCodec.BufferInfo()
            var captureTotalMs = 0.0
            var captureMaxMs = 0.0
            var jsApplyTotalMs = 0.0
            var visualCommitTotalMs = 0.0
            var surfaceWaitTotalMs = 0.0
            var surfaceBufferUpdateCount = 0
            var surfaceBufferReuseCount = 0
            var textureAcquireTotalMs = 0.0
            var gpuDrawTotalMs = 0.0
            var eglSwapTotalMs = 0.0
            var drainTotalMs = 0.0
            for (index in 0 until totalFrames) {
                if (shouldCancel()) throw RenderCancelledException()
                // Use frame-index rational time directly; do not quantize via microseconds first.
                val ptsNs = Math.round(index * 1_000_000_000.0 / fps)
                val capture = activeFrameCapture.captureFrame(
                    startOffsetSeconds + index.toDouble() / fps * playbackSpeed,
                    frameIndex = index
                )
                captureTotalMs += capture.totalMs
                captureMaxMs = maxOf(captureMaxMs, capture.totalMs)
                jsApplyTotalMs += capture.jsApplyMs
                visualCommitTotalMs += capture.visualCommitMs
                surfaceWaitTotalMs += capture.surfaceWaitMs
                if (capture.surfaceBufferUpdated) {
                    surfaceBufferUpdateCount++
                } else {
                    surfaceBufferReuseCount++
                }
                if (index == 0) {
                    onLog(
                        "First GPU WebView frame ready · " +
                            String.format(Locale.US, "%.2f", capture.totalMs) + " ms · " +
                            "SurfaceTexture=" +
                            (if (capture.surfaceBufferUpdated) "new buffer" else "reused initial buffer")
                    )
                }

                val eglMetrics = activeEgl.drawSurfaceFrame(ptsNs)
                textureAcquireTotalMs += eglMetrics.textureAcquireMs
                gpuDrawTotalMs += eglMetrics.drawMs
                eglSwapTotalMs += eglMetrics.swapMs

                val drainStartedNs = System.nanoTime()
                val state = drain(codec, muxer, info, false, trackIndex, muxerStarted)
                drainTotalMs += (System.nanoTime() - drainStartedNs) / 1_000_000.0
                trackIndex = state.track
                muxerStarted = state.started

                val completedFrames = index + 1
                if (index % maxOf(1, fps) == 0 || index == totalFrames - 1) {
                    val count = completedFrames.toDouble()
                    onLog(
                        "GPU frame timing [" + completedFrames + "/" + totalFrames + "] avg " +
                            "capture=" + String.format(Locale.US, "%.2f", captureTotalMs / count) + " ms " +
                            "(JS=" + String.format(Locale.US, "%.2f", jsApplyTotalMs / count) + ", " +
                            "visual=" + String.format(Locale.US, "%.2f", visualCommitTotalMs / count) + ", " +
                            "SurfaceTexture wait=" + String.format(Locale.US, "%.2f", surfaceWaitTotalMs / count) + ") · " +
                            "SurfaceTexture buffers=new " + surfaceBufferUpdateCount +
                            " / reused " + surfaceBufferReuseCount + " · " +
                            "texture acquire=" + String.format(Locale.US, "%.2f", textureAcquireTotalMs / count) + " ms · " +
                            "GL draw=" + String.format(Locale.US, "%.2f", gpuDrawTotalMs / count) + " ms · " +
                            "EGL swap=" + String.format(Locale.US, "%.2f", eglSwapTotalMs / count) + " ms · " +
                            "codec drain=" + String.format(Locale.US, "%.2f", drainTotalMs / count) + " ms · " +
                            "capture max=" + String.format(Locale.US, "%.2f", captureMaxMs) + " ms"
                    )
                    val framePercent = (completedFrames * 94f / totalFrames).toInt().coerceIn(1, 94)
                    onProgress(framePercent, "GPU WebView frame " + completedFrames + "/" + totalFrames + " · " + encoder.info.name)
                }
            }

            onLog("All frames submitted · sending encoder EOS")
            onProgress(95, "Semua frame terkirim · finalisasi hardware encoder")
            codec.signalEndOfInputStream()
            var eos = false
            var idle = 0
            while (!eos && idle < 600) {
                val state = drain(codec, muxer, info, true, trackIndex, muxerStarted)
                trackIndex = state.track
                muxerStarted = state.started
                eos = state.eos
                if (!eos) idle++
            }
            if (!eos) throw IllegalStateException("Encoder hardware tidak mengirim tanda akhir video")
            if (!muxerStarted || trackIndex < 0) throw IllegalStateException("Encoder hardware tidak menghasilkan track MP4")

            onProgress(98, "Menutup file MP4 hardware")
            muxer.stop()
            muxerStarted = false
            val minimumOutputBytes = if (frameLimit != null) 64L else 1024L
            if (!output.exists() || output.length() < minimumOutputBytes) {
                throw IllegalStateException("MP4 hardware tidak valid setelah finalisasi")
            }
            onLog("Hardware output validated · " + output.length() + " bytes")
            if (frameLimit == null) onProgress(100, "Render hardware selesai · MP4 terverifikasi")
            return RenderResult(output, encoder.info.name, encoder.hardware, width, height, fps, bitrate, "MP4", playbackSpeed)
        } catch (t: Throwable) {
            onLog("Hardware pipeline exception: " + t.stackTraceToString())
            output.delete()
            if (t is HardwareEncoderSetupException || t is HardwareRenderFailureException) throw t
            throw HardwareRenderFailureException(t)
        } finally {
            // Stop the virtual display/presentation before its EGL SurfaceTexture is released.
            try { frameCapture?.release() } catch (_: Throwable) { }
            try { egl?.release() } catch (_: Throwable) { }
            try { if (codecStarted) codec?.stop() } catch (_: Throwable) { }
            try { codec?.release() } catch (_: Throwable) { }
            try { inputSurface?.release() } catch (_: Throwable) { }
            try { if (muxerStarted) muxer?.stop() } catch (_: Throwable) { }
            try { muxer?.release() } catch (_: Throwable) { }
        }
    }

    private data class EncoderChoice(val codec: MediaCodec, val surface: Surface, val info: MediaCodecInfo, val hardware: Boolean)

    private fun createSurfaceEncoder(
        width: Int, height: Int, fps: Int, bitrate: Int, mime: String,
        requireHardwareEncoder: Boolean,
        onLog: (String) -> Unit
    ): EncoderChoice {
        data class Candidate(
            val info: MediaCodecInfo,
            val hw: Boolean,
            val sizeRateSupported: Boolean,
            val bitrateSupported: Boolean,
            val bitrateMode: Int?
        )
        val candidates = mutableListOf<Candidate>()
        for (info in MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos) {
            if (!info.isEncoder || info.supportedTypes.none { it.equals(mime, true) }) continue
            try {
                val caps = info.getCapabilitiesForType(mime)
                if (!caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)) {
                    onLog("Skipping encoder without Surface input: " + info.name)
                    continue
                }
                val video = caps.videoCapabilities
                if (video == null) {
                    onLog("Skipping encoder without video capability metadata: " + info.name)
                    continue
                }
                // Several vendor MediaCodec implementations under-report their advertised capabilities.
                // Rank those declarations, but let configure/start be the final support test.
                val sizeRateOk = try {
                    video.areSizeAndRateSupported(width, height, fps.toDouble())
                } catch (_: Throwable) {
                    false
                }
                val bitrateOk = try {
                    video.bitrateRange.contains(bitrate)
                } catch (_: Throwable) {
                    false
                }
                val hw = if (Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated else
                    !(info.name.startsWith("OMX.google.", true) || info.name.startsWith("c2.android.", true))
                if (requireHardwareEncoder && !hw) {
                    onLog("Skipping non-hardware encoder: " + info.name)
                    continue
                }

                val encoderCaps = caps.encoderCapabilities
                val bitrateMode: Int? = when {
                    encoderCaps.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR) ->
                        MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
                    encoderCaps.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR) ->
                        MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                    encoderCaps.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ) ->
                        MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ
                    else -> null // Keep the candidate; vendor encoders may accept their default bitrate mode.
                }
                candidates.add(Candidate(info, hw, sizeRateOk, bitrateOk, bitrateMode))
                onLog(
                    "Encoder candidate · " + info.name +
                        " · hardware=" + hw +
                        " · advertisedSizeFps=" + sizeRateOk +
                        " · advertisedBitrate=" + bitrateOk +
                        " · surface=true"
                )
            } catch (inspectionError: Throwable) {
                onLog("Encoder capability inspection failed: " + info.name + " · " +
                    (inspectionError.message ?: inspectionError.javaClass.simpleName))
            }
        }
        onLog("Surface encoder candidates discovered: " + candidates.size)
        if (candidates.isEmpty()) {
            val requirement = if (requireHardwareEncoder) " hardware" else ""
            throw IllegalStateException("Tidak ada encoder" + requirement + " Surface untuk " + mime + ". Codec ini atau resolusi/FPS/bitrate tidak didukung perangkat.")
        }

        val ordered = candidates.sortedWith(
            compareByDescending<Candidate> { it.hw }
                .thenByDescending { it.sizeRateSupported }
                .thenByDescending { it.bitrateSupported }
        )
        val errors = mutableListOf<String>()
        for (candidate in ordered) {
            var mediaCodec: MediaCodec? = null
            var surface: Surface? = null
            try {
                val format = MediaFormat.createVideoFormat(mime, width, height).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                    candidate.bitrateMode?.let { setInteger(MediaFormat.KEY_BITRATE_MODE, it) }
                }
                onLog(
                    "Trying encoder candidate: " + candidate.info.name +
                        " · hardware=" + candidate.hw +
                        " · advertisedSizeFps=" + candidate.sizeRateSupported +
                        " · advertisedBitrate=" + candidate.bitrateSupported +
                        " · bitrateMode=" + (candidate.bitrateMode?.toString() ?: "platform-default")
                )
                mediaCodec = MediaCodec.createByCodecName(candidate.info.name)
                mediaCodec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                surface = mediaCodec.createInputSurface()
                mediaCodec.start()
                return EncoderChoice(mediaCodec, surface, candidate.info, candidate.hw)
            } catch (t: Throwable) {
                onLog("Encoder candidate failed: " + candidate.info.name + " · " + (t.message ?: t.javaClass.simpleName))
                errors.add(candidate.info.name + ": " + (t.message ?: t.javaClass.simpleName))
                try { surface?.release() } catch (_: Throwable) { }
                try { mediaCodec?.release() } catch (_: Throwable) { }
            }
        }
        throw IllegalStateException(
            "Semua encoder Surface gagal di " + width + "×" + height + " @ " + fps + " FPS. " +
                errors.take(3).joinToString(" | ")
        )
    }

    private data class DrainState(val track: Int, val started: Boolean, val eos: Boolean)

    private fun drain(
        codec: MediaCodec, muxer: MediaMuxer, info: MediaCodec.BufferInfo,
        end: Boolean, oldTrack: Int, oldStarted: Boolean
    ): DrainState {
        var track = oldTrack
        var started = oldStarted
        var loops = 0
        while (loops++ < 300) {
            val index = codec.dequeueOutputBuffer(info, if (end) 10_000L else 0L)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> return DrainState(track, started, false)
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (started) throw IllegalStateException("Format encoder berubah setelah muxer dimulai")
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    started = true
                }
                index == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                index >= 0 -> {
                    val buffer = codec.getOutputBuffer(index)
                    try {
                        if (buffer != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            if (!started || track < 0) throw IllegalStateException("Muxer belum siap")
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            muxer.writeSampleData(track, buffer, info)
                        }
                        val eos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        codec.releaseOutputBuffer(index, false)
                        if (eos) return DrainState(track, started, true)
                    } catch (t: Throwable) {
                        try { codec.releaseOutputBuffer(index, false) } catch (_: Throwable) { }
                        throw t
                    }
                }
            }
        }
        return DrainState(track, started, false)
    }
}

private class EglSurfaceRenderer(surface: Surface, private val width: Int, private val height: Int) {
    private var display = EGL14.EGL_NO_DISPLAY
    private var eglContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface = EGL14.EGL_NO_SURFACE
    private var program = 0
    private var sourceTextureId = 0
    private lateinit var sourceTexture: SurfaceTexture
    lateinit var captureSurface: Surface
        private set
    private lateinit var vertices: FloatBuffer
    private val textureMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private var posHandle = 0
    private var uvHandle = 0
    private var textureHandle = 0
    private var textureMatrixHandle = 0

    private val frameLock = ReentrantLock()
    private val frameAvailable = frameLock.newCondition()
    private var frameSerial = 0L
    private var consumedFrameSerial = 0L
    private var lastFrameAvailableAtNs = 0L
    private var frameCallbackThread: HandlerThread? = null

    init {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(display != EGL14.EGL_NO_DISPLAY) { "EGL display tidak tersedia" }
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "EGL gagal diinisialisasi" }
        val attrs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, 0x3142, 1, EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, count, 0) && count[0] > 0) { "Tidak ada EGL config encoder" }
        val contextAttrs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, contextAttrs, 0)
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "Gagal membuat EGL context" }
        eglSurface = EGL14.eglCreateWindowSurface(display, configs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
        check(eglSurface != EGL14.EGL_NO_SURFACE) { "Gagal membuat EGL surface" }
        check(EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext)) { "Gagal mengaktifkan EGL" }

        val extensions = GLES20.glGetString(GLES20.GL_EXTENSIONS).orEmpty()
        check(extensions.contains("GL_OES_EGL_image_external")) {
            "GPU tidak mendukung GL_OES_EGL_image_external untuk capture SurfaceTexture"
        }
        program = createProgram(VERTEX, FRAGMENT)
        posHandle = GLES20.glGetAttribLocation(program, "aPosition")
        uvHandle = GLES20.glGetAttribLocation(program, "aTexCoord")
        textureHandle = GLES20.glGetUniformLocation(program, "uTexture")
        textureMatrixHandle = GLES20.glGetUniformLocation(program, "uTexMatrix")
        check(posHandle >= 0 && uvHandle >= 0 && textureHandle >= 0 && textureMatrixHandle >= 0) {
            "Shader GPU SurfaceTexture tidak lengkap"
        }

        // Use conventional OpenGL texture coordinates here. SurfaceTexture's
        // getTransformMatrix() already maps them to the producer's correct orientation;
        // manually flipping V as well can invert WebView output on VirtualDisplay.
        val data = floatArrayOf(
            -1f,-1f,0f,0f, 1f,-1f,1f,0f, -1f,1f,0f,1f,
            -1f,1f,0f,1f, 1f,-1f,1f,0f, 1f,1f,1f,1f
        )
        vertices = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vertices.put(data).position(0)

        val textureIds = IntArray(1)
        GLES20.glGenTextures(1, textureIds, 0)
        sourceTextureId = textureIds[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, sourceTextureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val maxTextureSize = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTextureSize, 0)
        check(width <= maxTextureSize[0] && height <= maxTextureSize[0]) {
            "Resolusi " + width + "×" + height + " melebihi batas tekstur GPU " + maxTextureSize[0] + " px"
        }

        sourceTexture = SurfaceTexture(sourceTextureId)
        sourceTexture.setDefaultBufferSize(width, height)
        captureSurface = Surface(sourceTexture)

        // SurfaceTexture only needs its callback to signal the render worker;
        // it must not depend on UI/main-thread scheduling. updateTexImage() remains
        // exclusively on the EGL render thread where this texture context is current.
        val callbackThread = HandlerThread("DanzKu-SurfaceTexture-Callback")
        callbackThread.start()
        frameCallbackThread = callbackThread
        sourceTexture.setOnFrameAvailableListener(
            {
                frameLock.withLock {
                    frameSerial += 1L
                    lastFrameAvailableAtNs = System.nanoTime()
                    frameAvailable.signalAll()
                }
            },
            Handler(callbackThread.looper)
        )
        GLES20.glViewport(0, 0, width, height)
    }

    fun currentFrameSerial(): Long = frameLock.withLock { frameSerial }

    fun consumePendingFrames() {
        check(EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext)) { "EGL context hilang" }
        val availableSerial = currentFrameSerial()
        val delta = (availableSerial - consumedFrameSerial).coerceIn(0L, 4L).toInt()
        repeat(delta) {
            sourceTexture.updateTexImage()
            sourceTexture.getTransformMatrix(textureMatrix)
        }
        consumedFrameSerial = availableSerial
    }

    /**
     * Wait for a newer VirtualDisplay buffer. Static/repeated frames reuse the
     * last acquired SurfaceTexture image once the wait expires.
     */
    fun awaitFrameAfter(serial: Long, timeoutMillis: Long): Boolean {
        return frameLock.withLock {
            var remainingNanos = TimeUnit.MILLISECONDS.toNanos(timeoutMillis.coerceAtLeast(0L))
            while (frameSerial <= serial) {
                if (remainingNanos <= 0L) return@withLock false
                remainingNanos = frameAvailable.awaitNanos(remainingNanos)
            }
            true
        }
    }

    fun drawSurfaceFrame(ptsNs: Long): EglFrameMetrics {
        check(EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext)) { "EGL context hilang" }

        val acquireStartedNs = System.nanoTime()
        val availableSerial = currentFrameSerial()
        if (availableSerial > consumedFrameSerial) {
            val delta = (availableSerial - consumedFrameSerial).coerceIn(1L, 4L).toInt()
            repeat(delta) {
                sourceTexture.updateTexImage()
            }
            sourceTexture.getTransformMatrix(textureMatrix)
            consumedFrameSerial = availableSerial
        }
        // With no new buffer, keep sampling the last OES texture while submitting
        // a fresh encoder frame using this frame's own presentation timestamp.
        val textureAcquireMs = (System.nanoTime() - acquireStartedNs) / 1_000_000.0

        GLES20.glViewport(0, 0, width, height)
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, sourceTextureId)
        GLES20.glUniform1i(textureHandle, 0)
        GLES20.glUniformMatrix4fv(textureMatrixHandle, 1, false, textureMatrix, 0)

        val drawStartedNs = System.nanoTime()
        vertices.position(0)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 16, vertices)
        vertices.position(2)
        GLES20.glEnableVertexAttribArray(uvHandle)
        GLES20.glVertexAttribPointer(uvHandle, 2, GLES20.GL_FLOAT, false, 16, vertices)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glDisableVertexAttribArray(uvHandle)
        val drawMs = (System.nanoTime() - drawStartedNs) / 1_000_000.0

        val swapStartedNs = System.nanoTime()
        check(EGLExt.eglPresentationTimeANDROID(display, eglSurface, ptsNs)) { "Gagal set timestamp frame" }
        check(EGL14.eglSwapBuffers(display, eglSurface)) { "GPU gagal mengirim frame ke encoder" }
        val swapMs = (System.nanoTime() - swapStartedNs) / 1_000_000.0
        return EglFrameMetrics(textureAcquireMs, drawMs, swapMs)
    }

    fun release() {
        if (display != EGL14.EGL_NO_DISPLAY) {
            try { sourceTexture.setOnFrameAvailableListener(null) } catch (_: Throwable) { }
            try { frameCallbackThread?.quitSafely() } catch (_: Throwable) { }
            frameCallbackThread = null
            try { captureSurface.release() } catch (_: Throwable) { }
            try { sourceTexture.release() } catch (_: Throwable) { }
            try { EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT) } catch (_: Throwable) { }
            if (sourceTextureId != 0) GLES20.glDeleteTextures(1, intArrayOf(sourceTextureId), 0)
            if (program != 0) GLES20.glDeleteProgram(program)
            if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, eglSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, eglContext)
            EGL14.eglTerminate(display)
            display = EGL14.EGL_NO_DISPLAY
        }
    }

    private fun createProgram(vs: String, fs: String): Int {
        val vertex = shader(GLES20.GL_VERTEX_SHADER, vs)
        val fragment = shader(GLES20.GL_FRAGMENT_SHADER, fs)
        val id = GLES20.glCreateProgram()
        GLES20.glAttachShader(id, vertex)
        GLES20.glAttachShader(id, fragment)
        GLES20.glLinkProgram(id)
        val status = IntArray(1)
        GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, status, 0)
        GLES20.glDeleteShader(vertex)
        GLES20.glDeleteShader(fragment)
        check(status[0] == GLES20.GL_TRUE) { "GPU shader link gagal: " + GLES20.glGetProgramInfoLog(id) }
        return id
    }

    private fun shader(type: Int, source: String): Int {
        val id = GLES20.glCreateShader(type)
        GLES20.glShaderSource(id, source)
        GLES20.glCompileShader(id)
        val status = IntArray(1)
        GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] != GLES20.GL_TRUE) {
            val log = GLES20.glGetShaderInfoLog(id)
            GLES20.glDeleteShader(id)
            throw IllegalStateException("GPU shader error: " + log)
        }
        return id
    }

    companion object {
        private const val VERTEX = """
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vTexCoord;
            void main(){ gl_Position=aPosition; vTexCoord=aTexCoord; }
        """
        private const val FRAGMENT = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTexCoord;
            uniform samplerExternalOES uTexture;
            uniform mat4 uTexMatrix;
            void main(){
                vec2 uv = (uTexMatrix * vec4(vTexCoord, 0.0, 1.0)).xy;
                gl_FragColor = texture2D(uTexture, uv);
            }
        """
    }
}

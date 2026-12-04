package id.danzku.motionstudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class VideoRenderer(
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
        onProgress: (Int, String) -> Unit
    ): File {
        require(width % 2 == 0 && height % 2 == 0) { "Resolusi harus genap untuk YUV 4:2:0" }
        require(seconds in 1..30) { "Durasi lokal harus 1–30 detik" }
        require(fps in 24..60) { "Frame rate tidak didukung" }

        waitForHtml(html)
        val codecChoice = chooseEncoder(width, height, fps)
        val codecInfo = codecChoice.first
        val colorFormat = codecChoice.second
        val codec = MediaCodec.createByCodecName(codecInfo.name)

        val output = File(context.cacheDir, "danzku-render-" + System.currentTimeMillis() + ".mp4")
        if (output.exists()) output.delete()

        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var trackIndex = -1
        var originalWidth = 0
        var originalHeight = 0
        var codecStarted = false

        try {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrateFor(width, height))
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            codecStarted = true
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val sizeLatch = CountDownLatch(1)
            val sizeRef = AtomicReference<Pair<Int, Int>?>()
            main.post {
                originalWidth = webView.width
                originalHeight = webView.height
                sizeRef.set(originalWidth to originalHeight)
                webView.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
                )
                webView.layout(0, 0, width, height)
                sizeLatch.countDown()
            }
            if (!sizeLatch.await(10, TimeUnit.SECONDS)) throw IllegalStateException("WebView tidak siap untuk capture")

            val frames = seconds * fps
            val info = MediaCodec.BufferInfo()
            for (frame in 0 until frames) {
                seekAnimations(frame.toDouble() / fps)
                val bitmap = captureFrame(width, height)
                try {
                    val yuv = bitmapToYuv420(bitmap, width, height, colorFormat)
                    queueFrame(codec, yuv, frame * 1_000_000L / fps)
                } finally {
                    bitmap.recycle()
                }
                drain(codec, muxer, info, false) { index, started ->
                    if (index >= 0) trackIndex = index
                    if (started) muxerStarted = true
                }
                val percent = ((frame + 1) * 100f / frames).toInt()
                onProgress(percent, codecInfo.name)
            }

            var inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
            var tries = 0
            while (inputIndex < 0 && tries++ < 100) {
                drain(codec, muxer, info, false) { index, started ->
                    if (index >= 0) trackIndex = index
                    if (started) muxerStarted = true
                }
                inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
            }
            if (inputIndex < 0) throw IllegalStateException("Encoder tidak menerima end-of-stream")
            codec.queueInputBuffer(inputIndex, 0, 0, frames * 1_000_000L / fps, MediaCodec.BUFFER_FLAG_END_OF_STREAM)

            var eos = false
            var idle = 0
            while (!eos && idle < 400) {
                val result = drain(codec, muxer, info, true) { index, started ->
                    if (index >= 0) trackIndex = index
                    if (started) muxerStarted = true
                }
                eos = result
                if (!eos) idle++
            }
            if (!eos) throw IllegalStateException("Encoder tidak menyelesaikan MP4")
            if (!muxerStarted || trackIndex < 0) throw IllegalStateException("Encoder tidak menghasilkan track video")
            return output
        } catch (t: Throwable) {
            output.delete()
            throw t
        } finally {
            try {
                if (originalWidth > 0 && originalHeight > 0) {
                    val restore = CountDownLatch(1)
                    main.post {
                        webView.measure(
                            View.MeasureSpec.makeMeasureSpec(originalWidth, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(originalHeight, View.MeasureSpec.EXACTLY)
                        )
                        webView.layout(0, 0, originalWidth, originalHeight)
                        restore.countDown()
                    }
                    restore.await(3, TimeUnit.SECONDS)
                }
            } catch (_: Throwable) { }
            try { if (codecStarted) codec.stop() } catch (_: Throwable) { }
            try { codec.release() } catch (_: Throwable) { }
            try { if (muxerStarted) muxer?.stop() } catch (_: Throwable) { }
            try { muxer?.release() } catch (_: Throwable) { }
        }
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
        Thread.sleep(450)
    }

    private fun seekAnimations(timeSeconds: Double) {
        val latch = CountDownLatch(1)
        main.post {
            try {
                val script = "(function(t) {" +
                    "try {" +
                    "document.getAnimations({subtree:true}).forEach(function(a){try{a.pause();a.currentTime=t*1000;}catch(e){}});" +
                    "window.__DANZKU_RENDER_TIME__=t;" +
                    "window.dispatchEvent(new CustomEvent('danzku:frame',{detail:{time:t}}));" +
                    "} catch(e) {}" +
                    "return true;" +
                    "})(" + timeSeconds.toString() + ");"
                webView.evaluateJavascript(script) { latch.countDown() }
            } catch (_: Throwable) {
                latch.countDown()
            }
        }
        if (!latch.await(5, TimeUnit.SECONDS)) {
            throw IllegalStateException("Timeout saat mengatur waktu animasi HTML")
        }
    }

    private fun captureFrame(width: Int, height: Int): Bitmap {
        val result = AtomicReference<Bitmap?>()
        val latch = CountDownLatch(1)
        main.post {
            try {
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                webView.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
                )
                webView.layout(0, 0, width, height)
                webView.draw(Canvas(bitmap))
                result.set(bitmap)
            } catch (t: Throwable) {
                result.set(null)
            } finally {
                latch.countDown()
            }
        }
        if (!latch.await(20, TimeUnit.SECONDS)) throw IllegalStateException("Timeout saat mengambil frame dari WebView")
        return result.get() ?: throw IllegalStateException("Gagal mengambil frame WebView")
    }

    private fun chooseEncoder(width: Int, height: Int, fps: Int): Pair<MediaCodecInfo, Int> {
        val candidates = mutableListOf<Pair<MediaCodecInfo, Int>>()
        val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        for (info in codecs) {
            if (!info.isEncoder) continue
            val type = info.supportedTypes.firstOrNull { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) } ?: continue
            try {
                val caps = info.getCapabilitiesForType(type)
                val video = caps.videoCapabilities
                if (video == null || !video.areSizeAndRateSupported(width, height, fps.toDouble())) continue
                val color: Int
                if (caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar)) {
                    color = MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
                } else if (caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar)) {
                    color = MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
                } else {
                    continue
                }
                candidates.add(info to color)
            } catch (_: Throwable) { }
        }
        if (candidates.isEmpty()) {
            throw IllegalStateException("Tidak ada encoder H.264 dengan input YUV yang mendukung " + width + "×" + height + " @ " + fps + " fps. Gunakan resolusi lebih rendah atau render 4K lewat cloud.")
        }
        return candidates.sortedBy {
            if (android.os.Build.VERSION.SDK_INT >= 29 && it.first.isHardwareAccelerated) 0 else 1
        }.first()
    }

    private fun queueFrame(codec: MediaCodec, yuv: ByteArray, ptsUs: Long) {
        var index = codec.dequeueInputBuffer(TIMEOUT_US)
        var attempts = 0
        while (index < 0 && attempts++ < 100) {
            Thread.sleep(2)
            index = codec.dequeueInputBuffer(TIMEOUT_US)
        }
        if (index < 0) throw IllegalStateException("Input encoder penuh; coba durasi lebih pendek atau resolusi lebih rendah")
        val buffer = codec.getInputBuffer(index) ?: throw IllegalStateException("Input buffer encoder tidak tersedia")
        buffer.clear()
        if (buffer.remaining() < yuv.size) {
            codec.queueInputBuffer(index, 0, 0, ptsUs, 0)
            throw IllegalStateException("Ukuran input encoder terlalu kecil (" + buffer.remaining() + " byte; dibutuhkan " + yuv.size + ")")
        }
        buffer.put(yuv)
        codec.queueInputBuffer(index, 0, yuv.size, ptsUs, 0)
    }

    private fun drain(
        codec: MediaCodec,
        muxer: MediaMuxer?,
        info: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        onState: (trackIndex: Int, muxerStarted: Boolean) -> Unit
    ): Boolean {
        var loops = 0
        while (loops++ < 1000) {
            val outputIndex = codec.dequeueOutputBuffer(info, if (endOfStream) TIMEOUT_US else 0)
            when {
                outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) return false
                    return false
                }
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (muxer == null) throw IllegalStateException("Muxer tidak tersedia")
                    val track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    onState(track, true)
                }
                outputIndex == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                outputIndex >= 0 -> {
                    val encoded = codec.getOutputBuffer(outputIndex)
                    if (encoded != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        val started = try {
                            encoded.position(info.offset)
                            encoded.limit(info.offset + info.size)
                            muxer?.writeSampleData(0, encoded, info)
                            true
                        } catch (_: Throwable) {
                            false
                        }
                        if (!started) {
                            codec.releaseOutputBuffer(outputIndex, false)
                            throw IllegalStateException("Gagal menulis sample video ke MP4")
                        }
                    }
                    val eos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    codec.releaseOutputBuffer(outputIndex, false)
                    if (eos) return true
                }
            }
        }
        return false
    }

    private fun bitmapToYuv420(bitmap: Bitmap, width: Int, height: Int, colorFormat: Int): ByteArray {
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val ySize = width * height
        val out = ByteArray(ySize + ySize / 2)
        for (row in 0 until height) {
            val rowBase = row * width
            for (col in 0 until width) {
                val color = pixels[rowBase + col]
                val r = (color shr 16) and 255
                val g = (color shr 8) and 255
                val b = color and 255
                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                out[rowBase + col] = y.coerceIn(0, 255).toByte()
            }
        }

        val semiPlanar = colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
        val uOffset = ySize
        val vOffset = if (semiPlanar) -1 else ySize + ySize / 4
        var chroma = 0
        for (row in 0 until height step 2) {
            for (col in 0 until width step 2) {
                var sumU = 0
                var sumV = 0
                for (dy in 0..1) for (dx in 0..1) {
                    val color = pixels[(row + dy) * width + col + dx]
                    val r = (color shr 16) and 255
                    val g = (color shr 8) and 255
                    val b = color and 255
                    sumU += (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    sumV += (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                }
                val u = (sumU / 4).toByte()
                val v = (sumV / 4).toByte()
                if (semiPlanar) {
                    out[uOffset + chroma++] = u
                    out[uOffset + chroma++] = v
                } else {
                    out[uOffset + chroma] = u
                    out[vOffset + chroma] = v
                    chroma++
                }
            }
        }
        return out
    }

    private fun bitrateFor(width: Int, height: Int): Int {
        val pixels = width.toLong() * height.toLong()
        return when {
            pixels >= 3_000_000L -> 22_000_000
            pixels >= 2_000_000L -> 14_000_000
            else -> 7_000_000
        }
    }

    companion object {
        private const val TIMEOUT_US = 10_000L
    }
}

package id.danzku.motionstudio

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var preview: WebView
    private lateinit var editor: EditText
    private lateinit var sizeSpinner: Spinner
    private lateinit var ratioSpinner: Spinner
    private lateinit var codecSpinner: Spinner
    private lateinit var durationSpinner: Spinner
    private lateinit var fpsInput: EditText
    private lateinit var bitrateInput: EditText
    private lateinit var customRatioRow: LinearLayout
    private lateinit var customSizeRow: LinearLayout
    private lateinit var ratioN: EditText
    private lateinit var ratioD: EditText
    private lateinit var customWidth: EditText
    private lateinit var customHeight: EditText
    private lateinit var bitrateSeek: SeekBar
    private lateinit var bitrateLabel: TextView
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var renderButton: Button
    private lateinit var cloudButton: Button

    private val prefs by lazy { getSharedPreferences("motion-studio", MODE_PRIVATE) }
    private val bg = Color.rgb(7, 13, 24)
    private val cardColor = Color.rgb(15, 26, 42)
    private val fieldColor = Color.rgb(9, 18, 31)
    private val cyan = Color.rgb(67, 215, 231)
    private val blue = Color.rgb(51, 137, 245)
    private val ink = Color.rgb(235, 244, 252)
    private val muted = Color.rgb(139, 158, 180)

    private val sampleHtml = """<!doctype html>
<html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<style>
*{box-sizing:border-box}html,body{margin:0;width:100%;height:100%;overflow:hidden}
body{font-family:Arial,sans-serif;color:#fff;background:#09172b;display:grid;place-items:center}
.bg{position:absolute;inset:0;background:linear-gradient(135deg,#0b2340,#123e5c,#071327);background-size:220% 220%;animation:move 8s ease infinite}
.orb{position:absolute;width:48vw;height:48vw;border-radius:50%;background:radial-gradient(circle at 34% 30%,#d7fcff,#38cce0 35%,#155a96 72%);box-shadow:0 0 9vw #18bddd77;animation:float 5s ease-in-out infinite}
.copy{position:relative;z-index:2;text-align:center;padding:7vw}
.kicker{font-size:clamp(10px,2.2vw,22px);letter-spacing:.35em;color:#8beef7;text-transform:uppercase}
h1{font-size:clamp(36px,8vw,106px);line-height:.94;margin:18px 0;font-weight:800;letter-spacing:-.06em}
p{font-size:clamp(14px,2.5vw,28px);color:#c9dced;margin:0}
.rule{width:100px;height:3px;margin:26px auto;background:#6fe9f5;border-radius:9px;animation:pulse 1.8s ease-in-out infinite alternate}
@keyframes move{50%{background-position:100% 50%}}
@keyframes float{50%{transform:translateY(-7%) scale(1.05)}}
@keyframes pulse{to{transform:scaleX(1.3);opacity:.6}}
</style></head>
<body><div class="bg"></div><div class="orb"></div><main class="copy"><div class="kicker">DanzKu Motion Studio</div><h1>Small Motion.<br>Big Ideas.</h1><div class="rule"></div><p>Build your next visual story.</p></main></body></html>"""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility = 0
        buildUi()
        editor.setText(prefs.getString("html", sampleHtml) ?: sampleHtml)
        refreshPreview()
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            clipToPadding = false
        }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(28))
        }
        scroll.addView(page)
        setContentView(scroll)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(54), dp(54)))
        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        titleBox.addView(label("DANZKU", 11, cyan, true))
        titleBox.addView(label("Motion Studio", 23, ink, true))
        header.addView(titleBox)
        header.addView(label("BETA 0.2", 10, muted, true))
        page.addView(header)
        page.addView(space(18))

        val previewCard = card()
        previewCard.addView(sectionHead("PREVIEW", "LIVE HTML"))
        preview = WebView(this).apply {
            setBackgroundColor(Color.rgb(8, 17, 29))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = false
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
        }
        val previewFrame = FrameLayout(this).apply {
            background = rounded(Color.rgb(8, 17, 29), 16)
            clipToOutline = true
        }
        previewFrame.addView(preview, FrameLayout.LayoutParams(-1, dp(220)))
        previewCard.addView(previewFrame)
        page.addView(previewCard)
        page.addView(space(12))

        val editorCard = card()
        editorCard.addView(sectionHead("HTML / CSS / JS", "SOURCE"))
        editor = EditText(this).apply {
            setTextColor(ink)
            setHintTextColor(muted)
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = 7
            maxLines = 12
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(fieldColor, 14)
            setHorizontallyScrolling(false)
        }
        editorCard.addView(editor, LinearLayout.LayoutParams(-1, dp(160)))
        val editorActions = horizontal()
        val update = button("Update preview", true)
        update.setOnClickListener { refreshPreview(); toast("Preview diperbarui") }
        val importButton = button("Import HTML", false)
        importButton.setOnClickListener { importHtml() }
        editorActions.addView(update, LinearLayout.LayoutParams(0, dp(42), 1f))
        editorActions.addView(spaceWidth(8))
        editorActions.addView(importButton, LinearLayout.LayoutParams(0, dp(42), 1f))
        editorCard.addView(space(10))
        editorCard.addView(editorActions)
        page.addView(editorCard)
        page.addView(space(12))

        val presetCard = card()
        presetCard.addView(sectionHead("QUICK PRESETS", "ONE TAP"))
        presetCard.addView(chips(arrayOf("Fast", "Balanced", "High Detail")) { name ->
            when (name) {
                "Fast" -> applyPreset(0, 0, 30, 5, 0)
                "Balanced" -> applyPreset(1, 0, 30, 12, 0)
                else -> applyPreset(3, 0, 30, 35, 0)
            }
        })
        page.addView(presetCard)
        page.addView(space(12))

        val settings = card()
        settings.addView(sectionHead("OUTPUT", "MP4"))
        settings.addView(label("Resolution", 12, muted, true))
        sizeSpinner = spinner(arrayOf("720p", "1080p", "2K", "4K", "Custom"))
        settings.addView(sizeSpinner, LinearLayout.LayoutParams(-1, dp(46)))
        settings.addView(space(8))
        settings.addView(chips(arrayOf("720p", "1080p", "2K", "4K", "Custom")) { value ->
            val index = when (value) { "720p" -> 0; "1080p" -> 1; "2K" -> 2; "4K" -> 3; else -> 4 }
            sizeSpinner.setSelection(index)
            updateCustomRows()
        })
        customSizeRow = horizontal().apply {
            visibility = View.GONE
            addView(numberField("Width", "3840"), LinearLayout.LayoutParams(0, dp(44), 1f))
            addView(spaceWidth(8))
            addView(numberField("Height", "2160"), LinearLayout.LayoutParams(0, dp(44), 1f))
        }
        customWidth = customSizeRow.getChildAt(0) as EditText
        customHeight = customSizeRow.getChildAt(2) as EditText
        settings.addView(space(8))
        settings.addView(customSizeRow)
        settings.addView(space(10))

        settings.addView(label("Aspect ratio", 12, muted, true))
        ratioSpinner = spinner(arrayOf("16:9  Landscape", "9:16  Portrait", "1:1  Square", "4:5  Portrait", "21:9  Cinematic", "Custom"))
        settings.addView(ratioSpinner, LinearLayout.LayoutParams(-1, dp(46)))
        customRatioRow = horizontal().apply {
            visibility = View.GONE
            addView(numberField("Ratio width", "16"), LinearLayout.LayoutParams(0, dp(42), 1f))
            addView(spaceWidth(8))
            addView(numberField("Ratio height", "9"), LinearLayout.LayoutParams(0, dp(42), 1f))
        }
        ratioN = customRatioRow.getChildAt(0) as EditText
        ratioD = customRatioRow.getChildAt(2) as EditText
        settings.addView(space(8))
        settings.addView(customRatioRow)
        settings.addView(space(8))
        settings.addView(chips(arrayOf("16:9", "9:16", "1:1", "4:5", "21:9")) { ratio ->
            val index = when (ratio) {
                "16:9" -> 0; "9:16" -> 1; "1:1" -> 2; "4:5" -> 3; else -> 4
            }
            ratioSpinner.setSelection(index)
            updateCustomRows()
        })
        sizeSpinner.onItemSelectedListener = simpleSelection { updateCustomRows() }
        ratioSpinner.onItemSelectedListener = simpleSelection { updateCustomRows() }
        page.addView(settings)
        page.addView(space(12))

        val motion = card()
        motion.addView(sectionHead("FRAME RATE", "FPS"))
        fpsInput = numberField("FPS", "30")
        motion.addView(fpsInput, LinearLayout.LayoutParams(-1, dp(44)))
        motion.addView(space(8))
        motion.addView(chips(arrayOf("24", "25", "30", "50", "60")) { fpsInput.setText(it) })
        page.addView(motion)
        page.addView(space(12))

        val quality = card()
        quality.addView(sectionHead("VIDEO BITRATE", "Mbps"))
        bitrateInput = numberField("Bitrate Mbps", "12")
        bitrateLabel = label("12 Mbps", 13, cyan, true)
        val bitrateHeader = horizontal()
        bitrateHeader.addView(label("Target bitrate", 12, muted, true), LinearLayout.LayoutParams(0, -2, 1f))
        bitrateHeader.addView(bitrateLabel)
        quality.addView(bitrateHeader)
        quality.addView(space(8))
        bitrateSeek = SeekBar(this).apply {
            max = 99
            progress = 11
            progressTintList = android.content.res.ColorStateList.valueOf(cyan)
            thumbTintList = android.content.res.ColorStateList.valueOf(cyan)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                    val mbps = value + 1
                    bitrateLabel.text = mbps.toString() + " Mbps"
                    if (fromUser) bitrateInput.setText(mbps.toString())
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        quality.addView(bitrateSeek, LinearLayout.LayoutParams(-1, dp(34)))
        quality.addView(bitrateInput, LinearLayout.LayoutParams(-1, dp(44)))
        quality.addView(space(8))
        quality.addView(chips(arrayOf("4", "8", "12", "20", "35", "45")) {
            bitrateInput.setText(it)
            bitrateSeek.progress = (it.toIntOrNull() ?: 12).coerceIn(1, 100) - 1
        })
        page.addView(quality)
        page.addView(space(12))

        val codecCard = card()
        codecCard.addView(sectionHead("ENCODER", "HARDWARE FIRST"))
        codecSpinner = spinner(arrayOf("H.264 / AVC", "H.265 / HEVC"))
        codecCard.addView(codecSpinner, LinearLayout.LayoutParams(-1, dp(46)))
        codecCard.addView(space(10))
        codecCard.addView(label("H.264 kompatibel luas. HEVC biasanya lebih hemat bitrate, jika encoder perangkat mendukungnya.", 11, muted, false))
        page.addView(codecCard)
        page.addView(space(12))

        val durationCard = card()
        durationCard.addView(sectionHead("DURATION", "SECONDS"))
        durationSpinner = spinner(arrayOf("5 seconds", "10 seconds", "15 seconds", "20 seconds", "30 seconds"))
        durationCard.addView(durationSpinner, LinearLayout.LayoutParams(-1, dp(46)))
        page.addView(durationCard)
        page.addView(space(14))

        renderButton = button("Render on this phone", true).apply {
            textSize = 15f
            setOnClickListener { renderLocal() }
        }
        page.addView(renderButton, LinearLayout.LayoutParams(-1, dp(54)))
        page.addView(space(8))
        cloudButton = button("Optional: Cloud render", false).apply {
            setOnClickListener { showCloudDialog() }
        }
        page.addView(cloudButton, LinearLayout.LayoutParams(-1, dp(44)))
        page.addView(space(12))

        val stateCard = card()
        stateCard.addView(sectionHead("RENDER STATUS", "DEVICE ENCODER"))
        status = label("Ready · Choose a preset or customize every setting.", 12, ink, false)
        stateCard.addView(status)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(cyan)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(36, 55, 75))
            visibility = View.GONE
        }
        stateCard.addView(space(10))
        stateCard.addView(progress, LinearLayout.LayoutParams(-1, dp(5)))
        page.addView(stateCard)
        page.addView(space(12))
        page.addView(label("Local render: OpenGL ES → MediaCodec Surface. Hardware encoder is preferred; software codec is a fallback when Android exposes it.", 11, muted, false))
        page.addView(space(8))
        page.addView(label("No license system · No account required for local rendering", 11, muted, false))
    }

    private fun applyPreset(size: Int, ratio: Int, fps: Int, mbps: Int, codec: Int) {
        sizeSpinner.setSelection(size)
        ratioSpinner.setSelection(ratio)
        fpsInput.setText(fps.toString())
        bitrateInput.setText(mbps.toString())
        bitrateSeek.progress = mbps.coerceIn(1, 100) - 1
        codecSpinner.setSelection(codec)
        updateCustomRows()
        toast("Preset diterapkan")
    }

    private fun updateCustomRows() {
        customSizeRow.visibility = if (sizeSpinner.selectedItemPosition == 4) View.VISIBLE else View.GONE
        customRatioRow.visibility = if (ratioSpinner.selectedItemPosition == 5 && sizeSpinner.selectedItemPosition != 4) View.VISIBLE else View.GONE
    }

    private fun resolveSize(): Pair<Int, Int> {
        if (sizeSpinner.selectedItemPosition == 4) {
            val w = customWidth.text.toString().toIntOrNull() ?: 0
            val h = customHeight.text.toString().toIntOrNull() ?: 0
            require(w >= 320 && h >= 320) { "Custom width dan height minimal 320 px" }
            require(w % 2 == 0 && h % 2 == 0) { "Width dan height harus genap" }
            return w to h
        }
        val longEdge = when (sizeSpinner.selectedItemPosition) {
            0 -> 1280; 1 -> 1920; 2 -> 2560; else -> 3840
        }
        val ratio = when (ratioSpinner.selectedItemPosition) {
            0 -> 16 to 9
            1 -> 9 to 16
            2 -> 1 to 1
            3 -> 4 to 5
            4 -> 21 to 9
            else -> {
                val n = ratioN.text.toString().toIntOrNull() ?: 0
                val d = ratioD.text.toString().toIntOrNull() ?: 0
                require(n in 1..100 && d in 1..100) { "Custom aspect ratio harus 1–100" }
                n to d
            }
        }
        val w: Int
        val h: Int
        if (ratio.first >= ratio.second) {
            w = longEdge
            h = longEdge.toLong().times(ratio.second).div(ratio.first).toInt()
        } else {
            w = longEdge.toLong().times(ratio.first).div(ratio.second).toInt()
            h = longEdge
        }
        return (w / 2 * 2) to (h / 2 * 2)
    }

    private fun getFps(): Int {
        val value = fpsInput.text.toString().toIntOrNull() ?: 0
        require(value in 1..60) { "FPS harus 1–60" }
        return value
    }

    private fun getDurationSeconds(): Int =
        arrayOf(5, 10, 15, 20, 30)[durationSpinner.selectedItemPosition.coerceIn(0, 4)]

    private fun getBitrate(): Int {
        val mbps = bitrateInput.text.toString().toIntOrNull() ?: 0
        require(mbps in 1..100) { "Bitrate harus 1–100 Mbps" }
        return mbps * 1_000_000
    }

    private fun selectedMime(): String =
        if (codecSpinner.selectedItemPosition == 1) android.media.MediaFormat.MIMETYPE_VIDEO_HEVC
        else android.media.MediaFormat.MIMETYPE_VIDEO_AVC

    private fun refreshPreview() {
        val html = editor.text.toString()
        if (html.isBlank()) return
        prefs.edit().putString("html", html).apply()
        preview.loadDataWithBaseURL("https://appassets.androidplatform.net/", html, "text/html", "UTF-8", null)
    }

    private fun renderLocal() {
        val html = editor.text.toString()
        if (html.isBlank()) { toast("HTML masih kosong"); return }
        val dimensions: Pair<Int, Int>
        val fps: Int
        val bitrate: Int
        try {
            dimensions = resolveSize()
            fps = getFps()
            bitrate = getBitrate()
        } catch (e: IllegalArgumentException) {
            toast(e.message ?: "Pengaturan tidak valid")
            return
        }
        val seconds = getDurationSeconds()
        val mime = selectedMime()
        prefs.edit().putString("html", html).apply()
        preview.loadDataWithBaseURL("https://appassets.androidplatform.net/", html, "text/html", "UTF-8", null)
        setRendering(true, "Menyiapkan GPU Surface dan encoder…")
        thread(name = "local-surface-render") {
            try {
                val result = VideoRenderer(this, preview).render(
                    html, dimensions.first, dimensions.second, seconds, fps, mime, bitrate
                ) { percent, encoder ->
                    runOnUiThread {
                        progress.progress = percent
                        status.text = "Rendering " + percent + "% · " + encoder
                    }
                }
                val saved = saveVideo(result.file)
                runOnUiThread {
                    val mode = if (result.hardwareAccelerated) "Hardware" else "Software fallback"
                    setRendering(false, "Selesai · " + result.width + "×" + result.height + " · " +
                        result.fps + " FPS · " + mode + " · " + result.encoderName + " · " +
                        (result.bitrate / 1_000_000) + " Mbps")
                    Toast.makeText(this, "Video tersimpan: " + saved.second, Toast.LENGTH_LONG).show()
                }
            } catch (t: Throwable) {
                runOnUiThread {
                    setRendering(false, "Render gagal · " + (t.message ?: t.javaClass.simpleName))
                    Toast.makeText(this, "Render gagal. Periksa status di bawah.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun showCloudDialog() {
        val token = EditText(this).apply {
            hint = "GitHub fine-grained token"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(ink)
            setHintTextColor(muted)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(fieldColor, 12)
        }
        val message = label("Opsional. Untuk render lewat GitHub Actions, token perlu izin Actions: Read and write. Token tidak disimpan aplikasi.", 12, muted, false)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(message)
            addView(space(12))
            addView(token, LinearLayout.LayoutParams(-1, dp(48)))
        }
        val dialog = AlertDialog.Builder(this).setTitle("Cloud render (opsional)").setView(box)
            .setNegativeButton("Batal", null).setPositiveButton("Kirim", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = token.text.toString().trim()
                if (value.isBlank()) { token.error = "Token diperlukan"; return@setOnClickListener }
                val html = editor.text.toString()
                if (html.toByteArray(Charsets.UTF_8).size > 55_000) {
                    token.error = "HTML melebihi batas 55 KB"
                    return@setOnClickListener
                }
                val dims: Pair<Int, Int>
                val fps: Int
                val bitrate: Int
                try { dims = resolveSize(); fps = getFps(); bitrate = getBitrate() }
                catch (e: Exception) { token.error = e.message; return@setOnClickListener }
                dialog.dismiss()
                dispatchCloud(value, html, dims.first, dims.second, fps, bitrate)
            }
        }
        dialog.show()
    }

    private fun dispatchCloud(token: String, html: String, width: Int, height: Int, fps: Int, bitrate: Int) {
        val seconds = (durationSpinner.selectedItemPosition + 1) * 5
        setRendering(true, "Mengirim render ke GitHub Actions…")
        thread(name = "cloud-render") {
            try {
                CloudRenderClient.dispatch(token, html, width, height, fps, seconds, bitrate)
                runOnUiThread {
                    setRendering(false, "Job cloud dikirim · " + width + "×" + height + " · " + fps + " FPS")
                    AlertDialog.Builder(this).setTitle("Render dikirim")
                        .setMessage("Buka GitHub Actions untuk memantau render dan mengunduh MP4.")
                        .setNegativeButton("Nanti", null)
                        .setPositiveButton("Buka Actions") { _, _ ->
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Ihsan113/DanzKuVideoTools/actions/workflows/cloud-render.yml")))
                        }.show()
                }
            } catch (t: Throwable) {
                runOnUiThread { setRendering(false, "Cloud render gagal · " + (t.message ?: "Periksa token")) }
            }
        }
    }

    private fun saveVideo(source: File): Pair<Uri?, String> {
        val name = "DanzKu_" + System.currentTimeMillis() + ".mp4"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/DanzKu Motion Studio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Gagal membuat file video")
            contentResolver.openOutputStream(uri)?.use { out ->
                FileInputStream(source).use { input -> input.copyTo(out) }
            } ?: throw IllegalStateException("Gagal menulis file video")
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
            source.delete()
            return uri to "Movies/DanzKu Motion Studio/" + name
        }
        val folder = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir
        val target = File(folder, name)
        FileInputStream(source).use { input -> FileOutputStream(target).use { input.copyTo(it) } }
        source.delete()
        return null to target.absolutePath
    }

    private fun importHtml() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/html"
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, 4102)
    }

    @Deprecated("Legacy result callback for Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 4102 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8).use { reader ->
                    editor.setText(reader?.readText() ?: "")
                    refreshPreview()
                }
            } catch (t: Throwable) { toast("Gagal membuka HTML: " + t.message) }
        }
    }

    private fun spinner(values: Array<String>): Spinner {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, values)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        return Spinner(this).apply {
            this.adapter = adapter
            setPadding(dp(8), 0, dp(8), 0)
            background = rounded(fieldColor, 12)
        }
    }

    private fun numberField(hint: String, initial: String): EditText =
        EditText(this).apply {
            this.hint = hint
            setText(initial)
            setTextColor(ink)
            setHintTextColor(muted)
            textSize = 13f
            inputType = InputType.TYPE_CLASS_NUMBER
            isSingleLine = true
            setPadding(dp(12), 0, dp(12), 0)
            background = rounded(fieldColor, 12)
        }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(14), dp(14), dp(14))
        background = rounded(cardColor, 20)
    }

    private fun sectionHead(left: String, right: String): View {
        val row = horizontal()
        row.setPadding(0, 0, 0, dp(12))
        row.addView(label(left, 11, cyan, true), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(label(right, 10, muted, true))
        return row
    }

    private fun chips(values: Array<String>, selected: String? = null, onSelect: (String) -> Unit): View {
        val line = horizontal()
        for (value in values) {
            val pill = Button(this).apply {
                text = value
                textSize = 11f
                isAllCaps = false
                minWidth = dp(48)
                minimumHeight = dp(38)
                setPadding(dp(10), 0, dp(10), 0)
                setTextColor(if (value == selected) bg else ink)
                background = rounded(if (value == selected) cyan else fieldColor, 22)
                stateListAnimator = null
                setOnClickListener { onSelect(value) }
            }
            val params = LinearLayout.LayoutParams(-2, dp(38))
            params.marginEnd = dp(7)
            line.addView(pill, params)
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(line)
        }
    }

    private fun horizontal() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun button(text: String, primary: Boolean) = Button(this).apply {
        this.text = text
        textSize = 12f
        isAllCaps = false
        setTextColor(if (primary) Color.rgb(4, 23, 31) else ink)
        background = rounded(if (primary) cyan else Color.rgb(31, 48, 69), 15)
        minimumHeight = dp(42)
        stateListAnimator = null
    }

    private fun label(text: String, size: Int, color: Int, bold: Boolean) = TextView(this).apply {
        this.text = text
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        includeFontPadding = false
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun simpleSelection(action: () -> Unit) =
        object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) = action()
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

    private fun space(height: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(height)) }
    private fun spaceWidth(width: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(width), 1) }
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private fun setRendering(active: Boolean, message: String) {
        renderButton.isEnabled = !active
        cloudButton.isEnabled = !active
        renderButton.alpha = if (active) 0.55f else 1f
        cloudButton.alpha = if (active) 0.55f else 1f
        progress.visibility = if (active) View.VISIBLE else View.GONE
        if (!active) progress.progress = 0
        status.text = message
    }
}

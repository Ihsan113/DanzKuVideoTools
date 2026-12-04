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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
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
    private lateinit var editorPanel: LinearLayout
    private lateinit var editorToggle: Button

    private lateinit var customSizeRow: LinearLayout
    private lateinit var customRatioRow: LinearLayout
    private lateinit var customFpsRow: LinearLayout
    private lateinit var customSpeedRow: LinearLayout

    private lateinit var customWidth: EditText
    private lateinit var customHeight: EditText
    private lateinit var ratioNumerator: EditText
    private lateinit var ratioDenominator: EditText
    private lateinit var fpsInput: EditText
    private lateinit var bitrateInput: EditText
    private lateinit var speedInput: EditText
    private lateinit var durationSpinner: Spinner

    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var renderButton: Button

    private val groupButtons = mutableMapOf<String, MutableList<Pair<String, Button>>>()
    private val groupSelections = mutableMapOf<String, String>()

    private var selectedFormat = "MP4"
    private var selectedResolution = "1080p"
    private var selectedRatio = "16:9"
    private var selectedCodec = "Auto"
    private var selectedFps = "30"
    private var selectedVideoSpeed = "1×"
    private var selectedRenderSpeed = "Balanced"
    private var renderInProgress = false

    private val prefs by lazy { getSharedPreferences("motion-studio", MODE_PRIVATE) }
    private val background = Color.rgb(7, 13, 24)
    private val cardColor = Color.rgb(15, 26, 42)
    private val fieldColor = Color.rgb(9, 18, 31)
    private val cyan = Color.rgb(78, 216, 231)
    private val textPrimary = Color.rgb(237, 245, 252)
    private val textSecondary = Color.rgb(143, 160, 180)
    private val selectedFill = Color.rgb(43, 77, 91)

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
        window.statusBarColor = background
        window.navigationBarColor = background
        window.decorView.systemUiVisibility = 0
        buildUi()
        editor.setText(prefs.getString("html", sampleHtml) ?: sampleHtml)
        refreshPreview()
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(this@MainActivity.background)
            isFillViewport = true
            clipToPadding = false
        }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(26))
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
        header.addView(logo, LinearLayout.LayoutParams(dp(48), dp(48)))
        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        titleBox.addView(label("DANZKU", 10, cyan, true))
        titleBox.addView(label("Motion Studio", 22, textPrimary, true))
        header.addView(titleBox)
        header.addView(label("0.4.0", 11, textSecondary, true))
        page.addView(header)
        page.addView(space(8))
        page.addView(label("Create · Edit · Render", 12, textSecondary, false))
        page.addView(space(12))

        val previewCard = card()
        val previewHeader = horizontal()
        previewHeader.addView(label("Preview", 15, textPrimary, true), LinearLayout.LayoutParams(0, -2, 1f))
        val updatePreview = smallTextButton("Refresh")
        updatePreview.setOnClickListener { refreshPreview(); toast("Preview diperbarui") }
        previewHeader.addView(updatePreview)
        previewCard.addView(previewHeader)
        previewCard.addView(space(10))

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
        previewFrame.addView(preview, FrameLayout.LayoutParams(-1, dp(224)))
        previewCard.addView(previewFrame)
        page.addView(previewCard)
        page.addView(space(10))

        val sourceCard = card()
        editorToggle = button("Edit HTML / CSS / JavaScript", false)
        editorToggle.setOnClickListener {
            editorPanel.visibility = if (editorPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            editorToggle.text = if (editorPanel.visibility == View.VISIBLE) "Hide source editor" else "Edit HTML / CSS / JavaScript"
        }
        sourceCard.addView(editorToggle, LinearLayout.LayoutParams(-1, dp(42)))
        editorPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        editor = EditText(this).apply {
            setTextColor(textPrimary)
            setHintTextColor(textSecondary)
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
        editorPanel.addView(space(10))
        editorPanel.addView(editor, LinearLayout.LayoutParams(-1, dp(175)))
        val sourceActions = horizontal()
        val update = button("Update preview", true)
        update.setOnClickListener { refreshPreview(); toast("Preview diperbarui") }
        val importButton = button("Import .html", false)
        importButton.setOnClickListener { importHtml() }
        sourceActions.addView(update, LinearLayout.LayoutParams(0, dp(42), 1f))
        sourceActions.addView(spaceWidth(8))
        sourceActions.addView(importButton, LinearLayout.LayoutParams(0, dp(42), 1f))
        editorPanel.addView(space(8))
        editorPanel.addView(sourceActions)
        sourceCard.addView(editorPanel)
        page.addView(sourceCard)
        page.addView(space(10))

        val presetCard = card()
        presetCard.addView(sectionHead("QUICK PRESETS", "ONE TAP"))
        addChoiceGroup(presetCard, "quickPreset", listOf("Fast", "Balanced", "Quality"), "Balanced") {
            applyPreset(it)
        }
        page.addView(presetCard)
        page.addView(space(10))

        val exportCard = card()
        exportCard.addView(sectionHead("EXPORT", "ON-DEVICE"))
        exportCard.addView(label("Output format", 12, textSecondary, true))
        addChoiceGroup(exportCard, "format", listOf("MP4", "WebM", "MOV"), selectedFormat) {
            selectedFormat = it
            if (it == "WebM") {
                selectedCodec = "VP9"
                setChoice("codec", "VP9")
            } else if (selectedCodec == "VP9") {
                selectedCodec = "Auto"
                setChoice("codec", "Auto")
            }
        }
        exportCard.addView(space(12))

        exportCard.addView(label("Resolution", 12, textSecondary, true))
        addChoiceGroup(
            exportCard, "resolution",
            listOf("720p", "1080p", "2K", "4K", "Custom"),
            selectedResolution
        ) {
            selectedResolution = it
            updateCustomRows()
        }
        customSizeRow = horizontal().apply {
            visibility = View.GONE
        }
        customWidth = numberField("Width px", "3840")
        customHeight = numberField("Height px", "2160")
        customSizeRow.addView(customWidth, LinearLayout.LayoutParams(0, dp(42), 1f))
        customSizeRow.addView(spaceWidth(8))
        customSizeRow.addView(customHeight, LinearLayout.LayoutParams(0, dp(42), 1f))
        exportCard.addView(space(8))
        exportCard.addView(customSizeRow)
        exportCard.addView(space(12))

        exportCard.addView(label("Aspect ratio", 12, textSecondary, true))
        addChoiceGroup(
            exportCard, "ratio",
            listOf("16:9", "9:16", "1:1", "4:5", "21:9", "Custom"),
            selectedRatio
        ) {
            selectedRatio = it
            updateCustomRows()
        }
        customRatioRow = horizontal().apply { visibility = View.GONE }
        ratioNumerator = numberField("Width", "16")
        ratioDenominator = numberField("Height", "9")
        customRatioRow.addView(ratioNumerator, LinearLayout.LayoutParams(0, dp(42), 1f))
        customRatioRow.addView(spaceWidth(8))
        customRatioRow.addView(ratioDenominator, LinearLayout.LayoutParams(0, dp(42), 1f))
        exportCard.addView(space(8))
        exportCard.addView(customRatioRow)
        exportCard.addView(space(12))

        exportCard.addView(label("Frame rate", 12, textSecondary, true))
        addChoiceGroup(exportCard, "fps", listOf("24", "30", "60", "Custom"), selectedFps) {
            selectedFps = it
            customFpsRow.visibility = if (it == "Custom") View.VISIBLE else View.GONE
            if (it != "Custom") fpsInput.setText(it)
        }
        customFpsRow = horizontal().apply { visibility = View.GONE }
        fpsInput = numberField("Custom FPS (1–60)", "30")
        customFpsRow.addView(fpsInput, LinearLayout.LayoutParams(-1, dp(42)))
        exportCard.addView(space(8))
        exportCard.addView(customFpsRow)
        exportCard.addView(space(12))

        val bitrateHeader = horizontal()
        bitrateHeader.addView(label("Video bitrate", 12, textSecondary, true), LinearLayout.LayoutParams(0, -2, 1f))
        bitrateHeader.addView(label("Mbps", 11, textSecondary, false))
        exportCard.addView(bitrateHeader)
        bitrateInput = numberField("1–100 Mbps", "12")
        exportCard.addView(space(6))
        exportCard.addView(bitrateInput, LinearLayout.LayoutParams(-1, dp(42)))
        exportCard.addView(space(7))
        addChoiceGroup(exportCard, "bitrate", listOf("8", "12", "20", "35", "45"), "12") {
            bitrateInput.setText(it)
        }
        exportCard.addView(space(12))

        exportCard.addView(label("Kecepatan video", 12, textSecondary, true))
        addChoiceGroup(
            exportCard, "videoSpeed",
            listOf("0.5×", "0.75×", "1×", "1.25×", "1.5×", "2×", "Custom"),
            selectedVideoSpeed
        ) {
            selectedVideoSpeed = it
            customSpeedRow.visibility = if (it == "Custom") View.VISIBLE else View.GONE
            if (it != "Custom") speedInput.setText(it.replace("×", ""))
        }
        customSpeedRow = horizontal().apply { visibility = View.GONE }
        speedInput = decimalField("Custom speed (0.25–4.0)", "1.0")
        customSpeedRow.addView(speedInput, LinearLayout.LayoutParams(-1, dp(42)))
        exportCard.addView(space(8))
        exportCard.addView(customSpeedRow)
        exportCard.addView(space(12))

        exportCard.addView(label("Kecepatan proses render", 12, textSecondary, true))
        addChoiceGroup(
            exportCard, "renderSpeed",
            listOf("Fast", "Balanced", "Quality"),
            selectedRenderSpeed
        ) {
            selectedRenderSpeed = it
        }
        exportCard.addView(space(5))
        exportCard.addView(label("Fast = x264 ultrafast · Balanced = veryfast · Quality = medium", 10, textSecondary, false))
        exportCard.addView(space(12))

        exportCard.addView(label("Video codec", 12, textSecondary, true))
        addChoiceGroup(exportCard, "codec", listOf("Auto", "H.264", "H.265", "VP9"), selectedCodec) {
            selectedCodec = it
            if (it == "VP9" && selectedFormat != "WebM") {
                selectedFormat = "WebM"
                setChoice("format", "WebM")
            } else if (it != "VP9" && it != "Auto" && selectedFormat == "WebM") {
                selectedFormat = "MP4"
                setChoice("format", "MP4")
            }
        }
        exportCard.addView(space(12))

        exportCard.addView(label("Durasi output", 12, textSecondary, true))
        durationSpinner = spinner(arrayOf("5 detik", "10 detik", "15 detik", "20 detik", "30 detik"))
        exportCard.addView(durationSpinner, LinearLayout.LayoutParams(-1, dp(44)))
        page.addView(exportCard)
        page.addView(space(12))

        renderButton = button("Render video di HP", true).apply {
            textSize = 15f
            setOnClickListener { renderLocal() }
        }
        page.addView(renderButton, LinearLayout.LayoutParams(-1, dp(52)))
        page.addView(space(10))

        val statusCard = card()
        statusCard.addView(sectionHead("RENDER STATUS", "LOCAL"))
        status = label("Siap · Semua proses render dilakukan di perangkat.", 12, textPrimary, false)
        statusCard.addView(status)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(cyan)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(36, 55, 75))
            visibility = View.GONE
        }
        statusCard.addView(space(9))
        statusCard.addView(progress, LinearLayout.LayoutParams(-1, dp(5)))
        page.addView(statusCard)
        page.addView(space(12))

        val navigation = horizontal().apply {
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(5), dp(4), dp(5))
            background = rounded(Color.rgb(19, 31, 49), 18)
        }
        fun navItem(title: String, target: View) {
            val item = Button(this).apply {
                text = title
                textSize = 10f
                isAllCaps = false
                setTextColor(textPrimary)
                background = rounded(fieldColor, 13)
                stateListAnimator = null
                minimumHeight = dp(40)
                setPadding(dp(8), 0, dp(8), 0)
                setOnClickListener {
                    scroll.smoothScrollTo(0, (target.top - dp(12)).coerceAtLeast(0))
                }
            }
            navigation.addView(item, LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                marginEnd = dp(4)
            })
        }
        navItem("Preview", previewCard)
        navItem("Editor", sourceCard)
        navItem("Export", exportCard)
        navItem("Status", statusCard)
        page.addView(navigation, 2)
        page.addView(space(12))

        val licenseButton = smallTextButton("Open-source notices & GPL-3.0")
        licenseButton.setOnClickListener { showLicenseNotice() }
        page.addView(licenseButton)
        page.addView(space(8))
        page.addView(label("No account · No cloud rendering · No activation system", 10, textSecondary, false))
    }

    private fun addChoiceGroup(
        parent: LinearLayout,
        key: String,
        options: List<String>,
        initial: String,
        onSelect: (String) -> Unit
    ) {
        val scroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
        }
        val row = horizontal()
        val buttons = mutableListOf<Pair<String, Button>>()
        options.forEach { option ->
            val item = Button(this).apply {
                text = option
                textSize = 11f
                isAllCaps = false
                minWidth = dp(48)
                minimumHeight = dp(38)
                setPadding(dp(10), 0, dp(10), 0)
                stateListAnimator = null
            }
            val params = LinearLayout.LayoutParams(-2, dp(38))
            params.marginEnd = dp(7)
            row.addView(item, params)
            buttons.add(option to item)
            item.setOnClickListener {
                setChoice(key, option)
                onSelect(option)
            }
        }
        scroll.addView(row)
        parent.addView(scroll)
        groupButtons[key] = buttons
        setChoice(key, initial)
    }

    private fun setChoice(key: String, value: String) {
        groupSelections[key] = value
        groupButtons[key]?.forEach { (option, button) ->
            val active = option == value
            button.setTextColor(if (active) Color.rgb(5, 23, 30) else textPrimary)
            button.background = rounded(if (active) cyan else fieldColor, 13)
        }
    }

    private fun applyPreset(name: String) {
        val preset = when (name) {
            "Fast" -> Triple("720p", 30, 8)
            "Quality" -> Triple("4K", 30, 35)
            else -> Triple("1080p", 30, 12)
        }
        selectedResolution = preset.first
        selectedRatio = "16:9"
        selectedFps = preset.second.toString()
        selectedRenderSpeed = when (name) {
            "Fast" -> "Fast"
            "Quality" -> "Quality"
            else -> "Balanced"
        }
        selectedVideoSpeed = "1×"
        selectedFormat = "MP4"
        selectedCodec = "Auto"
        setChoice("resolution", selectedResolution)
        setChoice("ratio", selectedRatio)
        setChoice("fps", selectedFps)
        setChoice("renderSpeed", selectedRenderSpeed)
        setChoice("videoSpeed", selectedVideoSpeed)
        setChoice("bitrate", preset.third.toString())
        setChoice("format", selectedFormat)
        setChoice("codec", selectedCodec)
        bitrateInput.setText(preset.third.toString())
        fpsInput.setText(selectedFps)
        speedInput.setText("1.0")
        updateCustomRows()
        toast(name + " preset diterapkan")
    }

    private fun updateCustomRows() {
        customSizeRow.visibility = if (selectedResolution == "Custom") View.VISIBLE else View.GONE
        customRatioRow.visibility = if (selectedRatio == "Custom" && selectedResolution != "Custom") View.VISIBLE else View.GONE
        customFpsRow.visibility = if (selectedFps == "Custom") View.VISIBLE else View.GONE
        customSpeedRow.visibility = if (selectedVideoSpeed == "Custom") View.VISIBLE else View.GONE
    }

    private fun resolveSize(): Pair<Int, Int> {
        if (selectedResolution == "Custom") {
            val width = customWidth.text.toString().toIntOrNull() ?: 0
            val height = customHeight.text.toString().toIntOrNull() ?: 0
            require(width >= 320 && height >= 320) { "Custom width dan height minimal 320 px" }
            require(width % 2 == 0 && height % 2 == 0) { "Width dan height harus genap" }
            return width to height
        }

        val longEdge = when (selectedResolution) {
            "720p" -> 1280
            "1080p" -> 1920
            "2K" -> 2560
            else -> 3840
        }
        val ratio = when (selectedRatio) {
            "9:16" -> 9 to 16
            "1:1" -> 1 to 1
            "4:5" -> 4 to 5
            "21:9" -> 21 to 9
            "Custom" -> {
                val n = ratioNumerator.text.toString().toIntOrNull() ?: 0
                val d = ratioDenominator.text.toString().toIntOrNull() ?: 0
                require(n in 1..100 && d in 1..100) { "Custom ratio harus 1–100" }
                n to d
            }
            else -> 16 to 9
        }
        val width: Int
        val height: Int
        if (ratio.first >= ratio.second) {
            width = longEdge
            height = (longEdge.toLong() * ratio.second / ratio.first).toInt()
        } else {
            width = (longEdge.toLong() * ratio.first / ratio.second).toInt()
            height = longEdge
        }
        return (width / 2 * 2) to (height / 2 * 2)
    }

    private fun getFps(): Int {
        val value = if (selectedFps == "Custom") fpsInput.text.toString().toIntOrNull() ?: 0
        else selectedFps.toIntOrNull() ?: 0
        require(value in 1..60) { "FPS harus 1–60" }
        return value
    }

    private fun getBitrate(): Int {
        val value = bitrateInput.text.toString().toIntOrNull() ?: 0
        require(value in 1..100) { "Bitrate harus 1–100 Mbps" }
        return value * 1_000_000
    }

    private fun getPlaybackSpeed(): Double {
        val value = if (selectedVideoSpeed == "Custom") {
            speedInput.text.toString().toDoubleOrNull() ?: 0.0
        } else {
            selectedVideoSpeed.replace("×", "").toDoubleOrNull() ?: 1.0
        }
        require(value in 0.25..4.0) { "Kecepatan video harus 0,25× sampai 4×" }
        return value
    }

    private fun getDurationSeconds(): Int =
        intArrayOf(5, 10, 15, 20, 30)[durationSpinner.selectedItemPosition.coerceIn(0, 4)]

    private fun getEncodePreset(): String = when (selectedRenderSpeed) {
        "Fast" -> "ultrafast"
        "Quality" -> "medium"
        else -> "veryfast"
    }

    private fun getCodec(): String {
        if (selectedFormat == "WebM") return "VP9"
        return when (selectedCodec) {
            "H.265" -> "H.265"
            "VP9" -> "H.264"
            else -> "H.264"
        }
    }

    private fun refreshPreview() {
        val html = editor.text.toString()
        if (html.isBlank()) return
        prefs.edit().putString("html", html).apply()
        preview.loadDataWithBaseURL("https://appassets.androidplatform.net/", html, "text/html", "UTF-8", null)
    }

    private fun renderLocal() {
        if (renderInProgress) return
        val html = editor.text.toString()
        if (html.isBlank()) { toast("HTML masih kosong"); return }

        val dimensions: Pair<Int, Int>
        val fps: Int
        val bitrate: Int
        val playbackSpeed: Double
        try {
            dimensions = resolveSize()
            fps = getFps()
            bitrate = getBitrate()
            playbackSpeed = getPlaybackSpeed()
        } catch (e: IllegalArgumentException) {
            toast(e.message ?: "Pengaturan tidak valid")
            return
        }

        val seconds = getDurationSeconds()
        val codec = getCodec()
        val outputFormat = selectedFormat
        val preset = getEncodePreset()
        prefs.edit().putString("html", html).apply()
        preview.loadDataWithBaseURL("https://appassets.androidplatform.net/", html, "text/html", "UTF-8", null)
        setRendering(true, "Menyiapkan render lokal…")

        thread(name = "danzku-local-render") {
            try {
                val result = VideoRenderer(this, preview).render(
                    html = html,
                    width = dimensions.first,
                    height = dimensions.second,
                    seconds = seconds,
                    fps = fps,
                    codec = codec,
                    bitrate = bitrate,
                    outputFormat = outputFormat,
                    playbackSpeed = playbackSpeed,
                    encodePreset = preset
                ) { percent, detail ->
                    runOnUiThread {
                        progress.progress = percent
                        status.text = detail
                    }
                }
                val saved = saveVideo(result.file, result.outputFormat)
                runOnUiThread {
                    val mode = if (result.hardwareAccelerated) "Hardware Surface" else "CPU software"
                    val fallback = result.fallbackReason?.let { " · fallback: " + it.take(100) } ?: ""
                    setRendering(
                        false,
                        "Selesai · " + result.width + "×" + result.height + " · " +
                            result.fps + " FPS · " + mode + " · " + result.encoderName +
                            " · " + (result.bitrate / 1_000_000) + " Mbps · " +
                            result.playbackSpeed + "×" + fallback
                    )
                    Toast.makeText(this, "Video tersimpan: " + saved.second, Toast.LENGTH_LONG).show()
                }
            } catch (t: Throwable) {
                runOnUiThread {
                    setRendering(false, "Render gagal · " + (t.message ?: t.javaClass.simpleName))
                    Toast.makeText(this, "Render gagal. Baca status untuk detail.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun saveVideo(source: File, outputFormat: String): Pair<Uri?, String> {
        val suffix = when (outputFormat) {
            "WebM" -> "webm"
            "MOV" -> "mov"
            else -> "mp4"
        }
        val mime = when (outputFormat) {
            "WebM" -> "video/webm"
            "MOV" -> "video/quicktime"
            else -> "video/mp4"
        }
        val name = "DanzKu_" + System.currentTimeMillis() + "." + suffix

        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, mime)
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/DanzKu Motion Studio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Gagal membuat file video")
            contentResolver.openOutputStream(uri)?.use { output ->
                FileInputStream(source).use { input -> input.copyTo(output) }
            } ?: throw IllegalStateException("Gagal menyimpan hasil video")
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
            source.delete()
            return uri to ("Movies/DanzKu Motion Studio/" + name)
        }

        val folder = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir
        val destination = File(folder, name)
        FileInputStream(source).use { input ->
            FileOutputStream(destination).use { output -> input.copyTo(output) }
        }
        source.delete()
        return null to destination.absolutePath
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
            } catch (t: Throwable) {
                toast("Gagal membuka HTML: " + t.message)
            }
        }
    }

    private fun showLicenseNotice() {
        AlertDialog.Builder(this)
            .setTitle("Open-source notices")
            .setMessage(
                "DanzKu Motion Studio 0.4.0 menggunakan FFmpegKit maintained dengan encoder x264/x265 dari paket GPL-3.0. " +
                    "Aplikasi ini didistribusikan sebagai perangkat lunak GPL-3.0, tanpa garansi. " +
                    "Kamu boleh menjalankan, mempelajari, memodifikasi, dan membagikan aplikasi sesuai ketentuan GPL-3.0. " +
                    "Teks lisensi lengkap disertakan dalam file LICENSE di repository."
            )
            .setPositiveButton("Lihat lisensi") { _, _ ->
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.gnu.org/licenses/gpl-3.0.en.html")))
            }
            .setNegativeButton("Tutup", null)
            .show()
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

    private fun numberField(hintText: String, initial: String): EditText =
        EditText(this).apply {
            hint = hintText
            setText(initial)
            setTextColor(textPrimary)
            setHintTextColor(textSecondary)
            textSize = 13f
            inputType = InputType.TYPE_CLASS_NUMBER
            isSingleLine = true
            setPadding(dp(12), 0, dp(12), 0)
            background = rounded(fieldColor, 12)
        }

    private fun decimalField(hintText: String, initial: String): EditText =
        EditText(this).apply {
            hint = hintText
            setText(initial)
            setTextColor(textPrimary)
            setHintTextColor(textSecondary)
            textSize = 13f
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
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
        row.setPadding(0, 0, 0, dp(10))
        row.addView(label(left, 11, cyan, true), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(label(right, 10, textSecondary, true))
        return row
    }

    private fun horizontal() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun button(textValue: String, primary: Boolean) = Button(this).apply {
        text = textValue
        textSize = 12f
        isAllCaps = false
        setTextColor(if (primary) Color.rgb(4, 23, 31) else textPrimary)
        background = rounded(if (primary) cyan else Color.rgb(31, 48, 69), 14)
        minimumHeight = dp(42)
        stateListAnimator = null
    }

    private fun smallTextButton(textValue: String) = Button(this).apply {
        text = textValue
        textSize = 11f
        isAllCaps = false
        setTextColor(cyan)
        background = rounded(Color.rgb(25, 44, 60), 13)
        minimumHeight = dp(34)
        stateListAnimator = null
    }

    private fun label(textValue: String, size: Int, color: Int, bold: Boolean) = TextView(this).apply {
        text = textValue
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        includeFontPadding = false
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun space(height: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun spaceWidth(width: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(width), 1)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun setRendering(active: Boolean, message: String) {
        renderInProgress = active
        renderButton.isEnabled = !active
        renderButton.alpha = if (active) 0.55f else 1f
        progress.visibility = if (active) View.VISIBLE else View.GONE
        if (!active) progress.progress = 0
        status.text = message
        renderButton.text = if (active) "Rendering…" else "Render video di HP"
    }
}

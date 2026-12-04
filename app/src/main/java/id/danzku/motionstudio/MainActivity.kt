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
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var preview: WebView
    private lateinit var editor: EditText
    private lateinit var resolution: Spinner
    private lateinit var duration: Spinner
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var localButton: Button
    private lateinit var cloudButton: Button

    private val prefs by lazy { getSharedPreferences("motion-studio", MODE_PRIVATE) }
    private val dark = Color.rgb(8, 13, 21)
    private val panel = Color.rgb(17, 27, 41)
    private val cyan = Color.rgb(73, 212, 227)
    private val muted = Color.rgb(151, 166, 184)

    private val sampleHtml = """<!doctype html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta charset="utf-8">
<style>
*{box-sizing:border-box}html,body{margin:0;width:100%;height:100%;overflow:hidden}
body{font-family:Arial,sans-serif;color:white;background:#101a2b;display:grid;place-items:center}
.scene{position:absolute;inset:0;background:linear-gradient(135deg,#142f50,#173c5a,#0a1727);background-size:200% 200%;animation:sky 8s ease infinite}
.orb{position:absolute;width:42vw;height:42vw;max-width:420px;max-height:420px;border-radius:50%;background:radial-gradient(circle at 35% 30%,#a7f3ff,#23a6c8 40%,#165078 72%);filter:blur(1px);box-shadow:0 0 90px #25c9e777;animation:float 5s ease-in-out infinite}
.copy{position:relative;text-align:center;padding:8vw;z-index:2}
.kicker{letter-spacing:.34em;text-transform:uppercase;color:#90e9f4;font-size:clamp(10px,2vw,22px)}
h1{font-size:clamp(36px,8vw,108px);line-height:.95;margin:18px 0;font-weight:800;letter-spacing:-.06em}
p{font-size:clamp(14px,2.5vw,28px);color:#c9d9e7;margin:0}
.line{height:3px;width:110px;background:#65e4ed;margin:28px auto;border-radius:4px;animation:grow 2s ease-in-out infinite alternate}
@keyframes sky{0%,100%{background-position:0 50%}50%{background-position:100% 50%}}
@keyframes float{0%,100%{transform:translate(-45%,-10%) scale(.92)}50%{transform:translate(-45%,-20%) scale(1.06)}}
@keyframes grow{from{transform:scaleX(.55);opacity:.5}to{transform:scaleX(1.25);opacity:1}}
</style></head>
<body><div class="scene"></div><div class="orb"></div><main class="copy"><div class="kicker">DanzKu Motion Studio</div><h1>Small Motion.<br>Big Ideas.</h1><div class="line"></div><p>Build your next visual story.</p></main></body></html>"""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = dark
        window.navigationBarColor = dark
        buildInterface()
        editor.setText(prefs.getString("html", sampleHtml) ?: sampleHtml)
        refreshPreview()
    }

    private fun buildInterface() {
        val scroll = ScrollView(this).apply { setBackgroundColor(dark); isFillViewport = true }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(28))
        }
        scroll.addView(page)
        setContentView(scroll)

        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        brand.addView(label("DANZKU", 12, cyan, true))
        brand.addView(label("Motion Studio", 27, Color.WHITE, true))
        header.addView(brand)
        header.addView(label("BETA  •  0.1", 11, muted, true))
        page.addView(header)
        page.addView(space(18))

        val previewCard = card()
        previewCard.addView(rowTitle("LIVE PREVIEW", "HTML / CSS / JS"))
        preview = WebView(this).apply {
            setBackgroundColor(Color.rgb(13, 22, 34))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = false
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
        }
        previewCard.addView(preview, LinearLayout.LayoutParams(-1, dp(235)))
        page.addView(previewCard)
        page.addView(space(14))

        val editorCard = card()
        editorCard.addView(rowTitle("YOUR HTML", "EDIT SOURCE"))
        editor = EditText(this).apply {
            setTextColor(Color.rgb(223, 235, 247))
            setHintTextColor(muted)
            textSize = 12f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = 9
            maxLines = 15
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(Color.rgb(9, 16, 26), 14)
            setHorizontallyScrolling(false)
        }
        editorCard.addView(editor, LinearLayout.LayoutParams(-1, dp(190)))
        val editorActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val previewButton = actionButton("Update preview", false)
        previewButton.setOnClickListener { refreshPreview(); Toast.makeText(this, "Preview diperbarui", Toast.LENGTH_SHORT).show() }
        val importButton = actionButton("Import .html", true)
        importButton.setOnClickListener { importHtml() }
        editorActions.addView(previewButton, LinearLayout.LayoutParams(0, dp(44), 1f))
        editorActions.addView(spaceWidth(8))
        editorActions.addView(importButton, LinearLayout.LayoutParams(0, dp(44), 1f))
        editorCard.addView(space(10))
        editorCard.addView(editorActions)
        page.addView(editorCard)
        page.addView(space(14))

        val outputCard = card()
        outputCard.addView(rowTitle("EXPORT SETTINGS", "MP4 • H.264"))
        outputCard.addView(label("Resolution", 12, muted, false))
        resolution = spinner(arrayOf("720p  ·  1280 × 720", "1080p  ·  1920 × 1080", "2K  ·  2560 × 1440"))
        resolution.setSelection(1)
        outputCard.addView(resolution, LinearLayout.LayoutParams(-1, dp(48)))
        outputCard.addView(space(8))
        outputCard.addView(label("Duration", 12, muted, false))
        duration = spinner(arrayOf("5 seconds", "10 seconds", "15 seconds"))
        outputCard.addView(duration, LinearLayout.LayoutParams(-1, dp(48)))
        outputCard.addView(space(12))
        localButton = actionButton("Render on this phone", false)
        localButton.setOnClickListener { renderLocal() }
        cloudButton = actionButton("Render 4K with GitHub Actions", true)
        cloudButton.setOnClickListener { showCloudDialog() }
        outputCard.addView(localButton, LinearLayout.LayoutParams(-1, dp(48)))
        outputCard.addView(space(8))
        outputCard.addView(cloudButton, LinearLayout.LayoutParams(-1, dp(48)))
        page.addView(outputCard)
        page.addView(space(12))

        val statusCard = card()
        statusCard.addView(label("RENDER STATUS", 11, cyan, true))
        status = label("Ready. Edit your HTML or load the sample project.", 13, Color.WHITE, false)
        statusCard.addView(status)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(cyan)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(38, 54, 72))
            visibility = View.GONE
        }
        statusCard.addView(space(8))
        statusCard.addView(progress, LinearLayout.LayoutParams(-1, dp(5)))
        page.addView(statusCard)
        page.addView(space(14))
        page.addView(label("Local export uses codecs available on your Android device. 4K cloud export uses Chromium + FFmpeg on GitHub Actions.", 11, muted, false))
        page.addView(space(8))
        page.addView(label("No license system • Your HTML stays yours", 11, muted, false))
    }

    private fun refreshPreview() {
        val html = editor.text.toString()
        if (html.isBlank()) return
        prefs.edit().putString("html", html).apply()
        preview.loadDataWithBaseURL("https://appassets.androidplatform.net/", html, "text/html", "UTF-8", null)
    }

    private fun renderLocal() {
        val html = editor.text.toString()
        if (html.isBlank()) {
            Toast.makeText(this, "HTML masih kosong", Toast.LENGTH_SHORT).show()
            return
        }
        prefs.edit().putString("html", html).apply()
        refreshPreview()
        val dims = when (resolution.selectedItemPosition) {
            0 -> 1280 to 720
            2 -> 2560 to 1440
            else -> 1920 to 1080
        }
        val seconds = (duration.selectedItemPosition + 1) * 5
        setRendering(true, "Menyiapkan encoder lokal…")
        thread(name = "local-video-render") {
            try {
                val renderer = VideoRenderer(this, preview)
                val file = renderer.render(html, dims.first, dims.second, seconds, 30) { percent, codec ->
                    runOnUiThread {
                        progress.progress = percent
                        status.text = "Rendering " + percent + "%  •  " + codec
                    }
                }
                val saved = saveVideo(file)
                runOnUiThread {
                    setRendering(false, "Selesai: " + saved.second)
                    Toast.makeText(this, "Video tersimpan: " + saved.second, Toast.LENGTH_LONG).show()
                }
            } catch (t: Throwable) {
                runOnUiThread {
                    setRendering(false, "Render lokal gagal: " + (t.message ?: t.javaClass.simpleName) + ". Coba resolusi lebih rendah atau gunakan 4K cloud.")
                    Toast.makeText(this, "Render gagal. Lihat status.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun showCloudDialog() {
        val token = EditText(this).apply {
            hint = "GitHub fine-grained token"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(Color.WHITE)
            setHintTextColor(muted)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(Color.rgb(9, 16, 26), 12)
        }
        val info = label("Token hanya dipakai untuk mengirim workflow ke Ihsan113/DanzKuVideoTools. Beri izin Actions: Read and write. Token tidak disimpan oleh aplikasi.", 12, muted, false)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(info)
            addView(space(12))
            addView(token, LinearLayout.LayoutParams(-1, dp(48)))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Render 4K di cloud")
            .setView(box)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Kirim render", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = token.text.toString().trim()
                if (value.isBlank()) {
                    token.error = "Token GitHub diperlukan"
                    return@setOnClickListener
                }
                val html = editor.text.toString()
                if (html.toByteArray(Charsets.UTF_8).size > 55_000) {
                    token.error = "HTML terlalu besar untuk workflow dispatch (maksimum 55 KB)"
                    return@setOnClickListener
                }
                dialog.dismiss()
                dispatchCloud(value, html)
            }
        }
        dialog.show()
    }

    private fun dispatchCloud(token: String, html: String) {
        setRendering(true, "Mengirim job 4K ke GitHub Actions…")
        thread(name = "cloud-render-dispatch") {
            try {
                val seconds = (duration.selectedItemPosition + 1) * 5
                CloudRenderClient.dispatch(token, html, "3840x2160", 30, seconds)
                runOnUiThread {
                    setRendering(false, "Job 4K berhasil dikirim. Buka GitHub Actions untuk melihat proses dan artifact MP4.")
                    AlertDialog.Builder(this)
                        .setTitle("Render 4K dikirim")
                        .setMessage("GitHub Actions sedang merender HTML menjadi MP4 3840 × 2160. Setelah selesai, unduh artifact dan video dari workflow Cloud HTML Render.")
                        .setNegativeButton("Nanti", null)
                        .setPositiveButton("Buka Actions") { _, _ ->
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Ihsan113/DanzKuVideoTools/actions/workflows/cloud-render.yml")))
                        }
                        .show()
                }
            } catch (t: Throwable) {
                runOnUiThread {
                    setRendering(false, "Cloud render gagal dikirim: " + (t.message ?: "Periksa token dan koneksi"))
                }
            }
        }
    }

    private fun setRendering(active: Boolean, message: String) {
        localButton.isEnabled = !active
        cloudButton.isEnabled = !active
        localButton.alpha = if (active) 0.55f else 1f
        cloudButton.alpha = if (active) 0.55f else 1f
        progress.visibility = if (active) View.VISIBLE else View.GONE
        if (!active) progress.progress = 0
        status.text = message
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
                ?: throw IllegalStateException("Tidak bisa membuat file video di MediaStore")
            contentResolver.openOutputStream(uri)?.use { output ->
                FileInputStream(source).use { input -> input.copyTo(output) }
            } ?: throw IllegalStateException("Tidak bisa menulis file video")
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

    @Deprecated("Legacy result callback used for broad Android compatibility")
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
                Toast.makeText(this, "Gagal membuka HTML: " + t.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun spinner(items: Array<String>): Spinner {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, items)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        return Spinner(this).apply {
            this.adapter = adapter
            setPadding(dp(8), 0, dp(8), 0)
            background = rounded(Color.rgb(9, 16, 26), 12)
        }
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(14), dp(14), dp(14))
        background = rounded(panel, 22)
    }

    private fun rowTitle(left: String, right: String): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        row.addView(label(left, 11, cyan, true), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(label(right, 10, muted, true))
        return row
    }

    private fun label(text: String, size: Int, color: Int, bold: Boolean) = TextView(this).apply {
        this.text = text
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        includeFontPadding = false
    }

    private fun actionButton(text: String, secondary: Boolean) = Button(this).apply {
        this.text = text
        textSize = 13f
        isAllCaps = false
        setTextColor(if (secondary) Color.WHITE else Color.rgb(5, 24, 31))
        background = rounded(if (secondary) Color.rgb(35, 55, 74) else cyan, 15)
        minimumHeight = dp(44)
        stateListAnimator = null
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
}

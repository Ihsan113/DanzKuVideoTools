package id.danzku.motionstudio

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.ContentValues
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.text.InputType
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ConsoleMessage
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
    private lateinit var previewStage: FrameLayout
    private lateinit var previewViewport: FrameLayout
    private lateinit var previewRatioBadge: TextView
    private lateinit var editorCanvasSummary: TextView
    private lateinit var promptProjectSummary: TextView
    private var previewFullscreenDialog: Dialog? = null
    private var fullscreenPlayPauseButton: android.widget.ImageButton? = null
    private var fullscreenTimeLabel: TextView? = null
    private var fullscreenSeekBar: android.widget.SeekBar? = null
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
    private lateinit var durationSeek: android.widget.SeekBar
    private lateinit var durationValueLabel: TextView
    private lateinit var backgroundHexInput: EditText
    private lateinit var backgroundColorPreview: View
    private lateinit var exportProjectSummary: TextView

    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var renderPercentLabel: TextView
    private lateinit var renderLogView: TextView
    private lateinit var renderLogScroll: ScrollView
    private lateinit var renderButton: Button
    private val renderLogBuffer = StringBuilder()
    private var pendingRenderLog = ""
    private var renderStartedAtMs = 0L
    private var syncingProjectControls = false
    private var lastLoadedPreviewHtml: String? = null
    private var lastProgressLogPercent = -1

    private val groupButtons = mutableMapOf<String, MutableList<Pair<String, Button>>>()
    private val groupSelections = mutableMapOf<String, String>()
    private lateinit var screenHost: FrameLayout
    private lateinit var bottomNavigation: LinearLayout
    private lateinit var recentHomeContainer: LinearLayout
    private lateinit var projectsContainer: LinearLayout
    private lateinit var timeline: android.widget.SeekBar
    private lateinit var timelineLabel: TextView
    private lateinit var previewPlayPauseButton: android.widget.ImageButton
    private lateinit var timelineFilmstrip: TimelineFilmstripView
    private lateinit var speedSeek: android.widget.SeekBar
    private lateinit var speedValueLabel: TextView
    private lateinit var bgHsvPicker: HsvColorPickerView
    private val ratioCardTiles = mutableMapOf<String, LinearLayout>()
    private lateinit var promptIdeaInput: EditText
    private lateinit var promptOutputInput: EditText
    private lateinit var promptCustomWidthInput: EditText
    private lateinit var promptCustomHeightInput: EditText
    private lateinit var promptRatioNumeratorInput: EditText
    private lateinit var promptRatioDenominatorInput: EditText
    private lateinit var promptBackgroundHexInput: EditText
    private lateinit var promptBackgroundPreview: View
    private lateinit var promptDurationSeek: android.widget.SeekBar
    private lateinit var promptDurationLabel: TextView
    private lateinit var promptSpeedInput: EditText
    private lateinit var promptCustomSizeRow: LinearLayout
    private lateinit var promptCustomRatioRow: LinearLayout
    private lateinit var promptCustomSpeedRow: LinearLayout
    private var promptVisualStyle = "3D modern"
    private var promptMood = "Premium"
    private var promptMotion = "Smooth cinematic"
    private var promptCamera = "Push-in halus"
    private var promptLighting = "Soft studio"
    private var promptTypography = "Minimal"
    private var selectedPromptTemplate = "Motion graphics modern"
    private val previewHandler = Handler(Looper.getMainLooper())
    private var previewIsPlaying = false
    private var previewPageReady = false
    private var previewRuntimeError: String? = null
    private lateinit var editorValidationBanner: LinearLayout
    private lateinit var editorValidationText: TextView
    private var previewWasPlayingBeforeScrub = false
    private var previewStartRealtimeMs = 0L
    private var previewStartPositionMs = 0
    private val previewTicker = object : Runnable {
        override fun run() {
            if (!previewIsPlaying || !::timeline.isInitialized) return
            val durationMs = getDurationSeconds() * 1000
            val elapsed = (SystemClock.elapsedRealtime() - previewStartRealtimeMs).toInt()
            val position = (previewStartPositionMs + elapsed).coerceAtMost(durationMs)
            updateTimelinePosition(position)
            dispatchPreviewFrame(position / 1000.0)
            if (position >= durationMs) {
                pausePreviewAt(position)
            } else {
                previewHandler.postDelayed(this, 40L)
            }
        }
    }
    private val presetTiles = mutableMapOf<String, MutableList<View>>()
    private val pages = linkedMapOf<String, View>()
    private val navItems = mutableMapOf<String, LinearLayout>()
    private var activeTab = "home"
    private var currentProjectName = "Proyek Motion"
    private var currentDraftId = ""
    private var projectsFilter = "Semua"
    private val projectFilterButtons = mutableMapOf<String, Button>()
    private lateinit var mainTopBar: View
    private lateinit var mainTopDivider: View
    private lateinit var mainBottomDivider: View
    private lateinit var editorProjectTitleLabel: TextView
    private var activeEditorSheet: Dialog? = null

    private var selectedFormat = "MP4"
    private var selectedResolution = "1080p"
    private var selectedRatio = "16:9"
    private var selectedCodec = "Auto"
    private var selectedFps = "30"
    private var selectedVideoSpeed = "1×"
    private var selectedRenderSpeed = "Balanced"
    private var selectedCpuThreads = "Auto"
    private var selectedRenderEngine = "Auto"
    private var selectedBackgroundMode = "Original"
    private var selectedBackgroundColor = "#071321"
    private var projectSettings = MotionProjectSettings()
    private var renderInProgress = false

    // Render overlay (UI only: mirrors progress/status produced by renderLocal)
    private var renderOverlay: FrameLayout? = null
    private lateinit var renderRing: RingProgressView
    private lateinit var overlayTitle: TextView
    private lateinit var overlayDetail: TextView
    private lateinit var overlayLogLine: TextView
    private lateinit var overlayHint: TextView
    private lateinit var overlayActions: LinearLayout
    private lateinit var overlayPlayButton: Button
    private lateinit var overlayProjectsButton: Button
    private val overlayHandler = Handler(Looper.getMainLooper())
    private val overlayTicker = object : Runnable {
        override fun run() {
            if (!renderInProgress) return
            updateRenderOverlay()
            overlayHandler.postDelayed(this, 200L)
        }
    }

    private val prefs by lazy { getSharedPreferences("motion-studio", MODE_PRIVATE) }
    // Design tokens (DanzKu green-teal dark theme)
    private val background = Color.rgb(11, 13, 18)
    private val cardColor = Color.rgb(20, 23, 31)
    private val fieldColor = Color.rgb(16, 19, 26)
    private val surfaceHigh = Color.rgb(29, 34, 46)
    private val strokeColor = Color.rgb(38, 43, 56)
    private val accent = Color.rgb(59, 130, 246)
    private val accentEnd = Color.rgb(96, 165, 250)
    private val accentOn = Color.rgb(255, 255, 255)
    private val accentDim = Color.rgb(25, 41, 70)
    private val accentLine = Color.argb(72, 59, 130, 246)
    private val warn = Color.rgb(245, 158, 11)
    private val danger = Color.rgb(239, 68, 68)
    private val dangerDim = Color.rgb(58, 24, 28)
    private val textPrimary = Color.rgb(241, 245, 249)
    private val textSecondary = Color.rgb(148, 163, 184)
    private val selectedFill = Color.rgb(25, 41, 70)

    private val sampleHtml = """<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,viewport-fit=cover">
<title>Small Motion. Big Ideas.</title>
<style>
*{box-sizing:border-box}
html,body{margin:0;width:100%;height:100%;min-height:100%;overflow:hidden}
body{font-family:Arial,Helvetica,sans-serif;color:#fff;background:#09172b}
#danzku-stage{
  position:relative;isolation:isolate;width:100%;height:100%;min-height:100%;
  overflow:hidden;display:grid;place-items:center;
  background:#09172b;contain:layout paint style
}
.bg{
  position:absolute;inset:-2%;z-index:-2;
  background:linear-gradient(135deg,#0b2340 0%,#123e5c 48%,#071327 100%);
  background-size:220% 220%;background-position:var(--bg-x,0%) var(--bg-y,50%);
}
.orb{
  position:absolute;z-index:-1;width:min(56vmin,68vw);aspect-ratio:1;border-radius:50%;
  left:50%;top:50%;
  background:radial-gradient(circle at 34% 30%,#d7fcff 0%,#38cce0 35%,#155a96 72%,#0c315c 100%);
  box-shadow:0 0 8vmin #18bddd55,0 0 2vmin #7df4ff66 inset;
  transform:translate3d(-50%,-50%,0) scale(1);
  will-change:transform
}
.copy{
  position:relative;z-index:2;width:min(92%,920px);padding:5vmin 4vmin;
  text-align:center;transform:translate3d(0,var(--copy-y,0px),0);
}
.kicker{
  font-size:clamp(9px,2.05vmin,22px);letter-spacing:.34em;
  color:#a4f3fa;text-transform:uppercase;white-space:nowrap
}
h1{
  font-size:clamp(28px,8vmin,106px);line-height:.94;margin:clamp(12px,3vmin,24px) 0;
  font-weight:800;letter-spacing:-.06em;text-wrap:balance
}
.rule{
  width:min(34vmin,196px);height:3px;margin:clamp(16px,3vmin,28px) auto;
  background:#6fe9f5;border-radius:99px;transform:scaleX(var(--rule-scale,1));
  opacity:var(--rule-opacity,1);transform-origin:center
}
p{
  font-size:clamp(13px,2.65vmin,28px);line-height:1.35;
  color:#c9dced;margin:0
}
</style>
</head>
<body>
<main id="danzku-stage">
  <div class="bg" aria-hidden="true"></div>
  <div class="orb" aria-hidden="true"></div>
  <section class="copy">
    <div class="kicker">DanzKu Motion Studio</div>
    <h1>Small Motion.<br>Big Ideas.</h1>
    <div class="rule" aria-hidden="true"></div>
    <p>Build your next visual story.</p>
  </section>
</main>
<script type="application/json" id="danzku-project-settings">
{"schema":"danzku-motion-project","version":1,"resolution":"1080p","aspectRatio":"16:9","customWidth":1920,"customHeight":1080,"customRatioNumerator":16,"customRatioDenominator":9,"durationSeconds":8,"backgroundMode":"Original","backgroundColor":"#071321","playbackSpeed":1.0}
</script>
<script>
(function(){
  "use strict";
  var stage=document.getElementById("danzku-stage");
  var bg=stage.querySelector(".bg");
  var orb=stage.querySelector(".orb");
  var copy=stage.querySelector(".copy");
  var rule=stage.querySelector(".rule");

  window.renderAt=function(timeSeconds){
    var t=Math.max(0,Number(timeSeconds)||0);
    var slow=t*Math.PI*2/8;
    var drift=t*Math.PI*2/5;
    var x=50+28*Math.sin(slow);
    var y=50+18*Math.cos(slow*.75);
    var floatY=-5.5*Math.sin(drift);
    var scale=1+.045*(.5+.5*Math.sin(drift));
    var ruleScale=1+.22*(.5+.5*Math.sin(t*Math.PI*2/1.8));
    var ruleOpacity=.68+.32*(.5+.5*Math.sin(t*Math.PI*2/1.8));
    bg.style.backgroundPosition=x.toFixed(3)+"% "+y.toFixed(3)+"%";
    orb.style.transform="translate3d(-50%,-50%,0) translate3d(0,"+
      floatY.toFixed(3)+"%,0) scale("+scale.toFixed(4)+")";
    copy.style.setProperty("--copy-y",(2*Math.sin(slow)).toFixed(3)+"px");
    rule.style.setProperty("--rule-scale",ruleScale.toFixed(4));
    rule.style.setProperty("--rule-opacity",ruleOpacity.toFixed(4));
  };

  window.addEventListener("danzku:frame",function(event){
    var detail=event&&event.detail?event.detail:{};
    window.renderAt(detail.time===undefined?0:detail.time);
  });
  window.renderAt(0);
})();
</script>
</body>
</html>"""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = background
        window.navigationBarColor = background
        window.decorView.systemUiVisibility = 0
        selectedCpuThreads = prefs.getString("cpu_threads", "Auto") ?: "Auto"
        selectedRenderEngine = prefs.getString("render_engine", "Auto") ?: "Auto"
        projectSettings = try {
            MotionProjectSettings.fromJson(
                org.json.JSONObject(prefs.getString("project_settings", "{}") ?: "{}")
            )
        } catch (_: Throwable) {
            MotionProjectSettings()
        }
        selectedResolution = projectSettings.resolution
        selectedRatio = projectSettings.aspectRatio
        selectedVideoSpeed = speedChoiceFor(projectSettings.playbackSpeed)
        selectedBackgroundMode = projectSettings.backgroundMode
        selectedBackgroundColor = projectSettings.backgroundColor
        buildUi()
        editor.setText(prefs.getString("html", sampleHtml) ?: sampleHtml)
        refreshPreview()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(this@MainActivity.background)
        }

        val topBar = horizontal().apply {
            setPadding(dp(16), dp(11), dp(16), dp(11))
            setBackgroundColor(fieldColor)
            gravity = Gravity.CENTER_VERTICAL
        }
        mainTopBar = topBar
        val logoTile = FrameLayout(this).apply { background = primaryFill(11) }
        logoTile.addView(
            iconView(R.drawable.ic_play, 20, accentOn),
            FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
        )
        topBar.addView(logoTile, LinearLayout.LayoutParams(dp(36), dp(36)))
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        brand.addView(label("DanzKu Motion Studio", 16, textPrimary, true))
        brand.addView(space(2))
        brand.addView(label("Create. Edit. Render.", 10, accent, true))
        topBar.addView(brand)
        val version = label("v0.10.4", 10, textSecondary, true).apply {
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = bordered(cardColor, 9, strokeColor)
        }
        topBar.addView(version)
        root.addView(topBar)
        mainTopDivider = View(this).apply { setBackgroundColor(strokeColor) }
        root.addView(mainTopDivider, LinearLayout.LayoutParams(-1, dp(1)))

        screenHost = FrameLayout(this)
        root.addView(screenHost, LinearLayout.LayoutParams(-1, 0, 1f))

        val home = buildHomePage()
        val editorPage = buildEditorPage()
        val promptPage = buildPromptPage()
        val exportPage = buildExportPage()
        val projectsPage = buildProjectsPage()
        val settingsPage = buildSettingsPage()

        listOf(
            "home" to home,
            "editor" to editorPage,
            "prompt" to promptPage,
            "export" to exportPage,
            "projects" to projectsPage,
            "settings" to settingsPage
        ).forEach { (key, view) ->
            view.visibility = View.INVISIBLE
            pages[key] = view
            screenHost.addView(view, FrameLayout.LayoutParams(-1, -1))
        }

        mainBottomDivider = View(this).apply { setBackgroundColor(strokeColor) }
        root.addView(mainBottomDivider, LinearLayout.LayoutParams(-1, dp(1)))
        bottomNavigation = horizontal().apply {
            setPadding(dp(10), dp(7), dp(10), dp(8))
            setBackgroundColor(fieldColor)
            gravity = Gravity.CENTER
            weightSum = 5f
        }
        root.addView(bottomNavigation, LinearLayout.LayoutParams(-1, dp(66)))
        addNavItem("home", R.drawable.ic_house, "Home")
        addNavItem("prompt", R.drawable.ic_sparkles, "Prompt")
        addCreateNavItem()
        addNavItem("projects", R.drawable.ic_folder_open, "Proyek")
        addNavItem("settings", R.drawable.ic_settings, "Atur")

        val rootFrame = FrameLayout(this)
        rootFrame.addView(root, FrameLayout.LayoutParams(-1, -1))
        val overlay = buildRenderOverlay()
        renderOverlay = overlay
        rootFrame.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        val splash = buildSplashOverlay()
        rootFrame.addView(splash, FrameLayout.LayoutParams(-1, -1))
        setContentView(rootFrame)
        currentDraftId = prefs.getString("active_draft_id", "") ?: ""
        currentProjectName = prefs.getString("active_project_name", "Proyek Motion") ?: "Proyek Motion"
        if (::editorProjectTitleLabel.isInitialized) editorProjectTitleLabel.text = currentProjectName
        navigateTo("home")
        refreshHomeRecent()
        refreshProjects()
        refreshPresetSelection()
        splash.postDelayed({ dismissSplash(splash) }, 1100L)
    }

    private fun buildRenderOverlay(): FrameLayout {
        val overlay = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(18, 26, 44), this@MainActivity.background)
            )
            isClickable = true
            isFocusable = true
            elevation = dp(20).toFloat()
            visibility = View.GONE
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(24), dp(28), dp(24))
        }
        renderRing = RingProgressView(this).apply {
            contentDescription = "Progres render"
        }
        column.addView(renderRing, LinearLayout.LayoutParams(dp(176), dp(176)))
        column.addView(space(26))
        overlayTitle = label("Rendering video…", 21, textPrimary, true).apply { gravity = Gravity.CENTER }
        column.addView(overlayTitle)
        column.addView(space(10))
        overlayDetail = label("", 12, textSecondary, false).apply {
            gravity = Gravity.CENTER
            maxLines = 5
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        column.addView(overlayDetail, LinearLayout.LayoutParams(-1, -2))
        column.addView(space(14))
        overlayLogLine = label("", 10, textSecondary, false).apply {
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(10), dp(7), dp(10), dp(7))
            background = bordered(fieldColor, 10, strokeColor)
        }
        column.addView(overlayLogLine, LinearLayout.LayoutParams(-1, -2))
        column.addView(space(14))
        overlayHint = label("Jangan tutup aplikasi sampai render selesai.", 11, textSecondary, false).apply {
            gravity = Gravity.CENTER
        }
        column.addView(overlayHint)

        overlayActions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        overlayPlayButton = button("Putar video", true).apply {
            textSize = 14f
            setOnClickListener { readHistory().optJSONObject(0)?.let { openHistoryItem(it) } }
        }
        overlayProjectsButton = button("Lihat di Proyek", false).apply {
            setOnClickListener {
                hideRenderOverlay()
                navigateTo("projects")
            }
        }
        val overlayLogActions = horizontal()
        overlayLogActions.addView(button("Salin log", false).apply {
            setOnClickListener { copyRenderLog() }
        }, LinearLayout.LayoutParams(0, dp(42), 1f))
        overlayLogActions.addView(spaceWidth(8))
        overlayLogActions.addView(button("Simpan log .txt", false).apply {
            setOnClickListener { saveRenderLog() }
        }, LinearLayout.LayoutParams(0, dp(42), 1f))
        val closeButton = button("Tutup", false).apply {
            setOnClickListener { hideRenderOverlay() }
        }
        overlayActions.addView(overlayPlayButton, LinearLayout.LayoutParams(-1, dp(50)))
        overlayActions.addView(space(10))
        overlayActions.addView(overlayProjectsButton, LinearLayout.LayoutParams(-1, dp(46)))
        overlayActions.addView(space(10))
        overlayActions.addView(overlayLogActions, LinearLayout.LayoutParams(-1, -2))
        overlayActions.addView(space(10))
        overlayActions.addView(closeButton, LinearLayout.LayoutParams(-1, dp(46)))
        column.addView(space(10))
        column.addView(overlayActions, LinearLayout.LayoutParams(-1, -2))

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val holder = FrameLayout(this)
        holder.addView(column, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        scroll.addView(holder, FrameLayout.LayoutParams(-1, -1))
        overlay.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        return overlay
    }

    private fun syncRenderOverlay(active: Boolean, message: String) {
        val overlay = renderOverlay ?: return
        if (!::renderRing.isInitialized) return
        overlayHandler.removeCallbacks(overlayTicker)
        if (active) {
            overlay.animate().cancel()
            overlay.alpha = 1f
            overlay.visibility = View.VISIBLE
            renderRing.mode = RingProgressView.Mode.PROGRESS
            overlayTitle.text = "Rendering video…"
            overlayActions.visibility = View.GONE
            overlayHint.visibility = View.VISIBLE
            updateRenderOverlay()
            overlayHandler.postDelayed(overlayTicker, 200L)
        } else {
            // renderLocal reports success with a message that starts with "Selesai".
            val success = message.startsWith("Selesai")
            renderRing.mode = if (success) RingProgressView.Mode.SUCCESS else RingProgressView.Mode.ERROR
            if (success) renderRing.percent = 100
            overlayTitle.text = if (success) "Export selesai!" else "Render gagal"
            overlayDetail.text = if (success) message else message + "\nBaca log debug di halaman Ekspor."
            overlayLogLine.text = ""
            overlayHint.visibility = View.GONE
            overlayActions.visibility = View.VISIBLE
            overlayPlayButton.visibility = if (success) View.VISIBLE else View.GONE
            overlayProjectsButton.visibility = if (success) View.VISIBLE else View.GONE
            overlay.visibility = View.VISIBLE
        }
    }

    private fun updateRenderOverlay() {
        if (!::renderRing.isInitialized) return
        renderRing.percent = progress.progress
        overlayDetail.text = status.text
        val length = renderLogBuffer.length
        if (length > 0) {
            val cut = if (length > 1) renderLogBuffer.lastIndexOf("\n", length - 2) else -1
            overlayLogLine.text = renderLogBuffer.substring(cut + 1, length).trim()
        }
    }

    private fun hideRenderOverlay() {
        val overlay = renderOverlay ?: return
        overlayHandler.removeCallbacks(overlayTicker)
        overlay.animate().cancel()
        overlay.animate()
            .alpha(0f)
            .setDuration(200L)
            .withEndAction {
                overlay.visibility = View.GONE
                overlay.alpha = 1f
            }
            .start()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val overlay = renderOverlay
        if (overlay != null && overlay.visibility == View.VISIBLE) {
            if (renderInProgress) toast("Render sedang berjalan") else hideRenderOverlay()
            return
        }
        if (activeTab == "export") {
            navigateTo("editor")
            return
        }
        if (activeTab == "editor") {
            navigateTo("home")
            return
        }
        super.onBackPressed()
    }

    private fun buildSplashOverlay(): FrameLayout {
        val overlay = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(19, 28, 48), this@MainActivity.background)
            )
            isClickable = true
            isFocusable = true
            elevation = dp(24).toFloat()
        }
        val center = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val tile = FrameLayout(this).apply { background = primaryFill(26) }
        tile.addView(
            iconView(R.drawable.ic_play, 46, accentOn),
            FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER)
        )
        center.addView(tile, LinearLayout.LayoutParams(dp(92), dp(92)))
        center.addView(space(22))
        center.addView(label("DanzKu", 30, textPrimary, true).apply { gravity = Gravity.CENTER })
        center.addView(label("Motion Studio", 30, textPrimary, true).apply { gravity = Gravity.CENTER })
        center.addView(space(10))
        center.addView(label("Create. Edit. Render.", 13, accent, true).apply { gravity = Gravity.CENTER })
        overlay.addView(center, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        val loading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val spinner = ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(accent)
        }
        loading.addView(spinner, LinearLayout.LayoutParams(dp(26), dp(26)))
        loading.addView(space(8))
        loading.addView(label("Memuat…", 11, textSecondary, false).apply { gravity = Gravity.CENTER })
        overlay.addView(loading, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(64)
        })
        return overlay
    }

    private fun dismissSplash(splash: View) {
        splash.animate()
            .alpha(0f)
            .setDuration(280L)
            .withEndAction { (splash.parent as? ViewGroup)?.removeView(splash) }
            .start()
    }

    private fun buildHomePage(): ScrollView {
        val page = pageScroll()
        val content = page.second

        // CapCut-style Prominent Blue "+ Proyek Baru" Hero Banner
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(22), dp(20), dp(20))
            background = ripple(
                GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.rgb(37, 99, 235), Color.rgb(29, 78, 216), Color.rgb(23, 37, 84))
                ).apply {
                    cornerRadius = dp(24).toFloat()
                    setStroke(dp(1), Color.argb(120, 125, 211, 252))
                },
                24
            )
            isClickable = true
            isFocusable = true
            setOnClickListener { showNewProjectSheet() }
        }
        val plusBadge = FrameLayout(this).apply {
            background = bordered(Color.argb(56, 255, 255, 255), 24, Color.argb(110, 255, 255, 255))
        }
        plusBadge.addView(
            iconView(R.drawable.ic_play, 24, accentOn),
            FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)
        )
        hero.addView(plusBadge, LinearLayout.LayoutParams(dp(50), dp(50)))
        hero.addView(space(12))
        hero.addView(label("Proyek baru", 22, accentOn, true).apply { gravity = Gravity.CENTER })
        hero.addView(space(4))
        hero.addView(label("Ketuk untuk masuk ke studio editor HTML & render 60 FPS", 11, Color.argb(220, 240, 249, 255), false).apply {
            gravity = Gravity.CENTER
        })
        content.addView(hero)
        content.addView(space(16))

        // CapCut-style 4-Column Quick Tool Bar
        val toolStrip = horizontal().apply {
            setPadding(dp(10), dp(12), dp(10), dp(12))
            background = bordered(cardColor, 20, strokeColor)
            weightSum = 4f
        }
        fun addQuickTool(iconRes: Int, title: String, action: () -> Unit) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(6), dp(4), dp(6))
                background = ripple(rounded(Color.TRANSPARENT, 14), 14)
                isClickable = true
                isFocusable = true
                setOnClickListener { action() }
            }
            item.addView(iconBox(iconRes, 42, 20))
            item.addView(space(7))
            item.addView(label(title, 11, textPrimary, true).apply {
                gravity = Gravity.CENTER
                maxLines = 1
            })
            toolStrip.addView(item, LinearLayout.LayoutParams(0, -2, 1f))
        }
        addQuickTool(R.drawable.ic_sparkles, "Prompt") { navigateTo("prompt") }
        addQuickTool(R.drawable.ic_code, "Editor") { navigateTo("editor") }
        addQuickTool(R.drawable.ic_upload, "Impor") {
            navigateTo("editor")
            importHtml()
        }
        addQuickTool(R.drawable.ic_clapperboard, "Ekspor") { navigateTo("export") }
        content.addView(toolStrip)
        content.addView(space(10))

        content.addView(wideTile(R.drawable.ic_sliders, "Pengaturan Studio", "Codec, hardware EGL & info engine") {
            navigateTo("settings")
        }, LinearLayout.LayoutParams(-1, dp(60)))
        content.addView(space(18))

        content.addView(sectionTitle("Preset cepat", "SATU KETUKAN"))
        content.addView(space(10))
        val presets = horizontal()
        presets.addView(homePreset("Fast", "720p · 30 FPS", "8 Mbps", accentEnd) {
            applyPreset("Fast")
            navigateTo("export")
        }, LinearLayout.LayoutParams(0, dp(96), 1f))
        presets.addView(spaceWidth(9))
        presets.addView(homePreset("Balanced", "1080p · 30 FPS", "12 Mbps", textPrimary) {
            applyPreset("Balanced")
            navigateTo("export")
        }, LinearLayout.LayoutParams(0, dp(96), 1f))
        presets.addView(spaceWidth(9))
        presets.addView(homePreset("Quality", "4K · 30 FPS", "35 Mbps", warn) {
            applyPreset("Quality")
            navigateTo("export")
        }, LinearLayout.LayoutParams(0, dp(96), 1f))
        content.addView(presets)
        content.addView(space(20))

        content.addView(sectionTitleAction("Proyek terbaru", "Lihat semua  ›") {
            navigateTo("projects")
        })
        content.addView(space(10))
        recentHomeContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(recentHomeContainer)
        content.addView(space(12))
        return page.first
    }

    private fun openEditorBottomSheet(title: String, subtitle: String, sheetBody: LinearLayout) {
        activeEditorSheet?.dismiss()
        val dialog = Dialog(this, android.R.style.Theme_Translucent_NoTitleBar)
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(72, 2, 4, 10))
            setOnClickListener { dialog.dismiss() }
        }
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(20))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadii = floatArrayOf(
                    dp(22).toFloat(), dp(22).toFloat(),
                    dp(22).toFloat(), dp(22).toFloat(),
                    0f, 0f, 0f, 0f
                )
                setStroke(dp(1), strokeColor)
            }
            isClickable = true
            isFocusable = true
        }
        val handle = View(this).apply { background = rounded(strokeColor, 4) }
        sheet.addView(handle, LinearLayout.LayoutParams(dp(38), dp(4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(10)
        })
        val header = horizontal()
        header.addView(spaceWidth(40))
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        titleCol.addView(label(title, 15, textPrimary, true).apply { gravity = Gravity.CENTER })
        if (subtitle.isNotBlank()) {
            titleCol.addView(space(2))
            titleCol.addView(label(subtitle, 10, textSecondary, false).apply { gravity = Gravity.CENTER })
        }
        header.addView(titleCol)
        val doneBtn = smallTextButton("✓")
        doneBtn.textSize = 14f
        doneBtn.setOnClickListener { dialog.dismiss() }
        header.addView(doneBtn, LinearLayout.LayoutParams(dp(40), dp(34)))
        sheet.addView(header)
        sheet.addView(space(12))

        (sheetBody.parent as? ViewGroup)?.removeView(sheetBody)
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(sheetBody, FrameLayout.LayoutParams(-1, -2))
        }
        sheet.addView(scroll, LinearLayout.LayoutParams(-1, -2).apply {
            weight = 1f
        })
        root.addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            topMargin = dp(240)
        })
        dialog.setContentView(root)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dialog.setOnDismissListener {
            (sheetBody.parent as? ViewGroup)?.removeView(sheetBody)
            if (activeEditorSheet == dialog) activeEditorSheet = null
        }
        activeEditorSheet = dialog
        dialog.show()
    }

    private fun showNewProjectSheet() {
        val dialog = Dialog(this, android.R.style.Theme_Translucent_NoTitleBar)
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(175, 2, 4, 10))
            setOnClickListener { dialog.dismiss() }
        }
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(24))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadii = floatArrayOf(
                    dp(26).toFloat(), dp(26).toFloat(),
                    dp(26).toFloat(), dp(26).toFloat(),
                    0f, 0f, 0f, 0f
                )
                setStroke(dp(1), strokeColor)
            }
            isClickable = true
            isFocusable = true
        }
        sheet.addView(View(this).apply { background = rounded(strokeColor, 4) },
            LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(14)
            })
        sheet.addView(label("Buat Proyek Baru", 19, textPrimary, true))
        sheet.addView(space(4))
        sheet.addView(label("Beri nama proyek lalu pilih rasio kanvas sebelum masuk ke editor.", 11, textSecondary, false))
        sheet.addView(space(14))

        sheet.addView(label("Nama proyek", 11, textSecondary, true))
        sheet.addView(space(6))
        val nameInput = EditText(this).apply {
            hint = "Mis. Motion Promo 4K"
            setText(currentProjectName)
            setTextColor(textPrimary)
            setHintTextColor(textSecondary)
            textSize = 14f
            isSingleLine = true
            setPadding(dp(14), 0, dp(14), 0)
            background = fieldBg(14)
        }
        sheet.addView(nameInput, LinearLayout.LayoutParams(-1, dp(46)))
        sheet.addView(space(14))

        sheet.addView(label("Aspect ratio cepat", 11, textSecondary, true))
        sheet.addView(space(7))
        var chosenRatio = selectedRatio
        val ratioRow = horizontal()
        val ratioBtns = mutableMapOf<String, Button>()
        fun updateQuickRatioUi() {
            ratioBtns.forEach { (r, b) ->
                val active = r == chosenRatio
                b.setTextColor(if (active) accentOn else textPrimary)
                b.background = chipBackground(active)
            }
        }
        listOf("16:9", "9:16", "1:1", "4:5").forEach { r ->
            val b = Button(this).apply {
                text = r
                textSize = 12f
                isAllCaps = false
                setTypeface(typeface, Typeface.BOLD)
                minWidth = 0
                minimumHeight = dp(38)
                stateListAnimator = null
                setOnClickListener {
                    chosenRatio = r
                    updateQuickRatioUi()
                }
            }
            ratioBtns[r] = b
            ratioRow.addView(b, LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                if (ratioRow.childCount > 0) marginStart = dp(6)
            })
        }
        updateQuickRatioUi()
        sheet.addView(ratioRow)
        sheet.addView(space(18))

        val startBtn = button("Mulai Edit  →", true).apply {
            textSize = 14f
            setOnClickListener {
                if (currentDraftId.isNotBlank()) saveCurrentDraft(refreshUi = false)
                val entered = nameInput.text.toString().trim()
                currentDraftId = "draft_" + System.currentTimeMillis()
                currentProjectName = if (entered.isNotEmpty()) entered else "Proyek Motion"
                if (::editorProjectTitleLabel.isInitialized) editorProjectTitleLabel.text = currentProjectName
                if (::editor.isInitialized) editor.setText(sampleHtml)
                selectedRatio = chosenRatio
                setChoice("ratio", chosenRatio)
                updateCustomRows()
                updatePreviewViewport()
                saveProjectSettings()
                saveCurrentDraft(refreshUi = true)
                refreshPreview()
                dialog.dismiss()
                navigateTo("editor")
            }
        }
        sheet.addView(startBtn, LinearLayout.LayoutParams(-1, dp(48)))
        sheet.addView(space(8))
        val importBtn = button("Impor File .html ke Proyek", false).apply {
            setOnClickListener {
                if (currentDraftId.isNotBlank()) saveCurrentDraft(refreshUi = false)
                val entered = nameInput.text.toString().trim()
                currentDraftId = "draft_" + System.currentTimeMillis()
                currentProjectName = if (entered.isNotEmpty()) entered else "Proyek Motion"
                if (::editorProjectTitleLabel.isInitialized) editorProjectTitleLabel.text = currentProjectName
                selectedRatio = chosenRatio
                setChoice("ratio", chosenRatio)
                updateCustomRows()
                updatePreviewViewport()
                saveProjectSettings()
                saveCurrentDraft(refreshUi = true)
                dialog.dismiss()
                navigateTo("editor")
                importHtml()
            }
        }
        sheet.addView(importBtn, LinearLayout.LayoutParams(-1, dp(44)))

        root.addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        dialog.setContentView(root)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dialog.show()
    }

    private fun updatePlayPauseIcons(playing: Boolean) {
        val iconRes = if (playing) R.drawable.ic_pause else R.drawable.ic_play
        if (::previewPlayPauseButton.isInitialized) {
            previewPlayPauseButton.setImageResource(iconRes)
        }
        fullscreenPlayPauseButton?.setImageResource(iconRes)
    }

    private fun refreshRatioCardTiles() {
        ratioCardTiles.forEach { (r, tile) ->
            val active = r == selectedRatio
            tile.background = ripple(
                bordered(if (active) accentDim else surfaceHigh, 14, if (active) accent else strokeColor),
                14
            )
            val framePreview = tile.getChildAt(0) as? FrameLayout
            val shapeView = framePreview?.getChildAt(0)
            shapeView?.background = bordered(
                if (active) Color.argb(65, 59, 130, 246) else Color.argb(30, 255, 255, 255),
                3,
                if (active) accentEnd else textSecondary
            )
            val lbl = tile.getChildAt(2) as? TextView
            lbl?.setTextColor(if (active) accentEnd else textPrimary)
        }
    }

    private fun buildEditorPage(): LinearLayout {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(6, 8, 12))
        }

        // 1. Minimalist Top Bar
        val editorHeader = horizontal().apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.rgb(14, 17, 24))
        }
        val backHomeBtn = smallTextButton("←")
        backHomeBtn.contentDescription = "Kembali ke Beranda"
        backHomeBtn.setOnClickListener { navigateTo("home") }
        editorHeader.addView(backHomeBtn, LinearLayout.LayoutParams(dp(40), dp(34)))
        editorHeader.addView(spaceWidth(10))

        val titleWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        editorProjectTitleLabel = label(currentProjectName, 14, textPrimary, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        titleWrap.addView(editorProjectTitleLabel)
        editorCanvasSummary = label("", 10, textSecondary, false).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        titleWrap.addView(space(1))
        titleWrap.addView(editorCanvasSummary)
        updateEditorCanvasSummary()
        editorHeader.addView(titleWrap)

        previewRatioBadge = label("16:9", 10, accentEnd, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = bordered(accentDim, 10, accentLine)
        }
        editorHeader.addView(previewRatioBadge)
        editorHeader.addView(spaceWidth(8))

        val exportShortcut = button("Ekspor", true).apply {
            textSize = 12f
            minWidth = 0
            minimumHeight = dp(34)
            setPadding(dp(16), 0, dp(16), 0)
            contentDescription = "Buka pengaturan ekspor"
            setOnClickListener { navigateTo("export") }
        }
        editorHeader.addView(exportShortcut, LinearLayout.LayoutParams(-2, dp(34)))
        root.addView(editorHeader)
        root.addView(View(this).apply { setBackgroundColor(strokeColor) }, LinearLayout.LayoutParams(-1, dp(1)))

        // 2. Cinema Preview Stage
        preview = WebView(this).apply {
            setBackgroundColor(Color.rgb(10, 12, 18))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = false
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                    if (consoleMessage != null && consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                        val line = consoleMessage.lineNumber()
                        val msg = consoleMessage.message().orEmpty().trim()
                        if (msg.isNotEmpty()) {
                            runOnUiThread {
                                previewRuntimeError = if (line > 0) "JS Error (baris $line): $msg" else "JS Error: $msg"
                                refreshHtmlValidationUi()
                            }
                        }
                    }
                    return super.onConsoleMessage(consoleMessage)
                }
            }
            webViewClient = WebViewClient()
        }
        previewStage = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(6, 8, 12))
            setPadding(dp(10), dp(10), dp(10), dp(10))
            clipToOutline = true
        }
        previewViewport = FrameLayout(this).apply {
            background = rounded(Color.rgb(10, 12, 18), 6)
            clipToOutline = true
        }
        previewViewport.addView(preview, FrameLayout.LayoutParams(-1, -1))
        previewStage.addView(
            previewViewport,
            FrameLayout.LayoutParams(dp(320), dp(180), Gravity.CENTER)
        )
        previewStage.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if ((right - left) != (oldRight - oldLeft) || (bottom - top) != (oldBottom - oldTop)) {
                updatePreviewViewport()
            }
        }
        previewStage.post { updatePreviewViewport() }
        root.addView(previewStage, LinearLayout.LayoutParams(-1, 0, 1f))

        // Validation Banner
        val editorBannerPair = createValidationBanner()
        editorValidationBanner = editorBannerPair.first
        editorValidationText = editorBannerPair.second
        root.addView(editorValidationBanner)

        // 3. Transport Row (Icon Play/Pause) + CapCut Video Frame Filmstrip Timeline
        val transportDeck = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(15, 18, 26))
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }
        val transportRow = horizontal()
        val resetBtn = smallTextButton("↺")
        resetBtn.contentDescription = "Reset preview"
        resetBtn.setOnClickListener { stopPreview() }
        transportRow.addView(resetBtn, LinearLayout.LayoutParams(dp(36), dp(34)))
        transportRow.addView(spaceWidth(6))
        val refreshBtn = smallTextButton("⟳")
        refreshBtn.contentDescription = "Muat ulang preview HTML"
        refreshBtn.setOnClickListener { refreshPreview(); toast("Preview diperbarui") }
        transportRow.addView(refreshBtn, LinearLayout.LayoutParams(dp(36), dp(34)))

        transportRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        previewPlayPauseButton = android.widget.ImageButton(this).apply {
            setImageResource(R.drawable.ic_play)
            imageTintList = ColorStateList.valueOf(accentOn)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = ripple(primaryFill(20), 20)
            contentDescription = "Play atau Pause preview"
            setOnClickListener {
                if (previewIsPlaying) pausePreview() else playPreview()
            }
        }
        transportRow.addView(previewPlayPauseButton, LinearLayout.LayoutParams(dp(44), dp(40)))
        transportRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))

        val fullscreen = android.widget.ImageButton(this).apply {
            setImageResource(R.drawable.ic_maximize)
            imageTintList = ColorStateList.valueOf(textPrimary)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = ripple(bordered(surfaceHigh, 12, strokeColor), 12)
            contentDescription = "Tampilkan preview layar penuh"
            setOnClickListener { openFullscreenPreview() }
        }
        transportRow.addView(fullscreen, LinearLayout.LayoutParams(dp(38), dp(34)))
        transportDeck.addView(transportRow)
        transportDeck.addView(space(8))

        timeline = android.widget.SeekBar(this).apply {
            max = 10_000
            progress = 0
            visibility = View.GONE
        }
        transportDeck.addView(timeline)

        timelineFilmstrip = TimelineFilmstripView(this).apply {
            max = 10_000
            progress = 0
            onScrubStart = {
                previewWasPlayingBeforeScrub = previewIsPlaying
                if (previewIsPlaying) pausePreview()
            }
            onScrubChange = { value ->
                timeline.progress = value
                val durationMs = getDurationSeconds() * 1000
                val positionMs = durationMs * value / 10_000
                timelineLabel.text = formatTime(positionMs) + " / " + formatTime(durationMs)
                seekPreviewAnimation(positionMs / 1000.0, resume = false)
            }
            onScrubStop = {
                val durationMs = getDurationSeconds() * 1000
                val positionMs = durationMs * timeline.progress / 10_000
                seekPreviewAnimation(positionMs / 1000.0, resume = previewWasPlayingBeforeScrub)
                if (previewWasPlayingBeforeScrub) startPreviewPlayback(positionMs)
                previewWasPlayingBeforeScrub = false
            }
        }
        transportDeck.addView(timelineFilmstrip, LinearLayout.LayoutParams(-1, dp(42)))
        transportDeck.addView(space(4))
        timelineLabel = label(formatTime(0) + " / " + formatTime(getDurationSeconds() * 1000), 10, textSecondary, true).apply {
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
        }
        transportDeck.addView(timelineLabel, LinearLayout.LayoutParams(-1, -2))
        root.addView(View(this).apply { setBackgroundColor(strokeColor) }, LinearLayout.LayoutParams(-1, dp(1)))
        root.addView(transportDeck)

        // Sheet 1: Visual Aspect Ratio Selector
        val ratioSheetBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        ratioCardTiles.clear()
        val ratioSpec = listOf(
            Triple("16:9", 26, 15),
            Triple("9:16", 14, 25),
            Triple("1:1", 20, 20),
            Triple("4:5", 17, 21),
            Triple("21:9", 28, 12),
            Triple("Custom", 22, 16)
        )
        val ratioRow1 = horizontal()
        val ratioRow2 = horizontal()
        ratioSpec.forEachIndexed { idx, (rName, rw, rh) ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(10), dp(6), dp(10))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    selectedRatio = rName
                    refreshRatioCardTiles()
                    updateCustomRows()
                    updatePreviewViewport()
                    saveProjectSettings()
                }
            }
            val shapeHolder = FrameLayout(this)
            val shapeBox = View(this)
            shapeHolder.addView(shapeBox, FrameLayout.LayoutParams(dp(rw), dp(rh), Gravity.CENTER))
            tile.addView(shapeHolder, LinearLayout.LayoutParams(dp(32), dp(28)))
            tile.addView(space(6))
            tile.addView(label(rName, 11, textPrimary, true).apply { gravity = Gravity.CENTER })
            ratioCardTiles[rName] = tile

            val targetRow = if (idx < 3) ratioRow1 else ratioRow2
            targetRow.addView(tile, LinearLayout.LayoutParams(0, dp(72), 1f).apply {
                if (targetRow.childCount > 0) marginStart = dp(8)
            })
        }
        refreshRatioCardTiles()
        ratioSheetBody.addView(ratioRow1)
        ratioSheetBody.addView(space(8))
        ratioSheetBody.addView(ratioRow2)

        customRatioRow = horizontal().apply { visibility = View.GONE }
        ratioNumerator = numberField("Lebar rasio", projectSettings.customRatioNumerator.toString())
        ratioDenominator = numberField("Tinggi rasio", projectSettings.customRatioDenominator.toString())
        customRatioRow.addView(ratioNumerator, LinearLayout.LayoutParams(0, dp(42), 1f))
        customRatioRow.addView(spaceWidth(8))
        customRatioRow.addView(ratioDenominator, LinearLayout.LayoutParams(0, dp(42), 1f))
        ratioSheetBody.addView(space(10))
        ratioSheetBody.addView(customRatioRow)
        val ratioProjectWatcher = projectSettingsWatcher {
            updatePreviewViewport()
            saveProjectSettings()
        }
        ratioNumerator.addTextChangedListener(ratioProjectWatcher)
        ratioDenominator.addTextChangedListener(ratioProjectWatcher)

        // Sheet 2: Background + Modern HSV Color Picker
        val bgSheetBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        addChoiceGroup(
            bgSheetBody, "backgroundMode",
            listOf("Original", "Solid", "Green Screen"),
            selectedBackgroundMode
        ) {
            selectedBackgroundMode = it
            if (it == "Green Screen" && selectedBackgroundColor == "#071321") {
                selectedBackgroundColor = "#00FF00"
                backgroundHexInput.setText(selectedBackgroundColor)
                backgroundColorPreview.background = rounded(parseProjectColor(selectedBackgroundColor), 10)
                if (::bgHsvPicker.isInitialized) bgHsvPicker.setHexColor(selectedBackgroundColor)
            }
            updateBackgroundControls()
            saveProjectSettings()
            refreshPreview()
        }
        bgSheetBody.addView(space(10))
        bgHsvPicker = HsvColorPickerView(this).apply {
            setHexColor(selectedBackgroundColor)
            onColorChanged = { hex ->
                selectedBackgroundColor = hex
                if (selectedBackgroundMode == "Original") {
                    selectedBackgroundMode = "Solid"
                    setChoice("backgroundMode", "Solid")
                    updateBackgroundControls()
                }
                backgroundHexInput.setText(hex)
                backgroundColorPreview.background = rounded(parseProjectColor(hex), 10)
                saveProjectSettings()
                refreshPreview()
            }
        }
        bgSheetBody.addView(bgHsvPicker, LinearLayout.LayoutParams(-1, dp(148)))
        bgSheetBody.addView(space(10))

        val backgroundRow = horizontal()
        backgroundColorPreview = View(this).apply {
            background = rounded(parseProjectColor(selectedBackgroundColor), 10)
        }
        backgroundRow.addView(backgroundColorPreview, LinearLayout.LayoutParams(dp(40), dp(40)))
        backgroundRow.addView(spaceWidth(8))
        backgroundHexInput = EditText(this).apply {
            hint = "#071321"
            setText(selectedBackgroundColor)
            setTextColor(textPrimary)
            setHintTextColor(textSecondary)
            textSize = 13f
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setPadding(dp(12), 0, dp(12), 0)
            background = fieldBg(12)
        }
        backgroundRow.addView(backgroundHexInput, LinearLayout.LayoutParams(0, dp(40), 1f))
        val applyColor = smallTextButton("Terapkan")
        applyColor.setOnClickListener {
            val color = normalizeHexColor(backgroundHexInput.text.toString())
            if (color == null) {
                toast("Gunakan kode HEX seperti #12AEEF")
            } else {
                selectedBackgroundColor = color
                backgroundHexInput.setText(color)
                backgroundColorPreview.background = rounded(parseProjectColor(color), 10)
                bgHsvPicker.setHexColor(color)
                saveProjectSettings()
                refreshPreview()
            }
        }
        backgroundRow.addView(spaceWidth(6))
        backgroundRow.addView(applyColor)
        bgSheetBody.addView(backgroundRow)
        val swatches = horizontal()
        listOf("#071321", "#FFFFFF", "#000000", "#00FF00", "#3B82F6", "#F59E0B").forEach { hex ->
            val swatch = View(this).apply {
                background = GradientDrawable().apply {
                    setColor(parseProjectColor(hex))
                    cornerRadius = dp(9).toFloat()
                    setStroke(dp(1), strokeColor)
                }
                isClickable = true
                setOnClickListener {
                    selectedBackgroundColor = hex
                    backgroundHexInput.setText(hex)
                    backgroundColorPreview.background = rounded(parseProjectColor(hex), 10)
                    bgHsvPicker.setHexColor(hex)
                    saveProjectSettings()
                    refreshPreview()
                }
            }
            swatches.addView(swatch, LinearLayout.LayoutParams(0, dp(28), 1f).apply {
                if (swatches.childCount > 0) marginStart = dp(6)
            })
        }
        bgSheetBody.addView(space(8))
        bgSheetBody.addView(swatches)
        backgroundHexInput.addTextChangedListener(projectSettingsWatcher {
            normalizeHexColor(backgroundHexInput.text.toString())?.let { color ->
                selectedBackgroundColor = color
                backgroundColorPreview.background = rounded(parseProjectColor(color), 10)
                bgHsvPicker.setHexColor(color)
                saveProjectSettings()
            }
        })

        // Sheet 3: Duration + Clean Speed Slider
        val timeSheetBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val durationHeader = horizontal()
        durationHeader.addView(label("Durasi proyek", 11, textSecondary, true), LinearLayout.LayoutParams(0, -2, 1f))
        durationValueLabel = label(projectSettings.durationSeconds.toString() + " detik", 12, accentEnd, true)
        durationHeader.addView(durationValueLabel)
        timeSheetBody.addView(durationHeader)
        durationSeek = android.widget.SeekBar(this).apply {
            max = 29
            progress = projectSettings.durationSeconds - 1
            progressTintList = ColorStateList.valueOf(accent)
            thumbTintList = ColorStateList.valueOf(textPrimary)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val seconds = progress + 1
                        durationValueLabel.text = seconds.toString() + " detik"
                        saveProjectSettings()
                        updateTimelineDuration()
                    }
                }
                override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
            })
        }
        timeSheetBody.addView(durationSeek)
        timeSheetBody.addView(space(16))

        val speedHeader = horizontal()
        speedHeader.addView(label("Kecepatan animasi", 11, textSecondary, true), LinearLayout.LayoutParams(0, -2, 1f))
        speedValueLabel = label(
            String.format(java.util.Locale.US, "%.2f×", projectSettings.playbackSpeed),
            12, accentEnd, true
        )
        speedHeader.addView(speedValueLabel)
        timeSheetBody.addView(speedHeader)

        customSpeedRow = horizontal().apply { visibility = View.GONE }
        speedInput = decimalField("0.25–4.0", projectSettings.playbackSpeed.toString())
        customSpeedRow.addView(speedInput, LinearLayout.LayoutParams(-1, dp(42)))
        timeSheetBody.addView(customSpeedRow)

        speedSeek = android.widget.SeekBar(this).apply {
            max = 75
            progress = ((projectSettings.playbackSpeed - 0.25) / 0.05).toInt().coerceIn(0, 75)
            progressTintList = ColorStateList.valueOf(accent)
            thumbTintList = ColorStateList.valueOf(textPrimary)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: android.widget.SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val spd = (0.25 + value * 0.05).coerceIn(0.25, 4.0)
                        val spdStr = String.format(java.util.Locale.US, "%.2f", spd)
                        speedValueLabel.text = spdStr + "×"
                        selectedVideoSpeed = "Custom"
                        speedInput.setText(spdStr)
                        saveProjectSettings()
                    }
                }
                override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
            })
        }
        timeSheetBody.addView(speedSeek)
        val speedTicks = horizontal()
        speedTicks.addView(label("0.25×", 10, textSecondary, false), LinearLayout.LayoutParams(0, -2, 1f))
        speedTicks.addView(label("1.0×", 10, textSecondary, false).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, -2, 1f))
        speedTicks.addView(label("4.0×", 10, textSecondary, false).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(0, -2, 1f))
        timeSheetBody.addView(speedTicks)
        updateTimelineDuration()

        // Sheet 4: Source HTML
        val codeSheetBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val sourceHeaderActions = horizontal()
        val importHeaderButton = smallTextButton("Impor")
        importHeaderButton.contentDescription = "Impor file HTML"
        importHeaderButton.setOnClickListener { importHtml() }
        sourceHeaderActions.addView(importHeaderButton, LinearLayout.LayoutParams(0, dp(40), 1f))
        sourceHeaderActions.addView(spaceWidth(6))
        val clearHeaderButton = dangerSmallTextButton("Hapus kode")
        clearHeaderButton.setOnClickListener { clearEditorCode() }
        sourceHeaderActions.addView(clearHeaderButton, LinearLayout.LayoutParams(0, dp(40), 1f))
        sourceHeaderActions.addView(spaceWidth(6))
        editorToggle = smallTextButton("Edit kode")
        sourceHeaderActions.addView(editorToggle, LinearLayout.LayoutParams(0, dp(40), 1f))
        codeSheetBody.addView(sourceHeaderActions)

        editorPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.VISIBLE
        }
        editor = EditText(this).apply {
            setTextColor(textPrimary)
            setHintTextColor(textSecondary)
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.TOP or Gravity.START
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = 8
            maxLines = 15
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = fieldBg(14)
            setHorizontallyScrolling(false)
        }
        editorPanel.addView(space(10))
        editorPanel.addView(editor, LinearLayout.LayoutParams(-1, dp(200)))
        val editorActions = horizontal()
        val update = button("Terapkan ke preview", true)
        update.setOnClickListener {
            refreshPreview()
            toast("Source diterapkan ke preview")
            activeEditorSheet?.dismiss()
        }
        editorActions.addView(update, LinearLayout.LayoutParams(-1, dp(44)))
        editorPanel.addView(space(9))
        editorPanel.addView(editorActions)
        codeSheetBody.addView(editorPanel)
        editor.addTextChangedListener(projectSettingsWatcher {
            previewRuntimeError = null
            refreshHtmlValidationUi()
        })
        editorToggle.setOnClickListener {
            val opening = editorPanel.visibility != View.VISIBLE
            editorPanel.visibility = if (opening) View.VISIBLE else View.GONE
            editorToggle.text = if (opening) "Tutup kode" else "Edit kode"
        }

        // 4. Clean CapCut Bottom Tool Bar
        root.addView(View(this).apply { setBackgroundColor(strokeColor) }, LinearLayout.LayoutParams(-1, dp(1)))
        val bottomToolBar = horizontal().apply {
            setPadding(dp(6), dp(8), dp(6), dp(10))
            setBackgroundColor(Color.rgb(14, 17, 24))
            weightSum = 4f
        }
        fun addEditorTool(iconRes: Int, title: String, action: () -> Unit) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(4), dp(4), dp(4))
                background = ripple(rounded(Color.TRANSPARENT, 12), 12)
                isClickable = true
                isFocusable = true
                setOnClickListener { action() }
            }
            item.addView(iconView(iconRes, 21, textPrimary))
            item.addView(space(5))
            item.addView(label(title, 10, textSecondary, true).apply {
                gravity = Gravity.CENTER
                maxLines = 1
            })
            bottomToolBar.addView(item, LinearLayout.LayoutParams(0, -2, 1f))
        }
        addEditorTool(R.drawable.ic_sliders, "Kanvas") {
            openEditorBottomSheet("Kanvas", "Pilih aspect ratio kanvas", ratioSheetBody)
        }
        addEditorTool(R.drawable.ic_sparkles, "Latar") {
            openEditorBottomSheet("Latar belakang", "Mode latar & pemilih warna", bgSheetBody)
        }
        addEditorTool(R.drawable.ic_gauge, "Waktu") {
            openEditorBottomSheet("Durasi & Kecepatan", "", timeSheetBody)
        }
        addEditorTool(R.drawable.ic_code, "Kode") {
            openEditorBottomSheet("Source HTML", "", codeSheetBody)
        }
        root.addView(bottomToolBar, LinearLayout.LayoutParams(-1, dp(64)))
        return root
    }

    private fun buildPromptPage(): ScrollView {
        val page = pageScroll()
        val content = page.second

        val intro = card()
        intro.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.rgb(22, 30, 48), Color.rgb(18, 22, 33))
        ).apply {
            cornerRadius = dp(20).toFloat()
            setStroke(dp(1), Color.rgb(45, 62, 95))
        }
        intro.addView(label("PROMPT STUDIO · VISUAL CONTROLS", 10, accent, true))
        intro.addView(space(7))
        intro.addView(label("Atur dengan tombol, prompt jadi otomatis.", 19, textPrimary, true))
        intro.addView(space(6))
        intro.addView(label(
            "Pilih tampilan, gerakan, ukuran, warna, dan durasi di bawah. Prompt akan dirakit otomatis tanpa perlu mengedit instruksi panjang.",
            11, textSecondary, false
        ))
        promptProjectSummary = label("", 10, accent, true).apply {
            typeface = Typeface.MONOSPACE
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = rounded(Color.rgb(16, 20, 30), 12)
        }
        intro.addView(space(10))
        intro.addView(promptProjectSummary)
        updatePromptProjectSummary()
        content.addView(intro)
        content.addView(space(10))
        val templateCard = card()
        templateCard.addView(cardHeader(R.drawable.ic_film, "1. Tujuan video", "TEMPLATE"))
        templateCard.addView(space(8))
        addChoiceGroup(
            templateCard, "promptTemplate",
            listOf("Motion", "Logo", "Typography", "Loop", "Product", "Social"),
            "Motion"
        ) { shortName ->
            selectedPromptTemplate = promptTemplateFullName(shortName)
            refreshPromptOutput()
        }
        content.addView(templateCard)
        content.addView(space(10))

        val creativeCard = card()
        creativeCard.addView(cardHeader(R.drawable.ic_sparkles, "2. Tampilan & karakter", "PILIHAN VISUAL"))
        creativeCard.addView(space(8))
        creativeCard.addView(label("Gaya visual", 11, textSecondary, true))
        addChoiceGroup(
            creativeCard, "promptVisualStyle",
            listOf("3D modern", "2D vector", "Minimal", "Futuristic", "Paper cut", "Abstract"),
            promptVisualStyle
        ) {
            promptVisualStyle = it
            refreshPromptOutput()
        }
        creativeCard.addView(space(10))
        creativeCard.addView(label("Suasana", 11, textSecondary, true))
        addChoiceGroup(
            creativeCard, "promptMood",
            listOf("Premium", "Playful", "Luxury", "Tech", "Calm", "Energetic"),
            promptMood
        ) {
            promptMood = it
            refreshPromptOutput()
        }
        creativeCard.addView(space(10))
        creativeCard.addView(label("Gerakan utama", 11, textSecondary, true))
        addChoiceGroup(
            creativeCard, "promptMotion",
            listOf("Smooth cinematic", "Bounce", "Morphing", "Parallax", "Kinetic", "Seamless loop"),
            promptMotion
        ) {
            promptMotion = it
            refreshPromptOutput()
        }
        creativeCard.addView(space(10))
        creativeCard.addView(label("Gerakan kamera", 11, textSecondary, true))
        addChoiceGroup(
            creativeCard, "promptCamera",
            listOf("Push-in halus", "Static", "Pan", "Orbit", "Dynamic", "Top-down"),
            promptCamera
        ) {
            promptCamera = it
            refreshPromptOutput()
        }
        creativeCard.addView(space(10))
        creativeCard.addView(label("Pencahayaan", 11, textSecondary, true))
        addChoiceGroup(
            creativeCard, "promptLighting",
            listOf("Soft studio", "Neon glow", "Dramatic", "Natural", "Rim light", "Flat clean"),
            promptLighting
        ) {
            promptLighting = it
            refreshPromptOutput()
        }
        creativeCard.addView(space(10))
        creativeCard.addView(label("Teks di dalam video", 11, textSecondary, true))
        addChoiceGroup(
            creativeCard, "promptTypography",
            listOf("Minimal", "Headline", "Logo + title", "Captions", "No text", "Kinetic type"),
            promptTypography
        ) {
            promptTypography = it
            refreshPromptOutput()
        }
        content.addView(creativeCard)
        content.addView(space(10))

        val canvasCard = card()
        canvasCard.addView(cardHeader(R.drawable.ic_sliders, "3. Kanvas & output", "SINKRON EDITOR"))
        canvasCard.addView(space(5))
        canvasCard.addView(label(
            "Setelan di sini langsung menjadi setelan proyek yang sama di halaman Editor.",
            10, textSecondary, false
        ))
        canvasCard.addView(space(10))
        canvasCard.addView(label("Resolusi", 11, textSecondary, true))
        addChoiceGroup(
            canvasCard, "promptResolution",
            listOf("720p", "1080p", "2K", "4K", "Custom"),
            selectedResolution
        ) {
            selectedResolution = it
            setChoice("resolution", it)
            promptCustomSizeRow.visibility = if (it == "Custom") View.VISIBLE else View.GONE
            updateCustomRows()
            updatePreviewViewport()
            saveProjectSettings()
            refreshPromptOutput()
        }
        promptCustomSizeRow = horizontal().apply {
            visibility = if (selectedResolution == "Custom") View.VISIBLE else View.GONE
        }
        promptCustomWidthInput = numberField("Lebar px", projectSettings.customWidth.toString())
        promptCustomHeightInput = numberField("Tinggi px", projectSettings.customHeight.toString())
        promptCustomSizeRow.addView(promptCustomWidthInput, LinearLayout.LayoutParams(0, dp(42), 1f))
        promptCustomSizeRow.addView(spaceWidth(8))
        promptCustomSizeRow.addView(promptCustomHeightInput, LinearLayout.LayoutParams(0, dp(42), 1f))
        canvasCard.addView(space(7))
        canvasCard.addView(promptCustomSizeRow)
        val customSizeWatcher = projectSettingsWatcher {
            if (::customWidth.isInitialized && customWidth.text.toString() != promptCustomWidthInput.text.toString()) {
                customWidth.setText(promptCustomWidthInput.text.toString())
            }
            if (::customHeight.isInitialized && customHeight.text.toString() != promptCustomHeightInput.text.toString()) {
                customHeight.setText(promptCustomHeightInput.text.toString())
            }
            updatePreviewViewport()
            saveProjectSettings()
            refreshPromptOutput()
        }
        promptCustomWidthInput.addTextChangedListener(customSizeWatcher)
        promptCustomHeightInput.addTextChangedListener(customSizeWatcher)

        canvasCard.addView(space(12))
        canvasCard.addView(label("Rasio video", 11, textSecondary, true))
        addChoiceGroup(
            canvasCard, "promptRatio",
            listOf("16:9", "9:16", "1:1", "4:5", "21:9", "Custom"),
            selectedRatio
        ) {
            selectedRatio = it
            setChoice("ratio", it)
            promptCustomRatioRow.visibility =
                if (it == "Custom" && selectedResolution != "Custom") View.VISIBLE else View.GONE
            updateCustomRows()
            updatePreviewViewport()
            saveProjectSettings()
            refreshPromptOutput()
        }
        promptCustomRatioRow = horizontal().apply {
            visibility = if (selectedRatio == "Custom" && selectedResolution != "Custom") View.VISIBLE else View.GONE
        }
        promptRatioNumeratorInput = numberField("Rasio lebar", projectSettings.customRatioNumerator.toString())
        promptRatioDenominatorInput = numberField("Rasio tinggi", projectSettings.customRatioDenominator.toString())
        promptCustomRatioRow.addView(promptRatioNumeratorInput, LinearLayout.LayoutParams(0, dp(42), 1f))
        promptCustomRatioRow.addView(spaceWidth(8))
        promptCustomRatioRow.addView(promptRatioDenominatorInput, LinearLayout.LayoutParams(0, dp(42), 1f))
        canvasCard.addView(space(7))
        canvasCard.addView(promptCustomRatioRow)
        val customRatioWatcher = projectSettingsWatcher {
            if (::ratioNumerator.isInitialized && ratioNumerator.text.toString() != promptRatioNumeratorInput.text.toString()) {
                ratioNumerator.setText(promptRatioNumeratorInput.text.toString())
            }
            if (::ratioDenominator.isInitialized && ratioDenominator.text.toString() != promptRatioDenominatorInput.text.toString()) {
                ratioDenominator.setText(promptRatioDenominatorInput.text.toString())
            }
            updatePreviewViewport()
            saveProjectSettings()
            refreshPromptOutput()
        }
        promptRatioNumeratorInput.addTextChangedListener(customRatioWatcher)
        promptRatioDenominatorInput.addTextChangedListener(customRatioWatcher)

        canvasCard.addView(space(13))
        canvasCard.addView(label("Mode background", 11, textSecondary, true))
        addChoiceGroup(
            canvasCard, "promptBackgroundMode",
            listOf("Original", "Solid", "Green Screen"),
            selectedBackgroundMode
        ) {
            selectedBackgroundMode = it
            setChoice("backgroundMode", it)
            if (it == "Green Screen" && selectedBackgroundColor == "#071321") {
                selectedBackgroundColor = "#00FF00"
            }
            applyPromptBackgroundColor(selectedBackgroundColor, false)
            promptBackgroundHexInput.isEnabled = it != "Original"
            updateBackgroundControls()
            saveProjectSettings()
            refreshPreview()
            refreshPromptOutput()
        }
        canvasCard.addView(space(8))
        val colorRow = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
        promptBackgroundPreview = View(this).apply {
            background = rounded(parseProjectColor(selectedBackgroundColor), 11)
        }
        colorRow.addView(promptBackgroundPreview, LinearLayout.LayoutParams(dp(42), dp(42)))
        colorRow.addView(spaceWidth(8))
        promptBackgroundHexInput = EditText(this).apply {
            hint = "#00FF00"
            setText(selectedBackgroundColor)
            setTextColor(textPrimary)
            setHintTextColor(textSecondary)
            textSize = 12f
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setPadding(dp(11), 0, dp(11), 0)
            background = fieldBg(11)
            isEnabled = selectedBackgroundMode != "Original"
        }
        colorRow.addView(promptBackgroundHexInput, LinearLayout.LayoutParams(0, dp(42), 1f))
        colorRow.addView(spaceWidth(7))
        val applyColor = smallTextButton("Terapkan")
        applyColor.setOnClickListener {
            val color = normalizeHexColor(promptBackgroundHexInput.text.toString())
            if (color == null) {
                toast("Masukkan HEX seperti #12AEEF")
            } else {
                applyPromptBackgroundColor(color, true)
            }
        }
        colorRow.addView(applyColor)
        canvasCard.addView(colorRow)

        val colorActions = horizontal()
        val pickerButton = smallTextButton("Pilih warna bebas")
        pickerButton.setOnClickListener { showPromptColorPicker() }
        colorActions.addView(pickerButton, LinearLayout.LayoutParams(0, dp(40), 1f))
        colorActions.addView(spaceWidth(7))
        val greenButton = smallTextButton("Green")
        greenButton.setOnClickListener {
            selectedBackgroundMode = "Green Screen"
            setChoice("promptBackgroundMode", selectedBackgroundMode)
            setChoice("backgroundMode", selectedBackgroundMode)
            applyPromptBackgroundColor("#00FF00", true)
            promptBackgroundHexInput.isEnabled = true
        }
        colorActions.addView(greenButton, LinearLayout.LayoutParams(0, dp(40), 0.55f))
        canvasCard.addView(space(7))
        canvasCard.addView(colorActions)
        val palette = horizontal()
        listOf("#071321", "#FFFFFF", "#000000", "#00FF00", "#00AEEF", "#FFB000", "#FF4D6D").forEach { hex ->
            val swatch = View(this).apply {
                background = GradientDrawable().apply {
                    setColor(parseProjectColor(hex))
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(1), Color.rgb(71, 95, 140))
                }
                isClickable = true
                contentDescription = "Pilih warna $hex"
                setOnClickListener { applyPromptBackgroundColor(hex, true) }
            }
            palette.addView(swatch, LinearLayout.LayoutParams(0, dp(28), 1f).apply {
                if (palette.childCount > 0) marginStart = dp(5)
            })
        }
        canvasCard.addView(space(7))
        canvasCard.addView(palette)
        canvasCard.addView(space(4))
        canvasCard.addView(label(
            "Original mengikuti HTML · Solid memakai warna pilihan · Green Screen memakai hijau chroma key rata.",
            10, textSecondary, false
        ))
        promptBackgroundHexInput.addTextChangedListener(projectSettingsWatcher {
            normalizeHexColor(promptBackgroundHexInput.text.toString())?.let { hex ->
                promptBackgroundPreview.background = rounded(parseProjectColor(hex), 11)
            }
        })

        canvasCard.addView(space(14))
        val durationHeader = horizontal()
        durationHeader.addView(label("Durasi", 11, textSecondary, true), LinearLayout.LayoutParams(0, -2, 1f))
        promptDurationLabel = label(projectSettings.durationSeconds.toString() + " detik", 12, accent, true)
        durationHeader.addView(promptDurationLabel)
        canvasCard.addView(durationHeader)
        promptDurationSeek = android.widget.SeekBar(this).apply {
            max = 29
            progress = projectSettings.durationSeconds - 1
            progressTintList = ColorStateList.valueOf(accent)
            thumbTintList = ColorStateList.valueOf(accent)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val seconds = progress + 1
                    promptDurationLabel.text = "$seconds detik"
                    if (::durationSeek.isInitialized) durationSeek.progress = seconds - 1
                    saveProjectSettings()
                    updateTimelineDuration()
                    refreshPromptOutput()
                }
                override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
            })
        }
        canvasCard.addView(promptDurationSeek)

        canvasCard.addView(space(13))
        canvasCard.addView(label("Kecepatan animasi", 11, textSecondary, true))
        addChoiceGroup(
            canvasCard, "promptSpeed",
            listOf("0.25×", "0.5×", "0.75×", "1×", "1.25×", "1.5×", "2×", "3×", "4×", "Custom"),
            selectedVideoSpeed
        ) {
            selectedVideoSpeed = it
            setChoice("videoSpeed", it)
            promptCustomSpeedRow.visibility = if (it == "Custom") View.VISIBLE else View.GONE
            if (it != "Custom") {
                val value = it.replace("×", "")
                if (speedInput.text.toString() != value) speedInput.setText(value)
                promptSpeedInput.setText(value)
            }
            updateCustomRows()
            saveProjectSettings()
            refreshPromptOutput()
        }
        promptCustomSpeedRow = horizontal().apply {
            visibility = if (selectedVideoSpeed == "Custom") View.VISIBLE else View.GONE
        }
        promptSpeedInput = decimalField("Custom speed 0.25–4.0", projectSettings.playbackSpeed.toString())
        promptCustomSpeedRow.addView(promptSpeedInput, LinearLayout.LayoutParams(-1, dp(42)))
        canvasCard.addView(space(7))
        canvasCard.addView(promptCustomSpeedRow)
        promptSpeedInput.addTextChangedListener(projectSettingsWatcher {
            val value = promptSpeedInput.text.toString().toDoubleOrNull()
            if (value != null && value in 0.25..4.0) {
                if (::speedInput.isInitialized && speedInput.text.toString() != value.toString()) {
                    speedInput.setText(value.toString())
                }
                saveProjectSettings()
                refreshPromptOutput()
            }
        })
        content.addView(canvasCard)
        content.addView(space(10))

        val ideaCard = card()
        ideaCard.addView(cardHeader(R.drawable.ic_code, "4. Isi ide utama", "OPSIONAL"))
        ideaCard.addView(space(7))
        promptIdeaInput = EditText(this).apply {
            hint = "Contoh: intro brand kopi, logo muncul dari partikel, warna hitam-emas..."
            setTextColor(textPrimary)
            setHintTextColor(textSecondary)
            textSize = 12f
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 3
            maxLines = 5
            setPadding(dp(13), dp(12), dp(13), dp(12))
            background = fieldBg(13)
            setHorizontallyScrolling(false)
        }
        ideaCard.addView(promptIdeaInput, LinearLayout.LayoutParams(-1, dp(104)))
        promptIdeaInput.addTextChangedListener(projectSettingsWatcher { refreshPromptOutput() })
        content.addView(ideaCard)
        content.addView(space(10))

        val outputCard = card()
        outputCard.addView(cardHeader(R.drawable.ic_zap, "5. Prompt otomatis", "SIAP DISALIN"))
        outputCard.addView(space(5))
        outputCard.addView(label(
            "Prompt selalu mengikuti tombol yang kamu pilih. Kolom ini hanya untuk melihat atau penyesuaian opsional.",
            11, textSecondary, false
        ))
        promptOutputInput = EditText(this).apply {
            setTextColor(textPrimary)
            setHintTextColor(textSecondary)
            textSize = 11f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 12
            maxLines = 30
            setPadding(dp(13), dp(13), dp(13), dp(13))
            background = fieldBg(15)
            setHorizontallyScrolling(false)
        }
        outputCard.addView(promptOutputInput, LinearLayout.LayoutParams(-1, dp(320)))
        content.addView(outputCard)
        content.addView(space(10))

        val actions = horizontal()
        val generate = button("Perbarui prompt", false).apply {
            setOnClickListener { refreshPromptOutput(); toast("Prompt diperbarui dari semua pilihan") }
        }
        val copy = button("Salin prompt", true).apply {
            textSize = 13f
            setOnClickListener { copyPromptToClipboard() }
        }
        actions.addView(generate, LinearLayout.LayoutParams(0, dp(48), 0.82f))
        actions.addView(spaceWidth(8))
        actions.addView(copy, LinearLayout.LayoutParams(0, dp(48), 1.18f))
        content.addView(actions)
        content.addView(space(8))
        content.addView(label(
            "Prompt dibuat di perangkat dan disalin ke clipboard. Tidak ada permintaan yang dikirim otomatis ke layanan AI.",
            10, textSecondary, false
        ))
        content.addView(space(16))

        syncPromptControlsFromProjectSettings()
        refreshPromptOutput()
        refreshHtmlValidationUi()
        return page.first
    }

    private fun applyPromptBackgroundColor(value: String, refresh: Boolean) {
        val color = normalizeHexColor(value) ?: return
        selectedBackgroundColor = color
        if (::promptBackgroundHexInput.isInitialized && promptBackgroundHexInput.text.toString() != color) {
            promptBackgroundHexInput.setText(color)
        }
        if (::backgroundHexInput.isInitialized && backgroundHexInput.text.toString() != color) {
            backgroundHexInput.setText(color)
        }
        if (::promptBackgroundPreview.isInitialized) {
            promptBackgroundPreview.background = rounded(parseProjectColor(color), 11)
        }
        if (::backgroundColorPreview.isInitialized) {
            backgroundColorPreview.background = rounded(parseProjectColor(color), 10)
        }
        saveProjectSettings()
        if (refresh) {
            refreshPreview()
            refreshPromptOutput()
        }
    }

    private fun syncPromptControlsFromProjectSettings() {
        if (!::promptCustomWidthInput.isInitialized) return
        setChoice("promptResolution", selectedResolution)
        setChoice("promptRatio", selectedRatio)
        setChoice("promptBackgroundMode", selectedBackgroundMode)
        setChoice("promptSpeed", selectedVideoSpeed)
        promptCustomWidthInput.setText(projectSettings.customWidth.toString())
        promptCustomHeightInput.setText(projectSettings.customHeight.toString())
        promptRatioNumeratorInput.setText(projectSettings.customRatioNumerator.toString())
        promptRatioDenominatorInput.setText(projectSettings.customRatioDenominator.toString())
        promptBackgroundHexInput.setText(selectedBackgroundColor)
        promptBackgroundPreview.background = rounded(parseProjectColor(selectedBackgroundColor), 11)
        promptBackgroundHexInput.isEnabled = selectedBackgroundMode != "Original"
        promptCustomSizeRow.visibility = if (selectedResolution == "Custom") View.VISIBLE else View.GONE
        promptCustomRatioRow.visibility =
            if (selectedRatio == "Custom" && selectedResolution != "Custom") View.VISIBLE else View.GONE
        promptDurationSeek.progress = projectSettings.durationSeconds - 1
        promptDurationLabel.text = projectSettings.durationSeconds.toString() + " detik"
        promptSpeedInput.setText(projectSettings.playbackSpeed.toString())
        promptCustomSpeedRow.visibility = if (selectedVideoSpeed == "Custom") View.VISIBLE else View.GONE
    }

    private fun showPromptColorPicker() {
        val initial = parseProjectColor(selectedBackgroundColor)
        var chosen = initial
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(6))
        }
        val previewColor = View(this).apply {
            background = rounded(chosen, 13)
        }
        panel.addView(previewColor, LinearLayout.LayoutParams(-1, dp(58)))
        panel.addView(space(10))
        val redSeek = android.widget.SeekBar(this).apply {
            max = 255
            progress = Color.red(initial)
        }
        val greenSeek = android.widget.SeekBar(this).apply {
            max = 255
            progress = Color.green(initial)
        }
        val blueSeek = android.widget.SeekBar(this).apply {
            max = 255
            progress = Color.blue(initial)
        }
        fun addChannel(name: String, seek: android.widget.SeekBar) {
            panel.addView(label(name, 11, textSecondary, true))
            panel.addView(seek)
            panel.addView(space(5))
        }
        addChannel("Merah", redSeek)
        addChannel("Hijau", greenSeek)
        addChannel("Biru", blueSeek)
        val hexLabel = label(selectedBackgroundColor, 13, accent, true)
        panel.addView(hexLabel)
        val updateColor = {
            chosen = Color.rgb(redSeek.progress, greenSeek.progress, blueSeek.progress)
            previewColor.background = rounded(chosen, 13)
            hexLabel.text = String.format(
                java.util.Locale.US, "#%02X%02X%02X",
                Color.red(chosen), Color.green(chosen), Color.blue(chosen)
            )
        }
        val listener = object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                updateColor()
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
        }
        redSeek.setOnSeekBarChangeListener(listener)
        greenSeek.setOnSeekBarChangeListener(listener)
        blueSeek.setOnSeekBarChangeListener(listener)
        AlertDialog.Builder(this)
            .setTitle("Pilih warna background")
            .setView(panel)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Gunakan warna") { _, _ ->
                val hex = String.format(
                    java.util.Locale.US, "#%02X%02X%02X",
                    Color.red(chosen), Color.green(chosen), Color.blue(chosen)
                )
                applyPromptBackgroundColor(hex, true)
            }
            .show()
    }

    private fun promptTemplateFullName(shortName: String): String = when (shortName) {
        "Logo" -> "Logo intro / reveal"
        "Typography" -> "Kinetic typography"
        "Loop" -> "Looping background"
        "Product" -> "Product showcase"
        "Social" -> "Social media vertical"
        else -> "Motion graphics modern"
    }

    private fun refreshPromptOutput() {
        if (!::promptOutputInput.isInitialized) return
        val customIdea = if (::promptIdeaInput.isInitialized) {
            promptIdeaInput.text.toString().trim()
        } else ""
        promptOutputInput.setText(buildResponsivePrompt(selectedPromptTemplate, customIdea))
        promptOutputInput.setSelection(0)
    }

    private fun copyPromptToClipboard() {
        if (!::promptOutputInput.isInitialized) return
        val content = promptOutputInput.text.toString().trim()
        if (content.isEmpty()) {
            toast("Prompt masih kosong")
            return
        }
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("DanzKu Motion Studio Prompt", content))
        toast("Prompt lengkap berhasil disalin")
    }

    private fun buildExportPage(): ScrollView {
        val page = pageScroll()
        val content = page.second
        val exportHeader = horizontal().apply { setPadding(0, dp(2), 0, dp(4)) }
        val backEditorBtn = smallTextButton("←")
        backEditorBtn.contentDescription = "Kembali ke Editor"
        backEditorBtn.setOnClickListener { navigateTo("editor") }
        exportHeader.addView(backEditorBtn, LinearLayout.LayoutParams(dp(40), dp(36)))
        exportHeader.addView(spaceWidth(10))
        exportHeader.addView(label("Export Settings", 19, textPrimary, true), LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(exportHeader)
        content.addView(space(12))

        val summaryCard = card().apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(22, 29, 44), Color.rgb(18, 22, 31))
            ).apply {
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.rgb(45, 62, 95))
            }
        }
        summaryCard.addView(cardHeader(R.drawable.ic_film, "Kanvas aktif", "HUD MONITOR"))
        summaryCard.addView(space(6))
        exportProjectSummary = label("", 12, accent, true).apply {
            typeface = Typeface.MONOSPACE
        }
        summaryCard.addView(exportProjectSummary)
        updateExportProjectSummary()
        content.addView(summaryCard)
        content.addView(space(11))

        val resolutionCard = card()
        resolutionCard.addView(cardHeader(R.drawable.ic_sliders, "Resolusi output", "UKURAN PIXEL"))
        resolutionCard.addView(space(10))
        addChoiceGroup(
            resolutionCard, "resolution",
            listOf("720p", "1080p", "2K", "4K", "Custom"),
            selectedResolution
        ) {
            selectedResolution = it
            updateCustomRows()
            updatePreviewViewport()
            updateExportProjectSummary()
            saveProjectSettings()
        }
        customSizeRow = horizontal().apply { visibility = View.GONE }
        customWidth = numberField("Lebar px", projectSettings.customWidth.toString())
        customHeight = numberField("Tinggi px", projectSettings.customHeight.toString())
        customSizeRow.addView(customWidth, LinearLayout.LayoutParams(0, dp(42), 1f))
        customSizeRow.addView(spaceWidth(8))
        customSizeRow.addView(customHeight, LinearLayout.LayoutParams(0, dp(42), 1f))
        resolutionCard.addView(space(7))
        resolutionCard.addView(customSizeRow)
        customWidth.addTextChangedListener(projectSettingsWatcher {
            updatePreviewViewport()
            updateExportProjectSummary()
            saveProjectSettings()
        })
        customHeight.addTextChangedListener(projectSettingsWatcher {
            updatePreviewViewport()
            updateExportProjectSummary()
            saveProjectSettings()
        })
        updateCustomRows()
        updateBackgroundControls()
        updatePreviewViewport()
        content.addView(resolutionCard)
        content.addView(space(10))

        val formatCard = card()
        formatCard.addView(cardHeader(R.drawable.ic_film, "Format output", "CONTAINER"))
        formatCard.addView(space(10))
        addChoiceGroup(formatCard, "format", listOf("MP4", "MOV", "WebM"), selectedFormat) {
            selectedFormat = it
            if (it == "WebM") {
                selectedCodec = "VP9"
                setChoice("codec", "VP9")
            } else if (selectedCodec == "VP9") {
                selectedCodec = "Auto"
                setChoice("codec", "Auto")
            }
            refreshPresetSelection()
        }
        formatCard.addView(space(12))
        formatCard.addView(label("Video codec", 11, textSecondary, true))
        addChoiceGroup(formatCard, "codec", listOf("Auto", "H.264", "H.265", "VP9"), selectedCodec) {
            selectedCodec = it
            if (it == "VP9" && selectedFormat != "WebM") {
                selectedFormat = "WebM"
                setChoice("format", "WebM")
            } else if (it != "VP9" && it != "Auto" && selectedFormat == "WebM") {
                selectedFormat = "MP4"
                setChoice("format", "MP4")
            }
            refreshPresetSelection()
        }
        content.addView(formatCard)
        content.addView(space(10))

        val qualityCard = card()
        qualityCard.addView(cardHeader(R.drawable.ic_gauge, "Kualitas encoding", "FPS & BITRATE"))
        qualityCard.addView(space(10))
        qualityCard.addView(label("Frame rate", 11, textSecondary, true))
        addChoiceGroup(qualityCard, "fps", listOf("24", "30", "60", "Custom"), selectedFps) {
            selectedFps = it
            customFpsRow.visibility = if (it == "Custom") View.VISIBLE else View.GONE
            if (it != "Custom") fpsInput.setText(it)
            refreshPresetSelection()
        }
        customFpsRow = horizontal().apply { visibility = View.GONE }
        fpsInput = numberField("Custom FPS (1–60)", selectedFps)
        customFpsRow.addView(fpsInput, LinearLayout.LayoutParams(-1, dp(42)))
        qualityCard.addView(space(7))
        qualityCard.addView(customFpsRow)
        qualityCard.addView(space(12))

        val bitrateHeader = horizontal()
        bitrateHeader.addView(label("Video bitrate", 11, textSecondary, true), LinearLayout.LayoutParams(0, -2, 1f))
        bitrateHeader.addView(label("Mbps", 10, textSecondary, false))
        qualityCard.addView(bitrateHeader)
        bitrateInput = numberField("1–100 Mbps", "12")
        qualityCard.addView(space(6))
        qualityCard.addView(bitrateInput, LinearLayout.LayoutParams(-1, dp(42)))
        qualityCard.addView(space(7))
        addChoiceGroup(qualityCard, "bitrate", listOf("8", "12", "20", "35", "45"), "12") {
            bitrateInput.setText(it)
            refreshPresetSelection()
        }
        content.addView(qualityCard)
        content.addView(space(10))

        val engineCard = card()
        engineCard.addView(cardHeader(R.drawable.ic_zap, "Render engine", "HARDWARE / CPU"))
        engineCard.addView(space(10))
        var softwarePanelExpanded = selectedRenderEngine == "Software"
        val softwareOptionsPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (softwarePanelExpanded) View.VISIBLE else View.GONE
        }
        val softwareOptionsToggle = smallTextButton("")
        fun updateSoftwareOptionsDisclosure() {
            softwareOptionsPanel.visibility = if (softwarePanelExpanded) View.VISIBLE else View.GONE
            softwareOptionsToggle.text = if (softwarePanelExpanded) {
                "Pengaturan software lanjutan  ▲"
            } else {
                "Software lanjutan · $selectedRenderSpeed / CPU $selectedCpuThreads  ▼"
            }
        }
        softwareOptionsToggle.setOnClickListener {
            softwarePanelExpanded = !softwarePanelExpanded
            updateSoftwareOptionsDisclosure()
        }
        updateSoftwareOptionsDisclosure()
        addChoiceGroup(engineCard, "renderEngine", listOf("Auto", "Hardware", "Software"), selectedRenderEngine) {
            selectedRenderEngine = it
            prefs.edit().putString("render_engine", it).apply()
            if (it == "Software") softwarePanelExpanded = true
            updateSoftwareOptionsDisclosure()
        }
        engineCard.addView(space(6))
        engineCard.addView(label(
            "Auto memakai hardware lebih dulu dan beralih ke Software jika perlu. Hardware wajib MediaCodec yang kompatibel. Software memakai FFmpeg di CPU.",
            10, textSecondary, false
        ))
        engineCard.addView(space(10))
        engineCard.addView(softwareOptionsToggle, LinearLayout.LayoutParams(-1, dp(40)))
        softwareOptionsPanel.addView(space(10))
        softwareOptionsPanel.addView(label("Kecepatan encoder software", 11, textSecondary, true))
        addChoiceGroup(softwareOptionsPanel, "renderSpeed", listOf("Fast", "Balanced", "Quality"), selectedRenderSpeed) {
            selectedRenderSpeed = it
            updateSoftwareOptionsDisclosure()
            refreshPresetSelection()
        }
        softwareOptionsPanel.addView(space(5))
        softwareOptionsPanel.addView(label(
            "Fast: ultrafast · Balanced: veryfast · Quality: medium",
            10, textSecondary, false
        ))
        softwareOptionsPanel.addView(space(11))
        softwareOptionsPanel.addView(label("CPU threads · software", 11, textSecondary, true))
        addChoiceGroup(softwareOptionsPanel, "cpuThreads", listOf("Auto", "4", "6", "Max"), selectedCpuThreads) { value ->
            selectedCpuThreads = value
            prefs.edit().putString("cpu_threads", value).apply()
            updateSoftwareOptionsDisclosure()
        }
        softwareOptionsPanel.addView(space(5))
        softwareOptionsPanel.addView(label(
            Runtime.getRuntime().availableProcessors().toString() +
                " logical cores terdeteksi. Max memakai semua thread yang dilaporkan sistem.",
            10, textSecondary, false
        ))
        engineCard.addView(softwareOptionsPanel)
        content.addView(engineCard)
        content.addView(space(12))

        renderButton = button("Render video di HP", true).apply {
            textSize = 15f
            setOnClickListener { renderLocal() }
        }
        content.addView(renderButton, LinearLayout.LayoutParams(-1, dp(54)))
        content.addView(space(9))

        val statusCard = card()
        val statusHeader = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
        statusHeader.addView(cardHeader(R.drawable.ic_clapperboard, "Status render", "LOCAL"), LinearLayout.LayoutParams(0, -2, 1f))
        renderPercentLabel = label("0%", 14, accent, true).apply {
            typeface = Typeface.MONOSPACE
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = bordered(accentDim, 10, accentLine)
        }
        statusHeader.addView(renderPercentLabel)
        statusCard.addView(statusHeader)
        status = label("Siap · Pengaturan kanvas mengikuti Editor.", 12, textPrimary, false)
        statusCard.addView(status)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = ColorStateList.valueOf(accent)
            progressBackgroundTintList = ColorStateList.valueOf(Color.rgb(34, 40, 54))
        }
        statusCard.addView(space(9))
        statusCard.addView(progress, LinearLayout.LayoutParams(-1, dp(7)))
        statusCard.addView(space(12))
        val logHeader = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
        logHeader.addView(label("Log debug render", 12, textPrimary, true), LinearLayout.LayoutParams(0, -2, 1f))
        logHeader.addView(label("TERSIMPAN DI SESI INI", 9, textSecondary, true))
        statusCard.addView(logHeader)
        renderLogView = TextView(this).apply {
            setTextColor(Color.rgb(191, 219, 254))
            textSize = 10f
            typeface = Typeface.MONOSPACE
            setPadding(dp(10), dp(9), dp(10), dp(9))
            text = "Belum ada proses render."
        }
        renderLogScroll = ScrollView(this).apply {
            isFillViewport = true
            background = rounded(Color.rgb(6, 10, 20), 14)
            addView(renderLogView, FrameLayout.LayoutParams(-1, -2))
        }
        statusCard.addView(space(7))
        statusCard.addView(renderLogScroll, LinearLayout.LayoutParams(-1, dp(142)))

        content.addView(statusCard)
        content.addView(space(12))
        return page.first
    }

    private fun updateExportProjectSummary() {
        if (!::exportProjectSummary.isInitialized) return
        val sizeText = try {
            val size = resolveSize()
            "${size.first}×${size.second} px"
        } catch (_: Throwable) {
            "Ukuran custom belum valid"
        }
        val ratioLabel = if (selectedResolution == "Custom") "Custom" else selectedRatio
        val speedLabel = try { "${getPlaybackSpeed()}×" } catch (_: Throwable) { "${projectSettings.playbackSpeed}×" }
        exportProjectSummary.text =
            "$selectedResolution ($ratioLabel) · $sizeText · ${getDurationSeconds()} detik · $speedLabel · $selectedBackgroundMode"
    }

    private fun buildProjectsPage(): ScrollView {
        val page = pageScroll()
        val content = page.second
        content.addView(pageHeader("Proyek saya", "Kelola draft proyek HTML dan video hasil render."))
        content.addView(space(12))

        val filterBar = horizontal().apply {
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = bordered(fieldColor, 16, strokeColor)
            weightSum = 3f
        }
        fun updateFilterPills() {
            projectFilterButtons.forEach { (key, btn) ->
                val active = key == projectsFilter
                btn.setTextColor(if (active) accentOn else textSecondary)
                btn.background = ripple(if (active) primaryFill(12) else rounded(Color.TRANSPARENT, 12), 12)
            }
        }
        listOf("Semua", "Draft", "Video").forEach { key ->
            val btn = Button(this).apply {
                text = key
                textSize = 12f
                isAllCaps = false
                setTypeface(typeface, Typeface.BOLD)
                minWidth = 0
                minimumHeight = dp(34)
                stateListAnimator = null
                setOnClickListener {
                    projectsFilter = key
                    updateFilterPills()
                    refreshProjects()
                }
            }
            projectFilterButtons[key] = btn
            filterBar.addView(btn, LinearLayout.LayoutParams(0, dp(34), 1f))
        }
        updateFilterPills()
        content.addView(filterBar)
        content.addView(space(12))

        projectsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(projectsContainer)
        return page.first
    }

    private fun buildSettingsPage(): ScrollView {
        val page = pageScroll()
        val content = page.second
        content.addView(pageHeader("Pengaturan", "Info engine render dan aplikasi."))
        content.addView(space(14))

        val engine = card()
        engine.addView(cardHeader(R.drawable.ic_zap, "Render engine", "PERANGKAT INI"))
        engine.addView(space(10))
        infoRow(engine, "Hardware path", "OpenGL ES / EGL → MediaCodec Surface")
        infoRow(engine, "Software fallback", "FFmpegKit · x264 multi-core")
        infoRow(engine, "Logical CPU cores", Runtime.getRuntime().availableProcessors().toString())
        infoRow(engine, "Target ABI", "arm64-v8a")
        infoRow(engine, "Render location", "Perangkat ini · offline capable")
        content.addView(engine)
        content.addView(space(10))

        val app = card()
        app.addView(cardHeader(R.drawable.ic_settings, "Aplikasi", "INFO"))
        app.addView(space(7))
        infoRow(app, "Versi", "0.10.4")
        infoRow(app, "Lisensi", "GPL-3.0 · Open source")
        infoRow(app, "Cloud render", "Tidak digunakan")
        content.addView(app)
        content.addView(space(10))

        val license = button("Open-source notices & GPL-3.0", false)
        license.setOnClickListener { showLicenseNotice() }
        content.addView(license, LinearLayout.LayoutParams(-1, dp(44)))
        content.addView(space(10))
        content.addView(label("DanzKu Motion Studio · Create · Edit · Render", 11, textSecondary, false))
        return page.first
    }

    private fun currentCanvasAspectRatio(): Double {
        return if (selectedResolution == "Custom") {
            val w = if (::customWidth.isInitialized) customWidth.text.toString().toDoubleOrNull() else null
            val h = if (::customHeight.isInitialized) customHeight.text.toString().toDoubleOrNull() else null
            if (w != null && h != null && w > 0.0 && h > 0.0) w / h else 16.0 / 9.0
        } else when (selectedRatio) {
            "9:16" -> 9.0 / 16.0
            "1:1" -> 1.0
            "4:5" -> 4.0 / 5.0
            "21:9" -> 21.0 / 9.0
            "Custom" -> {
                val w = if (::ratioNumerator.isInitialized) ratioNumerator.text.toString().toDoubleOrNull() else null
                val h = if (::ratioDenominator.isInitialized) ratioDenominator.text.toString().toDoubleOrNull() else null
                if (w != null && h != null && w > 0.0 && h > 0.0) w / h else 16.0 / 9.0
            }
            else -> 16.0 / 9.0
        }
    }

    private fun updatePreviewViewport() {
        if (!::previewStage.isInitialized || !::previewViewport.isInitialized) return

        val aspect = currentCanvasAspectRatio()

        val availableWidth = previewStage.width.takeIf { it > 0 } ?: dp(320)
        val availableHeight = previewStage.height.takeIf { it > 0 } ?: dp(280)
        val targetWidth: Int
        val targetHeight: Int
        if (availableWidth.toDouble() / availableHeight > aspect) {
            targetHeight = availableHeight
            targetWidth = (availableHeight * aspect).toInt().coerceAtLeast(dp(88))
        } else {
            targetWidth = availableWidth
            targetHeight = (availableWidth / aspect).toInt().coerceAtLeast(dp(88))
        }

        previewViewport.layoutParams = FrameLayout.LayoutParams(
            targetWidth.coerceAtMost(availableWidth),
            targetHeight.coerceAtMost(availableHeight),
            Gravity.CENTER
        )
        previewViewport.requestLayout()
        if (::previewRatioBadge.isInitialized) {
            previewRatioBadge.text = if (selectedResolution == "Custom") {
                "CUSTOM"
            } else if (selectedRatio == "Custom") {
                "CUSTOM"
            } else selectedRatio
        }
        updateEditorCanvasSummary()
    }

    private fun updateEditorCanvasSummary() {
        if (!::editorCanvasSummary.isInitialized) return
        val size = try { resolveSize() } catch (_: Throwable) { 0 to 0 }
        val ratioText = if (selectedResolution == "Custom") "Custom" else selectedRatio
        editorCanvasSummary.text =
            "${selectedResolution}  ·  ${size.first}×${size.second} px  ·  $ratioText"
    }

    private fun updatePromptProjectSummary() {
        if (!::promptProjectSummary.isInitialized) return
        val size = try { resolveSize() } catch (_: Throwable) { 0 to 0 }
        val ratioText = if (selectedResolution == "Custom") "Custom" else selectedRatio
        val speed = try { getPlaybackSpeed() } catch (_: Throwable) { projectSettings.playbackSpeed }
        promptProjectSummary.text =
            "AKTIF  ·  ${selectedResolution}  ·  ${size.first}×${size.second}  ·  $ratioText  ·  ${getDurationSeconds()}s  ·  ${speed}×  ·  $selectedBackgroundMode"
    }

    private fun pageScroll(): Pair<ScrollView, LinearLayout> {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setBackgroundColor(this@MainActivity.background)
            addView(content)
        }
        return scroll to content
    }

    private fun sectionTitle(title: String, detail: String): View {
        val row = horizontal()
        row.addView(label(title, 16, textPrimary, true), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(label(detail, 9, textSecondary, true).apply { letterSpacing = 0.08f })
        return row
    }

    private fun pageHeader(title: String, subtitle: String): View {
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(label(title, 21, textPrimary, true))
        column.addView(space(4))
        column.addView(label(subtitle, 11, textSecondary, false))
        return column
    }

    private fun sectionTitleAction(title: String, actionText: String, action: () -> Unit): View {
        val row = horizontal()
        row.addView(label(title, 16, textPrimary, true), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(label(actionText, 11, accent, true).apply {
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(32)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        })
        return row
    }

    private fun iconBox(iconRes: Int, boxDp: Int, iconDp: Int): View {
        val box = FrameLayout(this).apply { background = bordered(accentDim, 12, accentLine) }
        box.addView(
            iconView(iconRes, iconDp, accent),
            FrameLayout.LayoutParams(dp(iconDp), dp(iconDp), Gravity.CENTER)
        )
        box.layoutParams = LinearLayout.LayoutParams(dp(boxDp), dp(boxDp))
        return box
    }

    private fun cardHeader(iconRes: Int, title: String, detail: String): View {
        val row = horizontal()
        row.addView(iconBox(iconRes, 32, 17))
        row.addView(spaceWidth(10))
        row.addView(label(title, 15, textPrimary, true), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(label(detail, 9, textSecondary, true).apply { letterSpacing = 0.08f })
        return row
    }

    private fun actionTile(iconRes: Int, title: String, subtitle: String, action: () -> Unit): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(13), dp(12), dp(13))
            background = ripple(bordered(cardColor, 16, strokeColor), 16)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
        tile.addView(iconBox(iconRes, 38, 20))
        tile.addView(space(11))
        tile.addView(label(title, 13, textPrimary, true))
        tile.addView(space(3))
        tile.addView(label(subtitle, 10, textSecondary, false))
        return tile
    }

    private fun wideTile(iconRes: Int, title: String, subtitle: String, action: () -> Unit): View {
        val tile = horizontal().apply {
            setPadding(dp(14), dp(10), dp(12), dp(10))
            background = ripple(bordered(cardColor, 16, strokeColor), 16)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
        tile.addView(iconBox(iconRes, 38, 20))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        copy.addView(label(title, 13, textPrimary, true))
        copy.addView(space(3))
        copy.addView(label(subtitle, 10, textSecondary, false))
        tile.addView(copy)
        tile.addView(iconView(R.drawable.ic_chevron_right, 18, textSecondary))
        return tile
    }

    private fun homePreset(name: String, details: String, bitrate: String, accent: Int, action: () -> Unit): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(13), dp(10), dp(11))
            background = ripple(bordered(cardColor, 16, strokeColor), 16)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
        tile.addView(label(name, 13, accent, true))
        tile.addView(space(8))
        tile.addView(label(details, 10, textPrimary, false))
        tile.addView(space(2))
        tile.addView(label(bitrate, 10, textSecondary, false))
        presetTiles.getOrPut(name) { mutableListOf() }.add(tile)
        return tile
    }

    private fun presetTile(name: String, details: String, bitrate: String, iconRes: Int, action: () -> Unit): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(9), dp(6), dp(9))
            background = fieldBg(16)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
        val iconTint = if (name == "Quality") warn else accent
        tile.addView(iconView(iconRes, 21, iconTint))
        tile.addView(space(5))
        tile.addView(label(name, 12, textPrimary, true))
        tile.addView(space(4))
        tile.addView(label(details, 9, textSecondary, false))
        tile.addView(label(bitrate, 9, textSecondary, false))
        presetTiles.getOrPut(name) { mutableListOf() }.add(tile)
        return tile
    }

    private fun infoRow(parent: LinearLayout, key: String, value: String) {
        val row = horizontal().apply { setPadding(0, dp(7), 0, dp(7)) }
        row.addView(label(key, 11, textSecondary, false), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(label(value, 11, textPrimary, true))
        parent.addView(row)
        val divider = View(this).apply { setBackgroundColor(strokeColor) }
        parent.addView(divider, LinearLayout.LayoutParams(-1, dp(1)))
    }

    private fun addCreateNavItem() {
        val wrapper = FrameLayout(this).apply {
            isClickable = true
            isFocusable = true
            contentDescription = "Buat proyek baru"
            setOnClickListener { showNewProjectSheet() }
        }
        val pill = FrameLayout(this).apply {
            background = ripple(primaryFill(16), 16)
        }
        val plusText = label("+", 22, accentOn, true).apply {
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        pill.addView(plusText, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        wrapper.addView(pill, FrameLayout.LayoutParams(dp(48), dp(38), Gravity.CENTER))
        bottomNavigation.addView(wrapper, LinearLayout.LayoutParams(0, -1, 1f).apply {
            gravity = Gravity.CENTER
        })
    }

    private fun addNavItem(key: String, iconRes: Int, title: String) {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(5), dp(2), dp(4))
            minimumWidth = 0
            background = ripple(rounded(Color.TRANSPARENT, 14), 14)
            isClickable = true
            isFocusable = true
            contentDescription = title
            setOnClickListener { navigateTo(key) }
        }
        val navIcon = iconView(iconRes, 21, textSecondary)
        item.addView(navIcon, LinearLayout.LayoutParams(dp(21), dp(21)).apply {
            gravity = Gravity.CENTER
        })
        item.addView(View(this), LinearLayout.LayoutParams(1, dp(4)))
        val navLabel = label(title, 10, textSecondary, true).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            maxLines = 1
            isSingleLine = true
            includeFontPadding = false
        }
        item.addView(navLabel, LinearLayout.LayoutParams(-1, -2))
        bottomNavigation.addView(item, LinearLayout.LayoutParams(0, -1, 1f).apply {
            gravity = Gravity.CENTER
        })
        navItems[key] = item
    }

    private fun navigateTo(key: String) {
        if (renderInProgress && key != "export") {
            toast("Render sedang berjalan")
            return
        }
        if (activeTab == "editor" && key != "editor") {
            saveCurrentDraft(refreshUi = true)
        }
        activeTab = key
        val fullWorkspace = (key == "editor" || key == "export")
        if (::mainTopBar.isInitialized) mainTopBar.visibility = if (fullWorkspace) View.GONE else View.VISIBLE
        if (::mainTopDivider.isInitialized) mainTopDivider.visibility = if (fullWorkspace) View.GONE else View.VISIBLE
        if (::mainBottomDivider.isInitialized) mainBottomDivider.visibility = if (fullWorkspace) View.GONE else View.VISIBLE
        if (::bottomNavigation.isInitialized) bottomNavigation.visibility = if (fullWorkspace) View.GONE else View.VISIBLE
        pages.forEach { (name, view) ->
            view.visibility = if (name == key) View.VISIBLE else View.INVISIBLE
        }
        pages[key]?.let { screenHost.bringChildToFront(it) }
        navItems.forEach { (name, view) ->
            val active = name == key
            view.background = if (active) {
                ripple(bordered(accentDim, 18, accentLine), 18)
            } else {
                ripple(rounded(Color.TRANSPARENT, 18), 18)
            }
            val column = view as LinearLayout
            (column.getChildAt(0) as ImageView).imageTintList =
                ColorStateList.valueOf(if (active) accent else textSecondary)
            (column.getChildAt(2) as TextView).setTextColor(if (active) accent else textSecondary)
        }
        if (key != "editor" && previewIsPlaying) pausePreview()
        if (key == "projects") refreshProjects()
        if (key == "export") updateExportProjectSummary()
        if (key == "editor") {
            updatePreviewViewport()
            val currentRaw = if (::editor.isInitialized) editor.text.toString() else ""
            if (currentRaw.isNotBlank() && lastLoadedPreviewHtml == null) {
                refreshPreview()
            } else {
                applyProjectSettingsToPreview(currentPreviewPositionMs() / 1000.0)
            }
        }
        if (key == "prompt") {
            syncPromptControlsFromProjectSettings()
            refreshPromptOutput()
        }
    }

    private fun addRecentHistory(name: String, uri: Uri?, location: String, width: Int, height: Int, fps: Int, format: String) {
        val existing = try { org.json.JSONArray(prefs.getString("render_history", "[]") ?: "[]") }
        catch (_: Throwable) { org.json.JSONArray() }
        val updated = org.json.JSONArray()
        updated.put(org.json.JSONObject()
            .put("name", name)
            .put("uri", uri?.toString() ?: "")
            .put("location", location)
            .put("width", width)
            .put("height", height)
            .put("fps", fps)
            .put("format", format)
            .put("created", System.currentTimeMillis()))
        for (i in 0 until minOf(existing.length(), 19)) {
            val item = existing.optJSONObject(i) ?: continue
            updated.put(item)
        }
        prefs.edit().putString("render_history", updated.toString()).apply()
        refreshHomeRecent()
        refreshProjects()
    }

    private fun readHistory(): org.json.JSONArray =
        try { org.json.JSONArray(prefs.getString("render_history", "[]") ?: "[]") }
        catch (_: Throwable) { org.json.JSONArray() }

    private fun readDrafts(): org.json.JSONArray =
        try { org.json.JSONArray(prefs.getString("project_drafts", "[]") ?: "[]") }
        catch (_: Throwable) { org.json.JSONArray() }

    private fun saveCurrentDraft(refreshUi: Boolean = true) {
        if (!::editor.isInitialized) return
        val htmlText = editor.text.toString()
        if (currentDraftId.isBlank()) {
            currentDraftId = "draft_" + System.currentTimeMillis()
        }
        val entry = org.json.JSONObject()
            .put("id", currentDraftId)
            .put("name", currentProjectName.ifBlank { "Proyek Motion" })
            .put("html", htmlText)
            .put("settings", projectSettings.toJson())
            .put("updatedAt", System.currentTimeMillis())

        val existing = readDrafts()
        val updated = org.json.JSONArray()
        updated.put(entry)
        for (i in 0 until existing.length()) {
            if (updated.length() >= 25) break
            val item = existing.optJSONObject(i) ?: continue
            if (item.optString("id") != currentDraftId) updated.put(item)
        }
        prefs.edit()
            .putString("project_drafts", updated.toString())
            .putString("active_draft_id", currentDraftId)
            .putString("active_project_name", currentProjectName)
            .apply()
        if (refreshUi) {
            refreshHomeRecent()
            refreshProjects()
        }
    }

    private fun openDraft(draft: org.json.JSONObject) {
        currentDraftId = draft.optString("id", "draft_" + System.currentTimeMillis())
        currentProjectName = draft.optString("name", "Proyek Motion")
        if (::editorProjectTitleLabel.isInitialized) editorProjectTitleLabel.text = currentProjectName
        val settingsObj = draft.optJSONObject("settings")
        if (settingsObj != null) {
            try {
                projectSettings = MotionProjectSettings.fromJson(settingsObj)
                selectedResolution = projectSettings.resolution
                selectedRatio = projectSettings.aspectRatio
                selectedBackgroundMode = projectSettings.backgroundMode
                selectedBackgroundColor = projectSettings.backgroundColor
                selectedVideoSpeed = projectSettings.playbackSpeed.let { s ->
                    listOf("0.25×", "0.5×", "0.75×", "1×", "1.25×", "1.5×", "2×", "3×", "4×")
                        .firstOrNull { it.replace("×", "").toDoubleOrNull() == s } ?: "Custom"
                }
                syncSharedProjectControls()
                updateCustomRows()
                updateBackgroundControls()
                updatePreviewViewport()
                updateExportProjectSummary()
            } catch (_: Throwable) {}
        }
        if (::editor.isInitialized) {
            editor.setText(draft.optString("html", sampleHtml))
            refreshPreview()
        }
        prefs.edit()
            .putString("active_draft_id", currentDraftId)
            .putString("active_project_name", currentProjectName)
            .apply()
        navigateTo("editor")
    }

    private fun deleteDraft(draftId: String) {
        AlertDialog.Builder(this)
            .setTitle("Hapus draft?")
            .setMessage("Draft proyek HTML ini akan dihapus dari daftar.")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Hapus") { _, _ ->
                val existing = readDrafts()
                val updated = org.json.JSONArray()
                for (i in 0 until existing.length()) {
                    val item = existing.optJSONObject(i) ?: continue
                    if (item.optString("id") != draftId) updated.put(item)
                }
                prefs.edit().putString("project_drafts", updated.toString()).apply()
                if (currentDraftId == draftId) currentDraftId = ""
                refreshHomeRecent()
                refreshProjects()
            }.show()
    }

    private fun draftRow(draft: org.json.JSONObject): View {
        val row = horizontal().apply {
            setPadding(dp(11), dp(10), dp(10), dp(10))
            background = ripple(bordered(cardColor, 16, strokeColor), 16)
            isClickable = true
            isFocusable = true
            setOnClickListener { openDraft(draft) }
        }
        val thumb = FrameLayout(this).apply {
            background = bordered(accentDim, 12, accentLine)
        }
        thumb.addView(
            iconView(R.drawable.ic_code, 22, accentEnd),
            FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
        )
        row.addView(thumb, LinearLayout.LayoutParams(dp(50), dp(50)))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        copy.addView(label(draft.optString("name", "Proyek Motion"), 13, textPrimary, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        copy.addView(space(3))
        val st = draft.optJSONObject("settings")
        val ratio = st?.optString("aspectRatio", "16:9") ?: "16:9"
        val dur = st?.optInt("durationSeconds", 8) ?: 8
        copy.addView(label("DRAFT · $ratio · ${dur}s", 10, accentEnd, true))
        copy.addView(space(2))
        copy.addView(label(
            android.text.format.DateFormat.format("dd MMM yyyy, HH:mm", draft.optLong("updatedAt")).toString(),
            10, textSecondary, false
        ))
        row.addView(copy)
        val delBtn = dangerSmallTextButton("✕")
        delBtn.setOnClickListener { deleteDraft(draft.optString("id")) }
        row.addView(delBtn, LinearLayout.LayoutParams(dp(36), dp(34)))
        return row
    }

    private fun refreshHomeRecent() {
        if (!::recentHomeContainer.isInitialized) return
        recentHomeContainer.removeAllViews()
        val drafts = readDrafts()
        val history = readHistory()
        if (drafts.length() == 0 && history.length() == 0) {
            recentHomeContainer.addView(emptyState("Belum ada proyek", "Ketuk Proyek Baru untuk mulai membuat animasi."))
            return
        }
        drafts.optJSONObject(0)?.let { d ->
            recentHomeContainer.addView(draftRow(d))
            recentHomeContainer.addView(space(8))
        }
        history.optJSONObject(0)?.let { item ->
            recentHomeContainer.addView(historyRow(item, 54))
        }
    }

    private fun emptyState(title: String, subtitle: String): View {
        val box = horizontal().apply {
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = bordered(cardColor, 16, strokeColor)
        }
        box.addView(iconBox(R.drawable.ic_film, 44, 22))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        copy.addView(label(title, 13, textPrimary, true))
        copy.addView(space(4))
        copy.addView(label(subtitle, 11, textSecondary, false))
        box.addView(copy)
        return box
    }

    private fun historyRow(item: org.json.JSONObject, thumbDp: Int): View {
        val row = horizontal().apply {
            setPadding(dp(11), dp(10), dp(12), dp(10))
            background = ripple(bordered(cardColor, 16, strokeColor), 16)
            isClickable = true
            isFocusable = true
            setOnClickListener { openHistoryItem(item) }
        }
        val thumb = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(25, 36, 58), Color.rgb(18, 22, 32))
            ).apply {
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), accentLine)
            }
        }
        thumb.addView(
            iconView(R.drawable.ic_play, 24, accent),
            FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)
        )
        row.addView(thumb, LinearLayout.LayoutParams(dp(thumbDp), dp(thumbDp)))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        copy.addView(label(item.optString("name", "DanzKu_Render"), 13, textPrimary, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        })
        copy.addView(space(4))
        copy.addView(label(
            item.optInt("width").toString() + "×" + item.optInt("height") +
                " · " + item.optInt("fps") + " FPS · " + item.optString("format", "MP4"),
            10, textSecondary, false
        ))
        copy.addView(space(2))
        copy.addView(label(
            android.text.format.DateFormat.format("dd MMM yyyy, HH:mm", item.optLong("created")).toString(),
            10, textSecondary, false
        ))
        row.addView(copy)
        row.addView(iconView(R.drawable.ic_chevron_right, 18, textSecondary))
        return row
    }

    private fun refreshProjects() {
        if (!::projectsContainer.isInitialized) return
        projectsContainer.removeAllViews()
        val drafts = readDrafts()
        val history = readHistory()
        val showDrafts = projectsFilter == "Semua" || projectsFilter == "Draft"
        val showVideos = projectsFilter == "Semua" || projectsFilter == "Video"

        var totalShown = 0
        if (showDrafts && drafts.length() > 0) {
            if (projectsFilter == "Semua") {
                projectsContainer.addView(label("DRAFT PROYEK", 10, textSecondary, true))
                projectsContainer.addView(space(8))
            }
            for (i in 0 until drafts.length()) {
                val d = drafts.optJSONObject(i) ?: continue
                projectsContainer.addView(draftRow(d))
                projectsContainer.addView(space(8))
                totalShown++
            }
        }
        if (showVideos && history.length() > 0) {
            if (projectsFilter == "Semua") {
                projectsContainer.addView(space(4))
                projectsContainer.addView(label("VIDEO HASIL RENDER", 10, textSecondary, true))
                projectsContainer.addView(space(8))
            }
            for (i in 0 until history.length()) {
                val item = history.optJSONObject(i) ?: continue
                projectsContainer.addView(historyRow(item, 54))
                projectsContainer.addView(space(8))
                totalShown++
            }
            val clear = dangerSmallTextButton("Hapus riwayat video")
            clear.setOnClickListener {
                AlertDialog.Builder(this)
                    .setTitle("Hapus riwayat?")
                    .setMessage("Ini hanya menghapus daftar riwayat dari aplikasi. File video tidak dihapus.")
                    .setNegativeButton("Batal", null)
                    .setPositiveButton("Hapus") { _, _ ->
                        prefs.edit().remove("render_history").apply()
                        refreshProjects()
                        refreshHomeRecent()
                    }.show()
            }
            projectsContainer.addView(space(4))
            projectsContainer.addView(clear, LinearLayout.LayoutParams(-1, dp(42)))
        }
        if (totalShown == 0) {
            val emptyMsg = when (projectsFilter) {
                "Draft" -> "Belum ada draft tersimpan. Ketuk + untuk membuat proyek."
                "Video" -> "Render pertama kamu akan tersimpan di sini."
                else -> "Buat proyek baru atau render video pertamamu."
            }
            projectsContainer.addView(emptyState("Pustaka masih kosong", emptyMsg))
        }
    }

    private fun openHistoryItem(item: org.json.JSONObject) {
        try {
            val uriText = item.optString("uri", "")
            val location = item.optString("location", "")
            val uri = if (uriText.startsWith("content://")) Uri.parse(uriText)
                else Uri.fromFile(File(location))
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, if (item.optString("format") == "WebM") "video/webm" else if (item.optString("format") == "MOV") "video/quicktime" else "video/mp4")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        } catch (t: Throwable) {
            toast("Tidak bisa membuka video: " + (t.message ?: "file tidak ditemukan"))
        }
    }

    private fun playPreview() {
        if (!::preview.isInitialized || !::timeline.isInitialized) return
        val durationMs = getDurationSeconds() * 1000
        var positionMs = durationMs * timeline.progress / timeline.max.coerceAtLeast(1)
        if (positionMs >= durationMs) positionMs = 0
        startPreviewPlayback(positionMs)
    }

    private fun startPreviewPlayback(positionMs: Int) {
        if (!::preview.isInitialized) return
        val durationMs = getDurationSeconds() * 1000
        previewStartPositionMs = positionMs.coerceIn(0, durationMs)
        previewStartRealtimeMs = SystemClock.elapsedRealtime()
        previewIsPlaying = true
        updatePlayPauseIcons(true)
        fullscreenPlayPauseButton?.text = "Pause"
        updateTimelinePosition(previewStartPositionMs)
        previewHandler.removeCallbacks(previewTicker)
        if (!previewPageReady) return
        seekPreviewAnimation(previewStartPositionMs / 1000.0, resume = true)
        previewHandler.post(previewTicker)
    }

    private fun pausePreview() {
        pausePreviewAt(currentPreviewPositionMs())
    }

    private fun pausePreviewAt(positionMs: Int) {
        previewIsPlaying = false
        previewHandler.removeCallbacks(previewTicker)
        val durationMs = getDurationSeconds() * 1000
        val safePosition = positionMs.coerceIn(0, durationMs)
        if (previewPageReady) seekPreviewAnimation(safePosition / 1000.0, resume = false)
        previewStartPositionMs = safePosition
        updateTimelinePosition(safePosition)
        updatePlayPauseIcons(false)
        fullscreenPlayPauseButton?.text = "Play"
    }

    private fun stopPreview() {
        pausePreviewAt(0)
    }

    private fun currentPreviewPositionMs(): Int {
        if (!::timeline.isInitialized) return 0
        val durationMs = getDurationSeconds() * 1000
        if (!previewPageReady) {
            return if (previewIsPlaying) previewStartPositionMs.coerceIn(0, durationMs)
            else durationMs * timeline.progress / timeline.max.coerceAtLeast(1)
        }
        if (!previewIsPlaying) {
            return durationMs * timeline.progress / timeline.max.coerceAtLeast(1)
        }
        val elapsed = (SystemClock.elapsedRealtime() - previewStartRealtimeMs).toInt()
        return (previewStartPositionMs + elapsed).coerceIn(0, durationMs)
    }

    private fun updateTimelinePosition(positionMs: Int) {
        if (!::timeline.isInitialized || !::timelineLabel.isInitialized) return
        val durationMs = getDurationSeconds() * 1000
        val safePosition = positionMs.coerceIn(0, durationMs)
        val pVal = (safePosition.toLong() * timeline.max / durationMs.coerceAtLeast(1)).toInt()
        timeline.progress = pVal
        if (::timelineFilmstrip.isInitialized) timelineFilmstrip.progress = pVal
        timelineLabel.text = formatTime(safePosition) + " / " + formatTime(durationMs)
        fullscreenTimeLabel?.text = formatTime(safePosition) + " / " + formatTime(durationMs)
        fullscreenSeekBar?.progress = if (::timeline.isInitialized) timeline.progress else 0
    }

    private fun openFullscreenPreview() {
        if (!::preview.isInitialized) return
        if (renderInProgress) {
            toast("Preview layar penuh tidak tersedia saat render")
            return
        }
        if (previewFullscreenDialog?.isShowing == true) return

        val originalParent = preview.parent as? ViewGroup ?: run {
            toast("Preview belum siap ditampilkan")
            return
        }
        val originalIndex = originalParent.indexOfChild(preview)
        val originalLayoutParams = preview.layoutParams
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.rgb(6, 8, 12)) }

        val canvasHost = FrameLayout(this)
        root.addView(canvasHost, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ).apply {
            leftMargin = dp(8)
            rightMargin = dp(8)
            topMargin = dp(16)
            bottomMargin = dp(74)
        })

        val canvasFrame = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(10, 12, 18))
            clipToOutline = true
        }
        originalParent.removeView(preview)
        canvasFrame.addView(preview, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        canvasHost.addView(canvasFrame, FrameLayout.LayoutParams(
            dp(320), dp(180), Gravity.CENTER
        ))

        fun fitFullscreenCanvas() {
            val availableWidth = canvasHost.width
            val availableHeight = canvasHost.height
            if (availableWidth <= 0 || availableHeight <= 0) return

            val aspect = currentCanvasAspectRatio().coerceIn(0.2, 5.0)
            val width: Int
            val height: Int
            if (availableWidth.toDouble() / availableHeight > aspect) {
                height = availableHeight
                width = (height * aspect).toInt()
            } else {
                width = availableWidth
                height = (width / aspect).toInt()
            }
            val targetWidth = width.coerceAtLeast(1).coerceAtMost(availableWidth)
            val targetHeight = height.coerceAtLeast(1).coerceAtMost(availableHeight)
            val current = canvasFrame.layoutParams as? FrameLayout.LayoutParams
            if (current == null || current.width != targetWidth || current.height != targetHeight) {
                canvasFrame.layoutParams = FrameLayout.LayoutParams(
                    targetWidth, targetHeight, Gravity.CENTER
                )
            }
        }
        canvasHost.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            fitFullscreenCanvas()
        }

        // Ultra-minimal bottom control bar (like 1001058831.jpg): [Play/Pause] [0:00] [SeekBar] [0:08] [Close]
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(10))
            setBackgroundColor(Color.argb(220, 14, 17, 24))
        }
        val playButton = android.widget.ImageButton(this).apply {
            setImageResource(if (previewIsPlaying) R.drawable.ic_pause else R.drawable.ic_play)
            imageTintList = ColorStateList.valueOf(textPrimary)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = ripple(rounded(Color.TRANSPARENT, 16), 16)
            contentDescription = "Play atau Pause"
            setOnClickListener {
                if (previewIsPlaying) pausePreview() else playPreview()
                updatePlayPauseIcons(previewIsPlaying)
            }
        }
        fullscreenPlayPauseButton = playButton
        bottomBar.addView(playButton, LinearLayout.LayoutParams(dp(38), dp(38)))
        bottomBar.addView(spaceWidth(6))

        fullscreenTimeLabel = label(
            formatTime(currentPreviewPositionMs()) + " / " + formatTime(getDurationSeconds() * 1000),
            10, textSecondary, true
        ).apply { typeface = Typeface.MONOSPACE }
        bottomBar.addView(fullscreenTimeLabel)
        bottomBar.addView(spaceWidth(8))

        val fullTimeline = android.widget.SeekBar(this).apply {
            max = 10_000
            progress = if (::timeline.isInitialized) timeline.progress else 0
            progressTintList = ColorStateList.valueOf(accent)
            thumbTintList = ColorStateList.valueOf(textPrimary)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                private var resumeAfterScrub = false
                override fun onProgressChanged(seekBar: android.widget.SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val durationMs = getDurationSeconds() * 1000
                        val positionMs = durationMs * value / 10_000
                        if (::timeline.isInitialized) timeline.progress = value
                        if (::timelineFilmstrip.isInitialized) timelineFilmstrip.progress = value
                        val text = formatTime(positionMs) + " / " + formatTime(durationMs)
                        if (::timelineLabel.isInitialized) timelineLabel.text = text
                        fullscreenTimeLabel?.text = text
                        seekPreviewAnimation(positionMs / 1000.0, resume = false)
                    }
                }
                override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {
                    resumeAfterScrub = previewIsPlaying
                    if (previewIsPlaying) pausePreview()
                }
                override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                    val durationMs = getDurationSeconds() * 1000
                    val positionMs = durationMs * progress / 10_000
                    seekPreviewAnimation(positionMs / 1000.0, resume = resumeAfterScrub)
                    if (resumeAfterScrub) startPreviewPlayback(positionMs)
                    resumeAfterScrub = false
                }
            })
        }
        fullscreenSeekBar = fullTimeline
        bottomBar.addView(fullTimeline, LinearLayout.LayoutParams(0, -2, 1f))
        bottomBar.addView(spaceWidth(6))

        val closeBtn = smallTextButton("✕")
        closeBtn.contentDescription = "Keluar layar penuh"
        closeBtn.setOnClickListener { dialog.dismiss() }
        bottomBar.addView(closeBtn, LinearLayout.LayoutParams(dp(38), dp(34)))

        root.addView(bottomBar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ))

        dialog.setContentView(root)
        dialog.setOnDismissListener {
            (preview.parent as? ViewGroup)?.removeView(preview)
            (canvasFrame.parent as? ViewGroup)?.removeView(canvasFrame)
            if (preview.parent == null) {
                val safeIndex = originalIndex.coerceIn(0, originalParent.childCount)
                originalParent.addView(preview, safeIndex, originalLayoutParams)
            }
            fullscreenPlayPauseButton = null
            fullscreenTimeLabel = null
            fullscreenSeekBar = null
            previewFullscreenDialog = null
            updatePreviewViewport()
        }
        previewFullscreenDialog = dialog
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.rgb(6, 8, 12)))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_FULLSCREEN
        }
        canvasHost.post { fitFullscreenCanvas() }
    }

    private fun clearEditorCode() {
        if (renderInProgress) {
            toast("Kode tidak bisa dihapus saat render berjalan")
            return
        }
        if (!::editor.isInitialized || editor.text.isNullOrBlank()) {
            toast("Source HTML sudah kosong")
            return
        }
        val confirm = AlertDialog.Builder(this)
            .setTitle("Hapus seluruh kode?")
            .setMessage("Semua HTML, CSS, dan JavaScript di Editor akan dihapus. Tindakan ini tidak bisa dibatalkan.")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Hapus kode") { _, _ ->
                if (previewIsPlaying) pausePreview()
                previewHandler.removeCallbacks(previewTicker)
                previewIsPlaying = false
                previewPageReady = false
                previewRuntimeError = null
                previewStartPositionMs = 0
                lastLoadedPreviewHtml = null
                prefs.edit().putString("html", "").apply()
                editor.setText("")
                if (::timeline.isInitialized) updateTimelinePosition(0)
                preview.stopLoading()
                preview.webViewClient = WebViewClient()
                val emptyStateHtml = """
                    <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
                    <style>
                    *{box-sizing:border-box}html,body{margin:0;width:100%;height:100%;background:#081321;color:#eaf4fb;font-family:Arial,sans-serif}
                    body{display:grid;place-items:center;text-align:center;padding:24px}
                    main{max-width:520px}small{color:#4ed8e7;letter-spacing:.16em;font-weight:700}
                    h2{font-size:clamp(20px,4vw,34px);margin:14px 0 8px}p{color:#91a4b8;font-size:14px;line-height:1.5}
                    </style></head><body><main><small>DANZKU · EDITOR</small><h2>Belum ada kode HTML</h2>
                    <p>Impor file HTML atau buka editor untuk mulai membuat visual animasi.</p></main></body></html>
                """.trimIndent()
                preview.loadDataWithBaseURL(
                    "https://appassets.androidplatform.net/", emptyStateHtml, "text/html", "UTF-8", null
                )
                updatePlayPauseIcons(false)
                refreshHtmlValidationUi()
                updateEditorCanvasSummary()
                toast("Semua kode berhasil dihapus")
            }
            .create()
        confirm.setOnShowListener {
            confirm.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(danger)
        }
        confirm.show()
    }

    private fun jsDispatchFrameBlock(timeVar: String): String = """
        window.__DANZKU_RENDER_TIME__ = $timeVar;
        var __origRenderAt = typeof window.renderAt === 'function' ? window.renderAt : null;
        var __renderAtCalled = false;
        if (__origRenderAt) {
          window.renderAt = function(frameTime) {
            __renderAtCalled = true;
            return __origRenderAt.call(window, frameTime);
          };
        }
        try {
          window.dispatchEvent(new CustomEvent('danzku:frame', {detail:{time:$timeVar}}));
          if (__origRenderAt && !__renderAtCalled) {
            __origRenderAt.call(window, $timeVar);
          }
        } finally {
          if (__origRenderAt) window.renderAt = __origRenderAt;
        }
    """.trimIndent()

    private fun seekPreviewAnimation(timeSeconds: Double, resume: Boolean = false) {
        if (!::preview.isInitialized || !previewPageReady) return
        val safeTime = timeSeconds.coerceAtLeast(0.0)
        val speed = try { getPlaybackSpeed() } catch (_: Throwable) { projectSettings.playbackSpeed }
        val timeJson = java.lang.Double.toString(safeTime)
        val speedJson = java.lang.Double.toString(speed)
        val resumeJson = resume.toString()
        val dispatchBlock = jsDispatchFrameBlock("animationTime")
        val script = """
            (function(t, speed, resume) {
              try {
                var animationTime = t * speed;
                window.__DANZKU_PREVIEW_PLAYING__ = resume;
                if (document.getAnimations) {
                  document.getAnimations({subtree:true}).forEach(function(animation) {
                    animation.pause();
                    animation.currentTime = animationTime * 1000;
                    animation.playbackRate = speed;
                    if (resume) animation.play();
                  });
                }
                if (resume) {
                  window.dispatchEvent(new CustomEvent('danzku:preview-play', {detail:{time:animationTime,speed:speed}}));
                  if (typeof window.resumeDanzkuPreview === 'function') window.resumeDanzkuPreview();
                } else {
                  window.dispatchEvent(new CustomEvent('danzku:preview-pause', {detail:{time:animationTime}}));
                  if (typeof window.pauseDanzkuPreview === 'function') window.pauseDanzkuPreview();
                }
                $dispatchBlock
              } catch (error) { console.error('DanzKu preview playback error', error); }
            })($timeJson, $speedJson, $resumeJson);
        """.trimIndent()
        preview.evaluateJavascript(script, null)
    }

    private fun dispatchPreviewFrame(timeSeconds: Double) {
        if (!::preview.isInitialized || !previewPageReady || !previewIsPlaying) return
        val speed = try { getPlaybackSpeed() } catch (_: Throwable) { projectSettings.playbackSpeed }
        val animationTime = java.lang.Double.toString(timeSeconds.coerceAtLeast(0.0) * speed)
        val dispatchBlock = jsDispatchFrameBlock("t")
        preview.evaluateJavascript(
            "(function(t){try{$dispatchBlock}catch(e){}})($animationTime);",
            null
        )
    }

    override fun onPause() {
        if (previewIsPlaying) pausePreview()
        super.onPause()
    }

    override fun onDestroy() {
        previewHandler.removeCallbacksAndMessages(null)
        overlayHandler.removeCallbacksAndMessages(null)
        previewFullscreenDialog?.dismiss()
        try { if (::preview.isInitialized) preview.destroy() } catch (_: Throwable) {}
        super.onDestroy()
    }

    private fun formatTime(milliseconds: Int): String {
        val total = milliseconds.coerceAtLeast(0) / 1000
        return String.format(java.util.Locale.US, "%02d:%02d", total / 60, total % 60)
    }

    private fun addChoiceGroup(
        parent: LinearLayout,
        key: String,
        options: List<String>,
        initial: String,
        onSelect: (String) -> Unit
    ) {
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val buttons = mutableListOf<Pair<String, Button>>()
        val perRow = if (options.size == 4 && options.all { it.length <= 6 }) 4 else 3
        options.chunked(perRow).forEachIndexed { rowIndex, rowOptions ->
            val row = horizontal()
            rowOptions.forEachIndexed { index, option ->
                val item = Button(this).apply {
                    text = option
                    textSize = 11.5f
                    isAllCaps = false
                    minWidth = 0
                    minimumHeight = dp(40)
                    maxLines = 1
                    setPadding(dp(5), 0, dp(5), 0)
                    stateListAnimator = null
                    includeFontPadding = false
                    setAutoSizeTextTypeUniformWithConfiguration(
                        9, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP
                    )
                }
                val params = LinearLayout.LayoutParams(0, dp(40), 1f)
                if (index > 0) params.marginStart = dp(6)
                row.addView(item, params)
                buttons.add(option to item)
                item.setOnClickListener {
                    setChoice(key, option)
                    onSelect(option)
                    refreshPresetSelection()
                }
            }
            if (rowOptions.size < perRow) {
                repeat(perRow - rowOptions.size) {
                    row.addView(View(this), LinearLayout.LayoutParams(0, dp(40), 1f))
                }
            }
            grid.addView(row)
            if (rowIndex < (options.size + perRow - 1) / perRow - 1) {
                grid.addView(space(6))
            }
        }
        parent.addView(grid)
        groupButtons[key] = buttons
        setChoice(key, initial)
    }

    private fun setChoice(key: String, value: String) {
        if (key == "ratio" && ratioCardTiles.isNotEmpty()) {
            refreshRatioCardTiles()
        }
        groupSelections[key] = value
        groupButtons[key]?.forEach { (option, button) ->
            val active = option == value
            button.setTextColor(if (active) accentOn else textPrimary)
            button.setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
            button.background = chipBackground(active)
        }
    }

    private fun isPresetActive(name: String): Boolean {
        if (!::bitrateInput.isInitialized) return false
        val values = when (name) {
            "Fast" -> listOf("720p", "8", "Fast", "Max")
            "Balanced" -> listOf("1080p", "12", "Balanced", "Auto")
            "Quality" -> listOf("4K", "35", "Quality", "Max")
            else -> return false
        }
        return selectedResolution == values[0] &&
            selectedRatio == "16:9" &&
            selectedFps == "30" &&
            bitrateInput.text.toString().trim() == values[1] &&
            selectedRenderSpeed == values[2] &&
            selectedCpuThreads == values[3] &&
            selectedVideoSpeed == "1×" &&
            selectedFormat == "MP4" &&
            selectedCodec == "Auto"
    }

    private fun refreshPresetSelection() {
        if (!::bitrateInput.isInitialized) return
        for ((name, tiles) in presetTiles) {
            val active = isPresetActive(name)
            val backgroundColor = if (active) accentDim else cardColor
            tiles.forEach { tile ->
                val container = tile as? LinearLayout ?: return@forEach
                container.background = ripple(
                    bordered(backgroundColor, 16, if (active) accent else strokeColor), 16
                )
                if (container.getChildAt(0) is TextView) {
                    val title = container.getChildAt(0) as TextView
                    title.setTextColor(
                        if (active) accent
                        else if (name == "Quality") warn
                        else textPrimary
                    )
                } else {
                    val icon = container.getChildAt(0) as? ImageView
                    icon?.imageTintList = ColorStateList.valueOf(
                        if (active) accent
                        else if (name == "Quality") warn
                        else textSecondary
                    )
                    val title = container.getChildAt(2) as? TextView
                    title?.setTextColor(if (active) accent else textPrimary)
                }
            }
        }
    }

    private fun attachPresetWatcher(editText: EditText) {
        editText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                refreshPresetSelection()
            }
        })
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
        selectedCpuThreads = if (name == "Balanced") "Auto" else "Max"
        selectedFormat = "MP4"
        selectedCodec = "Auto"
        setChoice("resolution", selectedResolution)
        setChoice("ratio", selectedRatio)
        setChoice("fps", selectedFps)
        setChoice("renderSpeed", selectedRenderSpeed)
        setChoice("cpuThreads", selectedCpuThreads)
        setChoice("videoSpeed", selectedVideoSpeed)
        setChoice("bitrate", preset.third.toString())
        setChoice("format", selectedFormat)
        setChoice("codec", selectedCodec)
        bitrateInput.setText(preset.third.toString())
        fpsInput.setText(selectedFps)
        speedInput.setText("1.0")
        updateCustomRows()
        updatePreviewViewport()
        saveProjectSettings()
        refreshPresetSelection()
        toast(name + " preset diterapkan")
    }

    private fun speedChoiceFor(value: Double): String {
        val candidates = listOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 3.0, 4.0)
        val match = candidates.firstOrNull { kotlin.math.abs(it - value) < 0.0001 }
        return if (match == null) "Custom" else match.toString().removeSuffix(".0") + "×"
    }

    private fun projectSettingsWatcher(action: () -> Unit) =
        object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!syncingProjectControls) action()
            }
            override fun afterTextChanged(s: Editable?) {}
        }

    private fun normalizeHexColor(value: String): String? {
        val trimmed = value.trim().uppercase()
        val normalized = if (trimmed.startsWith("#")) trimmed else "#$trimmed"
        return normalized.takeIf { it.matches(Regex("^#[0-9A-F]{6}$")) }
    }

    private fun parseProjectColor(value: String): Int =
        try { Color.parseColor(normalizeHexColor(value) ?: "#071321") }
        catch (_: Throwable) { Color.rgb(6, 12, 24) }

    private fun saveProjectSettings() {
        if (!::customWidth.isInitialized || !::customHeight.isInitialized ||
            !::ratioNumerator.isInitialized || !::ratioDenominator.isInitialized ||
            !::durationSeek.isInitialized || !::speedInput.isInitialized ||
            !::backgroundHexInput.isInitialized
        ) return

        val positionBeforeUpdate = if (::timeline.isInitialized) currentPreviewPositionMs() else 0
        val wasPlaying = previewIsPlaying
        val safeColor = normalizeHexColor(backgroundHexInput.text.toString()) ?: selectedBackgroundColor
        val safeSpeed = try { getPlaybackSpeed() } catch (_: Throwable) { projectSettings.playbackSpeed }
        val updated = MotionProjectSettings(
            resolution = selectedResolution,
            aspectRatio = selectedRatio,
            customWidth = customWidth.text.toString().toIntOrNull()?.coerceIn(320, 7680)?.let { it - it % 2 }
                ?: projectSettings.customWidth,
            customHeight = customHeight.text.toString().toIntOrNull()?.coerceIn(320, 7680)?.let { it - it % 2 }
                ?: projectSettings.customHeight,
            customRatioNumerator = ratioNumerator.text.toString().toIntOrNull()?.coerceIn(1, 100)
                ?: projectSettings.customRatioNumerator,
            customRatioDenominator = ratioDenominator.text.toString().toIntOrNull()?.coerceIn(1, 100)
                ?: projectSettings.customRatioDenominator,
            durationSeconds = (durationSeek.progress + 1).coerceIn(1, 30),
            backgroundMode = selectedBackgroundMode,
            backgroundColor = safeColor,
            playbackSpeed = safeSpeed
        )
        selectedBackgroundColor = safeColor
        if (updated != projectSettings) {
            projectSettings = updated
            if (wasPlaying) {
                val safePosition = positionBeforeUpdate.coerceIn(0, updated.durationSeconds * 1000)
                previewStartPositionMs = safePosition
                previewStartRealtimeMs = SystemClock.elapsedRealtime()
            }
            prefs.edit().putString("project_settings", updated.toJson().toString()).apply()
            syncSharedProjectControls()
            updateExportProjectSummary()
            saveCurrentDraft(refreshUi = false)
            val previewPosition = positionBeforeUpdate.coerceIn(0, updated.durationSeconds * 1000)
            applyProjectSettingsToPreview(previewPosition / 1000.0)
        }
        updateEditorCanvasSummary()
        updatePromptProjectSummary()
    }

    private fun syncSharedProjectControls() {
        if (syncingProjectControls) return
        syncingProjectControls = true
        try {
            val seconds = projectSettings.durationSeconds
            if (::durationSeek.isInitialized) durationSeek.progress = seconds - 1
            if (::durationValueLabel.isInitialized) durationValueLabel.text = "$seconds detik"
            if (::promptDurationSeek.isInitialized) promptDurationSeek.progress = seconds - 1
            if (::promptDurationLabel.isInitialized) promptDurationLabel.text = "$seconds detik"

            if (groupButtons.containsKey("resolution")) setChoice("resolution", selectedResolution)
            if (groupButtons.containsKey("promptResolution")) setChoice("promptResolution", selectedResolution)
            if (groupButtons.containsKey("ratio")) setChoice("ratio", selectedRatio)
            if (groupButtons.containsKey("promptRatio")) setChoice("promptRatio", selectedRatio)
            if (groupButtons.containsKey("backgroundMode")) setChoice("backgroundMode", selectedBackgroundMode)
            if (groupButtons.containsKey("promptBackgroundMode")) setChoice("promptBackgroundMode", selectedBackgroundMode)
            if (groupButtons.containsKey("videoSpeed")) setChoice("videoSpeed", selectedVideoSpeed)
            if (groupButtons.containsKey("promptSpeed")) setChoice("promptSpeed", selectedVideoSpeed)

            if (::speedInput.isInitialized && !speedInput.hasFocus() &&
                speedInput.text.toString() != projectSettings.playbackSpeed.toString()
            ) speedInput.setText(projectSettings.playbackSpeed.toString())
            if (::speedSeek.isInitialized && !speedSeek.isPressed) {
                speedSeek.progress = ((projectSettings.playbackSpeed - 0.25) / 0.05).toInt().coerceIn(0, 75)
            }
            if (::speedValueLabel.isInitialized) {
                speedValueLabel.text = String.format(java.util.Locale.US, "%.2f×", projectSettings.playbackSpeed)
            }
            if (::bgHsvPicker.isInitialized) bgHsvPicker.setHexColor(selectedBackgroundColor)
            if (ratioCardTiles.isNotEmpty()) refreshRatioCardTiles()
            if (::promptSpeedInput.isInitialized && !promptSpeedInput.hasFocus() &&
                promptSpeedInput.text.toString() != projectSettings.playbackSpeed.toString()
            ) promptSpeedInput.setText(projectSettings.playbackSpeed.toString())

            if (::backgroundHexInput.isInitialized && !backgroundHexInput.hasFocus() &&
                backgroundHexInput.text.toString() != selectedBackgroundColor
            ) backgroundHexInput.setText(selectedBackgroundColor)
            if (::promptBackgroundHexInput.isInitialized && !promptBackgroundHexInput.hasFocus() &&
                promptBackgroundHexInput.text.toString() != selectedBackgroundColor
            ) promptBackgroundHexInput.setText(selectedBackgroundColor)

            if (::promptCustomWidthInput.isInitialized && !promptCustomWidthInput.hasFocus() &&
                promptCustomWidthInput.text.toString() != projectSettings.customWidth.toString()
            ) promptCustomWidthInput.setText(projectSettings.customWidth.toString())
            if (::promptCustomHeightInput.isInitialized && !promptCustomHeightInput.hasFocus() &&
                promptCustomHeightInput.text.toString() != projectSettings.customHeight.toString()
            ) promptCustomHeightInput.setText(projectSettings.customHeight.toString())
            if (::customWidth.isInitialized && !customWidth.hasFocus() &&
                customWidth.text.toString() != projectSettings.customWidth.toString()
            ) customWidth.setText(projectSettings.customWidth.toString())
            if (::customHeight.isInitialized && !customHeight.hasFocus() &&
                customHeight.text.toString() != projectSettings.customHeight.toString()
            ) customHeight.setText(projectSettings.customHeight.toString())

            if (::ratioNumerator.isInitialized && !ratioNumerator.hasFocus() &&
                ratioNumerator.text.toString() != projectSettings.customRatioNumerator.toString()
            ) ratioNumerator.setText(projectSettings.customRatioNumerator.toString())
            if (::ratioDenominator.isInitialized && !ratioDenominator.hasFocus() &&
                ratioDenominator.text.toString() != projectSettings.customRatioDenominator.toString()
            ) ratioDenominator.setText(projectSettings.customRatioDenominator.toString())
            if (::promptRatioNumeratorInput.isInitialized && !promptRatioNumeratorInput.hasFocus() &&
                promptRatioNumeratorInput.text.toString() != projectSettings.customRatioNumerator.toString()
            ) promptRatioNumeratorInput.setText(projectSettings.customRatioNumerator.toString())
            if (::promptRatioDenominatorInput.isInitialized && !promptRatioDenominatorInput.hasFocus() &&
                promptRatioDenominatorInput.text.toString() != projectSettings.customRatioDenominator.toString()
            ) promptRatioDenominatorInput.setText(projectSettings.customRatioDenominator.toString())

            updateBackgroundControls()
            if (::promptBackgroundHexInput.isInitialized) {
                val backgroundEnabled = selectedBackgroundMode != "Original"
                promptBackgroundHexInput.isEnabled = backgroundEnabled
                promptBackgroundHexInput.alpha = if (backgroundEnabled) 1f else 0.55f
            }
            if (::backgroundColorPreview.isInitialized) {
                backgroundColorPreview.background = rounded(parseProjectColor(selectedBackgroundColor), 10)
            }
            if (::promptBackgroundPreview.isInitialized) {
                promptBackgroundPreview.background = rounded(parseProjectColor(selectedBackgroundColor), 11)
            }
            if (::promptCustomSpeedRow.isInitialized) {
                promptCustomSpeedRow.visibility = if (selectedVideoSpeed == "Custom") View.VISIBLE else View.GONE
            }
            if (::promptCustomSizeRow.isInitialized) {
                promptCustomSizeRow.visibility = if (selectedResolution == "Custom") View.VISIBLE else View.GONE
            }
            if (::promptCustomRatioRow.isInitialized) {
                promptCustomRatioRow.visibility =
                    if (selectedRatio == "Custom" && selectedResolution != "Custom") View.VISIBLE else View.GONE
            }
        } finally {
            syncingProjectControls = false
        }
    }

    private fun applyProjectSettingsToPreview(timeSeconds: Double = 0.0) {
        if (!::preview.isInitialized || !previewPageReady) return
        val settingsJson = projectSettings.toJson().toString()
        val backgroundCss = when (selectedBackgroundMode) {
            "Solid" -> """
                html, body, #danzku-stage { background-color: $selectedBackgroundColor !important; background-image: none !important; }
                body > .bg, body > .background, body > .background-layer,
                #danzku-stage > .bg, #danzku-stage > .background, #danzku-stage > .background-layer { display:none !important; }
            """.trimIndent()
            "Green Screen" -> """
                html, body, #danzku-stage { background-color: $selectedBackgroundColor !important; background-image:none !important; }
                body::before, body::after, #danzku-stage::before, #danzku-stage::after { background-image:none !important; box-shadow:none !important; }
                body > .bg, body > .background, body > .background-layer,
                #danzku-stage > .bg, #danzku-stage > .background, #danzku-stage > .background-layer { display:none !important; }
            """.trimIndent()
            else -> ""
        }
        val cssJson = org.json.JSONObject.quote(backgroundCss)
        val timeJson = java.lang.Double.toString(timeSeconds.coerceAtLeast(0.0))
        val playingJson = previewIsPlaying.toString()
        val dispatchBlock = jsDispatchFrameBlock("animationTime")
        val script = """
            (function(settings, css, time, playing) {
              try {
                window.__DANZKU_PROJECT_SETTINGS__ = settings;
                window.__DANZKU_PROJECT_DURATION__ = settings.durationSeconds;
                window.__DANZKU_PROJECT_PLAYBACK_SPEED__ = settings.playbackSpeed;
                window.__DANZKU_PREVIEW_PLAYING__ = playing;
                document.documentElement.setAttribute('data-danzku-background-mode', settings.backgroundMode);
                document.documentElement.style.setProperty('--danzku-project-background', settings.backgroundColor);
                document.documentElement.style.setProperty('--danzku-project-duration', settings.durationSeconds + 's');
                document.documentElement.style.setProperty('--danzku-project-playback-speed', String(settings.playbackSpeed));
                var style = document.getElementById('danzku-live-project-overrides');
                if (!style) { style = document.createElement('style'); style.id = 'danzku-live-project-overrides'; document.head.appendChild(style); }
                style.textContent = css;
                if (document.body) {
                  document.body.setAttribute('data-danzku-background-mode', settings.backgroundMode);
                  document.body.style.setProperty('--danzku-project-background', settings.backgroundColor);
                }
                var animationTime = time * Number(settings.playbackSpeed || 1);
                if (document.getAnimations) {
                  document.getAnimations({subtree:true}).forEach(function(animation) {
                    animation.pause();
                    animation.currentTime = animationTime * 1000;
                    animation.playbackRate = Number(settings.playbackSpeed || 1);
                    if (playing) animation.play();
                  });
                }
                window.dispatchEvent(new CustomEvent('danzku:project-settings', {detail:settings}));
                $dispatchBlock
              } catch (error) { console.error('DanzKu project settings update failed', error); }
            })($settingsJson, $cssJson, $timeJson, $playingJson);
        """.trimIndent()
        preview.evaluateJavascript(script, null)
    }

    private fun updateBackgroundControls() {
        if (!::backgroundHexInput.isInitialized || !::backgroundColorPreview.isInitialized) return
        val enabled = selectedBackgroundMode != "Original"
        backgroundHexInput.isEnabled = enabled
        backgroundHexInput.alpha = if (enabled) 1f else 0.55f
        backgroundColorPreview.alpha = if (enabled) 1f else 0.55f
    }

    private fun updateTimelineDuration() {
        if (!::timeline.isInitialized || !::timelineLabel.isInitialized) return
        val durationMs = getDurationSeconds() * 1000
        val currentMs = durationMs * timeline.progress / timeline.max.coerceAtLeast(1)
        if (currentMs > durationMs) pausePreviewAt(durationMs)
        else updateTimelinePosition(currentMs)
    }

    private fun projectSettingsFromHtml(html: String): MotionProjectSettings? {
        return try {
            val match = Regex(
                """<script\b[^>]*id=["']danzku-project-settings["'][^>]*>(.*?)</script>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            ).find(html) ?: return null
            MotionProjectSettings.fromJson(org.json.JSONObject(match.groupValues[1].trim()))
        } catch (_: Throwable) {
            null
        }
    }

    private fun applyProjectSettingsFromHtml(html: String) {
        val imported = projectSettingsFromHtml(html) ?: return
        syncingProjectControls = true
        try {
            projectSettings = imported
            selectedResolution = imported.resolution
            selectedRatio = imported.aspectRatio
            selectedBackgroundMode = imported.backgroundMode
            selectedBackgroundColor = imported.backgroundColor
            selectedVideoSpeed = speedChoiceFor(imported.playbackSpeed)

            if (::customWidth.isInitialized) customWidth.setText(imported.customWidth.toString())
            if (::customHeight.isInitialized) customHeight.setText(imported.customHeight.toString())
            if (::ratioNumerator.isInitialized) ratioNumerator.setText(imported.customRatioNumerator.toString())
            if (::ratioDenominator.isInitialized) ratioDenominator.setText(imported.customRatioDenominator.toString())
            if (::durationSeek.isInitialized) durationSeek.progress = imported.durationSeconds - 1
            if (::durationValueLabel.isInitialized) durationValueLabel.text = imported.durationSeconds.toString() + " detik"
            if (::promptDurationSeek.isInitialized) promptDurationSeek.progress = imported.durationSeconds - 1
            if (::promptDurationLabel.isInitialized) promptDurationLabel.text = imported.durationSeconds.toString() + " detik"
            if (::speedInput.isInitialized) speedInput.setText(imported.playbackSpeed.toString())
            if (::backgroundHexInput.isInitialized) backgroundHexInput.setText(imported.backgroundColor)
            if (::backgroundColorPreview.isInitialized) {
                backgroundColorPreview.background = rounded(parseProjectColor(imported.backgroundColor), 10)
            }

            if (groupButtons.containsKey("resolution")) setChoice("resolution", selectedResolution)
            if (groupButtons.containsKey("ratio")) setChoice("ratio", selectedRatio)
            if (groupButtons.containsKey("backgroundMode")) setChoice("backgroundMode", selectedBackgroundMode)
            if (groupButtons.containsKey("videoSpeed")) {
                val known = listOf("0.25×", "0.5×", "0.75×", "1×", "1.25×", "1.5×", "2×", "3×", "4×")
                if (selectedVideoSpeed !in known) selectedVideoSpeed = "Custom"
                setChoice("videoSpeed", selectedVideoSpeed)
            }
            updateCustomRows()
        } finally {
            syncingProjectControls = false
        }
        syncSharedProjectControls()
        updateBackgroundControls()
        updatePreviewViewport()
        updateTimelineDuration()
        saveProjectSettings()
    }

    private fun injectProjectSettingsIntoHtml(sourceHtml: String): String {
        val settings = projectSettings.toJson().toString()
        val mode = selectedBackgroundMode
        val color = normalizeHexColor(selectedBackgroundColor) ?: "#071321"
        val overrideCss = when (mode) {
            "Solid" -> """
                html, body, #danzku-stage { background-color: $color !important; }
                html, body, #danzku-stage { background-image: none !important; }
                body > .bg, body > .background, body > .background-layer,
                #danzku-stage > .bg, #danzku-stage > .background, #danzku-stage > .background-layer {
                    display: none !important;
                }
            """.trimIndent()
            "Green Screen" -> """
                html, body, #danzku-stage {
                    background-color: $color !important;
                    background-image: none !important;
                }
                body::before, body::after, #danzku-stage::before, #danzku-stage::after {
                    background-image: none !important;
                    box-shadow: none !important;
                }
                body > .bg, body > .background, body > .background-layer,
                #danzku-stage > .bg, #danzku-stage > .background, #danzku-stage > .background-layer {
                    display: none !important;
                }
            """.trimIndent()
            else -> ""
        }
        val listenerTracker = """
            <script id="danzku-listener-tracker">
                (function(){
                    if (window.__DANZKU_LISTENER_TRACKER__) return;
                    window.__DANZKU_LISTENER_TRACKER__ = true;
                    window.__DANZKU_FRAME_LISTENER_COUNT__ = 0;
                    var origAdd = window.addEventListener;
                    if (typeof origAdd === 'function') {
                        window.addEventListener = function(type, listener, options) {
                            if (type === 'danzku:frame') window.__DANZKU_FRAME_LISTENER_COUNT__++;
                            return origAdd.apply(this, arguments);
                        };
                    }
                })();
            </script>
        """.trimIndent()
        val injected = """
            <style id="danzku-project-overrides">
                :root {
                    --danzku-project-background: $color;
                    --danzku-project-duration: ${projectSettings.durationSeconds}s;
                    --danzku-project-playback-speed: ${projectSettings.playbackSpeed};
                }
                $overrideCss
            </style>
            <script id="danzku-project-settings" type="application/json">$settings</script>
            <script id="danzku-project-runtime">
                (function(){
                    var settings = $settings;
                    window.__DANZKU_PROJECT_SETTINGS__ = settings;
                    window.__DANZKU_PROJECT_DURATION__ = settings.durationSeconds;
                    window.__DANZKU_PROJECT_PLAYBACK_SPEED__ = settings.playbackSpeed;
                    document.documentElement.setAttribute('data-danzku-background-mode', settings.backgroundMode);
                    document.documentElement.style.setProperty('--danzku-project-background', settings.backgroundColor);
                    document.documentElement.style.setProperty('--danzku-project-duration', settings.durationSeconds + 's');
                    document.documentElement.style.setProperty('--danzku-project-playback-speed', String(settings.playbackSpeed));
                    if (document.body) {
                        document.body.setAttribute('data-danzku-background-mode', settings.backgroundMode);
                        document.body.style.setProperty('--danzku-project-background', settings.backgroundColor);
                    }
                    var announceSettings = function() {
                        window.dispatchEvent(new CustomEvent('danzku:project-settings', { detail: settings }));
                    };
                    if (document.readyState === 'loading') {
                        document.addEventListener('DOMContentLoaded', announceSettings, { once: true });
                    } else {
                        announceSettings();
                    }
                })();
            </script>
        """.trimIndent()

        var cleanHtml = sourceHtml
            .replace(
                Regex("""<script\b[^>]*id=["']danzku-listener-tracker["'][^>]*>.*?</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
                ""
            )
            .replace(
                Regex("""<style\b[^>]*id=["']danzku-project-overrides["'][^>]*>.*?</style>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
                ""
            )
            .replace(
                Regex("""<script\b[^>]*id=["']danzku-project-settings["'][^>]*>.*?</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
                ""
            )
            .replace(
                Regex("""<script\b[^>]*id=["']danzku-project-runtime["'][^>]*>.*?</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
                ""
            )
        val headOpen = Regex("<head\\b[^>]*>", RegexOption.IGNORE_CASE)
        val headMatch = headOpen.find(cleanHtml)
        val withTracker = if (headMatch != null) {
            val insertAt = headMatch.range.last + 1
            cleanHtml.substring(0, insertAt) + listenerTracker + cleanHtml.substring(insertAt)
        } else {
            listenerTracker + cleanHtml
        }
        val headClose = Regex("</head>", RegexOption.IGNORE_CASE)
        return if (headClose.containsMatchIn(withTracker)) {
            headClose.replaceFirst(withTracker, Regex.escapeReplacement(injected + "</head>"))
        } else {
            injected + withTracker
        }
    }

    private fun updateCustomRows() {
        if (::customSizeRow.isInitialized) {
            customSizeRow.visibility = if (selectedResolution == "Custom") View.VISIBLE else View.GONE
        }
        if (::customRatioRow.isInitialized) {
            customRatioRow.visibility = if (selectedRatio == "Custom" && selectedResolution != "Custom") View.VISIBLE else View.GONE
        }
        if (::customFpsRow.isInitialized) {
            customFpsRow.visibility = if (selectedFps == "Custom") View.VISIBLE else View.GONE
        }
        if (::customSpeedRow.isInitialized) {
            customSpeedRow.visibility = if (selectedVideoSpeed == "Custom") View.VISIBLE else View.GONE
        }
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

    private fun getDurationSeconds(): Int {
        val value = if (::durationSeek.isInitialized) durationSeek.progress + 1
        else projectSettings.durationSeconds
        return value.coerceIn(1, 30)
    }

    private fun getEncodePreset(): String = when (selectedRenderSpeed) {
        "Fast" -> "ultrafast"
        "Quality" -> "medium"
        else -> "veryfast"
    }

    private fun getCpuThreads(): Int {
        val available = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        return when (selectedCpuThreads) {
            "4" -> 4.coerceAtMost(available)
            "6" -> 6.coerceAtMost(available)
            "Max" -> available
            else -> 0
        }
    }

    private fun getCodec(): String {
        if (selectedFormat == "WebM") return "VP9"
        return when (selectedCodec) {
            "H.265" -> "H.265"
            "VP9" -> "H.264"
            else -> "H.264"
        }
    }

    private fun refreshPreview(
        restorePositionMs: Int? = null,
        resumePlayback: Boolean? = null
    ) {
        val rawHtml = editor.text.toString()
        if (rawHtml.isBlank()) return
        val wasPlaying = resumePlayback ?: previewIsPlaying
        val positionMs = (restorePositionMs ?: if (::timeline.isInitialized) currentPreviewPositionMs() else 0)
            .coerceIn(0, getDurationSeconds() * 1000)
        previewIsPlaying = wasPlaying
        previewPageReady = false
        previewRuntimeError = null
        refreshHtmlValidationUi()
        previewStartPositionMs = positionMs
        previewStartRealtimeMs = SystemClock.elapsedRealtime()
        previewHandler.removeCallbacks(previewTicker)
        if (::previewPlayPauseButton.isInitialized) {
            updatePlayPauseIcons(wasPlaying)
        }
        saveProjectSettings()
        val html = injectProjectSettingsIntoHtml(rawHtml)
        lastLoadedPreviewHtml = html
        prefs.edit().putString("html", rawHtml).apply()
        preview.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                previewPageReady = true
                val restoredPosition = if (previewIsPlaying) {
                    previewStartPositionMs
                } else {
                    currentPreviewPositionMs()
                }
                if (previewIsPlaying) {
                    startPreviewPlayback(restoredPosition)
                } else {
                    seekPreviewAnimation(restoredPosition / 1000.0, resume = false)
                    updateTimelinePosition(restoredPosition)
                }
                applyProjectSettingsToPreview(restoredPosition / 1000.0)
                preview.evaluateJavascript(
                    "(function(){var s=!!document.getElementById('danzku-stage');var r=typeof window.renderAt==='function';return JSON.stringify({stage:s,renderAt:r});})();"
                ) { raw ->
                    try {
                        val cleaned = if (!raw.isNullOrBlank() && raw != "null") org.json.JSONArray("[" + raw + "]").optString(0, "") else ""
                        if (cleaned.startsWith("{")) {
                            val obj = org.json.JSONObject(cleaned)
                            val hasStage = obj.optBoolean("stage", false)
                            val hasRenderAt = obj.optBoolean("renderAt", false)
                            if (!hasStage || !hasRenderAt) {
                                val missing = mutableListOf<String>()
                                if (!hasStage) missing.add("elemen #danzku-stage tidak ditemukan di DOM")
                                if (!hasRenderAt) missing.add("fungsi window.renderAt(timeSeconds) tidak aktif (kemungkinan syntax/runtime error di <script>)")
                                previewRuntimeError = missing.joinToString("; ")
                                refreshHtmlValidationUi()
                            }
                        }
                    } catch (_: Throwable) { }
                }
            }
        }
        preview.loadDataWithBaseURL("https://appassets.androidplatform.net/", html, "text/html", "UTF-8", null)
    }

    private fun renderLocal() {
        if (renderInProgress) return
        val rawHtml = editor.text.toString()
        if (rawHtml.isBlank()) { toast("HTML masih kosong"); return }

        saveProjectSettings()
        val html = injectProjectSettingsIntoHtml(rawHtml)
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
        val cpuThreads = getCpuThreads()
        val forceSoftware = selectedRenderEngine == "Software"
        val forceHardware = selectedRenderEngine == "Hardware"
        if (forceHardware && (outputFormat != "MP4" || codec == "VP9")) {
            toast("Mode Hardware hanya mendukung MP4 dengan H.264 atau H.265")
            return
        }
        val previewWasPlaying = previewIsPlaying
        val previewPositionMs = currentPreviewPositionMs()
        if (previewWasPlaying) pausePreview()
        prefs.edit().putString("html", rawHtml).apply()
        lastProgressLogPercent = -1
        resetRenderLog()
        appendRenderLog("Project: ${dimensions.first}×${dimensions.second} · ${seconds}s · ${fps} FPS · ${playbackSpeed}×")
        appendRenderLog("Output: ${outputFormat} / ${codec} · bitrate ${bitrate / 1_000_000} Mbps · engine ${selectedRenderEngine}")
        appendRenderLog("Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} · ABI ${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"}")
        progress.progress = 0
        renderPercentLabel.text = "0%"
        setRendering(true, when {
            forceSoftware -> "Menyiapkan CPU software encoder…"
            forceHardware -> "Menyiapkan hardware encoder wajib…"
            else -> "Mendeteksi hardware · Software sebagai fallback…"
        })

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
                    encodePreset = preset,
                    cpuThreads = cpuThreads,
                    forceSoftware = forceSoftware,
                    forceHardware = forceHardware,
                    onLog = { line -> appendRenderLog(line) }
                ) { percent, detail ->
                    runOnUiThread {
                        progress.progress = percent
                        renderPercentLabel.text = "$percent%"
                        status.text = detail
                        val isFrameTick = detail.startsWith("Software encode · ")
                        if (!isFrameTick || (percent != lastProgressLogPercent && (percent % 10 == 0 || percent >= 99))) {
                            lastProgressLogPercent = percent
                            appendRenderLog("$percent% · $detail")
                        }
                    }
                }
                val saved = saveVideo(result.file, result.outputFormat)
                appendRenderLog("Output tersimpan: ${saved.second}")
                appendRenderLog("Encoder: ${result.encoderName} · hardware=${result.hardwareAccelerated}")
                val outputName = saved.second.substringAfterLast("/")
                runOnUiThread {
                    addRecentHistory(
                        outputName,
                        saved.first,
                        saved.second,
                        result.width,
                        result.height,
                        result.fps,
                        result.outputFormat
                    )
                    val mode = when {
                        result.hardwareAccelerated -> "Hardware MediaCodec + EGL/OpenGL"
                        result.encoderName.startsWith("lib") -> "CPU software FFmpeg"
                        else -> "MediaCodec Surface (software codec) + EGL/OpenGL"
                    }
                    val fallback = result.fallbackReason?.let { " · fallback: " + it.take(100) } ?: ""
                    setRendering(
                        false,
                        "Selesai · " + result.width + "×" + result.height + " · " +
                            result.fps + " FPS · " + mode + " · " + result.encoderName +
                            " · " + (result.bitrate / 1_000_000) + " Mbps · " +
                            result.playbackSpeed + "×" + fallback
                    )
                    Toast.makeText(this, "Video tersimpan: " + saved.second, Toast.LENGTH_LONG).show()
                    refreshPreview(previewPositionMs, previewWasPlaying)
                }
            } catch (t: Throwable) {
                appendRenderLog("ERROR: " + (t.message ?: t.javaClass.simpleName))
                appendRenderLog(t.stackTraceToString())
                runOnUiThread {
                    setRendering(false, "Render gagal · " + (t.message ?: t.javaClass.simpleName))
                    Toast.makeText(this, "Render gagal. Baca log debug untuk detail.", Toast.LENGTH_LONG).show()
                    refreshPreview(previewPositionMs, previewWasPlaying)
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
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/html", "application/xhtml+xml", "text/plain"))
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, 4102)
    }

    @Deprecated("Legacy result callback for Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            4102 -> {
                try {
                    contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8).use { reader ->
                        val importedHtml = reader?.readText() ?: ""
                        if (importedHtml.isBlank()) {
                            toast("File HTML kosong")
                            return
                        }
                        applyProjectSettingsFromHtml(importedHtml)
                        editor.setText(importedHtml)
                        refreshPreview()
                    }
                } catch (t: Throwable) {
                    toast("Gagal membuka HTML: " + t.message)
                }
            }
            4103 -> {
                try {
                    contentResolver.openOutputStream(uri)?.use { output ->
                        output.write(pendingRenderLog.toByteArray(Charsets.UTF_8))
                    } ?: throw IllegalStateException("Tidak bisa membuka file tujuan")
                    toast("Log debug berhasil disimpan")
                } catch (error: Throwable) {
                    toast("Gagal menyimpan log: " + (error.message ?: "unknown"))
                }
            }
        }
    }

    private fun buildResponsivePrompt(templateName: String, customIdea: String = ""): String {
        saveProjectSettings()
        val settings = projectSettings
        val projectJson = settings.toJson().toString()
        val selectedDuration = settings.durationSeconds
        val selectedBackground = settings.backgroundMode + " · " + settings.backgroundColor
        val selectedPlaybackSpeed = settings.playbackSpeed.toString() + "×"
        val selectedTarget = try {
            val size = resolveSize()
            size.first.toString() + "×" + size.second + " px"
        } catch (_: Throwable) {
            selectedResolution
        }
        val selectedFrameRate = if (selectedFps == "Custom") fpsInput.text.toString() + " FPS" else selectedFps + " FPS"
        val brief = when (templateName) {
            "Logo intro / reveal" ->
                "Create a premium logo reveal: a clean entrance, a memorable central reveal, subtle secondary motion, and a polished end hold. Keep the logo mark and any essential text inside a generous safe area."
            "Kinetic typography" ->
                "Create a kinetic typography animation with a clear reading hierarchy, expressive but controlled text motion, excellent contrast, and a deliberate final composition. Text must reflow and resize without clipping on portrait, square, and landscape canvases."
            "Looping background" ->
                "Create a seamless looping abstract motion background with layered depth, restrained gradients, soft lighting, and smooth cyclical movement. The first and last frame must match so the animation can loop cleanly."
            "Product showcase" ->
                "Create a premium product showcase with a clear hero object, a balanced composition, smooth camera-like transitions, elegant labels, and enough breathing room for the product to remain visible at every aspect ratio."
            "Social media vertical" ->
                "Create a vertical-first social motion design with a strong opening hook, central subject, readable short headline, and a clean end card. Keep important content inside platform-safe margins, but automatically rearrange for landscape and square output."
            else ->
                "Create a polished modern motion-graphics scene with layered shapes, smooth transitions, depth, clear visual hierarchy, refined timing, and a strong opening and closing composition."
        }

        val creativeDirection = """
- Visual style: $promptVisualStyle
- Mood and art direction: $promptMood
- Main movement language: $promptMotion
- Camera movement: $promptCamera
- Lighting: $promptLighting
- Typography treatment: $promptTypography
""".trimIndent()

        return """
You are a senior motion designer and responsive HTML animation engineer.

TASK
$brief

CREATIVE DIRECTION — FOLLOW THE SELECTED CONTROLS
$creativeDirection

USER'S ADDITIONAL IDEA
${if (customIdea.isBlank()) "No additional custom idea supplied." else customIdea}

CURRENT PROJECT SETTINGS — MATCH THESE EXACTLY
- Resolution: $selectedTarget
- Aspect ratio: ${settings.aspectRatio}
- Duration: $selectedDuration seconds
- Playback speed: $selectedPlaybackSpeed
- Background mode: $selectedBackground
- Export frame rate: $selectedFrameRate
- Keep every value editable through the DanzKu Motion Project metadata below. The current values are defaults, not hardcoded constraints.

DANZKU PROJECT FORMAT — REQUIRED
Embed this exact project metadata structure in the HTML head. Preserve the schema name and version. The app reads it when importing HTML and restores the Editor controls.

<script type="application/json" id="danzku-project-settings">
$projectJson
</script>

The page must expose a single main scene container with id="danzku-stage". Use CSS variable `--danzku-project-background` for its background. The app may override the selected project background through this variable. Keep the body and stage transparent when Background mode is Original. For Solid or Green Screen mode, use the variable and do not hardcode another opaque root background over it.

DELIVERABLE
Return one complete, self-contained HTML document with inline CSS and JavaScript. Do not return explanations, markdown fences, external build steps, multiple files, or a separate JSON file.

PROJECT EDITABILITY RULES — MUST FOLLOW
1. Add a single root scene element with id="danzku-stage".
2. Store the project metadata exactly in a script element with id="danzku-project-settings" and type="application/json". The JSON must use schema "danzku-motion-project" and version 1.
3. Use `var(--danzku-project-background)` as the editable background value. Do not hardcode a competing opaque background on body or the scene root.
4. When background mode is Green Screen, make the stage background a perfectly flat, solid color with no gradient, texture, shadows, or animated background; scene objects and typography remain layered above it.
5. Make the scene duration compatible with the supplied $selectedDuration seconds and playback speed $selectedPlaybackSpeed. The Editor may later change these values without requiring the artwork layout to be rebuilt.
6. Preserve the metadata when editing or returning the HTML. Do not rename the script id or schema.
7. On startup, read window.__DANZKU_PROJECT_SETTINGS__, window.__DANZKU_PROJECT_DURATION__, and window.__DANZKU_PROJECT_PLAYBACK_SPEED__. Listen for the danzku:project-settings event and update the composition when the Editor sends new settings.
8. Use window.__DANZKU_PROJECT_DURATION__ and CSS variable --danzku-project-duration for time-aware scene behavior. Use window.__DANZKU_PROJECT_PLAYBACK_SPEED__ only as project metadata; renderAt(timeSeconds) must remain a pure absolute-time function.

RESPONSIVE CANVAS RULES — MUST FOLLOW
1. The animation stage must always fill the browser viewport: html, body and the root stage use width:100%; height:100%; margin:0; overflow:hidden. Do not hardcode a 1920×1080 page size or assume the viewport is 16:9.
2. Use a fluid composition. Prefer %, vw, vh, vmin, container query units, min(), max(), and clamp() for layout and typography. Use fixed px only for tiny details such as a 1px border or hairline.
3. Keep the main subject, logo, and text within a safe area of at least 5% on every edge. Never let important content touch or cross the frame boundary.
4. Use aspect-aware layout rules. Add appropriate media queries for portrait, square, landscape, and very wide viewports. Recompose or reposition elements when the aspect ratio changes; do not merely stretch the landscape layout into portrait.
5. Text must remain readable and never overflow. Use clamp() for font sizes, sensible max-width, balanced line-height, and deliberate wrapping. Avoid long unbroken words.
6. For SVG, define a viewBox and use preserveAspectRatio="xMidYMid meet" unless a full-bleed background intentionally needs another mode. Never distort logos or circular objects.
7. For Canvas, use a ResizeObserver and resize the backing buffer from the canvas CSS dimensions multiplied by a capped devicePixelRatio. Recalculate drawing coordinates whenever the viewport changes.
8. Avoid raster assets with a fixed low resolution. Prefer SVG and CSS shapes for scalable design. Do not use remote images, remote fonts, CDNs, or network-dependent libraries. Keep the file self-contained.
9. Use one coordinate system for the complete scene and ensure the scene still composes correctly when width/height or aspect ratio changes.

DETERMINISTIC ANIMATION RULES FOR VIDEO RENDERING
1. Expose a synchronous window.renderAt(timeSeconds) function that updates the entire scene from an absolute time value; it must not depend on elapsed wall-clock time.
2. Listen for the custom event "danzku:frame". Read event.detail.time as seconds and call renderAt(event.detail.time) immediately, without waiting for a timer.
3. Also read window.__DANZKU_RENDER_TIME__ on startup so the scene can be rendered at a specific timestamp.
4. Do not rely on setInterval, random timing, network responses, asynchronous image/font loading, or wall-clock time to decide animation state. If randomness is needed, use a fixed seed.
5. requestAnimationFrame may be used for normal browser preview only; renderAt(timeSeconds) must synchronously reproduce the exact same visual frame whenever the same time is supplied.
6. Make every important animated element derive its position, opacity, rotation, or scale from the supplied absolute time. Do not make the output depend on how quickly the phone captures frames.

IMPORTANT REMINDERS — AVOID COMMON FAILURES
- Keep all 3D/2D objects proportional, refined, and balanced; never use oversized, distorted, or colliding/overlapping shapes.
- Do not let requestAnimationFrame conflict with the app's preview ticker; window.renderAt(timeSeconds) and the "danzku:frame" event must drive every visual change deterministically.
- Ensure every <script> and <style> tag is properly closed and free of syntax/runtime errors so window.renderAt(timeSeconds) always executes cleanly.

QUALITY RULES
- Use responsive spacing and a clear hierarchy.
- Maintain strong contrast and avoid tiny text.
- Avoid visual clutter, accidental cropping, and elements that disappear at narrow ratios.
- Use smooth, intentional transitions and consistent easing.
- Ensure the first frame is visually intentional, not blank.
- Ensure the final frame has a clean hold or loop point.
- Keep the code concise, readable, and robust in Android WebView.

Before returning the HTML, mentally validate the scene at both 16:9 landscape and 9:16 portrait, then at square 1:1. The result must adapt without clipping, stretching, or awkward empty gaps.
""".trimIndent()
    }

    private fun createValidationBanner(): Pair<LinearLayout, TextView> {
        val banner = card().apply {
            background = GradientDrawable().apply {
                setColor(Color.rgb(62, 22, 32))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.rgb(176, 68, 92))
            }
            visibility = View.GONE
        }
        banner.addView(label("HTML PERLU REVISI · ANIMASI BERISIKO TIDAK JALAN", 10, Color.rgb(255, 168, 184), true))
        banner.addView(space(5))
        val detail = label("", 11, Color.rgb(255, 228, 233), false)
        banner.addView(detail)
        banner.addView(space(9))
        val copyErr = button("Salin error untuk revisi AI", true).apply {
            textSize = 12f
            setOnClickListener { copyValidationErrorForAi() }
        }
        banner.addView(copyErr, LinearLayout.LayoutParams(-1, dp(42)))
        return banner to detail
    }

    private fun validateMotionHtml(rawHtml: String): List<String> {
        val issues = mutableListOf<String>()
        val trimmed = rawHtml.trim()
        if (trimmed.isEmpty()) {
            issues.add("Kode HTML masih kosong.")
            return issues
        }
        val lower = trimmed.lowercase()
        if (!lower.contains("<html") && !lower.contains("<body") && !lower.contains("<div") && !lower.contains("<svg") && !lower.contains("<canvas")) {
            issues.add("Struktur tag HTML tidak ditemukan.")
        }
        if (!Regex("""id\s*=\s*["']danzku-stage["']""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) {
            issues.add("""Wadah utama id="danzku-stage" belum ada.""")
        }
        val settingsMatch = Regex(
            """<script\b[^>]*id\s*=\s*["']danzku-project-settings["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(trimmed)
        if (settingsMatch == null) {
            issues.add("""Metadata <script id="danzku-project-settings" type="application/json"> belum ada.""")
        } else {
            try {
                val obj = org.json.JSONObject(settingsMatch.groupValues[1].trim())
                if (obj.optString("schema") != "danzku-motion-project") {
                    issues.add("""Schema pada danzku-project-settings harus "danzku-motion-project".""")
                }
            } catch (_: Throwable) {
                issues.add("JSON di dalam danzku-project-settings tidak valid.")
            }
        }
        val scriptOpens = Regex("""<script\b""", RegexOption.IGNORE_CASE).findAll(trimmed).count()
        val scriptCloses = Regex("""</script>""", RegexOption.IGNORE_CASE).findAll(trimmed).count()
        if (scriptOpens != scriptCloses) {
            issues.add("Tag <script> tidak seimbang (buka=$scriptOpens, tutup=$scriptCloses).")
        }
        val styleOpens = Regex("""<style\b""", RegexOption.IGNORE_CASE).findAll(trimmed).count()
        val styleCloses = Regex("""</style>""", RegexOption.IGNORE_CASE).findAll(trimmed).count()
        if (styleOpens != styleCloses) {
            issues.add("Tag <style> tidak seimbang (buka=$styleOpens, tutup=$styleCloses).")
        }
        val hasRenderAt = trimmed.contains("renderAt")
        val hasFrameEvent = trimmed.contains("danzku:frame")
        if (!hasRenderAt && !hasFrameEvent) {
            issues.add("""Fungsi window.renderAt(timeSeconds) atau listener "danzku:frame" tidak ditemukan; animasi tidak akan bergerak saat preview/ekspor.""")
        }
        if (trimmed.contains("setInterval(")) {
            issues.add("Terdeteksi setInterval(); gunakan renderAt(timeSeconds) deterministik agar animasi tidak patah/diam.")
        }
        previewRuntimeError?.takeIf { it.isNotBlank() }?.let { runtimeErr ->
            issues.add(runtimeErr)
        }
        return issues
    }

    private fun refreshHtmlValidationUi() {
        val raw = if (::editor.isInitialized) editor.text.toString() else ""
        val issues = validateMotionHtml(raw)
        val message = issues.mapIndexed { idx, item -> "${idx + 1}. $item" }.joinToString("\n")
        if (::editorValidationBanner.isInitialized && ::editorValidationText.isInitialized) {
            editorValidationBanner.visibility = if (issues.isEmpty()) View.GONE else View.VISIBLE
            editorValidationText.text = message
        }
    }

    private fun copyValidationErrorForAi() {
        val raw = if (::editor.isInitialized) editor.text.toString() else ""
        val issues = validateMotionHtml(raw)
        if (issues.isEmpty()) {
            toast("HTML sudah valid, tidak ada error")
            return
        }
        val report = buildString {
            appendLine("Kode HTML animasi saya bermasalah di DanzKu Motion Studio 0.10.4 sehingga animasi tidak berjalan dengan benar. Tolong revisi dan kembalikan 1 file HTML lengkap yang valid tanpa penjelasan tambahan:")
            appendLine()
            appendLine("Daftar error / validasi:")
            issues.forEachIndexed { idx, item -> appendLine("${idx + 1}. $item") }
            appendLine()
            appendLine("Syarat wajib:")
            appendLine("""- Sertakan id="danzku-stage" dan metadata <script type="application/json" id="danzku-project-settings">.""")
            appendLine("""- Ekspos window.renderAt(timeSeconds) yang sinkron dan dengarkan event "danzku:frame".""")
            appendLine("- Pastikan tidak ada syntax/runtime JavaScript error dan semua tag tertutup rapi.")
        }
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("DanzKu HTML Error", report))
        toast("Error validasi disalin untuk revisi AI")
    }

    private fun showLicenseNotice() {
        AlertDialog.Builder(this)
            .setTitle("Open-source notices")
            .setMessage(
                "DanzKu Motion Studio 0.10.4 menggunakan FFmpegKit maintained dengan encoder x264/x265 dari paket GPL-3.0. " +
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

    private fun simpleSelection(action: () -> Unit) =
        object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                action()
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

    private fun spinner(values: Array<String>): Spinner {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, values)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        return Spinner(this).apply {
            this.adapter = adapter
            setPadding(dp(8), 0, dp(8), 0)
            background = fieldBg(12)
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
            background = fieldBg(12)
            attachPresetWatcher(this)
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
            background = fieldBg(12)
            attachPresetWatcher(this)
        }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = bordered(cardColor, 20, strokeColor)
    }

    private fun bordered(fill: Int, radius: Int, stroke: Int, strokeDp: Int = 1) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(strokeDp), stroke)
    }

    private fun primaryFill(radius: Int) = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(accent, accentEnd)
    ).apply { cornerRadius = dp(radius).toFloat() }

    private fun fieldBg(radius: Int = 12) = bordered(fieldColor, radius, strokeColor)

    private fun ripple(content: android.graphics.drawable.Drawable, radius: Int): android.graphics.drawable.Drawable {
        val mask = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(radius).toFloat()
        }
        return android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf(Color.argb(46, 255, 255, 255)), content, mask
        )
    }

    private fun chipBackground(active: Boolean) = ripple(
        if (active) primaryFill(14) else bordered(surfaceHigh, 14, strokeColor), 14
    )

    private fun sectionHead(left: String, right: String): View {
        val row = horizontal()
        row.setPadding(0, 0, 0, dp(10))
        row.addView(label(left, 11, accent, true), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(label(right, 10, textSecondary, true))
        return row
    }

    private fun horizontal() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun button(textValue: String, primary: Boolean) = Button(this).apply {
        text = textValue
        textSize = 13f
        isAllCaps = false
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(if (primary) accentOn else textPrimary)
        background = ripple(
            if (primary) primaryFill(22) else bordered(surfaceHigh, 16, strokeColor),
            if (primary) 22 else 16
        )
        minimumHeight = dp(46)
        stateListAnimator = null
    }

    private fun smallTextButton(textValue: String) = Button(this).apply {
        text = textValue
        textSize = 11f
        isAllCaps = false
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(accentEnd)
        background = ripple(bordered(accentDim, 18, accentLine), 18)
        minWidth = 0
        setPadding(dp(14), 0, dp(14), 0)
        minimumHeight = dp(36)
        stateListAnimator = null
    }

    private fun dangerSmallTextButton(textValue: String) = Button(this).apply {
        text = textValue
        textSize = 11f
        isAllCaps = false
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(danger)
        background = ripple(bordered(dangerDim, 12, Color.argb(90, 255, 132, 153)), 12)
        minWidth = 0
        setPadding(dp(12), 0, dp(12), 0)
        minimumHeight = dp(36)
        stateListAnimator = null
    }

    private fun iconView(iconRes: Int, sizeDp: Int, tint: Int): ImageView =
        ImageView(this).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(tint)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            contentDescription = null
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
        progress.visibility = View.VISIBLE
        renderPercentLabel.text = progress.progress.coerceIn(0, 100).toString() + "%"
        status.text = message
        renderButton.text = if (active) "Rendering…" else "Render video di HP"
        appendRenderLog(message)
        syncRenderOverlay(active, message)
    }

    private fun resetRenderLog() {
        renderLogBuffer.setLength(0)
        renderStartedAtMs = SystemClock.elapsedRealtime()
        if (::renderLogView.isInitialized) renderLogView.text = ""
        appendRenderLog("DanzKu Motion Studio · render session started")
    }

    private fun appendRenderLog(message: String) {
        if (message.isBlank()) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread { appendRenderLog(message) }
            return
        }
        val elapsedSeconds = ((SystemClock.elapsedRealtime() - renderStartedAtMs).coerceAtLeast(0L) / 1000L)
        val stamp = String.format(java.util.Locale.US, "[%02d:%02d] ", elapsedSeconds / 60L, elapsedSeconds % 60L)
        renderLogBuffer.append(stamp).append(message.trim()).append('\n')
        if (renderLogBuffer.length > 220_000) {
            renderLogBuffer.delete(0, renderLogBuffer.length - 180_000)
        }
        if (::renderLogView.isInitialized) {
            renderLogView.text = renderLogBuffer.toString()
            if (::renderLogScroll.isInitialized) {
                renderLogScroll.post { renderLogScroll.fullScroll(View.FOCUS_DOWN) }
            }
        }
    }

    private fun copyRenderLog() {
        val text = renderLogBuffer.toString().trim()
        if (text.isEmpty()) {
            toast("Log render masih kosong")
            return
        }
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("DanzKu Render Debug Log", text))
        toast("Log debug berhasil disalin")
    }

    private fun saveRenderLog() {
        val text = renderLogBuffer.toString().trim()
        if (text.isEmpty()) {
            toast("Belum ada log untuk disimpan")
            return
        }
        pendingRenderLog = text + "\n"
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/plain"
            putExtra(Intent.EXTRA_TITLE, "DanzKu-Render-Log-" + System.currentTimeMillis() + ".txt")
        }
        try {
            startActivityForResult(intent, 4103)
        } catch (error: Throwable) {
            toast("Tidak bisa membuka penyimpanan file: " + (error.message ?: "unknown"))
        }
    }
}

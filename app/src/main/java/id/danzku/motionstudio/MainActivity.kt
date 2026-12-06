package id.danzku.motionstudio

import android.app.Activity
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
    private var previewFullscreenDialog: Dialog? = null
    private var fullscreenPlayPauseButton: android.widget.ImageButton? = null
    private var activeSheetPlayPauseButton: android.widget.ImageButton? = null
    private var activeSheetMarkCommitted: (() -> Unit)? = null
    private var previewLoadGeneration: Int = 0
    private var fullscreenTimeLabel: TextView? = null
    private var fullscreenSeekBar: android.widget.SeekBar? = null
    private lateinit var editor: EditText
    private lateinit var editorPanel: LinearLayout
    private lateinit var editorToggle: Button

    private lateinit var customSizeRow: LinearLayout
    private lateinit var customRatioRow: LinearLayout
    private lateinit var customSpeedRow: LinearLayout

    private lateinit var customWidth: EditText
    private lateinit var customHeight: EditText
    private lateinit var ratioNumerator: EditText
    private lateinit var ratioDenominator: EditText
    private lateinit var fpsSlider: ModernSliderView
    private lateinit var fpsValueBadge: TextView
    private lateinit var bitrateSlider: ModernSliderView
    private lateinit var bitrateValueBadge: TextView
    private lateinit var speedInput: EditText
    private lateinit var durationSeek: ModernSliderView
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
    private lateinit var speedSeek: ModernSliderView
    private lateinit var speedValueLabel: TextView
    private lateinit var bgHsvPicker: HsvColorPickerView
    private val ratioCardTiles = mutableMapOf<String, LinearLayout>()
    private var lastSolidColor = "#071321"
    private val undoStack = ArrayDeque<MotionProjectSettings>()
    private val redoStack = ArrayDeque<MotionProjectSettings>()
    private lateinit var undoButton: Button
    private lateinit var redoButton: Button
    private lateinit var promptOutputInput: EditText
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
            val trimRange = projectSettings.effectiveTrimRange()
            val trimEndMs = kotlin.math.round(trimRange.second * 1000.0).toInt()
            val elapsed = (SystemClock.elapsedRealtime() - previewStartRealtimeMs).toInt()
            val position = (previewStartPositionMs + elapsed).coerceAtMost(trimEndMs)
            updateTimelinePosition(position)
            dispatchPreviewFrame(position / 1000.0)
            if (position >= trimEndMs) {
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
    private lateinit var settingsLicenseBadge: TextView
    private lateinit var settingsLicenseInput: EditText
    private lateinit var homeLicenseBanner: TextView
    private lateinit var homeLicenseStatusPill: TextView
    private lateinit var homeLicensePriceHint: TextView
    private var loadedHomePlans: List<LicensePlan> = emptyList()
    private var activeLicenseSheetContainer: LinearLayout? = null
    private lateinit var overlayCancelButton: Button
    @Volatile private var renderCancelRequested = false
    private var lastSyncedEditorSettingsRaw: String? = null
    private lateinit var safeZoneOverlay: SafeZoneOverlayView
    private lateinit var solidColorSection: LinearLayout
    private lateinit var trimTimelineView: TrimTimelineView
    private lateinit var trimCurrentTimeLabel: TextView
    private lateinit var trimTotalLabel: TextView
    private lateinit var trimSelectionBadge: TextView
    private var trimStartSecState: Double = 0.0
    private var trimEndSecState: Double = 0.0
    private lateinit var previewZoomButton: TextView
    private lateinit var previewGuideButton: TextView
    private var previewZoomScale = 1f
    private var previewPanX = 0f
    private var previewPanY = 0f
    private var pendingExportHtml: String = ""
    private lateinit var filmstripGenerator: FilmstripThumbnailGenerator
    private var isBatchExportMode: Boolean = false
    private var currentBatchZipName: String = ""
    private var currentBatchItems: MutableList<BatchHtmlItem> = mutableListOf()
    private lateinit var exportHeaderTitle: TextView
    private lateinit var exportSingleSummaryCard: LinearLayout
    private lateinit var exportResolutionCard: LinearLayout
    private lateinit var exportBatchCard: LinearLayout
    private lateinit var exportBatchSummaryLabel: TextView
    private lateinit var exportBatchListContainer: LinearLayout
    private lateinit var exportBatchExpandBtn: Button
    private lateinit var exportResolutionGroupHost: LinearLayout
    private var lastResolutionGroupBatchMode: Boolean? = null
    private lateinit var exportCodecGroupHost: LinearLayout
    private var lastCodecGroupOptions: List<String> = emptyList()
    private lateinit var exportFormatNoticeLabel: TextView
    private lateinit var exportEngineNoticeLabel: TextView
    private var activeEditorSheet: Dialog? = null

    private var selectedFormat = "MP4"
    private var selectedResolution = "1080p"
    private var selectedRatio = "16:9"
    private var selectedCodec = "H.264"
    private var selectedFpsValue = 30
    private var selectedBitrateMbps = 12
    private var selectedVideoSpeed = "1×"
    private var selectedRenderSpeed = "Balanced"
    private var selectedCpuThreads = "Auto"
    private var selectedRenderEngine = "Auto"
    private var selectedBackgroundMode = "Transparent"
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
{"schema":"danzku-motion-project","version":1,"resolution":"1080p","aspectRatio":"16:9","customWidth":1920,"customHeight":1080,"customRatioNumerator":16,"customRatioDenominator":9,"durationSeconds":8,"backgroundMode":"Transparent","backgroundColor":"#071321","playbackSpeed":1.0}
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
        selectedRenderEngine = "Auto"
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
        val version = label("v0.11.18", 10, textSecondary, true).apply {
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
        filmstripGenerator = FilmstripThumbnailGenerator(this, rootFrame)
        setContentView(rootFrame)
        currentDraftId = prefs.getString("active_draft_id", "") ?: ""
        currentProjectName = prefs.getString("active_project_name", "Proyek Motion") ?: "Proyek Motion"
        if (::editorProjectTitleLabel.isInitialized) editorProjectTitleLabel.text = currentProjectName
        navigateTo("home")
        refreshHomeRecent()
        refreshProjects()
        refreshPresetSelection()
        refreshLicenseUi()
        refreshHomePlans()
        if (LicenseManager.currentState(this).licenseKey.isNotBlank()) {
            LicenseManager.verifySavedToken(this) { _, _ -> refreshLicenseUi() }
        }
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
        column.addView(space(14))
        overlayCancelButton = dangerSmallTextButton("Batalkan Render").apply {
            setOnClickListener { requestCancelRender() }
        }
        column.addView(overlayCancelButton, LinearLayout.LayoutParams(-1, dp(44)))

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
            if (::overlayCancelButton.isInitialized) {
                overlayCancelButton.visibility = View.VISIBLE
                overlayCancelButton.isEnabled = true
                overlayCancelButton.text = "Batalkan Render"
            }
            updateRenderOverlay()
            overlayHandler.postDelayed(overlayTicker, 200L)
        } else {
            // renderLocal & batch report success with a message that starts with "Selesai".
            val success = message.startsWith("Selesai")
            val elapsedMs = (SystemClock.elapsedRealtime() - renderStartedAtMs).coerceAtLeast(0L)
            val durationText = formatElapsedDuration(elapsedMs)
            renderRing.mode = if (success) RingProgressView.Mode.SUCCESS else RingProgressView.Mode.ERROR
            if (success) renderRing.percent = 100
            overlayTitle.text = if (success) "Export selesai!" else "Render gagal"
            overlayDetail.text = if (success) {
                "$message\nTotal waktu proses: $durationText"
            } else {
                "$message\nTotal waktu proses: $durationText\nBaca log debug di halaman Ekspor."
            }
            overlayLogLine.text = ""
            overlayHint.visibility = View.GONE
            if (::overlayCancelButton.isInitialized) overlayCancelButton.visibility = View.GONE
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
            if (renderInProgress) requestCancelRender() else hideRenderOverlay()
            return
        }
        if (activeTab == "export") {
            navigateTo(if (isBatchExportMode) "home" else "editor")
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
        addQuickTool(R.drawable.ic_code, "Editor") { showSelectDraftSheet(forExport = false) }
        addQuickTool(R.drawable.ic_upload, "Impor") { showNewProjectSheet(importAfterCreate = true) }
        addQuickTool(R.drawable.ic_clapperboard, "Ekspor") { showExportModeSheet() }
        content.addView(toolStrip)
        content.addView(space(10))

        content.addView(wideTile(R.drawable.ic_sliders, "Pengaturan Studio", "Codec, hardware EGL & info engine") {
            navigateTo("settings")
        }, LinearLayout.LayoutParams(-1, dp(60)))
        content.addView(space(18))

        content.addView(sectionTitle("Lisensi Studio", "PAKET & HARGA"))
        content.addView(space(8))
        loadedHomePlans = LicenseManager.getCachedPlans(this)
        val licCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = ripple(bordered(cardColor, 16, strokeColor), 16)
            isClickable = true
            isFocusable = true
            setOnClickListener { showLicensePlansSheet() }
        }
        val licTop = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
        homeLicenseStatusPill = label("BELUM AKTIF", 9, warn, true).apply {
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = bordered(fieldColor, 8, strokeColor)
            letterSpacing = 0.05f
        }
        licTop.addView(homeLicenseStatusPill)
        licTop.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        licTop.addView(label("Lihat Paket  ›", 11, accentEnd, true))
        licCard.addView(licTop)
        licCard.addView(space(8))
        homeLicenseBanner = label("", 13, textPrimary, true)
        licCard.addView(homeLicenseBanner)
        licCard.addView(space(3))
        homeLicensePriceHint = label("", 11, textSecondary, false)
        licCard.addView(homeLicensePriceHint)
        content.addView(licCard, LinearLayout.LayoutParams(-1, -2))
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

    private fun updateUndoRedoButtons() {
        if (::undoButton.isInitialized) {
            undoButton.isEnabled = undoStack.isNotEmpty()
            undoButton.alpha = if (undoStack.isNotEmpty()) 1f else 0.38f
        }
        if (::redoButton.isInitialized) {
            redoButton.isEnabled = redoStack.isNotEmpty()
            redoButton.alpha = if (redoStack.isNotEmpty()) 1f else 0.38f
        }
    }

    private fun applySettingsSnapshot(snapshot: MotionProjectSettings) {
        val prevBgMode = selectedBackgroundMode
        val prevBgColor = selectedBackgroundColor
        projectSettings = snapshot
        selectedResolution = snapshot.resolution
        selectedRatio = snapshot.aspectRatio
        selectedBackgroundMode = snapshot.backgroundMode
        selectedBackgroundColor = snapshot.backgroundColor
        selectedVideoSpeed = speedChoiceFor(snapshot.playbackSpeed)

        if (::speedInput.isInitialized) speedInput.clearFocus()
        if (::backgroundHexInput.isInitialized) backgroundHexInput.clearFocus()
        if (::customWidth.isInitialized) customWidth.clearFocus()
        if (::customHeight.isInitialized) customHeight.clearFocus()
        if (::ratioNumerator.isInitialized) ratioNumerator.clearFocus()
        if (::ratioDenominator.isInitialized) ratioDenominator.clearFocus()

        syncSharedProjectControls()
        updateCustomRows()
        updateBackgroundControls()
        updateTimelineDuration()
        updatePreviewViewport()
        updateExportProjectSummary()
        if (prevBgMode != selectedBackgroundMode || prevBgColor != selectedBackgroundColor) {
            refreshPreview(currentPreviewPositionMs(), previewIsPlaying)
        } else {
            applyProjectSettingsToPreview(currentPreviewPositionMs() / 1000.0)
        }
        prefs.edit().putString("project_settings", snapshot.toJson().toString()).apply()
        saveCurrentDraft(refreshUi = false)
        scheduleFilmstripThumbnails(250L)
    }

    private fun openEditorBottomSheet(title: String, subtitle: String, sheetBody: LinearLayout, isCodeSheet: Boolean = false) {
        activeEditorSheet?.dismiss()
        val snapshotBefore = projectSettings
        var committed = false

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
        val header = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
        val sheetPlayBtn = android.widget.ImageButton(this).apply {
            setImageResource(if (previewIsPlaying) R.drawable.ic_pause else R.drawable.ic_play)
            imageTintList = ColorStateList.valueOf(textPrimary)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = ripple(bordered(fieldColor, 10, strokeColor), 10)
            contentDescription = "Putar atau jeda preview"
            setOnClickListener {
                if (previewIsPlaying) pausePreview() else playPreview()
            }
        }
        activeSheetPlayPauseButton = sheetPlayBtn
        header.addView(sheetPlayBtn, LinearLayout.LayoutParams(dp(40), dp(34)))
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
        val commitChanges = {
            if (!committed) {
                committed = true
                if (projectSettings != snapshotBefore) {
                    undoStack.addLast(snapshotBefore)
                    if (undoStack.size > 30) undoStack.removeFirst()
                    redoStack.clear()
                    updateUndoRedoButtons()
                    saveCurrentDraft(refreshUi = true)
                }
            }
        }
        activeSheetMarkCommitted = commitChanges
        val rightBtn = if (isCodeSheet) {
            compactPillButton("✕").apply {
                textSize = 13f
                setTextColor(textSecondary)
                contentDescription = "Tutup panel kode"
                setOnClickListener { dialog.dismiss() }
            }
        } else {
            smallTextButton("✓").apply {
                textSize = 14f
                contentDescription = "Simpan perubahan"
                setOnClickListener {
                    commitChanges()
                    dialog.dismiss()
                }
            }
        }
        header.addView(rightBtn, LinearLayout.LayoutParams(dp(40), dp(34)))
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
            if (activeSheetPlayPauseButton == sheetPlayBtn) activeSheetPlayPauseButton = null
            if (activeEditorSheet == dialog) {
                activeEditorSheet = null
                activeSheetMarkCommitted = null
            }
            if (!isCodeSheet && !committed && projectSettings != snapshotBefore) {
                applySettingsSnapshot(snapshotBefore)
            }
        }
        activeEditorSheet = dialog
        dialog.show()
    }

    private fun isProjectNameTaken(name: String, excludeDraftId: String = ""): Boolean {
        val target = name.trim()
        if (target.isEmpty()) return false
        val drafts = readDrafts()
        for (i in 0 until drafts.length()) {
            val item = drafts.optJSONObject(i) ?: continue
            if (excludeDraftId.isNotEmpty() && item.optString("id") == excludeDraftId) continue
            if (item.optString("name", "").trim().equals(target, ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    private fun suggestUniqueProjectName(base: String = "Proyek Motion"): String {
        if (!isProjectNameTaken(base)) return base
        var idx = 2
        while (isProjectNameTaken("$base $idx")) idx++
        return "$base $idx"
    }

    private data class BatchHtmlItem(
        val name: String,
        val html: String,
        val settings: MotionProjectSettings?,
        val issues: List<String>,
        var selected: Boolean
    )

    private fun showExportModeSheet() {
        val dialog = Dialog(this, android.R.style.Theme_Translucent_NoTitleBar)
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(110, 2, 4, 10))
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
        val header = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(spaceWidth(40))
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        titleCol.addView(label("Pilih Mode Ekspor", 15, textPrimary, true).apply { gravity = Gravity.CENTER })
        titleCol.addView(space(2))
        titleCol.addView(label("Ekspor satu proyek atau antrean banyak HTML dari ZIP", 10, textSecondary, false).apply { gravity = Gravity.CENTER })
        header.addView(titleCol)
        val closeBtn = compactPillButton("✕").apply {
            textSize = 13f
            setTextColor(textSecondary)
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(closeBtn, LinearLayout.LayoutParams(dp(40), dp(34)))
        sheet.addView(header)
        sheet.addView(space(14))

        sheet.addView(wideTile(R.drawable.ic_folder_open, "Ekspor Draft Proyek", "Pilih salah satu draft tersimpan lalu atur ekspornya") {
            dialog.dismiss()
            showSelectDraftSheet(forExport = true)
        }, LinearLayout.LayoutParams(-1, dp(68)))
        sheet.addView(space(10))
        sheet.addView(wideTile(R.drawable.ic_film, "Ekspor Masal (.ZIP)", "Render banyak file HTML di dalam 1 arsip ZIP secara bergantian") {
            dialog.dismiss()
            pickBatchZipFile()
        }, LinearLayout.LayoutParams(-1, dp(68)))

        root.addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        dialog.setContentView(root)
        dialog.show()
    }

    private fun pickBatchZipFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, 4105)
    }

    private fun handleBatchZipSelected(uri: Uri) {
        val zipName = queryDisplayName(uri) ?: "arsip.zip"
        val items = mutableListOf<BatchHtmlItem>()
        try {
            contentResolver.openInputStream(uri)?.use { rawIn ->
                java.util.zip.ZipInputStream(java.io.BufferedInputStream(rawIn)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name ?: ""
                        val cleanName = name.substringAfterLast('/')
                        val isHtml = (cleanName.endsWith(".html", true) || cleanName.endsWith(".htm", true))
                        if (!entry.isDirectory && !name.contains("__MACOSX") && !cleanName.startsWith(".") && isHtml) {
                            val baos = java.io.ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            var totalRead = 0
                            while (true) {
                                val read = zis.read(buf)
                                if (read <= 0) break
                                totalRead += read
                                if (totalRead > 2_000_000) break
                                baos.write(buf, 0, read)
                            }
                            if (totalRead in 1..2_000_000) {
                                val html = baos.toString("UTF-8")
                                val parsedSettings = projectSettingsFromHtml(html)
                                val issues = validateMotionHtml(html)
                                items.add(
                                    BatchHtmlItem(
                                        name = cleanName,
                                        html = html,
                                        settings = parsedSettings,
                                        issues = issues,
                                        selected = issues.isEmpty()
                                    )
                                )
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
        } catch (t: Throwable) {
            toast("Gagal membaca ZIP: " + (t.message ?: "format tidak didukung"))
            return
        }

        if (items.isEmpty()) {
            showAppDialog(
                title = "ZIP Tidak Berisi HTML",
                message = "Tidak ditemukan file .html yang valid di dalam arsip $zipName.",
                positiveText = "Pilih ZIP Lain",
                negativeText = "Tutup",
                iconRes = R.drawable.ic_film
            ) { pickBatchZipFile() }
            return
        }

        items.sortBy { it.name.lowercase() }
        currentBatchZipName = zipName
        currentBatchItems = items
        isBatchExportMode = true
        syncExportModeUi()
        navigateTo("export")
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun syncExportModeUi() {
        if (::exportHeaderTitle.isInitialized) {
            exportHeaderTitle.text = if (isBatchExportMode) "Export Masal (.ZIP)" else "Export Settings"
        }
        if (::exportSingleSummaryCard.isInitialized) {
            exportSingleSummaryCard.visibility = if (isBatchExportMode) View.GONE else View.VISIBLE
        }
        if (::exportResolutionCard.isInitialized) {
            exportResolutionCard.visibility = View.VISIBLE
        }
        if (isBatchExportMode && selectedResolution == "Custom") {
            selectedResolution = "1080p"
        }
        if (lastResolutionGroupBatchMode != isBatchExportMode) {
            rebuildResolutionChoiceGroup(isBatchExportMode)
        } else {
            setChoice("resolution", selectedResolution)
        }
        updateCustomRows()
        if (isBatchExportMode && ::customSizeRow.isInitialized) {
            customSizeRow.visibility = View.GONE
        }
        if (::exportBatchCard.isInitialized) {
            exportBatchCard.visibility = if (isBatchExportMode) View.VISIBLE else View.GONE
        }
        if (isBatchExportMode) {
            renderExportBatchList()
        } else {
            selectedRenderEngine = "Auto"
            if (!renderInProgress) restoreRenderButtonState()
        }
        syncExportCapabilityControls()
    }

    private fun buildBatchItemRow(item: BatchHtmlItem, onToggle: () -> Unit): LinearLayout {
        val hasIssues = item.issues.isNotEmpty()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = ripple(
                bordered(if (item.selected) accentDim else fieldColor, 12, if (item.selected) accentLine else strokeColor),
                12
            )
            isClickable = true
            setOnClickListener {
                item.selected = !item.selected
                onToggle()
            }
        }
        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        info.addView(label(item.name, 12, textPrimary, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        val meta = item.settings?.let {
            "${selectedResolution} · ${it.aspectRatio} · ${it.durationSeconds}s · ${it.backgroundMode}"
        } ?: "Metadata default ($selectedResolution · 16:9 · 8s)"
        val subTxt = if (hasIssues) "⚠ ${item.issues.first()}" else meta
        info.addView(space(2))
        info.addView(label(subTxt, 10, if (hasIssues) warn else textSecondary, false).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(spaceWidth(8))
        val pill = label(if (item.selected) "SIAP" else "SKIP", 9, if (item.selected) Color.WHITE else textSecondary, true).apply {
            setPadding(dp(9), dp(4), dp(9), dp(4))
            background = rounded(if (item.selected) accent else cardColor, 8)
        }
        row.addView(pill)
        return row
    }

    private fun renderExportBatchList() {
        if (!::exportBatchListContainer.isInitialized) return
        exportBatchListContainer.removeAllViews()
        val previewLimit = 3
        val previewItems = currentBatchItems.take(previewLimit)
        previewItems.forEachIndexed { idx, item ->
            val row = buildBatchItemRow(item) { renderExportBatchList() }
            exportBatchListContainer.addView(row, LinearLayout.LayoutParams(-1, -2))
            if (idx < previewItems.lastIndex) exportBatchListContainer.addView(space(6))
        }
        val selectedCount = currentBatchItems.count { it.selected }
        if (::exportBatchSummaryLabel.isInitialized) {
            exportBatchSummaryLabel.text = "$currentBatchZipName · $selectedCount/${currentBatchItems.size} file siap"
        }
        if (::exportBatchExpandBtn.isInitialized) {
            exportBatchExpandBtn.visibility = if (currentBatchItems.isNotEmpty()) View.VISIBLE else View.GONE
            exportBatchExpandBtn.text = if (currentBatchItems.size > previewLimit) {
                "Lihat semua ${currentBatchItems.size} file & atur antrean  ›"
            } else {
                "Atur antrean di overlay ($selectedCount/${currentBatchItems.size} siap)  ›"
            }
        }
        if (!renderInProgress) restoreRenderButtonState()
        syncExportCapabilityControls()
    }

    private fun showBatchQueueSheet() {
        if (currentBatchItems.isEmpty()) return
        val dialog = Dialog(this, android.R.style.Theme_Translucent_NoTitleBar)
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(170, 2, 4, 10))
            setOnClickListener { dialog.dismiss() }
        }
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(20))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadii = floatArrayOf(
                    dp(24).toFloat(), dp(24).toFloat(),
                    dp(24).toFloat(), dp(24).toFloat(),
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
                bottomMargin = dp(12)
            }
        )
        val header = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(label("Antrean HTML (.ZIP)", 16, textPrimary, true))
        val sheetSub = label("", 11, accentEnd, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        }
        titleCol.addView(space(2))
        titleCol.addView(sheetSub)
        header.addView(titleCol, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(spaceWidth(8))
        val closeBtn = smallTextButton("✕").apply { setOnClickListener { dialog.dismiss() } }
        header.addView(closeBtn, LinearLayout.LayoutParams(dp(36), dp(36)))
        sheet.addView(header)
        sheet.addView(space(10))

        val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun refreshSheet() {
            listCol.removeAllViews()
            val selectedCount = currentBatchItems.count { it.selected }
            sheetSub.text = "$currentBatchZipName · $selectedCount/${currentBatchItems.size} file siap"
            currentBatchItems.forEachIndexed { idx, item ->
                val row = buildBatchItemRow(item) {
                    refreshSheet()
                    renderExportBatchList()
                }
                listCol.addView(row, LinearLayout.LayoutParams(-1, -2))
                if (idx < currentBatchItems.lastIndex) listCol.addView(space(6))
            }
        }

        val quickRow = horizontal()
        val selectAllBtn = smallTextButton("Pilih Semua").apply {
            setOnClickListener {
                currentBatchItems.forEach { it.selected = true }
                refreshSheet()
                renderExportBatchList()
            }
        }
        val clearAllBtn = smallTextButton("Kosongkan").apply {
            setOnClickListener {
                currentBatchItems.forEach { it.selected = false }
                refreshSheet()
                renderExportBatchList()
            }
        }
        quickRow.addView(selectAllBtn, LinearLayout.LayoutParams(0, dp(36), 1f))
        quickRow.addView(spaceWidth(8))
        quickRow.addView(clearAllBtn, LinearLayout.LayoutParams(0, dp(36), 1f))
        sheet.addView(quickRow)
        sheet.addView(space(10))

        refreshSheet()
        val maxScrollHeight = (resources.displayMetrics.heightPixels * 0.52f).toInt().coerceAtLeast(dp(220))
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            addView(listCol, FrameLayout.LayoutParams(-1, -2))
        }
        sheet.addView(scroll, LinearLayout.LayoutParams(-1, maxScrollHeight))
        sheet.addView(space(12))
        val doneBtn = button("Selesai", true).apply { setOnClickListener { dialog.dismiss() } }
        sheet.addView(doneBtn, LinearLayout.LayoutParams(-1, dp(46)))

        root.addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        dialog.setContentView(root)
        dialog.window?.setLayout(-1, -1)
        dialog.show()
    }

    private fun showBatchMixedFormatSheet(
        selectedQueue: List<BatchHtmlItem>,
        transparentCount: Int,
        solidCount: Int,
        fps: Int
    ) {
        val activeCodec = getCodec()
        val subtitle = when (selectedFormat) {
            "MOV" -> "$transparentCount file Transparan & $solidCount file Solid terdeteksi. File Solid memakai MOV ($activeCodec), sedangkan file Transparan otomatis memakai MOV (ProRes 4444 Alpha)."
            "WebM" -> "$transparentCount file Transparan & $solidCount file Solid terdeteksi. Semua file dapat diekspor ke WebM (VP9), atau alihkan file Transparan ke MOV (ProRes 4444 Alpha)."
            else -> "$transparentCount file Transparan & $solidCount file Solid terdeteksi. File Solid memakai MP4 ($activeCodec), sedangkan file Transparan perlu format alpha:"
        }

        val dialog = Dialog(this, android.R.style.Theme_Translucent_NoTitleBar)
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(170, 2, 4, 10))
            setOnClickListener { dialog.dismiss() }
        }
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(22))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadii = floatArrayOf(
                    dp(24).toFloat(), dp(24).toFloat(),
                    dp(24).toFloat(), dp(24).toFloat(),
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
            }
        )
        val header = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
        val iconBox = FrameLayout(this).apply {
            background = bordered(accentDim, 11, accentLine)
        }
        iconBox.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_film)
            imageTintList = ColorStateList.valueOf(accentEnd)
        }, FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER))
        header.addView(iconBox, LinearLayout.LayoutParams(dp(38), dp(38)))
        header.addView(spaceWidth(12))
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(label("Antrean Campuran ($selectedFormat)", 16, textPrimary, true))
        titleCol.addView(space(2))
        titleCol.addView(label("$solidCount Solid · $transparentCount Transparan", 10, accentEnd, true))
        header.addView(titleCol, LinearLayout.LayoutParams(0, -2, 1f))
        sheet.addView(header)
        sheet.addView(space(10))
        sheet.addView(label(subtitle, 12, textSecondary, false).apply {
            setLineSpacing(dp(3).toFloat(), 1.0f)
        })
        sheet.addView(space(14))

        fun addFormatOptionCard(
            title: String,
            badge: String,
            desc: String,
            highlighted: Boolean,
            solidFmt: String,
            transparentFmt: String
        ) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(13), dp(14), dp(13))
                background = ripple(
                    bordered(
                        if (highlighted) accentDim else fieldColor,
                        14,
                        if (highlighted) accentLine else strokeColor
                    ),
                    14
                )
                isClickable = true
                setOnClickListener {
                    dialog.dismiss()
                    startBatchRenderQueue(
                        selectedQueue, true, fps, selectedFormat, "Auto",
                        transparentFallbackFormat = transparentFmt,
                        solidOutputFormat = solidFmt
                    )
                }
            }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val top = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
            top.addView(label(title, 13, textPrimary, true).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, -2, 1f))
            top.addView(spaceWidth(8))
            top.addView(label(badge, 9, if (highlighted) Color.WHITE else accentEnd, true).apply {
                maxLines = 1
                setSingleLine(true)
                setPadding(dp(7), dp(2), dp(7), dp(2))
                background = rounded(if (highlighted) accent else accentDim, 6)
            })
            col.addView(top)
            col.addView(space(4))
            col.addView(label(desc, 11, textSecondary, false).apply {
                setLineSpacing(dp(2).toFloat(), 1.0f)
            })
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(spaceWidth(10))
            row.addView(label("›", 18, if (highlighted) accentEnd else textSecondary, true))
            sheet.addView(row, LinearLayout.LayoutParams(-1, -2))
        }

        when (selectedFormat) {
            "MOV" -> {
                addFormatOptionCard(
                    title = "Semua MOV ($activeCodec + ProRes)",
                    badge = "SERAGAM",
                    desc = "File solid pakai MOV $activeCodec, file transparan otomatis ProRes 4444 Alpha.",
                    highlighted = true,
                    solidFmt = "MOV",
                    transparentFmt = "MOV"
                )
                sheet.addView(space(10))
                addFormatOptionCard(
                    title = "Solid MOV ($activeCodec) · Transparan WebM",
                    badge = "HEMAT",
                    desc = "File solid memakai MOV ($activeCodec), file transparan dialihkan ke WebM (VP9 Alpha) agar lebih ringan.",
                    highlighted = false,
                    solidFmt = "MOV",
                    transparentFmt = "WebM"
                )
            }
            "WebM" -> {
                addFormatOptionCard(
                    title = "Semua WebM (VP9)",
                    badge = "SERAGAM",
                    desc = "Semua file solid dan transparan diekspor sebagai WebM (VP9).",
                    highlighted = true,
                    solidFmt = "WebM",
                    transparentFmt = "WebM"
                )
                sheet.addView(space(10))
                addFormatOptionCard(
                    title = "Solid WebM (VP9) · Transparan MOV",
                    badge = "STUDIO",
                    desc = "File solid tetap WebM (VP9), file transparan memakai MOV (ProRes 4444 Alpha).",
                    highlighted = false,
                    solidFmt = "WebM",
                    transparentFmt = "MOV"
                )
            }
            else -> {
                addFormatOptionCard(
                    title = "Solid MP4 ($activeCodec) · Transparan WebM",
                    badge = "RINGAN",
                    desc = "File solid memakai MP4 ($activeCodec) hardware, file transparan memakai WebM (VP9 Alpha).",
                    highlighted = true,
                    solidFmt = "MP4",
                    transparentFmt = "WebM"
                )
                sheet.addView(space(10))
                addFormatOptionCard(
                    title = "Solid MP4 ($activeCodec) · Transparan MOV",
                    badge = "STUDIO",
                    desc = "File solid memakai MP4 ($activeCodec) hardware, file transparan memakai MOV (ProRes 4444 Alpha).",
                    highlighted = false,
                    solidFmt = "MP4",
                    transparentFmt = "MOV"
                )
            }
        }
        sheet.addView(space(14))
        val cancelBtn = button("Batal", false).apply {
            setOnClickListener { dialog.dismiss() }
        }
        sheet.addView(cancelBtn, LinearLayout.LayoutParams(-1, dp(44)))

        root.addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        dialog.setContentView(root)
        dialog.window?.setLayout(-1, -1)
        dialog.show()
    }

    private fun triggerBatchRenderFromExportPage() {
        if (renderInProgress) return
        val selectedQueue = currentBatchItems.filter { it.selected }
        if (selectedQueue.isEmpty()) {
            toast("Pilih minimal 1 file HTML")
            return
        }
        if (!LicenseManager.isLicensed(this)) {
            showAppDialog(
                title = "Lisensi Diperlukan",
                message = "Ekspor masal memerlukan token lisensi aktif. Pilih paket via WhatsApp atau masukkan token di Pengaturan.",
                positiveText = "Input Token",
                negativeText = "Tutup",
                neutralText = "Lihat Paket",
                iconRes = R.drawable.ic_sparkles,
                onNeutral = { showLicensePlansSheet() }
            ) { navigateTo("settings") }
            return
        }
        val fps: Int
        try {
            resolveSize()
            fps = getFps()
            getBitrate()
        } catch (e: IllegalArgumentException) {
            toast(e.message ?: "Pengaturan ekspor tidak valid")
            return
        }
        val transparentCount = selectedQueue.count { (it.settings?.backgroundMode ?: "Transparent") == "Transparent" }
        val solidCount = selectedQueue.size - transparentCount
        if (transparentCount > 0 && solidCount > 0) {
            showBatchMixedFormatSheet(selectedQueue, transparentCount, solidCount, fps)
            return
        }
        startBatchRenderQueue(
            selectedQueue, true, fps, selectedFormat, "Auto",
            transparentFallbackFormat = selectedFormat,
            solidOutputFormat = selectedFormat
        )
    }

    private fun resolveSizeForSettings(cfg: MotionProjectSettings): Pair<Int, Int> {
        if (cfg.resolution == "Custom") {
            return cfg.customWidth.coerceIn(320, 7680).let { it - it % 2 } to
                cfg.customHeight.coerceIn(320, 7680).let { it - it % 2 }
        }
        val longEdge = when (cfg.resolution) {
            "720p" -> 1280
            "1080p" -> 1920
            "2K" -> 2560
            else -> 3840
        }
        val ratio = when (cfg.aspectRatio) {
            "9:16" -> 9.0 / 16.0
            "1:1" -> 1.0
            "4:5" -> 4.0 / 5.0
            "21:9" -> 21.0 / 9.0
            "Custom" -> cfg.customRatioNumerator.toDouble() / cfg.customRatioDenominator.coerceAtLeast(1).toDouble()
            else -> 16.0 / 9.0
        }
        val w: Int
        val h: Int
        if (ratio >= 1.0) {
            w = longEdge
            h = (longEdge / ratio).toInt()
        } else {
            h = longEdge
            w = (longEdge * ratio).toInt()
        }
        return (w - w % 2).coerceAtLeast(320) to (h - h % 2).coerceAtLeast(320)
    }

    private fun startBatchRenderQueue(
        queue: List<BatchHtmlItem>,
        followPerFileMetadata: Boolean,
        fps: Int,
        requestedFormat: String,
        engineMode: String,
        transparentFallbackFormat: String = "WebM",
        solidOutputFormat: String = requestedFormat
    ) {
        if (renderInProgress || queue.isEmpty()) return
        if (::filmstripGenerator.isInitialized) filmstripGenerator.cancel()
        val previewWasPlaying = previewIsPlaying
        val previewPositionMs = currentPreviewPositionMs()
        if (previewWasPlaying) pausePreview()

        renderCancelRequested = false
        lastProgressLogPercent = -1
        resetRenderLog()
        appendRenderLog("BATCH START: ${queue.size} files · followMetadata=$followPerFileMetadata · $fps FPS · $requestedFormat · engine=$engineMode")
        progress.progress = 0
        renderPercentLabel.text = "0%"
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setRendering(true, "Menyiapkan antrean ${queue.size} video…")

        val bitrate = try { getBitrate() } catch (_: Throwable) { 12_000_000 }
        val preset = getEncodePreset()
        val cpuThreads = getCpuThreads()
        val requestedCodec = getCodec()
        val baseUniformSettings = projectSettings

        thread(name = "danzku-batch-render") {
            var successCount = 0
            var failCount = 0
            var lastSavedDesc = ""
            val verifiedHwProfiles = mutableSetOf<String>()
            try {
                for ((idx, item) in queue.withIndex()) {
                    if (renderCancelRequested) throw RenderCancelledException()
                    val rawItemCfg = if (followPerFileMetadata) (item.settings ?: MotionProjectSettings()) else baseUniformSettings
                    val cfg = rawItemCfg.copy(
                        resolution = selectedResolution,
                        customWidth = baseUniformSettings.customWidth,
                        customHeight = baseUniformSettings.customHeight
                    )
                    val dims = resolveSizeForSettings(cfg)
                    val isTransparent = cfg.backgroundMode == "Transparent"
                    val outFmt = if (isTransparent) transparentFallbackFormat else solidOutputFormat
                    val codec = when {
                        isTransparent && outFmt == "MOV" -> "ProRes 4444"
                        isTransparent && outFmt == "WebM" -> "VP9"
                        else -> requestedCodec
                    }
                    val forceSw = if (isTransparent) true else (engineMode == "Software")
                    val forceHw = if (isTransparent) false else (engineMode == "Hardware")
                    val trimRange = cfg.effectiveTrimRange()
                    val trimDurSec = (trimRange.second - trimRange.first).coerceIn(0.5, 30.0)
                    val secInt = kotlin.math.ceil(trimDurSec).toInt().coerceIn(1, 30)

                    val savedSettings = projectSettings
                    val savedMode = selectedBackgroundMode
                    val savedColor = selectedBackgroundColor
                    val injectedHtml = try {
                        projectSettings = cfg
                        selectedBackgroundMode = cfg.backgroundMode
                        selectedBackgroundColor = cfg.backgroundColor
                        injectProjectSettingsIntoHtml(item.html)
                    } finally {
                        projectSettings = savedSettings
                        selectedBackgroundMode = savedMode
                        selectedBackgroundColor = savedColor
                    }

                    appendRenderLog("--- [${idx + 1}/${queue.size}] ${item.name} (${dims.first}×${dims.second}, ${trimDurSec}s, $outFmt/$codec) ---")
                    runOnUiThread {
                        if (::overlayTitle.isInitialized) overlayTitle.text = "Batch ${idx + 1}/${queue.size} · ${item.name}"
                        progress.progress = 0
                        renderPercentLabel.text = "0%"
                        status.text = "Memulai ${item.name}…"
                    }

                    try {
                        val result = VideoRenderer(this, preview).render(
                            html = injectedHtml,
                            width = dims.first,
                            height = dims.second,
                            seconds = secInt,
                            fps = fps,
                            codec = codec,
                            bitrate = bitrate,
                            outputFormat = outFmt,
                            playbackSpeed = cfg.playbackSpeed,
                            encodePreset = preset,
                            cpuThreads = cpuThreads,
                            forceSoftware = forceSw,
                            forceHardware = forceHw,
                            transparent = isTransparent,
                            startOffsetSeconds = trimRange.first,
                            durationSecondsOverride = trimDurSec,
                            skipHardwarePreflight = (engineMode == "Auto" && verifiedHwProfiles.contains("${dims.first}x${dims.second}:$codec")),
                            shouldCancel = { renderCancelRequested },
                            onLog = { line -> appendRenderLog(line) }
                        ) { percent, detail ->
                            runOnUiThread {
                                progress.progress = percent
                                renderPercentLabel.text = "$percent%"
                                status.text = "[${idx + 1}/${queue.size}] $detail"
                            }
                        }
                        if (result.hardwareAccelerated) {
                            verifiedHwProfiles.add("${dims.first}x${dims.second}:$codec")
                        }
                        val baseName = item.name.substringBeforeLast('.')
                        val saved = saveVideo(result.file, result.outputFormat, customBaseName = baseName)
                        val outputName = saved.second.substringAfterLast("/")
                        lastSavedDesc = saved.second
                        successCount++
                        appendRenderLog("OK [${idx + 1}/${queue.size}] tersimpan: ${saved.second}")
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
                        }
                    } catch (cancelled: RenderCancelledException) {
                        throw cancelled
                    } catch (itemErr: Throwable) {
                        failCount++
                        appendRenderLog("GAGAL [${idx + 1}/${queue.size}] ${item.name}: " + (itemErr.message ?: itemErr.javaClass.simpleName))
                    }
                }

                appendRenderLog("Total waktu proses: " + formatElapsedDuration((SystemClock.elapsedRealtime() - renderStartedAtMs).coerceAtLeast(0L)))
                runOnUiThread {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    val summaryMsg = if (failCount == 0) {
                        "Selesai · Batch $successCount/${queue.size} video tersimpan ($lastSavedDesc)"
                    } else {
                        "Selesai · Batch $successCount berhasil, $failCount gagal (cek log)"
                    }
                    setRendering(false, summaryMsg)
                    toast("Batch selesai: $successCount/${queue.size} video")
                    refreshPreview(previewPositionMs, previewWasPlaying)
                }
            } catch (t: Throwable) {
                runOnUiThread {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    if (t is RenderCancelledException || renderCancelRequested) {
                        appendRenderLog("CANCELLED: Batch dihentikan pada $successCount/${queue.size}")
                        renderInProgress = false
                        renderCancelRequested = false
                        progress.progress = 0
                        renderPercentLabel.text = "0%"
                        status.text = "Batch dibatalkan"
                        restoreRenderButtonState()
                        hideRenderOverlay()
                        toast("Batch dibatalkan ($successCount video tersimpan)")
                    } else {
                        appendRenderLog("BATCH ERROR: " + (t.message ?: t.javaClass.simpleName))
                        setRendering(false, "Batch gagal · " + (t.message ?: t.javaClass.simpleName))
                    }
                    refreshPreview(previewPositionMs, previewWasPlaying)
                }
            }
        }
    }

    private fun showSelectDraftSheet(forExport: Boolean) {
        val drafts = readDrafts()
        if (drafts.length() == 0) {
            if (forExport) {
                toast("Belum ada draft proyek untuk diekspor")
                showNewProjectSheet(importAfterCreate = false, customSubtitle = "Belum ada draft. Buat proyek baru terlebih dahulu.")
            } else {
                showNewProjectSheet(importAfterCreate = false, customSubtitle = "Belum ada draft tersimpan. Buat proyek pertamamu.")
            }
            return
        }

        val dialog = Dialog(this, android.R.style.Theme_Translucent_NoTitleBar)
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(170, 2, 4, 10))
            setOnClickListener { dialog.dismiss() }
        }
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(22))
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
                bottomMargin = dp(12)
            })
        sheet.addView(label(
            if (forExport) "Pilih Proyek untuk Diekspor" else "Pilih Draft Proyek",
            18, textPrimary, true
        ))
        sheet.addView(space(4))
        sheet.addView(label(
            if (forExport) "Ketuk salah satu draft di bawah untuk langsung masuk ke pengaturan ekspor."
            else "Ketuk draft untuk melanjutkan edit di Editor atau buat proyek baru.",
            11, textSecondary, false
        ))
        sheet.addView(space(12))

        val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (i in 0 until drafts.length()) {
            val d = drafts.optJSONObject(i) ?: continue
            val row = horizontal().apply {
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = ripple(bordered(fieldColor, 14, strokeColor), 14)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    dialog.dismiss()
                    openDraft(d, targetTab = if (forExport) "export" else "editor")
                }
            }
            row.addView(iconBox(if (forExport) R.drawable.ic_clapperboard else R.drawable.ic_code, 40, 18))
            val copy = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, dp(8), 0)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            copy.addView(label(d.optString("name", "Proyek Motion"), 13, textPrimary, true).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            val st = d.optJSONObject("settings")
            val ratio = st?.optString("aspectRatio", "16:9") ?: "16:9"
            val dur = st?.optInt("durationSeconds", 8) ?: 8
            copy.addView(space(3))
            copy.addView(label("$ratio · ${dur}s · " +
                android.text.format.DateFormat.format("dd MMM, HH:mm", d.optLong("updatedAt")).toString(),
                10, textSecondary, false))
            row.addView(copy)
            row.addView(iconView(R.drawable.ic_chevron_right, 18, textSecondary))
            listCol.addView(row)
            listCol.addView(space(8))
        }
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(listCol, FrameLayout.LayoutParams(-1, -2))
        }
        sheet.addView(scroll, LinearLayout.LayoutParams(-1, dp(250)))
        sheet.addView(space(8))
        if (!forExport) {
            sheet.addView(button("+ Buat Proyek Baru", true).apply {
                setOnClickListener {
                    dialog.dismiss()
                    showNewProjectSheet(importAfterCreate = false)
                }
            }, LinearLayout.LayoutParams(-1, dp(46)))
        }

        root.addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        dialog.setContentView(root)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        dialog.show()
    }

    private fun showNewProjectSheet(importAfterCreate: Boolean = false, customSubtitle: String? = null) {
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
        sheet.addView(label(
            if (importAfterCreate) "Impor HTML ke Proyek Baru" else "Buat Proyek Baru",
            19, textPrimary, true
        ))
        sheet.addView(space(4))
        sheet.addView(label(
            customSubtitle ?: if (importAfterCreate)
                "Beri nama proyek unik, lalu pilih file .html dari perangkat."
            else
                "Beri nama proyek unik, pilih rasio kanvas dan preset awal.",
            11, textSecondary, false
        ))
        sheet.addView(space(14))

        sheet.addView(label("Nama proyek (harus unik)", 11, textSecondary, true))
        sheet.addView(space(6))
        val nameInput = EditText(this).apply {
            hint = "Mis. Motion Promo 4K"
            setText(suggestUniqueProjectName("Proyek Motion"))
            setTextColor(textPrimary)
            setHintTextColor(textSecondary)
            textSize = 14f
            isSingleLine = true
            setPadding(dp(14), 0, dp(14), 0)
            background = fieldBg(14)
        }
        sheet.addView(nameInput, LinearLayout.LayoutParams(-1, dp(46)))
        val nameWarning = label("", 10, danger, true).apply {
            visibility = View.GONE
            setPadding(dp(2), dp(5), 0, 0)
        }
        sheet.addView(nameWarning)
        nameInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val txt = s?.toString()?.trim().orEmpty()
                if (txt.isEmpty()) {
                    nameWarning.text = "Nama proyek tidak boleh kosong."
                    nameWarning.visibility = View.VISIBLE
                } else if (isProjectNameTaken(txt)) {
                    nameWarning.text = "Nama '$txt' sudah dipakai. Gunakan nama lain."
                    nameWarning.visibility = View.VISIBLE
                } else {
                    nameWarning.visibility = View.GONE
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        sheet.addView(space(12))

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
        sheet.addView(space(12))

        sheet.addView(label("Preset render cepat", 11, textSecondary, true))
        sheet.addView(space(7))
        var chosenPreset = when (selectedResolution) {
            "720p" -> "Fast"
            "4K" -> "Quality"
            else -> "Balanced"
        }
        val presetRow = horizontal()
        val presetBtns = mutableMapOf<String, Button>()
        fun updateQuickPresetUi() {
            presetBtns.forEach { (pName, b) ->
                val active = pName == chosenPreset
                b.setTextColor(if (active) accentOn else textPrimary)
                b.background = chipBackground(active)
            }
        }
        listOf(
            "Fast" to "Fast · 720p",
            "Balanced" to "Balanced · 1080p",
            "Quality" to "Quality · 4K"
        ).forEach { (pKey, pLabel) ->
            val b = Button(this).apply {
                text = pLabel
                textSize = 11f
                isAllCaps = false
                setTypeface(typeface, Typeface.BOLD)
                minWidth = 0
                minimumHeight = dp(38)
                stateListAnimator = null
                setOnClickListener {
                    chosenPreset = pKey
                    updateQuickPresetUi()
                }
            }
            presetBtns[pKey] = b
            presetRow.addView(b, LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                if (presetRow.childCount > 0) marginStart = dp(6)
            })
        }
        updateQuickPresetUi()
        sheet.addView(presetRow)
        sheet.addView(space(18))

        fun commitNewProject(doImport: Boolean) {
            val entered = nameInput.text.toString().trim()
            if (entered.isEmpty()) {
                nameWarning.text = "Nama proyek tidak boleh kosong."
                nameWarning.visibility = View.VISIBLE
                toast("Isi nama proyek terlebih dahulu")
                return
            }
            if (isProjectNameTaken(entered)) {
                nameWarning.text = "Nama '$entered' sudah dipakai. Gunakan nama lain."
                nameWarning.visibility = View.VISIBLE
                toast("Nama proyek sudah ada, gunakan nama berbeda")
                return
            }
            if (currentDraftId.isNotBlank()) saveCurrentDraft(refreshUi = false)
            currentDraftId = "draft_" + System.currentTimeMillis()
            currentProjectName = entered
            if (::editorProjectTitleLabel.isInitialized) editorProjectTitleLabel.text = currentProjectName
            undoStack.clear()
            redoStack.clear()
            updateUndoRedoButtons()
            lastLoadedPreviewHtml = null
            if (::editor.isInitialized) editor.setText(if (doImport) "" else sampleHtml)
            prefs.edit().putString("html", if (doImport) "" else sampleHtml).apply()
            applyPreset(chosenPreset, showToast = false)
            selectedRatio = chosenRatio
            setChoice("ratio", chosenRatio)
            updateCustomRows()
            updatePreviewViewport()
            saveProjectSettings()
            saveCurrentDraft(refreshUi = true)
            if (!doImport) refreshPreview()
            dialog.dismiss()
            navigateTo("editor")
            if (doImport) importHtml()
        }

        val startBtn = button(if (importAfterCreate) "Pilih File .html  →" else "Mulai Edit  →", true).apply {
            textSize = 14f
            setOnClickListener { commitNewProject(doImport = importAfterCreate) }
        }
        sheet.addView(startBtn, LinearLayout.LayoutParams(-1, dp(48)))
        if (!importAfterCreate) {
            sheet.addView(space(8))
            val importBtn = button("Impor File .html ke Proyek", false).apply {
                setOnClickListener { commitNewProject(doImport = true) }
            }
            sheet.addView(importBtn, LinearLayout.LayoutParams(-1, dp(44)))
        }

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
        activeSheetPlayPauseButton?.setImageResource(iconRes)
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
            setOnClickListener { isBatchExportMode = false; syncExportModeUi(); navigateTo("export") }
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
        safeZoneOverlay = SafeZoneOverlayView(this)
        previewViewport.addView(safeZoneOverlay, FrameLayout.LayoutParams(-1, -1))
        previewStage.addView(
            previewViewport,
            FrameLayout.LayoutParams(dp(320), dp(180), Gravity.CENTER)
        )
        val previewFloatingHud = horizontal().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = bordered(Color.argb(175, 14, 17, 24), 14, strokeColor)
        }
        previewZoomButton = compactPillButton("1×").apply {
            contentDescription = "Zoom preview"
            setOnClickListener { cyclePreviewZoom() }
        }
        previewGuideButton = compactPillButton("Grid").apply {
            contentDescription = "Garis bantu komposisi"
            setOnClickListener { cycleSafeZoneMode() }
        }
        previewFloatingHud.addView(previewZoomButton, LinearLayout.LayoutParams(-2, dp(28)))
        previewFloatingHud.addView(spaceWidth(4))
        previewFloatingHud.addView(previewGuideButton, LinearLayout.LayoutParams(-2, dp(28)))
        previewStage.addView(
            previewFloatingHud,
            FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
                topMargin = dp(4)
                rightMargin = dp(4)
            }
        )
        previewStage.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if ((right - left) != (oldRight - oldLeft) || (bottom - top) != (oldBottom - oldTop)) {
                updatePreviewViewport()
            }
        }
        var panLastX = 0f
        var panLastY = 0f
        previewStage.setOnTouchListener { _, ev ->
            if (previewZoomScale <= 1f) return@setOnTouchListener false
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    panLastX = ev.rawX
                    panLastY = ev.rawY
                    true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - panLastX
                    val dy = ev.rawY - panLastY
                    panLastX = ev.rawX
                    panLastY = ev.rawY
                    val maxX = (previewViewport.width * (previewZoomScale - 1f)) * 0.5f
                    val maxY = (previewViewport.height * (previewZoomScale - 1f)) * 0.5f
                    previewPanX = (previewPanX + dx).coerceIn(-maxX, maxX)
                    previewPanY = (previewPanY + dy).coerceIn(-maxY, maxY)
                    applyPreviewZoomTransform()
                    true
                }
                else -> false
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
        undoButton = smallTextButton("↶").apply {
            textSize = 15f
            contentDescription = "Undo perubahan"
            setOnClickListener {
                if (undoStack.isNotEmpty()) {
                    redoStack.addLast(projectSettings)
                    val prev = undoStack.removeLast()
                    applySettingsSnapshot(prev)
                    updateUndoRedoButtons()
                }
            }
        }
        transportRow.addView(undoButton, LinearLayout.LayoutParams(dp(38), dp(34)))
        transportRow.addView(spaceWidth(6))
        redoButton = smallTextButton("↷").apply {
            textSize = 15f
            contentDescription = "Redo perubahan"
            setOnClickListener {
                if (redoStack.isNotEmpty()) {
                    undoStack.addLast(projectSettings)
                    val next = redoStack.removeLast()
                    applySettingsSnapshot(next)
                    updateUndoRedoButtons()
                }
            }
        }
        transportRow.addView(redoButton, LinearLayout.LayoutParams(dp(38), dp(34)))
        updateUndoRedoButtons()

        transportRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val stepBackBtn = compactPillButton("-1F").apply {
            contentDescription = "Mundur 1 frame"
            setOnClickListener { stepPreviewFrame(-1) }
        }
        transportRow.addView(stepBackBtn, LinearLayout.LayoutParams(dp(42), dp(34)))
        transportRow.addView(spaceWidth(8))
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
        transportRow.addView(previewPlayPauseButton, LinearLayout.LayoutParams(dp(42), dp(38)))
        transportRow.addView(spaceWidth(8))
        val stepFwdBtn = compactPillButton("+1F").apply {
            contentDescription = "Maju 1 frame"
            setOnClickListener { stepPreviewFrame(1) }
        }
        transportRow.addView(stepFwdBtn, LinearLayout.LayoutParams(dp(42), dp(34)))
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

        // Sheet 2: Background + Modern HSV Color Picker (Live Preview without reload!)
        val bgSheetBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        solidColorSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun syncBgSectionVisibility() {
            solidColorSection.visibility = if (selectedBackgroundMode == "Solid") View.VISIBLE else View.GONE
        }

        addChoiceGroup(
            bgSheetBody, "backgroundMode",
            listOf("Transparent", "Solid", "Green Screen"),
            selectedBackgroundMode
        ) { mode ->
            selectedBackgroundMode = mode
            if (mode == "Green Screen") {
                if (selectedBackgroundColor != "#00FF00") {
                    lastSolidColor = selectedBackgroundColor
                }
                selectedBackgroundColor = "#00FF00"
                backgroundHexInput.setText(selectedBackgroundColor)
                backgroundColorPreview.background = rounded(parseProjectColor(selectedBackgroundColor), 10)
                if (::bgHsvPicker.isInitialized) bgHsvPicker.setHexColor(selectedBackgroundColor)
            } else if (mode == "Solid" && selectedBackgroundColor == "#00FF00") {
                selectedBackgroundColor = lastSolidColor
                backgroundHexInput.setText(selectedBackgroundColor)
                backgroundColorPreview.background = rounded(parseProjectColor(selectedBackgroundColor), 10)
                if (::bgHsvPicker.isInitialized) bgHsvPicker.setHexColor(selectedBackgroundColor)
            }
            syncBgSectionVisibility()
            updateBackgroundControls()
            updatePreviewViewport()
            saveProjectSettings()
            applyProjectSettingsToPreview(currentPreviewPositionMs() / 1000.0)
        }
        bgSheetBody.addView(space(10))
        bgHsvPicker = HsvColorPickerView(this).apply {
            setHexColor(selectedBackgroundColor)
            onColorChanged = { hex ->
                if (!syncingProjectControls) {
                    selectedBackgroundColor = hex
                    lastSolidColor = hex
                    if (selectedBackgroundMode != "Solid") {
                        selectedBackgroundMode = "Solid"
                        setChoice("backgroundMode", "Solid")
                        syncBgSectionVisibility()
                        updateBackgroundControls()
                    }
                    backgroundHexInput.setText(hex)
                    backgroundColorPreview.background = rounded(parseProjectColor(hex), 10)
                    saveProjectSettings()
                    applyProjectSettingsToPreview(currentPreviewPositionMs() / 1000.0)
                }
            }
        }
        solidColorSection.addView(bgHsvPicker, LinearLayout.LayoutParams(-1, dp(148)))
        solidColorSection.addView(space(10))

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
                lastSolidColor = color
                backgroundHexInput.setText(color)
                backgroundColorPreview.background = rounded(parseProjectColor(color), 10)
                bgHsvPicker.setHexColor(color)
                saveProjectSettings()
                applyProjectSettingsToPreview(currentPreviewPositionMs() / 1000.0)
            }
        }
        backgroundRow.addView(spaceWidth(6))
        backgroundRow.addView(applyColor)
        solidColorSection.addView(backgroundRow)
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
                    lastSolidColor = hex
                    backgroundHexInput.setText(hex)
                    backgroundColorPreview.background = rounded(parseProjectColor(hex), 10)
                    bgHsvPicker.setHexColor(hex)
                    saveProjectSettings()
                    applyProjectSettingsToPreview(currentPreviewPositionMs() / 1000.0)
                }
            }
            swatches.addView(swatch, LinearLayout.LayoutParams(0, dp(28), 1f).apply {
                if (swatches.childCount > 0) marginStart = dp(6)
            })
        }
        solidColorSection.addView(space(8))
        solidColorSection.addView(swatches)
        syncBgSectionVisibility()
        bgSheetBody.addView(solidColorSection)
        backgroundHexInput.addTextChangedListener(projectSettingsWatcher {
            if (!syncingProjectControls) {
                normalizeHexColor(backgroundHexInput.text.toString())?.let { color ->
                    selectedBackgroundColor = color
                    lastSolidColor = color
                    backgroundColorPreview.background = rounded(parseProjectColor(color), 10)
                    bgHsvPicker.setHexColor(color)
                    saveProjectSettings()
                }
            }
        })

        // Sheet 3: Duration + Modern Speed Slider
        val timeSheetBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val durationHeader = horizontal()
        durationHeader.addView(label("Durasi proyek", 11, textSecondary, true), LinearLayout.LayoutParams(0, -2, 1f))
        durationValueLabel = label(projectSettings.durationSeconds.toString() + " detik", 12, accentEnd, true)
        durationHeader.addView(durationValueLabel)
        timeSheetBody.addView(durationHeader)
        timeSheetBody.addView(space(4))
        durationSeek = ModernSliderView(this).apply {
            max = 29
            progress = projectSettings.durationSeconds - 1
            onProgressChanged = { progress, fromUser ->
                if (fromUser) {
                    val seconds = progress + 1
                    durationValueLabel.text = seconds.toString() + " detik"
                    saveProjectSettings()
                    updateTimelineDuration()
                }
            }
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
        timeSheetBody.addView(space(4))

        customSpeedRow = horizontal().apply { visibility = View.GONE }
        speedInput = decimalField("0.25–4.0", projectSettings.playbackSpeed.toString())
        customSpeedRow.addView(speedInput, LinearLayout.LayoutParams(-1, dp(42)))
        timeSheetBody.addView(customSpeedRow)

        speedSeek = ModernSliderView(this).apply {
            max = 75
            progress = ((projectSettings.playbackSpeed - 0.25) / 0.05).toInt().coerceIn(0, 75)
            onProgressChanged = { value, fromUser ->
                if (fromUser) {
                    val spd = (0.25 + value * 0.05).coerceIn(0.25, 4.0)
                    val spdStr = String.format(java.util.Locale.US, "%.2f", spd)
                    speedValueLabel.text = spdStr + "×"
                    selectedVideoSpeed = "Custom"
                    speedInput.setText(spdStr)
                    saveProjectSettings()
                }
            }
        }
        timeSheetBody.addView(speedSeek)
        val speedTicks = horizontal()
        speedTicks.addView(label("0.25×", 10, textSecondary, false), LinearLayout.LayoutParams(0, -2, 1f))
        speedTicks.addView(label("1.0×", 10, textSecondary, false).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, -2, 1f))
        speedTicks.addView(label("4.0×", 10, textSecondary, false).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(0, -2, 1f))
        timeSheetBody.addView(speedTicks)

        // Sheet 4: Dedicated CapCut-style Frame-Drag Trim Sheet
        val initRange = projectSettings.effectiveTrimRange()
        trimStartSecState = initRange.first
        trimEndSecState = initRange.second
        val trimSheetBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val trimReadoutRow = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
        trimReadoutRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        trimCurrentTimeLabel = label("0:00.0", 12, textSecondary, true)
        trimReadoutRow.addView(trimCurrentTimeLabel)
        trimReadoutRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        trimTotalLabel = label("Total ${formatSecTenths(initRange.second - initRange.first)}", 12, textSecondary, true)
        trimReadoutRow.addView(trimTotalLabel)
        trimSheetBody.addView(trimReadoutRow)
        trimSheetBody.addView(space(6))

        trimTimelineView = TrimTimelineView(this).apply {
            totalSeconds = projectSettings.durationSeconds
            startSecond = initRange.first.toFloat()
            endSecond = initRange.second.toFloat()
            playheadSeconds = currentPreviewPositionMs() / 1000f
            onTrimChanged = { s, e, edge ->
                trimStartSecState = kotlin.math.round(s * 10.0) / 10.0
                trimEndSecState = kotlin.math.round(e * 10.0) / 10.0
                val targetMs = kotlin.math.round((if (edge < 0) s else e) * 1000.0).toInt()
                pausePreviewAt(targetMs)
                saveProjectSettings()
            }
            onPlayheadScrub = { sec ->
                pausePreviewAt((sec * 1000).toInt())
            }
        }
        trimSheetBody.addView(trimTimelineView, LinearLayout.LayoutParams(-1, dp(64)))
        trimSheetBody.addView(space(10))

        val trimFooterRow = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
        trimSelectionBadge = label(
            String.format(java.util.Locale.US, "HASIL SELEKSI · %.1fs – %.1fs", initRange.first, initRange.second),
            10, textPrimary, true
        ).apply {
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = bordered(fieldColor, 16, strokeColor)
        }
        trimFooterRow.addView(trimSelectionBadge)
        trimFooterRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val trimResetBtn = compactPillButton("↺ Reset").apply {
            setOnClickListener {
                val dur = getDurationSeconds()
                trimStartSecState = 0.0
                trimEndSecState = dur.toDouble()
                trimTimelineView.totalSeconds = dur
                trimTimelineView.startSecond = 0f
                trimTimelineView.endSecond = dur.toFloat()
                pausePreviewAt(0)
                saveProjectSettings()
            }
        }
        trimFooterRow.addView(trimResetBtn, LinearLayout.LayoutParams(-2, dp(32)))
        trimSheetBody.addView(trimFooterRow)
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
        val exportCodeRow = horizontal()
        val copySyncedBtn = smallTextButton("Salin tersinkron").apply {
            setOnClickListener { copySyncedHtml() }
        }
        val saveHtmlBtn = smallTextButton("Simpan .html").apply {
            setOnClickListener { exportSyncedHtml() }
        }
        exportCodeRow.addView(copySyncedBtn, LinearLayout.LayoutParams(0, dp(38), 1f))
        exportCodeRow.addView(spaceWidth(8))
        exportCodeRow.addView(saveHtmlBtn, LinearLayout.LayoutParams(0, dp(38), 1f))
        editorPanel.addView(space(8))
        editorPanel.addView(exportCodeRow)

        val editorActions = horizontal()
        val update = button("Terapkan ke preview", true)
        update.setOnClickListener {
            syncProjectSettingsFromEditorIfChanged(editor.text.toString(), force = true)
            activeSheetMarkCommitted?.invoke()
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
            syncProjectSettingsFromEditorIfChanged(editor.text.toString(), force = false)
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
            setPadding(dp(4), dp(8), dp(4), dp(10))
            setBackgroundColor(Color.rgb(14, 17, 24))
            weightSum = 5f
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
        addEditorTool(R.drawable.ic_film, "Trim") {
            openEditorBottomSheet("Trim Rentang", "Geser batas awal & akhir", trimSheetBody)
        }
        addEditorTool(R.drawable.ic_code, "Kode") {
            openEditorBottomSheet("Source HTML", "", codeSheetBody, isCodeSheet = true)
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
        intro.addView(label("PROMPT MASTER AI", 10, accentEnd, true))
        intro.addView(space(7))
        intro.addView(label("Salin prompt, tempel ke AI.", 20, textPrimary, true))
        intro.addView(space(6))
        intro.addView(label(
            "AI akan menanyakan form singkat (konsep, durasi, resolusi, rasio, dan latar) sebelum membuat file HTML siap render di DanzKu Motion Studio.",
            11, textSecondary, false
        ))
        intro.addView(space(14))
        val copyTopBtn = button("Salin Prompt AI", true).apply {
            textSize = 14f
            setOnClickListener { copyPromptToClipboard() }
        }
        intro.addView(copyTopBtn, LinearLayout.LayoutParams(-1, dp(48)))
        content.addView(intro)
        content.addView(space(12))

        val outputCard = card()
        outputCard.addView(cardHeader(R.drawable.ic_code, "Isi prompt master", "SIAP TEMPEL"))
        outputCard.addView(space(10))
        promptOutputInput = EditText(this).apply {
            setTextColor(textPrimary)
            setHintTextColor(textSecondary)
            textSize = 11f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 14
            maxLines = 28
            setPadding(dp(13), dp(13), dp(13), dp(13))
            background = fieldBg(14)
            setHorizontallyScrolling(false)
        }
        outputCard.addView(promptOutputInput, LinearLayout.LayoutParams(-1, dp(380)))
        content.addView(outputCard)
        content.addView(space(14))

        refreshPromptOutput()
        return page.first
    }

    private fun refreshPromptOutput() {
        if (!::promptOutputInput.isInitialized) return
        promptOutputInput.setText(buildResponsivePrompt(selectedPromptTemplate, ""))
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
        toast("Prompt AI berhasil disalin")
    }

    private fun buildExportPage(): ScrollView {
        val page = pageScroll()
        val content = page.second
        val exportHeader = horizontal().apply { setPadding(0, dp(2), 0, dp(4)) }
        val backEditorBtn = smallTextButton("←")
        backEditorBtn.contentDescription = "Kembali"
        backEditorBtn.setOnClickListener { navigateTo(if (isBatchExportMode) "home" else "editor") }
        exportHeader.addView(backEditorBtn, LinearLayout.LayoutParams(dp(40), dp(36)))
        exportHeader.addView(spaceWidth(10))
        exportHeaderTitle = label("Export Settings", 19, textPrimary, true)
        exportHeader.addView(exportHeaderTitle, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(exportHeader)
        content.addView(space(12))

        exportSingleSummaryCard = card().apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(22, 29, 44), Color.rgb(18, 22, 31))
            ).apply {
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.rgb(45, 62, 95))
            }
        }
        exportSingleSummaryCard.addView(cardHeader(R.drawable.ic_film, "Kanvas aktif", "HUD MONITOR"))
        exportSingleSummaryCard.addView(space(6))
        exportProjectSummary = label("", 12, accent, true).apply {
            typeface = Typeface.MONOSPACE
        }
        exportSingleSummaryCard.addView(exportProjectSummary)
        updateExportProjectSummary()
        content.addView(exportSingleSummaryCard)

        exportBatchCard = card().apply {
            visibility = View.GONE
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(22, 29, 44), Color.rgb(18, 22, 31))
            ).apply {
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.rgb(45, 62, 95))
            }
        }
        val batchTop = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
        batchTop.addView(cardHeader(R.drawable.ic_film, "Antrean HTML (.ZIP)", ""), LinearLayout.LayoutParams(0, -2, 1f))
        batchTop.addView(spaceWidth(8))
        val repickZipBtn = compactPillButton("Ganti ZIP").apply {
            setOnClickListener { pickBatchZipFile() }
        }
        batchTop.addView(repickZipBtn, LinearLayout.LayoutParams(-2, dp(30)))
        exportBatchCard.addView(batchTop)
        exportBatchCard.addView(space(8))
        exportBatchSummaryLabel = label("", 11, accentEnd, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        }
        exportBatchCard.addView(exportBatchSummaryLabel)
        exportBatchCard.addView(space(2))
        exportBatchCard.addView(label("Rasio, durasi & latar mengikuti tiap file HTML", 10, textSecondary, false).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        exportBatchCard.addView(space(10))
        exportBatchListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        exportBatchCard.addView(exportBatchListContainer, LinearLayout.LayoutParams(-1, -2))
        exportBatchCard.addView(space(8))
        exportBatchExpandBtn = smallTextButton("Lihat semua & atur antrean  ›").apply {
            visibility = View.GONE
            setOnClickListener { showBatchQueueSheet() }
        }
        exportBatchCard.addView(exportBatchExpandBtn, LinearLayout.LayoutParams(-1, dp(38)))
        content.addView(exportBatchCard)
        content.addView(space(11))

        exportResolutionCard = card()
        exportResolutionCard.addView(cardHeader(R.drawable.ic_sliders, "Resolusi output", "UKURAN PIXEL"))
        exportResolutionCard.addView(space(10))
        exportResolutionGroupHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        exportResolutionCard.addView(exportResolutionGroupHost, LinearLayout.LayoutParams(-1, -2))
        rebuildResolutionChoiceGroup(isBatchExportMode)
        customSizeRow = horizontal().apply { visibility = View.GONE }
        customWidth = numberField("Lebar px", projectSettings.customWidth.toString())
        customHeight = numberField("Tinggi px", projectSettings.customHeight.toString())
        customSizeRow.addView(customWidth, LinearLayout.LayoutParams(0, dp(42), 1f))
        customSizeRow.addView(spaceWidth(8))
        customSizeRow.addView(customHeight, LinearLayout.LayoutParams(0, dp(42), 1f))
        exportResolutionCard.addView(space(7))
        exportResolutionCard.addView(customSizeRow)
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
        content.addView(exportResolutionCard)
        content.addView(space(10))

        val formatCard = card()
        formatCard.addView(cardHeader(R.drawable.ic_film, "Format output", "CONTAINER"))
        formatCard.addView(space(10))
        addChoiceGroup(formatCard, "format", listOf("MP4", "MOV", "WebM"), selectedFormat) {
            selectedFormat = it
            syncExportCapabilityControls()
            refreshPresetSelection()
        }
        formatCard.addView(space(12))
        formatCard.addView(label("Video codec", 11, textSecondary, true))
        formatCard.addView(space(6))
        exportCodecGroupHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        formatCard.addView(exportCodecGroupHost, LinearLayout.LayoutParams(-1, -2))
        formatCard.addView(space(6))
        exportFormatNoticeLabel = label("", 10, accentEnd, false).apply { visibility = View.GONE }
        formatCard.addView(exportFormatNoticeLabel)
        content.addView(formatCard)
        content.addView(space(10))

        val qualityCard = card()
        qualityCard.addView(cardHeader(R.drawable.ic_gauge, "Kualitas encoding", "FPS & BITRATE"))
        qualityCard.addView(space(12))

        val fpsHeader = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
        fpsHeader.addView(label("Frame rate", 11, textSecondary, true), LinearLayout.LayoutParams(0, -2, 1f))
        fpsValueBadge = label("$selectedFpsValue FPS", 11, accentEnd, true).apply {
            typeface = Typeface.MONOSPACE
            setPadding(dp(9), dp(3), dp(9), dp(3))
            background = bordered(accentDim, 8, accentLine)
        }
        fpsHeader.addView(fpsValueBadge)
        qualityCard.addView(fpsHeader)
        qualityCard.addView(space(4))
        fpsSlider = ModernSliderView(this).apply {
            max = 59
            progress = (selectedFpsValue - 1).coerceIn(0, 59)
            onProgressChanged = { p, fromUser ->
                selectedFpsValue = (p + 1).coerceIn(1, 60)
                fpsValueBadge.text = "$selectedFpsValue FPS"
                if (fromUser) refreshPresetSelection()
            }
        }
        qualityCard.addView(fpsSlider, LinearLayout.LayoutParams(-1, dp(38)))
        val fpsScaleRow = horizontal()
        fpsScaleRow.addView(label("1 FPS", 9, textSecondary, false), LinearLayout.LayoutParams(0, -2, 1f))
        fpsScaleRow.addView(label("60 FPS", 9, textSecondary, false))
        qualityCard.addView(fpsScaleRow)
        qualityCard.addView(space(14))

        val bitrateHeader = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
        bitrateHeader.addView(label("Video bitrate", 11, textSecondary, true), LinearLayout.LayoutParams(0, -2, 1f))
        bitrateValueBadge = label("$selectedBitrateMbps Mbps", 11, accentEnd, true).apply {
            typeface = Typeface.MONOSPACE
            setPadding(dp(9), dp(3), dp(9), dp(3))
            background = bordered(accentDim, 8, accentLine)
        }
        bitrateHeader.addView(bitrateValueBadge)
        qualityCard.addView(bitrateHeader)
        qualityCard.addView(space(4))
        bitrateSlider = ModernSliderView(this).apply {
            max = 99
            progress = (selectedBitrateMbps - 1).coerceIn(0, 99)
            onProgressChanged = { p, fromUser ->
                selectedBitrateMbps = (p + 1).coerceIn(1, 100)
                bitrateValueBadge.text = "$selectedBitrateMbps Mbps"
                if (fromUser) refreshPresetSelection()
            }
        }
        qualityCard.addView(bitrateSlider, LinearLayout.LayoutParams(-1, dp(38)))
        val bitrateScaleRow = horizontal()
        bitrateScaleRow.addView(label("1 Mbps", 9, textSecondary, false), LinearLayout.LayoutParams(0, -2, 1f))
        bitrateScaleRow.addView(label("100 Mbps", 9, textSecondary, false))
        qualityCard.addView(bitrateScaleRow)
        content.addView(qualityCard)
        content.addView(space(10))

        val engineCard = card()
        engineCard.addView(cardHeader(R.drawable.ic_zap, "Optimasi CPU & Fallback", "AUTO HARDWARE"))
        engineCard.addView(space(8))
        exportEngineNoticeLabel = label("", 10, accentEnd, false).apply {
            setLineSpacing(dp(2).toFloat(), 1.0f)
        }
        engineCard.addView(exportEngineNoticeLabel)
        syncExportCapabilityControls()
        engineCard.addView(space(12))
        engineCard.addView(label("Kecepatan encoder software", 11, textSecondary, true))
        engineCard.addView(space(6))
        addChoiceGroup(engineCard, "renderSpeed", listOf("Fast", "Balanced", "Quality"), selectedRenderSpeed) {
            selectedRenderSpeed = it
            refreshPresetSelection()
        }
        engineCard.addView(space(5))
        engineCard.addView(label(
            "Fast: ultrafast · Balanced: veryfast · Quality: medium",
            10, textSecondary, false
        ))
        engineCard.addView(space(12))
        engineCard.addView(label("CPU threads · software", 11, textSecondary, true))
        engineCard.addView(space(6))
        addChoiceGroup(engineCard, "cpuThreads", listOf("Auto", "4", "6", "Max"), selectedCpuThreads) { value ->
            selectedCpuThreads = value
            prefs.edit().putString("cpu_threads", value).apply()
        }
        engineCard.addView(space(5))
        engineCard.addView(label(
            Runtime.getRuntime().availableProcessors().toString() +
                " logical cores terdeteksi. Max memakai semua thread yang dilaporkan sistem.",
            10, textSecondary, false
        ))
        content.addView(engineCard)
        content.addView(space(12))

        renderButton = button("Render video di HP", true).apply {
            textSize = 15f
            setOnClickListener {
                if (isBatchExportMode) triggerBatchRenderFromExportPage() else renderLocal()
            }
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

        // Status & Debug Log moved exclusively to full-screen Render Overlay
        content.addView(space(14))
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
        val trimRange = projectSettings.effectiveTrimRange()
        val dur = getDurationSeconds()
        val durText = if (trimRange.first > 0.0 || trimRange.second < dur.toDouble()) {
            String.format(java.util.Locale.US, "%.1fs (%.1f–%.1fs)", trimRange.second - trimRange.first, trimRange.first, trimRange.second)
        } else "$dur detik"
        exportProjectSummary.text =
            "$selectedResolution ($ratioLabel) · $sizeText · $durText · $speedLabel · $selectedBackgroundMode"
        syncExportCapabilityControls()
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
        content.addView(pageHeader("Pengaturan", "Aktivasi lisensi, info engine, dan aplikasi."))
        content.addView(space(14))

        val licenseCard = card()
        licenseCard.addView(cardHeader(R.drawable.ic_sparkles, "Aktivasi Lisensi", "TOKEN PERANGKAT"))
        licenseCard.addView(space(10))
        settingsLicenseBadge = label("", 11, accentEnd, true).apply {
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = bordered(fieldColor, 10, strokeColor)
        }
        licenseCard.addView(settingsLicenseBadge, LinearLayout.LayoutParams(-1, -2))
        licenseCard.addView(space(10))

        settingsLicenseInput = EditText(this).apply {
            hint = "Masukkan token (mis. DZK-XXXX-XXXX-XXXX)"
            setText(LicenseManager.currentState(this@MainActivity).licenseKey)
            setTextColor(textPrimary)
            setHintTextColor(textSecondary)
            textSize = 13f
            isSingleLine = true
            typeface = Typeface.MONOSPACE
            setPadding(dp(12), 0, dp(12), 0)
            background = fieldBg(12)
        }
        licenseCard.addView(settingsLicenseInput, LinearLayout.LayoutParams(-1, dp(44)))
        licenseCard.addView(space(10))

        val licActions = horizontal()
        val activateBtn = button("Aktifkan Token", true).apply {
            setOnClickListener {
                val token = settingsLicenseInput.text.toString().trim()
                if (token.isEmpty()) {
                    toast("Masukkan kode token terlebih dahulu")
                    return@setOnClickListener
                }
                isEnabled = false
                text = "Memeriksa…"
                LicenseManager.activateToken(this@MainActivity, token) { ok, msg ->
                    isEnabled = true
                    text = "Aktifkan Token"
                    refreshLicenseUi()
                    toast(msg)
                }
            }
        }
        val checkBtn = button("Cek Status", false).apply {
            setOnClickListener {
                isEnabled = false
                LicenseManager.verifySavedToken(this@MainActivity) { _, msg ->
                    isEnabled = true
                    refreshLicenseUi()
                    toast(msg)
                }
            }
        }
        licActions.addView(activateBtn, LinearLayout.LayoutParams(0, dp(44), 1.2f))
        licActions.addView(spaceWidth(8))
        licActions.addView(checkBtn, LinearLayout.LayoutParams(0, dp(44), 0.8f))
        licenseCard.addView(licActions)
        licenseCard.addView(space(10))

        val devId = LicenseManager.getDeviceId(this)
        val sha1 = LicenseManager.getAppSha1(this).ifEmpty { "-" }
        infoRow(licenseCard, "Device ID", devId)
        infoRow(licenseCard, "APK SHA-1", sha1)
        val copyShaBtn = smallTextButton("Salin Device ID & SHA-1")
        copyShaBtn.setOnClickListener {
            val clip = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            clip.setPrimaryClip(ClipData.newPlainText("DanzKu Device Info", "Device ID: $devId\nSHA-1: $sha1"))
            toast("Device ID & SHA-1 disalin")
        }
        licenseCard.addView(space(8))
        licenseCard.addView(copyShaBtn, LinearLayout.LayoutParams(-1, dp(36)))
        content.addView(licenseCard)
        content.addView(space(10))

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
        infoRow(app, "Versi", "0.11.18")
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

    private fun refreshLicenseUi() {
        val state = LicenseManager.currentState(this)
        val text = if (state.active) {
            val expLabel = if (state.expiresAt.equals("LIFETIME", true)) "Selamanya" else state.expiresAt.take(10)
            "Lisensi Aktif · ${state.plan.uppercase()} · Berlaku s/d $expLabel"
        } else {
            "Belum aktif · Pilih paket di Beranda atau masukkan token di Pengaturan"
        }
        if (::settingsLicenseBadge.isInitialized) {
            settingsLicenseBadge.text = text
            settingsLicenseBadge.setTextColor(if (state.active) accentEnd else warn)
        }
        val plansToShow = if (loadedHomePlans.isNotEmpty()) loadedHomePlans else LicenseManager.getCachedPlans(this)
        if (::homeLicenseStatusPill.isInitialized) {
            homeLicenseStatusPill.text = if (state.active) "AKTIF · ${state.plan.uppercase()}" else "BELUM AKTIF"
            homeLicenseStatusPill.setTextColor(if (state.active) Color.WHITE else warn)
            homeLicenseStatusPill.background = if (state.active) rounded(accent, 8) else bordered(fieldColor, 8, strokeColor)
        }
        if (::homeLicenseBanner.isInitialized) {
            if (state.active) {
                val expLabel = if (state.expiresAt.equals("LIFETIME", true)) "Selamanya" else state.expiresAt.take(10)
                homeLicenseBanner.text = "Lisensi aktif · Berlaku s/d $expLabel"
                homeLicenseBanner.setTextColor(accentEnd)
            } else {
                homeLicenseBanner.text = "Buka ekspor 4K & alpha tanpa batas"
                homeLicenseBanner.setTextColor(textPrimary)
            }
        }
        if (::homeLicensePriceHint.isInitialized) {
            val minPlan = plansToShow.minByOrNull { it.priceIdr }
            homeLicensePriceHint.text = when {
                state.active -> "Ketuk untuk melihat detail paket aktif atau perpanjang lisensi"
                minPlan != null -> "Mulai ${minPlan.priceFormatted} (${minPlan.title}) · Ketuk untuk lihat semua paket"
                else -> "Ketuk untuk cek info paket atau masukkan token di Pengaturan"
            }
        }
        activeLicenseSheetContainer?.let { container ->
            renderLicenseSheetCards(container, plansToShow)
        }
    }

    private fun refreshHomePlans() {
        LicenseManager.fetchPlans(this) { _, plans ->
            loadedHomePlans = plans
            refreshLicenseUi()
        }
    }

    private fun showLicensePlansSheet() {
        val dialog = Dialog(this, android.R.style.Theme_Translucent_NoTitleBar)
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(110, 2, 4, 10))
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
        titleCol.addView(label("Paket Lisensi Studio", 15, textPrimary, true).apply { gravity = Gravity.CENTER })
        titleCol.addView(space(2))
        titleCol.addView(label("Pilih paket lalu pesan via WhatsApp", 10, textSecondary, false).apply { gravity = Gravity.CENTER })
        header.addView(titleCol)
        val closeBtn = smallTextButton("✕").apply {
            textSize = 13f
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(closeBtn, LinearLayout.LayoutParams(dp(40), dp(34)))
        sheet.addView(header)
        sheet.addView(space(12))

        val state = LicenseManager.currentState(this)
        val statusBox = label(
            if (state.active) {
                val expLabel = if (state.expiresAt.equals("LIFETIME", true)) "Selamanya" else state.expiresAt.take(10)
                "✓ Lisensi aktif (${state.plan.uppercase()}) · Berlaku s/d $expLabel"
            } else {
                "Belum ada lisensi aktif · Setelah bayar, masukkan token di Pengaturan"
            },
            11,
            if (state.active) accentEnd else textSecondary,
            true
        ).apply {
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = bordered(if (state.active) accentDim else fieldColor, 12, if (state.active) accentLine else strokeColor)
        }
        sheet.addView(statusBox, LinearLayout.LayoutParams(-1, -2))
        sheet.addView(space(12))

        val listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        activeLicenseSheetContainer = listContainer
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(listContainer, FrameLayout.LayoutParams(-1, -2))
        }
        val maxHeight = (resources.displayMetrics.heightPixels * 0.52f).toInt()
        sheet.addView(scroll, LinearLayout.LayoutParams(-1, maxHeight))
        sheet.addView(space(12))

        val plans = if (loadedHomePlans.isNotEmpty()) loadedHomePlans else LicenseManager.getCachedPlans(this)
        renderLicenseSheetCards(listContainer, plans)
        refreshHomePlans()

        val goSettings = button("Sudah punya token? Aktivasi di Pengaturan", false).apply {
            setOnClickListener {
                dialog.dismiss()
                navigateTo("settings")
            }
        }
        sheet.addView(goSettings, LinearLayout.LayoutParams(-1, dp(46)))
        root.addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        dialog.setContentView(root)
        dialog.setOnDismissListener { activeLicenseSheetContainer = null }
        dialog.show()
    }

    private fun renderLicenseSheetCards(container: LinearLayout, plans: List<LicensePlan>) {
        container.removeAllViews()
        val state = LicenseManager.currentState(this)
        if (plans.isEmpty()) {
            val emptyBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(14), dp(14), dp(14))
                background = bordered(cardColor, 14, strokeColor)
            }
            emptyBox.addView(label("Pembelian paket sedang ditutup sementara oleh admin.", 12, textSecondary, false))
            container.addView(emptyBox, LinearLayout.LayoutParams(-1, -2))
            return
        }

        plans.forEachIndexed { idx, plan ->
            val isCurrentActive = state.active && state.plan.equals(plan.code, ignoreCase = true)
            val badgeCol = when (plan.code.lowercase()) {
                "monthly" -> accent
                "lifetime" -> warn
                else -> accentEnd
            }
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(13), dp(14), dp(13))
                background = ripple(bordered(if (isCurrentActive) accentDim else cardColor, 16, if (isCurrentActive) accentEnd else strokeColor), 16)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (isCurrentActive && plan.code.equals("lifetime", ignoreCase = true)) {
                        toast("Paket Sekali Bayar kamu sudah aktif selamanya")
                    } else {
                        openWhatsAppPurchase(plan.title, "${plan.durationLabel} (${plan.priceFormatted})")
                    }
                }
            }

            val topRow = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
            topRow.addView(label(plan.badgeText, 9, if (isCurrentActive) accentEnd else badgeCol, true).apply {
                letterSpacing = 0.06f
            })
            if (isCurrentActive) {
                topRow.addView(spaceWidth(8))
                topRow.addView(label("PAKET AKTIF", 9, Color.WHITE, true).apply {
                    setPadding(dp(7), dp(2), dp(7), dp(2))
                    background = rounded(accent, 8)
                })
            }
            topRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            topRow.addView(label(plan.priceFormatted, 15, if (isCurrentActive) accentEnd else textPrimary, true))
            tile.addView(topRow)
            tile.addView(space(5))

            val midRow = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
            midRow.addView(label("${plan.title} · ${plan.durationLabel}", 13, textPrimary, true), LinearLayout.LayoutParams(0, -2, 1f))
            val actionText = if (isCurrentActive) {
                if (plan.code.equals("lifetime", ignoreCase = true)) "✓ Aktif" else "Perpanjang  ›"
            } else {
                "Beli via WA  ›"
            }
            midRow.addView(label(actionText, 11, accentEnd, true))
            tile.addView(midRow)
            if (plan.description.isNotBlank()) {
                tile.addView(space(4))
                tile.addView(label(plan.description, 11, textSecondary, false))
            }
            container.addView(tile, LinearLayout.LayoutParams(-1, -2))
            if (idx < plans.lastIndex) container.addView(space(9))
        }
    }

    private fun showAppDialog(
        title: String,
        message: String,
        positiveText: String = "OK",
        negativeText: String? = "Batal",
        neutralText: String? = null,
        isDanger: Boolean = false,
        iconRes: Int = R.drawable.ic_sparkles,
        onNeutral: (() -> Unit)? = null,
        onPositive: (() -> Unit)? = null
    ) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = bordered(cardColor, 20, strokeColor)
        }
        val header = horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
        val iconBox = FrameLayout(this).apply {
            background = bordered(if (isDanger) Color.rgb(62, 22, 32) else accentDim, 11, if (isDanger) Color.rgb(176, 68, 92) else accentLine)
        }
        val icon = ImageView(this).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(if (isDanger) danger else accentEnd)
        }
        iconBox.addView(icon, FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER))
        header.addView(iconBox, LinearLayout.LayoutParams(dp(36), dp(36)))
        header.addView(spaceWidth(12))
        header.addView(label(title, 16, textPrimary, true), LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(header)
        root.addView(space(12))
        root.addView(label(message, 13, textSecondary, false).apply {
            setLineSpacing(dp(3).toFloat(), 1.0f)
        })
        root.addView(space(18))

        val stackVertically = !neutralText.isNullOrBlank() ||
            positiveText.length > 14 || (negativeText?.length ?: 0) > 14
        val posBtn = Button(this).apply {
            text = positiveText
            isAllCaps = false
            textSize = 12.5f
            maxLines = 1
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(16), 0, dp(16), 0)
            background = ripple(rounded(if (isDanger) danger else accent, 12), 12)
            setOnClickListener {
                dialog.dismiss()
                onPositive?.invoke()
            }
        }
        if (stackVertically) {
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(posBtn, LinearLayout.LayoutParams(-1, dp(44)))
            if (!neutralText.isNullOrBlank()) {
                col.addView(space(8))
                val neutralBtn = button(neutralText, false).apply {
                    textSize = 12.5f
                    maxLines = 1
                    setOnClickListener {
                        dialog.dismiss()
                        onNeutral?.invoke()
                    }
                }
                col.addView(neutralBtn, LinearLayout.LayoutParams(-1, dp(44)))
            }
            if (!negativeText.isNullOrBlank()) {
                col.addView(space(8))
                val negBtn = button(negativeText, false).apply {
                    textSize = 12.5f
                    maxLines = 1
                    setOnClickListener { dialog.dismiss() }
                }
                col.addView(negBtn, LinearLayout.LayoutParams(-1, dp(42)))
            }
            root.addView(col, LinearLayout.LayoutParams(-1, -2))
        } else {
            val actions = horizontal().apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
            if (!negativeText.isNullOrBlank()) {
                val negBtn = button(negativeText, false).apply {
                    textSize = 12f
                    maxLines = 1
                    setPadding(dp(16), 0, dp(16), 0)
                    setOnClickListener { dialog.dismiss() }
                }
                actions.addView(negBtn, LinearLayout.LayoutParams(-2, dp(42)))
                actions.addView(spaceWidth(8))
            }
            actions.addView(posBtn, LinearLayout.LayoutParams(-2, dp(42)))
            root.addView(actions, LinearLayout.LayoutParams(-1, -2))
        }

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(0.58f)
            val width = (resources.displayMetrics.widthPixels * 0.88f).toInt().coerceAtMost(dp(420))
            setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    private fun requestCancelRender() {
        if (!renderInProgress || renderCancelRequested) return
        showAppDialog(
            title = "Batalkan render?",
            message = "Proses render yang sedang berjalan akan dihentikan dan file sementara akan dibersihkan.",
            positiveText = "Ya, Batalkan",
            negativeText = "Lanjutkan Render",
            isDanger = true,
            iconRes = R.drawable.ic_clapperboard
        ) {
            renderCancelRequested = true
            if (::overlayTitle.isInitialized) overlayTitle.text = "Membatalkan render…"
            if (::overlayDetail.isInitialized) overlayDetail.text = "Menghentikan encoder dan membersihkan cache…"
            if (::overlayCancelButton.isInitialized) {
                overlayCancelButton.isEnabled = false
                overlayCancelButton.text = "Membatalkan…"
            }
            try {
                com.arthenica.ffmpegkit.FFmpegKit.cancel()
            } catch (_: Throwable) { }
        }
    }

    private fun openWhatsAppPurchase(planTitle: String, planDetail: String) {
        val devId = LicenseManager.getDeviceId(this)
        val msg = "Halo Admin DanzKu, saya ingin membeli lisensi *$planTitle* ($planDetail) untuk DanzKu Motion Studio.\nDevice ID: $devId"
        val waUrl = "https://wa.me/${BuildConfig.WHATSAPP_ADMIN_NUMBER}?text=${Uri.encode(msg)}"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(waUrl)))
        } catch (_: Throwable) {
            toast("Tidak bisa membuka WhatsApp")
        }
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
        if (::previewViewport.isInitialized && ::preview.isInitialized) {
            if (selectedBackgroundMode == "Transparent") {
                previewViewport.background = CheckerboardDrawable(dp(10))
                preview.setBackgroundColor(Color.TRANSPARENT)
            } else {
                previewViewport.background = rounded(Color.rgb(10, 12, 18), 6)
                preview.setBackgroundColor(Color.rgb(10, 12, 18))
            }
        }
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
        if (key == "home") { refreshLicenseUi(); refreshHomePlans() }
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
        if (currentDraftId.isBlank()) return
        val htmlText = editor.text.toString()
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

    private fun openDraft(draft: org.json.JSONObject, targetTab: String = "editor") {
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
        if (targetTab == "export") {
            isBatchExportMode = false
            syncExportModeUi()
        }
        navigateTo(targetTab)
    }

    private fun deleteDraft(draftId: String) {
        showAppDialog(
            title = "Hapus draft?",
            message = "Draft proyek HTML ini akan dihapus dari daftar.",
            positiveText = "Hapus",
            negativeText = "Batal",
            isDanger = true,
            iconRes = R.drawable.ic_sparkles
        ) {
                val existing = readDrafts()
                val updated = org.json.JSONArray()
                for (i in 0 until existing.length()) {
                    val item = existing.optJSONObject(i) ?: continue
                    if (item.optString("id") != draftId) updated.put(item)
                }
                val editorPrefs = prefs.edit().putString("project_drafts", updated.toString())
                if (currentDraftId == draftId) {
                    currentDraftId = ""
                    currentProjectName = suggestUniqueProjectName("Proyek Motion")
                    if (::editorProjectTitleLabel.isInitialized) editorProjectTitleLabel.text = currentProjectName
                    undoStack.clear()
                    redoStack.clear()
                    updateUndoRedoButtons()
                    lastLoadedPreviewHtml = null
                    if (::editor.isInitialized) editor.setText("")
                    editorPrefs.remove("active_draft_id").remove("active_project_name").putString("html", "")
                }
                editorPrefs.apply()
            refreshHomeRecent()
            refreshProjects()
        }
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
                showAppDialog(
                    title = "Hapus riwayat?",
                    message = "Ini hanya menghapus daftar riwayat dari aplikasi. File video tidak dihapus.",
                    positiveText = "Hapus",
                    negativeText = "Batal",
                    isDanger = true,
                    iconRes = R.drawable.ic_sparkles
                ) {
                    prefs.edit().remove("render_history").apply()
                    refreshProjects()
                    refreshHomeRecent()
                }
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
        val trimRange = projectSettings.effectiveTrimRange()
        val trimStartMs = kotlin.math.round(trimRange.first * 1000.0).toInt()
        val trimEndMs = kotlin.math.round(trimRange.second * 1000.0).toInt()
        val durationMs = getDurationSeconds() * 1000
        var positionMs = durationMs * timeline.progress / timeline.max.coerceAtLeast(1)
        if (positionMs < trimStartMs || positionMs >= trimEndMs) positionMs = trimStartMs
        startPreviewPlayback(positionMs)
    }

    private fun startPreviewPlayback(positionMs: Int) {
        if (!::preview.isInitialized) return
        val durationMs = getDurationSeconds() * 1000
        previewStartPositionMs = positionMs.coerceIn(0, durationMs)
        previewStartRealtimeMs = SystemClock.elapsedRealtime()
        previewIsPlaying = true
        updatePlayPauseIcons(true)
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
        if (::trimTimelineView.isInitialized) trimTimelineView.playheadSeconds = safePosition / 1000f
        if (::trimCurrentTimeLabel.isInitialized) trimCurrentTimeLabel.text = formatSecTenths(safePosition / 1000.0)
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
            if (selectedBackgroundMode == "Transparent") {
                background = CheckerboardDrawable(dp(12))
            } else {
                setBackgroundColor(Color.rgb(10, 12, 18))
            }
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
        showAppDialog(
            title = "Hapus seluruh kode?",
            message = "Semua HTML, CSS, dan JavaScript di Editor akan dihapus. Tindakan ini tidak bisa dibatalkan.",
            positiveText = "Hapus kode",
            negativeText = "Batal",
            isDanger = true,
            iconRes = R.drawable.ic_sparkles
        ) {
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
                if (::filmstripGenerator.isInitialized) filmstripGenerator.cancel()
                if (::timelineFilmstrip.isInitialized) timelineFilmstrip.thumbnails = emptyList()
                if (::trimTimelineView.isInitialized) trimTimelineView.thumbnails = emptyList()
                toast("Semua kode berhasil dihapus")
        }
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
        if (::filmstripGenerator.isInitialized) filmstripGenerator.release()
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

    private fun setGroupOptionEnabled(key: String, option: String, enabled: Boolean) {
        val btn = groupButtons[key]?.firstOrNull { it.first == option }?.second ?: return
        btn.isEnabled = enabled
        btn.isClickable = enabled
        btn.alpha = if (enabled) 1f else 0.36f
    }

    private fun getExportQueueBgState(): Triple<Boolean, Boolean, Boolean> {
        if (!isBatchExportMode) {
            val trans = selectedBackgroundMode == "Transparent"
            return Triple(trans, !trans, false)
        }
        val selectedQueue = currentBatchItems.filter { it.selected }
        if (selectedQueue.isEmpty()) return Triple(false, false, false)
        val tCount = selectedQueue.count { (it.settings?.backgroundMode ?: "Transparent") == "Transparent" }
        val sCount = selectedQueue.size - tCount
        return Triple(tCount == selectedQueue.size, sCount == selectedQueue.size, tCount > 0 && sCount > 0)
    }

    private fun rebuildCodecChoiceGroup(options: List<String>) {
        if (!::exportCodecGroupHost.isInitialized) return
        lastCodecGroupOptions = options
        exportCodecGroupHost.removeAllViews()
        addChoiceGroup(exportCodecGroupHost, "codec", options, selectedCodec) {
            selectedCodec = it
            syncExportCapabilityControls()
            refreshPresetSelection()
        }
    }

    private fun syncExportCapabilityControls() {
        val (allTransparent, allSolid, isMixed) = getExportQueueBgState()

        if (groupButtons.containsKey("format")) {
            setGroupOptionEnabled("format", "MP4", !allTransparent)
            setGroupOptionEnabled("format", "MOV", true)
            setGroupOptionEnabled("format", "WebM", true)
            if (allTransparent && selectedFormat == "MP4") {
                selectedFormat = "WebM"
                setChoice("format", "WebM")
            }
        }

        val supportedCodecs = when {
            selectedFormat == "WebM" -> listOf("VP9")
            selectedFormat == "MOV" && allTransparent -> listOf("ProRes 4444")
            else -> listOf("H.264", "H.265")
        }
        if (selectedCodec !in supportedCodecs) {
            selectedCodec = supportedCodecs.first()
        }
        if (::exportCodecGroupHost.isInitialized) {
            if (lastCodecGroupOptions != supportedCodecs) {
                rebuildCodecChoiceGroup(supportedCodecs)
            } else {
                setChoice("codec", selectedCodec)
            }
        }

        if (::exportFormatNoticeLabel.isInitialized) {
            when {
                allTransparent -> {
                    exportFormatNoticeLabel.visibility = View.VISIBLE
                    exportFormatNoticeLabel.text = if (selectedFormat == "MOV") {
                        "Semua file berlatar Transparan: MOV otomatis memakai ProRes 4444 Alpha (MP4 dinonaktifkan)."
                    } else {
                        "Semua file berlatar Transparan: mendukung WebM (VP9 Alpha) & MOV (ProRes 4444). MP4 dinonaktifkan."
                    }
                }
                isMixed -> {
                    exportFormatNoticeLabel.visibility = View.VISIBLE
                    exportFormatNoticeLabel.text = when (selectedFormat) {
                        "MOV" -> "Antrean campuran (Solid + Transparan): item Solid memakai MOV ($selectedCodec), item Transparan otomatis ProRes 4444 Alpha."
                        "WebM" -> "Antrean campuran (Solid + Transparan): seluruh file ke WebM (VP9), atau alihkan Transparan ke MOV (ProRes 4444) saat render."
                        else -> "Antrean campuran (Solid + Transparan): item Solid memakai MP4 ($selectedCodec), item Transparan pilih WebM/MOV saat render."
                    }
                }
                selectedFormat == "WebM" -> {
                    exportFormatNoticeLabel.visibility = View.VISIBLE
                    exportFormatNoticeLabel.text = "Container WebM memakai codec VP9."
                }
                else -> {
                    exportFormatNoticeLabel.visibility = View.GONE
                }
            }
        }

        if (::exportEngineNoticeLabel.isInitialized) {
            exportEngineNoticeLabel.visibility = View.VISIBLE
            exportEngineNoticeLabel.text = if (isBatchExportMode) {
                "Otomatis memprioritaskan Hardware MediaCodec (H.264/H.265 Solid) dengan fallback CPU FFmpeg. File Transparan & WebM otomatis memakai CPU."
            } else if (allTransparent) {
                "Latar Transparan otomatis memakai CPU FFmpeg dengan pengaturan thread & kecepatan encoder di bawah."
            } else if (selectedFormat == "WebM") {
                "Format WebM otomatis memakai CPU FFmpeg (libvpx-vp9) dengan pengaturan di bawah."
            } else {
                "Otomatis memprioritaskan Hardware MediaCodec ($selectedFormat Solid), dan beralih ke CPU FFmpeg jika perangkat tidak mendukung."
            }
        }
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
        val values = when (name) {
            "Fast" -> Triple("720p", 8, "Fast" to "Max")
            "Balanced" -> Triple("1080p", 12, "Balanced" to "Auto")
            "Quality" -> Triple("4K", 35, "Quality" to "Max")
            else -> return false
        }
        return selectedResolution == values.first &&
            selectedRatio == "16:9" &&
            selectedFpsValue == 30 &&
            selectedBitrateMbps == values.second &&
            selectedRenderSpeed == values.third.first &&
            selectedCpuThreads == values.third.second &&
            selectedVideoSpeed == "1×" &&
            selectedFormat == "MP4" &&
            selectedCodec == "H.264"
    }

    private fun refreshPresetSelection() {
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

    private fun applyPreset(name: String, showToast: Boolean = true) {
        val preset = when (name) {
            "Fast" -> Triple("720p", 30, 8)
            "Quality" -> Triple("4K", 30, 35)
            else -> Triple("1080p", 30, 12)
        }
        selectedResolution = preset.first
        selectedRatio = "16:9"
        selectedFpsValue = preset.second.coerceIn(1, 60)
        selectedBitrateMbps = preset.third.coerceIn(1, 100)
        selectedRenderSpeed = when (name) {
            "Fast" -> "Fast"
            "Quality" -> "Quality"
            else -> "Balanced"
        }
        selectedVideoSpeed = "1×"
        selectedCpuThreads = if (name == "Balanced") "Auto" else "Max"
        selectedFormat = "MP4"
        selectedCodec = "H.264"
        setChoice("resolution", selectedResolution)
        setChoice("ratio", selectedRatio)
        setChoice("renderSpeed", selectedRenderSpeed)
        setChoice("cpuThreads", selectedCpuThreads)
        setChoice("videoSpeed", selectedVideoSpeed)
        setChoice("format", selectedFormat)
        if (::fpsSlider.isInitialized) {
            fpsSlider.progress = (selectedFpsValue - 1).coerceIn(0, 59)
            fpsValueBadge.text = "$selectedFpsValue FPS"
        }
        if (::bitrateSlider.isInitialized) {
            bitrateSlider.progress = (selectedBitrateMbps - 1).coerceIn(0, 99)
            bitrateValueBadge.text = "$selectedBitrateMbps Mbps"
        }
        speedInput.setText("1.0")
        syncExportCapabilityControls()
        updateCustomRows()
        updatePreviewViewport()
        saveProjectSettings()
        refreshPresetSelection()
        if (showToast) toast(name + " preset diterapkan")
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
            playbackSpeed = safeSpeed,
            trimStartSeconds = kotlin.math.round(trimStartSecState * 10.0) / 10.0,
            trimEndSeconds = run {
                val dur = (durationSeek.progress + 1).coerceIn(1, 30).toDouble()
                val endVal = (kotlin.math.round(trimEndSecState * 10.0) / 10.0).coerceIn(0.5, dur)
                if (endVal >= dur - 0.05) 0.0 else endVal
            }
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
            scheduleFilmstripThumbnails(420L)
            saveCurrentDraft(refreshUi = false)
            val previewPosition = positionBeforeUpdate.coerceIn(0, updated.durationSeconds * 1000)
            applyProjectSettingsToPreview(previewPosition / 1000.0)
        }
        updateEditorCanvasSummary()
    }

    private fun syncSharedProjectControls() {
        if (syncingProjectControls) return
        syncingProjectControls = true
        try {
            val seconds = projectSettings.durationSeconds
            if (::durationSeek.isInitialized) durationSeek.progress = seconds - 1
            if (::durationValueLabel.isInitialized) durationValueLabel.text = "$seconds detik"

            if (groupButtons.containsKey("resolution")) setChoice("resolution", selectedResolution)
            if (groupButtons.containsKey("ratio")) setChoice("ratio", selectedRatio)
            if (groupButtons.containsKey("backgroundMode")) setChoice("backgroundMode", selectedBackgroundMode)
            if (groupButtons.containsKey("videoSpeed")) setChoice("videoSpeed", selectedVideoSpeed)

            if (::speedInput.isInitialized && !speedInput.hasFocus() &&
                speedInput.text.toString() != projectSettings.playbackSpeed.toString()
            ) speedInput.setText(projectSettings.playbackSpeed.toString())
            if (::speedSeek.isInitialized && !speedSeek.isUserDragging) {
                speedSeek.progress = ((projectSettings.playbackSpeed - 0.25) / 0.05).toInt().coerceIn(0, 75)
            }
            if (::speedValueLabel.isInitialized) {
                speedValueLabel.text = String.format(java.util.Locale.US, "%.2f×", projectSettings.playbackSpeed)
            }
            if (::bgHsvPicker.isInitialized) bgHsvPicker.setHexColor(selectedBackgroundColor)
            if (ratioCardTiles.isNotEmpty()) refreshRatioCardTiles()

            if (::backgroundHexInput.isInitialized && !backgroundHexInput.hasFocus() &&
                backgroundHexInput.text.toString() != selectedBackgroundColor
            ) backgroundHexInput.setText(selectedBackgroundColor)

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
            val trimRange = projectSettings.effectiveTrimRange()
            trimStartSecState = trimRange.first
            trimEndSecState = trimRange.second
            if (::timelineFilmstrip.isInitialized) {
                timelineFilmstrip.trimStartFraction = (trimRange.first / seconds.coerceAtLeast(1)).toFloat()
                timelineFilmstrip.trimEndFraction = (trimRange.second / seconds.coerceAtLeast(1)).toFloat()
            }
            if (::trimTimelineView.isInitialized) {
                trimTimelineView.totalSeconds = seconds
                trimTimelineView.startSecond = trimRange.first.toFloat()
                trimTimelineView.endSecond = trimRange.second.toFloat()
            }
            if (::trimTotalLabel.isInitialized) {
                trimTotalLabel.text = "Total ${formatSecTenths(trimRange.second - trimRange.first)}"
            }
            if (::trimSelectionBadge.isInitialized) {
                trimSelectionBadge.text = if (trimRange.first > 0.0 || trimRange.second < seconds.toDouble()) {
                    String.format(java.util.Locale.US, "HASIL SELEKSI · %.1fs – %.1fs", trimRange.first, trimRange.second)
                } else {
                    "PENUH · 0.0s – ${seconds}.0s"
                }
            }

            updateBackgroundControls()
            if (::backgroundColorPreview.isInitialized) {
                backgroundColorPreview.background = rounded(parseProjectColor(selectedBackgroundColor), 10)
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
            "Transparent" -> """
                html, body, #danzku-stage { background: transparent !important; background-color: transparent !important; background-image: none !important; }
                body::before, body::after, #danzku-stage::before, #danzku-stage::after { background-image: none !important; box-shadow: none !important; }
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
        val isSolid = selectedBackgroundMode == "Solid"
        if (::solidColorSection.isInitialized) {
            solidColorSection.visibility = if (isSolid) View.VISIBLE else View.GONE
        }
        if (!::backgroundHexInput.isInitialized || !::backgroundColorPreview.isInitialized) return
        backgroundHexInput.isEnabled = isSolid
        backgroundHexInput.alpha = if (isSolid) 1f else 0.55f
        backgroundColorPreview.alpha = if (isSolid) 1f else 0.55f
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

    private fun extractSettingsJsonFromHtml(html: String): String? {
        val match = Regex(
            """<script\b[^>]*id\s*=\s*["']danzku-project-settings["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(html) ?: return null
        return match.groupValues[1].trim()
    }

    private fun syncProjectSettingsFromEditorIfChanged(html: String, force: Boolean = false) {
        val rawJson = extractSettingsJsonFromHtml(html) ?: return
        if (!force && rawJson == lastSyncedEditorSettingsRaw) return
        if (projectSettingsFromHtml(html) == null) return
        lastSyncedEditorSettingsRaw = rawJson
        applyProjectSettingsFromHtml(html)
    }

    private fun applyProjectSettingsFromHtml(html: String) {
        extractSettingsJsonFromHtml(html)?.let { lastSyncedEditorSettingsRaw = it }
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
            "Transparent" -> """
                html, body, #danzku-stage { background: transparent !important; background-color: transparent !important; background-image: none !important; }
                body::before, body::after, #danzku-stage::before, #danzku-stage::after { background-image: none !important; box-shadow: none !important; }
                body > .bg, body > .background, body > .background-layer,
                #danzku-stage > .bg, #danzku-stage > .background, #danzku-stage > .background-layer { display:none !important; }
            """.trimIndent()
            else -> ""
        }
        val effectiveBgVar = if (mode == "Transparent") "transparent" else color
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
                    --danzku-project-background: $effectiveBgVar;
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
        val value = selectedFpsValue.coerceIn(1, 60)
        require(value in 1..60) { "FPS harus 1–60" }
        return value
    }

    private fun getBitrate(): Int {
        val value = selectedBitrateMbps.coerceIn(1, 100)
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
        if (selectedCodec == "ProRes 4444" && selectedFormat == "MOV") return "ProRes 4444"
        return when (selectedCodec) {
            "H.265" -> "H.265"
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
        val loadGen = ++previewLoadGeneration
        preview.stopLoading()
        preview.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                if (loadGen != previewLoadGeneration) return
                if (url == "about:blank") return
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
                scheduleFilmstripThumbnails(150L)
                preview.evaluateJavascript(
                    "(function(){var s=!!document.getElementById('danzku-stage');var r=typeof window.renderAt==='function';return JSON.stringify({stage:s,renderAt:r});})();"
                ) { raw ->
                    if (loadGen != previewLoadGeneration) return@evaluateJavascript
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
        if (!LicenseManager.isLicensed(this)) {
            showAppDialog(
                title = "Lisensi Diperlukan",
                message = "Ekspor video memerlukan token lisensi aktif. Pilih paket via WhatsApp atau masukkan token di Pengaturan.",
                positiveText = "Input Token",
                negativeText = "Tutup",
                neutralText = "Lihat Paket",
                iconRes = R.drawable.ic_sparkles,
                onNeutral = { showLicensePlansSheet() }
            ) { navigateTo("settings") }
            return
        }
        val rawHtml = editor.text.toString()
        if (rawHtml.isBlank()) { toast("HTML masih kosong"); return }
        val validationIssues = validateMotionHtml(rawHtml)
        if (validationIssues.isNotEmpty()) {
            showAppDialog(
                title = "HTML Perlu Diperbaiki",
                message = "DanzKu Motion Studio mendeteksi masalah format/syntax:\n\n" +
                    validationIssues.take(4).mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n"),
                positiveText = "Salin Error ke AI",
                negativeText = "Tutup",
                neutralText = "Tetap Render",
                isDanger = true,
                iconRes = R.drawable.ic_code,
                onNeutral = { startLocalRenderPipeline(rawHtml) }
            ) {
                copyValidationErrorForAi()
            }
            return
        }
        startLocalRenderPipeline(rawHtml)
    }

    private fun startLocalRenderPipeline(rawHtml: String) {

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

        if (::filmstripGenerator.isInitialized) filmstripGenerator.cancel()
        resetPreviewZoom()
        val trimRange = projectSettings.effectiveTrimRange()
        val trimDurationSec = (trimRange.second - trimRange.first).coerceIn(0.5, 30.0)
        val seconds = kotlin.math.ceil(trimDurationSec).toInt().coerceIn(1, 30)
        val startOffsetSec = trimRange.first
        val isTransparent = selectedBackgroundMode == "Transparent"
        val requestedCodec = getCodec()
        val requestedFormat = selectedFormat
        val outputFormat = if (isTransparent && requestedFormat == "MP4") "WebM" else requestedFormat
        val codec = when {
            isTransparent && outputFormat == "MOV" -> "ProRes 4444"
            isTransparent && outputFormat == "WebM" -> "VP9"
            else -> requestedCodec
        }
        val preset = getEncodePreset()
        val cpuThreads = getCpuThreads()
        val forceSoftware = isTransparent
        val forceHardware = false
        if (forceHardware && ((outputFormat != "MP4" && outputFormat != "MOV") || codec == "VP9" || codec == "ProRes 4444")) {
            toast("Mode Hardware mendukung MP4 atau MOV (Solid) dengan H.264 atau H.265")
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
        renderCancelRequested = false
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
                    transparent = isTransparent,
                    startOffsetSeconds = startOffsetSec,
                    durationSecondsOverride = trimDurationSec,
                    shouldCancel = { renderCancelRequested },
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
                appendRenderLog("Total waktu proses: " + formatElapsedDuration((SystemClock.elapsedRealtime() - renderStartedAtMs).coerceAtLeast(0L)))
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
                if (t is RenderCancelledException || renderCancelRequested) {
                    appendRenderLog("CANCELLED: Render dibatalkan oleh pengguna")
                    runOnUiThread {
                        renderInProgress = false
                        renderCancelRequested = false
                        progress.progress = 0
                        renderPercentLabel.text = "0%"
                        status.text = "Render dibatalkan"
                        restoreRenderButtonState()
                        hideRenderOverlay()
                        toast("Render dibatalkan")
                        refreshPreview(previewPositionMs, previewWasPlaying)
                    }
                } else {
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
    }

    private fun saveVideo(source: File, outputFormat: String, customBaseName: String? = null): Pair<Uri?, String> {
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
        val safePrefix = customBaseName
            ?.replace(Regex("[^a-zA-Z0-9_-]+"), "_")
            ?.trim('_')
            ?.take(36)
            ?.ifEmpty { null }
        val name = if (safePrefix != null) {
            "DanzKu_${safePrefix}_${System.currentTimeMillis()}.$suffix"
        } else {
            "DanzKu_${System.currentTimeMillis()}.$suffix"
        }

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
                        if (currentDraftId.isBlank()) {
                            currentDraftId = "draft_" + System.currentTimeMillis()
                            currentProjectName = suggestUniqueProjectName("Proyek Impor")
                            if (::editorProjectTitleLabel.isInitialized) editorProjectTitleLabel.text = currentProjectName
                        }
                        editor.setText(importedHtml)
                        applyProjectSettingsFromHtml(importedHtml)
                        activeSheetMarkCommitted?.invoke()
                        refreshPreview()
                        saveCurrentDraft(refreshUi = true)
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
            4104 -> {
                try {
                    contentResolver.openOutputStream(uri)?.use { output ->
                        output.write(pendingExportHtml.toByteArray(Charsets.UTF_8))
                    } ?: throw IllegalStateException("Tidak bisa membuka file tujuan")
                    toast("File HTML tersinkron berhasil disimpan")
                } catch (error: Throwable) {
                    toast("Gagal menyimpan HTML: " + (error.message ?: "unknown"))
                }
            }
            4105 -> {
                handleBatchZipSelected(uri)
            }
        }
    }

    private fun scheduleFilmstripThumbnails(delayMs: Long = 320L) {
        if (renderInProgress || !::filmstripGenerator.isInitialized || !::editor.isInitialized) return
        val raw = editor.text.toString()
        val transparent = selectedBackgroundMode == "Transparent"
        if (::timelineFilmstrip.isInitialized) timelineFilmstrip.isTransparentMode = transparent
        if (::trimTimelineView.isInitialized) trimTimelineView.isTransparentMode = transparent
        if (raw.isBlank()) {
            filmstripGenerator.cancel()
            if (::timelineFilmstrip.isInitialized) timelineFilmstrip.thumbnails = emptyList()
            if (::trimTimelineView.isInitialized) trimTimelineView.thumbnails = emptyList()
            return
        }
        val html = injectProjectSettingsIntoHtml(raw)
        filmstripGenerator.schedule(
            html = html,
            aspectRatio = currentCanvasAspectRatio(),
            durationSeconds = getDurationSeconds(),
            transparent = transparent,
            frameCount = 8,
            delayMs = delayMs
        ) { bitmaps ->
            if (!renderInProgress) {
                if (::timelineFilmstrip.isInitialized) timelineFilmstrip.thumbnails = bitmaps
                if (::trimTimelineView.isInitialized) trimTimelineView.thumbnails = bitmaps
            }
        }
    }

    private fun stepPreviewFrame(direction: Int) {
        if (previewIsPlaying) pausePreview()
        val fps = try { getFps().coerceIn(1, 60) } catch (_: Throwable) { 30 }
        val stepMs = (1000.0 / fps).toInt().coerceAtLeast(16)
        val durMs = getDurationSeconds() * 1000
        val targetMs = (currentPreviewPositionMs() + direction * stepMs).coerceIn(0, durMs)
        pausePreviewAt(targetMs)
    }

    private fun applyPreviewZoomTransform() {
        if (!::previewViewport.isInitialized) return
        previewViewport.scaleX = previewZoomScale
        previewViewport.scaleY = previewZoomScale
        previewViewport.translationX = if (previewZoomScale > 1f) previewPanX else 0f
        previewViewport.translationY = if (previewZoomScale > 1f) previewPanY else 0f
        if (::previewZoomButton.isInitialized) {
            val lbl = when (previewZoomScale) {
                1.5f -> "1.5×"
                2f -> "2×"
                else -> "1×"
            }
            previewZoomButton.text = lbl
            previewZoomButton.setTextColor(if (previewZoomScale > 1f) accentEnd else textPrimary)
        }
    }

    private fun cyclePreviewZoom() {
        previewZoomScale = when (previewZoomScale) {
            1f -> 1.5f
            1.5f -> 2f
            else -> 1f
        }
        if (previewZoomScale <= 1f) {
            previewPanX = 0f
            previewPanY = 0f
        }
        applyPreviewZoomTransform()
    }

    private fun resetPreviewZoom() {
        previewZoomScale = 1f
        previewPanX = 0f
        previewPanY = 0f
        applyPreviewZoomTransform()
    }

    private fun cycleSafeZoneMode() {
        if (!::safeZoneOverlay.isInitialized) return
        val modes = SafeZoneOverlayView.Mode.values()
        val next = modes[(safeZoneOverlay.mode.ordinal + 1) % modes.size]
        safeZoneOverlay.mode = next
        if (::previewGuideButton.isInitialized) {
            previewGuideButton.text = when (next) {
                SafeZoneOverlayView.Mode.OFF -> "Grid"
                SafeZoneOverlayView.Mode.GRID -> "1/3"
                SafeZoneOverlayView.Mode.REELS -> "9:16"
                SafeZoneOverlayView.Mode.TITLE -> "16:9"
            }
            previewGuideButton.setTextColor(if (next == SafeZoneOverlayView.Mode.OFF) textPrimary else accentEnd)
        }
        toast("Guide: ${next.label}")
    }

    private fun buildCleanSyncedHtml(rawHtml: String): String {
        val jsonStr = projectSettings.toJson().toString(2)
        val regex = Regex(
            """(<script\b[^>]*id\s*=\s*["']danzku-project-settings["'][^>]*>)(.*?)(</script>)""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val match = regex.find(rawHtml)
        return if (match != null) {
            rawHtml.substring(0, match.range.first) +
                "${match.groupValues[1]}\n$jsonStr\n${match.groupValues[3]}" +
                rawHtml.substring(match.range.last + 1)
        } else {
            val block = "<script type=\"application/json\" id=\"danzku-project-settings\">\n$jsonStr\n</script>"
            val headClose = Regex("</head>", RegexOption.IGNORE_CASE).find(rawHtml)
            if (headClose != null) {
                rawHtml.substring(0, headClose.range.first) + "$block\n" + rawHtml.substring(headClose.range.first)
            } else {
                "$block\n$rawHtml"
            }
        }
    }

    private fun copySyncedHtml() {
        val raw = if (::editor.isInitialized) editor.text.toString() else ""
        if (raw.isBlank()) { toast("HTML masih kosong"); return }
        val synced = buildCleanSyncedHtml(raw)
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("DanzKu HTML", synced))
        toast("HTML tersinkron disalin")
    }

    private fun exportSyncedHtml() {
        val raw = if (::editor.isInitialized) editor.text.toString() else ""
        if (raw.isBlank()) { toast("HTML masih kosong"); return }
        pendingExportHtml = buildCleanSyncedHtml(raw)
        val safeName = currentProjectName.replace(Regex("[^a-zA-Z0-9_-]+"), "_").trim('_').ifEmpty { "danzku_motion" }
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/html"
            putExtra(Intent.EXTRA_TITLE, "$safeName.html")
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, 4104)
    }

    private fun buildResponsivePrompt(templateName: String, customIdea: String = ""): String {
        return """
You are a senior motion graphics designer and responsive HTML5 Canvas/SVG animation engineer for **DanzKu Motion Studio**.

=== ATURAN ALUR PERCAKAPAN (WAJIB DIPATUHI) ===
1. **Brief Proyek Baru:** Jika pengguna baru menempel prompt ini atau baru memberi ide singkat tanpa 4 detail di bawah, JANGAN buat HTML dulu. Ajukan form singkat bernomor dalam bahasa pengguna:
   1. **Topik / Konsep & Teks:** Tema animasi/objek utama (atau ketik "tanpa teks" untuk visual murni)
   2. **Gaya Visual & Latar:** Gaya (3D, 2.5D Isometrik, Flat 2D, atau Kinetic Typography) + mode latar (`Transparent` tanpa latar, `Solid` + HEX, atau `Green Screen`)
   3. **Resolusi & Rasio:** `1080p` atau `4K`, rasio `16:9`, `9:16`, `1:1`, atau `4:5`
   4. **Durasi & Tempo:** Misal `10 detik`, `12 detik`, `15 detik` (kecepatan `1×`)
2. **ATURAN REVISI (PENTING!):** Jika di percakapan ini SUDAH ada kode HTML dan pengguna meminta revisi/perubahan (misal: *"ubah warna background"*, *"ganti teks"*, *"perbaiki objek"*, *"ubah kecepatan"*), **DILARANG mengulang pertanyaan form di atas!** Langsung terapkan perubahan yang diminta dan berikan **1 file HTML lengkap terbaru** yang siap tempel.

=== ATURAN TEKNIS & TEMPLATE WAJIB DANZKU ===
Keluarkan **1 file HTML lengkap self-contained** (inline CSS & JS, tanpa CDN/font/gambar eksternal).

1. **Metadata Proyek (`<head>`):**
   Sertakan `<script type="application/json" id="danzku-project-settings">` dengan `"schema":"danzku-motion-project","version":1,"resolution":"1080p","aspectRatio":"16:9","durationSeconds":12,"backgroundMode":"Solid","backgroundColor":"#0B0D12","playbackSpeed":1` (sesuaikan nilai pilihan pengguna).
2. **Stage & Background Bersih:**
   - Wajib ada elemen utama `<div id="danzku-stage">` dengan `background: var(--danzku-project-background);` dan `html, body { width:100%; height:100%; margin:0; overflow:hidden; }`.
   - Jika `backgroundMode` = `Transparent`: `html, body, #danzku-stage` wajib benar-benar transparan (`background: transparent`) tanpa radial glow atau shadow yang menutupi alpha.
   - Jika `backgroundMode` = `Green Screen`: latar wajib solid rata tanpa gradasi/glow.
3. **KONTRAK ANTI-AUTOPLAY & TIMELINE DETERMINISTIK (WAJIB IKUTI POLA INI):**
   - Animasi **TIDAK BOLEH** auto-play sendiri saat mode preview dijeda (`window.__DANZKU_PREVIEW_PLAYING__ === false`) atau saat export (`window.__DANZKU_EXPORT_CAPTURE__ === true`).
   - Wajib ikuti contoh pola JavaScript di bawah ini agar scrubbing timeline, pause/play, dan render 60 FPS bebas error:

```html
<script>
(() => {
  const stage = document.getElementById("danzku-stage");
  const canvas = document.getElementById("scene");
  const ctx = canvas.getContext("2d");
  let settings = JSON.parse(document.getElementById("danzku-project-settings").textContent);

  function applySettings(next) {
    if (!next) return;
    settings = { ...settings, ...next };
    const bg = settings.backgroundMode === "Transparent"
      ? "transparent"
      : (settings.backgroundMode === "Green Screen" ? "#00B140" : (settings.backgroundColor || "#0B0D12"));
    document.documentElement.style.setProperty("--danzku-project-background", bg);
  }

  function resize() {
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    canvas.width = Math.max(2, Math.floor(stage.clientWidth * dpr));
    canvas.height = Math.max(2, Math.floor(stage.clientHeight * dpr));
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  }

  // WAJIB deterministik: gambar kondisi tepat pada detik t (tanpa setInterval / Date.now)
  window.renderAt = function(timeSeconds) {
    const dur = Math.max(1, Number(settings.durationSeconds || 12));
    const t = Math.max(0, Math.min(dur, Number(timeSeconds || 0)));
    const p = t / dur; // progress 0..1
    const w = stage.clientWidth, h = stage.clientHeight;
    ctx.clearRect(0, 0, w, h);
    // ... gambar seluruh animasi berdasarkan p (0..1) dan t ...
  };

  window.addEventListener("danzku:frame", (e) => {
    if (e.detail && typeof e.detail.time === "number") window.renderAt(e.detail.time);
  });
  window.addEventListener("danzku:project-settings", (e) => {
    applySettings(e.detail);
    window.renderAt(window.__DANZKU_RENDER_TIME__ || 0);
  });
  new ResizeObserver(() => {
    resize();
    window.renderAt(window.__DANZKU_RENDER_TIME__ || 0);
  }).observe(stage);

  applySettings(settings);
  resize();
  window.renderAt(Number(window.__DANZKU_RENDER_TIME__ || 0));

  // Hanya jalankan loop preview jika dibuka langsung di browser luar APK
  if (typeof window.__DANZKU_PREVIEW_PLAYING__ === "undefined" && !window.__DANZKU_EXPORT_CAPTURE__) {
    let start = null;
    function tick(now) {
      if (window.__DANZKU_PREVIEW_PLAYING__ === false || window.__DANZKU_EXPORT_CAPTURE__) return;
      if (start === null) start = now;
      const dur = Math.max(1, Number(settings.durationSeconds || 12));
      window.renderAt(((now - start) / 1000) % dur);
      requestAnimationFrame(tick);
    }
    requestAnimationFrame(tick);
  }
})();
</script>
```

Pastikan semua objek proporsional di rasio `16:9`, `9:16`, dan `1:1`, memiliki easing halus, frame pembuka yang kuat, dan penahan akhir yang bersih.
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

        var parsedBgMode = ""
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
                val dur = obj.optInt("durationSeconds", -1)
                if (dur !in 1..30) {
                    issues.add("Nilai durationSeconds di danzku-project-settings harus angka 1–30.")
                }
                parsedBgMode = obj.optString("backgroundMode", "")
                if (parsedBgMode.isNotBlank() && parsedBgMode !in listOf("Solid", "Transparent", "Green Screen")) {
                    issues.add("""backgroundMode harus "Solid", "Transparent", atau "Green Screen".""")
                }
            } catch (_: Throwable) {
                issues.add("JSON di dalam danzku-project-settings tidak valid (periksa koma/tanda kutip).")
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

        val hasRenderAtFn = Regex("""(window\.renderAt\s*=|function\s+renderAt\s*\()""").containsMatchIn(trimmed)
        val hasFrameEvent = Regex("""["']danzku:frame["']""").containsMatchIn(trimmed)
        if (!hasRenderAtFn) {
            issues.add("""Fungsi sinkron window.renderAt(timeSeconds) belum didefinisikan; scrubbing & ekspor tidak akan jalan.""")
        }
        if (!hasFrameEvent) {
            issues.add("""Listener window.addEventListener("danzku:frame", ...) belum ada.""")
        }
        if (trimmed.contains("requestAnimationFrame(")) {
            val hasPlayGuard = trimmed.contains("__DANZKU_PREVIEW_PLAYING__") && trimmed.contains("__DANZKU_EXPORT_CAPTURE__")
            if (!hasPlayGuard) {
                issues.add("Terdeteksi requestAnimationFrame() tanpa penjaga __DANZKU_PREVIEW_PLAYING__ dan __DANZKU_EXPORT_CAPTURE__; animasi berisiko auto-play sendiri saat dijeda.")
            }
        }
        if (trimmed.contains("setInterval(")) {
            issues.add("Terdeteksi setInterval(); gunakan window.renderAt(timeSeconds) deterministik.")
        }
        if (parsedBgMode == "Transparent" && Regex("""(body|#danzku-stage)[^}]*radial-gradient""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) {
            issues.add("Mode Transparent terdeteksi masih memakai radial-gradient pada latar; bersihkan agar alpha tetap transparan.")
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
            appendLine("Kode HTML animasi saya bermasalah di DanzKu Motion Studio 0.11.18 sehingga animasi tidak berjalan dengan benar. Tolong revisi dan kembalikan 1 file HTML lengkap yang valid tanpa penjelasan tambahan:")
            appendLine()
            appendLine("Daftar error / validasi:")
            issues.forEachIndexed { idx, item -> appendLine("${idx + 1}. $item") }
            appendLine()
            appendLine("Syarat wajib:")
            appendLine("""- Sertakan id="danzku-stage" dan metadata <script type="application/json" id="danzku-project-settings">.""")
            appendLine("""- Ekspos window.renderAt(timeSeconds) yang sinkron dan dengarkan event "danzku:frame".""")
            appendLine("- Pastikan tidak auto-play sendiri: cek window.__DANZKU_PREVIEW_PLAYING__ dan window.__DANZKU_EXPORT_CAPTURE__ sebelum menjalankan requestAnimationFrame.")
            appendLine("- Pastikan tidak ada syntax/runtime JavaScript error dan semua tag tertutup rapi.")
        }
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("DanzKu HTML Error", report))
        toast("Error validasi disalin untuk revisi AI")
    }

    private fun showLicenseNotice() {
        showAppDialog(
            title = "Open-source notices",
            message = "DanzKu Motion Studio 0.11.18 menggunakan FFmpegKit maintained dengan encoder x264/x265 dari paket GPL-3.0. " +
                "Aplikasi ini didistribusikan sebagai perangkat lunak GPL-3.0, tanpa garansi. " +
                "Kamu boleh menjalankan, mempelajari, memodifikasi, dan membagikan aplikasi sesuai ketentuan GPL-3.0. " +
                "Teks lisensi lengkap disertakan dalam file LICENSE di repository.",
            positiveText = "Lihat lisensi",
            negativeText = "Tutup",
            iconRes = R.drawable.ic_settings
        ) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.gnu.org/licenses/gpl-3.0.en.html")))
        }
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

    private fun formatSecTenths(seconds: Int): String = formatSecTenths(seconds.toDouble())

    private fun formatSecTenths(seconds: Double): String {
        val totalTenths = kotlin.math.round(seconds.coerceAtLeast(0.0) * 10.0).toInt()
        val mins = totalTenths / 600
        val rem = totalTenths % 600
        val secs = rem / 10
        val tenths = rem % 10
        return String.format(java.util.Locale.US, "%d:%02d.%d", mins, secs, tenths)
    }

    private fun compactPillButton(textValue: String) = Button(this).apply {
        text = textValue
        textSize = 11f
        isAllCaps = false
        isSingleLine = true
        maxLines = 1
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(textPrimary)
        background = ripple(bordered(fieldColor, 12, strokeColor), 12)
        minWidth = 0
        minimumWidth = 0
        minHeight = 0
        minimumHeight = 0
        setPadding(dp(8), 0, dp(8), 0)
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

    private fun rebuildResolutionChoiceGroup(batchMode: Boolean) {
        if (!::exportResolutionGroupHost.isInitialized) return
        lastResolutionGroupBatchMode = batchMode
        exportResolutionGroupHost.removeAllViews()
        val opts = if (batchMode) {
            listOf("720p", "1080p", "2K", "4K")
        } else {
            listOf("720p", "1080p", "2K", "4K", "Custom")
        }
        addChoiceGroup(exportResolutionGroupHost, "resolution", opts, selectedResolution) {
            val prevRes = selectedResolution
            selectedResolution = it
            if (it == "Custom" && prevRes != "Custom" && ::customWidth.isInitialized && ::customHeight.isInitialized) {
                val autoSize = resolveSizeForSettings(projectSettings.copy(resolution = prevRes))
                syncingProjectControls = true
                try {
                    customWidth.setText(autoSize.first.toString())
                    customHeight.setText(autoSize.second.toString())
                } finally {
                    syncingProjectControls = false
                }
            }
            updateCustomRows()
            updatePreviewViewport()
            updateExportProjectSummary()
            saveProjectSettings()
            if (isBatchExportMode) renderExportBatchList()
        }
    }

    private fun restoreRenderButtonState() {
        if (!::renderButton.isInitialized) return
        if (isBatchExportMode) {
            val selectedCount = currentBatchItems.count { it.selected }
            renderButton.text = "Ekspor $selectedCount Video (ZIP)"
            renderButton.isEnabled = selectedCount > 0
            renderButton.alpha = if (selectedCount > 0) 1f else 0.45f
        } else {
            renderButton.text = "Render video di HP"
            renderButton.isEnabled = true
            renderButton.alpha = 1f
        }
    }

    private fun formatElapsedDuration(elapsedMs: Long): String {
        val ms = elapsedMs.coerceAtLeast(0L)
        if (ms < 1000L) return "< 1 detik"
        if (ms < 60_000L) {
            return String.format(java.util.Locale.US, "%.1f detik", ms / 1000.0)
        }
        val totalSec = ms / 1000L
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) {
            "${hours} jam ${mins} menit ${secs} detik"
        } else {
            "${mins} menit ${secs} detik"
        }
    }

    private fun setRendering(active: Boolean, message: String) {
        renderInProgress = active
        progress.visibility = View.VISIBLE
        renderPercentLabel.text = progress.progress.coerceIn(0, 100).toString() + "%"
        status.text = message
        if (active) {
            renderButton.isEnabled = false
            renderButton.alpha = 0.55f
            renderButton.text = "Rendering…"
        } else {
            restoreRenderButtonState()
        }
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

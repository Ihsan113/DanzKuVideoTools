# DanzKu Motion Studio

A local-first Android HTML/CSS/JavaScript-to-video studio. Video rendering stays on the phone. There is no account, activation, token, cloud renderer or license server.

## UI/UX redesign
The interface follows a green-teal dark design system (CapCut/InShot-style flow): splash, Home, Editor with grouped Canvas / Background / Time cards, Export, a full-screen render progress overlay with a result state, and Projects. Only the presentation layer changed; the render pipeline and project logic are untouched. See `UI_UX_ROADMAP.md` for scope, rules and the on-device test checklist.

## Version 0.11.0 (versionCode 29) — Device-Bound License System
- **Home License Packages (`Harian`, `Mingguan`, `Bulanan`, `Sekali Bayar`):** Clicking any package opens WhatsApp (`WHATSAPP_ADMIN_NUMBER`) with a pre-filled purchase message and Device ID.
- **Settings Token Activation:** Input and verify license tokens (`LicenseManager.kt`) against `LICENSE_API_BASE_URL` (`https://danzku.betterseed.my.id`), displaying Device ID and APK SHA-1.
- **GitHub Actions Configurable:** `DANZKU_LICENSE_URL`, `DANZKU_WA_NUMBER`, and `DANZKU_APK_SHA1` can be configured via GitHub repository variables.

## Version 0.10.9 (versionCode 28) — Strict Draft Isolation & Deletion Cleanup
- **Prevented Ghost Draft Resurrection:** `saveCurrentDraft()` no longer creates a draft when `currentDraftId` is blank, and `deleteDraft()` clears active draft prefs, `editor` HTML, preview cache, and Undo/Redo stacks.
- **Clean New Project & Import Flow:** `commitNewProject()` assigns the new `currentDraftId`, resets `editor` and Undo/Redo stacks before `applyPreset()`, and `onActivityResult()` persists imported HTML directly to the active draft.

## Version 0.10.8 (versionCode 27) — Transparent Background (Alpha)
- **Transparent Mode (`Transparent` | `Solid` | `Green Screen`):** Replaced `Original` with `Transparent` across `MotionProjectSettings`, Editor (`CheckerboardDrawable` live alpha preview), and Fullscreen Preview.
- **Alpha Export Pipeline:** Opt-in `transparent = true` routes cleanly to `SoftwareFallbackRenderer` with PNG RGBA frames and `WebM (VP9 yuva420p -auto-alt-ref 0)` or `MOV (ProRes 4444 yuva444p10le)`, leaving non-transparent Hardware/Software renders untouched.

## Version 0.10.7 (versionCode 26) — Home Draft Pickers, Sheet Presets & Unique Project Names
- **Home Editor & Export Draft Pickers:** Tapping `Editor` or `Ekspor` on Home opens a Bottom Sheet listing saved Drafts (or guides to New Project if none exist).
- **Presets Moved to New Project Sheet:** Removed `Preset cepat` from Home and placed `Fast · 720p`, `Balanced · 1080p`, and `Quality · 4K` inside `showNewProjectSheet()`.
- **Import Flow & Unique Names:** Tapping `Impor` on Home asks for a unique project name first (`isProjectNameTaken` blocks duplicates with inline warning + toast).

## Version 0.10.6 (versionCode 25) — Simplified Prompt AI Page
- **Minimalist Prompt AI Page:** Removed all redundant video configuration controls from the Prompt screen, leaving a clean 1-tap `Salin Prompt AI` flow.
- **Interactive AI Intake Prompt:** The copied master prompt instructs the AI to ask the user a short structured form (topic/text, style/background, resolution/ratio, duration/speed) before generating DanzKu-compatible HTML.

## Version 0.10.5 (versionCode 24) — Undo/Redo, Live Preview & Clean Export
- **Commit-on-Checkmark (`✓`) & Undo/Redo (`↶` / `↷`):** Editor sheets preview live via `applyProjectSettingsToPreview()` without reloading the WebView (no frame jump), commit to Undo history on `✓`, or revert automatically on dismiss.
- **Green Screen Fix:** Selecting `Green Screen` always sets `#00FF00` and hides the Solid HSV picker, while switching back to `Solid` restores `lastSolidColor`.
- **Clean Export Page:** Removed `statusCard` from `buildExportPage()`; render progress & logs live exclusively in the full-screen Render Overlay.

## Version 0.10.4 (versionCode 23) — Pro Editor Polish & Refined Palette
- **Refined Charcoal-Slate & Soft Blue Palette:** Replaced harsh neon contrast with calm pro-editor dark surfaces (`#0B0D12` / `#14171F`) and restrained Pro Blue (`#3B82F6`).
- **CapCut Editor Upgrades:** Icon Play/Pause (`ic_play` / `ic_pause`), `TimelineFilmstripView` scrubber, `speedSeek` slider (`0.25×–4.00×`), `HsvColorPickerView` 2D SV + Hue rainbow picker, and proportional visual frame shapes for every aspect ratio.
- **Minimal Fullscreen Preview & Clean Export:** Ultra-clean Fullscreen Preview bar and moved `Salin log` / `Simpan log .txt` into the full-screen Render Overlay.

## Version 0.10.3 (versionCode 22) — Per-Project Drafts & CapCut Fullscreen Flow
- **Per-Project Drafts (`Semua | Draft | Video`):** Each new project gets its own isolated Draft (`id`, `name`, `html`, `settings`, `updatedAt`) with auto-save on edit/exit, reopen from Home or Projects, and delete support.
- **Full-Screen CapCut Editor & Bottom Sheets:** Non-scrolling flex layout with slide-up Bottom Sheets (`Kanvas`, `Latar`, `Waktu`, `Kode`) and Resolution moved cleanly to Export Settings.

## Version 0.10.2 (versionCode 21) — iOS Blue-Black UI/UX/HUD
- **iOS Blue-Black Theme & CapCut/AE HUD Flow:** Obsidian black (`#050811`), elevated iOS dark-glass cards (`#0E1525`), electric iOS System Blue (`#0A84FF`) accents, pill-shaped buttons/navigation, blue cinema HUD reticles, and matching `RingProgressView` + `styles.xml`.

## Version 0.10.1 (versionCode 20)

### Project settings in Editor
- Resolution: 720p, 1080p, 2K, 4K and custom dimensions.
- Aspect ratio: 16:9, 9:16, 1:1, 4:5, 21:9 and custom.
- Background: Original, Solid and Green Screen.
- Editable HEX background color with quick swatches.
- Duration: 1–30 seconds using a single slider; the Editor and AI Prompt controls stay synchronized.
- Animation playback speed: 0.25×–4×.
- Aspect-aware preview canvas follows the selected project ratio.

### Prompt AI and shared project schema
- Prompt reads the current MotionProjectSettings.
- Prompt requests a self-contained HTML document with an embedded application/json script element whose id is danzku-project-settings.
- The metadata schema is danzku-motion-project, version 1.
- Importing HTML containing this metadata restores the Editor project settings.
- Preview and render inject/update the current metadata and CSS background overrides into a working HTML copy.
- Prompt also requires a root #danzku-stage and the CSS variable --danzku-project-background.
- Runtime globals expose project settings, duration and playback speed; HTML can listen to the danzku:project-settings event.


### Prompt Studio visual controls
- The Prompt page includes button-based choices for scene type, visual style, mood, motion language, camera movement, lighting and typography treatment.
- Canvas settings are available directly on the Prompt page: 720p/1080p/2K/4K/custom size, aspect ratio, background mode, duration and playback speed.
- Background color supports HEX entry, quick color swatches and an RGB slider color picker.
- Prompt canvas settings write to the same project settings as Editor. Switching between Prompt and Editor keeps their controls synchronized.
- The generated prompt is refreshed automatically when a button choice or the optional idea text changes. Editing the long prompt text is optional, not required.

### Editor preview, project sync and import
- The Editor canvas includes a compact live HUD for the selected resolution, output dimensions and aspect ratio.
- Full-screen preview reuses the current WebView in an immersive viewer with its own Play, Reset and timeline controls.
- The Source HTML toolbar provides Import, Clear code (with confirmation) and Edit code actions. Clearing also resets the saved source and shows an empty preview state.
- Full-screen preview fits the active canvas inside the available screen area and preserves the selected aspect ratio instead of stretching to device portrait dimensions.
- HTML validation messages are shown only in the Editor page; Prompt Studio stays focused on prompt creation.
- The default motion sample includes valid DanzKu project metadata and an explicit deterministic `renderAt(timeSeconds)` implementation driven by `danzku:frame`, without autonomous CSS keyframe animations.
- Returning to Editor restores the current preview viewport and reapplies the active project settings at the current timeline position.
- Preview playback and seeking use the same absolute-time `danzku:frame` event and `renderAt(timeSeconds)` contract, applying the selected playback speed once to the animation timeline.
- Export shows a live summary of the Editor's resolution, aspect ratio, dimensions, duration, playback speed and background mode.
- Hardware mode is validated before rendering and accepts MP4 with H.264 or H.265 only.
- HTML import accepts HTML, XHTML and plain-text documents; empty files are rejected with a clear message.
- Software frame progress logging is grouped to keep the debug log readable while retaining capture, encoder and error diagnostics.


### Export
The Export page is focused on encoding:
- Output containers: MP4, MOV and WebM.
- Codec: Auto, H.264, H.265 and VP9.
- Frame rate: 24, 30, 60 and custom 1–60 FPS.
- Bitrate: 1–100 Mbps.
- Encoder presets: Fast (ultrafast), Balanced (veryfast), Quality (medium).
- Render engine: Auto, Hardware or Software.
- Software CPU threads: Auto, 4, 6 or Max logical cores.
- Software-only encoder speed and CPU thread settings are grouped in a collapsible advanced section to keep the Export page compact.

## Hardware preflight and fallback policy

For MP4 H.264/H.265 in Auto mode:
1. The renderer performs a short two-frame probe at the selected dimensions, FPS and bitrate.
2. It tests MediaCodec Surface setup, WebView frame capture, EGL transfer, MediaMuxer output, EOS and MP4 finalization.
3. If the probe fails, the temporary file is deleted and the complete project is rendered from frame one using the local FFmpegKit software encoder.
4. If the probe passes, the main render is locked to hardware. A later failure stops the render and reports the reason. It does not silently discard processed frames and restart on CPU. The user can explicitly select Software and render again.

The probe adds a small startup cost, but avoids discovering common encoder/finalization failures after most of the video has been processed. It is a preflight, not a guarantee that every later frame or device-driver operation will succeed.

## Local rendering pipeline

### Hardware path
1. WebView renders an HTML/CSS/JavaScript frame.
2. OpenGL ES/EGL sends the frame to an Android MediaCodec input Surface.
3. MediaCodec encodes on a compatible hardware encoder.
4. MediaMuxer writes and finalizes MP4.

### Software path
If the hardware probe fails, Software is selected, or the container/codec requires software, FFmpegKit runs locally on the device:
- H.264: libx264
- H.265: libx265
- WebM: libvpx-vp9

CPU software encoding is multi-threaded. Auto lets FFmpeg choose its thread count; 4/6/Max are explicit choices. More threads may improve throughput but also raise power use and temperature. Multi-core parallelism applies primarily to encoding; WebView frame capture remains serialized.

Software fallback can make a 3840×2160 output even when MediaCodec does not support that mode, but actual speed depends on the HTML scene, frame complexity, CPU, memory and storage. 4K output dimensions do not create detail that was not present in the scene.

## Icon attribution
The app uses Lucide icons converted to Android VectorDrawable resources. Lucide is ISC-licensed; see THIRD_PARTY_NOTICES/LUCIDE-LICENSE.txt. Upstream: https://github.com/lucide-icons/lucide

## Third-party components and licensing
The local x264/x265 fallback uses the GPL-3.0 FFmpegKit maintained package. This app source is released under GPL-3.0; see LICENSE. This is an open-source license, not an activation system.
- FFmpegKit maintained: https://github.com/ffmpegkit-maintained/ffmpeg
- Artifact: dev.ffmpegkit-maintained:ffmpeg-kit-full-gpl:8.1.7
- SmartException: com.arthenica:smart-exception-java:0.2.1

## Build APK
GitHub Actions compiles the Android app and uploads a debug APK. Video rendering is local to the phone. CI success verifies compilation; actual hardware and software rendering still need on-device tests.

## Current limitations
- The current build targets arm64-v8a.
- Duration remains 1–30 seconds while the frame-storage pipeline is optimized.
- The software renderer writes temporary JPEG frames, so 4K/long output needs adequate free storage.
- Green Screen works best when generated/imported HTML follows the #danzku-stage and --danzku-project-background contract. Legacy HTML with full-screen decorative background layers may need editing before a pure chroma background can be guaranteed.
- For deterministic JavaScript animation, HTML should implement renderAt(timeSeconds), listen to the danzku:frame event and read window.__DANZKU_RENDER_TIME__.
- Audio export is not implemented yet; videos currently contain a video track only.


### Render diagnostics

Render progress is shown as a percentage. The Export page keeps a timestamped debug log that can be copied or saved as a `.txt` file. The log captures encoder selection, FFmpeg output, fallback reasons and render errors.

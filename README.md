# DanzKu Motion Studio

A local-first Android HTML/CSS/JavaScript-to-video studio. No account, activation, token, cloud renderer or license server is used.

## Version 0.8.0
- Dark iOS-inspired Studio dashboard with Home, Editor, Prompt, Export and Projects navigation. Settings remain available from the Home quick action.
- Five equal-width bottom navigation items with centered icons and centered labels.
- Dedicated Prompt Builder page; no nested prompt dialogs.
- Six copy-ready templates: motion graphics, logo reveal, kinetic typography, looping background, product showcase, and vertical social.
- Optional custom creative brief and editable generated prompt text.
- Clear Generate Prompt and Copy Full Prompt actions. Copy writes the exact current prompt editor contents to the device clipboard.
- Prompt instructions adapt to the current export dimensions, aspect ratio, and frame rate, and include responsive layout and deterministic animation requirements.
- Editor preview canvas changes shape to match the selected aspect ratio (landscape, portrait, square, 4:5, 21:9 or custom).
- Preview Play/Pause/Reset and a time slider; the slider seeks CSS Web Animations and dispatches the `danzku:frame` event for compatible JavaScript scenes.
- Source editor can be expanded; HTML import stays visible in the source header.
- MP4, MOV and WebM output choices.
- 720p, 1080p, 2K, 4K and custom dimensions.
- 16:9, 9:16, 1:1, 4:5, 21:9 and custom aspect ratio.
- 1–60 FPS, 1–100 Mbps bitrate, and 0.25×–4× video speed.
- H.264, H.265 and VP9 codec options.
- Fast, Balanced and Quality encoder presets with state-based highlighting.
- CPU software fallback thread modes: Auto, 4, 6 or Max logical cores.
- Local project history for rendered outputs.

## Prompt Builder usage
1. Open the **Prompt** tab in the bottom navigation or choose Prompt AI from Home.
2. Select one of six templates.
3. Optionally enter a specific creative brief.
4. Press **Generate prompt** to refresh the prompt using current export settings.
5. Review or edit the full prompt in the large text field.
6. Press **Salin prompt lengkap**. The exact text currently in the field is copied to the Android clipboard. Paste it into ChatGPT, Gemini, Claude, or another AI coding assistant.

The feature builds and copies prompts locally. It does not call an AI API.

## Responsive prompt rules
The prompt requests:
- Fluid viewport-based composition rather than fixed 1920×1080 layout.
- Safe margins and aspect-aware re-composition for portrait, square, landscape and ultrawide output.
- Responsive type with `clamp()`.
- Correct SVG `viewBox` / `preserveAspectRatio` and high-DPI Canvas resizing.
- Deterministic animation driven by `renderAt(timeSeconds)`, the `danzku:frame` event and `window.__DANZKU_RENDER_TIME__`.

Generated HTML still needs to be checked in the editor preview; prompts can guide an AI but cannot guarantee a correct design on every scene.

## Icon attribution
The app uses the open-source Lucide icon set (ISC License). The upstream license is included at [THIRD_PARTY_NOTICES/LUCIDE-LICENSE.txt](THIRD_PARTY_NOTICES/LUCIDE-LICENSE.txt). Upstream source: https://github.com/lucide-icons/lucide

## On-device render pipeline

### Hardware path
1. WebView renders an HTML/CSS/JavaScript frame.
2. OpenGL ES/EGL sends the frame to an Android MediaCodec input Surface.
3. MediaCodec encodes on a compatible hardware encoder.
4. MediaMuxer writes the MP4 file.

GPU frame upload uses a preallocated OpenGL texture that is updated for each frame to avoid repeatedly reallocating the texture storage.

### Software fallback path
If the selected hardware Surface encoder rejects the requested output, the app captures frames locally and uses FFmpegKit on the same phone:
- H.264: libx264
- H.265: libx265
- WebM: libvpx-vp9

CPU fallback is multi-threaded. Auto passes FFmpeg's automatic thread count (0); 4 and 6 set an explicit encoder thread count; Max uses the number of logical processors reported by Android. The selected thread count is passed to FFmpeg's software encoder. More threads can improve throughput, but can also raise power use and temperature; performance does not scale linearly with core count.

The HTML frame capture stage remains serialized because a single WebView timeline is captured one frame at a time. Multi-core utilization is applied to the FFmpeg software encoding stage.

This path can produce a 3840×2160 file even if the hardware encoder cannot, but it can be slower than real time and consume storage, memory, battery and thermal headroom.

Playback speed controls the HTML animation timeline. Render speed controls the software encoder preset: Fast = ultrafast, Balanced = veryfast, Quality = medium. They are separate settings.

## Third-party components and licensing
The local x264/x265 fallback uses the GPL-3.0 FFmpegKit maintained package. The app source in this repository is released under GPL-3.0; see [LICENSE](LICENSE). This is an open-source license, not an activation system. FFmpegKit dependency notices and license terms also apply.

- FFmpegKit maintained: https://github.com/ffmpegkit-maintained/ffmpeg
- Artifact: dev.ffmpegkit-maintained:ffmpeg-kit-full-gpl:8.1.7
- SmartException runtime dependency: com.arthenica:smart-exception-java:0.2.1

## Build APK
GitHub Actions is used only to compile and publish a debug APK artifact. Video rendering always happens locally on the Android device.

## Current limitations
- The current build targets arm64-v8a.
- Runtime export on POCO M5 must be tested on-device. A successful CI build proves compilation, not that 4K hardware encoding or 4K CPU fallback will complete on a particular phone.
- Software fallback stores temporary JPEG frames. Keep sufficient free storage, particularly for 4K and longer durations.
- CSS Web Animations can be paused and seeked. For frame-deterministic JavaScript animation, use `renderAt(timeSeconds)`, listen to the `danzku:frame` event, and read `window.__DANZKU_RENDER_TIME__`.
- Exported video currently contains a video track only; audio mixing is not implemented yet.
- Export history records files created by the app. Clearing history removes only entries, not the videos themselves.

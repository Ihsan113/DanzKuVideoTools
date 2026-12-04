# DanzKu Motion Studio

A local-first Android HTML/CSS/JavaScript-to-video studio. No account, activation, token, cloud renderer or license server is used.

## Version 0.5.0
- Dark iOS-inspired Studio dashboard with Home, Editor, Export, Projects and Settings navigation.
- Editor screen with live WebView preview, source editor, HTML import, refresh and CSS animation timeline scrubbing.
- Compact export workspace with Fast, Balanced and Quality presets.
- MP4, MOV and WebM output choices.
- 720p, 1080p, 2K, 4K and custom dimensions.
- 16:9, 9:16, 1:1, 4:5, 21:9 and custom aspect ratio.
- 1–60 FPS, 1–100 Mbps bitrate, and 0.25×–4× video speed.
- H.264, H.265 and VP9 codec options.
- Local hardware-first rendering with CPU software fallback.
- Local project history for rendered outputs.

## On-device render pipeline

### Hardware path
1. WebView renders an HTML/CSS/JavaScript frame.
2. OpenGL ES/EGL sends the frame to an Android MediaCodec input Surface.
3. MediaCodec encodes on a compatible hardware encoder.
4. MediaMuxer writes the MP4 file.

### Software fallback path
If the selected hardware Surface encoder rejects the requested output, the app captures frames locally and uses FFmpegKit on the same phone:
- H.264: libx264
- H.265: libx265
- WebM: libvpx-vp9

This path uses CPU software encoding. It can produce a 3840×2160 file even if the hardware encoder cannot, but it can be slower than real time and consume storage, memory, battery and thermal headroom.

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
- HTML Web Animations are time-seeked. JavaScript animations should use the `danzku:frame` event or `window.__DANZKU_RENDER_TIME__` for deterministic frame capture.
- Exported video currently contains a video track only; audio mixing is not implemented yet.
- Export history records files created by the app. Clearing history removes only entries, not the videos themselves.

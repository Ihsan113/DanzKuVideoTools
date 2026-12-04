# DanzKu Motion Studio

A local-first Android HTML/CSS/JavaScript-to-video studio. No account, activation, token, cloud renderer or license server is used.

## Version 0.3.0 features
- Edit HTML/CSS/JavaScript in the built-in editor and preview with Android WebView.
- Local output formats: MP4, MOV and WebM.
- Resolution: 720p, 1080p, 2K, 4K and custom dimensions.
- Aspect ratio: 16:9, 9:16, 1:1, 4:5, 21:9 and custom.
- Frame rate: 1–60 FPS.
- Bitrate: 1–100 Mbps.
- Video playback speed: 0.25×–4×.
- Render speed presets: Fast (x264 ultrafast), Balanced (veryfast), Quality (medium).
- Codec choices: H.264, H.265 and VP9.
- Automatic hardware-first rendering with a software fallback on the phone.

## On-device render pipeline

### Hardware path
1. WebView renders the selected HTML animation frame.
2. OpenGL ES/EGL sends it to an Android MediaCodec input Surface.
3. MediaCodec encodes MP4 on a compatible hardware encoder.
4. MediaMuxer writes the MP4 file.

The application queries MediaCodec Surface encoder capabilities and attempts actual configuration. A successful capability query is not a promise that every resolution will encode; a rejected configuration triggers the local software path.

### Software fallback path
If the hardware Surface encoder rejects the requested mode, the app captures HTML frames to temporary JPEG files and invokes FFmpegKit on the same Android device:
- H.264: libx264, default Fast preset ultrafast
- H.265: libx265
- WebM: libvpx-vp9
- MOV: H.264 or H.265 in a QuickTime container

This is CPU software encoding. It can create 3840×2160 output even when the device hardware encoder cannot, but it may be slower than real time, use substantial storage, increase heat and drain battery. 4K output resolution does not restore detail that was not present in the HTML scene or source assets.

Playback speed is applied to the HTML animation timeline during frame capture. Render speed controls the software encoder preset; these are intentionally separate settings.

## Reference and third-party components

The supplied converter APK showed a hybrid FFmpegKit / LiTr approach. This project uses Android MediaCodec + EGL for hardware export and a maintained FFmpegKit Android package for software x264/x265 fallback. No native shared-library binaries are copied out of the reference APK.

FFmpegKit maintained Android artifacts: https://github.com/ffmpegkit-maintained/ffmpeg
Maven artifact: dev.ffmpegkit-maintained:ffmpeg-kit-full-gpl:8.1.7

## Licensing

The x264/x265 fallback dependency is the GPL-3.0 variant. The app source in this repository is therefore released under GPL-3.0; see LICENSE. This is an open-source software license, not an activation mechanism or paid license. The FFmpegKit dependency has its own notices and license terms.

## Build APK

The Android APK GitHub Actions workflow only builds the Android app and uploads a debug APK artifact. It does not render videos in GitHub Actions. All video rendering stays on the phone.

## Notes and limitations

- The current build targets arm64-v8a, matching the POCO M5.
- The current release has not yet been runtime-verified on the POCO M5. A successful GitHub build proves compilation only; the 4K hardware and x264 fallback paths still need an on-device test.
- 4K CPU fallback can be slow. Use Fast / ultrafast for the first 4K test, short duration and a moderate bitrate.
- Software fallback writes temporary JPEG frames before encoding. Ensure free storage is available.
- CSS Web Animations are time-seeked for frame capture. JavaScript animations based on timers or requestAnimationFrame should listen to the danzku:frame event or read window.__DANZKU_RENDER_TIME__ for deterministic output.
- MP4/MOV/WebM exporters currently write a video stream without a separate audio track.

# DanzKu Motion Studio

A lightweight Android HTML/CSS/JavaScript-to-MP4 studio. No license system and no account required for local rendering.

## Features in 0.2.0
- Edit HTML/CSS/JavaScript and preview it inside Android WebView.
- Export MP4 locally using Android MediaCodec with an EGL/OpenGL ES input Surface.
- Hardware encoder candidates are preferred; the app checks the requested dimensions/FPS and also attempts encoder configuration before reporting unsupported.
- H.264 / AVC and H.265 / HEVC selection.
- 720p, 1080p, 2K, 4K and custom dimensions.
- Aspect ratios: 16:9, 9:16, 1:1, 4:5, 21:9 and custom.
- Custom FPS (1–60) and video bitrate (1–100 Mbps).
- Quick presets per setting and global Fast / Balanced / High Detail presets.
- Optional GitHub Actions rendering if a device codec cannot perform the selected export.

## Local render pipeline

1. Android WebView renders the HTML/CSS/JavaScript scene at the selected output size.
2. The frame is drawn into a reusable ARGB bitmap.
3. OpenGL ES/EGL uploads and draws the frame to the encoder input Surface.
4. MediaCodec encodes the frames into MP4 using MediaMuxer.

The Surface encoder path removes the application's manual YUV conversion and CPU-fed MediaCodec input buffers. WebView frame capture and bitmap-to-GL upload still consume memory and CPU time; 4K throughput depends on the device, its available codecs, frame rate, bitrate, and the complexity of the HTML animation.

The app checks actual codec capabilities and attempts encoder configuration. A successful GitHub Actions build only proves that the APK compiles; it does not prove a particular phone can export 4K. The POCO M5 still needs an on-device runtime test. Do not treat 4K hardware encoding as guaranteed unless the encoder is accepted and the resulting MP4 is verified.

## Reference technology

The supplied converter APK contains FFmpegKit/FFmpeg libraries and LiTr native code (`liblitr-jni.so`). LiTr is an open-source Android transcoding library that uses MediaCodec and OpenGL for hardware-accelerated transformations. This app's HTML-scene path uses the corresponding Surface + EGL approach directly because it needs to render live HTML frames rather than transcode a pre-existing media track. We do not copy proprietary binaries from the reference APK.

LiTr upstream: https://github.com/linkedin/LiTr

## Build APK

Push to GitHub. The **Android APK** workflow compiles a debug APK and uploads it as an Actions artifact.

## Optional cloud render

The app can dispatch `.github/workflows/cloud-render.yml` with a fine-grained GitHub token having **Actions: Read and write** for this repository. The token is used in memory for the dispatch request and is not saved by the app. Cloud rendering uses Chromium + FFmpeg on GitHub Actions and uploads the MP4 as a short-lived artifact.

## Important

- The APK is a debug build for testing, not a signed Play Store release.
- HTML input is kept locally in app preferences. External resources referenced by HTML still need network access.
- CSS Web Animations can be time-seeked for frame capture. Arbitrary JavaScript loops using timers/requestAnimationFrame may not be perfectly deterministic and should use the `danzku:frame` event or `window.__DANZKU_RENDER_TIME__` for frame-based animation.

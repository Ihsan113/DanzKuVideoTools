# DanzKu Motion Studio

A simple Android HTML/CSS/JavaScript-to-MP4 studio.

## First version
- Edit HTML/CSS/JavaScript and preview it in an Android WebView.
- Render MP4 locally through Android MediaCodec. The app checks the actual encoder's supported dimensions and input formats instead of assuming a resolution works.
- Render 4K on GitHub Actions with Chromium + FFmpeg (software H.264), then download the artifact from the Actions run.
- No license system. Cloud rendering uses your own GitHub token with Actions: Read and write for this repository. The app keeps the token in memory and does not save it.

## Build APK
Push to GitHub. The **Android APK** workflow builds a debug APK and uploads it as an Actions artifact.

## Cloud render
The app sends the HTML source to `.github/workflows/cloud-render.yml` using the GitHub `workflow_dispatch` API. Create a fine-grained token for this repository with **Actions: Read and write**. The 4K render is performed by FFmpeg on the GitHub-hosted runner and uploaded as a 7-day artifact. The app opens the workflow page after dispatch.

## Notes
- Local MP4 export depends on codecs reported by the Android device. It is not guaranteed that every phone codec can encode every resolution.
- 4K cloud output is 3840×2160 H.264 MP4 at 30 fps.
- Keep HTML input reasonably small; workflow dispatch inputs have a payload-size limit.

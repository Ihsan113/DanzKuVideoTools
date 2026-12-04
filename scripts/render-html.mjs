import fs from "node:fs/promises";
import path from "node:path";
import { pathToFileURL } from "node:url";
import { chromium } from "playwright";

const width = Number(process.env.WIDTH || "3840");
const height = Number(process.env.HEIGHT || "2160");
const fps = Number(process.env.FPS || "30");
const duration = Number(process.env.DURATION || "10");

if (!Number.isInteger(width) || !Number.isInteger(height) ||
    width < 320 || height < 320 || width > 7680 || height > 7680 ||
    width % 2 !== 0 || height % 2 !== 0) {
  throw new Error("Width/height must be even integers between 320 and 7680");
}
if (!Number.isInteger(fps) || fps < 1 || fps > 60) {
  throw new Error("FPS must be between 1 and 60");
}
if (!Number.isInteger(duration) || duration < 1 || duration > 30) {
  throw new Error("Duration must be between 1 and 30 seconds");
}

const htmlPath = path.resolve("work/index.html");
const framesDir = path.resolve("work/frames");
await fs.mkdir(framesDir, { recursive: true });

const browser = await chromium.launch({
  headless: true,
  args: ["--no-sandbox", "--disable-dev-shm-usage", "--disable-gpu-sandbox"]
});

try {
  const page = await browser.newPage({
    viewport: { width, height },
    deviceScaleFactor: 1,
    isMobile: false,
    reducedMotion: "no-preference"
  });
  page.setDefaultTimeout(30_000);
  await page.goto(pathToFileURL(htmlPath).href, { waitUntil: "load", timeout: 30_000 });
  await page.waitForTimeout(350);

  const frameCount = duration * fps;
  for (let frame = 0; frame < frameCount; frame += 1) {
    const timeSeconds = frame / fps;
    await page.evaluate(async (time) => {
      document.getAnimations({ subtree: true }).forEach((animation) => {
        try {
          animation.pause();
          animation.currentTime = time * 1000;
        } catch { /* Non-seekable browser animation. */ }
      });
      window.__DANZKU_RENDER_TIME__ = time;
      window.dispatchEvent(new CustomEvent("danzku:frame", { detail: { time } }));
      await new Promise((resolve) => requestAnimationFrame(resolve));
    }, timeSeconds);

    const file = path.join(framesDir, String(frame + 1).padStart(6, "0") + ".jpg");
    await page.screenshot({ path: file, type: "jpeg", quality: 93, animations: "allow" });
    if ((frame + 1) % fps === 0 || frame === frameCount - 1) {
      process.stdout.write("Captured " + (frame + 1) + "/" + frameCount + " frames\n");
    }
  }
} finally {
  await browser.close();
}

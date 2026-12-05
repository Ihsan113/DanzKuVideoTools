# DanzKu Motion Studio — Roadmap Redesign UI/UX/HUD (iOS Blue-Black · CapCut/AE Flow)

> Dokumen ini adalah sumber kebenaran untuk pekerjaan redesign UI/UX/HUD. Jika sesi terputus (limit habis), baca file ini terlebih dahulu, cek **Progress Log** & checklist fase, lalu lanjutkan dari fase yang belum selesai.

Base: `DanzKuVideoTools-main` v0.10.1 (versionCode 20) → Target: **v0.10.2 (versionCode 21)**

---

## 1. Aturan Main (WAJIB Dipatuhi)
1. **Fokus hanya UI/UX/HUD & alur tampilan.** Tidak ada fitur baru atau tombol yang aksinya tidak ada di base APK.
2. **Pipeline render bawaan TIDAK disentuh.** File berikut dilarang diubah:
   - `VideoRenderer.kt`
   - `SoftwareFallbackRenderer.kt`
   - `WebViewSurfaceCapture.kt`
   - `WebViewFrameCapture.kt`
   - `WebViewImageReaderCapture.kt`
   - `PresentationWebViewLifecycle.kt`
   - `MotionProjectSettings.kt`
   - `AndroidManifest.xml`
3. **Logika di `MainActivity.kt` dilarang diubah:** `renderLocal()`, `saveVideo()`, `refreshPreview()`, `injectProjectSettingsIntoHtml()`, `applyProjectSettingsToPreview()`, `seekPreviewAnimation()`, `dispatchPreviewFrame()`, `resolveSize()`, `getFps()`, `getBitrate()`, `getCodec()`, validasi HTML, `buildResponsivePrompt()`, history/prefs.
4. **Invarian UI yang dijaga:**
   - WebView `preview` tetap anak dari `previewViewport` di Editor.
   - Semua halaman tetap di `screenHost` dengan `View.INVISIBLE` (bukan `GONE`).
   - Semua `lateinit` field tetap diinisialisasi di `build*Page()` yang sama.
   - `navigateTo()` mengakses child nav via indeks (`getChildAt(0)` ikon, `getChildAt(2)` label).
   - `refreshPresetSelection()` mengakses child tile preset via indeks.
   - `addChoiceGroup` / `setChoice` / `groupButtons` tetap mempertahankan kontraknya.

---

## 2. Design Tokens — Tema Biru-Hitam Style iOS
| Token | Nilai Hex | RGB | Kegunaan |
|-------|-----------|-----|----------|
| `background` | `#050811` | `(5, 8, 17)` | Latar utama Obsidian Black |
| `cardColor` | `#0E1525` | `(14, 21, 37)` | Kartu iOS Dark Elevated |
| `fieldColor` | `#090E1A` | `(9, 14, 26)` | Input & console field |
| `surfaceHigh` | `#162138` | `(22, 33, 56)` | Chip nonaktif & tombol sekunder |
| `strokeColor` | `#223252` | `(34, 50, 82)` | Garis hairline 1dp iOS |
| `accent` | `#0A84FF` | `(10, 132, 255)` | iOS System Blue utama |
| `accentEnd` | `#38BDF8` | `(56, 189, 248)` | Gradient highlight Sky Blue |
| `accentOn` | `#FFFFFF` | `(255, 255, 255)` | Teks di atas tombol biru |
| `accentDim` | `#0F2A4F` | `(15, 42, 79)` | Latar pill aktif |
| `textPrimary` | `#F8FAFC` | `(248, 250, 252)` | Teks utama putih bersih |
| `textSecondary` | `#94A3B8` | `(148, 163, 184)` | Teks sekunder iOS slate |
| `warn` | `#FFD60A` | `(255, 214, 10)` | iOS Amber (Quality preset) |
| `danger` | `#FF453A` | `(255, 69, 58)` | iOS Red (Error/Hapus) |

---

## 3. Fase Kerja
- [x] **Fase 0 — Analisis & Roadmap** (`UI_UX_ROADMAP.md` + `artifacts/planner/task.md`)
- [x] **Fase 1 — Fondasi Tema iOS Biru-Hitam:** `styles.xml`, `RingProgressView.kt`, token warna & helper pill/card iOS di `MainActivity.kt`
- [x] **Fase 2 — Kerangka Studio:** Top Bar iOS, Bottom Nav docked pill, Splash Overlay biru-hitam, Render Overlay iOS modal, Fullscreen Cinema HUD
- [x] **Fase 3 — Home Hub (CapCut Style):** Hero card proyek baru, Quick Workflow grid, One-Tap Presets, Recent renders
- [x] **Fase 4 — Editor HUD (CapCut / AE Mobile Style):** Monitor preview dengan reticle biru, transport scrubber, kartu inspektor Kanvas/Timing/HTML
- [x] **Fase 5 — Prompt, Export, Proyek & Settings:** Penyelarasan penuh tema biru-hitam iOS & bump `v0.10.2`
- [x] **Fase 6 — Verifikasi & Packaging ZIP:** Cek file terlarang tidak berubah, cek sintaks Kotlin, paketkan `DanzKuVideoTools-0.10.2-ios-blue.zip`

---

## 4. Progress Log
| Tanggal | Catatan |
|---------|---------|
| 2026-12-05 | Memulai perombakan menyeluruh ke Tema Biru-Hitam Style iOS dengan alur HUD modern ala CapCut/InShot/After Effects (tanpa menyentuh pipeline render). |
| 2026-12-05 | Selesai: `styles.xml`, `RingProgressView.kt`, `MainActivity.kt` (token biru-hitam iOS, pill nav & button, cinema HUD reticle biru, overlay & dialog biru-hitam), bump `v0.10.2` (versionCode 21). File pipeline render terkonfirmasi tidak tersentuh. |
| 2026-12-05 | Rombak layout & flow ke gaya CapCut iOS: Home Hub (+ Proyek Baru biru gradien + 4-ikon quick bar sejajar), Editor HUD (Monitor cinema 292dp + Transport scrubber + 4-tab docked inspector Kanvas/Latar/Waktu/Kode tanpa perlu scroll panjang). |
| 2026-12-05 | Flow penuh gaya CapCut/Ref: Bottom Nav 5 item (Home, Prompt, + Buat Proyek sheet nama proyek, Proyek, Atur); Editor & Export Settings full-screen (tanpa topBar/bottomNav); Resolusi dipindah ke Export Settings; Toolbar Editor memakai iOS Slide-up Bottom Sheets (Rasio, Latar, Waktu, Kode). Catatan: Background Transparan/Alpha belum ada di pipeline render (saat ini Original/Solid/Green Screen). |
| 2026-12-05 | Rombak total Editor menjadi full-screen non-scroll flex layout (`LinearLayout` 100% tinggi layar): Header minimal (`←`, Nama Proyek, Rasio, `Ekspor`), Canvas Monitor `weight=1f` dengan `updatePreviewViewport()` memakai tinggi stage dinamis, Transport & Scrubber strip ringkas, dan Bottom Tool Bar (`Kanvas`, `Latar`, `Waktu`, `Kode`) dengan slide-up Bottom Sheet ber-backdrop ringan agar preview tetap terlihat saat diedit. |

## 5. Arsitektur Alur Draft & Proyek (v0.10.3)
- **Penyimpanan Draft Per-Proyek (`prefs["project_drafts"]`):** Setiap proyek menyimpan `id`, `name`, `html`, `settings` (`MotionProjectSettings`), dan `updatedAt`.
- **Buat Proyek Baru (`+` / Home):** Mengisi nama proyek & rasio -> membuat `currentDraftId` baru dengan `sampleHtml` (atau impor `.html`), lalu masuk ke Editor full-screen.
- **Auto-Save Draft:** Perubahan kode HTML, rasio, latar, durasi, kecepatan, dan saat keluar Editor otomatis tersimpan ke draft aktif.
- **Halaman Proyek (`Semua` | `Draft` | `Video`):** Filter ala referensi #7 agar pengguna bisa melanjutkan edit draft kapan saja atau memutar hasil video ekspor.
| 2026-12-05 | v0.10.3 selesai: Sistem Draft per-proyek (`readDrafts`, `saveCurrentDraft`, `openDraft`, `deleteDraft`), auto-save saat ubah pengaturan/keluar Editor, filter `Semua | Draft | Video` di Proyek, dan kartu Draft/Video terbaru di Home. |
| 2026-12-05 | v0.10.4 selesai: Palet Charcoal-Slate & Pro Blue yang kalem, tombol ikon Play/Pause + `TimelineFilmstripView`, slider kecepatan `0.25×–4.00×`, `HsvColorPickerView` modern, ikon bentuk visual tiap Aspect Ratio, Fullscreen Preview minimalis, serta pemindahan `Salin log` & `Simpan log .txt` ke Render Overlay. |
| 2026-12-05 | v0.10.5 selesai: Preview langsung tanpa reload WebView (`applyProjectSettingsToPreview`), mekanisme Commit saat tekan `✓` / Revert saat batal, tombol Undo (`↶`) & Redo (`↷`) menggantikan Reset/Refresh, perbaikan bug Green Screen selalu `#00FF00` + simpan `lastSolidColor`, serta penghapusan `statusCard` dari halaman Ekspor. |
| 2026-12-05 | v0.10.6 selesai: Halaman Prompt AI disederhanakan (hanya kartu salin prompt & preview isi prompt master), serta `buildResponsivePrompt()` diubah agar AI menanyakan form singkat ke pengguna (topik, gaya/latar, resolusi/rasio, durasi) sebelum membuat HTML. |
| 2026-12-05 | v0.10.7 selesai: Tombol Editor & Ekspor di Beranda membuka Bottom Sheet pilih Draft, Preset cepat dipindah ke Bottom Sheet Buat Proyek Baru, tombol Impor di Beranda meminta nama proyek dulu, serta validasi nama proyek unik (peringatan jika duplikat). |
| 2026-12-05 | v0.10.8 selesai: Mode `Original` diganti `Transparent` (Alpha). Preview memakai `CheckerboardDrawable`, HTML diinjeksi `background: transparent !important`, dan ekspor otomatis memakai PNG Alpha + WebM VP9 `yuva420p` (`-auto-alt-ref 0`) atau MOV ProRes 4444 `yuva444p10le` tanpa mengubah jalur render biasa. |
| 2026-12-05 | v0.10.9 selesai: Perbaikan bug duplikasi nama & sisa HTML proyek yang sudah dihapus (`saveCurrentDraft` tidak lagi membuat draft hantu saat `currentDraftId` kosong, `deleteDraft` membersihkan state editor & prefs, `commitNewProject` mengisolasi state sebelum `applyPreset`, dan `onActivityResult` langsung menyimpan HTML impor ke draft aktif). |
| 2026-12-05 | v0.11.0 selesai: Sistem lisensi token (`LicenseManager.kt`), kartu paket lisensi di Home (mengarah ke WA `6283174042483`), input & cek token + info Device ID/SHA-1 di Pengaturan, variabel GitHub Actions (`DANZKU_LICENSE_URL`, `DANZKU_WA_NUMBER`, `DANZKU_APK_SHA1`), dan gate ekspor. |

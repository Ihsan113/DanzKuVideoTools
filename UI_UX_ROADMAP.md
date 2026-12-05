# DanzKu Motion Studio — Roadmap Redesign UI/UX/HUD

> File ini adalah sumber kebenaran untuk pekerjaan redesign. Kalau sesi terputus
> (limit habis), baca file ini dulu, lihat bagian **Progress Log** dan centang
> fase, lalu lanjut dari fase pertama yang belum selesai.

Base: `DanzKuVideoTools-main` v0.10.1 (versionCode 20)
Referensi desain: gambar "DanzKu Motion Studio" 8 layar (Splash, Home, Editor,
Export Settings, Rendering, Result, My Projects, Advanced Tools)

---

## 1. Aturan main (WAJIB dibaca sebelum menyentuh kode)

1. **Fokus hanya UI/UX/HUD.** Tidak ada fitur baru, tidak ada tombol yang aksinya
   tidak sudah ada di base APK.
2. **Pipeline render bawaan TIDAK disentuh.** Sudah stabil. File berikut dilarang
   diubah sama sekali:
   - `VideoRenderer.kt`
   - `SoftwareFallbackRenderer.kt`
   - `WebViewSurfaceCapture.kt`
   - `WebViewFrameCapture.kt`
   - `WebViewImageReaderCapture.kt`
   - `PresentationWebViewLifecycle.kt`
   - `MotionProjectSettings.kt`
   - `app/build.gradle.kts`, `AndroidManifest.xml` (kecuali tema, lihat Fase 1)
3. **Di `MainActivity.kt`, bagian logika dilarang diubah:** `renderLocal()`,
   `saveVideo()`, `refreshPreview()`, `injectProjectSettingsIntoHtml()`,
   `applyProjectSettingsToPreview()`, `seekPreviewAnimation()`, `dispatchPreviewFrame()`,
   `resolveSize()`, `getFps()`, `getBitrate()`, `getCodec()`, validasi HTML,
   prompt builder (`buildResponsivePrompt`), history/prefs.
4. **Invarian yang harus dijaga supaya render tetap jalan:**
   - WebView `preview` tetap anak dari `previewViewport` di dalam halaman Editor.
     Renderer memakai instance ini.
   - Semua halaman tetap ada di `screenHost` dengan `INVISIBLE` (bukan `GONE`),
     supaya WebView tetap ter-layout.
   - Semua field `lateinit` (editor, timeline, durationSeek, bitrateInput, dst.)
     tetap dibuat di fungsi `build*Page()` yang sama.
   - `navigateTo()` membaca child nav lewat index (`getChildAt(0)` ikon,
     `getChildAt(2)` label). Struktur item nav tidak boleh berubah.
   - `refreshPresetSelection()` membaca child tile preset lewat index.
   - `addChoiceGroup` / `setChoice` / `groupButtons` tetap kontraknya.
5. Setiap perubahan harus bisa dibandingkan dengan snapshot asli
   (`orig_snapshot/`) lewat `diff`.

---

## 2. Pemetaan referensi → fitur yang SUDAH ada di base

| # | Layar referensi | Padanan di base APK | Keputusan |
|---|-----------------|---------------------|-----------|
| 1 | Splash Screen | Tidak ada | Tambah overlay splash singkat (visual saja, tanpa logika) |
| 2 | Home | `buildHomePage()` | Redesign. Isi tile tetap: Editor HTML, Render lokal, Impor HTML, Pengaturan, Prompt AI, preset Fast/Balanced/Quality, riwayat terakhir |
| 3 | Editor | `buildEditorPage()` | Redesign tata letak: preview, transport, timeline, lalu kartu pengaturan. Tombol Ekspor di header memakai aksi `navigateTo("export")` yang sudah ada |
| 4 | Export Settings | `buildExportPage()` | Restyle chip, kartu, tombol utama. Opsi tetap |
| 5 | Rendering | Kartu status + progress di Export | Overlay progres melingkar, membaca `progress` dan `status` yang sudah ada |
| 6 | Result | Toast + status "Selesai" | Layar hasil memakai `openHistoryItem` yang sudah ada |
| 7 | My Projects | `buildProjectsPage()` | Restyle daftar riwayat |
| 8 | Advanced Tools (AI Motion, AI Upscale, Green Screen, Video Template) | Tidak ada di base | **Tidak dibuat.** Padanan terdekat yang ada: halaman Prompt AI dan opsi Green Screen di Editor, keduanya hanya di-restyle |

Elemen referensi yang sengaja **tidak** diikuti karena tidak ada di base:
tab filter All/Video/Draft, ikon search dan menu di My Projects, tombol Share dan
Open Folder di hasil, tombol bantuan (?) di Editor, tab Template dan Profile di
bottom nav, toggle "Save to Gallery", opsi 4K yang disamarkan per-perangkat.

Bottom nav tetap 5 item sesuai base: Beranda, Editor, Prompt, Ekspor, Proyek.

---

## 3. Design tokens (dari referensi)

Tema gelap hijau-teal (menggantikan navy + cyan lama).

| Token | Nilai | Dipakai untuk |
|-------|-------|---------------|
| background | `#0A1210` | latar halaman |
| surface | `#111C18` | kartu |
| surfaceHigh | `#18271F` | kartu terangkat, chip nonaktif |
| field | `#0D1714` | input |
| stroke | `#1F332B` | garis tipis |
| accent | `#1FD1A1` | aksen utama, tombol utama, nav aktif |
| accentDim | `#123D31` | latar chip/nav aktif |
| textPrimary | `#EAF6F1` | teks utama |
| textSecondary | `#8CA79C` | teks sekunder |
| warn | `#FFCD70` | preset Quality |
| danger | `#FF8499` | hapus, error |

Radius: kartu 18dp, tombol 14dp, chip 12dp. Jarak antar kartu 12dp.
Tinggi minimum target sentuh 40dp.

---

## 4. Fase kerja

- [x] **Fase 0 — Analisis & dokumen** (file ini, snapshot asli)
- [x] **Fase 1 — Fondasi visual:** token warna, tema XML, helper (`card`, `button`,
      `smallTextButton`, `label`, `addChoiceGroup`, field, seekbar, progress)
- [x] **Fase 2 — Kerangka:** top bar, bottom nav, splash overlay
- [x] **Fase 3 — Home**
- [x] **Fase 4 — Editor** (preview, transport, timeline, kartu pengaturan, source HTML)
- [x] **Fase 5 — Prompt, Export, Proyek, Pengaturan**
- [x] **Fase 6 — Overlay Rendering + layar Hasil**
- [x] **Fase 7 — Preview layar penuh** (restyle dialog)
- [~] **Fase 8 — Verifikasi (sebagian):** diff terhadap snapshot, cek file terlarang tidak berubah,
      cek kompilasi sejauh toolchain tersedia, checklist uji di perangkat

---

## 5. Checklist uji di perangkat (wajib sebelum rilis)

Sandbox ini tidak punya Android SDK, jadi build dan uji render harus dilakukan
lewat GitHub Actions dan HP.

- [ ] Build GitHub Actions hijau
- [ ] Splash tampil lalu hilang, tidak menahan sentuhan
- [ ] 5 tab nav berpindah normal, tab aktif jelas
- [ ] Editor: preview tampil, Play/Pause/Reset jalan, timeline bisa digeser
- [ ] Editor: ganti resolusi, rasio, background, durasi, kecepatan menyinkronkan preview
- [ ] Impor HTML, Hapus kode, Edit kode, Terapkan ke preview jalan
- [ ] Export: format, codec, FPS, bitrate, engine memilih nilai yang benar
- [ ] Render MP4 mode Auto selesai, file muncul di Movies/DanzKu Motion Studio
- [ ] Render mode Software dan Hardware masing-masing selesai
- [ ] Overlay rendering menampilkan persen yang sama dengan log
- [ ] Layar hasil: Putar video membuka video yang baru dirender
- [ ] Gagal render menampilkan pesan error dan overlay bisa ditutup
- [ ] Proyek: daftar tampil, buka video, hapus riwayat jalan
- [ ] Layar penuh preview: buka, Play, Reset, geser timeline, tutup
- [ ] Rotasi/keyboard muncul tidak merusak layout (adjustResize)
- [ ] Layar kecil (360dp lebar) tidak ada teks terpotong

---

## 6. Progress Log

| Tanggal | Catatan |
|---------|---------|
| 2026-12-05 | Fase 1-7 selesai. Diff terhadap snapshot: 7 file renderer + gradle + manifest identik; 43 fungsi logika di `MainActivity.kt` identik. Kompilasi Kotlin lulus di sandbox (android-35 jar + stub FFmpegKit). Tersisa: build GitHub Actions dan uji di HP (checklist bagian 5). |
| 2026-12-05 | Analisis selesai: UI dibangun programatik di `MainActivity.kt` (3.932 baris), tidak ada layout XML. Snapshot asli disimpan. Roadmap ditulis. |

---

## 7. Daftar perubahan file

| File | Perubahan |
|------|-----------|
| `MainActivity.kt` | Token warna, helper tampilan (`card`, `button`, chip, field, ripple), top bar, bottom nav, splash, Home, Editor (3 kartu pengaturan), Prompt/Export/Proyek/Pengaturan, overlay render + hasil, handler Back saat render |
| `RingProgressView.kt` (baru) | View lingkaran progres untuk overlay render (hanya menggambar nilai yang diberikan) |
| `res/values/styles.xml` | Warna aksen, status bar, nav bar, window background ke tema hijau-teal |
| `README.md` | Catatan redesign UI |
| `UI_UX_ROADMAP.md` (baru) | Dokumen ini |

## 8. Catatan perilaku yang berubah (semua murni UI)

- Tombol Back saat render berjalan menampilkan toast "Render sedang berjalan"
  dan tidak menutup aplikasi (sebelumnya langsung keluar dan mematikan render).
  Setelah render selesai, Back menutup layar hasil.
- Splash tampil sekitar 1,4 detik saat aplikasi dibuka.
- Tombol "Ekspor" di header Editor memakai aksi yang sama dengan tombol
  "Lanjut ke pengaturan ekspor" yang sudah ada.
- Tile Home disusun ulang: Prompt AI, Editor HTML, Impor HTML, Render lokal,
  lalu Pengaturan. Semua aksinya sama dengan sebelumnya.

## 9. Ide lanjutan (belum dikerjakan, di luar scope)

- Thumbnail video di daftar Proyek (butuh `MediaMetadataRetriever`, itu logika baru).
- Tab filter dan pencarian di Proyek.
- Layar Advanced Tools. Tidak ada fiturnya di base APK.

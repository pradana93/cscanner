# CScanner

Aplikasi pemindai dokumen **native Android**, **100% offline**, **tanpa iklan**, **tanpa upload**.
Nama & branding sendiri — bukan klon visual CamScanner.

## Prinsip

- 🔒 **Privasi total** — `AndroidManifest.xml` **tidak** mendeklarasikan izin `INTERNET`.
  Tidak ada analytics, tidak ada ad SDK, tidak ada backend.
- ⚡ **On-device** — crop, filter, PDF, dan OCR semuanya jalan di HP.
- 🪶 **Ringan** — tanpa OpenCV/native lib besar (APK ~10–15 MB termasuk model OCR).

## Fitur

| Fitur | Status |
|---|---|
| Kamera dokumen (CameraX) | ✅ |
| Deteksi tepi otomatis (Sobel) | ✅ |
| Koreksi 4 sudut (drag) | ✅ |
| Putar halaman | ✅ |
| Filter: Asli / Magic Color / Abu-abu / Hitam Putih / Tingkatkan | ✅ |
| Multi-halaman | ✅ |
| Ekspor multi-halaman PDF (A4) | ✅ |
| Bagikan PDF (FileProvider) | ✅ |
| Impor dari galeri (Photo Picker) | ✅ |
| OCR offline (ML Kit Latin bundled) | ✅ |
| Daftar dokumen + thumbnail | ✅ |
| Rename / hapus dokumen | 🚧 (hapus tersedia di repository; UI belum) |
| Annotate / tanda tangan | 🚧 roadmap |
| Upload / cloud | ❌ sengaja tidak ada |

## Tech stack

- Kotlin 2.0, Jetpack Compose (Material 3), Navigation Compose
- CameraX 1.4
- ML Kit Text Recognition (bundled Latin) — offline
- `android.graphics.pdf.PdfDocument` — pembuat PDF native, tanpa library eksternal
- minSdk 26 · targetSdk 35 · JVM 17

## Struktur

```
app/src/main/java/com/cscanner/app/
├── CScannerApp.kt              Application
├── MainActivity.kt             NavHost + wiring
├── camera/CameraController.kt  CameraX wrapper
├── data/
│   ├── Models.kt               ScannedPage, ScanDocument, PageFilter
│   └── StorageRepository.kt    file layout di filesDir
├── imaging/
│   ├── ImageProcessor.kt       crop/perspective, filter, rotate
│   └── EdgeDetector.kt         Sobel + proyeksi energi
├── ocr/OcrEngine.kt            ML Kit offline
├── pdf/PdfBuilder.kt           multi-page A4 PDF
├── ui/
│   ├── ScannerViewModel.kt     state + pipeline
│   ├── component/              DocumentCard, Buttons
│   ├── screen/                 Home, Camera, Editor, Review
│   └── theme/Theme.kt
└── util/BitmapLoader.kt        decode + EXIF rotate + downscale
```

## Penyimpanan

Semua data privat di `filesDir/scans/<docId>/page_N.jpg`.
Ekspor PDF ke `Download/CScanner/` lalu dibagikan lewat FileProvider.

## Build

Butuh **JDK 17** dan **Android SDK 35**.

```bash
# buka folder ini di Android Studio (Ladybug+) → Sync → Run
# atau lewat CLI setelah SDK terpasang:
./gradlew :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`

## Keterbatasan yang diketahui

1. **Perspective warp** memakai affine/quasi-warp via Canvas (bukan projective
   penuh). Hasil baik untuk dokumen yang cukup rata; kalau perlu presisi penuh,
   rencananya pakai native homography (lihat `ImagingPlan.md`).
2. **OCR Latin** paling akurat untuk teks cetak horizontal. Tulisan tangan & miring
   terbatas.
3. Auto-detect tepi bekerja baik di latar kontras; untuk latar ramai pengguna
   bisa geser 4 titik manual.

## Prinsip legal

- Nama, ikon, dan warna adalah milik proyek ini.
- Tidak menyalin aset, ikon, atau branding CamScanner.

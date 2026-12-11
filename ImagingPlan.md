# ImagingPlan — dari affine ke homography penuh

## Kondisi sekarang

`ImageProcessor.cropPerspective` mengambil bounding box quad di ruang sumber lalu
menggambar rect→rect. Ini **bukan** projective warp sejati.

Konsekuensi:
- Dokumen yang hampir tegak lurus kamera: hasil bagus.
- Sudut miring besar (perspektif kuat): masih ada kemiringan sisa.

## Opsi upgrade (urut dari termurah)

### 1. Java homography per-piksel (tanpa native)
Implementasi 8-DOF homography solve (untuk 4 pasangan titik) + sampling bilinear.
Kerja: ~150 baris, kecepatan cukup untuk gambar ≤ 2200 px di background thread
(~150–400 ms). Tidak ada dependency baru.

Rumus: selesaikan sistem 8×8 `A·h = b`, lalu untuk setiap piksel output,
petakan balik lewat `H⁻¹` dan ambil sampel bilinear.

**Rekomendasi: ini jalannya.**

### 2. GPU (OpenGL ES / RuntimeShader Android 13+)
Warp real-time di preview. Lebih rumit (shader + pipeline), cocok kalau nanti ada
mode "live detection".

### 3. OpenCV Android
Paling akurat (`warpPerspective`, `findContours`). Tapi:
- +20 MB APK
- butuh NDK
- Overhead build

Disimpan sebagai opsi kalau kualitas perlu dinaikkan drastis.

## Roadmap fitur berikutnya

1. Homography penuh (opsi 1)
2. Rename & multi-select hapus dokumen di Home
3. Annotate: tanda tangan, teks, highlight (Compose Canvas overlay + flatten)
4. Reorder halaman (drag & drop di Review)
5. Preset ukuran kertas (A4 / Letter / auto)
6. Kompresi JPEG adaptif per halaman (target ukuran PDF)
7. Watermark opsional (teks ringan)
8. Ekspor JPG per halaman + ZIP

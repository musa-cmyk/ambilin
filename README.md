<p align="center"><img src="docs/gambar/banner.webp" width="100%" alt="Ambilin di laptop Windows dan HP Android"></p>

<p align="center">
  <a href="https://github.com/musa-cmyk/ambilin/releases/latest/download/Ambilin.apk"><img src="docs/gambar/tombol-android.webp" height="62" alt="Unduh untuk Android"></a>
  &nbsp;
  <a href="https://github.com/musa-cmyk/ambilin/releases/latest"><img src="docs/gambar/tombol-windows.webp" height="62" alt="Unduh untuk Windows"></a>
</p>

# Ambilin

Ambil video, audio, dan foto dari YouTube, TikTok, Instagram, Facebook, X, Threads, Pinterest, dan kanal publik Telegram. Gratis, tanpa iklan, dan open source.

Dibuat oleh **musa-cmyk · Ruang Digital** · [Dukung pengembangan](https://saweria.co/pixeldev) · [Lisensi GPL-3.0-or-later + NOTICE](#lisensi)

## Cara pakai

| 1. Tempel link | 2. Pilih kualitas | 3. Tunggu selesai | 4. Buka hasilnya |
|:---:|:---:|:---:|:---:|
| <img src="docs/gambar/hp-1-tempel.webp" width="200" alt="Link sudah ditempel dan video dikenali"> | <img src="docs/gambar/hp-2-pilih.webp" width="200" alt="Pilihan format dan kualitas beserta ukurannya"> | <img src="docs/gambar/hp-3-unduh.webp" width="200" alt="Unduhan berjalan di antrean"> | <img src="docs/gambar/hp-4-hasil.webp" width="200" alt="Video tersimpan di tab Hasil"> |
| Atau tekan **Bagikan → Ambilin** dari aplikasi sosmed | Ukuran berkas terlihat sebelum mengunduh | Link berikutnya bisa langsung ditambahkan | Tersimpan di **Download/Ambilin** |

## Tampilan di laptop

| Tema terang | Tema gelap |
|:---:|:---:|
| <img src="docs/gambar/laptop-terang.webp" alt="Ambilin di laptop, tema terang"> | <img src="docs/gambar/laptop-gelap.webp" alt="Ambilin di laptop, tema gelap"> |

<sub>Layar diambil dari aplikasinya langsung. Video "Daur Air" adalah contoh buatan sendiri.</sub>

## Fitur

| | HP Android | Laptop Windows |
|---|---|---|
| Format | MP4, MP3, M4A, Asli, foto | MP4, MP3, M4A, Asli, foto |
| Kualitas | Video Terbaik–144p, MP3 320/192/128 kbps | Video Terbaik/4K–144p, MP3 320/192/128 kbps |
| Perkiraan ukuran sebelum mengunduh | Ada | Ada |
| Sekali ketuk: Bahan ajar, Hemat kuota, Audio saja | Ada | Ada |
| Antrean & banyak link sekaligus | Ada | Ada |
| Potong bagian video/audio | Ada | Ada |
| Subtitle (tanam / .srt) | Ada | Indonesia & Inggris |
| Pilih item dari playlist | Ada | Ada |
| Foto & carousel | Ada | Ada |
| Notifikasi saat selesai | Ada, unduhan jalan di latar belakang | Ada |
| Isi link otomatis | Bagikan → Ambilin | dari link yang baru disalin |
| Galeri hasil | Tab Hasil | Riwayat (Buka / Folder) |
| Thumbnail & caption + sumber (.txt) | Ada | Belum |
| Unduh hanya Wi-Fi, folder per platform | Ada | Belum |
| Login IG/FB/X | Di dalam aplikasi | lewat login browser (Firefox paling andal) |
| Tema gelap/terang | Ada | Ada |
| Bagikan aplikasi ke teman (APK atau link) | Ada | Belum |
| Update dari dalam aplikasi | Ada | Ada |

## Memasang di HP

1. Ketuk tombol **Unduh untuk Android** di atas. Berkasnya cocok untuk hampir semua HP sekarang.
2. Kalau gagal dipasang, ambil `Ambilin-HP-universal-….apk` di [Releases](../../releases/latest).
3. Buka file APK-nya, lalu izinkan **Instal dari sumber ini**.
4. Saat pertama dibuka, Ambilin menyiapkan mesin unduhnya selama beberapa detik.

Cara tercepat memakainya: di TikTok, Instagram, atau YouTube tekan **Bagikan → Ambilin**. Link langsung masuk dan diperiksa.
Semua hasil tersimpan di **Download/Ambilin**.

## Memasang di laptop

1. Unduh **`Ambilin-Laptop-Setup-….exe`** dari [Releases terbaru](../../releases/latest).
2. Jalankan installer-nya. Kalau muncul peringatan *Windows melindungi PC Anda*, klik **Info selengkapnya → Tetap jalankan**
   (muncul karena installer belum bersertifikat berbayar).
3. Buka **Ambilin** dari Start Menu. Ambilin terbuka di jendelanya sendiri seperti aplikasi biasa, tanpa browser dan tanpa jendela hitam.

Installer sekitar 27 MB; setelah terpasang sekitar 35 MB. Tidak perlu hak admin. Ambilin terpasang di `%LOCALAPPDATA%\Ambilin`,
dan mesin unduhnya (yt-dlp) memperbarui diri otomatis. Untuk versi baru, buka ikon lonceng lalu tekan **Perbarui sekarang**.
Hasil unduhan tersimpan di folder **Unduhan\Ambilin**.

> Pernah memasang versi lama (v1.0.18 ke bawah, berbasis Python)? Versi baru terpasang terpisah.
> Hapus yang lama lewat **Pengaturan Windows → Aplikasi → Ambilin → Copot pemasangan** supaya hemat ±250 MB.

Laptop memerlukan Microsoft Edge WebView2, yang sudah ada di Windows 10/11 terbaru; kalau belum ada, installer mengunduhnya sendiri.

## Cara kerja

- Mesin unduhnya [yt-dlp](https://github.com/yt-dlp/yt-dlp). Untuk sebagian foto, versi laptop mengunduh [gallery-dl](https://github.com/mikf/gallery-dl) saat pertama dibutuhkan.
- Versi laptop dibuat dengan [Tauri](https://tauri.app) (Rust). Isinya hanya yt-dlp resmi, FFmpeg ramping (±5 MB, hanya bagian yang dipakai Ambilin), dan QuickJS untuk YouTube. Karena itu ukurannya kecil.
- Versi HP memakai [youtubedl-android](https://github.com/yausername/youtubedl-android), yang membawa Python, yt-dlp, dan FFmpeg di dalam APK. Karena itu ukuran APK-nya cukup besar.
- yt-dlp memperbarui dirinya otomatis karena platform sosmed sering berubah. Kalau link yang biasanya bisa tiba-tiba gagal, buka **Pengaturan → Perbarui mesin**.

## Build sendiri

Setiap push ke `main` memicu GitHub Actions untuk membangun APK dan installer laptop, memasang installer itu di mesin Windows untuk diuji otomatis, lalu menerbitkannya di Releases.

Untuk build lokal: buka folder `android/` di Android Studio, atau jalankan `cd android && ./gradlew :app:assembleRelease`.

### Memperbarui gambar di README

1. Jalankan workflow **Potret layar untuk README** di tab Actions, lalu unduh hasilnya (`potret`). Untuk laptop, pakai `desktop-app/scripts/potret.py`.
2. Potong baris status dari gambar HP, lalu rangkai dengan `python3 docs/gambar/susun.py <folder-gambar>`.

## Dukung Proyek Ini

Ambilin gratis, tanpa iklan, dan open source. Kalau aplikasi ini membantu, dukung **pengembangannya**
(perbaikan, fitur baru, pemeliharaan) lewat **[Saweria](https://saweria.co/pixeldev)**.

Dukungan ini untuk pengembangan aplikasi, bukan bayaran untuk mengunduh konten. Tidak ada fitur yang dikunci.

<img src="desktop/static/qr_dukung.png" width="180" alt="QR Saweria">

## Info, pengumuman & pembaruan (ikon lonceng)

Aplikasi HP dan laptop membaca dua sumber, tanpa server dan tanpa pelacakan:

1. [`meta/info.json`](meta/info.json): pengumuman dan tautan donasi (dibaca dari cabang `main`).
2. Rilis terbaru di GitHub Releases: bila versinya lebih baru, muncul **"Update tersedia vX.Y.Z"**
   berisi catatan rilis dan tombol **Perbarui sekarang**. Berkas yang cocok (APK sesuai prosesor HP, atau installer laptop)
   diunduh dari Releases, dicocokkan dengan SHA-256 dari GitHub, lalu dipasang.

Aplikasi memeriksa paling sering sekali per 6 jam (atau saat menekan **Periksa sekarang**).
Kalau sedang offline, aplikasi diam saja dan memakai data terakhir. Update tidak pernah dipaksakan.

<details>
<summary><b>Menulis pengumuman</b></summary>

Tambahkan objek baru di `announcements`, lalu commit ke `main`:

```json
{
  "id": "2027-01-05-tips-subtitle",
  "type": "info",
  "title": "Tips: subtitle otomatis",
  "body": "Di Opsi tambahan, pilih Subtitle Indonesia untuk video YouTube.",
  "url": "https://github.com/musa-cmyk/ambilin",
  "date": "2027-01-05",
  "minVersion": "1.0.12",
  "maxVersion": "",
  "pinned": false
}
```

| Kolom | Keterangan |
|---|---|
| `id` | Unik dan **jangan diubah** setelah terbit (dipakai untuk status "sudah dibaca"). Pola: `TTTT-BB-HH-judul-singkat` |
| `type` | `info`, `update`, atau `penting`. **`penting`** juga muncul sekali sebagai dialog saat aplikasi dibuka |
| `title`, `body` | Judul dan isi (teks biasa) |
| `url` | Opsional; menampilkan tombol **Buka** |
| `date` | `TTTT-BB-HH`; yang terbaru tampil di atas |
| `minVersion` / `maxVersion` | Opsional; hanya tampil untuk versi terpasang dalam rentang itu (mis. `1.0.12`) |
| `pinned` | `true` = selalu di urutan teratas |

Bagian `donation` mengatur tautan di layar **Dukung Pengembang**. `trakteer` dan `github` boleh kosong;
tombolnya hanya muncul kalau diisi.

</details>

## Lisensi

Ambilin berlisensi **GNU GPL-3.0-or-later** ([LICENSE](LICENSE)) dengan **ketentuan tambahan pasal 7(b)**
di [NOTICE](NOTICE): setiap salinan atau karya turunan wajib tetap menampilkan atribusi
**"Dibuat oleh musa-cmyk · Ruang Digital"** dan tautan ke repositori ini di layar Tentang.

- Rilis sebelum perubahan ini (tag `build-1` sampai `build-7`) tetap di bawah lisensi lamanya, yaitu GPL-3.0 tanpa ketentuan tambahan.
- Mulai versi ini, tag rilis berbentuk `v1.0.N`.

<details>
<summary><b>Komponen pihak ketiga</b></summary>

| Komponen | Lisensi | Keterangan |
|---|---|---|
| youtubedl-android (Python, yt-dlp, FFmpeg di dalam APK) | GPL-3.0 (Python: PSF, yt-dlp: Unlicense, FFmpeg: GPL) | Ikut di APK |
| Jetpack Compose, AndroidX, Kotlin Coroutines, Coil | Apache-2.0 | Ikut di APK |
| Tauri, serde, regex, ureq, zip, chrono (Rust) | MIT / Apache-2.0 | Ikut di installer laptop |
| yt-dlp.exe (resmi) | Unlicense | Ikut di installer laptop, program terpisah |
| FFmpeg 7.1 ramping + LAME | LGPL-2.1-or-later | Ikut di installer laptop, program terpisah, dirakit dari sumber oleh `desktop-app/scripts/build-ffmpeg.sh` |
| QuickJS-ng | MIT | Ikut di installer laptop, program terpisah |
| **gallery-dl** | **GPL-2.0-only** | Versi laptop **mengunduhnya dari rilis resminya** saat pertama dibutuhkan, lalu menjalankannya sebagai program terpisah. **Jangan** dimasukkan ke installer Ambilin, karena GPL-2.0-only tidak bisa digabung dengan GPL-3.0 dalam satu karya |

</details>

Folder [`desktop/`](desktop) berisi versi laptop lama (Python), disimpan sebagai arsip dan tidak dirilis lagi.

## Etika

Unduh hanya konten milik sendiri, konten berlisensi bebas, atau konten yang Anda punya izin untuk menyimpannya. Kalau dipakai untuk materi ajar, cantumkan sumber dan nama pembuatnya.

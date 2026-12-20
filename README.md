# Ambilin

**Ambil video, audio, dan foto dari sosmed. Tinggal tempel link, pilih format dan kualitasnya.**

Dibuat oleh **musa-cmyk · Ruang Digital** · [☕ Dukung pengembangan](https://saweria.co/pixeldev) · Lisensi [GPL-3.0-or-later + NOTICE](#lisensi)

Platform yang didukung: YouTube · TikTok · Instagram · Facebook · X · Threads · Pinterest · Telegram (kanal publik)

Ambilin tersedia dalam dua versi:

| | 📱 HP Android | 💻 Laptop Windows |
|---|---|---|
| Folder | [`android/`](android) | [`desktop/`](desktop) |
| Cara pasang | Unduh APK dari [Releases](../../releases/latest) | Unduh **`Ambilin-Laptop-Setup-….exe`** dari [Releases](../../releases/latest), jalankan (tanpa Python, tanpa admin) |
| Format | MP4, MP3, M4A, Asli, foto | MP4, WEBM, MP3, M4A, Asli, foto |
| Kualitas | Video Terbaik–144p, MP3 320/192/128 kbps, **dengan perkiraan ukuran** | Video Terbaik/4K–144p, MP3 320/192/128 kbps |
| Bagikan → Ambilin | ✅ (bisa langsung masuk antrean) | — |
| Unduh di latar belakang + notifikasi | ✅ | — |
| Antrean & banyak link sekaligus | ✅ | — |
| Potong bagian video/audio | ✅ | — |
| Subtitle (tanam / .srt) | ✅ | — |
| Pilih item dari playlist | ✅ | — |
| Galeri hasil (tab Hasil) | ✅ | Riwayat |
| Thumbnail & caption + sumber (.txt) | ✅ | — |
| Login IG/FB/X di aplikasi | ✅ | lewat cookies browser |
| Cek pembaruan aplikasi | ✅ | otomatis tiap dibuka |
| Unduh hanya Wi-Fi, folder per platform | ✅ | — |
| Foto & carousel | ✅ IG, X, Threads, Pinterest, TikTok, FB | ✅ |
| X & Threads | ✅ | X saja |

## Memasang di HP

1. Buka halaman [Releases terbaru](../../releases/latest) dari HP.
2. Unduh **`Ambilin-HP-arm64-….apk`**, file yang cocok untuk hampir semua HP sekarang.
   Kalau gagal dipasang, pakai `Ambilin-HP-universal-….apk`.
3. Buka file APK-nya, lalu izinkan **Instal dari sumber ini**.
4. Saat pertama dibuka, Ambilin menyiapkan mesin unduhnya selama beberapa detik.

Cara tercepat memakainya: di TikTok, Instagram, atau YouTube tekan **Bagikan → Ambilin**. Link langsung masuk dan diperiksa.
Semua hasil tersimpan di **Download/Ambilin**.

## Memasang di laptop

1. Unduh **`Ambilin-Laptop-Setup-….exe`** dari [Releases terbaru](../../releases/latest).
2. Jalankan installer-nya. Kalau muncul peringatan *Windows melindungi PC Anda*, klik **Info selengkapnya → Tetap jalankan**
   (muncul karena installer belum bersertifikat berbayar).
3. Buka **Ambilin** dari Start Menu. Browser terbuka otomatis; jendela hitam kecil adalah mesinnya, jadi tutup jendela itu untuk keluar.

Tidak perlu Python dan tidak perlu hak admin. Ambilin terpasang di `%LOCALAPPDATA%\Programs\Ambilin`,
dan mesin unduhnya memperbarui diri otomatis. Untuk versi baru, cukup jalankan installer berikutnya;
pengaturan, riwayat, dan login tetap tersimpan.

Alternatif tanpa installer: `Ambilin-Laptop-Portabel-….zip` + `Jalankan.bat` (perlu Python 3.10+). Lihat [`desktop/README.md`](desktop/README.md).

## Cara kerja

- Mesin unduhnya [yt-dlp](https://github.com/yt-dlp/yt-dlp). Versi laptop memakai juga [gallery-dl](https://github.com/mikf/gallery-dl) untuk foto.
- Versi HP memakai [youtubedl-android](https://github.com/yausername/youtubedl-android), yang membawa Python, yt-dlp, dan FFmpeg di dalam APK. Karena itu ukuran APK-nya cukup besar.
- yt-dlp memperbarui dirinya otomatis karena platform sosmed sering berubah. Kalau link yang biasanya bisa tiba-tiba gagal, buka **Pengaturan → Perbarui mesin**.

## Build sendiri

Setiap push ke `main` memicu GitHub Actions untuk membangun APK dan ZIP laptop, lalu menerbitkannya di Releases.

Untuk build lokal: buka folder `android/` di Android Studio, atau jalankan `cd android && ./gradlew :app:assembleRelease`.

## ☕ Dukung Proyek Ini

Ambilin gratis, tanpa iklan, dan open source. Kalau aplikasi ini membantu, dukung **pengembangannya**
(perbaikan, fitur baru, pemeliharaan) lewat **[Saweria](https://saweria.co/pixeldev)**.

Dukungan ini untuk pengembangan aplikasi, bukan bayaran untuk mengunduh konten. Tidak ada fitur yang dikunci.

<img src="desktop/static/qr_dukung.png" width="180" alt="QR Saweria">

## Info, pengumuman & pembaruan (lonceng 🔔)

Aplikasi HP dan laptop membaca dua sumber, tanpa server dan tanpa pelacakan:

1. [`meta/info.json`](meta/info.json): pengumuman dan tautan donasi (dibaca dari cabang `main`).
2. Rilis terbaru di GitHub Releases: bila versinya lebih baru, muncul **"Update tersedia vX.Y.Z"**
   berisi catatan rilis dan tombol unduh (APK sesuai prosesor HP, atau ZIP laptop).

Aplikasi memeriksa paling sering sekali per 6 jam (atau saat menekan **Periksa sekarang**).
Kalau sedang offline, aplikasi diam saja dan memakai data terakhir. Update tidak pernah dipaksakan.

### Menulis pengumuman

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

## Lisensi

Ambilin berlisensi **GNU GPL-3.0-or-later** ([LICENSE](LICENSE)) dengan **ketentuan tambahan pasal 7(b)**
di [NOTICE](NOTICE): setiap salinan atau karya turunan wajib tetap menampilkan atribusi
**"Dibuat oleh musa-cmyk · Ruang Digital"** dan tautan ke repositori ini di layar Tentang.

- Rilis sebelum perubahan ini (tag `build-1` sampai `build-7`) tetap di bawah lisensi lamanya, yaitu GPL-3.0 tanpa ketentuan tambahan.
- Mulai versi ini, tag rilis berbentuk `v1.0.N`.

### Komponen pihak ketiga

| Komponen | Lisensi | Keterangan |
|---|---|---|
| youtubedl-android (Python, yt-dlp, FFmpeg di dalam APK) | GPL-3.0 (Python: PSF, yt-dlp: Unlicense, FFmpeg: GPL) | Ikut di APK |
| Jetpack Compose, AndroidX, Kotlin Coroutines, Coil | Apache-2.0 | Ikut di APK |
| Flask, Werkzeug, Jinja2, requests, urllib3, websockets, imageio-ffmpeg, deno | BSD / MIT / Apache-2.0 | Versi laptop, dipasang lewat pip di komputer pengguna |
| certifi | MPL-2.0 | Versi laptop, lewat pip |
| mutagen | GPL-2.0-or-later | Versi laptop, lewat pip |
| **gallery-dl** | **GPL-2.0-only** | Versi laptop, lewat pip; dijalankan sebagai **program terpisah** (`python -m gallery_dl`). **Jangan** dimasukkan ke paket ZIP/EXE Ambilin, karena GPL-2.0-only tidak bisa digabung dengan GPL-3.0 dalam satu karya |

## Etika

Unduh hanya konten milik sendiri, konten berlisensi bebas, atau konten yang Anda punya izin untuk menyimpannya. Kalau dipakai untuk materi ajar, cantumkan sumber dan nama pembuatnya.

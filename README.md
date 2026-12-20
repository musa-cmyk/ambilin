# Ambilin

**Ambil video, audio, dan foto dari sosmed. Tinggal tempel link, pilih format dan kualitasnya.**

Platform yang didukung: YouTube · TikTok · Instagram · Facebook · X · Threads · Pinterest · Telegram (kanal publik)

Ambilin tersedia dalam dua versi:

| | 📱 HP Android | 💻 Laptop Windows |
|---|---|---|
| Folder | [`android/`](android) | [`desktop/`](desktop) |
| Cara pasang | Unduh APK dari [Releases](../../releases/latest) | Unduh ZIP dari [Releases](../../releases/latest), klik `Jalankan.bat` |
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

Lihat [`desktop/README.md`](desktop/README.md).

## Cara kerja

- Mesin unduhnya [yt-dlp](https://github.com/yt-dlp/yt-dlp). Versi laptop memakai juga [gallery-dl](https://github.com/mikf/gallery-dl) untuk foto.
- Versi HP memakai [youtubedl-android](https://github.com/yausername/youtubedl-android), yang membawa Python, yt-dlp, dan FFmpeg di dalam APK. Karena itu ukuran APK-nya cukup besar.
- yt-dlp memperbarui dirinya otomatis karena platform sosmed sering berubah. Kalau link yang biasanya bisa tiba-tiba gagal, buka **Pengaturan → Perbarui mesin**.

## Build sendiri

Setiap push ke `main` memicu GitHub Actions untuk membangun APK dan ZIP laptop, lalu menerbitkannya di Releases.

Untuk build lokal: buka folder `android/` di Android Studio, atau jalankan `cd android && ./gradlew :app:assembleRelease`.

## Lisensi & etika

Ambilin berlisensi **GPL-3.0**, mengikuti lisensi youtubedl-android yang dibawa di dalam APK.

Unduh hanya konten milik sendiri, konten berlisensi bebas, atau konten yang Anda punya izin untuk menyimpannya. Kalau dipakai untuk materi ajar, cantumkan sumber dan nama pembuatnya.

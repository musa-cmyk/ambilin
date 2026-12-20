# Ambilin — versi laptop

Aplikasi laptop untuk mengunduh video, audio, dan gambar dari **YouTube, TikTok, Instagram, Facebook, Pinterest, dan Telegram** (kanal publik), dengan pilihan format dan kualitas. Tampilan dibuka di browser, dan bisa juga dipakai dari HP selama HP terhubung ke Wi-Fi yang sama.

## Cara termudah: installer

Unduh **`Ambilin-Laptop-Setup-….exe`** dari halaman Releases, jalankan, lalu buka **Ambilin** dari Start Menu.
Tidak perlu memasang Python. Langkah di bawah ini untuk versi **portabel** (ZIP).

## Cara pakai versi portabel (Windows)

1. Pasang **Python 3.10 atau lebih baru** dari https://www.python.org/downloads/.
   Saat memasang, **centang "Add python.exe to PATH"**.
2. Ekstrak folder ini ke tempat yang tetap, misalnya `D:\Aplikasi\Ambilin`.
3. Klik dua kali **`Jalankan.bat`**.
   - Pembukaan pertama butuh internet dan 1–3 menit untuk memasang paket.
   - Browser otomatis terbuka di `http://localhost:8765`.
   - Kalau Windows Firewall bertanya, pilih **Allow** jika ingin membukanya dari HP.
4. Tempel link → **Cek Link** → pilih format & kualitas → **Unduh**.

Hasil tersimpan di `Downloads\Ambilin` (bisa diganti di ⚙ Pengaturan).
Tutup jendela hitam (konsol) untuk menghentikan aplikasi.

## Format yang tersedia

| Pilihan | Hasil | Kualitas |
|---|---|---|
| Video MP4 | .mp4 (H.264 diutamakan, paling kompatibel) | Terbaik, 4K, 2K, 1080p, 720p, 480p, 360p, 240p, 144p (sesuai yang tersedia) |
| Video WEBM | .webm | Sama seperti di atas. Sumber TikTok/IG dikonversi dulu, jadi lebih lama |
| Audio MP3 | .mp3 | 320 / 192 / 128 kbps |
| Audio M4A | .m4a | Kualitas asli dari sumber |
| Asli | Berkas apa adanya tanpa konversi | Terbaik |
| Gambar asli | Foto postingan IG, pin Pinterest, slide foto TikTok | Resolusi asli. Banyak foto otomatis dibungkus ZIP |

## Membuka dari HP

Di bagian bawah halaman ada alamat seperti `http://192.168.x.x:8765`. Buka alamat itu di browser HP (Wi-Fi yang sama dengan laptop). Setelah selesai, berkas langsung tersimpan ke HP.

## Jika muncul "butuh login" (Instagram / Facebook)

Beberapa konten hanya bisa diambil kalau Anda sedang login:

- **Cara mudah:** login Instagram/Facebook di **Firefox**, lalu di ⚙ Pengaturan pilih *Firefox*.
- Chrome/Edge juga bisa dipilih, tetapi tutup dulu browsernya sebelum mengunduh. Chrome versi baru kadang menolak cara ini.
- **Cara alternatif:** ekspor cookies lewat ekstensi browser "Get cookies.txt LOCALLY", simpan sebagai `cookies.txt` di folder aplikasi ini.

Jangan bagikan `cookies.txt` ke siapa pun, karena isinya setara dengan login akun Anda.

## Catatan per platform

- **YouTube:** video, Shorts, dan musik. Link dengan `&list=` hanya mengunduh videonya. Link playlist murni mengunduh maksimal 100 video lalu dibungkus ZIP.
- **TikTok:** video tanpa watermark jika tersedia, serta slide foto.
- **Instagram:** reels, video, foto, dan carousel. Story dan konten akun privat butuh login.
- **Facebook:** video dan reels publik. Konten grup/privat butuh login.
- **Pinterest:** pin video dan gambar, termasuk link `pin.it`.
- **Telegram:** hanya video/foto dari **kanal publik** (`t.me/namakanal/123`). Grup dan chat pribadi tidak bisa.

## Pembaruan

Ikon 🔔 di kanan atas memberi tahu kalau ada versi baru atau pengumuman. Untuk memperbarui, ekstrak ZIP baru ke folder yang sama (timpa); pengaturan dan riwayat tetap tersimpan.

## Kalau tiba-tiba gagal

Platform sering mengubah sistemnya. `Jalankan.bat` otomatis memperbarui mesin unduh (yt-dlp & gallery-dl) setiap kali dibuka, jadi cukup tutup lalu buka lagi aplikasinya. Kalau masih gagal, hapus folder `.venv` lalu jalankan `Jalankan.bat` lagi untuk memasang ulang.

## Isi folder

```
app.py              server & logika unduh
templates/index.html  tampilan
requirements.txt    daftar paket Python
Jalankan.bat        peluncur Windows
```

Dibuat otomatis saat dipakai: `.venv/` (paket Python), `bin/ffmpeg.exe`, `settings.json`, `riwayat.json`, `_tmp/`.

## Lisensi

GPL-3.0-or-later dengan ketentuan tambahan di `NOTICE` (ikut di dalam ZIP). Atribusi
"Dibuat oleh musa-cmyk · Ruang Digital" wajib tetap tampil di layar Tentang.
Rincian dan lisensi komponen pihak ketiga ada di README utama repositori.

## Etika

Unduh hanya konten milik sendiri, konten berlisensi bebas, atau yang Anda punya izin untuk menyimpannya. Untuk materi ajar, cantumkan sumber dan nama pembuatnya.

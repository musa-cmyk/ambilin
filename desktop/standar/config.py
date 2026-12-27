"""Semua hal khusus aplikasi untuk fitur standar ada di sini (sama dengan StandarConfig.kt di versi HP)."""

APP_ID = "ambilin"
APP_NAME = "Ambilin"
OWNER = "musa-cmyk"
REPO = "ambilin"

# Atribusi: satu-satunya sumber teks pembuat (juga diwajibkan NOTICE, GPL-3.0 pasal 7b).
AUTHOR = "musa-cmyk"
BRAND = "Ruang Digital"
ATTRIBUTION = f"Dibuat oleh {AUTHOR} · {BRAND}"
BYLINE = f"by {AUTHOR} · {BRAND}"

REPO_URL = f"https://github.com/{OWNER}/{REPO}"
LICENSE_URL = f"{REPO_URL}/blob/main/LICENSE"
NOTICE_URL = f"{REPO_URL}/blob/main/NOTICE"
RELEASES_URL = f"{REPO_URL}/releases/latest"
INFO_URL = f"https://raw.githubusercontent.com/{OWNER}/{REPO}/main/meta/info.json"
RELEASES_API = f"https://api.github.com/repos/{OWNER}/{REPO}/releases/latest"

CHECK_INTERVAL = 6 * 3600   # detik
TIMEOUT = 8                 # detik

DEFAULT_SAWERIA = "https://saweria.co/pixeldev"
DEFAULT_DONATION_MESSAGE = ("Ambilin gratis, tanpa iklan, dan open source. Kalau aplikasi ini membantu, "
                            "dukung pengembangannya supaya bisa terus diperbaiki dan diperbarui.")
DONATION_NOTE = ("Dukungan ini untuk pengembangan aplikasi, bukan bayaran untuk mengunduh konten. "
                 "Semua fitur tetap gratis.")

NUDGE_AFTER = 10            # ajakan muncul sekali setelah 10 unduhan berhasil
NUDGE_LATER_DAYS = 30

USAGE_NOTE = "Gunakan hanya untuk konten milik sendiri atau yang Anda punya izin untuk mengunduhnya."

# Berkas aset untuk pembaruan versi laptop (urutan prioritas).
WINDOWS_ASSET_HINTS = (".exe", ".msi", "laptop-portabel", "laptop-windows")

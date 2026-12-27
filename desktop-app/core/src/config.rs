//! Semua hal khusus aplikasi untuk fitur standar (sama dengan StandarConfig.kt di versi HP
//! dan standar/config.py di versi Python). Untuk aplikasi lain, ubah hanya berkas ini.

pub const APP_ID: &str = "ambilin";
pub const APP_NAME: &str = "Ambilin";
pub const OWNER: &str = "musa-cmyk";
pub const REPO: &str = "ambilin";

// Atribusi: satu-satunya sumber teks pembuat (juga diwajibkan NOTICE, GPL-3.0 pasal 7b).
pub const AUTHOR: &str = "musa-cmyk";
pub const BRAND: &str = "Ruang Digital";
pub const ATTRIBUTION: &str = "Dibuat oleh musa-cmyk · Ruang Digital";
pub const BYLINE: &str = "by musa-cmyk · Ruang Digital";

pub const REPO_URL: &str = "https://github.com/musa-cmyk/ambilin";
pub const LICENSE_URL: &str = "https://github.com/musa-cmyk/ambilin/blob/main/LICENSE";
pub const NOTICE_URL: &str = "https://github.com/musa-cmyk/ambilin/blob/main/NOTICE";
pub const RELEASES_URL: &str = "https://github.com/musa-cmyk/ambilin/releases/latest";
pub const INFO_URL: &str = "https://raw.githubusercontent.com/musa-cmyk/ambilin/main/meta/info.json";
pub const RELEASES_API: &str = "https://api.github.com/repos/musa-cmyk/ambilin/releases/latest";

pub const CHECK_INTERVAL_SECS: f64 = 6.0 * 3600.0;
pub const TIMEOUT_SECS: u64 = 8;

pub const DEFAULT_SAWERIA: &str = "https://saweria.co/pixeldev";
pub const DEFAULT_DONATION_MESSAGE: &str = "Ambilin gratis, tanpa iklan, dan open source. Kalau aplikasi ini membantu, \
dukung pengembangannya supaya bisa terus diperbaiki dan diperbarui.";
pub const DONATION_NOTE: &str = "Dukungan ini untuk pengembangan aplikasi, bukan bayaran untuk mengunduh konten. \
Semua fitur tetap gratis.";

pub const NUDGE_AFTER: u64 = 10;
pub const NUDGE_LATER_DAYS: f64 = 30.0;

pub const USAGE_NOTE: &str = "Gunakan hanya untuk konten milik sendiri atau yang Anda punya izin untuk mengunduhnya.";

/// Aset rilis untuk pembaruan versi laptop (urutan prioritas).
pub const WINDOWS_ASSET_HINTS: [&str; 4] = [".exe", ".msi", "laptop-portabel", "laptop-windows"];

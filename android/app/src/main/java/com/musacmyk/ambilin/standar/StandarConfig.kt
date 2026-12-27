package com.musacmyk.ambilin.standar

/**
 * Everything app-specific for the standard features (notifications, support, attribution) lives here.
 * To reuse the `standar` package in another app, copy the folder and change only this file.
 */
object StandarConfig {
    const val APP_ID = "ambilin"
    const val APP_NAME = "Ambilin"
    const val OWNER = "musa-cmyk"
    const val REPO = "ambilin"

    // Attribution: the single source for "made by" text (also required by NOTICE, GPL-3.0 §7b).
    const val AUTHOR = "musa-cmyk"
    const val BRAND = "Ruang Digital"
    const val BRAND_URL = "https://ruangdigital-id.vercel.app/"
    const val ATTRIBUTION = "Dibuat oleh $AUTHOR · $BRAND"
    const val BYLINE = "by $AUTHOR · $BRAND"

    const val REPO_URL = "https://github.com/$OWNER/$REPO"
    const val LICENSE_URL = "$REPO_URL/blob/main/LICENSE"
    const val NOTICE_URL = "$REPO_URL/blob/main/NOTICE"
    const val RELEASES_URL = "$REPO_URL/releases/latest"
    const val ISSUES_URL = "$REPO_URL/issues"
    const val INFO_URL = "https://raw.githubusercontent.com/$OWNER/$REPO/main/meta/info.json"
    const val RELEASES_API = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"

    /** Check for news at most this often (the bell's "Periksa sekarang" always checks). */
    const val CHECK_INTERVAL_MS = 6 * 3600_000L
    const val TIMEOUT_MS = 8_000

    // Support (used when meta/info.json can't be reached).
    const val DEFAULT_SAWERIA = "https://saweria.co/pixeldev"
    const val DEFAULT_DONATION_MESSAGE =
        "Ambilin gratis, tanpa iklan, dan open source. Kalau aplikasi ini membantu, dukung pengembangannya " +
            "supaya bisa terus diperbaiki dan diperbarui."
    const val DONATION_NOTE = "Dukungan ini untuk pengembangan aplikasi, bukan bayaran untuk mengunduh konten. " +
        "Semua fitur tetap gratis."

    /** The gentle support prompt appears once after this many successful downloads. */
    const val NUDGE_AFTER = 10
    const val NUDGE_LATER_DAYS = 30

    const val USAGE_NOTE = "Gunakan hanya untuk konten milik sendiri atau yang Anda punya izin untuk mengunduhnya."
}

package com.musacmyk.ambilin

/** Ready-made choices for one tap. Kept the same as PRESETS in the laptop version (desktop-app/ui/index.html). */
enum class Preset(val icon: String, val label: String, val note: String, val fmt: Fmt, val quality: String, val wantsSub: Boolean = false) {
    AJAR("📚", "Bahan ajar", "720p + subtitle", Fmt.MP4, "720", wantsSub = true),
    HEMAT("📱", "Hemat kuota", "Video 480p", Fmt.MP4, "480"),
    AUDIO("🎧", "Audio saja", "MP3 128 kbps", Fmt.MP3, "128");

    /** Subtitle language for this link: Indonesian first, then English; null when there is none. */
    fun subFor(info: MediaInfo): String? {
        if (!wantsSub) return null
        // A playlist's videos aren't inspected one by one: ask for Indonesian, skipped where missing.
        if (info.entries.isNotEmpty()) return "id".takeIf { info.platform == Platform.YOUTUBE && info.entries.all { it.url != null } }
        val codes = info.subtitles.map { it.code }
        return listOf("id", "en").firstOrNull { it in codes }
    }
}

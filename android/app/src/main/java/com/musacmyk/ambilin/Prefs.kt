package com.musacmyk.ambilin

import android.content.Context
import android.net.ConnectivityManager

/** User settings ("Pengaturan bawaan"), shared by the screen and the download queue. */
class Prefs(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("pengaturan", Context.MODE_PRIVATE)

    /** "terakhir" = remember the last choice, otherwise a [Fmt] name. */
    var defaultFormat: String
        get() = p.getString("format_bawaan", "terakhir") ?: "terakhir"
        set(v) = p.edit().putString("format_bawaan", v).apply()

    /** Video quality used when the default format is MP4: "best", "1080", "720", "480", "360". */
    var defaultQuality: String
        get() = p.getString("kualitas_bawaan", "best") ?: "best"
        set(v) = p.edit().putString("kualitas_bawaan", v).apply()

    var wifiOnly: Boolean
        get() = p.getBoolean("wifi_saja", false)
        set(v) = p.edit().putBoolean("wifi_saja", v).apply()

    var folderPerPlatform: Boolean
        get() = p.getBoolean("folder_platform", false)
        set(v) = p.edit().putBoolean("folder_platform", v).apply()

    /** "Bagikan → Ambilin" queues the link right away with the default format. */
    var shareDirect: Boolean
        get() = p.getBoolean("bagikan_langsung", false)
        set(v) = p.edit().putBoolean("bagikan_langsung", v).apply()

    var lastUpdateCheck: Long
        get() = p.getLong("cek_update", 0L)
        set(v) = p.edit().putLong("cek_update", v).apply()

    var skippedBuild: Int
        get() = p.getInt("lewati_build", 0)
        set(v) = p.edit().putInt("lewati_build", v).apply()

    companion object {
        fun onMeteredNetwork(context: Context): Boolean {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
            return cm.isActiveNetworkMetered
        }
    }
}

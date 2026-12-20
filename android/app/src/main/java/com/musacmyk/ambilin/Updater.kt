package com.musacmyk.ambilin

import android.content.Context
import android.os.Build
import org.json.JSONObject

data class AppUpdate(val build: Int, val url: String, val page: String)

/** Looks at the newest build on GitHub Releases and picks the APK that fits this phone. */
object Updater {
    private const val API = "https://api.github.com/repos/musa-cmyk/ambilin/releases/latest"

    fun currentBuild(context: Context): Int = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode.toInt() else @Suppress("DEPRECATION") info.versionCode
    }.getOrDefault(0)

    /** Returns the newer build, or null when this one is current. Throws on network errors. */
    fun check(context: Context): AppUpdate? {
        val json = JSONObject(Web.get(API, mapOf("Accept" to "application/vnd.github+json")))
        val build = json.optString("tag_name").removePrefix("build-").toIntOrNull() ?: return null
        if (build <= currentBuild(context)) return null
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        val want = when {
            abi.startsWith("arm64") -> "-arm64-"
            abi.startsWith("armeabi") -> "-armv7-"
            else -> "-universal-"
        }
        val assets = json.optJSONArray("assets")
        var url: String? = null
        var universal: String? = null
        if (assets != null) for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name")
            if (!name.endsWith(".apk")) continue
            if (name.contains(want)) url = a.optString("browser_download_url")
            if (name.contains("-universal-")) universal = a.optString("browser_download_url")
        }
        val page = json.optString("html_url", "https://github.com/musa-cmyk/ambilin/releases/latest")
        return AppUpdate(build, url ?: universal ?: page, page)
    }
}

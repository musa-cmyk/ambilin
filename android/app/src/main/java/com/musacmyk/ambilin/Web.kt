package com.musacmyk.ambilin

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Small HTTP helpers for the platforms Ambilin reads without yt-dlp (photos, Threads, update check). */
object Web {
    const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    /** Cookies saved by the in-app login, so photo pages behind a login open too. */
    @Volatile var cookies: Map<String, String> = emptyMap()

    fun loadCookies(context: Context) {
        val f = File(context.filesDir, "cookies.txt")
        if (!f.exists()) { cookies = emptyMap(); return }
        val byDomain = mutableMapOf<String, MutableList<String>>()
        f.readLines().filter { it.isNotBlank() && !it.startsWith("#") || it.startsWith("#HttpOnly_") }.forEach { line ->
            val p = line.removePrefix("#HttpOnly_").split('\t')
            if (p.size >= 7) byDomain.getOrPut(p[0].trimStart('.')) { mutableListOf() } += "${p[5]}=${p[6]}"
        }
        cookies = byDomain.mapValues { it.value.joinToString("; ") }
    }

    private fun cookieFor(host: String): String? =
        cookies.entries.filter { host == it.key || host.endsWith("." + it.key) }.joinToString("; ") { it.value }.ifBlank { null }

    fun open(url: String, headers: Map<String, String> = emptyMap()): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 20_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", UA)
        conn.setRequestProperty("Accept-Language", "id-ID,id;q=0.9,en;q=0.8")
        cookieFor(conn.url.host)?.let { conn.setRequestProperty("Cookie", it) }
        for ((k, v) in headers) conn.setRequestProperty(k, v)
        val code = conn.responseCode
        if (code !in 200..299) throw EngineException("Server menolak permintaan ($code). Coba lagi, atau login dulu di Pengaturan.")
        return conn
    }

    fun get(url: String, headers: Map<String, String> = emptyMap()): String =
        open(url, headers).inputStream.bufferedReader().use { it.readText() }

    /** Saves photos straight from their CDN links. */
    fun downloadImages(
        urls: List<String>,
        workDir: File,
        base: String,
        headers: Map<String, String>,
        isCancelled: () -> Boolean,
        onProgress: (Float?, String) -> Unit,
    ): List<File> {
        workDir.mkdirs()
        urls.forEachIndexed { i, src ->
            if (isCancelled()) throw java.util.concurrent.CancellationException()
            val ext = Regex("\\.(jpe?g|png|webp|heic|gif)(\\?|$|&)", RegexOption.IGNORE_CASE).find(src)?.groupValues?.get(1)?.lowercase()
                ?: Regex("[?&]format=(jpe?g|png|webp)", RegexOption.IGNORE_CASE).find(src)?.groupValues?.get(1)?.lowercase()
                ?: "jpg"
            val name = if (urls.size == 1) "$base.$ext" else base + " " + "%02d".format(i + 1) + "." + ext
            onProgress(i * 100f / urls.size, if (urls.size == 1) "Mengunduh foto..." else "Mengunduh foto ${i + 1} dari ${urls.size}...")
            open(src, headers).inputStream.use { input -> File(workDir, name).outputStream().use { input.copyTo(it, 64 * 1024) } }
        }
        return Engine.finishedFiles(workDir)
    }

    /**
     * Short "share" links (instagram.com/share/…, facebook.com/share/…, fb.watch) redirect to the real post.
     * Follow them once so yt-dlp gets an address it knows. Login pages are ignored.
     */
    fun expandShare(url: String): String {
        val p = Platform.of(url)
        val short = (p == Platform.INSTAGRAM || p == Platform.FACEBOOK) && (url.contains("/share/") || url.contains("fb.watch"))
        if (!short) return url
        return runCatching {
            val conn = open(url)
            val final = conn.url.toString()
            conn.disconnect()
            final.takeIf { it != url && !it.contains("login") && !it.contains("checkpoint") } ?: url
        }.getOrDefault(url)
    }

    fun unescapeHtml(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">")

    fun unescapeJson(s: String) = s.replace("\\/", "/").replace("\\u0026", "&").replace("\\u003d", "=").replace("\\u002F", "/")
}

package com.musacmyk.ambilin

import java.io.File

/**
 * Threads isn't supported by yt-dlp, so Ambilin reads public posts itself:
 * first the post's /embed page (plain HTML with <video>/<img>), then the post page's
 * embedded JSON as a fallback. Videos are then handed to yt-dlp as direct links,
 * so MP4/MP3/M4A conversion works as for every other platform; photos are saved as is.
 */
object Threads {
    data class Post(
        val user: String,
        val code: String,
        val text: String,
        val videos: List<String>,
        val images: List<String>,
    ) {
        val title get() = text.ifBlank { "Threads @$user" }.lines().first().take(80)

        fun toInfo(url: String) = MediaInfo(
            url = url,
            platform = Platform.THREADS,
            title = title,
            uploader = "@$user",
            duration = null,
            thumbnail = images.firstOrNull(),
            heights = emptyList(),
            kind = if (videos.isNotEmpty()) MediaKind.VIDEO else MediaKind.IMAGE,
            count = videos.size + images.size,
        )
    }

    val headers = mapOf("User-Agent" to Web.UA, "Referer" to "https://www.threads.com/")

    private val POST_URL = Regex("threads\\.(?:net|com)/@([^/?#]+)/post/([A-Za-z0-9_-]+)", RegexOption.IGNORE_CASE)
    private val VIDEO_TAG = Regex("<video[^>]*?\\ssrc=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val SOURCE_TAG = Regex("<source[^>]*?\\ssrc=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val POSTER = Regex("\\sposter=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val IMG_TAG = Regex("<img[^>]*?\\ssrc=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val BODY_TEXT = Regex("<span[^>]*BodyTextContainer[^>]*>([\\s\\S]*?)</span>", RegexOption.IGNORE_CASE)
    private val JSON_VIDEO = Regex("\"video_versions\":\\[\\{[^\\]]*?\"url\":\"([^\"]+)\"")
    private val JSON_IMAGE = Regex("\"image_versions2\":\\{\"candidates\":\\[\\{[^\\]]*?\"url\":\"([^\"]+)\"")
    private val OG_VIDEO = Regex("<meta[^>]+property=\"og:video(?::secure_url)?\"[^>]+content=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val OG_IMAGE = Regex("<meta[^>]+property=\"og:image\"[^>]+content=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val OG_DESC = Regex("<meta[^>]+property=\"og:description\"[^>]+content=\"([^\"]*)\"", RegexOption.IGNORE_CASE)

    fun fetch(url: String): Post {
        val m = POST_URL.find(url)
            ?: throw EngineException("Link Threads harus berbentuk threads.com/@nama/post/kode.")
        val (user, code) = m.destructured
        val videos = LinkedHashSet<String>()
        val images = LinkedHashSet<String>()
        var text = ""

        runCatching {
            val html = get("https://www.threads.com/@$user/post/$code/embed")
            val posters = POSTER.findAll(html).map { unescape(it.groupValues[1]) }.toSet()
            (VIDEO_TAG.findAll(html) + SOURCE_TAG.findAll(html)).forEach { videos += unescape(it.groupValues[1]) }
            IMG_TAG.findAll(html).map { unescape(it.groupValues[1]) }
                .filter { isPostMedia(it) && it !in posters }
                .forEach { images += it }
            BODY_TEXT.find(html)?.let { text = stripTags(it.groupValues[1]) }
        }

        if (videos.isEmpty() && images.isEmpty()) {
            val html = try {
                get("https://www.threads.com/@$user/post/$code")
            } catch (e: Exception) {
                throw EngineException("Gagal membuka postingan Threads. Periksa koneksi, atau pastikan postingannya publik.")
            }
            // The first match belongs to the post itself; later ones are replies.
            JSON_VIDEO.find(html)?.let { videos += unescapeJson(it.groupValues[1]) }
            if (videos.isEmpty()) OG_VIDEO.find(html)?.let { videos += unescape(it.groupValues[1]) }
            if (videos.isEmpty()) {
                JSON_IMAGE.find(html)?.let { images += unescapeJson(it.groupValues[1]) }
                if (images.isEmpty()) OG_IMAGE.find(html)?.let { images += unescape(it.groupValues[1]) }
            }
            if (text.isBlank()) OG_DESC.find(html)?.let { text = unescape(it.groupValues[1]) }
        }

        if (videos.isEmpty() && images.isEmpty()) {
            throw EngineException("Tidak ada video atau foto di postingan Threads ini, atau postingannya tidak publik.")
        }
        return Post(user, code, text.trim(), videos.toList(), images.toList())
    }

    /** Instagram/Threads CDN: "-19/" paths are profile pictures, not post media. */
    private fun isPostMedia(src: String) =
        (src.contains("cdninstagram") || src.contains("fbcdn")) && !src.contains("t51.2885-19") && !src.contains("s150x150")

    fun downloadImages(
        urls: List<String>, workDir: File, base: String,
        isCancelled: () -> Boolean, onProgress: (Float?, String) -> Unit,
    ): List<File> = Web.downloadImages(urls, workDir, base, headers, isCancelled, onProgress)

    private fun get(url: String): String = Web.get(url, headers)

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">")

    private fun unescapeJson(s: String) = s.replace("\\/", "/").replace("\\u0026", "&").replace("\\u003d", "=")

    private fun stripTags(s: String) = unescape(s.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<[^>]+>"), "")).trim()
}

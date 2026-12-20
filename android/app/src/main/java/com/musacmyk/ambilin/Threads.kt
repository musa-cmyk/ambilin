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
    private val SHARE_URL = Regex("threads\\.(?:net|com)/(?:share|t)/([A-Za-z0-9_-]+)", RegexOption.IGNORE_CASE)
    private val CANONICAL = Regex("<link[^>]+rel=\"canonical\"[^>]+href=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val OG_URL = Regex("<meta[^>]+property=\"og:url\"[^>]+content=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val OG_DESC = Regex("<meta[^>]+property=\"og:description\"[^>]+content=\"([^\"]*)\"", RegexOption.IGNORE_CASE)

    /**
     * Links from Threads' share button (threads.com/share/KODE, or the older /t/KODE) point to the
     * post's real address. Follow the redirect, or read the address from the page itself.
     * Returns the post address (if found) and the page, which may already hold the media.
     */
    private fun resolveShare(url: String): Pair<String?, String?> {
        val conn = try {
            Web.open(url, headers)
        } catch (e: Exception) {
            throw EngineException("Gagal membuka link Threads. Periksa koneksi lalu coba lagi.")
        }
        val finalUrl = conn.url.toString()
        if (POST_URL.containsMatchIn(finalUrl)) {
            conn.disconnect()
            return finalUrl to null
        }
        val html = conn.inputStream.bufferedReader().use { it.readText() }
        val declared = (CANONICAL.find(html) ?: OG_URL.find(html))?.groupValues?.get(1)?.let(::unescape)
        val post = declared?.takeIf { POST_URL.containsMatchIn(it) }
            ?: POST_URL.find(unescapeJson(html))?.value?.let { "https://www.$it" }
        return post to html
    }

    /** Media and text straight from a post page's embedded data (used for share pages and as a fallback). */
    private fun readPage(html: String, videos: MutableSet<String>, images: MutableSet<String>): String {
        JSON_VIDEO.find(html)?.let { videos += unescapeJson(it.groupValues[1]) }
        if (videos.isEmpty()) OG_VIDEO.find(html)?.let { videos += unescape(it.groupValues[1]) }
        if (videos.isEmpty()) {
            JSON_IMAGE.find(html)?.let { images += unescapeJson(it.groupValues[1]) }
            if (images.isEmpty()) OG_IMAGE.find(html)?.let { images += unescape(it.groupValues[1]) }
        }
        return OG_DESC.find(html)?.let { unescape(it.groupValues[1]) }.orEmpty()
    }

    fun fetch(url: String): Post {
        var postUrl = url
        if (POST_URL.find(url) == null) {
            if (!SHARE_URL.containsMatchIn(url)) {
                throw EngineException("Ini bukan link postingan Threads. Buka postingannya, tekan ikon kirim → Salin tautan.")
            }
            val (resolved, html) = resolveShare(url)
            if (resolved != null) {
                postUrl = resolved
            } else if (html != null) {
                // Address unknown, but the share page itself may carry the video or photo.
                val videos = LinkedHashSet<String>()
                val images = LinkedHashSet<String>()
                val text = readPage(html, videos, images)
                if (videos.isEmpty() && images.isEmpty()) {
                    throw EngineException("Postingan Threads ini tidak bisa dibaca. Pastikan postingannya publik, lalu coba lagi.")
                }
                val code = SHARE_URL.find(url)?.groupValues?.get(1).orEmpty()
                return Post("threads", code, text.trim(), videos.toList(), images.toList())
            }
        }
        val m = POST_URL.find(postUrl)
            ?: throw EngineException("Postingan Threads ini tidak bisa dibaca. Pastikan postingannya publik, lalu coba lagi.")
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
            val desc = readPage(html, videos, images)
            if (text.isBlank()) text = desc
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

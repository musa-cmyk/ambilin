package com.musacmyk.ambilin

import org.json.JSONObject

/**
 * Photo posts that yt-dlp skips ("no video formats"): each platform's public page is read
 * for its full-size image links. Used only after yt-dlp found nothing to download.
 */
object Photos {
    data class Post(val title: String, val uploader: String, val images: List<String>, val text: String = "") {
        fun toInfo(url: String) = MediaInfo(
            url = url,
            platform = Platform.of(url),
            title = title,
            uploader = uploader,
            duration = null,
            thumbnail = images.firstOrNull(),
            heights = emptyList(),
            kind = MediaKind.IMAGE,
            count = images.size,
            description = text,
        )
    }

    fun headersFor(url: String): Map<String, String> = when (Platform.of(url)) {
        Platform.INSTAGRAM -> mapOf("Referer" to "https://www.instagram.com/")
        Platform.PINTEREST -> mapOf("Referer" to "https://www.pinterest.com/")
        Platform.TIKTOK -> mapOf("Referer" to "https://www.tiktok.com/")
        Platform.FACEBOOK -> mapOf("Referer" to "https://www.facebook.com/")
        else -> emptyMap()
    }

    /** Returns null when this link has no photos Ambilin can read. */
    fun fetch(url: String): Post? = runCatching {
        when (Platform.of(url)) {
            Platform.INSTAGRAM -> instagram(url)
            Platform.X -> x(url)
            Platform.PINTEREST -> pinterest(url)
            Platform.TIKTOK -> tiktok(url)
            Platform.FACEBOOK, Platform.TELEGRAM -> openGraph(url)
            else -> null
        }
    }.getOrNull()?.takeIf { it.images.isNotEmpty() }

    // ---------------------------------------------------------------- Instagram
    private val IG_CODE = Regex("instagram\\.com/(?:[^/]+/)?(?:p|reel|tv)/([A-Za-z0-9_-]+)", RegexOption.IGNORE_CASE)
    private val IG_DISPLAY = Regex("display_url\\\\*\"\\s*:\\s*\\\\*\"(https?:[^\"]+?)\\\\*\"")
    private val IG_EMBED_IMG = Regex("<img[^>]+class=\"[^\"]*EmbeddedMediaImage[^\"]*\"[^>]+src=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val IG_USER = Regex("<span class=\"UsernameText\">([^<]+)</span>")

    private fun instagram(url: String): Post? {
        val code = IG_CODE.find(url)?.groupValues?.get(1) ?: return openGraph(url)
        val html = Web.get("https://www.instagram.com/p/$code/embed/captioned/", headersFor(url))
        // The embed page carries the carousel as escaped JSON; every item has a display_url.
        val images = IG_DISPLAY.findAll(html)
            .map { it.groupValues[1].replace(Regex("\\\\+u0026"), "&").replace("\\", "") }
            .filter { it.startsWith("http") }
            .distinctBy { it.substringBefore('?') }
            .toMutableList()
        if (images.isEmpty()) IG_EMBED_IMG.find(html)?.let { images += Web.unescapeHtml(it.groupValues[1]) }
        if (images.isEmpty()) return openGraph(url)
        val user = IG_USER.find(html)?.groupValues?.get(1).orEmpty()
        return Post(if (user.isNotBlank()) "Instagram @$user" else "Instagram $code", if (user.isNotBlank()) "@$user" else "", images)
    }

    // ---------------------------------------------------------------- X
    private val X_STATUS = Regex("(?:twitter|x)\\.com/([^/]+)/status(?:es)?/(\\d+)", RegexOption.IGNORE_CASE)

    /** Public mirror API (FxTwitter) that returns a post's photos as JSON, no login needed. */
    private fun x(url: String): Post? {
        val m = X_STATUS.find(url) ?: return null
        val (user, id) = m.destructured
        val json = JSONObject(Web.get("https://api.fxtwitter.com/$user/status/$id"))
        val tweet = json.optJSONObject("tweet") ?: return null
        val photos = tweet.optJSONObject("media")?.optJSONArray("photos") ?: return null
        val images = (0 until photos.length()).mapNotNull { i ->
            photos.optJSONObject(i)?.optString("url")?.takeIf { it.startsWith("http") }?.let { u ->
                // Ask the CDN for the original size.
                if (u.contains("pbs.twimg.com") && !u.contains("name=")) (if (u.contains("?")) "$u&name=orig" else "$u?name=orig") else u
            }
        }
        val author = tweet.optJSONObject("author")
        val handle = author?.optString("screen_name").orEmpty().ifBlank { user }
        val text = tweet.optString("text", "")
        return Post(text.lines().firstOrNull()?.take(80)?.ifBlank { null } ?: "X @$handle", "@$handle", images, text)
    }

    // ---------------------------------------------------------------- Pinterest
    private fun pinterest(url: String): Post? {
        val html = Web.get(url, headersFor(url))
        val og = OG_IMAGE.find(html)?.groupValues?.get(1)?.let(Web::unescapeHtml)
        val orig = Regex("https://i\\.pinimg\\.com/originals/[^\"'\\\\\\s]+").find(html)?.value
        val image = orig ?: og?.replace(Regex("/\\d+x(\\d+)?/"), "/originals/") ?: return null
        val title = OG_TITLE.find(html)?.groupValues?.get(1)?.let(Web::unescapeHtml).orEmpty()
        return Post(title.ifBlank { "Pin Pinterest" }, "", listOf(image))
    }

    // ---------------------------------------------------------------- TikTok photo slides
    private val TT_DATA = Regex("<script[^>]+id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\"[^>]*>([\\s\\S]*?)</script>")

    private fun tiktok(url: String): Post? {
        val html = Web.get(url, headersFor(url))
        val raw = TT_DATA.find(html)?.groupValues?.get(1) ?: return null
        val item = JSONObject(raw).optJSONObject("__DEFAULT_SCOPE__")
            ?.optJSONObject("webapp.video-detail")?.optJSONObject("itemInfo")?.optJSONObject("itemStruct") ?: return null
        val list = item.optJSONObject("imagePost")?.optJSONArray("images") ?: return null
        val images = (0 until list.length()).mapNotNull { i ->
            list.optJSONObject(i)?.optJSONObject("imageURL")?.optJSONArray("urlList")?.optString(0)?.takeIf { it.startsWith("http") }
        }
        val user = item.optJSONObject("author")?.optString("uniqueId").orEmpty()
        val desc = item.optString("desc", "")
        return Post(desc.lines().firstOrNull()?.take(80)?.ifBlank { null } ?: "TikTok @$user", if (user.isNotBlank()) "@$user" else "", images, desc)
    }

    // ---------------------------------------------------------------- any page: og:image
    private val OG_IMAGE = Regex("<meta[^>]+property=\"og:image\"[^>]+content=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val OG_TITLE = Regex("<meta[^>]+property=\"og:title\"[^>]+content=\"([^\"]*)\"", RegexOption.IGNORE_CASE)

    private fun openGraph(url: String): Post? {
        val html = Web.get(url, headersFor(url))
        val image = OG_IMAGE.find(html)?.groupValues?.get(1)?.let(Web::unescapeHtml) ?: return null
        val title = OG_TITLE.find(html)?.groupValues?.get(1)?.let(Web::unescapeHtml).orEmpty()
        return Post(title.ifBlank { "Foto ${Platform.of(url).label}" }, "", listOf(image))
    }
}

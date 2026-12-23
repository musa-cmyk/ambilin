package com.musacmyk.ambilin

import android.content.Context
import com.musacmyk.ambilin.standar.Diagnostik
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class MediaKind { VIDEO, AUDIO, IMAGE }

data class MediaInfo(
    val url: String,
    val platform: Platform,
    val title: String,
    val uploader: String,
    val duration: Long?,
    val thumbnail: String?,
    val heights: List<Int>,
    val kind: MediaKind,
    val count: Int,
    /** Estimated bytes per choice: "best", "1080", …, "mp3_320", "m4a". Missing = unknown. */
    val sizes: Map<String, Long> = emptyMap(),
    val description: String = "",
    val subtitles: List<SubLang> = emptyList(),
    /** Items of a playlist/carousel, when the link holds more than one. */
    val entries: List<Entry> = emptyList(),
) {
    val hasVideo get() = kind == MediaKind.VIDEO
    val canCut get() = kind != MediaKind.IMAGE && (duration ?: 0) > 0 && count == 1 && platform != Platform.THREADS
}

data class SubLang(val code: String, val name: String, val auto: Boolean)

data class Entry(val index: Int, val title: String, val duration: Long?, val url: String?)

/** Extra choices for one download. Times are in seconds. */
data class Extras(
    val start: Long? = null,
    val end: Long? = null,
    val precise: Boolean = false,
    val subLang: String? = null,
    val subEmbed: Boolean = true,
    val thumbnail: Boolean = false,
    val caption: Boolean = false,
    val playlistItems: String? = null,
) {
    val hasCut get() = start != null || end != null

    companion object {
        /** "1:05", "01:02:03" or "75" → seconds; null when blank or invalid. */
        fun parseTime(text: String): Long? {
            val t = text.trim().replace('.', ':')
            if (t.isEmpty()) return null
            val parts = t.split(':').map { it.toLongOrNull() ?: return null }
            if (parts.size > 3 || parts.any { it < 0 }) return null
            return parts.fold(0L) { acc, v -> acc * 60 + v }
        }

        fun clock(sec: Long): String {
            val h = sec / 3600
            val m = sec % 3600 / 60
            val s = sec % 60
            return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
        }
    }
}

enum class Platform(val label: String, val pattern: Regex) {
    YOUTUBE("YouTube", Regex("youtube\\.com|youtu\\.be", RegexOption.IGNORE_CASE)),
    TIKTOK("TikTok", Regex("tiktok\\.com", RegexOption.IGNORE_CASE)),
    INSTAGRAM("Instagram", Regex("instagram\\.com|instagr\\.am", RegexOption.IGNORE_CASE)),
    FACEBOOK("Facebook", Regex("facebook\\.com|fb\\.watch|fb\\.com", RegexOption.IGNORE_CASE)),
    X("X", Regex("(^|[/.])(twitter|x)\\.com/|//t\\.co/", RegexOption.IGNORE_CASE)),
    THREADS("Threads", Regex("threads\\.(net|com)/", RegexOption.IGNORE_CASE)),
    PINTEREST("Pinterest", Regex("pinterest\\.|pin\\.it", RegexOption.IGNORE_CASE)),
    TELEGRAM("Telegram", Regex("t\\.me/|telegram\\.(me|dog)", RegexOption.IGNORE_CASE)),
    OTHER("Lainnya", Regex("$^"));

    companion object {
        fun of(url: String): Platform = entries.firstOrNull { it != OTHER && it.pattern.containsMatchIn(url) } ?: OTHER
        val supported get() = entries.filter { it != OTHER }
    }
}

enum class Fmt(val label: String, val note: String) {
    MP4("Video MP4", "Paling kompatibel"),
    MP3("Audio MP3", "Musik, rekaman suara"),
    M4A("Audio M4A", "Kualitas asli"),
    ASLI("Asli", "Tanpa konversi"),
}

class EngineException(message: String) : Exception(message)

/** Thin layer over yt-dlp (youtubedl-android). Everything here blocks: call from Dispatchers.IO. */
object Engine {
    private val VIDEO_LADDER = listOf(1080, 720, 480, 360, 240, 144)
    val MP3_RATES = listOf(320, 192, 128)
    private val LINK = Regex("https?://[^\\s\"'<>]+")

    /** All links in a piece of text, in order, without duplicates. */
    fun links(text: String): List<String> =
        LINK.findAll(text).map { it.value.trimEnd('.', ',', ')', ']') }.distinct().toList()

    @Volatile var ready = false
        private set

    @Synchronized
    fun init(context: Context) {
        if (ready) return
        YoutubeDL.getInstance().init(context.applicationContext)
        FFmpeg.getInstance().init(context.applicationContext)
        ready = true
    }

    fun version(context: Context): String =
        (YoutubeDL.getInstance().versionName(context) ?: "?").removePrefix("yt-dlp").trim()

    /** Returns true if a newer yt-dlp was installed. */
    fun update(context: Context): Boolean =
        YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE) ==
            YoutubeDL.UpdateStatus.DONE

    private fun cookiesFile(context: Context) = File(context.filesDir, "cookies.txt")

    fun hasCookies(context: Context) = cookiesFile(context).exists()

    fun saveCookies(context: Context, text: String) = cookiesFile(context).writeText(text)

    fun clearCookies(context: Context) = cookiesFile(context).delete()

    private fun YoutubeDLRequest.common(context: Context, url: String): YoutubeDLRequest {
        addOption("--no-warnings")
        addOption("--socket-timeout", 30)
        addOption("--retries", 5)
        if (Platform.of(url) == Platform.YOUTUBE) addOption("--no-playlist")
        val cookies = cookiesFile(context)
        if (cookies.exists()) addOption("--cookies", cookies.absolutePath)
        return this
    }

    fun info(context: Context, link: String): MediaInfo {
        if (Platform.of(link) == Platform.THREADS) return Threads.fetch(link).toInfo(link)
        val url = Web.expandShare(link)
        val req = YoutubeDLRequest(url)
            .addOption("--dump-single-json")
            .addOption("--flat-playlist")
            .addOption("--skip-download")
            .common(context, url)
        val out = try {
            YoutubeDL.getInstance().execute(req, null, null).out
        } catch (e: Exception) {
            Diagnostik.log("yt-dlp", "Cek $url → " + rawTail(e.message))
            // Photo posts make yt-dlp fail ("no video formats"); try reading the photos instead.
            Photos.fetch(url)?.let { return it.toInfo(url) }
            throw EngineException(friendly(e.message, Logins.noteLoginError(context, url, e.message)))
        }
        val json = try {
            JSONObject(out.substring(out.indexOf('{')))
        } catch (e: Exception) {
            Photos.fetch(url)?.let { return it.toInfo(url) }
            throw EngineException("Tidak ada media yang bisa diunduh dari link ini.")
        }
        return try {
            summarize(url, json)
        } catch (e: EngineException) {
            Photos.fetch(url)?.toInfo(url) ?: throw e
        }
    }

    private fun summarize(url: String, info: JSONObject): MediaInfo {
        val entries = info.optJSONArray("entries")
        val items = mutableListOf<JSONObject>()
        if (entries != null) for (i in 0 until entries.length()) entries.optJSONObject(i)?.let { items += it }
        if (items.isEmpty()) items += info

        val heights = sortedSetOf<Int>(reverseOrder())
        var hasVideo = false
        var hasAudio = false
        for (item in items) {
            if (item.optString("_type") == "url") { hasVideo = true; hasAudio = true }
            val formats: JSONArray = item.optJSONArray("formats") ?: JSONArray().put(item)
            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                val v = f.optString("vcodec", "")
                val a = f.optString("acodec", "")
                val h = f.optInt("height", 0)
                if (h > 0 && v != "none") { heights += h; hasVideo = true }
                else if (v.isNotEmpty() && v != "none" && v != "null") hasVideo = true
                if (a.isNotEmpty() && a != "none" && a != "null") hasAudio = true
                val ext = f.optString("ext", "")
                if (v.isEmpty() && a.isEmpty() && ext in setOf("mp4", "webm", "mov", "mkv")) { hasVideo = true; hasAudio = true }
                if (v.isEmpty() && a.isEmpty() && ext in setOf("mp3", "m4a", "ogg", "opus", "wav")) hasAudio = true
            }
        }
        if (!hasVideo && !hasAudio) {
            throw EngineException("Link ini tidak berisi video atau audio.")
        }
        if (hasVideo && heights.isEmpty()) heights += VIDEO_LADDER
        val first = items.first()
        fun str(key: String) = info.optString(key, "").ifBlank { first.optString(key, "") }.takeIf { it != "null" }.orEmpty()
        var thumb = str("thumbnail")
        if (thumb.isBlank()) {
            val thumbs = first.optJSONArray("thumbnails") ?: info.optJSONArray("thumbnails")
            if (thumbs != null && thumbs.length() > 0) thumb = thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
        }
        val duration = ((info.opt("duration") ?: first.opt("duration")) as? Number)?.toLong()
        // Sizes only make sense for a single item with a format list.
        val sizes = if (entries == null) estimateSizes(info, duration) else emptyMap()
        val list = if (items.size > 1) items.mapIndexed { i, e ->
            Entry(
                index = i + 1,
                title = e.optString("title", "").takeIf { it.isNotBlank() && it != "null" } ?: "Item ${i + 1}",
                duration = (e.opt("duration") as? Number)?.toLong(),
                url = e.optString("url", "").takeIf { e.optString("_type") == "url" && it.startsWith("http") },
            )
        } else emptyList()
        return MediaInfo(
            url = url,
            platform = Platform.of(url),
            title = str("title").ifBlank { "Tanpa judul" },
            uploader = str("uploader").ifBlank { str("channel") },
            duration = duration,
            thumbnail = thumb.ifBlank { null },
            heights = heights.toList(),
            kind = if (hasVideo) MediaKind.VIDEO else MediaKind.AUDIO,
            count = if (entries != null) items.size else 1,
            sizes = sizes,
            description = str("description"),
            subtitles = if (entries == null) subtitleChoices(info) else emptyList(),
            entries = list,
        )
    }

    private val LANG_NAMES = mapOf(
        "id" to "Indonesia", "en" to "Inggris", "ar" to "Arab", "ms" to "Melayu", "jv" to "Jawa",
        "ja" to "Jepang", "ko" to "Korea", "zh" to "Mandarin", "es" to "Spanyol", "fr" to "Prancis",
        "de" to "Jerman", "hi" to "Hindi", "tr" to "Turki", "ru" to "Rusia", "pt" to "Portugis",
    )

    /** Indonesian and English first (made by the uploader if possible, else automatic), then other real ones. */
    private fun subtitleChoices(info: JSONObject): List<SubLang> {
        fun keys(name: String) = info.optJSONObject(name)?.keys()?.asSequence()?.filter { it != "live_chat" }?.toList().orEmpty()
        val manual = keys("subtitles").map { it.substringBefore('-') }.toSet()
        val auto = keys("automatic_captions").map { it.substringBefore('-') }.toSet()
        val out = mutableListOf<SubLang>()
        for (code in listOf("id", "en")) {
            when (code) {
                in manual -> out += SubLang(code, LANG_NAMES.getValue(code), auto = false)
                in auto -> out += SubLang(code, LANG_NAMES.getValue(code), auto = true)
            }
        }
        manual.filter { it !in setOf("id", "en") }.sorted().take(3).forEach {
            out += SubLang(it, LANG_NAMES[it] ?: it.uppercase(), auto = false)
        }
        return out
    }

    private fun sizeOf(f: JSONObject, duration: Long?): Long {
        val exact = f.optLong("filesize", 0L)
        if (exact > 0) return exact
        val approx = f.optLong("filesize_approx", 0L)
        if (approx > 0) return approx
        val tbr = f.optDouble("tbr", 0.0)
        return if (!tbr.isNaN() && tbr > 0 && duration != null && duration > 0) (tbr * 125 * duration).toLong() else 0L
    }

    /** Rough size per quality, mirroring the format choice made in [download]. */
    private fun estimateSizes(info: JSONObject, duration: Long?): Map<String, Long> {
        val formats = info.optJSONArray("formats") ?: return emptyMap()
        val list = (0 until formats.length()).mapNotNull { formats.optJSONObject(it) }
        fun codec(f: JSONObject, k: String) = f.optString(k, "none").let { if (it == "null") "none" else it }

        val audioOnly = list.filter { codec(it, "vcodec") == "none" && codec(it, "acodec") != "none" }
        val bestAudio = (audioOnly.filter { it.optString("ext") == "m4a" }.ifEmpty { audioOnly })
            .maxOfOrNull { sizeOf(it, duration) } ?: 0L

        val out = mutableMapOf<String, Long>()
        val byHeight = list.filter { codec(it, "vcodec") != "none" && it.optInt("height", 0) > 0 }
            .groupBy { it.optInt("height") }
        for ((h, group) in byHeight) {
            val pick = group.filter { codec(it, "vcodec").startsWith("avc") }.maxByOrNull { sizeOf(it, duration) }
                ?: group.maxByOrNull { sizeOf(it, duration) } ?: continue
            var size = sizeOf(pick, duration)
            if (size <= 0) continue
            if (codec(pick, "acodec") == "none") size += bestAudio
            out[h.toString()] = size
        }
        byHeight.keys.maxOrNull()?.let { top -> out[top.toString()]?.let { out["best"] = it } }
        // Quality "720" picks the best format at or below 720p.
        val heightsDesc = byHeight.keys.sortedDescending()
        for (h in VIDEO_LADDER) if (out[h.toString()] == null) {
            heightsDesc.firstOrNull { it <= h }?.let { below -> out[below.toString()]?.let { out[h.toString()] = it } }
        }
        if (bestAudio > 0) out["m4a"] = bestAudio
        if (duration != null && duration > 0) for (k in MP3_RATES) out["mp3_$k"] = duration * k * 125L
        return out
    }

    /**
     * Downloads [sources] into [workDir] and returns the finished files.
     * [outBase] fixes the file name (used for direct media links, which have no title).
     * [onProgress] gets (percent or null, status line).
     */
    fun download(
        context: Context,
        sources: List<String>,
        fmt: Fmt,
        quality: String,
        workDir: File,
        jobId: String,
        outBase: String? = null,
        headers: Map<String, String> = emptyMap(),
        extras: Extras = Extras(),
        onProgress: (Float?, String) -> Unit,
    ): List<File> {
        workDir.mkdirs()
        val req = if (sources.size == 1) YoutubeDLRequest(sources.first()) else YoutubeDLRequest(sources)
        req.common(context, sources.first())
        val name = when {
            outBase == null -> "%(title).80B%(playlist_index& - {}|)s.%(ext)s"
            sources.size > 1 -> "$outBase %(autonumber)s.%(ext)s"
            else -> "$outBase.%(ext)s"
        }
        req.addOption("-o", File(workDir, name).absolutePath)
        req.addOption("--windows-filenames")
        req.addOption("--playlist-end", 100)
        req.addOption("--newline")
        for ((k, v) in headers) req.addOption("--add-header", "$k:$v")
        applyExtras(req, extras, fmt, File(workDir, EXTRAS_DIR), name)
        val res = if (quality == "best") "res" else "res:$quality"
        when (fmt) {
            Fmt.MP4 -> {
                req.addOption("-f", "bv*+ba/b")
                req.addOption("-S", "$res,vcodec:h264,acodec:aac,ext:mp4:m4a")
                req.addOption("--merge-output-format", "mp4")
                req.addOption("--remux-video", "mp4")
            }
            Fmt.MP3 -> {
                req.addOption("-f", "ba/b")
                req.addOption("-x")
                req.addOption("--audio-format", "mp3")
                req.addOption("--audio-quality", (quality.toIntOrNull() ?: 192).toString() + "K")
            }
            Fmt.M4A -> {
                req.addOption("-f", "ba[ext=m4a]/ba/b")
                req.addOption("-x")
                req.addOption("--audio-format", "m4a")
                req.addOption("--audio-quality", "0")
            }
            Fmt.ASLI -> {
                req.addOption("-f", "bv*+ba/b")
                req.addOption("-S", "res,br")
            }
        }

        var part = 0
        try {
            YoutubeDL.getInstance().execute(req, jobId) { progress, _, line ->
                val stage = when {
                    line.startsWith("[download] Destination") -> { part++; null }
                    line.startsWith("[Merger]") -> "Menggabungkan video + audio..."
                    line.startsWith("[ExtractAudio]") -> "Mengonversi audio..."
                    line.startsWith("[VideoRemuxer]") -> "Merapikan berkas..."
                    line.startsWith("[EmbedSubtitle]") -> "Menanam subtitle..."
                    line.startsWith("[info] Writing video subtitles") -> "Mengambil subtitle..."
                    line.startsWith("[ThumbnailsConvertor]") || line.startsWith("[info] Writing video thumbnail") -> "Menyimpan thumbnail..."
                    line.startsWith("[download]") && line.contains("%") ->
                        if (part > 1) "Mengunduh bagian $part..." else "Mengunduh..."
                    else -> null
                }
                if (stage != null) {
                    val processing = !line.startsWith("[download]")
                    onProgress(if (processing) null else progress.coerceIn(0f, 100f), stage)
                }
            }
        } catch (e: YoutubeDL.CanceledException) {
            throw e
        } catch (e: Exception) {
            Diagnostik.log("yt-dlp", "Unduh ${sources.first()} (${fmt.name} $quality) → " + rawTail(e.message))
            // YouTube often limits subtitles: still deliver the video, without them.
            if (extras.subLang != null && e.message.orEmpty().contains("subtitle", ignoreCase = true)) {
                workDir.deleteRecursively()
                onProgress(null, "Subtitle dibatasi platform, mengunduh video tanpa subtitle...")
                return download(context, sources, fmt, quality, workDir, jobId, outBase, headers, extras.copy(subLang = null), onProgress)
            }
            throw EngineException(friendly(e.message, Logins.noteLoginError(context, sources.first(), e.message)))
        }
        return finishedFiles(workDir)
    }

    const val EXTRAS_DIR = "tambahan"

    /** Cut, subtitles and thumbnail. Side files land in [extrasDir] and are saved next to the video. */
    private fun applyExtras(req: YoutubeDLRequest, x: Extras, fmt: Fmt, extrasDir: File, name: String) {
        if (x.hasCut) {
            val from = Extras.clock(x.start ?: 0)
            val to = x.end?.let { Extras.clock(it) } ?: "inf"
            req.addOption("--download-sections", "*$from-$to")
            if (x.precise) req.addOption("--force-keyframes-at-cuts")
        }
        x.playlistItems?.let { req.addOption("--playlist-items", it) }
        val lang = x.subLang
        if (lang != null) {
            req.addOption("--write-subs")
            req.addOption("--write-auto-subs")
            req.addOption("--sub-langs", "$lang.*,$lang")
            req.addOption("--sub-format", "srt/vtt/best")
            req.addOption("--convert-subs", "srt")
            req.addOption("-o", "subtitle:" + File(extrasDir, name).absolutePath)
            if (x.subEmbed && (fmt == Fmt.MP4 || fmt == Fmt.ASLI)) req.addOption("--embed-subs")
        }
        if (x.thumbnail) {
            req.addOption("--write-thumbnail")
            req.addOption("--convert-thumbnails", "jpg")
            req.addOption("-o", "thumbnail:" + File(extrasDir, name).absolutePath)
        }
    }

    /** Subtitles, thumbnail and caption written beside the main file. */
    fun extraFiles(workDir: File): List<File> =
        File(workDir, EXTRAS_DIR).listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }?.sortedBy { it.name }.orEmpty()

    fun finishedFiles(workDir: File): List<File> {
        val files = workDir.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") && !it.name.endsWith(".json") }
            .orEmpty()
        if (files.isEmpty()) throw EngineException("Tidak ada berkas yang berhasil diunduh.")
        return files.sortedBy { it.name }
    }

    fun cancel(jobId: String) {
        runCatching { YoutubeDL.getInstance().destroyProcessById(jobId) }
    }

    fun safeName(title: String) =
        title.replace(Regex("[\\\\/:*?\"<>|%\\n\\r\\t]+"), " ").replace(Regex("\\s+"), " ").trim().take(80).ifBlank { "unduhan" }

    /** The last few meaningful lines of yt-dlp's own error output, for the diagnostic log. */
    private fun rawTail(raw: String?): String =
        raw.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("[debug]") }
            .takeLast(4).joinToString(" | ").take(800)

    /** [ended]: the login that was sent along but no longer seems to be accepted. */
    fun friendly(raw: String?, ended: Logins.Site? = null): String {
        val msg = (raw ?: "").lines().lastOrNull { it.contains("ERROR") } ?: raw.orEmpty()
        val clean = msg.replace(Regex("\u001B\\[[0-9;]*m"), "").replace("ERROR: ", "").trim()
        val low = clean.lowercase()
        return when {
            ended != null ->
                "Login ${ended.label} mungkin sudah berakhir. Masuk lagi, lalu tekan Ulangi. (Akun privat yang tidak Anda ikuti tetap tidak bisa.)"
            "login" in low || "cookies" in low || "rate-limit" in low || "private" in low || "authenticat" in low ->
                "Konten ini butuh login atau sedang dibatasi platform. Masuk dulu di Pengaturan → Akun, atau coba lagi nanti."
            "unsupported url" in low -> "Link ini belum didukung. Pastikan link mengarah ke satu postingan/video."
            "no video" in low -> "Tidak ada video di link ini (mungkin postingan foto)."
            "unable to download" in low || "timed out" in low || "resolve" in low || "network" in low ->
                "Gagal terhubung. Periksa koneksi internet lalu coba lagi. Jika tetap gagal, tekan Perbarui mesin di Pengaturan."
            clean.isBlank() -> "Terjadi kesalahan yang tidak diketahui."
            else -> clean.take(300)
        }
    }
}

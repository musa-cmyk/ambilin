package com.musacmyk.ambilin

import android.content.Context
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
) {
    val hasVideo get() = kind == MediaKind.VIDEO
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

    fun version(context: Context): String = YoutubeDL.getInstance().versionName(context) ?: "?"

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

    fun info(context: Context, url: String): MediaInfo {
        if (Platform.of(url) == Platform.THREADS) return Threads.fetch(url).toInfo(url)
        val req = YoutubeDLRequest(url)
            .addOption("--dump-single-json")
            .addOption("--flat-playlist")
            .addOption("--skip-download")
            .common(context, url)
        val out = try {
            YoutubeDL.getInstance().execute(req, null, null).out
        } catch (e: Exception) {
            throw EngineException(friendly(e.message))
        }
        val json = try {
            JSONObject(out.substring(out.indexOf('{')))
        } catch (e: Exception) {
            throw EngineException("Tidak ada media yang bisa diunduh dari link ini.")
        }
        return summarize(url, json)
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
            throw EngineException("Link ini berisi foto. Versi HP baru mendukung foto dari Threads; untuk platform lain pakai Ambilin versi laptop.")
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
        )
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
            throw EngineException(friendly(e.message))
        }
        return finishedFiles(workDir)
    }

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

    fun friendly(raw: String?): String {
        val msg = (raw ?: "").lines().lastOrNull { it.contains("ERROR") } ?: raw.orEmpty()
        val clean = msg.replace(Regex("\u001B\\[[0-9;]*m"), "").replace("ERROR: ", "").trim()
        val low = clean.lowercase()
        return when {
            "login" in low || "cookies" in low || "rate-limit" in low || "private" in low || "authenticat" in low ->
                "Konten ini butuh login atau sedang dibatasi platform. Impor cookies.txt di Pengaturan, atau coba lagi nanti."
            "unsupported url" in low -> "Link ini belum didukung. Pastikan link mengarah ke satu postingan/video."
            "no video" in low -> "Tidak ada video di link ini (mungkin postingan foto)."
            "unable to download" in low || "timed out" in low || "resolve" in low || "network" in low ->
                "Gagal terhubung. Periksa koneksi internet lalu coba lagi. Jika tetap gagal, tekan Perbarui mesin di Pengaturan."
            clean.isBlank() -> "Terjadi kesalahan yang tidak diketahui."
            else -> clean.take(300)
        }
    }
}

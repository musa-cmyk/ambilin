package com.musacmyk.ambilin

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class MediaInfo(
    val url: String,
    val platform: Platform,
    val title: String,
    val uploader: String,
    val duration: Long?,
    val thumbnail: String?,
    val heights: List<Int>,
    val hasVideo: Boolean,
    val count: Int,
)

enum class Platform(val label: String, val pattern: Regex) {
    YOUTUBE("YouTube", Regex("youtube\\.com|youtu\\.be", RegexOption.IGNORE_CASE)),
    TIKTOK("TikTok", Regex("tiktok\\.com", RegexOption.IGNORE_CASE)),
    INSTAGRAM("Instagram", Regex("instagram\\.com|instagr\\.am", RegexOption.IGNORE_CASE)),
    FACEBOOK("Facebook", Regex("facebook\\.com|fb\\.watch|fb\\.com", RegexOption.IGNORE_CASE)),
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

    @Volatile var ready = false
        private set

    fun init(context: Context) {
        if (ready) return
        YoutubeDL.getInstance().init(context)
        FFmpeg.getInstance().init(context)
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
            throw EngineException("Link ini berisi foto. Versi HP baru mendukung video dan audio; untuk foto pakai Ambilin versi laptop.")
        }
        if (hasVideo && heights.isEmpty()) heights += VIDEO_LADDER
        val first = items.first()
        fun str(key: String) = info.optString(key, "").ifBlank { first.optString(key, "") }.takeIf { it != "null" }.orEmpty()
        var thumb = str("thumbnail")
        if (thumb.isBlank()) {
            val thumbs = first.optJSONArray("thumbnails") ?: info.optJSONArray("thumbnails")
            if (thumbs != null && thumbs.length() > 0) thumb = thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
        }
        val duration = (info.opt("duration") ?: first.opt("duration")) as? Number
        return MediaInfo(
            url = url,
            platform = Platform.of(url),
            title = str("title").ifBlank { "Tanpa judul" },
            uploader = str("uploader").ifBlank { str("channel") },
            duration = duration?.toLong(),
            thumbnail = thumb.ifBlank { null },
            heights = heights.toList(),
            hasVideo = hasVideo,
            count = if (entries != null) items.size else 1,
        )
    }

    /**
     * Downloads into [workDir] and returns the finished files.
     * [onProgress] gets (percent or null, status line).
     */
    fun download(
        context: Context,
        url: String,
        fmt: Fmt,
        quality: String,
        workDir: File,
        jobId: String,
        onProgress: (Float?, String) -> Unit,
    ): List<File> {
        workDir.mkdirs()
        val req = YoutubeDLRequest(url).common(context, url)
        req.addOption("-o", File(workDir, "%(title).80B%(playlist_index& - {}|)s.%(ext)s").absolutePath)
        req.addOption("--windows-filenames")
        req.addOption("--playlist-end", 100)
        req.addOption("--newline")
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
        val files = workDir.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") && !it.name.endsWith(".json") }
            .orEmpty()
        if (files.isEmpty()) throw EngineException("Tidak ada berkas yang berhasil diunduh.")
        return files.sortedBy { it.name }
    }

    fun cancel(jobId: String) {
        YoutubeDL.getInstance().destroyProcessById(jobId)
    }

    fun friendly(raw: String?): String {
        val msg = (raw ?: "").lines().lastOrNull { it.contains("ERROR") } ?: raw.orEmpty()
        val clean = msg.replace(Regex("\u001B\\[[0-9;]*m"), "").replace("ERROR: ", "").trim()
        val low = clean.lowercase()
        return when {
            "login" in low || "cookies" in low || "rate-limit" in low || "private" in low ->
                "Konten ini butuh login atau sedang dibatasi platform. Impor cookies.txt di Pengaturan, atau coba lagi nanti."
            "unsupported url" in low -> "Link ini belum didukung. Pastikan link mengarah ke satu postingan/video."
            "no video formats" in low -> "Tidak ada video di link ini (mungkin postingan foto)."
            "unable to download" in low || "timed out" in low || "resolve" in low || "network" in low ->
                "Gagal terhubung. Periksa koneksi internet lalu coba lagi. Jika tetap gagal, tekan Perbarui mesin di Pengaturan."
            clean.isBlank() -> "Terjadi kesalahan yang tidak diketahui."
            else -> clean.take(300)
        }
    }
}

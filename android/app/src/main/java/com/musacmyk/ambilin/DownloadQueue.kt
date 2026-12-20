package com.musacmyk.ambilin

import android.content.Context
import com.musacmyk.ambilin.standar.Diagnostik
import com.musacmyk.ambilin.standar.Standar
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap

enum class TaskStatus { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

data class DownloadTask(
    val id: String,
    val url: String,
    val title: String,
    val platform: Platform,
    val thumbnail: String?,
    val fmt: Fmt,
    val quality: String,
    val status: TaskStatus = TaskStatus.QUEUED,
    val progress: Float? = null,
    val stage: String = "Menunggu giliran",
    val result: SavedFile? = null,
    val error: String? = null,
    val extras: Extras = Extras(),
    /** Text for the caption file: title, uploader, source link and description. */
    val caption: String? = null,
    val extraCount: Int = 0,
    /** Known when the link was checked first; null for links queued straight away. */
    val kind: MediaKind? = null,
) {
    val active get() = status == TaskStatus.QUEUED || status == TaskStatus.RUNNING
    val label get() = when (fmt) {
        Fmt.MP4 -> "MP4 " + if (quality == "best") "Terbaik" else "${quality}p"
        Fmt.MP3 -> "MP3 $quality kbps"
        Fmt.M4A -> "M4A"
        Fmt.ASLI -> "Asli"
    } + buildString {
        if (extras.hasCut) append(" · " + Extras.clock(extras.start ?: 0) + "–" + (extras.end?.let { Extras.clock(it) } ?: "akhir"))
        if (extras.subLang != null) append(" · sub " + extras.subLang)
        extras.playlistItems?.let { append(" · item $it") }
    }
}

/**
 * App-wide download queue. Tasks run one at a time on their own scope, so they keep going
 * when the screen is closed; [DownloadService] keeps the process alive and shows progress.
 */
object DownloadQueue {
    private lateinit var app: Context
    private lateinit var store: History
    private lateinit var prefs: Prefs
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cancelled: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks

    private val _history = MutableStateFlow<List<HistoryItem>>(emptyList())
    val history: StateFlow<List<HistoryItem>> = _history

    @Synchronized
    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        store = History(app)
        prefs = Prefs(app)
        Web.loadCookies(app)
        _history.value = store.load()
        scope.launch { runLoop() }
    }

    fun add(
        url: String, title: String, platform: Platform, thumbnail: String?, fmt: Fmt, quality: String,
        extras: Extras = Extras(), caption: String? = null, kind: MediaKind? = null,
    ): DownloadTask {
        val task = DownloadTask(
            id = UUID.randomUUID().toString().take(12),
            url = url, title = title, platform = platform, thumbnail = thumbnail, fmt = fmt, quality = quality,
            extras = extras, caption = caption, kind = kind,
        )
        _tasks.update { it + task }
        DownloadService.start(app)
        return task
    }

    fun cancel(id: String) {
        val t = _tasks.value.firstOrNull { it.id == id } ?: return
        when (t.status) {
            TaskStatus.QUEUED -> update(id) { it.copy(status = TaskStatus.CANCELLED, stage = "Dibatalkan") }
            TaskStatus.RUNNING -> {
                cancelled += id
                update(id) { it.copy(stage = "Membatalkan...") }
                Engine.cancel(id)
            }
            else -> Unit
        }
    }

    fun cancelAll() = _tasks.value.filter { it.active }.forEach { cancel(it.id) }

    fun retry(id: String) {
        update(id) { it.copy(status = TaskStatus.QUEUED, stage = "Menunggu giliran", progress = null, error = null) }
        DownloadService.start(app)
    }

    fun remove(id: String) = _tasks.update { list -> list.filterNot { it.id == id && !it.active } }

    fun clearFinished() = _tasks.update { list -> list.filter { it.active } }

    fun forget(uri: String) {
        _history.value = store.remove(uri)
    }

    fun clearHistory() {
        store.clear()
        _history.value = emptyList()
    }

    fun isQueued(url: String) = _tasks.value.any { it.url == url && it.active }

    private fun update(id: String, change: (DownloadTask) -> DownloadTask) =
        _tasks.update { list -> list.map { if (it.id == id) change(it) else it } }

    fun captionText(title: String, uploader: String, url: String, description: String) = buildString {
        appendLine("Judul     : $title")
        if (uploader.isNotBlank()) appendLine("Pembuat   : $uploader")
        appendLine("Sumber    : $url")
        appendLine("Diunduh   : ${History.now()} (Ambilin)")
        if (description.isNotBlank()) {
            appendLine()
            appendLine(description.trim())
        }
    }

    private suspend fun runLoop() {
        while (true) {
            _tasks.first { list -> list.any { it.status == TaskStatus.QUEUED } }
            val next = _tasks.value.firstOrNull { it.status == TaskStatus.QUEUED } ?: continue
            run(next)
        }
    }

    private fun run(t: DownloadTask) {
        val id = t.id
        cancelled -= id
        update(id) { it.copy(status = TaskStatus.RUNNING, stage = "Menyiapkan...", progress = null) }
        val workDir = File(app.cacheDir, "unduh/$id")
        val progress: (Float?, String) -> Unit = { p, stage ->
            if (id !in cancelled) update(id) { it.copy(progress = p, stage = stage) }
        }
        try {
            while (prefs.wifiOnly && Prefs.onMeteredNetwork(app)) {
                if (id in cancelled) throw CancellationException()
                update(id) { it.copy(stage = "Menunggu Wi-Fi (atur di Pengaturan)", progress = null) }
                Thread.sleep(4000)
            }
            Engine.init(app)
            var title = t.title
            var caption = t.caption
            val files: List<File> = if (t.platform == Platform.THREADS) {
                progress(null, "Membaca postingan Threads...")
                val post = Threads.fetch(t.url)
                title = post.title
                caption = captionText(post.title, "@" + post.user, t.url, post.text)
                update(id) { it.copy(title = post.title, thumbnail = it.thumbnail ?: post.images.firstOrNull()) }
                val base = Engine.safeName(post.title)
                if (post.videos.isNotEmpty()) {
                    Engine.download(app, post.videos, t.fmt, "best", workDir, id, base, Threads.headers, onProgress = progress)
                }
                val wantsPhotos = t.fmt == Fmt.MP4 || t.fmt == Fmt.ASLI
                if (post.images.isNotEmpty() && (post.videos.isEmpty() || wantsPhotos)) {
                    if (!wantsPhotos) throw EngineException("Postingan ini hanya berisi foto, pilih format Asli.")
                    Threads.downloadImages(post.images, workDir, base, { id in cancelled }, progress)
                }
                Engine.finishedFiles(workDir)
            } else {
                var kind = t.kind
                var src = t.url
                if (title.isBlank() || kind == null) {
                    progress(null, "Membaca link...")
                    val info = Engine.info(app, t.url)
                    src = info.url
                    title = info.title
                    kind = info.kind
                    caption = captionText(info.title, info.uploader, t.url, info.description)
                    update(id) { it.copy(title = info.title, thumbnail = info.thumbnail ?: it.thumbnail, kind = info.kind) }
                }
                if (kind == MediaKind.IMAGE) {
                    if (t.fmt == Fmt.MP3 || t.fmt == Fmt.M4A) throw EngineException("Postingan ini berisi foto, bukan audio.")
                    progress(null, "Membaca foto...")
                    val post = Photos.fetch(src) ?: throw EngineException("Foto di link ini tidak bisa dibaca. Coba login dulu di Pengaturan.")
                    if (caption == null) caption = captionText(post.title, post.uploader, t.url, post.text)
                    Web.downloadImages(post.images, workDir, Engine.safeName(title), Photos.headersFor(src), { id in cancelled }, progress)
                } else {
                    Engine.download(app, listOf(src), t.fmt, t.quality, workDir, id, extras = t.extras, onProgress = progress)
                }
            }
            if (id in cancelled) throw CancellationException()
            update(id) { it.copy(progress = null, stage = "Menyimpan ke folder Download...") }
            if (t.extras.caption && caption != null) {
                File(workDir, Engine.EXTRAS_DIR).apply { mkdirs() }
                    .resolve(Engine.safeName(title) + " - sumber.txt").writeText(caption)
            }
            val sub = if (prefs.folderPerPlatform) t.platform.label else null
            val saved = OutputStore.saveResult(app, files, title, workDir, sub)
            val extras = Engine.extraFiles(workDir).map { OutputStore.saveFile(app, it, sub) }
            update(id) {
                it.copy(status = TaskStatus.DONE, stage = "Selesai", progress = 100f, result = saved, extraCount = extras.size)
            }
            val now = History.now()
            for (x in extras.asReversed()) {
                store.add(HistoryItem(title, t.platform.label, x.name.substringAfterLast('.').uppercase(), x.name, x.uri.toString(), x.mime, x.size, now))
            }
            _history.value = store.add(
                HistoryItem(title, t.platform.label, t.label, saved.name, saved.uri.toString(), saved.mime, saved.size, now)
            )
            Standar.recordSuccess()
        } catch (e: Throwable) {
            val wasCancelled = id in cancelled || e is YoutubeDL.CanceledException || e is CancellationException
            if (!wasCancelled) {
                Diagnostik.log("UNDUH", "${t.platform.label} · ${t.label} · ${t.url} → ${e.message}",
                    e.takeUnless { it is EngineException })
            }
            update(id) {
                if (wasCancelled) it.copy(status = TaskStatus.CANCELLED, stage = "Dibatalkan", progress = null)
                else it.copy(status = TaskStatus.FAILED, stage = "Gagal", progress = null,
                    error = e.message?.takeIf { m -> m.isNotBlank() } ?: "Unduhan gagal")
            }
        } finally {
            workDir.deleteRecursively()
            cancelled -= id
        }
    }
}

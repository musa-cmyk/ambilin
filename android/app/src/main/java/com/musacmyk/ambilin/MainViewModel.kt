package com.musacmyk.ambilin

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class Phase { STARTING, IDLE, CHECKING, READY, DOWNLOADING, DONE }

data class UiState(
    val phase: Phase = Phase.STARTING,
    val url: String = "",
    val info: MediaInfo? = null,
    val format: Fmt = Fmt.MP4,
    val quality: String = "best",
    val progress: Float? = null,
    val stage: String = "",
    val result: SavedFile? = null,
    val error: String? = null,
    val history: List<HistoryItem> = emptyList(),
    val engineVersion: String = "",
    val updating: Boolean = false,
    val notice: String? = null,
    val hasCookies: Boolean = false,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    private val history = History(app)
    private val _state = MutableStateFlow(UiState(history = history.load()))
    val state: StateFlow<UiState> = _state

    private var jobId: String? = null
    private var work: Job? = null
    private var pendingCheck = false

    init {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { Engine.init(ctx) }
                val v = withContext(Dispatchers.IO) { Engine.version(ctx) }
                _state.update { it.copy(phase = Phase.IDLE, engineVersion = v, hasCookies = Engine.hasCookies(ctx)) }
                if (pendingCheck) check()
                // Platforms change often: refresh yt-dlp quietly in the background.
                launch(Dispatchers.IO) {
                    val updated = runCatching { Engine.update(ctx) }.getOrDefault(false)
                    if (updated) _state.update { it.copy(engineVersion = Engine.version(ctx)) }
                }
            } catch (e: Throwable) {
                _state.update { it.copy(phase = Phase.IDLE, error = "Mesin unduh gagal disiapkan: ${e.message}") }
            }
        }
    }

    fun setUrl(url: String) = _state.update { it.copy(url = url, error = null) }

    /** From "Bagikan → Ambilin": pull the first link out of the shared text and check it. */
    fun receiveShared(text: String) {
        val link = Regex("https?://\\S+").find(text)?.value ?: return
        _state.update { it.copy(url = link, error = null, info = null, result = null) }
        if (Engine.ready && _state.value.phase != Phase.DOWNLOADING) check() else pendingCheck = true
    }

    fun check() {
        val url = _state.value.url.trim()
        if (!url.startsWith("http")) {
            _state.update { it.copy(error = "Tempel link yang diawali http:// atau https://") }
            return
        }
        pendingCheck = false
        _state.update { it.copy(phase = Phase.CHECKING, error = null, info = null, result = null) }
        viewModelScope.launch {
            try {
                val info = withContext(Dispatchers.IO) { Engine.info(ctx, url) }
                val fmt = if (info.hasVideo) Fmt.MP4 else Fmt.MP3
                _state.update {
                    it.copy(phase = Phase.READY, info = info, format = fmt, quality = defaultQuality(fmt))
                }
            } catch (e: Throwable) {
                _state.update { it.copy(phase = Phase.IDLE, error = e.message ?: "Gagal memeriksa link") }
            }
        }
    }

    private fun defaultQuality(fmt: Fmt) = if (fmt == Fmt.MP3) "192" else "best"

    fun setFormat(fmt: Fmt) = _state.update { it.copy(format = fmt, quality = defaultQuality(fmt)) }

    fun setQuality(q: String) = _state.update { it.copy(quality = q) }

    fun download() {
        val s = _state.value
        val info = s.info ?: return
        val id = UUID.randomUUID().toString().take(12)
        jobId = id
        val workDir = File(ctx.cacheDir, "unduh/$id")
        _state.update { it.copy(phase = Phase.DOWNLOADING, progress = null, stage = "Menyiapkan...", error = null) }
        work = viewModelScope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    val files = Engine.download(ctx, info.url, s.format, s.quality, workDir, id) { p, stage ->
                        _state.update { it.copy(progress = p, stage = stage) }
                    }
                    _state.update { it.copy(progress = null, stage = "Menyimpan ke folder Download...") }
                    OutputStore.saveResult(ctx, files, info.title, workDir)
                }
                val items = history.add(
                    HistoryItem(
                        info.title, info.platform.label, s.format.name, saved.name,
                        saved.uri.toString(), saved.mime, saved.size, History.now(),
                    )
                )
                _state.update { it.copy(phase = Phase.DONE, result = saved, history = items) }
            } catch (e: YoutubeDL.CanceledException) {
                _state.update { it.copy(phase = Phase.READY, notice = "Unduhan dibatalkan") }
            } catch (e: Throwable) {
                _state.update {
                    it.copy(phase = Phase.READY, error = if (jobId == null) null else (e.message ?: "Unduhan gagal"))
                }
            } finally {
                withContext(Dispatchers.IO) { workDir.deleteRecursively() }
                jobId = null
            }
        }
    }

    fun cancel() {
        val id = jobId ?: return
        jobId = null
        viewModelScope.launch(Dispatchers.IO) { runCatching { Engine.cancel(id) } }
        _state.update { it.copy(phase = Phase.READY, notice = "Unduhan dibatalkan") }
    }

    fun again() = _state.update { it.copy(phase = Phase.IDLE, url = "", info = null, result = null, error = null) }

    fun clearNotice() = _state.update { it.copy(notice = null) }

    fun clearHistory() {
        history.clear()
        _state.update { it.copy(history = emptyList()) }
    }

    fun updateEngine() {
        if (_state.value.updating) return
        _state.update { it.copy(updating = true) }
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching {
                    if (Engine.update(ctx)) "Mesin unduh diperbarui ke ${Engine.version(ctx)}"
                    else "Mesin unduh sudah versi terbaru"
                }.getOrElse { "Gagal memperbarui: periksa internet" }
            }
            _state.update { it.copy(updating = false, notice = msg, engineVersion = Engine.version(ctx)) }
        }
    }

    fun importCookies(uri: Uri) {
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching {
                    val text = ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                    require(text.contains("\t")) { "bukan format cookies.txt" }
                    Engine.saveCookies(ctx, text)
                    "cookies.txt terpasang"
                }.getOrElse { "Gagal impor: ${it.message}" }
            }
            _state.update { it.copy(notice = msg, hasCookies = Engine.hasCookies(ctx)) }
        }
    }

    fun removeCookies() {
        Engine.clearCookies(ctx)
        _state.update { it.copy(hasCookies = false, notice = "cookies.txt dihapus") }
    }
}

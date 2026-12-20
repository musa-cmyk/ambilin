package com.musacmyk.ambilin

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Phase { STARTING, IDLE, CHECKING, READY }

data class UiState(
    val phase: Phase = Phase.STARTING,
    val url: String = "",
    val info: MediaInfo? = null,
    val format: Fmt = Fmt.MP4,
    val quality: String = "best",
    val error: String? = null,
    val engineVersion: String = "",
    val updating: Boolean = false,
    val notice: String? = null,
    val hasCookies: Boolean = false,
    /** A link found on the clipboard that the user hasn't acted on yet. */
    val clipLink: String? = null,
    // Extra options for the open link
    val cutOn: Boolean = false,
    val cutStart: String = "",
    val cutEnd: String = "",
    val precise: Boolean = false,
    val subLang: String? = null,
    val subEmbed: Boolean = true,
    val saveThumb: Boolean = false,
    val saveCaption: Boolean = false,
    /** Chosen playlist/carousel items (1-based). */
    val picked: Set<Int> = emptySet(),
    val tab: Int = 0,
    // Settings
    val logins: Map<Logins.Site, Boolean> = emptyMap(),
    val defaultFormat: String = "terakhir",
    val defaultQuality: String = "best",
    val wifiOnly: Boolean = false,
    val folderPerPlatform: Boolean = false,
    val shareDirect: Boolean = false,
    val update: AppUpdate? = null,
    val checkingUpdate: Boolean = false,
    val build: Int = 0,
) {
    val links get() = Engine.links(url)
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    private val prefs = app.getSharedPreferences("pengaturan", Context.MODE_PRIVATE)
    private val settings = Prefs(app)
    private val _state = MutableStateFlow(
        UiState(
            defaultFormat = settings.defaultFormat, defaultQuality = settings.defaultQuality,
            wifiOnly = settings.wifiOnly, folderPerPlatform = settings.folderPerPlatform,
            shareDirect = settings.shareDirect, build = Updater.currentBuild(app),
        )
    )
    val state: StateFlow<UiState> = _state

    val tasks = DownloadQueue.tasks
    val history = DownloadQueue.history

    private var pendingCheck = false
    private var checkJob: Job? = null
    private var lastClip: String? = prefs.getString("clip_terakhir", null)

    init {
        DownloadQueue.init(app)
        refreshLogins()
        // Look for a newer Ambilin at most twice a day.
        if (System.currentTimeMillis() - settings.lastUpdateCheck > 12 * 3600_000L) checkUpdate(manual = false)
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

    // ------------------------------------------------------------ remembered choice
    /** The chosen default format, or the last one used when the default is "terakhir". */
    private val lastFormat get() = runCatching {
        Fmt.valueOf(settings.defaultFormat.takeIf { it != "terakhir" } ?: prefs.getString("format", "MP4")!!)
    }.getOrDefault(Fmt.MP4)
    private val lastQuality get() = when (settings.defaultFormat) {
        "terakhir" -> prefs.getString("kualitas", "best") ?: "best"
        "MP4" -> settings.defaultQuality
        "MP3" -> "192"
        else -> "best"
    }

    private fun remember(fmt: Fmt, quality: String) =
        prefs.edit().putString("format", fmt.name).putString("kualitas", quality).apply()

    // ------------------------------------------------------------ input
    fun setUrl(url: String) = _state.update { it.copy(url = url, error = null) }

    /** From "Bagikan → Ambilin". While another link is open, the new one goes straight to the queue. */
    fun receiveShared(text: String) {
        val link = Engine.links(text).firstOrNull() ?: return
        val s = _state.value
        val busy = (s.phase == Phase.CHECKING || s.phase == Phase.READY) && s.url.trim() != link
        if (busy || settings.shareDirect) {
            quickAdd(listOf(link))
            return
        }
        _state.update { it.copy(url = link, error = null, info = null, clipLink = null) }
        if (Engine.ready) check() else pendingCheck = true
    }

    /** Called when the app comes to the front: offer a fresh social link from the clipboard. */
    fun onClipboard(text: String?) {
        val link = Engine.links(text.orEmpty()).firstOrNull() ?: return
        if (Platform.of(link) == Platform.OTHER) return
        val s = _state.value
        if (link == lastClip || link == s.url.trim() || DownloadQueue.isQueued(link)) return
        lastClip = link
        prefs.edit().putString("clip_terakhir", link).apply()
        _state.update { it.copy(clipLink = link) }
    }

    fun acceptClip() {
        val link = _state.value.clipLink ?: return
        _state.update { it.copy(url = link, clipLink = null, info = null, error = null) }
        check()
    }

    fun dismissClip() = _state.update { it.copy(clipLink = null) }

    fun check() {
        val links = _state.value.links
        if (links.isEmpty()) {
            _state.update { it.copy(error = "Tempel link yang diawali http:// atau https://") }
            return
        }
        if (links.size > 1) return // the UI offers "add all to queue" instead
        val url = links.first()
        if (!Engine.ready) { pendingCheck = true; return }
        pendingCheck = false
        checkJob?.cancel()
        _state.update { it.copy(phase = Phase.CHECKING, error = null, info = null) }
        checkJob = viewModelScope.launch {
            try {
                val info = withContext(Dispatchers.IO) { Engine.info(ctx, url) }
                val (fmt, q) = pickDefault(info)
                _state.update {
                    it.copy(
                        phase = Phase.READY, info = info, format = fmt, quality = q,
                        cutOn = false, cutStart = "", cutEnd = "", subLang = null,
                        saveThumb = prefs.getBoolean("thumb", false), saveCaption = prefs.getBoolean("caption", false),
                        picked = info.entries.map { e -> e.index }.toSet(),
                    )
                }
            } catch (e: Throwable) {
                _state.update { it.copy(phase = Phase.IDLE, error = e.message ?: "Gagal memeriksa link") }
            }
        }
    }

    /** Start from the last format the user picked, as long as it fits this link. */
    private fun pickDefault(info: MediaInfo): Pair<Fmt, String> {
        val allowed = formatsFor(info)
        val fmt = lastFormat.takeIf { it in allowed } ?: allowed.first()
        val q = qualitiesFor(info, fmt)
        val quality = when {
            fmt == lastFormat && lastQuality in q -> lastQuality
            fmt == Fmt.MP3 -> "192"
            else -> q.firstOrNull() ?: "best"
        }
        return fmt to quality
    }

    fun setFormat(fmt: Fmt) {
        val info = _state.value.info ?: return
        _state.update { it.copy(format = fmt, quality = if (fmt == Fmt.MP3) "192" else qualitiesFor(info, fmt).firstOrNull() ?: "best") }
    }

    fun setQuality(q: String) = _state.update { it.copy(quality = q) }

    fun setTab(i: Int) = _state.update { it.copy(tab = i) }
    fun setCut(on: Boolean) = _state.update { it.copy(cutOn = on, error = null) }
    fun setCutStart(t: String) = _state.update { it.copy(cutStart = t, error = null) }
    fun setCutEnd(t: String) = _state.update { it.copy(cutEnd = t, error = null) }
    fun setPrecise(on: Boolean) = _state.update { it.copy(precise = on) }
    fun setSub(lang: String?) = _state.update { it.copy(subLang = lang) }
    fun setSubEmbed(on: Boolean) = _state.update { it.copy(subEmbed = on) }
    fun setThumb(on: Boolean) { prefs.edit().putBoolean("thumb", on).apply(); _state.update { it.copy(saveThumb = on) } }
    fun setCaption(on: Boolean) { prefs.edit().putBoolean("caption", on).apply(); _state.update { it.copy(saveCaption = on) } }
    fun togglePick(i: Int) = _state.update { it.copy(picked = if (i in it.picked) it.picked - i else it.picked + i) }
    fun pickAll(all: Boolean) = _state.update { s -> s.copy(picked = if (all) s.info?.entries?.map { it.index }?.toSet().orEmpty() else emptySet()) }

    /** Checks the options and turns them into [Extras]; returns null (with an error shown) when something is off. */
    private fun buildExtras(s: UiState, info: MediaInfo): Extras? {
        var start: Long? = null
        var end: Long? = null
        if (s.cutOn && info.canCut) {
            start = Extras.parseTime(s.cutStart)
            end = Extras.parseTime(s.cutEnd)
            val dur = info.duration ?: Long.MAX_VALUE
            val problem = when {
                s.cutStart.isNotBlank() && start == null -> "Waktu mulai tidak valid. Tulis seperti 1:30 atau 0:45."
                s.cutEnd.isNotBlank() && end == null -> "Waktu selesai tidak valid. Tulis seperti 2:15."
                start == null && end == null -> "Isi waktu mulai atau selesai untuk memotong."
                start != null && start >= dur -> "Waktu mulai melewati durasi video (${Extras.clock(dur)})."
                start != null && end != null && end <= start -> "Waktu selesai harus setelah waktu mulai."
                else -> null
            }
            if (problem != null) {
                _state.update { it.copy(error = problem) }
                return null
            }
            if (end != null && end >= dur) end = null
            if (start == 0L) start = null
        }
        val isVideo = s.format == Fmt.MP4 || s.format == Fmt.ASLI
        return Extras(
            start = start, end = end, precise = s.precise,
            subLang = s.subLang, subEmbed = s.subEmbed && isVideo,
            thumbnail = s.saveThumb && info.platform != Platform.THREADS,
            caption = s.saveCaption,
        )
    }

    // ------------------------------------------------------------ queue
    fun download() {
        val s = _state.value
        val info = s.info ?: return
        val extras = buildExtras(s, info) ?: return
        remember(s.format, s.quality)
        val caption = DownloadQueue.captionText(info.title, info.uploader, info.url, info.description)
        val notice: String
        if (info.entries.isNotEmpty()) {
            val chosen = info.entries.filter { it.index in s.picked }
            if (chosen.isEmpty()) {
                _state.update { it.copy(error = "Pilih minimal satu item.") }
                return
            }
            if (chosen.all { it.url != null }) {
                // Each video gets its own queue entry, file and progress.
                chosen.forEach { e ->
                    DownloadQueue.add(e.url!!, e.title, Platform.of(e.url), null, s.format, s.quality, extras.copy(caption = false),
                        kind = MediaKind.VIDEO)
                }
            } else {
                val items = if (chosen.size == info.entries.size) null else chosen.joinToString(",") { it.index.toString() }
                DownloadQueue.add(info.url, info.title, info.platform, info.thumbnail, s.format, s.quality,
                    extras.copy(playlistItems = items), caption, info.kind)
            }
            notice = "${chosen.size} item masuk antrean"
        } else {
            DownloadQueue.add(info.url, info.title, info.platform, info.thumbnail, s.format, s.quality, extras, caption, info.kind)
            notice = "Masuk antrean: ${info.title.take(40)}"
        }
        _state.update { it.copy(phase = Phase.IDLE, url = "", info = null, error = null, notice = notice) }
    }

    /** Several links pasted at once: queue them all with one format. */
    fun addAll(fmt: Fmt) {
        val links = _state.value.links
        if (links.isEmpty()) return
        val quality = if (fmt == Fmt.MP3) "192" else "best"
        links.forEach { DownloadQueue.add(it, "", Platform.of(it), null, fmt, quality) }
        _state.update { it.copy(phase = Phase.IDLE, url = "", info = null, error = null, notice = "${links.size} link masuk antrean") }
    }

    private fun quickAdd(links: List<String>) {
        val fmt = lastFormat
        val quality = lastQuality
        links.forEach { DownloadQueue.add(it, "", Platform.of(it), null, fmt, quality) }
        val label = DownloadTask("", "", "", Platform.OTHER, null, fmt, quality).label
        _state.update { it.copy(notice = "Langsung masuk antrean ($label)") }
    }

    fun cancelTask(id: String) = DownloadQueue.cancel(id)
    fun retryTask(id: String) = DownloadQueue.retry(id)
    fun removeTask(id: String) = DownloadQueue.remove(id)
    fun clearFinished() = DownloadQueue.clearFinished()
    fun clearHistory() = DownloadQueue.clearHistory()
    fun forget(uri: String) = DownloadQueue.forget(uri)

    fun clearNotice() = _state.update { it.copy(notice = null) }

    fun reset() {
        checkJob?.cancel()
        _state.update { it.copy(phase = if (Engine.ready) Phase.IDLE else Phase.STARTING, url = "", info = null, error = null) }
    }

    // ------------------------------------------------------------ settings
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
            refreshLogins()
        }
    }

    fun removeCookies() {
        Engine.clearCookies(ctx)
        Web.loadCookies(ctx)
        refreshLogins()
        _state.update { it.copy(hasCookies = false, notice = "Semua login & cookies dihapus") }
    }

    fun refreshLogins() {
        Web.loadCookies(ctx)
        _state.update {
            it.copy(logins = Logins.Site.entries.associateWith { s -> Logins.isLoggedIn(ctx, s) }, hasCookies = Engine.hasCookies(ctx))
        }
    }

    fun logout(site: Logins.Site) {
        Logins.logout(ctx, site)
        refreshLogins()
        _state.update { it.copy(notice = "Keluar dari ${site.label}") }
    }

    fun setDefaultFormat(v: String) { settings.defaultFormat = v; _state.update { it.copy(defaultFormat = v) } }
    fun setDefaultQuality(v: String) { settings.defaultQuality = v; _state.update { it.copy(defaultQuality = v) } }
    fun setWifiOnly(v: Boolean) { settings.wifiOnly = v; _state.update { it.copy(wifiOnly = v) } }
    fun setFolderPerPlatform(v: Boolean) { settings.folderPerPlatform = v; _state.update { it.copy(folderPerPlatform = v) } }
    fun setShareDirect(v: Boolean) { settings.shareDirect = v; _state.update { it.copy(shareDirect = v) } }

    fun checkUpdate(manual: Boolean) {
        if (_state.value.checkingUpdate) return
        _state.update { it.copy(checkingUpdate = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { Updater.check(ctx) } }
            settings.lastUpdateCheck = System.currentTimeMillis()
            val found = result.getOrNull()
            val show = found?.takeIf { manual || it.build != settings.skippedBuild }
            _state.update {
                it.copy(
                    checkingUpdate = false, update = show,
                    notice = if (!manual) it.notice else when {
                        result.isFailure -> "Gagal cek pembaruan: periksa internet"
                        found == null -> "Ambilin sudah versi terbaru (build ${it.build})"
                        else -> null
                    },
                )
            }
        }
    }

    fun skipUpdate() {
        _state.value.update?.let { settings.skippedBuild = it.build }
        _state.update { it.copy(update = null) }
    }

    companion object {
        fun formatsFor(info: MediaInfo): List<Fmt> = when (info.kind) {
            MediaKind.VIDEO -> Fmt.entries.toList()
            MediaKind.AUDIO -> listOf(Fmt.MP3, Fmt.M4A, Fmt.ASLI)
            MediaKind.IMAGE -> listOf(Fmt.ASLI)
        }

        fun qualitiesFor(info: MediaInfo, fmt: Fmt): List<String> = when {
            fmt == Fmt.MP4 && info.platform != Platform.THREADS -> listOf("best") + info.heights.map { it.toString() }
            fmt == Fmt.MP3 -> Engine.MP3_RATES.map { it.toString() }
            else -> emptyList()
        }
    }
}

package com.musacmyk.ambilin.standar

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Announcement(
    val id: String,
    val type: String,
    val title: String,
    val body: String,
    val url: String?,
    val date: String,
    val minVersion: String?,
    val maxVersion: String?,
    val pinned: Boolean,
)

data class Donation(
    val saweria: String,
    val trakteer: String,
    val github: String,
    val message: String,
)

data class ReleaseInfo(
    val version: String,
    val notes: String,
    /** Direct link to the APK for this phone, or the release page when none fits. */
    val downloadUrl: String,
    val pageUrl: String,
    val date: String,
    val size: Long = 0L,
    /** Checksum GitHub publishes for the APK (null when it gives none). */
    val sha256: String? = null,
)

data class StandarState(
    val installedVersion: String = "",
    val announcements: List<Announcement> = emptyList(),
    val update: ReleaseInfo? = null,
    val donation: Donation = Donation(StandarConfig.DEFAULT_SAWERIA, "", "", StandarConfig.DEFAULT_DONATION_MESSAGE),
    val read: Set<String> = emptySet(),
    /** An "penting" announcement not shown yet: appears once as a dialog. */
    val important: Announcement? = null,
    val checking: Boolean = false,
    val lastChecked: Long = 0L,
    val showNudge: Boolean = false,
) {
    val updateId get() = update?.let { "update-" + it.version }
    val unread: Int get() = announcements.count { it.id !in read } + (if (updateId != null && updateId !in read) 1 else 0)
}

/**
 * Notifications, update check and support prompt. Only two GET requests, no tracking:
 * meta/info.json from the repo and the latest GitHub release. Failures are silent and the
 * last good copy is used, so the app behaves the same offline.
 */
object Standar {
    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(StandarState())
    val state: StateFlow<StandarState> = _state

    @Synchronized
    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        prefs = app.getSharedPreferences("standar", Context.MODE_PRIVATE)
        _state.update {
            it.copy(
                installedVersion = installedVersion(app),
                read = prefs.getStringSet("dibaca", emptySet()).orEmpty().toSet(),
                lastChecked = prefs.getLong("cek_terakhir", 0L),
            )
        }
        applyCache()
        _state.update { it.copy(showNudge = shouldNudge()) }
        if (_state.value.update == null) scope.launch { Updater.clean(app) }
        scope.launch { Bagikan.clean(app) }
        refresh(force = false)
    }

    fun installedVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty()

    // ------------------------------------------------------------ fetching
    fun refresh(force: Boolean) {
        if (!::app.isInitialized || _state.value.checking) return
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong("cek_terakhir", 0L) < StandarConfig.CHECK_INTERVAL_MS) return
        _state.update { it.copy(checking = true) }
        scope.launch {
            get(StandarConfig.INFO_URL)?.let { body ->
                if (runCatching { JSONObject(body) }.isSuccess) prefs.edit().putString("cache_info", body).apply()
            }
            get(StandarConfig.RELEASES_API, mapOf("Accept" to "application/vnd.github+json"))?.let { body ->
                if (runCatching { JSONObject(body) }.isSuccess) prefs.edit().putString("cache_rilis", body).apply()
            }
            prefs.edit().putLong("cek_terakhir", now).apply()
            applyCache()
            _state.update { it.copy(checking = false, lastChecked = now) }
        }
    }

    /** One GET with a short timeout; null on any problem. */
    private fun get(url: String, headers: Map<String, String> = emptyMap()): String? = runCatching {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = StandarConfig.TIMEOUT_MS
        conn.readTimeout = StandarConfig.TIMEOUT_MS
        conn.setRequestProperty("User-Agent", "${StandarConfig.APP_NAME}/${_state.value.installedVersion}")
        for ((k, v) in headers) conn.setRequestProperty(k, v)
        try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    // ------------------------------------------------------------ parsing
    private fun applyCache() {
        val version = _state.value.installedVersion
        val info = prefs.getString("cache_info", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        val release = prefs.getString("cache_rilis", null)?.let { runCatching { JSONObject(it) }.getOrNull() }

        val announcements = info?.optJSONArray("announcements").toList().mapNotNull(::parseAnnouncement)
            .filter { a ->
                (a.minVersion == null || Semver.compare(version, a.minVersion) >= 0) &&
                    (a.maxVersion == null || Semver.compare(version, a.maxVersion) <= 0)
            }
            .sortedWith(compareByDescending<Announcement> { it.pinned }.thenByDescending { it.date })

        val donation = info?.optJSONObject("donation").let { d ->
            Donation(
                saweria = d?.optString("saweria").orEmpty().ifBlank { StandarConfig.DEFAULT_SAWERIA },
                trakteer = d?.optString("trakteer").orEmpty(),
                github = d?.optString("github").orEmpty(),
                message = d?.optString("message").orEmpty().ifBlank { StandarConfig.DEFAULT_DONATION_MESSAGE },
            )
        }

        val update = release?.let(::parseRelease)?.takeIf { Semver.compare(it.version, version) > 0 }

        val shown = prefs.getStringSet("penting_tampil", emptySet()).orEmpty()
        val important = announcements.firstOrNull { it.type == "penting" && it.id !in shown }

        _state.update { it.copy(announcements = announcements, donation = donation, update = update, important = important) }
    }

    private fun JSONArray?.toList(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun JSONObject.str(key: String) = optString(key, "").takeIf { it.isNotBlank() && it != "null" }

    private fun parseAnnouncement(o: JSONObject): Announcement? {
        val id = o.str("id") ?: return null
        val title = o.str("title") ?: return null
        return Announcement(
            id = id,
            type = (o.str("type") ?: "info").lowercase(),
            title = title,
            body = o.str("body").orEmpty(),
            url = o.str("url")?.takeIf { it.startsWith("http") },
            date = o.str("date").orEmpty(),
            minVersion = o.str("minVersion"),
            maxVersion = o.str("maxVersion"),
            pinned = o.optBoolean("pinned", false),
        )
    }

    private fun parseRelease(o: JSONObject): ReleaseInfo? {
        val tag = o.str("tag_name") ?: return null
        val version = Semver.display(tag)
        val page = o.str("html_url") ?: StandarConfig.RELEASES_URL
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        val want = when {
            abi.startsWith("arm64") -> "arm64"
            abi.startsWith("armeabi") -> "armv7"
            else -> "universal"
        }
        val apks = o.optJSONArray("assets").toList()
            .filter { it.optString("name").endsWith(".apk", ignoreCase = true) }
        val pick = apks.firstOrNull { it.optString("name").contains(want, ignoreCase = true) }
            ?: apks.firstOrNull { it.optString("name").contains("universal", ignoreCase = true) }
            ?: apks.firstOrNull()
        return ReleaseInfo(
            version = version,
            notes = o.str("body").orEmpty().replace(Regex("[*`#]+"), "").trim(),
            downloadUrl = pick?.str("browser_download_url") ?: page,
            pageUrl = page,
            date = o.str("published_at")?.take(10).orEmpty(),
            size = pick?.optLong("size") ?: 0L,
            sha256 = pick?.str("digest")?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase(),
        )
    }

    // ------------------------------------------------------------ support prompt
    /** Call after each successful use of the app's core feature (here: a finished download). */
    fun recordSuccess() {
        if (!::app.isInitialized) return
        val n = prefs.getInt("jumlah_sukses", 0) + 1
        prefs.edit().putInt("jumlah_sukses", n).apply()
        if (shouldNudge()) _state.update { it.copy(showNudge = true) }
    }

    /**
     * Shown once after [StandarConfig.NUDGE_AFTER] successes. "Nanti saja" asks again after 30 days;
     * "Dukung" and "Jangan tampilkan lagi" end it for good. Nothing is ever locked behind support.
     */
    private fun shouldNudge(): Boolean {
        if (prefs.getInt("jumlah_sukses", 0) < StandarConfig.NUDGE_AFTER) return false
        return when (prefs.getString("ajakan", "")) {
            "dukung", "jangan" -> false
            "nanti" -> System.currentTimeMillis() >= prefs.getLong("ajakan_lagi", 0L)
            else -> true
        }
    }

    enum class NudgeChoice { DUKUNG, NANTI, JANGAN }

    fun nudge(choice: NudgeChoice) {
        val e = prefs.edit()
        when (choice) {
            NudgeChoice.DUKUNG -> e.putString("ajakan", "dukung")
            NudgeChoice.JANGAN -> e.putString("ajakan", "jangan")
            NudgeChoice.NANTI -> e.putString("ajakan", "nanti")
                .putLong("ajakan_lagi", System.currentTimeMillis() + StandarConfig.NUDGE_LATER_DAYS * 86_400_000L)
        }
        e.apply()
        _state.update { it.copy(showNudge = false) }
    }

    // ------------------------------------------------------------ read state
    fun markRead(id: String) = saveRead(_state.value.read + id)

    fun markAllRead() {
        val s = _state.value
        saveRead(s.read + s.announcements.map { it.id } + listOfNotNull(s.updateId))
    }

    private fun saveRead(ids: Set<String>) {
        prefs.edit().putStringSet("dibaca", ids).apply()
        _state.update { it.copy(read = ids) }
    }

    /** The "penting" dialog is shown once per announcement. */
    fun importantSeen() {
        val a = _state.value.important ?: return
        val shown = prefs.getStringSet("penting_tampil", emptySet()).orEmpty() + a.id
        prefs.edit().putStringSet("penting_tampil", shown).apply()
        markRead(a.id)
        applyCache()
    }
}

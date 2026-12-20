package com.musacmyk.ambilin.standar

import android.content.Context
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local problem log for bug reports. Stays on the phone; nothing is sent unless the user
 * copies, shares or opens a GitHub issue themselves. Links are stored without their query
 * part (which can hold tracking or personal tokens).
 */
object Diagnostik {
    private lateinit var file: File
    private lateinit var appContext: Context
    private const val MAX_BYTES = 120_000L
    private var extra: () -> Map<String, String> = { emptyMap() }

    /** True when the app stopped unexpectedly last time (shown once as an offer to report). */
    private val _crashed = MutableStateFlow(false)
    val crashed: StateFlow<Boolean> = _crashed

    @Synchronized
    fun init(context: Context, extraInfo: () -> Map<String, String> = { emptyMap() }) {
        if (::file.isInitialized) return
        appContext = context.applicationContext
        file = File(appContext.filesDir, "diagnostik.log")
        extra = extraInfo
        val prefs = appContext.getSharedPreferences("standar", Context.MODE_PRIVATE)
        _crashed.value = prefs.getBoolean("crash_terakhir", false)

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                log("CRASH", "Aplikasi berhenti tiba-tiba (thread ${thread.name})", e)
                prefs.edit().putBoolean("crash_terakhir", true).commit()
            }
            previous?.uncaughtException(thread, e)
        }
    }

    fun crashHandled() {
        appContext.getSharedPreferences("standar", Context.MODE_PRIVATE).edit().putBoolean("crash_terakhir", false).apply()
        _crashed.value = false
    }

    /** Removes the query part of links: "https://x.com/a/status/1?s=20&t=abc" → "https://x.com/a/status/1". */
    fun cleanLinks(text: String): String = text.replace(Regex("(https?://[^\\s?#\"']+)[?#][^\\s\"']*"), "$1")

    @Synchronized
    fun log(tag: String, message: String, error: Throwable? = null) {
        if (!::file.isInitialized) return
        runCatching {
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val trace = error?.let { e ->
                val lines = e.stackTraceToString().lines()
                "\n    " + lines.take(14).joinToString("\n    ") + if (lines.size > 14) "\n    …" else ""
            }.orEmpty()
            file.appendText("[$time] $tag: ${cleanLinks(message)}${cleanLinks(trace)}\n")
            if (file.length() > MAX_BYTES) {
                val keep = file.readText().takeLast((MAX_BYTES / 2).toInt())
                file.writeText(keep.substringAfter('\n'))
            }
        }
    }

    fun clear() {
        if (::file.isInitialized) runCatching { file.delete() }
    }

    fun entries(): Int = if (!::file.isInitialized || !file.exists()) 0
    else runCatching { file.readLines().count { it.startsWith("[") } }.getOrDefault(0)

    /** The report shown to the user before they share it. */
    fun report(maxLogChars: Int = 12_000): String = buildString {
        appendLine("Aplikasi : ${StandarConfig.APP_NAME} v${Standar.installedVersion(appContext)}")
        appendLine("Android  : ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Perangkat: ${Build.MANUFACTURER} ${Build.MODEL} · ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()}")
        runCatching { extra() }.getOrDefault(emptyMap()).forEach { (k, v) -> appendLine("${k.padEnd(9)}: $v") }
        appendLine()
        val log = if (::file.isInitialized && file.exists()) runCatching { file.readText() }.getOrDefault("") else ""
        if (log.isBlank()) appendLine("(Belum ada catatan masalah.)")
        else {
            appendLine("Catatan masalah terbaru:")
            append(if (log.length > maxLogChars) "…\n" + log.takeLast(maxLogChars).substringAfter('\n') else log)
        }
    }.trimEnd()

    /** A pre-filled "New issue" page; the body is kept short enough for a URL. */
    fun issueUrl(title: String = "Laporan masalah ${StandarConfig.APP_NAME}"): String {
        val body = "Ceritakan singkat apa yang terjadi dan link yang dicoba (boleh disamarkan):\n\n\n" +
            "---\n```\n" + report(maxLogChars = 5_000) + "\n```"
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        return "${StandarConfig.REPO_URL}/issues/new?title=${enc(title)}&body=${enc(body)}"
    }
}

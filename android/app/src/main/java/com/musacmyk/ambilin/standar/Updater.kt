package com.musacmyk.ambilin.standar

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * "Perbarui sekarang": downloads the new APK, checks it against the SHA-256 GitHub publishes, then hands
 * it to Android's installer. Android itself refuses an APK that isn't signed with the same key.
 */
object Updater {
    sealed interface State {
        data object Idle : State
        data class Downloading(val version: String, val percent: Int) : State
        data class Ready(val version: String, val file: File) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private fun dir(context: Context) = File(context.cacheDir, "update")

    /** Removes the installer file once it is no longer needed. */
    fun clean(context: Context) {
        if (job?.isActive != true && _state.value !is State.Ready) dir(context).deleteRecursively()
    }

    fun start(context: Context, r: ReleaseInfo) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        val previous = job
        _state.value = State.Downloading(r.version, 0)
        job = scope.launch {
            previous?.join() // a cancelled download may still be tidying up
            _state.value = State.Downloading(r.version, 0)
            val target = File(dir(app), "Ambilin-${r.version}.apk")
            try {
                if (!(r.sha256 != null && target.exists() && sha256(target) == r.sha256)) {
                    dir(app).deleteRecursively()
                    dir(app).mkdirs()
                    fetch(r, target) { isActive }
                }
                _state.value = State.Ready(r.version, target)
            } catch (e: Throwable) {
                target.delete()
                if (!isActive) { _state.value = State.Idle; return@launch }
                Diagnostik.log("UPDATE", "Gagal mengunduh v${r.version}: ${e.message}", null)
                _state.value = State.Failed(
                    if (e is BadFile) e.message!! else "Unduhan pembaruan terputus. Periksa internet, lalu coba lagi.",
                )
            }
        }
    }

    fun cancel() {
        job?.cancel()
        _state.value = State.Idle
    }

    private class BadFile(message: String) : Exception(message)

    private fun fetch(r: ReleaseInfo, target: File, active: () -> Boolean) {
        val conn = URL(r.downloadUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.setRequestProperty("User-Agent", StandarConfig.APP_NAME)
        try {
            if (conn.responseCode !in 200..299) throw BadFile("Berkas pembaruan tidak tersedia (kode ${conn.responseCode}).")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: r.size
            var done = 0L
            conn.inputStream.use { input ->
                target.outputStream().use { out ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        if (!active()) throw InterruptedException()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val p = (done * 100 / total).toInt().coerceIn(0, 100)
                            val s = _state.value
                            if (s is State.Downloading && s.percent != p) _state.value = s.copy(percent = p)
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (r.sha256 != null && sha256(target) != r.sha256) {
            throw BadFile("Berkas pembaruan rusak saat diunduh, jadi tidak dipasang. Coba lagi.")
        }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(128 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** False while Android doesn't yet allow Ambilin to open the installer (asked once). */
    fun canInstall(context: Context) = context.packageManager.canRequestPackageInstalls()

    fun askPermission(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { _state.value = State.Failed("Pemasang Android tidak bisa dibuka. Pakai tombol Halaman rilis.") }
    }
}

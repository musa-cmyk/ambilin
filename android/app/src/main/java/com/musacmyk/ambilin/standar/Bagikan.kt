package com.musacmyk.ambilin.standar

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.musacmyk.ambilin.MainActivity
import java.io.File

/** Passing Ambilin on to a friend: the installed APK itself, or a link that downloads the newest one. */
object Bagikan {
    /** Same address for every release (the release job uploads the arm64 APK under this fixed name too). */
    const val LINK = "${StandarConfig.REPO_URL}/releases/latest/download/Ambilin.apk"

    private fun dir(context: Context) = File(context.cacheDir, "bagikan")

    private fun installed(context: Context) = File(context.applicationInfo.sourceDir)

    fun apkSize(context: Context): Long = installed(context).length()

    /** Copies the installed APK under a friendly name (receiving apps read it from there). Slow: call off the main thread. */
    fun prepareApk(context: Context, version: String): File {
        val src = installed(context)
        val out = File(dir(context), "Ambilin-$version.apk")
        if (out.length() == src.length()) return out
        dir(context).deleteRecursively()
        dir(context).mkdirs()
        val part = File(dir(context), "salin.part")
        src.copyTo(part, overwrite = true)
        check(part.renameTo(out)) { "rename" }
        return out
    }

    fun sendApk(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        open(
            context,
            Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(apk.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
            "Kirim aplikasi Ambilin",
        )
    }

    fun sendLink(context: Context) {
        val text = "Ambilin, aplikasi untuk mengambil video, audio, dan foto dari sosmed (Android 8 ke atas).\n\n" +
            "Ketuk untuk mengunduh:\n$LINK\n\n" +
            "Setelah selesai, buka berkasnya lalu izinkan \"Instal dari sumber ini\"."
        open(context, Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Kirim link Ambilin")
    }

    private fun open(context: Context, send: Intent, title: String) {
        val chooser = Intent.createChooser(send, title)
            // Ambilin accepts shared links itself; it makes no sense as a destination here.
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, MainActivity::class.java)))
        context.startActivity(chooser)
    }

    /** The copy is as big as the app: drop it a day after it was last needed. */
    fun clean(context: Context) {
        val newest = dir(context).listFiles()?.maxOfOrNull { it.lastModified() } ?: return
        if (System.currentTimeMillis() - newest > 24 * 60 * 60 * 1000L) dir(context).deleteRecursively()
    }
}

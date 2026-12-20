package com.musacmyk.ambilin

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class SavedFile(val name: String, val uri: Uri, val mime: String, val size: Long)

/** Saves results to Download/Ambilin, next to everything else the user downloads. */
object OutputStore {
    const val FOLDER = "Ambilin"

    fun mimeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "opus", "ogg" -> "audio/ogg"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "zip" -> "application/zip"
        "txt" -> "text/plain"
        "srt" -> "application/x-subrip"
        "vtt" -> "text/vtt"
        else -> "application/octet-stream"
    }

    /** One file is saved as is; several (carousel, playlist) are packed into one ZIP. */
    fun saveResult(context: Context, files: List<File>, title: String, workDir: File, sub: String? = null): SavedFile {
        val source = if (files.size == 1) files.first() else {
            val safe = title.replace(Regex("[\\\\/:*?\"<>|]+"), "_").take(80).trim().ifBlank { "unduhan" }
            val zip = File(workDir, "$safe.zip")
            ZipOutputStream(BufferedOutputStream(FileOutputStream(zip))).use { z ->
                z.setLevel(0)
                for (f in files) {
                    z.putNextEntry(ZipEntry(f.name))
                    f.inputStream().use { it.copyTo(z, 64 * 1024) }
                    z.closeEntry()
                }
            }
            zip
        }
        return saveFile(context, source, sub)
    }

    /** [sub] is an optional folder inside Download/Ambilin, e.g. "TikTok". */
    fun saveFile(context: Context, source: File, sub: String? = null): SavedFile {
        val mime = mimeOf(source.name)
        val folder = if (sub.isNullOrBlank()) FOLDER else "$FOLDER/$sub"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) saveMediaStore(context, source, mime, folder)
        else saveLegacy(context, source, mime, folder)
    }

    private fun saveMediaStore(context: Context, source: File, mime: String, folder: String): SavedFile {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, source.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + folder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IOException("Tidak bisa membuat file di folder Download")
        try {
            val out = resolver.openOutputStream(uri) ?: throw IOException("Tidak bisa menulis file")
            BufferedOutputStream(out, 64 * 1024).use { o -> source.inputStream().use { it.copyTo(o, 64 * 1024) } }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        val finalName = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: source.name
        return SavedFile(finalName, uri, mime, source.length())
    }

    @Suppress("DEPRECATION")
    private fun saveLegacy(context: Context, source: File, mime: String, folder: String): SavedFile {
        val publicDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), folder)
        val dir = if (publicDir.exists() || publicDir.mkdirs()) publicDir
        else File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), folder).apply { mkdirs() }
        var target = File(dir, source.name)
        var i = 2
        while (target.exists()) {
            val base = source.name.substringBeforeLast('.')
            val ext = source.name.substringAfterLast('.', "")
            target = File(dir, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext")
            i++
        }
        source.copyTo(target)
        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf(mime), null)
        val uri: Uri = FileProvider.getUriForFile(context, context.packageName + ".files", target)
        return SavedFile(target.name, uri, mime, target.length())
    }
}

data class HistoryItem(
    val title: String,
    val platform: String,
    val format: String,
    val name: String,
    val uri: String,
    val mime: String,
    val size: Long,
    val time: String,
)

/** Last 300 downloads, kept in SharedPreferences as JSON. */
class History(context: Context) {
    private val prefs = context.getSharedPreferences("riwayat", Context.MODE_PRIVATE)

    fun load(): List<HistoryItem> {
        val arr = runCatching { JSONArray(prefs.getString("items", "[]")) }.getOrElse { JSONArray() }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            HistoryItem(
                o.optString("title"), o.optString("platform"), o.optString("format"), o.optString("name"),
                o.optString("uri"), o.optString("mime"), o.optLong("size"), o.optString("time"),
            )
        }
    }

    fun add(item: HistoryItem): List<HistoryItem> {
        save((listOf(item) + load()).take(300))
        return load()
    }

    fun remove(uri: String): List<HistoryItem> {
        save(load().filterNot { it.uri == uri })
        return load()
    }

    private fun save(items: List<HistoryItem>) {
        val arr = JSONArray()
        for (h in items) {
            arr.put(
                JSONObject()
                    .put("title", h.title).put("platform", h.platform).put("format", h.format)
                    .put("name", h.name).put("uri", h.uri).put("mime", h.mime)
                    .put("size", h.size).put("time", h.time)
            )
        }
        prefs.edit().putString("items", arr.toString()).commit()
    }

    fun clear() = prefs.edit().remove("items").apply()

    companion object {
        fun now(): String = SimpleDateFormat("d MMM yyyy HH:mm", Locale("id", "ID")).format(Date())
    }
}

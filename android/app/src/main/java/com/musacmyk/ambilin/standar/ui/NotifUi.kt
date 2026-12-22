package com.musacmyk.ambilin.standar.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.musacmyk.ambilin.standar.ReleaseInfo
import com.musacmyk.ambilin.standar.Updater
import com.musacmyk.ambilin.standar.Announcement
import com.musacmyk.ambilin.standar.Standar
import com.musacmyk.ambilin.standar.StandarState

@Composable
fun NotifBell(unread: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        BadgedBox(badge = {
            if (unread > 0) Badge { Text(if (unread > 9) "9+" else unread.toString()) }
        }) {
            Icon(Icons.Filled.Notifications, contentDescription = "Notifikasi ($unread belum dibaca)",
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** List of announcements plus "Update tersedia". Opening it marks everything as read. */
@Composable
fun NotifPanel(s: StandarState, onClose: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = { Standar.markAllRead(); onClose() },
        title = { Text("Notifikasi", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                val update = s.update
                if (update != null) {
                    Item(
                        tag = "Update", title = "Update tersedia v${update.version}",
                        body = update.notes.ifBlank { "Versi baru ${s.installedVersion.let { "(terpasang: v$it)" }}" },
                        date = update.date, unread = s.updateId !in s.read, highlight = true,
                    ) {
                        UpdateActions(context, update)
                    }
                }
                s.announcements.forEach { a ->
                    if (update != null || a != s.announcements.first()) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Item(
                        tag = when (a.type) { "penting" -> "Penting"; "update" -> "Update"; else -> "Info" } +
                            if (a.pinned) " · Disematkan" else "",
                        title = a.title, body = a.body, date = a.date, unread = a.id !in s.read, highlight = a.type == "penting",
                    ) {
                        a.url?.let { u -> TextButton(onClick = { open(context, u) }) { Text("Buka") } }
                    }
                }
                if (update == null && s.announcements.isEmpty()) {
                    Text("Belum ada info baru. Ambilin v${s.installedVersion} adalah versi terbaru yang diketahui.",
                        fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.size(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { Standar.refresh(force = true) }, enabled = !s.checking, shape = RoundedCornerShape(10.dp)) {
                        if (s.checking) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (s.checking) "Memeriksa…" else "Periksa sekarang", fontSize = 13.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    if (s.lastChecked > 0) {
                        Text("Terakhir: " + android.text.format.DateFormat.format("d MMM HH:mm", s.lastChecked),
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { Standar.markAllRead(); onClose() }) { Text("Tutup") } },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

/** Download → check → install, without leaving the app. */
@Composable
private fun UpdateActions(context: Context, update: ReleaseInfo) {
    val st by Updater.state.collectAsState()
    var asked by remember { mutableStateOf(false) }
    val direct = update.downloadUrl.endsWith(".apk", ignoreCase = true)
    fun install(file: java.io.File) {
        if (Updater.canInstall(context)) Updater.install(context, file)
        else { asked = true; Updater.askPermission(context) }
    }
    // Opens the installer by itself once the file is ready.
    LaunchedEffect(st) {
        val s = st
        if (s is Updater.State.Ready && Updater.canInstall(context)) Updater.install(context, s.file)
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    when (val s = st) {
        is Updater.State.Downloading -> {
            Spacer(Modifier.size(8.dp))
            LinearProgressIndicator({ s.percent / 100f }, Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Mengunduh… ${s.percent}%", fontSize = 13.sp, color = muted, modifier = Modifier.weight(1f))
                TextButton(onClick = Updater::cancel) { Text("Batalkan") }
            }
        }
        is Updater.State.Ready -> {
            Text(
                if (asked) "Izinkan \"Pasang aplikasi tidak dikenal\" untuk Ambilin, kembali ke sini, lalu tekan Pasang."
                else "Pembaruan siap dipasang. Pengaturan, login, dan riwayat tetap tersimpan.",
                fontSize = 13.sp, color = muted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { install(s.file) }, shape = RoundedCornerShape(10.dp)) { Text("Pasang") }
            }
        }
        else -> {
            if (s is Updater.State.Failed) Text(s.message, fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
            // Stacked: side by side they don't fit in the dialog on narrow phones.
            Column {
                Button(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    onClick = { if (direct) Updater.start(context, update) else open(context, update.pageUrl) },
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Perbarui sekarang" + if (direct && update.size > 0) " (${update.size / 1_048_576} MB)" else "")
                }
                TextButton(onClick = { open(context, update.pageUrl) }) { Text("Halaman rilis") }
            }
        }
    }
}

@Composable
private fun Item(
    tag: String, title: String, body: String, date: String, unread: Boolean, highlight: Boolean,
    actions: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (unread) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                Spacer(Modifier.width(6.dp))
            }
            Surface(
                color = if (highlight) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(6.dp),
            ) {
                Text(tag, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                    color = if (highlight) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.weight(1f))
            if (date.isNotBlank()) Text(date, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.size(4.dp))
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        if (body.isNotBlank()) {
            Text(body, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 12, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}

/** "penting" announcements show once as a dialog when the app opens. */
@Composable
fun ImportantDialog(a: Announcement) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = { Standar.importantSeen() },
        title = { Text(a.title) },
        text = { Text(a.body, fontSize = 14.sp, lineHeight = 20.sp) },
        confirmButton = {
            if (a.url != null) {
                Button(onClick = { open(context, a.url); Standar.importantSeen() }, shape = RoundedCornerShape(10.dp)) { Text("Buka") }
            } else {
                TextButton(onClick = { Standar.importantSeen() }) { Text("Mengerti") }
            }
        },
        dismissButton = if (a.url != null) {
            { TextButton(onClick = { Standar.importantSeen() }) { Text("Tutup") } }
        } else null,
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

internal fun open(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

package com.musacmyk.ambilin.ui

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.musacmyk.ambilin.DownloadTask
import com.musacmyk.ambilin.Engine
import com.musacmyk.ambilin.Fmt
import com.musacmyk.ambilin.Logins
import com.musacmyk.ambilin.MainViewModel
import com.musacmyk.ambilin.MediaInfo
import com.musacmyk.ambilin.MediaKind
import com.musacmyk.ambilin.Phase
import com.musacmyk.ambilin.Platform
import com.musacmyk.ambilin.TaskStatus
import com.musacmyk.ambilin.UiState
import com.musacmyk.ambilin.standar.Standar
import com.musacmyk.ambilin.standar.Diagnostik
import com.musacmyk.ambilin.standar.ui.AboutDialog
import com.musacmyk.ambilin.standar.ui.BagikanDialog
import com.musacmyk.ambilin.standar.ui.CrashOfferDialog
import com.musacmyk.ambilin.standar.ui.ReportDialog
import com.musacmyk.ambilin.standar.ui.ByLine
import com.musacmyk.ambilin.standar.ui.ImportantDialog
import androidx.compose.runtime.saveable.rememberSaveable
import com.musacmyk.ambilin.standar.ui.NotifBell
import com.musacmyk.ambilin.standar.ui.NotifPanel
import com.musacmyk.ambilin.standar.ui.NudgeDialog
import com.musacmyk.ambilin.standar.ui.SupportDialog

/** The opening animation on top, the app underneath (drawn just before the reveal, so nothing pops in late). */
@Composable
fun AmbilinApp(vm: MainViewModel, fromShare: Boolean, onImportCookies: () -> Unit) {
    var opening by rememberSaveable { mutableStateOf(true) }
    var ready by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        if (ready) AmbilinMain(vm, dialogs = !opening, onImportCookies)
        if (opening) Pembuka(short = fromShare, onReveal = { ready = true }, onDone = { opening = false })
    }
}

/** [dialogs]: false while the opening animation still covers the screen. */
@Composable
private fun AmbilinMain(vm: MainViewModel, dialogs: Boolean, onImportCookies: () -> Unit) {
    val s by vm.state.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val history by vm.history.collectAsState()
    val snack = remember { SnackbarHostState() }
    var showSettings by remember { mutableStateOf(false) }
    var showNotif by remember { mutableStateOf(false) }
    var showSupport by remember { mutableStateOf(false) }
    var showShare by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var showReport by remember { mutableStateOf(false) }
    val crashed by Diagnostik.crashed.collectAsState()
    val std by Standar.state.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(s.notice) {
        s.notice?.let { snack.showSnackbar(it); vm.clearNotice() }
    }

    val login = rememberLogin(vm)
    val rs = rememberResultsState()
    val loader = rememberVideoLoader()
    ResultsEffects(history, rs, vm)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp,
                top = pad.calculateTopPadding() + 12.dp,
                bottom = pad.calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            full { Header(unread = std.unread, onShare = { showShare = true }, onBell = { showNotif = true }, onSettings = { showSettings = true }) }
            full { Tabs(s.tab, tasks.count { it.active }, history.size, vm::setTab) }
            if (s.tab == 1) {
                resultsGrid(history, rs, loader, context, vm)
            } else {
                full { Platforms(Platform.of(s.url)) }
                s.logins.filterValues { it == Logins.Status.ENDED }.keys.forEach { site ->
                    full { LoginEndedBanner(site, onLogin = { login(site) }, onDismiss = { vm.dismissEnded(site) }) }
                }
                s.clipLink?.let { link -> full { ClipBanner(link, vm) } }
                full { InputCard(s, vm) }
                if (tasks.isNotEmpty()) {
                    full {
                        SectionHeader("Antrean", if (tasks.any { !it.active }) "Bersihkan yang selesai" else null, vm::clearFinished)
                    }
                    full {
                        Panel(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                            tasks.asReversed().forEachIndexed { i, t ->
                                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                TaskRow(t, vm, context, onReport = { showReport = true })
                            }
                        }
                    }
                }
                full {
                    Column {
                        Text(
                            "Mesin yt-dlp ${s.engineVersion.ifBlank { "…" }}. Unduh hanya konten milik sendiri atau yang Anda punya izin untuk menyimpannya.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, lineHeight = 17.sp,
                        )
                        Row {
                            TextButton(onClick = { showSupport = true }, contentPadding = PaddingValues(0.dp)) {
                                Text("☕ Dukung Pengembang", fontSize = 13.sp)
                            }
                            Spacer(Modifier.width(16.dp))
                            TextButton(onClick = { showAbout = true }, contentPadding = PaddingValues(0.dp)) {
                                Text("Tentang", fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            s, vm, onImportCookies,
            onOpenNotif = { showSettings = false; showNotif = true },
            onSupport = { showSettings = false; showSupport = true },
            onAbout = { showSettings = false; showAbout = true },
            onReport = { showSettings = false; showReport = true },
            onClose = { showSettings = false },
        )
    }
    if (showNotif) {
        NotifPanel(std, onClose = { showNotif = false })
    }
    if (!dialogs) return
    std.important?.let { if (!showNotif) ImportantDialog(it) }
    if (showSupport) SupportDialog(std.donation, onClose = { showSupport = false })
    if (showReport) ReportDialog(onClose = { showReport = false })
    if (crashed && !showReport) CrashOfferDialog(onReport = { showReport = true })
    if (showShare) BagikanDialog(std.installedVersion, onClose = { showShare = false })
    if (showAbout) AboutDialog(std.installedVersion, onSupport = { showAbout = false; showSupport = true }, onClose = { showAbout = false })
    if (std.showNudge && std.important == null && !showSupport) NudgeDialog(onSupport = { showSupport = true })
}

@Composable
private fun Header(unread: Int, onShare: () -> Unit, onBell: () -> Unit, onSettings: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ambilin", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1, modifier = Modifier.weight(1f))
            IconButton(onClick = onShare) {
                Icon(Icons.Filled.Share, contentDescription = "Bagikan Ambilin", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TemaButton()
            NotifBell(unread, onBell)
            IconButton(onClick = onSettings) {
                Icon(Icons.Filled.Settings, contentDescription = "Pengaturan", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(
            "Tempel link sosmed, pilih format dan kualitas, ambil videonya.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
        )
        ByLine(Modifier.padding(top = 2.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Platforms(active: Platform) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Platform.supported.forEach { p ->
            val on = p == active
            val ink = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(if (on) 1.5.dp else 1.dp, if (on) ink else MaterialTheme.colorScheme.outline, CircleShape)
                    .padding(horizontal = 11.dp, vertical = 5.dp),
            ) {
                // X's brand colour is black: use the text colour so it shows in dark mode too.
                val dot = if (p == Platform.X) MaterialTheme.colorScheme.onSurface else PLATFORM_DOT[p] ?: ink
                Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
                Spacer(Modifier.width(6.dp))
                Text(p.label, fontSize = 13.sp, color = ink)
            }
        }
    }
}

@Composable
private fun ClipBanner(link: String, vm: MainViewModel) {
    Panel(tint = MaterialTheme.colorScheme.primaryContainer, padding = PaddingValues(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Link ${Platform.of(link).label} di clipboard", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(link, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = vm::acceptClip) { Text("Cek") }
            IconButton(onClick = vm::dismissClip) {
                Icon(Icons.Filled.Close, contentDescription = "Abaikan", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun LoginEndedBanner(site: Logins.Site, onLogin: () -> Unit, onDismiss: () -> Unit) {
    Panel(tint = MaterialTheme.colorScheme.errorContainer, padding = PaddingValues(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Login ${site.label} mungkin berakhir", fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onErrorContainer)
                Text("Masuk lagi supaya konten yang butuh login bisa diunduh.", fontSize = 12.sp, lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onLogin) { Text("Masuk lagi") }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = "Abaikan", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun InputCard(s: UiState, vm: MainViewModel) {
    val clipboard = LocalClipboardManager.current
    val checking = s.phase == Phase.CHECKING
    val starting = s.phase == Phase.STARTING
    val links = s.links

    Panel {
        OutlinedTextField(
            value = s.url,
            onValueChange = vm::setUrl,
            placeholder = { Text("https://…  (bisa beberapa link sekaligus)") },
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Default),
            trailingIcon = if (s.url.isNotEmpty()) {
                { IconButton(onClick = vm::reset) { Icon(Icons.Filled.Close, contentDescription = "Kosongkan") } }
            } else null,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedContainerColor = MaterialTheme.colorScheme.background,
                unfocusedContainerColor = MaterialTheme.colorScheme.background,
            ),
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    val text = clipboard.getText()?.text.orEmpty()
                    val found = Engine.links(text)
                    vm.setUrl(if (found.isEmpty()) text.trim() else found.joinToString("\n"))
                    if (found.size == 1) vm.check()
                },
                enabled = !checking,
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(12.dp),
            ) { Text("Tempel") }
            Button(
                onClick = vm::check,
                enabled = !checking && !starting && links.size <= 1,
                modifier = Modifier.weight(1.4f).height(48.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                if (checking) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text("Memeriksa…")
                } else Text("Cek Link", fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(10.dp))
        if (starting) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Menyiapkan mesin unduh (hanya lama saat pertama kali)…", fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (links.size <= 1) {
            Text(
                "Tips: di TikTok, IG, YouTube, X, atau Threads tekan Bagikan → Ambilin. Saat ada link lain terbuka, link baru langsung masuk antrean.",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 18.sp,
            )
        }

        if (links.size > 1) MultiLinks(links.size, vm)

        s.error?.let {
            Spacer(Modifier.height(12.dp))
            Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(10.dp)) {
                Text(it, color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 14.sp,
                    modifier = Modifier.fillMaxWidth().padding(12.dp))
            }
        }

        val info = s.info
        if (info != null && s.phase == Phase.READY) {
            Spacer(Modifier.height(16.dp))
            MediaHeader(info)
            Options(s, info, vm)
        }
    }
}

@Composable
private fun MultiLinks(count: Int, vm: MainViewModel) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("$count link terdeteksi", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text("Semua dimasukkan ke antrean dan diunduh satu per satu.", fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.addAll(Fmt.MP4) }, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                    Text("Semua video MP4")
                }
                OutlinedButton(onClick = { vm.addAll(Fmt.MP3) }, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                    Text("Semua MP3")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaHeader(info: MediaInfo) {
    Row {
        Box(
            Modifier.width(112.dp).aspectRatio(16f / 10f).clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            if (info.thumbnail != null) {
                AsyncImage(model = info.thumbnail, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(info.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            val tags = buildList {
                add(info.platform.label)
                if (info.uploader.isNotBlank()) add(info.uploader)
                info.duration?.let { add(duration(it)) }
                if (info.count > 1) add("${info.count} item")
                if (info.kind == MediaKind.IMAGE) add("Foto")
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.forEach {
                    Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 9.dp, vertical = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, action: String?, onAction: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun TaskRow(t: DownloadTask, vm: MainViewModel, context: Context, onReport: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (t.thumbnail != null) {
                    AsyncImage(model = t.thumbnail, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize())
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title.ifBlank { t.url }, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                val status = when (t.status) {
                    TaskStatus.RUNNING -> t.stage + (t.progress?.let { " ${it.toInt()}%" } ?: "")
                    TaskStatus.DONE -> "Selesai · " + (t.result?.let { size(it.size) } ?: "") +
                        (if (t.extraCount > 0) " + ${t.extraCount} berkas tambahan" else "")
                    TaskStatus.FAILED -> t.error ?: "Gagal"
                    else -> t.stage
                }
                Text("${t.platform.label} · ${t.label} · $status", fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (t.status == TaskStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (t.status == TaskStatus.RUNNING) {
            Spacer(Modifier.height(8.dp))
            val p = t.progress
            if (p == null) LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape))
            else LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape))
        }
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            when (t.status) {
                TaskStatus.QUEUED, TaskStatus.RUNNING -> TextButton(onClick = { vm.cancelTask(t.id) }) { Text("Batalkan") }
                TaskStatus.DONE -> t.result?.let { r ->
                    TextButton(onClick = { shareUri(context, r.uri, r.mime) }) { Text("Bagikan") }
                    TextButton(onClick = { openUri(context, r.uri, r.mime) }) { Text("Buka") }
                }
                TaskStatus.FAILED, TaskStatus.CANCELLED -> {
                    if (t.status == TaskStatus.FAILED) TextButton(onClick = onReport) { Text("Laporkan") }
                    TextButton(onClick = { vm.removeTask(t.id) }) { Text("Hapus") }
                    TextButton(onClick = { vm.retryTask(t.id) }) { Text("Ulangi") }
                }
            }
        }
    }
}

private fun duration(sec: Long): String {
    val h = sec / 3600
    val m = sec % 3600 / 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun LazyGridScope.full(content: @Composable () -> Unit) =
    item(span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun Tabs(selected: Int, running: Int, saved: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp),
    ) {
        listOf(
            if (running > 0) "Unduh · $running berjalan" else "Unduh",
            if (saved > 0) "Hasil · $saved" else "Hasil",
        ).forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
                    .background(if (on) MaterialTheme.colorScheme.surface else Color.Transparent)
                    .clickable { onSelect(i) }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

package com.musacmyk.ambilin.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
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
import com.musacmyk.ambilin.HistoryItem
import com.musacmyk.ambilin.MainViewModel
import com.musacmyk.ambilin.MediaInfo
import com.musacmyk.ambilin.MediaKind
import com.musacmyk.ambilin.Phase
import com.musacmyk.ambilin.Platform
import com.musacmyk.ambilin.TaskStatus
import com.musacmyk.ambilin.UiState

private val PLATFORM_DOT = mapOf(
    Platform.YOUTUBE to Color(0xFFD6322B),
    Platform.TIKTOK to Color(0xFFFE2C55),
    Platform.INSTAGRAM to Color(0xFFC13584),
    Platform.FACEBOOK to Color(0xFF1D64D8),
    Platform.X to Color(0xFF111111),
    Platform.THREADS to Color(0xFF8A8A8A),
    Platform.PINTEREST to Color(0xFFC8232C),
    Platform.TELEGRAM to Color(0xFF2AA3D8),
)

@Composable
fun AmbilinApp(vm: MainViewModel, onImportCookies: () -> Unit) {
    val s by vm.state.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val history by vm.history.collectAsState()
    val snack = remember { SnackbarHostState() }
    var showSettings by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(s.notice) {
        s.notice?.let { snack.showSnackbar(it); vm.clearNotice() }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp,
                top = pad.calculateTopPadding() + 12.dp,
                bottom = pad.calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { Header(onSettings = { showSettings = true }) }
            item { Platforms(Platform.of(s.url)) }
            s.clipLink?.let { link -> item { ClipBanner(link, vm) } }
            item { InputCard(s, vm) }
            if (tasks.isNotEmpty()) {
                item {
                    SectionHeader("Antrean", if (tasks.any { !it.active }) "Bersihkan yang selesai" else null, vm::clearFinished)
                }
                item {
                    Panel(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                        tasks.asReversed().forEachIndexed { i, t ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            TaskRow(t, vm, context)
                        }
                    }
                }
            }
            item { SectionHeader("Riwayat", if (history.isNotEmpty()) "Hapus riwayat" else null, vm::clearHistory) }
            if (history.isEmpty()) {
                item { Text("Belum ada unduhan.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp) }
            } else {
                item {
                    Panel(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                        history.forEachIndexed { i, h ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            HistoryRow(h) { openUri(context, Uri.parse(h.uri), h.mime) }
                        }
                    }
                }
            }
            item {
                Text(
                    "Mesin yt-dlp ${s.engineVersion.ifBlank { "…" }}. Unduh hanya konten milik sendiri atau yang Anda punya izin untuk menyimpannya.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, lineHeight = 17.sp,
                )
            }
        }
    }

    if (showSettings) {
        SettingsDialog(s, vm, onImportCookies, onClose = { showSettings = false })
    }
}

@Composable
private fun Header(onSettings: () -> Unit) {
    Row(verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text("Ambilin", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(2.dp))
            Text(
                "Tempel link sosmed, pilih format dan kualitas, ambil videonya.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
            )
        }
        IconButton(onClick = onSettings) {
            Icon(Icons.Filled.Settings, contentDescription = "Pengaturan", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
                Box(Modifier.size(7.dp).clip(CircleShape).background(PLATFORM_DOT[p] ?: ink))
                Spacer(Modifier.width(6.dp))
                Text(p.label, fontSize = 13.sp, color = ink)
            }
        }
    }
}

@Composable
private fun Panel(
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.surface,
    padding: PaddingValues = PaddingValues(18.dp),
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = tint,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(padding)) { content() }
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
                "Tips: di TikTok/IG/YouTube/X tekan Bagikan → Ambilin. Saat ada link lain terbuka, link baru langsung masuk antrean.",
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

private data class Choice(val value: String, val label: String, val note: String)

@Composable
private fun Label(text: String) {
    Text(text.uppercase(), fontSize = 11.sp, letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceGroup(items: List<Choice>, selected: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { c ->
            val on = c.value == selected
            Column(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background)
                    .border(
                        if (on) 1.5.dp else 1.dp,
                        if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        RoundedCornerShape(10.dp),
                    )
                    .clickable { onPick(c.value) }
                    .padding(horizontal = 13.dp, vertical = 9.dp),
            ) {
                Text(c.label, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                Text(c.note, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Options(s: UiState, info: MediaInfo, vm: MainViewModel) {
    val formats = MainViewModel.formatsFor(info)
    Label("Format")
    ChoiceGroup(
        formats.map {
            if (it == Fmt.ASLI && info.kind == MediaKind.IMAGE) {
                Choice(it.name, "Foto asli", if (info.count > 1) "${info.count} foto, dikemas ZIP" else "Resolusi asli")
            } else {
                val est = when (it) {
                    Fmt.M4A -> info.sizes["m4a"]
                    Fmt.ASLI -> info.sizes["best"]
                    else -> null
                }
                Choice(it.name, it.label, est?.let { b -> "±" + size(b) } ?: it.note)
            }
        },
        s.format.name,
    ) { vm.setFormat(Fmt.valueOf(it)) }

    val qualities = MainViewModel.qualitiesFor(info, s.format).map { q ->
        when {
            s.format == Fmt.MP3 -> Choice(q, "$q kbps", info.sizes["mp3_$q"]?.let { "±" + size(it) }
                ?: when (q) { "320" -> "Terbaik"; "192" -> "Standar"; else -> "Hemat ruang" })
            q == "best" -> Choice(q, "Terbaik", info.sizes["best"]?.let { "±" + size(it) } ?: "Resolusi tertinggi")
            else -> {
                val h = q.toInt()
                Choice(q, resLabel(h), info.sizes[q]?.let { "±" + size(it) }
                    ?: if (h >= 1080) "HD" else if (h >= 720) "HD ringan" else "Hemat kuota")
            }
        }
    }
    if (qualities.isNotEmpty()) {
        Label(if (s.format == Fmt.MP3) "Kualitas audio" else "Kualitas video")
        ChoiceGroup(qualities, s.quality, vm::setQuality)
    }
    if (info.sizes.isNotEmpty()) {
        Text("Ukuran adalah perkiraan dan bisa sedikit berbeda.", fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
    }
    Spacer(Modifier.height(18.dp))
    Button(
        onClick = vm::download,
        modifier = Modifier.fillMaxWidth().height(54.dp),
        shape = RoundedCornerShape(12.dp),
    ) { Text("Unduh", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun SectionHeader(title: String, action: String?, onAction: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun TaskRow(t: DownloadTask, vm: MainViewModel, context: Context) {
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
                    TaskStatus.DONE -> "Selesai · " + (t.result?.let { size(it.size) } ?: "")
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
                    TextButton(onClick = { vm.removeTask(t.id) }) { Text("Hapus") }
                    TextButton(onClick = { vm.retryTask(t.id) }) { Text("Ulangi") }
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(h: HistoryItem, onOpen: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(vertical = 12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(h.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${h.platform} · ${h.format} · ${size(h.size)} · ${h.time}", fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("Buka", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
            modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun SettingsDialog(s: UiState, vm: MainViewModel, onImportCookies: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Pengaturan", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Mesin unduh", fontWeight = FontWeight.SemiBold)
                Text("yt-dlp ${s.engineVersion}. Perbarui jika link yang biasanya bisa tiba-tiba gagal.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = vm::updateEngine, enabled = !s.updating, shape = RoundedCornerShape(12.dp)) {
                    if (s.updating) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (s.updating) "Memperbarui…" else "Perbarui mesin")
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("Login (Instagram/Facebook/X)", fontWeight = FontWeight.SemiBold)
                Text(
                    "Untuk konten yang butuh login, impor file cookies.txt dari browser laptop " +
                        "(ekstensi \"Get cookies.txt LOCALLY\"). Isinya setara akses akun: jangan dibagikan.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onImportCookies, shape = RoundedCornerShape(12.dp)) {
                        Text(if (s.hasCookies) "Ganti cookies.txt" else "Impor cookies.txt")
                    }
                    if (s.hasCookies) TextButton(onClick = vm::removeCookies) { Text("Hapus") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Tutup") } },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

// ---------------------------------------------------------------- helpers
private fun openUri(context: Context, uri: Uri, mime: String) {
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Tidak ada aplikasi untuk membuka berkas ini", Toast.LENGTH_SHORT).show()
    } catch (e: SecurityException) {
        Toast.makeText(context, "Berkas sudah dipindah atau dihapus", Toast.LENGTH_SHORT).show()
    }
}

private fun shareUri(context: Context, uri: Uri, mime: String) {
    val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Bagikan").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private fun resLabel(h: Int) = when {
    h >= 2160 -> "4K"
    h >= 1440 -> "2K"
    else -> "${h}p"
}

private fun duration(sec: Long): String {
    val h = sec / 3600
    val m = sec % 3600 / 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun size(b: Long): String {
    if (b <= 0) return "-"
    val units = listOf("B", "KB", "MB", "GB")
    var v = b.toDouble()
    var i = 0
    while (v >= 1024 && i < units.size - 1) { v /= 1024; i++ }
    return if (i == 0) "$b B" else "%.1f %s".format(v, units[i])
}

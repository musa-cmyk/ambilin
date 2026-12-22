package com.musacmyk.ambilin.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musacmyk.ambilin.standar.Standar
import com.musacmyk.ambilin.LoginActivity
import com.musacmyk.ambilin.Logins
import com.musacmyk.ambilin.MainViewModel
import com.musacmyk.ambilin.UiState

@Composable
internal fun SettingsDialog(s: UiState, vm: MainViewModel, onImportCookies: () -> Unit, onOpenNotif: () -> Unit, onSupport: () -> Unit, onAbout: () -> Unit, onReport: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val login = rememberLogin(vm)

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Pengaturan", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Button(onClick = onSupport, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Text("☕ Dukung Pengembang")
                }
                Divider()
                Section("Akun")
                Note("Untuk konten yang hanya bisa dilihat setelah login. Anda masuk di halaman resmi platformnya; Ambilin tidak menyimpan kata sandi.")
                Logins.Site.entries.forEach { site ->
                    val status = s.logins[site] ?: Logins.Status.OUT
                    val on = status == Logins.Status.IN
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(site.label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(
                                when (status) {
                                    Logins.Status.IN -> "Sudah login"
                                    Logins.Status.ENDED -> "Login mungkin berakhir"
                                    Logins.Status.OUT -> "Belum login"
                                },
                                fontSize = 12.sp,
                                color = when (status) {
                                    Logins.Status.IN -> MaterialTheme.colorScheme.primary
                                    Logins.Status.ENDED -> MaterialTheme.colorScheme.error
                                    Logins.Status.OUT -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        if (on) {
                            TextButton(onClick = { vm.logout(site) }) { Text("Keluar") }
                        } else {
                            if (status == Logins.Status.ENDED) TextButton(onClick = { vm.logout(site) }) { Text("Keluar") }
                            OutlinedButton(onClick = { login(site) }, shape = RoundedCornerShape(10.dp)) {
                                Text(if (status == Logins.Status.ENDED) "Masuk lagi" else "Masuk")
                            }
                        }
                    }
                }

                Divider()
                Section("Tampilan")
                ChoiceGroup(
                    listOf(
                        Choice(Tema.IKUT, "Ikuti HP", ""),
                        Choice(Tema.TERANG, "Terang", ""),
                        Choice(Tema.GELAP, "Gelap", ""),
                    ),
                    Tema.mode,
                    { Tema.set(context.findActivity(), com.musacmyk.ambilin.Prefs(context), it) },
                )

                Divider()
                Section("Bawaan unduhan")
                Text("Format bawaan", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                ChoiceGroup(
                    listOf(
                        Choice("terakhir", "Ikuti terakhir", ""),
                        Choice("MP4", "Video MP4", ""),
                        Choice("MP3", "Audio MP3", ""),
                        Choice("M4A", "Audio M4A", ""),
                    ),
                    s.defaultFormat, vm::setDefaultFormat,
                )
                if (s.defaultFormat == "MP4") {
                    Spacer(Modifier.size(4.dp))
                    Text("Kualitas video bawaan", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    ChoiceGroup(
                        listOf("best" to "Terbaik", "1080" to "1080p", "720" to "720p", "480" to "480p", "360" to "360p")
                            .map { (v, l) -> Choice(v, l, "") },
                        s.defaultQuality, vm::setDefaultQuality,
                    )
                }
                SwitchRow("Bagikan → langsung unduh", "Link yang dibagikan ke Ambilin langsung masuk antrean dengan format bawaan",
                    s.shareDirect, vm::setShareDirect)
                SwitchRow("Unduh hanya lewat Wi-Fi", "Saat pakai data seluler, antrean menunggu sampai tersambung Wi-Fi",
                    s.wifiOnly, vm::setWifiOnly)
                SwitchRow("Folder per platform", "Simpan ke Download/Ambilin/TikTok, …/YouTube, dan seterusnya",
                    s.folderPerPlatform, vm::setFolderPerPlatform)

                Divider()
                Section("Mesin & aplikasi")
                Note("Ambilin v${Standar.state.value.installedVersion} · yt-dlp ${s.engineVersion}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BusyButton(s.updating, "Perbarui mesin", "Memperbarui…", vm::updateEngine)
                    OutlinedButton(onClick = { Standar.refresh(force = true); onOpenNotif() }, shape = RoundedCornerShape(10.dp)) {
                        Text("Info & pembaruan", fontSize = 13.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TextButton(onClick = onReport, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                        Text("Laporkan masalah")
                    }
                    TextButton(onClick = onAbout, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                        Text("Tentang Ambilin · lisensi")
                    }
                }

                Divider()
                Section("Lanjutan")
                Note("Cara lain untuk login: impor cookies.txt dari browser laptop (ekstensi \"Get cookies.txt LOCALLY\"). Isinya setara akses akun: jangan dibagikan.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onImportCookies, shape = RoundedCornerShape(10.dp)) { Text("Impor cookies.txt") }
                    if (s.hasCookies) TextButton(onClick = vm::removeCookies) { Text("Hapus semua login") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Tutup") } },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

/** Opens the platform's login page; the login state refreshes when it closes. */
@Composable
internal fun rememberLogin(vm: MainViewModel): (Logins.Site) -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.refreshLogins() }
    return { site ->
        launcher.launch(Intent(context, LoginActivity::class.java).putExtra(LoginActivity.EXTRA_SITE, site.name))
    }
}

/** Inside a dialog the context is wrapped; this finds the screen behind it. */
private tailrec fun Context.findActivity(): androidx.activity.ComponentActivity? = when (this) {
    is androidx.activity.ComponentActivity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun Section(text: String) = Label(text, top = 6)

@Composable
private fun Note(text: String) =
    Text(text, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Divider() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(top = 8.dp))

@Composable
private fun BusyButton(busy: Boolean, label: String, busyLabel: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = !busy, shape = RoundedCornerShape(10.dp)) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(6.dp))
        }
        Text(if (busy) busyLabel else label, fontSize = 13.sp)
    }
}

package com.musacmyk.ambilin.standar.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musacmyk.ambilin.standar.Bagikan
import com.musacmyk.ambilin.standar.Diagnostik
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun BagikanDialog(version: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val mb = remember { Bagikan.apkSize(context) / 1_048_576 }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Bagikan Ambilin", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Option(
                    "Kirim aplikasinya (.apk)",
                    "$mb MB, versi $version. Lewat Quick Share atau Bluetooth bisa tanpa internet; bisa juga lewat WhatsApp.",
                    enabled = !busy,
                ) {
                    busy = true
                    error = null
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { Bagikan.prepareApk(context, version) } }
                            .mapCatching { Bagikan.sendApk(context, it) }
                            .onSuccess { onClose() }
                            .onFailure {
                                Diagnostik.log("BAGIKAN", "Gagal menyiapkan APK: ${it.message}", null)
                                error = "Aplikasi tidak bisa disiapkan. Pastikan ruang penyimpanan cukup ($mb MB), atau kirim linknya saja."
                            }
                        busy = false
                    }
                }
                Option(
                    "Kirim link unduhan",
                    "Ringan, dan teman selalu mendapat versi terbaru. Begitu diketuk, aplikasinya langsung terunduh.",
                    enabled = !busy,
                ) {
                    Bagikan.sendLink(context)
                    onClose()
                }
                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Menyiapkan aplikasi…", fontSize = 13.sp)
                }
                error?.let { Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
                Text(
                    "Login, riwayat, dan hasil unduhan Anda tidak ikut terkirim.",
                    fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Tutup") } },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

@Composable
private fun Option(title: String, note: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
            Text(note, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

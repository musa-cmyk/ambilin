package com.musacmyk.ambilin.standar.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musacmyk.ambilin.standar.Diagnostik
import com.musacmyk.ambilin.standar.StandarConfig

/** Shows the report first; the user decides whether to copy, share or post it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf(Diagnostik.report()) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Laporkan masalah", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text(
                    "Laporan ini hanya tersimpan di HP Anda dan tidak dikirim otomatis. Periksa isinya dulu: " +
                        "link sudah dibersihkan dari kode pelacak, tetapi alamat postingan tetap terlihat.",
                    fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(8.dp))
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                    Text(
                        text, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp,
                        modifier = Modifier.heightIn(max = 300.dp).fillMaxWidth()
                            .verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(10.dp),
                    )
                }
                Spacer(Modifier.size(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { open(context, Diagnostik.issueUrl()) }, shape = RoundedCornerShape(10.dp)) {
                        Text("Kirim ke GitHub")
                    }
                    OutlinedButton(onClick = { copy(context, text) }, shape = RoundedCornerShape(10.dp)) { Text("Salin") }
                    OutlinedButton(onClick = { share(context, text) }, shape = RoundedCornerShape(10.dp)) { Text("Bagikan") }
                }
                Text(
                    "\"Kirim ke GitHub\" membuka halaman Issue baru (perlu akun GitHub). Tanpa akun, pakai Salin atau Bagikan " +
                        "lalu kirim ke pengembang.",
                    fontSize = 11.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Tutup") } },
        dismissButton = {
            TextButton(onClick = {
                Diagnostik.clear()
                text = Diagnostik.report()
                Toast.makeText(context, "Catatan masalah dihapus", Toast.LENGTH_SHORT).show()
            }) { Text("Hapus catatan") }
        },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

/** Offered once after the app stopped unexpectedly. */
@Composable
fun CrashOfferDialog(onReport: () -> Unit) {
    AlertDialog(
        onDismissRequest = { Diagnostik.crashHandled() },
        title = { Text("${StandarConfig.APP_NAME} sempat berhenti tiba-tiba") },
        text = {
            Text("Maaf atas gangguannya. Laporan singkat sudah dicatat di HP ini. Mau melihat dan mengirimkannya " +
                "supaya bisa diperbaiki?", fontSize = 14.sp, lineHeight = 20.sp)
        },
        confirmButton = {
            Button(onClick = { Diagnostik.crashHandled(); onReport() }, shape = RoundedCornerShape(10.dp)) { Text("Lihat laporan") }
        },
        dismissButton = { TextButton(onClick = { Diagnostik.crashHandled() }) { Text("Tidak usah") } },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

private fun copy(context: Context, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Laporan ${StandarConfig.APP_NAME}", text))
    Toast.makeText(context, "Laporan disalin", Toast.LENGTH_SHORT).show()
}

private fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        .putExtra(Intent.EXTRA_SUBJECT, "Laporan masalah ${StandarConfig.APP_NAME}")
    runCatching { context.startActivity(Intent.createChooser(send, "Bagikan laporan").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

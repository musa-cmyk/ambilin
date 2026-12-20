package com.musacmyk.ambilin.standar.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musacmyk.ambilin.standar.Donation
import com.musacmyk.ambilin.standar.Standar
import com.musacmyk.ambilin.standar.StandarConfig
import java.io.File

/** Optional QR image: put `qr_dukung.png` in res/drawable-nodpi to show it; leave it out to hide the section. */
private fun qrRes(context: Context): Int =
    context.resources.getIdentifier("qr_dukung", "drawable", context.packageName)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SupportDialog(d: Donation, onClose: () -> Unit) {
    val context = LocalContext.current
    val qr = remember { qrRes(context) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("☕ Dukung Pengembang", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
                Text(d.message, fontSize = 14.sp, lineHeight = 20.sp)
                Spacer(Modifier.size(8.dp))
                Text(StandarConfig.DONATION_NOTE, fontSize = 12.sp, lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.size(14.dp))
                Button(onClick = { open(context, d.saweria) }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Text("Dukung lewat Saweria", fontWeight = FontWeight.SemiBold)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (d.trakteer.startsWith("http")) {
                        OutlinedButton(onClick = { open(context, d.trakteer) }, shape = RoundedCornerShape(12.dp)) { Text("Trakteer") }
                    }
                    if (d.github.startsWith("http")) {
                        OutlinedButton(onClick = { open(context, d.github) }, shape = RoundedCornerShape(12.dp)) { Text("GitHub Sponsors") }
                    }
                }
                if (qr != 0) {
                    Spacer(Modifier.size(12.dp))
                    Image(
                        painter = painterResource(qr),
                        contentDescription = "Kode QR menuju halaman dukungan",
                        modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 220.dp).fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp)),
                    )
                    Text("Pindai dari HP lain, atau simpan gambarnya untuk dibagikan.", fontSize = 12.sp,
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    TextButton(onClick = { saveQr(context, qr) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("Simpan gambar QR")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Tutup") } },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

/** The gentle, one-time prompt after enough successful downloads. */
@Composable
fun NudgeDialog(onSupport: () -> Unit) {
    AlertDialog(
        onDismissRequest = { Standar.nudge(Standar.NudgeChoice.NANTI) },
        title = { Text("Sudah ${StandarConfig.NUDGE_AFTER} unduhan berhasil 🎉") },
        text = {
            Text(
                "Senang ${StandarConfig.APP_NAME} bisa membantu. Aplikasi ini gratis dan tanpa iklan; " +
                    "kalau berkenan, dukung pengembangannya supaya terus diperbaiki dan diperbarui. " +
                    "Semua fitur tetap gratis, apa pun pilihan Anda.",
                fontSize = 14.sp, lineHeight = 20.sp,
            )
        },
        confirmButton = {
            Button(onClick = { Standar.nudge(Standar.NudgeChoice.DUKUNG); onSupport() }, shape = RoundedCornerShape(10.dp)) {
                Text("Dukung")
            }
        },
        dismissButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = { Standar.nudge(Standar.NudgeChoice.NANTI) }) { Text("Nanti saja") }
                TextButton(onClick = { Standar.nudge(Standar.NudgeChoice.JANGAN) }) {
                    Text("Jangan tampilkan lagi", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

private fun saveQr(context: Context, res: Int) {
    val name = "${StandarConfig.APP_NAME} - dukung pengembang.png"
    val ok = runCatching {
        val bmp = BitmapFactory.decodeResource(context.resources, res)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + StandarConfig.APP_NAME)
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
            context.contentResolver.openOutputStream(uri)!!.use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), StandarConfig.APP_NAME).apply { mkdirs() }
            val f = File(dir, name)
            f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            MediaScannerConnection.scanFile(context, arrayOf(f.absolutePath), arrayOf("image/png"), null)
        }
    }.isSuccess
    Toast.makeText(context, if (ok) "Gambar QR disimpan di Galeri (Pictures/${StandarConfig.APP_NAME})" else "Gagal menyimpan gambar",
        Toast.LENGTH_SHORT).show()
}

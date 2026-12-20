package com.musacmyk.ambilin.standar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musacmyk.ambilin.standar.StandarConfig

/** Small, quiet "by …" line for the main screen. */
@Composable
fun ByLine(modifier: Modifier = Modifier) {
    Text(StandarConfig.BYLINE, fontSize = 11.sp, letterSpacing = 0.3.sp, modifier = modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f))
}

/** "Tentang": the app's Appropriate Legal Notices (GPL-3.0), incl. the attribution required by NOTICE. */
@Composable
fun AboutDialog(version: String, onSupport: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Column {
                Text(StandarConfig.APP_NAME, style = MaterialTheme.typography.headlineLarge)
                Text("Versi $version", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        text = {
            Column(Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(StandarConfig.ATTRIBUTION, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text("Pengunduh video, audio, dan foto dari media sosial. Gratis, tanpa iklan, open source.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(10.dp)) {
                    Text(StandarConfig.USAGE_NOTE, fontSize = 13.sp, color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(10.dp))
                }
                LinkRow("Kode sumber (GitHub)") { open(context, StandarConfig.REPO_URL) }
                LinkRow("☕ Dukung pengembangan") { onSupport() }
                LinkRow("Lisensi: GPL-3.0-or-later") { open(context, StandarConfig.LICENSE_URL) }
                LinkRow("Ketentuan tambahan (NOTICE)") { open(context, StandarConfig.NOTICE_URL) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    "Program ini perangkat lunak bebas: Anda boleh membagikan dan/atau mengubahnya di bawah GNU General Public License " +
                        "versi 3 atau yang lebih baru, dengan ketentuan tambahan di NOTICE (atribusi pembuat wajib tetap tampil). " +
                        "Program ini dibagikan dengan harapan bermanfaat, TANPA JAMINAN apa pun.",
                    fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Komponen pihak ketiga: yt-dlp (Unlicense), youtubedl-android (GPL-3.0) beserta Python (PSF) dan FFmpeg (GPL), " +
                        "Jetpack Compose & AndroidX (Apache-2.0), Coil (Apache-2.0).",
                    fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Tutup") } },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

@Composable
private fun LinkRow(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp)) {
        Text(label, fontSize = 14.sp)
    }
}

/** Brief opening screen with the attribution, shown while the app starts. */
@Composable
fun Splash(tagline: String) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(StandarConfig.APP_NAME, style = MaterialTheme.typography.headlineLarge, fontSize = 44.sp)
            Spacer(Modifier.size(6.dp))
            Text(tagline, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(StandarConfig.ATTRIBUTION, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp))
    }
}

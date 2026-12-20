package com.musacmyk.ambilin.ui

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import com.musacmyk.ambilin.HistoryItem
import com.musacmyk.ambilin.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class ResultFilter(val label: String, val test: (String) -> Boolean) {
    ALL("Semua", { true }),
    VIDEO("Video", { it.startsWith("video/") }),
    AUDIO("Audio", { it.startsWith("audio/") }),
    PHOTO("Foto", { it.startsWith("image/") }),
    OTHER("Lainnya", { !it.startsWith("video/") && !it.startsWith("audio/") && !it.startsWith("image/") }),
}

/** State the results grid needs, kept by the caller so it survives tab switches. */
internal class ResultsState {
    var filter by mutableStateOf(ResultFilter.ALL)
    val exists = mutableStateMapOf<String, Boolean>()
    var confirm by mutableStateOf<HistoryItem?>(null)
}

@Composable
internal fun rememberResultsState() = remember { ResultsState() }

/** Checks in the background which saved files are still on the phone. */
@Composable
internal fun ResultsEffects(history: List<HistoryItem>, rs: ResultsState, vm: MainViewModel) {
    val context = LocalContext.current
    LaunchedEffect(history) {
        val found = withContext(Dispatchers.IO) {
            history.associate { h ->
                h.uri to runCatching {
                    context.contentResolver.openFileDescriptor(Uri.parse(h.uri), "r")?.use { true } ?: false
                }.getOrDefault(false)
            }
        }
        rs.exists.putAll(found)
    }

    var pending by remember { mutableStateOf<String?>(null) }
    val askDelete = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val uri = pending
        if (r.resultCode == Activity.RESULT_OK && uri != null) vm.forget(uri)
        pending = null
    }

    rs.confirm?.let { item ->
        AlertDialog(
            onDismissRequest = { rs.confirm = null },
            title = { Text("Hapus berkas?") },
            text = { Text("\"${item.name}\" akan dihapus dari HP. Tindakan ini tidak bisa dibatalkan.") },
            confirmButton = {
                TextButton(onClick = {
                    rs.confirm = null
                    val sender = deleteFile(context, Uri.parse(item.uri))
                    if (sender == null) vm.forget(item.uri)
                    else {
                        pending = item.uri
                        askDelete.launch(IntentSenderRequest.Builder(sender).build())
                    }
                }) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { rs.confirm = null }) { Text("Batal") } },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }
}

/**
 * Deletes right away when Android allows it; otherwise returns the system's
 * "allow Ambilin to delete?" prompt (files from before a reinstall belong to the old install).
 */
private fun deleteFile(context: Context, uri: Uri): android.content.IntentSender? = try {
    context.contentResolver.delete(uri, null, null)
    null
} catch (e: SecurityException) {
    when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
            MediaStore.createDeleteRequest(context.contentResolver, listOf(uri)).intentSender
        Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && e is RecoverableSecurityException ->
            e.userAction.actionIntent.intentSender
        else -> null
    }
} catch (e: Exception) {
    null
}

internal fun LazyGridScope.resultsGrid(history: List<HistoryItem>, rs: ResultsState, loader: ImageLoader, context: Context, vm: MainViewModel) {
    item(span = { GridItemSpan(maxLineSpan) }) {
        ChoiceGroup(
            ResultFilter.entries.map { f -> Choice(f.name, "${f.label} (${history.count { f.test(it.mime) }})", "") },
            rs.filter.name,
        ) { rs.filter = ResultFilter.valueOf(it) }
    }
    val shown = history.filter { rs.filter.test(it.mime) }
    if (shown.isEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                if (history.isEmpty()) "Belum ada unduhan. Hasil unduhan akan muncul di sini." else "Tidak ada berkas di kategori ini.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(vertical = 12.dp),
            )
        }
    }
    items(shown, key = { it.uri }) { h ->
        ResultCard(h, rs.exists[h.uri] != false, loader, context, onDelete = { rs.confirm = h }, onForget = { vm.forget(h.uri) })
    }
    if (history.isNotEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = vm::clearHistory) { Text("Kosongkan daftar (berkas tetap ada)") }
            }
        }
    }
}

@Composable
private fun ResultCard(
    h: HistoryItem, exists: Boolean, loader: ImageLoader, context: Context,
    onDelete: () -> Unit, onForget: () -> Unit,
) {
    val uri = remember(h.uri) { Uri.parse(h.uri) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .clickable(enabled = exists) { openUri(context, uri, h.mime) },
    ) {
        Column {
            Box(
                Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                val visual = h.mime.startsWith("video/") || h.mime.startsWith("image/")
                if (exists && visual) {
                    AsyncImage(model = uri, imageLoader = loader, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize())
                } else {
                    Text(
                        if (h.mime.startsWith("audio/")) "♪" else h.name.substringAfterLast('.', "").uppercase(),
                        fontSize = if (h.mime.startsWith("audio/")) 34.sp else 18.sp, fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    h.format, fontSize = 10.sp, color = Color.White, maxLines = 1,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                        .clip(RoundedCornerShape(6.dp)).background(Color(0x99000000)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp)) {
                Text(h.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    lineHeight = 17.sp)
                Spacer(Modifier.height(2.dp))
                Text(
                    if (exists) "${h.platform} · ${size(h.size)}" else "Berkas sudah dihapus",
                    fontSize = 11.sp, maxLines = 1,
                    color = if (exists) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                if (exists) {
                    TextButton(onClick = { shareUri(context, uri, h.mime) }) { Text("Bagikan", fontSize = 12.sp) }
                    TextButton(onClick = onDelete) { Text("Hapus", fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                } else {
                    TextButton(onClick = onForget) { Text("Hapus dari daftar", fontSize = 12.sp) }
                }
            }
        }
    }
}

@Composable
internal fun rememberVideoLoader(): ImageLoader {
    val context = LocalContext.current
    return remember {
        ImageLoader.Builder(context).components { add(VideoFrameDecoder.Factory()) }.crossfade(true).build()
    }
}

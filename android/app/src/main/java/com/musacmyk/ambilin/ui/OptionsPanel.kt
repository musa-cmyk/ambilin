package com.musacmyk.ambilin.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musacmyk.ambilin.Extras
import com.musacmyk.ambilin.Fmt
import com.musacmyk.ambilin.MainViewModel
import com.musacmyk.ambilin.MediaInfo
import com.musacmyk.ambilin.MediaKind
import com.musacmyk.ambilin.Platform
import com.musacmyk.ambilin.Preset
import com.musacmyk.ambilin.UiState

@Composable
internal fun Options(s: UiState, info: MediaInfo, vm: MainViewModel) {
    val formats = MainViewModel.formatsFor(info)
    val presets = if (info.kind == MediaKind.IMAGE) emptyList() else Preset.entries.filter { it.fmt in formats }
    if (presets.isNotEmpty()) {
        Label("Sekali ketuk, langsung unduh")
        ChoiceGroup(
            presets.map { p ->
                val est = info.sizes[if (p.fmt == Fmt.MP3) "mp3_${p.quality}" else p.quality]
                val note = if (p.wantsSub && p.subFor(info) == null) "720p, tanpa subtitle" else p.note
                Choice(p.name, "${p.icon} ${p.label}", note + (est?.let { " · ±" + size(it) } ?: ""))
            },
            "",
        ) { vm.usePreset(Preset.valueOf(it)) }
    }
    if (info.entries.isNotEmpty()) PlaylistPicker(s, info, vm)

    Label(if (presets.isEmpty()) "Format" else "Atau pilih sendiri: format")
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
    if (info.sizes.isNotEmpty() && !s.cutOn) {
        Text("Ukuran adalah perkiraan dan bisa sedikit berbeda.", fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
    }

    ExtrasSection(s, info, vm)

    Spacer(Modifier.height(18.dp))
    val label = if (info.entries.isNotEmpty()) "Unduh ${s.picked.size} item" else "Unduh"
    Button(
        onClick = vm::download,
        enabled = info.entries.isEmpty() || s.picked.isNotEmpty(),
        modifier = Modifier.fillMaxWidth().height(54.dp),
        shape = RoundedCornerShape(12.dp),
    ) { Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun PlaylistPicker(s: UiState, info: MediaInfo, vm: MainViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label("Pilih item (${s.picked.size} dari ${info.entries.size})")
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { vm.pickAll(true) }) { Text("Semua") }
        TextButton(onClick = { vm.pickAll(false) }) { Text("Kosongkan") }
    }
    Column {
        info.entries.take(300).forEachIndexed { i, e ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { vm.togglePick(e.index) }.padding(vertical = 2.dp),
            ) {
                Checkbox(checked = e.index in s.picked, onCheckedChange = { vm.togglePick(e.index) })
                Text("${e.index}. ${e.title}", fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f))
                e.duration?.let {
                    Text(Extras.clock(it), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        if (info.entries.size > 300) {
            Text("Hanya 300 item pertama yang ditampilkan.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ExtrasSection(s: UiState, info: MediaInfo, vm: MainViewModel) {
    val anyOn = s.cutOn || s.subLang != null || s.saveThumb || s.saveCaption
    var open by rememberSaveable(info.url) { mutableStateOf(anyOn) }
    TextButton(onClick = { open = !open }, modifier = Modifier.padding(top = 10.dp)) {
        Text(if (open) "Sembunyikan opsi tambahan ▴" else "Opsi tambahan: potong, subtitle, caption ▾")
    }
    if (!open) return

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (info.canCut) {
            SwitchRow("Potong bagian", "Ambil sebagian saja, misalnya menit 1:30 sampai 3:00", s.cutOn, vm::setCut)
            if (s.cutOn) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeField("Mulai", s.cutStart, "0:00", vm::setCutStart, Modifier.weight(1f))
                    TimeField("Selesai", s.cutEnd, Extras.clock(info.duration ?: 0), vm::setCutEnd, Modifier.weight(1f))
                }
                SwitchRow("Potong presisi", "Tepat di detik yang ditulis, tetapi prosesnya lebih lama", s.precise, vm::setPrecise)
            }
        }

        if (info.subtitles.isNotEmpty()) {
            Label("Subtitle", top = 10)
            ChoiceGroup(
                listOf(Choice("", "Tanpa", "")) + info.subtitles.map {
                    Choice(it.code, it.name, if (it.auto) "otomatis" else "dari pembuat")
                },
                s.subLang.orEmpty(),
            ) { vm.setSub(it.ifEmpty { null }) }
            if (s.subLang != null && (s.format == Fmt.MP4 || s.format == Fmt.ASLI)) {
                Spacer(Modifier.height(8.dp))
                ChoiceGroup(
                    listOf(
                        Choice("embed", "Tanam ke video", "Bisa dinyalakan di pemutar"),
                        Choice("file", "File .srt terpisah", "Untuk diedit atau dicetak"),
                    ),
                    if (s.subEmbed) "embed" else "file",
                ) { vm.setSubEmbed(it == "embed") }
            }
        }

        Spacer(Modifier.height(6.dp))
        if (info.platform != Platform.THREADS) {
            SwitchRow("Simpan thumbnail (.jpg)", "Gambar sampul video, cocok untuk slide atau poster", s.saveThumb, vm::setThumb)
        }
        SwitchRow(
            "Simpan caption & sumber (.txt)",
            "Judul, pembuat, link, dan deskripsi: memudahkan mencantumkan sumber",
            s.saveCaption, vm::setCaption,
        )
    }
}

@Composable
private fun TimeField(label: String, value: String, hint: String, onChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { t -> onChange(t.filter { it.isDigit() || it == ':' || it == '.' }.take(8)) },
        label = { Text(label) },
        placeholder = { Text(hint) },
        singleLine = true,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outline),
    )
}

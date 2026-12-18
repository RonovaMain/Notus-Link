package dev.ronova.notus.link.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.ronova.notus.link.MainViewModel
import dev.ronova.notus.link.R
import dev.ronova.notus.link.local.Catalog
import dev.ronova.notus.link.local.CatalogModel
import dev.ronova.notus.link.local.Download
import dev.ronova.notus.link.local.LocalModel
import dev.ronova.notus.link.local.isSpeechModel

private fun sizeText(bytes: Long): String =
    if (bytes >= 1073741824L) "%.1f GB".format(bytes / 1073741824.0) else "%d MB".format(bytes / 1048576L)

/** Models stored on the phone: text models (GGUF) and speech recognition (Whisper). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val local = vm.local
    var link by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<String?>(null) }
    val failed = stringResource(R.string.import_failed)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) local.import(uri) { toast(context, "$failed: $it") }
    }
    LaunchedEffect(Unit) { local.refresh() }
    val downloadFailed = stringResource(R.string.download_failed)
    LaunchedEffect(local.failedDownload) {
        local.failedDownload?.let {
            toast(context, "$downloadFailed: $it")
            local.failedDownload = null
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(stringResource(R.string.models)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                stringResource(R.string.ram_note, "%.1f".format(local.store.totalRam / 1073741824.0)),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = local.importing == null) { Text(stringResource(R.string.from_file)) }
                OutlinedButton(onClick = { link = true }) { Text(stringResource(R.string.from_link)) }
            }
            local.importing?.let {
                Text(stringResource(R.string.importing), style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth())
            }

            for (speech in listOf(false, true)) {
                Text(
                    stringResource(if (speech) R.string.speech_models else R.string.text_models),
                    style = MaterialTheme.typography.titleMedium, color = LocalAccent.current.accent,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (speech) {
                    Text(stringResource(R.string.speech_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val installed = if (speech) local.speechModels else local.models
                for (m in installed) {
                    val selected = if (speech) local.whisperModel == m.name else vm.gen.local && vm.gen.localModel == m.name
                    InstalledRow(
                        m, selected,
                        heavy = m.size > local.store.totalRam * 6 / 10,
                        onSelect = { if (speech) local.selectSpeech(m.name) else vm.useLocal(m.name) },
                        onDelete = { deleting = m.name },
                    )
                }
                val catalog = if (speech) Catalog.speech else Catalog.llm
                for (c in catalog) {
                    if (installed.any { it.name == c.file }) continue
                    val active = local.downloads.firstOrNull { it.name == c.file }
                    CatalogRow(c, active, onDownload = { local.download(c.url, c.file) }, onCancel = { local.cancelDownload(it) })
                }
                // downloads by link that are not part of the list above
                for (d in local.downloads) {
                    if (isSpeechModel(d.name) != speech || catalog.any { it.file == d.name }) continue
                    CatalogRow(CatalogModel(d.name, d.name, "", 0), d, onDownload = {}, onCancel = { local.cancelDownload(it) })
                }
            }
        }
    }

    if (link) {
        var url by remember { mutableStateOf("") }
        val name = local.store.nameFromUrl(url)
        AlertDialog(
            onDismissRequest = { link = false },
            title = { Text(stringResource(R.string.from_link)) },
            text = {
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text(stringResource(R.string.link_hint)) }, maxLines = 4)
            },
            confirmButton = {
                TextButton(enabled = name != null, onClick = {
                    if (name != null) local.download(url.trim(), name)
                    link = false
                }) { Text(stringResource(R.string.download)) }
            },
            dismissButton = { TextButton(onClick = { link = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    deleting?.let { name ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            text = { Text(stringResource(R.string.delete_model_q, name)) },
            confirmButton = { TextButton(enabled = !vm.generating, onClick = { local.delete(name); deleting = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun InstalledRow(m: LocalModel, selected: Boolean, heavy: Boolean, onSelect: () -> Unit, onDelete: () -> Unit) {
    val p = LocalPalette.current
    Surface(
        color = p.surface, shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) LocalAccent.current.accent else p.border),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect),
    ) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = onSelect)
            Column(Modifier.weight(1f)) {
                Text(if (m.builtIn) stringResource(R.string.builtin_speech) else modelTitle(m.name), style = MaterialTheme.typography.titleSmall)
                Text(sizeText(m.size), style = MaterialTheme.typography.labelMedium, color = p.muted)
                if (heavy) Text(stringResource(R.string.too_heavy), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
            if (!m.builtIn) {
                IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete), tint = p.muted) }
            }
        }
    }
}

@Composable
private fun CatalogRow(c: CatalogModel, active: Download?, onDownload: () -> Unit, onCancel: (Long) -> Unit) {
    val p = LocalPalette.current
    Surface(color = p.surface, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, p.border), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(c.title, style = MaterialTheme.typography.titleSmall)
                    if (c.sizeMb > 0) Text("≈ " + sizeText(c.sizeMb * 1048576L), style = MaterialTheme.typography.labelMedium, color = p.muted)
                }
                if (active == null) {
                    TextButton(onClick = onDownload) { Text(stringResource(R.string.download)) }
                } else {
                    TextButton(onClick = { onCancel(active.id) }) { Text(stringResource(R.string.cancel)) }
                }
            }
            if (active != null) {
                if (active.progress >= 0f) {
                    LinearProgressIndicator(progress = { active.progress }, modifier = Modifier.fillMaxWidth().padding(end = 8.dp))
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(end = 8.dp))
                }
            }
        }
    }
}

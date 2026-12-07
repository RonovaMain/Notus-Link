package dev.ronova.notus.link.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ronova.notus.link.ConnState
import dev.ronova.notus.link.MainViewModel
import dev.ronova.notus.link.R
import dev.ronova.notus.link.TestResult
import dev.ronova.notus.link.data.Server
import dev.ronova.notus.link.data.newId
import dev.ronova.notus.link.net.NotusClient
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServersScreen(vm: MainViewModel, onBack: () -> Unit) {
    val p = LocalPalette.current
    var editing by remember { mutableStateOf<Server?>(null) }
    var adding by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Server?>(null) }
    var scanQr by remember { mutableStateOf(false) }
    var pasting by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val invalidLink = stringResource(R.string.link_invalid)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = p.surface),
                title = { Text(stringResource(R.string.servers_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { scanQr = true }) { Text(stringResource(R.string.scan_qr)) }
                OutlinedButton(onClick = { adding = true }) { Text(stringResource(R.string.add_server)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { scanning = true }) { Text(stringResource(R.string.scan_title)) }
                TextButton(onClick = { pasting = true }) { Text(stringResource(R.string.paste_link)) }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(vm.servers, key = { it.id }) { s ->
                    val active = vm.activeServer?.id == s.id
                    Surface(
                        color = p.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (active) LocalAccent.current.accent else p.border),
                        modifier = Modifier.fillMaxWidth().clickable { vm.selectServer(s.id) },
                    ) {
                        Row(Modifier.padding(start = 4.dp, end = 2.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = active, onClick = { vm.selectServer(s.id) })
                            Column(Modifier.weight(1f)) {
                                Text(s.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(s.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        (if (s.encrypted) "🔒 " else "⚠ ") + stringResource(if (s.encrypted) R.string.encrypted else R.string.not_encrypted),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (s.encrypted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                                    )
                                    if (!s.encrypted) {
                                        TextButton(onClick = {
                                            vm.addServer(s.id, s.name, s.url, s.key) { err -> if (err != null) toast(context, err) }
                                        }) { Text(stringResource(R.string.encrypt_upgrade), style = MaterialTheme.typography.labelMedium) }
                                    }
                                }
                                if (active) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        StatusDot(stateColor(vm.connState))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stateText(vm.connState), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            IconButton(onClick = { editing = s }) { Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.edit_server), tint = p.muted) }
                            IconButton(onClick = { deleting = s }) { Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete), tint = p.muted) }
                        }
                    }
                }
            }
        }
    }

    if (adding) ServerDialog(vm, null, "") { adding = false }
    val e = editing
    if (e != null) ServerDialog(vm, e, "") { editing = null }
    if (scanning) ScanDialog(vm) { scanning = false }
    if (scanQr) {
        QrScannerDialog(
            onResult = { text ->
                scanQr = false
                if (!vm.handleLink(text)) toast(context, invalidLink)
            },
            onDismiss = { scanQr = false },
        )
    }
    if (pasting) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pasting = false },
            title = { Text(stringResource(R.string.paste_link)) },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.paste_link_hint)) }, modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pasting = false
                    if (!vm.handleLink(text)) toast(context, invalidLink)
                }) { Text(stringResource(R.string.add)) }
            },
            dismissButton = { TextButton(onClick = { pasting = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    val d = deleting
    if (d != null) {
        AlertDialog(
            onDismissRequest = { deleting = null },
            text = { Text(d.name + "\n" + d.url) },
            confirmButton = { TextButton(onClick = { vm.deleteServer(d.id); deleting = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerDialog(vm: MainViewModel, initial: Server?, prefillUrl: String, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var url by remember { mutableStateOf(initial?.url ?: prefillUrl) }
    var key by remember { mutableStateOf(initial?.key ?: "") }
    var showKey by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<TestResult?>(null) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.add_server else R.string.edit_server)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text(stringResource(R.string.server_name)) }, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url, onValueChange = { url = it; result = null }, singleLine = true,
                    label = { Text(stringResource(R.string.server_address)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = key, onValueChange = { key = it; result = null }, singleLine = true,
                    label = { Text(stringResource(R.string.server_key)) },
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(onClick = { showKey = !showKey }) { Text(stringResource(R.string.show_key)) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        enabled = url.isNotBlank() && !testing,
                        onClick = {
                            testing = true
                            scope.launch {
                                result = vm.testServer(url, key, if (initial != null && initial.url == NotusClient.normalizeUrl(url)) initial.fp else "")
                                testing = false
                            }
                        },
                    ) { Text(stringResource(R.string.test_connection)) }
                    if (testing) CircularProgressIndicator(Modifier.height(20.dp).width(20.dp), strokeWidth = 2.dp)
                }
                val err = saveError
                if (err != null) Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (saving) CircularProgressIndicator(Modifier.height(20.dp).width(20.dp), strokeWidth = 2.dp)
                val r = result
                if (r != null) {
                    Text(r.text, color = if (r.ok) androidx.compose.ui.graphics.Color(0xFF2FBF71) else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = url.isNotBlank() && !saving,
                onClick = {
                    saving = true
                    saveError = null
                    // checks whether the PC offers encryption; a confirmation of its certificate may follow
                    vm.addServer(initial?.id, name, url, key) { err ->
                        saving = false
                        if (err == null) onDismiss() else saveError = err
                    }
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    var port by remember { mutableStateOf("8080") }
    var prefill by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { vm.startScan(8080) }

    AlertDialog(
        onDismissRequest = { vm.stopScan(); onDismiss() },
        title = { Text(stringResource(R.string.scan_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = port, onValueChange = { port = it.filter { c -> c.isDigit() }.take(5) }, singleLine = true,
                        label = { Text(stringResource(R.string.scan_port)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(110.dp),
                    )
                    TextButton(enabled = !vm.scanning, onClick = { vm.startScan(port.toIntOrNull() ?: 8080) }) {
                        Text(stringResource(R.string.scan_start))
                    }
                }
                if (vm.scanning) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.height(18.dp).width(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.scanning), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (vm.scanNoNetwork) Text(stringResource(R.string.scan_no_wifi), style = MaterialTheme.typography.bodySmall)
                for (f in vm.scanResults) {
                    val added = vm.servers.any { it.url == f.url }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(f.url, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                (if (f.tls) "🔒 " else "⚠ ") + (f.name.ifEmpty { stringResource(R.string.found_server) }) + (f.model?.let { " · $it" } ?: ""),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (added) Text(stringResource(R.string.already_added), style = MaterialTheme.typography.labelMedium)
                        else TextButton(onClick = { prefill = f.url }) { Text(stringResource(R.string.add)) }
                    }
                }
                if (vm.scanDone && !vm.scanning && !vm.scanNoNetwork && vm.scanResults.isEmpty()) {
                    Text(stringResource(R.string.scan_none), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.stopScan(); onDismiss() }) { Text(stringResource(R.string.close)) } },
    )

    val pre = prefill
    if (pre != null) {
        ServerDialog(vm, null, pre) { prefill = null }
    }
}

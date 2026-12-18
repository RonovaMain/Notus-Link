package dev.ronova.notus.link.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ronova.notus.link.MainViewModel
import dev.ronova.notus.link.R

/** Model, assistant and generation settings, for the phone and for the PC. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSheet(vm: MainViewModel, onDismiss: () -> Unit, onModels: () -> Unit, onServers: () -> Unit) {
    val p = LocalPalette.current
    val g = vm.gen
    val info = vm.info
    var temp by remember { mutableStateOf(g.temperature) }
    var topP by remember { mutableStateOf(g.topP) }
    var maxText by remember { mutableStateOf(g.maxTokens.toString()) }
    var system by remember { mutableStateOf(g.system) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.on_phone), style = MaterialTheme.typography.titleMedium)
            for (m in vm.local.models) {
                val pick = { vm.useLocal(m.name) }
                Row(Modifier.fillMaxWidth().clickable(onClick = pick), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = vm.gen.local && vm.gen.localModel == m.name, onClick = pick)
                    Column(Modifier.weight(1f)) {
                        Text(modelTitle(m.name), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val tags = "%.1f GB".format(m.size / 1073741824.0) + if (vm.local.loaded == m.name) " · " + stringResource(R.string.model_loaded) else ""
                        Text(tags, style = MaterialTheme.typography.labelSmall, color = p.muted)
                    }
                }
            }
            if (vm.local.loading) {
                Text(stringResource(R.string.loading_model_state), style = MaterialTheme.typography.bodySmall, color = p.muted)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Row {
                TextButton(onClick = onModels) { Text(stringResource(R.string.get_model)) }
                if (vm.local.loaded.isNotEmpty() && !vm.generating) {
                    TextButton(onClick = { vm.local.unload() }) { Text(stringResource(R.string.unload_model)) }
                }
            }

            Text(stringResource(R.string.on_pc), style = MaterialTheme.typography.titleMedium)
            if (vm.activeServer == null) {
                TextButton(onClick = onServers) { Text(stringResource(R.string.connect_pc)) }
            } else {
                val enc = vm.activeServer?.encrypted == true
                Text(
                    (if (enc) "🔒 " else "⚠ ") + stringResource(if (enc) R.string.conn_encrypted else R.string.conn_plain),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (enc) p.muted else MaterialTheme.colorScheme.error,
                )
                if (info != null && info.hardware.isNotEmpty()) {
                    Text(stringResource(R.string.hardware) + ": " + info.hardware, style = MaterialTheme.typography.labelMedium, color = p.muted)
                }
                if (info != null && info.generating && !vm.generating) {
                    Text(stringResource(R.string.pc_generating), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { vm.stopRemote() }) { Text(stringResource(R.string.stop_pc)) }
                }
                if (info == null) {
                    Text(stringResource(R.string.offline_banner), style = MaterialTheme.typography.bodySmall, color = p.muted)
                } else {
                    if (info.models.isEmpty()) Text(stringResource(R.string.no_models), style = MaterialTheme.typography.bodySmall, color = p.muted)
                    for (m in info.models) {
                        Row(Modifier.fillMaxWidth().clickable { vm.useRemote(m.name) }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = !vm.gen.local && vm.gen.model == m.name, onClick = { vm.useRemote(m.name) })
                            Column(Modifier.weight(1f)) {
                                Text(m.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val tags = listOfNotNull(
                                    if (m.loaded) stringResource(R.string.model_loaded) else null,
                                    if (m.vision) stringResource(R.string.model_vision) else null,
                                    if (m.size > 0) "%.1f GB".format(m.size / 1073741824.0) else null,
                                    if (m.ctx > 0) stringResource(R.string.context_tokens, m.ctx) else null,
                                ).joinToString(" · ")
                                if (tags.isNotEmpty()) Text(tags, style = MaterialTheme.typography.labelSmall, color = p.muted)
                            }
                            if (!m.loaded && info.allowSwitch) {
                                TextButton(enabled = !vm.loadingModel, onClick = { vm.useRemote(m.name); vm.loadModel(m.name) }) { Text(stringResource(R.string.load_model)) }
                            }
                        }
                    }
                    if (vm.loadingModel) {
                        Text(stringResource(R.string.loading_model_state), style = MaterialTheme.typography.bodySmall, color = p.muted)
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    if (info.loaded != null && info.allowSwitch) {
                        TextButton(onClick = { vm.unloadModel() }) { Text(stringResource(R.string.unload_model)) }
                    }
                    if (!info.allowSwitch) Text(stringResource(R.string.switch_disabled), style = MaterialTheme.typography.bodySmall, color = p.muted)

                    if (info.assistants.isNotEmpty()) {
                        Text(stringResource(R.string.assistant), style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.fillMaxWidth().clickable { vm.updateGen(vm.gen.copy(assistantId = "")) }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = vm.gen.assistantId.isEmpty(), onClick = { vm.updateGen(vm.gen.copy(assistantId = "")) })
                            Text(stringResource(R.string.no_assistant), style = MaterialTheme.typography.bodyMedium)
                        }
                        for (a in info.assistants) {
                            Row(Modifier.fillMaxWidth().clickable { vm.updateGen(vm.gen.copy(assistantId = a.id)) }, verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = vm.gen.assistantId == a.id, onClick = { vm.updateGen(vm.gen.copy(assistantId = a.id)) })
                                Text(a.name, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }

            }

            Text(stringResource(R.string.generation), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.think_mode), style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((value, label) in listOf("auto" to R.string.think_auto, "on" to R.string.think_on, "off" to R.string.think_off)) {
                    FilterChip(
                        selected = vm.gen.think == value,
                        onClick = { vm.updateGen(vm.gen.copy(think = value)) },
                        label = { Text(stringResource(label)) },
                    )
                }
            }
            Text(stringResource(R.string.temperature) + ": " + "%.2f".format(temp), style = MaterialTheme.typography.labelLarge)
            Slider(value = temp, onValueChange = { temp = it }, onValueChangeFinished = { vm.updateGen(vm.gen.copy(temperature = temp)) }, valueRange = 0f..2f)
            Text(stringResource(R.string.top_p) + ": " + "%.2f".format(topP), style = MaterialTheme.typography.labelLarge)
            Slider(value = topP, onValueChange = { topP = it }, onValueChangeFinished = { vm.updateGen(vm.gen.copy(topP = topP)) }, valueRange = 0.05f..1f)
            OutlinedTextField(
                value = maxText,
                onValueChange = { v ->
                    maxText = v.filter { it.isDigit() }.take(5)
                    val n = maxText.toIntOrNull()
                    if (n != null && n >= 16) vm.updateGen(vm.gen.copy(maxTokens = n.coerceAtMost(32768)))
                },
                singleLine = true,
                label = { Text(stringResource(R.string.max_tokens)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = system,
                onValueChange = { system = it; vm.updateGen(vm.gen.copy(system = it)) },
                label = { Text(stringResource(R.string.system_prompt)) },
                minLines = 2,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
            )
            if (vm.gen.local) {
                Text(stringResource(R.string.context_size), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in listOf(2048, 4096, 8192)) {
                        FilterChip(selected = vm.gen.localCtx == n, onClick = { vm.updateGen(vm.gen.copy(localCtx = n)) }, label = { Text(n.toString()) })
                    }
                }
            }
        }
    }
}

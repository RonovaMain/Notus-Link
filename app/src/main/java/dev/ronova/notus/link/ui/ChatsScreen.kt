package dev.ronova.notus.link.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ronova.notus.link.ConnState
import dev.ronova.notus.link.MainViewModel
import dev.ronova.notus.link.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsScreen(vm: MainViewModel, onOpenChat: () -> Unit, onServers: () -> Unit, onSettings: () -> Unit) {
    val p = LocalPalette.current
    val accent = LocalAccent.current
    var searching by rememberSaveable { mutableStateOf(false) }
    var deleteId by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = p.surface),
                title = {
                    if (searching) {
                        TextField(
                            value = vm.search,
                            onValueChange = { vm.setSearch(it) },
                            singleLine = true,
                            placeholder = { Text(stringResource(R.string.search_chats)) },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            NotusLogo(30.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.app_name), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        }
                    }
                },
                actions = {
                    if (searching) {
                        IconButton(onClick = { searching = false; vm.setSearch("") }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close))
                        }
                    } else {
                        IconButton(onClick = { searching = true }) {
                            Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.search_chats))
                        }
                        IconButton(onClick = onServers) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StatusDot(stateColor(vm.connState), 12.dp)
                            }
                        }
                        IconButton(onClick = onSettings) {
                            Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { vm.newChat(); onOpenChat() },
                containerColor = accent.accent,
                contentColor = accent.onAccent,
            ) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.new_chat))
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (vm.activeServer == null) {
                OnboardCard(onServers)
            } else {
                Row(
                    Modifier.fillMaxWidth().clickable { onServers() }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusDot(stateColor(vm.connState))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        (vm.activeServer?.name ?: "") + " · " + stateText(vm.connState),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (vm.chats.isEmpty()) {
                Text(
                    stringResource(if (vm.search.isBlank()) R.string.no_chats else R.string.no_results),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(vm.chats, key = { it.id }) { meta ->
                        Surface(
                            color = p.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, p.border),
                            modifier = Modifier.fillMaxWidth().clickable { vm.openChat(meta.id); onOpenChat() },
                        ) {
                            Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        meta.title.ifEmpty { stringResource(R.string.new_chat) },
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (meta.preview.isNotEmpty()) {
                                        Text(
                                            meta.preview,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        formatTime(meta.updated) + " · " + stringResource(R.string.messages_count, meta.count),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { deleteId = meta.id }) {
                                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete), tint = p.muted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val toDelete = deleteId
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteId = null },
            text = { Text(stringResource(R.string.delete_chat_q)) },
            confirmButton = { TextButton(onClick = { vm.deleteChat(toDelete); deleteId = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun OnboardCard(onServers: () -> Unit) {
    val p = LocalPalette.current
    Surface(
        color = p.surface2,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, p.border),
        modifier = Modifier.fillMaxWidth().padding(12.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.onboard_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.onboard_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onServers) { Text(stringResource(R.string.add_server)) }
        }
    }
}

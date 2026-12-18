package dev.ronova.notus.link.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ronova.notus.link.MainViewModel
import dev.ronova.notus.link.R

/** The side menu: sections of the app and the saved chats. */
@Composable
fun DrawerContent(vm: MainViewModel, onOpen: (String) -> Unit) {
    val p = LocalPalette.current
    var deleteId by remember { mutableStateOf<String?>(null) }
    val item = Modifier.padding(horizontal = 12.dp)

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            NotusLogo(32.dp)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.new_chat)) }, icon = { Icon(Icons.Filled.Edit, null) },
            selected = false, onClick = { vm.newChat(); onOpen("chat") }, modifier = item,
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.models)) }, icon = { Icon(painterResource(R.drawable.ic_chip), null) },
            selected = false, onClick = { onOpen("models") }, modifier = item,
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.servers)) }, icon = { Icon(painterResource(R.drawable.ic_computer), null) },
            badge = { StatusDot(stateColor(vm.connState)) },
            selected = false, onClick = { onOpen("servers") }, modifier = item,
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.settings)) }, icon = { Icon(Icons.Filled.Settings, null) },
            selected = false, onClick = { onOpen("settings") }, modifier = item,
        )
        HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = p.border)
        OutlinedTextField(
            value = vm.search,
            onValueChange = { vm.setSearch(it) },
            singleLine = true,
            placeholder = { Text(stringResource(R.string.search_chats)) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        )
        if (vm.chats.isEmpty()) {
            Text(
                stringResource(if (vm.search.isBlank()) R.string.no_chats else R.string.no_results),
                style = MaterialTheme.typography.bodyMedium, color = p.muted, modifier = Modifier.padding(20.dp),
            )
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(vm.chats, key = { it.id }) { meta ->
                Surface(
                    color = if (vm.currentChat?.id == meta.id) p.userBubble else Color.Transparent,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.animateItem().fillMaxWidth().clickable { vm.openChat(meta.id); onOpen("chat") },
                ) {
                    Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text(meta.title.ifEmpty { stringResource(R.string.new_chat) }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(formatTime(meta.updated), style = MaterialTheme.typography.labelSmall, color = p.muted)
                        }
                        IconButton(onClick = { deleteId = meta.id }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete), tint = p.muted, modifier = Modifier.size(18.dp))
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

package dev.ronova.notus.link.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ronova.notus.link.ConnState
import dev.ronova.notus.link.MainViewModel
import dev.ronova.notus.link.R
import dev.ronova.notus.link.data.Attachment
import dev.ronova.notus.link.data.Message
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: MainViewModel, onBack: () -> Unit, onServers: () -> Unit) {
    val chat = vm.currentChat
    if (chat == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val context = LocalContext.current
    val p = LocalPalette.current
    val accent = LocalAccent.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var input by rememberSaveable { mutableStateOf("") }
    val pending = remember { mutableStateListOf<Attachment>() }
    var showModel by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val imageSide = vm.info?.imageSide ?: 768
    val shareVia = stringResource(R.string.share_via)
    val tooBig = stringResource(R.string.file_too_big)
    val notText = stringResource(R.string.file_not_text)

    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        scope.launch {
            for (uri in uris) {
                when (val r = withContext(Dispatchers.IO) { readAttachment(context, uri, imageSide) }) {
                    is AttachResult.Ok -> pending.add(r.att)
                    AttachResult.TooBig -> toast(context, tooBig)
                    AttachResult.NotText -> toast(context, notText)
                }
            }
        }
    }

    val streamingMsg = if (vm.generating && vm.streamingChatId == chat.id) vm.streaming else null
    val total = chat.messages.size + (if (streamingMsg != null) 1 else 0)

    // keep the newest text in view while it streams, unless the user scrolled up to read
    var stick by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        launch { listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) stick = false } }
        snapshotFlow { listState.canScrollForward }.collect { if (!it) stick = true }
    }
    LaunchedEffect(total, streamingMsg?.content?.length, streamingMsg?.reasoning?.length) {
        if (stick && total > 0) {
            listState.scrollToItem(total - 1)
            listState.scrollBy(1_000_000f)
        }
    }

    val lock = if (vm.activeServer?.encrypted == true) "🔒 " else "⚠ "
    val modelLabel = lock + vm.gen.model.ifEmpty { stringResource(R.string.no_model) }
    val loadedName = vm.info?.loaded
    val loadedWord = stringResource(R.string.model_loaded)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = p.surface),
                title = {
                    Text(chat.title.ifEmpty { stringResource(R.string.new_chat) }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
                },
                actions = {
                    Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = { menu = false; renaming = true })
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.share_chat)) },
                            onClick = {
                                menu = false
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, vm.exportText(chat))
                                }
                                context.startActivity(Intent.createChooser(send, shareVia))
                            },
                        )
                        DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, onClick = { menu = false; confirmDelete = true })
                    }
                    }
                },
            )
        },
        bottomBar = {
            Surface(color = p.surface, border = BorderStroke(0.5.dp, p.border)) {
                Column(Modifier.navigationBarsPadding().imePadding()) {
                    if (pending.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pending.forEachIndexed { i, a ->
                                AssistChip(onClick = { pending.removeAt(i) }, label = { Text((if (a.isImage) "🖼 " else "📄 ") + a.name + "  ✕", maxLines = 1) })
                            }
                        }
                    }
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.Bottom) {
                        IconButton(onClick = { picker.launch("*/*") }) { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.attach)) }
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text(stringResource(R.string.message_hint)) },
                            maxLines = 6,
                            shape = RoundedCornerShape(22.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        val canSend = vm.generating || input.isNotBlank() || pending.isNotEmpty()
                        Box(
                            Modifier
                                .size(46.dp)
                                .alpha(if (canSend) 1f else 0.4f)
                                .clip(CircleShape)
                                .background(accentBrush())
                                .clickable(enabled = canSend) {
                                    if (vm.generating) {
                                        vm.stop()
                                    } else {
                                        if (Build.VERSION.SDK_INT >= 33 && vm.asksForNotifications) {
                                            vm.notificationsAsked()                 // once: "tell me when the answer is ready"
                                            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                        vm.send(input, pending.toList())
                                        input = ""
                                        pending.clear()
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (vm.generating) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.stop), tint = accent.onAccent)
                            } else {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.send), tint = accent.onAccent)
                            }
                        }
                    }
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxWidth()) {
            // model strip
            Row(
                Modifier.fillMaxWidth().background(p.surface2).clickable { showModel = true }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(stateColor(vm.connState))
                Spacer(Modifier.width(8.dp))
                Text(
                    modelLabel + (if (loadedName != null && loadedName == vm.gen.model) " · $loadedWord" else ""),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text("▾", color = p.muted)
            }
            // connection banner
            val bannerText = when (vm.connState) {
                ConnState.OFFLINE -> stringResource(R.string.offline_banner)
                ConnState.AUTH -> stringResource(R.string.auth_banner)
                ConnState.NONE -> stringResource(R.string.no_server_banner)
                ConnState.CERT -> stringResource(R.string.cert_banner)
                else -> ""
            }
            if (bannerText.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f)).padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(bannerText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    if (vm.connState == ConnState.OFFLINE) {
                        TextButton(onClick = { vm.refreshConnection() }) { Text(stringResource(R.string.retry)) }
                    } else {
                        TextButton(onClick = onServers) { Text(stringResource(R.string.servers)) }
                    }
                }
            }
            if (vm.reconnecting) {
                Text(
                    stringResource(R.string.reconnecting),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().background(p.surface2).padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(chat.messages, key = { _, m -> m.id }) { idx, m ->
                    MessageBubble(
                        m = m,
                        live = false,
                        showRegenerate = idx == chat.messages.lastIndex && m.role == "assistant" && !vm.generating,
                        onRegenerate = { vm.regenerate() },
                    )
                }
                if (streamingMsg != null) {
                    item(key = "streaming") {
                        MessageBubble(m = streamingMsg, live = true, showRegenerate = false, onRegenerate = {})
                    }
                }
            }
        }
    }

    if (showModel) ModelDialog(vm) { showModel = false }

    if (renaming) {
        var title by remember { mutableStateOf(chat.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.rename)) },
            text = {
                OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true, label = { Text(stringResource(R.string.chat_title_hint)) })
            },
            confirmButton = { TextButton(onClick = { vm.renameChat(chat.id, title); renaming = false }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(stringResource(R.string.delete_chat_q)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteChat(chat.id); onBack() }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MessageBubble(m: Message, live: Boolean, showRegenerate: Boolean, onRegenerate: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val copiedText = stringResource(R.string.copied)

    if (m.role == "user") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Surface(color = p.userBubble, shape = RoundedCornerShape(16.dp), modifier = Modifier.widthIn(max = 320.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (a in m.attachments) AttachmentView(a)
                    if (m.content.isNotEmpty()) SelectionContainer { Text(m.content, style = MaterialTheme.typography.bodyLarge) }
                }
            }
        }
        return
    }

    Surface(color = p.surface, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, p.border), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (m.reasoning.isNotEmpty()) {
                var open by remember { mutableStateOf(false) }
                Column {
                    Text(
                        (if (open) "▾ " else "▸ ") + stringResource(R.string.thinking),
                        style = MaterialTheme.typography.labelLarge,
                        color = p.muted,
                        modifier = Modifier.clickable { open = !open },
                    )
                    if (open) Text(m.reasoning, style = MaterialTheme.typography.bodySmall, color = p.muted, modifier = Modifier.padding(top = 4.dp))
                }
            }
            if (m.content.isEmpty() && m.reasoning.isEmpty() && live) {
                Text(stringResource(R.string.loading_wait), style = MaterialTheme.typography.bodyMedium, color = p.muted)
            } else if (m.content.isNotEmpty()) {
                SelectionContainer { Markdown(m.content) }
            }
            if (m.error.isNotEmpty()) {
                Text(m.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            if (!live) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(m.stats, style = MaterialTheme.typography.labelSmall, color = p.muted, modifier = Modifier.weight(1f))
                    if (m.content.isNotEmpty()) {
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(m.content))
                            toast(context, copiedText)
                        }) { Text(stringResource(R.string.copy)) }
                    }
                    if (showRegenerate) {
                        TextButton(onClick = onRegenerate) { Text(stringResource(if (m.error.isNotEmpty()) R.string.retry else R.string.regenerate)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentView(a: Attachment) {
    if (a.isImage) {
        val bmp by produceState<Bitmap?>(null, a.data) {
            value = withContext(Dispatchers.Default) {
                try {
                    val bytes = Base64.decode(a.data.substringAfter(','), Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = 2 })
                } catch (e: Exception) {
                    null
                }
            }
        }
        val b = bmp
        if (b != null) {
            Image(
                bitmap = b.asImageBitmap(),
                contentDescription = a.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.widthIn(max = 240.dp).height(160.dp).clip(RoundedCornerShape(10.dp)),
            )
        }
    } else {
        Text("📄 " + a.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Model, assistant and generation settings (the same set as the web chat of Notus). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val g = vm.gen
    val info = vm.info
    var temp by remember { mutableStateOf(g.temperature) }
    var topP by remember { mutableStateOf(g.topP) }
    var maxText by remember { mutableStateOf(g.maxTokens.toString()) }
    var system by remember { mutableStateOf(g.system) }

    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = p.surface, border = BorderStroke(1.dp, p.border)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.model), style = MaterialTheme.typography.titleMedium)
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
                        Row(Modifier.fillMaxWidth().clickable { vm.updateGen(vm.gen.copy(model = m.name)) }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = vm.gen.model == m.name, onClick = { vm.updateGen(vm.gen.copy(model = m.name)) })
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
                                TextButton(enabled = !vm.loadingModel, onClick = { vm.loadModel(m.name) }) { Text(stringResource(R.string.load_model)) }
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
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.close)) }
            }
        }
    }
}

package dev.ronova.notus.link.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.ronova.notus.link.ConnState
import dev.ronova.notus.link.MainViewModel
import dev.ronova.notus.link.R
import dev.ronova.notus.link.data.Attachment
import dev.ronova.notus.link.data.Message
import dev.ronova.notus.link.local.VoiceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun modelTitle(file: String): String = file.removeSuffix(".gguf")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: MainViewModel, onMenu: () -> Unit, onModels: () -> Unit, onServers: () -> Unit) {
    val chat = vm.currentChat ?: return
    val context = LocalContext.current
    val p = LocalPalette.current
    val listState = rememberLazyListState()
    var showModel by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val shareVia = stringResource(R.string.share_via)

    // Only "is there a streaming answer" is read here. The text itself is read inside the list item, so a new
    // piece of the answer redraws that one bubble and not the whole screen.
    val hasStreaming by remember(chat.id) { derivedStateOf { vm.generating && vm.streamingChatId == chat.id && vm.streaming != null } }
    val total = chat.messages.size + (if (hasStreaming) 1 else 0)
    val latestChat by rememberUpdatedState(chat)

    // keep the newest text in view while it streams, unless the user scrolled up to read
    var stick by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        launch { listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) stick = false } }
        snapshotFlow { listState.canScrollForward }.collect { if (!it) stick = true }
    }
    LaunchedEffect(chat.id, listState) {
        var lastCount = -1
        snapshotFlow {
            val s = if (vm.generating && vm.streamingChatId == latestChat.id) vm.streaming else null
            val count = latestChat.messages.size + (if (s != null) 1 else 0)
            Triple(count, s?.content?.length ?: 0, s?.reasoning?.length ?: 0)
        }.collect { (count, _, _) ->
            if (!stick || count == 0) return@collect
            // jump to the item only when a new one appeared; while the text grows just follow its end.
            // (Doing both on every piece made the list jump up and down: that was the flicker.)
            if (count != lastCount) {
                lastCount = count
                listState.scrollToItem(count - 1)
            }
            listState.scrollBy(1_000_000f)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Text(
                        chat.title.ifEmpty { stringResource(R.string.new_chat) },
                        style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onMenu) { Icon(Icons.Filled.Menu, contentDescription = stringResource(R.string.menu)) }
                },
                actions = {
                    IconButton(onClick = { vm.newChat() }) { Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.new_chat)) }
                    if (chat.messages.isNotEmpty()) {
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
                    }
                },
            )
        },
        bottomBar = { Composer(vm, onPickModel = { showModel = true }, onModels = onModels) },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            val bannerText = if (vm.gen.local || total == 0) "" else when (vm.connState) {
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
            if (total == 0) {
                EmptyChat(vm, onModels, onServers, Modifier.weight(1f))
            } else {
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
                    if (hasStreaming) {
                        item(key = "streaming") {
                            val live = vm.streaming
                            if (live != null) MessageBubble(m = live, live = true, showRegenerate = false, onRegenerate = {})
                        }
                    }
                }
            }
        }
    }

    if (showModel) {
        ModelSheet(vm, onDismiss = { showModel = false }, onModels = { showModel = false; onModels() }, onServers = { showModel = false; onServers() })
    }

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
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteChat(chat.id) }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun EmptyChat(vm: MainViewModel, onModels: () -> Unit, onServers: () -> Unit, modifier: Modifier) {
    val nothingYet = vm.local.models.isEmpty() && vm.activeServer == null
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        NotusLogo(84.dp)
        Text(stringResource(if (nothingYet) R.string.start_title else R.string.empty_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            stringResource(if (nothingYet) R.string.start_text else R.string.empty_text),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        if (nothingYet) {
            Button(onClick = onModels, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.get_model)) }
            OutlinedButton(onClick = onServers, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.connect_pc)) }
        }
    }
}

/** The bottom panel: text on top, then attach, model, microphone and send. */
@Composable
private fun Composer(vm: MainViewModel, onPickModel: () -> Unit, onModels: () -> Unit) {
    val chat = vm.currentChat ?: return
    val context = LocalContext.current
    val p = LocalPalette.current
    val accent = LocalAccent.current
    val scope = rememberCoroutineScope()
    val pending = remember(chat.id) { mutableStateListOf<Attachment>() }
    var needSpeech by remember { mutableStateOf(false) }
    val voice = vm.local.dictation
    val imageSide = vm.info?.imageSide ?: 768
    val tooBig = stringResource(R.string.file_too_big)
    val notText = stringResource(R.string.file_not_text)
    val noImages = stringResource(R.string.local_no_images)
    val micDenied = stringResource(R.string.mic_needed)

    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.startDictation { toast(context, it) } else toast(context, micDenied)
    }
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

    Surface(color = p.surface2, shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)) {
        Column(Modifier.navigationBarsPadding().imePadding().animateContentSize()) {
            if (pending.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    pending.forEachIndexed { i, a ->
                        AssistChip(onClick = { pending.removeAt(i) }, label = { Text((if (a.isImage) "🖼 " else "📄 ") + a.name + "  ✕", maxLines = 1) })
                    }
                }
            }
            TextField(
                value = vm.draft,
                onValueChange = { vm.draft = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                placeholder = { Text(stringResource(if (voice.state == VoiceState.RECORDING) R.string.speak_now else R.string.message_hint)) },
                maxLines = 8,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            AnimatedContent(targetState = voice.state, label = "voice") { state ->
                Row(
                    Modifier.fillMaxWidth().padding(start = 8.dp, end = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (state) {
                        VoiceState.RECORDING -> {
                            Spacer(Modifier.width(8.dp))
                            LevelBars(voice.level)
                            Spacer(Modifier.width(12.dp))
                            Text("%d:%02d".format(voice.seconds / 60, voice.seconds % 60), modifier = Modifier.weight(1f))
                            TextButton(onClick = { voice.cancel() }) { Text(stringResource(R.string.cancel)) }
                            Button(onClick = { voice.stop() }) { Text(stringResource(R.string.done)) }
                        }
                        VoiceState.FINISHING -> {
                            Spacer(Modifier.width(8.dp))
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(R.string.recognising), modifier = Modifier.weight(1f))
                            TextButton(onClick = { voice.cancel() }) { Text(stringResource(R.string.cancel)) }
                        }
                        VoiceState.IDLE -> {
                            IconButton(onClick = { picker.launch("*/*") }) { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.attach)) }
                            Box(Modifier.weight(1f)) { ModelChip(vm, onPickModel) }
                            IconButton(onClick = {
                                if (vm.local.speechModels.isEmpty()) {
                                    needSpeech = true
                                } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                    vm.startDictation { toast(context, it) }
                                } else {
                                    microphone.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }) { Icon(painterResource(R.drawable.ic_mic), contentDescription = stringResource(R.string.dictate)) }
                            Spacer(Modifier.width(4.dp))
                            val canSend = vm.generating || vm.draft.text.isNotBlank() || pending.isNotEmpty()
                            val fade by animateFloatAsState(if (canSend) 1f else 0.4f, label = "send")
                            Box(
                                Modifier
                                    .size(46.dp)
                                    .alpha(fade)
                                    .clip(CircleShape)
                                    .background(accentBrush())
                                    .clickable(enabled = canSend) {
                                        if (vm.generating) {
                                            vm.stop()
                                        } else if (vm.gen.local && pending.any { it.isImage }) {
                                            toast(context, noImages)
                                        } else {
                                            if (Build.VERSION.SDK_INT >= 33 && vm.asksForNotifications) {
                                                vm.notificationsAsked()                 // once: "tell me when the answer is ready"
                                                notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                            vm.send(vm.draft.text, pending.toList())
                                            vm.draft = androidx.compose.ui.text.input.TextFieldValue("")
                                            pending.clear()
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (vm.generating) {
                                    Icon(painterResource(R.drawable.ic_stop), contentDescription = stringResource(R.string.stop), tint = accent.onAccent)
                                } else {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.send), tint = accent.onAccent)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (needSpeech) {
        AlertDialog(
            onDismissRequest = { needSpeech = false },
            title = { Text(stringResource(R.string.speech_needed_title)) },
            text = { Text(stringResource(R.string.speech_needed_text)) },
            confirmButton = { TextButton(onClick = { needSpeech = false; onModels() }) { Text(stringResource(R.string.open_models)) } },
            dismissButton = { TextButton(onClick = { needSpeech = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun LevelBars(level: Float) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(28.dp)) {
        for (weight in listOf(0.5f, 0.8f, 1f, 0.7f, 0.45f)) {
            val h by animateDpAsState((5f + 23f * level * weight).dp, label = "bar")
            Box(Modifier.width(4.dp).height(h).clip(CircleShape).background(LocalAccent.current.accent))
        }
    }
}

@Composable
private fun ModelChip(vm: MainViewModel, onClick: () -> Unit) {
    val g = vm.gen
    val name = if (g.local) modelTitle(g.localModel) else g.model
    Row(
        Modifier.clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            painterResource(if (g.local) R.drawable.ic_chip else R.drawable.ic_computer),
            contentDescription = stringResource(if (g.local) R.string.on_phone else R.string.on_pc),
            tint = if (g.local) LocalAccent.current.accent else stateColor(vm.connState),
            modifier = Modifier.size(18.dp),
        )
        Text(
            name.ifEmpty { stringResource(R.string.choose_model) },
            style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MessageBubble(m: Message, live: Boolean, showRegenerate: Boolean, onRegenerate: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val copiedText = stringResource(R.string.copied)

    if (m.role == "user") {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Surface(color = p.userBubble, shape = RoundedCornerShape(16.dp), modifier = Modifier.widthIn(max = 320.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (a in m.attachments) AttachmentView(a)
                    if (m.content.isNotEmpty()) SelectionContainer { Text(m.content, style = MaterialTheme.typography.bodyLarge) }
                }
            }
        }
        return
    }

    Surface(color = p.surface, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, p.border), modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (m.reasoning.isNotEmpty()) {
                var open by remember { mutableStateOf(false) }
                Column(Modifier.animateContentSize()) {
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

package dev.ronova.notus.link

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.ronova.notus.link.ui.ChatScreen
import dev.ronova.notus.link.ui.ChatsScreen
import dev.ronova.notus.link.ui.NotusLinkTheme
import dev.ronova.notus.link.ui.ServersScreen
import dev.ronova.notus.link.ui.SettingsScreen
import dev.ronova.notus.link.ui.TrustDialog
import dev.ronova.notus.link.ui.toast
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { LinkApp(vm) }
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        vm.appVisible = true
    }

    override fun onStop() {
        vm.appVisible = false
        super.onStop()
    }

    /** A tapped notuslink:// link (QR code, message, browser) or a tapped "answer ready" notification. */
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val data = intent.data
        if (data != null && data.scheme == "notuslink") {
            if (!vm.handleLink(data.toString())) vm.linkError = getString(R.string.link_invalid)
        }
        val chatId = intent.getStringExtra(Notifier.EXTRA_CHAT)
        if (chatId != null) vm.openChatRequest = chatId
    }
}

@Composable
fun LinkApp(vm: MainViewModel = viewModel()) {
    NotusLinkTheme(vm.themeKey, vm.accentKey) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            var screen by rememberSaveable { mutableStateOf("chats") }
            var returnTo by rememberSaveable { mutableStateOf("chats") }
            val context = androidx.compose.ui.platform.LocalContext.current

            // a tapped "answer ready" notification opens that chat
            LaunchedEffect(vm.openChatRequest) {
                val id = vm.openChatRequest
                if (id != null) {
                    vm.openChat(id)
                    screen = if (vm.currentChat != null) "chat" else "chats"
                    vm.openChatRequest = null
                }
            }
            // problems with a notuslink:// link
            LaunchedEffect(vm.linkError) {
                val e = vm.linkError
                if (e != null) {
                    toast(context, e)
                    vm.linkError = null
                }
            }
            TrustDialog(vm)

            // check the server while the app is on screen
            val owner = LocalLifecycleOwner.current
            LaunchedEffect(owner) {
                owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    while (true) {
                        vm.refreshConnection()
                        delay(15_000)
                    }
                }
            }

            // the chat screen needs an open chat; after the app was restarted there is none
            LaunchedEffect(screen) {
                if (screen == "chat" && vm.currentChat == null) screen = "chats"
            }

            BackHandler(enabled = screen != "chats") {
                when (screen) {
                    "chat" -> {
                        vm.closeChat()
                        screen = "chats"
                    }
                    else -> screen = returnTo
                }
            }

            when (screen) {
                "chat" -> ChatScreen(
                    vm = vm,
                    onBack = {
                        vm.closeChat()
                        screen = "chats"
                    },
                    onServers = {
                        returnTo = "chat"
                        screen = "servers"
                    },
                )
                "servers" -> ServersScreen(vm) { screen = returnTo }
                "settings" -> SettingsScreen(vm) { screen = returnTo }
                else -> ChatsScreen(
                    vm = vm,
                    onOpenChat = { screen = "chat" },
                    onServers = {
                        returnTo = "chats"
                        screen = "servers"
                    },
                    onSettings = {
                        returnTo = "chats"
                        screen = "settings"
                    },
                )
            }
        }
    }
}

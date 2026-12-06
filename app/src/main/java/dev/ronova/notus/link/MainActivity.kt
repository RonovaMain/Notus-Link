package dev.ronova.notus.link

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { LinkApp() }
    }
}

@Composable
fun LinkApp(vm: MainViewModel = viewModel()) {
    NotusLinkTheme(vm.themeKey, vm.accentKey) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            var screen by rememberSaveable { mutableStateOf("chats") }
            var returnTo by rememberSaveable { mutableStateOf("chats") }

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

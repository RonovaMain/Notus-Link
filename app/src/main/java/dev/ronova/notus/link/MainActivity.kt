package dev.ronova.notus.link

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalFocusManager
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
import dev.ronova.notus.link.ui.DrawerContent
import dev.ronova.notus.link.ui.ModelsScreen
import dev.ronova.notus.link.ui.NotusLinkTheme
import dev.ronova.notus.link.ui.ServersScreen
import dev.ronova.notus.link.ui.SettingsScreen
import dev.ronova.notus.link.ui.TrustDialog
import dev.ronova.notus.link.ui.toast
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
        vm.local.dictation.stop()             // never keep the microphone open in the background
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
            var screen by rememberSaveable { mutableStateOf("chat") }
            val drawer = rememberDrawerState(DrawerValue.Closed)
            val scope = rememberCoroutineScope()
            val focus = LocalFocusManager.current
            fun open(target: String) {
                focus.clearFocus()
                screen = target
                scope.launch { drawer.close() }
            }
            val context = androidx.compose.ui.platform.LocalContext.current

            // a tapped "answer ready" notification opens that chat
            LaunchedEffect(vm.openChatRequest) {
                val id = vm.openChatRequest
                if (id != null) {
                    vm.openChat(id)
                    open("chat")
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

            // the start screen is a chat: a fresh one if nothing is open
            LaunchedEffect(vm.currentChat == null) {
                if (vm.currentChat == null) vm.newChat()
            }

            ModalNavigationDrawer(
                drawerState = drawer,
                gesturesEnabled = screen == "chat",
                drawerContent = {
                    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surface) {
                        DrawerContent(vm, onOpen = ::open)
                    }
                },
            ) {
                AnimatedContent(
                    targetState = screen,
                    label = "screens",
                    transitionSpec = {
                        val forward = targetState != "chat"
                        val enter = slideInHorizontally(tween(320)) { if (forward) it else -it / 4 } + fadeIn(tween(320))
                        val exit = slideOutHorizontally(tween(320)) { if (forward) -it / 4 else it } + fadeOut(tween(260))
                        (enter togetherWith exit).apply { targetContentZIndex = if (forward) 1f else 0f }
                    },
                ) { current ->
                    when (current) {
                        "models" -> ModelsScreen(vm) { screen = "chat" }
                        "servers" -> ServersScreen(vm) { screen = "chat" }
                        "settings" -> SettingsScreen(vm) { screen = "chat" }
                        else -> ChatScreen(
                            vm = vm,
                            onMenu = {
                                focus.clearFocus()
                                scope.launch { drawer.open() }
                            },
                            onModels = { open("models") },
                            onServers = { open("servers") },
                        )
                    }
                }
            }

            BackHandler(enabled = screen != "chat") { screen = "chat" }
            BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
        }
    }
}

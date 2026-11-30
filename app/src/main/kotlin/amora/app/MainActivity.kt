package amora.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import amora.app.ui.AmoraTheme
import amora.app.ui.ChatScreen
import amora.app.ui.MemoriesScreen
import amora.app.ui.SettingsScreen
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf

private enum class Screen { CHAT, SETTINGS, MEMORIES }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val graph = (application as AmoraApp).graph
        setContent {
            AmoraTheme {
                var screen by rememberSaveable { mutableStateOf(Screen.CHAT) }
                BackHandler(enabled = screen != Screen.CHAT) {
                    screen = if (screen == Screen.MEMORIES) Screen.SETTINGS else Screen.CHAT
                }
                when (screen) {
                    Screen.CHAT -> ChatScreen(graph, onOpenSettings = { screen = Screen.SETTINGS })
                    Screen.SETTINGS -> SettingsScreen(graph, onBack = { screen = Screen.CHAT }, onOpenMemories = { screen = Screen.MEMORIES })
                    Screen.MEMORIES -> MemoriesScreen(graph.memories, onBack = { screen = Screen.SETTINGS })
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // No background listening or talking once the app leaves the screen (but keep going on rotation).
        if (!isChangingConfigurations) {
            val conversation = (application as AmoraApp).graph.conversation
            conversation.setHandsFree(false)
            conversation.interrupt()
        }
    }
}

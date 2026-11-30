package amora.app

import android.app.Application
import amora.app.security.ApiKey
import amora.app.security.KeyVault
import amora.app.voice.AndroidListener
import amora.app.voice.ElevenLabsSpeaker
import amora.app.voice.SpeakerRouter
import amora.app.voice.SystemSpeaker
import amora.core.ai.ClaudeBrain
import amora.core.chat.Conversation
import amora.core.store.ChatStore
import amora.core.store.MemoryStore
import amora.core.store.SettingsStore
import amora.core.voice.ElevenLabsClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/** Everything the app needs, created once per process. */
class AppGraph(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val keys = KeyVault(app)
    val settings = SettingsStore(File(app.filesDir, "settings.json"))
    val memories = MemoryStore(File(app.filesDir, "memories.json"))
    private val chat = ChatStore(File(app.filesDir, "chat.jsonl"))

    private val brain = ClaudeBrain(apiKey = { keys.get(ApiKey.ANTHROPIC) }, memories = memories)
    val eleven = ElevenLabsClient(apiKey = { keys.get(ApiKey.ELEVENLABS) })

    val systemSpeaker = SystemSpeaker(app, settings.settings)
    val elevenSpeaker = ElevenLabsSpeaker(app, eleven, settings.settings, systemSpeaker, scope)
    val speaker = SpeakerRouter(systemSpeaker, elevenSpeaker, keys, settings.settings)
    val listener = AndroidListener(app, settings.settings)

    val conversation = Conversation(
        scope = scope,
        chat = chat,
        memories = memories,
        settings = settings,
        brain = brain,
        speechOut = speaker,
        speechIn = listener,
    )
}

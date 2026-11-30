package amora.app.voice

import amora.app.security.ApiKey
import amora.app.security.KeyVault
import amora.core.chat.SpeechOutput
import amora.core.model.Settings
import kotlinx.coroutines.flow.StateFlow

/** Uses the ElevenLabs voice when its key and a voice are set, otherwise the phone's voice. */
class SpeakerRouter(
    private val system: SystemSpeaker,
    private val eleven: ElevenLabsSpeaker,
    private val keys: KeyVault,
    private val settings: StateFlow<Settings>,
) : SpeechOutput {

    fun usesNaturalVoice(): Boolean = keys.has(ApiKey.ELEVENLABS) && settings.value.elevenVoiceId.isNotBlank()

    override fun canSpeak(): Boolean = usesNaturalVoice() || system.supports(settings.value.voiceLanguage)

    override fun speak(sentence: String) {
        if (usesNaturalVoice()) eleven.speak(sentence) else system.speak(sentence)
    }

    override suspend fun awaitIdle() {
        eleven.awaitIdle()
        system.awaitIdle()
    }

    override fun stop() {
        eleven.stop()
        system.stop()
    }
}

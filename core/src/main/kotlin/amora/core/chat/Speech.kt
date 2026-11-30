package amora.core.chat

import kotlinx.coroutines.flow.StateFlow

/** Her voice. Sentences are queued and spoken in order. */
interface SpeechOutput {
    /** False when no voice can speak the chosen language (e.g. no Armenian voice and no ElevenLabs key). */
    fun canSpeak(): Boolean
    fun speak(sentence: String)
    /** Suspends until everything queued has been spoken (or [stop] was called). */
    suspend fun awaitIdle()
    fun stop()
}

sealed interface Heard {
    data class Text(val text: String) : Heard
    /** The owner said nothing (silence / no match). */
    data object Nothing : Heard
    data class Error(val message: String) : Heard
}

/** The owner's voice: one utterance per [listen] call. */
interface SpeechInput {
    /** Live transcript while listening. */
    val partial: StateFlow<String>
    /** Loudness 0..1 while listening, for the avatar's glow. */
    val level: StateFlow<Float>
    suspend fun listen(): Heard
    fun cancel()
}

enum class Phase { IDLE, LISTENING, THINKING, SPEAKING }

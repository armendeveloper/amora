package amora.app.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import amora.core.model.Settings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/** The phone's built-in text-to-speech voice. */
class SystemSpeaker(context: Context, private val settings: StateFlow<Settings>) {

    private val _ready = MutableStateFlow(false)
    /** True once the TTS engine has started. */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val ids = AtomicLong()
    private var pending = 0
    private var idle = CompletableDeferred(Unit)
    private var applied: Triple<String, String?, Pair<Float, Float>>? = null

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        _ready.value = status == TextToSpeech.SUCCESS
    }.apply {
        setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = finishOne()
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finishOne()
            override fun onError(utteranceId: String?, errorCode: Int) = finishOne()
            override fun onStop(utteranceId: String?, interrupted: Boolean) = finishOne()
        })
    }

    /** Whether a voice for [languageTag] is installed (or downloadable) on this phone. */
    fun supports(languageTag: String): Boolean {
        if (!_ready.value) return false
        return runCatching { tts.isLanguageAvailable(Locale.forLanguageTag(languageTag)) >= TextToSpeech.LANG_AVAILABLE }
            .getOrDefault(false)
    }

    /** Installed voices for the language, best first. */
    fun voices(languageTag: String): List<Voice> {
        if (!_ready.value) return emptyList()
        val language = Locale.forLanguageTag(languageTag).language
        return runCatching { tts.voices.orEmpty() }.getOrDefault(emptySet())
            .filter { it.locale.language == language }
            .sortedWith(compareByDescending<Voice> { looksFemale(it) }.thenBy { it.isNetworkConnectionRequired }.thenByDescending { it.quality })
    }

    @Synchronized
    fun speak(text: String, s: Settings = settings.value) {
        if (!_ready.value) return
        apply(s)
        if (pending == 0) idle = CompletableDeferred()
        pending++
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, "amora-${ids.incrementAndGet()}")
    }

    suspend fun awaitIdle() {
        val waitFor = synchronized(this) { idle }
        waitFor.await()
    }

    @Synchronized
    fun stop() {
        tts.stop()
        pending = 0
        idle.complete(Unit)
    }

    @Synchronized
    private fun finishOne() {
        if (pending > 0) pending--
        if (pending == 0) idle.complete(Unit)
    }

    private fun apply(s: Settings) {
        val key = Triple(s.voiceLanguage, s.systemVoiceName, s.pitch to s.speechRate)
        if (key == applied) return
        val locale = Locale.forLanguageTag(s.voiceLanguage)
        tts.language = locale
        val voice = voices(s.voiceLanguage).let { list -> list.firstOrNull { it.name == s.systemVoiceName } ?: list.firstOrNull() }
        if (voice != null) tts.voice = voice
        tts.setPitch(s.pitch)
        tts.setSpeechRate(s.speechRate)
        applied = key
    }

    private fun looksFemale(v: Voice): Boolean {
        val n = v.name.lowercase()
        // Samsung voices are named like "en-US-SMTf00" (f = female); others sometimes say "female".
        return "female" in n || Regex("smtf\\d").containsMatchIn(n)
    }
}

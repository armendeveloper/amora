package amora.app.voice

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import amora.core.chat.Heard
import amora.core.chat.SpeechInput
import amora.core.model.Settings
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Listens with the phone's speech recognizer. Prefers Google's recognition service, because
 * Samsung's own recognizer may not understand Armenian.
 */
class AndroidListener(private val context: Context, private val settings: StateFlow<Settings>) : SpeechInput {

    private val _partial = MutableStateFlow("")
    override val partial: StateFlow<String> = _partial.asStateFlow()
    private val _level = MutableStateFlow(0f)
    override val level: StateFlow<Float> = _level.asStateFlow()

    private var recognizer: SpeechRecognizer? = null
    private var waiting: CancellableContinuation<Heard>? = null

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context) || googleService() != null

    override suspend fun listen(): Heard = withContext(Dispatchers.Main) {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return@withContext Heard.Error("I need microphone permission to hear you 🎙️")
        }
        if (!isAvailable()) {
            return@withContext Heard.Error("This phone has no speech recognition service. Install or enable the Google app.")
        }
        suspendCancellableCoroutine<Heard> { cont ->
            release()
            _partial.value = ""
            waiting = cont
            val r = googleService()?.let { SpeechRecognizer.createSpeechRecognizer(context, it) }
                ?: SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = r
            r.setRecognitionListener(Listener())
            r.startListening(intent())
            cont.invokeOnCancellation {
                android.os.Handler(context.mainLooper).post { release() }
            }
        }
    }

    override fun cancel() {
        android.os.Handler(context.mainLooper).post { finish(Heard.Nothing) }
    }

    private fun intent(): Intent {
        val tag = settings.value.voiceLanguage
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        }
    }

    private fun googleService(): ComponentName? {
        val services = context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
        return services.firstOrNull { it.serviceInfo.packageName == GOOGLE_APP }
            ?.let { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
    }

    private fun finish(result: Heard) {
        val cont = waiting
        waiting = null
        release()
        _level.value = 0f
        if (cont != null && cont.isActive) cont.resume(result)
    }

    private fun release() {
        recognizer?.let {
            runCatching { it.cancel() }
            runCatching { it.destroy() }
        }
        recognizer = null
    }

    private fun Bundle.firstResult(): String? =
        getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    private inner class Listener : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) {
            _level.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        }
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() {
            _level.value = 0f
        }
        override fun onPartialResults(partialResults: Bundle?) {
            partialResults?.firstResult()?.let { _partial.value = it }
        }
        override fun onResults(results: Bundle?) {
            val text = results?.firstResult() ?: _partial.value.takeIf { it.isNotBlank() }
            _partial.value = ""
            finish(if (text != null) Heard.Text(text) else Heard.Nothing)
        }
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
        override fun onError(error: Int) {
            _partial.value = ""
            finish(errorResult(error))
        }
    }

    private fun errorResult(error: Int): Heard {
        val language = Locale.forLanguageTag(settings.value.voiceLanguage).getDisplayLanguage(Locale.ENGLISH)
        return when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_CLIENT -> Heard.Nothing
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> Heard.Error("I need microphone permission to hear you 🎙️")
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                Heard.Error("Speech recognition needs the internet right now 📶")
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> Heard.Error("The microphone is busy. Try again in a moment.")
            ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE ->
                Heard.Error("Speech recognition on this phone doesn't support $language. Make sure the Google app is installed and updated.")
            else -> Heard.Error("I couldn't hear you (error $error). Try again?")
        }
    }

    private companion object {
        const val GOOGLE_APP = "com.google.android.googlequicksearchbox"
        // SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED / ERROR_LANGUAGE_UNAVAILABLE (API 31).
        const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        const val ERROR_LANGUAGE_UNAVAILABLE = 13
    }
}

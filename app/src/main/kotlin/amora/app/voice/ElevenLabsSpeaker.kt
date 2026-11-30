package amora.app.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import amora.core.model.Settings
import amora.core.voice.ElevenLabsClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import amora.core.voice.ElevenLabsException
import amora.core.voice.elevenProblemText
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume

/**
 * Speaks sentences with the ElevenLabs natural voice. Each sentence is synthesized as soon as
 * it arrives (so the next one is ready while the current one plays) and played in order.
 * If ElevenLabs fails, that sentence falls back to the phone's own voice when it can speak
 * the language.
 */
class ElevenLabsSpeaker(
    context: Context,
    private val client: ElevenLabsClient,
    private val settings: StateFlow<Settings>,
    private val fallback: SystemSpeaker,
    private val scope: CoroutineScope,
) {
    private class Item(val text: String, val audio: Deferred<ByteArray?>)

    private val cacheDir = File(context.cacheDir, "voice").apply { mkdirs() }
    private var queue = Channel<Item>(Channel.UNLIMITED)
    private var player: Job? = null
    private var current: MediaPlayer? = null
    private var pending = 0
    private var idle = CompletableDeferred(Unit)
    private var fileIndex = 0
    private val limiter = Semaphore(2)

    private val _problem = MutableStateFlow<String?>(null)
    /** The last ElevenLabs error, for Settings / the chat notice. */
    val problem: StateFlow<String?> = _problem.asStateFlow()

    @Synchronized
    fun speak(text: String) {
        val s = settings.value
        val audio = scope.async(Dispatchers.IO) {
            try {
                // At most 2 requests at once: ElevenLabs plans limit concurrent requests.
                limiter.withPermit { client.synthesize(text, s.elevenVoiceId, s.elevenModel, s.voiceLanguage) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ElevenLabsException) {
                report(e.code)
                null
            } catch (e: Exception) {
                report(0)
                null
            }
        }
        if (pending == 0) idle = CompletableDeferred()
        pending++
        queue.trySend(Item(text, audio))
        if (player?.isActive != true) player = scope.launch { playLoop(queue) }
    }

    suspend fun awaitIdle() {
        val waitFor = synchronized(this) { idle }
        waitFor.await()
        fallback.awaitIdle()
    }

    @Synchronized
    fun stop() {
        val old = queue
        queue = Channel(Channel.UNLIMITED)
        old.close()
        while (true) old.tryReceive().getOrNull()?.audio?.cancel() ?: break
        player?.cancel()
        player = null
        current?.let { runCatching { it.stop() }; it.release() }
        current = null
        pending = 0
        idle.complete(Unit)
        fallback.stop()
    }

    fun dismissProblem() {
        _problem.value = null
    }

    private fun report(code: Int) {
        _problem.value = elevenProblemText(code, phoneVoiceCanSpeak = fallback.supports(settings.value.voiceLanguage))
    }

    private suspend fun playLoop(channel: Channel<Item>) {
        for (item in channel) {
            val bytes = item.audio.await()
            if (bytes != null && bytes.isNotEmpty() && play(bytes)) {
                _problem.value = null
            } else if (fallback.supports(settings.value.voiceLanguage)) {
                fallback.speak(item.text)
                fallback.awaitIdle()
            }
            synchronized(this) {
                if (pending > 0) pending--
                if (pending == 0) idle.complete(Unit)
            }
        }
    }

    /** Plays one MP3 clip. Returns false when it couldn't be written or played. */
    private suspend fun play(bytes: ByteArray): Boolean {
        val file = withContext(Dispatchers.IO) {
            // The cache folder can be cleared by Android at any time.
            runCatching { File(cacheDir.apply { mkdirs() }, "s${fileIndex++ % 8}.mp3").apply { writeBytes(bytes) } }.getOrNull()
        } ?: return false
        var ok = true
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val mp = MediaPlayer()
                current = mp
                fun done() {
                    if (current === mp) current = null
                    runCatching { mp.release() }
                    if (cont.isActive) cont.resume(Unit)
                }
                try {
                    mp.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    )
                    mp.setDataSource(file.absolutePath)
                    mp.setOnCompletionListener { done() }
                    mp.setOnErrorListener { _, _, _ -> ok = false; done(); true }
                    mp.prepare()
                    mp.start()
                } catch (e: Exception) {
                    ok = false
                    done()
                }
                cont.invokeOnCancellation {
                    runCatching { mp.stop() }
                    runCatching { mp.release() }
                }
            }
        }
        return ok
    }
}

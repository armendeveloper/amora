package amora.core.chat

import amora.core.ai.BrainEvent
import amora.core.ai.BrainRequest
import amora.core.ai.CompanionBrain
import amora.core.ai.Failure
import amora.core.model.ChatMessage
import amora.core.model.Role
import amora.core.prompt.HistoryWindow
import amora.core.prompt.PromptBuilder
import amora.core.store.ChatStore
import amora.core.store.MemoryStore
import amora.core.store.SettingsStore
import amora.core.text.Mood
import amora.core.text.MoodFilter
import amora.core.text.SentenceSplitter
import amora.core.text.SpeechText
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime
import kotlin.coroutines.cancellation.CancellationException
import java.util.Locale
import java.util.UUID

/**
 * The heart of the app: the one chat thread and the listen → think → speak → listen loop.
 * Only one turn runs at a time.
 */
class Conversation(
    private val scope: CoroutineScope,
    private val chat: ChatStore,
    private val memories: MemoryStore,
    private val settings: SettingsStore,
    private val brain: CompanionBrain,
    private val speechOut: SpeechOutput,
    private val speechIn: SpeechInput,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val now: () -> ZonedDateTime = ZonedDateTime::now,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private val _messages = MutableStateFlow(chat.load())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _draft = MutableStateFlow<String?>(null)
    /** Her reply while it is still streaming in (null when none). */
    val draftReply: StateFlow<String?> = _draft.asStateFlow()

    private val _phase = MutableStateFlow(Phase.IDLE)
    val phase: StateFlow<Phase> = _phase.asStateFlow()

    private val _handsFree = MutableStateFlow(false)
    val handsFree: StateFlow<Boolean> = _handsFree.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    /** A gentle message for the owner (no voice for the language, mic problem...). */
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _mood = MutableStateFlow(Mood.NEUTRAL)
    val mood: StateFlow<Mood> = _mood.asStateFlow()

    val heardPartial: StateFlow<String> get() = speechIn.partial
    val voiceLevel: StateFlow<Float> get() = speechIn.level

    private var job: Job? = null
    @Volatile private var interrupted = false
    /** The "no voice for this language" notice is shown once per app session. */
    private var voiceNoticeShown = false
    private var scriptNoticeShown = false
    /** True while her reply is still arriving (she may already be speaking its first sentences). */
    @Volatile private var streaming = false

    /** The owner typed (or said) [text]. Ignored while she is still thinking. */
    fun send(text: String, spoken: Boolean = false) {
        val clean = text.trim()
        if (clean.isEmpty() || _phase.value == Phase.THINKING) return
        restart { loop(clean, spoken) }
    }

    /** Tap on the mic: listen once (or keep going in hands-free mode). Tapping while listening stops. */
    fun listen() {
        when (_phase.value) {
            Phase.THINKING -> return
            Phase.LISTENING -> {
                speechIn.cancel()
                return
            }
            else -> restart { loop(null, true) }
        }
    }

    fun setHandsFree(on: Boolean) {
        _handsFree.value = on
        if (on && _phase.value == Phase.IDLE) {
            restart { loop(null, true) }
        } else if (!on && _phase.value == Phase.LISTENING) {
            speechIn.cancel()
            job?.cancel()
            _phase.value = Phase.IDLE
        }
    }

    /** Tap on her while she talks: she stops speaking (the text stays in the chat). */
    fun interrupt() {
        interrupted = true
        speechOut.stop()
        // Still writing her reply, but silently: don't look like she's talking.
        if (streaming && _phase.value == Phase.SPEAKING) _phase.value = Phase.THINKING
    }

    /** Stop button while she thinks: abandon this reply. What she already wrote is kept. */
    fun cancelTurn() {
        _handsFree.value = false
        speechOut.stop()
        restart { }
        _phase.value = Phase.IDLE
    }

    fun dismissNotice() {
        _notice.value = null
    }

    fun clearChat() {
        job?.cancel()
        speechOut.stop()
        speechIn.cancel()
        _phase.value = Phase.IDLE
        _draft.value = null
        _messages.value = emptyList()
        scope.launch { withContext(io) { chat.clear() } }
    }

    private fun restart(block: suspend () -> Unit) {
        if (_phase.value == Phase.SPEAKING) speechOut.stop()
        if (_phase.value == Phase.LISTENING) speechIn.cancel()
        job?.cancel()
        // A reply the owner cut short (by sending or talking) is kept, not lost.
        val partial = _draft.value?.trim()?.takeIf { it.isNotEmpty() }
        _draft.value = null
        job = scope.launch {
            partial?.let { add(ChatMessage(newId(), Role.HER, it, clock())) }
            block()
        }
    }

    /** One turn, then (in hands-free mode) keep listening and answering. Never throws. */
    private suspend fun loop(firstText: String?, spoken: Boolean) {
        try {
            runLoop(firstText, spoken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _draft.value?.trim()?.takeIf { it.isNotEmpty() }?.let { add(ChatMessage(newId(), Role.HER, it, clock())) }
            _draft.value = null
            add(ChatMessage(newId(), Role.HER, friendlyText(Failure.OTHER), clock(), isError = true))
            _handsFree.value = false
            speechOut.stop()
            _phase.value = Phase.IDLE
        }
    }

    private suspend fun runLoop(firstText: String?, spoken: Boolean) {
        var pending: String? = firstText
        // Each turn is spoken or typed on its own: a typed message doesn't make later voice turns "texting".
        var pendingSpoken = spoken || firstText == null
        var silences = 0
        while (true) {
            if (pending != null) {
                val ok = respond(pending, spoken = pendingSpoken)
                pending = null
                if (!ok || !_handsFree.value) break
            }
            _phase.value = Phase.LISTENING
            when (val heard = speechIn.listen()) {
                is Heard.Text -> {
                    silences = 0
                    pending = heard.text
                    pendingSpoken = true
                }
                Heard.Nothing -> {
                    silences++
                    if (!_handsFree.value) break
                    if (silences >= MAX_SILENCES) {
                        _handsFree.value = false
                        break
                    }
                }
                is Heard.Error -> {
                    _notice.value = heard.message
                    _handsFree.value = false
                    break
                }
            }
            if (pending == null) continue
            if (pending.isBlank()) pending = null
        }
        _phase.value = Phase.IDLE
    }

    /** Sends one owner message and streams her answer. Returns false when the turn failed. */
    private suspend fun respond(text: String, spoken: Boolean): Boolean {
        add(ChatMessage(newId(), Role.USER, text, clock()))
        _phase.value = Phase.THINKING
        _draft.value = ""
        interrupted = false

        val s = settings.settings.value
        val request = BrainRequest(
            persona = PromptBuilder.persona(s),
            context = PromptBuilder.context(s, memories.memories.value, now(), spoken),
            history = HistoryWindow.select(_messages.value),
            depth = s.depth,
        )
        val canSpeak = s.voiceReplies && speechOut.canSpeak()
        if (s.voiceReplies && !canSpeak && !voiceNoticeShown) {
            voiceNoticeShown = true
            val language = Locale.forLanguageTag(s.voiceLanguage).getDisplayLanguage(Locale.ENGLISH)
            _notice.value = "Your phone has no $language voice, so I'll answer in text. Add an ElevenLabs key in Settings to hear me 💕"
        }

        val splitter = SentenceSplitter()
        var moodFilter = MoodFilter()
        val visible = StringBuilder()
        var failure: Failure? = null
        var spokeAny = false

        fun say(sentence: String) {
            val words = SpeechText.speakable(sentence)
            if (!canSpeak || interrupted || words.isEmpty()) return
            if (!SpeechText.fitsVoice(words, s.voiceLanguage)) {
                // e.g. Armenian text with an English voice: show it, don't mangle it aloud.
                if (!scriptNoticeShown) {
                    scriptNoticeShown = true
                    _notice.value = "Part of my answer is in a language my voice can't speak, so I only wrote it."
                }
                return
            }
            speechOut.speak(words)
            spokeAny = true
            _phase.value = Phase.SPEAKING
        }

        fun show(part: String) {
            if (part.isEmpty()) return
            visible.append(part)
            _draft.value = visible.toString().trimStart()
            splitter.feed(part).forEach(::say)
        }

        streaming = true
        try {
            brain.reply(request).collect { event ->
                when (event) {
                    is BrainEvent.Text -> {
                        show(moodFilter.feed(event.delta))
                        moodFilter.mood?.let { _mood.value = it }
                    }
                    // After a memory tool call she starts a new round, which may begin with its own mood tag.
                    BrainEvent.RoundBreak -> {
                        show(moodFilter.flush())
                        moodFilter = MoodFilter()
                        if (visible.isNotBlank() && !visible.last().isWhitespace()) show(" ")
                    }
                    is BrainEvent.Failed -> failure = event.reason
                    is BrainEvent.Remembered, is BrainEvent.Forgot, is BrainEvent.Finished -> Unit
                }
            }
        } finally {
            streaming = false
        }
        show(moodFilter.flush())
        splitter.flush()?.let(::say)

        _draft.value = null
        val reply = visible.toString().trim()
        if (reply.isNotEmpty()) add(ChatMessage(newId(), Role.HER, reply, clock()))
        failure?.let {
            add(ChatMessage(newId(), Role.HER, friendlyText(it), clock(), isError = true))
            _handsFree.value = false
            if (spokeAny) speechOut.stop()
            return false
        }
        if (spokeAny) speechOut.awaitIdle()
        _phase.value = Phase.IDLE
        return true
    }

    private suspend fun add(message: ChatMessage) {
        _messages.value = _messages.value + message
        try {
            withContext(io) { chat.append(message) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Full or unavailable storage: keep chatting, the message just isn't saved.
            _notice.value = "I couldn't save our chat to the phone's storage."
        }
    }

    private companion object {
        /** In hands-free mode, this many silent listens in a row end the mode. */
        const val MAX_SILENCES = 2
    }
}

/** What she says when something goes wrong, in her own voice. */
fun friendlyText(f: Failure): String = when (f) {
    Failure.NO_KEY -> "I can't think without my key 🥺 Add your Anthropic API key in Settings."
    Failure.AUTH -> "My key isn't working 😔 Please check your Anthropic API key in Settings."
    Failure.RATE_LIMIT -> "Too many messages at once. Give me a moment and try again 💕"
    Failure.BUSY -> "The servers are busy right now. Try again in a minute?"
    Failure.OFFLINE -> "I lost the connection 📶 Check your internet and try again."
    Failure.TIMEOUT -> "That took too long and timed out. Try again?"
    Failure.REFUSED -> "I'd rather not answer that one, love. Let's talk about something else? 💗"
    Failure.TOO_LONG -> "My answer got too long and was cut off."
    Failure.OTHER -> "Something went wrong on my side. Try again?"
}

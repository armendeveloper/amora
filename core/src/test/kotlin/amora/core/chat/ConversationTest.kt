package amora.core.chat

import amora.core.ai.BrainEvent
import amora.core.ai.BrainRequest
import amora.core.ai.CompanionBrain
import amora.core.ai.Failure
import amora.core.model.Role
import amora.core.store.ChatStore
import amora.core.store.MemoryStore
import amora.core.store.SettingsStore
import amora.core.text.Mood
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationTest {

    @get:Rule val tmp = TemporaryFolder()

    private val log = mutableListOf<String>()

    private inner class FakeOut : SpeechOutput {
        var can = true
        val spoken = mutableListOf<String>()
        var idleGate: CompletableDeferred<Unit>? = null
        override fun canSpeak() = can
        override fun speak(sentence: String) { spoken += sentence; log += "speak" }
        override suspend fun awaitIdle() { idleGate?.await() }
        override fun stop() { log += "stop"; idleGate?.complete(Unit) }
    }

    private inner class FakeIn(vararg results: Heard) : SpeechInput {
        val queue = ArrayDeque(results.toList())
        var calls = 0
        override val partial: StateFlow<String> = MutableStateFlow("")
        override val level: StateFlow<Float> = MutableStateFlow(0f)
        override suspend fun listen(): Heard { calls++; log += "listen"; return queue.removeFirstOrNull() ?: Heard.Nothing }
        override fun cancel() { log += "cancelListen" }
    }

    private val requests = mutableListOf<BrainRequest>()
    private val scopes = mutableListOf<CoroutineScope>()

    @After fun cancelScopes() = scopes.forEach { it.cancel() }
    private var gate: CompletableDeferred<Unit>? = null

    private fun brain(vararg events: BrainEvent) = CompanionBrain { req ->
        requests += req
        flow {
            gate?.await()
            events.forEach { emit(it) }
        }
    }

    private val settings by lazy { SettingsStore(tmp.root.resolve("s.json")) }
    private val chat by lazy { ChatStore(tmp.root.resolve("c.jsonl")) }

    private fun TestScope.conversation(brain: CompanionBrain, out: SpeechOutput = FakeOut(), input: SpeechInput = FakeIn()) =
        Conversation(
            scope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob()).also { scopes += it },
            chat = chat,
            memories = MemoryStore(tmp.root.resolve("m.json")) { 1L },
            settings = settings,
            brain = brain,
            speechOut = out,
            speechIn = input,
            io = StandardTestDispatcher(testScheduler),
            clock = { 1L },
            now = { ZonedDateTime.of(2026, 11, 30, 20, 0, 0, 0, ZoneId.of("Asia/Yerevan")) },
        )

    private fun reply(text: String) = arrayOf(BrainEvent.Text(text), BrainEvent.Finished(text))

    @Test
    fun sendText_storesBothAndSpeaksSentences() = runTest {
        val out = FakeOut()
        val c = conversation(brain(*reply("Hi my love 😘. I missed you so much! ")), out)
        c.send("Hey")
        advanceUntilIdle()
        assertEquals(listOf(Role.USER to "Hey", Role.HER to "Hi my love 😘. I missed you so much!"), c.messages.value.map { it.role to it.text })
        assertEquals(c.messages.value, chat.load())
        assertEquals(listOf("Hi my love.", "I missed you so much!"), out.spoken)
        assertEquals(Phase.IDLE, c.phase.value)
        assertFalse(requests.single().context.contains("spoken aloud"))
    }

    @Test
    fun voiceRepliesOff_nothingSpoken() = runTest {
        settings.update { it.copy(voiceReplies = false) }
        val out = FakeOut()
        val c = conversation(brain(*reply("Hello there, sweetheart. ")), out)
        c.send("Hi")
        advanceUntilIdle()
        assertEquals(emptyList(), out.spoken)
        assertNull(c.notice.value)
    }

    @Test
    fun noVoiceForLanguage_repliesAreNotSpoken() = runTest {
        val out = FakeOut().apply { can = false }
        val c = conversation(brain(*reply("Բարև, սիրելիս։ Ինչպե՞ս ես։ ")), out)
        c.send("Բարև")
        advanceUntilIdle()
        assertEquals(emptyList(), out.spoken)
        assertEquals(2, c.messages.value.size)
        assertNotNull(c.notice.value)
    }

    @Test
    fun noVoiceNotice_dismissedStaysDismissed() = runTest {
        val out = FakeOut().apply { can = false }
        val c = conversation(brain(*reply("Բարև, սիրելիս։ ")), out)
        c.send("Բարև")
        advanceUntilIdle()
        assertNotNull(c.notice.value)
        c.dismissNotice()
        c.send("Ինչպե՞ս ես")
        advanceUntilIdle()
        assertNull(c.notice.value)
    }

    @Test
    fun handsFree_relistensAfterSpeaking() = runTest {
        val input = FakeIn(Heard.Text("Բարև"))
        val c = conversation(brain(*reply("Բարև, սիրելիս։ ")), FakeOut(), input)
        c.setHandsFree(true)
        advanceUntilIdle()
        assertEquals("Բարև", requests.single().history.last().text)
        assertTrue(requests.single().context.contains("spoken aloud"))
        // Heard text, then two silences in a row end hands-free mode.
        assertEquals(3, input.calls)
        assertFalse(c.handsFree.value)
        assertEquals(Phase.IDLE, c.phase.value)
    }

    @Test
    fun unspeakableReply_handsFreeStillRelistens() = runTest {
        val out = FakeOut()
        val input = FakeIn(Heard.Text("Hi"))
        val c = conversation(brain(*reply("🥰")), out, input)
        c.setHandsFree(true)
        advanceUntilIdle()
        assertEquals(emptyList(), out.spoken)
        assertTrue(input.calls >= 2)
    }

    @Test
    fun failureAfterPartialText_keepsPartialAndAddsError() = runTest {
        val input = FakeIn(Heard.Text("Tell me a story"))
        val c = conversation(brain(BrainEvent.Text("I was say"), BrainEvent.Failed(Failure.OFFLINE)), FakeOut(), input)
        c.setHandsFree(true)
        advanceUntilIdle()
        val her = c.messages.value.filter { it.role == Role.HER }
        assertEquals("I was say", her[0].text)
        assertFalse(her[0].isError)
        assertTrue(her[1].isError)
        assertEquals(friendlyText(Failure.OFFLINE), her[1].text)
        assertFalse(c.handsFree.value)
        assertEquals(1, input.calls)
    }

    @Test
    fun sendWhileThinking_isIgnored() = runTest {
        gate = CompletableDeferred()
        val c = conversation(brain(*reply("Okay love. ")))
        c.send("First")
        advanceUntilIdle()
        assertEquals(Phase.THINKING, c.phase.value)
        c.send("Second")
        advanceUntilIdle()
        assertEquals(1, requests.size)
        gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("First", "Okay love."), c.messages.value.map { it.text })
    }

    @Test
    fun listenWhileSpeaking_stopsSpeechFirst() = runTest {
        val out = FakeOut().apply { idleGate = CompletableDeferred() }
        val input = FakeIn()
        val c = conversation(brain(*reply("Let me tell you about my day. ")), out, input)
        c.send("How was your day?")
        advanceUntilIdle()
        assertEquals(Phase.SPEAKING, c.phase.value)
        c.listen()
        advanceUntilIdle()
        assertTrue(log.indexOf("stop") in 0 until log.indexOf("listen"))
    }

    @Test
    fun interrupt_stopsSpeech() = runTest {
        val out = FakeOut().apply { idleGate = CompletableDeferred() }
        val c = conversation(brain(*reply("A long story starts here. ")), out)
        c.send("Story?")
        advanceUntilIdle()
        c.interrupt()
        advanceUntilIdle()
        assertTrue("stop" in log)
        assertEquals(Phase.IDLE, c.phase.value)
    }

    @Test
    fun blankText_ignored() = runTest {
        val c = conversation(brain(*reply("x")))
        c.send("   ")
        advanceUntilIdle()
        assertEquals(0, requests.size)
        assertEquals(emptyList(), c.messages.value)
    }

    @Test
    fun moodTag_setsMoodAndIsHidden() = runTest {
        val out = FakeOut()
        val c = conversation(brain(BrainEvent.Text("[mood:ha"), BrainEvent.Text("ppy] Yay, that's amazing news! "), BrainEvent.Finished("")), out)
        assertEquals(Mood.NEUTRAL, c.mood.value)
        c.send("I got the job!")
        advanceUntilIdle()
        assertEquals(Mood.HAPPY, c.mood.value)
        assertEquals("Yay, that's amazing news!", c.messages.value.last().text)
        assertTrue(out.spoken.none { it.contains("mood") })
    }

    @Test
    fun clearChat_emptiesThread() = runTest {
        val c = conversation(brain(*reply("Hello love. ")))
        c.send("Hi")
        advanceUntilIdle()
        c.clearChat()
        advanceUntilIdle()
        assertEquals(emptyList(), c.messages.value)
        assertEquals(emptyList(), chat.load())
    }

    // ---- Final-review regressions ----

    /** A brain that answers request N with script N; a script may stall forever after its events. */
    private class Script(val events: List<BrainEvent>, val stallAfter: Boolean = false)

    private fun scripted(vararg scripts: Script) = CompanionBrain { req ->
        val s = scripts[requests.size.coerceAtMost(scripts.lastIndex)]
        requests += req
        flow {
            s.events.forEach { emit(it) }
            if (s.stallAfter) CompletableDeferred<Unit>().await()
        }
    }

    @Test
    fun sendWhileSpeakingMidStream_keepsHerPartialReply() = runTest {
        val c = conversation(
            scripted(
                Script(listOf(BrainEvent.Text("I had such a lovely day today. ")), stallAfter = true),
                Script(reply("Okay love.").toList()),
            ),
        )
        c.send("How was your day?")
        advanceUntilIdle()
        assertEquals(Phase.SPEAKING, c.phase.value)
        c.send("Tell me more")
        advanceUntilIdle()
        val expected = listOf(
            Role.USER to "How was your day?",
            Role.HER to "I had such a lovely day today.",
            Role.USER to "Tell me more",
            Role.HER to "Okay love.",
        )
        assertEquals(expected, c.messages.value.map { it.role to it.text })
        assertEquals(expected, chat.load().map { it.role to it.text })
    }

    @Test
    fun listenWhileSpeakingMidStream_clearsDraftAndKeepsReply() = runTest {
        val c = conversation(
            scripted(Script(listOf(BrainEvent.Text("I had such a lovely day today. ")), stallAfter = true)),
            FakeOut(),
            FakeIn(),
        )
        c.send("How was your day?")
        advanceUntilIdle()
        c.listen()
        advanceUntilIdle()
        assertNull(c.draftReply.value)
        assertEquals("I had such a lovely day today.", c.messages.value.last().text)
    }

    @Test
    fun handsFree_voiceTurnAfterTypedMessage_usesSpokenPrompt() = runTest {
        val input = FakeIn(Heard.Text("Բարև"))
        val c = conversation(brain(*reply("Hello love. ")), FakeOut(), input)
        c.setHandsFree(true)
        c.send("hi")
        advanceUntilIdle()
        assertEquals(2, requests.size)
        assertFalse(requests[0].context.contains("spoken aloud"))
        assertTrue(requests[1].context.contains("spoken aloud"))
    }

    @Test
    fun moodTagInLaterToolRound_isHiddenAndRoundsAreSeparated() = runTest {
        val out = FakeOut()
        val c = conversation(
            brain(
                BrainEvent.Text("[mood:loving] A cat named Nuni!"),
                BrainEvent.RoundBreak,
                BrainEvent.Text("[mood:happy] I love her already."),
                BrainEvent.Finished(""),
            ),
            out,
        )
        c.send("I have a cat named Nuni")
        advanceUntilIdle()
        assertEquals("A cat named Nuni! I love her already.", c.messages.value.last().text)
        assertEquals(Mood.HAPPY, c.mood.value)
        assertTrue(out.spoken.none { "mood" in it }, out.spoken.toString())
    }

    @Test
    fun roundBreakAfterTrailingSpace_noDoubleSpace() = runTest {
        val c = conversation(
            brain(BrainEvent.Text("A cat named Nuni! "), BrainEvent.RoundBreak, BrainEvent.Text("She sounds adorable."), BrainEvent.Finished("")),
        )
        c.send("I have a cat")
        advanceUntilIdle()
        assertEquals("A cat named Nuni! She sounds adorable.", c.messages.value.last().text)
    }

    @Test
    fun cancelTurn_whileThinking_returnsToIdleAndKeepsMessage() = runTest {
        val c = conversation(scripted(Script(emptyList(), stallAfter = true), Script(reply("Hi again.").toList())))
        c.send("First")
        advanceUntilIdle()
        assertEquals(Phase.THINKING, c.phase.value)
        c.cancelTurn()
        advanceUntilIdle()
        assertEquals(Phase.IDLE, c.phase.value)
        assertEquals(listOf("First"), c.messages.value.map { it.text })
        c.send("Second")
        advanceUntilIdle()
        assertEquals(2, requests.size)
        assertEquals("Hi again.", c.messages.value.last().text)
    }

    @Test
    fun brainThrows_turnEndsWithErrorBubble() = runTest {
        val input = FakeIn(Heard.Text("Hi"))
        val c = conversation(CompanionBrain { flow { throw IllegalStateException("boom") } }, FakeOut(), input)
        c.setHandsFree(true)
        advanceUntilIdle()
        val last = c.messages.value.last()
        assertTrue(last.isError)
        assertEquals(friendlyText(Failure.OTHER), last.text)
        assertEquals(Phase.IDLE, c.phase.value)
        assertFalse(c.handsFree.value)
    }

    @Test
    fun interruptMidStream_stopsLookingLikeSpeaking() = runTest {
        val out = FakeOut()
        val c = conversation(scripted(Script(listOf(BrainEvent.Text("First sentence is here. ")), stallAfter = true)), out)
        c.send("Talk to me")
        advanceUntilIdle()
        assertEquals(Phase.SPEAKING, c.phase.value)
        c.interrupt()
        advanceUntilIdle()
        assertEquals(Phase.THINKING, c.phase.value)
    }

    @Test
    fun interruptedReply_speaksNoMoreSentences() = runTest {
        val out = FakeOut()
        gate = CompletableDeferred()
        val c = conversation(brain(BrainEvent.Text("One long sentence here. "), BrainEvent.Text("And another one now. "), BrainEvent.Finished("")), out)
        c.send("Talk")
        advanceUntilIdle()
        c.interrupt()
        gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(emptyList(), out.spoken)
        assertEquals(Phase.IDLE, c.phase.value)
    }

    @Test
    fun wrongScriptForVoice_isNotSpoken() = runTest {
        settings.update { it.copy(voiceLanguage = "en-US") }
        val out = FakeOut()
        val c = conversation(brain(*reply("Բարև, սիրելիս։ Ինչպե՞ս ես այսօր։ Hello my love, I am here. ")), out)
        c.send("Բարև")
        advanceUntilIdle()
        assertEquals(listOf("Hello my love, I am here."), out.spoken)
    }
}

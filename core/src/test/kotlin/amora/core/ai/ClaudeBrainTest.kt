package amora.core.ai

import amora.core.model.ChatMessage
import amora.core.model.Depth
import amora.core.model.Role
import amora.core.store.MemoryStore
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ClaudeBrainTest {

    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer().apply { start() }
    private val memories by lazy { MemoryStore(tmp.root.resolve("m.json")) { 1L } }

    @After fun stop() { runCatching { server.shutdown() } }

    private fun brain(key: String = "sk-test") =
        ClaudeBrain(apiKey = { key }, memories = memories, baseUrl = server.url("/").toString(), maxRetries = 0)

    private fun request(depth: Depth = Depth.FAST) = BrainRequest(
        persona = "You are Ani.",
        context = "It is evening.",
        history = listOf(ChatMessage("1", Role.USER, "Բարև", 0)),
        depth = depth,
    )

    private fun run(b: ClaudeBrain = brain(), r: BrainRequest = request()) = runBlocking { b.reply(r).toList() }

    private fun body(i: Int = 0): JsonObject {
        repeat(i) { server.takeRequest() }
        return Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
    }

    @Test
    fun streamsTextThenFinishes() {
        server.enqueue(Sse.response(Sse.text("Hi ", "love.")))
        assertEquals(
            listOf(BrainEvent.Text("Hi "), BrainEvent.Text("love."), BrainEvent.Finished("Hi love.")),
            run(),
        )
    }

    @Test
    fun requestShape() {
        server.enqueue(Sse.response(Sse.text("ok")))
        run(r = request(Depth.FAST))
        val recorded = server.takeRequest()
        assertEquals("/v1/messages", recorded.path)
        assertContains(recorded.getHeader("anthropic-beta").orEmpty(), "server-side-fallback-2026-07-01")
        val b = Json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
        assertEquals("claude-opus-5-5", b["model"]!!.jsonPrimitive.content)
        assertEquals(true, b["stream"]!!.jsonPrimitive.boolean)
        assertEquals("default", b["fallbacks"]!!.jsonPrimitive.content)
        assertEquals("low", b["output_config"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
        val system = b["system"]!!.jsonArray
        assertEquals(listOf("You are Ani.", "It is evening."), system.map { it.jsonObject["text"]!!.jsonPrimitive.content })
        assertEquals(listOf("save_memory", "forget_memory"), b["tools"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content })
    }

    @Test
    fun deepUsesHighEffort() {
        server.enqueue(Sse.response(Sse.text("ok")))
        run(r = request(Depth.DEEP))
        assertEquals("high", body()["output_config"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
    }

    @Test
    fun saveMemoryToolRoundTrip() {
        server.enqueue(Sse.response(Sse.toolUse("toolu_1", "save_memory", """{"memory":"Has a cat named Nuni"}""")))
        server.enqueue(Sse.response(Sse.text("Aww, Nuni!")))
        val events = run()
        assertEquals(listOf("Has a cat named Nuni"), memories.memories.value.map { it.text })
        val remembered = events.filterIsInstance<BrainEvent.Remembered>().single()
        assertEquals("Has a cat named Nuni", remembered.memory.text)
        assertEquals(BrainEvent.Finished("Aww, Nuni!"), events.last())
        val second = body(1)
        val last = second["messages"]!!.jsonArray.last().jsonObject
        assertEquals("user", last["role"]!!.jsonPrimitive.content)
        val result = (last["content"] as JsonArray).single().jsonObject
        assertEquals("tool_result", result["type"]!!.jsonPrimitive.content)
        assertEquals("toolu_1", result["tool_use_id"]!!.jsonPrimitive.content)
    }

    @Test
    fun forgetMemoryUnknownId_returnsErrorResult() {
        server.enqueue(Sse.response(Sse.toolUse("toolu_2", "forget_memory", """{"memory_id":"m9"}""")))
        server.enqueue(Sse.response(Sse.text("Okay.")))
        val events = run()
        assertTrue(events.none { it is BrainEvent.Forgot })
        val result = (body(1)["messages"]!!.jsonArray.last().jsonObject["content"] as JsonArray).single().jsonObject
        assertEquals(true, result["is_error"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun forgetMemoryKnownId_removesIt() {
        val m = memories.add("Lives in Gyumri")
        server.enqueue(Sse.response(Sse.toolUse("toolu_3", "forget_memory", """{"memory_id":"${m.id}"}""")))
        server.enqueue(Sse.response(Sse.text("Got it.")))
        val events = run()
        assertEquals(BrainEvent.Forgot(m.id), events.filterIsInstance<BrainEvent.Forgot>().single())
        assertEquals(emptyList(), memories.memories.value)
    }

    @Test
    fun unauthorized_failsAuth() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}"""))
        assertEquals(listOf<BrainEvent>(BrainEvent.Failed(Failure.AUTH)), run())
    }

    @Test
    fun rateLimited_failsRateLimit() {
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"type":"error","error":{"type":"rate_limit_error","message":"slow down"}}"""))
        assertEquals(listOf<BrainEvent>(BrainEvent.Failed(Failure.RATE_LIMIT)), run())
    }

    @Test
    fun refusal_failsRefused() {
        server.enqueue(Sse.response(Sse.refusal()))
        assertEquals(BrainEvent.Failed(Failure.REFUSED), run().last())
    }

    @Test
    fun streamCutOff_emitsFailedAfterText() {
        server.enqueue(Sse.response(Sse.cutOff("I was say")))
        val events = run()
        assertEquals(BrainEvent.Text("I was say"), events.first())
        assertEquals(BrainEvent.Failed(Failure.OFFLINE), events.last())
    }

    @Test
    fun noKey_failsWithoutRequest() {
        assertEquals(listOf<BrainEvent>(BrainEvent.Failed(Failure.NO_KEY)), run(brain(key = "  ")))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun roundBreakBetweenTextAndNextToolRound() {
        server.enqueue(Sse.response(Sse.textThenTool("[mood:loving] A cat named Nuni!", "toolu_9", "save_memory", """{"memory":"Has a cat named Nuni"}""")))
        server.enqueue(Sse.response(Sse.text("[mood:happy] I love her already.")))
        val events = run().filter { it is BrainEvent.Text || it is BrainEvent.RoundBreak }
        assertEquals(
            listOf(BrainEvent.Text("[mood:loving] A cat named Nuni!"), BrainEvent.RoundBreak, BrainEvent.Text("[mood:happy] I love her already.")),
            events,
        )
    }

    @Test
    fun noRoundBreakWhenFirstRoundHadNoText() {
        server.enqueue(Sse.response(Sse.toolUse("toolu_1", "save_memory", """{"memory":"Likes tea"}""")))
        server.enqueue(Sse.response(Sse.text("Noted.")))
        assertTrue(run().none { it is BrainEvent.RoundBreak })
    }

    @Test
    fun cancelWhileStreamStalls_finishesPromptly() = runBlocking {
        server.enqueue(Sse.response(Sse.text("Hi ", "love.")).setBodyDelay(8, TimeUnit.SECONDS))
        val job = launch(Dispatchers.Default) { brain().reply(request()).collect { } }
        delay(500)
        val start = System.nanoTime()
        job.cancelAndJoin()
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue(ms < 3000, "cancel took $ms ms")
    }
}

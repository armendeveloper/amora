package amora.core.voice

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import kotlin.test.assertContains
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ElevenLabsClientTest {

    private val server = MockWebServer().apply { start() }
    @After fun stop() { runCatching { server.shutdown() } }

    private fun client(key: String = "k") = ElevenLabsClient(apiKey = { key }, baseUrl = server.url("/").toString().trimEnd('/'))

    @Test
    fun synthesize_postsExpectedRequest() {
        val audio = byteArrayOf(1, 2, 3, 4)
        server.enqueue(MockResponse().setHeader("Content-Type", "audio/mpeg").setBody(Buffer().write(audio)))
        val bytes = runBlocking { client().synthesize("Բարև", "V123", "eleven_v4_turbo", "hy-AM") }
        assertContentEquals(audio, bytes)
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/v1/text-to-speech/V123?output_format=mp3_44100_128", req.path)
        assertEquals("k", req.getHeader("xi-api-key"))
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals("Բարև", body["text"]!!.jsonPrimitive.content)
        assertEquals("eleven_v4_turbo", body["model_id"]!!.jsonPrimitive.content)
        assertEquals("hy", body["language_code"]!!.jsonPrimitive.content)
    }

    @Test
    fun voices_parsesList() {
        server.enqueue(
            MockResponse().setBody(
                """{"voices":[{"voice_id":"a","name":"Lily","labels":{"gender":"female","accent":"british"}},{"voice_id":"b","name":"Sam"}]}""",
            ),
        )
        val voices = runBlocking { client().voices() }
        assertEquals(listOf(VoiceInfo("a", "Lily", "female, british"), VoiceInfo("b", "Sam", "")), voices)
        assertEquals("/v1/voices", server.takeRequest().path)
    }

    @Test
    fun httpError_throwsWithCode() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))
        val e = assertFailsWith<ElevenLabsException> { runBlocking { client().synthesize("hi", "V", "eleven_v4_turbo", "en-US") } }
        assertEquals(401, e.code)
    }

    @Test
    fun missingKey_throws401WithoutRequest() {
        val e = assertFailsWith<ElevenLabsException> { runBlocking { client(key = "").voices() } }
        assertEquals(401, e.code)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun languageCode_isPrimarySubtag() {
        assertEquals("hy", elevenLanguageCode("hy-AM"))
        assertEquals("en", elevenLanguageCode("en-US"))
        assertEquals("ru", elevenLanguageCode("RU"))
    }

    @Test
    fun cancellingSynthesize_cancelsTheCallPromptly() = runBlocking {
        server.enqueue(MockResponse().setBody("x").setHeadersDelay(8, TimeUnit.SECONDS))
        val job = launch(Dispatchers.Default) { runCatching { client().synthesize("hi", "V", "eleven_v4_turbo", "en-US") } }
        delay(400)
        val start = System.nanoTime()
        job.cancelAndJoin()
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue(ms < 2000, "cancel took $ms ms")
    }

    @Test
    fun problemText_explainsCommonFailures() {
        assertContains(elevenProblemText(401, phoneVoiceCanSpeak = false), "key")
        assertContains(elevenProblemText(429, phoneVoiceCanSpeak = false), "busy")
        assertContains(elevenProblemText(402, phoneVoiceCanSpeak = false), "plan")
        assertContains(elevenProblemText(401, phoneVoiceCanSpeak = false), "text")
        assertContains(elevenProblemText(500, phoneVoiceCanSpeak = true), "phone's voice")
        assertContains(elevenProblemText(0, phoneVoiceCanSpeak = false), "reach")
    }
}

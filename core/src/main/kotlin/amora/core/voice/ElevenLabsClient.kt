package amora.core.voice

import amora.core.store.AmoraJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resumeWithException
import java.util.concurrent.TimeUnit

data class VoiceInfo(val id: String, val name: String, val description: String)

class ElevenLabsException(val code: Int) : Exception("ElevenLabs HTTP $code")

/**
 * What to tell the owner when ElevenLabs fails. [code] is the HTTP status, or 0 when it
 * couldn't be reached at all.
 */
fun elevenProblemText(code: Int, phoneVoiceCanSpeak: Boolean): String {
    val reason = when (code) {
        0 -> "I couldn't reach ElevenLabs (no internet?)."
        401 -> "ElevenLabs didn't accept your key. Check it in Settings."
        402, 403 -> "This ElevenLabs voice isn't available on your plan (free plans can't use Voice Library voices). Pick another voice in Settings."
        404 -> "That ElevenLabs voice wasn't found. Pick another voice in Settings."
        429 -> "ElevenLabs is busy or your plan's limit is reached."
        else -> "The ElevenLabs voice failed (error $code)."
    }
    return reason + if (phoneVoiceCanSpeak) " Using the phone's voice for now." else " This reply stays text."
}

/** ElevenLabs uses the ISO 639-1 language code: "hy-AM" → "hy". */
fun elevenLanguageCode(voiceLanguage: String): String = voiceLanguage.substringBefore('-').lowercase()

/** Natural-voice text-to-speech through the ElevenLabs REST API (MP3 output). */
class ElevenLabsClient(
    private val apiKey: () -> String?,
    private val baseUrl: String = "https://api.elevenlabs.io",
    private val http: OkHttpClient = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build(),
) {

    @Serializable private data class Labels(val gender: String? = null, val accent: String? = null, val age: String? = null, val description: String? = null)
    @Serializable private data class Voice(val voice_id: String, val name: String, val labels: Labels? = null)
    @Serializable private data class Voices(val voices: List<Voice> = emptyList())

    suspend fun synthesize(text: String, voiceId: String, modelId: String, voiceLanguage: String): ByteArray {
        val body = buildJsonObject {
            put("text", text)
            put("model_id", modelId)
            put("language_code", elevenLanguageCode(voiceLanguage))
        }.toString().toRequestBody(JSON)
        val request = Request.Builder()
            .url("$baseUrl/v1/text-to-speech/$voiceId?output_format=mp3_44100_128")
            .header("Accept", "audio/mpeg")
            .post(body)
        return execute(request) { it }
    }

    suspend fun voices(): List<VoiceInfo> = execute(Request.Builder().url("$baseUrl/v1/voices").get()) { bytes ->
        AmoraJson.decodeFromString(Voices.serializer(), bytes.decodeToString()).voices.map { v ->
            val l = v.labels
            VoiceInfo(v.voice_id, v.name, listOfNotNull(l?.gender, l?.accent, l?.age, l?.description).joinToString(", "))
        }
    }

    /** Runs the call asynchronously so cancelling the coroutine cancels the HTTP call (and its billing). */
    private suspend fun <T> execute(builder: Request.Builder, parse: (ByteArray) -> T): T {
        val key = apiKey()?.trim().orEmpty()
        if (key.isEmpty()) throw ElevenLabsException(401)
        val call = http.newCall(builder.header("xi-api-key", key).build())
        val bytes = suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        val result = runCatching {
                            if (!it.isSuccessful) throw ElevenLabsException(it.code)
                            it.body?.bytes() ?: ByteArray(0)
                        }
                        if (cont.isActive) cont.resumeWith(result)
                    }
                }
            })
        }
        return withContext(Dispatchers.Default) { parse(bytes) }
    }

    private companion object {
        val JSON = "application/json".toMediaType()
    }
}

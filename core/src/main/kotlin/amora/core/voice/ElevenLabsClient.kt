package amora.core.voice

import amora.core.store.AmoraJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class VoiceInfo(val id: String, val name: String, val description: String)

class ElevenLabsException(val code: Int) : Exception("ElevenLabs HTTP $code")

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

    private suspend fun <T> execute(builder: Request.Builder, parse: (ByteArray) -> T): T {
        val key = apiKey()?.trim().orEmpty()
        if (key.isEmpty()) throw ElevenLabsException(401)
        return withContext(Dispatchers.IO) {
            http.newCall(builder.header("xi-api-key", key).build()).execute().use { response ->
                if (!response.isSuccessful) throw ElevenLabsException(response.code)
                parse(response.body?.bytes() ?: ByteArray(0))
            }
        }
    }

    private companion object {
        val JSON = "application/json".toMediaType()
    }
}

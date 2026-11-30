package amora.core.ai

import amora.core.model.ChatMessage
import amora.core.model.Depth
import amora.core.model.Role
import amora.core.store.AmoraJson
import amora.core.store.MemoryStore
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.core.Timeout
import com.anthropic.core.jsonMapper
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.helpers.MessageAccumulator
import com.anthropic.models.messages.CacheControlEphemeral
import com.anthropic.models.messages.ContentBlockParam
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.MessageParam
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.TextBlockParam
import com.anthropic.models.messages.Tool
import com.anthropic.models.messages.ToolResultBlockParam
import com.anthropic.models.messages.ToolUseBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.time.Duration
import kotlin.coroutines.cancellation.CancellationException

private const val FALLBACK_BETA = "server-side-fallback-2026-07-01"
private const val SAVE = "save_memory"
private const val FORGET = "forget_memory"

/** Talks to Claude through the official Anthropic Java SDK, streaming, with memory tools. */
class ClaudeBrain(
    private val apiKey: () -> String?,
    private val memories: MemoryStore,
    private val baseUrl: String? = null,
    private val model: String = "claude-opus-5-5",
    private val maxToolRounds: Int = 4,
    private val maxRetries: Int = 1,
    private val timeout: Timeout = Timeout.builder()
        .connect(Duration.ofSeconds(10))
        .read(Duration.ofSeconds(45))
        .write(Duration.ofSeconds(30))
        .request(Duration.ofMinutes(10))
        .build(),
) : CompanionBrain {

    @Volatile private var cached: Pair<String, AnthropicClient>? = null

    override fun reply(request: BrainRequest): Flow<BrainEvent> = flow {
        val key = apiKey()?.trim().orEmpty()
        if (key.isEmpty()) {
            emit(BrainEvent.Failed(Failure.NO_KEY))
            return@flow
        }
        val failure = try {
            converse(client(key), request)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failureOf(e)
        }
        if (failure != null) emit(BrainEvent.Failed(failure))
    }.flowOn(Dispatchers.IO)

    /** Runs the streamed conversation, including tool rounds. Returns a failure, or null when finished. */
    private suspend fun FlowCollector<BrainEvent>.converse(client: AnthropicClient, request: BrainRequest): Failure? {
        val base = baseParams(request)
        val messages = requestMessages(request).toMutableList()
        val full = StringBuilder()
        var textThisRound = false
        repeat(maxToolRounds + 1) { round ->
            if (round > 0 && textThisRound) {
                full.append(' ')
                emit(BrainEvent.RoundBreak)
            }
            textThisRound = false
            val accumulator = MessageAccumulator.create()
            coroutineScope {
                val stream = client.messages().createStreaming(base.toBuilder().messages(messages).build())
                // A blocking read can't see cancellation; closing the stream unblocks it at once.
                val closer = launch { try { awaitCancellation() } finally { stream.close() } }
                try {
                    for (event in stream.stream().iterator()) {
                        currentCoroutineContext().ensureActive()
                        accumulator.accumulate(event)
                        val text = event.contentBlockDelta().flatMap { it.delta().text() }.orElse(null)?.text()
                        if (!text.isNullOrEmpty()) {
                            full.append(text)
                            textThisRound = true
                            emit(BrainEvent.Text(text))
                        }
                    }
                } finally {
                    closer.cancel()
                    stream.close()
                }
            }
            val message = accumulator.message()
            when (message.stopReason().orElse(null)) {
                StopReason.TOOL_USE -> {
                    messages += message.toParam()
                    val results = mutableListOf<ContentBlockParam>()
                    for (block in message.content()) {
                        val use = block.toolUse().orElse(null) ?: continue
                        results += ContentBlockParam.ofToolResult(runTool(use))
                    }
                    messages += MessageParam.ofUserOfContentBlockParams(results)
                }
                StopReason.PAUSE_TURN -> messages += message.toParam()
                StopReason.REFUSAL -> return Failure.REFUSED
                StopReason.MAX_TOKENS -> return Failure.TOO_LONG
                else -> {
                    emit(BrainEvent.Finished(full.toString()))
                    return null
                }
            }
        }
        return Failure.OTHER
    }

    private suspend fun FlowCollector<BrainEvent>.runTool(use: ToolUseBlock): ToolResultBlockParam {
        val input = runCatching {
            AmoraJson.parseToJsonElement(jsonMapper().writeValueAsString(use._input())) as JsonObject
        }.getOrNull()
        val result = ToolResultBlockParam.builder().toolUseId(use.id())
        fun arg(name: String) = (input?.get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
        when (use.name()) {
            SAVE -> {
                val text = arg("memory")
                if (text.isEmpty()) return result.content("Missing 'memory'.").isError(true).build()
                val memory = memories.add(text)
                emit(BrainEvent.Remembered(memory))
                return result.content("Saved as ${memory.id}.").build()
            }
            FORGET -> {
                val id = arg("memory_id")
                if (!memories.remove(id)) return result.content("No memory with id '$id'.").isError(true).build()
                emit(BrainEvent.Forgot(id))
                return result.content("Forgotten.").build()
            }
            else -> return result.content("Unknown tool.").isError(true).build()
        }
    }

    /**
     * Cache-friendly layout: the history (with a cache breakpoint on the owner's newest message)
     * is byte-identical from turn to turn, so each request reads the previous turns from cache.
     * The per-turn context (time, memories, spoken or texted) goes last, as a system message.
     */
    private fun requestMessages(request: BrainRequest): List<MessageParam> {
        val cache = CacheControlEphemeral.builder().build()
        val newest = request.history.last()
        return request.history.dropLast(1).map(::toParam) +
            MessageParam.ofUserOfContentBlockParams(
                listOf(ContentBlockParam.ofText(TextBlockParam.builder().text(newest.text).cacheControl(cache).build())),
            ) +
            MessageParam.ofSystem(request.context)
    }

    private fun baseParams(request: BrainRequest): MessageCreateParams {
        val cache = CacheControlEphemeral.builder().build()
        return MessageCreateParams.builder()
            .model(model)
            .maxTokens(16000L)
            // Persona only changes with Settings: tools + persona are cached as one stable prefix.
            .systemOfTextBlockParams(listOf(TextBlockParam.builder().text(request.persona).cacheControl(cache).build()))
            .outputConfig(
                OutputConfig.builder()
                    .effort(if (request.depth == Depth.DEEP) OutputConfig.Effort.HIGH else OutputConfig.Effort.LOW)
                    .build(),
            )
            .addTool(tool(SAVE, "Save one short, durable fact about the person (their life, people, plans, likes, important dates). Not for small talk.", "memory", "The fact, written as a short sentence."))
            .addTool(tool(FORGET, "Forget a saved memory that turned out wrong or outdated.", "memory_id", "The id shown in brackets, e.g. m3."))
            .putAdditionalHeader("anthropic-beta", FALLBACK_BETA)
            .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
            .messages(listOf(toParam(request.history.last())))
            .build()
    }

    private fun tool(name: String, description: String, param: String, paramDescription: String): Tool =
        Tool.builder()
            .name(name)
            .description(description)
            .inputSchema(
                Tool.InputSchema.builder()
                    .properties(
                        Tool.InputSchema.Properties.builder()
                            .putAdditionalProperty(param, JsonValue.from(mapOf("type" to "string", "description" to paramDescription)))
                            .build(),
                    )
                    .required(listOf(param))
                    .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                    .build(),
            )
            .strict(true)
            .build()

    private fun client(key: String): AnthropicClient {
        cached?.let { (k, c) -> if (k == key) return c }
        val builder = AnthropicOkHttpClient.builder().apiKey(key).timeout(timeout).maxRetries(maxRetries)
        baseUrl?.let { builder.baseUrl(it) }
        return builder.build().also { cached = key to it }
    }

    private fun failureOf(e: Exception): Failure = when (e) {
        is UnauthorizedException, is PermissionDeniedException -> Failure.AUTH
        is RateLimitException -> Failure.RATE_LIMIT
        is AnthropicServiceException -> if (e.statusCode() >= 500) Failure.BUSY else Failure.OTHER
        is AnthropicIoException -> if (e.isTimeout()) Failure.TIMEOUT else Failure.OFFLINE
        is IOException -> if (e.isTimeout()) Failure.TIMEOUT else Failure.OFFLINE
        // The stream ended before Claude finished (connection dropped mid-reply).
        is IllegalStateException -> Failure.OFFLINE
        else -> Failure.OTHER
    }
}

private fun Throwable.isTimeout(): Boolean =
    generateSequence(this) { it.cause }.any { it is InterruptedIOException && it !is ConnectException }

private fun toParam(m: ChatMessage): MessageParam =
    if (m.role == Role.USER) MessageParam.ofUser(m.text) else MessageParam.ofAssistant(m.text)

package amora.core.ai

import kotlinx.serialization.json.JsonPrimitive
import okhttp3.mockwebserver.MockResponse

/** Builds Anthropic Messages streaming (SSE) bodies for MockWebServer. */
object Sse {

    private fun event(type: String, data: String) = "event: $type\ndata: $data\n\n"

    private fun quote(s: String) = JsonPrimitive(s).toString()

    private fun start() = event(
        "message_start",
        """{"type":"message_start","message":{"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":10,"output_tokens":1}}}""",
    )

    private fun thinking(index: Int) =
        event("content_block_start", """{"type":"content_block_start","index":$index,"content_block":{"type":"thinking","thinking":"","signature":""}}""") +
            event("content_block_delta", """{"type":"content_block_delta","index":$index,"delta":{"type":"signature_delta","signature":"sig123"}}""") +
            event("content_block_stop", """{"type":"content_block_stop","index":$index}""")

    private fun textBlock(index: Int, deltas: List<String>) =
        event("content_block_start", """{"type":"content_block_start","index":$index,"content_block":{"type":"text","text":""}}""") +
            deltas.joinToString("") {
                event("content_block_delta", """{"type":"content_block_delta","index":$index,"delta":{"type":"text_delta","text":${quote(it)}}}""")
            } +
            event("content_block_stop", """{"type":"content_block_stop","index":$index}""")

    private fun toolBlock(index: Int, id: String, name: String, inputJson: String) =
        event("content_block_start", """{"type":"content_block_start","index":$index,"content_block":{"type":"tool_use","id":"$id","name":"$name","input":{}}}""") +
            event("content_block_delta", """{"type":"content_block_delta","index":$index,"delta":{"type":"input_json_delta","partial_json":${quote(inputJson)}}}""") +
            event("content_block_stop", """{"type":"content_block_stop","index":$index}""")

    private fun end(stopReason: String, stopDetails: String = "null") =
        event("message_delta", """{"type":"message_delta","delta":{"stop_reason":"$stopReason","stop_sequence":null,"stop_details":$stopDetails},"usage":{"output_tokens":5}}""") +
            event("message_stop", """{"type":"message_stop"}""")

    fun text(vararg deltas: String, stopReason: String = "end_turn"): String =
        start() + thinking(0) + textBlock(1, deltas.toList()) + end(stopReason)

    fun toolUse(id: String, name: String, inputJson: String): String =
        start() + thinking(0) + toolBlock(1, id, name, inputJson) + end("tool_use")

    fun textThenTool(text: String, id: String, name: String, inputJson: String): String =
        start() + thinking(0) + textBlock(1, listOf(text)) + toolBlock(2, id, name, inputJson) + end("tool_use")

    fun refusal(): String =
        start() + end("refusal", """{"type":"refusal","category":null,"explanation":"Declined"}""")

    /** A stream that starts a reply and is then cut off: no stop events. */
    fun cutOff(firstDelta: String): String =
        start() + event("content_block_start", """{"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""") +
            event("content_block_delta", """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":${quote(firstDelta)}}}""")

    fun response(body: String): MockResponse =
        MockResponse().setHeader("Content-Type", "text/event-stream").setBody(body)
}

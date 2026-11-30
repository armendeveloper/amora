package amora.core.ai

import amora.core.model.ChatMessage
import amora.core.model.Depth
import amora.core.model.Memory
import kotlinx.coroutines.flow.Flow

/** One reply request. [history] ends with the owner's new message. */
data class BrainRequest(
    val persona: String,
    val context: String,
    val history: List<ChatMessage>,
    val depth: Depth,
)

enum class Failure { NO_KEY, AUTH, RATE_LIMIT, BUSY, OFFLINE, TIMEOUT, REFUSED, TOO_LONG, OTHER }

sealed interface BrainEvent {
    data class Text(val delta: String) : BrainEvent
    data class Remembered(val memory: Memory) : BrainEvent
    data class Forgot(val id: String) : BrainEvent
    /** A new model round starts after a tool call; earlier text is complete. */
    data object RoundBreak : BrainEvent
    data class Finished(val fullText: String) : BrainEvent
    data class Failed(val reason: Failure) : BrainEvent
}

/** Her mind: turns a conversation into a streamed reply. */
fun interface CompanionBrain {
    fun reply(request: BrainRequest): Flow<BrainEvent>
}

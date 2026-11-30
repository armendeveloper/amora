package amora.core.model

import kotlinx.serialization.Serializable

enum class Role { USER, HER }

@Serializable
data class ChatMessage(
    val id: String,
    val role: Role,
    val text: String,
    val at: Long,
    /** A note about a failure (no key, offline...). Shown muted, never sent to Claude. */
    val isError: Boolean = false,
)

/** A durable fact she saved about the owner. Ids are short ("m1") so she can refer to them. */
@Serializable
data class Memory(val id: String, val text: String, val at: Long)

enum class Personality { SWEET, PLAYFUL, CALM, CUSTOM }

/** FAST = effort low (quick, conversational). DEEP = effort high (slower, more thoughtful). */
enum class Depth { FAST, DEEP }

enum class HairColor { DARK_BROWN, BLACK, CHESTNUT, BLONDE, AUBURN }

@Serializable
data class Settings(
    val herName: String = "Amora",
    val userName: String = "",
    val personality: Personality = Personality.SWEET,
    val customPersonality: String = "",
    /** BCP-47 tag for speech recognition and the voice, e.g. "hy-AM". */
    val voiceLanguage: String = "hy-AM",
    val voiceReplies: Boolean = true,
    val systemVoiceName: String? = null,
    val pitch: Float = 1.1f,
    val speechRate: Float = 1.0f,
    val elevenVoiceId: String = "",
    val elevenVoiceName: String = "",
    val elevenModel: String = "eleven_v4_turbo",
    val depth: Depth = Depth.FAST,
    val hair: HairColor = HairColor.DARK_BROWN,
)

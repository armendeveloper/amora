package amora.core.prompt

import amora.core.model.ChatMessage
import amora.core.model.Role

/**
 * Picks the recent part of the chat to send with each request. Long-term continuity comes
 * from memories, so the whole thread never needs to be sent.
 */
object HistoryWindow {

    fun select(all: List<ChatMessage>, max: Int = 40): List<ChatMessage> {
        val merged = mutableListOf<ChatMessage>()
        for (m in all) {
            if (m.isError || m.text.isBlank()) continue
            val last = merged.lastOrNull()
            if (last != null && last.role == m.role) {
                merged[merged.lastIndex] = last.copy(text = last.text + "\n" + m.text)
            } else {
                merged += m
            }
        }
        // The API conversation must start with the owner's turn.
        return merged.takeLast(max).dropWhile { it.role == Role.HER }
    }
}

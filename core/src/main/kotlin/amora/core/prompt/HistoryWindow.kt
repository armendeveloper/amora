package amora.core.prompt

import amora.core.model.ChatMessage
import amora.core.model.Role

/**
 * Picks the recent part of the chat to send with each request. Long-term continuity comes
 * from memories, so the whole thread never needs to be sent.
 *
 * Old messages are dropped [step] at a time, not one per turn, so the start of the window (and
 * with it the cached prefix of every request) stays the same for several turns in a row.
 */
object HistoryWindow {

    fun select(all: List<ChatMessage>, max: Int = 40, step: Int = max / 2): List<ChatMessage> {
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
        val excess = merged.size - max
        val drop = if (excess <= 0) 0 else (excess + step - 1) / step * step
        // The API conversation must start with the owner's turn.
        return merged.drop(drop).dropWhile { it.role == Role.HER }
    }
}

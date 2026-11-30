package amora.core.store

import amora.core.model.ChatMessage
import java.io.File

/** The one chat thread, stored as JSON Lines: one message per line, appended as it happens. */
class ChatStore(private val file: File) {

    @Synchronized
    fun load(): List<ChatMessage> {
        if (!file.exists()) return emptyList()
        return file.readLines().mapNotNull { line ->
            if (line.isBlank()) null
            else runCatching { AmoraJson.decodeFromString(ChatMessage.serializer(), line) }.getOrNull()
        }
    }

    @Synchronized
    fun append(message: ChatMessage) {
        file.parentFile?.mkdirs()
        // If the app died mid-write, the last line has no newline; start a fresh line.
        val needsNewline = file.exists() && file.length() > 0 && file.readBytes().last() != '\n'.code.toByte()
        val line = AmoraJson.encodeToString(ChatMessage.serializer(), message)
        file.appendText((if (needsNewline) "\n" else "") + line + "\n")
    }

    @Synchronized
    fun clear() {
        file.writeAtomically("")
    }
}

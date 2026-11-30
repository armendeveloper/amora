package amora.core.text

/**
 * Cuts streamed reply text into whole sentences so each one can be spoken as soon as it is
 * complete. A terminator only counts when whitespace follows it, so "3.5" and "..." mid-word
 * never split, and a terminator at the very end of a delta waits for the next delta.
 * Sentences shorter than [minChars] are joined with the next one to avoid choppy speech.
 */
class SentenceSplitter(private val minChars: Int = 12) {

    private val buffer = StringBuilder()
    private var carry = ""

    fun feed(delta: String): List<String> {
        buffer.append(delta)
        val out = mutableListOf<String>()
        var start = 0
        var i = 0
        while (i < buffer.length) {
            val c = buffer[i]
            var end = -1
            if (c == '\n') {
                end = i + 1
            } else if (c in TERMINATORS) {
                var j = i
                while (j + 1 < buffer.length && buffer[j + 1] in TERMINATORS) j++
                while (j + 1 < buffer.length && buffer[j + 1] in CLOSERS) j++
                if (j + 1 < buffer.length && buffer[j + 1].isWhitespace()) end = j + 1
                i = j
            }
            if (end >= 0) {
                take(buffer.substring(start, end))?.let(out::add)
                start = end
            }
            i++
        }
        buffer.delete(0, start)
        return out
    }

    /** Returns whatever is left (the last, unterminated sentence), or null when nothing is. */
    fun flush(): String? {
        val rest = listOf(carry, buffer.toString().trim()).filter { it.isNotEmpty() }.joinToString(" ")
        carry = ""
        buffer.clear()
        return rest.ifEmpty { null }
    }

    private fun take(piece: String): String? {
        val sentence = piece.trim()
        if (sentence.isEmpty()) return null
        carry = if (carry.isEmpty()) sentence else "$carry $sentence"
        if (carry.length < minChars) return null
        return carry.also { carry = "" }
    }

    private companion object {
        // '։' is the Armenian full stop; ':' is often typed in its place.
        val TERMINATORS = setOf('.', '!', '?', '…', '։', ':')
        val CLOSERS = setOf('"', '\'', '»', ')', '”', '’')
    }
}

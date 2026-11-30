package amora.core.text

/** Her feeling in the latest reply; drives the avatar's face. */
enum class Mood {
    NEUTRAL, HAPPY, LOVING, PLAYFUL, SAD, SURPRISED;

    companion object {
        fun parse(name: String): Mood = entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } ?: NEUTRAL
    }
}

/**
 * Removes the hidden `[mood:x]` tag Claude puts at the start of each reply, even when the tag
 * arrives split across stream deltas, and remembers the mood. Text that does not start with
 * '[' is passed through at once so speech is never delayed.
 */
class MoodFilter {

    var mood: Mood? = null
        private set

    private var decided = false
    private var trimNext = false
    private val pending = StringBuilder()

    /** Returns the visible part of [delta] (possibly empty while a tag may still be arriving). */
    fun feed(delta: String): String {
        if (decided) {
            if (!trimNext) return delta
            val d = delta.trimStart()
            if (d.isNotEmpty()) trimNext = false
            return d
        }
        pending.append(delta)
        val text = pending.toString().trimStart()
        if (text.isEmpty()) return ""
        if (text[0] != '[') return release()
        val close = text.indexOf(']')
        if (close < 0) return if (text.length > MAX_TAG) release() else ""
        val match = tag.find(text.substring(1, close)) ?: return release()
        mood = Mood.parse(match.groupValues[1])
        decided = true
        pending.clear()
        val rest = text.substring(close + 1).trimStart()
        if (rest.isEmpty()) trimNext = true
        return rest
    }

    /** Call when the reply ends: releases a held-back start that never became a tag. */
    fun flush(): String = if (decided) "" else release()

    private fun release(): String {
        decided = true
        return pending.toString().also { pending.clear() }
    }

    private companion object {
        const val MAX_TAG = 40
        val tag = Regex("""^\s*mood\s*:\s*([A-Za-z]+)\s*$""", RegexOption.IGNORE_CASE)
    }
}

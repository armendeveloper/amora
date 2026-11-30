package amora.core.text

/** Turns chat text into what should be said out loud: no emojis, markdown, links or *actions*. */
object SpeechText {

    private val moodTag = Regex("""\[\s*mood\s*:[^\]]*]""", RegexOption.IGNORE_CASE)
    /** A single *word* between words is emphasis ("I *never* want..."), not a stage direction. */
    private val emphasis = Regex("""(?<=\p{L}[,]?\s)\*(\p{L}+)\*(?=\s*\p{L})""")
    private val bold = Regex("""\*\*(.+?)\*\*""")
    private val action = Regex("""\*[^*\n]+\*""")
    private val underline = Regex("""__(.+?)__""")
    private val italic = Regex("""(?<!\w)_(.+?)_(?!\w)""")
    private val url = Regex("""(https?://|www\.)\S+""")
    private val heading = Regex("""(?m)^\s*#{1,6}\s*""")
    private val bullet = Regex("""(?m)^\s*[-•]\s+""")
    private val spaces = Regex("""\s+""")
    private val spaceBeforePunctuation = Regex("""\s+([.,!?։:…])""")

    fun speakable(text: String): String {
        var t = text
        t = moodTag.replace(t, " ")
        t = bold.replace(t, "$1")
        t = emphasis.replace(t, "$1")
        t = underline.replace(t, "$1")
        t = action.replace(t, " ")
        t = italic.replace(t, "$1")
        t = url.replace(t, " ")
        t = heading.replace(t, "")
        t = bullet.replace(t, "")
        t = t.replace("*", "").replace("`", "")
        t = stripEmoji(t)
        t = spaces.replace(t, " ").trim()
        return spaceBeforePunctuation.replace(t, "$1")
    }

    /**
     * False when [text] is in a script the voice for [voiceLanguage] can't read: Armenian letters
     * need an Armenian voice and Cyrillic needs a Russian one. Latin text is left to any voice.
     */
    fun fitsVoice(text: String, voiceLanguage: String): Boolean {
        val lang = voiceLanguage.substringBefore('-').lowercase()
        val armenian = text.any { it in 'Ա'..'֏' }
        val cyrillic = text.any { it in 'Ѐ'..'ӿ' }
        if (armenian && lang != "hy") return false
        if (cyrillic && lang != "ru") return false
        return true
    }

    private fun stripEmoji(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (!isEmojiPart(cp)) sb.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return sb.toString()
    }

    private fun isEmojiPart(cp: Int): Boolean =
        Character.getType(cp) == Character.OTHER_SYMBOL.toInt() ||
            cp in 0x1F3FB..0x1F3FF || // skin tones
            cp == 0x200D || // zero-width joiner
            cp == 0xFE0E || cp == 0xFE0F || // variation selectors
            cp == 0x20E3 // keycap
}

package amora.core.text

import org.junit.Test
import kotlin.test.assertEquals

class SpeechTextTest {

    @Test
    fun speakable_stripsEmojiMarkdownActions() {
        assertEquals("Hi love see", SpeechText.speakable("*smiles* **Hi** love 😘❤️ see https://x.y"))
    }

    @Test
    fun speakable_emptyWhenNothingToSay() {
        assertEquals("", SpeechText.speakable("🥰 *hugs you*"))
    }

    @Test
    fun speakable_keepsArmenianPunctuation() {
        assertEquals("Ինչպե՞ս ես։", SpeechText.speakable("Ինչպե՞ս ես։ 💕"))
    }

    @Test
    fun speakable_removesZwjSequencesAndSkinTones() {
        assertEquals("Us", SpeechText.speakable("Us 👩‍❤️‍👨 👍🏽"))
    }

    @Test
    fun speakable_removesHeadingsAndBackticks() {
        assertEquals("Title and code", SpeechText.speakable("# Title\nand `code`"))
    }
}

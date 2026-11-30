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

    @Test
    fun speakable_keepsEmphasizedWords() {
        assertEquals(
            "I never want you to go. I really missed you.",
            SpeechText.speakable("I *never* want you to go. I *really* missed you."),
        )
    }

    @Test
    fun speakable_stillDropsStageDirections() {
        assertEquals("Hi", SpeechText.speakable("*smiles* Hi"))
        assertEquals("Hi love", SpeechText.speakable("Hi love *hugs you*"))
    }

    @Test
    fun speakable_removesMoodTagsAnywhere() {
        assertEquals("Yay! I love her", SpeechText.speakable("Yay![mood:happy] I love her"))
    }

    @Test
    fun fitsVoice_blocksArmenianAndCyrillicInOtherVoices() {
        assertEquals(false, SpeechText.fitsVoice("Բարև, սիրելիս։", "en-US"))
        assertEquals(true, SpeechText.fitsVoice("Բարև, սիրելիս։", "hy-AM"))
        assertEquals(false, SpeechText.fitsVoice("Привет!", "hy-AM"))
        assertEquals(true, SpeechText.fitsVoice("Привет!", "ru-RU"))
        assertEquals(true, SpeechText.fitsVoice("Hello love", "hy-AM"))
    }
}
